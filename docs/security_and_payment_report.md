# Báo cáo Bảo mật Hệ thống & Tích hợp Thanh toán Trực tuyến — InternHiring

Tài liệu đối chiếu trực tiếp mã nguồn thực tế của hệ thống **InternHiring** (Backend: Spring Boot 4 / Java 25 / PostgreSQL + Supabase; Frontend: React / TypeScript / Vite) với các yêu cầu mục **5.1**, **5.2** và **5.3**.

---

## 5.1. Chính sách bảo mật và Cơ chế bảo vệ hệ thống TMĐT (L.O.3.2)

### 5.1.1. Chính sách bảo mật & An toàn truyền tải

#### a. Bộ chính sách an toàn thông tin áp dụng cho dự án
1. **Nguyên tắc đặc quyền tối thiểu (Least Privilege)**:
   - Người dùng chỉ được cấp đúng quyền theo vai trò (`CANDIDATE`, `RECRUITER`, `MODERATOR`, `ADMIN`).
   - Container Backend trong `Dockerfile` chạy bằng tài khoản hệ thống không có quyền root (`appuser:appgroup`).
   - Supabase Storage bucket `company` áp dụng Row-Level Security (RLS) tại migration `V10__fix_company_bucket_storage_policies.sql`: chỉ chủ sở hữu (`auth.uid()`) được phép `INSERT/UPDATE/DELETE` đối tượng trong thư mục của mình.
2. **Quản lý bí mật (Secret Management)**:
   - Toàn bộ khóa nhạy cảm (`DB_PASSWORD`, `SUPABASE_SERVICE_ROLE`, `STRIPE_SECRET_KEY`, `STRIPE_WEBHOOK_SECRET`, `RESEND_API_KEY`, `ADMIN_PASSWORD`) được nạp qua biến môi trường (`.env` bị loại trừ trong `.gitignore`), tuyệt đối không hardcode trong mã nguồn.
   - Bật GitGuardian secret scanning trên repository GitHub để phát hiện rò rỉ khóa sớm.
3. **Phân tách môi trường (Environment Separation)**:
   - Profile `test` chạy cô lập trên H2 in-memory; production bắt buộc `spring.jpa.hibernate.ddl-auto: validate` và quản lý schema tuần tự qua Flyway (`V1`–`V28`).
   - API thanh toán giả lập (`/api/purchases/simulate-payment`) bị khóa mặc định (`payment.simulation.enabled=false`) và giao diện chuyển khoản/thẻ giả lập trên FE chỉ hiển thị khi `import.meta.env.DEV`.
4. **Ghi nhận nhật ký kiểm toán (Audit Logging)**:
   - Mọi tác vụ quản trị nhạy cảm (đổi vai trò, khóa/xóa tài khoản, duyệt/xóa tin tuyển dụng, duyệt hồ sơ nhà tuyển dụng) đều được ghi vào bảng `audit_logs` kèm `actor_email`, `action`, `target_type`, `target_id`, `metadata` và `created_at`.

#### b. Mã hóa đường truyền (HTTPS / TLS 1.3) & HTTP Security Headers
- **Mã hóa tầng truyền tải**:
  - Frontend (Vercel) và Backend (Render) chấm dứt kết nối tại reverse proxy hỗ trợ **HTTPS / TLS 1.3**, tự động chuyển hướng HTTP sang HTTPS.
  - Kết nối Backend -> Supabase Auth API (`/auth/v1/user`), Backend -> Stripe API, Backend -> Resend API đều dùng HTTPS; kết nối SMTP bật `mail.smtp.starttls.enable=true`.
