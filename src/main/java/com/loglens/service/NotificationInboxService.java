package com.loglens.service;

import lombok.extern.log4j.Log4j2;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.*;
import com.loglens.exception.IngestException;
import com.loglens.oracle.entity.LlDeveloper;
import com.loglens.oracle.repository.LlDeveloperRepository;

import java.util.*;
import java.time.Instant;
import javax.persistence.EntityManager;
import javax.persistence.TypedQuery;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.*;

@Service
@Log4j2
public class NotificationInboxService {
    private final EntityManager em;
    private final ObjectMapper mapper;
    private final LlDeveloperRepository developers;
    private static final String BASE = " from LlNotification n join LlErrorLog e on e.id=n.idLog left join LlProject p on p.id=e.idProject left join LlAiAnalysis a on a.idLog=e.id left join LlDeveloper author on author.id=e.idCodeAuthor left join LlAnalysisJob j on j.idLog=e.id left join LlDeveloper assignee on assignee.id=e.idAssignedDeveloper";
    private static final String OWN = " where n.idDeveloper=:developer and e.isSimulated=0";

    public NotificationInboxService(EntityManager em, ObjectMapper mapper, LlDeveloperRepository developers) {
        this.em = em;
        this.mapper = mapper;
        this.developers = developers;
    }

    @Transactional(readOnly = true, isolation = Isolation.SERIALIZABLE)
    public ObjectNode list(LlDeveloper developer, int limit, String cursor, Boolean read, String project, String environment) {
        log.info("LIST_NOTIFICATIONS developerId={} limit={}", developer.getId(), limit);
        return page(developer, limit, cursor, read, project, environment, null);
    }

    @Transactional(readOnly = true, isolation = Isolation.SERIALIZABLE)
    public ObjectNode changes(LlDeveloper developer,int limit,Long after){return changes(developer,limit,after,null);}

    @Transactional(readOnly = true, isolation = Isolation.SERIALIZABLE)
    public ObjectNode changes(LlDeveloper developer,int limit,Long after,String pendingIds){
        log.info("NOTIFICATION_CHANGES developerId={} afterId={} limit={}",developer.getId(),after,limit);
        if(after==null||after<0)throw IngestException.invalid("afterId phải từ 0 trở lên");
        List<Long> ids=new ArrayList<>();
        if(pendingIds!=null&&!pendingIds.isEmpty()){
            String[] parts=pendingIds.split(",",-1);if(parts.length>50)throw IngestException.invalid("Tối đa 50 thông báo chờ phân tích");
            for(String value:parts){try{if(!value.matches("[1-9][0-9]{0,18}"))throw new NumberFormatException();ids.add(Long.parseLong(value));}catch(NumberFormatException invalid){throw IngestException.invalid("ID thông báo không hợp lệ");}}
        }
        ObjectNode result=page(developer,limit,null,null,null,null,after);
        // Only refresh specific pending IDs belonging to this Dev; no full inbox or raw-log scan.
        if(!ids.isEmpty())result.set("updatedNotifications",page(developer,50,null,null,null,null,null,ids).get("notifications"));
        else result.putArray("updatedNotifications");
        return result;
    }

