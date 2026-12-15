package com.loglens.service.incident;

import com.fasterxml.jackson.databind.node.ObjectNode;
import com.loglens.config.authentication.DeveloperAuthorizer;
import com.loglens.service.incident.model.response.NoteImageResponse;
import org.springframework.web.multipart.MultipartFile;

public interface NoteImageService {
    ObjectNode list(Long incident);

    ObjectNode upload(DeveloperAuthorizer.Session session, Long incident, String uploadId, MultipartFile file);

    ObjectNode delete(DeveloperAuthorizer.Session session, Long incident, String imageId);

    NoteImageResponse read(Long incident, String imageId, boolean thumbnail);
}
