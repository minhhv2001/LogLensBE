package com.loglens.entity;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import static org.assertj.core.api.Assertions.assertThat;

class DeveloperSerializationTest {
    @Test
    void developerSecretsAreExcludedFromJson() throws Exception {
        DeveloperEntity dev = new DeveloperEntity();
        dev.setUsername("test-dev");
        dev.setPasswordHash("test-only-hash");
        dev.setFcmToken("test-only-token");
        dev.setFcmTokenHash("test-only-token-hash");
        ObjectMapper mapper = new ObjectMapper().findAndRegisterModules();
        JsonNode json = mapper.readTree(mapper.writeValueAsString(dev));
        assertThat(json.has("passwordHash")).isFalse();
        assertThat(json.has("fcmToken")).isFalse();
        assertThat(json.has("fcmTokenHash")).isFalse();
        assertThat(json.get("username").asText()).isEqualTo("test-dev");
    }
}
