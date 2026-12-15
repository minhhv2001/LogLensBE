package com.loglens.oracle.dao;

import com.loglens.oracle.entity.LlErrorLog;
import org.springframework.stereotype.Repository;

import javax.persistence.EntityManager;
import java.time.Instant;

/**
 * Truy cập dữ liệu Oracle; dùng transaction của service gọi vào.
 */
@Repository
public class SpikeAlertDao {
    private final EntityManager em;

    public SpikeAlertDao(EntityManager em) {
        this.em = em;
    }

    public Long countOccurrences(LlErrorLog incident, Instant now, long window) {
        return em.createQuery(
                        "select count(r) from LlIngestReceipt r where r.idLog=:log and r.receivedDate>=:start and r.receivedDate<=:now",
                        Long.class).setParameter("log", incident.getId()).setParameter("start", now.minusSeconds(window))
                .setParameter("now", now).getSingleResult();
    }

    public int claimAlert(LlErrorLog incident, Instant now, long cooldown) {
        return em.createQuery(
                        "update LlErrorLog e set e.spikeAlertDate=:now where e.id=:log and (e.spikeAlertDate is null or e.spikeAlertDate<=:cutoff)")
                .setParameter("now", now).setParameter("log", incident.getId())
                .setParameter("cutoff", now.minusSeconds(cooldown)).executeUpdate();
    }
}
