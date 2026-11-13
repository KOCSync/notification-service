package com.influencer.notification.infra.email;

import com.influencer.notification.core.application.port.out.EmailGatewayPort;
import com.influencer.notification.core.application.port.out.EmailNotSentException;
import com.influencer.notification.core.application.port.out.EmailRequest;
import com.influencer.notification.core.application.port.out.DeliveryOutcome;
import jakarta.mail.internet.MimeMessage;
import org.springframework.beans.factory.DisposableBean;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.JavaMailSenderImpl;
import org.springframework.mail.javamail.MimeMessageHelper;
import org.springframework.stereotype.Component;

import java.util.Properties;
import java.util.UUID;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Future;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.SynchronousQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Outbound adapter SMTP (Gmail) cho {@link EmailGatewayPort}.
 *
 * <p>enabled=false (default dev) -> no-op: khong van chuyen, khong exception Ã¢â‚¬â€
 * de wiring + test luon chay duoc. enabled=true ma thieu host hoac password
 * (SMTP auth bat buoc) -> fail-fast khi khoi dong (chua den luc send moi biet sai).</p>
 *
 * <p>Plain text mac dinh (html=false): noi dung Admin nhap trong msg toan bo
 * plain text => khong con van de HTML injection (email khong encoding tu dong).</p>
 *
 * <p>From: dung fromEmail neu co cau hinh (EMAIL_FROM), nguoc lai dung username
 * (hanh vi cu). Luu y Gmail SMTP co the ghi de From bang tai khoan dang nhap
 * tru email do khong phai alias da xac minh Ã¢â‚¬â€ xem backlog trong AI_CONTEXT.</p>
 *
 * <p>Deadline tong: loi gui chay tren executor rieng (pool 4 thread daemon,
 * SynchronousQueue Ã¢â‚¬â€ khong hang doi); {@code future.get(totalTimeoutMs)} cat
 * qua khac thoi gian. Het deadline KHONG huy loi gui Ã¢â‚¬â€ thread nen van tiep tuc
 * {@code mailSender.send} va thu co the di thanh cong sau do; row giu
 * UNCERTAIN (terminal, khong tu dong chuyen SENT) Ã¢â‚¬â€ xu ly thu cong bang doi
 * chieu Mailtrap inbox. Deadline khong duoc coi la "huy gui". Dieu kien cau
 * hinh: totalTimeoutMs > connectionTimeout (fail-fast o day); totalTimeoutMs
 * < lease cua delivery outbox va > thoi gian gui thuc te (do that ~24s voi
 * Mailtrap) Ã¢â‚¬â€ kiem tra o guard cau hinh apps.</p>
 *
 * <p>Tu choi khi tai cao: khi 4 thread deu ban, task moi bi tu choi NGAY
 * (SynchronousQueue, khong xep hang) -> {@link EmailNotSentException} ->
 * publisher danh dau FAILED de retry voi backoff. Day la hanh vi chu y:
 * khong co UNCERTAIN sai vi xep hang; doi lai tai cao co nhieu lan retry
 * (toi da 5 lan thu / 4 lan retry, sau do FAILED terminal).</p>
 */
@Component
public class GmailSmtpAdapter implements EmailGatewayPort, DisposableBean {

    private final EmailProperties properties;
    private final JavaMailSender mailSender;
    private final ExecutorService emailExecutor;
    private final AtomicInteger emailThreadSeq = new AtomicInteger();
    private final AtomicLong sentCount = new AtomicLong();
    private final AtomicLong failedCount = new AtomicLong();

    @Autowired
    public GmailSmtpAdapter(EmailProperties properties) {
        this(properties, null, null);
    }

    /** Cho test: cung cap sender/executor san (mock/greenmail) thay vi build tu config. */
    GmailSmtpAdapter(EmailProperties properties, JavaMailSender providedSender,
                     ExecutorService providedExecutor) {
        this.properties = properties;
        if (properties.enabled()) {
            if (!properties.isConfigured()) {
                throw new IllegalStateException("app.email.enabled=true nhung thieu "
                        + "app.email.host / app.email.password (SMTP auth bat buoc)");
            }
            if (properties.totalTimeoutMs() <= properties.connectionTimeout()) {
                throw new IllegalStateException("app.email.total-timeout-ms ("
                        + properties.totalTimeoutMs()
                        + ") phai lon hon app.email.connection-timeout ("
                        + properties.connectionTimeout()
                        + ") Ã¢â‚¬â€ deadline khong du thoi gian cho phep ket noi");
            }
            this.mailSender = providedSender != null ? providedSender : buildMailSender(properties);
            this.emailExecutor = providedExecutor != null ? providedExecutor : newExecutor();
        } else {
            this.mailSender = null;
            this.emailExecutor = null;
        }
    }

