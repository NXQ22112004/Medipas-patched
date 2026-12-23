# Hướng dẫn cài đặt và chạy thử MediPass (bản đã vá)

Tài liệu này hướng dẫn **từng bước**, dành cho người chưa từng chạy dự án Android + Spring Boot. Làm lần lượt từ Bước 1 đến Bước 8. Các lệnh viết cho **Windows (PowerShell)**; lệnh cho macOS/Linux ghi ngay bên dưới khi khác.

> Mất khoảng 30–60 phút cho lần đầu (phần lớn là thời gian tải Android Studio và thư viện).

---

## Mục lục

1. Chuẩn bị máy tính
2. Cài Git và tải mã nguồn
3. Cài Java 17 (JDK)
4. Chạy máy chủ (backend)
5. (Tùy chọn) Bật gửi email OTP để thử đăng ký
6. Cài Android Studio và chạy ứng dụng
7. Đăng nhập thử và đi hết các luồng
8. Chạy kiểm thử tự động
9. Danh sách kiểm tra các lỗi đã vá
10. Lỗi thường gặp và cách xử lý
11. Triển khai thật (profile `prod`)

---

## Bước 1. Chuẩn bị máy tính

| Yêu cầu | Tối thiểu | Khuyên dùng |
| --- | --- | --- |
| Hệ điều hành | Windows 10 64-bit, macOS 12, Ubuntu 22.04 | Windows 11 / macOS mới nhất |
| RAM | 8 GB | 16 GB (máy ảo Android tốn RAM) |
| Ổ cứng trống | 15 GB | 30 GB |
| Mạng | Cần Internet cho lần chạy đầu | |
| Ảo hóa CPU | Bật **Virtualization (VT-x/AMD-V)** trong BIOS để chạy máy ảo Android | |

---

## Bước 2. Cài Git và tải mã nguồn

1. Tải Git tại <https://git-scm.com/downloads> và cài với các lựa chọn mặc định.
2. Mở **PowerShell** (bấm Start, gõ `PowerShell`), kiểm tra:
   ```powershell
   git --version
   ```
   Thấy dòng `git version 2.x` là được.
3. Kho `NXQ22112004/Medipas-patched` là **kho riêng tư**. Chủ kho cần vào GitHub → kho → **Settings → Collaborators → Add people** để mời từng thành viên. Thành viên mở email và bấm chấp nhận lời mời.
4. Tải mã về máy (chọn thư mục không có dấu tiếng Việt và khoảng trắng, ví dụ `E:\code`):
   ```powershell
   mkdir E:\code
   cd E:\code
   git clone -b main https://github.com/NXQ22112004/Medipas-patched.git
   cd Medipas-patched
   ```
   > Toàn bộ hướng dẫn dùng ổ **E:** (thư mục `E:\code`). Nếu máy không có ổ E, thay `E:` bằng ổ bạn muốn ở mọi lệnh.

   Khi Git hỏi đăng nhập, chọn **Sign in with your browser**. Nếu dùng dòng lệnh thuần, mật khẩu là một **Personal Access Token** (GitHub → Settings → Developer settings → Personal access tokens), không phải mật khẩu GitHub.

> Nhánh `main` là **bản đã vá**. Nhánh `ban-goc` là bản gốc để so sánh: `git checkout ban-goc`, quay lại bằng `git checkout main`.

---

## Bước 3. Cài Java 17 (JDK)

1. Tải **Eclipse Temurin 17 (LTS)** tại <https://adoptium.net/temurin/releases/?version=17>. Chọn đúng hệ điều hành, gói `.msi` (Windows) hoặc `.pkg` (macOS).
2. Khi cài trên Windows, tick **Set JAVA_HOME variable** và **Add to PATH**.
3. **Đóng PowerShell, mở lại**, rồi kiểm tra:
   ```powershell
   java -version
   ```
   Thấy `openjdk version "17..."` là được.

> Nếu máy đã có Java khác (21, 8…), Gradle vẫn có thể tự tải đúng bản 17 lúc build. Nhưng cài sẵn JDK 17 giúp tránh lỗi.

---

## Bước 4. Chạy máy chủ (backend)

1. Trong thư mục `Medipas-patched`, chạy:
   ```powershell
   .\gradlew.bat :backend:bootRun
   ```
   macOS/Linux: `./gradlew :backend:bootRun`
2. Lần đầu Gradle tải thư viện mất vài phút. Chờ tới khi thấy dòng:
   ```
   The following 1 profile is active: "local"
   Started MediPassBackendApplication in ... seconds
   ```
   **Để nguyên cửa sổ này.** Đóng nó là máy chủ tắt.
3. Mở trình duyệt, vào <http://localhost:8081/actuator/health>. Thấy `{"status":"UP"}` là máy chủ đã chạy.

Những điều cần biết:

- Lệnh `bootRun` tự dùng profile **local**: CSDL H2 lưu ở `backend/data/`, tự tạo 4 tài khoản demo, cổng **8081**.

- **Khi chưa chọn profile, máy chủ cố ý không chạy.** Việc này tránh vô tình đưa khóa demo lên môi trường thật.

- Muốn xóa sạch dữ liệu để làm lại từ đầu: tắt máy chủ (Ctrl+C), xóa thư mục `backend\data`, rồi chạy lại.

