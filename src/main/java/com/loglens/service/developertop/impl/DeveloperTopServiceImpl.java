package com.loglens.service.developertop.impl;

import com.loglens.config.exception.IngestException;
import com.loglens.oracle.dao.DeveloperTopDao;
import com.loglens.oracle.entity.LlErrorLog;
import com.loglens.service.developertop.DeveloperTopService;
import com.loglens.service.ingest.CodeAuthorResolver;
import com.loglens.service.developertop.model.response.DeveloperTopResponse;
import com.loglens.service.developertop.model.response.DeveloperTopResponse.Entry;
import lombok.extern.log4j.Log4j2;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import java.text.Normalizer;
import java.time.DateTimeException;
import java.time.Instant;
import java.time.LocalDate;
import java.time.Year;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

@Service("developerTopService")
@Log4j2
public class DeveloperTopServiceImpl implements DeveloperTopService {
    private final DeveloperTopDao dao;
    private final ZoneId zone;

    public DeveloperTopServiceImpl(DeveloperTopDao dao,
            @Value("${loglens.dashboard.time-zone:Asia/Ho_Chi_Minh}") String zone) {
        this.dao = dao;
        this.zone = ZoneId.of(zone);
    }

    private static final class Rank {
        final Long id;
        final String code, name;
        final boolean active;
        long incidents, occurrences;
        Instant last;

        Rank(Object[] row) {
            id = (Long) row[0];
            code = safe(row[1]);
            name = safe(row[3]);
            active = Integer.valueOf(1).equals(row[5]);
        }

        Rank(String email) {
            id = null;
            code = email;
            name = email;
            active = true;
        }

        long value(String metric) {
            return "OCCURRENCES".equals(metric) ? occurrences : incidents;
        }
    }

