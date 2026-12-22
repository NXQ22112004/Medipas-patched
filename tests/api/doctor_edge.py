import requests, os, json, threading, time, subprocess
B=os.environ.get("MEDIPASS_API","http://localhost:8081")
H2JAR=os.environ.get("H2_JAR"); H2URL=os.environ.get("H2_URL")
R=[]
def rec(i,name,ok,d=""):
    R.append((i,name,ok,d)); print("PASS" if ok else "FAIL",i,name,"|",d)
def call(m,p,t=None,b=None):
    h={"X-MediPass-Device-Id":"edge-dev-000000001"}
    if t: h["Authorization"]="Bearer "+t
    r=requests.request(m,B+p,json=b,headers=h)
    try: j=r.json()
    except Exception: j=r.text
    return r.status_code,j
def login(e,pw="demo1234"):
    s,j=call("POST","/api/auth/login",b={"email":e,"password":pw}); return j.get("accessToken") if isinstance(j,dict) else None
def sql(q):
    return subprocess.run(["java","-cp",H2JAR,"org.h2.tools.Shell","-url",H2URL,"-user","sa","-password","","-sql",q],capture_output=True,text=True).stdout
P="minh.nguyen.medipass.demo@gmail.com"; D="tran.vanb.medipass.demo@gmail.com"; D2="nguyen.hai.an.medipass.demo@gmail.com"
pt=login(P); dt=login(D); at=login("admin.medipass.demo@gmail.com")
s,docs=call("GET","/api/admin/doctors",at)
d2id=[d for d in docs if d["email"]==D2][0]["id"]; call("POST",f"/api/admin/doctors/{d2id}/decision",at,{"approved":True})
d2t=login(D2)
def cleanup():
    s,mine=call("GET","/api/shares/mine",pt)
    for x in mine:
        if x["status"] in("ACTIVE","WAITING_FOR_PATIENT","QR_READY"): call("POST",f"/api/shares/{x['id']}/revoke",pt)
def share(minutes=30,notes=True):
    s,j=call("POST","/api/shares",pt,{"scopes":["Dị ứng","Bệnh nền"],"durationMinutes":minutes,"allowNotes":notes}); return j
cleanup()
# SV1 race: two doctors claim the same QR at the same moment
sh=share(); res={}
def go(name,tok): res[name]=call("POST","/api/shares/claim",tok,{"token":sh["token"]})[0]
ts=[threading.Thread(target=go,args=("d1",dt)),threading.Thread(target=go,args=("d2",d2t))]
[t.start() for t in ts]; [t.join() for t in ts]
rec("SV1","Hai bác sĩ quét cùng 1 mã cùng lúc: chỉ 1 người được",sorted(res.values()).count(200)==1,str(res))
# SV2 same doctor claims twice
s,j=call("POST","/api/shares/claim",dt,{"token":sh["token"]})
rec("SV2","Bác sĩ quét lại mã đã quét: bị từ chối có thông báo",s in(409,410),f"{s} {j.get('message') if isinstance(j,dict) else j}")
# SV3 token with spaces / newline (pasted)
cleanup(); sh=share()
s,j=call("POST","/api/shares/claim",dt,{"token":"  medipass:"+sh["token"]+"\n"})
rec("SV3","Mã dán có khoảng trắng/xuống dòng vẫn nhận",s==200,f"{s} {j.get('message') if isinstance(j,dict) else ''}")
# SV4/5 note length
call("POST",f"/api/shares/{sh['id']}/decision",pt,{"approved":True})
s,j=call("POST",f"/api/shares/{sh['id']}/notes",dt,{"content":"ệ"*3000})
rec("SV4","Ghi chú đúng 3000 ký tự tiếng Việt được nhận",s==200,str(s))
s,j=call("POST",f"/api/shares/{sh['id']}/notes",dt,{"content":"ệ"*3001})
rec("SV5","Ghi chú 3001 ký tự bị từ chối, thông báo tiếng Việt",s==400 and "message" in j,f"{s} {j.get('message') if isinstance(j,dict) else j}")
# SV6 revoked -> records 403, note 403
call("POST",f"/api/shares/{sh['id']}/revoke",pt)
s1,_=call("GET",f"/api/shares/{sh['id']}/records",dt); s2,_=call("POST",f"/api/shares/{sh['id']}/notes",dt,{"content":"sau thu hồi"})
rec("SV6","Sau khi bệnh nhân thu hồi: không đọc hồ sơ, không gửi ghi chú",s1==403 and s2==403,f"records {s1}, note {s2}")
# SV7 QR expired (5 min) -> 410
cleanup(); sh=share()
if H2JAR:
    out=sql(f"update share_grants set qr_expires_at_epoch_ms={int(time.time()*1000)-1000} where id='{sh['id']}'")
    s,j=call("POST","/api/shares/claim",dt,{"token":sh["token"]})
    rec("SV7","Quét mã QR đã quá 5 phút: bị từ chối 410",s==410,f"{s} {j.get('message') if isinstance(j,dict) else j}")
