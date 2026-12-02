package com.example.claims.assignment;

import com.example.claims.identity.Actor;
import java.util.*;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1")
public class TeamController {
  private final TeamService service;
  private final Actor.Current current;

  public TeamController(TeamService service, Actor.Current current) {
    this.service = service;
    this.current = current;
  }

  @GetMapping("/teams/me/officers")
  public List<Map<String, Object>> officers() {
    return service.officers(current.get());
  }

  @PutMapping("/teams/me/officers/{id}/capabilities/{type}")
  public Map<String, Boolean> capability(
      @PathVariable UUID id, @PathVariable String type, @RequestBody Map<String, Object> b) {
    service.capability(current.get(), id, type, b);
    return Map.of("updated", true);
  }

  @PatchMapping("/teams/me/officers/{id}/capacity")
  public Map<String, Boolean> capacity(@PathVariable UUID id, @RequestBody Map<String, Object> b) {
    service.capacity(current.get(), id, b);
    return Map.of("updated", true);
  }

  @PostMapping("/claims/{id}/reassign")
  public Map<String, Object> reassign(
      @PathVariable UUID id,
      @RequestHeader(value = "If-Match", required = false) String version,
      @RequestBody Map<String, Object> b) {
    return service.reassign(current.get(), id, version, b);
  }
}
