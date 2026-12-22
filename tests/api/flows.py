import requests, json, time, sys, base64, hmac, hashlib, glob, re, os

import os
B = os.environ.get("MEDIPASS_API", "http://localhost:8081")
DEV = {"X-MediPass-Device-Id": "device-patient-000001", "X-MediPass-Device-Info": "Test / Pixel"}
results = []

def rec(tid, name, ok, detail=""):
    results.append({"id": tid, "name": name, "ok": ok, "detail": detail})
    print(("PASS" if ok else "FAIL"), tid, name, "|", detail)

def call(method, path, token=None, body=None, dev=None, **kw):
    h = dict(dev or DEV)
    if token: h["Authorization"] = "Bearer " + token
    r = requests.request(method, B + path, json=body, headers=h, **kw)
    try: j = r.json()
    except Exception: j = r.text
    return r.status_code, j

def login(email, pw="demo1234", dev=None):
    s, j = call("POST", "/api/auth/login", body={"email": email, "password": pw}, dev=dev)
    return s, j

P = "minh.nguyen.medipass.demo@gmail.com"; D = "tran.vanb.medipass.demo@gmail.com"; DP = "nguyen.hai.an.medipass.demo@gmail.com"; A = "admin.medipass.demo@gmail.com"
DOCDEV = {"X-MediPass-Device-Id": "device-doctor-0000001", "X-MediPass-Device-Info": "Test / Doctor"}
ADMDEV = {"X-MediPass-Device-Id": "device-admin-00000001", "X-MediPass-Device-Info": "Test / Admin"}

# ---- 1. Auth
s, pj = login(P); rec("AUTH-01", "Bệnh nhân đăng nhập", s == 200 and pj["user"]["role"] == "PATIENT", f"HTTP {s}")
pt, prt = pj["accessToken"], pj["refreshToken"]
s, dj = login(D, dev=DOCDEV); rec("AUTH-02", "Bác sĩ đã duyệt đăng nhập", s == 200, f"HTTP {s}")
dt = dj["accessToken"]
s, j = login(DP); rec("AUTH-03", "Bác sĩ chờ duyệt bị chặn đăng nhập", s == 403, f"HTTP {s} {j}")
s, aj = login(A, dev=ADMDEV); rec("AUTH-04", "Admin đăng nhập", s == 200, f"HTTP {s}")
at = aj["accessToken"]
s, j = login(P, "sai-mat-khau"); rec("AUTH-05", "Sai mật khẩu trả 401", s == 401, f"HTTP {s}")
s, j = login("khongtontai@x.vn", "abc"); rec("AUTH-06", "Email không tồn tại trả 401 cùng thông báo", s == 401, f"HTTP {s}")
s, j = call("GET", "/api/auth/me", pt); rec("AUTH-07", "GET /me với JWT hợp lệ", s == 200 and j["email"] == P, f"HTTP {s}")
s, j = call("GET", "/api/auth/me"); rec("AUTH-08", "GET /me không token bị 401", s == 401, f"HTTP {s}")
# tampered JWT role
h, p, sig = pt.split(".")
pl = json.loads(base64.urlsafe_b64decode(p + "=="))
pl["role"] = "ADMIN"
p2 = base64.urlsafe_b64encode(json.dumps(pl, separators=(",", ":")).encode()).decode().rstrip("=")
s, j = call("GET", "/api/admin/alerts", h + "." + p2 + "." + sig); rec("AUTH-09", "JWT bị sửa role=ADMIN bị từ chối", s in (401, 403), f"HTTP {s}")
# alg none
hn = base64.urlsafe_b64encode(b'{"alg":"none","typ":"JWT"}').decode().rstrip("=")
s, j = call("GET", "/api/auth/me", hn + "." + p + "."); rec("AUTH-10", "JWT alg=none bị từ chối", s == 401, f"HTTP {s}")
# forged with known local default secret
sec = b"local-demo-secret-change-before-deploy-2026"
pl3 = {"sub": "admin-demo", "role": "ADMIN", "exp": int(time.time()) + 600, "ver": 0}
p3 = base64.urlsafe_b64encode(json.dumps(pl3, separators=(",", ":")).encode()).decode().rstrip("=")
uns = h + "." + p3
sg = base64.urlsafe_b64encode(hmac.new(sec, uns.encode(), hashlib.sha256).digest()).decode().rstrip("=")
s, j = call("GET", "/api/admin/alerts", uns + "." + sg)
rec("SEC-01", "Không giả mạo được JWT Admin bằng khóa demo công khai", s != 200, f"HTTP {s} – {'GIẢ MẠO THÀNH CÔNG' if s == 200 else 'bị chặn'}")

