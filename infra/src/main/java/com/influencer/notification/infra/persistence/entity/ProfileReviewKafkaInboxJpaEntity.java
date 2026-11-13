package com.influencer.notification.infra.persistence.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.LocalDateTime;
import java.util.UUID;

/** Processed-event marker for idempotent business profile review consumption. */
@Entity
@Table(name = "profile_review_kafka_inbox")
public class ProfileReviewKafkaInboxJpaEntity {

    @Id
    @Column(name = "event_id", nullable = false)
    private UUID eventId;

    @Column(name = "source_topic", nullable = false, length = 200)
    private String sourceTopic;

    @Column(name = "source_partition", nullable = false)
    private int sourcePartition;

    @Column(name = "source_offset", nullable = false)
    private long sourceOffset;

    @Column(name = "processed_at", nullable = false)
    private LocalDateTime processedAt;

    protected ProfileReviewKafkaInboxJpaEntity() {
    }
}
