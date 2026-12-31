package com.apklive.app;

import android.content.Context;
import android.os.Build;
import android.os.Environment;
import android.provider.Settings;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.security.MessageDigest;

/**
 * DeviceKey — بصمة جهاز بتفضل موجودة حتى لو المستخدم مسح التطبيق.
 *
 * المشكلة: ANDROID_ID بيتغير لو التطبيق اتشال واتثبت تاني (في أجهزة كتير،
 * خصوصًا أندرويد 8+ مع تغيير مفتاح التوقيع أو إعادة التثبيت الكامل).
 *
 * الحل: بنكتب ملف صغير فيه بصمة الجهاز في **ذاكرة مشتركة** مش بتتمسح
 * مع التطبيق:
 *   1) /sdcard/Android/media/com.apklive.app/.dkey  ← الأهم: media
 *      (أندرويد بيمسح مجلد بيانات التطبيق بس، مش مجلد media)
 *   2) /sdcard/.modeagent/.devkey                   ← مع مخفي
 *   3) AndroidManifest metadata + auto-backup (allowBackup=true موجود)
 *
 * الترتيب: الملف المشترك → prefs → بصمة العتاد.
 * وأي قيمة نلاقيها بنكتبها في كل الأماكن تاني (self-heal).
 */
final class DeviceKey {

    private static final String FILE_NAME = ".dkey";
    private static final String VALID_PREFIX = "dk_";

    private DeviceKey() {}

    /** كل الأماكن اللي بنحاول نقرا/نكتب منها — بالترتيب حسب الأولوية. */
    private static File[] candidateFiles(Context ctx) {
        java.util.ArrayList<File> list = new java.util.ArrayList<>();
        try {
            // 1) Android/media/<pkg> — ⭐ الأهم:
            //    أندرويد مش بيتمسحه مع uninstall، وبدون أي صلاحية على أندرويد 10+
            //    (التطبيق مالك المجلد بطبيعته)
            File media = new File(Environment.getExternalStorageDirectory(),
                    "Android/media/" + ctx.getPackageName());
            list.add(new File(media, FILE_NAME));

            // 2) getExternalFilesDir — بيتمسح مع uninstall لكن بيدخل في
            //    Android Auto Backup (لو allowBackup=true) فبيرجع تلقائيًا
            File ext = ctx.getExternalFilesDir(null);
            if (ext != null) list.add(new File(ext, FILE_NAME));

            // 3) مجلد مخفي على الجذر — بيطلب صلاحية على أندرويد ≤10، فبنحاول بس
            if (Build.VERSION.SDK_INT <= 29) {
                list.add(new File(Environment.getExternalStorageDirectory(),
                        ".modeagent/" + FILE_NAME));
            }

            // 4) الذاكرة الداخلية (بتتمسح مع uninstall — آخر خط لكن بتدخل في الـ backup)
            list.add(new File(ctx.getFilesDir(), FILE_NAME));
        } catch (Throwable ignored) {}
        return list.toArray(new File[0]);
    }

    /** يقرا البصمة من أي مكان — أو null. */
    static String read(Context ctx) {
        for (File f : candidateFiles(ctx)) {
            try {
                if (f != null && f.exists() && f.length() > 0 && f.length() < 200) {
                    byte[] buf = new byte[(int) f.length()];
                    FileInputStream in = new FileInputStream(f);
                    try { in.read(buf); } finally { in.close(); }
                    String v = new String(buf, "UTF-8").trim();
                    if (v.startsWith(VALID_PREFIX) && v.length() >= 10) return v;
                }
            } catch (Throwable ignored) {}
        }
        return null;
    }

    /** يكتب البصمة في كل الأماكن الممكنة. يرجّع عدد الأماكن اللي نجحت. */
    static int write(Context ctx, String value) {
        if (value == null || !value.startsWith(VALID_PREFIX)) return 0;
        int ok = 0;
        for (File f : candidateFiles(ctx)) {
            try {
                if (f == null) continue;
                File dir = f.getParentFile();
                if (dir != null && !dir.exists()) dir.mkdirs();
                FileOutputStream out = new FileOutputStream(f);
                try { out.write(value.getBytes("UTF-8")); } finally { out.close(); }
                ok++;
            } catch (Throwable ignored) {}
        }
        return ok;
    }

    /**
     * بصمة العتاد — تفضل ثابتة مهما حصل (مبنية من CPU/الشاشة/البناء).
     * مش بتتأثر بمسح التطبيق لأنها من خصائص الجهاز نفسه.
     */
    static String hardwareFingerprint(Context ctx) {
        StringBuilder sb = new StringBuilder();
        try {
            sb.append(Build.BOARD).append("|")
              .append(Build.BRAND).append("|")
              .append(Build.DEVICE).append("|")
              .append(Build.HARDWARE).append("|")
              .append(Build.MANUFACTURER).append("|")
              .append(Build.MODEL).append("|")
              .append(Build.PRODUCT).append("|")
              .append(Build.FINGERPRINT).append("|");
            try {
                sb.append(Build.getRadioVersion() == null ? "" : Build.getRadioVersion()).append("|");
            } catch (Throwable ignored) { sb.append("|"); }
            try {
                sb.append(Build.SUPPORTED_ABIS == null ? "" : join(Build.SUPPORTED_ABIS)).append("|");
            } catch (Throwable ignored) { sb.append("|"); }
            try {
                android.util.DisplayMetrics dm = ctx.getResources().getDisplayMetrics();
                sb.append(dm.widthPixels).append("x").append(dm.heightPixels)
                  .append("@").append(dm.densityDpi);
            } catch (Throwable ignored) {}
        } catch (Throwable ignored) {}
        return "dk_" + shortHash(sb.toString());
    }

    /** بصمة كاملة (عتاد + ANDROID_ID لو متاح) — للاستخدام العادي. */
    static String fullFingerprint(Context ctx) {
        String hw = hardwareFingerprint(ctx);
        String aid = "";
        try {
            aid = Settings.Secure.getString(ctx.getContentResolver(), Settings.Secure.ANDROID_ID);
        } catch (Throwable ignored) {}
        if (aid == null || aid.isEmpty()) return hw;
        return "dk_" + shortHash(hw + "|" + aid);
    }

    private static String join(String[] arr) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < arr.length; i++) {
            if (i > 0) sb.append(",");
            sb.append(arr[i]);
        }
        return sb.toString();
    }

    /** دايًا 24 حرف hex — عشان البصمة تبقى صالحة مهما حصل. */
    private static String shortHash(String s) {
        String hex = "";
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            byte[] h = md.digest(s.getBytes("UTF-8"));
            StringBuilder sb = new StringBuilder();
            for (int i = 0; i < 12; i++) sb.append(String.format("%02x", h[i]));
            hex = sb.toString();
        } catch (Throwable e) {
            // fallback: بصمة مبنية على hashCode — مضمونة 24 حرف
            hex = String.format("%08x%08x%08x",
                    s.hashCode(),
                    (s + "|salt1").hashCode(),
                    (s + "|salt2").hashCode());
        }
        // ضمان الطول: نكرّر/نقصّ لـ 24 بالظبط
        while (hex.length() < 24) hex = hex + hex;
        return hex.substring(0, 24);
    }
}
