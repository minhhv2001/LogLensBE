package com.loglens.service.incident.impl;

import com.loglens.config.authentication.DeveloperAuthorizer;
import com.loglens.config.exception.IngestException;
import com.loglens.oracle.dao.NotificationDao;
import com.loglens.oracle.entity.LlErrorLog;
import com.loglens.oracle.repository.LlErrorLogRepository;
import com.loglens.service.incident.IncidentWriteService;
import com.loglens.util.LogRedactor;
import lombok.extern.log4j.Log4j2;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.Locale;

@Service("incidentWriteService")
@Log4j2
public class IncidentWriteServiceImpl implements IncidentWriteService {
    private final LlErrorLogRepository errors;
    private final NotificationDao dao;

    public IncidentWriteServiceImpl(LlErrorLogRepository errors, NotificationDao dao) {
        this.dao = dao;
        this.errors = errors;
    }

    @Override
    @Transactional
    public void status(DeveloperAuthorizer.Session session, Long id, String requested) {
        log.info("CHANGE_INCIDENT_STATUS logId={} developerId={}", id, session.developer.getId());
        LlErrorLog error = locked(id);
        int next = parse(requested), current = error.getStatus();
        Instant changedAt = Instant.now();
        boolean assigned = session.developer.getId().equals(error.getIdAssignedDeveloper());
        boolean admin = "ADMIN".equals(session.developer.getUserRole());
        if (next == LlErrorLog.STATUS_IN_PROGRESS) {
            if (current == LlErrorLog.STATUS_IN_PROGRESS) {
                if (!assigned && !admin) throw conflict("Sự cố đã được Dev khác tiếp nhận");
                return;
            }
            if (current != LlErrorLog.STATUS_NEW) throw conflict("Cần mở lại sự cố trước khi tiếp nhận");
            error.setIdAssignedDeveloper(session.developer.getId());
            error.setStatus(next);
            error.setResolvedDate(null);
        } else if (next == LlErrorLog.STATUS_RESOLVED) {
            if (!assigned && !admin) throw forbidden();
            if (current == LlErrorLog.STATUS_RESOLVED) return;
            if (current != LlErrorLog.STATUS_IN_PROGRESS)
                throw conflict("Cần tiếp nhận sự cố trước khi đánh dấu hoàn thành");
            error.setStatus(next);
            error.setResolvedDate(changedAt);
        } else {
            if (current == LlErrorLog.STATUS_NEW) return;
            if (!assigned && !admin) throw forbidden();
            error.setStatus(LlErrorLog.STATUS_NEW);
            error.setIdAssignedDeveloper(null);
            error.setResolvedDate(null);
        }
        error.setStatusChangedDate(changedAt);
        error.setReminderDate(null);
        errors.saveAndFlush(error);
        dao.skipPendingReminders(id, changedAt);
    }

    @Override
    @Transactional
    public void note(DeveloperAuthorizer.Session session, Long id, String text, String previous) {
        log.info("SAVE_INCIDENT_NOTE logId={} developerId={} noteLength={}", id, session.developer.getId(),
                text.length());
        LlErrorLog error = locked(id);
        if (!session.developer.getId().equals(error.getIdAssignedDeveloper()) &&
                !"ADMIN".equals(session.developer.getUserRole()))
            throw forbidden();
        String normalized = LogRedactor.redact(text.trim()), current =
                error.getNoteResolution() == null ? "" : error.getNoteResolution();
        if (normalized.length() > 50000)
            throw IngestException.invalid("Ghi chú tối đa 50000 ký tự sau khi che dữ liệu");
        if (current.equals(normalized)) return; // A retry after a committed timeout does not create a duplicate note.
        if (!current.equals(previous))
            throw conflict("Ghi chú đã được cập nhật ở phiên khác. Tải lại chi tiết trước khi sửa tiếp.");
        error.setNoteResolution(normalized.isEmpty() ? null : normalized);
        errors.saveAndFlush(error);
    }

    private LlErrorLog locked(Long id) {
        if (id == null || id <= 0) throw IngestException.invalid("ID sự cố không hợp lệ");
        return errors.findByIdForUpdate(id).filter(error -> Integer.valueOf(0).equals(error.getIsSimulated()))
                .orElseThrow(
                        () -> new IngestException(HttpStatus.NOT_FOUND, "INCIDENT_NOT_FOUND", "Không tìm thấy sự cố"));
    }

    private int parse(String status) {
        switch (status.trim().toUpperCase(Locale.ROOT)) {
            case "1":
            case "NEW":
            case "MỚI":
                return 1;
            case "2":
            case "IN_PROGRESS":
            case "ĐANG XỬ LÝ":
                return 2;
            case "3":
            case "RESOLVED":
            case "ĐÃ XỬ LÝ":
                return 3;
            default:
                throw IngestException.invalid("Trạng thái phải là NEW, IN_PROGRESS hoặc RESOLVED");
        }
    }

    private IngestException conflict(String message) {
        return new IngestException(HttpStatus.CONFLICT, "INCIDENT_CONFLICT", message);
    }

    private IngestException forbidden() {
        return new IngestException(HttpStatus.FORBIDDEN, "INCIDENT_ASSIGNEE_REQUIRED",
                "Chỉ Dev tiếp nhận hoặc quản trị viên được cập nhật sự cố này");
    }
}
