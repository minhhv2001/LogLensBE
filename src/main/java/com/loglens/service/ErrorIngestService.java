package com.loglens.service;

import lombok.extern.log4j.Log4j2;


import com.loglens.dto.*;
import com.loglens.exception.IngestException;
import com.loglens.oracle.entity.*;
import com.loglens.oracle.repository.*;
import com.loglens.util.ErrorFingerprint;

import java.time.*;
import java.time.temporal.ChronoUnit;
import java.util.*;
import javax.persistence.*;

import org.springframework.beans.factory.annotation.*;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.*;
import org.springframework.transaction.support.TransactionTemplate;

@Service
@Log4j2
public class ErrorIngestService {
    private final LlProjectRepository projects;
    private final LlErrorLogRepository errors;
    private final LlAnalysisJobRepository jobs;
    private final ErrorPayloadNormalizer normalizer;
    private final TransactionTemplate transaction;
    @Autowired
    private LlIngestReceiptRepository receipts;
    @Autowired
    private IncidentNotificationPublisher notificationPublisher;
    @Autowired
    private SpikeAlertService spikeAlerts;
    @PersistenceContext
    private EntityManager em;
    @Value("${loglens.ingest.dedupe-window-seconds:86400}")
    private long windowSeconds = 86400;
    @Value("${loglens.dashboard.time-zone:Asia/Ho_Chi_Minh}")
    private String timeZone = "Asia/Ho_Chi_Minh";
    @Value("${loglens.ingest.max-per-second:20}")
    private int maxPerSecond = 20;
    @Value("${loglens.ingest.burst:40}")
    private int burst = 40;
    private final IngestFloodGuard flood = new IngestFloodGuard();
    private static final String SMALL = "select e.id,e.codeEvent,e.environment,e.occurredDate,e.receivedDate,e.status,e.occurrenceCount,e.lastOccurredDate,e.lastReceivedDate,e.keyHash,e.idPreviousLog,e.spikeAlertDate";

    public ErrorIngestService(LlProjectRepository projects, LlErrorLogRepository errors, LlAnalysisJobRepository jobs, ErrorPayloadNormalizer normalizer, PlatformTransactionManager manager) {
        this.projects = projects;
        this.errors = errors;
        this.jobs = jobs;
        this.normalizer = normalizer;
        transaction = new TransactionTemplate(manager);
        transaction.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
    }

    public ErrorIngestResponse accept(ErrorIngestRequest request) {
        log.info("RECEIVE_LOG_START");
        flood.acquire(request.getProject().trim().toUpperCase(Locale.ROOT), maxPerSecond, burst);
        ErrorPayloadNormalizer.Normalized input = normalizer.normalize(request);
        String fingerprint = ErrorFingerprint.of(input.project, input.log);
        String period = YearMonth.from(input.log.getOccurredDate().atZone(ZoneId.of(timeZone))).toString();
        ErrorIngestResponse result = transaction.execute(status -> acceptLocked(input, fingerprint, period));
        log.info("LOG_ACCEPTED logId={} jobId={} project={} environment={} duplicate={} aggregated={} occurrences={}", result.getLogId(), result.getAnalysisJobId(), result.getProject(), result.getEnvironment(), result.isDuplicate(), result.isAggregated(), result.getOccurrences());
        return result;
    }