- **Nếu trước đây đã chạy bản gốc, phải xóa `backend\data` một lần**, vì bản vá mở rộng các cột dữ liệu mã hóa (sửa lỗi lưu tiếng Việt dài).

- Để tắt máy chủ, bấm **Ctrl + C** trong cửa sổ PowerShell.

---

## Bước 5. (Tùy chọn) Bật gửi email OTP để thử đăng ký

Không có SMTP thì máy chủ vẫn chạy bình thường, chỉ có nút “Gửi mã OTP” báo lỗi 503. Cách dễ nhất để thử là dùng **Mailpit**, một hộp thư giả chạy trên máy bạn.

### Cách A – Mailpit (khuyên dùng để kiểm thử)

1. Tải Mailpit tại <https://github.com/axllent/mailpit/releases>. Windows chọn `mailpit-windows-amd64.zip`, giải nén ra `mailpit.exe`.
2. Chạy `mailpit.exe`. Nó mở SMTP ở cổng **1025** và trang web xem thư ở <http://localhost:8025>.
3. Tắt máy chủ MediPass (Ctrl+C), rồi chạy lại **trong cùng cửa sổ PowerShell** với các biến sau:
   ```powershell
   $env:MEDIPASS_SMTP_HOST="localhost"
   $env:MEDIPASS_SMTP_PORT="1025"
   $env:MEDIPASS_SMTP_AUTH="false"
   $env:MEDIPASS_SMTP_STARTTLS="false"
   .\gradlew.bat :backend:bootRun
   ```
   macOS/Linux: `MEDIPASS_SMTP_HOST=localhost MEDIPASS_SMTP_PORT=1025 MEDIPASS_SMTP_AUTH=false MEDIPASS_SMTP_STARTTLS=false ./gradlew :backend:bootRun`
4. Khi đăng ký trên app, mở <http://localhost:8025> để xem mã OTP 6 số.

### Cách B – Gmail thật

1. Bật xác minh 2 bước cho tài khoản Gmail, rồi tạo **App Password** tại <https://myaccount.google.com/apppasswords>.
2. Đặt biến rồi chạy máy chủ:
   ```powershell
   $env:MEDIPASS_SMTP_HOST="smtp.gmail.com"
   $env:MEDIPASS_SMTP_PORT="587"
   $env:MEDIPASS_SMTP_USERNAME="ban@gmail.com"
   $env:MEDIPASS_SMTP_PASSWORD="mat-khau-ung-dung-16-ky-tu"
   $env:MEDIPASS_SMTP_FROM="ban@gmail.com"
   .\gradlew.bat :backend:bootRun
   ```

> **Thư OTP tới chậm?** Từ bản sửa OTP-01/OTP-02, máy chủ trả lời app ngay (dưới 1 giây) rồi mới gửi thư ở chế độ nền, nên ô nhập mã luôn hiện và app không bị treo. Thời gian thư tới hộp thư là do Gmail quyết định (thường vài giây, đôi khi 1–2 phút) và thư có thể rơi vào mục **Spam/Quảng cáo**. Nếu Gmail từ chối gửi (sai App Password…), máy chủ ghi `Mail sending failed` trong log và cho bấm gửi lại ngay. Có thể chỉnh thời gian chờ SMTP bằng `MEDIPASS_SMTP_CONNECT_TIMEOUT_MS` (mặc định 10000) và `MEDIPASS_SMTP_TIMEOUT_MS` (mặc định 30000).

---

## Bước 6. Cài Android Studio và chạy ứng dụng

### 6.1. Cài Android Studio

1. Tải tại <https://developer.android.com/studio> và cài với lựa chọn **Standard**. Trình cài tự tải Android SDK và trình giả lập (emulator).
2. Mở Android Studio → **Open** → chọn thư mục `Medipas-patched` (thư mục gốc, không phải `app`).
3. Chờ thanh dưới cùng chạy xong **Gradle Sync** (lần đầu 5–15 phút). Nếu được hỏi *Trust project*, chọn **Trust**.
   - Nếu báo thiếu SDK 36: **Tools → SDK Manager** → tick **Android 16 (API 36)** → Apply.
   - Nếu báo sai JDK: **File → Settings → Build, Execution, Deployment → Build Tools → Gradle → Gradle JDK** → chọn **17**.

### 6.1b. (Tùy chọn) Để SDK, máy ảo và thư viện Gradle trên ổ E
Các thành phần này nặng hàng chục GB và mặc định nằm ở ổ C. Muốn chuyển sang ổ E:

1. Android Studio → **File → Settings → Languages & Frameworks → Android SDK** → *Android SDK Location*: chọn `E:\Android\Sdk` → Apply (Android Studio tự tải/chuyển SDK).
2. Đặt biến môi trường cho người dùng (chạy 1 lần trong PowerShell, rồi **khởi động lại Android Studio và PowerShell**):
   ```powershell
   [Environment]::SetEnvironmentVariable("ANDROID_AVD_HOME", "E:\Android\avd", "User")
   [Environment]::SetEnvironmentVariable("GRADLE_USER_HOME", "E:\gradle", "User")
   ```
   `ANDROID_AVD_HOME` là nơi lưu máy ảo; `GRADLE_USER_HOME` là nơi Gradle lưu thư viện tải về.

