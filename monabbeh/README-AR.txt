منبّه 3.0.0 — مشروع Android Studio كامل
=====================================
الفتح: Android Studio ← Open ← اختار الفولدر ده (اللي فيه settings.gradle).

البناء:
  export ANDROID_HOME=<مسار SDK>
  gradle :app:assembleRelease      (أو ./gradlew لو ضفت الـwrapper)

الإصدار: versionCode 23 / versionName "3.0.0" / minSdk 26 / targetSdk 35

**مفتاح التوقيع مش في الريبو** (وده مقصود)
  عشان تبني نسخة موقّعة بنفس المفتاح، حط ملف اسمه keystore.properties
  في جذر المشروع (جنب settings.gradle) فيه:
      storeFile=keys/monabbeh-release.jks
      storePassword=****
      keyAlias=monabbeh
      keyPassword=****
      storeType=PKCS12
  وحط ملف المفتاح نفسه في keys/. الاتنين متجاهلين في .gitignore.
  من غير الملف ده البناء بيشتغل بس الـAPK بيطلع غير موقّع (ينفع للتجربة).

التستات: gradle :app:testReleaseUnitTest — 118 تست (JUnit + Robolectric)،
  ومنهم RenderTest اللي بيرسم الشاشات PNG.

البنية:
  app/src/main/java/com/saeed/monabbeh/        الشاشات والمنطق
  app/src/main/java/com/saeed/monabbeh/data/   Room (نسخة 4 + 3 migrations)
  app/src/test/java/com/saeed/monabbeh/        التستات
  app/schemas/                                 schema Room المصدَّر (بيستخدمه تست الترقية)
