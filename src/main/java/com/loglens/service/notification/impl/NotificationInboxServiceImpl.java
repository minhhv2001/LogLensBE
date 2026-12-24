package com.loglens.service.notification.impl;

import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.loglens.config.authentication.DeveloperAuthorizer;
import com.loglens.config.exception.IngestException;
import com.loglens.helper.NotificationText;
import com.loglens.oracle.dao.NotificationDao;
import com.loglens.oracle.entity.LlDeveloper;
import com.loglens.oracle.entity.LlErrorLog;
import com.loglens.oracle.entity.LlNotification;
import com.loglens.oracle.repository.LlDeveloperRepository;
import com.loglens.service.notification.NotificationInboxService;
import com.loglens.util.ReminderKey;
import com.loglens.util.SpikeAlertKey;
import lombok.extern.log4j.Log4j2;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

@Service("notificationInboxService")
@Log4j2
public class NotificationInboxServiceImpl implements NotificationInboxService {
    private final NotificationDao dao;
    private final ObjectMapper mapper;
    private final LlDeveloperRepository developers;

    public NotificationInboxServiceImpl(NotificationDao dao, ObjectMapper mapper, LlDeveloperRepository developers) {
        this.dao = dao;
        this.mapper = mapper;
        this.developers = developers;
    }

    @Override
    @Transactional(readOnly = true, isolation = Isolation.SERIALIZABLE)
    public ObjectNode list(LlDeveloper developer, int limit, String cursor, Boolean read, String project,
            String environment) {
        log.info("LIST_NOTIFICATIONS developerId={} limit={}", developer.getId(), limit);
        return page(developer, limit, cursor, read, project, environment, null);
    }

    @Override
    @Transactional(readOnly = true, isolation = Isolation.SERIALIZABLE)
    public ObjectNode changes(LlDeveloper developer, int limit, Long after) {
        return changes(developer, limit, after, null);
    }

    @Override
    @Transactional(readOnly = true, isolation = Isolation.SERIALIZABLE)
    public ObjectNode changes(LlDeveloper developer, int limit, Long after, String pendingIds) {
        log.info("NOTIFICATION_CHANGES developerId={} afterId={} limit={}", developer.getId(), after, limit);
        if (after == null || after < 0) throw IngestException.invalid("afterId phải từ 0 trở lên");
        List<Long> ids = new ArrayList<>();
        if (pendingIds != null && !pendingIds.isEmpty()) {
            String[] parts = pendingIds.split(",", -1);
            if (parts.length > 50) throw IngestException.invalid("Tối đa 50 thông báo chờ phân tích");
            for (String value : parts) {
                try {
                    if (!value.matches("[1-9][0-9]{0,18}")) throw new NumberFormatException();
                    ids.add(Long.parseLong(value));
                } catch (NumberFormatException invalid) {
                    throw IngestException.invalid("ID thông báo không hợp lệ");
                }
            }
        }
        ObjectNode result = page(developer, limit, null, null, null, null, after);
        // Only refresh specific pending IDs belonging to this Dev; no full inbox or raw-log scan.
        if (!ids.isEmpty()) result.set("updatedNotifications",
                page(developer, 50, null, null, null, null, null, ids).get("notifications"));
        else result.putArray("updatedNotifications");
        return result;
    }

    private ObjectNode page(LlDeveloper developer, int limit, String cursor, Boolean read, String project,
            String environment, Long after) {
        return page(developer, limit, cursor, read, project, environment, after, null);
    }

