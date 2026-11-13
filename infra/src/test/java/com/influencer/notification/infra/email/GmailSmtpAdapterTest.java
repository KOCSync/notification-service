package com.influencer.notification.infra.email;

import com.icegreen.greenmail.junit5.GreenMailExtension;
import com.icegreen.greenmail.util.GreenMailUtil;
import com.icegreen.greenmail.util.ServerSetup;
import com.influencer.notification.core.application.port.out.EmailNotSentException;
import com.influencer.notification.core.application.port.out.EmailRequest;
import jakarta.mail.Session;
import jakarta.mail.internet.MimeMessage;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.springframework.mail.javamail.JavaMailSender;

import java.util.List;
import java.util.Properties;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.SynchronousQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * GmailSmtpAdapter voi SMTP gia (Greenmail) — van chuyen that tren loopback,
 * khong dung Gmail that. Channel email va no-op mode deu kiem tra duoc.
 */
class GmailSmtpAdapterTest {

    @RegisterExtension
    static GreenMailExtension greenMail = new GreenMailExtension(new ServerSetup(0,
            "127.0.0.1", ServerSetup.PROTOCOL_SMTP));

    private static final EmailRequest MAIL = new EmailRequest(
            "owner@mocskin.vn", "Ho so duoc duyet", "Tai khoan da duoc duyet.", false);
    private static final UUID DELIVERY_ID = UUID.fromString("11111111-1111-1111-1111-111111111111");

    private EmailProperties props(String host, int port) {
        // startTls=false: greenmail SMTP gian — TLS chi bat voi Gmail that.
        // credentials khop voi greenMail.setUser(...) trong sendQuaAuthEmailDi.
        return new EmailProperties(host, port, "sender@coreflows.vn", "app-password",
                false, true);
    }

    @Test
    void sendEnabled_emailVanChuyenDenSmtp() throws Exception {
        greenMail.setUser("sender@coreflows.vn", "app-password");
        GmailSmtpAdapter adapter =
                new GmailSmtpAdapter(props("127.0.0.1", greenMail.getSmtp().getPort()));

        var outcome = adapter.send(MAIL, DELIVERY_ID);

        MimeMessage[] received = greenMail.getReceivedMessages();
        assertThat(received).hasSize(1);
        assertThat(received[0].getAllRecipients()[0].toString())
                .contains("owner@mocskin.vn");
        assertThat(greenMail.getReceivedMessages()[0].getSubject()).isEqualTo("Ho so duoc duyet");
        assertThat(adapter.getSentCount()).isEqualTo(1);
        assertThat(adapter.getFailedCount()).isZero();
        assertThat(outcome.providerMessageId()).contains(DELIVERY_ID.toString());
        assertThat(received[0].getMessageID()).isEqualTo(outcome.providerMessageId());
        assertThat(received[0].getHeader("X-Notification-Delivery-Id", null))
                .isEqualTo(DELIVERY_ID.toString());
    }

    @Test
    void sendDisable_noOpKhongVanChuyenKhongException() {
        GmailSmtpAdapter adapter = new GmailSmtpAdapter(
                new EmailProperties("smtp.gmail.com", 587, "", "", true, false));

        var outcome = adapter.send(MAIL, DELIVERY_ID);

        assertThat(greenMail.getReceivedMessages()).isEmpty();
        assertThat(adapter.getSentCount()).isZero();
        assertThat(outcome.status().name()).isEqualTo("SKIPPED");
    }

    @Test
    void sendEnabledThieuHost_failFast() {
        assertThatThrownBy(() -> new GmailSmtpAdapter(
                new EmailProperties(" ", 587, "", "", true, true)))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("app.email.host");
    }

    @Test
    void enabledTrueThieuPassword_failFast() {
        assertThatThrownBy(() -> new GmailSmtpAdapter(
                new EmailProperties("smtp.gmail.com", 587, "user@coreflows.vn", "", true, true)))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("app.email.password");
    }

    @Test
    void sendFromEmailRieng_dungFromConfigKhongDungUsername() throws Exception {
        greenMail.setUser("sender@coreflows.vn", "app-password");
        GmailSmtpAdapter adapter = new GmailSmtpAdapter(new EmailProperties(
                "127.0.0.1", greenMail.getSmtp().getPort(), "sender@coreflows.vn",
                "app-password", false, true, 5000, 10000, 10000, 30000,
                "noreply@mocskin.vn", "Influencer Marketing"));

        adapter.send(MAIL, DELIVERY_ID);

        MimeMessage[] received = greenMail.getReceivedMessages();
        assertThat(received).hasSize(1);
        assertThat(received[0].getFrom()[0].toString()).contains("noreply@mocskin.vn");
        assertThat(adapter.getSentCount()).isEqualTo(1);
    }

    @Test
    void sendFromEmailRong_dungUsernameGiuHanhViCu() throws Exception {
        greenMail.setUser("sender@coreflows.vn", "app-password");
        GmailSmtpAdapter adapter = new GmailSmtpAdapter(new EmailProperties(
                "127.0.0.1", greenMail.getSmtp().getPort(), "sender@coreflows.vn",
                "app-password", false, true, 5000, 10000, 10000, 30000, " ", null));

        adapter.send(MAIL, DELIVERY_ID);

        MimeMessage[] received = greenMail.getReceivedMessages();
        assertThat(received).hasSize(1);
        assertThat(received[0].getFrom()[0].toString()).contains("sender@coreflows.vn");
    }

