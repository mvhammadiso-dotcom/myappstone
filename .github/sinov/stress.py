"""Ilovani tasodifiy bosishlar bilan sinaydi va qulash/qotishlarni yozib oladi: stress.py paket apk urug'"""
import os, re, subprocess, sys, time

pkg, apk, seed = sys.argv[1], sys.argv[2], int(sys.argv[3])


def adb(*a, t=120):
    try:
        return subprocess.run(['adb', *a], capture_output=True, text=True, errors='replace', timeout=t).stdout.strip()
    except subprocess.TimeoutExpired:
        return ''


def sh(s, t=120):
    return adb('shell', s, t=t)


api = int(sh('getprop ro.build.version.sdk') or 0)
print('API', api, pkg)
out = subprocess.run(['adb', 'install', '-r', '-g', apk], capture_output=True, text=True, timeout=300)
print(out.stdout.strip()[-200:], out.stderr.strip()[-300:])
if 'Success' not in out.stdout:
    sys.exit("::error::O'rnatilmadi")
sh('settings put global window_animation_scale 0.5; settings put global hide_error_dialogs 1; settings put secure show_ime_with_hard_keyboard 1')
# Tezlik nazoratchisi emulatorda sukut bo'yicha o'chiq, sinovda yoqiladi
sh('settings put global mros_tezlik 1')
extra = ''
if pkg == 'uz.mros.messages':
    sh(f'cmd role add-role-holder android.app.role.SMS {pkg}' if api >= 29 else f'settings put secure sms_default_application {pkg}')
    for i in range(12):
        sh(f'content insert --uri content://sms --bind address:s:+99890123450{i % 5} --bind body:s:Salom_{i} --bind type:i:{1 + i % 2} --bind read:i:{i % 2}')
if pkg == 'uz.mros.launcher':
    home = sh(f'cmd package resolve-activity --brief -c android.intent.category.HOME {pkg}').split('\n')[-1]
    sh(f'cmd package set-home-activity {home}')
if pkg == 'uz.mros.keyboard':
    ime = [l for l in sh('ime list -a -s').split('\n') if l.startswith(pkg)]
    if ime:
        sh(f'ime enable {ime[0]}; ime set {ime[0]}')
        print('klaviatura:', ime[0])
    extra = ' -p com.android.settings'
adb('logcat', '-G', '16M')
adb('logcat', '-c')
os.makedirs('natija', exist_ok=True)


def pic(name):
    b = subprocess.run(['adb', 'exec-out', 'screencap', '-p'], capture_output=True, timeout=60).stdout
    open(f'natija/{name}.png', 'wb').write(b)


def frames():
    """Chizilgan kadrlar soni va sekinlari"""
    s = sh(f'dumpsys gfxinfo {pkg}')
    n = re.search(r'Total frames rendered: (\d+)', s)
    j = re.search(r'Janky frames: (\d+)', s)
    return (int(n[1]) if n else -1, int(j[1]) if j else -1)


ROUNDS = [
    ('oddiy', '1.0', 'no', 0, 0), ('katta-yozuv-qora', '1.5', 'yes', 0, 0),
    ('yotiq', '1.0', 'no', 1, 0), ('xotira-kam', '1.15', 'yes', 0, 1),
]
for i, (name, font, night, land, kill) in enumerate(ROUNDS):
    sh(f'settings put system font_scale {font}; settings put system accelerometer_rotation 0; settings put system user_rotation {land}; settings put global always_finish_activities {kill}')
    if api >= 29:
        sh(f'cmd uimode night {night}')
    sh(f'am force-stop {pkg}')
    sh(f'monkey -p {pkg} -c android.intent.category.LAUNCHER 1')
    time.sleep(7)
    pic(f'{i}-{name}')
    if not i:
        # Hech narsa qilinmayotganda ilova qayta chizmasligi kerak: aks holda telefon qiziydi va qotadi
        for w in (14, 25):  # ikkinchisi: rasmlar yuklanib bo'lgach
            time.sleep(w)
            sh(f'dumpsys gfxinfo {pkg} reset')
            time.sleep(10)
            print('TINCH HOLAT 10 s:', frames()[0], 'kadr')
        sh(f'dumpsys gfxinfo {pkg} reset')
        for k in range(12):
            sh(f'input swipe 540 {1500 if k % 2 else 700} 540 {700 if k % 2 else 1500} 250')
        print('SURISH: %d kadr, %d sekin' % frames())
    t = time.time()
    r = sh(f'monkey -p {pkg}{extra} -s {seed + i} --throttle 12 --pct-syskeys 0 --pct-appswitch 4 --pct-rotation 2 --ignore-crashes --ignore-timeouts --ignore-security-exceptions --ignore-native-crashes 6000', 240)
    print(name, r.split('\n')[-1][:100], f'{time.time() - t:.0f}s')
    pic(f'{i}-{name}-oxiri')

log = adb('logcat', '-d', '-v', 'brief', t=200)
crash = adb('logcat', '-d', '-b', 'crash', '-v', 'raw', t=60)
blocks = [b for b in re.split(r'(?=FATAL EXCEPTION|\*\*\* \*\*\* \*\*\*)', crash) if pkg in b]
seen = {}
for b in blocks:
    key = '\n'.join([l for l in b.split('\n') if 'Exception' in l or 'Error' in l or pkg in l][:6])
    seen.setdefault(re.sub(r'0x[0-9a-f]+|\d+', '#', key), [0, b])[0] += 1
anr = re.findall(rf'ANR in {re.escape(pkg)}.*', log)
print(f'NATIJA {pkg} api{api}: {len(blocks)} qulash ({len(seen)} xil), {len(anr)} qotish')
for n, b in seen.values():
    print(f'--- {n} marta\n' + b[:3500])
if anr:
    i = log.find('ANR in ' + pkg)
    print('--- qotish\n' + log[i - 200:i + 1500])
    # Qotgan paytda asosiy oqim qaysi kodda turgani
    adb('root'); time.sleep(3)
    for name in sh('ls /data/anr').split()[:12]:
        tr = sh(f'cat /data/anr/{name}')
        if f'Cmd line: {pkg}' not in tr:
            continue
        tr = tr[tr.index(f'Cmd line: {pkg}'):]
        i = tr.find('"main"')
        print('--- asosiy oqim', name, '\n' + '\n'.join(l for l in tr[i:i + 6000].split('\n\n')[0].split('\n') if not l.startswith('  | '))[:2500])
own = [l for l in log.split('\n') if re.match(r'E/', l) and pkg.split('.')[-1] in l.lower()]
print('--- xato yozuvlari\n' + '\n'.join(dict.fromkeys(own[:12])))