# ---- 2. Registration (unauthenticated)
s, j = call("POST", "/api/auth/register/otp", body={"email": "moi.nguoi@test.vn"})
rec("REG-01", "Người chưa đăng nhập xin OTP đăng ký", s in (200, 202, 204), f"HTTP {s}")
reg_open = s in (200, 204)
s2, j2 = call("POST", "/api/auth/register", body={"email": "moi.nguoi@test.vn", "code": "123456", "displayName": "A", "password": "matkhau12345", "role": "PATIENT"})
rec("REG-02", "Người chưa đăng nhập gọi /register", s2 not in (401, 403), f"HTTP {s2}")
# with a token (workaround) to test rest of flow
s, j = call("POST", "/api/auth/register/otp", None, body={"email": "bs.moi@test.vn"})
rec("REG-03", "Xin OTP cho email bác sĩ mới", s in (200, 202, 204), f"HTTP {s}")
time.sleep(1)
code = None
for f in sorted(glob.glob(os.path.join(os.environ.get("MEDIPASS_MAILBOX", "/tmp/mail/box"), "new", "*"))):
    t = open(f, encoding="utf-8", errors="ignore").read()
    if "bs.moi@test.vn" in t:
        m = re.search(r"(\d{6})", t.split("\n\n", 1)[-1]); code = m and m.group(1)
rec("REG-04", "Email OTP được gửi qua SMTP", code is not None, f"mã={code}")
s, j = call("POST", "/api/auth/register/otp", None, body={"email": "bs.moi@test.vn"})
rec("REG-05", "Xin OTP lại trong 60 giây bị 429", s == 429, f"HTTP {s}")
s, j = call("POST", "/api/auth/register", None, body={"email": "bs.moi@test.vn", "code": code, "displayName": "BS Moi", "password": "matkhau12345", "role": "ADMIN"})
rec("REG-06", "Tự đăng ký ADMIN bị chặn", s == 403, f"HTTP {s}")
s, j = call("POST", "/api/auth/register", None, body={"email": "bs.moi@test.vn", "code": code, "displayName": "BS Moi", "password": "matkhau12345", "role": "DOCTOR", "organization": "PK Test"})
rec("REG-07", "Đăng ký bác sĩ bằng OTP đúng", s in (200, 201) and j.get("doctorApproved") is False, f"HTTP {s}")
newdoc_id = j.get("id") if isinstance(j, dict) else None
s, j = login("bs.moi@test.vn", "matkhau12345"); rec("REG-08", "Bác sĩ mới chưa duyệt không đăng nhập được", s == 403, f"HTTP {s}")
s, j = call("POST", "/api/auth/register", None, body={"email": "x@test.vn", "code": "123456", "displayName": "X", "password": "ngan", "role": "PATIENT"})
rec("REG-09", "Mật khẩu < 10 ký tự bị từ chối", s == 400, f"HTTP {s}")

# ---- 3. Admin
s, j = call("GET", "/api/admin/doctors/pending", at); rec("ADM-01", "Admin xem bác sĩ chờ duyệt", s == 200 and len(j) >= 2, f"HTTP {s}, {len(j) if isinstance(j, list) else j} người")
s, j = call("GET", "/api/admin/doctors/pending", pt); rec("ADM-02", "Bệnh nhân gọi API admin bị 403", s == 403, f"HTTP {s}")
s, j = call("POST", f"/api/admin/doctors/{newdoc_id}/decision", at, body={"approved": True}, dev=ADMDEV); rec("ADM-03", "Admin duyệt bác sĩ mới", s == 200 and j["doctorApproved"], f"HTTP {s}")
s, j = login("bs.moi@test.vn", "matkhau12345"); rec("ADM-04", "Bác sĩ vừa duyệt đăng nhập được", s == 200, f"HTTP {s}")
s, j = call("GET", "/api/audit", at); rec("ADM-05", "Admin không đọc nhật ký cá nhân", s == 403, f"HTTP {s}")
s, j = call("GET", "/api/records", at); rec("ADM-06", "Admin không đọc hồ sơ", s == 403, f"HTTP {s}")
s, j = call("POST", "/api/admin/doctors/patient-demo/decision", at, body={"approved": False}); rec("ADM-07", "Admin 'từ chối' một bệnh nhân (không phải bác sĩ) bị 404", s == 404, f"HTTP {s}")

