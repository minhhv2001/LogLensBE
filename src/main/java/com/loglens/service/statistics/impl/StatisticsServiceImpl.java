package com.loglens.service.statistics.impl;

import com.loglens.config.exception.IngestException;
import com.loglens.oracle.dao.StatisticsDao;
import com.loglens.oracle.entity.LlErrorLog;
import com.loglens.service.statistics.model.response.StatisticsResponse;
import com.loglens.service.statistics.model.response.StatisticsResponse.ErrorType;
import com.loglens.service.statistics.model.response.StatisticsResponse.FrequentError;
import com.loglens.service.statistics.model.response.StatisticsResponse.Monthly;
import com.loglens.service.statistics.model.response.StatisticsResponse.ProjectRank;
import com.loglens.service.statistics.StatisticsService;
import lombok.extern.log4j.Log4j2;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DataRetrievalFailureException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.LocalDate;
import java.time.Year;
import java.time.ZoneId;
import java.util.List;
import java.util.Locale;

@Service("statisticsService")
@Log4j2
public class StatisticsServiceImpl implements StatisticsService {
    private final StatisticsDao dao;
    private final ZoneId zone;

    public StatisticsServiceImpl(StatisticsDao dao,
            @Value("${loglens.dashboard.time-zone:Asia/Ho_Chi_Minh}") String zone) {
        this.dao = dao;
        this.zone = ZoneId.of(zone);
    }

    @Override
    @Transactional(readOnly = true, isolation = Isolation.SERIALIZABLE)
    public StatisticsResponse get(Integer selectedYear, String project, String environment, String exceptionType,
            String projectOrder) {
        log.info("LOAD_STATISTICS year={}", selectedYear);
        int year = selectedYear == null ? Year.now(zone).getValue() : selectedYear;
        if (year < 1970 || year > 2100) throw IngestException.invalid("year phải từ 1970 đến 2100");
        String code = clean(project), type = clean(exceptionType), env = clean(environment), order =
                projectOrder == null ? "DESC" : projectOrder.trim().toUpperCase(Locale.ROOT);
        if (!"ASC".equals(order) && !"DESC".equals(order))
            throw IngestException.invalid("projectOrder phải là ASC (ít lỗi trước) hoặc DESC (nhiều lỗi trước)");
        if (code != null) {
            code = code.toUpperCase(Locale.ROOT).replaceAll("\\s+", " ");
            if (!code.matches("[A-Z0-9][A-Z0-9 _.-]{0,49}")) throw IngestException.invalid("Mã dự án không hợp lệ");
        }
        if (type != null && type.length() > 500) throw IngestException.invalid("exceptionType tối đa 500 ký tự");
        if (env != null) try {
            env = LlErrorLog.normalizeEnvironment(env);
        } catch (IllegalArgumentException invalid) {
            throw IngestException.invalid("environment phải là TEST, STAGING hoặc PRODUCTION");
        }
        Instant[] edges = new Instant[13];
        for (int n = 0; n < 13; n++) edges[n] = LocalDate.of(year, 1, 1).plusMonths(n).atStartOfDay(zone).toInstant();
        long[] totals = dao.totals(code, env, type, edges[0], edges[12]);
        List<Monthly> monthly = dao.monthly(code, env, type, edges, year);
        long sum = 0;
        for (Monthly month : monthly) {
            if (month.getCount() < 0 || month.getCount() > totals[0] - sum) throw inconsistent();
            sum += month.getCount();
        }
        if (sum != totals[0] || totals[0] < 0 || totals[1] < 0 || totals[1] > totals[0] || totals[2] < 0 ||
                totals[2] > totals[0])
            throw inconsistent();
        List<ErrorType> types = dao.types(code, env, type, edges[0], edges[12], totals[0]);
        List<ProjectRank> projects = dao.projects(code, env, type, edges[0], edges[12], order, totals[0]);
        List<FrequentError> frequent = dao.frequent(code, env, type, edges[0], edges[12]);
        return new StatisticsResponse(year, zone.getId(), order, edges[0].toEpochMilli(), edges[12].toEpochMilli(),
                Instant.now().toEpochMilli(), totals[0], totals[1], totals[2], monthly, types, projects, frequent);
    }

    private static String clean(String value) {
        return value == null || value.trim().isEmpty() ? null : value.trim();
    }

    private static DataRetrievalFailureException inconsistent() {
        return new DataRetrievalFailureException("STATISTICS_TOTAL_INCONSISTENT");
    }
}