- **HTTP Security Headers được cấu hình đồng bộ hai đầu**:
  - **Backend (`SecurityConfig.java`)**:
    - `Strict-Transport-Security: max-age=31536000; includeSubDomains`
    - `X-Content-Type-Options: nosniff`
    - `X-Frame-Options: DENY`
    - `Referrer-Policy: strict-origin-when-cross-origin`
    - `Content-Security-Policy: default-src 'none'; frame-ancestors 'none'`
    - `Permissions-Policy: geolocation=(), microphone=(), camera=()`
  - **Frontend (`vercel.json`)**:
    - `Strict-Transport-Security: max-age=31536000; includeSubDomains; preload`
    - `X-Content-Type-Options: nosniff`, `X-Frame-Options: DENY`, `Referrer-Policy: strict-origin-when-cross-origin`, `Permissions-Policy: camera=(), microphone=(), geolocation=()`
    - `Content-Security-Policy` giới hạn rõ nguồn hợp lệ cho `script-src` (`'self'`, `https://js.stripe.com`), `connect-src` (Supabase, Render, Stripe, Sanity), `frame-src` (Stripe Checkout, Google Maps), `object-src 'none'`, `frame-ancestors 'none'`.

#### c. Bảo mật hạ tầng & Quy trình sao lưu – phục hồi dữ liệu (Backup & Recovery)
- **Bảo mật hạ tầng**:
  - Database PostgreSQL quản trị trên Supabase (kết nối TLS, tách biệt khóa `anon` và `service_role`).
  - Backend đóng gói Docker multi-stage build (`eclipse-temurin:25-jdk` -> `eclipse-temurin:25-jre`), runtime chạy user `appuser`.
- **Chiến lược sao lưu & phục hồi (RPO / RTO)**:
  - **Sao lưu tự động hằng ngày**: Supabase Managed PostgreSQL thực hiện Daily Backup (và Point-in-Time Recovery trên gói Pro).
  - **Sao lưu logic định kỳ (Logical Dump)**: Thực hiện `pg_dump` nén và mã hóa lưu ngoài cụm:
    ```bash
    pg_dump --format=custom --no-owner --dbname="$DB_URL" --file="backup_$(date +%Y%m%d_%H%M).dump"
    ```
  - **Quy trình phục hồi (DR Drill)**:
    1. Đưa hệ thống sang chế độ bảo trì / tạm ngưng ghi.
    2. Khôi phục bản dump gần nhất bằng `pg_restore --clean --if-exists --no-owner --dbname="$DB_URL" backup.dump`.
    3. Kiểm tra lịch sử `flyway_schema_history`, đối soát bảng `orders` và `user_subscriptions` với Stripe Dashboard.
    4. Mở lại lưu lượng và kiểm tra `/api/health`.
  - **Mục tiêu vận hành**: RPO <= 24 giờ (bản sao lưu ngày; hoặc <= 5 phút nếu bật PITR), RTO <= 60 phút.

---

### 5.1.2. Xác thực người dùng & Kiểm soát truy cập (AuthN & AuthZ)

#### a. Cơ chế xác thực (Authentication)
1. **Băm mật khẩu (BCrypt)**:
   - Người dùng đăng ký/đăng nhập qua **Supabase Auth** (sử dụng thuật toán băm **bcrypt** có salt tự động).
   - Backend cũng khai báo bean `BCryptPasswordEncoder` trong `SecurityConfig.java` cho tài khoản quản trị nội bộ/seed.
2. **Xác thực Email OTP**:
   - Đăng ký tài khoản (`Register.tsx`) và Quên/Đặt lại mật khẩu (`ResetPasswordDialog.tsx`, `ResetPassword.tsx`) sử dụng luồng **OTP qua email** (`supabase.auth.verifyOtp`). Thời gian hết hạn hiển thị đếm ngược 60 giây trên UI và được kiểm chứng hiệu lực thực tế bởi máy chủ Supabase Auth.
3. **JWT Stateless & Bảo vệ Cache Token**:
   - Client gửi `Authorization: Bearer <Supabase JWT>` trong mọi yêu cầu cần xác thực.
   - `JwtAuthFilter` trích xuất Bearer token và ủy quyền cho `SupabaseTokenVerificationService.verifyToken(jwt)` kiểm chứng trực tiếp với `https://<project-ref>.supabase.co/auth/v1/user`.
   - Khóa cache trong RAM được băm **SHA-256** (`cacheKey(token)`), tuyệt đối không lưu JWT thô trong heap, kèm TTL 45 giây và giới hạn tối đa 1.000 mục (`MAX_CACHE_SIZE`).
   - Liên kết tài khoản theo `supabase_id` (chỉ liên kết tài khoản cũ qua `/api/auth/me` khi `emailConfirmed == true`, tránh chiếm đoạt tài khoản qua email chưa xác minh).
   - Tài khoản bị khóa (`restricted = true`) bị chặn ngay tại `JwtAuthFilter` với mã `403 Forbidden`.