### 6.2. Tạo máy ảo Android

1. **Tools → Device Manager → Create Virtual Device** (hoặc dấu **+**).
2. Chọn **Pixel 8** → Next → chọn bản **API 35 hoặc 36** (bấm biểu tượng tải nếu chưa có) → Finish.
3. Bấm ▶ để mở máy ảo.

### 6.3. Chạy app

1. **Bước 4 phải đang chạy** (máy chủ ở cổng 8081).
2. Trên thanh công cụ, chọn cấu hình **app** và máy ảo vừa tạo, rồi bấm **Run ▶** (Shift+F10).
3. App mở ra màn hình đăng nhập MediPass.

Bản debug tự kết nối tới `http://10.0.2.2:8081/`. Với máy ảo, `10.0.2.2` chính là máy tính của bạn.

Cách khác, build file APK bằng dòng lệnh:
```powershell
.\gradlew.bat :app:assembleDebug
```
File nằm ở `app\build\outputs\apk\debug\app-debug.apk`. Kéo thả file vào cửa sổ máy ảo để cài.

### 6.4. Bật vân tay trên máy ảo (bắt buộc cho thao tác nhạy cảm)
Tạo QR, đồng ý chia sẻ, thu hồi và admin duyệt bác sĩ đều yêu cầu **sinh trắc học mạnh**. Máy ảo chưa có vân tay nên cần bật vân tay giả:

1. Trong máy ảo: **Settings → Security & privacy → Device unlock → Screen lock** → đặt **PIN**.
2. Sau đó vào **Fingerprint Unlock → Add fingerprint**.
3. Khi máy ảo bảo chạm cảm biến: bấm **⋯ (Extended controls)** ở thanh bên máy ảo → **Fingerprint** → **Touch sensor**. Lặp lại đến khi thêm xong.
4. Mỗi khi app hỏi vân tay, vào lại **Extended controls → Fingerprint → Touch sensor**.

> Bản vá thêm thông báo rõ ràng khi máy chưa có sinh trắc học. Trước đây nút chỉ “không làm gì”.

### 6.5. Chạy trên điện thoại thật (tùy chọn)

1. Điện thoại và máy tính phải dùng **cùng mạng Wi-Fi**.
2. Xem IP của máy tính: chạy `ipconfig` trong PowerShell, lấy dòng *IPv4 Address*, ví dụ `192.168.1.20`.
3. Sửa `app/build.gradle.kts`, trong khối `debug`: `"http://192.168.1.20:8081/"`.
4. Cho phép cổng 8081 qua Windows Firewall (Windows Security → Firewall → Advanced settings → Inbound Rules → New Rule → Port → TCP 8081 → Allow).
5. Bật **Developer options → USB debugging** trên điện thoại, cắm cáp, rồi bấm Run ▶ trong Android Studio.

### 6.6. Quét QR khi chỉ có máy ảo
Cần 2 thiết bị: một máy đăng nhập bệnh nhân để hiện QR, một máy đăng nhập bác sĩ để quét. Có 3 cách:

- 1 máy ảo + 1 điện thoại thật (dễ nhất).

- 2 máy ảo: máy ảo bác sĩ dùng camera ảo (Extended controls → Camera) hoặc webcam (Device Manager → Edit → Advanced → Back camera: *Webcam0*), rồi đưa QR trên màn hình vào webcam.

- Kiểm thử luồng QR qua API bằng script ở Bước 8.

---

## Bước 7. Đăng nhập thử và đi hết các luồng

Tài khoản demo (chỉ có ở profile local), mật khẩu chung **`demo1234`**:

| Vai trò | Email |
| --- | --- |
| Bệnh nhân | `minh.nguyen.medipass.demo@gmail.com` |
| Bác sĩ đã duyệt | `tran.vanb.medipass.demo@gmail.com` |
| Bác sĩ chờ duyệt | `nguyen.hai.an.medipass.demo@gmail.com` |
| Admin | `admin.medipass.demo@gmail.com` |

Kịch bản đề xuất:

1. **Bệnh nhân** → tab *Chia sẻ* → chọn *Dị ứng* + *Thuốc đang dùng*, 15 phút, bật *Cho phép ghi chú* → **Tạo mã QR** (xác thực vân tay).
2. **Bác sĩ** (thiết bị thứ hai) → tab *Quét QR* → quét mã.
3. **Bệnh nhân** thấy “Yêu cầu chia sẻ hồ sơ” kèm tên bác sĩ → **Đồng ý**.
4. **Bác sĩ** → tab *Đang xem* thấy đúng 2 mục. Nút **Tải lại hồ sơ** là tính năng mới.
5. **Bác sĩ** → tab *Ghi chú* → gửi ghi chú. **Bệnh nhân** thấy thẻ ghi chú với **đúng tên bác sĩ** → Duyệt.
6. **Bệnh nhân** → *Thu hồi quyền truy cập*. Bác sĩ tải lại thì bị báo phiên hết hiệu lực.
7. **Admin** → tab *Bác sĩ* → duyệt `nguyen.hai.an...`. Tab *Toàn vẹn* → chạy kiểm tra chuỗi HMAC (phải “hợp lệ”). Tab *Cảnh báo* → thấy cảnh báo đăng nhập sai / QR bị từ chối.
8. **Đăng ký mới** (cần Bước 5): màn hình đăng nhập → *Tạo tài khoản mới* → Gửi mã OTP → nhập mã từ Mailpit → Đăng ký.

