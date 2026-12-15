package com.loglens.oracle.dao;

import com.loglens.service.statistics.model.response.StatisticsResponse.ErrorType;
import com.loglens.service.statistics.model.response.StatisticsResponse.FrequentError;
import com.loglens.service.statistics.model.response.StatisticsResponse.Monthly;
import com.loglens.service.statistics.model.response.StatisticsResponse.ProjectRank;
import org.springframework.dao.DataRetrievalFailureException;
import org.springframework.stereotype.Repository;

import javax.persistence.EntityManager;
import javax.persistence.Query;
import javax.persistence.TypedQuery;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.StringJoiner;

/**
 * Aggregates event records, not full exception CLOBs. A repeat is the same project/environment/type/code location.
 */
@Repository
public class StatisticsDao {
    public static final String TYPE = "coalesce(trim(e.typeRootException),trim(e.typeException),'UNKNOWN')";
    private static final String TIME = "coalesce(e.lastOccurredDate,e.occurredDate,e.receivedDate)";
    private static final String BASE = " from LlErrorLog e left join LlProject p on p.id=e.idProject";
    private final EntityManager em;

    public StatisticsDao(EntityManager em) {
        this.em = em;
    }

    private String where(String project, String environment, String type) {
        return " where e.isSimulated=0 and " + TIME + ">=:fromDate and " + TIME + "<:untilDate"
                + (project == null ? "" : " and p.codeProject=:project") +
                (environment == null ? "" : " and e.environment=:environment") +
                (type == null ? "" : " and " + TYPE + "=:exceptionType");
    }

    private <Q extends Query> Q bind(Q query, String project, String environment, String type, Instant from,
            Instant until) {
        query.setParameter("fromDate", from);
        query.setParameter("untilDate", until);
        if (project != null) query.setParameter("project", project);
        if (environment != null) query.setParameter("environment", environment);
        if (type != null) query.setParameter("exceptionType", type);
        return query;
    }

    public long[] totals(String project, String environment, String type, Instant from, Instant until) {
        Object[] row = bind(em.createQuery("select sum(e.occurrenceCount),count(distinct " + TYPE +
                        "),count(distinct coalesce(p.codeProject,concat('PROJECT#',str(e.idProject))))" + BASE +
                        where(project, environment, type), Object[].class), project, environment, type, from,
                until).getSingleResult();
        return new long[]{number(row[0]), number(row[1]), number(row[2])};
    }

    public List<Monthly> monthly(String project, String environment, String type, Instant[] edges, int year) {
        StringJoiner select = new StringJoiner(",", "select ", "");
        for (int n = 0; n < 12; n++)
            select.add("sum(case when " + TIME + ">=:m" + n + " and " + TIME + "<:m" + (n + 1) +
                    " then e.occurrenceCount else 0 end)");
        TypedQuery<Object[]> query = bind(
                em.createQuery(select + BASE + where(project, environment, type), Object[].class), project, environment,
                type, edges[0], edges[12]);
        for (int n = 0; n < 13; n++) query.setParameter("m" + n, edges[n]);
        Object[] counts = query.getSingleResult();
        List<Monthly> result = new ArrayList<>();
        for (int n = 0; n < 12; n++)
            result.add(new Monthly(n + 1, String.format(Locale.ROOT, "%02d/%04d", n + 1, year), number(counts[n])));
        return result;
    }

    public List<ErrorType> types(String project, String environment, String type, Instant from, Instant until,
            long total) {
        TypedQuery<Object[]> query = bind(em.createQuery(
                        "select " + TYPE + ",sum(e.occurrenceCount)" + BASE + where(project, environment, type) + " group by " +
                                TYPE + " order by sum(e.occurrenceCount) desc," + TYPE + " asc", Object[].class), project,
                environment, type, from, until);
        List<ErrorType> result = new ArrayList<>();
        long shown = 0;
        for (Object[] row : query.setMaxResults(20).getResultList()) {
            long count = number(row[1]);
            shown += count;
            result.add(new ErrorType(String.valueOf(row[0]), count, false));
        }
        if (shown > total) throw new DataRetrievalFailureException("STATISTICS_TYPE_TOTAL_INCONSISTENT");
        if (shown < total) result.add(new ErrorType("Các loại khác", total - shown, true));
        return result;
    }

