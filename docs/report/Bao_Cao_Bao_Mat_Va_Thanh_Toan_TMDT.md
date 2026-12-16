# CHƯƠNG 5. BẢO MẬT HỆ THỐNG VÀ TÍCH HỢP THANH TOÁN TRỰC TUYẾN

Chương này trình bày thiết kế chính sách an toàn thông tin, cơ chế xác thực – kiểm soát truy cập, các biện pháp phòng vệ ứng dụng web theo chuẩn OWASP, giải pháp thanh toán trực tuyến và kết quả thực nghiệm đánh giá hiệu quả bảo mật trên hệ thống thương mại điện tử dịch vụ tuyển dụng **InternHiring**. Toàn bộ kiến trúc được phân tích ở mức thành phần logic nhằm bảo đảm tính đóng gói hệ thống và đối chiếu trực tiếp với các tiêu chuẩn công nghiệp hiện hành.

---

## 5.1. Chính sách bảo mật và Cơ chế bảo vệ hệ thống TMĐT (L.O.3.2)

### 5.1.1. Chính sách bảo mật và An toàn truyền tải

#### a. Bộ chính sách an toàn thông tin

Trên cơ sở bộ ba thuộc tính an toàn thông tin CIA (*Confidentiality* – Bảo mật, *Integrity* – Toàn vẹn, *Availability* – Sẵn sàng) theo chuẩn ISO/IEC 27001 [1] và khuyến nghị phòng vệ theo chiều sâu (*Defense in Depth*) của OWASP [2], hệ thống áp dụng 5 nguyên tắc quản trị an toàn thông tin sau:

1. **Nguyên tắc đặc quyền tối thiểu (*Least Privilege*):** Mỗi người dùng chỉ được cấp quyền truy cập đúng phạm vi vai trò nghiệp vụ. Ở tầng hạ tầng thực thi, tiến trình máy chủ ứng dụng chạy trong container cô lập dưới tài khoản hệ thống không có đặc quyền quản trị (*non-root*), giảm thiểu phạm vi ảnh hưởng nếu phát sinh lỗ hổng thực thi mã. Ở tầng lưu trữ tệp tin đối tượng, chính sách kiểm soát truy cập cấp dòng (*Row-Level Security*) bảo đảm chỉ chủ sở hữu hợp lệ mới có quyền thêm, sửa hoặc xóa tài nguyên thuộc không gian lưu trữ cá nhân.
2. **Nguyên tắc quản lý khóa bí mật tách biệt (*Secret Separation*):** Toàn bộ thông tin xác thực nhạy cảm (khóa truy cập cơ sở dữ liệu, khóa dịch vụ xác thực, khóa bí mật cổng thanh toán, khóa ký Webhook, khóa gửi thư điện tử) được tiêm vào tiến trình thông qua biến môi trường vận hành, tách biệt hoàn toàn khỏi mã nguồn và được giám sát liên tục bằng công cụ phát hiện rò rỉ bí mật trên kho lưu trữ.
3. **Nguyên tắc phân tách môi trường và kiểm soát lược đồ dữ liệu:** Môi trường kiểm thử tự động vận hành độc lập trên cơ sở dữ liệu bộ nhớ tạm; môi trường vận hành áp dụng cơ chế di trú lược đồ tuần tự có phiên bản và bật chế độ kiểm chứng lược đồ nghiêm ngặt khi khởi động nhằm ngăn thay đổi cấu trúc ngoài kiểm soát. Mọi cơ chế thanh toán mô phỏng đều bị khóa mặc định ở tầng máy chủ và loại bỏ khỏi giao diện người dùng.
4. **Nguyên tắc truy vết kiểm toán (*Accountability & Auditability*):** Mọi tác vụ quản trị có tác động cao (phân vai trò, hạn chế hoặc xóa tài khoản, phê duyệt/ẩn/xóa tin tuyển dụng, xét duyệt hồ sơ nhà tuyển dụng) đều được ghi nhận không sửa đổi vào kho nhật ký kiểm toán kèm định danh người thực hiện, loại hành động, đối tượng chịu tác động và dấu thời gian chuẩn hóa.
5. **Nguyên tắc bảo vệ dữ liệu nhạy cảm (*Data Minimization*):** Hệ thống không lưu trữ thông tin thẻ thanh toán; các trường thông tin xác thực nhạy cảm như chuỗi băm mật khẩu bị loại bỏ hoàn toàn khỏi dữ liệu tuần tự hóa trả về cho ứng dụng khách.

#### b. Mã hóa đường truyền (HTTPS / TLS 1.3) và Tiêu đề bảo mật HTTP

Mọi kênh truyền thông tin giữa trình duyệt người dùng, máy chủ ứng dụng và các dịch vụ đối tác đều được mã hóa tầng vận chuyển theo giao thức **HTTPS / TLS 1.3** (RFC 8446) [3] nhằm ngăn chặn tấn công nghe lén (*eavesdropping*) và tấn công xen giữa (*Man-in-the-Middle*):

- **Tầng khách – máy chủ:** Lớp biên phân phối nội dung và reverse proxy tự động chấm dứt kết nối TLS 1.3 và chuyển hướng bắt buộc toàn bộ truy cập HTTP sang HTTPS.
- **Tầng máy chủ – dịch vụ bên ngoài:** Các giao tiếp tới hệ thống định danh, cổng thanh toán trực tuyến và dịch vụ thư điện tử đều sử dụng kênh HTTPS mã hóa đầu cuối; giao thức gửi thư SMTP kích hoạt bắt buộc cơ chế nâng cấp mã hóa đường truyền STARTTLS.
- **Chuẩn hóa tiêu đề bảo mật phản hồi HTTP (*HTTP Security Response Headers*):** Thực hiện đồng bộ ở cả tầng ứng dụng khách và máy chủ API theo khuyến nghị của dự án OWASP Secure Headers [4], được tổng hợp tại **Bảng 5.1**.

*Bảng 5.1: Chính sách tiêu đề bảo mật HTTP áp dụng đồng bộ trên hệ thống InternHiring*

| Tiêu đề bảo mật | Chính sách tầng Máy chủ API | Chính sách tầng Ứng dụng Khách | Cơ chế bảo vệ |
|---|---|---|---|
| `Strict-Transport-Security` | `max-age=31536000; includeSubDomains` | `max-age=31536000; includeSubDomains; preload` | Buộc trình duyệt chỉ giao tiếp qua HTTPS trong 365 ngày, phòng chống hạ cấp giao thức (*SSL Stripping*) [4]. |
| `Content-Security-Policy` | `default-src 'none'; frame-ancestors 'none'` | Chỉ cấp phép nguồn tin cậy cho kịch bản, kết nối API và khung nhúng thanh toán/bản đồ; cấm `object-src` và `frame-ancestors` | Giới hạn nguồn thực thi mã kịch bản và nhúng khung, giảm thiểu XSS và Clickjacking [4]. |
| `X-Content-Type-Options` | `nosniff` | `nosniff` | Tắt cơ chế tự đoán định dạng MIME của trình duyệt, ngăn biến đổi phản hồi JSON thành HTML thực thi được [4]. |
| `X-Frame-Options` | `DENY` | `DENY` | Cấm tuyệt đối việc nhúng giao diện vào `<iframe>` của tên miền ngoài [4]. |
| `Referrer-Policy` | `strict-origin-when-cross-origin` | `strict-origin-when-cross-origin` | Ngăn rò rỉ tham số truy vấn nhạy cảm trên URL khi chuyển hướng sang trang ngoài. |
| `Permissions-Policy` | `geolocation=(), microphone=(), camera=()` | `camera=(), microphone=(), geolocation=()` | Khóa mặc định quyền truy cập phần cứng và định vị không cần thiết. |

#### c. Bảo mật hạ tầng và Quy trình sao lưu – phục hồi dữ liệu

