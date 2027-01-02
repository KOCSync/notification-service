package com.influencer.notification.api.web.request;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.influencer.notification.core.domain.model.Notification;
import com.influencer.notification.core.domain.model.NotificationChannel;
import com.influencer.notification.core.domain.model.NotificationDelivery;
import com.influencer.notification.core.domain.model.NotificationType;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.test.web.servlet.ResultActions;

import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** POST /api/v1/internal/notifications/send — dữ liệu request đầu vào. */
@DisplayName("POST /api/v1/internal/notifications/send")
@ExtendWith(OutputCaptureExtension.class)
class InternalSendRequestTest extends ApiWebMvcTestBase {

    private static final String URL = "/api/v1/internal/notifications/send";
    private static final UUID USER = UUID.fromString("11111111-1111-1111-1111-111111111111");

    private ResultActions send(String body) throws Exception {
        return mvc.perform(post(URL).header(SECRET_HEADER, INTERNAL_SECRET).contentType(JSON).content(body));
    }

    private static String body(String userId, String title, String bodyText, String extra) {
        StringBuilder sb = new StringBuilder("{");
        sb.append("\"userId\":").append(userId);
        sb.append(",\"title\":").append(title);
        sb.append(",\"body\":").append(bodyText);
        if (extra != null) {
            sb.append(',').append(extra);
        }
        return sb.append('}').toString();
    }

    private static String valid(String extra) {
        return body("\"" + USER + "\"", "\"Tiêu đề\"", "\"Nội dung\"", extra);
    }

    private Notification savedNotification() {
        ArgumentCaptor<Notification> captor = ArgumentCaptor.forClass(Notification.class);
        verify(notificationRepo).save(captor.capture());
        return captor.getValue();
    }

    @SuppressWarnings("unchecked")
    private List<NotificationDelivery> enqueued() {
        ArgumentCaptor<List<NotificationDelivery>> captor = ArgumentCaptor.forClass(List.class);
        verify(outbox).enqueueAll(captor.capture());
        return captor.getValue();
    }

    // ------------------------------------------------------------------ happy
    @Nested
    @DisplayName("Happy case")
    class Happy {

        @Test
        void toiThieu_khongDeviceKhongEmail_inAppOnly() throws Exception {
            send(valid(null))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.sent").value(0))
                    .andExpect(jsonPath("$.failed").value(0))
                    .andExpect(jsonPath("$.queued").value(0))
                    .andExpect(jsonPath("$.status").value("IN_APP_ONLY"))
                    .andExpect(jsonPath("$.notificationId").isNotEmpty());
            Notification saved = savedNotification();
            assertThat(saved.getUserId()).isEqualTo(USER);
            assertThat(saved.getTitle()).isEqualTo("Tiêu đề");
            assertThat(saved.getType()).isNull();
            assertThat(saved.getData()).isNull();
            verifyNoInteractions(outbox);
        }

        @Test
        void coEmail_queueMotDeliveryEmail() throws Exception {
            send(valid("\"email\":\"koc@example.test\""))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.queued").value(1))
                    .andExpect(jsonPath("$.status").value("QUEUED"));
            List<NotificationDelivery> deliveries = enqueued();
            assertThat(deliveries).singleElement().satisfies(d -> {
                assertThat(d.channel()).isEqualTo(NotificationChannel.EMAIL);
                assertThat(d.recipient()).isEqualTo("koc@example.test");
            });
        }

        @Test
        void coDevice_trungToken_dedupVaCongEmail() throws Exception {
            when(deviceRepo.findAllByUserId(USER)).thenReturn(List.of(
                    device(USER, "tok-a"), device(USER, " tok-a "), device(USER, "tok-b")));
            send(valid("\"email\":\"koc@example.test\""))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.queued").value(3))
                    .andExpect(jsonPath("$.status").value("QUEUED"));
            assertThat(enqueued()).extracting(NotificationDelivery::recipient)
                    .containsExactly("tok-a", "tok-b", "koc@example.test");
        }

        @ParameterizedTest
        @EnumSource(NotificationType.class)
        void moiGiaTriEnumType_deuNhan(NotificationType type) throws Exception {
            send(valid("\"type\":\"" + type.name() + "\"")).andExpect(status().isOk());
            assertThat(savedNotification().getType()).isEqualTo(type.name());
        }

        @Test
        void data_duocLuuThanhJsonString() throws Exception {
            send(valid("\"data\":{\"campaignId\":\"c-1\",\"quote\":\"a\\\"b\"}")).andExpect(status().isOk());
            String data = savedNotification().getData();
            assertThat(new ObjectMapper().readTree(data).get("quote").asText()).isEqualTo("a\"b");
            assertThat(new ObjectMapper().readTree(data).get("campaignId").asText()).isEqualTo("c-1");
        }