    private ObjectNode page(LlDeveloper developer,int limit,String cursor,Boolean read,String project,String environment,Long after){
        return page(developer,limit,cursor,read,project,environment,after,null);
    }
    private ObjectNode page(LlDeveloper developer,int limit,String cursor,Boolean read,String project,String environment,Long after,List<Long> ids){
        if (limit < 1 || limit > 100) throw IngestException.invalid("limit phải từ 1 đến 100");
        Map<String, Object> args = new LinkedHashMap<>();
        args.put("developer", developer.getId());
        StringBuilder where = new StringBuilder(OWN);
        if(ids!=null){where.append(" and n.id in (:pending)");args.put("pending",ids);}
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
                env = com.loglens.oracle.entity.LlErrorLog.normalizeEnvironment(environment);
            } catch (IllegalArgumentException invalid) {
                throw IngestException.invalid("environment không hợp lệ");
            }
            where.append(" and e.environment=:environment");
            args.put("environment", env);
        }
        TypedQuery<Object[]> query = em.createQuery("select n.id,n.idLog,n.title,substring(n.content,1,2000),n.createdDate,n.readDate,p.codeProject,e.environment,a.severity,coalesce(author.nameDeveloper,e.nameCodeAuthor),j.status,e.idPreviousLog,n.keyDedupe,assignee.nameDeveloper,e.status,coalesce(e.statusChangedDate,e.receivedDate,e.createdDate),e.idAssignedDeveloper" + BASE + where + (after == null ? " order by n.id desc" : " order by n.id asc"), Object[].class);
        args.forEach(query::setParameter);
        List<Object[]> rows = query.setMaxResults(limit + 1).getResultList();
        ObjectNode response = metadata(developer);
        ArrayNode items = response.putArray("notifications");
        int size = Math.min(limit, rows.size());
        for (int i = 0; i < size; i++) {
            Object[] row = rows.get(i);
            com.loglens.util.SpikeAlertKey.Info spike=com.loglens.util.SpikeAlertKey.parse((String)row[12]);
            com.loglens.util.ReminderKey.Info reminder=com.loglens.util.ReminderKey.parse((String)row[12]);
            boolean reminderActive=false;
            if(reminder!=null){int phase=((Number)row[14]).intValue();Instant since=(Instant)row[15];boolean unclaimed="UNCLAIMED".equals(reminder.reason);reminderActive=phase==(unclaimed?1:2)&&since!=null&&since.toEpochMilli()==reminder.since&&(!unclaimed||row[16]==null&&"CRITICAL".equals(row[8]));}
            ObjectNode item = items.addObject();
            item.put("id", String.valueOf(row[0]));
            item.put("incidentId", String.valueOf(row[1]));
            item.put("title", (reminder!=null?com.loglens.util.ReminderKey.prefix(reminder):spike==null?"":"Tăng đột biến · ")+NotificationText.title(safe(row[6]),safe(row[7]),safe(row[8]),safe(row[10]),row[11]!=null));
            item.put("body", safe(row[3]));
            item.put("notificationType",reminder!=null?"REMINDER":spike==null?"INCIDENT":"SPIKE");
            item.put("reminderActive",reminderActive);
            item.put("reminderReason",reminder==null?"":reminder.reason);item.put("reminderAt",reminder==null?0:reminder.at);item.put("reminderSince",reminder==null?0:reminder.since);
            item.put("spikeCount",spike==null?0:spike.count);item.put("spikeWindowSeconds",spike==null?0:spike.windowSeconds);item.put("spikeAt",spike==null?0:spike.at);
            item.put("assignedDeveloper",safe(row[13]));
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
            item.put("analysisStatus",row[10]==null?"PENDING":String.valueOf(row[10]));
            item.put("isRecurring",row[11]!=null);if(row[11]==null)item.putNull("previousIncidentId");else item.put("previousIncidentId",String.valueOf(row[11]));
        }
        if (rows.size() > limit) response.put("nextCursor", String.valueOf(rows.get(size - 1)[0]));
        else response.putNull("nextCursor");
        if (after != null) {
            response.put("nextAfterId", size == 0 ? String.valueOf(after) : String.valueOf(rows.get(size - 1)[0]));
            response.put("hasMore", rows.size() > limit);
        }
        return response;
    }

    @Transactional
    public ObjectNode read(LlDeveloper developer, Long id) {
        log.info("MARK_NOTIFICATION_READ developerId={} notificationId={}", developer.getId(), id);
        if (id == null || id <= 0) throw IngestException.invalid("ID thông báo không hợp lệ");
        lockDeveloper(developer);
        Long own = em.createQuery("select count(n.id)" + BASE + OWN + " and n.id=:id", Long.class).setParameter("developer", developer.getId()).setParameter("id", id).getSingleResult();
        if (own == 0)
            throw new IngestException(HttpStatus.NOT_FOUND, "NOTIFICATION_NOT_FOUND", "Không tìm thấy thông báo của bạn");
        markRead(developer, " and n.ID=:target", id);
        ObjectNode result = metadata(developer);
        result.put("id", String.valueOf(id));
        result.put("read", true);
        return result;
    }

    @Transactional
    public ObjectNode readIncident(LlDeveloper developer,Long incidentId){return readIncident(developer,incidentId,null);}

    @Transactional
    public ObjectNode readIncident(LlDeveloper developer, Long incidentId,Long upToId) {
        if(upToId!=null&&upToId<0)throw IngestException.invalid("upToId không hợp lệ");
        log.info("MARK_INCIDENT_NOTIFICATIONS_READ developerId={} logId={}", developer.getId(), incidentId);
        if (incidentId == null || incidentId <= 0) throw IngestException.invalid("ID lỗi không hợp lệ");
        lockDeveloper(developer);
        List<Object[]> incident=em.createQuery("select e.id,p.codeProject,e.environment,a.severity,j.status,e.idPreviousLog from LlErrorLog e left join LlProject p on p.id=e.idProject left join LlAiAnalysis a on a.idLog=e.id left join LlAnalysisJob j on j.idLog=e.id where e.id=:id and e.isSimulated=0",Object[].class).setParameter("id",incidentId).setMaxResults(1).getResultList();
        if(incident.isEmpty())throw new IngestException(HttpStatus.NOT_FOUND,"INCIDENT_NOT_FOUND","Không tìm thấy lỗi");
        Long count=em.createQuery("select count(n.id) from LlNotification n where n.idDeveloper=:developer and n.idLog=:log",Long.class).setParameter("developer",developer.getId()).setParameter("log",incidentId).getSingleResult();
        if(count==0){
            // A newly provisioned Dev can view older incidents that predate their inbox subscription.
            // Reuse the existing personal row as a silent read receipt; never send a historical push.
            Object[] row=incident.get(0);Instant now=Instant.now();
            com.loglens.oracle.entity.LlNotification notice=new com.loglens.oracle.entity.LlNotification();
            notice.setIdDeveloper(developer.getId());notice.setIdLog(incidentId);notice.setKeyDedupe("analysis:"+incidentId);
            notice.setTitle(NotificationText.title(safe(row[1]),safe(row[2]),safe(row[3]),safe(row[4]),row[5]!=null));notice.setContent("Bạn đã xem chi tiết sự cố này.");
            notice.setReadDate(now);notice.setStatusPush("SKIPPED");notice.setCountPush(0);notice.setNextPushDate(now);em.persist(notice);em.flush();
        }
        markRead(developer, " and n.ID_LOG=:target", incidentId,upToId);
        return metadata(developer);
    }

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
        if (!Integer.valueOf(1).equals(current.getStatus()) || DeveloperAuthorizer.version(current) != DeveloperAuthorizer.version(developer))
            throw DeveloperAuthorizer.unauthorized();
    }

    private int markRead(LlDeveloper developer,String condition,Long target){return markRead(developer,condition,target,null);}
    private int markRead(LlDeveloper developer,String condition,Long target,Long boundary){
        // Preserve the first read time. Do not swallow a spike that arrived after the detail snapshot.
        javax.persistence.Query query=em.createNativeQuery("update LL_NOTIFICATION n set n.READ_DATE=:now,n.MODIFIED_DATE=:now where n.ID_DEVELOPER=:developer and n.READ_DATE is null"+condition+(boundary==null?"":" and n.ID<=:boundary")+" and exists (select 1 from LL_ERROR_LOG e where e.ID=n.ID_LOG and e.IS_SIMULATED=0)")
            .setParameter("now",java.sql.Timestamp.from(Instant.now()),javax.persistence.TemporalType.TIMESTAMP).setParameter("developer",developer.getId()).setParameter("target",target);
        if(boundary!=null)query.setParameter("boundary",boundary);return query.executeUpdate();
    }

    private ObjectNode metadata(LlDeveloper developer) {
        ObjectNode result = mapper.createObjectNode();
        result.put("developerId", String.valueOf(developer.getId()));
        Long unread = em.createQuery("select count(n.id)" + BASE + OWN + " and n.readDate is null", Long.class).setParameter("developer", developer.getId()).getSingleResult();
        Long latest = em.createQuery("select max(n.id)" + BASE + OWN, Long.class).setParameter("developer", developer.getId()).getSingleResult();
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