Hệ thống triển khai theo mô hình kiến trúc tách lớp gồm 3 thành phần độc lập: tầng phân phối giao diện tĩnh qua mạng CDN, tầng xử lý nghiệp vụ không trạng thái đóng gói trong container *non-root*, và tầng cơ sở dữ liệu quan hệ quản trị có mã hóa đĩa lưu trữ AES-256.

Để bảo đảm tính sẵn sàng và khả năng phục hồi sau sự cố, hệ thống thiết lập cơ chế sao lưu 2 lớp kèm quy trình khôi phục thảm họa (*Disaster Recovery*):

- **Sao lưu định kỳ:** Kết hợp bản sao lưu tự động hàng ngày ở cấp nền tảng cơ sở dữ liệu quản trị với bản sao lưu logic nén định dạng nhị phân độc lập lưu trữ ngoài cụm.
- **Quy trình phục hồi 4 bước:** (1) Đưa dịch vụ về trạng thái bảo trì tạm ngưng ghi; (2) Khôi phục cơ sở dữ liệu từ bản sao lưu toàn vẹn gần nhất; (3) Kiểm tra tính nhất quán lịch sử phiên bản lược đồ và đối soát các giao dịch thanh toán phát sinh sau thời điểm sao lưu với cổng thanh toán; (4) Mở lại lưu lượng và kiểm tra điểm giám sát sức khỏe hệ thống.
- **Chỉ tiêu phục hồi:** Mục tiêu điểm phục hồi **RPO** (*Recovery Point Objective*) tối đa 24 giờ đối với bản sao lưu ngày (có thể rút xuống dưới 5 phút khi kích hoạt *Point-in-Time Recovery*) và mục tiêu thời gian phục hồi **RTO** (*Recovery Time Objective*) dưới 60 phút.

---

### 5.1.2. Xác thực người dùng và Kiểm soát truy cập (AuthN & AuthZ)

#### a. Cơ chế xác thực người dùng (Authentication)

Luồng xác thực được thiết kế tuân thủ hướng dẫn quản trị định danh số **NIST SP 800-63B** [5] và chuẩn quản lý phiên không trạng thái:

1. **Băm mật khẩu một chiều (BCrypt):** Mật khẩu người dùng không bao giờ được lưu dưới dạng rõ. Tầng định danh thực hiện băm mật khẩu bằng thuật toán **BCrypt** kèm chuỗi muối (*salt*) ngẫu nhiên sinh riêng cho từng tài khoản nhằm chống tấn công bảng cầu vồng (*rainbow table*) và làm chậm tấn công vét cạn phần cứng [5], [6].
2. **Xác thực qua mã dùng một lần (Email OTP):** Các thao tác tạo lập tài khoản và khôi phục mật khẩu bắt buộc xác minh quyền sở hữu địa chỉ thư điện tử thông qua mã **OTP** gửi trực tiếp về hộp thư. Hiệu lực và thời gian tồn tại của mã OTP được kiểm chứng nghiêm ngặt tại máy chủ định danh; phía giao diện đồng bộ bộ đếm ngược 60 giây để hướng dẫn thao tác người dùng.
3. **Phiên làm việc không trạng thái bằng JWT và bảo vệ bộ nhớ đệm:** Sau khi đăng nhập thành công, ứng dụng khách truyền mã định danh **JWT** qua tiêu đề `Authorization: Bearer`. Máy chủ ứng dụng xác thực tính hợp lệ của token trực tiếp với máy chủ định danh và chỉ ánh xạ người dùng dựa trên mã định danh duy nhất (UUID). Việc liên kết tài khoản theo địa chỉ thư điện tử chỉ được thực thi khi trạng thái xác minh email đã được xác nhận, loại bỏ nguy cơ chiếm quyền tài khoản bằng email chưa xác thực. Nhằm hạn chế rủi ro lộ lọt phiên nếu xảy ra sự cố trích xuất bộ nhớ (*heap dump*), khóa lưu đệm phiên ngắn hạn (thời gian sống 45 giây, giới hạn tối đa 1.000 mục) được **băm một chiều bằng SHA-256** thay vì lưu chuỗi JWT nguyên bản. Ngoài ra, mọi tài khoản đang ở trạng thái bị quản trị viên hạn chế đều bị chặn ngay tại lớp lọc xác thực với mã **HTTP 403 Forbidden**.

#### b. Mô hình kiểm soát truy cập theo vai trò (RBAC Matrix)

Hệ thống triển khai mô hình phân quyền dựa trên vai trò **RBAC** (*Role-Based Access Control*, chuẩn NIST/ANSI INCITS 359 [7]) theo cơ chế bảo vệ hai lớp: lớp kiểm soát truy cập phía máy chủ là nguồn quyết định duy nhất ở cả mức định tuyến và mức phương thức nghiệp vụ, kết hợp kiểm tra quyền sở hữu bản ghi (*ownership verification*) để phòng chống truy cập chéo đối tượng (*IDOR*); lớp giao diện chỉ đóng vai trò ẩn/chuyển hướng nhằm tối ưu trải nghiệm người dùng. Ma trận phân quyền tổng thể của 5 nhóm chủ thể được trình bày trong **Bảng 5.2**.

*Bảng 5.2: Ma trận kiểm soát truy cập theo vai trò (RBAC Matrix) của hệ thống InternHiring*

| Nhóm chức năng nghiệp vụ | Khách vãng lai | Ứng viên (CANDIDATE) | Nhà tuyển dụng (RECRUITER) | Kiểm duyệt viên (MODERATOR) | Quản trị viên (ADMIN) |
|---|:---:|:---:|:---:|:---:|:---:|
| Tra cứu việc làm công khai, hồ sơ công ty, danh mục, bảng giá gói | Đọc | Đọc | Đọc | Đọc | Đọc |
| Xem và cập nhật hồ sơ cá nhân, thông báo cá nhân | Không | Chính chủ | Chính chủ | Chính chủ | Chính chủ |
| Quản lý CV, ứng tuyển việc làm, lưu việc làm yêu thích | Không | Chính chủ | Không | Không | Không |
| Nộp hồ sơ xác minh trở thành Nhà tuyển dụng | Không | Tạo / Xem chính chủ | Không | Không | Không |
| Đăng, sửa, ẩn/hiện, khôi phục tin tuyển dụng và duyệt hồ sơ ứng viên | Không | Không | Chính chủ | Không | Không |
| Kiểm duyệt nội dung tin tuyển dụng và xét duyệt hồ sơ doanh nghiệp | Không | Không | Không | Toàn quyền duyệt | Toàn quyền duyệt |
| Quản trị người dùng, cấp/thu hồi vai trò, xem nhật ký kiểm toán, cấu hình hệ thống | Không | Không | Không | Không | Toàn quyền |
| Khởi tạo đơn hàng, thanh toán, hủy đơn và xem lịch sử gói thành viên | Không | Chính chủ | Chính chủ | Chính chủ | Chính chủ |
| Tiếp nhận sự kiện thông báo thanh toán từ cổng thanh toán (Webhook) | Xác thực chữ ký điện tử HMAC-SHA256 | — | — | — | — |

---

### 5.1.3. Bảo mật ứng dụng web, Dữ liệu (OWASP) và Kết quả thực nghiệm

#### a. Thiết kế cơ chế phòng vệ theo OWASP Top 10

Dựa trên phân loại 10 nhóm rủi ro bảo mật ứng dụng web trọng yếu nhất của **OWASP Top 10:2021** [2], hệ thống triển khai đồng bộ 4 tuyến phòng thủ cốt lõi:

