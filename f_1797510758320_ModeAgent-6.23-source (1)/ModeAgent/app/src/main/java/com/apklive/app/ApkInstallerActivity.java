package com.apklive.app;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.PackageInfo;
import android.content.pm.PackageInstaller;
import android.content.pm.PackageManager;
import android.graphics.drawable.Drawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.view.View;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.io.File;
import java.io.FileInputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.List;

/**
 * مثبّت داخلي: بيعرض بيانات التطبيق (الاسم، الإصدار، الأذونات) وبيثبّته
 * من جوه التطبيق عبر PackageInstaller — من غير ما نخرج للتطبيقات التانية.
 */
public class ApkInstallerActivity extends Activity {

    private File apk;
    private String fileName = "";
    private String pkg = "";
    private int apkVersionCode = 0;
    private int pendingSessionId = -1;
    private boolean pendingInstall = false;
    private boolean alreadyInstalled = false;
    private String installedVersion = "";

    private TextView installBtn, hint, nameTv, versionTv, pkgTv, sizeTv, sdkTv, permCountTv, subtitleTv;
    private LinearLayout permsBox;
    private boolean busy = false;
    private boolean installResultReceived = false;
    private BroadcastReceiver installResultReceiver;

    @Override
    protected void attachBaseContext(Context base) {
        super.attachBaseContext(Tr.wrap(base));
    }

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        UiKit.applyTheme(this);
        setContentView(R.layout.activity_apk_installer);
        registerInstallResultReceiver();

        installBtn = (TextView) findViewById(R.id.apkInstall);
        hint = (TextView) findViewById(R.id.apkHint);
        nameTv = (TextView) findViewById(R.id.apkName);
        versionTv = (TextView) findViewById(R.id.apkVersion);
        pkgTv = (TextView) findViewById(R.id.apkPkg);
        sizeTv = (TextView) findViewById(R.id.apkSize);
        sdkTv = (TextView) findViewById(R.id.apkSdk);
        permCountTv = (TextView) findViewById(R.id.apkPermCount);
        permsBox = (LinearLayout) findViewById(R.id.apkPerms);
        subtitleTv = (TextView) findViewById(R.id.apkSubtitle);

        TextView title = (TextView) findViewById(R.id.apkTitle);
        if (title != null) title.setText("مثبّت التطبيقات");

        View back = findViewById(R.id.apkBack);
        if (back != null) back.setOnClickListener(v -> finish());
        View close = findViewById(R.id.apkClose);
        if (close != null) close.setOnClickListener(v -> finish());

        String p = getIntent().getStringExtra("path");
        String n = getIntent().getStringExtra("name");
        if (n != null && !n.isEmpty()) fileName = n;
        apk = (p != null && !p.isEmpty()) ? new File(p) : null;

        if (apk != null) {
            String parent = apk.getParent();
            setText(subtitleTv, (fileName.isEmpty() ? apk.getName() : fileName)
                    + "  ·  " + FileTools.human(apk.length())
                    + (parent == null || parent.isEmpty() ? "" : "  ·  " + parent));
        } else {
            setText(subtitleTv, "—");
        }

        if (apk == null || !apk.exists()) {
            fail("ملف الـ APK مش موجود");
            return;
        }
        if (!apk.canRead()) {
            fail("مش قادر يقرأ الملف");
            return;
        }
        parse();

        // زر ثانوي دايمًا متاح: مثبت النظام — الطريق الأكثر توافقًا مع كل الأجهزة
        TextView sysBtn = (TextView) findViewById(R.id.apkSystemInstall);
        if (sysBtn != null) {
            sysBtn.setOnClickListener(v -> systemInstall());
            sysBtn.setVisibility(View.VISIBLE);
        }

        if (installBtn != null) installBtn.setOnClickListener(v -> install());
        restoreInstallResult();

