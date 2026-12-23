"""Bấm 2 lần, hai máy cùng lúc, gửi lại sau mất mạng, dò email và OTP (lỗi OTP-03/04, BN2, MC2). Máy chủ local, dữ liệu sạch.

Biến môi trường: MEDIPASS_API, MEDIPASS_MAILBOX (hộp thư SMTP giả). Đặt MEDIPASS_AUTH_RATE_LIMIT thật lớn khi chạy.
"""
import requests,time,os,glob,re,threading,statistics as st
B=os.environ["MEDIPASS_API"];MB=os.environ["MEDIPASS_MAILBOX"]
def call(m,p,t=None,b=None,dev="probe-dev-000000001"):
    h={"X-MediPass-Device-Id":dev,"X-MediPass-Device-Info":"Probe"}
    if t:h["Authorization"]="Bearer "+t
    r=requests.request(m,B+p,json=b,headers=h)
    try:return r.status_code,r.json()
    except Exception:return r.status_code,r.text
def rec(i,ok,name,d=""): print("PASS" if ok else "FAIL",i,name,"|",str(d)[:260],flush=True)
def login(e,pw="demo1234",dev="probe-dev-000000001"): return call("POST","/api/auth/login",b={"email":e,"password":pw},dev=dev)
def par(*fs):
    out=[None]*len(fs);bar=threading.Barrier(len(fs))
    def r(i): bar.wait(); out[i]=fs[i]()
    th=[threading.Thread(target=r,args=(i,)) for i in range(len(fs))];[x.start() for x in th];[x.join() for x in th];return out
def code(to):
    for _ in range(50):
        for f in sorted(glob.glob(MB+"/new/*"),reverse=True):
            t=open(f,encoding="utf8").read()
            if to in t and (m:=re.search(r"\b(\d{6})\b",t.split("\n\n",1)[1])): return m[1]
        time.sleep(.1)
P="minh.nguyen.medipass.demo@gmail.com";D="tran.vanb.medipass.demo@gmail.com";A="admin.medipass.demo@gmail.com"
pt=login(P)[1]["accessToken"];dt=login(D,dev="probe-doc-000000001")[1]["accessToken"];at=login(A,dev="probe-adm-000000001")[1]["accessToken"]
u=str(int(time.time()))
otp=lambda e:call("POST","/api/auth/register/otp",b={"email":e})
reg=lambda e,c,pw="matkhau-123456",n="Người Thử",role="PATIENT":call("POST","/api/auth/register",b={"email":e,"code":c,"displayName":n,"password":pw,"role":role})
n=f"moi{u}@test.vn"
a=[otp(P)[0],otp(P)[0]];b=[otp(n)[0],otp(n)[0]]
rec("DO-1",a==b,"Xin OTP 2 lần liền: email đã có / chưa có trả lời như nhau",f"đã có {a}, chưa có {b}")
r1=reg(P,"000000");r2=reg(n,"000000")
rec("DO-2",(r1[0],r1[1].get("message"))==(r2[0],r2[1].get("message")),"Sau khi xin OTP, nhập sai mã: hai loại email trả lời như nhau",f"{r1[0]} {r1[1].get('message')} / {r2[0]} {r2[1].get('message')}")
def tm(f): s=time.perf_counter();f();return (time.perf_counter()-s)*1000
ex=[P,D,A,"nguyen.hai.an.medipass.demo@gmail.com"]
t1=[tm(lambda e=e:otp(e)) for e in ex];t2=[tm(lambda i=i:otp(f"t{i}{u}@test.vn")) for i in range(4)]
rec("DO-3",abs(st.median(t1)-st.median(t2))<60,"Thời gian xin OTP không lộ email đã có tài khoản",f"đã có {st.median(t1):.0f} ms, chưa có {st.median(t2):.0f} ms")
rec("OTP-T",max(t1+t2)<1000,"Máy chủ trả lời xin OTP dưới 1 giây",f"chậm nhất {max(t1+t2):.0f} ms")
e=f"dk{u}@test.vn";otp(e);c=code(e);o=par(*[lambda:reg(e,c)]*2);s=sorted(x[0] for x in o)
rec("DK-1",s[0]==201 and s[1] in(201,400,409),"Bấm Đăng ký 2 lần cùng lúc không gây lỗi 500",[(x[0],x[1].get("message") if isinstance(x[1],dict) else x[1]) for x in o])
for i,(nm,pw) in enumerate((("100 ký tự ASCII","a"*100),("40 chữ có dấu","ữ"*40))):
    e=f"mk{i}{u}@test.vn";otp(e);x=reg(e,code(e),pw);l=login(e,pw)[0]
    rec(f"DK-2{i}",x[0]==201 and l==200 or x[0]==400,f"Mật khẩu {nm}",f"đăng ký {x[0]} {x[1].get('message') if isinstance(x[1],dict) else x[1]}; đăng nhập {l}")
