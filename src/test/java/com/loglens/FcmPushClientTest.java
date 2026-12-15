package com.loglens;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.google.auth.oauth2.AccessToken;
import com.google.auth.oauth2.GoogleCredentials;
import com.loglens.client.firebase.FcmPushClient;
import com.loglens.client.http.JsonHttpTransport;
import com.loglens.client.model.ProcessingFailure;
import com.loglens.config.application.ProcessingProperties;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.test.util.ReflectionTestUtils;

import java.net.URI;
import java.util.Collections;
import java.util.Date;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

/**
 * OAuth credentials and device tokens here are synthetic; no Google endpoint is contacted.
 */
class FcmPushClientTest {
    private final ProcessingProperties properties = new ProcessingProperties();
    private final ObjectMapper mapper = new ObjectMapper();
    private final JsonHttpTransport http = mock(JsonHttpTransport.class);
    private final FcmPushClient client = new FcmPushClient(properties, mapper, http);

    @BeforeEach
    void setup() {
        properties.getPush().setEnabled(true);
        properties.getPush().setProjectId("fixture-project");
        properties.getPush().setServiceAccountFile("fixture-not-a-real-credential-file");
        ReflectionTestUtils.setField(client, "credentials", GoogleCredentials.create(
                new AccessToken("fixture-only-oauth-token", new Date(System.currentTimeMillis() + 3600000))));
        when(http.post(any(), anyMap(), any(), anyInt(), anyInt())).thenReturn(new JsonHttpTransport.Response(200, 0,
                mapper.createObjectNode().put("name", "projects/fixture-project/messages/fixture-id")));
    }

    @Test
    void sendsDataOnlyPayloadMatchingAndroidDeepLinkContract() {
        client.send("fixture-device-token", 7L, 25L);
        ArgumentCaptor<JsonNode> body = ArgumentCaptor.forClass(JsonNode.class);
        verify(http).post(eq(URI.create("https://fcm.googleapis.com/v1/projects/fixture-project/messages:send")),
                eq(Collections.singletonMap("Authorization", "Bearer fixture-only-oauth-token")), body.capture(),
                anyInt(), anyInt());
        JsonNode data = body.getValue().path("message").path("data");
        assertThat(data.path("incidentId").asText()).isEqualTo("25");
        assertThat(data.path("eventId").asText()).isEqualTo("analysis-notification:7");
        assertThat(data.path("type").asText()).isEqualTo("incident.created");
        assertThat(body.getValue().path("message").has("notification")).isFalse();
        assertThat(body.getValue().toString()).doesNotContain("fixture-only-oauth-token");
    }

    @Test
    void unregisteredDeviceIsClassifiedWithoutLeakingProviderBody() throws Exception {
        JsonNode error = mapper.readTree(
                "{\"error\":{\"message\":\"private error details\",\"details\":[{\"errorCode\":\"UNREGISTERED\"}]}}");
        doReturn(new JsonHttpTransport.Response(404, 0, error)).when(http)
                .post(any(), anyMap(), any(), anyInt(), anyInt());
        assertThatThrownBy(() -> client.send("fixture-device-token", 7L, 25L)).isInstanceOfSatisfying(
                ProcessingFailure.class, f -> {
                    assertThat(f.getMessage()).isEqualTo("FCM_DEVICE_UNREGISTERED");
                    assertThat(f.isPermanent()).isTrue();
                });
    }

    @Test
    void unconfiguredPushDoesNotReadAKeyFileOrContactGoogle() {
        properties.getPush().setEnabled(false);
        assertThat(client.isReady()).isFalse();
        assertThatThrownBy(() -> client.send("fixture-device-token", 7L, 25L)).isInstanceOf(ProcessingFailure.class);
        verifyNoInteractions(http);
    }
}