        // تعارض التوقيع = التثبيت هيفشل دايمًا مهما عملنا (Android بيرفضه)
        String conflict = signatureConflict();
        if (conflict != null) {
            if (hint != null) hint.setText(conflict);
            if (installBtn != null) {
                installBtn.setText("🗑 إزالة النسخة القديمة");
                installBtn.setEnabled(true);
                installBtn.setOnClickListener(v -> uninstallOld());
            }
        }
    }

    private void registerInstallResultReceiver() {
        installResultReceiver = new BroadcastReceiver() {
            @Override public void onReceive(Context context, Intent intent) {
                if (intent == null || !InstallResultReceiver.UI_ACTION.equals(intent.getAction())) return;
                String resultPackage = intent.getStringExtra(InstallResultReceiver.EXTRA_PACKAGE);
                if (pkg != null && !pkg.isEmpty() && pkg.equals(resultPackage)) {
                    showInstallResult(intent.getIntExtra(PackageInstaller.EXTRA_STATUS, -999),
                            intent.getStringExtra("install_message"));
                }
            }
        };
        try {
            IntentFilter filter = new IntentFilter(InstallResultReceiver.UI_ACTION);
            if (Build.VERSION.SDK_INT >= 33)
                registerReceiver(installResultReceiver, filter, Context.RECEIVER_NOT_EXPORTED);
            else registerReceiver(installResultReceiver, filter);
        } catch (Throwable ignored) { installResultReceiver = null; }
    }

    private void restoreInstallResult() {
        if (pkg == null || pkg.isEmpty()) return;
        try {
            android.content.SharedPreferences p = getSharedPreferences(MainActivity.PREF, MODE_PRIVATE);
            String key = "install_status:" + pkg;
            if (!p.contains(key)) return;
            int status = p.getInt(key, -999);
            String message = p.getString("install_message:" + pkg, "");
            if (status != PackageInstaller.STATUS_PENDING_USER_ACTION)
                p.edit().remove(key).remove("install_message:" + pkg).apply();
            showInstallResult(status, message);
        } catch (Throwable ignored) { }
    }

    private void showInstallResult(int status, String message) {
        if (status == PackageInstaller.STATUS_PENDING_USER_ACTION) {
            busy = true;
            if (installBtn != null) {
                installBtn.setText("⏳ أكّد التثبيت في نافذة Android");
                installBtn.setEnabled(false);
            }
            if (hint != null && message != null) hint.setText(message);
            // مخرج احتياطي: لو نافذة Android ظهرت ومفيش زرار تثبيت فيها
            // (أو ما اتنفذش حاجة)، بعد 20 ثانية نفتح المثبت النظامي.
            final Handler h = new Handler(Looper.getMainLooper());
            h.postDelayed(() -> {
                if (installResultReceived || !busy) return;
                busy = false;
                if (installBtn != null) {
                    installBtn.setEnabled(true);
                    installBtn.setText("فتح المثبت النظامي");
                    installBtn.setOnClickListener(v -> systemInstall());
                }
                if (hint != null) hint.setText(
                        "نافذة Android لسه مفتوحة من غير نتيجة.\n"
                        + "اضغط «فتح المثبت النظامي» لو مفيش زرار تثبيت، أو ألغي النافذة وجرّب تاني.");
            }, 20000L);
            return;
        }
        installResultReceived = true;
        busy = false;
        if (installBtn != null) installBtn.setEnabled(true);
        if (status == PackageInstaller.STATUS_SUCCESS) {
            alreadyInstalled = true;
            if (installBtn != null) {
                installBtn.setText("✓ تم التثبيت — فتح التطبيق");
                installBtn.setOnClickListener(v -> openInstalledApp());
            }
            if (hint != null) hint.setText("تم التثبيت بنجاح. اضغط لفتح التطبيق.");
            return;
        }
        if (installBtn != null) {
            installBtn.setText("إعادة المحاولة");
            installBtn.setOnClickListener(v -> install());
        }
        if (hint != null) hint.setText(message == null || message.trim().isEmpty()
                ? "تعذر التثبيت — راجع توافق الملف وأذونات التثبيت." : message);
    }

    /** أيقونة بديلة: حرف أول من اسم التطبيق على دايرة ملوّنة. */
    private void letterIcon(ImageView iv, String label) {
        try {
            String t = label == null ? "" : label.trim();
            if (t.isEmpty()) t = "APK";
            String ch = t.substring(0, 1).toUpperCase();
            int size = dp(46);
            android.graphics.Bitmap bm = android.graphics.Bitmap.createBitmap(size, size,
                    android.graphics.Bitmap.Config.ARGB_8888);
            android.graphics.Canvas cv = new android.graphics.Canvas(bm);
            android.graphics.Paint p = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
            p.setColor(UiKit.color(this, "cSurface3", 0xFF241840));
            cv.drawCircle(size / 2f, size / 2f, size / 2f, p);
            p.setColor(UiKit.color(this, "cNeon", 0xFF7C4DFF));
            p.setTextSize(size * 0.42f);
            p.setTextAlign(android.graphics.Paint.Align.CENTER);
            android.graphics.Paint.FontMetrics fm = p.getFontMetrics();
            float y = size / 2f - (fm.ascent + fm.descent) / 2f;
            cv.drawText(ch, size / 2f, y, p);
            iv.setPadding(0, 0, 0, 0);
            iv.setImageBitmap(bm);
        } catch (Throwable ignored) { }
    }

    private void openInstalledApp() {
        try {
            Intent launch = getPackageManager().getLaunchIntentForPackage(pkg);
            if (launch == null) { toast("التطبيق اتثبت لكنه لا يوفّر شاشة تشغيل"); return; }
            startActivity(launch);
        } catch (Throwable t) { toast("تعذر فتح التطبيق"); }
    }

    private int dp(int n) {
        return Math.round(n * getResources().getDisplayMetrics().density);
    }

    private void fail(String msg) {
        if (hint != null) hint.setText(msg);
        if (installBtn != null) {
            installBtn.setText("⬇ تثبيت التطبيق");
            installBtn.setAlpha(0.5f);
            installBtn.setOnClickListener(v -> systemInstall());
        }
    }

    private void parse() {
        try {
            PackageManager pm = getPackageManager();
            PackageInfo pi;
            if (Build.VERSION.SDK_INT >= 33) {
                pi = pm.getPackageArchiveInfo(apk.getAbsolutePath(),
                        PackageManager.PackageInfoFlags.of(PackageManager.GET_PERMISSIONS));
            } else {
                pi = pm.getPackageArchiveInfo(apk.getAbsolutePath(), PackageManager.GET_PERMISSIONS);
            }
            if (pi == null) {
                fail("ملف APK مش صالح");
                return;
            }
            pkg = pi.packageName == null ? "" : pi.packageName;
            apkVersionCode = pi.versionCode;

            String label = fileName;
            ImageView iconIv = (ImageView) findViewById(R.id.apkIcon);
            try {
                if (pi.applicationInfo != null) {
                    // من غير المسارين دول loadIcon بترجع أيقونة النظام الافتراضية
                    pi.applicationInfo.sourceDir = apk.getAbsolutePath();
                    pi.applicationInfo.publicSourceDir = apk.getAbsolutePath();
                    try {
                        label = pm.getApplicationLabel(pi.applicationInfo).toString();
                    } catch (Throwable ignored) { }
                    Drawable d = null;
                    try { d = pm.getApplicationIcon(pi.applicationInfo); } catch (Throwable ignored) { }
                    if (d == null) {
                        try { d = pi.applicationInfo.loadIcon(pm); } catch (Throwable ignored) { }
                    }
                    if (d != null && iconIv != null) {
                        iconIv.setPadding(0, 0, 0, 0);
                        iconIv.setImageDrawable(d);
                    } else if (iconIv != null) {
                        letterIcon(iconIv, label);
                    }
                }
            } catch (Throwable ignored) {}

            setText(nameTv, label);
            setText(versionTv, "الإصدار " + (pi.versionName == null ? "—" : pi.versionName)
                    + "  ·  كود " + pi.versionCode);
            setText(pkgTv, pkg);
            setText(sizeTv, FileTools.human(apk.length()));
            int minSdk = pi.applicationInfo != null ? pi.applicationInfo.minSdkVersion : 0;
            setText(sdkTv, "API " + minSdk);

            List<String> perms = new ArrayList<>();
            if (pi.requestedPermissions != null) {
                for (String s : pi.requestedPermissions) {
                    if (s != null && !s.isEmpty()) perms.add(s);
                }
            }
            setText(permCountTv, String.valueOf(perms.size()));
            if (permsBox != null) {
                permsBox.removeAllViews();
                if (perms.isEmpty()) {
                    permsBox.addView(row("مفيش أذونات مطلوبة", true));
                } else {
                    for (String s : perms) {
                        String shortName = s;
                        int i = s.lastIndexOf('.');
                        if (i >= 0 && i < s.length() - 1) shortName = s.substring(i + 1);
                        permsBox.addView(row(shortName, false));
                    }
                }
            }
            try {
                android.content.pm.PackageInfo inst = getPackageManager().getPackageInfo(pkg, 0);
                if (inst != null) {
                    alreadyInstalled = true;
                    installedVersion = inst.versionName == null ? "" : inst.versionName;
                }
            } catch (Throwable ignored) {}
            if (hint != null) {
                if (alreadyInstalled) {
                    hint.setText("التطبيق مثبت بالفعل"
                            + (installedVersion.isEmpty() ? "" : " (الإصدار " + installedVersion + ")")
                            + " — لو عايز تحدّثه دوس «تثبيت».");
                } else {
                    hint.setText("التثبيت جوه التطبيق — النظام هيطلب تأكيدك في الآخر.");
                }
            }
        } catch (Throwable t) {
            fail("مش قادر يقرأ بيانات التطبيق");
        }
    }

    private TextView row(String text, boolean muted) {
        TextView tv = new TextView(this);
        tv.setText(text);
        tv.setTextSize(muted ? 11f : 11.5f);
        tv.setTextColor(UiKit.color(this, muted ? "cMuted" : "cText",
                muted ? 0xFF7E8DA1 : 0xFFD7E3F2));
        tv.setPadding(dp(2), dp(5), dp(2), dp(5));
        tv.setGravity(muted ? android.view.Gravity.CENTER : android.view.Gravity.START);
        return tv;
    }

    private void setText(TextView tv, String s) {
        if (tv != null) tv.setText(s == null ? "" : s);
    }

    /** التثبيت الداخلي: جلسة PackageInstaller كاملة جوه التطبيق. */
    private void install() {
        if (busy) return;
        if (signatureConflict() != null) return;   // الزر بيتحوّل لإزالة القديمة
        if (Build.VERSION.SDK_INT >= 26) {
            try {
                if (!getPackageManager().canRequestPackageInstalls()) {
                    pendingInstall = true;
                    if (hint != null) {
                        hint.setText("اسمح لـ Mode Agent بتثبيت التطبيقات من غير مصدر،\n"
                                + "من إعدادات الهاتف ← تثبيت تطبيقات غير معروفة.\n"
                                + "وأرجع للتطبيق — التثبيت هيكمل لوحده.");
                    }
                    try {
                        Intent i = new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                                Uri.parse("package:" + getPackageName()));
                        startActivity(i);
                    } catch (Throwable t) {
                        try {
                            startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                                    Uri.parse("package:" + getPackageName())));
                        } catch (Throwable ignored) {}
                    }
                    return;
                }
            } catch (Throwable ignored) {}
        }
        pendingInstall = false;
        busy = true;
        installResultReceived = false;
        if (installBtn != null) {
            installBtn.setText("⏳ بنثبّت…");
            installBtn.setEnabled(false);
        }
        if (hint != null) hint.setText("بنجهّز حزمة التثبيت…");

        // فحص سريع للملف قبل ما نفتح جلسة تثبيت: ملف تالف أو غير موقّع
        // بيخلّي نافذة Android تظهر من غير ما ينفع منها تثبيت.
        String pre = validateApk();
        if (pre != null) {
            busy = false;
            if (installBtn != null) {
                installBtn.setEnabled(true);
                installBtn.setText("فتح المثبت النظامي");
                installBtn.setOnClickListener(v -> systemInstall());
            }
            if (hint != null) hint.setText(pre);
            return;
        }

        new Thread(() -> {
            String err = null;
            int sidF = -1;
            PackageInstaller.Session session = null;
            try {
                PackageInstaller installer = getPackageManager().getPackageInstaller();
                PackageInstaller.SessionParams sp = new PackageInstaller.SessionParams(
                        PackageInstaller.SessionParams.MODE_FULL_INSTALL);
                if (!pkg.isEmpty()) sp.setAppPackageName(pkg);
                sp.setSize(apk.length());
                int sid = installer.createSession(sp);
                sidF = sid;
                session = installer.openSession(sid);
                try (OutputStream out = session.openWrite("base.apk", 0, apk.length());
                     InputStream in = new FileInputStream(apk)) {
                    byte[] buf = new byte[65536];
                    int n;
                    while ((n = in.read(buf)) != -1) out.write(buf, 0, n);
                    out.flush();
                    session.fsync(out);
                }

                int flags = PendingIntent.FLAG_UPDATE_CURRENT;
                if (Build.VERSION.SDK_INT >= 31) flags |= PendingIntent.FLAG_MUTABLE;
                Intent ri = new Intent(this, InstallResultReceiver.class)
                        .setAction(InstallResultReceiver.ACTION)
                        .putExtra(InstallResultReceiver.EXTRA_PACKAGE, pkg)
                        .putExtra(InstallResultReceiver.EXTRA_SESSION, sid);
                // رقم الطلب من معرّف الجلسة — عشان تثبيتين متوازيين ما يبقوش بنفس الـ PendingIntent
                PendingIntent cb = PendingIntent.getBroadcast(this, 1000 + sid, ri, flags);
                session.commit(cb.getIntentSender());
                session.close();
                session = null;
                pendingSessionId = sid;
                watchInstall(sid);
            } catch (Throwable t) {
                err = t.getMessage() == null ? String.valueOf(t) : t.getMessage();
                try { if (session != null) session.close(); } catch (Throwable ignored) {}
                try {
                    if (sidF >= 0) getPackageManager().getPackageInstaller().abandonSession(sidF);
                } catch (Throwable ignored) {}
            }
            final String e = err;
            runOnUiThread(() -> {
                if (e == null) {
                    if (installResultReceived) return;
                    busy = true;
                    if (installBtn != null) installBtn.setText("⏳ مستني تأكيد Android…");
                    if (hint != null) hint.setText("راجع نافذة Android وأكّد التثبيت؛ ستظهر النتيجة هنا.");
                } else {
                    busy = false;
                    if (installBtn != null) {
                        installBtn.setEnabled(true);
                        installBtn.setText("إعادة المحاولة");
                    }
                    if (hint != null) hint.setText("التثبيت الداخلي مقدرش:\n" + e);
                    systemInstall();
                }
            });
        }).start();
    }

    /**
     * متابعة التثبيت بعد الـ commit.
     *
     * بثّ النتيجة ممكن يضيع (أو نافذة تأكيد النظام ميتقراش)، والتطبيق ساعتها
     * يفضل معلّق على «مستني تأكيد Android» بلا أي سبب. هنا بنتابع النتيجة من
     * مصدرين مستقلين:
     *   1) هل التطبيق بقى مثبت بإصدار مساوي أو أحدث؟ → نجح.
     *   2) هل المهلة خلصت من غير نتيجة؟ → رسالة واضحة + زر «فتح المثبت النظامي».
     * كده التطبيق مش بيعلّق أبدًا — دايمًا المستخدم بيشوف نتيجة حقيقية.
     */
    private void watchInstall(int sid) {
        final Handler h = new Handler(Looper.getMainLooper());
        final long deadline = System.currentTimeMillis() + 30000L;
        final Runnable[] tick = new Runnable[1];
        tick[0] = new Runnable() {
            @Override public void run() {
                if (installResultReceived) return;
                // 1) التطبيق بقى مثبت؟
                try {
                    android.content.pm.PackageInfo inst =
                            getPackageManager().getPackageInfo(pkg, 0);
                    if (inst != null && inst.versionCode >= apkVersionCode) {
                        installResultReceived = true;
                        showInstallResult(PackageInstaller.STATUS_SUCCESS,
                                "تم التثبيت بنجاح.");
                        return;
                    }
                } catch (Throwable ignored) {}
                // 2) الجلسة لسه موجودة؟ لو اتمسحت من غير نتيجة = فشل صامت
                try {
                    PackageInstaller.SessionInfo si =
                            getPackageManager().getPackageInstaller().getSessionInfo(sid);
                    if (si == null) {
                        installResultReceived = true;
                        busy = false;
                        if (installBtn != null) {
                            installBtn.setEnabled(true);
                            installBtn.setText("فتح المثبت النظامي");
                            installBtn.setOnClickListener(v -> systemInstall());
                        }
                        if (hint != null) {
                            hint.setText("التثبيت الداخلي انتهى من غير نتيجة واضحة.\n"
                                    + "لو التطبيق مش مثبت، جرّب «فتح المثبت النظامي».");
                        }
                        return;
                    }
                } catch (Throwable ignored) {}
                // 3) المهلة خلصت
                if (System.currentTimeMillis() > deadline) {
                    installResultReceived = true;
                    busy = false;
                    if (installBtn != null) {
                        installBtn.setEnabled(true);
                        installBtn.setText("فتح المثبت النظامي");
                        installBtn.setOnClickListener(v -> systemInstall());
                    }
                    if (hint != null) {
                        hint.setText("مستني تأكيد Android من غير رد.\n"
                                + "لو نافذة التأكيد مش ظاهرة، دوس «فتح المثبت النظامي».");
                    }
                    return;
                }
                h.postDelayed(tick[0], 1500);
            }
        };
        h.postDelayed(tick[0], 1800);
    }

    /** بديل: المثبت النظامي. */
    /** بصمة SHA-256 لأول شهادة توقيع في حزمة. */
    private static String certHash(PackageInfo pi) {
        try {
            byte[] raw = null;
            if (Build.VERSION.SDK_INT >= 28 && pi != null && pi.signingInfo != null) {
                android.content.pm.Signature[] arr = pi.signingInfo.hasMultipleSigners()
                        ? pi.signingInfo.getApkContentsSigners()
                        : pi.signingInfo.getSigningCertificateHistory();
                if (arr != null && arr.length > 0 && arr[0] != null) raw = arr[0].toByteArray();
            } else if (pi != null && pi.signatures != null && pi.signatures.length > 0
                    && pi.signatures[0] != null) {
                raw = pi.signatures[0].toByteArray();
            }
            if (raw == null) return "";
            byte[] d = java.security.MessageDigest.getInstance("SHA-256").digest(raw);
            StringBuilder sb = new StringBuilder();
            for (byte b : d) sb.append(String.format("%02x", b));
            return sb.toString();
        } catch (Throwable t) { return ""; }
    }

    /**
     * هل فيه نسخة متثبتة بنفس الاسم بتوقيع مختلف؟ (أشهر سبب لفشل التثبيت
     * بصمت: نافذة Android تظهر وبعد التأكيد مفيش تثبيت.)
     */
    private String signatureConflict() {
        try {
            if (pkg == null || pkg.isEmpty()) return null;
            PackageManager pm = getPackageManager();
            int sigFlag = Build.VERSION.SDK_INT >= 28
                    ? PackageManager.GET_SIGNING_CERTIFICATES : PackageManager.GET_SIGNATURES;
            PackageInfo installed;
            try {
                installed = Build.VERSION.SDK_INT >= 33
                        ? pm.getPackageInfo(pkg, PackageManager.PackageInfoFlags.of(sigFlag))
                        : pm.getPackageInfo(pkg, sigFlag);
            } catch (PackageManager.NameNotFoundException e) {
                return null;    // مش متثبت — مفيش تعارض
            }
            PackageInfo fromApk = Build.VERSION.SDK_INT >= 33
                    ? pm.getPackageArchiveInfo(apk.getAbsolutePath(),
                            PackageManager.PackageInfoFlags.of(sigFlag))
                    : pm.getPackageArchiveInfo(apk.getAbsolutePath(), sigFlag);
            if (fromApk != null) {
                fromApk.applicationInfo.sourceDir = apk.getAbsolutePath();
                fromApk.applicationInfo.publicSourceDir = apk.getAbsolutePath();
            }
            String a = certHash(installed), b = certHash(fromApk);
            if (a.isEmpty() || b.isEmpty()) return null;
            if (!a.equals(b)) {
                return "النسخة المثبتة موقّعة بمفتاح مختلف عن الـ APK ده —\n"
                        + "أندرويد هيرفض التحديث فوقها. اضغط «إزالة النسخة القديمة»\n"
                        + "وسطّب من جديد (بياناتك على السيرفر مش بتتأثر).";
            }
            return null;
        } catch (Throwable t) { return null; }
    }

    /** يفتح شاشة إزالة الحزمة القديمة. */
    private void uninstallOld() {
        try {
            Intent i = new Intent(Intent.ACTION_DELETE, Uri.parse("package:" + pkg));
            startActivity(i);
        } catch (Throwable t) {
            toast("مش قادر أفتح شاشة الإزالة — امسحها من إعدادات الهاتف");
        }
    }

    /**
     * يفحص الـ APK قبل التثبيت — بيرجّع نص المشكلة أو null لو سليم.
     * الملفات التالفة أو غير الموقّعة بتفتح نافذة تثبيت من غير نتيجة.
     */
    private String validateApk() {
        try {
            if (apk == null || !apk.exists()) return "ملف الـ APK مش موجود";
            if (apk.length() < 1024) return "الملف أصغر من إنه يكون APK سليم";
            if (!FileTools.looksLikeZip(apk)) return "الملف مش ZIP صالح — غالبًا التحميل ناقص";
            boolean manifest = false, signed = false, dex = false;
            java.util.zip.ZipFile zf = new java.util.zip.ZipFile(apk);
            try {
                java.util.Enumeration<? extends java.util.zip.ZipEntry> en = zf.entries();
                while (en.hasMoreElements()) {
                    String n = en.nextElement().getName();
                    if ("AndroidManifest.xml".equals(n)) manifest = true;
                    else if (n.endsWith(".dex")) dex = true;
                    else if (n.startsWith("META-INF/") && (n.endsWith(".RSA") || n.endsWith(".DSA")
                            || n.endsWith(".EC") || n.endsWith(".SF"))) signed = true;
                }
            } finally { try { zf.close(); } catch (Throwable ignored) {} }
            if (!manifest) return "الملف مش APK — مفيش AndroidManifest.xml جواه";
            if (!dex) return "الملف ناقص — مفيش classes.dex جواه (التحميل غالبًا اتقطع)";
            if (!signed) {
                // ممكن يكون موقّع بمخطط v2/v3 (APK Signing Block) من غير META-INF
                signed = hasV2Signature();
            }
            if (!signed) return "الـ APK مش موقّع — Android هيرفض تثبيته";
            return null;
        } catch (Throwable t) {
            return "مش قادر أفحص الملف: " + t;
        }
    }

    /** وجود APK Signing Block (توقيع v2/v3). */
    private boolean hasV2Signature() {
        try (FileInputStream in = new FileInputStream(apk)) {
            byte[] needle = "APK Sig Block 42".getBytes("UTF-8");
            byte[] buf = new byte[64 * 1024];
            int keep = needle.length - 1, n;
            byte[] window = new byte[0];
            while ((n = in.read(buf)) != -1) {
                byte[] joined = new byte[window.length + n];
                System.arraycopy(window, 0, joined, 0, window.length);
                System.arraycopy(buf, 0, joined, window.length, n);
                for (int i = 0; i + needle.length <= joined.length; i++) {
                    boolean ok = true;
                    for (int k = 0; k < needle.length; k++) {
                        if (joined[i + k] != needle[k]) { ok = false; break; }
                    }
                    if (ok) return true;
                }
                int keepN = Math.min(keep, joined.length);
                window = new byte[keepN];
                System.arraycopy(joined, joined.length - keepN, window, 0, keepN);
            }
        } catch (Throwable ignored) {}
        return false;
    }

    private void systemInstall() {
        try {
            Uri uri = FileTools.serve(this, apk);
            if (uri == null) { toast("مش قادر يجهّز الملف"); return; }
            Intent i = new Intent(Intent.ACTION_VIEW);
            i.setDataAndType(uri, "application/vnd.android.package-archive");
            i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_ACTIVITY_NEW_TASK);
            startActivity(i);
        } catch (Throwable t) {
            toast("مش قادر يفتح المثبت");
        }
    }

    private void toast(String s) {
        try {
            android.widget.Toast.makeText(this, s, android.widget.Toast.LENGTH_SHORT).show();
        } catch (Throwable ignored) {}
    }

    /** رجعنا من إعدادات «تثبيت تطبيقات غير معروفة» — نكمّل لوحدنا. */
    @Override
    protected void onResume() {
        super.onResume();
        restoreInstallResult();
        if (!pendingInstall || busy) return;
        try {
            if (Build.VERSION.SDK_INT < 26 || getPackageManager().canRequestPackageInstalls()) {
                pendingInstall = false;
                install();
            }
        } catch (Throwable ignored) {}
    }

    @Override
    protected void onDestroy() {
        try { if (installResultReceiver != null) unregisterReceiver(installResultReceiver); }
        catch (Throwable ignored) { }
        super.onDestroy();
    }

    @Override
    public void onBackPressed() {
        finish();
    }
}
