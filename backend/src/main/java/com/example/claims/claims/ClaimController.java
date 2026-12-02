package com.example.claims.claims;

import com.example.claims.identity.Actor;
import java.net.URI;
import java.util.*;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/claims")
public class ClaimController {
  private final ClaimService service;
  private final Actor.Current current;

  public ClaimController(ClaimService service, Actor.Current current) {
    this.service = service;
    this.current = current;
  }

  @PostMapping
  public ResponseEntity<Map<String, Object>> create(
      @RequestBody Map<String, Object> b,
      @RequestHeader(value = "Idempotency-Key", required = false) String key) {
    var result = service.create(current.get(), b, key);
    return ResponseEntity.created(URI.create("/api/v1/claims/" + result.get("id"))).body(result);
  }

  @GetMapping
  public Map<String, Object> list(
      @RequestParam(defaultValue = "0") int page,
      @RequestParam(defaultValue = "20") int size,
      @RequestParam(required = false) String status,
      @RequestParam(required = false) String claimType,
      @RequestParam(required = false) String assignment) {
    return service.list(current.get(), page, size, status, claimType, assignment);
  }

  @GetMapping("/{id}")
  public Map<String, Object> detail(@PathVariable UUID id) {
    return service.detail(current.get(), id);
  }

  @GetMapping("/{id}/timeline")
  public Map<String, Object> timeline(
      @PathVariable UUID id,
      @RequestParam(defaultValue = "0") int page,
      @RequestParam(defaultValue = "20") int size) {
    return service.timeline(current.get(), id, page, size);
  }

  @PostMapping({
    "/{id}/start-review",
    "/{id}/approve",
    "/{id}/reject",
    "/{id}/information-requests"
  })
  public Map<String, Object> command(
      @PathVariable UUID id,
      @RequestHeader(value = "If-Match", required = false) String version,
      @RequestHeader(value = "Idempotency-Key", required = false) String key,
      @RequestBody(required = false) Map<String, Object> body,
      jakarta.servlet.http.HttpServletRequest request) {
    String path = request.getRequestURI();
    String action = path.substring(path.lastIndexOf('/') + 1);
    if (action.equals("information-requests")) action = "request-information";
    return service.command(current.get(), id, version, key, action, body == null ? Map.of() : body);
  }

  @PostMapping("/{id}/information-requests/{requestId}/response")
  public Map<String, Object> respond(
      @PathVariable UUID id,
      @PathVariable UUID requestId,
      @RequestHeader(value = "If-Match", required = false) String version,
      @RequestHeader(value = "Idempotency-Key", required = false) String key,
      @RequestBody Map<String, Object> body) {
    body.put("requestId", requestId.toString());
    return service.command(current.get(), id, version, key, "respond", body);
  }

  @PutMapping("/{id}/estimate")
  public Map<String, Object> estimate(
      @PathVariable UUID id,
      @RequestHeader(value = "If-Match", required = false) String version,
      @RequestBody Map<String, Object> body) {
    return service.estimate(current.get(), id, version, body);
  }
}