# ---- 4. Records
s, j = call("GET", "/api/records", pt); rec("REC-01", "Bệnh nhân xem hồ sơ mẫu", s == 200 and len(j) >= 5, f"HTTP {s}, {len(j)} mục")
s, j = call("POST", "/api/records", pt, body={"scope": "Dị ứng", "title": "Dị ứng tôm", "content": "Nổi mẩn", "facility": "BV A", "diagnosis": "Dị ứng hải sản"})
rec("REC-02", "Thêm hồ sơ có cấu trúc", s == 200 and j["facility"] == "BV A", f"HTTP {s}")
s, j = call("POST", "/api/records", pt, body={"scope": "Hack", "title": "x", "content": "y"}); rec("REC-03", "Phạm vi lạ bị 400", s == 400, f"HTTP {s}")
s, j = call("POST", "/api/records", dt, body={"scope": "Dị ứng", "title": "x", "content": "y"}); rec("REC-04", "Bác sĩ không tự thêm hồ sơ", s == 403, f"HTTP {s}")
s, j = call("POST", "/api/records", pt, body={"scope": "Dị ứng", "title": "x", "content": "y" * 3001}); rec("REC-05", "Nội dung > 3000 ký tự bị 400", s == 400, f"HTTP {s}")

# ---- 5. Share flow
s, sh = call("POST", "/api/shares", pt, body={"scopes": ["Dị ứng", "Thuốc đang dùng"], "durationMinutes": 15, "allowNotes": True})
rec("SHR-01", "Tạo phiên chia sẻ + mã QR", s == 200 and sh["status"] == "QR_READY" and len(sh["token"]) >= 43, f"HTTP {s}")
tok, sid = sh["token"], sh["id"]
s, j = call("POST", "/api/shares", pt, body={"scopes": ["Dị ứng"], "durationMinutes": 7, "allowNotes": False}); rec("SHR-02", "Thời hạn không hợp lệ (7 phút) bị 400", s == 400, f"HTTP {s}")
s, j = call("GET", f"/api/shares/{sid}/records", dt); rec("SHR-03", "Bác sĩ đọc trước khi quét bị 403", s == 403, f"HTTP {s}")
s, j = call("POST", "/api/shares/claim", dt, body={"token": tok}, dev=DOCDEV); rec("SHR-04", "Bác sĩ quét QR", s == 200 and j["status"] == "WAITING_FOR_PATIENT", f"HTTP {s}")
s, j = call("POST", "/api/shares/claim", dt, body={"token": tok}, dev=DOCDEV); rec("SHR-05", "Quét lại QR lần 2 bị 410", s == 410, f"HTTP {s}")
s, j = call("GET", f"/api/shares/{sid}/records", dt); rec("SHR-06", "Đọc khi bệnh nhân chưa đồng ý bị 403", s == 403, f"HTTP {s}")
s, j = call("GET", "/api/shares/pending", pt); rec("SHR-07", "Bệnh nhân thấy yêu cầu chờ + tên bác sĩ", s == 200 and j["doctorName"] == "BS. Trần Văn B", f"HTTP {s}")
s, j = call("POST", f"/api/shares/{sid}/decision", pt, body={"approved": True}); rec("SHR-08", "Bệnh nhân đồng ý", s == 200 and j["status"] == "ACTIVE", f"HTTP {s}")
s, recs = call("GET", f"/api/shares/{sid}/records", dt, dev=DOCDEV)
scopes = sorted({r["scope"] for r in recs}) if s == 200 else []
rec("SHR-09", "Bác sĩ chỉ đọc đúng phạm vi được cấp", s == 200 and scopes == sorted(["Dị ứng", "Thuốc đang dùng"]), f"HTTP {s}, phạm vi={scopes}")
s, j = call("GET", "/api/shares/active", dt); rec("SHR-10", "Bác sĩ thấy phiên đang hoạt động", s == 200 and any(x["id"] == sid for x in j), f"HTTP {s}")
# other doctor
s, oj = login("bs.moi@test.vn", "matkhau12345"); ot = oj["accessToken"]
s, j = call("GET", f"/api/shares/{sid}/records", ot); rec("SHR-11", "Bác sĩ khác đọc phiên (IDOR) bị 403", s == 403, f"HTTP {s}")
s, j = call("GET", f"/api/shares/{sid}", ot); rec("SHR-12", "Bác sĩ khác xem chi tiết phiên bị 403", s == 403, f"HTTP {s}")
# notes
s, n = call("POST", f"/api/shares/{sid}/notes", dt, body={"content": "Tăng Amlodipine lên 10mg"}); rec("NOTE-01", "Bác sĩ gửi ghi chú", s == 200 and n["status"] == "PENDING", f"HTTP {s}")
s, j = call("GET", "/api/shares/notes/pending", pt); rec("NOTE-02", "Bệnh nhân thấy ghi chú chờ duyệt", s == 200 and len(j) == 1, f"HTTP {s}")
s, j = call("PATCH", f"/api/shares/notes/{n['id']}", dt, body={"approved": True}); rec("NOTE-03", "Bác sĩ tự duyệt ghi chú bị 403", s == 403, f"HTTP {s}")
s, j = call("PATCH", f"/api/shares/notes/{n['id']}", pt, body={"approved": True}); rec("NOTE-04", "Bệnh nhân duyệt ghi chú", s == 200 and j["status"] == "APPROVED", f"HTTP {s}")
s, j = call("PATCH", f"/api/shares/notes/{n['id']}", pt, body={"approved": False}); rec("NOTE-05", "Duyệt lại lần 2 bị 409", s == 409, f"HTTP {s}")
s, j = call("GET", "/api/records", pt); rec("NOTE-06", "Ghi chú đã vào hồ sơ 'Lần khám gần đây'", any(r["title"] == "Ghi chú bác sĩ" for r in j), "")
# revoke
s, j = call("POST", f"/api/shares/{sid}/revoke", pt); rec("SHR-13", "Bệnh nhân thu hồi", s == 200 and j["status"] == "REVOKED", f"HTTP {s}")
s, j = call("GET", f"/api/shares/{sid}/records", dt); rec("SHR-14", "Sau thu hồi bác sĩ bị 403 ngay", s == 403, f"HTTP {s}")
s, j = call("POST", f"/api/shares/{sid}/notes", dt, body={"content": "x"}); rec("SHR-15", "Sau thu hồi không gửi ghi chú được", s == 403, f"HTTP {s}")
# view-only session
s, sh2 = call("POST", "/api/shares", pt, body={"scopes": ["Bệnh nền"], "durationMinutes": 30, "allowNotes": False})
call("POST", "/api/shares/claim", dt, body={"token": sh2["token"]}, dev=DOCDEV)
call("POST", f"/api/shares/{sh2['id']}/decision", pt, body={"approved": True})
s, j = call("POST", f"/api/shares/{sh2['id']}/notes", dt, body={"content": "x"}); rec("SHR-16", "Phiên chỉ xem: không cho ghi chú", s == 403, f"HTTP {s}")
# new QR: cancels only the unused QR, never a doctor who is already reading (BS-04)
s, unused = call("POST", "/api/shares", pt, body={"scopes": ["Dị ứng"], "durationMinutes": 15, "allowNotes": False})
s, sh3 = call("POST", "/api/shares", pt, body={"scopes": ["Dị ứng"], "durationMinutes": 15, "allowNotes": False})
s, j = call("GET", f"/api/shares/{sh2['id']}/records", dt)
s2, j2 = call("POST", "/api/shares/claim", dt, body={"token": unused["token"]}, dev=DOCDEV)
rec("SHR-17", "Tạo mã mới: bác sĩ đang xem vẫn xem tiếp, mã cũ chưa dùng bị hủy", s == 200 and s2 in (400, 403, 404, 409, 410), f"HTTP {s}, mã cũ {s2}")
# decline
call("POST", "/api/shares/claim", dt, body={"token": sh3["token"]}, dev=DOCDEV)
s, j = call("POST", f"/api/shares/{sh3['id']}/decision", pt, body={"approved": False}); rec("SHR-18", "Bệnh nhân từ chối yêu cầu", s == 200 and j["status"] == "REVOKED", f"HTTP {s}")
# pending doctor cannot claim: n/a (cannot login). Doctor claims with patient token
s, sh4 = call("POST", "/api/shares", pt, body={"scopes": ["Dị ứng"], "durationMinutes": 15, "allowNotes": False})
s, j = call("POST", "/api/shares/claim", pt, body={"token": sh4["token"]}); rec("SHR-19", "Bệnh nhân không thể tự 'quét' mã", s == 403, f"HTTP {s}")
s, j = call("POST", "/api/shares", pt, body={"scopes": [], "durationMinutes": 15, "allowNotes": False}); rec("SHR-20", "Danh sách phạm vi rỗng bị 400", s == 400, f"HTTP {s}")
s, j = call("POST", "/api/shares/claim", dt, body={"token": "abc"}, dev=DOCDEV); rec("SHR-21", "Mã QR sai bị 410", s == 410, f"HTTP {s}")
s, j = call("GET", "/api/shares/mine", pt); rec("SHR-22", "Lịch sử phiên của bệnh nhân", s == 200 and len(j) >= 4, f"HTTP {s}, {len(j)} phiên")
s, j = call("GET", "/api/shares/00000000-nope/records", dt); rec("SHR-23", "Phiên không tồn tại trả 404", s == 404, f"HTTP {s}")