#### b. Ma trận phân quyền theo vai trò (RBAC Matrix)

Hệ thống áp dụng kiểm soát truy cập 2 lớp:
- **Backend (nguồn chân lý)**: `SecurityFilterChain` + `@EnableMethodSecurity` (`@PreAuthorize`) + kiểm tra chủ sở hữu tài nguyên (chống IDOR).
- **Frontend (UX Guard)**: Component `RoleRoute` trong `src/components/auth/RoleRoute.tsx`.

| Nhóm tài nguyên / Endpoint | Guest | CANDIDATE | RECRUITER | MODERATOR | ADMIN |
|---|:---:|:---:|:---:|:---:|:---:|
| `GET /api/health`, `/api/site-config`, `/api/categories/**` | Cho phép | Cho phép | Cho phép | Cho phép | Cho phép |
| `GET /api/jobs/**`, `/api/companies/**`, `/api/subscription-plans/**` | Cho phép | Cho phép | Cho phép | Cho phép | Cho phép |
| `GET /api/auth/me`, `GET/PUT /api/users/me/**` | 401/403 | Chính chủ | Chính chủ | Chính chủ | Chính chủ |
| `POST /api/jobs/{id}/apply`, `GET /api/candidate/**` | 401/403 | Chính chủ | 403 | 403 | 403 |
| `POST /api/recruiter/applications` (đăng ký lên NTD) | 401/403 | Cho phép | 403 | 403 | 403 |
| `POST/PUT/DELETE /api/recruiter/jobs/**`, xem đơn ứng tuyển | 401/403 | 403 | Chính chủ | 403 | 403 |
| `GET /api/jobs/{id}/management`, `/api/moderator/**` (duyệt tin, duyệt NTD) | 401/403 | 403 | 403 | Cho phép | Cho phép |
| `/api/admin/**`, `PUT /api/admin/site-config`, `GET /api/purchases/admin/all-orders` | 401/403 | 403 | 403 | 403 | Cho phép |
| `POST /api/purchases/checkout`, `/stripe/create-checkout-session`, `/verify-session`, `/{code}/cancel`, `/my-orders`, `/my-subscription` | 401/403 | Chính chủ | Chính chủ | Chính chủ | Chính chủ |
| `POST /api/purchases/stripe/webhook` | Xác thực chữ ký `Stripe-Signature` (HMAC-SHA256) | — | — | — | — |

---

### 5.1.3. Bảo mật ứng dụng web & Dữ liệu (OWASP) và Minh chứng kiểm tra