    public List<ProjectRank> projects(String project, String environment, String type, Instant from, Instant until,
            String order, long total) {
        List<Object[]> counts = bind(em.createQuery(
                        "select e.idProject,p.codeProject,sum(e.occurrenceCount)" + BASE + where(project, environment, type) +
                                " group by e.idProject,p.codeProject", Object[].class), project, environment, type, from,
                until).setMaxResults(1001).getResultList();
        TypedQuery<Object[]> catalog = em.createQuery("select p.id,p.codeProject from LlProject p" +
                ((project == null && environment == null) ? "" :
                        " where 1=1" + (project == null ? "" : " and p.codeProject=:project") +
                                (environment == null ? "" : " and p.environment=:environment")), Object[].class);
        if (project != null) catalog.setParameter("project", project);
        if (environment != null) catalog.setParameter("environment", environment);
        List<Object[]> registered = catalog.setMaxResults(1001).getResultList();
        if (counts.size() > 1000 || registered.size() > 1000)
            throw new DataRetrievalFailureException("STATISTICS_PROJECT_LIMIT_EXCEEDED");
        Map<Long, ProjectRank> values = new LinkedHashMap<>();
        for (Object[] row : registered)
            values.put((Long) row[0], new ProjectRank(String.valueOf(row[1]), (Long) row[0], 0, false));
        long sum = 0;
        for (Object[] row : counts) {
            long count = number(row[2]);
            sum += count;
            values.put((Long) row[0],
                    new ProjectRank(row[1] == null ? "Dự án #" + row[0] : String.valueOf(row[1]), (Long) row[0], count,
                            false));
        }
        if (sum != total) throw new DataRetrievalFailureException("STATISTICS_PROJECT_TOTAL_INCONSISTENT");
        Map<String, ProjectRank> grouped = new LinkedHashMap<>();
        for (ProjectRank value : values.values()) {
            ProjectRank old = grouped.get(value.getProject());
            grouped.put(value.getProject(),
                    new ProjectRank(value.getProject(), null, value.getCount() + (old == null ? 0 : old.getCount()),
                            false));
        }
        List<ProjectRank> result = new ArrayList<>(grouped.values());
        Comparator<ProjectRank> comparator = Comparator.comparingLong(ProjectRank::getCount);
        if ("DESC".equals(order)) comparator = comparator.reversed();
        result.sort(comparator.thenComparing(ProjectRank::getProject));
        if (result.size() > 50) {
            long rest = 0;
            for (int n = 50; n < result.size(); n++) rest += result.get(n).getCount();
            result = new ArrayList<>(result.subList(0, 50));
            result.add(new ProjectRank("Các dự án khác", null, rest, true));
        }
        return result;
    }

    public List<FrequentError> frequent(String project, String environment, String type, Instant from, Instant until) {
        String group =
                "e.idProject,p.codeProject,e.environment," + TYPE + ",e.nameClass,e.nameMethod,e.nameFile,e.lineNumber";
        String select = "select max(e.id),p.codeProject,e.environment," + TYPE +
                ",e.nameClass,e.nameMethod,e.nameFile,e.lineNumber,sum(e.occurrenceCount),max(" + TIME +
                "),e.idProject";
        TypedQuery<Object[]> query = bind(em.createQuery(
                select + BASE + where(project, environment, type) + " group by " + group +
                        " having sum(e.occurrenceCount)>1 order by sum(e.occurrenceCount) desc,max(" + TIME +
                        ") desc,max(e.id) desc", Object[].class), project, environment, type, from, until);
        List<FrequentError> result = new ArrayList<>();
        for (Object[] row : query.setMaxResults(10).getResultList())
            result.add(new FrequentError(String.valueOf(row[0]),
                    row[1] == null ? "Dự án #" + row[10] : String.valueOf(row[1]), safe(row[2]), safe(row[3]),
                    safe(row[4]), safe(row[5]), safe(row[6]), row[7] == null ? null : ((Number) row[7]).longValue(),
                    number(row[8]), ((Instant) row[9]).toEpochMilli()));
        return result;
    }

    private static long number(Object value) {
        return value == null ? 0 : ((Number) value).longValue();
    }

    private static String safe(Object value) {
        return value == null ? "" : String.valueOf(value);
    }
}