---

## Bước 8. Chạy kiểm thử tự động

### 8.1. Unit test của máy chủ
```powershell
.\gradlew.bat :backend:test
```
Kết quả: `BUILD SUCCESSFUL`. Báo cáo HTML nằm ở `backend\build\reports\tests\test\index.html`.

### 8.2. Kiểm thử API toàn luồng (93 ca)
Script đóng vai bệnh nhân, bác sĩ, admin và kẻ tấn công, gọi thẳng vào máy chủ.

1. Cài **Python 3.10+** tại <https://www.python.org/downloads/> (tick **Add python.exe to PATH**).
2. Cài thư viện:
   ```powershell
   pip install requests aiosmtpd
   ```
3. **Cửa sổ 1** – chạy hộp thư giả để script đọc được mã OTP:
   ```powershell
   mkdir E:\code\mailbox
   python -m aiosmtpd -n -l localhost:2525 -c aiosmtpd.handlers.Mailbox E:\code\mailbox
   ```
4. **Cửa sổ 2** – chạy máy chủ với dữ liệu sạch. Nâng giới hạn tần suất lên vì script đăng nhập rất nhiều lần:
   ```powershell
   cd E:\code\Medipas-patched
   Remove-Item -Recurse -Force backend\data -ErrorAction SilentlyContinue
   $env:MEDIPASS_SMTP_HOST="localhost"; $env:MEDIPASS_SMTP_PORT="2525"
   $env:MEDIPASS_SMTP_AUTH="false"; $env:MEDIPASS_SMTP_STARTTLS="false"
   $env:MEDIPASS_AUTH_RATE_LIMIT="1000"
   .\gradlew.bat :backend:bootRun
   ```
5. **Cửa sổ 3** – chạy script (chờ máy chủ báo *Started*):
   ```powershell
   cd E:\code\Medipas-patched\tests\api
   $env:MEDIPASS_MAILBOX="E:\code\mailbox"
   python flows.py
   python edge.py
   ```
6. Kết quả mong đợi trên bản đã vá:
   - `flows.py`: **73 / 73**
   - `edge.py`: **18 / 19**. Ca `EDGE-DEVICE-SPOOF` là giới hạn đã biết (thông tin thiết bị do app tự khai), chưa phải lỗi chức năng.
   - Chi tiết từng ca nằm trong `results1.json` và `results2.json`.

> Muốn tái hiện lỗi gốc để so sánh: `git checkout ban-goc`, xóa `backend\data`, chạy máy chủ bằng lệnh trong README của nhánh đó (cổng 8081), rồi chạy lại 2 script. Bản gốc sẽ có nhiều ca thất bại.

### 8.3. Thử giới hạn tần suất đăng nhập
Chạy máy chủ **không** đặt `MEDIPASS_AUTH_RATE_LIMIT` (mặc định 30 lần/phút/IP). Gửi hơn 30 yêu cầu đăng nhập trong 1 phút: từ lần thứ 31, máy chủ trả **429**.

### 8.4. Kiểm thử API vai trò bác sĩ (42 ca)
Xóa `backend\data`, khởi động lại máy chủ như bước 8.2, rồi:
```powershell
cd E:\code\Medipas-patched\tests\api
python doctor_flows.py
```
Kết quả mong đợi: **42 / 42**.

### 8.5. Kiểm thử giao diện app bác sĩ với máy chủ thật
Bài `DoctorFlowE2ETest` mở app thật (chạy trên JVM bằng Robolectric, không cần máy ảo), đăng nhập bằng bác sĩ demo và bấm từng nút như người dùng: nhập mã tay, xoay màn hình, bệnh nhân đồng ý / thu hồi / từ chối, hai bệnh nhân cùng lúc, gửi ghi chú.

1. Chạy máy chủ (bước 4, cổng 8081).
2. Tạo một bệnh nhân thứ hai trên app (ví dụ `le.thi.hai@test.vn`, tên *Lê Thị Hai*).
3. Chạy:
   ```powershell
   $env:MEDIPASS_E2E_BASE_URL="http://localhost:8081/"
   $env:MEDIPASS_E2E_PATIENT2="le.thi.hai@test.vn:matkhau-cua-ban"
   .\gradlew.bat :app:testDebugUnitTest
   ```
Không đặt hai biến này thì bài kiểm thử tự bỏ qua. Bài dùng kho khóa giả và không thử vân tay hay camera; những phần đó vẫn cần thử trên máy ảo hoặc điện thoại.

> Bản **debug** không bật chặn chụp màn hình (`FLAG_SECURE`) để chiếu demo được, và màn hình mã QR có nút *Sao chép mã (bản debug)* để dán vào ô *Nhập mã thủ công* của bác sĩ trên máy ảo. Bản release vẫn chặn chụp màn hình và không có nút này.

