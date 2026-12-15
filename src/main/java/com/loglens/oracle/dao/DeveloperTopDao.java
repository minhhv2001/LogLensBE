package com.loglens.oracle.dao;

import org.springframework.dao.DataRetrievalFailureException;
import org.springframework.stereotype.Repository;

import javax.persistence.EntityManager;
import javax.persistence.TypedQuery;
import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

@Repository
public class DeveloperTopDao {
    private final EntityManager em;

    public DeveloperTopDao(EntityManager em) {
        this.em = em;
    }

    public List<Object[]> catalog() {
        // Projection excludes password, tokens, OTP and avatar CLOBs.
        List<Object[]> rows = em.createQuery(
                "select d.id,d.codeDeveloper,d.username,d.nameDeveloper,d.email,d.status,d.gitEmails from LlDeveloper d",
                Object[].class).setMaxResults(10001).getResultList();
        if (rows.size() > 10000) throw new DataRetrievalFailureException("DEVELOPER_TOP_CATALOG_LIMIT");
        return rows;
    }

    public List<Object[]> counts(Instant from, Instant until, String project, String environment) {
        // Receipts count each accepted source event once, including repeats across day boundaries.
        // Old groups without receipts fall back to the original group's date and occurrence count.
        String time = "coalesce(r.occurredDate,r.receivedDate,e.occurredDate,e.receivedDate)";
        String hql =
                "select e.idCodeAuthor,e.nameCodeAuthor,count(distinct e.id),sum(case when r.idLog is null then e.occurrenceCount else 1 end),max(" +
                        time + "),count(distinct case when r.idLog is null then e.id else null end)"
                        +
                        " from LlErrorLog e left join LlIngestReceipt r on r.idLog=e.id left join LlProject p on p.id=e.idProject"
                        + " where e.isSimulated=0 and " + time + ">=:fromDate and " + time + "<:untilDate"
                        + (project == null ? "" : " and p.codeProject=:project") +
                        (environment == null ? "" : " and e.environment=:environment")
                        + " group by e.idCodeAuthor,e.nameCodeAuthor";
        TypedQuery<Object[]> query = em.createQuery(hql, Object[].class).setParameter("fromDate", from)
                .setParameter("untilDate", until);
        if (project != null) query.setParameter("project", project);
        if (environment != null) query.setParameter("environment", environment);
        List<Object[]> rows = query.setMaxResults(20001).getResultList();
        if (rows.size() > 20000) throw new DataRetrievalFailureException("DEVELOPER_TOP_AUTHOR_LIMIT");
        return rows;
    }

    public Map<Long, String> avatars(List<Long> ids) {
        Map<Long, String> images = new HashMap<>();
        if (ids.isEmpty()) return images;
        for (Object[] row : em.createQuery("select d.id,d.avatarImage from LlDeveloper d where d.id in :ids",
                Object[].class).setParameter("ids", ids).getResultList()) {
            String image = row[1] == null ? "" : String.valueOf(row[1]);
            if (image.length() <= 140000 && image.startsWith("data:image/jpeg;base64,"))
                images.put((Long) row[0], image);
        }
        return images;
    }
}
