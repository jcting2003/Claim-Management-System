package com.example.claims.policies;

import com.example.claims.common.*;
import com.example.claims.identity.Actor;
import java.util.*;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/policies")
public class PolicyController {
  private final Data d;
  private final Actor.Current current;

  public PolicyController(Data d, Actor.Current current) {
    this.d = d;
    this.current = current;
  }

  @GetMapping
  public Map<String, Object> list(
      @RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "20") int size) {
    Actor a = current.get();
    a.require("CLAIMANT");
    return d.page(
        "select * from policy where claimant_id=? order by policy_number,id",
        List.of(a.id()),
        page,
        size);
  }

  @GetMapping("/{id}")
  public Map<String, Object> detail(@PathVariable UUID id) {
    Actor a = current.get();
    a.require("CLAIMANT");
    return Data.camel(d.one("select * from policy where id=? and claimant_id=?", id, a.id()));
  }
}
