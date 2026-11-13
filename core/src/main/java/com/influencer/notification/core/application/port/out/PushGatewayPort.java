package com.influencer.notification.core.application.port.out;

import java.util.Map;
import java.util.UUID;

/** Outbound push FCM — adapter duy nhat FirebasePushAdapter (infra). */
public interface PushGatewayPort {

    /**
     * Gui push den mot token. deliveryId giu nguyen qua retry de client co the dedupe.
     *
     * @return ket qua provider; SKIPPED khi FCM bi tat
     * @throws com.influencer.notification.core.domain.exception.PushFailedException
     *         khi Firebase loi ca he thong (init/duong dan) — token le loi
     *         chi tinh failed, khong nem.
     */
    DeliveryOutcome send(String token, String title, String body,
                         Map<String, String> data, UUID deliveryId);
}