### 8.6. Tình huống biên của bác sĩ: camera, xoay máy, mở lại app, mất mạng, bấm 2 lần, hết giờ
Bài `DoctorEdgeCasesE2ETest` (8 bài) chạy app bác sĩ thật trên Robolectric với máy chủ thật. Mất mạng được giả lập bằng một bộ chuyển tiếp nằm giữa app và máy chủ. Phiên hết giờ được rút ngắn bằng cách sửa cơ sở dữ liệu H2, nên phải chạy máy chủ với H2 ở chế độ `AUTO_SERVER`:
```powershell
$env:SPRING_DATASOURCE_URL="jdbc:h2:file:./data/medipass;AUTO_SERVER=TRUE"
.\gradlew.bat :backend:bootRun
```
Chạy **từng bài một** (khi chạy chung một lần, bài sau có thể dùng lại trạng thái đăng nhập của bài trước):
```powershell
$env:MEDIPASS_E2E_BASE_URL="http://localhost:8081/"
$env:MEDIPASS_E2E_PATIENT2="le.thi.hai@test.vn:matkhau-cua-ban"
$env:MEDIPASS_E2E_H2_JAR="<đường dẫn tới h2-*.jar>"
$env:MEDIPASS_E2E_H2_URL="jdbc:h2:file:E:/code/Medipas-patched/backend/data/medipass;AUTO_SERVER=TRUE"
.\gradlew.bat :app:testDebugUnitTest --tests "*DoctorEdgeCasesE2ETest.losingTheNetwork"
```
Tên các bài: `cameraButtonScanResultAndBackground`, `rotationKeepsWhatTheDoctorWasDoing`, `closingAndReopeningTheApp`, `losingTheNetwork`, `doubleTaps`, `sessionReallyExpires`, `switchingDoctorAccountsDoesNotLeakPatients`, `emptyScreensSayWhatToDo`. Kiểm thử máy chủ tương ứng: `python doctor_edge.py`, với biến `H2_JAR` và `H2_URL`.

> Máy chủ giới hạn mỗi bác sĩ **10 lần nhập sai mã mỗi phút** (`app.security.claim-failures-per-minute`). Chạy `doctor_edge.py` xong, cần chờ 1 phút trước khi chạy bài giao diện với cùng bác sĩ.

### 8.7. Bệnh nhân và admin: mọi màn hình, xoay máy, mở lại app, mất mạng, bấm 2 lần
Bài `PatientAdminE2ETest` (8 bài) chạy app thật trên Robolectric với máy chủ thật, giống 8.6. Bài đăng ký đọc mã OTP từ hộp thư `aiosmtpd`, nên cần thêm biến `MEDIPASS_E2E_MAILBOX`. Mỗi bài nên chạy trên **dữ liệu sạch** (xóa `backend/data`, khởi động lại máy chủ):
```powershell
$env:MEDIPASS_E2E_BASE_URL="http://localhost:8081/"
$env:MEDIPASS_E2E_PATIENT2="le.thi.hai@test.vn:matkhau-cua-ban"
$env:MEDIPASS_E2E_MAILBOX="E:/mail/box"
.\gradlew.bat :app:testDebugUnitTest --tests "*PatientAdminE2ETest.patientShareFlow"
```
Tên các bài: `patientEveryScreenSpeaksVietnamese`, `patientRecords`, `patientShareFlow`, `patientOfflineAndReopen`, `patientRegistrationAndLogout`, `doctorRegistrationWithOtp`, `registrationOtpOffline`, `adminEveryScreen`. Kiểm thử máy chủ tương ứng: `python patient_admin_flows.py` (49 ca).

> Robolectric không vẽ cửa sổ hộp thoại, nên bài kiểm thử tự đo và vẽ lại hộp thoại trước mỗi bước (hàm `pump()`); nếu viết bài mới có hộp thoại, hãy dùng các hàm trợ giúp có sẵn trong file.

---

## Bước 9. Danh sách kiểm tra các lỗi đã vá

Dùng bảng này để nhóm tự xác nhận từng lỗi đã được sửa. Mã lỗi khớp với *Báo cáo kiểm thử*.

