# Kịch bản Thuyết trình Chương 5 — Bảo mật Hệ thống & Tích hợp Thanh toán Trực tuyến

- **Người trình bày:** Trương Minh Khuê (MSSV: 2352633) — Lớp A01, Nhóm G6
- **Học phần:** Thương mại Điện tử (CO3027) — Dự án **InternHiring**
- **Thời lượng mục tiêu:** **7 – 8 phút** (nằm trọn khung 5–10 phút, dư ~2 phút nếu kết hợp mở demo nhanh)
- **Tương ứng:** 8 slide Canva bản V3 (`DAHdGkb9GzM`)

---

## Phân bổ thời gian tổng quan

| Slide | Nội dung | Thời lượng | Mốc tích lũy |
|:---:|---|:---:|:---:|
| **Slide 1** | Mở đầu & Giới thiệu Chương 5 | 0:30 | 0:30 |
| **Slide 2** | 5.1.1 Chính sách bảo mật & An toàn truyền tải | 1:00 | 1:30 |
| **Slide 3** | 5.1.2 Xác thực người dùng & Phân quyền RBAC | 1:00 | 2:30 |
| **Slide 4** | 5.1.3 Phòng vệ OWASP Top 10 & Đánh giá độc lập | 1:15 | 3:45 |
| **Slide 5** | 5.2 So sánh cổng thanh toán & Phòng chống gian lận | 1:15 | 5:00 |
| **Slide 6** | 5.3.1 Kiến trúc tích hợp cổng thanh toán trực tuyến | 1:00 | 6:00 |
| **Slide 7** | 5.3.2 Minh chứng giao dịch thành công & thất bại trên Stripe | 0:50 | 6:50 |
| **Slide 8** | 5.3.2 Đối soát Webhook, Vòng đời đơn & Mở rộng + Kết phần | 0:50 | **7:40** |

---

## Nội dung lời thoại chi tiết theo từng Slide

### Slide 1 — Trang bìa Chương 05 *(0:00 – 0:30)*
> *[Đứng tự tin, nhìn hội đồng]*
>
> "Em chào cô và các bạn. Em là Trương Minh Khuê, phụ trách **Chương 5: Giải pháp bảo mật hệ thống và Tích hợp thanh toán trực tuyến** cho nền tảng InternHiring.
>
> Đối với một sàn thương mại điện tử kết nối tuyển dụng có lưu trữ hồ sơ cá nhân và thu phí hội viên, bảo mật và an toàn giao dịch là điều kiện tiên quyết để tạo niềm tin. Phần trình bày của em gồm 3 nội dung chính: **chính sách và cơ chế bảo vệ hệ thống**, **giải pháp thanh toán cùng phòng chống gian lận**, và **kiến trúc tích hợp thực tế kèm minh chứng đo kiểm độc lập trên môi trường vận hành**."
>
> *[Chuyển Slide 2]*

---

### Slide 2 — 5.1.1. Chính sách bảo mật & An toàn truyền tải *(0:30 – 1:30)*
> "Đầu tiên, về **chính sách an toàn thông tin**, nhóm xây dựng dựa trên chuẩn **ISO/IEC 27001** với 5 nguyên tắc cốt lõi: phân quyền tối thiểu theo vai trò, tách biệt hoàn toàn khóa bí mật khỏi mã nguồn, phân tách môi trường thử nghiệm với vận hành thực tế — trong đó khóa mặc định mọi giao dịch giả lập — ghi nhật ký kiểm toán cho mọi thao tác quản trị, và quan trọng nhất là **tuyệt đối không lưu trữ dữ liệu thẻ thanh toán của người dùng**.
>
> Về **an toàn đường truyền**, toàn bộ lưu lượng giữa người dùng, máy chủ ứng dụng và cổng thanh toán đều được mã hóa đầu cuối bằng **HTTPS/TLS 1.3** và tự động ép chuyển hướng từ HTTP sang HTTPS. Song song đó, hệ thống triển khai đồng bộ **6 tiêu đề bảo mật HTTP** chuẩn OWASP nhằm ngăn chặn hạ cấp giao thức, chống nhúng trang vào khung giả mạo và giới hạn nguồn thực thi mã kịch bản.
>
> *[Chỉ xuống 4 bước hạ tầng bên dưới]*
>
> Ở tầng hạ tầng đám mây, ứng dụng chạy trong môi trường cô lập đặc quyền thấp, kết hợp sao lưu cơ sở dữ liệu định kỳ hàng ngày trên Cloud và theo dõi trạng thái dịch vụ liên tục để đảm bảo khả năng khôi phục an toàn khi xảy ra sự cố."
>
> *[Chuyển Slide 3]*