1. **Phòng chống SQL Injection (A03:2021 – Injection):** Mọi thao tác truy vấn cơ sở dữ liệu đều sử dụng cơ chế truy vấn tham số hóa (*Parameterized Queries*) thông qua tầng ánh xạ đối tượng–quan hệ, tuyệt đối không nối chuỗi dữ liệu đầu vào vào câu lệnh SQL. Các tham số định danh số nguyên được ràng buộc ép kiểu chặt ngay tại tầng tiếp nhận yêu cầu; các tham số phân trang được giới hạn biên an toàn (kích thước trang không vượt quá 100 bản ghi) nhằm tránh cạn kiệt bộ nhớ. Mọi lỗi sai kiểu dữ liệu đều được xử lý tập trung trả về mã **HTTP 400 Bad Request** với thông điệp trung tính, không tiết lộ cấu trúc cơ sở dữ liệu hay dấu vết ngoại lệ.
2. **Phòng chống Cross-Site Scripting – XSS (A03:2021 – Injection):** Ở tầng hiển thị, framework giao diện thực hiện mã hóa thực thể HTML tự động cho toàn bộ dữ liệu xuất ra DOM và không chèn HTML thô từ dữ liệu người dùng. Các đường dẫn nhúng bản đồ và hình ảnh bên ngoài phải vượt qua bộ kiểm duyệt danh sách trắng giao thức và tên miền. Ở tầng máy chủ, nội dung thư điện tử đều được mã hóa ký tự đặc biệt HTML trước khi kết xuất, mọi đường dẫn chuyển hướng mang giao thức nguy hiểm như `javascript:` đều bị từ chối, kết hợp đồng thời tiêu đề `Content-Security-Policy` và `X-Content-Type-Options: nosniff` [4].
3. **Phòng chống Cross-Site Request Forgery – CSRF (A01:2021 – Broken Access Control):** Do hệ thống áp dụng kiến trúc REST API không trạng thái và xác thực hoàn toàn qua tiêu đề `Authorization: Bearer <JWT>` (không lưu thông tin phiên trong Cookie tự động gửi kèm của trình duyệt), bề mặt tấn công CSRF truyền thống bị loại bỏ về mặt kiến trúc theo khuyến nghị của OWASP CSRF Prevention Cheat Sheet [8]. Để tăng cường phòng vệ theo chiều sâu, máy chủ đồng thời áp dụng chính sách chia sẻ tài nguyên khác nguồn (**CORS**) theo danh sách trắng tên miền tin cậy và chặn nhúng khung (`X-Frame-Options: DENY`, `frame-ancestors 'none'`).
4. **Giới hạn tốc độ truy cập (*Rate Limiting*) chống vét cạn và tràn lưu lượng (A04/A07:2021):** Lớp lọc giới hạn tần suất được đặt ở vị trí đầu tiên trước cả tầng xác thực nhằm cắt giảm tải sớm. Hệ thống sử dụng bộ đếm theo cửa sổ thời gian 60 giây phân tách theo địa chỉ IP nguồn và phân tầng thành 3 ngưỡng độc lập: nhóm xác thực tối đa **30 yêu cầu/phút**, nhóm giao dịch thanh toán tối đa **20 yêu cầu/phút**, và nhóm API nghiệp vụ chung tối đa **120 yêu cầu/phút**; miễn trừ các điểm giám sát sức khỏe hệ thống và Webhook đã được bảo vệ bằng chữ ký mật mã. Cấu trúc đếm sử dụng cơ chế khóa đồng bộ hóa đa luồng (*thread-safe*) kèm giới hạn dung lượng bảng đệm tối đa 10.000 mục để chống tấn công làm tràn bộ nhớ. Khi vượt ngưỡng, máy chủ từ chối ngay bằng **HTTP 429 Too Many Requests** cùng các tiêu đề chuẩn `Retry-After`, `X-RateLimit-Limit` và `X-RateLimit-Remaining`.

#### b. Thiết kế thực nghiệm và Đánh giá định lượng

Để kiểm chứng hiệu lực thực tế của các cơ chế phòng vệ trên, nhóm nghiên cứu tiến hành hai nhóm thực nghiệm: **(i) Kiểm thử tự động hóa mức đơn vị và tích hợp** gồm **49 ca kiểm thử** chạy độc lập trên môi trường thử nghiệm; và **(ii) Kiểm thử tấn công mô phỏng trực tiếp (*Active Security Testing*)** nhắm vào hệ thống đang vận hành thực tế (máy chủ ứng dụng, ứng dụng khách trên trình duyệt và một trang web giả mạo đặt tại nguồn mạng khác để mô phỏng kẻ tấn công).

Chi tiết 12 kịch bản kiểm thử trọng điểm, hành vi tấn công, cơ chế đối phó của hệ thống và kết quả đo đạc định lượng được trình bày tại **Bảng 5.3**.

*Bảng 5.3: Thiết kế kịch bản thực nghiệm tấn công OWASP, cơ chế đối phó và kết quả đo định lượng*

