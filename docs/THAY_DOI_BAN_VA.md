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

### Lần kiểm thử 23/12/2026 (bệnh nhân, admin, đăng ký)

Các lỗi dưới đây được tái hiện trên máy chủ đang chạy thật trước khi sửa (trừ phần ghi rõ ở BN2-02) và kiểm tra lại sau khi sửa. Script: `tests/api/patient_admin_races.py`.

| Mã | Vấn đề | Sửa | Tệp |
| --- | --- | --- | --- |
| OTP-03 | Chưa cấu hình SMTP nhưng máy chủ vẫn báo “đã gửi mã” (202), thư không bao giờ tới | Kiểm tra cấu hình, trả 503 “Máy chủ chưa cấu hình gửi email” | `MailDispatcher` |
| OTP-04 | Thư đầu tiên sau khi khởi động mất gần 10 giây trên Windows do Java tra tên máy | Đặt sẵn tên máy và địa chỉ gửi cho thư viện mail | `application-local/prod.properties` |
| BN2-01 | Dò được email đã có tài khoản: xin OTP 2 lần, nhập sai mã, hoặc đo thời gian | Email đã có và chưa có đi cùng một đường xử lý | `RegistrationService` |
| BN2-02 | Đoán OTP song song vượt được giới hạn 5 lần (đã tái hiện); đăng ký 2 lần cùng lúc không được xếp hàng (chỉ đọc mã) | Khóa dòng OTP khi xử lý | `RegistrationService` |
| BN2-03 | Mật khẩu dài hơn 72 byte gây lỗi 500 | Báo lỗi 400 rõ ràng | `RegistrationService` |
| BN2-04 | Thu hồi hoặc Từ chối trùng lúc Đồng ý: báo thành công nhưng phiên vẫn mở | Khóa dòng phiên chia sẻ | `ShareService` |
| BN2-05 | Duyệt ghi chú 2 lần cùng lúc tạo 2 hồ sơ | Khóa dòng ghi chú | `ShareService` |
| BN2-06 | Mất phản hồi rồi bấm Lưu lại tạo hồ sơ trùng | Nội dung y hệt trong 2 phút được coi là gửi lại | `PatientRecordService` |
| BN2-07 | Nhận ngày khám năm 26 hoặc 50 năm sau | Chỉ nhận từ 01/01/1900 tới hiện tại | `PatientRecordService` |
| MC2-01 | Lỗi 500 trả câu lệnh SQL về máy khách; email quá dài gây lỗi 500 | Thông báo chung, chi tiết chỉ ghi log; giới hạn email 190 ký tự | `ApiErrorHandler`, `ApiDtos` |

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

## Giao diện mới (nhánh `giao-dien-moi`, không đổi máy chủ)

- Mỗi loại hồ sơ có một màu, dùng thống nhất ở Tổng quan, Hồ sơ, Chia sẻ và màn hình bác sĩ. Mỗi vai trò có màu đầu trang riêng: bệnh nhân xanh lá, bác sĩ xanh dương, admin tím.
- Tổng quan là chồng bìa hồ sơ, chạm vào bìa để mở đúng loại. Hồ sơ là dòng thời gian theo ngày khám.
- Thẻ khẩn cấp (dị ứng, thuốc, bệnh nền) nằm sau khóa ứng dụng. Chỉ lựa chọn bật/tắt từng mục được lưu trên máy, không lưu nội dung hồ sơ.
- `MediPassApp.kt` được tách theo vai trò vào `ui/patient`, `ui/doctor`, `ui/admin`. Màu và font sửa ở `ui/theme`, tên và màu loại hồ sơ ở `ui/components/RecordTypes.kt` (trường `scope` phải khớp với máy chủ).
- Font Baloo 2 và Be Vietnam Pro dùng giấy phép OFL, xem `docs/fonts`.
