package com.example.claims.claims;

import com.example.claims.common.*;
import com.example.claims.identity.Actor;
import java.util.*;
import org.springframework.stereotype.Component;

@Component
public class ClaimAccess {
  private final Data d;

  public ClaimAccess(Data d) {
    this.d = d;
  }

  public Map<String, Object> read(Actor a, UUID id) {
    var c = d.one("select * from claim where id=?", id);
    boolean visible =
        a.claimant()
            ? a.id().equals(c.get("claimant_id"))
            : a.teamId().equals(c.get("team_id"))
                && (a.manager() || a.id().equals(c.get("assignee_id")));
    if (!visible) throw ApiException.missing();
    return c;
  }

  public Map<String, Object> locked(Actor a, UUID id) {
    var c = read(a, id);
    d.db.queryForList("select id from team where id=? for update", c.get("team_id"));
    d.db.queryForList("select id from claim where id=? for update", id);
    return read(a, id);
  }

  public void officer(Actor a, Map<String, Object> c) {
    a.require("OFFICER");
    if (!a.id().equals(c.get("assignee_id"))) throw ApiException.forbidden();
    int qualified =
        d.db.queryForObject(
            "select count(*) from officer_capability where officer_id=? and claim_type=? and readiness='QUALIFIED'",
            Integer.class,
            a.id(),
            c.get("claim_type"));
    if (qualified != 1) throw ApiException.forbidden();
  }

  public static void version(Map<String, Object> c, String version) {
    if (version == null) throw new ApiException(428, "VERSION_REQUIRED", "If-Match is required.");
    if (!version.equals("\"" + c.get("version") + "\""))
      throw new ApiException(
          412, "STALE_VERSION", "Claim changed. Refresh and review before retrying.");
  }
}
