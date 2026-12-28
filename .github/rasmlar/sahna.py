"""Do'konni oxirigacha sinaydi: eski ilovani o'rnatadi, do'kon orqali yangilaydi va versiyasini tekshiradi."""
import urllib.request
from telefon import *

PKG = 'uz.mros.stone'
SMS = 'uz.mros.messages'


def version(pkg):
    m = re.search(r'versionName=(\S+)', sh('dumpsys', 'package', pkg))
    return m[1] if m else None


def need(text, why, limit=90):
    """Matn chiqquncha kutadi; chiqmasa ekran rasmini saqlab to'xtaydi."""
    end = time.time() + limit
    while time.time() < end:
        if find(text):
            return
        close_anr()
        time.sleep(2)
    print(why, '| ekranda:', ' | '.join((n.get('text') or n.get('content-desc') or '') for n in nodes())[:1500])
    print('oldinda:', sh('sh', '-c', 'dumpsys window | grep mCurrentFocus'))
    shot('xato')
    raise SystemExit(why)


def go(text, wait=4):
    need(text, 'topilmadi: ' + text)
    tap(text, wait=wait, must=True)


# Eski SMS: do'kon buni yangilashi kerak
urllib.request.urlretrieve('https://github.com/mvhammadiso-dotcom/sms/releases/download/v8.6.2-b58/MROS-Xabarlar.apk', 'eski.apk')
adb('install', '-r', 'eski.apk', check=True, timeout=300)
old = version(SMS)
print('eski SMS:', old)

for _ in range(30):  # emulator internetga ulanguncha
    if 'VALIDATED' in sh('sh', '-c', 'dumpsys connectivity | grep "NetworkAgentInfo"'):
        break
    time.sleep(3)
begin(PKG, 'Mr-App-Stone.apk')
start(wait=12)
need('Mr App Stone', 'bosh oyna ochilmadi')
shot('01-top')
go('Ilovalar', 4)
shot('02-ilovalar')
go('Yangilash, 1 ta', 4)
shot('03-yangilash')

# Ilova sahifasi va ko'rinishlari
go('Ilovalar', 3)
go('Xabarlar', 8)
shot('04-ilova')
go('Xabarlar, 1-ko', 5)
shot('05-korinishlar')
back(3)

# Ruxsatsiz: do'kon ruxsat so'rashi kerak
sh('appops', 'set', PKG, 'REQUEST_INSTALL_PACKAGES', 'deny')
go('Yangilash', 5)
need('Ruxsat berish', 'ruxsat oynasi chiqmadi')
shot('06-ruxsat')
sh('appops', 'set', PKG, 'REQUEST_INSTALL_PACKAGES', 'allow')
back(3)
go('Yangilash', 1)
shot('07-yuklash')
for _ in range(40):
    if find('Tayyor'):
        break
    # Android'ning o'z tasdiqlash oynasi
    tap('Update', 'Install', tries=1, wait=5)
else:
    shot('xato')
    raise SystemExit('Yangilash tugamadi: ' + ' | '.join((n.get('text') or '') for n in nodes()))
tap('Allow', tries=2, wait=3)
new = version(SMS)
print('SMS:', old, '->', new)
assert new and new != old and new.startswith('17.'), 'versiya almashmadi'
shot('08-tayyor')
go('Yopish', 3)

# Yangi o'rnatish: MROS Notes
back(3)
tap('Ilovalar', wait=3)
go('MROS Notes: O', 6)
for _ in range(40):
    if find('Tayyor'):
        break
    tap('Install', 'Update', tries=1, wait=5)
assert version('com.liquid.notes'), 'Notes o\'rnatilmadi'
print('Notes:', version('com.liquid.notes'))
go('Yopish', 3)

# Repolari yaqinda ochilgan ilovalar ham o'rnatiladigan bo'lishi kerak
go('Ilovalar', 3)
for n in ('MROS', 'MROS Kalendar', 'mrgram', 'MTM hisobot'):
    need(n + ': O', n + ' yuklab bo\'lmayapti')
go('MROS Kalendar: O', 6)
for _ in range(40):
    if find('Tayyor'):
        break
    tap('Install', 'Update', tries=1, wait=5)
assert version('uz.mros.calendar'), 'Kalendar o\'rnatilmadi'
print('Kalendar:', version('uz.mros.calendar'))
go('Yopish', 3)
back(3)

# Qidiruv, sozlamalar, qora mavzu
go('Ilova qidirish', 4)
sh('input', 'text', 'klav')
time.sleep(3)
assert find('MROS Klaviatura') and not find('MTM hisobot'), 'qidiruv ishlamadi'
shot('10-qidiruv')
back(2)
if not find('Yangilash'):
    back(2)
tap('Ilovalar', wait=3)
go('Sozlamalar', 4)
shot('11-sozlamalar')
go('Qora mavzu', 4)
shot('11-sozlamalar-qora')
back(3)
shot('12-qora-ilovalar')
tap('Yangilash', wait=4)
shot('13-qora-yangilash')
tap('Top', wait=4)
shot('14-qora-top')
go('MROS Klaviatura', 8)
shot('15-qora-ilova')

# Internet uzilib qaytsa, do'kon o'zi qayta tekshiradi
back(3)
go('Ilovalar', 3)
go('Sozlamalar', 4)
sh('svc', 'wifi', 'disable'); sh('svc', 'data', 'disable')
time.sleep(4)
go('Hozir tekshirish', 4)
back(3)
need('Internet yo‘q', 'internet yo\'qligi aytilmadi')
sh('svc', 'wifi', 'enable'); sh('svc', 'data', 'enable')
for _ in range(45):
    time.sleep(2)
    if find('Ilovalar') and not find('Internet yo‘q'):
        break
else:
    raise SystemExit('internet qaytgach o\'zi tekshirmadi')
print('HAMMASI OTDI')