---

### Slide 3 — 5.1.2. Xác thực người dùng & Phân quyền truy cập RBAC *(1:30 – 2:30)*
> "Tiếp theo là cơ chế **Xác thực định danh** và **Kiểm soát truy cập theo vai trò**.
>
> *[Chỉ sang cột bên phải]*
>
> Để xác thực người dùng, hệ thống áp dụng 4 lớp bảo vệ theo khuyến nghị NIST:
> 1. Mật khẩu được băm một chiều bằng thuật toán **BCrypt** thích ứng, không lưu mật khẩu thô và loại bỏ hoàn toàn trường mật khẩu khỏi dữ liệu trả về.
> 2. Phiên làm việc sử dụng **Token xác thực không trạng thái (JWT)** ký số bất đối xứng, hiệu lực ngắn chỉ 1 giờ và không dựa vào Cookie trình duyệt.
> 3. Các thao tác nhạy cảm như khôi phục mật khẩu yêu cầu **Email OTP 6 chữ số** hiệu lực 5 phút, có giới hạn số lần nhập sai chống dò vét.
> 4. Khi tài khoản bị hạn chế, hệ thống tự động thu hồi quyền truy cập ngay lập tức và lưu vết toàn bộ thao tác quản trị trong nhật ký kiểm toán.
>
> *[Chỉ sang sơ đồ 4 vai trò bên trái]*
>
> Về phân quyền, hệ thống áp dụng mô hình **RBAC** chia rạch ròi 4 vai trò độc lập: **Ứng viên** tìm việc và quản lý tối đa 3 CV; **Nhà tuyển dụng** xác thực pháp nhân và đăng tin; **Kiểm duyệt viên** thẩm định doanh nghiệp và kiểm soát nội dung; cuối cùng là **Quản trị viên** quản trị toàn hệ thống. Quyền hạn được kiểm tra chặt ở phía máy chủ — nhóm đã kiểm chứng trực tiếp bằng tài khoản Ứng viên thật gọi vào tài nguyên Quản trị và bị chặn ngay bằng mã **HTTP 403 Forbidden**."
>
> *[Chuyển Slide 4]*

---

### Slide 4 — 5.1.3. Phòng vệ OWASP Top 10 & Đánh giá độc lập *(2:30 – 3:45)*
> "Để chứng minh hiệu quả phòng vệ theo **OWASP Top 10** một cách khách quan — thay vì chỉ dùng các bài kiểm thử tự viết — nhóm đã triển khai hệ thống lên tên miền thật và đo kiểm trực tiếp bằng **3 công cụ đánh giá bảo mật độc lập uy tín trên thế giới**:
>
> *[Chỉ lần lượt 4 thẻ chỉ số và 3 ảnh minh chứng bên dưới]*
>
> - Thứ nhất, **Qualys SSL Labs** đánh giá chất lượng mã hóa đường truyền TLS 1.3 và HSTS Preload của tên miền thật đạt **Hạng A+**.
> - Thứ hai, **SecurityHeaders.com của Snyk** xác nhận đạt **Hạng A**, vượt qua đầy đủ **6 trên 6** tiêu đề bảo mật HTTP.
> - Thứ ba, **Mozilla HTTP Observatory** chấm đạt **Hạng B+ với 80/100 điểm** — vượt qua **11 trên 12** tiêu chí bảo mật HTTP.
> - Về các kịch bản tấn công ứng dụng web thực tế trên môi trường triển khai:
>   - Với **SQL Injection**, hệ thống dùng truy vấn tham số hóa và ép kiểu chặt; khi gửi chuỗi tấn công `' OR '1'='1`, hệ thống trả về 0 bản ghi thay vì lộ toàn bộ dữ liệu.
>   - Với **XSS**, như ảnh góc phải, khi chèn trực tiếp thẻ `<script>alert('XSS')</script>` trên trang việc làm, mã kịch bản bị vô hiệu hóa hoàn toàn và chỉ hiển thị dạng văn bản thuần.
>   - Với **CSRF và CORS**, khi giả lập gửi yêu cầu từ tên miền lạ `example.com`, máy chủ từ chối ngay bằng **HTTP 403**.
>   - Với **chống vét cạn và quá tải**, bộ giới hạn tốc độ 3 tầng đã chặn chính xác từ yêu cầu vượt ngưỡng thứ 21 bằng mã **HTTP 429 Too Many Requests** trong khi vẫn giữ kênh giám sát sức khỏe hoạt động bình thường."
>
> *[Chuyển Slide 5]*