| Nguy cơ OWASP | Cơ chế phòng chống đã triển khai trong hệ thống | Tệp nguồn & Minh chứng kiểm tra |
|---|---|---|
| **A03: SQL Injection** | 100% truy vấn DB dùng Spring Data JPA / JPQL có tham số hóa (`:param`), không nối chuỗi SQL; kiểm tra schema với `ddl-auto: validate`. | `JobRepository.java`, `OrderRepository.java`; Test `SecurityHeadersAndOwaspTests.handlesSqlInjectionPayloadSafelyInPublicJobSearch` gửi `' OR '1'='1; DROP TABLE jobs;--` trả `200 OK` an toàn. |
| **A03: Cross-Site Scripting (XSS)** | React mặc định escape toàn bộ JSX; không dùng `dangerouslySetInnerHTML` cho nội dung người dùng; whitelist URL Google Maps iframe và ảnh bằng `urlSafety.ts`; Backend escape HTML nội dung email (`escapeHtml`) và chặn `javascript:` URL trong `validateReturnUrl`; áp dụng `Content-Security-Policy` ở cả BE và FE. | `urlSafety.ts`, `EmailService.java`, `StripeService.java`, `SecurityConfig.java`, `vercel.json`; Test `EmailServiceTests`, `StripeServiceTests.validatesReturnUrlAgainstAllowedOriginsAndPatterns`, `SecurityHeadersAndOwaspTests.attachesRequiredSecurityAndRateLimitHeaders`. |
| **A01: CSRF & Open Redirect** | Kiến trúc REST API `SessionCreationPolicy.STATELESS` dùng header `Authorization: Bearer <JWT>` (không lưu phiên trong cookie -> miễn nhiễm CSRF trình duyệt); cấu hình CORS chặt theo danh sách `allowedOrigins` / `allowedOriginPatterns`; xác thực `successUrl`/`cancelUrl` chống open-redirect. | `SecurityConfig.java`, `StripeService.java`; Test `StripeServiceTests.validatesReturnUrlAgainstAllowedOriginsAndPatterns`. |
| **A04/A07: Rate Limiting & Brute-force** | `RateLimitingFilter` đặt trước `JwtAuthFilter`, phân tầng theo IP (`X-Forwarded-For` / `remoteAddr`): `/api/auth/**` (30 req/phút), `/api/purchases/**` (20 req/phút), API chung (120 req/phút); miễn trừ `/api/health`, `OPTIONS` và `/api/purchases/stripe/webhook`; trả mã `429 Too Many Requests` kèm header `Retry-After`, `X-RateLimit-Limit`, `X-RateLimit-Remaining`. | `RateLimitingFilter.java`, `application.yml`; Test `RateLimitingFilterTests` (3 test case chứng minh trả 429, reset cửa sổ, cô lập tier và miễn trừ webhook). |
| **A01: Broken Access Control (RBAC & IDOR)** | Khóa endpoint theo role trong `SecurityConfig` + `@PreAuthorize`; kiểm tra `order.getUser().getId().equals(user.getId())`, quyền sở hữu tin tuyển dụng và CV; chặn user bị khóa tại `JwtAuthFilter`. | `SecurityConfig.java`, `StripeService.java`, `PurchaseService.java`, `SiteConfigControllerSecurityTests.java`, `SecurityHeadersAndOwaspTests.rejectsUnauthenticatedAccessToProtectedRoleEndpoints`. |

