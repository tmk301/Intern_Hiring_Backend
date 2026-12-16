# Hướng dẫn Chạy Demo Tấn công & Kiểm chứng Bảo mật (OWASP Top 10)

Thư mục này chứa trọn bộ **9 kịch bản demo & kiểm chứng trực tiếp** (`01`–`09`, PowerShell + HTML) và **2 file chạy tổng** phục vụ trình bày Chương 5 (Mục **5.1.1 – 5.1.3** và **5.3.2**) trên cả môi trường **Local** (`http://localhost:8080` / `http://localhost:5173`) lẫn **Production** (`https://intern-hiring-backend-1.onrender.com` / `https://intern-hiring-prod.vercel.app`).

Mỗi kịch bản khi chạy sẽ tự in rõ khung gồm **Mã báo cáo (`TC-SEC-01`..`TC-SEC-12`, `TC-PAY-08`, `TC-PAY-10`)**, **Kẻ tấn công làm gì**, **Hệ thống đối phó** và kết quả **`[ĐẠT]` / `[LỖI]`**.

> **Lưu ý phạm vi:** Chỉ chạy các kịch bản này trên môi trường local/staging của dự án InternHiring.

---

## 1. Chuẩn bị trước khi demo

1. Khởi động **Backend** (tại thư mục `Intern_Hiring_Backend`):
   ```powershell
   .\gradlew.bat bootRun
   ```
2. Khởi động **Frontend** (tại thư mục `Intern_Hiring`, cần cho bước lấy token và demo trình duyệt XSS/CSRF):
   ```powershell
   npm run dev
   ```
3. Mở terminal PowerShell tại thư mục gốc `Intern_Hiring_Backend`.

---

## 2. Cách lấy Auth Token (`Supabase access_token`) để chạy demo đầy đủ

> **Quan trọng:** Hệ thống xác thực bằng **Supabase Access Token** của tài khoản đăng nhập thật (vai trò `CANDIDATE`). Không dùng JWT tự tạo hoặc token đã hết hạn.

### Cách 1: Copy nhanh trong 1 lệnh bằng DevTools Console (Khuyên dùng)
1. Mở `http://localhost:5173/login` và đăng nhập bằng một tài khoản **Ứng viên (`CANDIDATE`)**.
2. Nhấn **F12** -> chuyển sang tab **Console**.
3. Dán lệnh sau và nhấn **Enter** để copy trực tiếp token vào Clipboard:
   ```javascript
   copy(JSON.parse(localStorage.getItem(Object.keys(localStorage).find(k => k.includes('auth-token')))).access_token)
   ```
   *(Nếu muốn in ra màn hình thay vì tự copy, bỏ chữ `copy(...)` và thay bằng `console.log(...)`.)*
4. Gán vào biến PowerShell để dùng lại cho mọi lệnh demo:
   ```powershell
   $TOKEN = Get-Clipboard
   ```

### Cách 2: Lấy từ tab Network trong DevTools
1. Sau khi đăng nhập trên `http://localhost:5173`, nhấn **F12** -> mở tab **Network** -> tải lại trang (`F5`).
2. Nhấp vào yêu cầu `me` (`GET /api/auth/me`) -> mục **Request Headers**.
3. Tìm dòng `Authorization: Bearer eyJ...` -> copy toàn bộ chuỗi phía sau chữ `Bearer `.
4. Gán vào biến PowerShell:
   ```powershell
   $TOKEN = "eyJ..."
   ```

*(Các script tự động loại bỏ tiền tố `Bearer ` nếu lỡ copy dính. Khi chạy `run-hardcore-demos.ps1 -CandidateToken $TOKEN`, script sẽ tự kiểm tra qua `/api/auth/me` và báo `[OK] CandidateToken hợp lệ (HTTP 200)` nếu token còn hạn.)*

---

## 3. Chế độ KHÔNG truyền token vs. CÓ truyền token

Các script không tách thành 2 phiên bản file riêng mà dùng chung 1 file với tham số tùy chọn (`-Token` / `-CandidateToken`). Sự khác biệt cụ thể:

