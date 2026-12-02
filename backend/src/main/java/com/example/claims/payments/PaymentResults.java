package com.example.claims.payments;

import com.example.claims.claims.ClaimRules;
import com.example.claims.common.*;
import com.fasterxml.jackson.databind.JsonNode;
import java.math.BigDecimal;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class PaymentResults {
  private final Data d;

  public PaymentResults(Data d) {
    this.d = d;
  }

  @Transactional
  public void accept(String value) {
    JsonNode event;
    try {
      event = d.json.readTree(value);
    } catch (Exception e) {
      throw ApiException.invalid("Malformed payment event.");
    }
    if (event == null || event.path("schemaVersion").asInt() != 1)
      throw ApiException.invalid("Unsupported payment schema.");
    UUID eventId = uuid(event, "eventId");
    String type = text(event, "eventType");
    if (!Set.of("PaymentCompleted", "PaymentFailed").contains(type))
      throw ApiException.invalid("Unknown payment result type.");
    if (d.db.queryForObject(
            "select count(*) from processed_event where consumer_name='payments' and event_id=?",
            Integer.class,
            eventId)
        > 0) return;
    JsonNode payload = event.path("payload");
    UUID requestId = uuid(payload, "paymentRequestId");
    var initial =
        d.one(
            "select p.claim_id,c.team_id from payment_request p join claim c on c.id=p.claim_id where p.id=?",
            requestId);
    d.db.queryForList("select id from team where id=? for update", initial.get("team_id"));
    var claim = d.one("select * from claim where id=? for update", initial.get("claim_id"));
    var request = d.one("select * from payment_request where id=? for update", requestId);
    if (d.db.queryForObject(
            "select count(*) from processed_event where consumer_name='payments' and event_id=?",
            Integer.class,
            eventId)
        > 0) return;
    BigDecimal amount = Money.positive(text(payload, "amount"), text(payload, "currency"));
    if (!uuid(payload, "claimId").equals(request.get("claim_id"))
        || !text(payload, "recipientRef").equals(request.get("recipient_ref"))
        || !text(payload, "currency").equals(request.get("currency"))
        || amount.compareTo((BigDecimal) request.get("amount")) != 0)
      throw ApiException.conflict("Payment confirmation does not match the approved request.");
    if (type.equals("PaymentCompleted")) {
      String reference = text(payload, "paymentReference");
      if (reference.length() > 200) throw ApiException.invalid("Payment reference too long.");
      Instant completed;
      try {
        completed = Instant.parse(text(payload, "completedAt"));
      } catch (Exception e) {
        throw ApiException.invalid("Invalid payment completion time.");
      }
      if (completed.isAfter(Instant.now().plusSeconds(60)))
        throw ApiException.invalid("Payment completion cannot be in the future.");
      if (request.get("status").equals("COMPLETED")) {
        if (!reference.equals(request.get("payment_reference")))
          throw ApiException.conflict("Conflicting payment confirmation.");
      } else {
        ClaimRules.next((String) claim.get("status"), "settle");
        d.db.update(
            "update payment_request set status='COMPLETED',payment_reference=?,completed_at=?,last_error=null where id=?",
            reference,
            Timestamp.from(completed),
            requestId);
        d.db.update(
            "update claim set status='SETTLED',version=version+1,updated_at=now() where id=?",
            claim.get("id"));
        d.audit(
            (UUID) claim.get("id"),
            (UUID) claim.get("team_id"),
            null,
            "SETTLED",
            "Full payment completed. Reference: " + reference,
            "SHARED");
      }
    } else if (!request.get("status").equals("COMPLETED")) {
      String error = text(payload, "failureCode");
      if (error.length() > 200) throw ApiException.invalid("Failure code too long.");
      d.db.update(
          "update payment_request set status='FAILED',last_error=? where id=?", error, requestId);
      d.audit(
          (UUID) claim.get("id"),
          (UUID) claim.get("team_id"),
          null,
          "PAYMENT_FAILED",
          error,
          "INTERNAL");
    }
    d.db.update(
        "insert into processed_event(consumer_name,event_id) values('payments',?)", eventId);
  }

  private String text(JsonNode node, String field) {
    if (!node.path(field).isTextual() || node.path(field).asText().isBlank())
      throw ApiException.invalid("Missing payment field: " + field);
    return node.path(field).asText();
  }

  private UUID uuid(JsonNode node, String field) {
    try {
      return UUID.fromString(text(node, field));
    } catch (IllegalArgumentException e) {
      throw ApiException.invalid("Invalid payment identifier: " + field);
    }
  }
}