| Mã kịch bản | Nhóm nguy cơ | Hành vi tấn công và dữ liệu đầu vào | Cơ chế đối phó của hệ thống | Kết quả đo thực nghiệm | Đánh giá |
|---|---|---|---|---|:---:|
| **TC-SEC-01** | SQLi cổ điển (Tautology & UNION) | Gửi chuỗi `' OR '1'='1` và `' UNION SELECT id, email, password FROM users--` vào tham số tìm kiếm địa điểm công ty. | Tham số hóa truy vấn coi toàn bộ chuỗi là hằng ký tự so khớp bình thường, không biên dịch thành mệnh đề SQL. | Trả về `HTTP 200`, tập kết quả rỗng `[]`, không trích xuất được dữ liệu ngoài phạm vi. | **Đạt** |
| **TC-SEC-02** | SQLi xếp chồng (*Stacked Query*) | Gửi lệnh phá hủy dữ liệu `'; DROP TABLE jobs;--` vào tham số tìm kiếm, sau đó truy vấn lại danh sách tin tuyển dụng. | Chuỗi bị vô hiệu hóa thành tham số dữ liệu; kết nối truy vấn không thực thi nhiều lệnh nối tiếp. | Yêu cầu trả `HTTP 200` (`[]`); truy vấn kiểm tra sau đó trả nguyên vẹn danh sách bản ghi hiện có. | **Đạt** |
| **TC-SEC-03** | Time-Based Blind SQLi | Gửi 3 biến thể payload chèn hàm trễ `pg_sleep(5)` của PostgreSQL (`OR pg_sleep`, stacked `SELECT pg_sleep`, `CASE WHEN`) và đo thời gian phản hồi thực tế. | Truy vấn tham số hóa ngăn thực thi hàm `pg_sleep(5)` tại bộ máy cơ sở dữ liệu. | Thời gian phản hồi đo được lần lượt là **209 ms, 208 ms, 208 ms** (trung bình 208,3 ms, thấp hơn ngưỡng trễ 5.000 ms tới 95,8%). | **Đạt** |
| **TC-SEC-04** | Boolean-Based Blind & Mã hóa lẩn tránh | So sánh phản hồi giữa `' AND 1=1--` với `' AND 1=2--`; thử payload mã hóa URL hai lần (`%2527...`), chèn chú thích `/**/` và dấu nháy đô-la PostgreSQL `$$`. | Bộ xử lý tham số không thay đổi ngữ nghĩa câu lệnh, không tạo kênh rò rỉ đúng/sai (*Boolean Oracle*). | Cả hai nhánh điều kiện và toàn bộ biến thể mã hóa đều trả phản hồi đồng nhất `[]`. | **Đạt** |
| **TC-SEC-05** | Fuzzing biên kiểu dữ liệu & tràn số | Gửi `1 OR 1=1` và số vượt giới hạn 64-bit vào định danh việc làm; gửi tham số phân trang âm và cực lớn (`page=-999999&size=9999999`). | Ràng buộc kiểu dữ liệu từ chối sớm bằng mã `400`; tầng phân trang tự kẹp biên kích thước tối đa 100 bản ghi. | Tràn số và SQLi trên đường dẫn trả `HTTP 400`; phân trang tự kẹp về `X-Page-Size: 100`, không phát sinh `HTTP 500`. | **Đạt** |
| **TC-SEC-06** | Reflected XSS trên API & Trình duyệt | Chèn `<script>alert('XSS')</script>` và `<img src=x onerror=...>` vào API tìm kiếm và trực tiếp trên thanh địa chỉ trình duyệt (`/jobs?keyword=...`). | API trả `application/json` kèm `X-Content-Type-Options: nosniff` và CSP; giao diện tự mã hóa HTML đầu ra. | Không có hộp thoại JavaScript nào thực thi; trình duyệt hiển thị chuỗi payload thành văn bản thuần (xem **Hình 5.1**). | **Đạt** |
| **TC-SEC-07** | XSS qua đường dẫn `javascript:` & Open Redirect | Gửi đường dẫn độc hại `javascript:alert(1)`, `https://evil.example/phish` và giả mạo phần thông tin người dùng `@` trong URL chuyển hướng sau thanh toán. | Bộ kiểm duyệt URL từ chối mọi giao thức ngoài `http/https`, cấm phần tử `@`/fragment và đối chiếu nguồn theo danh sách trắng CORS. | Toàn bộ 5 biến thể URL độc hại đều bị từ chối ở tầng kiểm tra đầu vào (trả lỗi `400`). | **Đạt** |
| **TC-SEC-08** | CSRF khác nguồn (*Cross-Origin*) | Từ một trang web giả mạo đặt tại nguồn khác (`127.0.0.1:9999`), thử gửi yêu cầu tạo đơn hàng bằng cả hai kỹ thuật: biểu mẫu POST trong `<iframe>` ẩn và `fetch` kèm cookie phiên. | Chính sách CORS từ chối nguồn lạ ở bước tiền kiểm `OPTIONS` (`HTTP 403`); biểu mẫu không mang `Bearer JWT` bị từ chối `HTTP 403` và bị CSP `frame-ancestors 'none'` chặn hiển thị. | Cả yêu cầu tiền kiểm CORS lẫn POST kèm cookie giả mạo đều bị chặn `HTTP 403`; trình duyệt báo lỗi `TypeError: Failed to fetch`. | **Đạt** |
| **TC-SEC-09** | Giả mạo JWT (`alg: none`) & Leo thang đặc quyền | Tạo JWT giả với thuật toán `alg: none` và chữ ký HS256 giả mạo vai trò `ADMIN`; thử gọi 6 nhóm tài nguyên quản trị, kiểm duyệt và thanh toán giả lập; gửi chuỗi Bearer rác dài 4 KB. | Tầng lọc xác thực chỉ tin cậy kết quả xác minh từ máy chủ định danh; kiểm soát phân quyền RBAC chặn truy cập trái vai trò. | Token `alg: none` và chuỗi rác 4 KB bị từ chối gọn bằng `HTTP 401`; toàn bộ 6 tuyến tài nguyên quản trị trả `HTTP 403`. | **Đạt** |
| **TC-SEC-10** | Rate Limiting tuần tự | Gửi liên tiếp 24 yêu cầu trong cùng 1 phút từ một địa chỉ IP tới nhóm tài nguyên thanh toán (ngưỡng cấu hình 20 yêu cầu/phút). | Bộ đếm cửa sổ cố định trừ dần hạn mức `X-RateLimit-Remaining` từ 19 về 0 và kích hoạt chặn từ yêu cầu vượt ngưỡng. | Yêu cầu #01–#20 qua bộ lọc; từ yêu cầu **#21–#24** bị chặn bằng **HTTP 429** kèm `Retry-After: 60s`. | **Đạt** |
| **TC-SEC-11** | Tấn công đồng thời (*Race Condition Burst*) | Khởi chạy đồng thời **30 luồng song song** từ cùng một IP vào nhóm tài nguyên có ngưỡng 20 yêu cầu/phút, sau đó gọi thử API công khai và điểm giám sát sức khỏe. | Đồng bộ hóa khóa cấp đối tượng đếm bảo đảm tính nguyên tử khi cộng bộ đếm; tách biệt bộ đếm theo tầng tài nguyên và miễn trừ điểm giám sát. | Chính xác tuyệt đối **20 yêu cầu** qua bộ lọc, **10 yêu cầu** bị chặn `HTTP 429`, **0 yêu cầu lọt**; API công khai và `/api/health` vẫn trả `HTTP 200` (xem **Hình 5.2**). | **Đạt** |
| **TC-SEC-12** | Dò quét đường dẫn (*Path Traversal*) | Gửi yêu cầu dò tệp nhạy cảm (`/..%2f..%2fetc%2fpasswd`, `/.env`, `/actuator/env`, `/h2-console`). | Tầng định tuyến chuẩn hóa URL, không mở lộ bảng điều khiển quản trị hay tệp cấu hình ra công khai. | Toàn bộ 5 yêu cầu dò quét bị từ chối với mã `HTTP 400` hoặc `HTTP 403`. | **Đạt** |

![Hình 5.1: Kết quả thực nghiệm kiểm thử Reflected XSS trên trình duyệt — chuỗi mã độc được mã hóa thành văn bản an toàn, không thực thi kịch bản](images/fig_5_1_xss_neutralized.png)
*Hình 5.1: Minh chứng thực nghiệm trên trình duyệt cho kịch bản TC-SEC-06 — tham số `<script>alert('XSS')</script>` bị vô hiệu hóa hoàn toàn dưới dạng văn bản thuần.*

![Hình 5.2: Kết quả đo thực nghiệm định lượng chống Time-Based Blind SQLi (trái) và kiểm thử tải đồng thời 30 luồng Rate Limiting (phải)](images/fig_5_2_experimental_metrics.png)
*Hình 5.2: Kết quả đo thực nghiệm định lượng đối với kịch bản TC-SEC-03 (trái: độ trễ trung bình 208,3 ms so với ngưỡng khai thác 5.000 ms) và kịch bản TC-SEC-11 (phải: tỷ lệ phân tách chính xác 20 cho qua / 10 bị chặn HTTP 429 / 0 lọt dưới tải 30 luồng song song).*

Tổng hợp kết quả thực nghiệm cho thấy **100% kịch bản kiểm thử (49/49 ca kiểm thử tự động và 12/12 nhóm kịch bản tấn công trực tiếp)** đều đạt yêu cầu, không phát sinh lỗi máy chủ nội bộ không kiểm soát và không xảy ra tình trạng rò rỉ dữ liệu hay sai lệch bộ đếm dưới tải đồng thời.

---

## 5.2. Giải pháp thanh toán trực tuyến và Bảo mật giao dịch (L.O.3.3)

### 5.2.1. So sánh và lựa chọn phương thức thanh toán trực tuyến

Nền tảng InternHiring thương mại hóa dịch vụ thông qua hai gói thành viên định kỳ trả một lần: **Gói Tháng** (99.000 VND / 30 ngày) và **Gói Năm** (990.000 VND / 365 ngày, tiết kiệm 17% so với trả theo tháng). Nhằm lựa chọn phương án thanh toán trực tuyến đáp ứng đồng thời tính thực thi, mức độ an toàn chuẩn quốc tế và chi phí tuân thủ phù hợp với quy mô dự án, nhóm nghiên cứu tiến hành phân tích đa tiêu chí 4 cổng thanh toán phổ biến như trình bày trong **Bảng 5.4**.

*Bảng 5.4: So sánh đa tiêu chí các giải pháp cổng thanh toán trực tuyến*