        @Test
        void data_rong_luuNull() throws Exception {
            send(valid("\"data\":{}")).andExpect(status().isOk());
            assertThat(savedNotification().getData()).isNull();
        }

        @Test
        void data_giaTriNull_luuChuoiRong() throws Exception {
            send(valid("\"data\":{\"k\":null}")).andExpect(status().isOk());
            assertThat(savedNotification().getData()).isEqualTo("{\"k\":\"\"}");
        }

        @Test
        void fieldLa_biBoQua() throws Exception {
            send(valid("\"unknownField\":123,\"priority\":\"HIGH\"")).andExpect(status().isOk());
        }

        @Test
        void title200KyTu_dungCotDb_nhan() throws Exception {
            send(body("\"" + USER + "\"", "\"" + "a".repeat(200) + "\"", "\"b\"", null))
                    .andExpect(status().isOk());
        }
    }

    // ------------------------------------------------------------------ thiếu dữ liệu
    @Nested
    @DisplayName("Thiếu dữ liệu")
    class Missing {

        @Test
        void bodyRong_baoLoiCa3Field() throws Exception {
            send("{}").andExpect(validation())
                    .andExpect(jsonPath("$.errors.userId").value("userId is required"))
                    .andExpect(jsonPath("$.errors.title").value("title is required"))
                    .andExpect(jsonPath("$.errors.body").value("body is required"));
            verifyNoInteractions(notificationRepo, outbox);
        }

        @Test
        void khongCoBody_400Req002() throws Exception {
            mvc.perform(post(URL).header(SECRET_HEADER, INTERNAL_SECRET).contentType(JSON))
                    .andExpect(malformed());
        }

        @Test
        void bodyLaNull_400Req002() throws Exception {
            send("null").andExpect(malformed());
        }

        @Test
        void thieuUserId() throws Exception {
            send("{\"title\":\"t\",\"body\":\"b\"}").andExpect(validation())
                    .andExpect(jsonPath("$.errors.userId").value("userId is required"));
        }

        @Test
        void userIdNull() throws Exception {
            send(body("null", "\"t\"", "\"b\"", null)).andExpect(validation())
                    .andExpect(jsonPath("$.errors.userId").exists());
        }

        @Test
        void thieuTitle() throws Exception {
            send("{\"userId\":\"" + USER + "\",\"body\":\"b\"}").andExpect(validation())
                    .andExpect(jsonPath("$.errors.title").value("title is required"));
        }

        @Test
        void thieuBody() throws Exception {
            send("{\"userId\":\"" + USER + "\",\"title\":\"t\"}").andExpect(validation())
                    .andExpect(jsonPath("$.errors.body").value("body is required"));
        }

        @ParameterizedTest
        @ValueSource(strings = {"null", "\"\"", "\"   \"", "\"\\t\\n\""})
        void titleNullRongHoacKhoangTrang(String title) throws Exception {
            send(body("\"" + USER + "\"", title, "\"b\"", null)).andExpect(validation())
                    .andExpect(jsonPath("$.errors.title").value("title is required"));
        }

        @ParameterizedTest
        @ValueSource(strings = {"null", "\"\"", "\"   \"", "\"\\t\\n\""})
        void bodyNullRongHoacKhoangTrang(String b) throws Exception {
            send(body("\"" + USER + "\"", "\"t\"", b, null)).andExpect(validation())
                    .andExpect(jsonPath("$.errors.body").value("body is required"));
        }

        @ParameterizedTest
        @NullAndEmptySource
        @ValueSource(strings = {"   "})
        void emailTrong_khongTaoDeliveryEmail(String email) throws Exception {
            String extra = email == null ? "\"email\":null" : "\"email\":\"" + email + "\"";
            send(valid(extra)).andExpect(status().isOk()).andExpect(jsonPath("$.status").value("IN_APP_ONLY"));
            verifyNoInteractions(outbox);
        }

        @ParameterizedTest
        @ValueSource(strings = {"\"type\":null", "\"type\":\"\"", "\"type\":\"   \""})
        void typeTrong_boQuaKiemEnum(String extra) throws Exception {
            send(valid(extra)).andExpect(status().isOk());
        }
    }

    // ------------------------------------------------------------------ sai format
    @Nested
    @DisplayName("Sai format")
    class WrongFormat {

