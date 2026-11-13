package com.influencer.notification.core.application.port.out;

public record DeliveryOutcome(Status status, String providerMessageId) {

    public enum Status {
        DELIVERED,
        SKIPPED
    }

    public static DeliveryOutcome delivered(String providerMessageId) {
        return new DeliveryOutcome(Status.DELIVERED, providerMessageId);
    }

    public static DeliveryOutcome skipped() {
        return new DeliveryOutcome(Status.SKIPPED, null);
    }
}
