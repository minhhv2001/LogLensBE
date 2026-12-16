package com.loglens.service.incident.impl;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.loglens.config.exception.IngestException;
import com.loglens.oracle.dao.IncidentReadDao;
import com.loglens.oracle.entity.LlAiAnalysis;
import com.loglens.oracle.entity.LlErrorLog;
import com.loglens.service.incident.IncidentReadService;
import com.loglens.util.SpikeAlertKey;
import lombok.extern.log4j.Log4j2;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Cursor pages contain small previews; the full CLOB is only loaded by the detail endpoint.
 */
@Service("incidentReadService")
@Transactional(readOnly = true)
@Log4j2
public class IncidentReadServiceImpl implements IncidentReadService {
    private final IncidentReadDao dao;
    private final ObjectMapper mapper;

    public IncidentReadServiceImpl(IncidentReadDao dao, ObjectMapper mapper) {
        this.dao = dao;
        this.mapper = mapper;
    }

    /**
     * The reader comes from the authenticated session, never a query parameter. One small query per page.
     */
    @Override
    public ObjectNode withReadState(ObjectNode response, Long developerId) {
        List<ObjectNode> items = new ArrayList<>();
        if (response.has("incidents"))
            for (JsonNode item : response.withArray("incidents"))
                items.add((ObjectNode) item);
        else if (response.has("id")) items.add(response);
        Set<Long> ids = new LinkedHashSet<>();
        for (ObjectNode item : items) ids.add(Long.valueOf(item.path("id").asText()));
        Map<Long, Instant> viewed = new HashMap<>();
        Map<Long, Long> boundaries = new HashMap<>();
        Map<Long, SpikeAlertKey.Info> spikes = new HashMap<>();
        if (developerId != null && !ids.isEmpty()) {
            List<Object[]> states = dao.findReadStates(developerId, ids);
            for (Object[] state : states) {
                Long id = ((Number) state[0]).longValue();
                if (state[1] != null) viewed.put(id, (Instant) state[1]);
                boundaries.put(id, ((Number) state[2]).longValue());
            }
            // Only the opened detail needs the latest spike snapshot; list pages stay bounded to aggregates.
            if (!response.has("incidents")) {
                Long id = ids.iterator().next();
                List<String> keys = dao.findLatestSpikeKeys(developerId, id);
                if (!keys.isEmpty()) {
                    SpikeAlertKey.Info spike = SpikeAlertKey.parse(keys.get(0));
                    if (spike != null && spike.logId == id) spikes.put(id, spike);
                }
            }
        }
        for (ObjectNode item : items) {
            Long id = Long.valueOf(item.path("id").asText());
            Instant at = viewed.get(id);
            item.put("readKnown", developerId != null);
            item.put("read", at != null);
            if (at == null) item.putNull("readAt");
            else item.put("readAt", at.toEpochMilli());
            item.put("readThroughId", String.valueOf(boundaries.getOrDefault(id, 0L)));
            SpikeAlertKey.Info spike = spikes.get(id);
            item.put("latestSpikeAt", spike == null ? 0 : spike.at);
            item.put("latestSpikeCount", spike == null ? 0 : spike.count);
            item.put("spikeWindowSeconds", spike == null ? 0 : spike.windowSeconds);
        }
        return response;
    }

    @Override
    public ObjectNode list(int limit, String cursor, String project, String environment, Long from, Long to) {
        return list(limit, cursor, project, environment, from, to, false);
    }

    @Override
    public ObjectNode list(int limit, String cursor, String project, String environment, Long from, Long to,
            boolean analyzedOnly) {
        return list(limit, cursor, project, environment, from, to, analyzedOnly, null, null, null, null, null, null);
    }

    @Override
    public ObjectNode list(int limit, String cursor, String project, String environment, Long from, Long to,
            boolean analyzedOnly, String status, String severity, String q, String function, String source) {
        return list(limit, cursor, project, environment, from, to, analyzedOnly, status, severity, q, function, source,
                null);
    }

