package com.influencer.notification.core.domain.model;

import java.util.Optional;
import java.util.regex.Pattern;

/**
 * Luat email nguoi nhan kenh EMAIL — dung chung cho moi duong vao (REST /internal/send, Kafka).
 *
 * <p>Email sai KHONG lam hong thong bao: caller bo kenh email, van luu in-app + push.
 * Chi nhan dia chi ASCII khong co quoted local part (SMTP adapter gui plain, khong SMTPUTF8).</p>
 *
 * <ul>
 *   <li>tong do dai (sau strip) &lt;= 500 — khop cot notification_delivery_outbox.recipient varchar(500);</li>
 *   <li>dung 1 dau '@'; local part 1..64 ky tu, dot-atom (khong cham dau/cuoi/lien tiep);</li>
 *   <li>domain &lt;= 255 ky tu, cac nhan 1..63 ky tu chu/so/'-' (khong '-' dau/cuoi nhan).</li>
 * </ul>
 */
public final class EmailAddresses {

    public static final int MAX_LENGTH = 500;
    static final int MAX_LOCAL_LENGTH = 64;
    static final int MAX_DOMAIN_LENGTH = 255;

    private static final String ATOM = "[A-Za-z0-9!#$%&'*+/=?^_`{|}~-]+";
    private static final Pattern LOCAL = Pattern.compile(ATOM + "(?:\\." + ATOM + ")*");
    private static final Pattern LABEL = Pattern.compile("[A-Za-z0-9](?:[A-Za-z0-9-]{0,61}[A-Za-z0-9])?");

    private EmailAddresses() {
    }

    /** null/rong/chi khoang trang -> null (khong gui email); con lai bo khoang trang 2 dau. */
    public static String normalize(String raw) {
        return raw == null || raw.isBlank() ? null : raw.strip();
    }

    /** Ly do email (da normalize, khac null) khong dung duoc; rong = hop le. */
    public static Optional<String> rejectReason(String email) {
        if (email.length() > MAX_LENGTH) {
            return Optional.of("email must be at most " + MAX_LENGTH + " characters");
        }
        int at = email.indexOf('@');
        if (at <= 0 || at != email.lastIndexOf('@') || at == email.length() - 1) {
            return Optional.of("email must be a valid email address");
        }
        String local = email.substring(0, at);
        String domain = email.substring(at + 1);
        if (local.length() > MAX_LOCAL_LENGTH || !LOCAL.matcher(local).matches()) {
            return Optional.of("email must be a valid email address");
        }
        if (domain.length() > MAX_DOMAIN_LENGTH || domain.endsWith(".")) {
            return Optional.of("email must be a valid email address");
        }
        for (String label : domain.split("\\.", -1)) {
            if (!LABEL.matcher(label).matches()) {
                return Optional.of("email must be a valid email address");
            }
        }
        return Optional.empty();
    }

    /**
     * Che email de log: toi da 2 ky tu dau + ten mien (chi giu den ky tu la dau tien, phan rac phia sau
     * co the chua PII, cat 65 ky tu) + do dai. Ky tu dieu khien/la bi thay '?', khong chen duoc dong log.
     */
    public static String mask(String email) {
        int at = email.lastIndexOf('@');
        String local = at >= 0 ? email.substring(0, at) : email;
        String head = local.substring(0, Math.min(2, local.length())).replaceAll("[^A-Za-z0-9._+-]", "?");
        String domain = at >= 0 ? "@" + email.substring(at + 1).replaceFirst("(?s)[^A-Za-z0-9.-].*$", "") : "";
        if (domain.length() > 65) {
            domain = domain.substring(0, 65) + "...";
        }
        return head + "***" + domain + " (len=" + email.length() + ")";
    }
}
