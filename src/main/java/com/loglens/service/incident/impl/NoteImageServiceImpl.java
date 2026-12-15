package com.loglens.service.incident.impl;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.loglens.config.authentication.DeveloperAuthorizer;
import com.loglens.config.exception.IngestException;
import com.loglens.oracle.dao.NoteImageDao;
import com.loglens.oracle.entity.LlErrorLog;
import com.loglens.oracle.repository.LlErrorLogRepository;
import com.loglens.service.incident.model.response.NoteImageResponse;
import com.loglens.service.incident.NoteImageService;
import lombok.extern.log4j.Log4j2;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.web.multipart.MultipartFile;

import javax.imageio.IIOImage;
import javax.imageio.ImageIO;
import javax.imageio.ImageReader;
import javax.imageio.ImageWriteParam;
import javax.imageio.ImageWriter;
import javax.imageio.stream.ImageInputStream;
import javax.imageio.stream.ImageOutputStream;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.awt.RenderingHints;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardOpenOption;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.concurrent.Semaphore;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * Private files, small JSON metadata in NOTE_IMAGES. Access always goes through an authenticated incident API.
 */
@Service("noteImageService")
@Log4j2
public class NoteImageServiceImpl implements NoteImageService {
    private final LlErrorLogRepository errors;
    private final NoteImageDao dao;
    private final ObjectMapper mapper;
    private final TransactionTemplate tx;
    private final Path directory;
    private final int limit;
    private final long maxBytes;
    private final Semaphore processing = new Semaphore(2);

    public NoteImageServiceImpl(LlErrorLogRepository errors, NoteImageDao dao, ObjectMapper mapper,
            PlatformTransactionManager manager,
            @Value("${loglens.attachments.directory:./data/incident-images}") String directory,
            @Value("${loglens.attachments.max-images:6}") int limit,
            @Value("${loglens.attachments.max-bytes:5242880}") long maxBytes) {
        if (directory == null || directory.trim().isEmpty())
            throw new IllegalArgumentException("Thư mục lưu ảnh chưa được cấu hình");
        this.errors = errors;
        this.dao = dao;
        this.mapper = mapper;
        this.directory = Paths.get(directory).toAbsolutePath().normalize();
        this.limit = Math.max(1, Math.min(20, limit));
        this.maxBytes = Math.max(65536, Math.min(10 * 1024 * 1024, maxBytes));
        tx = new TransactionTemplate(manager);
        tx.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
    }

    @Override
    public ObjectNode list(Long incident) {
        return tx.execute(status -> result(metadata(incident)));
    }

    private ArrayNode metadata(Long incident) {
        validIncident(incident);
        List<String> rows = dao.findMetadata(incident);
        if (rows.isEmpty()) throw missing();
        return parse(rows.get(0));
    }

    private ArrayNode parse(String raw) {
        if (raw == null || raw.trim().isEmpty()) return mapper.createArrayNode();
        try {
            if (raw.length() > 262144) throw new IOException();
            JsonNode node = mapper.readTree(raw);
            if (!node.isArray() || node.size() > 100) throw new IOException();
            Set<String> ids = new HashSet<>();
            for (JsonNode image : node) {
                String id = uuid(image.path("id").asText());
                if (!image.isObject() || !ids.add(id) || !supported(image.path("contentType").asText()))
                    throw new IOException();
            }
            return (ArrayNode) node;
        } catch (Exception invalid) {
            throw unavailable("IMAGE_METADATA_INVALID", "Chưa đọc được danh sách ảnh đính kèm trên server");
        }
    }

    private ObjectNode result(ArrayNode images) {
        ObjectNode result = mapper.createObjectNode();
        ArrayNode visible = result.putArray("images");
        for (JsonNode image : images) {
            ObjectNode copy = ((ObjectNode) image).deepCopy();
            copy.remove("sourceHash");
            visible.add(copy);
        }
        result.put("limit", limit);
        result.put("maxBytes", maxBytes);
        return result;
    }

    @Override
    public ObjectNode upload(DeveloperAuthorizer.Session session, Long incident, String uploadId, MultipartFile file) {
        validIncident(incident);
        String id = uuid(uploadId);
        if (file == null || file.isEmpty()) throw invalid("Chọn một ảnh để tải lên");
        if (file.getSize() > maxBytes) throw tooLarge();
        if (!processing.tryAcquire()) throw new IngestException(HttpStatus.TOO_MANY_REQUESTS, "IMAGE_PROCESSING_BUSY",
                "Server đang xử lý ảnh, thử lại sau vài giây", 2);
        try {
            Prepared prepared = prepare(file);
            return tx.execute(status -> store(session, incident, id, prepared));
        } finally {
            processing.release();
        }
    }