    @Override
    public ObjectNode list(int limit, String cursor, String project, String environment, Long from, Long to,
            boolean analyzedOnly, String status, String severity, String q, String function, String source,
            String exceptionType) {
        log.info("LOAD_INCIDENTS limit={} from={} to={}", limit, from, to);
        if (limit < 1 || limit > 100) throw IngestException.invalid("limit phải từ 1 đến 100");
        Long before = null;
        if (cursor != null && !cursor.isEmpty()) {
            try {
                before = Long.valueOf(cursor);
                if (before <= 0) throw new NumberFormatException();
            } catch (NumberFormatException invalid) {
                throw IngestException.invalid("cursor không hợp lệ");
            }
        }
        if (from != null && to != null && from > to) throw IngestException.invalid("from phải nhỏ hơn hoặc bằng to");
        StringBuilder where = new StringBuilder(" where e.isSimulated=0");
        Map<String, Object> parameters = new LinkedHashMap<>();
        if (analyzedOnly) where.append(" and a.id is not null and a.engine='AI'");
        if (before != null) {
            where.append(" and e.id<:before");
            parameters.put("before", before);
        }
        if (project != null && !project.trim().isEmpty()) {
            where.append(" and p.codeProject=:project");
            parameters.put("project", project.trim().toUpperCase(Locale.ROOT));
        }
        if (environment != null && !environment.trim().isEmpty()) {
            String env;
            try {
                env = LlErrorLog.normalizeEnvironment(environment);
            } catch (IllegalArgumentException invalid) {
                throw IngestException.invalid("environment không hợp lệ");
            }
            where.append(" and e.environment=:environment");
            parameters.put("environment", env);
        }
        if (from != null) {
            where.append(" and coalesce(e.lastOccurredDate,e.occurredDate,e.receivedDate)>=:fromDate");
            parameters.put("fromDate", filterDate(from));
        }
        if (to != null) {
            where.append(" and coalesce(e.lastOccurredDate,e.occurredDate,e.receivedDate)<=:toDate");
            parameters.put("toDate", filterDate(to));
        }
        if (status != null && !status.trim().isEmpty()) {
            String state = status.trim().toUpperCase(Locale.ROOT);
            Integer number;
            switch (state) {
                case "1":
                case "NEW":
                    number = 1;
                    break;
                case "2":
                case "IN_PROGRESS":
                    number = 2;
                    break;
                case "3":
                case "RESOLVED":
                    number = 3;
                    break;
                default:
                    throw IngestException.invalid("status phải là NEW, IN_PROGRESS hoặc RESOLVED");
            }
            where.append(" and e.status=:status");
            parameters.put("status", number);
        }
        if (severity != null && !severity.trim().isEmpty()) {
            String level;
            try {
                level = LlAiAnalysis.normalizeSeverity(severity);
            } catch (IllegalArgumentException invalid) {
                throw IngestException.invalid("severity không hợp lệ");
            }
            if ("UNKNOWN".equals(level))
                where.append(" and (a.severity is null or a.severity not in ('CRITICAL','HIGH','MEDIUM','LOW'))");
            else {
                where.append(" and a.severity=:severity");
                parameters.put("severity", level);
            }
        }
        if (function != null && !function.trim().isEmpty()) {
            if (function.length() > 255) throw IngestException.invalid("function quá dài");
            where.append(" and coalesce(e.nameFunction,p.codeProject)=:function");
            parameters.put("function", function.trim());
        }
        if (source != null && !source.trim().isEmpty() && !"Server nhận exception".equals(source.trim()))
            where.append(" and 1=0");
        if (exceptionType != null && !exceptionType.trim().isEmpty()) {
            String type = exceptionType.trim();
            if (type.length() > 500) throw IngestException.invalid("exceptionType tối đa 500 ký tự");
            where.append(" and coalesce(trim(e.typeRootException),trim(e.typeException),'UNKNOWN')=:exceptionType");
            parameters.put("exceptionType", type);
        }
        if (q != null && !q.trim().isEmpty()) {
            String keyword = q.trim();
            if (keyword.length() > 200) throw IngestException.invalid("q tối đa 200 ký tự");
            where.append(
                    " and (lower(p.codeProject) like :keyword escape '!' or lower(e.nameFunction) like :keyword escape '!'"
                            +
                            " or lower(e.nameCodeAuthor) like :keyword escape '!' or lower(e.hostSource) like :keyword escape '!'"
                            +
                            " or lower(e.typeException) like :keyword escape '!' or lower(e.nameClass) like :keyword escape '!'"
                            +
                            " or lower(e.typeRootException) like :keyword escape '!' or lower(e.nameMethod) like :keyword escape '!'");
            if (keyword.matches("[0-9]{1,11}")) {
                where.append(" or e.id=:searchId");
                parameters.put("searchId", Long.valueOf(keyword));
            }
            where.append(")");
            parameters.put("keyword",
                    "%" + keyword.toLowerCase(Locale.ROOT).replace("!", "!!").replace("%", "!%").replace("_", "!_") +
                            "%");
        }
        List<Object[]> rows = dao.findPreviews(where, parameters, limit);
        ObjectNode response = mapper.createObjectNode();
        ArrayNode result = response.putArray("incidents");
        int size = Math.min(limit, rows.size());
        for (int n = 0; n < size; n++) result.add(preview(rows.get(n)));
        if (rows.size() > limit) response.put("nextCursor", String.valueOf(rows.get(size - 1)[0]));
        else response.putNull("nextCursor");
        return response;
    }

