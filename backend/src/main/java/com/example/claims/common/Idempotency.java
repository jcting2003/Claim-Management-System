package com.example.claims.common;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.*;
import java.util.function.Supplier;
import org.springframework.stereotype.Component;

@Component
public class Idempotency {
  private final Data d;

  public Idempotency(Data d) {
    this.d = d;
  }

  @SuppressWarnings("unchecked")
  public Map<String, Object> run(
      UUID actor, String operation, String key, Object body, Supplier<Map<String, Object>> work) {
    if (key == null || key.isBlank() || key.length() > 128)
      throw ApiException.invalid("Idempotency-Key is required (maximum 128 characters).");
    String canonical = d.json(body);
    String hash;
    try {
      hash =
          HexFormat.of()
              .formatHex(
                  MessageDigest.getInstance("SHA-256")
                      .digest(canonical.getBytes(StandardCharsets.UTF_8)));
    } catch (Exception e) {
      throw new IllegalStateException(e);
    }
    d.db.queryForList(
        "select pg_advisory_xact_lock(hashtextextended(?,0))", actor + ":" + operation + ":" + key);
    var prior =
        d.db.queryForList(
            "select request_hash,response::text from idempotency_record where actor_id=? and operation=? and key=?",
            actor,
            operation,
            key);
    if (!prior.isEmpty()) {
      if (!hash.equals(prior.getFirst().get("request_hash")))
        throw ApiException.conflict("Idempotency key was already used for different input.");
      try {
        return d.json.readValue((String) prior.getFirst().get("response"), Map.class);
      } catch (Exception e) {
        throw new IllegalStateException(e);
      }
    }
    Map<String, Object> result = work.get();
    d.db.update(
        "insert into idempotency_record(actor_id,operation,key,request_hash,resource_id,response) values(?,?,?,?,?,?::jsonb)",
        actor,
        operation,
        key,
        hash,
        UUID.fromString(result.get("id").toString()),
        d.json(result));
    return result;
  }
}
