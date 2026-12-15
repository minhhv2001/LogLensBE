package com.loglens.service.incident.model.response;

public final class NoteImageResponse {
    public final byte[] bytes;
    public final String mime;

    public NoteImageResponse(byte[] bytes, String mime) {
        this.bytes = bytes;
        this.mime = mime;
    }
}