    @Test
    void sendThieuBenNhan_baoLoiKhongDemThanhSent() {
        GmailSmtpAdapter adapter =
                new GmailSmtpAdapter(props("127.0.0.1", greenMail.getSmtp().getPort()));

        assertThatThrownBy(() -> adapter.send(
                new EmailRequest("  ", "sub", "body", false), DELIVERY_ID))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("Email send failed");
        assertThat(adapter.getFailedCount()).isEqualTo(1);
        assertThat(greenMail.getReceivedMessages()).isEmpty();
    }

    @Test
    void sendSmtpCham_LoiDemVaThrow() {
        GmailSmtpAdapter adapter = new GmailSmtpAdapter(
                props("127.0.0.1", 1)); // port sai — SMTP khong chay

        assertThatThrownBy(() -> adapter.send(MAIL, DELIVERY_ID))
                .isInstanceOf(IllegalStateException.class);
        assertThat(adapter.getFailedCount()).isEqualTo(1);
    }

    @Test
    void enabledTrueDeadlineNhoHonConnectTimeout_failFast() {
        assertThatThrownBy(() -> new GmailSmtpAdapter(new EmailProperties(
                "smtp.gmail.com", 587, "user@coreflows.vn", "app-password", true, true,
                10000, 10000, 10000, 5000, null, null)))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("app.email.total-timeout-ms")
                .hasMessageContaining("app.email.connection-timeout");
    }

    @Test
    void sendDeadlineVuotQua_baoTimeoutThreadNenVanChay() throws Exception {
        // Mock sender block vo han — deadline 200ms phai cat future.get va ném
        // exception; thread nen KHONG bi ngat (cancel(false)) — thu co the van
        // di sau do (row UNCERTAIN, xu ly thu cong), destroy() dong executor.
        JavaMailSender blockingSender = mock(JavaMailSender.class);
        when(blockingSender.createMimeMessage()).thenReturn(
                new MimeMessage(Session.getInstance(new Properties())));
        CountDownLatch latch = new CountDownLatch(1);
        doAnswer(inv -> {
            latch.await();
            return null;
        }).when(blockingSender).send(any(MimeMessage.class));
        GmailSmtpAdapter adapter = new GmailSmtpAdapter(new EmailProperties(
                "smtp.test", 587, "user@coreflows.vn", "app-password", false, true,
                100, 10000, 10000, 200, null, null), blockingSender,
                Executors.newSingleThreadExecutor());

        try {
            assertThatThrownBy(() -> adapter.send(MAIL, DELIVERY_ID))
                    .isInstanceOf(IllegalStateException.class)
                    .hasMessageContaining("timed out after 200");
            assertThat(adapter.getSentCount()).isZero();
            assertThat(adapter.getFailedCount()).isEqualTo(1);
        } finally {
            latch.countDown();
            adapter.destroy();
        }
    }

    @Test
    void executorBan_tuChoiGuiMoi_khongXepHang() throws Exception {
        // SynchronousQueue: khi thread duy nhat ban (task dau bi block trong
        // send), submit thu hai bi tu choi NGAY -> EmailNotSentException
        // (chua bat dau gui -> publisher retry), KHONG phai UNCERTAIN.
        JavaMailSender blockingSender = mock(JavaMailSender.class);
        when(blockingSender.createMimeMessage()).thenReturn(
                new MimeMessage(Session.getInstance(new Properties())));
        CountDownLatch latch = new CountDownLatch(1);
        doAnswer(inv -> {
            latch.await();
            return null;
        }).when(blockingSender).send(any(MimeMessage.class));
        ExecutorService oneBusyThread = new ThreadPoolExecutor(1, 1, 0L,
                TimeUnit.MILLISECONDS, new SynchronousQueue<>(), task -> {
            Thread t = new Thread(task, "email-test-busy");
            t.setDaemon(true);
            return t;
        });
        GmailSmtpAdapter adapter = new GmailSmtpAdapter(new EmailProperties(
                "smtp.test", 587, "user@coreflows.vn", "app-password", false, true,
                100, 10000, 10000, 200, null, null), blockingSender, oneBusyThread);

        try {
            // Lan dau: gap deadline 200ms, thread nen van block trong send()
            assertThatThrownBy(() -> adapter.send(MAIL, DELIVERY_ID))
                    .isInstanceOf(IllegalStateException.class)
                    .hasMessageContaining("timed out after 200");
            // Lan sau: thread van ban -> tu choi ngay
            assertThatThrownBy(() -> adapter.send(MAIL, DELIVERY_ID))
                    .isInstanceOf(EmailNotSentException.class)
                    .hasMessageContaining("chua bat dau gui");
            assertThat(adapter.getFailedCount()).isEqualTo(2);
            assertThat(adapter.getSentCount()).isZero();
        } finally {
            latch.countDown();
            adapter.destroy();
        }
    }

    @Test
    void sendHtmlLyDoTuChoi_danVanChuyen() {
        greenMail.setUser("sender@coreflows.vn", "app-password");
        GmailSmtpAdapter adapter =
                new GmailSmtpAdapter(props("127.0.0.1", greenMail.getSmtp().getPort()));
        EmailRequest plain = new EmailRequest("owner@mocskin.vn",
                "Ho so bi tu choi", "<script>alert(1)</script>", false);

        adapter.send(plain, DELIVERY_ID);

        List<MimeMessage> received = List.of(greenMail.getReceivedMessages());
        assertThat(received).hasSize(1);
        assertThat(GreenMailUtil.getBody(received.get(0))).contains("<script>");
    }
}
