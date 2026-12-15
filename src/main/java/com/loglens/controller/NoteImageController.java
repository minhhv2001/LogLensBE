package com.loglens.controller;

import com.fasterxml.jackson.databind.node.ObjectNode;
import com.loglens.service.*;
import javax.servlet.http.HttpServletRequest;
import org.springframework.http.*;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;
import lombok.extern.log4j.Log4j2;

@RestController @RequestMapping({"/incidents/{id}/note-images","/v1/incidents/{id}/note-images"}) @Log4j2
public class NoteImageController {
    private final DeveloperAuthorizer auth;private final NoteImageService images;
    public NoteImageController(DeveloperAuthorizer auth,NoteImageService images){this.auth=auth;this.images=images;}
    @GetMapping public ObjectNode list(@PathVariable Long id,HttpServletRequest request){auth.require(request);log.info("API_LIST_NOTE_IMAGES logId={}",id);return images.list(id);}
    @PostMapping(consumes=MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<ObjectNode> upload(@PathVariable Long id,@RequestParam String uploadId,@RequestPart("file")MultipartFile file,HttpServletRequest request){DeveloperAuthorizer.Session session=auth.session(request);log.info("API_UPLOAD_NOTE_IMAGE logId={} developerId={} bytes={}",id,session.developer.getId(),file.getSize());return ResponseEntity.status(HttpStatus.CREATED).body(images.upload(session,id,uploadId,file));}
    @GetMapping("/{imageId}")
    public ResponseEntity<byte[]> image(@PathVariable Long id,@PathVariable String imageId,@RequestParam(defaultValue="false")boolean thumbnail,HttpServletRequest request){auth.require(request);NoteImageService.ImageData image=images.read(id,imageId,thumbnail);return ResponseEntity.ok().contentType(MediaType.parseMediaType(image.mime)).cacheControl(CacheControl.noStore()).header("X-Content-Type-Options","nosniff").header(HttpHeaders.CONTENT_DISPOSITION,"inline").body(image.bytes);}
    @DeleteMapping("/{imageId}") public ObjectNode delete(@PathVariable Long id,@PathVariable String imageId,HttpServletRequest request){return images.delete(auth.session(request),id,imageId);}
}
