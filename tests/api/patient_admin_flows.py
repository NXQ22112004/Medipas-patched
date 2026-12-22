"""Kiểm thử API vai trò bệnh nhân và admin (lỗi BN/AD/CH). Chạy trên máy chủ local với dữ liệu sạch.

Biến môi trường: MEDIPASS_API (mặc định http://localhost:8081), MEDIPASS_MAILBOX (hộp thư aiosmtpd, mặc định
/tmp/mail/box), MEDIPASS_PATIENT2 (bệnh nhân thứ hai "email:mật khẩu"; script tự đăng ký nếu chưa có).
"""
import requests, time, json, threading, re, os, glob
B=os.environ.get("MEDIPASS_API","http://localhost:8081").rstrip("/")
MAILBOX=os.environ.get("MEDIPASS_MAILBOX","/tmp/mail/box")
P2,P2PW=os.environ.get("MEDIPASS_PATIENT2","le.thi.hai.e2e@test.vn:matkhau-123456").split(":",1)
R=[]
def rec(i,name,ok,d=""):
    R.append((i,name,ok,d)); print("PASS" if ok else "FAIL",i,name,"|",str(d)[:230])
def call(m,p,t=None,b=None,dev="dev-test-0000000001"):
    h={"X-MediPass-Device-Id":dev,"X-MediPass-Device-Info":"Test"}
    if t:h["Authorization"]="Bearer "+t
    r=requests.request(m,B+p,json=b,headers=h)
    try:j=r.json()
    except: j=r.text
    return r.status_code,j
def login(e,pw="demo1234",dev="dev-test-0000000001"):
    return call("POST","/api/auth/login",b={"email":e,"password":pw},dev=dev)
P="minh.nguyen.medipass.demo@gmail.com";D="tran.vanb.medipass.demo@gmail.com";DP="nguyen.hai.an.medipass.demo@gmail.com";A="admin.medipass.demo@gmail.com"
s,pj=login(P); pt=pj["accessToken"]; prt=pj["refreshToken"]
s,dj=login(D); dt=dj["accessToken"]
s,aj=login(A); at=aj["accessToken"]

def latest_code():
    files=sorted(glob.glob(MAILBOX+"/new/*"),key=os.path.getmtime)
    return re.findall(r"\b(\d{6})\b","".join(open(f,errors="ignore").read().split("\n\n",1)[-1] for f in files))[-1]

if login(P2,P2PW,dev="dev-p2-000000000001")[0]!=200:
    call("POST","/api/auth/register/otp",b={"email":P2}); time.sleep(2)
    call("POST","/api/auth/register",b={"email":P2,"code":latest_code(),"displayName":"Lê Thị Hai","password":P2PW,"role":"PATIENT"})
# ---------- PATIENT
s,j=call("POST","/api/records",pt,{"scope":"Lần khám gần đây","title":"Khám nội tổng quát – Bệnh viện Đa khoa tỉnh","content":"Huyết áp 130/85, nhịp tim đều. Tái khám sau 1 tháng.","facility":"BVĐK tỉnh Bắc Ninh","clinician":"BS. Phạm Thị Hằng","diagnosis":"I10 – Tăng huyết áp vô căn","visitDateEpochMs":1797800000000})
rec("P01","Thêm hồ sơ đủ trường tiếng Việt",s==200,f"{s}")
rid=j.get("id") if isinstance(j,dict) else None
s,j=call("POST","/api/records",pt,{"scope":"Dị ứng","title":"Ư"*161,"content":"x"}); rec("P02","Tên hồ sơ quá 160 ký tự bị từ chối với thông báo tiếng Việt",s==400 and "Validation failed" not in str(j),f"{s} {j.get('message') if isinstance(j,dict) else j}")
s,j=call("POST","/api/records",pt,{"scope":"Dị ứng","title":"a","content":"ữ"*3001}); rec("P03","Nội dung quá 3000 ký tự bị từ chối với thông báo tiếng Việt",s==400 and "Validation failed" not in str(j),f"{s} {j.get('message') if isinstance(j,dict) else j}")
s,j=call("POST","/api/records",pt,{"scope":"Tiêm chủng","title":"a","content":"b"}); rec("P04","Loại hồ sơ lạ bị từ chối",s==400,f"{s} {j.get('message')}")
s,j=call("PUT","/api/records/"+str(rid),pt,{"scope":"Dị ứng","title":"sửa","content":"sửa"}); rec("P05","Bệnh nhân sửa hồ sơ đã nhập sai",s==200,f"{s} {j.get('message') if isinstance(j,dict) else j}")
s2,p2j=login(P2,P2PW,dev="dev-p2-000000000001")
if isinstance(p2j,dict) and p2j.get("accessToken"):
    a1,_=call("PUT","/api/records/"+str(rid),p2j["accessToken"],{"scope":"Dị ứng","title":"x","content":"x"},dev="dev-p2-000000000001")
    a2,_=call("DELETE","/api/records/"+str(rid),p2j["accessToken"],dev="dev-p2-000000000001")
    rec("P05b","Bệnh nhân khác không sửa/xoá được hồ sơ của người này",a1==404 and a2==404,f"sửa {a1}, xoá {a2}")
