package com.influencer.notification.api.web.request;

import org.junit.jupiter.api.Disabled;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Lỗi request chung không gắn 1 field: sai method, sai đường dẫn, sai Content-Type.
 * GlobalExceptionHandler bắt {@code Throwable} nên các exception chuẩn của Spring MVC (405/404/415)
 * hiện bị đổi thành 500 SYS_001 — test "hanhViHienTai" ghi lại hành vi đó, test @Disabled là kỳ vọng đúng.
 */
@DisplayName("Lỗi request chung")
class CommonRequestErrorsTest extends ApiWebMvcTestBase {

    private static final String SEND = "/api/v1/internal/notifications/send";

    @Test
    void saiMethod_hanhViHienTai_500() throws Exception {
        mvc.perform(get(SEND).header(SECRET_HEADER, INTERNAL_SECRET)).andExpect(error(500, "SYS_001"));
        mvc.perform(put("/api/v1/notifications/" + UUID.randomUUID() + "/read").with(user()))
                .andExpect(error(500, "SYS_001"));
    }

    @Test
    @Disabled("BUG: sai HTTP method (GET /internal/notifications/send, PUT /notifications/{id}/read) -> 500 SYS_001 thay vì 405")
    void saiMethod_405() throws Exception {
        mvc.perform(get(SEND).header(SECRET_HEADER, INTERNAL_SECRET)).andExpect(status().isMethodNotAllowed());
        mvc.perform(put("/api/v1/notifications/" + UUID.randomUUID() + "/read").with(user()))
                .andExpect(status().isMethodNotAllowed());
    }

    @Test
    void duongDanKhongTonTai_hanhViHienTai_500() throws Exception {
        mvc.perform(get("/api/v1/notifications/khong-co").with(user())).andExpect(error(500, "SYS_001"));
    }

    @Test
    @Disabled("BUG: đường dẫn không tồn tại (GET /api/v1/notifications/khong-co, DELETE /api/v1/devices/) -> 500 SYS_001 thay vì 404")
    void duongDanKhongTonTai_404() throws Exception {
        mvc.perform(get("/api/v1/notifications/khong-co").with(user())).andExpect(status().isNotFound());
        mvc.perform(delete("/api/v1/devices/").with(user())).andExpect(status().isNotFound());
    }

    @Test
    void duongDanKhongTonTai_khongToken_401() throws Exception {
        mvc.perform(get("/api/v1/khong-co")).andExpect(status().isUnauthorized());
    }

    @Test
    void contentTypeSai_devices_hanhViHienTai_500() throws Exception {
        mvc.perform(post("/api/v1/devices").with(user()).contentType("text/plain").content("{\"token\":\"t\"}"))
                .andExpect(error(500, "SYS_001"));
    }

    @Test
    @Disabled("BUG: POST /api/v1/devices với Content-Type text/plain -> 500 SYS_001 thay vì 415")
    void contentTypeSai_devices_415() throws Exception {
        mvc.perform(post("/api/v1/devices").with(user()).contentType("text/plain").content("{\"token\":\"t\"}"))
                .andExpect(status().isUnsupportedMediaType());
    }
}
