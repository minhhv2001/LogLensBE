package com.loglens.oracle.dao;

import org.springframework.stereotype.Repository;

import javax.persistence.EntityManager;
import javax.persistence.TypedQuery;
import java.util.List;

@Repository
public class ProjectDao {
    private final EntityManager em;

    public ProjectDao(EntityManager em) {
        this.em = em;
    }

    public List<Object[]> findPage(int limit, Long cursor) {
        TypedQuery<Object[]> query = em.createQuery(
                "select p.id,p.codeProject,p.environment,p.nameProject from LlProject p" +
                        (cursor == null ? "" : " where p.id>:after") + " order by p.id asc", Object[].class);
        if (cursor != null) query.setParameter("after", cursor);
        return query.setMaxResults(limit + 1).getResultList();
    }
}
