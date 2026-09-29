# 📋 KẾ HOẠCH TRIỂN KHAI HỆ THỐNG MUA GÓI & THÀNH VIÊN (PURCHASE & MEMBERSHIP SYSTEM)

> **Dự án:** Intern Hiring (Fullstack: Spring Boot Backend + React Frontend)  
> **Trạng thái:** Plan Draft (Sẵn sàng triển khai)  
> **Mục tiêu chính:** Cung cấp hệ thống đăng ký gói thành viên (Member Subscription) với chu kỳ tháng/năm, cổng thanh toán giả lập (Demo Sandbox), cấp huy hiệu **Member** trên trang cá nhân của người dùng, sẵn sàng mở rộng tính năng trong tương lai.

---

## 🎯 1. Phân tích yêu cầu & Mục tiêu (Analysis & Scope)

1. **Gói thành viên (Member State):**
   - Hiện tại là trạng thái "Member" đơn giản: người dùng sau khi mua gói sẽ kích hoạt trạng thái `isMember = true` và có hạn sử dụng (`memberExpireAt`).
   - Tương lai sẽ gắn thêm các quyền lợi tuyển dụng/ứng tuyển đặc quyền.
2. **Huy hiệu giao diện (Member Badge):**
   - Hiển thị badge **Member** (biểu tượng vương miện hoặc ngôi sao với phong cách gradient nổi bật) kế bên tên người dùng tại trang Profile và các vị trí hiển thị user.
3. **Cơ chế thanh toán Demo / Sandbox:**
   - Xây dựng luồng giả lập thanh toán (Simulated Checkout / Mock Payment Callback) để kiểm thử và demo hoàn chỉnh ngay trên máy local mà không phụ thuộc vào cổng thanh toán thật.
   - Thiết kế kiến trúc dạng Adapter/Strategy để dễ dàng cắm các cổng thanh toán thực tế (VNPay, VietQR/PayOS, Stripe) sau này.
4. **Mô hình Subscription:**
   - Hỗ trợ gói Tháng (`MONTHLY`) và gói Năm (`YEARLY`).
   - Có cơ chế ghi nhận lịch sử đơn hàng (`Order`) và chu kỳ đăng ký (`UserSubscription`).
   - Tự động quét và hạ cấp trạng thái Member khi hết hạn (Background Scheduler).

---

## 🏗 2. Kiến trúc Cơ sở Dữ liệu (Database Schema)

### 2.1 Cập nhật bảng `users`
Bổ sung các trường quản lý trạng thái thành viên:
```sql
ALTER TABLE users 
ADD COLUMN is_member BOOLEAN NOT NULL DEFAULT FALSE,
ADD COLUMN member_expire_at TIMESTAMP;
```

### 2.2 Bảng Gói dịch vụ: `subscription_plans`
Lưu trữ thông tin các gói thành viên có thể mua:
```sql
CREATE TABLE subscription_plans (
    id BIGSERIAL PRIMARY KEY,
    code VARCHAR(50) NOT NULL UNIQUE,       -- Ví dụ: 'MEMBER_MONTHLY', 'MEMBER_YEARLY'
    name VARCHAR(100) NOT NULL,             -- Ví dụ: 'Gói Thành Viên Tháng', 'Gói Thành Viên Năm'
    description TEXT,
    price BIGINT NOT NULL,                  -- Đơn vị: VNĐ (ví dụ: 99000, 990000)
    billing_cycle VARCHAR(20) NOT NULL,     -- 'MONTHLY', 'YEARLY'
    duration_days INT NOT NULL,             -- 30, 365
    is_active BOOLEAN NOT NULL DEFAULT TRUE,
    created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP
);
```

### 2.3 Bảng Đơn hàng: `orders`
Ghi nhận từng giao dịch thanh toán của người dùng:
```sql
CREATE TABLE orders (
    id BIGSERIAL PRIMARY KEY,
    order_code VARCHAR(64) NOT NULL UNIQUE, -- Mã đơn hàng duy nhất (VD: ORD-20260929-XXXX)
    user_id BIGINT NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    plan_id BIGINT NOT NULL REFERENCES subscription_plans(id),
    amount BIGINT NOT NULL,
    currency VARCHAR(10) NOT NULL DEFAULT 'VND',
    status VARCHAR(30) NOT NULL,            -- 'PENDING', 'COMPLETED', 'FAILED', 'CANCELLED'
    payment_method VARCHAR(50) NOT NULL,    -- 'MOCK_SANDBOX', 'VNPAY', 'PAYOS'
    transaction_id VARCHAR(100),            -- Mã giao dịch từ cổng thanh toán (hoặc mock ID)
    note TEXT,
    created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
    completed_at TIMESTAMP
);
CREATE INDEX idx_orders_user_id ON orders(user_id);
CREATE INDEX idx_orders_status ON orders(status);
```

