# Review logic Intern_Hiring_Backend

Gốc đường dẫn: `src/main/java/com/internhiring/backend`. Các mục đánh dấu ✅ đã được kiểm tra lại trực tiếp trong code.

## Critical

| # | Vấn đề | Vị trí | Sửa |
|---|---|---|---|
| C1 ✅ | `POST /api/purchases/simulate-payment`: mọi user đã đăng nhập tự kích hoạt được membership mà không trả tiền | `controller/PurchaseController.java:47-53`, `service/PurchaseService.java:91-115` | Xoá endpoint, hoặc `@Profile("dev")` / chỉ ADMIN |
| C2 ✅ | Webhook không xác minh chữ ký khi `STRIPE_WEBHOOK_SECRET` rỗng (mặc định `""`), nên event "paid" giả mạo được chấp nhận | `service/StripeService.java:158-163` | Thiếu secret thì fail-fast, không fallback |
| C3 | Tráo plan: order PENDING được tái sử dụng và bị ghi đè plan/amount sau khi đã tạo session. Trả tiền gói tháng nhưng nhận gói năm | `StripeService.java:48-55`, `PurchaseService.java:51-69,137` | Khi fulfill phải so `amountTotal`, currency, `metadata.planId`, `session.id`. Order đã có transactionId thì không được sửa |
| C4 ✅ | IDOR: recruiter bất kỳ xem được đơn ứng tuyển (email, CV) của job người khác. `recruiterId` được truyền vào nhưng không dùng | `service/RecruiterApplicationService.java:381-390` | Kiểm tra `job.recruiter.id == recruiterId` |
| C5 | IDOR: recruiter bất kỳ cập nhật được trạng thái đơn của job người khác, kèm gửi email thật cho ứng viên | `RecruiterApplicationService.java:419-435` | Thêm kiểm tra sở hữu job |

## High

- **H1 ✅** Admin bị restrict vẫn dùng được đầy đủ quyền vì có ngoại lệ `!authUser.isAdmin()` — `security/JwtAuthFilter.java:67`.
- **H2** Fallback theo email cho phép chiếm tài khoản: thiếu supabase_id thì load hoặc liên kết user theo email — `JwtAuthFilter.java:49-54`, `service/SupabaseUserSyncService.java:58-64`. Chỉ nên liên kết khi `supabaseId == null` và email đã xác nhận.
- **H3** Race condition giữa webhook và verify-session gây kích hoạt kép (gấp đôi số ngày). Không có lock, `@Version` hay `UNIQUE(order_id)` — `PurchaseService.java:117-157`, V22.
- **H4** verify-session không kiểm tra chủ order — `StripeService.java:132-152`.
- **H5** Order CANCELLED/EXPIRED vẫn được fulfill. Order hết hạn sau 15 phút nhưng Stripe session sống 24h — `PurchaseService.java:119`, `SubscriptionSchedulerService.java:26-43`.
- **H6** Recruiter sửa job APPROVED mà không phải duyệt lại và không kiểm tra blacklist lại, nên bỏ qua được kiểm duyệt — `service/RecruiterJobService.java:134-148`.
- **H7** Recruiter bỏ ẩn được job do moderator ẩn, vì cả hai dùng chung cờ `hidden` — `RecruiterJobService.java:127-131`.
- **H8** Không kiểm tra quota hoặc gói khi đăng job, nên membership không có tác dụng giới hạn — `RecruiterJobService.java:62-83`.
- **H9** Chuyển trạng thái đơn tuỳ ý (kể cả về PENDING) và gửi thông báo lặp. Status PENDING rơi vào nhánh gửi email "rejected". `valueOf` phân biệt hoa thường, status null gây NPE — `RecruiterApplicationService.java:427-442`.
- **H10** Ứng tuyển trùng do race condition, thiếu `UNIQUE(job_id, applicant_id)` — `service/JobApplicationService.java:36`.

## Medium

- Không chặn admin tự hạ quyền hoặc xoá admin cuối cùng — `service/UserService.java:66-88`.
- Endpoint trùng `PUT /api/users/{id}/role`, `DELETE /api/users/{id}` không ghi audit log — `controller/UserController.java:67-80`.
- Mật khẩu admin mặc định `123456789`. Email mặc định trong yml và Java không khớp — `application.yml`, `config/DataInitializer.java:28`.
- `hideExpiredJobs()` quét và ghi toàn bảng trên mỗi GET công khai. Job gia hạn deadline vẫn bị ẩn — `service/JobService.java:84-121`.
- Auto-hide job hết hạn bị rollback do ném exception trong cùng transaction — `JobApplicationService.java:54-57`.
- Email gửi trùng (NotificationService và caller cùng gửi). Không tôn trọng cờ tắt email. Email gửi trước khi commit.
- Form field động do admin cấu hình không được áp dụng khi validate (danh sách hardcode) — `RecruiterApplicationService.java:167-196`.
- Trusted recruiter không bao giờ bị thu hồi. NPE nếu job không có recruiter — `service/ModerationService.java:72-82`.
- Webhook không dedupe theo event.id, thiếu `async_payment_succeeded`/`expired`. Gọi Stripe bên trong DB transaction.
- Thiếu phân trang ở các danh sách job. Deadline ở quá khứ vẫn được chấp nhận.
- Cờ `member` chỉ được cập nhật mỗi giờ, nên dựa vào `memberExpireAt` để kiểm tra quyền.

## Low

- `successUrl`/`cancelUrl` lấy từ client (open redirect).
- Token cache 45s dùng raw token làm key.
- Trả `e.getMessage()` ra client — `controller/AdminController.java:199-200`.
- `ddl-auto: update` chạy cùng Flyway. `show-sql: true`.
- Danh sách job của recruiter lẫn job trong trash nhưng không có endpoint restore. Favorite có race condition. Admin gán `recruiterId` cho user không có role RECRUITER.

## Đã kiểm tra, ổn

Public chỉ trả job APPROVED, không ẩn, chưa xoá. View count tăng atomic. `findOwnJob` chặn sửa job của người khác. Notification lọc theo user. `/api/admin/**` và `/api/moderator/**` được bảo vệ. Role được load từ DB mỗi request. Cascade ở V21 đúng.

## Chưa kiểm tra

Webhook có được `permitAll` trong `SecurityConfig` không. `@EnableAsync`. `CategoryOptionService`. Migrations V3–V5, V9, V15–V20.