    private ObjectNode store(DeveloperAuthorizer.Session session, Long incident, String id, Prepared file) {
        LlErrorLog error = writeable(session, incident);
        ArrayNode images = parse(error.getNoteImages());
        ObjectNode existing = null;
        for (JsonNode image : images) if (id.equals(image.path("id").asText())) existing = (ObjectNode) image;
        if (existing != null && !file.hash.equals(existing.path("sourceHash").asText()))
            throw new IngestException(HttpStatus.CONFLICT, "IMAGE_UPLOAD_CONFLICT",
                    "Mã tải ảnh này đã dùng cho một nội dung khác");
        if (existing == null && images.size() >= limit)
            throw new IngestException(HttpStatus.CONFLICT, "IMAGE_LIMIT_REACHED",
                    "Sự cố đã đủ " + limit + " ảnh đính kèm");
        List<Path> created = new ArrayList<>();
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCompletion(int status) {
                if (status != TransactionSynchronization.STATUS_COMMITTED) cleanup(created, incident, id);
            }
        });
        try {
            String mime = existing == null ? file.mime : existing.path("contentType").asText();
            Path original = path(incident, id, mime, false), thumb = path(incident, id, mime, true);
            if (existing == null || !Files.exists(original, LinkOption.NOFOLLOW_LINKS))
                writeOrMatch(original, file.data, created);
            if (existing == null || !Files.exists(thumb, LinkOption.NOFOLLOW_LINKS))
                writeOrMatch(thumb, file.thumbnail, created);
            if (existing == null) {
                existing = mapper.createObjectNode();
                existing.put("id", id);
                existing.put("fileName", file.name);
                existing.put("contentType", file.mime);
                existing.put("bytes", file.data.length);
                existing.put("width", file.width);
                existing.put("height", file.height);
                existing.put("createdAt", Instant.now().toEpochMilli());
                existing.put("uploadedById", String.valueOf(session.developer.getId()));
                existing.put("uploadedBy", session.developer.getNameDeveloper());
                existing.put("sourceHash", file.hash);
                images.add(existing);
                error.setNoteImages(images.toString());
                errors.saveAndFlush(error);
            }
            ObjectNode result = result(images);
            result.put("uploadedId", id);
            log.info("NOTE_IMAGE_SAVED logId={} imageId={} developerId={} count={}", incident, id,
                    session.developer.getId(), images.size());
            return result;
        } catch (IOException failed) {
            throw unavailable("IMAGE_STORAGE_UNAVAILABLE",
                    "Chưa lưu được ảnh. Kiểm tra thư mục dữ liệu ảnh của server");
        }
    }

    @Override
    public ObjectNode delete(DeveloperAuthorizer.Session session, Long incident, String imageId) {
        validIncident(incident);
        String id = uuid(imageId);
        return tx.execute(status -> {
            LlErrorLog error = writeable(session, incident);
            ArrayNode images = parse(error.getNoteImages());
            String mime = null;
            for (int n = 0; n < images.size(); n++)
                if (id.equals(images.get(n).path("id").asText())) {
                    mime = images.get(n).path("contentType").asText();
                    images.remove(n);
                    break;
                }
            if (mime != null) {
                final String removedMime = mime;
                error.setNoteImages(images.size() == 0 ? null : images.toString());
                errors.saveAndFlush(error);
                TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                    @Override
                    public void afterCommit() {
                        try {
                            List<Path> files = Arrays.asList(path(incident, id, removedMime, false),
                                    path(incident, id, removedMime, true));
                            cleanup(files, incident, id);
                        } catch (IOException failed) {
                            log.warn("NOTE_IMAGE_DELETE_FILE_PENDING logId={} imageId={}", incident, id);
                        }
                    }
                });
            }
            log.info("NOTE_IMAGE_REMOVED logId={} imageId={} developerId={}", incident, id, session.developer.getId());
            return result(images);
        });
    }

    @Override
    public NoteImageResponse read(Long incident, String imageId, boolean thumbnail) {
        validIncident(incident);
        String id = uuid(imageId);
        String mime = tx.execute(status -> {
            ArrayNode images = metadata(incident);
            for (JsonNode image : images)
                if (id.equals(image.path("id").asText())) return image.path("contentType").asText();
            throw missingImage();
        });
        try {
            Path file = path(incident, id, mime, thumbnail);
            if (!Files.isRegularFile(file, LinkOption.NOFOLLOW_LINKS)) throw missingImage();
            return new NoteImageResponse(bounded(file), thumbnail ? "image/jpeg" : mime);
        } catch (IOException failed) {
            throw unavailable("IMAGE_READ_FAILED", "Chưa đọc được ảnh trên server");
        }
    }

    private LlErrorLog writeable(DeveloperAuthorizer.Session session, Long incident) {
        LlErrorLog error = errors.findByIdForUpdate(incident)
                .filter(value -> Integer.valueOf(0).equals(value.getIsSimulated()))
                .orElseThrow(NoteImageServiceImpl::missing);
        if (!session.developer.getId().equals(error.getIdAssignedDeveloper()) &&
                !"ADMIN".equals(session.developer.getUserRole()))
            throw new IngestException(HttpStatus.FORBIDDEN, "INCIDENT_ASSIGNEE_REQUIRED",
                    "Chỉ Dev tiếp nhận hoặc quản trị viên được thêm/xóa ảnh ghi chú");
        return error;
    }

    private Path path(Long incident, String id, String mime, boolean thumbnail) throws IOException {
        Files.createDirectories(directory);
        Path root = directory.toRealPath(), folder = root.resolve(String.valueOf(incident));
        if (Files.isSymbolicLink(folder)) throw new IOException("Image directory link rejected");
        Files.createDirectories(folder);
        if (!folder.toRealPath().startsWith(root)) throw new IOException("Image path rejected");
        String suffix = thumbnail ? ".thumb.jpg" : "image/png".equals(mime) ? ".png" : ".jpg";
        Path file = folder.resolve(id + suffix).normalize();
        if (!file.startsWith(root) || Files.isSymbolicLink(file)) throw new IOException("Image link rejected");
        return file;
    }

    private void writeOrMatch(Path file, byte[] data, List<Path> created) throws IOException {
        try (OutputStream out = Files.newOutputStream(file, StandardOpenOption.CREATE_NEW, StandardOpenOption.WRITE)) {
            created.add(file);
            out.write(data);
        } catch (FileAlreadyExistsException exists) {
            if (!Files.isRegularFile(file, LinkOption.NOFOLLOW_LINKS) ||
                    !MessageDigest.isEqual(digest(bounded(file)), digest(data)))
                throw new IOException("Conflicting image file");
        }
    }

    private byte[] bounded(Path file) throws IOException {
        try (InputStream in = Files.newInputStream(file, LinkOption.NOFOLLOW_LINKS)) {
            return bounded(in, maxBytes);
        }
    }

    private byte[] bounded(InputStream in, long maximum) throws IOException {
        try (ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            byte[] buffer = new byte[8192];
            int n;
            while ((n = in.read(buffer)) != -1) {
                if (out.size() + n > maximum) throw tooLarge();
                out.write(buffer, 0, n);
            }
            return out.toByteArray();
        }
    }

    private void cleanup(List<Path> files, Long incident, String id) {
        for (Path file : files)
            try {
                Files.deleteIfExists(file);
            } catch (IOException failure) {
                log.warn("NOTE_IMAGE_FILE_CLEANUP_PENDING logId={} imageId={}", incident, id);
            }
    }

    private static final class Prepared {
        byte[] data, thumbnail;
        String hash, mime, name;
        int width, height;
    }

    private Prepared prepare(MultipartFile file) {
        BufferedImage image = null, small = null;
        try (InputStream input = file.getInputStream()) {
            byte[] raw = bounded(input, maxBytes);
            boolean png = raw.length > 8 && (raw[0] & 255) == 137 && raw[1] == 80 && raw[2] == 78 && raw[3] == 71 &&
                    raw[4] == 13 && raw[5] == 10 && raw[6] == 26 && raw[7] == 10;
            boolean jpeg = raw.length > 3 && (raw[0] & 255) == 255 && (raw[1] & 255) == 216 && (raw[2] & 255) == 255;
            if (!png && !jpeg) throw invalid("Chỉ nhận ảnh JPEG hoặc PNG hợp lệ");
            try (ImageInputStream stream = ImageIO.createImageInputStream(new ByteArrayInputStream(raw))) {
                Iterator<ImageReader> readers = ImageIO.getImageReaders(stream);
                if (!readers.hasNext()) throw invalid("Không đọc được định dạng ảnh");
                ImageReader reader = readers.next();
                try {
                    reader.setInput(stream, true, true);
                    int width = reader.getWidth(0), height = reader.getHeight(0);
                    if (width < 1 || height < 1 || width > 8192 || height > 8192 || (long) width * height > 16000000L)
                        throw invalid("Ảnh có kích thước quá lớn; chọn ảnh dưới 16 megapixel");
                    image = reader.read(0);
                } finally {
                    reader.dispose();
                }
            }
            if (image == null) throw invalid("Ảnh bị lỗi hoặc không đọc được");
            Prepared ready = new Prepared();
            ready.hash = hex(digest(raw));
            ready.mime = png ? "image/png" : "image/jpeg";
            ready.name = displayName(file.getOriginalFilename());
            ready.width = image.getWidth();
            ready.height = image.getHeight();
            ready.data = encode(image, png ? "png" : "jpeg");
            if (ready.data.length > maxBytes) throw tooLarge();
            double scale = Math.min(1d, 384d / Math.max(ready.width, ready.height));
            small = new BufferedImage(Math.max(1, (int) Math.round(ready.width * scale)),
                    Math.max(1, (int) Math.round(ready.height * scale)), BufferedImage.TYPE_INT_RGB);
            Graphics2D graphics = small.createGraphics();
            try {
                graphics.setColor(Color.WHITE);
                graphics.fillRect(0, 0, small.getWidth(), small.getHeight());
                graphics.setRenderingHint(RenderingHints.KEY_INTERPOLATION,
                        RenderingHints.VALUE_INTERPOLATION_BILINEAR);
                graphics.drawImage(image, 0, 0, small.getWidth(), small.getHeight(), null);
            } finally {
                graphics.dispose();
            }
            ready.thumbnail = encode(small, "jpeg");
            return ready;
        } catch (IngestException failure) {
            throw failure;
        } catch (IOException | RuntimeException invalid) {
            throw invalid("Ảnh bị lỗi hoặc không đọc được");
        } finally {
            if (image != null) image.flush();
            if (small != null) small.flush();
        }
    }

    private byte[] encode(BufferedImage image, String format) throws IOException {
        Iterator<ImageWriter> writers = ImageIO.getImageWritersByFormatName(format);
        if (!writers.hasNext()) throw new IOException("No image writer");
        ImageWriter writer = writers.next();
        try (ByteArrayOutputStream bytes = new ByteArrayOutputStream(); ImageOutputStream output = ImageIO.createImageOutputStream(
                bytes)) {
            writer.setOutput(output);
            ImageWriteParam params = writer.getDefaultWriteParam();
            if ("jpeg".equals(format) && params.canWriteCompressed()) {
                params.setCompressionMode(ImageWriteParam.MODE_EXPLICIT);
                params.setCompressionQuality(.9f);
            }
            writer.write(null, new IIOImage(image, null, null), params);
            output.flush();
            return bytes.toByteArray();
        } finally {
            writer.dispose();
        }
    }

    private static byte[] digest(byte[] bytes) {
        try {
            return MessageDigest.getInstance("SHA-256").digest(bytes);
        } catch (NoSuchAlgorithmException impossible) {
            throw new IllegalStateException(impossible);
        }
    }

    private static String hex(byte[] bytes) {
        StringBuilder result = new StringBuilder(64);
        for (byte value : bytes)
            result.append(Character.forDigit((value >>> 4) & 15, 16)).append(Character.forDigit(value & 15, 16));
        return result.toString();
    }

    private String displayName(String value) {
        String name = value == null ? "Ảnh đính kèm.jpg" : value.replace((char) 92, '/');
        name = name.substring(name.lastIndexOf('/') + 1);
        StringBuilder clean = new StringBuilder();
        for (int n = 0; n < name.length() && clean.length() < 160; n++)
            if (name.charAt(n) >= 32 && name.charAt(n) != 127) clean.append(name.charAt(n));
        return clean.length() == 0 ? "Ảnh đính kèm.jpg" : clean.toString();
    }

    private static boolean supported(String mime) {
        return "image/jpeg".equals(mime) || "image/png".equals(mime);
    }

    private static String uuid(String value) {
        try {
            String id = UUID.fromString(value).toString();
            if (!id.equalsIgnoreCase(value)) throw new IllegalArgumentException();
            return id;
        } catch (RuntimeException invalid) {
            throw invalid("Mã ảnh không hợp lệ");
        }
    }

    private static void validIncident(Long id) {
        if (id == null || id <= 0) throw invalid("ID sự cố không hợp lệ");
    }

    private IngestException tooLarge() {
        return new IngestException(HttpStatus.PAYLOAD_TOO_LARGE, "IMAGE_TOO_LARGE",
                "Ảnh vượt giới hạn " + maxBytes / 1024 / 1024 + " MB");
    }

    private static IngestException invalid(String message) {
        return new IngestException(HttpStatus.BAD_REQUEST, "INVALID_NOTE_IMAGE", message);
    }

    private static IngestException missing() {
        return new IngestException(HttpStatus.NOT_FOUND, "INCIDENT_NOT_FOUND", "Không tìm thấy sự cố");
    }

    private static IngestException missingImage() {
        return new IngestException(HttpStatus.NOT_FOUND, "NOTE_IMAGE_NOT_FOUND",
                "Ảnh không còn trên server. Thử tải lại danh sách ảnh");
    }

    private static IngestException unavailable(String code, String message) {
        return new IngestException(HttpStatus.SERVICE_UNAVAILABLE, code, message);
    }
}
