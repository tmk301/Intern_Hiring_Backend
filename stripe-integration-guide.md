# 💳 HƯỚNG DẪN TÍCH HỢP CỔNG THANH TOÁN STRIPE VÀO HỆ THỐNG BẤT KỲ (STEP-BY-STEP)

> Tài liệu chuẩn kiến trúc (Production-Ready) hướng dẫn tích hợp Stripe vào mọi hệ thống phần mềm (Web, Mobile, SaaS, E-commerce) độc lập với ngôn ngữ hay framework (Node.js, Spring Boot, Python FastAPI, Go, PHP, v.v.).

---

## 📑 MỤC LỤC

1. [Tổng quan Kiến trúc & Nguyên tắc cốt lõi](#1-tổng-quan-kiến-trúc--nguyên-tắc-cốt-lõi)
2. [Chuẩn bị & Cấu hình tài khoản Stripe](#2-chuẩn-bị--cấu-hình-tài-khoản-stripe)
3. [Thiết kế Cơ sở Dữ liệu & Quản lý trạng thái](#3-thiết-kế-cơ-sở-dữ-liệu--quản-lý-trạng-thái)
4. [Triển khai Backend (Phía Máy Chủ)](#4-triển-khai-backend-phía-máy-chủ)
5. [Triển khai Frontend (Phía Giao Diện)](#5-triển-khai-frontend-phía-giao-diện)
6. [Kiểm thử cục bộ với Stripe CLI & Test Cards](#6-kiểm-thử-cục-bộ-với-stripe-cli--test-cards)
7. [Mở rộng: Thanh toán định kỳ (Subscriptions)](#7-mở-rộng-thanh-toán-định-kỳ-subscriptions)
8. [Checklist An toàn & Đưa vào Vận hành (Go-Live)](#8-checklist-an-toàn--đưa-vào-vận-hành-go-live)

---

## 1. TỔNG QUAN KIẾN TRÚC & NGUYÊN TẮC CỐT LÕI

### 1.1 Ba Nguyên Tắc Vàng (Gold Rules)

1. **Backend là nơi quyết định giá trị thanh toán:** Tuyệt đối KHÔNG nhận số tiền (`amount`) từ Client gửi lên. Frontend chỉ gửi `productId`, `packageId` hoặc danh sách giỏ hàng. Backend tra cứu Database để lấy giá niêm yết chính xác.
2. **Không bao giờ chạm vào thông tin thẻ nhạy cảm (Zero Card Exposure):** Số thẻ tín dụng, ngày hết hạn và mã CVV/CVC không bao giờ được gửi qua hay lưu trữ trên máy chủ của bạn. Toàn bộ thông tin này đi trực tiếp từ trình duyệt/app của user đến máy chủ Stripe (đạt chuẩn bảo mật **PCI-DSS SAQ A**).
3. **Webhook là chân lý duy nhất (Single Source of Truth):** Không bao giờ mở khóa sản phẩm/gói dịch vụ chỉ dựa vào việc Client redirect về trang `success_url`. Khách hàng có thể đóng tab, mất mạng hoặc gian lận request. Chỉ kích hoạt dịch vụ khi Backend nhận được sự kiện thành công từ **Stripe Webhook** có chữ ký hợp lệ.

---

### 1.2 Hai Phương Án Tích Hợp Chính

| Đặc điểm | Stripe Checkout (Khuyến nghị) | Stripe Elements (Tùy biến cao) |
| :--- | :--- | :--- |
| **Bản chất** | Chuyển hướng người dùng sang trang thanh toán do Stripe host (`checkout.stripe.com`) | Nhúng form nhập thẻ / Apple Pay / Google Pay trực tiếp vào website/app |
| **Độ phức tạp** | ⭐ (Rất đơn giản, tích hợp trong vài giờ) | ⭐⭐⭐ (Cần xử lý form state, error handling, layout) |
| **PCI-DSS Compliance** | Đạt cấp độ đơn giản nhất (SAQ A) | Cần chứng nhận SAQ A hoặc SAQ A-EP |
| **Tính năng tự động** | Tự động thích ứng ngôn ngữ, tiền tệ, Apple Pay, Google Pay, 3D Secure | Cần config và mount các components của Stripe Elements |
| **Phù hợp cho** | E-commerce, MVP, B2B SaaS, nạp tiền, mua gói hội viên | Sản phẩm yêu cầu đồng bộ 100% UI/UX thương hiệu tại chỗ |

---

### 1.3 Sơ Đồ Luồng Hoạt Động Chuẩn (Sequence Flow)

```mermaid
sequenceDiagram
    autonumber
    actor User as Khách Hàng (User)
    participant Client as Frontend (Web/App)
    participant Server as Backend Server
    participant DB as Database
    participant Stripe as Stripe Gateway

    User->>Client: Chọn gói / Mua hàng -> Bấm "Thanh toán"
    Client->>Server: POST /api/checkout/create-session (kèm item_id)
    Server->>DB: Kiểm tra giá niêm yết, tạo đơn hàng trạng thái PENDING
    Server->>Stripe: Tạo Checkout Session / PaymentIntent (kèm order_id trong metadata)
    Stripe-->>Server: Trả về Session URL hoặc client_secret
    Server-->>Client: Trả về URL thanh toán (hoặc client_secret)
    
    Client->>User: Điều hướng sang Stripe Checkout hoặc hiển thị Form thẻ
    User->>Stripe: Nhập thông tin thẻ và xác thực 3D Secure
    
    alt Thanh toán thành công
        Stripe->>Server: Gửi Webhook: checkout.session.completed (kèm signature)
        Server->>Server: Xác thực chữ ký Stripe-Signature
        Server->>DB: Kiểm tra idempotency -> Cập nhật trạng thái COMPLETED -> Cấp quyền/hàng
        Server-->>Stripe: Trả về HTTP 200 OK
        Stripe->>Client: Điều hướng user về return_url (Success Page)
        Client->>User: Thông báo "Giao dịch thành công!"
    else Người dùng hủy hoặc lỗi
        Stripe->>Client: Điều hướng user về cancel_url (Cancel Page)
        Stripe->>Server: Gửi Webhook: payment_intent.payment_failed (nếu có lỗi)
        Server->>DB: Đánh dấu đơn hàng FAILED
    end
```

---

## 2. CHUẨN BỊ & CẤU HÌNH TÀI KHOẢN STRIPE

### 2.1 Tạo Tài Khoản & Bật Test Mode

1. Đăng ký tài khoản tại: [https://dashboard.stripe.com/register](https://dashboard.stripe.com/register).
2. Khi vào Dashboard, kiểm tra góc phải trên cùng: đảm bảo công tắc **Test mode** đang bật (màu cam).

### 2.2 Lấy API Keys

Vào mục **Developers -> API Keys**, bạn cần lưu ý 3 chìa khóa sau:

| Tên Khóa | Tiền Tố (Prefix) | Phạm vi sử dụng | Lưu ý bảo mật |
| :--- | :--- | :--- | :--- |
| **Publishable Key** | `pk_test_...` / `pk_live_...` | Frontend (Client) | Công khai, an toàn khi nhúng vào code frontend. |
| **Secret Key** | `sk_test_...` / `sk_live_...` | Backend (Server) | **TUYỆT ĐỐI BÍ MẬT**. Không commit lên Git. |
| **Webhook Secret** | `whsec_...` | Backend (Webhook Handler) | Dùng để verify chữ ký các sự kiện Stripe gửi về server. |

### 2.3 Cấu Hình Biến Môi Trường (`.env`)

```env
# Client-side (Next.js/React/Vite)
NEXT_PUBLIC_STRIPE_PUBLISHABLE_KEY=pk_test_51...
# hoặc VITE_STRIPE_PUBLISHABLE_KEY=pk_test_51...

# Server-side (Node.js/Spring Boot/Python)
STRIPE_SECRET_KEY=sk_test_51...
STRIPE_WEBHOOK_SECRET=whsec_...
APP_BASE_URL=http://localhost:3000
```

---

## 3. THIẾT KẾ CƠ SỞ DỮ LIỆU & QUẢN LÝ TRẠNG THÁI

Hệ thống cần quản lý tối thiểu 3 bảng: Khách hàng, Đơn hàng/Giao dịch, và Nhật ký sự kiện Webhook (để bảo đảm **Idempotency**).

### 3.1 DDL Schema (PostgreSQL / MySQL)

```sql
-- 1. Bổ sung liên kết Stripe Customer ID vào bảng User
ALTER TABLE users ADD COLUMN stripe_customer_id VARCHAR(100) UNIQUE;

-- 2. Bảng quản lý đơn hàng / giao dịch thanh toán
CREATE TABLE orders (
    id VARCHAR(36) PRIMARY KEY,                  -- UUID của hệ thống bạn
    user_id VARCHAR(36) NOT NULL,
    amount BIGINT NOT NULL,                      -- Lưu số nguyên (Ví dụ: cents: $10.00 -> 1000, VND: 50000)
    currency VARCHAR(10) NOT NULL DEFAULT 'usd', -- usd, eur, vnd, ...
    status VARCHAR(30) NOT NULL DEFAULT 'PENDING',-- PENDING, SUCCEEDED, FAILED, CANCELED
    stripe_session_id VARCHAR(100),
    stripe_payment_intent_id VARCHAR(100),
    created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP
);

-- 3. Bảng Idempotency chống xử lý lặp lại Webhook (RẤT QUAN TRỌNG)
CREATE TABLE processed_webhook_events (
    event_id VARCHAR(100) PRIMARY KEY,           -- Stripe event ID (vd: evt_1O...)
    event_type VARCHAR(100) NOT NULL,
    processed_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP
);
```

### 3.2 Vòng Đời Trạng Thái (Payment State Machine)

```
[Khởi tạo đơn hàng]
       │
       ▼
   (PENDING) ──[Hủy trên Stripe / Timeout]──► (CANCELED)
       │
       ├──[Thẻ bị từ chối / Lỗi xác thực]──► (FAILED)
       │
       └──[Webhook: checkout.session.completed]──► (SUCCEEDED) ──[Hoàn tiền]──► (REFUNDED)
```

---

## 4. TRIỂN KHAI BACKEND (PHÍA MÁY CHỦ)

### 4.1 Triển Khai Bằng Node.js / TypeScript (Express)

#### Cài đặt thư viện:
```bash
npm install stripe express dotenv
npm install --save-dev @types/express
```

#### Bước 1: Endpoint Tạo Checkout Session
```typescript
// server.ts
import express, { Request, Response } from 'express';
import Stripe from 'stripe';

const stripe = new Stripe(process.env.STRIPE_SECRET_KEY!, {
  apiVersion: '2024-06-20',
});

const app = express();

// Chú ý: Route checkout bình thường sử dụng JSON parser
app.post('/api/checkout/create-session', express.json(), async (req: Request, res: Response) => {
  try {
    const { orderId } = req.body;

    // 1. Lấy thông tin đơn hàng từ Database của bạn
    // const order = await db.orders.findById(orderId);
    const order = {
      id: orderId || 'ORD-9999',
      title: 'Gói Hội Viên Premium (1 Tháng)',
      amountCents: 2000, // $20.00
      currency: 'usd',
    };

    // 2. Tạo Stripe Checkout Session
    const session = await stripe.checkout.sessions.create({
      payment_method_types: ['card'],
      mode: 'payment', // Dùng 'subscription' nếu là gói gia hạn định kỳ
      line_items: [
        {
          price_data: {
            currency: order.currency,
            product_data: {
              name: order.title,
            },
            unit_amount: order.amountCents,
          },
          quantity: 1,
        },
      ],
      // Gán metadata để khi nhận webhook, bạn biết đơn hàng nào trong DB
      metadata: {
        orderId: order.id,
      },
      success_url: `${process.env.APP_BASE_URL}/checkout/success?session_id={CHECKOUT_SESSION_ID}`,
      cancel_url: `${process.env.APP_BASE_URL}/checkout/cancel`,
    });

    return res.status(200).json({ url: session.url });
  } catch (error: any) {
    console.error('Error creating checkout session:', error.message);
    return res.status(500).json({ error: 'Không thể tạo phiên thanh toán' });
  }
});
```

#### Bước 2: Endpoint Webhook Receiver (Single Source of Truth)
> ⚠️ **CỰC KỲ QUAN TRỌNG:** Webhook của Stripe bắt buộc phải nhận **Raw Body** (Buffer dạng chuỗi nguyên gốc không qua `body-parser` JSON) để tính toán chữ ký HMAC SHA256 chính xác.

```typescript
// Webhook route: Sử dụng express.raw({ type: 'application/json' })
app.post(
  '/api/stripe/webhook',
  express.raw({ type: 'application/json' }),
  async (req: Request, res: Response) => {
    const sig = req.headers['stripe-signature'];
    const webhookSecret = process.env.STRIPE_WEBHOOK_SECRET;

    if (!sig || !webhookSecret) {
      return res.status(400).send('Webhook signature or secret missing');
    }

    let event: Stripe.Event;

    // 1. Xác thực chữ ký số từ Stripe
    try {
      event = stripe.webhooks.constructEvent(req.body, sig, webhookSecret);
    } catch (err: any) {
      console.error(`⚠️ Webhook signature verification failed:`, err.message);
      return res.status(400).send(`Webhook Error: ${err.message}`);
    }

    // 2. Kiểm tra Idempotency (Tránh xử lý lặp khi Stripe retry)
    // const isProcessed = await db.processedEvents.exists(event.id);
    // if (isProcessed) {
    //   return res.status(200).json({ received: true, note: 'Already processed' });
    // }

    // 3. Xử lý các sự kiện chính
    switch (event.type) {
      case 'checkout.session.completed': {
        const session = event.data.object as Stripe.Checkout.Session;
        const orderId = session.metadata?.orderId;
        const paymentIntentId = session.payment_intent as string;

        console.log(`✅ Thanh toán thành công cho đơn hàng: ${orderId}`);
        // Cập nhật database:
        // await db.orders.updateStatus(orderId, 'SUCCEEDED', paymentIntentId);
        // await grantUserAccess(orderId);
        break;
      }

      case 'payment_intent.payment_failed': {
        const paymentIntent = event.data.object as Stripe.PaymentIntent;
        console.warn(`❌ Thanh toán thất bại: ${paymentIntent.id}, Lý do: ${paymentIntent.last_payment_error?.message}`);
        // Cập nhật database:
        // await db.orders.updateStatusByPaymentIntent(paymentIntent.id, 'FAILED');
        break;
      }

      default:
        console.log(`ℹ️ Sự kiện chưa xử lý: ${event.type}`);
    }

    // 4. Lưu lại event.id vào bảng processed_webhook_events
    // await db.processedEvents.create({ eventId: event.id, eventType: event.type });

    // Luôn trả về 200 OK nhanh nhất có thể để Stripe biết máy chủ đã nhận sự kiện
    return res.status(200).json({ received: true });
  }
);
```

---

### 4.2 Triển Khai Bằng Java / Spring Boot

#### `pom.xml`:
```xml
<dependency>
    <groupId>com.stripe</groupId>
    <artifactId>stripe-java</artifactId>
    <version>25.10.0</version>
</dependency>
```

#### Controller Tạo Phiên & Xử Lý Webhook:
```java
package com.example.payment.controller;

import com.stripe.Stripe;
import com.stripe.exception.SignatureVerificationException;
import com.stripe.model.Event;
import com.stripe.model.checkout.Session;
import com.stripe.net.Webhook;
import com.stripe.param.checkout.SessionCreateParams;
import jakarta.annotation.PostConstruct;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.HashMap;
import java.util.Map;

@RestController
@RequestMapping("/api/stripe")
public class StripePaymentController {

    @Value("${stripe.secret-key}")
    private String stripeSecretKey;

    @Value("${stripe.webhook-secret}")
    private String webhookSecret;

    @Value("${app.base-url}")
    private String appBaseUrl;

    @PostConstruct
    public void init() {
        Stripe.apiKey = stripeSecretKey;
    }

    @PostMapping("/create-checkout-session")
    public ResponseEntity<Map<String, String>> createCheckoutSession(@RequestParam String orderId) throws Exception {
        // Tra cứu đơn hàng từ DB
        long amountInCents = 2000L; // $20.00

        SessionCreateParams params = SessionCreateParams.builder()
            .setMode(SessionCreateParams.Mode.PAYMENT)
            .setSuccessUrl(appBaseUrl + "/checkout/success?session_id={CHECKOUT_SESSION_ID}")
            .setCancelUrl(appBaseUrl + "/checkout/cancel")
            .putMetadata("orderId", orderId)
            .addLineItem(
                SessionCreateParams.LineItem.builder()
                    .setQuantity(1L)
                    .setPriceData(
                        SessionCreateParams.LineItem.PriceData.builder()
                            .setCurrency("usd")
                            .setUnitAmount(amountInCents)
                            .setProductData(
                                SessionCreateParams.LineItem.PriceData.ProductData.builder()
                                    .setName("Gói Nâng Cấp Tài Khoản")
                                    .build()
                            )
                            .build()
                    )
                    .build()
            )
            .build();

        Session session = Session.create(params);
        Map<String, String> responseData = new HashMap<>();
        responseData.put("url", session.getUrl());
        return ResponseEntity.ok(responseData);
    }

    @PostMapping("/webhook")
    public ResponseEntity<String> handleStripeWebhook(
            @RequestBody String payload,
            @RequestHeader("Stripe-Signature") String sigHeader) {

        Event event;
        try {
            event = Webhook.constructEvent(payload, sigHeader, webhookSecret);
        } catch (SignatureVerificationException e) {
            return ResponseEntity.status(HttpStatus.BAD_REQUEST).body("Chữ ký không hợp lệ");
        }

        if ("checkout.session.completed".equals(event.getType())) {
            Session session = (Session) event.getDataObjectDeserializer().getObject().orElse(null);
            if (session != null) {
                String orderId = session.getMetadata().get("orderId");
                // TODO: Xử lý kích hoạt đơn hàng trong database
                System.out.println("Thanh toán thành công đơn hàng: " + orderId);
            }
        }

        return ResponseEntity.ok("Received");
    }
}
```

---

## 5. TRIỂN KHAI FRONTEND (PHÍA GIAO DIỆN)

### 5.1 Cách 1: Chuyển Hướng Đến Stripe Checkout (Đơn giản nhất)

#### React / Next.js / TypeScript:
```tsx
import React, { useState } from 'react';

export const CheckoutButton: React.FC<{ orderId: string }> = ({ orderId }) => {
  const [loading, setLoading] = useState(false);

  const handleCheckout = async () => {
    try {
      setLoading(true);
      const res = await fetch('/api/checkout/create-session', {
        method: 'POST',
        headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify({ orderId }),
      });

      const data = await res.json();
      if (data.url) {
        // Điều hướng trực tiếp sang trang thanh toán Stripe
        window.location.href = data.url;
      } else {
        alert('Có lỗi xảy ra, vui lòng thử lại.');
      }
    } catch (err) {
      console.error(err);
      alert('Không thể kết nối đến máy chủ.');
    } finally {
      setLoading(false);
    }
  };

  return (
    <button 
      onClick={handleCheckout} 
      disabled={loading}
      className="px-6 py-3 bg-indigo-600 text-white font-semibold rounded-lg hover:bg-indigo-700 transition"
    >
      {loading ? 'Đang khởi tạo...' : 'Thanh Toán Ngay Qua Stripe'}
    </button>
  );
};
```

---

### 5.2 Cách 2: Nhúng Form Thẻ (Stripe Payment Element)

Dành cho các hệ thống cần giữ chân khách hàng trên trang web của mình mà không muốn redirect đi đâu:

1. **Cài đặt thư viện:**
   ```bash
   npm install @stripe/stripe-js @stripe/react-stripe-js
   ```

2. **Frontend Wrapper (`CheckoutForm.tsx`):**
   ```tsx
   import React, { useState } from 'react';
   import { loadStripe } from '@stripe/stripe-js';
   import { Elements, PaymentElement, useStripe, useElements } from '@stripe/react-stripe-js';

   const stripePromise = loadStripe(process.env.NEXT_PUBLIC_STRIPE_PUBLISHABLE_KEY!);

   const FormContent: React.FC = () => {
     const stripe = useStripe();
     const elements = useElements();
     const [isProcessing, setIsProcessing] = useState(false);
     const [message, setMessage] = useState<string | null>(null);

     const handleSubmit = async (e: React.FormEvent) => {
       e.preventDefault();
       if (!stripe || !elements) return;

       setIsProcessing(true);
       const { error } = await stripe.confirmPayment({
         elements,
         confirmParams: {
           return_url: `${window.location.origin}/checkout/success`,
         },
       });

       if (error) {
         setMessage(error.message || 'Thanh toán thất bại.');
       }
       setIsProcessing(false);
     };

     return (
       <form onSubmit={handleSubmit} className="space-y-4 max-w-md mx-auto p-6 bg-white rounded shadow">
         <PaymentElement />
         {message && <div className="text-red-500 text-sm">{message}</div>}
         <button
           disabled={isProcessing || !stripe}
           className="w-full py-2 bg-blue-600 text-white rounded font-medium"
         >
           {isProcessing ? 'Đang xử lý...' : 'Xác Nhận Thanh Toán'}
         </button>
       </form>
     );
   };

   export const CustomStripeCheckout: React.FC<{ clientSecret: string }> = ({ clientSecret }) => {
     return (
       <Elements stripe={stripePromise} options={{ clientSecret }}>
         <FormContent />
       </Elements>
     );
   };
   ```

---

## 6. KIỂM THỬ CỤC BỘ VỚI STRIPE CLI & TEST CARDS

Khi chạy Backend trên máy tính cá nhân (`http://localhost:8080` hoặc `localhost:3000`), máy chủ Stripe trên internet không thể gọi Webhook đến máy bạn. **Stripe CLI** sinh ra để giải quyết vấn đề này.

### 6.1 Cài Đặt & Đăng Nhập Stripe CLI

- **Windows (qua Scoop/Choco):** `scoop install stripe` hoặc tải file `.exe` tại GitHub Releases của Stripe.
- **macOS:** `brew install stripe/stripe-cli/stripe`
- **Linux:** Dùng package manager hoặc Docker.

Đăng nhập tài khoản:
```bash
stripe login
```

### 6.2 Lắng Nghe & Chuyển Tiếp Webhook (Forwarding)

Chạy lệnh sau trên terminal của bạn:
```bash
stripe listen --forward-to localhost:8080/api/stripe/webhook
```

Terminal sẽ in ra một dòng:
```
> Ready! Your webhook signing secret is whsec_xxxxxxxxxxxxxxxxxxxxxxxxxxxx
```
👉 Hãy copy mã `whsec_...` này và dán vào file `.env` tại biến `STRIPE_WEBHOOK_SECRET`.

### 6.3 Danh Sách Thẻ Kiểm Thử (Stripe Test Cards)

Sử dụng bất kỳ ngày hết hạn trong tương lai (vd: `12/34`) và bất kỳ mã CVC nào (vd: `123`).

| Kịch Bản Kiểm Thử | Số Thẻ Test | Kết Quả Mong Đợi |
| :--- | :--- | :--- |
| **Thanh toán thành công chuẩn** | `4242 4242 4242 4242` | Thành công ngay lập tức |
| **Bắt buộc xác thực 3D Secure** | `4000 0027 6000 3184` | Hiện popup ngân hàng yêu cầu bấm "Authenticate" |
| **Thẻ không đủ số dư (Insufficient funds)** | `4000 0000 0000 0110` | Báo lỗi thẻ thiếu tiền (`insufficient_funds`) |
| **Thẻ bị từ chối chung (Generic decline)** | `4000 0000 0000 0002` | Báo lỗi thẻ bị từ chối (`card_declined`) |

### 6.4 Giả Lập Bắn Sự Kiện Thủ Công (Trigger Test)

Muốn test xem server xử lý webhook có chạy đúng mà không cần thao tác bấm mua:
```bash
stripe trigger payment_intent.succeeded
stripe trigger checkout.session.completed
```

---

## 7. MỞ RỘNG: THANH TOÁN ĐỊNH KỲ (SUBSCRIPTIONS)

Nếu bạn xây dựng mô hình SaaS hoặc gói hội viên tự động trừ tiền hàng tháng/năm:

1. **Tạo Product & Recurring Price trên Stripe Dashboard** (hoặc tạo qua API). Bạn sẽ nhận được `price_id` (vd: `price_1P...`).
2. **Khi tạo Checkout Session**, đổi mode sang `subscription`:
   ```typescript
   const session = await stripe.checkout.sessions.create({
     customer: userStripeCustomerId, // Bắt buộc lưu stripe_customer_id vào user
     mode: 'subscription',
     line_items: [{ price: 'price_1Pxxxxxx', quantity: 1 }],
     success_url: `${APP_URL}/dashboard?billing=success`,
     cancel_url: `${APP_URL}/pricing`,
   });
   ```
3. **Lắng nghe thêm các Webhook vòng đời Subscription:**
   - `customer.subscription.created`: Bắt đầu gói thuê bao.
   - `invoice.payment_succeeded`: Trừ tiền chu kỳ thành công -> Gia hạn ngày hết hạn.
   - `invoice.payment_failed`: Trừ tiền thất bại -> Gửi email nhắc người dùng cập nhật thẻ.
   - `customer.subscription.deleted`: Người dùng hủy gói hoặc không thanh toán -> Hủy quyền truy cập.

---

## 8. CHECKLIST AN TOÀN & ĐƯA VÀO VẬN HÀNH (GO-LIVE)

Trước khi chuyển sang `Live Mode` và nhận tiền thật, hãy tích đầy đủ danh sách kiểm tra này:

### ✅ Bảo Mật & Dữ Liệu
- [ ] **Tuyệt đối không lưu PAN/CVV**: Không có bất kỳ dòng log hoặc cột DB nào lưu mã số thẻ tín dụng hay CVC.
- [ ] **Kiểm tra Secret Key**: Đảm bảo `STRIPE_SECRET_KEY` chỉ nằm trong môi trường bảo mật (AWS Secrets Manager, GCP Secret Manager, Vault hoặc file `.env` đã được ignore khỏi Git).
- [ ] **Bảo vệ Webhook bằng Chữ Ký**: Webhook handler luôn kiểm tra `stripe.webhooks.constructEvent()` và reject ngay nếu chữ ký sai.
- [ ] **Idempotency Protection**: Có cơ chế chặn xử lý lặp lại cho cùng 1 `event.id`.

### ✅ Vận Hành & Hạ Tầng
- [ ] **Tốc độ phản hồi Webhook < 2 giây**: Webhook controller chỉ xác thực và đẩy công việc vào hàng đợi (Queue / Worker / Async Job) hoặc cập nhật nhanh rồi trả về HTTP 200 ngay. Nếu xử lý tác vụ gửi mail/tính toán quá 5s, Stripe sẽ timeout và retry liên tục.
- [ ] **Cấu hình Webhook trên Live Dashboard**: Vào **Dashboard (Live Mode) -> Developers -> Webhooks**, thêm URL production thực tế (`https://yourdomain.com/api/stripe/webhook`) và chọn đúng các event cần lắng nghe.
- [ ] **HTTPS Bắt Buộc**: Toàn bộ domain frontend và API backend trên production bắt buộc phải chạy qua giao thức HTTPS có chứng chỉ SSL hợp lệ.

---

*Tài liệu này được thiết kế theo chuẩn Stripe API 2024+.*

