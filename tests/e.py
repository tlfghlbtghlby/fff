import subprocess, re
from playwright.sync_api import sync_playwright
B='http://localhost:8787'
def sql(q): return subprocess.run(['psql','-h','/tmp/pg','-p','5455','-U','postgres','-d','h','-tAc',q],capture_output=True,text=True).stdout.strip()
slug=sql("select slug from shops limit 1")
errs=[]
with sync_playwright() as p:
    br=p.chromium.launch()
    def page(scheme='light'):
        c=br.new_context(viewport={'width':390,'height':800},color_scheme=scheme,timezone_id='Asia/Baghdad',locale='ar-IQ')
        pg=c.new_page(); pg.on('pageerror',lambda e:errs.append(str(e))); pg.on('console',lambda m:m.type=='error' and errs.append(m.text)); return c,pg
    _,barber=page('dark'); barber.goto(B+'/app/')
    barber.fill('input[autocomplete=username]','07701234567'); barber.fill('input[type=password]','testpass123'); barber.click('button[type=submit]')
    barber.wait_for_selector('.fab'); 
    _,cust=page(); cust.goto(B+'/'+slug); cust.wait_for_selector('text=حلاقة شعر')
    cust.click('button.card:has-text("حلاقة شعر")'); cust.click('.chips.scroll button >> nth=1'); cust.wait_for_selector('.grid button')
    cust.click('.grid button >> nth=2'); cust.fill('input[autocomplete=name]','مصطفى <img src=x>'); cust.fill('input[type=tel]','07809998877')
    cust.screenshot(path='1book.png',full_page=True)
    cust.click('text=تأكيد الحجز'); cust.wait_for_url('**/b/*'); cust.wait_for_selector('.hero'); cust.screenshot(path='2status.png')
    print('booking', sql("select status,source,customer_phone,to_char(start_at at time zone 'Asia/Baghdad','HH24:MI'),price from bookings"))
    barber.click('.tabs button:has-text("الإعدادات")'); barber.click('text=مزامنة الآن'); barber.wait_for_selector('.tabs button:has-text("(1)")')
    barber.click('.tabs button:has-text("الطلبات")'); barber.screenshot(path='3req.png'); barber.click('button.btn:text-is("قبول")'); barber.wait_for_timeout(1500)
    print('after accept', sql("select status from bookings"))
    cust.reload(); cust.wait_for_selector('text=مؤكد')
    barber.click('.tabs button:has-text("المواعيد")'); barber.click('.chips.scroll button:has-text("غداً")')
    # بلا إنترنت
    barber.context.set_offline(True)
    barber.click('.fab'); barber.fill('.sheet input >> nth=0','زبون حاضر'); barber.click('.sheet .chip:has-text("شعر ولحية")'); barber.fill('.sheet input[type=time]','12:00'); barber.click('.sheet button:has-text("حفظ")')
    barber.wait_for_selector('button.card:has-text("زبون حاضر")'); print('offline count', sql("select count(*) from bookings"))
    barber.context.set_offline(False); barber.wait_for_timeout(2500); print('online count', sql("select count(*) from bookings"))
    barber.screenshot(path='4day.png')
    barber.click('button.card:has-text("زبون حاضر") >> nth=0'); barber.click('.sheet button:has-text("تم الحلاقة")'); barber.wait_for_timeout(800)
    barber.click('.tabs button:has-text("التقارير")'); barber.screenshot(path='5rep.png',full_page=True)
    barber.click('.tabs button:has-text("الإعدادات")'); barber.screenshot(path='6set.png',full_page=True)
    barber.click('text=موقع الحجز الخاص بك'); barber.wait_for_selector('.qr'); barber.fill('.sheet input','abu-ahmed'); barber.click('text=تغيير الرابط'); barber.wait_for_timeout(1200)
    print('slug', sql("select slug from shops limit 1"))
    barber.click('text=الدوام والحجز'); barber.click('.sheet button:has-text("حفظ")'); barber.wait_for_timeout(1000)
    barber.click('text=الخدمات والأسعار'); barber.click('text=+ إضافة'); barber.fill('.sheet input >> nth=0','صبغ'); barber.fill('.sheet input >> nth=1','15000'); barber.click('.sheet button:has-text("حفظ")'); barber.wait_for_timeout(1000)
    print('services', sql("select count(*) from services"))
    # الإدارة
    sql("insert into auth.users(email,password,email_confirmed_at) values('admin@x.com','adminpass1',now()); insert into admins values('admin@x.com')")
    _,ad=page(); ad.goto(B+'/admin/'); ad.fill('input[type=email]','admin@x.com'); ad.fill('input[type=password]','adminpass1'); ad.click('button:has-text("دخول")')
    ad.wait_for_selector('text=صالون الأناقة'); ad.fill('input[placeholder="9647XXXXXXXXX"]','9647700000000'); ad.click('text=حفظ الإعدادات'); ad.wait_for_timeout(800)
    ad.click('button.card:has-text("صالون الأناقة")'); ad.click('text=إنهاء الاشتراك الآن'); ad.click('.sheet button.danger:text-is("إنهاء")'); ad.wait_for_timeout(1000)
    ad.screenshot(path='7admin.png',full_page=True)
    cust.goto(B+'/abu-ahmed'); cust.wait_for_selector('text=متوقف'); 
    barber.reload(); barber.wait_for_selector('text=التصفح فقط'); barber.screenshot(path='8exp.png')
    ad.click('button.card:has-text("صالون الأناقة")'); ad.click('text=+30'); ad.wait_for_timeout(800)
    print('expires', sql("select expires_at>now()+interval '29 days' from shops"))
    ad.click('button.card:has-text("صالون الأناقة")'); ad.fill('.sheet input[autocomplete=off]','newpass999'); ad.click('text=تغيير كلمة المرور'); ad.wait_for_timeout(1500)
    print('pw', sql("select password from auth.users where email like '964%'"))
    br.close()
print('errors',errs)
