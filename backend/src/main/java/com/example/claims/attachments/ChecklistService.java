package com.example.claims.attachments;

import com.example.claims.claims.*;
import com.example.claims.common.*;
import com.example.claims.identity.Actor;
import java.util.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.*;

@Service
public class ChecklistService {
  private final Data d;
  private final ClaimAccess access;
  private final Idempotency idem;

  public ChecklistService(Data d, ClaimAccess access, Idempotency idem) {
    this.d = d;
    this.access = access;
    this.idem = idem;
  }

  List<Map<String, Object>> rows(String sql, Object... args) {
    return d.db.queryForList(sql, args).stream().map(Data::camel).toList();
  }

  @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
  public Map<String, Object> get(Actor actor, UUID claim) {
    var c = access.read(actor, claim);
    boolean active = ClaimRules.active((String) c.get("status"));
    var result = new LinkedHashMap<String, Object>();
    result.put("id", claim);
    result.put("version", c.get("version"));
    result.put("legacy", c.get("legacy_checklist"));
    result.put(
        "canReview",
        active
            && actor.id().equals(c.get("assignee_id"))
            && Boolean.TRUE.equals(
                d.db.queryForObject(
                    "select exists(select 1 from officer_capability where officer_id=? and claim_type=? and readiness='QUALIFIED')",
                    Boolean.class,
                    actor.id(),
                    c.get("claim_type"))));
    result.put("canDefer", active && actor.claimant());
    result.put(
        "pic",
        c.get("assignee_id") == null
            ? null
            : Data.camel(
                d.one("select display_name from app_user where id=?", c.get("assignee_id"))));
    var items =
        rows(
            "select id,code,title,guidance,required,status,deferred,defer_reason,waived,waiver_reason from document_requirement_state where claim_id=? order by ordinal",
            claim);
    var files =
        rows(
            "select "
                + AttachmentService.FIELDS
                + " from attachment where claim_id=? order by created_at,id",
            claim);
    var reviews =
        rows(
            "select v.id,v.requirement_id,v.attachment_id,v.decision,v.reason,u.display_name as reviewer_name,v.created_at from document_review v join app_user u on u.id=v.reviewer_id where claim_id=? order by created_at,v.id",
            claim);
    int required = 0, satisfied = 0;
    for (var item : items) {
      item.put(
          "files",
          files.stream().filter(f -> item.get("id").equals(f.get("requirementId"))).toList());
      item.put(
          "reviews",
          reviews.stream().filter(r -> item.get("id").equals(r.get("requirementId"))).toList());
      if (Boolean.TRUE.equals(item.get("required"))) {
        required++;
        if (Set.of("ACCEPTED", "WAIVED").contains(item.get("status"))) satisfied++;
      }
    }
    result.put("items", items);
    result.put("requiredCount", required);
    result.put("acceptedCount", satisfied);
    result.put("approvalBlocked", satisfied != required);
    result.put(
        "events",
        rows(
            "select id,action,detail,created_at,requirement_id,attachment_id from audit_event where claim_id=? and requirement_id is not null and visibility='SHARED' order by created_at,id",
            claim));
    return result;
  }

  static void editable(Map<String, Object> claim, String version) {
    ClaimAccess.version(claim, version);
    if (!ClaimRules.active((String) claim.get("status")))
      throw ApiException.conflict("Documents are read-only after a decision.");
  }

  void changed(
      Actor actor, Map<String, Object> claim, UUID item, UUID file, String action, String detail) {
    d.db.update("update claim set version=version+1,updated_at=now() where id=?", claim.get("id"));
    d.db.update(
        "insert into audit_event(id,claim_id,team_id,actor_id,action,detail,requirement_id,attachment_id) values(?,?,?,?,?,?,?,?)",
        UUID.randomUUID(),
        claim.get("id"),
        claim.get("team_id"),
        actor.id(),
        action,
        detail,
        item,
        file);
  }