    @Override
    public ObjectNode detail(Long id) {
        log.info("LOAD_INCIDENT_DETAIL logId={}", id);
        List<Object[]> rows = dao.findDetail(id);
        if (rows.isEmpty()) throw new IngestException(HttpStatus.NOT_FOUND, "INCIDENT_NOT_FOUND", "Không tìm thấy lỗi");
        Object[] row = rows.get(0);
        LlErrorLog e = (LlErrorLog) row[0];
        LlAiAnalysis a = (LlAiAnalysis) row[1];
        String project = (String) row[2];
        String assignee = (String) row[3];
        ObjectNode result = base(e.getId(), e.getEnvironment(), e.getNameFunction(), e.getNameCodeAuthor(),
                "GIT".equals(e.getSourceCodeAuthor())
                        ? (e.getIdCodeAuthor() == null ? "GIT_EMAIL" : "GIT_MAPPED") : e.getSourceCodeAuthor(),
                e.getHostSource(), e.getVersionRelease(),
                e.getOccurredDate(), e.getReceivedDate(), e.getCreatedDate(), e.getModifiedDate(),
                e.getModifiedEpochMs(), e.getStatus(), e.getIsSimulated(), project, assignee);
        occurrences(result, e.getOccurrenceCount(), e.getOccurredDate(), e.getReceivedDate(), e.getLastOccurredDate(),
                e.getLastReceivedDate());
        String jobStatus = (String) row[4];
        String analysisStatus = jobStatus == null ? (a == null ? "PENDING" : "SUCCEEDED") : jobStatus;
        if (e.getIdAssignedDeveloper() == null) result.putNull("assignedDeveloperId");
        else result.put("assignedDeveloperId", String.valueOf(e.getIdAssignedDeveloper()));
        result.put("hasAiAnalysis", a != null);
        result.put("analysisStatus", analysisStatus);
        result.put("statusChangedAt", time(e.getStatusChangedDate()));
        result.put("lastReminderAt", time(e.getReminderDate()));
        recurrence(result, e.getIdPreviousLog());
        result.put("previewOnly", false);
        result.put("log", e.getLogException());
        result.set("analysis", analysis(a == null ? null : a.getSummary(), a == null ? null : a.getSuspectedCause(),
                a == null ? null : a.getSuggestedFix(), a == null ? null : a.getEvidence(),
                a == null ? null : a.getSeverity(), a == null ? null : a.getSeverityReason()));
        ObjectNode diagnosis = result.with("analysis");
        if (a == null) {
            diagnosis.putNull("id");
            diagnosis.putNull("provider");
            diagnosis.putNull("model");
            diagnosis.putNull("analyzedAt");
            diagnosis.putNull("durationMs");
            diagnosis.putNull("engine");
        } else {
            diagnosis.put("id", a.getId());
            diagnosis.put("provider", a.getProvider());
            diagnosis.put("model", a.getNameModel());
            if (a.getAnalyzedDate() == null) diagnosis.putNull("analyzedAt");
            else diagnosis.put("analyzedAt", a.getAnalyzedDate().toEpochMilli());
            if (a.getDurationMs() == null) diagnosis.putNull("durationMs");
            else diagnosis.put("durationMs", a.getDurationMs());
            diagnosis.put("engine", a.getEngine());
        }
        result.put("analysisDurationMs", a == null || a.getDurationMs() == null ? 0 : a.getDurationMs());
        result.put("diagnosisEngine", a == null ? "PENDING" : a.getEngine() + " · " + safe(a.getProvider()));
        result.put("diagnosisNote",
                a == null ? "Chưa có phân tích AI. Log gốc vẫn được lưu và có thể xử lý bình thường." :
                        "Nguyên nhân và hướng sửa do AI gợi ý, cần Dev xác minh.\nLý do mức độ: " +
                                safe(a.getSeverityReason()) + "\nBằng chứng phân tích: " + safe(a.getEvidence()));
        ObjectNode location = result.putObject("codeLocation");
        location.put("className", safe(e.getNameClass()));
        location.put("method", safe(e.getNameMethod()));
        location.put("file", safe(e.getNameFile()));
        if (e.getLineNumber() == null) location.putNull("line");
        else location.put("line", e.getLineNumber());
        if (a == null && "DEAD".equals(analysisStatus)) {
            result.put("diagnosisNote", "Phân tích thất bại sau các lần thử; cần kiểm tra AI hoặc hàng chờ.");
            result.with("analysis").put("summary",
                    rawSummary(e.getTypeRootException(), e.getTypeException(), e.getMessageException()));
        }
        if (a == null) {
            result.with("analysis").put("summary",
                    rawSummary(e.getTypeRootException(), e.getTypeException(), e.getMessageException()));
        }
        if (result.path("occurrences").asLong() > 1)
            result.put("diagnosisNote", result.path("diagnosisNote").asText() +
                    "\nLog hiển thị là mẫu đầu tiên của sự cố; các lần lặp chỉ cập nhật bộ đếm và thời gian gần nhất.");
        result.put("resolutionNote", safe(e.getNoteResolution()));
        if (e.getResolvedDate() == null) result.putNull("resolvedAt");
        else result.put("resolvedAt", e.getResolvedDate().toEpochMilli());
        return result;
    }

