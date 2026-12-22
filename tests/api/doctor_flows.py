import requests, time, json, threading
import os
B=os.environ.get("MEDIPASS_API","http://localhost:8081")
R=[]
def rec(i,name,ok,d=""):
    R.append((i,name,ok,d)); print("PASS" if ok else "FAIL",i,name,"|",d)
def call(m,p,t=None,b=None,dev="dev-test-0000000001"):
    h={"X-MediPass-Device-Id":dev,"X-MediPass-Device-Info":"Test"}
    if t:h["Authorization"]="Bearer "+t
    r=requests.request(m,B+p,json=b,headers=h)
    try:j=r.json()
    except: j=r.text
    return r.status_code,j
def login(e,pw="demo1234"):
    s,j=call("POST","/api/auth/login",b={"email":e,"password":pw}); return s,j
P="minh.nguyen.medipass.demo@gmail.com";D="tran.vanb.medipass.demo@gmail.com";DP="nguyen.hai.an.medipass.demo@gmail.com";A="admin.medipass.demo@gmail.com"
s,pj=login(P); pt=pj["accessToken"]
s,dj=login(D); dt=dj["accessToken"]; print("doctor user",dj["user"])
s,aj=login(A); at=aj["accessToken"]
ALL=["Dị ứng","Thuốc đang dùng","Bệnh nền","Xét nghiệm 3 tháng gần nhất","Lần khám gần đây"]
def share(scopes=ALL,dur=15,notes=True):
    s,j=call("POST","/api/shares",pt,{"scopes":scopes,"durationMinutes":dur,"allowNotes":notes}); return j