| Mã | Lỗi cũ | Cách kiểm tra trên bản vá | Kết quả mong đợi |
| --- | --- | --- | --- |
| L01 | Mọi lỗi trả 401 rỗng | Đăng nhập bác sĩ chờ duyệt | App báo “Tài khoản bác sĩ đang chờ admin duyệt” (HTTP 403) |
| L02 | Không đăng ký được | Tạo tài khoản mới trên app | Nhận OTP, đăng ký thành công |
| L03 | Thiếu SMTP thì máy chủ không chạy | Chạy `bootRun` không đặt biến SMTP | Máy chủ chạy; gửi OTP báo 503 |
| L04 | Chuỗi nhật ký gãy khi đồng thời | `edge.py` ca `CHAIN-RACE` | Chuỗi HMAC hợp lệ |
| L05 | Mất cảnh báo QR sai | Bác sĩ quét QR đã dùng → Admin xem Cảnh báo | Có `QR_REJECTED` |
| L06 | Lỗi 500 với tiếng Việt dài | Thêm hồ sơ 3000 ký tự có dấu | Lưu thành công |
| L07 | Khóa demo công khai, profile mặc định local | Chạy jar không chọn profile; `flows.py` ca `SEC-01` | Không chạy được; không giả mạo được JWT |
| L08 | Đoán email qua thời gian | `edge.py` ca `ENUM-TIME2` | Thời gian gần bằng nhau |
| L09 | Đoán email qua OTP/khóa | Xin OTP cho email đã có; khóa tài khoản | Đều trả 202 / 401 như email lạ |
| L10 | Tài khoản bị vô hiệu vẫn refresh | `edge.py` ca `DISABLED-REFRESH` | 401 |
| L11 | Không giới hạn tần suất | Bước 8.3 | 429 sau 30 lần/phút |
| A01 | Sai mật khẩu báo “phiên hết hạn” | Đăng nhập sai mật khẩu | “Email hoặc mật khẩu không đúng” |
| A02 | Bác sĩ đọc hồ sơ mỗi 15 giây | Để bác sĩ mở tab Đang xem 1 phút, xem nhật ký bệnh nhân | Không phát sinh `HEALTH_RECORD_READ` mới mỗi 15 giây |
| A03 | Tên bác sĩ ghi cứng | Bác sĩ khác gửi ghi chú | Thẻ hiện đúng tên bác sĩ gửi |
| A04 | Hộp thoại đăng ký tự đóng khi lỗi | Nhập sai OTP | Hộp thoại giữ nguyên, báo lỗi |
| A05 | Hết phiên vẫn ở màn hình chính | Đăng xuất ở thiết bị khác / chờ refresh hết hạn | App về màn hình đăng nhập |
| A06 | Nút nhạy cảm im lặng khi không có vân tay | Máy ảo chưa thêm vân tay → Tạo QR | Hiện thông báo hướng dẫn |
| BS-01 | Bác sĩ chỉ thấy một bệnh nhân, dễ gửi ghi chú nhầm người | Hai bệnh nhân cùng chia sẻ cho một bác sĩ | Tab Đang xem có *Đổi bệnh nhân*; bệnh nhân thứ hai không chiếm màn hình; tab Ghi chú chọn rõ người nhận |
| BS-02 | Không demo được trên máy ảo / khi chiếu màn hình | Bản debug: bệnh nhân bấm *Sao chép mã (bản debug)*, bác sĩ dán vào ô *Mã chia sẻ* | Gửi yêu cầu được; màn hình không đen. Bản release vẫn chặn chụp |
| BS-03 | Yêu cầu đang chờ bị quên khi xoay máy / mở lại app | Gửi mã rồi xoay máy hoặc mở lại app | Vẫn hiện *Đang chờ bệnh nhân xác nhận* |
| BS-04 | Bệnh nhân tạo mã mới cắt bác sĩ đang xem | Bác sĩ đang xem, bệnh nhân tạo mã mới | Bác sĩ vẫn đọc tiếp; chỉ mã cũ chưa ai dùng bị hủy |
| BS-05 | Hồ sơ thiếu chẩn đoán, nơi khám, ngày khám | Mở hồ sơ ở tab Đang xem | Hiện đủ chẩn đoán, cơ sở, bác sĩ, ngày khám, ngày ghi nhận |
| BS-06 | Ghi chú gửi trùng, không biết đã duyệt chưa | Gửi cùng nội dung 2 lần; bệnh nhân duyệt | Lần 2 bị chặn; ô nhập tự xóa; danh sách ghi chú hiện *Chờ duyệt / Đã duyệt / Bệnh nhân đã từ chối* |
| BS-07 | Ghi chú đã duyệt mất tên bác sĩ | Bệnh nhân duyệt ghi chú | Hồ sơ mới ghi *BS. Trần Văn B · Phòng khám B* và ngày khám |
| BS-08 | Lỗi tiếng Anh kỹ thuật | Nhập mã sai, gửi ghi chú rỗng | Thông báo tiếng Việt |
| BS-09 | Admin không duyệt lại / thu hồi được bác sĩ | Admin → Duyệt bác sĩ | Thấy mọi bác sĩ kèm trạng thái; có *Duyệt lại* và *Thu hồi quyền*; thu hồi đóng mọi phiên của bác sĩ đó và bác sĩ đăng nhập được báo lý do |
| BS-10 | Bác sĩ không được báo kết quả yêu cầu | Bệnh nhân đồng ý / từ chối / thu hồi | App bác sĩ hiện thông báo tương ứng |
| BS-11 | Hết giờ vẫn thấy hồ sơ; hồ sơ mới không tự hiện | Chờ phiên hết giờ | Hồ sơ biến mất ngay khi đồng hồ về 0; có gợi ý *Tải lại hồ sơ* |
| BS-12 | Lộ tên bệnh nhân trước khi đồng ý | Gửi mã, chưa đồng ý | Chưa hiện tên bệnh nhân |
| BS-13 | Khung trống, quét mã tranh chấp với đồng bộ | Mở tab Quét QR; quét mã ngay lúc app đồng bộ | Không còn khung trống; yêu cầu không bị ghi đè thành “hết hạn” |
| BS2-01 | Bấm “Mở camera quét QR” làm app văng | Bấm nút trên máy ảo | Mở màn hình quét, không văng |
| BS2-02 | Mở app khi mất mạng bị đăng xuất | Bật chế độ máy bay, mở app, rồi tắt chế độ máy bay | Hiện “Không kết nối được máy chủ”, có mạng thì tự vào lại, không phải gõ mật khẩu |
| BS2-03 | Tắt hẳn app rồi mở lại không bị khóa | Vuốt tắt app, mở lại | Màn hình “Ứng dụng đã khóa”, phải mở khóa mới thấy hồ sơ |
| BS2-04 | Mất mạng báo “Máy chủ từ chối mã” | Mất mạng rồi bấm Gửi mã | “Không kết nối được máy chủ · mã vẫn dùng được…” |
| BS2-05 | Mất mạng vẫn ghi “API ĐÃ KẾT NỐI” | Mất mạng 15 giây | Đầu trang đổi màu: “MẤT KẾT NỐI · dữ liệu cập nhật lúc …” |
| BS2-06 | Bấm 2 lần mở 2 màn hình quét | Bấm thật nhanh 2 lần nút camera | Chỉ 1 màn hình quét |
| BS2-07 | Không giới hạn đoán mã | Nhập sai mã 11 lần trong 1 phút | Lần thứ 11 bị chặn “Nhập sai mã quá nhiều lần”; admin thấy 1 cảnh báo QR_RATE_LIMITED |
| BN-01 | Màn hình tạo phiên mới tự quay về “Bạn đã đóng phiên” | Thu hồi phiên → *Tạo phiên chia sẻ mới* → chờ 30 giây | Màn hình chọn mục vẫn ở nguyên |
| BN-02 | Mã QR mất khi xoay máy / mở lại app | Tạo QR, xoay máy, vuốt tắt app rồi mở lại | Mã QR còn hạn vẫn hiện (mã được giữ mã hóa trên máy đến khi hết hạn) |
| BN-03 | Thêm hồ sơ lỗi là mất chữ | Tắt mạng rồi bấm Lưu | Báo mất kết nối, hộp thoại và chữ còn nguyên; có mạng bấm Lưu lại là xong |
| BN-04 | Không sửa / xóa được hồ sơ, không nhập ngày khám | Thêm hồ sơ có ngày khám, bấm *Sửa*, *Xóa* | Sửa và xóa được; xóa có hỏi lại |
| BN-05 | Đăng xuất một máy văng mọi máy | Đăng nhập 2 máy, đăng xuất máy 1 | Máy 2 vẫn dùng được; máy 1 không dùng lại được token cũ |
| BN-06 | Dò được email đã có tài khoản qua đăng ký | Gửi đăng ký với email có thật và email lạ, không có OTP | Cùng câu trả lời “Hãy yêu cầu mã OTP trước” |
| BN-07, BN-08 | Mã tiếng Anh và chuỗi mã khó hiểu | Mở mọi tab của bệnh nhân và admin | Toàn bộ là tiếng Việt (“Đăng nhập sai”, “Đã đóng”, “Bệnh nhân”…) |
| BN-10 | Bộ lọc “Khám bệnh” lẫn “Bệnh nền” | Tab Hồ sơ → từng bộ lọc | Mỗi bộ lọc đúng một loại; có lọc Dị ứng, Bệnh nền |
| AD-04 | Cảnh báo không nói tài khoản nào | Đăng nhập sai mật khẩu → Admin → Cảnh báo | Thẻ cảnh báo ghi tên, email tài khoản và thiết bị |
| AD-05 | Admin không mở khóa được tài khoản | Nhập sai mật khẩu 5 lần → Admin → Cảnh báo → *Tài khoản người dùng* | Thấy “Tạm khóa do sai mật khẩu”, bấm *Mở khóa tài khoản* là đăng nhập lại được |
| AD-06 | Tổng quan admin không có nút Từ chối | Có bác sĩ chờ duyệt → Tổng quan | Có cả *Từ chối* và *Duyệt tài khoản bác sĩ* |
| CH-02 | Máy không vân tay / không mã khóa bị kẹt | Máy ảo chỉ đặt mã PIN → Tạo QR; máy không đặt gì → màn hình khóa | Mã PIN dùng được cho thao tác nhạy cảm (Android 11+); màn hình khóa có *Đăng nhập lại bằng mật khẩu* |
| CH-03 | Cả phòng khám chung wifi bị chặn | Nhiều máy tự làm mới phiên | Làm mới phiên không còn bị tính vào giới hạn đăng nhập |
| MC-01 | Nhiều người lưu cùng lúc làm máy chủ nghẽn | `edge.py` ca `EDGE-CHAIN-RACE` (20 luồng ghi cùng lúc) | Xong trong vài giây, chuỗi HMAC hợp lệ. Số đường nối CSDL (`MEDIPASS_DB_POOL`, mặc định 50) phải lớn hơn số luồng xử lý (`MEDIPASS_HTTP_THREADS`, mặc định 40) |
| OTP-01 | Không thấy ô nhập mã OTP khi đăng ký | *Tạo tài khoản mới* (cả Bệnh nhân và Bác sĩ) | Ô “Mã OTP email (6 số)” hiện ngay khi mở hộp thoại; bấm *Gửi mã OTP* thì nút chuyển sang “Gửi lại mã sau …s”; mất mạng thì báo lỗi và cho gửi lại ngay |
| OTP-02 | Bấm gửi OTP phải chờ lâu, mã tới chậm | Bấm *Gửi mã OTP* | Máy chủ trả lời dưới 1 giây, thư gửi ở chế độ nền; nếu SMTP lỗi thì gửi lại được ngay, không bị chặn 60 giây |
| BN2 | Bấm 2 lần ở Lưu / Đồng ý / Duyệt / Thu hồi / Mở khóa | Bấm thật nhanh 2 lần | Máy chủ nhận đúng 1 yêu cầu, không báo lỗi giả |
---