---

### Slide 5 — 5.2. Giải pháp thanh toán trực tuyến & Chống gian lận *(3:45 – 5:00)*
> "Chuyển sang phần thứ hai về **giải pháp thanh toán trực tuyến** cho hai gói hội viên là **99.000 đồng/tháng** và **990.000 đồng/năm** tiết kiệm 17%.
>
> *[Chỉ nửa trên 5.2.1]*
>
> Nhóm đã so sánh 4 cổng thanh toán phổ biến gồm **Stripe Checkout**, **VNPAY-QR**, **MoMo Business** và **PayOS**. Ba cổng nội địa có thế mạnh về VietQR và ví điện tử tại Việt Nam, nhưng đều yêu cầu giấy phép pháp nhân doanh nghiệp để ký hợp đồng tích hợp chính thức, nên nhóm quy hoạch mở rộng ở Giai đoạn 2. Ở giai đoạn hiện tại, nhóm lựa chọn **Stripe Checkout** vì hỗ trợ môi trường thử nghiệm Sandbox đầy đủ tức thì, chấp nhận đa dạng thẻ quốc tế (Visa, Mastercard, JCB, AMEX) và đặc biệt đạt chuẩn bảo mật thẻ **PCI-DSS cấp độ SAQ A** — toàn bộ thao tác nhập thẻ diễn ra trên hạ tầng của Stripe, máy chủ InternHiring không bao giờ chạm vào số thẻ của khách hàng.
>
> *[Chỉ nửa dưới 5.2.2]*
>
> Để phòng chống rủi ro và gian lận tài chính, nhóm xây dựng 4 lớp phòng vệ tương ứng với 4 nguy cơ lớn nhất:
> 1. Chống **giả mạo thông báo thanh toán** bằng xác thực chữ ký điện tử mật mã **HMAC-SHA256** kèm kiểm tra dấu thời gian.
> 2. Chống **gửi lặp và cấp gói hai lần** bằng cơ chế chống xử lý trùng lặp (**Idempotency**) kết hợp khóa giao dịch đồng thời.
> 3. Chống **can thiệp đơn giá và chiếm phiên người khác** bằng cách luôn lấy giá từ cơ sở dữ liệu máy chủ, đối soát 3 chiều giữa cổng thanh toán với đơn hàng và xác minh chủ sở hữu đơn.
> 4. Dự phòng **đứt kết nối và chống chuyển hướng lừa đảo** nhờ cơ chế xác nhận 2 kênh — trong đó cổng thanh toán tự gửi lại thông báo tối đa 72 giờ — kết hợp lọc tên miền trả về theo danh sách trắng và khóa hoàn toàn thanh toán giả lập."
>
> *[Chuyển Slide 6]*

---

