# notification-service

Gửi thông báo cho nền tảng AI-Powered Influencer Marketing: FCM push, SMTP email,
device token registry và delivery outbox có state machine chống trùng —
Spring Boot 3.5.3 · JDK 21 · PostgreSQL · Kafka · hexagonal 4 module.

## Kiến trúc: Hexagonal, multi-module Gradle

```
apps  ──► api   ──► core
  │                  ▲
  └─────► infra ─────┘
```

| Module | Vai trò | Nội dung |
|--------|---------|----------|
| `core` | Domain + application | `Notification`, `NotificationDelivery`, `DeviceToken`, `NotificationChannel` (`PUSH`, `EMAIL`), `NotificationType` (10 giá trị); use case (`port.in`), port outbound (`port.out` — gồm `EmailGatewayPort`, `PushGatewayPort`, `NotificationDeliveryOutboxPort`), `NotificationService`, `DeviceManagementService`. **Pure Java** — không phụ thuộc framework |
| `api` | Inbound adapter | REST controllers, DTO, `GlobalExceptionHandler`, `SecurityConfig` (resource server JWKS), `SwaggerConfig` |
| `infra` | Outbound adapter | JPA/PostgreSQL, Liquibase 001–002, Kafka consumer `ProfileReviewedKafkaConsumer` (inbox dedupe + DLT), `FirebasePushAdapter` (FCM), `GmailSmtpAdapter` (SMTP), delivery outbox publisher (`NotificationDeliveryOutboxPublisher`) + boot guard bất biến batch |
| `apps` | Bootstrap | `NotificationApplication`, wiring bean (`UseCaseConfig`, `TransactionalSendNotificationUseCase`), `application.yml` |

`api` và `infra` không thấy nhau; chiều phụ thuộc được Gradle ép ở compile-time.

## API

| Method | Path | Quyền |
|--------|------|-------|
| GET | `/api/v1/notifications` | user đăng nhập — danh sách thông báo của chính mình |
| PATCH | `/api/v1/notifications/{id}/read` | user đăng nhập — đánh dấu đã đọc |
| POST | `/api/v1/devices` | user đăng nhập — đăng ký FCM device token |
| DELETE | `/api/v1/devices/{token}` | user đăng nhập — gỡ device token |
| POST | `/api/v1/internal/notifications/send` | secret header `X-Internal-Secret` — service khác bắn notification (gửi cho 1 user, kèm kênh `email`/`data`) |

Swagger UI: `/swagger-ui.html`. Health: `/actuator/health`. Port mặc định **8089**.

**JWT (RS256)** verify qua JWKS của identity-service. Endpoint `/api/v1/internal/**`
**không dùng JWT** — gate bằng header `X-Internal-Secret` = secret riêng của
notification (`NOTIFICATION_INTERNAL_SECRET`, thiếu là fail-fast lúc boot).

## Delivery outbox — state machine chống trùng

Mỗi notification sinh row `notification_delivery_outbox` theo recipient
(UNIQUE `notification_id + channel + recipient`), commit CÙNG transaction với
notification. Worker chạy nền claim → gọi gateway → đánh dấu terminal:

```
PENDING ──claim──► SENDING ──► SENT | SKIPPED | FAILED | UNCERTAIN
                    │              (terminal, không claim lại)
                    └─ exception sau khi gateway đã gọi, hoặc lease hết hạn
                       trước khi biết kết quả ──► UNCERTAIN (terminal)
```

- **`UNCERTAIN` là terminal** — không có luồng tự động chuyển `SENT`. Xử lý
  thủ công: đối chiếu `last_error` + log với gateway (Mailtrap inbox / FCM
  response) rồi quyết định.
- **Replay `FAILED`** phải reset `attempts = 0` (claim từ chối row có
  `attempts >= 5`); replay `UNCERTAIN` chỉ khi đã xác nhận gateway CHƯA nhận
  thư, nếu không sẽ gửi trùng.
- **Trạng thái vận hành:** `batch-size` mặc định **1**; bất invariant
  `batchSize × total-timeout-ms < lease` (1 × 60000 < 90000). Hai lớp chặn:
  guard yml `YmlConfigGuardTest.yml_matchBatchSizeInvariant` (default trong
  yml) và **boot guard `DeliveryOutboxBatchInvariantGuard`** — service
  **từ chối start** nếu vi phạm (error chứa "batch invariant" +
  `NOTIFICATION_DELIVERY_BATCH_SIZE`) — đây là hành vi cố ý, không phải lỗi
  ngẫu nhiên; sửa cấu hình rồi chạy lại.
- **Cửa sổ kẹt tối đa** (row SENDING do process chết) = lease + chu kỳ sweep =
  90s + 30s = **120s** với cấu hình mặc định. Tăng lease (`NOTIFICATION_DELIVERY_LEASE`)
  làm phát hiện chậm tương ứng.

## Cron & job nền

| Job | Mặc định | Đổi qua env |
|---|---|---|
| `publishPending` — claim + deliver batch outbox | mỗi 1s | `NOTIFICATION_DELIVERY_PUBLISH_DELAY_MS` |
| `sweepStaleDelivering` — SENDING quá lease → UNCERTAIN | mỗi 30s | `NOTIFICATION_DELIVERY_SWEEP_DELAY_MS` |
| cleanup row terminal cũ | mỗi 1h | `NOTIFICATION_DELIVERY_CLEANUP_DELAY_MS`, retention 30d (`NOTIFICATION_DELIVERY_RETENTION`) |