# ---- 6. Audit
s, j = call("GET", "/api/audit", pt)
acts = [e["action"] for e in j] if s == 200 else []
rec("AUD-01", "Bệnh nhân thấy HEALTH_RECORD_READ trong nhật ký", "HEALTH_RECORD_READ" in acts, f"{len(acts)} sự kiện")
dev_ok = any(e["deviceInfo"] == "Test / Doctor" for e in j if e["action"] == "HEALTH_RECORD_READ")
rec("AUD-02", "Nhật ký ghi thiết bị của bác sĩ", dev_ok, "")
s, j = call("POST", "/api/admin/audit/verify", at); rec("AUD-03", "Chuỗi HMAC hợp lệ", s == 200 and j["valid"], f"HTTP {s} {j}")
s, j = call("GET", "/api/admin/alerts", at); rec("AUD-04", "Admin thấy cảnh báo LOGIN_FAILED/QR_REJECTED", s == 200 and {"LOGIN_FAILED", "QR_REJECTED"} <= {a["action"] for a in j}, f"HTTP {s}")

# ---- 7. Refresh tokens
s, r1 = call("POST", "/api/auth/refresh", body={"refreshToken": prt}); rec("TOK-01", "Đổi refresh token", s == 200, f"HTTP {s}")
s, j = call("POST", "/api/auth/refresh", body={"refreshToken": r1["refreshToken"]}, dev=DOCDEV); rec("TOK-02", "Refresh token từ thiết bị khác bị 401", s == 401, f"HTTP {s}")
s, j = call("GET", "/api/auth/me", r1["accessToken"]); rec("TOK-03", "Sau khi phát hiện, access token mới cũng bị vô hiệu", s == 401, f"HTTP {s}")
s, pj = login(P); pt = pj["accessToken"]; prt = pj["refreshToken"]
s, r2 = call("POST", "/api/auth/refresh", body={"refreshToken": prt})
s, j = call("POST", "/api/auth/refresh", body={"refreshToken": prt}); rec("TOK-04", "Dùng lại refresh token cũ bị 401", s == 401, f"HTTP {s}")
s, j = call("GET", "/api/auth/me", r2["accessToken"]); rec("TOK-05", "Dùng lại → thu hồi cả phiên hợp lệ mới nhất", s == 401, f"HTTP {s}")
s, j = call("GET", "/api/admin/alerts", at); rec("TOK-06", "Cảnh báo REFRESH_TOKEN_REUSE hiện cho admin", any(a["action"] == "REFRESH_TOKEN_REUSE" for a in j), "")
s, pj = login(P); pt = pj["accessToken"]
s, j = call("POST", "/api/auth/logout", pt); rec("TOK-07", "Đăng xuất", s == 204, f"HTTP {s}")
s, j = call("GET", "/api/auth/me", pt); rec("TOK-08", "JWT cũ vô hiệu ngay sau đăng xuất", s == 401, f"HTTP {s}")

json.dump(results, open("results1.json", "w"), ensure_ascii=False, indent=1)
print(sum(r["ok"] for r in results), "/", len(results))
