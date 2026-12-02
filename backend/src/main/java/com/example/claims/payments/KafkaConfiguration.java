package com.example.claims.payments;

import org.apache.kafka.clients.admin.NewTopic;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.*;
import org.springframework.kafka.config.TopicBuilder;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.listener.*;
import org.springframework.util.backoff.FixedBackOff;

@Configuration
@ConditionalOnProperty(
    name = "claims.payments-enabled",
    havingValue = "true",
    matchIfMissing = true)
public class KafkaConfiguration {
  @Bean
  NewTopic requested() {
    return TopicBuilder.name("payments.requested.v1").partitions(1).replicas(1).build();
  }

  @Bean
  NewTopic completed() {
    return TopicBuilder.name("payments.completed.v1").partitions(1).replicas(1).build();
  }

  @Bean
  NewTopic failed() {
    return TopicBuilder.name("payments.failed.v1").partitions(1).replicas(1).build();
  }

  @Bean
  NewTopic completedDlt() {
    return TopicBuilder.name("payments.completed.v1.DLT").partitions(1).replicas(1).build();
  }

  @Bean
  NewTopic failedDlt() {
    return TopicBuilder.name("payments.failed.v1.DLT").partitions(1).replicas(1).build();
  }

  @Bean
  DefaultErrorHandler paymentErrorHandler(KafkaTemplate<String, String> template) {
    var recoverer = new DeadLetterPublishingRecoverer(template);
    recoverer.setFailIfSendResultIsError(true);
    return new DefaultErrorHandler(recoverer, new FixedBackOff(1000, 2));
  }
}