    private ObjectNode preview(Object[] r) {
        ObjectNode result = base((Long) r[0], (String) r[1], (String) r[2], (String) r[3], (String) r[4], (String) r[5],
                (String) r[6], (Instant) r[7], (Instant) r[8], (Instant) r[9], (Instant) r[10], (Long) r[11],
                (Integer) r[13], (Integer) r[14], (String) r[15], (String) r[16]);
        occurrences(result, (Long) r[21], (Instant) r[7], (Instant) r[8], (Instant) r[22], (Instant) r[23]);
        result.put("analysisStatus", r[20] == null ? (r[17] == null ? "PENDING" : "SUCCEEDED") : String.valueOf(r[20]));
        result.put("hasAiAnalysis", r[17] != null);
        result.put("statusChangedAt", r.length > 26 ? time((Instant) r[26]) : 0);
        result.put("lastReminderAt", r.length > 27 ? time((Instant) r[27]) : 0);
        recurrence(result, r.length > 25 ? (Long) r[25] : null);
        result.put("previewOnly", true);
        result.put("log", safe((String) r[12]));
        result.set("analysis", analysis((String) r[17], null, null, null, (String) r[18], null));
        result.put("analysisDurationMs", r[19] == null ? 0 : ((Number) r[19]).longValue());
        result.put("diagnosisEngine", r[17] == null ? "PENDING" : "AI");
        result.put("diagnosisNote", "Mở chi tiết để tải đầy đủ log và chẩn đoán.");
        if (r[17] == null && "DEAD".equals(result.path("analysisStatus").asText()))
            result.with("analysis").put("summary", "Chưa có chẩn đoán AI hợp lệ: đã hết lượt thử");
        if (r[17] == null) result.with("analysis").put("summary", rawSummary(null, (String) r[12], (String) r[24]));
        return result;
    }

