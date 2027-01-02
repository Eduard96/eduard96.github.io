import asyncio,sys,os,io
from playwright.async_api import async_playwright
from PIL import Image,ImageDraw
O='/home/claude/work/shots/'; os.makedirs(O,exist_ok=True)
im=Image.new('RGB',(2400,1600))
d=ImageDraw.Draw(im)
for y in range(1600): d.line((0,y,2400,y),fill=(60+y//12,70+y//20,120+y//40))
for i in range(260): x=(i*397)%2400;y=(i*211)%1600; d.line((x,y,x-16,y+90),fill=(210,220,240),width=3)
d.ellipse((900,1100,1700,1400),fill=(230,190,170)); im.save('/tmp/rain.jpg',quality=92)
async def ctx(b,lang,dark=False):
    c=await b.new_context(viewport={'width':390,'height':844},device_scale_factor=2,is_mobile=True,has_touch=True,locale=lang,color_scheme='dark' if dark else 'light',service_workers='block',bypass_csp=True)
    if dark: await c.add_init_script('delete Promise.withResolvers;delete AbortSignal.any;for(const k of ["difference","intersection","union"])delete Set.prototype[k]')  # движок постарше
    p=await c.new_page(); p.errs=[]; p.on('pageerror',lambda e:p.errs.append(str(e))); p.on('console',lambda m:p.errs.append(m.text) if m.type in('error','warning') else None)
    await p.goto('http://localhost:8080/'); await p.wait_for_selector('.hero')
    await p.evaluate("""()=>new Promise(r=>{const q=indexedDB.open('oorish',1);q.onsuccess=()=>{const t=q.result.transaction('kv','readwrite');t.objectStore('kv').put(['ws://localhost:7777'],'relays');t.oncomplete=r}})""")
    await p.reload(); await p.wait_for_selector('.hero'); return p
async def write(p,thing,title,text,pic=None,nm=None):
    await p.click('.tabs .pen'); await p.fill('.ab',thing); await p.fill('.ti',title); await p.fill('.tx',text[0])
    if pic:
        await p.set_input_files('input[type=file]',pic); await p.wait_for_selector('.blocks figure'); await p.locator('.tx').last.fill(text[1])
    await p.wait_for_timeout(700)
    if nm: await p.screenshot(path=O+'edit.png')
    await p.click('.btn.main.sm')
    if nm: await p.wait_for_selector('dialog'); await p.fill('dialog input',nm); await p.click('dialog .main')
    await p.wait_for_selector('.read')
async def main():
    async with async_playwright() as pw:
        b=await pw.chromium.launch(executable_path='/usr/bin/google-chrome',args=['--disable-features=WebRtcHideLocalIpsWithMdns'])
        A=await ctx(b,'ru-RU'); B=await ctx(b,'hy-AM',True)
        await A.screenshot(path=O+'empty.png'); await B.screenshot(path=O+'empty_hy.png')
        try: await B.wait_for_function('__oorish.peers()>0',timeout=40000); print('P2P connected')
        except Exception as e: print('NO P2P',A.errs,B.errs)
        await write(A,'Дождь','Дождь чинит город',['Все говорят: испортилась погода. А я вижу, как город наконец **останавливается**.\n\n> Под навесом незнакомые люди впервые за день смотрят в одну сторону.','## Что слышно\n\nУ каждой крыши свой голос. Жесть спешит, черепица думает.'],'/tmp/rain.jpg','Анна')
        await A.wait_for_timeout(1500); await A.screenshot(path=O+'art_A.png',full_page=True)
        await B.wait_for_selector('.item',timeout=15000); print('article arrived')
        await B.wait_for_timeout(3000); await B.screenshot(path=O+'feed_B.png')
        await B.click('.hit'); await B.wait_for_selector('.read img')
        try: await B.wait_for_function("(i=>i.naturalWidth>=1600&&!i.classList.contains('blur'))(document.querySelector('.read img'))",timeout=20000); print('FULL picture arrived over P2P')
        except Exception: print('picture:',await B.evaluate("document.querySelector('.read img').naturalWidth+' '+document.querySelector('.read img').className"))
        await B.click('.see'); await A.wait_for_function("document.querySelector('.see b')?.textContent==='1'",timeout=8000); print('reaction arrived')
        await B.click('.react a.btn'); await B.wait_for_selector('.ab'); print('about prefilled:',await B.input_value('.ab'))
        await B.fill('.ti','Անձրևը հիշում է բակը'); await B.fill('.tx','Իմ մանկության բակում անձրևը միշտ նույն տեղից էր սկսվում՝ ծիրանենու տակից։ Հիմա էլ, երբ անձրև է գալիս, ես այնտեղ եմ։'); await B.click('.btn.main.sm'); await B.fill('dialog input','Արամ'); await B.click('dialog .main'); await B.wait_for_selector('.read')
        await A.wait_for_selector('.oth',timeout=9000); print('second view linked')
        for p,n in((A,'A'),(B,'B')):
            for r,s in(('#/','home'),('#/things','things'),('#/people','people'),('#/me','me')):
                await p.evaluate('h=>location.hash=h',r); await p.wait_for_timeout(700); await p.screenshot(path=O+f'{s}_{n}.png')
        await A.evaluate("location.hash='#/things'"); await A.click('.words a'); await A.wait_for_timeout(500); await A.screenshot(path=O+'thing_A.png')
        # удаление расходится
        await A.evaluate("location.hash='#/'"); await A.wait_for_timeout(300)
        await A.locator('.hit',has_text='чинит').click(); await A.locator('.top .round').last.click(); await A.click('dialog .row:nth-child(2)'); await A.click('dialog .main')
        await B.wait_for_function('__oorish.arts()===1',timeout=9000); print('deletion spread')
        # автор ушёл, третий читает с узла
        await A.close(); await B.close(); C=await ctx(b,'en-US'); await C.wait_for_selector('.item',timeout=9000); print('reader without author online: ok'); await C.screenshot(path=O+'home_C.png')
        print('errors',[x for x in A.errs+B.errs+C.errs][:8]); await b.close()
asyncio.run(main())