## Kafka consumer (profile review)

Topic `business.profile.reviewed` (3 partitions) + DLT
`business.profile.reviewed.DLT`. Consumer **mặc định TẮT**
(`PROFILE_REVIEW_KAFKA_ENABLED=false`) — event tới qua REST nội bộ cho đến khi
cut-over rõ ràng. Dedupe theo `eventId` vào `profile_review_kafka_inbox`;
payload sai hợp đồng → DLT ngay, lỗi retry-able → retry 2 lần (1s backoff)
rồi DLT.

## Biến môi trường

Quan trọng (chi tiết đầy đủ trong `.env.example` ở **workspace root** — copy
thành `.env`, nằm ngoài git):

- `DB_URL` / `DB_USERNAME` / `DB_PASSWORD` — PostgreSQL `notification_db`;
  mặc định dev user `influencer`.
- `LIQUIBASE_ENABLED` — mặc định `false` (format thống nhất với
  identity-service); bật `true` khi chạy local/1 replica để service tự migrate.
- `NOTIFICATION_INTERNAL_SECRET` — secret RIÊNG của notification, verify
  `/api/v1/internal/**` (rỗng → fail-fast lúc boot).
- `EMAIL_ENABLED` — mặc định `false` (SMTP no-op, vẫn lưu DB `SKIPPED`).
  Bật `true` thiếu `EMAIL_HOST`/`EMAIL_PASSWORD` → fail-fast lúc boot.
- `EMAIL_USERNAME` / `EMAIL_PASSWORD` — SMTP auth (Gmail app password hoặc
  Mailtrap sandbox).
- `EMAIL_CONNECTION_TIMEOUT` / `EMAIL_READ_TIMEOUT` / `EMAIL_WRITE_TIMEOUT` —
  timeout socket SMTP (ms), mặc định 5000/10000/10000.
- `EMAIL_TOTAL_TIMEOUT` — deadline TỔNG một lần gửi email (ms), mặc định
  **60000**; phải < lease 90s. Hết deadline KHÔNG huỷ lời gửi — thread vẫn
  chạy, row giữ UNCERTAIN (xử lý thủ công).
- `EMAIL_FROM` / `EMAIL_FROM_NAME` — From riêng (để rỗng → dùng username).
  Lưu ý Gmail có thể ghi đè From nếu địa chỉ không phải alias đã xác minh.
- `FIREBASE_ENABLED` + `FIREBASE_CREDENTIALS_JSON` — FCM push; mặc định `false`
  (push bỏ qua, vẫn lưu DB). Service account JSON đưa qua env, KHÔNG commit
  (`firebase-key.json` đã gitignore).
- `NOTIFICATION_DELIVERY_BATCH_SIZE` — **ghi đè được batch-size**; nếu set
  phải tuân thủ bất biến trên (boot guard sẽ chặn khi vi phạm).
- `JWK_SET_URI`, `CORS_ALLOWED_ORIGINS` — JWKS identity + CORS.

## Build & chạy

```bash
./gradlew build                            # compile + test (77 tests)
./gradlew :apps:bootRun                    # chạy dev
java -jar apps/build/libs/notification-service.jar
```

- **Liquibase** tự chạy khi khởi động (`db/changelog`, changeset 001–002:
  inbox Kafka + delivery outbox).
- Với env: dot-source `../scripts/load-env.ps1` trước khi chạy (PowerShell).

## Kiểm thử

```bash
./gradlew test
```

77 test thực thi (0 fail), tổng XML 78 gồm 1 skip:
`NotificationContextLoadTest` chỉ chạy với `RUNTIME_INFRA_TESTS=true`
(full context cần Docker PostgreSQL thật tại `127.0.0.1:5432`).

Phân bổ: core=18, infra=47 (publisher 10 + adapter 12 + firebase 1 + kafka 12
+ store 9 + batch-invariant guard 3), apps=12 (binding 4 + yml-guard 6 +
context-load 1 + transactional-usecase 2).

## Ghi chú thiết kế

- **Anti-duplicate đầu tiên:** claim chỉ nhận `PENDING`; exception TRƯỚC khi
  gateway gọi → retry backoff (1s/5s/30s/5m, tối đa 5 lần thử rồi `FAILED`);
  exception SAU khi gateway gọi → `UNCERTAIN` terminal. Trade-off đã ghi nhận:
  chấp nhận có thể mất một lần gửi thay vì gửi trùng.
- **Lease tự bảo đảm:** các gateway có timeout tường minh (FCM 20s/20s; SMTP
  socket 5s/10s/10s + deadline tổng 60s) < lease 90s — sweep không cắt nhầm
  lần gửi bình thường.
- **Backlog đã biết:** Gmail thật chưa test (chỉ Mailtrap sandbox — thư không
  rời sandbox); phase split SMTP connect/sendMessage chờ team chụp lịch.
- **Git:** commit trên `feature/workflow` trước, gộp sang `main` khi ổn định.