| Bộ demo | Chạy **KHÔNG truyền token** | Chạy **CÓ truyền `$TOKEN` (CANDIDATE thật)** |
|---|---|---|
| **Demo 02** (`02-xss.ps1`) | Kiểm tra 5 HTTP Security Headers và `TC-SEC-06` (Reflected XSS). **Bỏ qua** `TC-SEC-07` (`javascript:alert(1)` trên Stripe). | Chạy đủ Headers + `TC-SEC-06` **và gọi trực tiếp `TC-SEC-07`** chứng minh máy chủ chặn `javascript:alert(1)` bằng `HTTP 400`. |
| **Demo 06** (`06-hardcore-auth-jwt-and-rbac.ps1`) | Chạy `TC-SEC-09A/B` (JWT `alg:none`, ký giả HS256, rác 4 KB). Phần `TC-SEC-09C` test 6 API quản trị ở vai trò **Khách chưa đăng nhập (Guest)**. | Chạy đủ `TC-SEC-09A/B` **và chứng minh Leo thang đặc quyền dọc (RBAC)**: tài khoản `CANDIDATE` đã đăng nhập thật gọi 6 API Admin/Moderator/Simulate vẫn bị chặn `HTTP 403`. |
| **Demo 07** (`07-hardcore-payment-fraud-and-webhook.ps1`) | Chạy đủ `TC-PAY-08` (3 kiểu giả mạo Webhook HMAC/Replay) và `TC-PAY-10` (chặn `simulate-payment`). **Bỏ qua** 5 URL kiểm thử `TC-SEC-07` (Open Redirect). | Chạy đủ `TC-PAY-08`, `TC-PAY-10` (kèm danh tính `CANDIDATE`) **và mở khóa toàn bộ 5 URL độc hại của `TC-SEC-07`** (Open Redirect, `@` spoofing, `javascript:` -> `HTTP 400`). |
| **Demo 09** (`09-prod-security-posture.ps1`) | Kiểm chứng HTTPS/TLS, 6 Security Headers trên Vercel & Render, CORS Whitelist, `/api/health`, kẹp phân trang, khóa `simulate-payment` và chặn Admin không token. | Chạy đầy đủ mục bên trái **và kiểm chứng thêm RBAC trực tiếp trên Production**: `CANDIDATE` thật gọi `/api/auth/me` (`200`) nhưng gọi `/api/admin/users` bị chặn `403`. |
| **Demo 01, 03, 04, 05, 08** | Không cần token — chạy đầy đủ 100% kịch bản. | Không đổi hành vi. |

---

## 4. Lệnh chạy demo khi thuyết trình

### Chạy trọn bộ Cơ bản (`01` – `04`)
```powershell
# Chạy liên tục (tự động cấp IP giả lập mới mỗi lần chạy)
.\docs\security-demo\run-all-demos.ps1 -Token $TOKEN

# Chế độ thuyết trình (dừng chờ nhấn Enter sau mỗi bộ demo)
.\docs\security-demo\run-all-demos.ps1 -Token $TOKEN -StepPause
```

### Chạy trọn bộ Nâng cao / Hardcore (`05` – `08`)
```powershell
# Chạy đầy đủ với Candidate Token (khuyên dùng khi bảo vệ)
.\docs\security-demo\run-hardcore-demos.ps1 -CandidateToken $TOKEN

# Chế độ thuyết trình từng phần
.\docs\security-demo\run-hardcore-demos.ps1 -CandidateToken $TOKEN -StepPause

# Chạy nhanh không cần đăng nhập (bỏ qua bước Open Redirect live)
.\docs\security-demo\run-hardcore-demos.ps1
```

---

## 5. Bảng ánh xạ 9 file Demo với Mã kịch bản trong Báo cáo