        @ParameterizedTest
        @ValueSource(strings = {"{", "{\"userId\":", "not json", "{\"userId\":\"" + "11111111-1111-1111-1111-111111111111"
                + "\",\"title\":\"t\",\"body\":\"b\",}", "[]", "\"chuoi\""})
        void jsonHong_400Req002(String raw) throws Exception {
            send(raw).andExpect(malformed());
            verifyNoInteractions(notificationRepo);
        }

        @ParameterizedTest
        @ValueSource(strings = {"\"abc\"", "\"11111111-1111-1111-1111\"", "\"11111111-1111-1111-1111-11111111111Z\"",
                "123", "true", "{}", "[]"})
        void userIdSaiUuid_400Req002(String userId) throws Exception {
            send(body(userId, "\"t\"", "\"b\"", null)).andExpect(malformed());
        }

        @ParameterizedTest
        @ValueSource(strings = {"{}", "[]", "[\"a\"]"})
        void titleSaiKieu_400Req002(String title) throws Exception {
            send(body("\"" + USER + "\"", title, "\"b\"", null)).andExpect(malformed());
        }

        /** Số/boolean vào field String → 400 REQ_002, không tự đổi thành chuỗi (StrictJsonMvcConfig). */
        @ParameterizedTest
        @ValueSource(strings = {"123", "1.5", "true", "false"})
        void titleHoacBodyLaSoHoacBoolean_400Req002(String raw) throws Exception {
            send(body("\"" + USER + "\"", raw, "\"b\"", null)).andExpect(malformed());
            send(body("\"" + USER + "\"", "\"t\"", raw, null)).andExpect(malformed());
            verifyNoInteractions(notificationRepo);
        }

        @ParameterizedTest
        @ValueSource(strings = {"\"type\":1", "\"type\":true", "\"email\":123", "\"email\":false"})
        void typeHoacEmailLaSoHoacBoolean_400Req002(String extra) throws Exception {
            send(valid(extra)).andExpect(malformed());
            verifyNoInteractions(notificationRepo);
        }

        @Test
        void titleLaChuoiSo_vanNhan() throws Exception {
            send(body("\"" + USER + "\"", "\"123\"", "\"true\"", null)).andExpect(status().isOk());
            Notification saved = savedNotification();
            assertThat(saved.getTitle()).isEqualTo("123");
            assertThat(saved.getBody()).isEqualTo("true");
        }

        @ParameterizedTest
        @ValueSource(strings = {"UNKNOWN", "invitation", "Invitation", " INVITATION", "INVITATION ", "PAYMENT_X",
                "0", "'; DROP TABLE x;--"})
        void typeKhongThuocEnum_400Req001(String type) throws Exception {
            send(valid("\"type\":\"" + type + "\"")).andExpect(validation())
                    .andExpect(jsonPath("$.message").value("Unknown notification type: " + type));
            verify(notificationRepo, never()).save(any());
        }

        @ParameterizedTest
        @ValueSource(strings = {"[]", "[\"a\"]", "\"chuoi\"", "{\"k\":{\"nested\":1}}", "{\"k\":[1,2]}"})
        void dataSaiKieu_400Req002(String data) throws Exception {
            send(valid("\"data\":" + data)).andExpect(malformed());
        }

        @ParameterizedTest
        @ValueSource(strings = {"{\"amount\":1000}", "{\"ok\":true}", "{\"rate\":1.5}", "{\"a\":\"x\",\"b\":2}"})
        void dataGiaTriSoHoacBoolean_400Req002(String data) throws Exception {
            send(valid("\"data\":" + data)).andExpect(malformed());
            verifyNoInteractions(notificationRepo);
        }

        @Test
        void dataGiaTriChuoi_vanNhan() throws Exception {
            send(valid("\"data\":{\"amount\":\"1000\",\"ok\":\"true\"}")).andExpect(status().isOk());
            assertThat(savedNotification().getData()).isEqualTo("{\"amount\":\"1000\",\"ok\":\"true\"}");
        }

        @ParameterizedTest
        @ValueSource(strings = {"{}", "[]"})
        void emailSaiKieu_400Req002(String email) throws Exception {
            send(valid("\"email\":" + email)).andExpect(malformed());
        }

        @ParameterizedTest
        @ValueSource(strings = {"text/plain", "application/xml"})
        void contentTypeSai_415(String contentType) throws Exception {
            mvc.perform(post(URL).header(SECRET_HEADER, INTERNAL_SECRET).contentType(contentType)
                            .content(valid(null)))
                    .andExpect(status().isUnsupportedMediaType());
        }

