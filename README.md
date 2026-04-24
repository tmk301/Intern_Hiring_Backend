# Intern Hiring Backend API

Hệ thống Backend API quản lý tuyển dụng thực tập sinh, được xây dựng theo chuẩn Layered REST API Architecture.

## Công nghệ sử dụng (Tech Stack)
- **Ngôn ngữ:** Java 25
- **Framework:** Spring Boot 4.0.6
- **Database:** PostgreSQL
- **ORM:** Spring Data JPA / Hibernate
- **Tools:** Gradle, Lombok, Spring Boot Validation

## Hướng dẫn cài đặt & Chạy (Setup & Run)

### 1. Yêu cầu hệ thống
- JDK 25+
- PostgreSQL server đang chạy (local hoặc remote)

### 2. Cấu hình Database
Tạo một cơ sở dữ liệu mới trong PostgreSQL với tên `intern_hiring`.
Nếu thông tin đăng nhập PostgreSQL của bạn khác với mặc định, vui lòng cập nhật lại file `src/main/resources/application.yml`:
```yaml
spring:
  datasource:
    url: jdbc:postgresql://localhost:5432/intern_hiring
    username: postgres # Đổi username của bạn
    password: [PASSWORD] # Đổi password của bạn
```

### 3. Build và Chạy dự án
Mở terminal tại thư mục gốc của dự án (`Intern_Hiring_Backend`) và chạy các lệnh sau:

**Kiểm tra build:**
```bash
./gradlew build
```

**Khởi chạy server:**
```bash
./gradlew bootRun
```
Mặc định server sẽ chạy tại `http://localhost:8080`.

## Cấu trúc thư mục (Folder Structure)
```
src/main/java/com/internhiring/backend/
├── config/        # Cấu hình Security, Swagger, CORS...
├── controller/    # Nơi chứa các REST API Endpoints
├── service/       # Chứa logic nghiệp vụ (Business Logic)
├── repository/    # Giao tiếp với Database (Spring Data JPA)
├── domain/        # Chứa các Entity ánh xạ vào bảng Database
├── dto/           # Data Transfer Objects
└── exception/     # Xử lý lỗi tập trung (Global Exception Handler)
```
