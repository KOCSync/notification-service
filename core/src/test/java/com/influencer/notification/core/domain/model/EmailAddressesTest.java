package com.influencer.notification.core.domain.model;

import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;

/** Luật email người nhận dùng chung REST + Kafka. */
class EmailAddressesTest {

    /** Email đúng cú pháp, local dài localLen, domain dài domainLen (nhãn ≤63, kết thúc ".test"). */
    static String email(int localLen, int domainLen) {
        StringBuilder d = new StringBuilder();
        while (d.length() < domainLen - 5) {
            d.append("b".repeat(62)).append('.');
        }
        d.setLength(domainLen - 5);
        if (d.charAt(d.length() - 1) == '.') {
            d.setCharAt(d.length() - 1, 'b');
        }
        String e = "a".repeat(localLen) + "@" + d + ".test";
        assertThat(e).hasSize(localLen + 1 + domainLen);
        return e;
    }

    @Nested
    class Normalize {
        @ParameterizedTest
        @NullAndEmptySource
        @ValueSource(strings = {"   ", "\t\n"})
        void trong_thanhNull(String raw) {
            assertThat(EmailAddresses.normalize(raw)).isNull();
        }

        @Test
        void khoangTrang2Dau_biStrip() {
            assertThat(EmailAddresses.normalize("  koc@example.test \t")).isEqualTo("koc@example.test");
        }
    }

    @Nested
    class HopLe {
        @ParameterizedTest
        @ValueSource(strings = {"koc@example.test", "a@b", "first.last+tag@sub.example.test",
                "o'neil_x-y@a-b.example.test", "A1@EXAMPLE.TEST", "x@1.2.3.test"})
        void nhan(String email) {
            assertThat(EmailAddresses.rejectReason(email)).isEmpty();
        }

        @Test
        void bienTren_local64_domain255_tong320() {
            assertThat(EmailAddresses.rejectReason(email(64, 255))).isEmpty();
        }

        @Test
        void nhanDomain63KyTu_nhan() {
            assertThat(EmailAddresses.rejectReason("a@" + "b".repeat(63) + ".test")).isEmpty();
        }
    }

    @Nested
    class SaiDinhDang {
        @ParameterizedTest
        @ValueSource(strings = {"not-an-email", "a@", "@example.test", "a@@example.test", "a@b@example.test",
                "a b@example.test", "koc@example..test", "koc@exa mple.test", "koc.@example.test",
                ".koc@example.test", "k..oc@example.test", "koc@example.test.", "koc@.example.test",
                "koc@-example.test", "koc@example-.test", "koc@exa_mple.test", "\"quoted\"@example.test",
                "nguyễn@example.test", "koc@ví-dụ.test", "koc@example.test\nBcc: x@example.test",
                "koc@[127.0.0.1]"})
        void tuChoi(String email) {
            assertThat(EmailAddresses.rejectReason(email)).contains("email must be a valid email address");
        }

        @Test
        void local65_tuChoi() {
            assertThat(EmailAddresses.rejectReason(email(65, 255))).isPresent();
        }

        @Test
        void domain256_tuChoi() {
            assertThat(EmailAddresses.rejectReason(email(64, 256))).isPresent();
        }

        @Test
        void nhanDomain64KyTu_tuChoi() {
            assertThat(EmailAddresses.rejectReason("a@" + "b".repeat(64) + ".test")).isPresent();
        }

        @ParameterizedTest
        @ValueSource(ints = {501, 502, 2000})
        void qua500KyTu_lyDoDoDai(int len) {
            assertThat(EmailAddresses.rejectReason("a".repeat(len - 13) + "@example.test"))
                    .contains("email must be at most 500 characters");
        }

        @Test
        void dung500KyTu_khongBaoLoiDoDai_nhungSaiVi_localQuaDai() {
            assertThat(EmailAddresses.rejectReason("a".repeat(487) + "@example.test"))
                    .contains("email must be a valid email address");
        }
    }

    @Nested
    class Mask {
        @Test
        void emailBinhThuong_giu2KyTuDauVaDomain() {
            assertThat(EmailAddresses.mask("koc.user@example.test"))
                    .isEqualTo("ko***@example.test (len=21)")
                    .doesNotContain("koc.user");
        }

        @Test
        void khongCoAcong_chiGiu2KyTuDau() {
            assertThat(EmailAddresses.mask("not-an-email")).isEqualTo("no*** (len=12)");
        }

        @Test
        void localRatNgan_vaAcongDauChuoi() {
            assertThat(EmailAddresses.mask("a@x.test")).isEqualTo("a***@x.test (len=8)");
            assertThat(EmailAddresses.mask("@x.test")).isEqualTo("***@x.test (len=7)");
        }

        @Test
        void kyTuDieuKhien_biThay_khongChenDongLog() {
            String masked = EmailAddresses.mask("a\nb@ex\r\nFAKE LOG");
            assertThat(masked).doesNotContain("\n").doesNotContain("\r").doesNotContain(" LOG");
        }

        @Test
        void domainCoRacPhiaSau_chiGiuDenKyTuLaDauTien() {
            assertThat(EmailAddresses.mask("x@example.test rac.phia.sau.0000"))
                    .isEqualTo("x***@example.test (len=32)");
        }

        @Test
        void domainRatDai_biCat() {
            assertThat(EmailAddresses.mask("ab@" + "d".repeat(600)))
                    .endsWith("... (len=603)").hasSizeLessThan(100);
        }
    }
}