## Bước 10. Lỗi thường gặp và cách xử lý

| Hiện tượng | Nguyên nhân | Cách xử lý |
| --- | --- | --- |
| `'java' is not recognized` | Chưa cài JDK hoặc chưa mở lại PowerShell | Làm lại Bước 3, đóng/mở lại PowerShell |
| `JAVA_HOME is set to an invalid directory` | JAVA_HOME trỏ tới thư mục không chứa `bin\java.exe` (thường do JDK giải nén lồng thêm 1 thư mục con) | Tìm `java.exe`, đặt JAVA_HOME = thư mục ngay trước `\bin`, rồi `$env:JAVA_HOME = "..."` cho cửa sổ hiện tại |
| `Port 8081 was already in use` | Có chương trình khác dùng cổng | Tắt chương trình đó, hoặc chạy `.\gradlew.bat :backend:bootRun --args="--server.port=8082"` và đổi `API_BASE_URL` trong app |
| `Could not resolve placeholder 'app.security.jwt-secret'` | Chạy jar/IDE mà không chọn profile | Thêm `--spring.profiles.active=local` hoặc dùng `gradlew :backend:bootRun` |
| App báo “Không tải được dữ liệu máy chủ (mạng)” | Máy chủ chưa chạy, sai cổng, điện thoại thật dùng `10.0.2.2` | Kiểm tra <http://localhost:8081/actuator/health>; với điện thoại thật làm Bước 6.5 |
| Gradle Sync lỗi `SDK location not found` | Android Studio chưa biết SDK | Mở **SDK Manager** một lần, hoặc tạo `local.properties` với `sdk.dir=E\:\\Android\\Sdk` (nếu cài SDK ở ổ E; mặc định là `C\:\\Users\\<tên>\\AppData\\Local\\Android\\Sdk`) |
| Máy ảo rất chậm / không mở | Chưa bật ảo hóa | Bật VT-x/AMD-V trong BIOS; trên Windows bật *Windows Hypervisor Platform* |
| Lỗi 500 khi lưu hồ sơ dài | Còn CSDL tạo từ bản gốc | Tắt máy chủ, xóa `backend\data`, chạy lại |
| Đăng nhập trả **429** | Vượt giới hạn tần suất | Chờ 1 phút, hoặc đặt `MEDIPASS_AUTH_RATE_LIMIT` lớn hơn khi kiểm thử |
| Đăng nhập demo sai dù đúng mật khẩu | Đã nhập sai 5 lần nên tài khoản bị khóa 15 phút | Chờ 15 phút hoặc xóa `backend\data` |
| Gửi OTP báo “Máy chủ chưa cấu hình gửi email” | Chưa đặt `MEDIPASS_SMTP_*` trong cửa sổ chạy máy chủ | Làm Bước 5 rồi khởi động lại máy chủ |
| Thư OTP không tới | Sai cấu hình SMTP/App Password, hoặc thư vào Spam | Xem log máy chủ có `Mail sending failed`; kiểm tra mục Spam; xem Bước 5 |
| Không hiện hộp thoại vân tay | Máy ảo chưa có PIN/vân tay | Làm Bước 6.4 |

