package com.loglens;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

import java.util.Collections;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@ActiveProfiles("test")
@SpringBootTest
@AutoConfigureMockMvc
class AppControllerIntegrationTest {

    @Autowired
    private MockMvc mvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Test
    void rootReturnsApplicationInfo() throws Exception {
        mvc.perform(get("/"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.application").value("LogLensBE"))
                .andExpect(jsonPath("$.version").value("1.0.0"))
                .andExpect(jsonPath("$.javaVersion").isNotEmpty());
    }

    @Test
    void apiInfoWorks() throws Exception {
        mvc.perform(get("/api/v1/info"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.application").value("LogLensBE"));
    }

    @Test
    void healthIsUp() throws Exception {
        mvc.perform(get("/actuator/health"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("UP"));
    }

    @Test
    void echoAcceptsVietnameseAndTrimsOuterSpaces() throws Exception {
        mvc.perform(post("/api/v1/echo").contentType(MediaType.APPLICATION_JSON)
                        .content(json("  Xin chào LogLensBE  ")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.message").value("Xin chào LogLensBE"));
    }

    @Test
    void blankMessageIsRejected() throws Exception {
        mvc.perform(post("/api/v1/echo").contentType(MediaType.APPLICATION_JSON).content(json("  ")))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors.message").isNotEmpty())
                .andExpect(jsonPath("$.path").value("/api/v1/echo"));
    }

    @Test
    void missingMessageIsRejected() throws Exception {
        mvc.perform(post("/api/v1/echo").contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors.message").isNotEmpty());
    }

    @Test
    void oversizedMessageIsRejected() throws Exception {
        String message = String.join("", Collections.nCopies(2001, "x"));
        mvc.perform(post("/api/v1/echo").contentType(MediaType.APPLICATION_JSON).content(json(message)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors.message").isNotEmpty());
    }

    @Test
    void malformedJsonIsRejected() throws Exception {
        mvc.perform(post("/api/v1/echo").contentType(MediaType.APPLICATION_JSON).content("{broken"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400));
    }

    private String json(String message) throws Exception {
        return objectMapper.writeValueAsString(Collections.singletonMap("message", message));
    }
}