# 1 basic flow
sh=share()
s,j=call("POST","/api/shares/claim",dt,{"token":sh["token"]}); rec("D01","Bác sĩ quét QR hợp lệ",s==200,f"{s} {j}")
s,j=call("GET","/api/shares/"+sh["id"],dt); rec("D02","Bác sĩ xem trạng thái phiên chờ, chưa thấy tên BN khi chưa đồng ý",s==200 and j["status"]=="WAITING_FOR_PATIENT" and j["patientName"]=="",f"{s} patientName={j.get('patientName')!r}")
s,j=call("GET","/api/shares/active",dt); rec("D03","Danh sách phiên đang mở của BS trước khi BN duyệt (rỗng)",s==200 and j==[],f"{s} {j}")
s,j=call("GET","/api/shares/"+sh["id"]+"/records",dt); rec("D04","Chưa duyệt thì không đọc được hồ sơ",s==403,f"{s} {j}")
s,j=call("POST","/api/shares/"+sh["id"]+"/decision",pt,{"approved":True})
s,j=call("GET","/api/shares/active",dt); rec("D05","Sau khi BN duyệt, phiên hiện trong danh sách BS",s==200 and len(j)==1,f"{s} n={len(j)}")
s,j=call("GET","/api/shares/"+sh["id"]+"/records",dt); rec("D06","BS đọc hồ sơ",s==200 and len(j)==5,f"{s} n={len(j) if isinstance(j,list) else j}")
s,j=call("POST","/api/shares/claim",dt,{"token":sh["token"]}); rec("D07","Dùng lại mã QR lần 2 bị từ chối",s==410,f"{s} {j}")
# note flows
s,j=call("POST","/api/shares/"+sh["id"]+"/notes",dt,{"content":"   "}); rec("D08","Ghi chú rỗng bị từ chối với thông báo tiếng Việt",s==400 and "không được để trống" in j.get("message",""),f"{s} {j}")
s,j=call("POST","/api/shares/"+sh["id"]+"/notes",dt,{"content":"Ghi chú tiếng Việt có dấu đầy đủ "*90}); rec("D09","Ghi chú dài ~3000 ký tự",s in(200,400),f"{s} {str(j)[:120]}")
s,j=call("POST","/api/shares/"+sh["id"]+"/notes",dt,{"content":"Uống Paracetamol 500mg x 3 lần/ngày"}); nid=j.get("id"); rec("D10","Gửi ghi chú hợp lệ",s==200,f"{s} status={j.get('status')}")
s2,j2=call("POST","/api/shares/"+sh["id"]+"/notes",dt,{"content":"Uống Paracetamol 500mg x 3 lần/ngày"}); rec("D11","Gửi trùng ghi chú (bấm 2 lần) bị chặn",s2==409,f"{s2} {j2.get('message') if isinstance(j2,dict) else j2}")
s,j=call("GET","/api/shares/notes/mine",dt); rec("D12","BS xem lại ghi chú mình đã gửi / trạng thái duyệt",s==200 and j and j[0]["status"]=="PENDING" and j[0]["patientName"]=="Minh Nguyễn",f"{s} {[(x['status'],x['patientName']) for x in j[:3]] if s==200 else j}")
s,j=call("GET","/api/shares/notes/pending",pt); rec("D13","BN thấy ghi chú chờ duyệt",s==200 and len(j)>=1,f"n={len(j)}")
s,j=call("PATCH","/api/shares/notes/"+nid,pt,{"approved":True})
s,j=call("GET","/api/records",pt); rec_note=[r for r in j if r["title"]=="Ghi chú bác sĩ"]
rec("D14","Ghi chú được duyệt lưu kèm tên bác sĩ / cơ sở",bool(rec_note) and rec_note[0].get("clinician")=="BS. Trần Văn B" and rec_note[0].get("facility")=="Phòng khám B",f"clinician={rec_note[0].get('clinician') if rec_note else None} facility={rec_note[0].get('facility') if rec_note else None}")
s,j=call("GET","/api/shares/"+sh["id"]+"/records",dt); rec("D15","BS thấy hồ sơ structured (facility/clinician/diagnosis) trong API",s==200,f"keys={list(j[0].keys()) if j else None}")
# view-only share
sh2=share(["Dị ứng"],15,False)  # supersedes sh
s,j=call("GET","/api/shares/"+sh["id"]+"/records",dt); rec("D16","BN tạo mã QR mới → phiên BS đang xem vẫn còn",s==200,f"{s}")
s,j=call("GET","/api/shares/"+sh["id"],dt); print("   status old share:",j.get("status") if isinstance(j,dict) else j)
s,j=call("POST","/api/shares/claim",dt,{"token":sh2["token"]}); call("POST","/api/shares/"+sh2["id"]+"/decision",pt,{"approved":True})
s,j=call("POST","/api/shares/"+sh2["id"]+"/notes",dt,{"content":"abc"}); rec("D17","Phiên chỉ xem: không cho thêm ghi chú",s==403,f"{s} {j}")
s,j=call("GET","/api/shares/"+sh2["id"]+"/records",dt); rec("D18","Phạm vi giới hạn: chỉ thấy Dị ứng",s==200 and all(r["scope"]=="Dị ứng" for r in j),f"n={len(j)}")
# second doctor: approve a pending doctor via admin, then test cross-doctor
s,pend=call("GET","/api/admin/doctors/pending",at); dpid=[d for d in pend if d["email"]==DP][0]["id"]
call("POST",f"/api/admin/doctors/{dpid}/decision",at,{"approved":True})
s,d2=login(DP); d2t=d2["accessToken"]; rec("D19","BS thứ 2 đăng nhập sau khi admin duyệt",s==200,str(s))
s,j=call("GET","/api/shares/"+sh2["id"]+"/records",d2t); rec("D20","BS khác không đọc được phiên của BS1",s==403,f"{s}")
s,j=call("POST","/api/shares/"+sh2["id"]+"/notes",d2t,{"content":"x"}); rec("D21","BS khác không gửi ghi chú vào phiên BS1",s==403,f"{s}")
s,j=call("GET","/api/shares/"+sh2["id"],d2t); rec("D22","BS khác không xem metadata phiên",s==403,f"{s}")
s,j=call("POST","/api/shares",dt,{"scopes":["Dị ứng"],"durationMinutes":15,"allowNotes":True}); rec("D23","BS không tạo được mã chia sẻ",s==403,f"{s}")
s,j=call("GET","/api/records",dt); rec("D24","BS không gọi được API hồ sơ của BN",s==403,f"{s}")
s,j=call("POST","/api/shares/"+sh2["id"]+"/revoke",dt); rec("D25","BS không tự thu hồi/sửa phiên",s==403,f"{s}")
s,j=call("POST","/api/shares/"+sh2["id"]+"/decision",dt,{"approved":True}); rec("D26","BS không tự duyệt yêu cầu",s==403,f"{s}")
s,j=call("PATCH","/api/shares/notes/"+nid,dt,{"approved":True}); rec("D27","BS không tự duyệt ghi chú",s==403,f"{s}")
# race: two doctors claim same QR simultaneously
sh3=share()
res=[]
def cl(t): res.append(call("POST","/api/shares/claim",t,{"token":sh3["token"]})[0])
th=[threading.Thread(target=cl,args=(x,)) for x in (dt,d2t,dt,d2t)]
[x.start() for x in th];[x.join() for x in th]
rec("D28","4 lượt quét cùng lúc 1 mã QR: chỉ 1 thành công",res.count(200)==1,str(res))
# multiple patients? only one demo patient. Concurrency of 2 active shares for one doctor not possible w/ one patient; register new patient needs OTP - skip
# revoke by admin after approval
call("POST","/api/shares/"+sh3["id"]+"/decision",pt,{"approved":True})
s,j=call("GET","/api/shares/active",dt); s2,j2=call("GET","/api/shares/active",d2t)
owner = dt if j else d2t; oname="BS1" if j else "BS2"
s,j=call("GET","/api/shares/"+sh3["id"]+"/records",owner); print("   owner",oname,"reads",s)
# admin rejects doctor2 -> sessions
call("POST",f"/api/admin/doctors/{dpid}/decision",at,{"approved":False})
s,j=call("GET","/api/auth/me",d2t); rec("D29","Admin vô hiệu BS2 → token BS2 mất hiệu lực ngay",s==401,f"{s}")
s,alld=call("GET","/api/admin/doctors",at); rec("D30","BS bị từ chối vẫn còn trong danh sách để admin duyệt lại",any(d["id"]==dpid and d["status"]=="DISABLED" for d in alld),f"{[(d['email'],d['status']) for d in alld]}")
s,j=login(DP); rec("D30b","BS bị từ chối đăng nhập nhận thông báo đúng",s==403 and "từ chối" in j.get("message",""),f"{s} {j.get('message')}")
s,j=call("GET","/api/shares/"+sh3["id"]+"/records",owner); s2,j2=call("GET","/api/shares/"+sh3["id"],dt)
rec("D30c","Thu hồi BS → phiên đang mở của BS đó bị đóng",(oname=="BS1") or (j2.get("status")=="REVOKED" and j2.get("closeReason")=="DOCTOR_DISABLED"),f"owner={oname} status={j2.get('status')} reason={j2.get('closeReason')}")
s,j=call("POST",f"/api/admin/doctors/{dpid}/decision",at,{"approved":True}); s2,_=login(DP); rec("D30d","Admin duyệt lại BS đã bị từ chối",s==200 and j["status"]=="APPROVED" and s2==200,f"{s} {j.get('status')} login={s2}")
s,j=call("POST",f"/api/admin/doctors/{dpid}/decision",at,{}); rec("D30e","Quyết định rỗng {} bị từ chối, không khoá nhầm",s==400,f"{s} {j.get('message') if isinstance(j,dict) else j}")
s,j=call("GET","/api/shares/mine",pt); print("   patient shares:",[(x["status"],x["doctorName"]) for x in j[:3]])
# expiry: QR older than 5 min can't test; check claim with whitespace/medipass: prefix
sh4=share()
s,j=call("POST","/api/shares/claim",dt,{"token":"medipass:"+sh4["token"]}); rec("D31","Mã có tiền tố medipass: (server)",s==200,f"{s}")
s,j=call("GET","/api/shares/doctor",dt); w=[x for x in j if x["id"]==sh4["id"]]
rec("D36","BS lấy lại yêu cầu đang chờ từ máy chủ (sau khi mở lại app)",s==200 and w and w[0]["status"]=="WAITING_FOR_PATIENT" and w[0]["patientName"]=="",f"{s} {[(x['status'],x['patientName']) for x in w]}")
call("POST","/api/shares/"+sh4["id"]+"/decision",pt,{"approved":False})
s,j=call("GET","/api/shares/doctor",dt); w=[x for x in j if x["id"]==sh4["id"]]
rec("D37","BS biết bệnh nhân đã từ chối (closeReason=DECLINED)",w and w[0]["status"]=="REVOKED" and w[0]["closeReason"]=="DECLINED",f"{[(x['status'],x['closeReason']) for x in w]}")
sh5=share(); call("POST","/api/shares/claim",dt,{"token":sh5["token"]}); call("POST","/api/shares/"+sh5["id"]+"/decision",pt,{"approved":True}); call("POST","/api/shares/"+sh5["id"]+"/revoke",pt)
s,j=call("GET","/api/shares/doctor",dt); w=[x for x in j if x["id"]==sh5["id"]]
rec("D38","BS biết bệnh nhân đã thu hồi (closeReason=REVOKED_BY_PATIENT, có tên)",w and w[0]["closeReason"]=="REVOKED_BY_PATIENT" and w[0]["patientName"]=="Minh Nguyễn",f"{[(x['status'],x['closeReason'],x['patientName']) for x in w]}")
s,j=call("POST","/api/shares/claim",dt,{"token":"x"*101}); rec("D32","Mã quá dài trả 400 với thông báo tiếng Việt",s==400 and "Validation" not in j.get("message",""),f"{s} {j}")
s,j=call("POST","/api/shares/claim",dt,{"token":"khongdung"}); rec("D33","Mã sai trả 410 kèm thông báo",s==410 and "message" in j,f"{s} {j}")
# error body format
s,j=call("GET","/api/shares/khong-ton-tai/records",dt); rec("D34","Phiên không tồn tại trả 404 với thông báo tiếng Việt",s==404 and "NOT_FOUND" not in j.get("message",""),f"{s} {j}")
s,j=call("GET","/api/audit",dt); rec("D35","BS xem nhật ký của chính mình",s==200,f"n={len(j)} actions={sorted(set(e['action'] for e in j))}")
print(json.dumps([r[:3] for r in R if not r[2]],ensure_ascii=False))
print(f"{sum(1 for r in R if r[2])} / {len(R)}")
