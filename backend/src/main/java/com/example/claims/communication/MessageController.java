package com.example.claims.communication;

import com.example.claims.identity.Actor;
import java.util.*;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/claims/{id}")
public class MessageController {
  private final MessageService service;
  private final Actor.Current current;

  public MessageController(MessageService service, Actor.Current current) {
    this.service = service;
    this.current = current;
  }

  @GetMapping({"/messages", "/internal-notes"})
  public Map<String, Object> list(
      @PathVariable UUID id,
      @RequestParam(defaultValue = "0") int page,
      @RequestParam(defaultValue = "20") int size,
      jakarta.servlet.http.HttpServletRequest r) {
    return service.list(current.get(), id, visibility(r), page, size);
  }

  @PostMapping({"/messages", "/internal-notes"})
  @ResponseStatus(HttpStatus.CREATED)
  public Map<String, Object> post(
      @PathVariable UUID id,
      @RequestBody Map<String, Object> b,
      jakarta.servlet.http.HttpServletRequest r) {
    return service.post(current.get(), id, visibility(r), b);
  }

  private String visibility(jakarta.servlet.http.HttpServletRequest r) {
    return r.getRequestURI().endsWith("internal-notes") ? "INTERNAL" : "SHARED";
  }
}
