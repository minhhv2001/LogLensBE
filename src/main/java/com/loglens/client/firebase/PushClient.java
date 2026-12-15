package com.loglens.client.firebase;

import java.util.Map;

public interface PushClient {
    boolean isReady();

    void send(String deviceToken, Long notificationId, Long logId);

    default void send(String token, Long notificationId, Long logId, Long recipientId) {
        send(token, notificationId, logId);
    }

    default void send(String token, Long notificationId, Long logId, Long recipientId,
            Map<String, String> preview) {
        send(token, notificationId, logId, recipientId);
    }
}