        @ParameterizedTest
        @ValueSource(strings = {"not-an-email", "a@", "@example.test", "a@@example.test", "a b@example.test",
                "koc@example..test", "koc@exa mple.test", "koc.@example.test"})
        void emailSaiDinhDang_200_vanLuuInApp_boKenhEmail(String email) throws Exception {
            send(valid("\"email\":\"" + email + "\""))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.queued").value(0))
                    .andExpect(jsonPath("$.status").value("IN_APP_ONLY"))
                    .andExpect(jsonPath("$.errors").doesNotExist());
            assertThat(savedNotification().getUserId()).isEqualTo(USER);
            verifyNoInteractions(outbox);
        }

        @Test
        void emailSaiDinhDang_logWarnDaChe_khongInEmailDayDu(CapturedOutput output) throws Exception {
            send(valid("\"email\":\"secretuser@@example.test\"")).andExpect(status().isOk());
            assertThat(output.getAll())
                    .contains("Bo kenh email cho userId=" + USER)
                    .contains("se***")
                    .doesNotContain("secretuser");
        }

        @Test
        void emailSaiDinhDang_coDevice_vanQueuePush_khongQueueEmail() throws Exception {
            when(deviceRepo.findAllByUserId(USER)).thenReturn(List.of(device(USER, "tok-a")));
            send(valid("\"email\":\"not-an-email\""))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.queued").value(1))
                    .andExpect(jsonPath("$.status").value("QUEUED"));
            assertThat(enqueued()).singleElement().satisfies(d -> {
                assertThat(d.channel()).isEqualTo(NotificationChannel.PUSH);
                assertThat(d.recipient()).isEqualTo("tok-a");
            });
        }

        @Test
        void emailSai_nhungFieldKhacSai_van400() throws Exception {
            // Nới lỏng chỉ áp dụng cho email: title sai vẫn 400, và không có lỗi email trong body.
            send(body("\"" + USER + "\"", "\"\"", "\"b\"", "\"email\":\"not-an-email\""))
                    .andExpect(validation())
                    .andExpect(jsonPath("$.errors.title").exists())
                    .andExpect(jsonPath("$.errors.email").doesNotExist());
            verifyNoInteractions(notificationRepo, outbox);
        }

        @Test
        void emailSai_typeLa_van400() throws Exception {
            send(valid("\"email\":\"not-an-email\",\"type\":\"UNKNOWN\"")).andExpect(validation());
            verifyNoInteractions(notificationRepo, outbox);
        }

        @Test
        void emailCoKhoangTrang2Dau_duocStrip_queueEmail() throws Exception {
            send(valid("\"email\":\"  koc@example.test \"")).andExpect(status().isOk())
                    .andExpect(jsonPath("$.queued").value(1));
            assertThat(enqueued()).singleElement()
                    .satisfies(d -> assertThat(d.recipient()).isEqualTo("koc@example.test"));
        }

        @Test
        void dataCoXuongDong_luuJsonHopLe() throws Exception {
            send(valid("\"data\":{\"note\":\"dong1\\ndong2\\tx\"}")).andExpect(status().isOk());
            String data = savedNotification().getData();
            assertThatCode(() -> new ObjectMapper().readTree(data)).doesNotThrowAnyException();
        }
    }

    // ------------------------------------------------------------------ biên
    @Nested
    @DisplayName("Biên / ngoài khoảng")
    class Boundary {

        @Test
        void title201KyTu_400() throws Exception {
            send(body("\"" + USER + "\"", "\"" + "a".repeat(201) + "\"", "\"b\"", null))
                    .andExpect(validation()).andExpect(jsonPath("$.errors.title").exists());
        }

        @Test
        void bodyRatDai_cotText_nhan() throws Exception {
            send(body("\"" + USER + "\"", "\"t\"", "\"" + "x".repeat(20_000) + "\"", null))
                    .andExpect(status().isOk());
        }

        /**
         * Email đúng cú pháp với độ dài local/domain tuỳ ý. Domain gồm các nhãn ≤63 ký tự, kết thúc ".test".
         * Lưu ý @Email (Hibernate) giới hạn local ≤64 và domain ≤255 → email hợp lệ dài nhất 320 ký tự,
         * nên mọi email >500 ký tự đều bị bỏ kênh email (dù do @Size hay @Email).
         */
        private static String email(int localLen, int domainLen) {
            StringBuilder d = new StringBuilder();
            while (d.length() < domainLen - 5) {
                d.append("b".repeat(62)).append('.');
            }
            d.setLength(domainLen - 5);
            if (d.charAt(d.length() - 1) == '.') {
                d.setCharAt(d.length() - 1, 'b'); // nhãn cuối thành 63 ký tự, vẫn hợp lệ
            }
            String e = "a".repeat(localLen) + "@" + d + ".test";
            assertThat(e).hasSize(localLen + 1 + domainLen);
            return e;
        }