    private ExecutorService newExecutor() {
        // SynchronousQueue: khi ca 4 thread deu ban, submit moi bi tu choi NGAY
        // (RejectedExecutionException) thay vi xep hang cho Ã¢â‚¬â€ tranh truong hop
        // task cho lau trong hang doi bi deadline cat -> UNCERTAIN sai (chua
        // tung gui). Tu choi di thanh EmailNotSentException -> FAILED + retry.
        return new ThreadPoolExecutor(4, 4, 0L, TimeUnit.MILLISECONDS,
                new SynchronousQueue<>(), task -> {
            Thread t = new Thread(task, "email-send-" + emailThreadSeq.incrementAndGet());
            t.setDaemon(true);
            return t;
        });
    }

    @Override
    public void destroy() {
        if (emailExecutor != null) {
            emailExecutor.shutdownNow();
        }
    }

    private static JavaMailSender buildMailSender(EmailProperties p) {
        JavaMailSenderImpl sender = new JavaMailSenderImpl();
        sender.setHost(p.host());
        sender.setPort(p.port());
        if (p.username() != null && !p.username().isBlank()) {
            sender.setUsername(p.username());
            sender.setPassword(p.password() == null ? "" : p.password());
        }
        Properties props = sender.getJavaMailProperties();
        props.put("mail.transport.protocol", "smtp");
        props.put("mail.smtp.auth", "true");
        props.put("mail.smtp.starttls.enable", Boolean.toString(p.startTls()));
        props.put("mail.smtp.starttls.required", Boolean.toString(p.startTls()));
        props.put("mail.smtp.connectiontimeout", Integer.toString(p.connectionTimeout()));
        props.put("mail.smtp.timeout", Integer.toString(p.readTimeout()));
        props.put("mail.smtp.writetimeout", Integer.toString(p.writeTimeout()));
        return sender;
    }

    @Override
    public DeliveryOutcome send(EmailRequest request, UUID deliveryId) {
        if (!properties.enabled()) {
            return DeliveryOutcome.skipped();
        }
        try {
            String to = request.to();
            if (to == null || to.isBlank()) {
                throw new IllegalArgumentException("Email recipient is required");
            }
            MimeMessage message = mailSender.createMimeMessage();
            MimeMessageHelper helper =
                    new MimeMessageHelper(message, false, "UTF-8");
            helper.setFrom(resolveFromAddress(), properties.fromName());
            helper.setTo(to);
            helper.setSubject(request.subject() == null ? "" : request.subject());
            helper.setText(request.body() == null ? "" : request.body(), request.html());
            String messageId = "<" + deliveryId + "@notification.influencer.local>";
            message.setHeader("Message-ID", messageId);
            message.setHeader("X-Notification-Delivery-Id", deliveryId.toString());
            awaitSend(message);
            sentCount.incrementAndGet();
            return DeliveryOutcome.delivered(messageId);
        } catch (Exception e) {
            failedCount.incrementAndGet();
            // Da boc dung ngu nghia (deadline/tu choi/unwrap) Ã¢â‚¬â€ khong boc long
            // them, publisher phai thay dung kieu exception (instanceof).
            if (e instanceof IllegalStateException ise) {
                throw ise;
            }
            if (e instanceof EmailNotSentException ense) {
                throw ense;
            }
            throw new IllegalStateException("Email send failed: " + e.getMessage(), e);
        }
    }

    private void awaitSend(MimeMessage message) throws Exception {
        Future<?> future;
        try {
            future = emailExecutor.submit(() -> {
                mailSender.send(message);
                return null;
            });
        } catch (RejectedExecutionException ree) {
            // Ca 4 thread deu ban Ã¢â‚¬â€ task chua duoc nhat, chac chan CHUA gui.
            // Exception nay phai di nguyen qua send() den publisher de di nhanh
            // markFailure (retry) thay vi UNCERTAIN.
            throw new EmailNotSentException("Email send rejected Ã¢â‚¬â€ executor (4 threads) day, "
                    + "chua bat dau gui, row se duoc retry", ree);
        }
        try {
            future.get(properties.totalTimeoutMs(), TimeUnit.MILLISECONDS);
        } catch (TimeoutException te) {
            // cancel(false): KHONG ngat thread Ã¢â‚¬â€ loi gui van chay, thu co the
            // di thanh cong sau deadline; row giu UNCERTAIN (terminal, khong
            // tu dong chuyen SENT) Ã¢â‚¬â€ xu ly thu cong sau doi chieu inbox.
            future.cancel(false);
            throw new IllegalStateException("Email send timed out after "
                    + properties.totalTimeoutMs()
                    + "ms Ã¢â‚¬â€ het deadline khong huy loi gui, thu co the van di sau do", te);
        } catch (ExecutionException ee) {
            Throwable cause = ee.getCause() == null ? ee : ee.getCause();
            throw new IllegalStateException(cause.getMessage() == null
                    ? cause.toString() : cause.getMessage(), cause);
        } catch (InterruptedException ie) {
            Thread.currentThread().interrupt();
            future.cancel(false);
            throw new IllegalStateException("Email send interrupted", ie);
        }
    }

    private String resolveFromAddress() {
        String from = properties.fromEmail();
        if (from == null || from.isBlank()) {
            return properties.username();
        }
        return from;
    }

    public long getSentCount() {
        return sentCount.get();
    }

    public long getFailedCount() {
        return failedCount.get();
    }
}
