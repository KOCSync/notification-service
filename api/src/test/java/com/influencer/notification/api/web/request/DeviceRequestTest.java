package com.influencer.notification.api.web.request;

import com.influencer.notification.core.domain.model.DeviceToken;
import org.junit.jupiter.api.Disabled;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.springframework.test.web.servlet.ResultActions;

import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Đăng ký / huỷ FCM device token: /api/v1/devices. */
class DeviceRequestTest extends ApiWebMvcTestBase {

    private static final String URL = "/api/v1/devices";
    private static final UUID ME = UUID.fromString("33333333-3333-3333-3333-333333333333");

    private ResultActions register(String body) throws Exception {
        return mvc.perform(post(URL).with(user(ME)).contentType(JSON).content(body));
    }

    private DeviceToken saved() {
        ArgumentCaptor<DeviceToken> captor = ArgumentCaptor.forClass(DeviceToken.class);
        verify(deviceRepo).save(captor.capture());
        return captor.getValue();
    }

    // ------------------------------------------------------------------ POST /devices
    @Nested
    @DisplayName("POST /api/v1/devices")
    class Register {

        @Test
        void happy_201_platformMacDinhAndroid() throws Exception {
            register("{\"token\":\"fcm-token-1\"}")
                    .andExpect(status().isCreated())
                    .andExpect(jsonPath("$.id").isNotEmpty())
                    .andExpect(jsonPath("$.token").value("fcm-token-1"))
                    .andExpect(jsonPath("$.platform").value("ANDROID"))
                    .andExpect(jsonPath("$.createdAt").value("2027-01-01T00:00:00Z"));
            assertThat(saved().getUserId()).isEqualTo(ME);
        }

        @ParameterizedTest(name = "platform={0} -> {1}")
        @CsvSource({"ANDROID,ANDROID", "IOS,IOS", "ios,IOS", "android,ANDROID", "' iOS ',IOS", "Android,ANDROID"})
        void platformHopLe_chuanHoaHoaVaTrim(String platform, String expected) throws Exception {
            register("{\"token\":\"t\",\"platform\":\"" + platform + "\"}")
                    .andExpect(status().isCreated())
                    .andExpect(jsonPath("$.platform").value(expected));
        }

        @Test
        void platformNull_macDinhAndroid() throws Exception {
            register("{\"token\":\"t\",\"platform\":null}")
                    .andExpect(status().isCreated()).andExpect(jsonPath("$.platform").value("ANDROID"));
        }

        @Test
        void tokenCoKhoangTrangDauCuoi_duocTrim() throws Exception {
            register("{\"token\":\"  abc:APA91b-xyz  \"}")
                    .andExpect(status().isCreated()).andExpect(jsonPath("$.token").value("abc:APA91b-xyz"));
            verify(deviceRepo).findByToken("abc:APA91b-xyz");
        }

        @Test
        void tokenDaCuaChinhMinh_dangKyLai201() throws Exception {
            when(deviceRepo.findByToken("t")).thenReturn(Optional.of(device(ME, "t")));
            register("{\"token\":\"t\",\"platform\":\"IOS\"}")
                    .andExpect(status().isCreated()).andExpect(jsonPath("$.platform").value("IOS"));
            verify(deviceRepo).deleteByToken("t");
        }

        @Test
        void tokenCuaUserKhac_400Noti002() throws Exception {
            when(deviceRepo.findByToken("t")).thenReturn(Optional.of(device(UUID.randomUUID(), "t")));
            register("{\"token\":\"t\"}").andExpect(error(400, "NOTI_002"))
                    .andExpect(jsonPath("$.message").value("Token already registered"));
            verify(deviceRepo, never()).save(any());
            verify(deviceRepo, never()).deleteByToken(any());
        }

        @Test
        void fieldLa_vaUserIdTrongBody_biBoQua() throws Exception {
            register("{\"token\":\"t\",\"userId\":\"" + UUID.randomUUID() + "\",\"x\":1}")
                    .andExpect(status().isCreated());
            assertThat(saved().getUserId()).isEqualTo(ME);
        }

        // --- thiếu dữ liệu
        @Test
        void bodyRong_400Req001() throws Exception {
            register("{}").andExpect(validation()).andExpect(jsonPath("$.errors.token").value("token is required"));
            verifyNoInteractions(deviceRepo);
        }

        @Test
        void khongCoBody_400Req002() throws Exception {
            mvc.perform(post(URL).with(user(ME)).contentType(JSON)).andExpect(malformed());
        }

        @ParameterizedTest
        @ValueSource(strings = {"null", "\"\"", "\"   \"", "\"\\n\\t\""})
        void tokenNullRongHoacKhoangTrang_400Req001(String token) throws Exception {
            register("{\"token\":" + token + "}").andExpect(validation())
                    .andExpect(jsonPath("$.errors.token").value("token is required"));
        }

