# Payment event contract

Kafka is used only for the external payments boundary. The claims backend commits approval and an outbox event atomically, then publishes asynchronously. The simulator has no access to PostgreSQL and stores its deduplication records in its own SQLite volume.

| Topic | Event type | Producer |
| --- | --- | --- |
| payments.requested.v1 | PaymentRequested | Claims outbox |
| payments.completed.v1 | PaymentCompleted | External department or local simulator |
| payments.failed.v1 | PaymentFailed | External department |

Keys are paymentRequestId. Each envelope has eventId (UUID), eventType, schemaVersion (1), occurredAt (UTC), correlationId (claim UUID), and payload.

```json
{
  "eventId": "3c42d4ec-4944-42fe-afc9-5db178789290",
  "eventType": "PaymentRequested",
  "schemaVersion": 1,
  "occurredAt": "2026-12-02T08:00:00Z",
  "correlationId": "b6f0401b-35d5-4fca-8f91-e6347c54ac57",
  "payload": {
    "paymentRequestId": "e97c24b5-5b8c-46ef-97d8-1c8f89a26caf",
    "claimId": "b6f0401b-35d5-4fca-8f91-e6347c54ac57",
    "amount": "38000.00",
    "currency": "THB",
    "recipientRef": "demo-beneficiary:claimant-reference"
  }
}
```

A completion retains all payload identity fields and adds paymentReference and completedAt. It has a new eventId and eventType PaymentCompleted. A failure retains the same identity fields and adds failureCode, with eventType PaymentFailed. Never send bank details or evidence on these topics.

## Delivery and recovery

Delivery is at least once. The outbox publisher sends bounded batches and marks published only after broker acknowledgement. Broker outages leave records pending with exponential retry capped at five minutes. A crash between publish and marking can repeat the event.

The simulator persists its response before publishing it and commits the Kafka offset only after publication. Repeated requests, including after restart, return the original completion. Conflicting payloads for the same request are rejected. This is a simulation, not a banking integration.

The backend locks the claim/payment, verifies the exact business identity and amount, applies the result and records the inbox event in one PostgreSQL transaction. The consumer acknowledges only after that method returns. Duplicate successful confirmations cannot settle twice. A late failure cannot reverse settlement; a completion can resolve an earlier failure. Conflicting payment references and mismatched amounts are rejected.

Failed backend consumption retries twice, then publishes to the source topic suffixed `.DLT`. Failure to publish to the dead-letter topic is itself retried; the source record must not be silently discarded. The simulator uses `payments.requested.v1.DLT` for invalid requests. Operator-facing retry/reconciliation screens are outside this version; retain the request identifier when investigating a failure.

Stop the simulator to demonstrate Approved awaiting payment. Restart it to allow queued requests to settle. Never delete Docker volumes as a routine restart step: they contain claims, evidence, Kafka offsets and simulator deduplication records.
