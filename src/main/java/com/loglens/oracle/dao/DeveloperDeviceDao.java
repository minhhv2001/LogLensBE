package com.loglens.oracle.dao;

import com.loglens.oracle.entity.LlDeveloper;
import org.springframework.stereotype.Repository;

import javax.persistence.EntityManager;
import javax.persistence.LockModeType;

/**
 * Truy cập dữ liệu Oracle; dùng transaction của service gọi vào.
 */
@Repository
public class DeveloperDeviceDao {
    private final EntityManager em;

    public DeveloperDeviceDao(EntityManager em) {
        this.em = em;
    }

    public LlDeveloper lock(Long id) {
        return em.find(LlDeveloper.class, id, LockModeType.PESSIMISTIC_WRITE);
    }

    public void refresh(LlDeveloper developer) {
        em.refresh(developer, LockModeType.PESSIMISTIC_WRITE);
    }

    public void flush() {
        em.flush();
    }
}
