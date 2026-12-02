package com.example.claims.payments;

import com.example.claims.common.Data;
import java.util.concurrent.TimeUnit;
import org.slf4j.*;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
@ConditionalOnProperty(
    name = "claims.payments-enabled",
    havingValue = "true",
    matchIfMissing = true)
public class OutboxPublisher {
  private static final Logger LOG = LoggerFactory.getLogger(OutboxPublisher.class);
  private final Data d;
  private final KafkaTemplate<String, String> kafka;

  public OutboxPublisher(Data d, KafkaTemplate<String, String> kafka) {
    this.d = d;
    this.kafka = kafka;
  }

  @Scheduled(fixedDelay = 3000, initialDelay = 5000)
  public void publish() {
    for (var row :
        d.db.queryForList(
            "select event_id,aggregate_id,payload::text from outbox_event where published_at is null and next_attempt_at<=now() order by occurred_at limit 20")) {
      try {
        kafka
            .send(
                "payments.requested.v1",
                row.get("aggregate_id").toString(),
                (String) row.get("payload"))
            .get(12, TimeUnit.SECONDS);
        d.db.update(
            "update outbox_event set published_at=now() where event_id=?", row.get("event_id"));
      } catch (Exception e) {
        if (e instanceof InterruptedException) Thread.currentThread().interrupt();
        d.db.update(
            "update outbox_event set retry_count=retry_count+1,next_attempt_at=now()+make_interval(secs => least(300,power(2,least(retry_count,8))::integer)) where event_id=?",
            row.get("event_id"));
        LOG.warn(
            "Payment event {} awaits retry: {}", row.get("event_id"), e.getClass().getSimpleName());
      }
    }
  }
}
