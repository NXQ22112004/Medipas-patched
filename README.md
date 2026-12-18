# MediPass

MediPass là ứng dụng Android Compose và REST API Spring Boot cho sổ sức khỏe cá nhân, chia sẻ QR có giới hạn, duyệt bác sĩ và nhật ký truy cập.

## Chạy bản local

Khởi động backend trong terminal:

```powershell
.\gradlew.bat :backend:bootRun
```

Backend dùng profile `local`, H2 lưu bền ở `backend/data/medipass` và tạo dữ liệu tài khoản/hồ sơ mẫu lần đầu. Cơ sở dữ liệu tiếp tục tồn tại sau khi dừng ứng dụng. Đăng ký email OTP cần SMTP: đặt `MEDIPASS_SMTP_HOST`, `MEDIPASS_SMTP_PORT`, `MEDIPASS_SMTP_USERNAME`, `MEDIPASS_SMTP_PASSWORD` và `MEDIPASS_SMTP_FROM` trước khi chạy backend.

Build Android:

```powershell
.\gradlew.bat :app:assembleDebug
```

APK nằm tại `app/build/outputs/apk/debug/app-debug.apk`. Bản debug trỏ tới `http://10.0.2.2:8080/` để dùng Android Emulator. Nếu chạy trên điện thoại thật, sửa `API_BASE_URL` trong `app/build.gradle.kts` thành địa chỉ LAN của máy chạy backend và cho phép kết nối trong mạng phát triển.

Tài khoản chỉ được seed trong profile local:

| Vai trò | Email | Mật khẩu |
| --- | --- | --- |
| Bệnh nhân | `minh.nguyen@medipass.demo` | `demo1234` |
| Bác sĩ đã duyệt | `tran.vanb@medipass.demo` | `demo1234` |
| Bác sĩ chờ duyệt | `nguyen.hai.an@medipass.demo` | `demo1234` |
| Admin | `admin@medipass.demo` | `demo1234` |

Đăng nhập ở app bằng email và mật khẩu. Backend lấy vai trò từ tài khoản đã lưu; giao diện không cho tự chọn quyền. Bác sĩ chờ duyệt không thể đăng nhập cho đến khi admin duyệt.

## Các luồng đã nối máy chủ

- Tạo QR lưu phiên trong cơ sở dữ liệu; mã ngẫu nhiên 256-bit chỉ lưu dạng SHA-256, dùng một lần và hết hạn sau 5 phút nếu chưa quét.
- Bệnh nhân duyệt hoặc từ chối yêu cầu; quyền được cấp theo phạm vi và thời hạn. Tạo phiên mới thu hồi các phiên trước.
- API kiểm tra vai trò, chủ sở hữu, bác sĩ được chỉ định, trạng thái và hạn phiên mỗi lần đọc hồ sơ. Thu hồi ở backend có hiệu lực với request tiếp theo.
- Bác sĩ chỉ nhận hồ sơ thuộc phạm vi đã được duyệt. Ghi chú cần bệnh nhân duyệt trước khi được lưu vào hồ sơ.
- Admin duyệt hoặc từ chối tài khoản bác sĩ, xem cảnh báo bảo mật đã ghi nhận và chạy kiểm tra chuỗi HMAC. Admin không có endpoint đọc nội dung sức khỏe.
- Mật khẩu lưu bằng BCrypt; JWT ngắn hạn 15 phút mang vai trò và phiên bản token. Đăng xuất tăng phiên bản ở máy chủ để thu hồi các access token cũ.
- Nội dung hồ sơ và ghi chú được mã hóa AES-GCM trước khi ghi vào database. Access token Android được giữ mã hóa bằng Android Keystore.
- H2 được dùng cho môi trường local. Profile MySQL và cấu hình `prod` có sẵn để kết nối database riêng.

## Cấu hình triển khai

Không dùng profile `local` cho môi trường thật. Profile `prod` yêu cầu các biến môi trường:

- `MEDIPASS_DB_URL`, `MEDIPASS_DB_USERNAME`, `MEDIPASS_DB_PASSWORD`
- `MEDIPASS_JWT_SECRET`, `MEDIPASS_AUDIT_SECRET`, `MEDIPASS_RECORD_KEY`
- `MEDIPASS_SMTP_HOST`, `MEDIPASS_SMTP_USERNAME`, `MEDIPASS_SMTP_PASSWORD`, `MEDIPASS_SMTP_FROM`

Các khóa phải được quản lý bên ngoài mã nguồn và đủ dài; cấu hình database phải dùng TLS. Profile `prod` đặt Hibernate ở chế độ `validate` và chạy Flyway. Schema ban đầu nằm ở `backend/src/main/resources/db/migration`; migration V2 thêm OTP email và trường lần khám có cấu trúc. Với database hiện hữu, Flyway baseline ở phiên bản 1 rồi chạy V2. Tài khoản mẫu không được seed ở profile này. Cấu hình Android release bằng Gradle properties `medipassApiBaseUrl` và `medipassCertificatePins` (các pin dạng `sha256/...`, phân cách dấu phẩy); cần thay host/pin ví dụ bằng giá trị của API production.

## Giới hạn hiện tại

Đăng ký OTP email, pinning tùy cấu hình release và Flyway đã có nền tảng triển khai. Các pin chỉ được bật khi cấu hình `medipassCertificatePins`; release chưa được ghim nếu để trống. Chưa có refresh-token rotation, đổi/quên mật khẩu, quản lý phiên thiết bị, xuất/xóa dữ liệu, tải ảnh tài liệu hoặc Room/SQLCipher offline. Sinh trắc học hiện là bước xác nhận cục bộ trên thiết bị; endpoint vẫn xác thực quyền bằng JWT và vai trò, không dùng sinh trắc học làm bằng chứng mới gửi lên máy chủ. Hãy chỉ dùng dữ liệu mẫu trong môi trường local. Sinh trắc học hiện là bước xác nhận cục bộ trên thiết bị; endpoint vẫn xác thực quyền bằng JWT và vai trò, không dùng sinh trắc học làm bằng chứng mới gửi lên máy chủ. Hãy chỉ dùng dữ liệu mẫu trong môi trường local.
