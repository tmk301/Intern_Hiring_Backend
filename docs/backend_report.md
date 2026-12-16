# BÁO CÁO KỸ THUẬT PHÁT TRIỂN HỆ THỐNG BACKEND
## DỰ ÁN: NỀN TẢNG KẾT NỐI TUYỂN DỤNG THỰC TẬP SINH (INTERNHIRING)

---

### THÔNG TIN CHUNG

- **Cơ sở đào tạo:** Trường Đại học Bách Khoa – ĐHQG TP.HCM (HCMUT)
- **Khoa:** Khoa học và Kỹ thuật Máy tính
- **Môn học:** Thực tập ngoài trường (CO3335) – Học kỳ 3, Năm học 2025–2026
- **Đơn vị thực tập:** Công ty TNHH F Foundation (Văn phòng MSC Center)
- **Cán bộ hướng dẫn chuyên môn trực tiếp:** Quách Thành Long
- **Cán bộ hỗ trợ hướng dẫn / giám sát của Khoa:** Mai Xuân Toàn
- **Sinh viên thực hiện (Backend Developer):** Trương Minh Khuê (MSSV: 2352633)
- **Sinh viên phối hợp (Frontend Developer):** Nguyễn Tăng Trung (MSSV: 2353249)
- **Repository Backend:** [github.com/tmk301/Intern_Hiring_Backend](https://github.com/tmk301/Intern_Hiring_Backend)
- **Repository Frontend:** [github.com/tmk301/Intern_Hiring](https://github.com/tmk301/Intern_Hiring)
- **Video Demo Sản phẩm:** [youtu.be/Y7ugRVv3HhU](https://youtu.be/Y7ugRVv3HhU)

---

## MỤC LỤC

- [I. GIỚI THIỆU VỀ DOANH NGHIỆP](#i-giới-thiệu-về-doanh-nghiệp)
- [II. GIỚI THIỆU ĐỀ TÀI DỰ ÁN](#ii-giới-thiệu-đề-tài-dự-án)
- [III. BÁO CÁO THỰC TẬP BACKEND CHI TIẾT](#iii-báo-cáo-thực-tập-backend-chi-tiết)
  - [1. Mục tiêu phát triển Backend](#1-mục-tiêu-phát-triển-backend)
  - [2. Tech Stack & Hạ tầng](#2-tech-stack--hạ-tầng)
  - [3. Lộ trình phát triển qua 8 tuần](#3-lộ-trình-phát-triển-qua-8-tuần)
    - [Tuần 1: Khảo sát hệ thống, thiết lập môi trường phát triển, hạ tầng Cloud (Render) và nghiên cứu kiến trúc](#tuần-1-khảo-sát-hệ-thống-thiết-lập-môi-trường-phát-triển-hạ-tầng-cloud-render-và-nghiên-cứu-kiến-trúc)
    - [Tuần 2: Xây dựng và hoàn thiện cấu trúc dữ liệu người dùng & cơ chế Soft Delete](#tuần-2-xây-dựng-và-hoàn-thiện-cấu-trúc-dữ-liệu-người-dùng--cơ-chế-soft-delete)
    - [Tuần 3: Tích hợp cơ chế mã xác thực JWT từ xa và bảo mật hệ thống (Spring Security + RBAC)](#tuần-3-tích-hợp-cơ-chế-mã-xác-thực-jwt-từ-xa-và-bảo-mật-hệ-thống-spring-security--rbac)
    - [Tuần 4: Phát triển các hàm xử lý hồ sơ cá nhân và phân hệ quản trị người dùng](#tuần-4-phát-triển-các-hàm-xử-lý-hồ-sơ-cá-nhân-và-phân-hệ-quản-trị-người-dùng)
    - [Tuần 5: Phát triển module tin tuyển dụng và quản lý vòng đời bài đăng](#tuần-5-phát-triển-module-tin-tuyển-dụng-và-quản-lý-vòng-đời-bài-đăng)
    - [Tuần 6: Phát triển module duyệt tin tuyển dụng và phân quyền kiểm duyệt](#tuần-6-phát-triển-module-duyệt-tin-tuyển-dụng-và-phân-quyền-kiểm-duyệt)
    - [Tuần 7: Phát triển module đăng ký nhà tuyển dụng động và danh mục dữ liệu](#tuần-7-phát-triển-module-đăng-ký-nhà-tuyển-dụng-động-và-danh-mục-dữ-liệu)
    - [Tuần 8: Kiểm thử toàn diện, rà soát bảo mật, tối ưu và hoàn thiện tài liệu](#tuần-8-kiểm-thử-toàn-diện-rà-soát-bảo-mật-tối-ưu-và-hoàn-thiện-tài-liệu)
  - [4. Tổng hợp các chức năng Backend đã hoàn thiện](#4-tổng-hợp-các-chức-năng-backend-đã-hoàn-thiện)
- [IV. TỔNG KẾT & CẢM NHẬN](#iv-tổng-kết--cảm-nhận)
  - [1. Kết quả đạt được sau kỳ thực tập](#1-kết-quả-đạt-được-sau-kỳ-thực-tập)
  - [2. Cảm nhận về doanh nghiệp](#2-cảm-nhận-về-doanh-nghiệp)
  - [3. Cảm nhận về kỳ thực tập](#3-cảm-nhận-về-kỳ-thực-tập)

---

## I. GIỚI THIỆU VỀ DOANH NGHIỆP

**Quỹ Tương Lai Việt Nam (F Foundation Vietnam – FFVN)** là tổ chức hoạt động với sứ mệnh đồng hành cùng thế hệ trẻ Việt Nam thông qua các chương trình giáo dục thực hành, khởi nghiệp sáng tạo và phát triển cộng đồng. FFVN tạo ra môi trường để sinh viên và thanh niên được học tập, trải nghiệm trong các dự án thực tế, từ đó nâng cao kỹ năng nghề nghiệp, tư duy đổi mới sáng tạo và tinh thần trách nhiệm với xã hội.

Bên cạnh việc triển khai các chương trình như *Học Kỳ Doanh Nghiệp*, *Vườn ươm Khởi nghiệp Sinh viên* và nhiều sáng kiến cộng đồng, FFVN còn kết nối doanh nghiệp, chuyên gia, mentor và các đối tác nhằm xây dựng hệ sinh thái hỗ trợ toàn diện cho người trẻ, góp phần phát triển nguồn nhân lực chất lượng cao cho Việt Nam.

---

## II. GIỚI THIỆU ĐỀ TÀI DỰ ÁN

Lấy cảm hứng từ các nền tảng nghề nghiệp hiện đại như LinkedIn và TopCV, dự án **InternHiring** được triển khai trong khuôn khổ hợp tác giữa **văn phòng MSC Center (thuộc F Foundation)** và sinh viên **Trường Đại học Bách Khoa TP.HCM (HCMUT)**. Dự án hướng tới mục tiêu tối ưu hóa trải nghiệm tìm kiếm và kết nối cơ hội thực tập, việc làm phù hợp cho sinh viên Việt Nam.

Hệ thống được phát triển theo mô hình ứng dụng web đa ngôn ngữ, phân tách độc lập giữa Frontend (React/TypeScript/Vite) và Backend (Spring Boot/PostgreSQL), cung cấp các phân hệ thiết yếu: xác thực người dùng, bảo mật phân quyền đa cấp, quản lý vòng đời tin tuyển dụng, quy trình xét duyệt hồ sơ doanh nghiệp có kiểm soát, hỗ trợ bộ lọc việc làm đa tiêu chí và lưu trữ nhật ký kiểm toán.

---

## III. BÁO CÁO THỰC TẬP BACKEND CHI TIẾT

### 1. Mục tiêu phát triển Backend

- **Xác thực và Phân quyền đa cấp (RBAC):** Kiểm soát nghiêm ngặt 4 vai trò chính: *Ứng viên (Candidate)*, *Nhà tuyển dụng (Recruiter)*, *Kiểm duyệt viên (Moderator)* và *Quản trị viên (Admin)*.
- **Đồng bộ dữ liệu định danh:** Kết hợp cơ chế xác thực phi trạng thái (Stateless JWT) từ Supabase Auth với cơ sở dữ liệu quan hệ nội bộ PostgreSQL qua dịch vụ `SupabaseUserSyncService`.
- **Quản lý vòng đời tin tuyển dụng:** Xây dựng quy trình khép kín: Đăng bài $\rightarrow$ Kiểm duyệt $\rightarrow$ Xuất bản $\rightarrow$ Ẩn/Hiện $\rightarrow$ Thùng rác $\rightarrow$ Khôi phục/Xóa vĩnh viễn.
- **Biểu mẫu đăng ký doanh nghiệp động:** Cho phép Quản trị viên tùy biến các trường thông tin đăng ký đối tác (`RecruiterFormField`) mà không cần thay đổi cấu trúc bảng cơ sở dữ liệu.
- **Quản lý danh mục & Nhật ký hệ thống:** Cung cấp danh mục dùng chung (địa điểm, loại hình công việc, cấp bậc) và ghi vết toàn bộ thao tác quản trị, kiểm duyệt nhạy cảm (`AuditLog`, `JobChangeLog`).

---

### 2. Tech Stack & Hạ tầng

- **Ngôn ngữ:** Java 25 (LTS)
- **Framework nền tảng:** Spring Boot 4.0.6 (Spring Web, Spring Data JPA, Spring Security, Jakarta Validation)
- **Cơ sở dữ liệu:** PostgreSQL (Lưu trữ quan hệ trên nền tảng Supabase Database)
- **Xác thực & Danh tính:** Supabase Auth + JWT Verification Service (JJWT)
- **Build tool:** Gradle Wrapper
- **Hạ tầng & Đóng gói:** Docker Container, Nền tảng Điện toán Đám mây Render (Cloud Deployment)
- **Thư viện bổ trợ:** Lombok, Jackson JSON Mapper, BCrypt Password Encoder

---

### 3. Lộ trình phát triển qua 8 tuần

```mermaid
gantt
    title Lộ trình Phát triển Backend InternHiring (8 Tuần)
    dateFormat  YYYY-MM-DD
    section Khởi tạo & Hạ tầng
    Tuần 1 - Phân tích kiến trúc, Dockerfile & Render Cloud :w1, 2026-06-22, 7d
    section Xác thực & Người dùng
    Tuần 2 - Thiết kế CSDL User, Soft Delete & DTO        :w2, 2026-06-29, 7d
    Tuần 3 - Tích hợp Supabase JWT, Spring Security & RBAC :w3, 2026-07-06, 7d
    Tuần 4 - Phân hệ Hồ sơ cá nhân & Quản trị User        :w4, 2026-07-13, 7d
    section Nghiệp vụ Tuyển dụng
    Tuần 5 - Module Tin tuyển dụng & Doanh nghiệp          :w5, 2026-07-20, 7d
    Tuần 6 - Phân hệ Kiểm duyệt tin & Nhật ký thay đổi    :w6, 2026-07-27, 7d
    Tuần 7 - Biểu mẫu đối tác động & Quản lý danh mục      :w7, 2026-08-03, 7d
    section Kiểm thử & Bàn giao
    Tuần 8 - Kiểm thử toàn diện, Tối ưu, Docker & Tài liệu :w8, 2026-08-10, 7d
```

---

#### Tuần 1: Khảo sát hệ thống, thiết lập môi trường phát triển, hạ tầng Cloud (Render) và nghiên cứu kiến trúc

##### 🎯 Mục tiêu
- Nghiên cứu tài liệu đặc tả dự án, phân tích luồng dữ liệu giữa Frontend và Backend.
- Thiết lập môi trường phát triển máy chủ với Java 25, Spring Boot 4.0.6 và kết nối PostgreSQL.
- Xây dựng Dockerfile chuẩn hóa và thiết lập quy trình triển khai ứng dụng lên nền tảng đám mây **Render**.

##### 🛠 Công việc thực hiện
- Nghiên cứu mô hình giao diện lập trình ứng dụng (RESTful API) và cấu trúc phân tầng (Layered Architecture: Controller $\rightarrow$ Service $\rightarrow$ Repository $\rightarrow$ Database).
- Xác định luồng xử lý thông tin từ yêu cầu người dùng đến các tầng xử lý nghiệp vụ và lưu trữ dữ liệu.
- Kiểm tra các cấu hình thư viện phụ thuộc trong `build.gradle` và tài nguyên cần thiết để khởi chạy dự án.
- Thiết lập cấu hình hệ quản trị cơ sở dữ liệu PostgreSQL trên Supabase và kết nối thông qua Spring Data JPA.
- Đọc hiểu tài liệu kỹ thuật về đặc tả dự án và hướng dẫn khởi tạo môi trường qua file `.env`.
- Viết `Dockerfile` đa giai đoạn (Multi-stage build) và cấu hình tự động triển khai (Deploy) hệ thống Backend lên dịch vụ đám mây **Render**.

##### 📊 Kết quả đạt được
- Nắm vững bức tranh tổng thể của hệ thống Backend, hiểu rõ vai trò của từng thành phần phân lớp.
- Khởi tạo thành công khung dự án Spring Boot, hoàn thiện quy trình đóng gói Docker và deploy thành công lên nền tảng Render.

##### 🖼 Sơ đồ Kiến trúc Phân tầng Hệ thống
```mermaid
graph TD
    Client[React Client / Web Browser] -->|HTTP/HTTPS + JWT| SecurityLayer[Spring Security / JwtAuthFilter]
    SecurityLayer -->|Verify Token| SupabaseAuth[Supabase Auth Platform]
    SecurityLayer -->|Validated Request| Controller[Controller Layer - API Endpoints]
    Controller -->|DTO Data| Service[Service Layer - Business Logic]
    Service -->|Entities| Repository[Repository Layer - Spring Data JPA]
    Repository -->|SQL / Hibernate| Database[(PostgreSQL Database)]
    Service -.->|Audit Trail| AuditLog[AuditLog & JobChangeLog]
```

##### 🖼 Sơ đồ ERD Tổng quan Hệ thống
```mermaid
erDiagram
    USERS ||--o{ JOBS : "đăng tin"
    USERS ||--o{ JOB_APPLICATIONS : "nộp đơn"
    USERS ||--o{ JOB_FAVORITES : "lưu yêu thích"
    USERS ||--o{ NOTIFICATIONS : "nhận thông báo"
    USERS ||--o| COMPANIES : "sở hữu"
    USERS ||--o{ RECRUITER_APPLICATIONS : "gửi hồ sơ đối tác"
    USERS ||--o{ AUDIT_LOGS : "thực hiện hành động"

    COMPANIES ||--o{ JOBS : "thuộc công ty"
    JOBS ||--o{ JOB_APPLICATIONS : "nhận ứng tuyển"
    JOBS ||--o{ JOB_FAVORITES : "được yêu thích"
    JOBS ||--o{ JOB_CHANGE_LOGS : "lịch sử thay đổi"

    USERS {
        bigint id PK
        uuid supabase_id UK
        string email UK
        string first_name
        string last_name
        string phone_number
        string avatar_url
        string gender
        date dob
        string role
        boolean restricted
        boolean deleted
    }

    COMPANIES {
        bigint id PK
        bigint user_id FK
        string name
        string tax_code
        string website
        string address
        string logo_url
    }

    JOBS {
        bigint id PK
        bigint recruiter_id FK
        bigint company_id FK
        string title
        string location
        decimal salary_min
        decimal salary_max
        string currency
        string status
        boolean active
        boolean trash
        timestamp deadline
    }

    JOB_APPLICATIONS {
        bigint id PK
        bigint job_id FK
        bigint candidate_id FK
        string cv_url
        string status
    }
```

---

#### Tuần 2: Xây dựng và hoàn thiện cấu trúc dữ liệu người dùng & cơ chế Soft Delete

##### 🎯 Mục tiêu
- Định nghĩa mô hình thực thể người dùng (`User`) và các Enum phân quyền/thuộc tính chuẩn hóa.
- Triển khai cơ chế xóa mềm (Soft Delete) tự động để bảo toàn lịch sử dữ liệu.
- Thiết kế tầng DTO (Data Transfer Objects) nhằm bảo vệ dữ liệu nhạy cảm và chống lỗi *Mass Assignment*.

##### 🛠 Công việc thực hiện
- Xây dựng Entity `User` với các trường: `supabaseId` (UUID unique), `email`, `firstName`, `lastName`, `phoneNumber`, `avatarUrl`, `gender`, `dob`, `cvUrl`, `role`, `restricted`, `deleted`.
- Thiết lập Enum `Role` (`ADMIN`, `MODERATOR`, `RECRUITER`, `CANDIDATE`) và Enum `Gender` (`MALE`, `FEMALE`, `OTHER`).
- Áp dụng các Annotation Hibernate cho xóa mềm:
  - `@SQLDelete(sql = "UPDATE users SET deleted = true WHERE id = ?")`
  - `@SQLRestriction("deleted = false")`
- Xây dựng các lớp DTO: `UserResponse` (lọc bỏ các trường nhạy cảm) và `UpdateUserRequest` (hỗ trợ partial update kèm validation).
- Xây dựng `UserRepository` kế thừa `JpaRepository` với các phương thức dẫn xuất: `findByEmail`, `findBySupabaseId`, `existsByEmail`.

##### 📊 Kết quả đạt được
- Hoàn thiện module người dùng, đảm bảo tính toàn vẹn dữ liệu và hỗ trợ tốt cho các tầng xử lý nghiệp vụ tiếp theo.

##### 🖼 Sơ đồ Luồng Xác thực JWT & Phân quyền
```mermaid
sequenceDiagram
    autonumber
    actor Client as Client (React UI)
    participant SB as Supabase Auth
    participant Filter as JwtAuthFilter
    participant Service as SupabaseUserSyncService
    participant DB as PostgreSQL

    Client->>SB: Đăng nhập (email/password hoặc OAuth)
    SB-->>Client: Trả về Access Token (JWT)
    Client->>Filter: Gửi HTTP Request (Header: Authorization Bearer <JWT>)
    Filter->>SB: Kiểm tra tính hợp lệ của token (/auth/v1/user)
    SB-->>Filter: Trả về thông tin User Metadata
    Filter->>Service: Đồng bộ thông tin người dùng
    Service->>DB: Truy vấn user theo supabaseId hoặc email
    alt User chưa có trong DB
        Service->>DB: Tự động khởi tạo User mới (Role: CANDIDATE)
    else User đã tồn tại
        Service->>DB: Cập nhật metadata nếu có thay đổi
    end
    Filter->>Filter: Nạp quyền (GrantedAuthorities) vào SecurityContext
    Filter->>Client: Tiếp tục chuyển Request đến Controller và trả kết quả
```

---

#### Tuần 3: Tích hợp cơ chế mã xác thực JWT từ xa và bảo mật hệ thống (Spring Security + RBAC)

##### 🎯 Mục tiêu
- Thiết lập chuỗi lọc bảo mật Spring Security hoạt động theo cơ chế phi trạng thái (Stateless).
- Xây dựng bộ lọc `JwtAuthFilter` và dịch vụ kiểm tra chữ ký token `JwksVerificationService`.
- Tự động hóa quá trình khởi tạo tài khoản Quản trị viên cấp cao (`ADMIN`) ngay khi ứng dụng khởi động.

##### 🛠 Công việc thực hiện
- Cấu hình `SecurityConfig`: Vô hiệu hóa CSRF, thiết lập `SessionCreationPolicy.STATELESS`, mở public các endpoint `/api/auth/**`, cấu hình CORS toàn cục cho phép ứng dụng React truy cập.
- Kích hoạt phân quyền cấp phương thức với `@EnableMethodSecurity` để sử dụng `@PreAuthorize("hasRole('ADMIN')")`.
- Cài đặt `JwksVerificationService`: Gọi xác thực JWT từ xa qua Supabase API, trích xuất thông tin định danh và quyền hạn.
- Cài đặt `CustomUserDetailsService`: Tải dữ liệu người dùng từ Database và ánh xạ sang cấu trúc `UserDetails` của Spring Security (`ROLE_ADMIN`, `ROLE_MODERATOR`, `ROLE_RECRUITER`, `ROLE_CANDIDATE`).
- Xây dựng `DataInitializer` (implements `CommandLineRunner`): Tự động kiểm tra và tạo tài khoản Admin mặc định trên cả Supabase Auth và PostgreSQL khi khởi động hệ thống.
- Xử lý chặn truy cập đối với các tài khoản bị đánh dấu hạn chế (`restricted = true`).

##### 📊 Kết quả đạt được
- Hệ thống Backend đạt tiêu chuẩn bảo mật cao, phân tách quyền hạn chặt chẽ và đồng bộ hoàn hảo với luồng đăng nhập của người dùng.

---

#### Tuần 4: Phát triển các hàm xử lý hồ sơ cá nhân và phân hệ quản trị người dùng

##### 🎯 Mục tiêu
- Triển khai các API phục vụ người dùng tự quản lý thông tin cá nhân.
- Xây dựng bộ API quản trị tập trung dành riêng cho Quản trị viên (`ADMIN`).
- Xây dựng tính năng quản lý danh sách nhiều CV cho ứng viên.

##### 🛠 Công việc thực hiện
- Triển khai `UserController`: API lấy thông tin người dùng hiện tại (`/api/users/me`), cập nhật hồ sơ cá nhân (`PUT /api/users/me`) với cơ chế partial update.
- Triển khai các API quản trị (`ADMIN` only): Xem danh sách toàn bộ người dùng, xem chi tiết theo ID, cập nhật thông tin người dùng, điều chỉnh vai trò (`PUT /api/users/{id}/role`) và xóa mềm tài khoản (`DELETE /api/users/{id}`).
- Triển khai `AdminController`: API khóa/gỡ khóa tài khoản người dùng (`PATCH /api/admin/users/{id}/restrict`) và xem nhật ký kiểm toán hệ thống.
- Cài đặt cấu trúc danh sách CV (`CvItem`): Hỗ trợ tối đa 3 CV cho mỗi ứng viên, lưu trữ đường dẫn Supabase Storage và cờ đánh dấu CV mặc định.

##### 📊 Kết quả đạt được
- Hệ thống cung cấp đầy đủ các cổng kết nối dữ liệu quản lý tài khoản, hỗ trợ linh hoạt việc phân quyền và giám sát an toàn thông tin.

##### 📋 Bảng các API thuộc nhóm Xác thực và Hồ sơ cá nhân
| Phương thức | Endpoint | Quyền hạn | Mô tả chức năng |
|:---|:---|:---|:---|
| `GET` | `/api/auth/me` | Public (JWT required) | Nhận diện người dùng từ JWT, tự động đồng bộ DB và trả về profile |
| `GET` | `/api/users/me` | Authenticated | Lấy thông tin chi tiết hồ sơ người dùng đang đăng nhập |
| `PUT` | `/api/users/me` | Authenticated | Cập nhật thông tin cá nhân (họ tên, SĐT, ngày sinh, giới tính, avatar) |
| `GET` | `/api/users` | `ADMIN` | Lấy danh sách toàn bộ người dùng trong hệ thống (có phân trang) |
| `GET` | `/api/users/{id}` | `ADMIN` | Xem chi tiết thông tin một người dùng theo ID |
| `PUT` | `/api/users/{id}` | `ADMIN` | Quản trị viên cập nhật thông tin người dùng |
| `PUT` | `/api/users/{id}/role` | `ADMIN` | Thay đổi quyền hạn/vai trò người dùng (`Role`) |
| `DELETE` | `/api/users/{id}` | `ADMIN` | Xóa mềm người dùng khỏi hệ thống (`deleted = true`) |

##### 📋 Bảng các API thuộc nhóm Quản trị hệ thống (Người dùng & Nhật ký)
| Phương thức | Endpoint | Quyền hạn | Mô tả chức năng |
|:---|:---|:---|:---|
| `PATCH` | `/api/admin/users/{id}/restrict` | `ADMIN` | Khóa hoặc gỡ khóa tài khoản người dùng |
| `GET` | `/api/admin/audit-logs` | `ADMIN` | Tra cứu nhật ký hoạt động hệ thống (Audit Trail) |

---

#### Tuần 5: Phát triển module tin tuyển dụng và quản lý vòng đời bài đăng

##### 🎯 Mục tiêu
- Thiết kế mô hình dữ liệu cho Tin tuyển dụng (`Job`), Doanh nghiệp (`Company`), Ứng tuyển (`JobApplication`) và Việc làm yêu thích (`JobFavorite`).
- Xây dựng API quản lý bài đăng dành cho Nhà tuyển dụng, Quản trị viên và tra cứu việc làm cho Ứng viên.

##### 🛠 Công việc thực hiện
- Thiết kế Entity `Job` với các trạng thái (`JobStatus`: `DRAFT`, `PENDING`, `APPROVED`, `REJECTED`, `EXPIRED`, `CLOSED`), cờ hiển thị (`active`) và cờ thùng rác (`trash`).
- Xây dựng `RecruiterJobController`: API đăng tin mới (tự động gắn với doanh nghiệp của Nhà tuyển dụng), lấy danh sách bài đăng cá nhân, chỉnh sửa tin và quản lý danh sách ứng viên nộp hồ sơ.
- Xây dựng `JobController` & `CandidateJobController`: API công khai tra cứu việc làm với bộ lọc nâng cao (từ khóa, địa điểm, mức lương, kinh nghiệm), nộp đơn ứng tuyển và lưu việc làm yêu thích.
- Xây dựng `AdminController` (phân hệ việc làm): Xem danh sách tin toàn hệ thống, đưa tin vào thùng rác (`trash`), khôi phục (`restore`) và xóa vĩnh viễn (`permanent delete`).

##### 📊 Kết quả đạt được
- Hoàn thiện toàn diện quy trình tạo lập, quản lý và tra cứu tin tuyển dụng với hiệu năng cao.

##### 📋 Bảng các API thuộc nhóm Tin tuyển dụng & Ứng tuyển
| Phương thức | Endpoint | Quyền hạn | Mô tả chức năng |
|:---|:---|:---|:---|
| `GET` | `/api/jobs` | Public | Tra cứu danh sách việc làm đã duyệt kèm bộ lọc đa tiêu chí |
| `GET` | `/api/jobs/{id}` | Public | Xem chi tiết nội dung một tin tuyển dụng |
| `POST` | `/api/jobs/{id}/apply` | `CANDIDATE` | Nộp hồ sơ ứng tuyển vào vị trí việc làm |
| `POST` | `/api/jobs/{id}/favorite` | `CANDIDATE` | Đánh dấu hoặc hủy đánh dấu việc làm yêu thích |
| `GET` | `/api/recruiter/jobs` | `RECRUITER` | Lấy danh sách tin tuyển dụng của nhà tuyển dụng hiện tại |
| `POST` | `/api/recruiter/jobs` | `RECRUITER` | Đăng tin tuyển dụng mới (trạng thái ban đầu `PENDING`) |
| `PUT` | `/api/recruiter/jobs/{id}` | `RECRUITER` | Cập nhật thông tin tin tuyển dụng cá nhân |

##### 📋 Bảng các API thuộc nhóm Quản trị hệ thống (Tin tuyển dụng)
| Phương thức | Endpoint | Quyền hạn | Mô tả chức năng |
|:---|:---|:---|:---|
| `GET` | `/api/admin/jobs` | `ADMIN` | Quản lý toàn bộ danh sách việc làm (bao gồm tin trong thùng rác) |
| `PATCH` | `/api/admin/jobs/{id}/trash` | `ADMIN` | Đưa tin tuyển dụng vào thùng rác |
| `PATCH` | `/api/admin/jobs/{id}/restore` | `ADMIN` | Khôi phục tin tuyển dụng từ thùng rác |
| `DELETE` | `/api/admin/jobs/{id}/permanent` | `ADMIN` | Xóa vĩnh viễn tin tuyển dụng khỏi cơ sở dữ liệu |

---

#### Tuần 6: Phát triển module duyệt tin tuyển dụng và phân quyền kiểm duyệt

##### 🎯 Mục tiêu
- Xây dựng phân hệ kiểm duyệt bài đăng dành riêng cho vai trò `MODERATOR` và `ADMIN`.
- Cài đặt hệ thống ghi nhận lịch sử thay đổi nội dung tin tuyển dụng (`JobChangeLog`).

##### 🛠 Công việc thực hiện
- Cấu hình quyền hạn: Đảm bảo chỉ người dùng có quyền `ROLE_MODERATOR` hoặc `ROLE_ADMIN` mới có thể thực hiện kiểm duyệt bài đăng.
- Xây dựng `ModeratorJobController`:
  - `GET /api/moderator/jobs/pending`: Lấy danh sách bài đăng đang chờ thẩm định.
  - `POST /api/moderator/jobs/{id}/approve`: Phê duyệt bài đăng, chuyển trạng thái sang `APPROVED` và cho phép hiển thị công khai.
  - `POST /api/moderator/jobs/{id}/reject`: Từ chối bài đăng kèm lý do phản hồi chi tiết cho Nhà tuyển dụng.
- Triển khai `JobChangeLog`: Tự động chụp snapshot và lưu lại lịch sử mỗi khi tin tuyển dụng được tạo mới, cập nhật nội dung hoặc thay đổi trạng thái duyệt.

##### 📊 Kết quả đạt được
- Tạo lập quy trình kiểm soát nội dung chuyên nghiệp, ngăn chặn tin tuyển dụng sai lệch và đảm bảo tính minh bạch trong quản lý.

##### 📋 Bảng các API thuộc nhóm Kiểm duyệt nội dung
| Phương thức | Endpoint | Quyền hạn | Mô tả chức năng |
|:---|:---|:---|:---|
| `PATCH` | `/api/recruiter/jobs/{id}/visibility` | `RECRUITER` | Ẩn hoặc hiện tin tuyển dụng đã được duyệt |
| `GET` | `/api/moderator/jobs/pending` | `MODERATOR`, `ADMIN` | Lấy danh sách tin tuyển dụng đang chờ phê duyệt |
| `POST` | `/api/moderator/jobs/{id}/approve` | `MODERATOR`, `ADMIN` | Phê duyệt bài đăng tuyển dụng |
| `POST` | `/api/moderator/jobs/{id}/reject` | `MODERATOR`, `ADMIN` | Từ chối bài đăng tuyển dụng kèm lý do |

---

#### Tuần 7: Phát triển module đăng ký nhà tuyển dụng động và danh mục dữ liệu

##### 🎯 Mục tiêu
- Xây dựng cơ chế biểu mẫu đăng ký đối tác linh hoạt (`RecruiterFormField`) dựa trên cấu hình động.
- Phát triển phân hệ xét duyệt đơn đăng ký đối tác (`RecruiterApplication`) và tự động nâng cấp vai trò tài khoản.
- Xây dựng module quản lý danh mục dữ liệu dùng chung (`CategoryOption`).

##### 🛠 Công việc thực hiện
- Xây dựng `RecruiterFormField`: Lưu trữ cấu hình các trường nhập liệu (nhãn hiển thị, kiểu dữ liệu: `TEXT`, `NUMBER`, `FILE`, `SELECT`, quy tắc regex validation, cờ bắt buộc, thứ tự sắp xếp).
- Xây dựng `RecruiterApplicationController`: Người dùng gửi dữ liệu đăng ký theo định dạng JSON linh hoạt (`StringMapJsonConverter`), Quản trị viên xem xét, phê duyệt hoặc từ chối đơn.
- Tự động hóa nghiệp vụ thăng cấp: Khi đơn được duyệt (`APPROVED`), hệ thống tự động đổi `Role` của người dùng sang `RECRUITER` và khởi tạo bản ghi `Company`.
- Xây dựng `CategoryOptionController`: Quản lý danh mục theo `CategoryKey` (Thành phố/Địa điểm, Loại hình công việc, Mức kinh nghiệm, Tiền tệ), cung cấp API public cho Frontend nạp vào các bộ lọc.

##### 📊 Kết quả đạt được
- Hệ thống hỗ trợ cấu hình dữ liệu linh hoạt, giảm thiểu tối đa việc mã hóa cứng dữ liệu trong mã nguồn.

##### 📋 Bảng các API thuộc nhóm Đơn đăng ký đối tác & Cấu hình biểu mẫu
| Phương thức | Endpoint | Quyền hạn | Mô tả chức năng |
|:---|:---|:---|:---|
| `GET` | `/api/recruiter-applications/form-fields` | Public | Lấy danh sách cấu hình các trường nhập liệu của biểu mẫu |
| `POST` | `/api/recruiter-applications` | Authenticated | Gửi đơn đăng ký xét duyệt trở thành Nhà tuyển dụng |
| `GET` | `/api/recruiter-applications` | `ADMIN` | Xem danh sách các đơn đăng ký đối tác |
| `POST` | `/api/recruiter-applications/{id}/approve` | `ADMIN` | Phê duyệt đơn đăng ký, tự động nâng quyền lên `RECRUITER` |
| `POST` | `/api/recruiter-applications/{id}/reject` | `ADMIN` | Từ chối đơn đăng ký đối tác |

##### 📋 Bảng các API thuộc nhóm Danh mục & Thông báo
| Phương thức | Endpoint | Quyền hạn | Mô tả chức năng |
|:---|:---|:---|:---|
| `GET` | `/api/categories` | Public | Lấy danh sách danh mục lựa chọn (địa điểm, ngành nghề, cấp bậc) |
| `POST` | `/api/categories` | `ADMIN` | Tạo mới một tùy chọn danh mục |
| `PUT` | `/api/categories/{id}` | `ADMIN` | Chỉnh sửa thông tin tùy chọn danh mục |
| `DELETE` | `/api/categories/{id}` | `ADMIN` | Xóa một tùy chọn danh mục |
| `GET` | `/api/notifications` | Authenticated | Lấy danh sách thông báo của người dùng hiện tại |
| `PATCH` | `/api/notifications/{id}/read` | Authenticated | Đánh dấu một thông báo đã đọc |
| `PATCH` | `/api/notifications/read-all` | Authenticated | Đánh dấu tất cả thông báo đã đọc |

##### 🖼 Sơ đồ Trạng thái Vòng đời Tin Tuyển Dụng
```mermaid
stateDiagram-v2
    [*] --> DRAFT : Nhà tuyển dụng soạn thảo
    DRAFT --> PENDING : Gửi yêu cầu duyệt
    PENDING --> APPROVED : Moderator / Admin phê duyệt
    PENDING --> REJECTED : Moderator / Admin từ chối (kèm lý do)
    REJECTED --> PENDING : Chỉnh sửa và gửi lại
    APPROVED --> ACTIVE : Hiển thị công khai
    APPROVED --> INACTIVE : Tạm ẩn bài đăng
    INACTIVE --> ACTIVE : Bật hiển thị lại
    ACTIVE --> EXPIRED : Quá hạn nộp hồ sơ
    ACTIVE --> CLOSED : Đã tuyển đủ ứng viên
    ACTIVE --> TRASH : Đưa vào thùng rác (Admin)
    TRASH --> APPROVED : Khôi phục bài đăng
    TRASH --> [*] : Xóa vĩnh viễn (Permanent Delete)
```

---

#### Tuần 8: Kiểm thử toàn diện, rà soát bảo mật, tối ưu và hoàn thiện tài liệu

##### 🎯 Mục tiêu
- Kiểm thử tổng thể các cổng kết nối API, kiểm tra cơ chế bảo mật và phân quyền trên toàn hệ thống.
- Chuẩn hóa bộ xử lý lỗi tập trung (`GlobalExceptionHandler`) và tối ưu hóa hiệu năng truy vấn Database.
- Đóng gói ứng dụng và hoàn thiện tài liệu kỹ thuật bàn giao.

##### 🛠 Công việc thực hiện
- Rà soát toàn bộ chuỗi bảo mật JWT, phân quyền truy cập theo 4 vai trò: Ứng viên, Nhà tuyển dụng, Kiểm duyệt viên, Quản trị viên.
- Kiểm tra các quy tắc xác thực dữ liệu đầu vào (Jakarta Bean Validation) trên các DTO.
- Kiểm tra cơ chế xử lý lỗi tập trung (`GlobalExceptionHandler` với `@RestControllerAdvice`), đảm bảo mọi phản hồi lỗi trả về đúng HTTP Status Code và định dạng JSON thống nhất.
- Tổng hợp tài liệu hướng dẫn vận hành, cấu hình biến môi trường và tài liệu đặc tả API (`PROJECT_SPECIFICATION.md`).
- Kiểm tra cấu hình `Dockerfile` và kiểm thử vận hành thực tế trên môi trường Render Cloud.

##### 📊 Kết quả đạt được
- Hệ thống Backend hoàn chỉnh, vận hành ổn định, sẵn sàng bàn giao và phục vụ tích hợp lâu dài.

---

### 4. Tổng hợp các chức năng Backend đã hoàn thiện

```mermaid
mindmap
  root((Hệ thống Backend InternHiring))
    Xác thực & Bảo mật
      Xác thực JWT từ Supabase Auth
      Tự động đồng bộ tài khoản người dùng
      Phân quyền đa cấp RBAC 4 vai trò
      Chặn truy cập tài khoản bị khóa/hạn chế
      Khởi tạo tài khoản Admin tự động
    Quản lý Người dùng
      Tra cứu & Cập nhật hồ sơ cá nhân
      Quản lý đa CV 3 bản ghi
      Admin xem danh sách & chi tiết người dùng
      Admin phân quyền & điều chỉnh vai trò
      Xóa mềm tài khoản Soft Delete
    Quản lý Tin tuyển dụng
      Nhà tuyển dụng đăng tin & quản lý tin
      Ứng viên lọc & tra cứu việc làm đa tiêu chí
      Nộp hồ sơ ứng tuyển & lưu việc làm yêu thích
      Admin quản lý thùng rác & xóa vĩnh viễn
    Kiểm duyệt Nội dung
      Moderator duyệt hoặc từ chối bài đăng
      Lưu lịch sử thay đổi JobChangeLog
      Ghi nhận nhật ký kiểm toán AuditLog
    Mở rộng & Linh hoạt
      Biểu mẫu đăng ký doanh nghiệp động
      Tự động thăng cấp Recruiter khi duyệt đơn
      Quản lý danh mục dữ liệu dùng chung
      Hệ thống thông báo nội bộ
```

1. **Xác thực và Phân quyền:**
   - Xác thực người dùng thông qua mã định danh an toàn (Stateless JWT).
   - Tự động đồng bộ thông tin người dùng vào cơ sở dữ liệu nội bộ PostgreSQL.
   - Phân quyền chặt chẽ theo 4 vai trò: Quản trị viên, Kiểm duyệt viên, Nhà tuyển dụng, Ứng viên.
   - Cơ chế chặn truy cập đối với các tài khoản bị hạn chế hoặc vi phạm chính sách.
2. **Quản lý Người dùng:**
   - Lấy và cập nhật thông tin hồ sơ cá nhân (partial update).
   - Quản trị viên xem danh sách (phân trang), xem chi tiết, điều chỉnh vai trò, hạn chế tài khoản và xóa người dùng.
3. **Quản lý Tin tuyển dụng & Ứng tuyển:**
   - Nhà tuyển dụng tạo tin, xem tin cá nhân, cập nhật nội dung, ẩn/hiện tin đăng.
   - Ứng viên tìm kiếm, lọc việc làm đa tiêu chí, nộp CV ứng tuyển và đánh dấu yêu thích.
   - Quản trị viên quản lý toàn bộ tin tuyển dụng, đưa vào thùng rác, khôi phục hoặc xóa vĩnh viễn.
4. **Kiểm duyệt Tin tuyển dụng:**
   - Kiểm duyệt viên và Quản trị viên xem danh sách tin chờ duyệt, phê duyệt hoặc từ chối bài đăng kèm lý do.
   - Lưu trữ lịch sử thay đổi thông tin bài đăng (`JobChangeLog`).
5. **Quản lý Đơn đăng ký Nhà tuyển dụng:**
   - Người dùng gửi đơn đăng ký đối tác theo cấu hình biểu mẫu động.
   - Quản trị viên quản lý danh sách các trường thông tin trong form (`RecruiterFormField`).
   - Quản trị viên xét duyệt hoặc từ chối đơn đăng ký, tự động thăng cấp quyền tài khoản.
6. **Quản lý Danh mục & Thông báo:**
   - Lấy danh sách danh mục công khai cho giao diện người dùng.
   - Quản trị viên quản lý (thêm/sửa/xóa) các tùy chọn danh mục dữ liệu.
   - Hệ thống thông báo nội bộ phục vụ theo dõi trạng thái ứng tuyển và duyệt tin.

---

## IV. TỔNG KẾT & CẢM NHẬN

### 1. Kết quả đạt được sau kỳ thực tập

Sau quá trình thực tập tại doanh nghiệp, chúng em đã có cơ hội tiếp cận môi trường làm việc thực tế và trực tiếp tham gia phát triển dự án Website hỗ trợ tìm kiếm việc làm **InternHiring**. Quá trình này giúp chúng em mở rộng kiến thức chuyên môn, đồng thời tích lũy nhiều kinh nghiệm thực tiễn trong lĩnh vực phát triển phần mềm.

Về chuyên môn, chúng em hiểu rõ hơn quy trình xây dựng một hệ thống web hoàn chỉnh, từ giai đoạn phân tích yêu cầu, thiết kế cơ sở dữ liệu, phát triển giao diện và API, tích hợp giữa Frontend và Backend đến kiểm thử và triển khai hệ thống. Bên cạnh đó, chúng em cũng nâng cao khả năng sử dụng các công nghệ như **Java 25, Spring Boot 4, PostgreSQL, Spring Security, Supabase Auth, Docker, Render Cloud và RESTful API** để xây dựng các chức năng như quản lý người dùng, phân quyền, quản lý tin tuyển dụng và xử lý các nghiệp vụ của hệ thống.

Ngoài kiến thức chuyên môn, chúng em còn rèn luyện được kỹ năng làm việc nhóm, khả năng tự học, tìm hiểu tài liệu, quản lý thời gian và xử lý các vấn đề phát sinh trong quá trình phát triển dự án. Đây là nền tảng quan trọng giúp chúng em tự tin hơn khi tham gia vào môi trường làm việc thực tế sau này.

### 2. Cảm nhận về doanh nghiệp

Trong thời gian thực tập tại **Công ty TNHH F Foundation**, chúng em được làm việc trong một môi trường chuyên nghiệp, năng động và luôn khuyến khích tinh thần học hỏi. Các anh/chị hướng dẫn cùng đội ngũ nhân viên của công ty luôn tận tình hỗ trợ, giải đáp thắc mắc và chia sẻ nhiều kinh nghiệm thực tế trong quá trình phát triển dự án.

Việc được trực tiếp tham gia xây dựng Website hỗ trợ tìm kiếm việc làm đã giúp chúng em hiểu rõ hơn quy trình phát triển phần mềm tại doanh nghiệp, cách phối hợp giữa các thành viên trong nhóm cũng như ý thức được tầm quan trọng của tinh thần trách nhiệm và sự chủ động trong công việc. Đây là khoảng thời gian học hỏi đầy ý nghĩa, góp phần chuẩn bị cho chúng em những hành trang cần thiết trước khi bước vào môi trường làm việc chính thức.

### 3. Cảm nhận về kỳ thực tập

Kỳ thực tập mang lại cho chúng em nhiều trải nghiệm quý báu và cơ hội tiếp cận với quy trình phát triển phần mềm trong môi trường doanh nghiệp. Trong suốt thời gian thực tập, chúng em luôn nhận được sự hướng dẫn tận tình từ các anh/chị trong nhóm phát triển, qua đó không chỉ nâng cao kiến thức chuyên môn mà còn học hỏi thêm nhiều kinh nghiệm thực tế.

Thông qua việc tham gia phát triển Website hỗ trợ tìm kiếm việc làm, chúng em có cơ hội tìm hiểu sâu hơn về mô hình phát triển hệ thống theo kiến trúc Frontend – Backend, quy trình thiết kế API, quản lý cơ sở dữ liệu, xây dựng cơ chế phân quyền người dùng và cách phối hợp hiệu quả giữa các thành viên để hoàn thành dự án đúng tiến độ.

Bên cạnh việc củng cố kiến thức chuyên ngành, kỳ thực tập còn giúp chúng em phát triển nhiều kỹ năng mềm như giao tiếp, làm việc nhóm, quản lý thời gian, tư duy giải quyết vấn đề và khả năng tự học. Những trải nghiệm này giúp chúng em nhận thức rõ hơn về yêu cầu của ngành Công nghệ thông tin, đồng thời tạo động lực để tiếp tục học tập, nâng cao năng lực chuyên môn và hoàn thiện bản thân nhằm đáp ứng tốt hơn yêu cầu của doanh nghiệp trong tương lai.

---

*TP. Hồ Chí Minh, ngày 14 tháng 08 năm 2026*

| Sinh viên thực hiện | Đại diện doanh nghiệp tiếp nhận |
|:---:|:---:|
| *(Ký và ghi rõ họ tên)* | *(Ký tên và đóng dấu)* |
| **Trương Minh Khuê** | **Công ty TNHH F Foundation** |