### Slide 6 — 5.3.1. Kiến trúc tích hợp cổng thanh toán trực tuyến *(5:00 – 6:00)*
> "Trên slide là sơ đồ khái quát hóa **kiến trúc tích hợp thanh toán theo cơ chế Xác nhận lai 2 kênh** *(sơ đồ tuần tự UML 2.5 chi tiết 14 bước được nhóm trình bày đầy đủ trong tài liệu báo cáo Word)*.
>
> *[Chỉ theo 5 bước ngang từ trái sang phải]*
>
> Với **luồng giao dịch thành công**, quy trình đi qua 5 bước chặt chẽ:
> - **Bước 1:** Người dùng chọn gói, máy chủ khóa đơn giá chuẩn và tạo đơn chờ giữ chỗ trong 15 phút.
> - **Bước 2:** Máy chủ kiểm duyệt tên miền quay về an toàn rồi chuyển hướng sang phiên thanh toán Stripe có thời hạn 30 phút.
> - **Bước 3:** Khách hàng nhập thông tin thẻ trực tiếp trên trang thanh toán chuẩn PCI-DSS của Stripe.
> - **Bước 4:** Hệ thống thực hiện **xác thực lai 2 kênh** — kênh Webhook máy chủ–máy chủ xác minh chữ ký điện tử để đảm bảo không bao giờ mất đơn ngay cả khi khách tắt trình duyệt, kết hợp kênh xác minh chủ động khi trình duyệt quay về để hiển thị biên lai tức thì.
> - **Bước 5:** Sau khi đối soát khớp hoàn toàn, hệ thống chốt đơn thành công, gắn huy hiệu hội viên và tự động cộng dồn ngày sử dụng.
>
> *[Chỉ 3 thẻ ngoại lệ bên dưới]*
>
> Ở nửa dưới, mọi tình huống không thành công đều được kiểm soát chặt theo **3 nhánh ngoại lệ** — **Thất bại** do ngân hàng từ chối thẻ, **Đã hủy** do khách chủ động hủy, và **Hết hạn** khi quá thời gian giữ chỗ — trong cả ba nhánh, hệ thống tuyệt đối không cấp quyền hội viên và không làm ảnh hưởng đến các đơn đã hoàn tất trước đó."
>
> *[Chuyển Slide 7]*

---

### Slide 7 — 5.3.2. Minh chứng giao dịch thành công & thất bại *(6:00 – 6:50)*
> "Slide tiếp theo là **minh chứng trực tiếp hai kịch bản đối nghịch** trên cổng Stripe Sandbox đã tích hợp với hệ thống Production của nhóm.
>
> *[Chỉ ảnh bên trái]*
>
> Bên trái là **luồng thất bại**: nhóm kiểm thử cả hai trường hợp thực tế là **thẻ bị từ chối chung** và **thẻ không đủ số dư**. Cổng Stripe lập tức báo lỗi màu đỏ cho khách hàng, không trừ tiền, đồng thời gửi sự kiện thất bại về máy chủ để hệ thống ghi nhận lý do và chặn cấp gói.
>
> *[Chỉ ảnh bên phải]*
>
> Bên phải là **luồng thành công**: khi thanh toán bằng thẻ kiểm thử hợp lệ cho gói 99.000 đồng, giao dịch xác nhận dấu tích xanh ngay trên hạ tầng PCI-DSS của Stripe, chuyển người dùng về trang biên lai thành công và tự động kích hoạt huy hiệu hội viên trên tài khoản."
>
> *[Chuyển Slide 8]*

---

### Slide 8 — 5.3.2. Đối soát Webhook, Vòng đời đơn & Hướng mở rộng *(6:50 – 7:40)*
> "Để chứng minh tính đồng bộ giữa hệ thống và bên thứ ba, góc trên bên phải là **nhật ký gửi sự kiện độc lập trực tiếp từ Stripe Dashboard**: cả sự kiện thanh toán thành công và hai sự kiện từ chối thẻ vừa rồi đều được máy chủ Production của nhóm tiếp nhận, xác thực chữ ký điện tử hợp lệ và phản hồi **200 OK**.
>
> Bên trái là **bảng Lịch sử giao dịch thực tế** của người dùng, minh bạch hóa đầy đủ vòng đời đơn hàng qua các nhãn màu trực quan gồm **Đã thanh toán**, **Đã hết hạn**, **Đã hủy**, kết hợp với nhánh **Thất bại** khi thẻ bị từ chối.
>
> Cuối cùng, về **hạn chế hiện tại và hướng phát triển**, khi thương mại hóa ở quy mô lớn hơn, nhóm định hướng chuyển bộ giới hạn tốc độ sang mô hình phân tán cho nhiều máy chủ, tích hợp thêm cổng thanh toán nội địa như **VietQR / ví điện tử** cùng đăng nhập liên kết **OAuth 2.0**, và duy trì kiểm định bảo mật độc lập định kỳ.
>
> Phần trình bày Chương 5 của em đến đây là hết. Em xin nhường phần tiếp theo cho bạn Nguyễn Công Khanh trình bày Chương 6."