  private String reason(String raw, boolean required) {
    String s = raw == null ? "" : raw.strip();
    if ((required && s.isEmpty()) || s.length() > 2000)
      throw ApiException.invalid("Supply a reason of up to 2000 characters.");
    return s.isEmpty() ? null : s;
  }

  @Transactional
  public Map<String, Object> defer(
      Actor actor, UUID claim, UUID item, String version, ChecklistController.Deferral body) {
    var c = access.locked(actor, claim);
    actor.require("CLAIMANT");
    editable(c, version);
    var row =
        d.one("select * from document_requirement_state where claim_id=? and id=?", claim, item);
    if (body.deferred() == null
        || !Boolean.TRUE.equals(row.get("required"))
        || !Set.of("DEFERRED", "NEEDED").contains(row.get("status")))
      throw ApiException.invalid("Only a missing required document can be deferred.");
    var note = reason(body.reason(), false);
    d.db.update(
        "update document_requirement set deferred=?,defer_reason=? where id=?",
        body.deferred(),
        body.deferred() ? note : null,
        item);
    changed(
        actor,
        c,
        item,
        null,
        "DOCUMENT_DEFERRAL",
        body.deferred() ? "Document deferred." : "Deferral cleared.");
    return get(actor, claim);
  }

  @Transactional
  public Map<String, Object> waive(
      Actor actor,
      UUID claim,
      UUID item,
      String version,
      String key,
      ChecklistController.Waiver body) {
    var c = access.locked(actor, claim);
    access.officer(actor, c);
    return idem.run(
        actor.id(),
        claim + ":waiver:" + item,
        key,
        body,
        () -> {
          editable(c, version);
          var row =
              d.one("select * from document_requirement where claim_id=? and id=?", claim, item);
          if (body.waived() == null || !Boolean.TRUE.equals(row.get("required")))
            throw ApiException.invalid("Select a required document and a waiver decision.");
          if (body.waived().equals(row.get("waived")))
            throw ApiException.conflict("This waiver decision is already recorded.");
          String note = reason(body.reason(), true);
          d.db.update(
              "update document_requirement set waived=?,waiver_reason=? where id=?",
              body.waived(),
              body.waived() ? note : null,
              item);
          changed(
              actor,
              c,
              item,
              null,
              body.waived() ? "DOCUMENT_WAIVED" : "DOCUMENT_WAIVER_CLEARED",
              note);
          return get(actor, claim);
        });
  }

  @Transactional
  public Map<String, Object> review(
      Actor actor,
      UUID claim,
      UUID file,
      String version,
      String key,
      ChecklistController.Review body) {
    var c = access.locked(actor, claim);
    access.officer(actor, c);
    return idem.run(
        actor.id(),
        claim + ":review:" + file,
        key,
        body,
        () -> {
          editable(c, version);
          var row = d.one("select * from attachment where claim_id=? and id=?", claim, file);
          if (!Boolean.TRUE.equals(row.get("current")))
            throw ApiException.conflict("Superseded documents cannot be reviewed.");
          if (!"ACCEPT".equals(body.decision()) && !"REJECT".equals(body.decision()))
            throw ApiException.invalid("Choose ACCEPT or REJECT.");
          boolean reject = "REJECT".equals(body.decision());
          String status = reject ? "REJECTED" : "ACCEPTED";
          if (status.equals(row.get("review_status")))
            throw ApiException.conflict("This file decision is already recorded.");
          String note =
              reason(body.reason(), reject || !"PENDING".equals(row.get("review_status")));
          UUID item = (UUID) row.get("requirement_id");
          d.db.update(
              "insert into document_review(id,claim_id,requirement_id,attachment_id,reviewer_id,decision,reason) values(?,?,?,?,?,?,?)",
              UUID.randomUUID(),
              claim,
              item,
              file,
              actor.id(),
              body.decision(),
              note);
          d.db.update(
              "update attachment set review_status=?,review_reason=? where id=?",
              status,
              note,
              file);
          changed(
              actor,
              c,
              item,
              file,
              "DOCUMENT_" + status,
              note == null ? "Document accepted." : note);
          return get(actor, claim);
        });
  }
}
