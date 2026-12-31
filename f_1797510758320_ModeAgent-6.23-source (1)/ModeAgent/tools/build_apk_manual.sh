#!/usr/bin/env bash
# بناء APK لـ ModeAgent بدون Gradle (aapt2 → javac → d8 → zipalign → apksigner)
#
# ليه؟ المشروع مفيهوش أي مكتبات خارجية، فمش محتاج AGP خالص. السكربت ده بيعمل
# نفس اللي Gradle بيعمله، وبيشتغل على أي جهاز فيه JDK 17 + Android SDK.
#
# المتطلبات:
#   JDK 17+           → JAVA_HOME
#   Android SDK       → ANDROID_HOME فيه platforms/android-34 و build-tools/34.0.0
#                        (لو مش موجود: sdkmanager --install "platforms;android-34" "build-tools;34.0.0")
#
# الاستخدام:
#   JAVA_HOME=/path/to/jdk ANDROID_HOME=/path/to/android-sdk bash tools/build_apk_manual.sh
#   الناتج: build/ModeAgent-<version>.apk موقّع بمفتاحك (KEYSTORE · KS_ALIAS · KS_PASS)
#
# ملاحظة مهمة: التوقيع بمفتاح جديد معناه إن الـ APK ما يتركبش فوق نسخة قديمة
# موقّعة بمفتاح تاني — لازم تسطّب النسخة القديمة الأول، أو وقّع الـ unsigned
# بمفتاحك:  apksigner sign --ks your-release.jks --out signed.apk ModeAgent-*-unsigned.apk
set -euo pipefail

PROJ=${PROJ:-$(cd "$(dirname "$0")/.." && pwd)}
W=${W:-$PROJ/build}
JAVA_HOME=${JAVA_HOME:?حدد JAVA_HOME لـ JDK 17+}
ANDROID_HOME=${ANDROID_HOME:?حدد ANDROID_HOME لمجلد Android SDK}
BT=$ANDROID_HOME/build-tools/34.0.0
AJAR=$ANDROID_HOME/platforms/android-34/android.jar
export PATH="$JAVA_HOME/bin:$PATH"

VCODE=$(grep -oP 'versionCode\s+\K\d+' "$PROJ/app/build.gradle")
VNAME=$(grep -oP 'versionName\s+"\K[^"]+' "$PROJ/app/build.gradle")
OUT="$W/ModeAgent-$VNAME.apk"

rm -rf "$W"; mkdir -p "$W/gen" "$W/classes" "$W/dex"
echo "== ModeAgent $VNAME ($VCODE)"

# 1) مانيفست مؤقت: AGP بيحط الـ package من namespace، وaapt2 محتاجها حرفيًا
python3 - "$PROJ/app/src/main/AndroidManifest.xml" "$W/AndroidManifest.xml" com.apklive.app <<'PY'
import sys, io
src, dst, pkg = sys.argv[1], sys.argv[2], sys.argv[3]
s = io.open(src, encoding='utf-8').read()
if 'package=' not in s.split('>')[0]:
    s = s.replace('<manifest xmlns:android="http://schemas.android.com/apk/res/android"',
                  '<manifest xmlns:android="http://schemas.android.com/apk/res/android"\n    package="%s"' % pkg, 1)
io.open(dst, 'w', encoding='utf-8').write(s)
PY

# 2) BuildConfig.java — بيولّده AGP تلقائيًا، فبنكتبه بإيدينا
mkdir -p "$W/gen/com/apklive/app"
cat > "$W/gen/com/apklive/app/BuildConfig.java" <<JAVA
package com.apklive.app;

public final class BuildConfig {
    public static final boolean DEBUG = false;
    public static final String APPLICATION_ID = "com.apklive.app";
    public static final String BUILD_TYPE = "release";
    public static final int VERSION_CODE = $VCODE;
    public static final String VERSION_NAME = "$VNAME";
}
JAVA

# 3) الموارد (--auto-add-overlay ضروري لأن كل ملف values بيتجمّع لوحده)
"$BT/aapt2" compile --dir "$PROJ/app/src/main/res" -o "$W/res.zip"
"$BT/aapt2" link -o "$W/base.apk" -I "$AJAR" --manifest "$W/AndroidManifest.xml" \
    -R "$W/res.zip" --java "$W/gen" --min-sdk-version 24 --target-sdk-version 34 \
    --version-code "$VCODE" --version-name "$VNAME" --auto-add-overlay

# 4) جافا — core-lambda-stubs.jar لازم مع android.jar عشان الـ lambdas
find "$PROJ/app/src/main/java" "$W/gen" -name '*.java' > "$W/sources.txt"
javac -source 8 -target 8 -encoding UTF-8 -nowarn \
      -bootclasspath "$AJAR:$BT/core-lambda-stubs.jar" \
      -d "$W/classes" @"$W/sources.txt"

# 5) ديكس — JVM صغيرة + خيط واحد عشان تشتغل على أجهزة/حاويات قليلة الذاكرة
find "$W/classes" -name '*.class' > "$W/classes.txt"
"$JAVA_HOME/bin/java" -Xmx900m -Xss1m -XX:ActiveProcessorCount=1 -XX:+UseSerialGC \
    -cp "$BT/lib/d8.jar" com.android.tools.r8.D8 \
    --release --min-api 24 --thread-count 1 --lib "$AJAR" --output "$W/dex" @"$W/classes.txt"

# 6) تجميع + محاذاة + توقيع
cp "$W/base.apk" "$W/unsigned.apk"
( cd "$W/dex" && zip -q "$W/unsigned.apk" classes.dex )
"$BT/zipalign" -f -p 4 "$W/unsigned.apk" "$W/aligned.apk"
cp "$W/aligned.apk" "$W/ModeAgent-$VNAME-unsigned.apk"
# مفتاح التوقيع: لازم **نفس** الملف في كل بناء، وإلا الأندرويد يرفض التحديث
# فوق النسخة المثبتة. مرّره من البيئة:
#   KEYSTORE=ModeAgent-release.jks KS_ALIAS=modeagent KS_PASS='...' bash tools/build_apk_manual.sh
KEYSTORE=${KEYSTORE:-$PROJ/ModeAgent-release.jks}
KS_ALIAS=${KS_ALIAS:-modeagent}
KS_PASS=${KS_PASS:-android}
if [ ! -f "$KEYSTORE" ]; then
    echo "   !! مفيش keystore على المسار $KEYSTORE — بنعمل مفتاح جديد (ده معناه توقيع مختلف)"
    keytool -genkeypair -keystore "$KEYSTORE" -alias "$KS_ALIAS" -keyalg RSA -keysize 2048 \
            -validity 10950 -storetype PKCS12 -storepass "$KS_PASS" -keypass "$KS_PASS" \
            -dname "CN=ModeAgent, OU=Release, O=ModeAgent, L=Cairo, C=EG" >/dev/null 2>&1
fi
"$BT/apksigner" sign --ks "$KEYSTORE" --ks-key-alias "$KS_ALIAS" \
        --ks-pass "pass:$KS_PASS" --key-pass "pass:$KS_PASS" \
        --out "$OUT" "$W/aligned.apk"

echo "== تحقق:"
"$BT/apksigner" verify -v "$OUT" | head -4
"$BT/aapt2" dump badging "$OUT" | head -2
ls -la "$OUT"