        // --- sai format
        @ParameterizedTest
        @ValueSource(strings = {"{", "token=abc", "{\"token\":\"t\",}", "[]", "null"})
        void jsonHong_400Req002(String raw) throws Exception {
            register(raw).andExpect(malformed());
            verifyNoInteractions(deviceRepo);
        }

        @ParameterizedTest
        @ValueSource(strings = {"{}", "[]", "[\"a\"]"})
        void tokenSaiKieu_400Req002(String token) throws Exception {
            register("{\"token\":" + token + "}").andExpect(malformed());
        }

        @ParameterizedTest
        @ValueSource(strings = {"\"WEB\"", "\"\"", "\"  \"", "\"WINDOWS\"", "\"ANDROID_TV\"", "\"IOS,ANDROID\"", "1"})
        void platformKhongHopLe_400Req001(String platform) throws Exception {
            register("{\"token\":\"t\",\"platform\":" + platform + "}").andExpect(validation())
                    .andExpect(jsonPath("$.message").value("platform must be ANDROID or IOS"));
            verify(deviceRepo, never()).save(any());
        }

        @ParameterizedTest
        @ValueSource(strings = {"{}", "[]"})
        void platformSaiKieu_400Req002(String platform) throws Exception {
            register("{\"token\":\"t\",\"platform\":" + platform + "}").andExpect(malformed());
        }

        // --- biên
        @Test
        void token500KyTu_dungCotDb_nhan() throws Exception {
            register("{\"token\":\"" + "a".repeat(500) + "\"}").andExpect(status().isCreated());
        }

        @Test
        @Disabled("BUG: token không có @Size(max=500) nhưng cột device_tokens.token length=500 -> 501 ký tự lỗi DB (500)")
        void token501KyTu_400() throws Exception {
            register("{\"token\":\"" + "a".repeat(501) + "\"}").andExpect(validation());
        }

        // --- xác thực
        @Test
        void khongToken_401() throws Exception {
            mvc.perform(post(URL).contentType(JSON).content("{\"token\":\"t\"}")).andExpect(status().isUnauthorized());
            verifyNoInteractions(deviceRepo);
        }

        @Test
        void internalSecretKhongThayDuocJwt_401() throws Exception {
            mvc.perform(post(URL).header(SECRET_HEADER, INTERNAL_SECRET).contentType(JSON).content("{\"token\":\"t\"}"))
                    .andExpect(status().isUnauthorized());
        }
    }

    // ------------------------------------------------------------------ DELETE /devices/{token}
    @Nested
    @DisplayName("DELETE /api/v1/devices/{token}")
    class Unregister {

        @Test
        void happy_204() throws Exception {
            when(deviceRepo.findByToken("t-1")).thenReturn(Optional.of(device(ME, "t-1")));
            mvc.perform(delete(URL + "/t-1").with(user(ME))).andExpect(status().isNoContent());
            verify(deviceRepo).deleteByToken("t-1");
        }

        @Test
        void tokenChuaDauHaiChamVaCham_giuNguyen() throws Exception {
            // FCM token thật có ':' và có thể có '.', path variable không bị cắt đuôi.
            String token = "abc:APA91b.x_y-z";
            when(deviceRepo.findByToken(token)).thenReturn(Optional.of(device(ME, token)));
            mvc.perform(delete(URL + "/{token}", token).with(user(ME))).andExpect(status().isNoContent());
            verify(deviceRepo).deleteByToken(token);
        }

        @Test
        void tokenUrlEncoded_duocDecode() throws Exception {
            when(deviceRepo.findByToken("a b")).thenReturn(Optional.of(device(ME, "a b")));
            mvc.perform(delete(java.net.URI.create(URL + "/a%20b")).with(user(ME))).andExpect(status().isNoContent());
        }

        @Test
        void khongTimThay_404() throws Exception {
            mvc.perform(delete(URL + "/missing").with(user(ME))).andExpect(notFound())
                    .andExpect(jsonPath("$.message").value("Device token not found"));
            verify(deviceRepo, never()).deleteByToken(any());
        }

        @Test
        void tokenCuaUserKhac_404_khongXoa() throws Exception {
            when(deviceRepo.findByToken("t")).thenReturn(Optional.of(device(UUID.randomUUID(), "t")));
            mvc.perform(delete(URL + "/t").with(user(ME))).andExpect(notFound());
            verify(deviceRepo, never()).deleteByToken(any());
        }

        @Test
        void tokenRatDai_khongTimThay404() throws Exception {
            mvc.perform(delete(URL + "/" + "a".repeat(2000)).with(user(ME))).andExpect(notFound());
        }

        @Test
        void khongToken_401() throws Exception {
            mvc.perform(delete(URL + "/t")).andExpect(status().isUnauthorized());
            verifyNoInteractions(deviceRepo);
        }
    }
}
