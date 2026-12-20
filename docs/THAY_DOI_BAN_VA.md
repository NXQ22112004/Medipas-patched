# Thay đổi trong bản vá

Bản vá dựa trên commit gốc `dbfdccd` của `akongachay/Medipas`. Mã lỗi (L.., A..) khớp với [Báo cáo kiểm thử](MediPass_Bao_cao_kiem_thu.docx).

## Máy chủ (backend)

| Mã | Vấn đề | Sửa | Tệp chính |
| --- | --- | --- | --- |
| L01 | Mọi lỗi nghiệp vụ trả 401 rỗng do `/error` bị Spring Security chặn | Cho phép `/error`, trả kèm `message` tiếng Việt | `SecurityConfig`, `application.properties` |
| L02 | API đăng ký/OTP đòi đăng nhập | Mở công khai `POST /api/auth/register/otp` và `/register` | `SecurityConfig` |
| L03 | Thiếu SMTP thì máy chủ không khởi động; biến `MEDIPASS_SMTP_*` không có tác dụng ở local | `ObjectProvider<JavaMailSender>`, ánh xạ biến SMTP trong profile local, tắt health mail | `RegistrationService`, `application-local.properties` |
| L04 | Chuỗi nhật ký HMAC gãy khi ghi đồng thời | Ghi nhật ký trong giao dịch riêng (`REQUIRES_NEW`) và giữ khóa tới khi commit | `AuditService` |
| L05 | Mất sự kiện nhật ký và trạng thái hết hạn khi rollback | Như L04 + `noRollbackFor` cho `claim`, `sharedRecords`, `createNote` | `AuditService`, `ShareService` |
| L06 | Lỗi 500 khi lưu tiếng Việt dài (cột mã hóa quá hẹp) | Cột mã hóa chuyển sang `TEXT` + migration `V5` | `HealthRecord`, `DoctorNote`, `V5__widen_encrypted_columns.sql` |
| L07 | Profile mặc định `local` với khóa JWT công khai | Bỏ profile mặc định; tách `application-local.properties`; local dùng khóa JWT ngẫu nhiên nếu không đặt; prod kiểm tra cả 3 khóa (độ dài, trùng nhau, giá trị demo) | `application*.properties`, `JwtService`, `ProductionSecretGuard`, `backend/build.gradle.kts` |
| L08 | Đoán email qua thời gian phản hồi | Chạy BCrypt giả khi email không tồn tại hoặc tài khoản bị khóa | `AuthService` |
| L09 | Đoán email qua OTP (409) và khóa (423) | OTP luôn trả 202 (gửi thư báo cho chủ email đã có); khóa trả 401 như sai mật khẩu | `RegistrationService`, `AuthService` |
| L10 | Tài khoản bị vô hiệu vẫn refresh được | Kiểm tra `enabled` khi xoay token; admin từ chối bác sĩ thì thu hồi mọi phiên | `RefreshTokenService`, `AdminController` |
| L11 | Không giới hạn tần suất | Giới hạn 30 yêu cầu/phút/IP cho `POST /api/auth/*` (đổi bằng `MEDIPASS_AUTH_RATE_LIMIT`) | `AuthRateLimitFilter` |

Chưa xử lý (cần đổi thiết kế): **L12**, thông tin thiết bị do app tự khai. Ngoài ra, khi chạy nhiều máy chủ cần khóa chuỗi nhật ký ở CSDL và chuyển giới hạn tần suất sang bộ nhớ dùng chung.

## Ứng dụng Android

| Mã | Vấn đề | Sửa | Tệp |
| --- | --- | --- | --- |
| A01 | Mọi 401 hiện “Phiên đăng nhập hết hạn”, kể cả sai mật khẩu; không hiện lý do từ máy chủ | Đọc `message` của máy chủ; đăng nhập sai báo đúng; thêm thông báo cho 409/429/503 | `DemoAppState` |
| A02 | Bác sĩ đọc lại hồ sơ mỗi 15 giây làm nhật ký phình to | Chỉ tải khi đổi phiên hoặc bấm “Tải lại hồ sơ” | `DemoAppState`, `MediPassApp` |
| A03 | Thẻ ghi chú ghi cứng “BS. Trần Văn B” | Hiện tên bác sĩ từ máy chủ | `DemoAppState`, `MediPassApp` |
| A04 | Hộp thoại đăng ký đóng ngay cả khi lỗi; báo “đã gửi OTP” cả khi lỗi | Chỉ đóng/đổi trạng thái khi máy chủ báo thành công | `DemoAppState`, `MediPassApp` |
| A05 | Hết phiên nhưng vẫn ở màn hình chính | Gặp 401 khi đã đăng nhập thì đăng xuất cục bộ về màn hình đăng nhập | `DemoAppState` |
| A06 | Nút nhạy cảm im lặng khi không có sinh trắc học | Hiện thông báo; tự tạo lại khóa khi vân tay thay đổi | `MainActivity` |

Chưa xử lý (ưu tiên thấp): A07 (chỉ hiện một phiên), A08 (QR mất khi mở lại app).

> Lưu ý: phần Android **chưa được build** trong môi trường kiểm thử (không tải được Android SDK). Hãy build bằng Android Studio và báo lại nếu có lỗi biên dịch.

## Kiểm thử

- Unit test backend: 3/3 (đã cập nhật `AuditServiceTest` cho hàm khởi tạo mới).
- `tests/api/flows.py`: 73/73 (bản gốc: 38/73).
- `tests/api/edge.py`: 18/19 (bản gốc: 8/20).
