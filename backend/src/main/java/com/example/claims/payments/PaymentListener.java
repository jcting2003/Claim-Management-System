package com.example.claims.payments;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;

@Component
@ConditionalOnProperty(
    name = "claims.payments-enabled",
    havingValue = "true",
    matchIfMissing = true)
public class PaymentListener {
  private final PaymentResults results;

  public PaymentListener(PaymentResults results) {
    this.results = results;
  }

  @KafkaListener(topics = {"payments.completed.v1", "payments.failed.v1"})
  public void receive(String value) {
    results.accept(value);
  }
}
