# Mr App Stone

Barcha ilovalarimiz uchun Android do'kon: ko'rish, o'rnatish va yangilash.

- Ilovalar ro'yxati va versiyalar GitHub Releases'dan olinadi. Repoga APK'li reliz chiqsa, ilova do'konda o'zi paydo bo'ladi.
- Yuklangan fayl SHA-256 va imzo kaliti bo'yicha tekshiriladi, keyin Android o'rnatadi.
- Yopiq repodagi ilovalar faqat repo egasining o'z kaliti kiritilganda ko'rinadi. Kalit telefonda shifrlab saqlanadi.
- Kamchiliklar `xatolar.txt` fayliga yoziladi.

## Reliz chiqarish

Imzo kaliti repoda saqlanmaydi. Repo sozlamalari, Secrets and variables, Actions bo'limida bitta sir kerak: `STONE_KALIT` (342 belgi). Shundan keyin `main` ga har push yangi versiya chiqaradi (17.0.0, 17.0.1, ...).