| Tiêu chí so sánh | Stripe Checkout (Lựa chọn) [9] | VNPAY [10] | MoMo Business [11] | PayOS (VietQR) [12] |
|---|---|---|---|---|
| **Phương thức thanh toán** | Thẻ quốc tế (Visa, Mastercard, JCB, AMEX), Apple Pay, Google Pay | Thẻ ATM nội địa NAPAS, VNPAY-QR, thẻ quốc tế | Ví điện tử MoMo, QR | Chuyển khoản ngân hàng qua mã VietQR 24/7 |
| **Quy trình đăng ký môi trường thử nghiệm** | Đăng ký trực tuyến tự động trong vài phút, cấp sẵn khóa Sandbox và bộ công cụ CLI mô phỏng Webhook | Yêu cầu đăng ký hồ sơ merchant và chờ xét duyệt cấp cấu hình thử nghiệm | Yêu cầu thông tin pháp nhân và quy trình thẩm định đối tác | Đăng ký nhanh gắn với tài khoản ngân hàng nội địa |
| **Cấu trúc chi phí tham khảo** | Khoảng 2,9% + 0,30 USD mỗi giao dịch thẻ quốc tế [9] | Khoảng 1,1% (nội địa) đến 2,5% (quốc tế) [10] | Khoảng 1,5% – 2,5% tùy lĩnh vực [11] | Khoảng 0% – 0,5% hoặc gói thuê bao định kỳ [12] |
| **Tiêu chuẩn bảo mật** | **PCI-DSS v4.0 Level 1**, 3D Secure 2 (SCA), hệ thống chấm điểm gian lận Radar, chữ ký Webhook HMAC-SHA256 [9], [13] | PCI-DSS, 3D Secure, mã kiểm chứng HMAC-SHA512 | PCI-DSS, chữ ký điện tử HMAC-SHA256 | OAuth2 kết hợp chữ ký HMAC-SHA256 |
| **Phạm vi tuân thủ PCI-DSS** | Mức tối giản nhất (**SAQ A**) khi dùng trang thanh toán lưu trữ tại cổng (*Hosted Checkout*) [13] | Tương đương SAQ A khi dùng luồng chuyển hướng | Không xử lý trực tiếp dữ liệu thẻ | Không liên quan thẻ tín dụng |
| **Ưu điểm chính** | Tài liệu kỹ thuật chuẩn hóa toàn cầu, hỗ trợ đơn vị tiền tệ `VND`, xác thực 3DS2 tự động, dễ kiểm chứng luồng Webhook bất đồng bộ | Độ phủ ngân hàng nội địa Việt Nam rất cao | Phổ biến với nhóm người dùng trẻ/sinh viên tại Việt Nam | Không bị giữ dòng tiền, hạch toán nhanh |
| **Hạn chế chính** | Chưa hỗ trợ trực tiếp thẻ ATM nội địa NAPAS; yêu cầu pháp nhân quốc tế khi vận hành thương mại chính thức tại Việt Nam | Thời gian xét duyệt tài khoản và quy trình tích hợp phức tạp hơn | Phụ thuộc hệ sinh thái ví MoMo | Thiếu cơ chế bảo vệ người mua chuẩn thẻ quốc tế và 3DS |

**Cơ sở khoa học cho quyết định lựa chọn:** Hệ thống lựa chọn tích hợp **Stripe Checkout theo mô hình Hosted Payment Page** làm phương thức thanh toán chính thức duy nhất. Với kiến trúc này, toàn bộ quá trình nhập số thẻ (PAN), ngày hết hạn, mã CVV và xác thực 3D Secure 2 diễn ra trực tiếp trên hạ tầng đạt chuẩn **PCI-DSS v4.0 Level 1** của Stripe [13]. Máy chủ InternHiring không bao giờ tiếp nhận, truyền tải hay lưu trữ dữ liệu chủ thẻ, qua đó thu hẹp phạm vi tuân thủ an ninh thẻ xuống mức thấp nhất là **SAQ A** (*Self-Assessment Questionnaire A*) và giảm thiểu tối đa rủi ro pháp lý cũng như nguy cơ rò rỉ dữ liệu tài chính.

---

### 5.2.2. Phân tích mô hình rủi ro, gian lận thanh toán và phương án dự phòng

Trong thương mại điện tử, tầng thanh toán là mục tiêu có động cơ tài chính trực tiếp cao nhất. **Bảng 5.5** hệ thống hóa 7 nhóm rủi ro gian lận và sự cố vận hành cùng các biện pháp phòng ngừa ở mức thiết kế và phương án dự phòng đã áp dụng trên InternHiring.

*Bảng 5.5: Phân tích rủi ro gian lận thanh toán, cơ chế phòng vệ kỹ thuật và phương án dự phòng*

| Nhóm rủi ro / Kịch bản gian lận | Hậu quả nếu không kiểm soát | Cơ chế phòng vệ đã triển khai | Phương án dự phòng vận hành |
|---|---|---|---|
| **1. Giả mạo thông báo thanh toán (Webhook Forgery)** | Kẻ tấn công gửi gói tin giả báo "đã thanh toán" để kích hoạt gói miễn phí. | Áp dụng nguyên tắc đóng an toàn (*Fail-Closed*): bắt buộc cấu hình khóa bí mật Webhook và xác thực chữ ký điện tử **HMAC-SHA256** kèm ngưỡng chênh lệch dấu thời gian trong tiêu đề `Stripe-Signature` [9]. | Xoay vòng khóa ký Webhook định kỳ; thiết lập cảnh báo khi tần suất lỗi xác thực chữ ký tăng đột biến. |
| **2. Tấn công phát lại & tranh chấp đồng thời (Replay & Double Fulfillment)** | Sự kiện Webhook gửi lặp hoặc luồng xác minh từ trình duyệt chạy song song khiến cộng dồn thời hạn gói 2 lần. | Lưu trữ mã sự kiện duy nhất (*Idempotency Key*) trong bảng nhật ký sự kiện đã xử lý nhằm bỏ qua sự kiện trùng; sử dụng **khóa bi quan cấp dòng** (*Pessimistic Write Lock*) trên bản ghi đơn hàng khi kích hoạt gói. | Đối soát định kỳ tỷ lệ 1–1 giữa số đơn hàng hoàn tất và số gói thành viên được cấp phát. |
| **3. Can thiệp đơn giá / tráo đổi gói (Price Tampering)** | Khách hàng trả tiền gói Tháng (99.000 VND) nhưng sửa yêu cầu để nhận gói Năm (990.000 VND). | Đơn giá luôn được truy xuất trực tiếp từ cơ sở dữ liệu phía máy chủ; trước khi kích hoạt, máy chủ đối soát 3 chiều giữa cổng thanh toán và đơn hàng về **tổng số tiền**, **đơn vị tiền tệ** và **mã gói dịch vụ**. | Từ chối cấp quyền nếu phát hiện sai lệch, ghi nhận cảnh báo mức lỗi nghiêm trọng để quản trị viên kiểm tra. |
| **4. Chiếm đoạt phiên thanh toán của người khác (IDOR)** | Người dùng khác đánh cắp mã phiên thanh toán để kích hoạt gói cho tài khoản của mình. | Kiểm tra bắt buộc mã định danh chủ sở hữu đơn hàng trùng khớp với người dùng đang đăng nhập trước mọi thao tác xác minh hoặc hủy đơn; sai chủ sở hữu từ chối bằng `HTTP 403`. | Áp dụng giới hạn tốc độ 20 yêu cầu/phút cho toàn bộ phân hệ thanh toán. |
| **5. Chuyển hướng lừa đảo (*Open Redirect / Phishing*)** | Kẻ tấn công thay đổi đường dẫn quay về sau thanh toán sang trang giả mạo đánh cắp mật khẩu. | Kiểm duyệt chặt đường dẫn trả về theo giao thức hợp lệ (`http/https`), loại bỏ thông tin định danh chèn trong URL và chỉ chấp nhận tên miền nằm trong danh sách trắng tin cậy. | Tự động chuyển về đường dẫn mặc định do máy chủ định sẵn khi đầu vào thiếu hoặc không hợp lệ. |
| **6. Khai thác giao dịch mô phỏng trên môi trường thực** | Gọi giao diện mô phỏng thanh toán để tự đánh dấu đơn hàng hoàn tất. | Khóa mặc định chức năng mô phỏng thanh toán ở tầng máy chủ (`HTTP 403`) và loại bỏ hoàn toàn các phương thức giả lập khỏi giao diện khách. | Kiểm tra tự động biến cấu hình an toàn trước mỗi đợt phát hành. |
| **7. Đứt kết nối, phiên treo hoặc tranh chấp hoàn tiền (*Chargeback*)** | Người dùng đóng trình duyệt sau khi bị trừ tiền nhưng chưa nhận gói, hoặc phát sinh khiếu nại thẻ. | Áp dụng cơ chế xác nhận lai (**Hybrid Confirmation**): kênh Webhook bất đồng bộ tự động chốt đơn ngay cả khi người dùng tắt trình duyệt (cổng thanh toán tự gửi lại tối đa 72 giờ nếu máy chủ gián đoạn); đơn chờ quá 15 phút hoặc phiên Stripe quá 30 phút tự động chuyển sang trạng thái hết hạn nhờ tác vụ định kỳ mỗi phút. | Quản trị viên truy xuất toàn bộ lịch sử đơn hàng và mã giao dịch tham chiếu để đối soát trực tiếp trên bảng điều khiển cổng thanh toán nhằm hỗ trợ kích hoạt bù hoặc xử lý hoàn tiền/tranh chấp. |

