# Salomatlik nazorati (Android)

Nima qiladi:
- Kompyuter ortida uzoq o'tirib qolsangiz, bildirishnoma + tebranish bilan "Turing va yuring" deydi (standart 45 daqiqa, +/− bilan o'zgartiriladi).
- Bugungi qadamlar, harakatsiz vaqt, GPS bo'yicha yurilgan km.
- Qaysi ilovada qancha o'tirganingiz, ekran jami vaqti, telefon qulfi necha marta ochilgani.
- Ilovaga kunlik limit (nomini bosing), limit tugasa bildirishnoma; har kuni 18:30 da kunlik hisobot; "Hafta" tabida 7 kunlik grafiklar.
- Xaritada (OpenStreetMap, API kalitsiz) kunlik yo'l chizig'i va 10+ daqiqa turilgan joylar. ◀ ▶ bilan oldingi kunlarni ko'rasiz.
Ma'lumotlar faqat telefoningizda saqlanadi, hech qayerga yuborilmaydi.

## Ishga tushirish
1. Android Studio (Koala yoki yangiroq) o'rnating: https://developer.android.com/studio
2. File → Open → shu papkani (SogliqNazorat) tanlang, Gradle Sync tugashini kuting.
3. Telefonda: Sozlamalar → Dasturchi uchun → USB debugging yoqing, kabel bilan ulang.
4. Yashil ▶ (Run) tugmasi. Yoki Build → Build APK(s) va chiqqan APK ni telefonga o'rnating.
5. Ilovani oching: barcha ruxsatlarni bering (joylashuv, jismoniy faollik, bildirishnoma).
   "Telefon" tabida "Ruxsat berish" → ro'yxatdan ilovani topib yoqing.
6. "Salomatlik" tabida "Kuzatuvni yoqish" ni bosing.
7. Xiaomi/Samsung/Oppo telefonlarda: Sozlamalar → Batareya → ilova uchun "Cheklovsiz" (fon rejimiga ruxsat) tanlang, aks holda tizim kuzatuvni o'chirib qo'yadi.

## Buyruq satridan APK yig'ish (Cowork/kompyuter, Android SDK va JDK 17 bor bo'lsa)
    ./gradlew assembleDebug
APK: app/build/outputs/apk/debug/app-debug.apk
Telefonga o'rnatish: APK ni telefonga yuboring va oching ("noma'lum manba" ruxsatini bering).

## Ilovani to'sish
"Telefon" tabida: "To'sish ruxsatini berish" (Boshqa ilovalar ustida ko'rsatish) ni yoqing. Ilova nomini bosib limit yoki "ish soatida yopiq" tanlang. Limit tugagach/yopiq vaqtda ilova ochilsa, to'siq ekrani chiqadi. "Qat'iy rejim" 15 daqiqalik ruxsat tugmasini o'chiradi. Kuzatuv yoqilgan bo'lishi kerak.