    private void recurrence(ObjectNode result, Long previous) {
        result.put("isRecurring", previous != null);
        if (previous == null) result.putNull("previousIncidentId");
        else result.put("previousIncidentId", String.valueOf(previous));
    }

    private String rawSummary(String root, String type, String message) {
        String summary = safe(root == null ? type : root);
        if (message != null && !message.trim().isEmpty()) summary += ": " + message;
        return summary.isEmpty() ? "Đã nhận log lỗi; chưa có phân tích AI" : summary.substring(0,
                Math.min(1200, summary.length()));
    }

    private void occurrences(ObjectNode row, Long count, Instant sample, Instant received, Instant lastOccurred,
            Instant lastReceived) {
        Instant source = lastOccurred == null ? sample : lastOccurred, arrival =
                lastReceived == null ? received : lastReceived;
        long latest = source == null ? time(arrival) : time(source), first =
                sample == null ? time(received) : time(sample);
        row.put("occurrences", count == null ? 1 : count);
        row.put("sampleOccurredAt", time(sample));
        row.put("lastOccurredAt", time(source));
        row.put("lastReceivedAt", time(arrival));
        row.put("lastEventAt", latest);
        row.put("lastSeen", latest);
        ArrayNode known = row.putArray("occurrenceTimes");
        known.add(first);
        if (latest != first) known.add(latest);
    }

    private ObjectNode base(Long id, String environment, String function, String author, String authorSource,
            String host, String release,
            Instant occurred, Instant received, Instant created, Instant modified, Long epoch, Integer status,
            Integer simulated, String project, String owner) {
        ObjectNode row = mapper.createObjectNode();
        long event = occurred == null ? time(received) : time(occurred);
        row.put("id", String.valueOf(id));
        row.put("project", safe(project));
        row.put("service", function == null ? safe(project) : function);
        row.put("environment", "PRODUCTION".equals(environment) ? "Production" : "STAGING".equals(
                environment) ? "Staging" : "TEST".equals(environment) ? "Test" : safe(environment));
        row.put("codeAuthor", safe(author));
        row.put("codeAuthorSource", safe(authorSource));
        row.put("sourceHost", safe(host));
        row.put("release", safe(release));
        row.put("owner", safe(owner));
        row.put("status", Integer.valueOf(3).equals(status) ? "Đã xử lý" : Integer.valueOf(2)
                .equals(status) ? "Đang xử lý" : "Mới");
        row.put("source", "Server nhận exception");
        row.put("firstSeen", created == null ? time(received) : time(created));
        row.put("lastSeen", event);
        row.put("lastOccurredAt", time(occurred));
        row.put("lastReceivedAt", time(received));
        row.put("lastEventAt", event);
        row.put("updatedAt", epoch == null ? time(modified) : epoch);
        row.put("occurrences", 1);
        row.put("simulated", Integer.valueOf(1).equals(simulated));
        row.putArray("occurrenceTimes").add(event);
        row.putArray("activity");
        return row;
    }

    private ObjectNode analysis(String summary, String cause, String fix, String evidence, String severity,
            String reason) {
        ObjectNode value = mapper.createObjectNode();
        value.put("summary", summary == null ? "Đã nhận lỗi, đang chờ AI phân tích" : summary);
        value.put("cause", cause ==
                null ? "Chưa có chẩn đoán AI. Dev có thể kiểm tra trực tiếp stack trace và vị trí code." : cause);
        value.putArray("steps").add(fix == null ? "Kiểm tra exception gốc và class/hàm/dòng trong stack trace." : fix);
        value.put("evidence", safe(evidence));
        value.put("severity", severity == null ? "UNKNOWN" : severity);
        value.put("severityReason", safe(reason));
        return value;
    }

    private static Instant filterDate(long epoch) {
        Instant value = Instant.ofEpochMilli(epoch);
        if (value.isBefore(Instant.parse("0001-01-01T00:00:00Z")) ||
                value.isAfter(Instant.parse("9999-12-31T23:59:59.999999Z")))
            throw IngestException.invalid("Thời gian lọc ngoài khoảng hỗ trợ");
        return value;
    }

    private static String safe(String value) {
        return value == null ? "" : value;
    }

    private static long time(Instant value) {
        return value == null ? 0 : value.toEpochMilli();
    }
}
