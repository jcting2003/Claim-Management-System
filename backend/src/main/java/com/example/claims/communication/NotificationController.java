package com.example.claims.communication;

import com.example.claims.identity.Actor;
import io.swagger.v3.oas.annotations.Operation;
import java.util.*;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/notifications")
public class NotificationController {
  public record Seen(UUID claimId, String source, List<UUID> ids) {}

  @Operation(
      summary = "Mark displayed replies read",
      description =
          "Marks only the supplied message or activity IDs for an accessible claim. At most 100 IDs. Session and CSRF required.")
  @PostMapping("/seen")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  public void seen(@RequestBody Seen body) {
    service.seen(current.get(), body.claimId(), body.source(), body.ids());
  }

  private final NotificationService service;
  private final Actor.Current current;

  public NotificationController(NotificationService service, Actor.Current current) {
    this.service = service;
    this.current = current;
  }

  @Operation(
      summary = "List unread shared replies for accessible claims",
      description =
          "Excludes own messages and internal notes. Newest first. Read status is per user.")
  @GetMapping
  public Map<String, Object> list(
      @RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "20") int size) {
    return service.unread(current.get(), page, size);
  }

  @Operation(
      summary = "Mark one accessible reply notification as read",
      description =
          "Idempotent. Requires session and CSRF; other users' unread state is unchanged.")
  @PostMapping("/{source}/{id}/read")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  public void read(@PathVariable String source, @PathVariable UUID id) {
    service.read(current.get(), source, id);
  }
}
