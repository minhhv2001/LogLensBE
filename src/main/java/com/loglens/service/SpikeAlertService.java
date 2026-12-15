package com.loglens.service;

import com.loglens.oracle.entity.LlErrorLog;
import javax.persistence.EntityManager;
import java.time.Instant;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.*;
import lombok.extern.log4j.Log4j2;

/** Runs in the ingest transaction after a unique event receipt was inserted. Project locking serializes instances. */
@Service @Log4j2
public class SpikeAlertService {
    private final EntityManager em;private final IncidentNotificationPublisher publisher;
    @Value("${loglens.spike.threshold:100}") private long configuredThreshold=100;
    @Value("${loglens.spike.window-seconds:300}") private int configuredWindow=300;
    @Value("${loglens.spike.cooldown-seconds:300}") private int configuredCooldown=300;
    public SpikeAlertService(EntityManager em,IncidentNotificationPublisher publisher){this.em=em;this.publisher=publisher;}
    @Transactional(propagation=Propagation.MANDATORY)
    public void occurrence(LlErrorLog incident,String project,Instant now){
        long threshold=Math.max(2,configuredThreshold);int window=Math.max(1,Math.min(86400,configuredWindow)),cooldown=Math.max(window,configuredCooldown);
        if(incident.getOccurrenceCount()<threshold||incident.getSpikeAlertDate()!=null&&incident.getSpikeAlertDate().isAfter(now.minusSeconds(cooldown)))return;
        Long count=em.createQuery("select count(r) from LlIngestReceipt r where r.idLog=:log and r.receivedDate>=:start and r.receivedDate<=:now",Long.class).setParameter("log",incident.getId()).setParameter("start",now.minusSeconds(window)).setParameter("now",now).getSingleResult();
        if(count<threshold)return;
        int claimed=em.createQuery("update LlErrorLog e set e.spikeAlertDate=:now where e.id=:log and (e.spikeAlertDate is null or e.spikeAlertDate<=:cutoff)").setParameter("now",now).setParameter("log",incident.getId()).setParameter("cutoff",now.minusSeconds(cooldown)).executeUpdate();
        if(claimed!=1)return;
        incident.setSpikeAlertDate(now);publisher.spike(incident.getId(),project,count,window,now);
        log.warn("ERROR_SPIKE logId={} uniqueEvents={} windowSeconds={} cooldownSeconds={}",incident.getId(),count,window,cooldown);
    }
}
