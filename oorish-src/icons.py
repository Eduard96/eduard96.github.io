# Иконки из того же вектора: глаза соединены, как в центральном варианте
import asyncio
from playwright.async_api import async_playwright
def svg(k, r):
    g='<g stroke="#6248C9" stroke-width="50" stroke-linecap="round"><path d="M55 125L121 182M190 52L215 139"/></g><g fill="none" stroke="#0D0A1C" stroke-width="62"><circle cx="263" cy="369" r="141"/><circle cx="587" cy="369" r="141"/></g><g fill="#0D0A1C"><circle cx="329" cy="371" r="58"/><circle cx="653" cy="371" r="58"/></g>'
    return f'<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 1024 1024"><rect width="1024" height="1024" rx="{r}" fill="#FBF5EF"/><g transform="translate(512 512) scale({k}) translate(-395 -288)">{g}</g></svg>'
open('../oorish/icon.svg','w').write(svg(1.12,230))
async def m():
    async with async_playwright() as p:
        b=await p.chromium.launch(executable_path='/usr/bin/google-chrome'); 
        for n,s,k,r in [('icon-192',192,1.12,230),('icon-512',512,1.12,230),('icon-180',180,1.02,0),('icon-mask',512,.86,0)]:
            pg=await b.new_page(viewport={'width':s,'height':s}); await pg.set_content(f'<style>*{{margin:0}}svg{{display:block;width:{s}px}}</style>'+svg(k,r)); await pg.screenshot(path=f'../oorish/{n}.png',omit_background=True)
        await b.close()
asyncio.run(m())
