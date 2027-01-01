package com.influencer.notification.api.web.request;

import com.influencer.notification.core.domain.model.Notification;
import org.junit.jupiter.api.Disabled;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.intThat;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Endpoint người dùng đọc / đánh dấu đã đọc: /api/v1/notifications/**. */
class NotificationRequestTest extends ApiWebMvcTestBase {

    private static final String BASE = "/api/v1/notifications";
    private static final UUID ME = UUID.fromString("22222222-2222-2222-2222-222222222222");

    // ------------------------------------------------------------------ GET /notifications
    @Nested
    @DisplayName("GET /api/v1/notifications")
    class ListNotifications {

        @Test
        void happy_macDinhPage0Size20_shapeDung() throws Exception {
            UUID id = UUID.randomUUID();
            when(notificationRepo.findByUserId(ME, 0, 20)).thenReturn(List.of(notification(id, ME, false)));
            when(notificationRepo.countByUserId(ME)).thenReturn(1L);
            mvc.perform(get(BASE).with(user(ME)))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.page").value(0))
                    .andExpect(jsonPath("$.size").value(20))
                    .andExpect(jsonPath("$.totalElements").value(1))
                    .andExpect(jsonPath("$.content[0].id").value(id.toString()))
                    .andExpect(jsonPath("$.content[0].title").value("Tiêu đề"))
                    .andExpect(jsonPath("$.content[0].body").value("Nội dung"))
                    .andExpect(jsonPath("$.content[0].type").value("SYSTEM"))
                    .andExpect(jsonPath("$.content[0].data").value("{\"k\":\"v\"}"))
                    .andExpect(jsonPath("$.content[0].read").value(false))
                    .andExpect(jsonPath("$.content[0].createdAt").exists());
        }

        @Test
        void rong_traContentRong() throws Exception {
            mvc.perform(get(BASE).with(user(ME)))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.content").isEmpty())
                    .andExpect(jsonPath("$.totalElements").value(0));
        }

        @Test
        void chiDocCuaChinhUserTrongJwt() throws Exception {
            mvc.perform(get(BASE).param("userId", UUID.randomUUID().toString()).with(user(ME)))
                    .andExpect(status().isOk());
            verify(notificationRepo).findByUserId(eq(ME), anyInt(), anyInt());
            verify(notificationRepo).countByUserId(ME);
        }

        @ParameterizedTest(name = "page={0}, size={1} -> page={2}, size={3}, offset={4}")
        @CsvSource({
                "0,1,0,1,0",
                "0,0,0,1,0",          // size min-1 -> kẹp lên 1
                "0,-5,0,1,0",         // size âm -> 1
                "0,100,0,100,0",      // size max
                "0,101,0,100,0",      // size max+1 -> kẹp 100
                "0,2147483647,0,100,0",
                "-1,20,0,20,0",       // page âm -> 0
                "-2147483648,20,0,20,0",
                "3,10,3,10,30",
                "1,20,1,20,20"
        })
        void phanTrang_kepGiaTri(int page, int size, int expPage, int expSize, int expOffset) throws Exception {
            mvc.perform(get(BASE).param("page", String.valueOf(page)).param("size", String.valueOf(size))
                            .with(user(ME)))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.page").value(expPage))
                    .andExpect(jsonPath("$.size").value(expSize));
            verify(notificationRepo).findByUserId(ME, expOffset, expSize);
        }

        @ParameterizedTest
        @ValueSource(strings = {"abc", "1.5", "2147483648", "-2147483649", "1e3", "--1", "+-1"})
        void pageSaiKieuHoacTranInt_400Req002(String page) throws Exception {
            mvc.perform(get(BASE).param("page", page).with(user(ME))).andExpect(malformed());
            verifyNoInteractions(notificationRepo);
        }

        @ParameterizedTest
        @ValueSource(strings = {"abc", "20.0", "99999999999", "true"})
        void sizeSaiKieuHoacTranInt_400Req002(String size) throws Exception {
            mvc.perform(get(BASE).param("size", size).with(user(ME))).andExpect(malformed());
        }

        @Test
        void pageRong_dungDefault() throws Exception {
            mvc.perform(get(BASE).param("page", "").param("size", "").with(user(ME)))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.page").value(0))
                    .andExpect(jsonPath("$.size").value(20));
        }