    private ObjectNode page(LlDeveloper developer, int limit, String cursor, Boolean read, String project,
            String environment, Long after, List<Long> ids) {
        if (limit < 1 || limit > 100) throw IngestException.invalid("limit phải từ 1 đến 100");
        Map<String, Object> args = new LinkedHashMap<>();
        args.put("developer", developer.getId());
        StringBuilder where = new StringBuilder(NotificationDao.OWN);
        if (ids != null) {
            where.append(" and n.id in (:pending)");
            args.put("pending", ids);
        }
        if (after != null) {
            where.append(" and n.id>:after");
            args.put("after", after);
        }
        if (cursor != null && !cursor.isEmpty()) {
            where.append(" and n.id<:before");
            args.put("before", positiveId(cursor));
        }
        if (read != null) where.append(read ? " and n.readDate is not null" : " and n.readDate is null");
        if (project != null && !project.trim().isEmpty()) {
            if (project.length() > 100) throw IngestException.invalid("project quá dài");
            where.append(" and p.codeProject=:project");
            args.put("project", project.trim().toUpperCase(Locale.ROOT).replaceAll("\\s+", " "));
        }
        if (environment != null && !environment.trim().isEmpty()) {
            String env;
            try {
                env = LlErrorLog.normalizeEnvironment(environment);
            } catch (IllegalArgumentException invalid) {
                throw IngestException.invalid("environment không hợp lệ");
            }
            where.append(" and e.environment=:environment");
            args.put("environment", env);
        }
        List<Object[]> rows = dao.findPage(where, args, after, limit);
        ObjectNode response = metadata(developer);
        ArrayNode items = response.putArray("notifications");
        int size = Math.min(limit, rows.size());
        for (int i = 0; i < size; i++) {
            Object[] row = rows.get(i);
            SpikeAlertKey.Info spike = SpikeAlertKey.parse((String) row[12]);
            ReminderKey.Info reminder = ReminderKey.parse((String) row[12]);
            boolean reminderActive = false;
            if (reminder != null) {
                int phase = ((Number) row[14]).intValue();
                Instant since = (Instant) row[15];
                boolean unclaimed = "UNCLAIMED".equals(reminder.reason);
                reminderActive =
                        "CRITICAL".equals(row[8]) && phase == (unclaimed ? 1 : 2) && since != null &&
                                since.toEpochMilli() == reminder.since && (!unclaimed || row[16] == null);
            }
            ObjectNode item = items.addObject();
            item.put("id", String.valueOf(row[0]));
            item.put("incidentId", String.valueOf(row[1]));
            item.put("title", (reminder != null ? ReminderKey.prefix(reminder) :
                    spike == null ? "" : "Tăng đột biến · ") +
                    NotificationText.title(safe(row[6]), safe(row[7]), safe(row[8]), safe(row[10]), row[11] != null));
            item.put("body", safe(row[3]));
            item.put("notificationType", reminder != null ? "REMINDER" : spike == null ? "INCIDENT" : "SPIKE");
            item.put("reminderActive", reminderActive);
            item.put("reminderReason", reminder == null ? "" : reminder.reason);
            item.put("reminderAt", reminder == null ? 0 : reminder.at);
            item.put("reminderSince", reminder == null ? 0 : reminder.since);
            item.put("spikeCount", spike == null ? 0 : spike.count);
            item.put("spikeWindowSeconds", spike == null ? 0 : spike.windowSeconds);
            item.put("spikeAt", spike == null ? 0 : spike.at);
            item.put("assignedDeveloper", safe(row[13]));
            item.put("recipient", developer.getNameDeveloper());
            item.put("recipientId", String.valueOf(developer.getId()));
            item.put("createdAt", row[4] == null ? 0 : ((Instant) row[4]).toEpochMilli());
            item.put("read", row[5] != null);
            if (row[5] == null) item.putNull("readAt");
            else item.put("readAt", ((Instant) row[5]).toEpochMilli());
            item.put("codeAuthor", safe(row[9]));
            item.put("project", safe(row[6]));
            item.put("environment", safe(row[7]));
            item.put("severity", row[8] == null ? "UNKNOWN" : String.valueOf(row[8]));
            item.put("analysisStatus", row[10] == null ? "PENDING" : String.valueOf(row[10]));
            item.put("isRecurring", row[11] != null);
            if (row[11] == null) item.putNull("previousIncidentId");
            else item.put("previousIncidentId", String.valueOf(row[11]));
        }
        if (rows.size() > limit) response.put("nextCursor", String.valueOf(rows.get(size - 1)[0]));
        else response.putNull("nextCursor");
        if (after != null) {
            response.put("nextAfterId", size == 0 ? String.valueOf(after) : String.valueOf(rows.get(size - 1)[0]));
            response.put("hasMore", rows.size() > limit);
        }
        return response;
    }

    @Override
    @Transactional
    public ObjectNode read(LlDeveloper developer, Long id) {
        log.info("MARK_NOTIFICATION_READ developerId={} notificationId={}", developer.getId(), id);
        if (id == null || id <= 0) throw IngestException.invalid("ID thông báo không hợp lệ");
        lockDeveloper(developer);
        Long own = dao.countOwned(developer, id);
        if (own == 0)
            throw new IngestException(HttpStatus.NOT_FOUND, "NOTIFICATION_NOT_FOUND",
                    "Không tìm thấy thông báo của bạn");
        markRead(developer, " and n.ID=:target", id);
        ObjectNode result = metadata(developer);
        result.put("id", String.valueOf(id));
        result.put("read", true);
        return result;
    }

