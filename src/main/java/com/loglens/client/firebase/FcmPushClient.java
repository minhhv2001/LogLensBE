package com.loglens.client.firebase;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.google.auth.oauth2.GoogleCredentials;
import com.google.auth.oauth2.ServiceAccountCredentials;
import com.loglens.client.http.JsonHttpTransport;
import com.loglens.client.model.ProcessingFailure;
import com.loglens.config.application.ProcessingProperties;
import org.springframework.stereotype.Component;

import java.io.InputStream;
import java.io.IOException;
import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.Collections;
import java.util.Map;

@Component
public class FcmPushClient implements PushClient {
    private final ProcessingProperties properties;
    private final ObjectMapper mapper;
    private final JsonHttpTransport http;
    private GoogleCredentials credentials;

    public FcmPushClient(ProcessingProperties properties, ObjectMapper mapper, JsonHttpTransport http) {
        this.properties = properties;
        this.mapper = mapper;
        this.http = http;
    }

    @Override
    public boolean isReady() {
        ProcessingProperties.Push p = properties.getPush();
        return p.isEnabled() && p.getProjectId().matches("[a-z][a-z0-9-]{1,99}") &&
                !p.getServiceAccountFile().trim().isEmpty()
                && p.getConnectTimeoutMs() > 0 && p.getReadTimeoutMs() > 0 &&
                p.getLeaseSeconds() * 1000L >= p.getConnectTimeoutMs() + (long) p.getReadTimeoutMs() + 90000
                && p.getRetryDelaySeconds() > 0 && p.getMaxAttempts() > 0 && p.getMaxAttempts() <= 9999;
    }

    private synchronized String accessToken() {
        try {
            ProcessingProperties.Push config = properties.getPush();
            if (credentials == null) {
                Path file = Paths.get(config.getServiceAccountFile());
                if (Files.size(file) > 65536) throw new ProcessingFailure("FCM_INVALID_CREDENTIAL_FILE");
                try (InputStream in = Files.newInputStream(file)) {
                    ServiceAccountCredentials account = ServiceAccountCredentials.fromStream(in);
                    if (!config.getProjectId().equals(account.getProjectId()))
                        throw new ProcessingFailure("FCM_CREDENTIAL_PROJECT_MISMATCH");
                    credentials = account.createScoped(
                                    Collections.singleton("https://www.googleapis.com/auth/firebase.messaging"))
                            .createWithCustomRetryStrategy(false);
                }
            }
            credentials.refreshIfExpired();
            if (credentials.getAccessToken() == null) throw new ProcessingFailure("FCM_OAUTH_UNAVAILABLE");
            return credentials.getAccessToken().getTokenValue();
        } catch (ProcessingFailure failure) {
            throw failure;
        } catch (IOException | RuntimeException failure) {
            throw new ProcessingFailure("FCM_CREDENTIALS_OR_OAUTH_UNAVAILABLE");
        }
    }

    @Override
    public void send(String deviceToken, Long notificationId, Long logId) {
        send(deviceToken, notificationId, logId, null);
    }

    @Override
    public void send(String deviceToken, Long notificationId, Long logId, Long recipientId) {
        send(deviceToken, notificationId, logId, recipientId, Collections.emptyMap());
    }

    @Override
    public void send(String deviceToken, Long notificationId, Long logId, Long recipientId,
            Map<String, String> preview) {
        if (!isReady()) throw new ProcessingFailure("FCM_NOT_CONFIGURED");
        ProcessingProperties.Push config = properties.getPush();
        if (!config.getProjectId().matches("[a-z][a-z0-9-]{1,99}") || config.getConnectTimeoutMs() < 1 ||
                config.getReadTimeoutMs() < 1
                || config.getLeaseSeconds() * 1000L <
                config.getConnectTimeoutMs() + (long) config.getReadTimeoutMs() + 90000)
            throw new ProcessingFailure("FCM_INVALID_CONFIGURATION");
        ObjectNode body = mapper.createObjectNode(), message = body.putObject("message");
        message.put("token", deviceToken);
        ObjectNode data = message.putObject("data");
        data.put("incidentId", String.valueOf(logId));
        data.put("eventId", "analysis-notification:" + notificationId);
        data.put("type", "incident.created");
        String analysisStatus = preview == null ? null : preview.get("analysisStatus");
        if ("SUCCEEDED".equals(analysisStatus) || "DEAD".equals(analysisStatus)) {
            data.put("eventId", "analysis-result:" + notificationId);
            data.put("type", "incident.updated");
        }
        if (preview != null && "SPIKE".equals(preview.get("notificationType"))) {
            data.put("eventId", "spike-notification:" + notificationId);
            data.put("type", "incident.spike");
        }
        if (preview != null && "REMINDER".equals(preview.get("notificationType"))) {
            data.put("eventId", "reminder-notification:" + notificationId);
            data.put("type", "incident.reminder");
        }
        data.put("notificationId", String.valueOf(notificationId));
        if (recipientId != null) data.put("recipientId", String.valueOf(recipientId));
        // Small display metadata only; no stack, AI result, request path or credentials in push.
        if (preview != null) {
            for (String field : new String[]{"project", "environment", "codeAuthor", "severity", "analysisStatus", "previousIncidentId", "notificationType", "spikeCount", "spikeWindowSeconds", "spikeAt", "reminderReason", "reminderAt", "reminderSince", "assignedDeveloper"}) {
                String value = preview.get(field);
                if (value != null && !value.isEmpty() && value.length() <= 160) data.put(field, value);
            }
        }
        message.putObject("android").put("priority", "HIGH").put("ttl", "3600s");
        // Data-only: Android creates the notification and the intent that opens this log ID.
        JsonHttpTransport.Response response = http.post(
                URI.create("https://fcm.googleapis.com/v1/projects/" + config.getProjectId() + "/messages:send"),
                Collections.singletonMap("Authorization", "Bearer " + accessToken()), body,
                config.getConnectTimeoutMs(), config.getReadTimeoutMs());
        if (response.status == 200 && !response.json.path("name").asText().isEmpty()) return;
        for (JsonNode detail : response.json.path("error").path("details"))
            if ("UNREGISTERED".equals(detail.path("errorCode").asText()))
                throw new ProcessingFailure("FCM_DEVICE_UNREGISTERED", 0, true);
        if (response.status == 200) throw new ProcessingFailure("FCM_RESPONSE_INVALID");
        throw new ProcessingFailure("FCM_HTTP_" + response.status, response.retryAfterSeconds,
                response.status == 400 || response.status == 404);
    }
}
