package com.influencer.notification.api.web.request;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.influencer.notification.core.domain.model.Notification;
import com.influencer.notification.core.domain.model.NotificationChannel;
import com.influencer.notification.core.domain.model.NotificationDelivery;
import com.influencer.notification.core.domain.model.NotificationType;
import org.junit.jupiter.api.Disabled;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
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

        @Test
        void titleLaSo_JacksonEpThanhChuoi_nhan() throws Exception {
            // Hành vi hiện tại: Jackson ép scalar (số/boolean) sang String.
            send(body("\"" + USER + "\"", "123", "true", null)).andExpect(status().isOk());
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

        @Test
        void dataGiaTriSo_JacksonEpThanhChuoi_nhan() throws Exception {
            send(valid("\"data\":{\"amount\":1000,\"ok\":true}")).andExpect(status().isOk());
            assertThat(savedNotification().getData()).isEqualTo("{\"amount\":\"1000\",\"ok\":\"true\"}");
        }

        @ParameterizedTest
        @ValueSource(strings = {"{}", "[]"})
        void emailSaiKieu_400Req002(String email) throws Exception {
            send(valid("\"email\":" + email)).andExpect(malformed());
        }

        @ParameterizedTest
        @ValueSource(strings = {"text/plain", "application/xml"})
        @Disabled("BUG: Content-Type không hỗ trợ rơi vào handler Throwable -> 500 SYS_001 thay vì 415")
        void contentTypeSai_415(String contentType) throws Exception {
            mvc.perform(post(URL).header(SECRET_HEADER, INTERNAL_SECRET).contentType(contentType)
                            .content(valid(null)))
                    .andExpect(status().isUnsupportedMediaType());
        }

        @Test
        void contentTypeSai_hanhViHienTai_500() throws Exception {
            mvc.perform(post(URL).header(SECRET_HEADER, INTERNAL_SECRET).contentType("text/plain")
                            .content(valid(null)))
                    .andExpect(error(500, "SYS_001"));
        }

        @Test
        @Disabled("BUG: email không được validate định dạng — 'not-an-email' vẫn được queue gửi SMTP")
        void emailSaiDinhDang_400() throws Exception {
            send(valid("\"email\":\"not-an-email\"")).andExpect(validation())
                    .andExpect(jsonPath("$.errors.email").exists());
            verifyNoInteractions(outbox);
        }

        @Test
        @Disabled("BUG: data chứa ký tự điều khiển (\\n, \\t) không được escape -> cột data lưu JSON hỏng, FE parse lỗi")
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
        @Disabled("BUG: title không có @Size(max=200) nhưng cột notifications.title length=200 -> 201 ký tự lỗi DB (500)")
        void title201KyTu_400() throws Exception {
            send(body("\"" + USER + "\"", "\"" + "a".repeat(201) + "\"", "\"b\"", null))
                    .andExpect(validation()).andExpect(jsonPath("$.errors.title").exists());
        }

        @Test
        void bodyRatDai_cotText_nhan() throws Exception {
            send(body("\"" + USER + "\"", "\"t\"", "\"" + "x".repeat(20_000) + "\"", null))
                    .andExpect(status().isOk());
        }

        @Test
        @Disabled("BUG: email không giới hạn độ dài nhưng cột delivery outbox recipient length=500 -> lỗi DB (500)")
        void email501KyTu_400() throws Exception {
            String email = "a".repeat(489) + "@example.test"; // 502 ký tự
            send(valid("\"email\":\"" + email + "\"")).andExpect(validation());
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
        void thieuSecret_bodySai_hanhViHienTai_400() throws Exception {
            // Hiện tại @Valid chạy trước assertSecret -> caller không có secret vẫn thấy chi tiết lỗi validation.
            mvc.perform(post(URL).contentType(JSON).content("{}")).andExpect(validation());
        }

        @Test
        @Disabled("BUG: kiểm secret sau @Valid — request thiếu/sai secret với body sai nhận 400 + chi tiết field thay vì 403")
        void thieuSecret_bodySai_403() throws Exception {
            mvc.perform(post(URL).contentType(JSON).content("{}")).andExpect(forbidden());
        }
    }
}