#### Lệnh chạy minh chứng tự động (JUnit 5 — 48/48 test pass)
```bash
.\gradlew.bat test
```
Kiểm tra nhanh Security Headers và Rate Limiting bằng `curl` khi chạy server local:
```bash
# 1. Kiểm tra HTTP Security Headers & RateLimit headers
curl -i http://localhost:8080/api/jobs

# 2. Kiểm tra phòng chống SQL Injection trên tham số tìm kiếm
curl -i "http://localhost:8080/api/jobs?keyword=%27%20OR%20%271%27%3D%271%3B%20DROP%20TABLE%20jobs%3B--"

# 3. Kiểm tra Rate Limiting trả về HTTP 429 trên /api/auth/me (chạy quá 30 lần/phút)
for ($i=1; $i -le 32; $i++) { curl.exe -s -o NUL -w "$i -> %{http_code}`n" http://localhost:8080/api/auth/me }
```

---

## 5.2. Giải pháp thanh toán trực tuyến & bảo mật (L.O.3.3)

### 5.2.1. Các phương thức thanh toán trực tuyến: So sánh và Lựa chọn

| Tiêu chí | **Stripe Checkout (Được lựa chọn)** | VNPay | MoMo Business | PayOS (VietQR) |
|---|---|---|---|---|
| **Phương thức hỗ trợ** | Visa, Mastercard, JCB, AMEX, Apple Pay/Google Pay | ATM nội địa, VNPay-QR, thẻ quốc tế | Ví MoMo, QR | Chuyển khoản VietQR 24/7 |
| **Quy trình đăng ký Sandbox** | Đăng ký online trong 5 phút, có ngay Test API Key & Stripe CLI | Cần hồ sơ đăng ký Merchant / gửi email duyệt sandbox | Cần thông tin doanh nghiệp / đối tác | Nhanh cho tài khoản ngân hàng VN |
| **Chi phí giao dịch tham khảo** | ~2.9% + $0.30 (thẻ quốc tế) | ~1.1% (nội địa) / ~2.5% (quốc tế) | ~1.5% – 2.5% | ~0% – 0.5% / phí gói |
| **Tiêu chuẩn bảo mật** | **PCI-DSS Level 1**, 3D Secure 2 (SCA), Radar chống gian lận, Webhook HMAC-SHA256 | PCI-DSS, 3DS, Checksum HMAC-SHA512 | PCI-DSS, HMAC-SHA256 | OAuth2 + Checksum HMAC-SHA256 |
| **Ưu điểm** | Tài liệu chuẩn quốc tế, Hosted Checkout giảm phạm vi tuân thủ xuống **PCI-DSS SAQ A**, SDK Java chính thức, hỗ trợ đa tiền tệ (`VND`), Stripe CLI test webhook cục bộ dễ dàng | Phổ biến tại VN, hỗ trợ mạnh thẻ ATM nội địa | Phổ biến với sinh viên VN | Không phí cao, tiền về nhanh qua VietQR |
| **Nhược điểm** | Chưa hỗ trợ trực tiếp thẻ ATM NAPAS nội địa; cần pháp nhân nước ngoài hoặc Stripe Atlas để go-live tại VN | Quy trình duyệt tài khoản thật/sandbox lâu hơn | Không hỗ trợ thẻ quốc tế trực tiếp mượt bằng Stripe | Chỉ hỗ trợ chuyển khoản ngân hàng VN |

**Lý do lựa chọn cho InternHiring**:
- Áp dụng **Stripe Checkout (Hosted Payment Page)** làm cổng thanh toán thực tế cho gói **InternHiring Member** (`MEMBER_MONTHLY`: 99.000 VND/30 ngày, `MEMBER_YEARLY`: 990.000 VND/365 ngày).
- Hệ thống **không bao giờ thu thập, xử lý hay lưu trữ số thẻ/CVV** trên máy chủ Backend (dữ liệu thẻ đi trực tiếp tới hạ tầng PCI-DSS Level 1 của Stripe), giúp giảm tối đa rủi ro lộ lọt dữ liệu thẻ.

---

### 5.2.2. Phân tích rủi ro, gian lận thanh toán và phương án dự phòng

| Rủi ro / Kịch bản tấn công | Hậu quả nếu không phòng thủ | Cơ chế kiểm soát đã cài đặt trong mã nguồn | Phương án dự phòng vận hành |
|---|---|---|---|
| **Giả mạo Webhook "đã thanh toán"** | Kẻ tấn công gửi POST giả lên `/api/purchases/stripe/webhook` để kích hoạt gói miễn phí | `StripeService.processWebhook()` bắt buộc có `STRIPE_WEBHOOK_SECRET`, xác thực chữ ký `Stripe-Signature` (HMAC-SHA256 + timestamp tolerance) bằng `Webhook.constructEvent()`; thiếu secret sẽ từ chối ngay (`IllegalStateException`). | Luôn rotate `STRIPE_WEBHOOK_SECRET` định kỳ và khi nghi ngờ rò rỉ; cảnh báo log lỗi xác thực chữ ký bất thường. |
| **Replay Attack & Race Condition (Double Fulfillment)** | Webhook gửi lại hoặc `verify-session` chạy đồng thời khiến cộng dồn thời hạn gói 2 lần | Bảng `processed_webhook_events` (`V23`) lưu `event_id` duy nhất (idempotency); `PurchaseService.fulfillOrder()` khóa dòng đơn hàng bằng **Pessimistic Write Lock** (`findByIdForUpdate`) và kiểm tra `order.getStatus() == COMPLETED`. | Đối soát định kỳ số lượng bản ghi `user_subscriptions` theo `order_id` duy nhất. |
| **Sửa giá / Đổi gói thanh toán (Price Tampering)** | Client truyền số tiền giả hoặc đổi sang gói Năm sau khi thanh toán gói Tháng | Giá luôn đọc từ bảng `subscription_plans` trong DB; khi fulfill, `fulfillPaidSession()` đối soát chặt `session.amountTotal == order.amount`, `currency` và `metadata.planId == order.plan.id`. | Nếu phát hiện lệch giá/gói, hệ thống ném ngoại lệ không kích hoạt gói và ghi log `ERROR` để Admin xử lý thủ công. |
| **IDOR khi xác minh phiên (`verify-session`)** | User A lấy `session_id` của User B để chiếm quyền kích hoạt | `StripeService.verifySession()` kiểm tra `order.getUser().getId().equals(user.getId())`, sai chủ sở hữu ném `AccessDeniedException (403)`. | Ghi log truy cập trái phép và giới hạn tần suất bằng `RateLimitingFilter` (20 req/phút). |
| **Open Redirect / Phishing qua `successUrl` / `cancelUrl`** | Kẻ tấn công chèn URL giả mạo sau khi thanh toán xong | `StripeService.validateReturnUrl()` kiểm tra scheme `http/https`, cấm userinfo/fragment, chỉ cho phép origin khớp danh sách CORS đã cấu hình. | Fallback về `STRIPE_DEFAULT_RETURN_URL` mặc định của hệ thống. |
| **Lạm dụng endpoint giả lập trên Production** | Gọi `/api/purchases/simulate-payment` để tự kích hoạt Member miễn phí | Tắt mặc định (`payment.simulation.enabled: false`), kiểm tra tại `PurchaseService.simulatePayment()`; FE ẩn tab giả lập khi không ở `DEV`. | Kiểm tra biến môi trường trước khi release (CI/CD checklist). |
| **Đơn treo / Stripe downtime / Mất kết nối sau thanh toán** | Tiền đã trừ nhưng người dùng tắt trình duyệt trước khi quay lại `successUrl` | Chạy song song 2 cơ chế chốt đơn: **Webhook bất đồng bộ** (`checkout.session.completed`, `async_payment_succeeded`) và **Verify chủ động** (`verify-session`) khi người dùng quay lại. Đơn `PENDING` tự hết hạn sau 15 phút (`ORDER_HOLD_MINUTES`) và Stripe Session tự hết hạn sau 30 phút; `SubscriptionSchedulerService` quét dọn mỗi phút. | Nếu Webhook lỗi tạm thời, Stripe tự retry tối đa 3 ngày; Admin có thể kiểm tra đối soát qua `/api/purchases/admin/all-orders` và Stripe Dashboard để xử lý hoàn tiền/khiếu nại (chargeback). |

---

## 5.3. Tích hợp thực tế cổng thanh toán trực tuyến (L.O.3.3)

### 5.3.1. Kiến trúc tích hợp & Sơ đồ tuần tự (Sequence Diagram)

#### Luồng 1: Tạo giao dịch, chuyển hướng Stripe Sandbox, xác thực chữ ký Webhook và cập nhật đơn hàng thành công

```mermaid
sequenceDiagram
    autonumber
    actor User as Người dùng (FE /purchase)
    participant BE as InternHiring Backend (Spring Boot)
    participant DB as PostgreSQL (Supabase)
    participant Stripe as Stripe Checkout (Sandbox)

    User->>BE: POST /api/purchases/checkout { planId, paymentMethod: STRIPE } (Bearer JWT)
    BE->>DB: Kiểm tra SubscriptionPlan & tạo/tái sử dụng Order (PENDING, giữ 15 phút)
    DB-->>BE: Trả về Order (orderCode, amount từ DB)
    BE-->>User: 200 OK (OrderResponse)

    User->>BE: POST /api/purchases/stripe/create-checkout-session { planId, successUrl, cancelUrl }
    BE->>BE: validateReturnUrl() chống Open Redirect
    BE->>Stripe: Session.create(lineItem từ DB, metadata: orderCode/userId/planId, expiresAt: 30m)
    Stripe-->>BE: Session { id: cs_test_..., url: https://checkout.stripe.com/... }
    BE->>DB: Cập nhật order.transactionId = session.id
    BE-->>User: 200 OK { checkoutUrl, sessionId, orderCode }

    User->>Stripe: Redirect sang Stripe Hosted Checkout & nhập thẻ thanh toán
    Stripe->>Stripe: Xử lý thanh toán / 3DS

    par Luồng Webhook (IPN Server-to-Server)
        Stripe->>BE: POST /api/purchases/stripe/webhook + Header Stripe-Signature
        BE->>BE: Webhook.constructEvent(payload, sigHeader, webhookSecret)
        BE->>DB: Kiểm tra & lưu event.id vào processed_webhook_events (Idempotency)
        BE->>DB: Lock Order (FOR UPDATE) & đối soát amount/currency/planId
        BE->>DB: Cập nhật Order=COMPLETED, tạo UserSubscription=ACTIVE, user.member=true
        BE-->>Stripe: 200 OK { received: true }
    and Luồng Redirect về Frontend
        Stripe-->>User: Redirect /purchase?session_id=cs_test_...&order_code=ORD-...
        User->>BE: POST /api/purchases/stripe/verify-session { sessionId } (Bearer JWT)
        BE->>Stripe: Session.retrieve(sessionId)
        BE->>DB: Kiểm tra ownership + Lock Order (FOR UPDATE) -> đã COMPLETED hoặc fulfill nếu chưa
        BE-->>User: 200 OK (OrderResponse: COMPLETED)
        User->>User: Hiển thị biên lai thành công & làm mới MemberBadge
    end
```

#### Luồng 2: Giao dịch thất bại, người dùng hủy hoặc hết hạn phiên

```mermaid
sequenceDiagram
    autonumber
    actor User as Người dùng (FE /purchase)
    participant BE as InternHiring Backend
    participant DB as PostgreSQL
    participant Stripe as Stripe Sandbox

    alt Trường hợp A: Thẻ bị từ chối / thanh toán thất bại
        User->>Stripe: Nhập thẻ test bị từ chối (Stripe declined test card 4000...0002)
        Stripe-->>User: Hiển thị lỗi thanh toán ngay trên Stripe Checkout
        Stripe->>BE: Webhook payment_intent.payment_failed / checkout.session.async_payment_failed
        BE->>BE: Xác thực Stripe-Signature + chống trùng event_id
        BE->>DB: Cập nhật Order (PENDING -> FAILED), lưu lý do lỗi & completedAt
        BE-->>Stripe: 200 OK { received: true }
    else Trường hợp B: Người dùng bấm hủy trên Stripe hoặc hủy đơn trên FE
        Stripe-->>User: Redirect /purchase?status=cancelled&order_code=ORD-...
        User->>User: Hiển thị thông báo "Đã hủy thanh toán"
        User->>BE: (Tùy chọn) POST /api/purchases/{orderCode}/cancel
        BE->>DB: Kiểm tra ownership & cập nhật Order (PENDING -> CANCELLED)
        BE-->>User: 200 OK (OrderResponse: CANCELLED)
    else Trường hợp C: Quá hạn 15 phút (FE/Scheduler) hoặc 30 phút (Stripe)
        Stripe->>BE: Webhook checkout.session.expired
        BE->>DB: Cập nhật Order (PENDING -> EXPIRED), completedAt
        BE-->>Stripe: 200 OK { received: true }
    end
```

---

### 5.3.2. Minh chứng giao dịch thành công / thất bại và các luồng xử lý

#### a. Minh chứng tự động bằng JUnit Tests (`StripeServiceTests` & `PurchaseServiceTests`)
Toàn bộ các kịch bản cốt lõi đã được kiểm thử tự động và đạt **100% pass**:
- **Thành công qua `checkout.session.completed` & `verify-session`**: `fulfillsWhenPaidSessionMatchesOrder` -> cập nhật `OrderStatus.COMPLETED`, kích hoạt `UserSubscription`, bật `user.member = true` và cộng dồn ngày hết hạn nếu còn hạn cũ.
- **Thành công bất đồng bộ (`checkout.session.async_payment_succeeded`)**: `fulfillsOrderOnAsyncPaymentSucceededWebhook`.
- **Thất bại qua `checkout.session.async_payment_failed`**: `marksPendingOrderFailedOnAsyncPaymentFailedWebhook` -> cập nhật `OrderStatus.FAILED`, không kích hoạt gói.
- **Thất bại thẻ qua `payment_intent.payment_failed`**: `marksPendingOrderFailedOnPaymentIntentFailedWebhook` -> cập nhật `OrderStatus.FAILED`, lưu mã lỗi Stripe (`Your card was declined.`).
- **Bảo vệ đơn đã hoàn tất khỏi webhook thất bại đến muộn**: `doesNotDowngradeCompletedOrderOnLateFailedWebhook`.
- **Hết hạn phiên (`checkout.session.expired`)**: `expiresPendingOrderOnSessionExpiredWebhook` -> cập nhật `OrderStatus.EXPIRED`.
- **Chống replay webhook trùng `event_id`**: `skipsDuplicateWebhookEventById`.
- **Từ chối webhook giả mạo / thiếu secret**: `rejectsWebhookWhenSecretIsNotConfigured`.
- **Từ chối gian lận lệch gói / số tiền**: `refusesToFulfillWhenPaidSessionIsForADifferentPlan`.

#### b. Hướng dẫn chạy thử và chụp ảnh minh chứng trực tiếp trên Stripe Sandbox (cho bản nộp báo cáo)
1. **Khởi động Backend, Frontend và Stripe CLI**:
   ```bash
   # Terminal 1 — Backend
   ./gradlew bootRun

   # Terminal 2 — Forward Stripe Webhook về localhost
   stripe listen --forward-to http://localhost:8080/api/purchases/stripe/webhook

   # Terminal 3 — Frontend
   npm run dev
   ```
2. **Kịch bản chụp minh chứng 1 — Thanh toán thành công**:
   - Đăng nhập tài khoản Candidate -> vào `/purchase` -> chọn gói Tháng (99.000 VND) -> bấm **Tiếp tục với Stripe**.
   - Trên Stripe Test Checkout, nhập thẻ test thành công của Stripe (4242...4242, ngày hết hạn tương lai, CVC bất kỳ).
   - **Ảnh cần chụp**: (1) Trang Stripe Test Checkout; (2) Log Stripe CLI báo `checkout.session.completed [200]`; (3) Màn hình `PurchaseSuccess` hiển thị mã đơn `ORD-...`, trạng thái `Đã kích hoạt` và huy hiệu `MemberBadge`; (4) Bản ghi `COMPLETED` trong bảng lịch sử đơn hàng & Stripe Test Dashboard.
3. **Kịch bản chụp minh chứng 2 — Thanh toán thất bại (Thẻ bị từ chối)**:
   - Tạo đơn mới -> sang Stripe Test Checkout -> nhập thẻ test declined của Stripe (`4000...0002` theo tài liệu Stripe Testing Cards).
   - **Ảnh cần chụp**: (1) Thông báo lỗi từ chối thẻ trên Stripe Checkout; (2) Log Stripe CLI báo `payment_intent.payment_failed [200]`; (3) Trạng thái đơn hàng `FAILED` trên bảng lịch sử đơn hàng `/purchase`.
4. **Kịch bản chụp minh chứng 3 — Hủy giao dịch & Hết hạn**:
   - Bấm nút **Back / Cancel** trên Stripe Checkout -> chụp ảnh toast thông báo hủy trên `/purchase`, sau đó bấm nút **Hủy đơn hàng** -> chụp trạng thái `CANCELLED` trên bảng lịch sử đơn hàng.
   - Hoặc giả lập webhook hết hạn bằng lệnh `stripe trigger checkout.session.expired` -> chụp log `200 OK` và trạng thái `EXPIRED`.