# SV8 session expired -> records, note refused; status EXPIRED with reason
cleanup(); sh=share(); call("POST","/api/shares/claim",dt,{"token":sh["token"]}); call("POST",f"/api/shares/{sh['id']}/decision",pt,{"approved":True})
if H2JAR:
    sql(f"update share_grants set access_expires_at_epoch_ms={int(time.time()*1000)-1000} where id='{sh['id']}'")
    s1,_=call("GET",f"/api/shares/{sh['id']}/records",dt); s2,_=call("POST",f"/api/shares/{sh['id']}/notes",dt,{"content":"quá giờ"})
    s3,j3=call("GET",f"/api/shares/{sh['id']}",dt)
    rec("SV8","Phiên hết giờ: không đọc, không ghi chú, trạng thái EXPIRED",s1 in(403,410) and s2 in(403,410) and j3.get("status")=="EXPIRED",f"records {s1}, note {s2}, status {j3.get('status')} reason {j3.get('closeReason')}")
# SV9 token after logout
t=login(D); call("POST","/api/auth/logout",t)
s,_=call("GET","/api/shares/doctor",t)
rec("SV9","Token cũ sau khi bác sĩ đăng xuất không dùng được",s==401,str(s))
dt=login(D)
# SV10 / SV11 role checks
s,_=call("GET","/api/shares/doctor",pt); rec("SV10","Bệnh nhân gọi API của bác sĩ bị chặn",s==403,str(s))
s,_=requests.get(B+"/api/shares/doctor").status_code,None; rec("SV11","Không đăng nhập gọi API bác sĩ bị chặn",s==401,str(s))
# SV12 guessing codes: many wrong claims
codes=[call("POST","/api/shares/claim",dt,{"token":"doan-ma-%03d"%i})[0] for i in range(60)]
rec("SV12","Đoán mã liên tục (60 lần) bị giới hạn tần suất",429 in codes and codes.index(429)<=10,f"lần bị chặn đầu tiên: {codes.index(429)+1 if 429 in codes else None}, các mã HTTP: {sorted(set(codes))}")
s,al=call("GET","/api/admin/alerts",at)
n=len([a for a in al if "QR" in json.dumps(a)]) if isinstance(al,list) else al
rec("SV13","Đoán mã sai được ghi thành cảnh báo cho admin",isinstance(al,list) and n>0,f"số cảnh báo QR: {n}")
# SV14 token entropy
cleanup(); sh=share(); rec("SV14","Mã chia sẻ đủ dài để không đoán được (>=32 ký tự ngẫu nhiên)",len(sh["token"])>=32,f"độ dài {len(sh['token'])}")
# SV15 (doctor 2: doctor 1 is now blocked for a minute by SV12, as intended) doctor history: notes list after patient rejects
call("POST","/api/shares/claim",d2t,{"token":sh["token"]}); call("POST",f"/api/shares/{sh['id']}/decision",pt,{"approved":True})
s,n1=call("POST",f"/api/shares/{sh['id']}/notes",d2t,{"content":"ghi chú sẽ bị từ chối"})
call("PATCH",f"/api/shares/notes/{n1['id']}",pt,{"approved":False})
s,mine=call("GET","/api/shares/notes/mine",d2t); st=[x["status"] for x in mine if x["id"]==n1["id"]]
rec("SV15","Bác sĩ thấy ghi chú bị bệnh nhân từ chối",st==["REJECTED"],str(st))
s,j=call("POST",f"/api/shares/{sh['id']}/notes",d2t,{"content":"ghi chú sẽ bị từ chối"})
rec("SV16","Gửi lại ghi chú giống ghi chú đã bị từ chối: được phép (không chặn nhầm)",s==200,str(s))
cleanup()
print(json.dumps([r[:2] for r in R if not r[2]],ensure_ascii=False)); print(f"{sum(1 for r in R if r[2])} / {len(R)}")