        @Test
        @Disabled("BUG: page*size tràn int (vd. page=21474837,size=100) -> offset âm truyền xuống DB (lỗi 500) — cần chặn 400 hoặc kẹp page")
        void pageQuaLon_khongTaoOffsetAm() throws Exception {
            mvc.perform(get(BASE).param("page", "21474837").param("size", "100").with(user(ME)))
                    .andExpect(status().is4xxClientError());
            verify(notificationRepo, never()).findByUserId(eq(ME), intThat(o -> o < 0), anyInt());
        }

        @Test
        void khongToken_401() throws Exception {
            mvc.perform(get(BASE)).andExpect(status().isUnauthorized());
            verifyNoInteractions(notificationRepo);
        }
    }

    // ------------------------------------------------------------------ PATCH /{id}/read
    @Nested
    @DisplayName("PATCH /api/v1/notifications/{id}/read")
    class MarkRead {

        @Test
        void happy_traReadTrue() throws Exception {
            UUID id = UUID.randomUUID();
            when(notificationRepo.findByIdAndUserId(id, ME)).thenReturn(Optional.of(notification(id, ME, false)));
            mvc.perform(patch(BASE + "/" + id + "/read").with(user(ME)))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.id").value(id.toString()))
                    .andExpect(jsonPath("$.read").value(true));
            verify(notificationRepo).save(org.mockito.ArgumentMatchers.argThat(Notification::isRead));
        }

        @Test
        void daDocRoi_vanTra200ReadTrue() throws Exception {
            UUID id = UUID.randomUUID();
            when(notificationRepo.findByIdAndUserId(id, ME)).thenReturn(Optional.of(notification(id, ME, true)));
            mvc.perform(patch(BASE + "/" + id + "/read").with(user(ME)))
                    .andExpect(status().isOk()).andExpect(jsonPath("$.read").value(true));
        }

        @Test
        void idUppercase_vanParseDuoc() throws Exception {
            UUID id = UUID.fromString("aaaaaaaa-bbbb-cccc-dddd-eeeeeeeeeeee");
            when(notificationRepo.findByIdAndUserId(id, ME)).thenReturn(Optional.of(notification(id, ME, false)));
            mvc.perform(patch(BASE + "/AAAAAAAA-BBBB-CCCC-DDDD-EEEEEEEEEEEE/read").with(user(ME)))
                    .andExpect(status().isOk());
        }

        @Test
        void khongTimThay_404() throws Exception {
            mvc.perform(patch(BASE + "/" + UUID.randomUUID() + "/read").with(user(ME)))
                    .andExpect(notFound())
                    .andExpect(jsonPath("$.message").value("Notification not found"));
        }

        @Test
        void thongBaoCuaUserKhac_404_vaTraTheoUserTrongJwt() throws Exception {
            UUID id = UUID.randomUUID();
            UUID other = UUID.randomUUID();
            when(notificationRepo.findByIdAndUserId(id, other)).thenReturn(Optional.of(notification(id, other, false)));
            mvc.perform(patch(BASE + "/" + id + "/read").with(user(ME))).andExpect(notFound());
            verify(notificationRepo).findByIdAndUserId(id, ME);
            verify(notificationRepo, never()).save(org.mockito.ArgumentMatchers.any());
        }

        @ParameterizedTest
        @ValueSource(strings = {"abc", "123", "11111111-1111-1111-1111", "11111111-1111-1111-1111-11111111111Z",
                "null", "0", "--"})
        void idSaiUuid_400Req002(String id) throws Exception {
            mvc.perform(patch(BASE + "/" + id + "/read").with(user(ME))).andExpect(malformed());
            verifyNoInteractions(notificationRepo);
        }

        @Test
        void khongToken_401() throws Exception {
            mvc.perform(patch(BASE + "/" + UUID.randomUUID() + "/read")).andExpect(status().isUnauthorized());
        }
    }

    // ------------------------------------------------------------------ GET /unread-count
    @Nested
    @DisplayName("GET /api/v1/notifications/unread-count")
    class UnreadCount {

