package com.loglens.integration;
public interface PushClient {
    boolean isReady();
    void send(String deviceToken,Long notificationId,Long logId);
    default void send(String token,Long notificationId,Long logId,Long recipientId){send(token,notificationId,logId);}
}
