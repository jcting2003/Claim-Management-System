package com.example.claims.payments;

import com.example.claims.common.Data;
import java.time.Instant;
import java.util.*;
import org.springframework.stereotype.Service;

@Service
public class PaymentService {
  private final Data d;

  public PaymentService(Data d) {
    this.d = d;
  }

  public void request(Map<String, Object> claim) {
    UUID request = UUID.randomUUID(), event = UUID.randomUUID();
    String recipient = "demo-beneficiary:" + claim.get("claimant_id");
    d.db.update(
        "insert into payment_request(id,claim_id,recipient_ref,amount,currency) values(?,?,?,?,?)",
        request,
        claim.get("id"),
        recipient,
        claim.get("approved_amount"),
        claim.get("currency"));
    var payload =
        Map.of(
            "paymentRequestId",
            request,
            "claimId",
            claim.get("id"),
            "recipientRef",
            recipient,
            "amount",
            claim.get("approved_amount").toString(),
            "currency",
            claim.get("currency"));
    var envelope =
        Map.of(
            "eventId",
            event,
            "eventType",
            "PaymentRequested",
            "schemaVersion",
            1,
            "occurredAt",
            Instant.now().toString(),
            "correlationId",
            claim.get("id"),
            "payload",
            payload);
    d.db.update(
        "insert into outbox_event(event_id,aggregate_id,event_type,payload) values(?,?,?,?::jsonb)",
        event,
        request,
        "PaymentRequested",
        d.json(envelope));
  }
}
