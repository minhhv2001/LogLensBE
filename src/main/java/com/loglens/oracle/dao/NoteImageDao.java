package com.loglens.oracle.dao;

import org.springframework.stereotype.Repository;

import javax.persistence.EntityManager;
import java.util.List;

/**
 * Truy cập dữ liệu Oracle; dùng transaction của service gọi vào.
 */
@Repository
public class NoteImageDao {
    private final EntityManager em;

    public NoteImageDao(EntityManager em) {
        this.em = em;
    }

    public List<String> findMetadata(Long incident) {
        return em.createQuery("select e.noteImages from LlErrorLog e where e.id=:id and e.isSimulated=0", String.class)
                .setParameter("id", incident).setMaxResults(1).getResultList();
    }
}