s,j=call("DELETE","/api/records/"+str(rid),pt); rec("P06","Bệnh nhân xoá hồ sơ nhập nhầm",s in(200,204),f"{s} {j.get('message') if isinstance(j,dict) else j}")
s,j=call("POST","/api/shares",pt,{"scopes":["Dị ứng"],"durationMinutes":45,"allowNotes":False}); rec("P07","Thời hạn không hợp lệ (45 phút) bị từ chối",s==400,f"{s} {j.get('message')}")
s,j=call("POST","/api/shares",pt,{"scopes":[],"durationMinutes":15,"allowNotes":False}); rec("P08","Không chọn mục nào bị từ chối, thông báo tiếng Việt",s==400 and "Validation failed" not in str(j),f"{s} {j.get('message')}")
s,j=call("POST","/api/shares",pt,{"scopes":["Mật khẩu ngân hàng"],"durationMinutes":15,"allowNotes":False}); rec("P09","Phạm vi lạ bị từ chối",s==400,f"{s} {j.get('message')}")
def share(dur=15,notes=True,sc=["Dị ứng","Bệnh nền"]):
    return call("POST","/api/shares",pt,{"scopes":sc,"durationMinutes":dur,"allowNotes":notes})[1]
sh=share(); call("POST","/api/shares/claim",dt,{"token":sh["token"]})
s,j=call("GET","/api/shares/pending",pt); rec("P10","Bệnh nhân thấy yêu cầu kèm tên + cơ sở bác sĩ",s==200 and j["doctorName"] and j["doctorOrganization"],f"{j.get('doctorName')} · {j.get('doctorOrganization')}")
s,j=call("POST",f"/api/shares/{sh['id']}/decision",pt,{"approved":False}); rec("P11","Từ chối yêu cầu",s==200 and j["status"]=="REVOKED",f"{s} {j}")
s,j=call("POST",f"/api/shares/{sh['id']}/decision",pt,{"approved":True}); rec("P12","Không đổi ý duyệt sau khi đã từ chối",s==409,f"{s} {j.get('message')}")
s,j=call("POST",f"/api/shares/{sh['id']}/decision",pt,{}); rec("P13","Gửi quyết định thiếu dữ liệu bị 400",s==400,f"{s}")
sh=share(); s,j=call("POST",f"/api/shares/{sh['id']}/revoke",pt); s,j=call("POST","/api/shares/claim",dt,{"token":sh["token"]}); rec("P14","Huỷ mã QR rồi bác sĩ quét bị từ chối",s==410,f"{s}")
sh=share(); call("POST","/api/shares/claim",dt,{"token":sh["token"]}); call("POST",f"/api/shares/{sh['id']}/decision",pt,{"approved":True})
s1,_=call("GET",f"/api/shares/{sh['id']}/records",dt); call("POST",f"/api/shares/{sh['id']}/revoke",pt); s2,_=call("GET",f"/api/shares/{sh['id']}/records",dt)
rec("P15","Thu hồi phiên đang mở: bác sĩ mất quyền ngay",s1==200 and s2==403,f"trước {s1}, sau {s2}")
# second patient
em=f"bn{int(time.time())}@test.vn"; call("POST","/api/auth/register/otp",b={"email":em}); time.sleep(2)
code=re.findall(r"\b(\d{6})\b","".join(open(f,errors="ignore").read().split("\n\n",1)[-1] for f in sorted(__import__("glob").glob(MAILBOX+"/new/*"),key=__import__("os").path.getmtime)))[-1]
call("POST","/api/auth/register",b={"email":em,"code":code,"displayName":"Trần Thu Ba","password":"matkhau-123456","role":"PATIENT"})
p2=login(em,"matkhau-123456")[1]["accessToken"]
s,j=call("GET",f"/api/shares/{sh['id']}",p2); rec("P16","BN khác không xem được phiên của BN1",s==403,f"{s}")
s,j=call("POST",f"/api/shares/{sh['id']}/revoke",p2); rec("P17","BN khác không thu hồi được phiên của BN1",s==403,f"{s}")
s,j=call("GET","/api/records",p2); rec("P18","BN mới chỉ thấy hồ sơ của mình (0 mục)",s==200 and j==[],f"n={len(j)}")
# notes
sh=share(); call("POST","/api/shares/claim",dt,{"token":sh["token"]}); call("POST",f"/api/shares/{sh['id']}/decision",pt,{"approved":True})
n=call("POST",f"/api/shares/{sh['id']}/notes",dt,{"content":"Giảm muối"})[1]
s,j=call("PATCH",f"/api/shares/notes/{n['id']}",p2,{"approved":True}); rec("P19","BN khác không duyệt được ghi chú của BN1",s==403,f"{s}")
s,j=call("PATCH",f"/api/shares/notes/{n['id']}",pt,{"approved":False}); s,j=call("PATCH",f"/api/shares/notes/{n['id']}",pt,{"approved":True}); rec("P20","Không duyệt lại ghi chú đã từ chối",s==409,f"{s}")
s,j=call("GET","/api/shares/active",pt); rec("P21","BN không gọi được API của bác sĩ",s==403,f"{s}")
s,j=call("GET","/api/admin/doctors/pending",pt); rec("P22","BN không gọi được API admin",s==403,f"{s}")
# audit
s,j=call("GET","/api/audit",pt); acts=sorted(set(e['action'] for e in j))
rec("P23","Nhật ký BN có lượt bác sĩ đọc hồ sơ",any(e['action']=="HEALTH_RECORD_READ" for e in j),f"n={len(j)} {acts}")
for _ in range(25): call("GET",f"/api/shares/{sh['id']}/records",dt)
s,j=call("GET","/api/audit",pt); oldest=j[-1]["action"] if j else None
rec("P24","Nhật ký BN giữ được sự kiện cũ sau nhiều lượt đọc",len(j)<100 or any(e['action']=="DEMO_DATA_SEEDED" for e in j),f"trả về {len(j)} sự kiện, cũ nhất còn thấy: {oldest}")
# logout scope
s,pa=login(P,dev="dev-phone-A-0000001"); s,pb=login(P,dev="dev-tablet-B-000001")
call("POST","/api/auth/logout",pa["accessToken"],dev="dev-phone-A-0000001")
s,j=call("GET","/api/auth/me",pb["accessToken"],dev="dev-tablet-B-000001"); rec("P25","Đăng xuất trên điện thoại không đá máy tính bảng",s==200,f"máy B nhận {s}")
# refresh reuse
s,l=login(P,dev="dev-refresh-00000001"); r1=l["refreshToken"]
s,j=call("POST","/api/auth/refresh",b={"refreshToken":r1},dev="dev-refresh-00000001"); r2=j.get("refreshToken")
s,j=call("POST","/api/auth/refresh",b={"refreshToken":r1},dev="dev-refresh-00000001"); rec("P26","Dùng lại refresh token cũ bị chặn",s==401,f"{s}")
s,j=call("POST","/api/auth/refresh",b={"refreshToken":r2},dev="dev-refresh-00000001"); rec("P27","Phát hiện dùng lại → thu hồi cả chuỗi (token mới cũng chết)",s==401,f"{s}")
# registration
s,j=call("POST","/api/auth/register",b={"email":P,"code":"000000","displayName":"x","password":"abcdefghijk","role":"PATIENT"})
s2,j2=call("POST","/api/auth/register",b={"email":"chua.co@test.vn","code":"000000","displayName":"x","password":"abcdefghijk","role":"PATIENT"})
rec("P28","Không dò được email đã đăng ký qua API đăng ký",s==s2,f"email có thật → {s} '{j.get('message')}'; email chưa có → {s2} '{j2.get('message')}'")
s,j=call("POST","/api/auth/register/otp",b={"email":"x"+em}); s,j=call("POST","/api/auth/register/otp",b={"email":"x"+em}); rec("P29","Xin OTP lại trong 60 giây bị chặn",s==429,f"{s} {j.get('message') if isinstance(j,dict) else j}")
codes=[call("POST","/api/auth/register",b={"email":"x"+em,"code":"11111"+str(i),"displayName":"x","password":"abcdefghijk","role":"PATIENT"})[0] for i in range(6)]
rec("P30","Đoán OTP sai 5 lần thì mã bị huỷ",codes[-1] in (400,410) ,f"{codes}")
s,j=call("POST","/api/auth/register",b={"email":"y"+em,"code":"123456","displayName":"x","password":"abcdefghijk","role":"ADMIN"}); rec("P31","Không tự đăng ký được admin",s in(400,403),f"{s} {j.get('message')}")
time.sleep(61)
# ---------- ADMIN
s,j=call("GET","/api/admin/doctors/pending",at); rec("A01","Admin xem danh sách bác sĩ chờ duyệt",s==200,f"{[d['email'] for d in j]}")
dpid=[d for d in j if d["email"]==DP][0]["id"] if any(d["email"]==DP for d in j) else "doctor-pending"
s,j=call("POST",f"/api/admin/doctors/{dpid}/decision",at,{}); rec("A02","Gửi quyết định rỗng {} bị từ chối (không được hiểu là 'từ chối')",s==400,f"{s} → doctorApproved={j.get('doctorApproved') if isinstance(j,dict) else j}")
s,j=login(DP); rec("A03","Bác sĩ bị từ chối đăng nhập nhận thông báo rõ ràng",s==403,f"{s} '{j.get('message')}'")
s,j=call("GET","/api/admin/doctors/pending",at); rec("A04","Bác sĩ bị từ chối còn trong danh sách để xem lại",any(d['id']==dpid for d in j),f"{[d['email'] for d in j]}")
s,j=call("POST",f"/api/admin/doctors/{dpid}/decision",at,{"approved":True}); s2,j2=login(DP); rec("A05","Duyệt lại qua API (app không có nút)",s==200 and s2==200,f"{s}/{s2}")
s,j=call("POST",f"/api/admin/doctors/patient-demo/decision",at,{"approved":True}); rec("A06","Không 'duyệt bác sĩ' cho tài khoản bệnh nhân",s==404,f"{s}")
s,j=call("POST","/api/admin/doctors/khong-co/decision",at,{"approved":True}); rec("A07","Id không tồn tại trả 404",s==404,f"{s} '{j.get('message')}'")
for _ in range(3): login(P,"sai-mat-khau-1")
s,j=call("GET","/api/admin/alerts",at); rec("A08","Cảnh báo cho biết tài khoản / thiết bị nào bị tấn công",bool(j) and any(k in j[0] for k in ("actor","email","account","device","ip")),f"trường có: {list(j[0].keys()) if j else None}; ví dụ: {j[0] if j else None}")
s,j=call("POST","/api/admin/audit/verify",at); rec("A09","Kiểm tra toàn vẹn nhật ký HMAC",s==200 and j["valid"],f"{j}")
# concurrent writes then verify
def w():
    for _ in range(5): call("GET","/api/records",pt); call("POST","/api/records",pt,{"scope":"Dị ứng","title":"t","content":"c"})