    private ErrorIngestResponse acceptLocked(ErrorPayloadNormalizer.Normalized input, String fingerprint, String period) {
        // All app instances lock the same project row; simultaneous first events cannot create two groups or count retries twice.
        LlProject project = projects.lockByCodeProject(input.project, input.log.getEnvironment()).orElseThrow(() -> new IngestException(HttpStatus.NOT_FOUND, "PROJECT_NOT_FOUND", "Dự án và môi trường chưa được khai báo trong LogLens"));
        LlErrorLog incoming = input.log;
        Optional<LlIngestReceipt> receipt = receipts.findByIdProjectAndCodeEvent(project.getId(), incoming.getCodeEvent());
        if (receipt.isPresent()) {
            LlIngestReceipt r = receipt.get();
            checkHash(incoming.getKeyHash(), r.getKeyHash());
            LlErrorLog group = summary(r.getIdLog());
            return response(group, input.project, true, !incoming.getCodeEvent().equals(group.getCodeEvent()), r.getCodeEvent(), r.getOccurredDate(), r.getReceivedDate());
        }
        // First events stored before the receipt schema keep the original exact-payload retry guarantee.
        List<Object[]> legacy = em.createQuery(SMALL + " from LlErrorLog e where e.idProject=:project and e.codeEvent=:event", Object[].class)
                .setParameter("project", project.getId()).setParameter("event", incoming.getCodeEvent()).setMaxResults(1).getResultList();
        if (!legacy.isEmpty()) {
            LlErrorLog group = partial(legacy.get(0));
            checkHash(incoming.getKeyHash(), group.getKeyHash());
            saveReceipt(project.getId(), incoming, group.getId(), group.getReceivedDate());
            return response(group, input.project, true, false, incoming.getCodeEvent(), incoming.getOccurredDate(), group.getReceivedDate());
        }
        if (!Integer.valueOf(1).equals(project.getStatus()))
            throw new IngestException(HttpStatus.CONFLICT, "PROJECT_INACTIVE", "Dự án đã ngừng nhận log");
        Instant now = Instant.now().truncatedTo(ChronoUnit.MICROS), until = now.plusSeconds(Math.max(60, Math.min(604800, windowSeconds)));
        List<Object[]> matches = em.createQuery(SMALL + " from LlErrorLog e where e.idProject=:project and e.fingerprint=:fingerprint and e.dedupePeriod=:period"
                        + " and e.isSimulated=0 and e.status in (1,2) and e.dedupeUntilDate>=:now order by e.lastReceivedDate desc,e.id desc", Object[].class)
                .setParameter("project", project.getId()).setParameter("fingerprint", fingerprint).setParameter("period", period).setParameter("now", now).setMaxResults(1).getResultList();
        if (!matches.isEmpty()) {
            LlErrorLog group = partial(matches.get(0));
            long count = group.getOccurrenceCount();
            if (count < 1 || count == Long.MAX_VALUE)
                throw new IngestException(HttpStatus.SERVICE_UNAVAILABLE, "OCCURRENCE_LIMIT", "Bộ đếm sự cố đã đạt giới hạn lưu trữ");
            Instant last = group.getLastOccurredDate() == null ? group.getOccurredDate() : group.getLastOccurredDate();
            if (last == null || incoming.getOccurredDate().isAfter(last)) last = incoming.getOccurredDate();
            int aggregated=em.createQuery("update LlErrorLog e set e.occurrenceCount=e.occurrenceCount+1,e.lastOccurredDate=:occurred,e.lastReceivedDate=:now,e.dedupeUntilDate=:until,"
                            + "e.modifiedDate=:now,e.modifiedEpochMs=case when e.modifiedEpochMs>=:epoch then e.modifiedEpochMs+1 else :epoch end,e.versionNo=e.versionNo+1 where e.id=:id and e.status in (1,2)")
                    .setParameter("occurred", last).setParameter("now", now).setParameter("until", until).setParameter("epoch", now.toEpochMilli()).setParameter("id", group.getId()).executeUpdate();
            if(aggregated==1){
                group.setOccurrenceCount(count + 1);
                group.setLastOccurredDate(last);
                group.setLastReceivedDate(now);
                saveReceipt(project.getId(), incoming, group.getId(), now);
                spikeAlerts.occurrence(group,input.project,now);
                return response(group, input.project, false, true, incoming.getCodeEvent(), incoming.getOccurredDate(), now);
            }
        }
        incoming.setIdProject(project.getId());
        incoming.setIdPreviousLog(previousResolved(project.getId(),incoming,fingerprint));
        incoming.setReceivedDate(now);
        incoming.setFingerprint(fingerprint);
        incoming.setDedupePeriod(period);
        incoming.setDedupeUntilDate(until);
        incoming.setOccurrenceCount(1L);
        incoming.setLastOccurredDate(incoming.getOccurredDate());
        incoming.setLastReceivedDate(now);
        LlErrorLog stored = errors.saveAndFlush(incoming);
        LlAnalysisJob job = new LlAnalysisJob();
        job.setIdLog(stored.getId());
        job.setStatus(LlAnalysisJob.PENDING);
        job.setReadyDate(now);
        job.setCountAttempt(0);
        job.setMaxAttempt(5);
        job = jobs.saveAndFlush(job);
        saveReceipt(project.getId(), incoming, stored.getId(), now);
        notificationPublisher.publish(stored, input.project, null, now);
        return new ErrorIngestResponse(stored, job, input.project, false, false, incoming.getCodeEvent(), incoming.getOccurredDate(), now);
    }

