package com.influencer.notification.infra.messaging;

import com.fasterxml.jackson.core.StreamReadFeature;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.json.JsonMapper;
import com.influencer.notification.core.application.port.in.SendNotificationUseCase;
import com.influencer.notification.infra.persistence.repository.ProfileReviewKafkaInboxJpaRepository;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Step 10 — consumer topic business.profile.reviewed (producer: business-service
 * outbox). Mac dinh TAT (PROFILE_REVIEW_KAFKA_ENABLED=false) vi duong chinh
 * hien tai la REST (business-service goi POST /internal/notifications/send).
 * Bat hai duong cung luc se gui email hai lan — chi bat khi cat chuyen
 * (PROFILE_REVIEW_REST_ENABLED=false ben business-service).
 *
 * Payload: {eventId? khong can, businessId, decision APPROVED|REJECTED,
 * companyName, ownerUserId, ownerEmail, reason?, adminId, reviewedAt}.
 * ownerUserId null (ho so cu truoc migration 010) → bo qua, khong DLT.
 * Decision/JSON sai → IllegalArgumentException → DLT (config ProfileReviewKafkaConfig).
 * ownerEmail sai dinh dang / qua 500 ky tu → NotificationService bo kenh email, van luu in-app
 * (cung luat REST). Message exception/log KHONG chua payload (co ownerEmail): chi ten field + do dai.
 */
@Component
@ConditionalOnProperty(name = "app.profile-review.kafka-consumer-enabled",
        havingValue = "true")
public class ProfileReviewedKafkaConsumer {

    public static final String TOPIC = "business.profile.reviewed";
    private static final Logger log = LoggerFactory.getLogger(ProfileReviewedKafkaConsumer.class);

    private final SendNotificationUseCase sender;
    private final ProfileReviewKafkaInboxJpaRepository inbox;
    /** Khong dinh kem source vao JsonParseException — tranh lo payload (ownerEmail) vao log/DLT header. */
    private final ObjectMapper mapper = JsonMapper.builder()
            .disable(StreamReadFeature.INCLUDE_SOURCE_IN_LOCATION).build();

    public ProfileReviewedKafkaConsumer(SendNotificationUseCase sender,
                                        ProfileReviewKafkaInboxJpaRepository inbox) {
        this.sender = sender;
        this.inbox = inbox;
    }

    @KafkaListener(topics = TOPIC, groupId = "notification-profile-review")
    @Transactional
    public void onEvent(ConsumerRecord<String, String> record) throws Exception {
        JsonNode node = parse(record.value());

        UUID eventId = requiredUuid(node, "eventId");
        UUID businessId = requiredUuid(node, "businessId");
        if (record.key() == null || !record.key().equals(businessId.toString())) {
            throw new IllegalArgumentException("Kafka key khong khop businessId: " + record.key());
        }

        String companyName = requiredText(node, "companyName");
        String decision = requiredText(node, "decision");
        String reason = node.path("reason").asText(null);
        if (!"APPROVED".equals(decision) && !"REJECTED".equals(decision)) {
            throw new IllegalArgumentException("Decision khong hop le: " + decision);
        }
        if ("REJECTED".equals(decision) && (reason == null || reason.isBlank())) {
            throw new IllegalArgumentException("REJECTED khong co reason: eventId=" + eventId
                    + " businessId=" + businessId + " " + shape(node, record.value()));
        }

        int claimed = inbox.claimIfAbsent(
                eventId, record.topic(), record.partition(), record.offset());
        if (claimed == 0) {
            log.info("Dedupe: eventId={} business={} source=kafka", eventId, businessId);
            return;
        }

        String ownerUserId = node.path("ownerUserId").asText(null);
        if (ownerUserId == null || ownerUserId.isBlank() || "null".equals(ownerUserId)) {
            log.info("Bo qua su kien review business {} — khong co owner (ho so cu)",
                    record.key());
            return;
        }
        UUID ownerId = uuid("ownerUserId", ownerUserId);
        String email = node.path("ownerEmail").asText(null);
        Map<String, String> data = Map.of("businessId", businessId.toString());

        switch (decision) {
            case "APPROVED" -> sender.send(new SendNotificationUseCase.SendCommand(
                    ownerId,
                    "Hồ sơ doanh nghiệp đã được duyệt",
                    "Hồ sơ \"" + companyName + "\" của bạn đã được duyệt. Bạn có thể bắt đầu mời KOC "
                            + "tham gia chiến dịch.",
                    "BUSINESS_PROFILE_APPROVED", data, email));
            case "REJECTED" -> {
                sender.send(new SendNotificationUseCase.SendCommand(
                        ownerId,
                        "Hồ sơ doanh nghiệp bị từ chối",
                        "Hồ sơ \"" + companyName + "\" của bạn bị từ chối. Lý do: " + reason
                                + ". Vui lòng chỉnh sửa và gửi duyệt lại.",
                        "BUSINESS_PROFILE_REJECTED", data, email));
            }
            default -> throw new IllegalStateException("Decision da validate nhung khong xu ly: " + decision);
        }
        log.info("Processed: business={} decision={} source=kafka", record.key(), decision);
    }

    private String requiredText(JsonNode node, String field) {
        String value = node.path(field).asText(null);
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException("Thieu " + field + " trong payload " + shape(node, null));
        }
        return value;
    }

    /** Mo ta payload de debug ma khong lo gia tri: danh sach key + do dai chuoi goc (neu co). */
    static String shape(JsonNode node, String raw) {
        List<String> keys = new ArrayList<>();
        node.fieldNames().forEachRemaining(keys::add);
        return "(keys=" + keys + (raw == null ? "" : ", len=" + raw.length()) + ")";
    }

    /**
     * JSON hong -> IllegalArgumentException (khong retry, vao thang DLT), KHONG kem cause:
     * message JsonParseException co token loi, co the la mot doan ownerEmail.
     */
    private JsonNode parse(String raw) {
        try {
            return mapper.readTree(raw);
        } catch (Exception invalid) {
            throw new IllegalArgumentException("Payload khong phai JSON hop le (len="
                    + (raw == null ? 0 : raw.length()) + ")");
        }
    }

    private UUID requiredUuid(JsonNode node, String field) {
        return uuid(field, requiredText(node, field));
    }

    private static UUID uuid(String field, String value) {
        try {
            return UUID.fromString(value);
        } catch (IllegalArgumentException invalid) {
            throw new IllegalArgumentException(field + " khong phai UUID (len=" + value.length() + ")", invalid);
        }
    }
}