| File Script | Mã / Hạng mục | Nội dung kiểm chứng | Lệnh chạy lẻ |
|---|---|---|---|
| [01-sql-injection.ps1](./01-sql-injection.ps1) | `TC-SEC-01`, `TC-SEC-02`, `TC-SEC-05` | Tautology `' OR '1'='1`, `UNION SELECT`, Stacked Query `DROP TABLE`, toàn vẹn dữ liệu, Path Variable `1 OR 1=1` | `.\docs\security-demo\01-sql-injection.ps1` |
| [02-xss.ps1](./02-xss.ps1) | `TC-SEC-06`, `TC-SEC-07` | 5 HTTP Security Headers, Reflected XSS trên API JSON, chặn `javascript:alert(1)` trên URL Stripe | `.\docs\security-demo\02-xss.ps1 -Token $TOKEN` |
| [03-csrf.ps1](./03-csrf.ps1) & [03-csrf-demo.html](./03-csrf-demo.html) | `TC-SEC-08` | Từ chối CORS Preflight từ tên miền lạ, chặn POST mang Cookie giả không có `Bearer JWT` | `.\docs\security-demo\03-csrf.ps1` |
| [04-rate-limiting.ps1](./04-rate-limiting.ps1) | `TC-SEC-10` | Gửi liên tiếp 24 yêu cầu vào ngưỡng 20 req/phút (chặn `HTTP 429` từ #21), miễn trừ `/api/health` | `.\docs\security-demo\04-rate-limiting.ps1` |
| [05-hardcore-sqli-blind-and-encoding.ps1](./05-hardcore-sqli-blind-and-encoding.ps1) | `TC-SEC-03`, `TC-SEC-04`, `TC-SEC-05` | Time-Based Blind `pg_sleep(5)`, Boolean Oracle, Double-URL encoding / `$$`, kẹp `size <= 100`, tràn Int64 (`HTTP 400`) | `.\docs\security-demo\05-hardcore-sqli-blind-and-encoding.ps1` |
| [06-hardcore-auth-jwt-and-rbac.ps1](./06-hardcore-auth-jwt-and-rbac.ps1) | `TC-SEC-09` | Giả mạo JWT `alg:none`, chữ ký HS256 giả, token rác 4 KB (`HTTP 401`), leo thang đặc quyền 6 tuyến quản trị (`HTTP 403`) | `.\docs\security-demo\06-hardcore-auth-jwt-and-rbac.ps1 -CandidateToken $TOKEN` |
| [07-hardcore-payment-fraud-and-webhook.ps1](./07-hardcore-payment-fraud-and-webhook.ps1) | `TC-PAY-08`, `TC-PAY-10`, `TC-SEC-07` | 3 kiểu giả mạo Webhook Stripe (không chữ ký / sai HMAC / Replay năm 2020), khóa `simulate-payment`, 5 URL Open Redirect & `javascript:` | `.\docs\security-demo\07-hardcore-payment-fraud-and-webhook.ps1 -CandidateToken $TOKEN` |
| [08-hardcore-concurrency-and-ratelimit.ps1](./08-hardcore-concurrency-and-ratelimit.ps1) | `TC-SEC-11`, `TC-SEC-12` | Bắn đồng thời 30 luồng song song (đúng 20 qua / 10 chặn `HTTP 429`), cô lập tầng + `/api/health`, dò Path Traversal (`/.env`, `/actuator/env`, `/etc/passwd`) | `.\docs\security-demo\08-hardcore-concurrency-and-ratelimit.ps1` |
| [09-prod-security-posture.ps1](./09-prod-security-posture.ps1) | **Mục 5.1.1 – 5.1.3 (Production)** | Kiểm chứng an toàn (chỉ đọc) trên domain thật: ép chuyển hướng `HTTP -> HTTPS`, bắt tay `TLS 1.3`, 6 Security Headers trên Vercel & Render, CORS Whitelist, `/api/health`, khóa `simulate-payment` và RBAC thật | `.\docs\security-demo\09-prod-security-posture.ps1 -FrontendUrl $FE -BackendUrl $BE -CandidateToken $TOKEN` |

---

## 6. Phần demo trực quan bổ sung trên Trình duyệt

1. **Reflected XSS trên Frontend (`TC-SEC-06`):**
   Mở URL:
   ```text
   http://localhost:5173/jobs?keyword=%3Cscript%3Ealert(%27XSS%27)%3C/script%3E
   ```
   -> Không bật hộp thoại `alert`; chuỗi `<script>...` bị React mã hóa hiển thị dạng văn bản thuần.
2. **Trang web giả mạo CSRF khác nguồn (`TC-SEC-08`):**
   Chạy máy chủ tĩnh giả lập kẻ tấn công ở cổng khác (`9999`):
   ```powershell
   python -m http.server 9999 --directory docs/security-demo
   ```
   Mở `http://127.0.0.1:9999/03-csrf-demo.html` và bấm lần lượt 2 nút tấn công (Form POST và Fetch Cross-Origin) -> quan sát cả hai đều bị chặn (`HTTP 403` và `TypeError: Failed to fetch`).

---

## 7. Kiểm chứng trên môi trường Production & Công cụ đánh giá độc lập

### a. Kịch bản tự động trên Production (`09-prod-security-posture.ps1`)
Gán địa chỉ Production thực tế của InternHiring:
```powershell
$FE = "https://intern-hiring-prod.vercel.app"
$BE = "https://intern-hiring-backend-1.onrender.com"

# Kiểm chứng toàn diện cả Frontend Vercel + Backend Render (23/23 hạng mục an toàn, chỉ đọc)
.\docs\security-demo\09-prod-security-posture.ps1 -FrontendUrl $FE -BackendUrl $BE -CandidateToken $TOKEN
```

Các bộ kịch bản sẵn có (`01`–`08`) đều hỗ trợ trỏ sang domain thật:
```powershell
.\docs\security-demo\run-all-demos.ps1 -BaseUrl $BE -FrontendUrl $FE -Token $TOKEN
.\docs\security-demo\run-hardcore-demos.ps1 -BaseUrl $BE -FrontendUrl $FE -CandidateToken $TOKEN
```

> **Lưu ý vận hành trên Cloud (Vercel/Render):** Khi chạy qua reverse proxy trên môi trường thật, header `X-Forwarded-For` có thể bị proxy ghi đè bằng IP thật của máy trình chiếu; do đó nếu cần chạy lặp lại nhiều lần bài dồn tải (`04` hoặc `08`), nên chờ 60 giây giữa các lượt hoặc chạy trên `localhost`.

### b. Kiểm chứng độc lập từ bên thứ ba & Trình duyệt trên domain thật
1. **3 công cụ chấm điểm bảo mật độc lập** (nhập `https://intern-hiring-prod.vercel.app`):
   - [securityheaders.com](https://securityheaders.com) (Snyk) → **Hạng A** (đủ 6/6 Security Headers).
   - [ssllabs.com/ssltest](https://www.ssllabs.com/ssltest/) (Qualys) → **Hạng A+** (TLS 1.3 & HSTS Preload).
   - [developer.mozilla.org/en-US/observatory](https://developer.mozilla.org/en-US/observatory) (Mozilla) → **Hạng B+ (80/100 — 11/12 tiêu chí)**.
2. **XSS & SQL Injection trực tiếp trên giao diện Production:**
   - XSS: `https://intern-hiring-prod.vercel.app/jobs?keyword=%3Cscript%3Ealert(%27XSS%27)%3C/script%3E` → hiển thị văn bản thuần, không chạy script.
   - SQLi: `https://intern-hiring-prod.vercel.app/jobs?keyword=%27%20OR%20%271%27%3D%271` → trả về `0` việc làm, không lộ dữ liệu.
3. **Chặn CORS khác nguồn thật từ `https://example.com`:**
   - Mở **`https://example.com`** *(không dùng `github.com` vì bị CSP `connect-src` của GitHub chặn trước khi gửi)* → F12 → Console:
     ```javascript
     fetch("https://intern-hiring-backend-1.onrender.com/api/purchases/checkout", { method: "POST" })
     ```
   - Kết quả: trình duyệt báo `blocked by CORS policy` kèm mã `403 (Forbidden)` từ Backend Render.
4. **Chặn leo thang quyền RBAC từ tài khoản Ứng viên thật:**
   - Đang đăng nhập `CANDIDATE` trên `https://intern-hiring-prod.vercel.app` → F12 → Console:
     ```javascript
     fetch("https://intern-hiring-backend-1.onrender.com/api/admin/users", {
       headers: { Authorization: "Bearer " + JSON.parse(localStorage.getItem(Object.keys(localStorage).find(k => k.includes("auth-token")))).access_token }
     }).then(r => console.log("RBAC Status:", r.status))
     ```
   - Kết quả: `RBAC Status: 403`.
5. **Kịch bản thanh toán Stripe Sandbox & đối soát Webhook Dashboard (Mục 5.3.2):**
   - Thẻ thành công: `4242 4242 4242 4242` → hoàn tất tích xanh, kích hoạt Member, Webhook `checkout.session.completed` trả `200 OK {"received": true}`.
   - Thẻ từ chối chung: `4000 0000 0000 0002` (`generic_decline`) → báo từ chối thẻ, Webhook `payment_intent.payment_failed` trả `200 OK`, không cấp gói.
   - Thẻ không đủ tiền: `4000 0000 0000 9995` (`insufficient_funds`) → báo không đủ tiền, Webhook `payment_intent.payment_failed` trả `200 OK`, không cấp gói.

---

## 8. Kiểm thử tự động JUnit 5 đối chứng

Chạy trọn bộ kiểm thử bảo mật và thanh toán (bao gồm các kịch bản giả lập nội bộ như đối soát 3 chiều tráo đổi gói `TC-PAY-09`, Webhook thất bại `TC-PAY-03..05`, chống phát lại `TC-PAY-07`):
```powershell
.\gradlew.bat test --tests "com.internhiring.backend.security.RateLimitingFilterTests" --tests "com.internhiring.backend.controller.SecurityHeadersAndOwaspTests" --tests "com.internhiring.backend.service.StripeServiceTests" --tests "com.internhiring.backend.service.EmailServiceTests" --tests "com.internhiring.backend.service.PurchaseServiceTests"
```