    @Override
    @Transactional(readOnly = true, isolation = Isolation.SERIALIZABLE)
    public DeveloperTopResponse get(Integer selectedYear, Integer month, String fromDate, String toDate,
            String selectedMetric, String project, String environment, int limit) {
        int year = selectedYear == null ? Year.now(zone).getValue() : selectedYear;
        if (year < 1970 || year > 2100) throw IngestException.invalid("year phải từ 1970 đến 2100");
        String start = clean(fromDate), end = clean(toDate);
        boolean custom = start != null || end != null;
        if (custom && (start == null || end == null))
            throw IngestException.invalid("Cần cả fromDate và toDate (yyyy-MM-dd)");
        if (custom && (selectedYear != null || month != null))
            throw IngestException.invalid("Chọn khoảng ngày hoặc year/month, không dùng đồng thời");
        if (month != null && (month < 1 || month > 12)) throw IngestException.invalid("month phải từ 1 đến 12");
        LocalDate from, to;
        try {
            if (custom) {
                from = LocalDate.parse(start);
                to = LocalDate.parse(end);
            } else {
                from = LocalDate.of(year, month == null ? 1 : month, 1);
                to = month == null ? from.plusYears(1).minusDays(1) : from.plusMonths(1).minusDays(1);
            }
        } catch (DateTimeException invalid) {
            throw IngestException.invalid("Ngày lọc không hợp lệ; cần yyyy-MM-dd");
        }
        if (from.getYear() < 1970 || to.getYear() > 2100 || to.isBefore(from) ||
                to.isAfter(from.plusYears(5).minusDays(1)))
            throw IngestException.invalid("Khoảng ngày tối đa 5 năm, từ năm 1970 đến 2100");
        String metric = selectedMetric == null ? "INCIDENTS" : selectedMetric.trim().toUpperCase(Locale.ROOT);
        if (!"INCIDENTS".equals(metric) && !"OCCURRENCES".equals(metric))
            throw IngestException.invalid("metric phải là INCIDENTS hoặc OCCURRENCES");
        if (limit < 1 || limit > 20) throw IngestException.invalid("limit phải từ 1 đến 20");
        String code = clean(project), env = clean(environment);
        if (code != null) {
            code = code.toUpperCase(Locale.ROOT).replaceAll("\\s+", " ");
            if (!code.matches("[A-Z0-9][A-Z0-9 _.-]{0,49}")) throw IngestException.invalid("Mã dự án không hợp lệ");
        }
        if (env != null) try {
            env = LlErrorLog.normalizeEnvironment(env);
        } catch (IllegalArgumentException invalid) {
            throw IngestException.invalid("environment phải là TEST, STAGING hoặc PRODUCTION");
        }
        Instant since = from.atStartOfDay(zone).toInstant(), until = to.plusDays(1).atStartOfDay(zone).toInstant();
        Map<Long, Rank> catalog = new HashMap<>();
        Map<String, Rank> emailRanks = new HashMap<>();
        Map<String, Set<Long>> aliases = new HashMap<>();
        for (Object[] row : dao.catalog()) {
            Rank dev = new Rank(row);
            catalog.put(dev.id, dev);
            String emails = safe(row[4]) + ";" + (row.length > 6 ? safe(row[6]) : "");
            for (String value : emails.split("[;,\\s]+")) {
                String email = CodeAuthorResolver.email(value);
                if (email != null) aliases.computeIfAbsent(alias(email), key -> new HashSet<>()).add(dev.id);
            }
        }
        long unknownIncidents = 0, unknownOccurrences = 0, legacy = 0;
        for (Object[] row : dao.counts(since, until, code, env)) {
            Long id = (Long) row[0];
            if (id == null) {
                Set<Long> matches = aliases.get(alias(safe(row[1])));
                if (matches != null && matches.size() == 1) id = matches.iterator().next();
            }
            Rank dev = catalog.get(id);
            String email = CodeAuthorResolver.email(safe(row[1]));
            if (dev == null && email != null) dev = emailRanks.computeIfAbsent(email, Rank::new);
            long incidents = number(row[2]), occurrences = number(row[3]);
            legacy += number(row[5]);
            if (dev == null) {
                unknownIncidents += incidents;
                unknownOccurrences += occurrences;
                continue;
            }
            dev.incidents += incidents;
            dev.occurrences += occurrences;
            Instant last = (Instant) row[4];
            if (last != null && (dev.last == null || last.isAfter(dev.last))) dev.last = last;
        }
        List<Rank> ranks = new ArrayList<>();
        long attributedIncidents = 0, attributedOccurrences = 0;
        int participating = 0;
        List<Rank> identities = new ArrayList<>(catalog.values());
        identities.addAll(emailRanks.values());
        for (Rank dev : identities) {
            attributedIncidents += dev.incidents;
            attributedOccurrences += dev.occurrences;
            if (dev.incidents > 0) participating++;
            if (dev.active || dev.incidents > 0) ranks.add(dev);
        }
        ranks.sort(Comparator.<Rank>comparingLong(dev -> dev.value(metric)).reversed().thenComparing(dev -> dev.name)
                .thenComparing(dev -> dev.code).thenComparing(dev -> dev.id, Comparator.nullsLast(Comparator.naturalOrder())));
        List<Long> ids = new ArrayList<>();
        int shown = Math.min(limit, ranks.size());
        for (int i = 0; i < shown; i++) {
            if (ranks.get(i).id != null) ids.add(ranks.get(i).id);
        }
        Map<Long, String> images = dao.avatars(ids);
        List<Entry> entries = new ArrayList<>();
        int rank = 0;
        long previous = -1;
        for (int i = 0; i < shown; i++) {
            Rank dev = ranks.get(i);
            long value = dev.value(metric);
            if (value != previous) {
                rank = i + 1;
                previous = value;
            }
            entries.add(new Entry(dev.id, dev.code, dev.name, images.getOrDefault(dev.id, ""), value == 0 ? 0 : rank,
                    dev.incidents, dev.occurrences, value, dev.last == null ? null : dev.last.toEpochMilli()));
        }
        log.info("DEVELOPER_TOP_LOADED from={} to={} metric={} developers={} unknownIncidents={}", from, to, metric,
                ranks.size(), unknownIncidents);
        return new DeveloperTopResponse(zone.getId(), from.toString(), to.toString(), metric, since.toEpochMilli(),
                until.toEpochMilli(), Instant.now().toEpochMilli(), attributedIncidents + unknownIncidents,
                attributedOccurrences + unknownOccurrences, attributedIncidents, attributedOccurrences,
                unknownIncidents, unknownOccurrences, legacy, ranks.size(), participating, ranks.size() > limit,
                entries);
    }

    private static String clean(String value) {
        return value == null || value.trim().isEmpty() ? null : value.trim();
    }

    private static String safe(Object value) {
        return value == null ? "" : String.valueOf(value);
    }

    private static String alias(String value) {
        return Normalizer.normalize(value, Normalizer.Form.NFC).trim().replaceAll("\\s+", " ").toUpperCase(Locale.ROOT);
    }

    private static long number(Object value) {
        return value == null ? 0 : ((Number) value).longValue();
    }
}
