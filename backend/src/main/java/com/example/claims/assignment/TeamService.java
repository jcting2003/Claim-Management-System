package com.example.claims.assignment;

import com.example.claims.claims.*;
import com.example.claims.common.*;
import com.example.claims.identity.Actor;
import java.util.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class TeamService {
  private final Data d;
  private final ClaimAccess access;
  private final ClaimService claims;

  public TeamService(Data d, ClaimAccess access, ClaimService claims) {
    this.d = d;
    this.access = access;
    this.claims = claims;
  }

  public List<Map<String, Object>> officers(Actor a) {
    a.require("MANAGER");
    return d
        .db
        .queryForList(
            """
        select u.id,u.display_name,p.primary_specialism,p.capacity,
        (select count(*) from claim c where c.assignee_id=u.id and c.status in ('SUBMITTED','UNDER_REVIEW','INFORMATION_NEEDED')) active_claims
        from app_user u join officer_profile p on p.user_id=u.id where u.team_id=? order by u.display_name
        """,
            a.teamId())
        .stream()
        .map(
            r -> {
              var result = Data.camel(r);
              result.put(
                  "capabilities",
                  d
                      .db
                      .queryForList(
                          "select claim_type,readiness from officer_capability where officer_id=? order by claim_type",
                          r.get("id"))
                      .stream()
                      .map(Data::camel)
                      .toList());
              return result;
            })
        .toList();
  }

  private void lock(Actor a, UUID officer) {
    a.require("MANAGER");
    d.db.queryForList("select id from team where id=? for update", a.teamId());
    d.one(
        "select u.id from app_user u join officer_profile p on p.user_id=u.id where u.id=? and u.team_id=?",
        officer,
        a.teamId());
  }

  @Transactional
  public void capability(Actor a, UUID officer, String type, Map<String, Object> b) {
    lock(a, officer);
    if (!Set.of("MOTOR", "PROPERTY").contains(type))
      throw ApiException.invalid("Unknown claim type.");
    String ready = Data.text(b, "readiness", 20), reason = Data.text(b, "reason", 5000);
    if (!Set.of("QUALIFIED", "IN_TRAINING").contains(ready))
      throw ApiException.invalid("Unknown readiness.");
    if (ready.equals("IN_TRAINING")
        && d.db.queryForObject(
                "select count(*) from claim where assignee_id=? and claim_type=? and status in ('SUBMITTED','UNDER_REVIEW','INFORMATION_NEEDED')",
                Integer.class,
                officer,
                type)
            > 0)
      throw ApiException.conflict("Reassign active claims before removing this qualification.");
    d.db.update(
        "insert into officer_capability values(?,?,?) on conflict(officer_id,claim_type) do update set readiness=excluded.readiness",
        officer,
        type,
        ready);
    d.audit(
        null,
        a.teamId(),
        a.id(),
        "CAPABILITY_UPDATED",
        officer + " " + type + " " + ready + ": " + reason,
        "INTERNAL");
  }

  @Transactional
  public void capacity(Actor a, UUID officer, Map<String, Object> b) {
    lock(a, officer);
    Object raw = b.get("capacity");
    if (!(raw instanceof Integer capacity) || capacity < 0 || capacity > 100)
      throw ApiException.invalid("Capacity must be an integer from 0 to 100.");
    String reason = Data.text(b, "reason", 5000);
    d.db.update("update officer_profile set capacity=? where user_id=?", capacity, officer);
    d.audit(
        null,
        a.teamId(),
        a.id(),
        "CAPACITY_UPDATED",
        officer + " capacity=" + capacity + ": " + reason,
        "INTERNAL");
  }

  @Transactional
  public Map<String, Object> reassign(Actor a, UUID id, String version, Map<String, Object> b) {
    a.require("MANAGER");
    var c = access.locked(a, id);
    ClaimAccess.version(c, version);
    if (!ClaimRules.active((String) c.get("status")))
      throw ApiException.conflict("Only active review claims can be reassigned.");
    UUID officer;
    try {
      officer = UUID.fromString(Data.text(b, "officerId", 36));
    } catch (IllegalArgumentException e) {
      throw ApiException.invalid("Invalid officer ID.");
    }
    String reason = Data.text(b, "reason", 5000);
    var p =
        d.one(
            "select p.capacity from officer_profile p join app_user u on u.id=p.user_id join officer_capability cap on cap.officer_id=u.id where u.id=? and u.team_id=? and u.active and cap.claim_type=? and cap.readiness='QUALIFIED'",
            officer,
            a.teamId(),
            c.get("claim_type"));
    int load =
        d.db.queryForObject(
            "select count(*) from claim where assignee_id=? and id<>? and status in ('SUBMITTED','UNDER_REVIEW','INFORMATION_NEEDED')",
            Integer.class,
            officer,
            id);
    if (load >= (Integer) p.get("capacity"))
      throw ApiException.conflict("Selected officer is at capacity.");
    d.db.update(
        "update claim set assignee_id=?,version=version+1,updated_at=now() where id=?",
        officer,
        id);
    d.db.update("update officer_profile set last_assigned_at=now() where user_id=?", officer);
    d.audit(
        id,
        a.teamId(),
        a.id(),
        "REASSIGNED",
        c.get("assignee_id") + " -> " + officer + ": " + reason,
        "INTERNAL");
    return claims.detail(a, id);
  }
}
