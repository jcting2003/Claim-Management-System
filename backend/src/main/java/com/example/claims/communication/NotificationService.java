package com.example.claims.communication;

import com.example.claims.claims.ClaimAccess;
import com.example.claims.common.*;
import com.example.claims.identity.Actor;
import java.util.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Shared replies only, scoped using the same ownership rules as claim detail. */
@Service
public class NotificationService {
  private final Data d;

  public NotificationService(Data d) {
    this.d = d;
  }

  private static final String EVENTS =
      """
   (select id,claim_id,author_id as actor_id,'MESSAGE' as source,'MESSAGE' as kind,created_at,null::uuid as requirement_id,null::uuid as attachment_id
      from message where visibility='SHARED'
    union all
    select id,claim_id,actor_id,'ACTIVITY' as source,action as kind,created_at,requirement_id,attachment_id
      from audit_event where visibility='SHARED' and action in ('REQUEST_INFORMATION','RESPOND','DOCUMENT_UPLOADED','DOCUMENT_REJECTED','DOCUMENT_ACCEPTED','DOCUMENT_WAIVED','DOCUMENT_WAIVER_CLEARED')) e
   """;

  private String scope(Actor a, List<Object> args) {
    args.add(a.id());
    if (a.claimant()) {
      args.add(a.id());
      return "e.actor_id<>? and c.claimant_id=? and e.kind<>'DOCUMENT_UPLOADED'";
    }
    args.add(a.teamId());
    if (a.manager()) return "e.actor_id<>? and c.team_id=?";
    args.add(a.id());
    return "e.actor_id<>? and c.team_id=? and c.assignee_id=?";
  }

  public Map<String, Object> unread(Actor a, int page, int size) {
    List<Object> args = new ArrayList<>();
    String scope = scope(a, args);
    args.add(a.id());
    return d.page(
        "select e.id,e.source,e.kind,e.claim_id,c.reference,e.created_at,e.requirement_id,e.attachment_id from "
            + EVENTS
            + " join claim c on c.id=e.claim_id where "
            + scope
            + " and not exists(select 1 from notification_read r where r.user_id=? and r.source=e.source and r.event_id=e.id) order by e.created_at desc,e.id desc",
        args,
        page,
        size);
  }

  @Transactional
  public void seen(Actor a, UUID claim, String source, List<UUID> ids) {
    if (claim == null
        || source == null
        || !Set.of("MESSAGE", "ACTIVITY").contains(source)
        || ids == null
        || ids.size() > 100
        || ids.contains(null))
      throw ApiException.invalid("Provide a claim, source and up to 100 event IDs.");
    new ClaimAccess(d).read(a, claim);
    if (ids.isEmpty()) return;
    List<Object> args = new ArrayList<>();
    args.add(a.id());
    String scope = scope(a, args);
    args.add(claim);
    args.add(source);
    args.addAll(ids);
    String placeholders = String.join(",", Collections.nCopies(ids.size(), "?"));
    d.db.update(
        "insert into notification_read(user_id,source,event_id,claim_id) select ?,e.source,e.id,e.claim_id from "
            + EVENTS
            + " join claim c on c.id=e.claim_id where "
            + scope
            + " and c.id=? and e.source=? and e.id in ("
            + placeholders
            + ") on conflict do nothing",
        args.toArray());
  }

  @Transactional
  public void read(Actor a, String source, UUID id) {
    List<Object> args = new ArrayList<>();
    String scope = scope(a, args);
    args.add(source);
    args.add(id);
    var event =
        d.one(
            "select e.claim_id from "
                + EVENTS
                + " join claim c on c.id=e.claim_id where "
                + scope
                + " and e.source=? and e.id=?",
            args.toArray());
    d.db.update(
        "insert into notification_read(user_id,source,event_id,claim_id) values(?,?,?,?) on conflict do nothing",
        a.id(),
        source,
        id,
        event.get("claim_id"));
  }
}