---

## Gợi ý trả lời nhanh khi Hội đồng hỏi thêm (Q&A)

1. **Hỏi:** *Tại sao SecurityHeaders chấm A mà Mozilla HTTP Observatory chấm B+ (80/100)?*
   - **Trả lời:** Mozilla Observatory trừ 20 điểm ở 1 tiêu chí duy nhất (đạt 11/12) vì cấu hình CSP của Frontend còn cho phép `'unsafe-inline'` để tương thích với các đoạn style/script nội tuyến của thư viện giao diện và trình đóng gói Vite. Các tiêu chí còn lại như HSTS Preload, chống nhúng khung, CORS và Referrer-Policy đều đạt tối đa. Giai đoạn tối ưu tiếp theo nhóm có thể chuyển sang cơ chế `nonce` cho CSP để đạt A+ trên cả Mozilla.
2. **Hỏi:** *Nếu khách vừa bị trừ tiền trên Stripe thì rớt mạng hoặc tắt trình duyệt, khách có bị mất tiền oan không?*
   - **Trả lời:** Không, nhờ kiến trúc **Xác nhận lai (Hybrid Confirmation)**. Kênh **Webhook** giao tiếp trực tiếp giữa máy chủ Stripe và máy chủ InternHiring không phụ thuộc vào trình duyệt của khách; nếu máy chủ tạm gián đoạn, Stripe tự động gửi lại sự kiện liên tục tối đa trong **72 giờ** để kích hoạt gói cho khách.
3. **Hỏi:** *Nếu Stripe gửi Webhook trùng 2 lần (hoặc vừa nhận Webhook vừa nhận xác minh từ trình duyệt cùng lúc), khách có bị cộng gấp đôi thời hạn không?*
   - **Trả lời:** Không. Hệ thống dùng **Idempotency** (lưu mã sự kiện đã xử lý để bỏ qua bản gửi lặp) kết hợp **khóa giao dịch đồng thời** trên bản ghi đơn hàng nên mỗi đơn hàng chỉ được kích hoạt quyền lợi duy nhất một lần.
4. **Hỏi:** *Kẻ gian gửi một gói tin Webhook giả báo "đã thanh toán" tới máy chủ thì sao?*
   - **Trả lời:** Bị từ chối tuyệt đối. Máy chủ tính lại mã xác thực mật mã **HMAC-SHA256** từ khóa bí mật Webhook kèm kiểm tra ngưỡng dấu thời gian; gói tin thiếu chữ ký, sai chữ ký hoặc chữ ký cũ quá hạn đều bị chặn ngay lập tức.

---

## Bảng Giải thích Thuật ngữ & Định nghĩa (Dùng để ôn và trả lời Hội đồng)

### 1. An toàn truyền tải, Hạ tầng & Tiêu chuẩn
| Thuật ngữ | Giải thích ngắn gọn, dễ hiểu |
|---|---|
| **ISO/IEC 27001** | Tiêu chuẩn quốc tế về Hệ thống Quản lý An toàn Thông tin (ISMS), xoay quanh 3 thuộc tính cốt lõi **CIA**: Bảo mật (*Confidentiality*), Toàn vẹn (*Integrity*) và Sẵn sàng (*Availability*). |
| **HTTPS / TLS 1.3** | Giao thức mã hóa đường truyền thế hệ mới nhất (RFC 8446), giúp mã hóa toàn bộ dữ liệu giữa trình duyệt và máy chủ, chống nghe lén và tấn công xen giữa (*Man-in-the-Middle*). |
| **HSTS & HSTS Preload** | *HTTP Strict Transport Security* — tiêu đề buộc trình duyệt chỉ được kết nối qua HTTPS trong thời gian dài (365 ngày), ngăn kẻ tấn công hạ cấp kết nối về HTTP không mã hóa (*SSL Stripping*). |
| **CSP (Content Security Policy)** | Chính sách an ninh nội dung cho phép máy chủ khai báo rõ nguồn nào được phép tải script, ảnh, khung nhúng (`iframe`), từ đó giảm mạnh nguy cơ thực thi mã độc XSS và Clickjacking. |
| **HTTP Security Headers** | Tập 6 tiêu đề phản hồi HTTP chuẩn OWASP (`HSTS`, `CSP`, `X-Content-Type-Options: nosniff`, `X-Frame-Options: DENY`, `Referrer-Policy`, `Permissions-Policy`) hướng dẫn trình duyệt bật các cơ chế tự vệ mặc định. |
| **Audit Log (Nhật ký kiểm toán)** | Bản ghi lưu vết không thể sửa đổi mọi hành động quản trị quan trọng (ai làm, làm gì, tác động lên đối tượng nào, vào thời điểm nào) để phục vụ truy vết và giải trình sự cố. |
| **Qualys SSL Labs / SecurityHeaders / Mozilla Observatory** | Ba công cụ kiểm định bảo mật trực tuyến độc lập, uy tín toàn cầu giúp chấm điểm khách quan chất lượng mã hóa TLS và cấu hình tiêu đề bảo mật HTTP trên tên miền thật. |

