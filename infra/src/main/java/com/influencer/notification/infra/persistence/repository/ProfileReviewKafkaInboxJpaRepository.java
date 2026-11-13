package com.influencer.notification.infra.persistence.repository;

import com.influencer.notification.infra.persistence.entity.ProfileReviewKafkaInboxJpaEntity;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.UUID;

public interface ProfileReviewKafkaInboxJpaRepository
        extends JpaRepository<ProfileReviewKafkaInboxJpaEntity, UUID> {

    @Modifying
    @Query(value = "INSERT INTO profile_review_kafka_inbox "
            + "(event_id, source_topic, source_partition, source_offset, processed_at) "
            + "VALUES (:eventId, :topic, :partition, :offset, CURRENT_TIMESTAMP) "
            + "ON CONFLICT (event_id) DO NOTHING", nativeQuery = true)
    int claimIfAbsent(@Param("eventId") UUID eventId,
                      @Param("topic") String topic,
                      @Param("partition") int partition,
                      @Param("offset") long offset);
}
