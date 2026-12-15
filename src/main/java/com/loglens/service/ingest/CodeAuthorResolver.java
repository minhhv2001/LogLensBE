package com.loglens.service.ingest;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.loglens.oracle.entity.LlErrorLog;
import com.loglens.oracle.repository.LlDeveloperRepository;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.util.Locale;

@Component
public class CodeAuthorResolver {
    private final LlDeveloperRepository developers;
    private final ObjectMapper mapper;

    public CodeAuthorResolver(LlDeveloperRepository developers, ObjectMapper mapper) {
        this.developers = developers;
        this.mapper = mapper;
    }

    public static String email(String value) {
        if (value == null) return null;
        String normalized = value.trim().toLowerCase(Locale.ROOT);
        return normalized.length() <= 254 && normalized.matches("[^\\s<>@]+@[^\\s<>@]+")
                ? normalized : null;
    }

    public static boolean matches(String email, String registered, String aliases) {
        if (email.equals(email(registered))) return true;
        if (aliases != null) {
            for (String alias : aliases.split("[;,\\s]+")) {
                if (email.equals(email(alias))) return true;
            }
        }
        return false;
    }

    public void resolve(LlErrorLog error) {
        String email;
        try {
            email = email(error.getInfoContext() == null ? null
                    : mapper.readTree(error.getInfoContext()).path("codeAuthorEmail").asText());
        } catch (IOException invalid) {
            return;
        }
        if (email == null) return;
        // Preserve the exact source identity if no account matches, or if aliases are ambiguous.
        error.setNameCodeAuthor(email);
        error.setIdCodeAuthor(null);
        Object[] match = null;
        for (Object[] row : developers.findCodeAuthorIdentities()) {
            if (matches(email, (String) row[2], (String) row[3])) {
                if (match != null) return;
                match = row;
            }
        }
        if (match != null) {
            error.setIdCodeAuthor((Long) match[0]);
            error.setNameCodeAuthor((String) match[1]);
            error.setSourceCodeAuthor("GIT_EMAIL".equals(error.getSourceCodeAuthor())
                    ? "GIT_MAPPED" : "EMAIL_MAPPED");
        }
    }
}
