package com.example.claims.attachments;

import com.example.claims.identity.Actor;
import java.util.*;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1")
public class ChecklistController {
  public record Deferral(Boolean deferred, String reason) {}

  public record Waiver(Boolean waived, String reason) {}

  public record Review(String decision, String reason) {}

  private final ChecklistService service;
  private final DocumentTemplates templates;
  private final Actor.Current current;
  private final com.fasterxml.jackson.databind.ObjectMapper json;

  public ChecklistController(
      ChecklistService service,
      DocumentTemplates templates,
      Actor.Current current,
      com.fasterxml.jackson.databind.ObjectMapper json) {
    this.json = json;
    this.service = service;
    this.templates = templates;
    this.current = current;
  }

  @GetMapping("/policies/{id}/document-checklist")
  public DocumentTemplates.Preview preview(
      @PathVariable UUID id, @RequestParam String incidentType) {
    return templates.preview(current.get(), id, incidentType);
  }

  @GetMapping("/claims/{id}/document-checklist")
  public DocumentChecklist get(@PathVariable UUID id) {
    return json.convertValue(service.get(current.get(), id), DocumentChecklist.class);
  }

  @PutMapping("/claims/{id}/document-checklist/{item}/deferral")
  public DocumentChecklist defer(
      @PathVariable UUID id,
      @PathVariable UUID item,
      @RequestHeader(value = "If-Match", required = false) String version,
      @RequestBody Deferral body) {
    return json.convertValue(
        service.defer(current.get(), id, item, version, body), DocumentChecklist.class);
  }

  @PostMapping("/claims/{id}/document-checklist/{item}/waiver")
  public DocumentChecklist waive(
      @PathVariable UUID id,
      @PathVariable UUID item,
      @RequestHeader(value = "If-Match", required = false) String version,
      @RequestHeader(value = "Idempotency-Key", required = false) String key,
      @RequestBody Waiver body) {
    return json.convertValue(
        service.waive(current.get(), id, item, version, key, body), DocumentChecklist.class);
  }

  @PostMapping("/claims/{id}/attachments/{file}/review")
  public DocumentChecklist review(
      @PathVariable UUID id,
      @PathVariable UUID file,
      @RequestHeader(value = "If-Match", required = false) String version,
      @RequestHeader(value = "Idempotency-Key", required = false) String key,
      @RequestBody Review body) {
    return json.convertValue(
        service.review(current.get(), id, file, version, key, body), DocumentChecklist.class);
  }
}
