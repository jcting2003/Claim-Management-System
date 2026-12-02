package com.example.claims.attachments;

import com.example.claims.identity.Actor;
import java.util.*;
import org.springframework.core.io.*;
import org.springframework.http.*;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

@RestController
@RequestMapping("/api/v1/claims/{claim}/attachments")
public class AttachmentController {
  private final AttachmentService service;
  private final Actor.Current current;

  public AttachmentController(AttachmentService service, Actor.Current current) {
    this.service = service;
    this.current = current;
  }

  @PostMapping(consumes = "multipart/form-data")
  @ResponseStatus(HttpStatus.CREATED)
  public Map<String, Object> upload(
      @PathVariable UUID claim,
      @RequestPart MultipartFile file,
      @RequestParam(required = false) UUID requirementId,
      @RequestParam(required = false) UUID replacesAttachmentId,
      @RequestHeader(value = "If-Match", required = false) String version,
      @RequestHeader(value = "Idempotency-Key", required = false) String key)
      throws java.io.IOException {
    return service.upload(
        current.get(), claim, file, requirementId, replacesAttachmentId, version, key);
  }

  @GetMapping
  public Map<String, Object> list(
      @PathVariable UUID claim,
      @RequestParam(defaultValue = "0") int page,
      @RequestParam(defaultValue = "20") int size) {
    return service.list(current.get(), claim, page, size);
  }

  @GetMapping("/{id}/content")
  public ResponseEntity<Resource> content(@PathVariable UUID claim, @PathVariable UUID id) {
    Actor a = current.get();
    var meta = service.metadata(a, claim, id);
    return ResponseEntity.ok()
        .contentType(MediaType.parseMediaType((String) meta.get("mediaType")))
        .header(
            HttpHeaders.CONTENT_DISPOSITION,
            ContentDisposition.attachment()
                .filename(
                    (String) meta.get("originalName"), java.nio.charset.StandardCharsets.UTF_8)
                .build()
                .toString())
        .body(new FileSystemResource(service.path(a, claim, id)));
  }
}
