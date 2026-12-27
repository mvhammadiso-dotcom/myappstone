"""Do'konni oxirigacha sinaydi: eski ilovani o'rnatadi, do'kon orqali yangilaydi va versiyasini tekshiradi."""
import urllib.request
from telefon import *

PKG = 'uz.mros.stone'
SMS = 'uz.mros.messages'


def version(pkg):
    m = re.search(r'versionName=(\S+)', sh('dumpsys', 'package', pkg))
    return m[1] if m else None


# Eski SMS: do'kon buni yangilashi kerak
urllib.request.urlretrieve('https://github.com/mvhammadiso-dotcom/sms/releases/download/v8.6.2-b58/MROS-Xabarlar.apk', 'eski.apk')
adb('install', '-r', 'eski.apk', check=True, timeout=300)
old = version(SMS)
print('eski SMS:', old)

begin(PKG, 'Mr-App-Stone.apk')
start(wait=12)
assert find('Mr App Stone'), 'bosh oyna ochilmadi'
shot('01-top')
tap('Ilovalar', wait=4, must=True)
shot('02-ilovalar')
tap('Yangilash, 1 ta', wait=4, must=True)
shot('03-yangilash')

# Ilova sahifasi va ko'rinishlari
tap('Ilovalar', wait=3, must=True)
tap('Xabarlar', wait=8, must=True)
shot('04-ilova')
tap('Xabarlar, 1-ko', wait=5, must=True)
shot('05-korinishlar')
back(3)

# Ruxsatsiz: do'kon ruxsat so'rashi kerak
sh('appops', 'set', PKG, 'REQUEST_INSTALL_PACKAGES', 'deny')
tap('Yangilash', wait=5, must=True)
assert find('Ruxsat berish'), 'ruxsat oynasi chiqmadi'
shot('06-ruxsat')
sh('appops', 'set', PKG, 'REQUEST_INSTALL_PACKAGES', 'allow')
back(3)
tap('Yangilash', wait=1, must=True)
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
tap('Yopish', wait=3, must=True)

# Yangi o'rnatish: MROS Notes
back(3)
tap('Ilovalar', wait=3)
tap('MROS Notes: O', wait=6, must=True)
for _ in range(40):
    if find('Tayyor'):
        break
    tap('Install', 'Update', tries=1, wait=5)
assert version('com.liquid.notes'), 'Notes o\'rnatilmadi'
print('Notes:', version('com.liquid.notes'))
tap('Yopish', wait=3, must=True)

# Yopiq repo: yuklab bo'lmasligi tushuntiriladi
tap('MTM hisobot: Yopiq', wait=5) or scroll_to('MTM hisobot: Yopiq') and tap('MTM hisobot: Yopiq', wait=5)
assert find('Hali yuklab bo'), 'yopiq ilova izohi chiqmadi'
shot('09-yopiq')
back(3)

# Qidiruv, sozlamalar, qora mavzu
tap('Ilova qidirish', wait=4, must=True)
sh('input', 'text', 'klav')
time.sleep(3)
assert find('MROS Klaviatura') and not find('MTM hisobot'), 'qidiruv ishlamadi'
shot('10-qidiruv')
back(2)
if not find('Yangilash'):
    back(2)
tap('Ilovalar', wait=3)
tap('Sozlamalar', wait=4, must=True)
shot('11-sozlamalar')
tap('Qora', wait=4, must=True)
back(3)
shot('12-qora-ilovalar')
tap('Yangilash', wait=4)
shot('13-qora-yangilash')
tap('Top', wait=4)
shot('14-qora-top')
tap('MROS Klaviatura sahifasi', wait=8, must=True)
shot('15-qora-ilova')
print('HAMMASI OTDI')
