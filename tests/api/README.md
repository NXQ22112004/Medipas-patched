# Kiểm thử API MediPass

Các script Python gọi thẳng REST API, đóng vai bệnh nhân, bác sĩ, admin và kẻ tấn công.

| Script | Số ca | Nội dung |
| --- | --- | --- |
| `flows.py` | 73 | Toàn bộ luồng: đăng nhập, đăng ký OTP, duyệt bác sĩ, hồ sơ, chia sẻ QR, ghi chú, nhật ký, refresh token, đăng xuất |
| `doctor_flows.py` | 42 | Vai trò bác sĩ (lỗi BS-01…BS-13): ẩn tên khi chưa đồng ý, tạo mã mới không cắt bác sĩ, chống gửi trùng ghi chú, ghi chú được duyệt mang tên bác sĩ, danh sách phiên/ghi chú của bác sĩ, lý do đóng phiên, admin thu hồi/duyệt lại, thông báo lỗi tiếng Việt |
| `doctor_edge.py` | 16 | Tình huống biên vai trò bác sĩ (BS2-07): 2 bác sĩ quét cùng mã, mã dán có khoảng trắng, ghi chú 3000/3001 ký tự, QR quá 5 phút và phiên hết giờ thật (sửa thời hạn trong H2), token cũ, giới hạn đoán mã. Cần `H2_JAR`, `H2_URL` (xem Bước 8.6) |
| `patient_admin_flows.py` | 49 | Vai trò bệnh nhân và admin (lỗi BN/AD/CH): hồ sơ thêm/sửa/xóa và chặn sửa hồ sơ người khác, chia sẻ, ghi chú, nhật ký, đăng xuất chỉ một máy, không dò được email qua đăng ký, admin duyệt/từ chối, cảnh báo có tài khoản, danh sách và mở khóa tài khoản |
| `patient_admin_races.py` | 19 | Bấm 2 lần và hai máy cùng lúc (Đồng ý/Từ chối/Thu hồi/Duyệt ghi chú), gửi lại sau mất mạng, dò email qua OTP, đoán OTP song song, dữ liệu quá dài |
| `edge.py` | 19–20 | Tấn công và trường hợp biên: tiếng Việt dài, quét QR đồng thời, chuỗi nhật ký khi ghi đồng thời, dò email, khóa tài khoản, OTP brute-force, tài khoản bị vô hiệu, endpoint ẩn, giới hạn tần suất |

Cách chạy: xem **Bước 8** trong [docs/HUONG_DAN_CAI_DAT.md](../../docs/HUONG_DAN_CAI_DAT.md).

Biến môi trường:

- `MEDIPASS_API`: địa chỉ máy chủ (mặc định `http://localhost:8081`).
- `MEDIPASS_MAILBOX`: thư mục hộp thư `aiosmtpd` để đọc mã OTP (mặc định `/tmp/mail/box`).
- `RATE_LIMIT_EXPECTED`: đặt bằng giới hạn đang cấu hình (ví dụ `30`) để `edge.py` thử thêm ca giới hạn tần suất.

Chỉ chạy trên máy chủ **local với dữ liệu sạch** (xóa `backend/data` trước). Script cố ý nhập sai mật khẩu và khóa tài khoản thử nghiệm.

Kết quả mong đợi trên bản đã vá: `flows.py` 73/73, `patient_admin_flows.py` 49/49, `doctor_flows.py` 42/42, `doctor_edge.py` 16/16, `edge.py` 18/19. Chạy `doctor_flows.py` trên dữ liệu sạch riêng (xóa `backend/data` rồi khởi động lại máy chủ), vì nó cần bác sĩ `nguyen.hai.an` còn ở trạng thái chờ duyệt. Ca `EDGE-DEVICE-SPOOF` là giới hạn đã biết: thông tin thiết bị trong nhật ký do app tự khai.
