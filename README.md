# MediPass

MediPass là ứng dụng Android Compose và REST API Spring Boot cho sổ sức khỏe cá nhân, chia sẻ QR có giới hạn, duyệt bác sĩ và nhật ký truy cập.

> **Đây là bản đã vá sau kiểm thử.** Nhánh `main` chứa bản vá; nhánh `ban-goc` giữ nguyên mã gốc để so sánh.
>
> - Hướng dẫn cài đặt từng bước: [docs/HUONG_DAN_CAI_DAT.md](docs/HUONG_DAN_CAI_DAT.md)
> - Danh sách thay đổi: [docs/THAY_DOI_BAN_VA.md](docs/THAY_DOI_BAN_VA.md)
> - Báo cáo kiểm thử (Word): [docs/MediPass_Bao_cao_kiem_thu.docx](docs/MediPass_Bao_cao_kiem_thu.docx)
> - Kiểm thử API tự động: [tests/api](tests/api)

## Chạy bản local

Khởi động backend trong terminal:

```powershell
.\gradlew.bat :backend:bootRun
```

`bootRun` tự bật profile `local` ở cổng 8081 (khớp với bản debug Android). Backend dùng H2 lưu bền ở `backend/data/medipass` và tạo/cập nhật tài khoản mẫu khi khởi động. Không cần SMTP để khởi động; muốn gửi email OTP thì đặt `MEDIPASS_SMTP_HOST`, `MEDIPASS_SMTP_PORT`, `MEDIPASS_SMTP_USERNAME`, `MEDIPASS_SMTP_PASSWORD`, `MEDIPASS_SMTP_FROM` (với hộp thư giả như Mailpit, thêm `MEDIPASS_SMTP_AUTH=false` và `MEDIPASS_SMTP_STARTTLS=false`). Máy chủ không có profile mặc định: chạy jar mà không chọn profile sẽ dừng ngay, để tránh dùng nhầm khóa demo. Nếu đã chạy bản cũ, xóa `backend/data` một lần vì cột dữ liệu mã hóa đã được mở rộng.

Build Android:

```powershell
.\gradlew.bat :app:assembleDebug
```

APK nằm tại `app/build/outputs/apk/debug/app-debug.apk`. Bản debug trỏ tới `http://10.0.2.2:8081/` để dùng Android Emulator. Nếu chạy trên điện thoại thật, sửa `API_BASE_URL` trong `app/build.gradle.kts` thành địa chỉ LAN của máy chạy backend và cho phép kết nối trong mạng phát triển.

Tài khoản chỉ được seed trong profile local:

| Vai trò | Email | Mật khẩu |
| --- | --- | --- |
| Bệnh nhân | `minh.nguyen.medipass.demo@gmail.com` | `demo1234` |
| Bác sĩ đã duyệt | `tran.vanb.medipass.demo@gmail.com` | `demo1234` |
| Bác sĩ chờ duyệt | `nguyen.hai.an.medipass.demo@gmail.com` | `demo1234` |
| Admin | `admin.medipass.demo@gmail.com` | `demo1234` |

Các email này dùng làm định danh của tài khoản demo trong profile local. Đăng nhập ở app bằng email và mật khẩu. Backend lấy vai trò từ tài khoản đã lưu; giao diện không cho tự chọn quyền. Bác sĩ chờ duyệt không thể đăng nhập cho đến khi admin duyệt.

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

Các khóa phải được quản lý bên ngoài mã nguồn và đủ dài; cấu hình database phải dùng TLS. Profile `prod` đặt Hibernate ở chế độ `validate` và chạy Flyway. Các migration V1–V5 nằm tại `backend/src/main/resources/db/migration`; Flyway cần chạy đầy đủ từ V1 đến V5 (V5 mở rộng các cột mã hóa để lưu được tiếng Việt dài). Máy chủ prod từ chối khởi động nếu ba khóa ngắn hơn 32 byte, trùng nhau hoặc còn giá trị demo. Tài khoản mẫu chỉ được seed trong profile local. Cấu hình Android release bằng Gradle properties `medipassApiBaseUrl` và `medipassCertificatePins`; release yêu cầu HTTPS và ít nhất hai pin `sha256/...` (pin chính và dự phòng), nếu thiếu Gradle sẽ từ chối build.

## Giới hạn hiện tại

Đăng ký email OTP cần SMTP thật. Chưa có đổi/quên mật khẩu, xuất/xóa dữ liệu, tải ảnh tài liệu hoặc lưu offline bằng Room/SQLCipher. Khóa app, kiểm tra root/giả lập và chặn tapjacking là các biện pháp phía client; backend chưa dùng Play Integrity để attestation trạng thái thiết bị. Chỉ sử dụng dữ liệu mẫu trong profile local.