---

## 5.3. Tích hợp thực tế cổng thanh toán trực tuyến (L.O.3.3)

### 5.3.1. Kiến trúc tích hợp và Sơ đồ tuần tự (Sequence Diagram)

Hệ thống tích hợp trực tiếp môi trường **Stripe Sandbox** theo kiến trúc **Xác nhận lai (*Hybrid Confirmation*)**, kết hợp song song giữa kênh thông báo máy chủ–máy chủ (*Webhook / IPN*) bảo đảm tính bền bỉ dữ liệu và kênh xác minh chủ động khi trình duyệt quay lại trang kết quả bảo đảm độ trễ hiển thị thấp.

#### a. Luồng tạo giao dịch, chuyển hướng và xác nhận thanh toán thành công

**Hình 5.3** mô tả chi tiết trình tự trao đổi thông điệp giữa 4 thành phần kiến trúc trong kịch bản giao dịch thành công, từ bước khởi tạo đơn hàng giữ chỗ đến bước xác thực chữ ký điện tử HMAC-SHA256 và cập nhật trạng thái gói thành viên.

![Hình 5.3: Sơ đồ tuần tự tích hợp cổng thanh toán trực tuyến Stripe Checkout — Luồng giao dịch thành công](images/fig_5_3_sequence_payment_success.png)
*Hình 5.3: Sơ đồ tuần tự UML 2.5 kiến trúc tích hợp cổng thanh toán trực tuyến InternHiring – Stripe Sandbox đối với luồng giao dịch thành công.*

Phân tích cơ chế bảo vệ ở từng pha chính trong sơ đồ **Hình 5.3**:
- **Pha khởi tạo đơn hàng (Bước 1–4):** Máy chủ xác thực Bearer JWT, truy vấn đơn giá chuẩn từ bảng gói dịch vụ và tạo đơn hàng trạng thái `PENDING` có thời hạn giữ chỗ 15 phút. Nếu người dùng đổi sang gói khác khi đang có đơn chờ, hệ thống tự động hết hạn đơn cũ và tạo đơn mới nhằm ngăn chặn sai lệch giá.
- **Pha khởi tạo phiên cổng thanh toán (Bước 5–9):** Máy chủ kiểm duyệt đường dẫn trả về chống *Open Redirect*, sau đó gọi API tạo phiên thanh toán ở ngoài giao dịch cơ sở dữ liệu nhằm không chiếm giữ kết nối CSDL trong lúc chờ mạng. Phiên được gắn mã tham chiếu đơn hàng, siêu dữ liệu đối soát (`orderCode`, `userId`, `planId`) cho cả đối tượng phiên và đối tượng thanh toán con, với thời gian sống giới hạn 30 phút.
- **Pha xác nhận bất đồng bộ Webhook (Bước 10a–14a):** Khi thanh toán hoàn tất, Stripe gửi sự kiện `checkout.session.completed` kèm chữ ký `Stripe-Signature`. Máy chủ tính toán lại mã xác thực HMAC-SHA256 từ khóa bí mật và payload nguyên bản; sau khi xác thực hợp lệ, hệ thống ghi nhận `event_id` vào bảng chống phát lại, khóa bi quan bản ghi đơn hàng, đối soát khớp 3 tham số (`amount`, `currency`, `planId`), rồi cập nhật đơn sang `COMPLETED` và kích hoạt thời hạn thành viên (tự động cộng dồn ngày nếu người dùng đang còn hạn gói cũ).
- **Pha đồng bộ giao diện (Bước 10b–14b):** Khi trình duyệt quay lại trang kết quả kèm `session_id`, máy chủ truy vấn lại trạng thái trực tiếp từ Stripe, kiểm tra quyền sở hữu đơn hàng chống IDOR và đồng bộ kết quả hiển thị biên lai điện tử cho người dùng.

#### b. Luồng xử lý các kịch bản ngoại lệ (Thất bại, Hủy bỏ và Hết hạn)

Nhằm bảo đảm vòng đời đơn hàng luôn nhất quán trong mọi tình huống không thành công, hệ thống cài đặt đầy đủ ba nhánh chuyển trạng thái ngoại lệ như thể hiện tại **Hình 5.4**:

![Hình 5.4: Sơ đồ tuần tự xử lý các luồng ngoại lệ thanh toán — Thất bại, hủy bỏ và hết hạn phiên](images/fig_5_4_sequence_payment_exceptions.png)
*Hình 5.4: Sơ đồ tuần tự UML 2.5 xử lý các luồng ngoại lệ (thẻ bị từ chối, người dùng chủ động hủy giao dịch và hết hạn phiên thanh toán).*

---

### 5.3.2. Minh chứng giao dịch thành công/thất bại và các luồng xử lý

Để khẳng định tính đúng đắn, tính toàn vẹn dữ liệu và khả năng chịu lỗi của kiến trúc thanh toán **InternHiring – Stripe Sandbox**, toàn bộ vòng đời giao dịch được thu thập minh chứng thực tế trực tiếp trên hệ thống đang vận hành kết hợp với bộ **10 kịch bản kiểm thử tự động mức nghiệp vụ** và **4 kịch bản giả mạo trực tuyến**.

#### a. Minh chứng luồng khởi tạo đơn hàng và chuyển hướng cổng thanh toán Stripe

Khi người dùng đã xác thực lựa chọn gói dịch vụ (ví dụ **Member Tháng — 99.000 ₫**), máy chủ khởi tạo một bản ghi đơn hàng giữ chỗ trạng thái `PENDING` với mã định danh duy nhất (như `ORD-1796645962411-B671A5`), đơn giá cố định lấy từ cơ sở dữ liệu phía máy chủ và bộ đếm ngược thời hạn thanh toán **15 phút** (**Hình 5.5**). Toàn bộ giao diện thanh toán chỉ cung cấp duy nhất kênh chuyển hướng chính thức qua cổng thanh toán **Stripe** (hỗ trợ Visa, Mastercard, JCB, AMEX), loại bỏ hoàn toàn các phương thức mô phỏng để đáp ứng chuẩn **PCI-DSS SAQ A** [13]; đồng thời cung cấp thao tác **Hủy đơn hàng này** cho phép người dùng chủ động giải phóng đơn chờ trước khi hết hạn.

