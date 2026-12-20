# MediPass

MediPass là ứng dụng Android Compose và REST API Spring Boot cho sổ sức khỏe cá nhân, chia sẻ QR có giới hạn, duyệt bác sĩ và nhật ký truy cập.

## Chạy bản local

Khởi động backend trong terminal:

```powershell
.\gradlew.bat :backend:bootRun --args="--server.port=8081 --spring.mail.host=localhost --spring.mail.port=1025 --management.health.mail.enabled=false"
```

Lệnh local này dùng cổng 8081 để tránh dịch vụ khác đang chiếm cổng 8080. Backend dùng profile `local`, H2 lưu bền ở `backend/data/medipass` và tạo/cập nhật tài khoản mẫu khi khởi động. SMTP localhost:1025 chỉ giúp backend khởi động; để gửi email OTP, cấu hình SMTP thật qua `MEDIPASS_SMTP_HOST`, `MEDIPASS_SMTP_PORT`, `MEDIPASS_SMTP_USERNAME`, `MEDIPASS_SMTP_PASSWORD` và `MEDIPASS_SMTP_FROM`.

Build Android:

```powershell
.\gradlew.bat :app:assembleDebug
```

APK nằm tại `app/build/outputs/apk/debug/app-debug.apk`. Bản debug trỏ tới `http://10.0.2.2:8081/` để dùng Android Emulator. Nếu chạy trên điện thoại thật, sửa `API_BASE_URL` trong `app/build.gradle.kts` thành địa chỉ LAN của máy chạy backend và cho phép kết nối trong mạng phát triển.

Tài khoản chỉ được seed trong profile local:

| Vai trò | Email | Mật khẩu |
| --- | --- | --- |
| Bệnh nhân | `minh.nguyen@medipass.example.com` | `demo1234` |
| Bác sĩ đã duyệt | `tran.vanb@medipass.example.com` | `demo1234` |
| Bác sĩ chờ duyệt | `nguyen.hai.an@medipass.example.com` | `demo1234` |
| Admin | `admin@medipass.example.com` | `demo1234` |

Các địa chỉ dùng miền ví dụ `example.com`, đúng định dạng email nhưng không phải hộp thư thật. Đăng nhập ở app bằng email và mật khẩu. Backend lấy vai trò từ tài khoản đã lưu; giao diện không cho tự chọn quyền. Bác sĩ chờ duyệt không thể đăng nhập cho đến khi admin duyệt.

## Các luồng đã nối máy chủ

- Tạo QR lưu phiên trong cơ sở dữ liệu; mã ngẫu nhiên 256-bit chỉ lưu dạng SHA-256, dùng một lần và hết hạn sau 5 phút nếu chưa quét.
- Bệnh nhân duyệt hoặc từ chối yêu cầu; quyền được cấp theo phạm vi và thời hạn. Tạo phiên mới thu hồi các phiên trước.
- API kiểm tra vai trò, chủ sở hữu, bác sĩ được chỉ định, trạng thái và hạn phiên mỗi lần đọc hồ sơ. Thu hồi ở backend có hiệu lực với request tiếp theo.
- Bác sĩ chỉ nhận hồ sơ thuộc phạm vi đã được duyệt. Ghi chú cần bệnh nhân duyệt trước khi được lưu vào hồ sơ.
- Admin duyệt hoặc từ chối tài khoản bác sĩ, xem cảnh báo bảo mật đã ghi nhận và chạy kiểm tra chuỗi HMAC. Admin không có endpoint đọc nội dung sức khỏe.
- Mật khẩu lưu bằng BCrypt; access token JWT có hạn 15 phút. Refresh token 256-bit được lưu dạng hash ở máy chủ, xoay vòng một lần và bị thu hồi khi phát hiện dùng lại. Android giữ cả access token và refresh token mã hóa bằng Android Keystore.
- Nội dung hồ sơ và ghi chú được mã hóa AES-GCM trước khi ghi vào database.
- H2 được dùng cho môi trường local. Profile MySQL và cấu hình `prod` có sẵn để kết nối database riêng.

## Cấu hình triển khai

Không dùng profile `local` cho môi trường thật. Profile `prod` yêu cầu các biến môi trường:

- `MEDIPASS_DB_URL`, `MEDIPASS_DB_USERNAME`, `MEDIPASS_DB_PASSWORD`
- `MEDIPASS_JWT_SECRET`, `MEDIPASS_AUDIT_SECRET`, `MEDIPASS_RECORD_KEY`
- `MEDIPASS_SMTP_HOST`, `MEDIPASS_SMTP_USERNAME`, `MEDIPASS_SMTP_PASSWORD`, `MEDIPASS_SMTP_FROM`

Các khóa phải được quản lý bên ngoài mã nguồn và đủ dài; cấu hình database phải dùng TLS. Profile `prod` đặt Hibernate ở chế độ `validate` và chạy Flyway. Các migration V1–V4 nằm tại `backend/src/main/resources/db/migration`; Flyway cần chạy đầy đủ từ V1 đến V4. Tài khoản mẫu chỉ được seed trong profile local. Cấu hình Android release bằng Gradle properties `medipassApiBaseUrl` và `medipassCertificatePins`; release yêu cầu HTTPS và ít nhất hai pin `sha256/...` (pin chính và dự phòng), nếu thiếu Gradle sẽ từ chối build.

## Giới hạn hiện tại

Đăng ký email OTP cần SMTP thật. Chưa có đổi/quên mật khẩu, xuất/xóa dữ liệu, tải ảnh tài liệu hoặc lưu offline bằng Room/SQLCipher. Khóa app, kiểm tra root/giả lập và chặn tapjacking là các biện pháp phía client; backend chưa dùng Play Integrity để attestation trạng thái thiết bị. Chỉ sử dụng dữ liệu mẫu trong profile local.
