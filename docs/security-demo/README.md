# Kịch bản Demo Tấn công & Kiểm chứng Bảo mật (OWASP Top 10)

Thư mục này chứa bộ kịch bản demo trực tiếp (PowerShell + HTML) dùng để kiểm chứng cơ chế phòng thủ của hệ thống **InternHiring** trên môi trường local (`http://localhost:8080` và `http://localhost:5173`), phục vụ trình bày mục **5.1.3** trong [required.txt](../required.txt).

> **Lưu ý phạm vi**: Chỉ chạy các kịch bản này trên môi trường local/staging của dự án InternHiring.

---

## Chuẩn bị trước khi demo

1. Khởi động Backend:
   ```powershell
   ./gradlew bootRun
   ```
2. (Tùy chọn cho phần demo trình duyệt XSS/CSRF) Khởi động Frontend:
   ```powershell
   npm run dev
   ```
3. Chạy nhanh toàn bộ 4 kịch bản bằng 1 lệnh:
   ```powershell
   .\docs\security-demo\run-all-demos.ps1
   ```
   Hoặc chạy riêng từng kịch bản bên dưới khi thuyết trình.

---

## Danh sách 4 kịch bản demo

### 1. SQL Injection — `01-sql-injection.ps1`
- **Lệnh chạy**:
  ```powershell
  .\docs\security-demo\01-sql-injection.ps1
  ```
- **Mục tiêu tấn công**:
  1. Payload tautology `' OR '1'='1` vào `GET /api/companies/search-by-location?keyword=...` để cố gắng trích xuất toàn bộ địa chỉ công ty.
  2. Payload `UNION SELECT` và stacked query `'; DROP TABLE jobs;--` để cố gắng đọc bảng `users` hoặc xóa bảng `jobs`.
  3. Payload nối biểu thức SQL vào path parameter `GET /api/jobs/1%20OR%201=1`.
- **Kết quả kỳ vọng (Hệ thống an toàn)**:
  - API tìm kiếm trả `200 OK` với danh sách rỗng `[]` (chuỗi tấn công bị coi là dữ liệu thường, không thực thi SQL).
  - `/api/jobs/1%20OR%201=1` bị từ chối bằng `400 Bad Request` do ép kiểu `Long`, không rò rỉ SQL error.
  - Truy vấn lại `/api/jobs` sau stacked query vẫn `200 OK`, dữ liệu nguyên vẹn.
- **Cơ chế phòng vệ dẫn chiếu**: Spring Data JPA & JPQL parameterized query (`:param`), Hibernate `ddl-auto: validate`.

---

### 2. Cross-Site Scripting (XSS) — `02-xss.ps1` + Trình duyệt
- **Lệnh chạy (CLI)**:
  ```powershell
  .\docs\security-demo\02-xss.ps1
  ```
  (Nếu muốn test trực tiếp endpoint Stripe chống `javascript:alert(1)` bằng token thật, truyền thêm `-Token "<Bearer_JWT>"`.)
- **Demo thêm trên trình duyệt (Frontend)**:
  1. Mở đường dẫn chứa payload Reflected XSS:
     `http://localhost:5173/jobs?keyword=%3Cscript%3Ealert(%27XSS%27)%3C/script%3E`
     -> Quan sát: không có popup `alert` nào chạy, chuỗi `<script>...` được React render thành văn bản thuần.
  2. Mở DevTools -> tab **Network** -> kiểm tra response header từ Backend và Frontend (`vercel.json`) có `Content-Security-Policy`, `X-Content-Type-Options: nosniff`, `X-Frame-Options: DENY`.
- **Cơ chế phòng vệ dẫn chiếu**:
  - Frontend: React auto-escaping JSX, `src/lib/urlSafety.ts` (chặn iframe/image không an toàn), CSP trong `vercel.json`.
  - Backend: `SecurityConfig.java` (CSP `default-src 'none'`, `X-Content-Type-Options: nosniff`), `EmailService.escapeHtml()`, `StripeService.validateReturnUrl()` chặn scheme `javascript:`.

---

### 3. Cross-Site Request Forgery (CSRF) — `03-csrf.ps1` & `03-csrf-demo.html`
- **Lệnh chạy (CLI)**:
  ```powershell
  .\docs\security-demo\03-csrf.ps1
  ```
- **Demo trực quan trên trình duyệt (trang web giả mạo)**:
  1. Mở trực tiếp file [03-csrf-demo.html](./03-csrf-demo.html) trên trình duyệt (hoặc serve ở cổng khác: `python -m http.server 9999 --directory docs/security-demo` rồi vào `http://127.0.0.1:9999/03-csrf-demo.html`).
  2. Nhấn **Thử tấn công CSRF (Form POST)** -> form gửi thẳng tới `http://localhost:8080/api/purchases/checkout` mà không có `Authorization: Bearer` -> Backend chặn (`403 Forbidden`).
  3. Nhấn **Thử tấn công CSRF (Cross-Origin Fetch)** -> trình duyệt chặn ngay ở bước CORS preflight vì origin giả mạo không nằm trong whitelist của `SecurityConfig.java`.
