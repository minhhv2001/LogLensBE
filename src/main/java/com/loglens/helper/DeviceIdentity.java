package com.loglens.helper;

import com.loglens.config.exception.IngestException;

import javax.servlet.http.HttpServletRequest;

/**
 * Installation identifier, not the FCM token or a hardware serial number.
 */
public final class DeviceIdentity {
    private DeviceIdentity() {
    }

    public static String from(HttpServletRequest request) {
        String id = request.getHeader("X-Device-Id");
        if (id == null || !id.matches("[A-Za-z0-9_-]{8,255}"))
            throw IngestException.invalid("Cần X-Device-Id hợp lệ của bản cài ứng dụng");
        return id;
    }
}