    private Long previousResolved(Long project,LlErrorLog incoming,String fingerprint){
        String root=incoming.getTypeRootException()==null?incoming.getTypeException():incoming.getTypeRootException();
        boolean located=incoming.getNameClass()!=null&&!incoming.getNameClass().isEmpty()&&incoming.getNameMethod()!=null&&!incoming.getNameMethod().isEmpty()&&root!=null&&!root.isEmpty()&&specificLocation(incoming);
        String same="e.fingerprint=:fingerprint";
        // Source function + exception + class + method survive line shifts and release changes.
        // Unknown stack formats use only the conservative full fingerprint.
        if(located)same+=" or (e.nameClass=:className and e.nameMethod=:methodName and coalesce(e.typeRootException,e.typeException)=:rootType and "+(incoming.getNameFunction()==null?"e.nameFunction is null":"e.nameFunction=:functionName")+")";
        TypedQuery<Long> query=em.createQuery("select e.id from LlErrorLog e where e.idProject=:project and e.environment=:environment and e.status=3 and e.isSimulated=0 and coalesce(e.resolvedDate,e.modifiedDate)<=:occurred and ("+same+") order by coalesce(e.resolvedDate,e.modifiedDate) desc,e.id desc",Long.class)
            .setParameter("project",project).setParameter("environment",incoming.getEnvironment()).setParameter("occurred",incoming.getOccurredDate()).setParameter("fingerprint",fingerprint);
        if(located){query.setParameter("className",incoming.getNameClass()).setParameter("methodName",incoming.getNameMethod()).setParameter("rootType",root);if(incoming.getNameFunction()!=null)query.setParameter("functionName",incoming.getNameFunction());}
        List<Long> previous=query.setMaxResults(1).getResultList();return previous.isEmpty()?null:previous.get(0);
    }

    private boolean specificLocation(LlErrorLog log){
        if(log.getNameFunction()!=null&&!log.getNameFunction().isEmpty())return true;
        for(String prefix:new String[]{"java.","javax.","jakarta.","jdk.","sun.","org.springframework.","org.hibernate.","org.apache.","com.zaxxer.","oracle."})if(log.getNameClass().startsWith(prefix))return false;
        return true;
    }

    private void saveReceipt(Long project, LlErrorLog input, Long id, Instant received) {
        LlIngestReceipt r = new LlIngestReceipt();
        r.setIdProject(project);
        r.setCodeEvent(input.getCodeEvent());
        r.setIdLog(id);
        r.setKeyHash(input.getKeyHash());
        r.setOccurredDate(input.getOccurredDate());
        r.setReceivedDate(received);
        receipts.saveAndFlush(r);
    }

    private ErrorIngestResponse response(LlErrorLog group, String project, boolean replay, boolean aggregated, String event, Instant occurred, Instant received) {
        LlAnalysisJob job = jobs.findByIdLog(group.getId()).orElseThrow(() -> new IngestException(HttpStatus.SERVICE_UNAVAILABLE, "INGEST_STATE_INCOMPLETE", "Sự cố đã nhận nhưng thiếu hàng chờ; cần kiểm tra trạng thái lưu trữ"));
        return new ErrorIngestResponse(group, job, project, replay, aggregated, event, occurred, received);
    }

    private LlErrorLog summary(Long id) {
        List<Object[]> rows = em.createQuery(SMALL + " from LlErrorLog e where e.id=:id", Object[].class).setParameter("id", id).setMaxResults(1).getResultList();
        if (rows.isEmpty())
            throw new IngestException(HttpStatus.SERVICE_UNAVAILABLE, "RECEIPT_LOG_MISSING", "Biên nhận bị thiếu sự cố liên quan; cần kiểm tra dữ liệu");
        return partial(rows.get(0));
    }

    private LlErrorLog partial(Object[] row) {
        LlErrorLog e = new LlErrorLog();
        e.setId((Long) row[0]);
        e.setCodeEvent((String) row[1]);
        e.setEnvironment((String) row[2]);
        e.setOccurredDate((Instant) row[3]);
        e.setReceivedDate((Instant) row[4]);
        e.setStatus((Integer) row[5]);
        e.setOccurrenceCount(row[6] == null ? 1 : ((Number) row[6]).longValue());
        e.setLastOccurredDate((Instant) row[7]);
        e.setLastReceivedDate((Instant) row[8]);
        e.setKeyHash((String) row[9]);
        if(row.length>10)e.setIdPreviousLog((Long)row[10]);
        if(row.length>11)e.setSpikeAlertDate((Instant)row[11]);
        return e;
    }

    private void checkHash(String incoming, String stored) {
        if (!incoming.equals(stored))
            throw new IngestException(HttpStatus.CONFLICT, "EVENT_CONTENT_CONFLICT", "eventId đã tồn tại nhưng nội dung khác. Không ghi đè log đã nhận.");
    }
}