        @Test
        void emailDaiNhatHopLe_local64_domain255_queueEmail() throws Exception {
            String e = email(64, 255); // 320 ký tự
            send(valid("\"email\":\"" + e + "\"")).andExpect(status().isOk())
                    .andExpect(jsonPath("$.queued").value(1));
            assertThat(enqueued()).singleElement().satisfies(d -> {
                assertThat(d.channel()).isEqualTo(NotificationChannel.EMAIL);
                assertThat(d.recipient()).isEqualTo(e);
            });
        }

        @Test
        void emailLocal65_200_boKenhEmail() throws Exception {
            send(valid("\"email\":\"" + email(65, 255) + "\"")).andExpect(status().isOk())
                    .andExpect(jsonPath("$.status").value("IN_APP_ONLY"));
            verifyNoInteractions(outbox);
        }

        @Test
        void emailDomain256_200_boKenhEmail() throws Exception {
            send(valid("\"email\":\"" + email(64, 256) + "\"")).andExpect(status().isOk())
                    .andExpect(jsonPath("$.status").value("IN_APP_ONLY"));
            verifyNoInteractions(outbox);
        }

        @ParameterizedTest
        @ValueSource(ints = {500, 501, 502, 2000})
        void emailRatDai_200_vanLuuInApp_boKenhEmail(int len) throws Exception {
            send(valid("\"email\":\"" + email(64, len - 65) + "\""))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.status").value("IN_APP_ONLY"))
                    .andExpect(jsonPath("$.errors").doesNotExist());
            assertThat(savedNotification().getUserId()).isEqualTo(USER);
            verifyNoInteractions(outbox);
        }

        @Test
        void emailDaiNhatHopLe_coKhoangTrang2Dau_stripRoiNhan() throws Exception {
            String e = email(64, 255);
            send(valid("\"email\":\"  " + e + "  \"")).andExpect(status().isOk())
                    .andExpect(jsonPath("$.queued").value(1));
        }

        @Test
        void unicodeVaEmoji_trongTitle_nhan() throws Exception {
            send(body("\"" + USER + "\"", "\"Đơn hàng 🎉 đã duyệt\"", "\"b\"", null)).andExpect(status().isOk());
            assertThat(savedNotification().getTitle()).isEqualTo("Đơn hàng 🎉 đã duyệt");
        }

        @Test
        void userIdNil_uuidToan0_nhan() throws Exception {
            send(body("\"00000000-0000-0000-0000-000000000000\"", "\"t\"", "\"b\"", null))
                    .andExpect(status().isOk());
        }
    }

    // ------------------------------------------------------------------ xác thực internal
    @Nested
    @DisplayName("X-Internal-Secret")
    class Secret {

        @Test
        void thieuHeader_403() throws Exception {
            mvc.perform(post(URL).contentType(JSON).content(valid(null))).andExpect(forbidden())
                    .andExpect(jsonPath("$.message").value("Invalid internal secret"));
            verifyNoInteractions(notificationRepo, outbox);
        }

        @ParameterizedTest
        @ValueSource(strings = {"", " ", "wrong", "FIXTURE-INTERNAL-SECRET", "fixture-internal-secret ",
                " fixture-internal-secret", "fixture-internal-secre", "fixture-internal-secretX"})
        void saiSecret_403(String secret) throws Exception {
            mvc.perform(post(URL).header(SECRET_HEADER, secret).contentType(JSON).content(valid(null)))
                    .andExpect(forbidden());
            verifyNoInteractions(notificationRepo, outbox);
        }

        @Test
        void khongCanJwt_chiCanSecret() throws Exception {
            // /api/v1/internal/** permitAll ở SecurityConfig; JWT user bất kỳ không thay được secret.
            mvc.perform(post(URL).with(as("admin", UUID.randomUUID())).contentType(JSON).content(valid(null)))
                    .andExpect(forbidden());
        }

        @Test
        void thieuSecret_bodySai_403() throws Exception {
            mvc.perform(post(URL).contentType(JSON).content("{}")).andExpect(forbidden());
        }

        @Test
        void saiSecret_jsonHong_403KhongLoChiTiet() throws Exception {
            mvc.perform(post(URL).header(SECRET_HEADER, "wrong").contentType(JSON).content("{\"userId\":"))
                    .andExpect(forbidden()).andExpect(jsonPath("$.errors").doesNotExist());
            verifyNoInteractions(notificationRepo, outbox);
        }
    }
}
