package com.influencer.notification.infra.messaging;

import org.apache.kafka.common.TopicPartition;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.listener.DeadLetterPublishingRecoverer;
import org.springframework.kafka.listener.DefaultErrorHandler;
import org.springframework.util.backoff.FixedBackOff;

/**
 * DLT cho business.profile.reviewed — cung chuan voi retention.events
 * (content-service): partition -1 de Kafka tu chon, IllegalArgument khong
 * retry, loi khac toi da 3 lan thuc thi truoc DLT.
 */
@Configuration
@ConditionalOnProperty(name = "app.profile-review.kafka-consumer-enabled",
        havingValue = "true")
public class ProfileReviewKafkaConfig {

    public static final String DLT_TOPIC = "business.profile.reviewed.DLT";

    @Bean
    public DefaultErrorHandler profileReviewKafkaErrorHandler(KafkaTemplate<String, String> kafkaTemplate) {
        DeadLetterPublishingRecoverer recoverer = new DeadLetterPublishingRecoverer(
                kafkaTemplate,
                (record, exception) -> new TopicPartition(DLT_TOPIC, -1)
        );
        recoverer.setFailIfSendResultIsError(true);

        DefaultErrorHandler handler = new DefaultErrorHandler(
                recoverer,
                new FixedBackOff(1_000L, 2L)
        );
        handler.addNotRetryableExceptions(IllegalArgumentException.class);
        return handler;
    }
}
