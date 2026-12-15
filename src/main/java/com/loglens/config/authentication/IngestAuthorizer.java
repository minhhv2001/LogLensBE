package com.loglens.config.authentication;

import com.loglens.config.exception.IngestException;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;

import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpServletRequestWrapper;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;

@Component
public class IngestAuthorizer {
    private final byte[] expectedKey;
    @Autowired(required = false)
    private DeveloperAuthorizer developers;

    public IngestAuthorizer(@Value("${loglens.ingest.api-key:${LOGLENS_INGEST_API_KEY:}}") String key) {
        this.expectedKey = key.getBytes(StandardCharsets.UTF_8);
    }

    /**
     * Shared service token for the current local/internal read API, not a developer login session.
     */
    public void checkRead(HttpServletRequest request) {
        developerIdForRead(request);
    }

    public Long developerIdForRead(HttpServletRequest request) {
        if (developers != null && (developers.enabled() || developers.accepts(request))) {
            return developers.require(request).getId();
        }
        String authorization = request.getHeader("Authorization");
        if (authorization != null && authorization.startsWith("Bearer ")) {
            final String token = authorization.substring(7);
            check(new HttpServletRequestWrapper(request) {
                @Override
                public String getHeader(String name) {
                    return "X-LogLens-Key".equalsIgnoreCase(name) ? token : super.getHeader(name);
                }
            });
        } else check(request);
        return null;
    }

    public void check(HttpServletRequest request) {
        if (expectedKey.length == 0) {
            String remote = request.getRemoteAddr();
            if ("127.0.0.1".equals(remote) || "::1".equals(remote) || "0:0:0:0:0:0:0:1".equals(remote)) return;
            throw new IngestException(HttpStatus.UNAUTHORIZED, "INGEST_KEY_REQUIRED",
                    "Cần cấu hình khóa nhận log để nhận từ hệ thống khác");
        }
        String supplied = request.getHeader("X-LogLens-Key");
        if (supplied == null || !MessageDigest.isEqual(expectedKey, supplied.getBytes(StandardCharsets.UTF_8)))
            throw new IngestException(HttpStatus.UNAUTHORIZED, "INVALID_INGEST_KEY", "Khóa nhận log không hợp lệ");
    }
}