### 2. Xác thực người dùng & Kiểm soát truy cập
| Thuật ngữ | Giải thích ngắn gọn, dễ hiểu |
|---|---|
| **AuthN (Authentication)** | **Xác thực** — quá trình chứng minh *"Bạn là ai?"* (qua mật khẩu, JWT, Email OTP). |
| **AuthZ (Authorization)** | **Phân quyền** — quá trình kiểm tra *"Bạn được phép làm gì?"* sau khi đã xác thực (thực hiện qua RBAC). |
| **BCrypt** | Thuật toán băm mật khẩu một chiều có tích hợp muối ngẫu nhiên (*salt*) và hệ số độ khó (*work factor*), khiến kẻ tấn công không thể giải ngược mật khẩu ngay cả khi lộ cơ sở dữ liệu. |
| **Stateless JWT (JSON Web Token)** | Chuỗi mã thông báo tự chứa thông tin định danh có chữ ký số mật mã, gửi kèm ở tiêu đề `Authorization: Bearer`. "Không trạng thái" (*Stateless*) nghĩa là máy chủ không cần lưu phiên bằng Cookie. |
| **OTP (One-Time Password)** | Mật khẩu dùng một lần (6 chữ số, hết hạn sau 5 phút) gửi qua Email để xác minh chủ tài khoản khi thực hiện thao tác nhạy cảm như đặt lại mật khẩu. |
| **RBAC (Role-Based Access Control)** | Mô hình kiểm soát truy cập theo vai trò (chuẩn NIST): gán quyền cho từng vai trò (`Ứng viên`, `Nhà tuyển dụng`, `Kiểm duyệt viên`, `Quản trị viên`) thay vì gán rời rạc từng người dùng. |

### 3. Phòng vệ ứng dụng web theo OWASP Top 10
| Thuật ngữ | Giải thích ngắn gọn, dễ hiểu |
|---|---|
| **OWASP Top 10** | Danh sách 10 nhóm lỗ hổng bảo mật ứng dụng web nguy hiểm và phổ biến nhất thế giới do tổ chức phi lợi nhuận OWASP công bố, được dùng làm thước đo chuẩn ngành. |
| **SQL Injection (SQLi)** | Lỗi chèn mã lệnh SQL độc hại vào ô nhập liệu (như `' OR '1'='1`) để đánh lừa cơ sở dữ liệu tiết lộ hoặc phá hủy dữ liệu. Phòng chống triệt để bằng **Truy vấn tham số hóa** (*Parameterized Query*). |
| **XSS (Cross-Site Scripting)** | Lỗi chèn mã JavaScript độc hại (như `<script>alert(...)</script>`) vào trang web để chạy trên trình duyệt của người dùng khác. Phòng chống bằng **mã hóa tự động đầu ra** và **CSP**. |
| **CSRF (Cross-Site Request Forgery)** | Tấn công giả mạo yêu cầu liên trang — dụ nạn nhân mở một trang web độc hại rồi tự động gửi yêu cầu (kèm Cookie phiên) sang trang thật. Hệ thống dùng **Bearer JWT không Cookie** và **CORS Whitelist** nên loại bỏ bề mặt CSRF. |
| **CORS (Cross-Origin Resource Sharing)** | Cơ chế của trình duyệt kiểm soát xem một trang web ở tên miền này (`example.com`) có được phép gọi API của tên miền khác hay không; máy chủ chỉ cấp phép cho danh sách tên miền tin cậy (*Whitelist*). |
| **Rate Limiting & HTTP 429** | Cơ chế giới hạn số lượng yêu cầu tối đa từ một địa chỉ IP trong một khoảng thời gian (ví dụ 20 lượt/phút với thanh toán) để chống vét cạn mật khẩu và tấn công làm quá tải. Khi vượt ngưỡng, máy chủ trả mã **HTTP 429 Too Many Requests**. |

