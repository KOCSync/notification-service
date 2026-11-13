package com.influencer.notification.infra.delivery;

import com.influencer.notification.infra.email.EmailProperties;
import org.springframework.stereotype.Component;

/**
 * Fail-fast khoi dong cho bat invariant worker span delivery outbox:
 * batch-size * email total-timeout-ms < lease.
 *
 * <p>publishPending() claim ca batch roi xu ly TUAN TU; lease gan cho moi row
 * NGAY LUC claim (NotificationDeliveryOutboxStore.claim -> markSending) —
 * batch lon lam row cuoi batch cho vuot lease va bi sweep danh dau UNCERTAIN
 * oan du gateway chua goi. YmlConfigGuardTest chi doc default trong yml;
 * env NOTIFICATION_DELIVERY_BATCH_SIZE co the ghi de — guard nay chay luc
 * boot voi GIA TRI RUNTIME thuc su, chan moi ca truong hop env override.</p>
 *
 * <p>Dieu kien la VO DIEU KIEN (ke ca khi email disabled): deadline tong SMTP
 * (60s) la deadline gateway lon nhat (FCM 20s; gateway disabled thi chi phi
 * thuc te bang 0), nen dung lam tren chung bao toan; batch=1 mac dinh luon
 * pass. Muon tang batch: phai giu bat invariant — giam deadline tong hoac
 * tang lease (cac bien doi tuong ung trong yml).</p>
 */
@Component
public class DeliveryOutboxBatchInvariantGuard {

    public DeliveryOutboxBatchInvariantGuard(NotificationDeliveryOutboxProperties outbox,
                                             EmailProperties email) {
        long batch = outbox.batchSize();
        long totalMs = email.totalTimeoutMs();
        long leaseMs = outbox.lease().toMillis();
        long span = batch * totalMs;
        if (span >= leaseMs) {
            throw new IllegalStateException(
                    "delivery-outbox batch invariant bi pha: batch-size (" + batch
                            + ") * app.email.total-timeout-ms (" + totalMs + "ms) = " + span
                            + "ms >= app.delivery-outbox.lease (" + leaseMs
                            + "ms) — worker span vuot lease gay UNCERTAIN oan cho row cuoi batch"
                            + " (row cuoi cho cac row truoc do xu ly). Giam batch-size "
                            + "(env NOTIFICATION_DELIVERY_BATCH_SIZE), giam total-timeout-ms "
                            + "hoac tang lease de phai cham: batch-size * total-timeout-ms < lease.");
        }
    }
}