### 2.4 Bảng Đăng ký người dùng: `user_subscriptions`
Theo dõi chu kỳ hiệu lực của từng lượt mua gói:
```sql
CREATE TABLE user_subscriptions (
    id BIGSERIAL PRIMARY KEY,
    user_id BIGINT NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    plan_id BIGINT NOT NULL REFERENCES subscription_plans(id),
    order_id BIGINT NOT NULL REFERENCES orders(id),
    start_date TIMESTAMP NOT NULL,
    end_date TIMESTAMP NOT NULL,
    status VARCHAR(30) NOT NULL,            -- 'ACTIVE', 'EXPIRED', 'CANCELLED'
    auto_renew BOOLEAN NOT NULL DEFAULT FALSE,
    created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP
);
CREATE INDEX idx_user_sub_user_id ON user_subscriptions(user_id);
CREATE INDEX idx_user_sub_status ON user_subscriptions(status);
```

---

## ⚙️ 3. Thiết kế Backend (Spring Boot 4.0.6, Java 25)

### 3.1 Entities & Enums
- **`com.internhiring.backend.entity.BillingCycle`**: Enum `MONTHLY`, `YEARLY`
- **`com.internhiring.backend.entity.OrderStatus`**: Enum `PENDING`, `COMPLETED`, `FAILED`, `CANCELLED`
- **`com.internhiring.backend.entity.SubscriptionStatus`**: Enum `ACTIVE`, `EXPIRED`, `CANCELLED`
- **`com.internhiring.backend.entity.SubscriptionPlan`**: Entity bảng `subscription_plans`
- **`com.internhiring.backend.entity.Order`**: Entity bảng `orders`
- **`com.internhiring.backend.entity.UserSubscription`**: Entity bảng `user_subscriptions`
- **Cập nhật `User.java`**: Thêm `@Column(name = "is_member") private boolean isMember = false;` và `@Column(name = "member_expire_at") private LocalDateTime memberExpireAt;`

### 3.2 DTOs (`dto/`)
- `SubscriptionPlanResponse.java`: Trả về danh sách gói cho FE hiển thị bảng giá.
- `CreateOrderRequest.java`: Chứa `planId`, `paymentMethod` (mặc định `"MOCK_SANDBOX"`).
- `OrderResponse.java`: Thông tin đơn hàng sau khi tạo (orderCode, amount, status, checkoutUrl nếu có).
- `SimulatePaymentRequest.java`: Dành cho trang demo/kiểm thử (`orderCode`, `success: boolean`).
- `UserSubscriptionResponse.java`: Trả về thông tin gói thành viên hiện tại của user.
- **Cập nhật `UserResponse.java`**: Bổ sung `isMember`, `memberExpireAt` để frontend lập tức nhận diện huy hiệu.

### 3.3 Repositories (`repository/`)
- `SubscriptionPlanRepository`: `findByIsActiveTrue()`, `findByCode(String code)`
- `OrderRepository`: `findByOrderCode(String code)`, `findByUserIdOrderByCreatedAtDesc(Long userId)`
- `UserSubscriptionRepository`: `findTopByUserIdAndStatusOrderByEndDateDesc(...)`, `findAllByStatusAndEndDateBefore(...)`

### 3.4 Services (`service/`)
1. **`SubscriptionPlanService`**:
   - Quản lý gói, tự động khởi tạo dữ liệu mẫu (Data Seeding) nếu bảng trống (Gói Tháng: 99.000đ, Gói Năm: 990.000đ).
2. **`PurchaseService`**:
   - `createOrder(User user, CreateOrderRequest request)`: Tạo bản ghi đơn hàng ở trạng thái `PENDING`.
   - `simulatePaymentCallback(String orderCode, boolean isSuccess)`:
     - Nếu `isSuccess = true`: Chuyển đơn hàng sang `COMPLETED`. Tạo/Gia hạn `UserSubscription`. Cập nhật `User.isMember = true`, tính toán lại `User.memberExpireAt` (nếu user đang còn hạn thì cộng dồn thêm số ngày của gói).
     - Nếu `isSuccess = false`: Chuyển đơn hàng sang `FAILED`.
   - `getUserOrders(User user)`: Lịch sử đơn hàng của user.
   - `getCurrentSubscription(User user)`: Gói active hiện tại.
3. **`SubscriptionSchedulerService`**:
   - Sử dụng `@Scheduled(cron = "0 0 * * * *")` (mỗi giờ) quét các `UserSubscription` đã quá hạn `end_date` -> chuyển status thành `EXPIRED`. Đồng thời cập nhật `User.isMember = false` nếu không còn gói nào active.