---

## Bước 11. Triển khai thật (profile `prod`)

Chỉ dành cho máy chủ thật. **Không dùng profile local** với dữ liệu thật.

1. Chuẩn bị MySQL 8 có TLS và tạo database `medipass`.
2. Đặt biến môi trường (mỗi khóa ít nhất 32 ký tự ngẫu nhiên, **ba khóa khác nhau**). Có thể tạo khóa bằng `openssl rand -base64 48`:
   - `SPRING_PROFILES_ACTIVE=prod`
   - `MEDIPASS_DB_URL`, `MEDIPASS_DB_USERNAME`, `MEDIPASS_DB_PASSWORD`
   - `MEDIPASS_JWT_SECRET`, `MEDIPASS_AUDIT_SECRET`, `MEDIPASS_RECORD_KEY`
   - `MEDIPASS_SMTP_HOST`, `MEDIPASS_SMTP_USERNAME`, `MEDIPASS_SMTP_PASSWORD`, `MEDIPASS_SMTP_FROM`
3. Build: `.\gradlew.bat :backend:bootJar`, rồi chạy `java -jar backend\build\libs\backend-0.1.0.jar`.
4. Flyway tự chạy migration **V1 → V5**. V5 là migration mới, mở rộng các cột mã hóa.
5. Máy chủ **từ chối khởi động** nếu khóa ngắn, trùng nhau hoặc còn giá trị demo.
6. App release: build với `-PmedipassApiBaseUrl=https://api.ten-mien-cua-ban/` và `-PmedipassCertificatePins=sha256/...,sha256/...` (2 pin).
7. Giới hạn tần suất hiện lưu trong bộ nhớ của từng máy chủ. Khi chạy nhiều máy chủ, cần chuyển sang Redis hoặc dùng giới hạn ở API gateway. Tương tự, chuỗi nhật ký cần khóa ở mức CSDL (xem báo cáo, mục L04).