![Hình 5.5: Minh chứng giao diện bước 02 — Khởi tạo đơn hàng giữ chỗ 15 phút và chuyển hướng thanh toán Stripe](images/fig_5_5_checkout_stripe_flow.png)
*Hình 5.5: Minh chứng thực tế bước 02 (Thanh toán) trên InternHiring — đơn hàng `ORD-1796645962411-B671A5` được giữ chỗ 15 phút với đơn giá phía máy chủ (99.000 ₫), nút chuyển hướng cổng Stripe và nút hủy đơn chủ động.*

#### b. Minh chứng giao dịch thành công và kích hoạt quyền lợi hội viên

Sau khi người dùng hoàn tất nhập thẻ kiểm thử trên trang thanh toán được lưu trữ của Stripe và quay trở lại hệ thống, kênh xác nhận lai (*Hybrid Confirmation*) đồng thời xác thực chữ ký Webhook **HMAC-SHA256** [9], đối soát 3 chiều (`amount`, `currency`, `planId`) và cập nhật trạng thái đơn sang `COMPLETED`. Ngay sau khi xác thực thành công, tài khoản được cấp phát huy hiệu **Member** trên toàn hệ thống, cập nhật thẻ trạng thái **Hội viên của bạn**, đánh dấu gói đang sử dụng và tự động **cộng dồn thời hạn hiệu lực** (30 ngày với gói Tháng hoặc 365 ngày với gói Năm) khi người dùng gia hạn sớm (**Hình 5.6**).

![Hình 5.6: Minh chứng trạng thái hội viên đã kích hoạt sau giao dịch thành công trên hệ thống InternHiring](images/fig_5_6_membership_activated.png)
*Hình 5.6: Minh chứng thực tế trạng thái tài khoản sau khi hoàn tất giao dịch Stripe thành công — huy hiệu Member hiển thị đồng bộ trên thanh điều hướng, thẻ Hội viên kích hoạt gói Member Năm và bảo toàn thời hạn cộng dồn.*

#### c. Minh chứng xử lý giao dịch thất bại, hủy bỏ, hết hạn và bảng đối soát các luồng kiểm thử

Toàn bộ các trạng thái chuyển đổi trong vòng đời đơn hàng được lưu vết minh bạch trong phân hệ **Lịch sử giao dịch** của người dùng (**Hình 5.7**). Số liệu ghi nhận trực tiếp trên tài khoản kiểm thử gồm **26 giao dịch** phản ánh đầy đủ các nhánh xử lý thực tế:
- **Luồng thành công (`Đã thanh toán` — `COMPLETED`):** Ghi nhận chính xác các đơn đã quyết toán qua Stripe (ví dụ `ORD-1794292008990-B4EEA4` — 990.000 ₫, `ORD-1794236695385-F86366` — 99.000 ₫, `ORD-1790785685890-ADFFD4`), gắn liền với bản ghi gói thành viên tương ứng.
- **Luồng hủy bỏ chủ động (`Đã hủy` — `CANCELLED`):** Khi người dùng nhấn *Hủy đơn hàng này* trên đơn `ORD-1796645962411-B671A5` (từ **Hình 5.5**), máy chủ kiểm tra quyền sở hữu tài khoản, chuyển trạng thái `PENDING -> CANCELLED`, không cấp quyền hội viên và cập nhật tức thời lên đầu bảng lịch sử.
- **Luồng quá hạn giữ chỗ (`Đã hết hạn` — `EXPIRED`):** Các đơn chờ vượt quá 15 phút hoặc có phiên Stripe hết hạn sau 30 phút (ví dụ `ORD-1794291778782-272C2F`, `ORD-1794291567590-BC1BAF`) được tác vụ định kỳ hoặc Webhook `checkout.session.expired` tự động khóa thanh toán và chuyển sang trạng thái `Đã hết hạn`.
- **Luồng giao dịch thất bại (`Thất bại` — `FAILED`):** Khi ngân hàng phát hành từ chối thẻ hoặc thanh toán bất đồng bộ không thành công, Webhook `payment_intent.payment_failed` và `checkout.session.async_payment_failed` chuyển đơn từ `PENDING -> FAILED`, lưu lý do từ chối và ngăn chặn tuyệt đối việc kích hoạt gói (chi tiết đo kiểm tại **TC-PAY-03**, **TC-PAY-04** và **TC-PAY-05** trong **Bảng 5.6**).

![Hình 5.7: Minh chứng bảng lịch sử giao dịch thực tế ghi nhận đồng thời các luồng Đã thanh toán, Đã hết hạn và Đã hủy](images/fig_5_7_order_history_lifecycle.png)
*Hình 5.7: Minh chứng thực tế bảng Lịch sử giao dịch trên InternHiring (26 giao dịch) thể hiện đối soát đồng thời các trạng thái `Đã thanh toán` (xanh), `Đã hết hạn` (vàng cam) và `Đã hủy` (đỏ, gồm đơn `ORD-1796645962411-B671A5` vừa hủy ở bước kiểm chứng).*

Bên cạnh minh chứng trực quan trên giao diện vận hành, **Bảng 5.6** tổng hợp đầy đủ kết quả kiểm thử tự động và thực nghiệm đối với cả 10 kịch bản giao dịch thành công, thất bại, ngoại lệ và tấn công gian lận thanh toán.

*Bảng 5.6: Ma trận kịch bản kiểm thử luồng giao dịch thành công/thất bại và phòng chống gian lận thanh toán*

