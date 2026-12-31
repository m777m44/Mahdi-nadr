package com.apklive.app;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageInstaller;
import android.widget.Toast;

/**
 * بيستقبل نتيجة تثبيت الـ APK من PackageInstaller ويوري السبب الحقيقي.
 *
 * نافذة تأكيد التثبيت بتيجي في `Intent.EXTRA_INTENT` — وده المفتاح الرسمي
 * الوحيد في الـ SDK (فئة `PackageInstaller` مافيهاش `EXTRA_INTENT` خالص).
 * ولو المفتاح ده مش موجود بندوّر في أي extra فيه Intent، ولو كله مش موجود
 * بنعتبرها فشل واضح ونبلّغ المستخدم — بدل ما التطبيق يفضل معلّق على «مستني تأكيد».
 */
public class InstallResultReceiver extends BroadcastReceiver {

    public static final String ACTION = "com.apklive.app.INSTALL_RESULT";
    public static final String UI_ACTION = "com.apklive.app.INSTALL_RESULT_UI";
    public static final String EXTRA_PACKAGE = "install_package_name";
    public static final String EXTRA_SESSION = "install_session_id";

    @Override
    public void onReceive(Context ctx, Intent intent) {
        if (intent == null) return;
        int status = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE);
        String msg = intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE);
        String packageName = intent.getStringExtra(EXTRA_PACKAGE);
        if (packageName == null || packageName.isEmpty()) {
            packageName = intent.getStringExtra(PackageInstaller.EXTRA_PACKAGE_NAME);
        }

        if (status == PackageInstaller.STATUS_PENDING_USER_ACTION) {
            // ===== نافذة تأكيد Android — لازم تشتغل عشان التثبيت يكمل =====
            Intent confirm = readConfirmIntent(intent);
            if (confirm == null) {
                String why = "النظام طلب التأكيد بس مبعتش نافذة التأكيد — "
                        + "غالبًا التطبيق مثبّت بنفسه أو فيه تعارض توقيع.";
                notifyScreen(ctx, packageName, PackageInstaller.STATUS_FAILURE_INVALID, why);
                toast(ctx, "⚠️ " + why);
                return;
            }
            try {
                confirm.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                ctx.startActivity(confirm);
                notifyScreen(ctx, packageName, status, "يرجى تأكيد التثبيت في نافذة Android");
                return;
            } catch (Throwable t) {
                String why = "تعذر فتح نافذة تأكيد التثبيت: " + t;
                notifyScreen(ctx, packageName, PackageInstaller.STATUS_FAILURE_INVALID, why);
                toast(ctx, "⚠️ " + why);
                return;
            }
        }

        String text = describe(status, msg);
        notifyScreen(ctx, packageName, status, text);
        toast(ctx, text);
    }

    /**
     * نافذة التأكيد — المفتاح الرسمي هو \`Intent.EXTRA_INTENT\`.
     * ولو مش موجود، بندوّر في أي extra فيه Intent عشان نضمنLaunch دايمًا.
     */
    private static Intent readConfirmIntent(Intent intent) {
        try {
            Intent i;
            if (android.os.Build.VERSION.SDK_INT >= 33) {
                i = intent.getParcelableExtra(Intent.EXTRA_INTENT, Intent.class);
            } else {
                i = intent.getParcelableExtra(Intent.EXTRA_INTENT);
            }
            if (i != null) return i;
        } catch (Throwable ignored) {}
        try {
            android.os.Bundle b = intent.getExtras();
            if (b != null) {
                for (String k : b.keySet()) {
                    Object v = b.get(k);
                    if (v instanceof Intent) return (Intent) v;
                }
            }
        } catch (Throwable ignored) {}
        return null;
    }

    /** وصف النتيجة بلغة المستخدم. */
    private static String describe(int status, String msg) {
        switch (status) {
            case PackageInstaller.STATUS_SUCCESS:
                return "✓ التطبيق اتثبت";
            case PackageInstaller.STATUS_FAILURE_ABORTED:
                return "التثبيت اتلغى";
            case PackageInstaller.STATUS_FAILURE_BLOCKED:
                return "التثبيت محظور — اسمح لـ Mode Agent بتثبيت التطبيقات من إعدادات الهاتف";
            case PackageInstaller.STATUS_FAILURE_CONFLICT:
                return "فيه نسخة متثبتة بنفس الاسم بتوقيع مختلف — امسحها الأول";
            case PackageInstaller.STATUS_FAILURE_INCOMPATIBLE:
                return "التطبيق مش متوافق مع جهازك";
            case PackageInstaller.STATUS_FAILURE_INVALID:
                return "ملف APK تالف أو مش موقّع";
            case PackageInstaller.STATUS_FAILURE_STORAGE:
                return "مساحة التخزين مش كافية";
            case PackageInstaller.STATUS_FAILURE_TIMEOUT:
                return "انتهت مهلة التثبيت";
            default:
                return "التثبيت فشل" + (msg != null && !msg.isEmpty() ? ": " + msg : "");
        }
    }

    private static void notifyScreen(Context ctx, String packageName, int status, String message) {
        try {
            // ما بنحفظش حالة «مستني تأكيد» في التخزين — كانت بتفضل ملزوقة
            // فتظهر «⏳ أكّد التثبيت» كل مرة تفتح الشاشة حتى بعد التثبيت.
            if (packageName != null && !packageName.isEmpty()
                    && status != PackageInstaller.STATUS_PENDING_USER_ACTION) {
                ctx.getSharedPreferences(MainActivity.PREF, Context.MODE_PRIVATE).edit()
                        .putInt("install_status:" + packageName, status)
                        .putString("install_message:" + packageName, message == null ? "" : message)
                        .apply();
            }
            Intent update = new Intent(UI_ACTION).setPackage(ctx.getPackageName())
                    .putExtra(EXTRA_PACKAGE, packageName)
                    .putExtra(PackageInstaller.EXTRA_STATUS, status)
                    .putExtra("install_message", message == null ? "" : message);
            ctx.sendBroadcast(update);
        } catch (Throwable ignored) { }
    }

    private static void toast(Context ctx, String text) {
        try {
            Toast.makeText(ctx, text, Toast.LENGTH_LONG).show();
        } catch (Throwable ignored) {}
    }
}
