package com.example.claims.claims;

import com.example.claims.assignment.AssignmentService;
import com.example.claims.common.*;
import com.example.claims.identity.Actor;
import com.example.claims.payments.PaymentService;
import java.sql.Timestamp;
import java.time.*;
import java.util.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class ClaimService {
  private final com.example.claims.attachments.DocumentTemplates templates;
  private final Data d;
  private final ClaimAccess access;
  private final AssignmentService assignment;
  private final Idempotency idem;
  private final PaymentService payments;

  public ClaimService(
      Data d,
      ClaimAccess access,
      AssignmentService assignment,
      Idempotency idem,
      PaymentService payments,
      com.example.claims.attachments.DocumentTemplates templates) {
    this.templates = templates;
    this.d = d;
    this.access = access;
    this.assignment = assignment;
    this.idem = idem;
    this.payments = payments;
  }

  @Transactional
  public Map<String, Object> create(Actor a, Map<String, Object> body, String key) {
    a.require("CLAIMANT");
    return idem.run(
        a.id(),
        "create-claim",
        key,
        new TreeMap<>(body),
        () -> {
          if (!Set.of(
                  "policyId",
                  "incidentAt",
                  "location",
                  "description",
                  "incidentType",
                  "checklistVersion",
                  "documentDeclarations")
              .containsAll(body.keySet()))
            throw ApiException.invalid("Unknown claim submission field.");
          UUID policy;
          Instant incident;
          try {
            policy = UUID.fromString(Data.text(body, "policyId", 36));
            incident = Instant.parse(Data.text(body, "incidentAt", 40));
          } catch (IllegalArgumentException | DateTimeException e) {
            throw ApiException.invalid("Invalid policy identifier or incident date.");
          }
          var p = d.one("select * from policy where id=? and claimant_id=?", policy, a.id());
          if (incident.isAfter(Instant.now())
              || incident.isBefore(((Timestamp) p.get("coverage_start")).toInstant())
              || !incident.isBefore(((Timestamp) p.get("coverage_end")).toInstant()))
            throw ApiException.invalid(
                "Incident must be in the policy coverage period and not in the future.");
          UUID team =
              (UUID)
                  d.one("select id from team where market_code=?", p.get("market_code")).get("id");
          d.db.queryForList("select id from team where id=? for update", team);
          UUID id = UUID.randomUUID();
          String reference =
              "CLM-"
                  + Year.now(ZoneOffset.UTC)
                  + "-"
                  + String.format(
                      "%06d", d.db.queryForObject("select nextval('claim_reference')", Long.class));
          d.db.update(
              "insert into claim(id,reference,policy_id,claimant_id,team_id,market_code,claim_type,currency,status,incident_at,location,description,policy_snapshot) values(?,?,?,?,?,?,?,?,'SUBMITTED',?,?,?,?::jsonb)",
              id,
              reference,
              policy,
              a.id(),
              team,
              p.get("market_code"),
              p.get("claim_type"),
              p.get("currency"),
              Timestamp.from(incident),
              Data.text(body, "location", 300),
              Data.text(body, "description", 5000),
              d.json(Data.camel(p)));
          templates.snapshot(id, p, body);
          d.audit(id, team, a.id(), "SUBMITTED", "Claim received.", "SHARED");
          assignment.assign(team, id);
          return detail(a, id);
        });
  }

  public Map<String, Object> detail(Actor a, UUID id) {
    var row = access.read(a, id);
    var result = Data.camel(row);
    result.remove("policySnapshot");
    try {
      result.put("policy", d.json.readTree(row.get("policy_snapshot").toString()));
    } catch (Exception e) {
      throw new IllegalStateException(e);
    }
    var requests =
        d.db.queryForList(
            "select id,question,requested_at from information_request where claim_id=? and responded_at is null",
            id);
    result.put(
        "openInformationRequest", requests.isEmpty() ? null : Data.camel(requests.getFirst()));
    var payment =
        d.db.queryForList(
            "select status,amount,currency,payment_reference,completed_at,last_error from payment_request where claim_id=?",
            id);
    Map<String, Object> paymentView = payment.isEmpty() ? null : Data.camel(payment.getFirst());
    if (a.claimant() && paymentView != null) {
      paymentView.remove("lastError");
      if (paymentView.get("status").equals("FAILED")) paymentView.put("status", "PENDING");
    }
    result.put("payment", paymentView);
    String state = (String) row.get("status");
    List<String> actions = new ArrayList<>(List.of("ADD_MESSAGE"));
    if (ClaimRules.active(state)) actions.add("UPLOAD_EVIDENCE");
    if (a.claimant()) {
      for (String field : List.of("estimatedAmount", "assigneeId", "teamId", "decidedBy"))
        result.remove(field);
      if (state.equals("INFORMATION_NEEDED")) actions.add("RESPOND");
    } else if (!a.manager()) {
      if (state.equals("SUBMITTED")) actions.add("START_REVIEW");
      if (state.equals("UNDER_REVIEW"))
        actions.addAll(List.of("REQUEST_INFORMATION", "APPROVE", "REJECT"));
    } else if (ClaimRules.active(state)) actions.add("REASSIGN");
    result.put("allowedActions", actions);
    result.put(
        "statusLabel",
        switch (state) {
          case "INFORMATION_NEEDED" -> "Information needed";
          case "APPROVED" -> "Approved — awaiting payment";
          default -> state.substring(0, 1) + state.substring(1).toLowerCase().replace('_', ' ');
        });
    result.put(
        "nextAction",
        Map.of(
            "actor",
            state.equals("INFORMATION_NEEDED")
                ? "CLAIMANT"
                : state.equals("APPROVED")
                    ? "PAYMENTS"
                    : ClaimRules.active(state) ? "STAFF" : "NONE",
            "message",
            switch (state) {
              case "SUBMITTED" -> "Your claim is awaiting review.";
              case "UNDER_REVIEW" -> "We are reviewing your claim.";
              case "INFORMATION_NEEDED" -> "Please respond to the information request.";
              case "APPROVED" -> "Payment is being handled by the payments department.";
              case "SETTLED" -> "Payment has been completed.";
              default -> "See the decision explanation.";
            }));
    return result;
  }

  public Map<String, Object> list(
      Actor a, int page, int size, String status, String type, String assignmentFilter) {
    List<Object> args = new ArrayList<>();
    String scope;
    if (a.claimant()) {
      scope = "claimant_id=?";
      args.add(a.id());
    } else {
      scope = "team_id=?";
      args.add(a.teamId());
    }
    if (status != null) {
      scope += " and status=?";
      args.add(status);
    }
    if (type != null) {
      scope += " and claim_type=?";
      args.add(type);
    }
    if ("mine".equals(assignmentFilter)) {
      scope += " and assignee_id=?";
      args.add(a.id());
    } else if ("unassigned".equals(assignmentFilter)) scope += " and assignee_id is null";
    return d.page(
        "select id,reference,claim_type,status,created_at,updated_at from claim where "
            + scope
            + " order by created_at desc,id",
        args,
        page,
        size);
  }

  @Transactional
  public Map<String, Object> command(
      Actor a, UUID id, String version, String key, String action, Map<String, Object> body) {
    access.read(a, id);
    if (Set.of("approve", "reject", "respond").contains(action))
      return idem.run(
          a.id(),
          id + ":" + action,
          key,
          new TreeMap<>(body),
          () -> perform(a, id, version, action, body));
    return perform(a, id, version, action, body);
  }

  private Map<String, Object> perform(
      Actor a, UUID id, String version, String action, Map<String, Object> body) {
    var c = access.locked(a, id);
    ClaimAccess.version(c, version);
    UUID team = (UUID) c.get("team_id");
    if (action.equals("respond")) {
      a.require("CLAIMANT");
    } else access.officer(a, c);
    String next = ClaimRules.next((String) c.get("status"), action);
    String explanation = "";
    switch (action) {
      case "request-information" -> {
        explanation = Data.text(body, "question", 5000);
        d.db.update(
            "insert into information_request(id,claim_id,question,requested_by) values(?,?,?,?)",
            UUID.randomUUID(),
            id,
            explanation,
            a.id());
      }
      case "respond" -> {
        UUID request;
        try {
          request = UUID.fromString(Data.text(body, "requestId", 36));
        } catch (IllegalArgumentException e) {
          throw ApiException.invalid("Invalid request identifier.");
        }
        d.one(
            "select id from information_request where id=? and claim_id=? and responded_at is null",
            request,
            id);
        String response = body.get("response") instanceof String s ? s.strip() : "";
        if (response.length() > 5000) throw ApiException.invalid("Response is too long.");
        Object raw = body.getOrDefault("attachmentIds", List.of());
        if (!(raw instanceof List<?> ids) || ids.size() > 10)
          throw ApiException.invalid("Invalid attachment list.");
        if (response.isBlank() && ids.isEmpty())
          throw ApiException.invalid("Supply a response or evidence.");
        for (Object attachment : ids) {
          UUID file;
          try {
            file = UUID.fromString(attachment.toString());
          } catch (Exception e) {
            throw ApiException.invalid("Invalid attachment ID.");
          }
          d.one("select id from attachment where id=? and claim_id=?", file, id);
          d.db.update(
              "update attachment set request_id=coalesce(request_id,?) where id=?", request, file);
          d.db.update(
              "insert into information_request_attachment(request_id,attachment_id) values(?,?) on conflict do nothing",
              request,
              file);
        }
        d.db.update(
            "update information_request set response_text=?,responded_at=now() where id=?",
            response,
            request);
        explanation = response;
      }
      case "approve" -> {
        if (Boolean.TRUE.equals(
            d.db.queryForObject(
                "select exists(select 1 from document_requirement_state where claim_id=? and required and status not in ('ACCEPTED','WAIVED'))",
                Boolean.class,
                id)))
          throw new ApiException(
              409,
              "DOCUMENTS_OUTSTANDING",
              "Accept or waive all required documents before approving.");
        explanation = Data.text(body, "explanation", 5000);
        var amount =
            Money.positive(Data.text(body, "approvedAmount", 30), (String) c.get("currency"));
        d.db.update(
            "update claim set approved_amount=?,decision_reason=?,decided_at=now(),decided_by=? where id=?",
            amount,
            explanation,
            a.id(),
            id);
      }
      case "reject" -> {
        explanation = Data.text(body, "reason", 5000);
        d.db.update(
            "update claim set decision_reason=?,decided_at=now(),decided_by=? where id=?",
            explanation,
            a.id(),
            id);
      }
      default -> {}
    }
    d.db.update(
        "update claim set status=?,version=version+1,updated_at=now() where id=?", next, id);
    d.audit(id, team, a.id(), action.toUpperCase().replace('-', '_'), explanation, "SHARED");
    if (action.equals("approve")) payments.request(d.one("select * from claim where id=?", id));
    return detail(a, id);
  }

  @Transactional
  public Map<String, Object> estimate(Actor a, UUID id, String version, Map<String, Object> body) {
    var c = access.locked(a, id);
    access.officer(a, c);
    ClaimAccess.version(c, version);
    if (!Set.of("UNDER_REVIEW", "INFORMATION_NEEDED").contains(c.get("status")))
      throw ApiException.conflict("Estimate requires an active review.");
    Object amount = body.get("amount");
    var value =
        amount == null ? null : Money.positive(amount.toString(), (String) c.get("currency"));
    String reason = Data.text(body, "rationale", 5000);
    d.db.update(
        "update claim set estimated_amount=?,version=version+1,updated_at=now() where id=?",
        value,
        id);
    d.audit(id, (UUID) c.get("team_id"), a.id(), "ESTIMATE_UPDATED", reason, "INTERNAL");
    return detail(a, id);
  }

  public Map<String, Object> timeline(Actor a, UUID id, int page, int size) {
    access.read(a, id);
    return d.page(
        "select id,action,detail,created_at from audit_event where claim_id=?"
            + (a.claimant() ? " and visibility='SHARED'" : "")
            + " order by created_at,id",
        List.of(id),
        page,
        size);
  }
}