### 4. Thanh toán trực tuyến & Phòng chống gian lận
| Thuật ngữ | Giải thích ngắn gọn, dễ hiểu |
|---|---|
| **PCI-DSS & SAQ A** | *Payment Card Industry Data Security Standard* — tiêu chuẩn bảo mật bắt buộc toàn cầu đối với tổ chức xử lý thẻ thanh toán. **SAQ A** là mức tuân thủ tinh gọn và an toàn nhất cho sàn TMĐT khi ủy quyền hoàn toàn trang nhập thẻ cho cổng thanh toán (như Stripe Checkout) và không lưu/chạm số thẻ. |
| **Stripe Sandbox** | Môi trường giả lập đầy đủ quy trình thanh toán thật của Stripe dùng bộ thẻ kiểm thử chuẩn (thành công, từ chối, không đủ tiền) để kiểm chứng tích hợp mà không trừ tiền thật. |
| **Webhook (IPN — Instant Payment Notification)** | Cơ chế cổng thanh toán chủ động gửi thông báo HTTP theo thời gian thực về máy chủ ứng dụng ngay khi trạng thái giao dịch thay đổi (thành công, thất bại, hết hạn), đảm bảo không bị mất đơn khi khách đóng trình duyệt. |
| **Hybrid Confirmation (Xác nhận lai 2 kênh)** | Kiến trúc kết hợp song song **Webhook bất đồng bộ** (đảm bảo bền bỉ dữ liệu 100%) và **xác minh đồng bộ khi trình duyệt quay về** (đảm bảo hiển thị biên lai nhanh cho người dùng). |
| **Chữ ký điện tử HMAC-SHA256** | Mã xác thực thông điệp tạo từ nội dung gói tin Webhook kết hợp khóa bí mật dùng chung bằng hàm băm SHA-256, giúp máy chủ chứng minh gói tin thực sự đến từ Stripe và không bị sửa đổi giữa đường. |
| **Idempotency (Tính lũy đẳng / Chống trùng lặp)** | Tính chất đảm bảo một sự kiện thanh toán dù được gửi lặp nhiều lần (do mạng chập chờn hay tấn công phát lại *Replay Attack*) cũng chỉ tạo ra đúng **một lần** kích hoạt gói duy nhất. |
| **Khóa giao dịch đồng thời (Pessimistic Locking)** | Cơ chế khóa tạm bản ghi đơn hàng trong cơ sở dữ liệu khi đang xử lý kích hoạt để hai tiến trình song song không thể cùng lúc cộng dồn gói hội viên hai lần. |
| **IDOR (Insecure Direct Object Reference)** | Lỗ hổng cho phép người dùng đổi mã định danh (như mã đơn hàng / mã phiên) để xem hoặc chiếm quyền thao tác trên tài nguyên của người khác; phòng chống bằng kiểm tra chủ sở hữu đơn ở máy chủ (`HTTP 403`). |
| **Open Redirect (Chuyển hướng mở)** | Lỗ hổng cho phép kẻ gian sửa đường dẫn quay về sau thanh toán để chuyển hướng nạn nhân sang trang lừa đảo (*Phishing*); phòng chống bằng lọc tên miền trả về theo danh sách trắng. |
| **Chargeback (Tra soát hoàn tiền)** | Yêu cầu hoàn tiền từ ngân hàng phát hành thẻ khi chủ thẻ khiếu nại giao dịch gian lận hoặc không nhận được dịch vụ; giảm thiểu bằng lưu vết đối soát đầy đủ mã giao dịch và lịch sử đơn hàng. |
