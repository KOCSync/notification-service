package com.influencer.notification.api.web;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/** Che email khi log warn lúc bỏ kênh email: không lộ địa chỉ đầy đủ, không chèn được dòng log. */
class InternalNotificationControllerMaskEmailTest {

    @Test
    void emailBinhThuong_giu2KyTuDauVaDomain() {
        assertThat(InternalNotificationController.maskEmail("koc.user@example.test"))
                .isEqualTo("ko***@example.test (len=21)")
                .doesNotContain("koc.user");
    }

    @Test
    void khongCoAcong_chiGiu2KyTuDau() {
        assertThat(InternalNotificationController.maskEmail("not-an-email"))
                .isEqualTo("no*** (len=12)");
    }

    @Test
    void localRatNgan_vaAcongDauChuoi() {
        assertThat(InternalNotificationController.maskEmail("a@x.test")).isEqualTo("a***@x.test (len=8)");
        assertThat(InternalNotificationController.maskEmail("@x.test")).isEqualTo("***@x.test (len=7)");
    }

    @Test
    void kyTuDieuKhien_biThay_khongChenDongLog() {
        String masked = InternalNotificationController.maskEmail("a\nb@ex\r\nFAKE LOG");
        assertThat(masked).doesNotContain("\n").doesNotContain("\r").doesNotContain(" LOG");
    }

    @Test
    void domainCoRacPhiaSau_chiGiuDenKyTuLaDauTien() {
        assertThat(InternalNotificationController.maskEmail("x@example.test rac.phia.sau.0000"))
                .isEqualTo("x***@example.test (len=32)");
    }

    @Test
    void domainRatDai_biCat() {
        String masked = InternalNotificationController.maskEmail("ab@" + "d".repeat(600));
        assertThat(masked).endsWith("... (len=603)").hasSizeLessThan(100);
    }
}
