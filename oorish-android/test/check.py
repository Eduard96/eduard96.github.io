# Телефон-эмулятор и браузер на компьютере находят друг друга через открытые узлы. Ничего не публикуется.
import subprocess as sp, time, os, json, urllib.request, threading, http.server, functools, traceback
import websocket
from playwright.sync_api import sync_playwright
os.makedirs('shots', exist_ok=True); log = open('shots/log.txt', 'w')
def say(*a): print(*a, flush=True); print(*a, file=log, flush=True)
adb = lambda *a: sp.run(['adb', *a], capture_output=True)
def shot(n): open(f'shots/{n}.png', 'wb').write(adb('exec-out', 'screencap', '-p').stdout)
H = functools.partial(http.server.SimpleHTTPRequestHandler, directory='oorish'); H.log_message = lambda *a: None
threading.Thread(target=http.server.ThreadingHTTPServer(('127.0.0.1', 8080), H).serve_forever, daemon=True).start()
def js(x):
    pid = adb('shell', 'pidof', 'am.oorish.app').stdout.decode().strip()
    adb('forward', 'tcp:9333', f'localabstract:webview_devtools_remote_{pid}')
    u = json.load(urllib.request.urlopen('http://127.0.0.1:9333/json', timeout=10))[0]['webSocketDebuggerUrl']
    w = websocket.create_connection(u, suppress_origin=True, timeout=20)
    w.send(json.dumps({'id': 1, 'method': 'Runtime.evaluate', 'params': {'expression': x, 'returnByValue': True, 'awaitPromise': True}}))
    while True:
        r = json.loads(w.recv())
        if r.get('id') == 1: w.close(); return r['result']['result'].get('value')
try:
    say(adb('install', '-r', 'oorish-android/app/build/outputs/apk/debug/app-debug.apk').stdout.decode())
    adb('shell', 'am', 'start', '-n', 'am.oorish.app/.MainActivity'); time.sleep(15); shot('1-home')
    say('ua', js('navigator.userAgent')); say('secure', js('isSecureContext')); say('relays app', js('__oorish.relays()'))
    with sync_playwright() as p:
        b = p.chromium.launch(channel='chrome', args=['--disable-features=WebRtcHideLocalIpsWithMdns']); g = b.new_page(); g.goto('http://localhost:8080/')
        for i in range(18):
            time.sleep(5); a, c = js('__oorish.peers()'), g.evaluate('__oorish.peers()')
            if a and c: break
        say('peers app', a, 'browser', c, 'after', (i + 1) * 5, 's'); say('relays browser', g.evaluate('__oorish.relays()')); shot('2-peer'); b.close()
    js("location.hash='#/w/new'"); time.sleep(2); shot('3-editor'); adb('shell', 'input', 'keyevent', '4'); time.sleep(1)
    say('after back', js('location.hash')); js("location.hash='#/me'"); time.sleep(1); shot('4-me')
    adb('shell', 'cmd', 'uimode', 'night', 'yes'); time.sleep(6); shot('5-night')
except Exception: say(traceback.format_exc())
open('shots/logcat.txt', 'wb').write(adb('logcat', '-d', '-s', 'chromium', 'AndroidRuntime', 'cr_').stdout)
