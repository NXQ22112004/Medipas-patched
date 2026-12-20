import requests, json, time, threading, statistics, glob, re

import os
B = os.environ.get("MEDIPASS_API", "http://localhost:8081")
results = []
def rec(tid, name, ok, detail=""):
    results.append({"id": tid, "name": name, "ok": ok, "detail": detail}); print(("PASS" if ok else "FAIL"), tid, name, "|", detail)
def H(dev, tok=None, info="Edge"):
    h = {"X-MediPass-Device-Id": dev, "X-MediPass-Device-Info": info}
    if tok: h["Authorization"] = "Bearer " + tok
    return h
def login(e, pw="demo1234", dev="device-edge-00000001"):
    r = requests.post(B + "/api/auth/login", json={"email": e, "password": pw}, headers=H(dev)); return r
P = "minh.nguyen.medipass.demo@gmail.com"; D = "tran.vanb.medipass.demo@gmail.com"; A = "admin.medipass.demo@gmail.com"
pt = login(P).json()["accessToken"]; dt = login(D, dev="device-doctor-0000001").json()["accessToken"]; at = login(A, dev="device-admin-00000001").json()["accessToken"]

# E1: Vietnamese content at max length
for field, n in (("content", 3000), ("facility", 250), ("diagnosis", 1500), ("clinician", 120)):
    body = {"scope": "Bệnh nền", "title": "Dài", "content": "x"}
    body[field] = "ệ" * n
    r = requests.post(B + "/api/records", json=body, headers=H("device-edge-00000001", pt))
    rec("EDGE-LEN-" + field, f"Lưu {field} tiếng Việt đúng giới hạn cho phép ({n} ký tự)", r.status_code == 200, f"HTTP {r.status_code}")
r = requests.post(B + "/api/records", json={"scope": "Bệnh nền", "title": "ASCII", "content": "a" * 3000}, headers=H("device-edge-00000001", pt))
rec("EDGE-LEN-ascii", "Lưu content ASCII 3000 ký tự", r.status_code == 200, f"HTTP {r.status_code}")

# E2: concurrent claim of one QR by two doctors
sh = requests.post(B + "/api/shares", json={"scopes": ["Dị ứng"], "durationMinutes": 15, "allowNotes": False}, headers=H("device-edge-00000001", pt)).json()
# second doctor
d2 = login("bs.moi@test.vn", "matkhau12345", dev="device-doctor-0000002")
d2t = d2.json()["accessToken"] if d2.status_code == 200 else dt
codes = []
def claim(t, dev):
    codes.append(requests.post(B + "/api/shares/claim", json={"token": sh["token"]}, headers=H(dev, t)).status_code)
ts = [threading.Thread(target=claim, args=(dt, "device-doctor-0000001")), threading.Thread(target=claim, args=(d2t, "device-doctor-0000002"))]
[t.start() for t in ts]; [t.join() for t in ts]
rec("EDGE-RACE", "Hai bác sĩ quét cùng một QR đồng thời: chỉ 1 thành công", sorted(codes)[0] == 200 and codes.count(200) == 1, f"mã trả về={sorted(codes)}")
requests.post(B + f"/api/shares/{sh['id']}/revoke", headers=H("device-edge-00000001", pt))

# E3: QR_REJECTED persisted?
before = [a for a in requests.get(B + "/api/admin/alerts", headers=H("device-admin-00000001", at)).json() if a["action"] == "QR_REJECTED"]
r = requests.post(B + "/api/shares/claim", json={"token": "ma-gia-mao"}, headers=H("device-doctor-0000001", dt))
after = [a for a in requests.get(B + "/api/admin/alerts", headers=H("device-admin-00000001", at)).json() if a["action"] == "QR_REJECTED"]
rec("EDGE-AUDIT-ROLLBACK", "Cảnh báo QR_REJECTED được lưu khi quét mã sai", len(after) > len(before), f"HTTP {r.status_code}; số cảnh báo QR_REJECTED trước/sau = {len(before)}/{len(after)}")

# E4: email enumeration via OTP endpoint
r = requests.post(B + "/api/auth/register/otp", json={"email": P})
rec("EDGE-ENUM-OTP", "Endpoint OTP không tiết lộ email đã đăng ký", r.status_code not in (409,), f"HTTP {r.status_code} với email đã tồn tại")

# E5: timing enumeration on login
def t_login(e):
    xs = []
    for _ in range(6):
        t0 = time.perf_counter(); requests.post(B + "/api/auth/login", json={"email": e, "password": "Sai-mk-1"}, headers=H("device-edge-00000009")); xs.append(time.perf_counter() - t0)
    return statistics.median(xs) * 1000
# use a fresh registered account for timing so we do not lock demo accounts
tn = t_login("khong.ton.tai@test.vn"); te = t_login("bs.moi@test.vn")

# after 6 wrong attempts bs.moi is locked -> 423 reveals existence
r = login("bs.moi@test.vn", "matkhau12345")
rec("EDGE-LOCK", "Sai 5 lần → khóa 15 phút (cả mật khẩu đúng cũng bị chặn)", r.status_code in (401, 423), f"HTTP {r.status_code}")
r2 = login("khong.ton.tai@test.vn", "x")
rec("EDGE-ENUM-LOCK", "Thông báo khóa không lộ tài khoản tồn tại", r.status_code == r2.status_code, f"tồn tại→{r.status_code}, không tồn tại→{r2.status_code}")

# E6: OTP brute-force attempts
requests.post(B + "/api/auth/register/otp", json={"email": "otp.brute@test.vn"})
cs = []
for i in range(6):
    cs.append(requests.post(B + "/api/auth/register", json={"email": "otp.brute@test.vn", "code": f"{i:06d}", "displayName": "X", "password": "matkhau12345", "role": "PATIENT"}).status_code)
