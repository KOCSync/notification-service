package com.influencer.notification.infra.persistence.repository;

import com.influencer.notification.infra.persistence.entity.NotificationDeliveryOutboxJpaEntity;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

public interface NotificationDeliveryOutboxJpaRepository
        extends JpaRepository<NotificationDeliveryOutboxJpaEntity, UUID> {

    @Query(value = "SELECT * FROM notification_delivery_outbox "
            + "WHERE status = 'PENDING' AND next_attempt_at <= :now "
            + "ORDER BY created_at ASC LIMIT :batchSize FOR UPDATE SKIP LOCKED",
            nativeQuery = true)
    List<NotificationDeliveryOutboxJpaEntity> claimAvailable(
            @Param("now") LocalDateTime now, @Param("batchSize") int batchSize);

    @Modifying
    @Query(value = "UPDATE notification_delivery_outbox "
            + "SET status = 'UNCERTAIN', updated_at = :now "
            + "WHERE status = 'SENDING' AND lease_until < :now",
            nativeQuery = true)
    int sweepStaleDelivering(@Param("now") LocalDateTime now);

    @Modifying
    @Query(value = "DELETE FROM notification_delivery_outbox "
            + "WHERE status IN ('SENT', 'SKIPPED', 'FAILED', 'UNCERTAIN') AND updated_at < :cutoff",
            nativeQuery = true)
    int deleteTerminalBefore(@Param("cutoff") LocalDateTime cutoff);
}
