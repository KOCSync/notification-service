package com.influencer.notification.config;

import com.influencer.notification.core.application.port.in.SendNotificationUseCase;
import org.junit.jupiter.api.Test;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.AbstractPlatformTransactionManager;
import org.springframework.transaction.support.DefaultTransactionStatus;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class TransactionalSendNotificationUseCaseTest {

    @Test
    void success_commitTransaction() {
        RecordingTransactionManager manager = new RecordingTransactionManager();
        SendNotificationUseCase delegate = command ->
                new SendNotificationUseCase.SendResult(0, 0, UUID.randomUUID(), 2, "QUEUED");
        TransactionalSendNotificationUseCase useCase =
                new TransactionalSendNotificationUseCase(delegate, new TransactionTemplate(manager));

        SendNotificationUseCase.SendResult result = useCase.send(command());

        assertThat(result.queued()).isEqualTo(2);
        assertThat(manager.commits).isEqualTo(1);
        assertThat(manager.rollbacks).isZero();
    }

    @Test
    void delegateFailure_rollbackTransaction() {
        RecordingTransactionManager manager = new RecordingTransactionManager();
        SendNotificationUseCase delegate = command -> {
            throw new IllegalStateException("outbox unavailable");
        };
        TransactionalSendNotificationUseCase useCase =
                new TransactionalSendNotificationUseCase(delegate, new TransactionTemplate(manager));

        assertThatThrownBy(() -> useCase.send(command()))
                .isInstanceOf(IllegalStateException.class)
                .hasMessage("outbox unavailable");
        assertThat(manager.commits).isZero();
        assertThat(manager.rollbacks).isEqualTo(1);
    }

    private SendNotificationUseCase.SendCommand command() {
        return new SendNotificationUseCase.SendCommand(UUID.randomUUID(),
                "Title", "Body", "TYPE", null, "owner@example.invalid");
    }

    private static final class RecordingTransactionManager extends AbstractPlatformTransactionManager {
        private int commits;
        private int rollbacks;

        @Override
        protected Object doGetTransaction() {
            return new Object();
        }

        @Override
        protected void doBegin(Object transaction, TransactionDefinition definition) {
        }

        @Override
        protected void doCommit(DefaultTransactionStatus status) {
            commits++;
        }

        @Override
        protected void doRollback(DefaultTransactionStatus status) {
            rollbacks++;
        }
    }
}