### 3.5 Controllers (`controller/`)
- **`SubscriptionPlanController`** (`/api/subscription-plans`):
  - `GET /`: Lấy danh sách gói đang hoạt động (Public endpoint).
- **`PurchaseController`** (`/api/purchases` - Authenticated):
  - `POST /checkout`: Tạo đơn hàng mua gói.
  - `POST /simulate-payment`: Giả lập thanh toán (thành công/thất bại) phục vụ Demo & Test.
  - `GET /my-orders`: Lịch sử đơn hàng cá nhân.
  - `GET /my-subscription`: Chi tiết gói thành viên cá nhân.
- **`AdminPurchaseController`** (`/api/admin/purchases` - Role ADMIN):
  - `GET /orders`: Quản lý danh sách tất cả đơn hàng trên hệ thống.

### 3.6 Cấu hình Security (`config/SecurityConfig.java`)
- Cho phép `GET /api/subscription-plans` không cần token.
- Yêu cầu xác thực với `/api/purchases/**`.
- Phân quyền `ADMIN` cho `/api/admin/purchases/**`.

---

## 💻 4. Thiết kế Frontend (React / Vite)

### 4.1 Bổ sung màn hình & Component
1. **Trang Bảng giá & Đăng ký gói (`/membership` hoặc `/pricing`)**:
   - Giao diện so sánh gói: Thẻ Tháng (Monthly) và Thẻ Năm (Yearly - gắn tag "Tiết kiệm 20%").
   - Danh sách quyền lợi:
     - ✅ **Huy hiệu Member độc quyền** kế bên tên tài khoản.
     - ✅ Trở thành thành viên VIP của nền tảng Intern Hiring.
     - 🚀 Các tính năng đặc quyền tiếp theo (sắp ra mắt).
   - Nút hành động: "Đăng ký ngay / Nâng cấp Member".
2. **Modal / Màn hình Thanh toán Demo (`/checkout/:planId` hoặc Checkout Modal)**:
   - Tóm tắt đơn hàng (Tên gói, thời hạn, tổng tiền).
   - Phương thức thanh toán: Chọn "Thanh toán giả lập (Demo Sandbox)".
   - 2 nút hành động kiểm thử trực quan:
     - 🟢 **[Giả lập thanh toán thành công]**: Gọi API `/simulate-payment` với `success: true`.
     - 🔴 **[Giả lập thanh toán thất bại]**: Gọi API `/simulate-payment` với `success: false`.
3. **Huy hiệu Member trên Profile (`/profile`)**:
   - Cạnh Họ & Tên của người dùng, render Component `<MemberBadge />`:
     - Thiết kế: Chip bo góc gradient vàng kim hoàng gia hoặc xanh kim cương tím, icon Crown 👑/Star ⭐, hiệu ứng hover tooltip "Thành viên chính thức".
   - Khu vực thông tin Subscription trong trang Profile:
     - Hiển thị: Trạng thái gói, ngày kích hoạt, ngày hết hạn.
4. **Lịch sử giao dịch (`/profile/orders` hoặc Tab Lịch sử đơn hàng)**:
   - Danh sách đơn hàng với trạng thái Badge: `Hoàn tất` (xanh), `Đang chờ` (vàng), `Thất bại` (đỏ).

### 4.2 Quản lý State & API Call
- Tích hợp hàm cập nhật User State trong Auth Context / Redux / Zustand: Khi thanh toán thành công, reload hoặc cập nhật `user.isMember = true`, `user.memberExpireAt` để badge hiển thị ngay lập tức không cần đăng nhập lại.

---

## 📅 5. Lộ trình triển khai chi tiết (Action Steps)

| Giai đoạn | Nội dung công việc | File dự kiến |
|---|---|---|
| **Phase 1: DB & Entities** | Thêm trường cho `User`, tạo các Entity `SubscriptionPlan`, `Order`, `UserSubscription` và Enums | `entity/*`, DB migration / auto-ddl |
| **Phase 2: Repositories & Data Seeder** | Viết Repository interfaces, seed 2 gói mặc định (Tháng, Năm) | `repository/*`, `config/DataInitializer.java` |
| **Phase 3: DTOs & Services** | Viết các DTOs, logic tạo đơn hàng, callback mock payment, scheduler hết hạn | `dto/*`, `service/*` |
| **Phase 4: Controllers & Security** | Endpoint REST API, cập nhật Spring Security permit rules | `controller/*`, `SecurityConfig.java` |
| **Phase 5: Frontend Integration** | Màn hình `/membership`, component `<MemberBadge />`, Modal thanh toán sandbox, cập nhật Profile | Frontend repo `Intern_Hiring` |
| **Phase 6: Verification & Test** | Chạy thử end-to-end: Đăng ký gói -> Giả lập thanh toán -> Kiểm tra DB -> Xem badge trên Profile | Test flows & verify |
