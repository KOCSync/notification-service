package com.influencer.notification.config;

import com.influencer.notification.core.application.port.in.SendNotificationUseCase;
import com.influencer.notification.core.application.port.out.DeviceTokenRepositoryPort;
import com.influencer.notification.core.application.port.out.NotificationDeliveryOutboxPort;
import com.influencer.notification.core.application.port.out.NotificationRepositoryPort;
import com.influencer.notification.core.application.service.DeviceManagementService;
import com.influencer.notification.core.application.service.NotificationService;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Primary;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Clock;

/**
 * Wiring cho application layer — service trong core khong phu thuộc Spring,
 * khai báo bean o day (khuoc pattern cua identity/business/koc/kyc hexagonal).
 *
 * Delivery gateway duoc goi boi durable outbox publisher, khong goi trong request.
 */
@Configuration
public class UseCaseConfig {

    @Bean
    Clock clock() {
        return Clock.systemUTC();
    }

    @Bean
    DeviceManagementService deviceManagementService(DeviceTokenRepositoryPort deviceTokens,
                                                    Clock clock) {
        return new DeviceManagementService(deviceTokens, clock);
    }

    @Bean
    NotificationService notificationService(NotificationRepositoryPort notifications,
                                            DeviceTokenRepositoryPort deviceTokens,
                                            NotificationDeliveryOutboxPort deliveryOutbox,
                                            Clock clock) {
        return new NotificationService(notifications, deviceTokens, deliveryOutbox, clock);
    }

    @Bean
    @Primary
    SendNotificationUseCase transactionalSendNotificationUseCase(
            NotificationService notificationService,
            PlatformTransactionManager transactionManager) {
        return new TransactionalSendNotificationUseCase(
                notificationService, new TransactionTemplate(transactionManager));
    }
}