th=[threading.Thread(target=w) for _ in range(6)]; [x.start() for x in th]; [x.join() for x in th]
s,j=call("POST","/api/admin/audit/verify",at); rec("A10","Chuỗi HMAC vẫn đúng sau 30 lượt ghi đồng thời",s==200 and j["valid"],f"{j}")
s,j=call("GET","/api/audit",at); rec("A11","Admin không đọc nhật ký hồ sơ bệnh nhân",s==403,f"{s}")
s,j=call("GET","/api/records",at); rec("A12","Admin không đọc hồ sơ sức khoẻ",s==403,f"{s}")
s,j=call("POST","/api/shares",at,{"scopes":["Dị ứng"],"durationMinutes":15,"allowNotes":False}); rec("A13","Admin không tạo phiên chia sẻ",s==403,f"{s}")
# AD-05: lock patient 2 with wrong passwords, admin sees it as locked and unlocks it
for _ in range(5): login(P2,"sai-mat-khau-0000",dev="dev-locker-00000001")
s0,_=login(P2,P2PW,dev="dev-locker-00000001")
s,acc=call("GET","/api/admin/accounts",at)
row=next((x for x in acc if x.get("email")==P2),{}) if isinstance(acc,list) else {}
s2,_=call("POST","/api/admin/accounts/"+str(row.get("id"))+"/unlock",at)
s3,_=login(P2,P2PW,dev="dev-locker-00000001")
rec("A14","Admin xem tất cả tài khoản và mở khoá tài khoản bị khoá",s==200 and row.get("status")=="LOCKED" and s2==200 and s3==200,
    f"đăng nhập khi khoá {s0}; danh sách {s} trạng thái {row.get('status')}; mở khoá {s2}; đăng nhập lại {s3}")
# the refresh-reuse case (P26) correctly signs out every session of the patient, so sign in again
s,pj=login(P); pt=pj["accessToken"]
s,j=call("GET","/api/admin/accounts",pt); rec("A14b","Bệnh nhân không xem được danh sách tài khoản",s==403,f"{s}")
s,j=call("POST","/api/admin/audit/verify",pt); rec("A15","BN không gọi được kiểm tra HMAC",s==403,f"{s}")
s,j=call("POST","/api/admin/audit/verify",dt); rec("A16","BS không gọi được kiểm tra HMAC",s==403,f"{s}")
print("FAILS:",json.dumps([r[:2] for r in R if not r[2]],ensure_ascii=False))