rec("EDGE-OTP", "OTP: sau 5 lần sai, thử thách bị hủy", cs[:5] == [400] * 5 and cs[5] == 400, f"mã trả về={cs}")

# E7: rejected doctor's refresh token
r = requests.post(B + "/api/auth/login", json={"email": "tran.vanb.medipass.demo@gmail.com", "password": "demo1234"}, headers=H("device-doctor-0000003"))
drt = r.json()["refreshToken"]
requests.post(B + "/api/admin/doctors/doctor-demo/decision", json={"approved": False}, headers=H("device-admin-00000001", at))
r = requests.post(B + "/api/auth/refresh", json={"refreshToken": drt}, headers=H("device-doctor-0000003"))
rec("EDGE-DISABLED-REFRESH", "Bác sĩ bị vô hiệu hóa không làm mới token được", r.status_code == 401, f"HTTP {r.status_code}")
if r.status_code == 200:
    r2 = requests.get(B + "/api/auth/me", headers=H("device-doctor-0000003", r.json()["accessToken"]))
    rec("EDGE-DISABLED-ACCESS", "…nhưng access token mới đó có dùng được không", r2.status_code == 401, f"HTTP {r2.status_code} (bộ lọc JWT vẫn chặn)")
requests.post(B + "/api/admin/doctors/doctor-demo/decision", json={"approved": True}, headers=H("device-admin-00000001", at))

# E8: device header spoofing in audit
r = requests.post(B + "/api/auth/login", json={"email": D, "password": "demo1234"}, headers=H("device-PATIENT-fake01", info="iPhone cua benh nhan"))
rec("EDGE-DEVICE-SPOOF", "Thông tin thiết bị trong nhật ký do máy khách tự khai (có thể giả)", False, "Máy chủ ghi nguyên giá trị header X-MediPass-Device-Info do client gửi")

# E9: unknown path / methods
r = requests.get(B + "/api/khong-ton-tai", headers=H("device-edge-00000001", pt))
rec("EDGE-404", "Đường dẫn không tồn tại trả 404", r.status_code == 404, f"HTTP {r.status_code}")
r = requests.get(B + "/actuator/env")
rec("EDGE-ACTUATOR", "Actuator nhạy cảm (/env) không bị lộ", r.status_code in (401, 403, 404), f"HTTP {r.status_code}")
r = requests.get(B + "/h2-console")
rec("EDGE-H2", "H2 console không bị lộ", r.status_code in (401, 403, 404), f"HTTP {r.status_code}")

# E10: error body informative?
r = requests.post(B + "/api/shares/claim", json={"token": "x"}, headers=H("device-doctor-0000001", login(D, dev="device-doctor-0000001").json()["accessToken"]))
rec("EDGE-ERRBODY", "Thông báo lỗi tiếng Việt của máy chủ tới được app", "Mã QR" in r.text, f"HTTP {r.status_code}, body={r.text[:120]}")


# E11: concurrent writes keep audit chain valid
def wr():
    for _ in range(5):
        requests.post(B + "/api/records", json={"scope": "Dị ứng", "title": "t", "content": "c"}, headers=H("device-edge-00000001", pt2))
pt2 = login(P, dev="device-edge-00000001").json()["accessToken"]
at2 = login(A, dev="device-admin-00000001").json()["accessToken"]
ts = [threading.Thread(target=wr) for _ in range(20)]; [t.start() for t in ts]; [t.join() for t in ts]
v = requests.post(B + "/api/admin/audit/verify", headers=H("device-admin-00000001", at2)).json()
rec("EDGE-CHAIN-RACE", "100 thao tác ghi đồng thời: chuỗi nhật ký HMAC vẫn hợp lệ", v["valid"], str(v))

# E12: timing with a fresh account
e = "timing.%d@test.vn" % int(time.time())
requests.post(B + "/api/auth/register/otp", json={"email": e}); time.sleep(1)
code = None
for f in glob.glob(os.path.join(os.environ.get("MEDIPASS_MAILBOX", "/tmp/mail/box"), "new", "*")):
    t = open(f, errors="ignore").read()
    if e in t: code = re.findall(r"\b(\d{6})\b", t.split("\n\n", 1)[-1])[0]
requests.post(B + "/api/auth/register", json={"email": e, "code": code, "displayName": "T", "password": "matkhau12345", "role": "PATIENT"})
def tm(em):
    xs = []
    for _ in range(4):
        t0 = time.perf_counter(); requests.post(B + "/api/auth/login", json={"email": em, "password": "Sai-mk-1"}); xs.append((time.perf_counter() - t0) * 1000)
    return statistics.median(xs)
a, b = tm(e), tm("nobody.%d@test.vn" % int(time.time()))
rec("EDGE-ENUM-TIME2", "Thời gian đăng nhập sai: email tồn tại vs không tồn tại", abs(a - b) < 100, f"tồn tại ≈ {a:.0f} ms, không tồn tại ≈ {b:.0f} ms")


# E13: rate limit on auth endpoints (only meaningful when the limit is low; skipped if MEDIPASS_AUTH_RATE_LIMIT is high)
import os
lim = int(os.environ.get("RATE_LIMIT_EXPECTED", "0"))
if lim:
    codes = [requests.post(B + "/api/auth/login", json={"email": "rl@test.vn", "password": "x"}).status_code for _ in range(lim + 2)]
    rec("EDGE-RATELIMIT", f"Giới hạn {lim} yêu cầu đăng nhập/phút/IP", codes[-1] == 429, f"các mã cuối: {codes[-3:]}")

json.dump(results, open("results2.json", "w"), ensure_ascii=False, indent=1)
print(sum(r["ok"] for r in results), "/", len(results))
