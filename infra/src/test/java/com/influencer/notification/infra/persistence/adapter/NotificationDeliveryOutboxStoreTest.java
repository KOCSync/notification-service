package com.influencer.notification.infra.persistence.adapter;

import com.influencer.notification.core.domain.model.NotificationChannel;
import com.influencer.notification.core.domain.model.NotificationDelivery;
import com.influencer.notification.infra.persistence.entity.NotificationDeliveryOutboxJpaEntity;
import com.influencer.notification.infra.persistence.repository.NotificationDeliveryOutboxJpaRepository;
import org.junit.jupiter.api.Test;
import org.springframework.data.jpa.repository.Query;

import java.lang.reflect.Method;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class NotificationDeliveryOutboxStoreTest {

    private static final Instant NOW = Instant.parse("2026-11-05T08:00:00Z");
    private final NotificationDeliveryOutboxJpaRepository repository =
            mock(NotificationDeliveryOutboxJpaRepository.class);
    private final NotificationDeliveryOutboxStore store =
            new NotificationDeliveryOutboxStore(repository);

    @Test
    void claim_markSendingTangAttemptVaDatLease() {
        NotificationDeliveryOutboxJpaEntity entity = pending();
        when(repository.claimAvailable(any(), eq(100))).thenReturn(List.of(entity));

        List<NotificationDeliveryOutboxJpaEntity> claimed =
                store.claim(100, 5, Duration.ofMinutes(2), NOW);

        assertThat(claimed).containsExactly(entity);
        assertThat(entity.getStatus()).isEqualTo("SENDING");
        assertThat(entity.getAttempts()).isEqualTo(1);
        verify(repository).flush();
    }

    @Test
    void staleLeaseSauMaxAttempts_markFailedKhongGuiLai() {
        NotificationDeliveryOutboxJpaEntity entity = pending();
        for (int attempt = 0; attempt < 5; attempt++) {
            entity.markSending(NOW, NOW.plusSeconds(120));
        }
        when(repository.claimAvailable(any(), eq(100))).thenReturn(List.of(entity));

        List<NotificationDeliveryOutboxJpaEntity> claimed =
                store.claim(100, 5, Duration.ofMinutes(2), NOW);

        assertThat(claimed).isEmpty();
        assertThat(entity.getStatus()).isEqualTo("FAILED");
    }

    @Test
    void failureTruocMaxAttempts_quayLaiPending() {
        NotificationDeliveryOutboxJpaEntity entity = pending();
        entity.markSending(NOW, NOW.plusSeconds(120));
        when(repository.findById(entity.getDeliveryId())).thenReturn(Optional.of(entity));

        store.markFailure(entity.getDeliveryId(), "temporary",
                NOW.plusSeconds(1), 5, NOW);

        assertThat(entity.getStatus()).isEqualTo("PENDING");
    }

    @Test
    void failureTaiMaxAttempts_thanhFailed() {
        NotificationDeliveryOutboxJpaEntity entity = pending();
        for (int attempt = 0; attempt < 5; attempt++) {
            entity.markSending(NOW, NOW.plusSeconds(120));
        }
        when(repository.findById(entity.getDeliveryId())).thenReturn(Optional.of(entity));

        store.markFailure(entity.getDeliveryId(), "still unavailable",
                NOW.plus(Duration.ofMinutes(30)), 5, NOW);

        assertThat(entity.getStatus()).isEqualTo("FAILED");
    }

    @Test
    void markUncertain_datTrangThaiXoaLeaseGiuLoi() {
        NotificationDeliveryOutboxJpaEntity entity = pending();
        entity.markSending(NOW, NOW.plusSeconds(90));
        when(repository.findById(entity.getDeliveryId())).thenReturn(Optional.of(entity));

        store.markUncertain(entity.getDeliveryId(), "gateway timeout", NOW);

        assertThat(entity.getStatus()).isEqualTo("UNCERTAIN");
        assertThat(entity.getLastError()).isEqualTo("gateway timeout");
    }

    @Test
    void sweepStaleDelivering_goiRepositoryDungUTC() {
        LocalDateTime nowUtc = LocalDateTime.ofInstant(NOW, ZoneOffset.UTC);
        when(repository.sweepStaleDelivering(nowUtc)).thenReturn(3);

        assertThat(store.sweepStaleDelivering(NOW)).isEqualTo(3);
    }

    /**
     * Regression guard khong can DB: neu claim lấy lại SENDING quá hạn
     * (OR status='SENDING'...) thì worker sẽ gọi gateway lần nữa sau crash
     * — đúng lỗi double-send cần tránh. Query claim chỉ được phép lấy PENDING.
     */
    @Test
    void claimQuery_chiLayPendingKhongLaySendingQuaLease() throws Exception {
        String sql = queryValue("claimAvailable");

        assertThat(sql).contains("status = 'PENDING'");
        assertThat(sql).doesNotContain("SENDING");
    }

    /**
     * Regression guard: sweep chỉ đánh dấu row SENDING có lease_until đã hết hạn,
     * không đánh dấu oan các lần gửi đang bình thường.
     */
    @Test
    void sweepQuery_chiQuetSendingHetLease() throws Exception {
        String sql = queryValue("sweepStaleDelivering");

        assertThat(sql).contains("status = 'SENDING'");
        assertThat(sql).contains("lease_until < :now");
        assertThat(sql).contains("UNCERTAIN");
    }

    private static String queryValue(String methodName) throws Exception {
        for (Method method : NotificationDeliveryOutboxJpaRepository.class
                .getDeclaredMethods()) {
            if (method.getName().equals(methodName)) {
                Query query = method.getAnnotation(Query.class);
                if (query != null) {
                    return query.value();
                }
            }
        }
        throw new IllegalStateException("Missing @Query on " + methodName);
    }

    @Test
    void cleanupChiGoiTerminalCutoff() {
        LocalDateTime cutoff = LocalDateTime.ofInstant(NOW.minus(Duration.ofDays(30)), ZoneOffset.UTC);
        when(repository.deleteTerminalBefore(cutoff)).thenReturn(7);

        assertThat(store.cleanupTerminalBefore(NOW.minus(Duration.ofDays(30)))).isEqualTo(7);
    }

    private NotificationDeliveryOutboxJpaEntity pending() {
        return NotificationDeliveryOutboxJpaEntity.from(NotificationDelivery.create(
                UUID.randomUUID(), NotificationChannel.PUSH, "token", NOW));
    }
}
