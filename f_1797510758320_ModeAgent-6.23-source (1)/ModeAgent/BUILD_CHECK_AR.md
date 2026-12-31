# حالة البناء — محدّثة

**آخر بناء:** `ModeAgent-6.16.apk` · `versionCode 154` · `versionName 6.16`

## ما تم التحقق منه فعليًا
- التجميع بمترجم `javac` مع `android.jar` (API 34): **نجح** بدون أخطاء.
- التحزيم: `aapt2 link` + `d8` + `zipalign` + `apksigner` — **نجح**.
- التوقيع: `apksigner verify` → **v2: true · v3: true**.
- البصمة: نفس مفتاح الإصدار المحفوظ (SHA-256 للشهادة يبدأ بـ `be12f4ce…`).
- `aapt2 dump badging`: `versionCode 154` · `versionName 6.16` · `minSdk 24` · `targetSdk 34`.

## ما لم يتم التحقق منه
- **لا يوجد جهاز أو محاكي في بيئة البناء**، فلم يُختبر التشغيل الفعلي (فتح الشاشات، التمرير، التنزيل، التثبيت) آليًا.
- اختبار السلوك يعتمد على تجربة المستخدم على جهازه.

## طريقة البناء
```bash
KEYSTORE=/scratch/saved/ModeAgent-release.jks \
KS_ALIAS=modeagent KS_PASS='…' \
JAVA_HOME=<jdk17> ANDROID_HOME=<sdk> \
bash tools/build_apk_manual.sh
```
