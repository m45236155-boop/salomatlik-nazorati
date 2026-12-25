# Salomatlik nazorati (Android)

Nima qiladi:
- Kompyuter ortida uzoq o'tirib qolsangiz, bildirishnoma + tebranish bilan "Turing va yuring" deydi (standart 45 daqiqa, +/− bilan o'zgartiriladi).
- Bugungi qadamlar, harakatsiz vaqt, GPS bo'yicha yurilgan km.
- Qaysi ilovada qancha o'tirganingiz, ekran jami vaqti, telefon qulfi necha marta ochilgani.
- Ilovaga kunlik limit (nomini bosing), limit tugasa bildirishnoma; har kuni 18:30 da kunlik hisobot; "Hisobot" tabida 7 kunlik grafiklar.
- Xaritada (OpenStreetMap, API kalitsiz) kunlik yo'l chizig'i va 10+ daqiqa turilgan joylar. ◀ ▶ bilan oldingi kunlarni ko'rasiz.
Ma'lumotlar faqat telefoningizda saqlanadi, hech qayerga yuborilmaydi.

## Ishga tushirish
1. Android Studio (Koala yoki yangiroq) o'rnating: https://developer.android.com/studio
2. File → Open → shu papkani (SogliqNazorat) tanlang, Gradle Sync tugashini kuting.
3. Telefonda: Sozlamalar → Dasturchi uchun → USB debugging yoqing, kabel bilan ulang.
4. Yashil ▶ (Run) tugmasi. Yoki Build → Build APK(s) va chiqqan APK ni telefonga o'rnating.
5. Ilovani oching: barcha ruxsatlarni bering (joylashuv, jismoniy faollik, bildirishnoma).
   "Telefon" tabida "Ruxsat berish" → ro'yxatdan ilovani topib yoqing.
6. "Asosiy" sahifadagi "Ilovani sozlash" kartasida "Yoqish" ni bosing.
7. Xiaomi/Samsung/Oppo telefonlarda: Sozlamalar → Batareya → ilova uchun "Cheklovsiz" (fon rejimiga ruxsat) tanlang, aks holda tizim kuzatuvni o'chirib qo'yadi.

## Buyruq satridan APK yig'ish (Cowork/kompyuter, Android SDK va JDK 17 bor bo'lsa)
    ./gradlew assembleDebug
APK: app/build/outputs/apk/debug/app-debug.apk
Telefonga o'rnatish: APK ni telefonga yuboring va oching ("noma'lum manba" ruxsatini bering).

## Yangi versiya chiqarish (avtomatik yangilanish)
1. `app/build.gradle.kts` da `versionCode` ni 1 ga oshiring va `versionName` ni yangilang (masalan 1.2).
2. `CHANGELOG.md` ga nima o'zgarganini yozing.
3. O'zgarishlarni `main` tarmog'iga yuboring.
GitHub Actions yangi versiya raqamini ko'rib, imzolangan APK ni yig'adi va `v1.2` relizini yaratadi. Telefondagi ilova 6 soat ichida yangi versiyani topib, o'zi yuklab o'rnatadi (birinchi marta Android tasdiq so'rashi mumkin).
Repo ochiq (public) bo'lishi kerak, aks holda ilova relizni ko'ra olmaydi.

Imzo kaliti GitHub Secrets'da saqlanadi (KEYSTORE_BASE64, KEYSTORE_PASSWORD, KEY_ALIAS, KEY_PASSWORD). Kalitni yo'qotmang: usiz yangilanishlar eski ilova ustiga o'rnatilmaydi.

## Ilovani to'sish
"Telefon" tabida: "To'sish ruxsatini berish" (Boshqa ilovalar ustida ko'rsatish) ni yoqing. Ilova nomini bosib limit yoki "ish soatida yopiq" tanlang. Limit tugagach/yopiq vaqtda ilova ochilsa, to'siq ekrani chiqadi. "Qat'iy rejim" 15 daqiqalik ruxsat tugmasini o'chiradi. Kuzatuv yoqilgan bo'lishi kerak.