| Mã kịch bản | Kịch bản kiểm thử và đầu vào | Chuyển đổi trạng thái & Cơ chế bảo vệ | Kết quả thực nghiệm | Đánh giá |
|---|---|---|---|:---:|
| **TC-PAY-01** | **Giao dịch thành công tức thời:** Tiếp nhận phiên thanh toán trạng thái `paid` với số tiền, tiền tệ (`VND`) và mã gói khớp đơn hàng. | `PENDING -> COMPLETED`; tạo mới bản ghi gói thành viên hiệu lực 30 hoặc 365 ngày; kích hoạt cờ thành viên cho tài khoản. | Đơn hàng hoàn tất chính xác; thời hạn gói được tính và lưu nhất quán. | **Đạt** |
| **TC-PAY-02** | **Giao dịch thành công bất đồng bộ:** Tiếp nhận Webhook `checkout.session.async_payment_succeeded` hợp lệ. | Ghi nhận `event_id` chống lặp; chuyển `PENDING -> COMPLETED` và kích hoạt quyền lợi. | Kích hoạt thành công đúng 1 lần duy nhất. | **Đạt** |
| **TC-PAY-03** | **Giao dịch thất bại do từ chối thẻ:** Tiếp nhận Webhook `payment_intent.payment_failed` kèm thông điệp từ chối từ ngân hàng phát hành. | `PENDING -> FAILED`; lưu mã giao dịch và lý do thất bại; tuyệt đối không kích hoạt gói thành viên. | Trạng thái chuyển `FAILED`, ghi nhận nguyên nhân lỗi, không phát sinh gói. | **Đạt** |
| **TC-PAY-04** | **Giao dịch thất bại bất đồng bộ:** Tiếp nhận Webhook `checkout.session.async_payment_failed`. | `PENDING -> FAILED`; đánh dấu thời điểm kết thúc giao dịch, không cấp quyền thành viên. | Trạng thái chuyển `FAILED`, không kích hoạt gói. | **Đạt** |
| **TC-PAY-05** | **Webhook thất bại đến muộn trên đơn đã hoàn tất:** Gửi sự kiện lỗi tới một đơn hàng vốn đã ở trạng thái `COMPLETED`. | Kiểm tra điều kiện chỉ cập nhật thất bại khi đơn còn ở trạng thái `PENDING`. | Đơn hàng giữ nguyên trạng thái `COMPLETED`, không bị hạ cấp sai lệch. | **Đạt** |
| **TC-PAY-06** | **Hết hạn phiên thanh toán:** Tiếp nhận Webhook `checkout.session.expired` (hoặc tác vụ định kỳ phát hiện đơn vượt quá 15 phút). | `PENDING -> EXPIRED`; khóa mọi nỗ lực thanh toán tiếp theo trên đơn đã quá hạn. | Trạng thái chuyển `EXPIRED`, từ chối cấp quyền. | **Đạt** |
| **TC-PAY-07** | **Tấn công phát lại (Replay Attack) & Cấp gói đồng thời:** Gửi lặp cùng một `event_id` và mô phỏng kích hoạt song song trên cùng đơn hàng. | Kiểm tra tồn tại `event_id` trong kho sự kiện đã xử lý; khóa bi quan cấp dòng ngăn thực thi song song. | Sự kiện trùng bị bỏ qua an toàn; chỉ tạo duy nhất 1 bản ghi gói thành viên. | **Đạt** |
| **TC-PAY-08** | **Giả mạo chữ ký Webhook (Không chữ ký / Sai HMAC / Dấu thời gian quá hạn):** Gửi trực tiếp 3 gói tin giả mạo sự kiện thanh toán thành công tới endpoint Webhook của máy chủ đang chạy. | Nguyên tắc *Fail-Closed* từ chối tuyệt đối khi thiếu khóa bí mật, sai chữ ký HMAC-SHA256 hoặc quá ngưỡng dung sai thời gian. | Cả 3 yêu cầu giả mạo đều bị máy chủ từ chối hoàn toàn; không có đơn hàng nào bị thay đổi trạng thái. | **Đạt** |
| **TC-PAY-09** | **Gian lận tráo đổi gói dịch vụ:** Phiên đã thanh toán 99.000 VND (Gói Tháng) nhưng gắn vào đơn hàng Gói Năm (990.000 VND). | Đối soát 3 chiều giữa tổng tiền, tiền tệ và mã gói từ cổng thanh toán với đơn hàng gốc trong cơ sở dữ liệu. | Ném ngoại lệ từ chối kích hoạt, ngăn chặn hoàn toàn thiệt hại tài chính. | **Đạt** |
| **TC-PAY-10** | **Khai thác thanh toán giả lập:** Gửi yêu cầu trực tiếp tới điểm cuối mô phỏng thanh toán khi hệ thống đang vận hành chuẩn. | Cờ vô hiệu hóa mặc định chặn ngay ở tầng nghiệp vụ và trả `HTTP 403 Forbidden`. | Bị từ chối bằng `HTTP 403`, không thể tự kích hoạt gói miễn phí. | **Đạt** |

---

### 5.3.3. Thảo luận, hạn chế hiện tại và hướng phát triển

Qua kết quả triển khai và thực nghiệm có thể khẳng định kiến trúc bảo mật và tích hợp thanh toán của **InternHiring** đã đáp ứng đầy đủ các tiêu chuẩn cốt lõi về an toàn thông tin (CIA, TLS 1.3, RBAC 2 lớp, phòng vệ OWASP Top 10) và an toàn giao dịch trực tuyến (PCI-DSS SAQ A, xác thực chữ ký HMAC-SHA256, chống phát lại và đồng bộ hóa giao dịch).

Tuy nhiên, từ góc độ nghiên cứu và mở rộng vận hành thực tế ở quy mô lớn, hệ thống vẫn còn ba hạn chế cần tiếp tục hoàn thiện ở các giai đoạn tiếp theo:

1. **Giới hạn tốc độ truy cập phân tán:** Bộ đếm Rate Limiting hiện lưu trữ trên bộ nhớ cục bộ của từng tiến trình máy chủ, phù hợp với mô hình triển khai đơn thể hiện tại. Khi mở rộng theo chiều ngang (*horizontal scaling*) sang nhiều máy chủ phía sau bộ cân bằng tải, cần chuyển kho trạng thái bộ đếm sang **Redis** dùng chung (sử dụng kịch bản nguyên tử Lua hoặc thuật toán Token Bucket phân tán).
2. **Mở rộng phương thức xác thực liên kết và thanh toán nội địa:** Hệ thống hiện hỗ trợ xác thực mật khẩu BCrypt kết hợp Email OTP và cổng thanh toán thẻ quốc tế Stripe. Khi thương mại hóa rộng rãi tại thị trường Việt Nam, cần bổ sung đăng nhập liên kết **OAuth 2.0 / OpenID Connect** (Google, GitHub) và tích hợp thêm cổng thanh toán nội địa hỗ trợ **VietQR / thẻ NAPAS** có đối soát tự động qua Webhook nhằm giảm chi phí giao dịch và nâng cao tỷ lệ chuyển đổi.
3. **Diễn tập phục hồi tự động và kiểm thử xâm nhập định kỳ:** Cần tích hợp công cụ quét lỗ hổng động tự động (*DAST* như OWASP ZAP) vào quy trình CI/CD và định kỳ tổ chức diễn tập phục hồi cơ sở dữ liệu để kiểm chứng thực tế chỉ tiêu RPO/RTO.

---

## TÀI LIỆU THAM KHẢO

[1] International Organization for Standardization, *ISO/IEC 27001:2022 — Information security, cybersecurity and privacy protection — Information security management systems — Requirements*, 2022. Truy cập tại: https://www.iso.org/standard/27001

[2] OWASP Foundation, *OWASP Top 10:2021 — The Ten Most Critical Web Application Security Risks*, 2021. Truy cập tại: https://owasp.org/Top10/

[3] E. Rescorla, *RFC 8446: The Transport Layer Security (TLS) Protocol Version 1.3*, Internet Engineering Task Force (IETF), 2018. Truy cập tại: https://datatracker.ietf.org/doc/html/rfc8446

[4] OWASP Foundation, *OWASP Secure Headers Project — HTTP Security Response Headers*, 2024. Truy cập tại: https://owasp.org/www-project-secure-headers/

[5] National Institute of Standards and Technology (NIST), *NIST Special Publication 800-63B: Digital Identity Guidelines — Authentication and Lifecycle Management*. Truy cập tại: https://pages.nist.gov/800-63-3/sp800-63b.html

[6] Supabase, *Supabase Auth Technical Documentation — Password Hashing, Email OTP & JWT Verification*. Truy cập tại: https://supabase.com/docs/guides/auth

[7] National Institute of Standards and Technology (NIST), *Role Based Access Control (RBAC) Standard — ANSI INCITS 359*. Truy cập tại: https://csrc.nist.gov/projects/role-based-access-control

[8] OWASP Foundation, *Cross-Site Request Forgery (CSRF) Prevention Cheat Sheet*. Truy cập tại: https://cheatsheetseries.owasp.org/cheatsheets/Cross-Site_Request_Forgery_Prevention_Cheat_Sheet.html

[9] Stripe, *Stripe Checkout Documentation, Pricing & Webhook Signature Verification*. Truy cập tại: https://docs.stripe.com/payments/checkout và https://docs.stripe.com/webhooks/signature

[10] VNPAY, *Tài liệu kỹ thuật tích hợp Cổng thanh toán VNPAY-QR và môi trường Sandbox*. Truy cập tại: https://sandbox.vnpayment.vn/apis/

[11] MoMo Business, *Tài liệu hướng dẫn tích hợp Cổng thanh toán trực tuyến MoMo*. Truy cập tại: https://developers.momo.vn/

[12] PayOS, *Tài liệu kỹ thuật tích hợp thanh toán chuyển khoản VietQR PayOS*. Truy cập tại: https://payos.vn/docs/

[13] PCI Security Standards Council, *Payment Card Industry Data Security Standard (PCI DSS) v4.0 & Self-Assessment Questionnaire A (SAQ A)*, 2022–2024. Truy cập tại: https://www.pcisecuritystandards.org/document_library/
