package com.example.claims.common;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.sql.Timestamp;
import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

@Component
public class Data {
  public final JdbcTemplate db;
  public final ObjectMapper json;

  public Data(JdbcTemplate db, ObjectMapper json) {
    this.db = db;
    this.json = json;
  }

  public Map<String, Object> one(String sql, Object... args) {
    var rows = db.queryForList(sql, args);
    if (rows.isEmpty()) throw ApiException.missing();
    return rows.getFirst();
  }

  public String json(Object o) {
    try {
      return json.writeValueAsString(o);
    } catch (Exception e) {
      throw new IllegalStateException(e);
    }
  }

  public Map<String, Object> page(String sql, List<Object> args, int page, int size) {
    if (page < 0 || page > 100000 || size < 1 || size > 100)
      throw ApiException.invalid("Page must be nonnegative and size between 1 and 100.");
    long count =
        db.queryForObject("select count(*) from (" + sql + ") items", Long.class, args.toArray());
    var parameters = new ArrayList<>(args);
    parameters.add(size);
    parameters.add((long) page * size);
    return Map.of(
        "items",
        db.queryForList(sql + " limit ? offset ?", parameters.toArray()).stream()
            .map(Data::camel)
            .toList(),
        "page",
        page,
        "size",
        size,
        "totalElements",
        count,
        "totalPages",
        (count + size - 1) / size);
  }

  public static Map<String, Object> camel(Map<String, Object> row) {
    Map<String, Object> result = new LinkedHashMap<>();
    row.forEach(
        (k, v) -> {
          StringBuilder key = new StringBuilder();
          boolean upper = false;
          for (char c : k.toCharArray()) {
            if (c == '_') {
              upper = true;
              continue;
            }
            key.append(upper ? Character.toUpperCase(c) : c);
            upper = false;
          }
          if (v instanceof Timestamp t) v = t.toInstant().toString();
          if (v instanceof java.math.BigDecimal n) v = n.toPlainString();
          result.put(key.toString(), v);
        });
    return result;
  }

  public static String text(Map<String, Object> body, String name, int max) {
    Object raw = body.get(name);
    if (!(raw instanceof String s) || s.isBlank() || s.length() > max)
      throw ApiException.invalid(name + " is required and must be at most " + max + " characters.");
    return s.strip();
  }

  public void audit(
      UUID claim, UUID team, UUID actor, String action, String detail, String visibility) {
    db.update(
        "insert into audit_event(id,claim_id,team_id,actor_id,action,detail,visibility) values(?,?,?,?,?,?,?)",
        UUID.randomUUID(),
        claim,
        team,
        actor,
        action,
        detail,
        visibility);
  }
}