        @ParameterizedTest
        @ValueSource(longs = {0, 1, 42, Long.MAX_VALUE})
        void happy_traSo(long count) throws Exception {
            when(notificationRepo.countUnreadByUserId(ME)).thenReturn(count);
            mvc.perform(get(BASE + "/unread-count").with(user(ME)))
                    .andExpect(status().isOk())
                    .andExpect(content().string(String.valueOf(count)));
        }

        @Test
        void queryParamLa_biBoQua() throws Exception {
            mvc.perform(get(BASE + "/unread-count").param("userId", UUID.randomUUID().toString()).with(user(ME)))
                    .andExpect(status().isOk());
            verify(notificationRepo).countUnreadByUserId(ME);
        }

        @Test
        void khongToken_401() throws Exception {
            mvc.perform(get(BASE + "/unread-count")).andExpect(status().isUnauthorized());
        }
    }

    // ------------------------------------------------------------------ POST /read-all
    @Nested
    @DisplayName("POST /api/v1/notifications/read-all")
    class ReadAll {

        @Test
        void happy_khongCoThongBao_200BodyRong() throws Exception {
            mvc.perform(post(BASE + "/read-all").with(user(ME)))
                    .andExpect(status().isOk())
                    .andExpect(content().string(""));
            verify(notificationRepo).findByUserId(ME, 0, 100);
        }

        @Test
        void nhieuHon1Trang_danhDauHet() throws Exception {
            List<Notification> page0 = new ArrayList<>();
            for (int i = 0; i < 100; i++) {
                page0.add(notification(UUID.randomUUID(), ME, false));
            }
            List<Notification> page1 = List.of(notification(UUID.randomUUID(), ME, false));
            when(notificationRepo.findByUserId(ME, 0, 100)).thenReturn(page0);
            when(notificationRepo.findByUserId(ME, 100, 100)).thenReturn(page1);
            mvc.perform(post(BASE + "/read-all").with(user(ME))).andExpect(status().isOk());
            verify(notificationRepo, times(101)).save(org.mockito.ArgumentMatchers.argThat(Notification::isRead));
            assertThat(page0).allMatch(Notification::isRead);
        }

        @Test
        void bodyBatKy_biBoQua() throws Exception {
            mvc.perform(post(BASE + "/read-all").with(user(ME)).contentType(JSON).content("{\"ids\":[1,2]}"))
                    .andExpect(status().isOk());
        }

        @Test
        void khongToken_401() throws Exception {
            mvc.perform(post(BASE + "/read-all")).andExpect(status().isUnauthorized());
            verifyNoInteractions(notificationRepo);
        }
    }

    // ------------------------------------------------------------------ xác thực / quyền chung
    @Nested
    @DisplayName("Xác thực / quyền")
    class Auth {

        @ParameterizedTest
        @ValueSource(strings = {"koc", "business", "admin", "moderator"})
        void moiRoleDaDangNhap_deuDocDuoc(String role) throws Exception {
            // Không có @PreAuthorize: endpoint dành cho mọi user đã đăng nhập, không có case 403 theo role.
            mvc.perform(get(BASE).with(as(role, ME))).andExpect(status().isOk());
            mvc.perform(get(BASE + "/unread-count").with(as(role, ME))).andExpect(status().isOk());
        }

        @Test
        void tokenKhongCoClaimRole_vanDocDuoc() throws Exception {
            mvc.perform(get(BASE).with(SecurityMockMvcRequestPostProcessors.jwt()
                    .jwt(j -> j.subject(ME.toString())))).andExpect(status().isOk());
        }

        @ParameterizedTest
        @ValueSource(strings = {"Bearer garbage", "Bearer ", "Bearer a.b.c", "Basic dXNlcjpwYXNz"})
        void tokenHongHoacSaiScheme_401(String authorization) throws Exception {
            mvc.perform(get(BASE).header("Authorization", authorization)).andExpect(status().isUnauthorized());
            verifyNoInteractions(notificationRepo);
        }

        @Test
        void subKhongPhaiUuid_hanhViHienTai_400Req001() throws Exception {
            // identity-service luôn phát sub là UUID; nếu lệch, UUID.fromString -> IllegalArgumentException -> REQ_001.
            mvc.perform(get(BASE).with(SecurityMockMvcRequestPostProcessors.jwt()
                    .jwt(j -> j.subject("not-a-uuid")))).andExpect(validation());
        }
    }
}