- **Cơ chế phòng vệ dẫn chiếu**: Kiến trúc `SessionCreationPolicy.STATELESS` dùng `Authorization: Bearer <JWT>` (không dùng cookie phiên), kết hợp CORS whitelist chặt trong `SecurityConfig.java`.

---

### 4. Rate Limiting (Chống Brute-force / Flood) — `04-rate-limiting.ps1`
- **Lệnh chạy**:
  ```powershell
  .\docs\security-demo\04-rate-limiting.ps1
  ```
  (Mặc định demo trên `/api/purchases/checkout` giới hạn **20 req/phút**, gửi 25 request; có thể đổi sang tier Auth với `-Tier auth` giới hạn **30 req/phút**.)
- **Kết quả kỳ vọng (Hệ thống an toàn)**:
  - 20 request đầu tiên nhận header `X-RateLimit-Limit: 20` và `X-RateLimit-Remaining` giảm dần từ `19` về `0`.
  - Từ request thứ **21 trở đi**, Backend lập tức chặn bằng **HTTP `429 Too Many Requests`**, kèm header `Retry-After` và JSON `{"error":"Too Many Requests","message":"Rate limit exceeded. Please retry later."}`.
  - Gọi tiếp `GET /api/health` từ cùng IP vẫn trả `200 OK` (miễn trừ health check và Stripe webhook).
- **Cơ chế phòng vệ dẫn chiếu**: `RateLimitingFilter.java` đăng ký trước `JwtAuthFilter` trong `SecurityConfig.java`.

---

## Minh chứng tự động bằng JUnit 5 (có thể chạy trực tiếp trước hội đồng)

```powershell
.\gradlew.bat test --tests "com.internhiring.backend.security.RateLimitingFilterTests" --tests "com.internhiring.backend.controller.SecurityHeadersAndOwaspTests" --tests "com.internhiring.backend.service.StripeServiceTests" --tests "com.internhiring.backend.service.EmailServiceTests"
```

---

## Bộ kịch bản Hardcore nâng cao (`05` – `08`)

Dành cho phần hỏi đáp chuyên sâu trước hội đồng (tự động cấp IP giả lập ngẫu nhiên theo phiên nên chạy lại liên tục không bị dính bộ đếm cũ):

```powershell
# Chạy toàn bộ 4 kịch bản Hardcore (không cần token)
.\docs\security-demo\run-hardcore-demos.ps1

# Hoặc truyền thêm Bearer JWT của 1 tài khoản CANDIDATE để test sâu Leo thang đặc quyền & Open Redirect Stripe
.\docs\security-demo\run-hardcore-demos.ps1 -CandidateToken "<SUPABASE_ACCESS_TOKEN>"
```

| Script | Kịch bản tấn công nâng cao | Điều chứng minh được |
|---|---|---|
| [05-hardcore-sqli-blind-and-encoding.ps1](./05-hardcore-sqli-blind-and-encoding.ps1) | Time-Based Blind (`pg_sleep(5)`), Boolean Blind Oracle, Double-URL Encoding, Comment Obfuscation, Postgres Dollar-Quoting, Negative/Overflow Pagination Fuzzing | Không bị delay 5s, không lộ oracle TRUE/FALSE, clamp `size <= 100` chống OOM, overflow trả `400 Bad Request` |
| [06-hardcore-auth-jwt-and-rbac.ps1](./06-hardcore-auth-jwt-and-rbac.ps1) | JWT `alg: none` giả mạo `ADMIN`, JWT `HS256` ký giả, Bearer header rác 4KB, ma trận leo thang đặc quyền 6 endpoint Admin/Moderator/Simulate | Toàn bộ JWT giả bị chặn `401/403`, không crash `500`, Candidate không thể gọi endpoint Admin/Moderator |
| [07-hardcore-payment-fraud-and-webhook.ps1](./07-hardcore-payment-fraud-and-webhook.ps1) | Giả mạo Stripe Webhook `paid` (không chữ ký, sai HMAC-SHA256, replay timestamp năm 2020), khai thác `simulate-payment`, Open Redirect / Userinfo Spoofing / `javascript:` URI | Fail-closed toàn bộ webhook giả, khóa `simulate-payment`, chặn mọi redirect URL ngoài whitelist |
| [08-hardcore-concurrency-and-ratelimit.ps1](./08-hardcore-concurrency-and-ratelimit.ps1) | Bắn **30 luồng song song đồng thời** vào tier 20 req/phút (test Race Condition), kiểm tra cô lập tier + miễn trừ `/api/health`, dò Path Traversal & file nhạy cảm (`.env`, `/actuator/env`, `/h2-console`) | Thread-safe chính xác tuyệt đối (đúng 20 qua / 10 bị chặn `429`), không rò rỉ file hay console cấu hình |

