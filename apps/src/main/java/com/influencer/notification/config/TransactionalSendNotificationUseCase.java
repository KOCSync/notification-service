package com.influencer.notification.config;

import com.influencer.notification.core.application.port.in.SendNotificationUseCase;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.Objects;

public class TransactionalSendNotificationUseCase implements SendNotificationUseCase {

    private final SendNotificationUseCase delegate;
    private final TransactionTemplate transactionTemplate;

    public TransactionalSendNotificationUseCase(SendNotificationUseCase delegate,
                                                TransactionTemplate transactionTemplate) {
        this.delegate = Objects.requireNonNull(delegate, "delegate");
        this.transactionTemplate = Objects.requireNonNull(transactionTemplate, "transactionTemplate");
    }

    @Override
    public SendResult send(SendCommand command) {
        SendResult result = transactionTemplate.execute(status -> delegate.send(command));
        return Objects.requireNonNull(result, "transaction returned no result");
    }
}
