package com.influencer.notification.core.domain.model;

/**
 * Phân loại thông báo của contract POST /api/v1/internal/notifications/send.
 * Caller gửi chuỗi tên ({@code type}); notification-service ánh xạ sang enum
 * và từ chối giá trị lạ (HTTP 400). Thêm giá trị mới bằng cách khai enum —
 * caller cũ không bị ảnh hưởng.
 */
public enum NotificationType {
    /** business-service duyệt hồ sơ công ty (email + push/in-app). */
    BUSINESS_PROFILE_APPROVED,
    /** business-service từ chối hồ sơ công ty, body kèm lý do Admin nhập. */
    BUSINESS_PROFILE_REJECTED,
    /** invitation campaign (koc/campaign-service). */
    INVITATION,
    /** thông tin gửi/nhận hàng mẫu (content-service). */
    SHIPMENT,
    /** duyệt / yêu cầu sửa bản nháp (content-service). */
    DRAFT_REVIEW,
    /** kết quả kiểm tra bài đăng (content-service). */
    POST_COMPLIANCE,
    /** nhắc deadline / task quá hạn (BR-5.3). */
    TASK_OVERDUE,
    /** mốc thanh toán (payment-service). */
    PAYMENT,
    /** mốc khiếu nại (dispute). */
    DISPUTE,
    /** hệ thống — bảo trì, khuyến cáo. */
    SYSTEM,

    ;
}