    @Override
    @Transactional
    public ObjectNode readIncident(LlDeveloper developer, Long incidentId) {
        return readIncident(developer, incidentId, null);
    }

    @Override
    @Transactional
    public ObjectNode readIncident(LlDeveloper developer, Long incidentId, Long upToId) {
        if (upToId != null && upToId < 0) throw IngestException.invalid("upToId không hợp lệ");
        log.info("MARK_INCIDENT_NOTIFICATIONS_READ developerId={} logId={}", developer.getId(), incidentId);
        if (incidentId == null || incidentId <= 0) throw IngestException.invalid("ID lỗi không hợp lệ");
        lockDeveloper(developer);
        List<Object[]> incident = dao.findIncident(incidentId);
        if (incident.isEmpty())
            throw new IngestException(HttpStatus.NOT_FOUND, "INCIDENT_NOT_FOUND", "Không tìm thấy lỗi");
        Long count = dao.countIncidentNotices(developer, incidentId);
        if (count == 0) {
            // A newly provisioned Dev can view older incidents that predate their inbox subscription.
            // Reuse the existing personal row as a silent read receipt; never send a historical push.
            Object[] row = incident.get(0);
            Instant now = Instant.now();
            LlNotification notice = new LlNotification();
            notice.setIdDeveloper(developer.getId());
            notice.setIdLog(incidentId);
            notice.setKeyDedupe("analysis:" + incidentId);
            notice.setTitle(
                    NotificationText.title(safe(row[1]), safe(row[2]), safe(row[3]), safe(row[4]), row[5] != null));
            notice.setContent("Bạn đã xem chi tiết sự cố này.");
            notice.setReadDate(now);
            notice.setStatusPush("SKIPPED");
            notice.setCountPush(0);
            notice.setNextPushDate(now);
            dao.saveReadReceipt(notice);
        }
        markRead(developer, " and n.ID_LOG=:target", incidentId, upToId);
        return metadata(developer);
    }

    @Override
    @Transactional
    public ObjectNode readAll(LlDeveloper developer, Long upToId) {
        log.info("MARK_ALL_NOTIFICATIONS_READ developerId={} upToId={}", developer.getId(), upToId);
        if (upToId == null || upToId <= 0)
            throw IngestException.invalid("upToId phải là ID mới nhất từ danh sách thông báo");
        lockDeveloper(developer);
        int updated = markRead(developer, " and n.ID<=:target", upToId);
        ObjectNode result = metadata(developer);
        result.put("updated", updated);
        return result;
    }

    private void lockDeveloper(LlDeveloper developer) {
        // Serialize read updates with account changes.
        LlDeveloper current = developers.lockById(developer.getId()).orElseThrow(DeveloperAuthorizer::unauthorized);
        if (!Integer.valueOf(1).equals(current.getStatus()) ||
                DeveloperAuthorizer.version(current) != DeveloperAuthorizer.version(developer))
            throw DeveloperAuthorizer.unauthorized();
    }

    private int markRead(LlDeveloper developer, String condition, Long target) {
        return markRead(developer, condition, target, null);
    }

    private int markRead(LlDeveloper developer, String condition, Long target, Long boundary) {
        // Preserve the first read time. Do not swallow a spike that arrived after the detail snapshot.
        return dao.markRead(developer, condition, target, boundary);
    }

    private ObjectNode metadata(LlDeveloper developer) {
        ObjectNode result = mapper.createObjectNode();
        result.put("developerId", String.valueOf(developer.getId()));
        Long unread = dao.countUnread(developer);
        Long latest = dao.latestId(developer);
        result.put("unreadCount", unread);
        if (latest == null) result.putNull("latestId");
        else result.put("latestId", String.valueOf(latest));
        return result;
    }

    private static Long positiveId(String value) {
        try {
            Long id = Long.valueOf(value);
            if (id <= 0) throw new NumberFormatException();
            return id;
        } catch (NumberFormatException invalid) {
            throw IngestException.invalid("cursor không hợp lệ");
        }
    }

    private static String safe(Object value) {
        return value == null ? "" : String.valueOf(value);
    }
}