x=otp("a@"+".".join(["b"*60]*3)+".vn"+"n"*20);rec("DK-3",x[0] in(202,400),"Email dài hơn cột dữ liệu",f"{x[0]} {x[1]}")
x=otp(f"dai{u}@"+".".join(["b"*60]*3)+".vnn");rec("DK-3b",x[0]==400,"Email 200 ký tự bị báo lỗi rõ ràng",f"{x[0]} {x[1]}")
body={"scope":"Dị ứng","title":"Gửi lại "+u,"content":"mất mạng khi đang lưu"}
call("POST","/api/records",pt,body);call("POST","/api/records",pt,body)
k=sum(r["title"]==body["title"] for r in call("GET","/api/records",pt)[1]);rec("HS-1",k==1,"Mất phản hồi rồi bấm Lưu lại không tạo hồ sơ trùng",f"{k} bản")
for i,(nm,ms) in enumerate((("năm 26 sau CN",-61340000000000),("50 năm tới",int(time.time()*1000)+50*365*86400000))):
    x=call("POST","/api/records",pt,{"scope":"Dị ứng","title":"ngày","content":"x","visitDateEpochMs":ms});rec(f"HS-2{i}",x[0]==400,"Ngày khám vô lý bị từ chối: "+nm,x[0])
x=call("POST","/api/records",pt,{"scope":"Dị ứng","title":"💊 thuốc","content":"👍 a\u0000b"});rec("HS-3",x[0] in(200,400),"Biểu tượng cảm xúc và ký tự lạ",f"{x[0]}")
def share(notes=True):
    s=call("POST","/api/shares",pt,{"scopes":["Dị ứng"],"durationMinutes":15,"allowNotes":notes})[1];call("POST","/api/shares/claim",dt,{"token":s["token"]},dev="probe-doc-000000001");return s["id"]
dec=lambda i,v:call("POST",f"/api/shares/{i}/decision",pt,{"approved":v})
bad=[]
for _ in range(8):
    i=share();o=par(lambda:dec(i,True),lambda:dec(i,False));z=call("GET",f"/api/shares/{i}",pt)[1]
    if sorted(x[0] for x in o)!=[200,409]: bad.append(([x[0] for x in o],z["status"],z["closeReason"]))
    call("POST",f"/api/shares/{i}/revoke",pt)
rec("DUA-1",not bad,"Đồng ý và Từ chối cùng lúc: chỉ một cái được nhận",f"{len(bad)}/8 lần sai {bad[:3]}")
bad=[]
for _ in range(8):
    i=share();o=par(lambda:dec(i,True),lambda:call("POST",f"/api/shares/{i}/revoke",pt));z=call("GET",f"/api/shares/{i}",pt)[1]
    if o[1][0]==200 and z["status"]!="REVOKED": bad.append(([x[0] for x in o],z["status"]))
    call("POST",f"/api/shares/{i}/revoke",pt)
rec("DUA-2",not bad,"Thu hồi trùng lúc Đồng ý: phiên phải đóng",f"{len(bad)}/8 lần sai {bad[:3]}")
i=share();dec(i,True);bad=[]
for q in range(8):
    nt=call("POST",f"/api/shares/{i}/notes",dt,{"content":f"ghi chú {u}-{q}"},dev="probe-doc-000000001")[1]
    o=par(*[lambda:call("PATCH",f"/api/shares/notes/{nt['id']}",pt,{"approved":True})]*2)
    k=sum(r["content"]==f"ghi chú {u}-{q}" for r in call("GET","/api/records",pt)[1])
    if k!=1: bad.append(([x[0] for x in o],k))
rec("DUA-3",not bad,"Duyệt ghi chú 2 lần cùng lúc: chỉ 1 hồ sơ",f"{len(bad)}/8 lần sai {bad[:3]}")
j=call("GET","/api/audit",pt)[1]
rec("NK-1",not any(x["actor"] in("system","") for x in j),"Nhật ký bệnh nhân không hiện mã nội bộ 'system'",sorted({x["actor"] for x in j}))
x=call("POST","/api/admin/audit/verify",at);rec("AD-1",x[1]["valid"],"Chuỗi HMAC đúng sau mọi ca đua",x[1])
e=f"doan{u}@test.vn";otp(e);c=code(e);w=[x for x in ("%06d"%k for k in range(111111,111140)) if x!=c][:12]
o=par(*[lambda x=x:reg(e,x) for x in w]);z=reg(e,c)
rec("DO-4",sum(x[0]==400 and "không đúng" in x[1]["message"] for x in o)<=5 and z[0]!=201,"Đoán OTP song song 12 lần: chỉ 5 lần được xét, mã bị hủy",f"{[x[0] for x in o]}; mã đúng sau đó: {z[0]}")
