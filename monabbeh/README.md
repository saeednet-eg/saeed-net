# منبّه — كود المشروع (إصدار 1.8)

ده كود تطبيق «منبّه» بالكامل، نفس الإصدار اللي اتبنى منه ملف `monabbeh-1.8.apk` (versionCode 9).

## اللي مش موجود في الفولدر
- مجلد `keys/` وأي ملف `.jks` أو `.keystore`: مفتاح التوقيع مش بيتوزّع مع الكود. من غيره مش هتقدر تبني نسخة release.
- `local.properties`: فيه مسار الـ SDK على جهازي، وأندرويد ستوديو بيعمله لوحده.
- مجلدات `build/` و`.gradle/`: مخرجات بناء مؤقتة، مش كود.

## تفتحه في Android Studio
1. فك الضغط.
2. Android Studio → File → Open → اختار فولدر المشروع (اللي فيه `settings.gradle`).
3. لو سألك عن Gradle، اختار Gradle 8.7 (أو خلي ستوديو ينزّله). المشروع مش فيه wrapper.
4. SDK: `compileSdk 35` و`minSdk 26`. نزّل Android SDK Platform 35 من SDK Manager.
5. JDK: المشروع بيستخدم Java 11، فأي JDK 17 أو أحدث شغال.

## تبني نسخة تشتغل على الموبايل
المشروع بيوقّع النسخ بمفتاح خاص (`app/build.gradle` → `signingConfigs.release`). عشان تبني، اعمل مفتاحك انت:
```
keytool -genkeypair -v -keystore keys/monabbeh-release.jks -alias monabbeh \
  -keyalg EC -groupname secp256r1 -validity 10000
```
وبعدين ظبط `storePassword` و`keyPassword` في `app/build.gradle` على اللي انت كتبته.
أو لو عايز تبني بسرعة من غير توقيع: علّق السطرين `signingConfig signingConfigs.release` اللي جوه `buildTypes`.

بعد كده:
```
gradle assembleDebug      # أو assembleRelease
```
الملف بيطلع في `app/build/outputs/apk/`.

## ملاحظات
- التطبيق شغال أوفلاين بالكامل: مفيش حساب ولا سيرفر. المواقيت بتتحسب على الجهاز، والبيانات كلها في Room + SharedPreferences.
- الأصوات في `app/src/main/res/raw/`، والنصوص العربية/الإنجليزية في `Tr.java`.
- الصلاحيات اللي التطبيق بيطلبها كلها في `AndroidManifest.xml`.
