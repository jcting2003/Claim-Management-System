package com.example.claims.reporting;

import com.example.claims.identity.Actor;
import java.time.Instant;
import java.util.*;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/teams/me")
public class ReportingController {
  private final ReportingService service;
  private final Actor.Current current;

  public ReportingController(ReportingService service, Actor.Current current) {
    this.service = service;
    this.current = current;
  }

  @GetMapping("/workload")
  public Map<String, Object> workload() {
    return service.workload(current.get());
  }

  @GetMapping("/exposure")
  public List<Map<String, Object>> exposure() {
    return service.exposure(current.get());
  }

  @GetMapping("/performance")
  public Map<String, Object> performance(
      @RequestParam(required = false) Instant from, @RequestParam(required = false) Instant to) {
    return service.performance(current.get(), from, to);
  }
}
