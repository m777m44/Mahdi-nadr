package com.apklive.app;

import android.content.Context;

/**
 * سجل أخطاء بسيط يشترك فيه كل الكلاس — بدل ما نبلع الاستثناءات في صمت.
 * بيكتب في نفس ملف errors.log اللي شاشة «سجل الأخطاء» بتقرأه.
 */
public final class Diag {
    private static final Object LOCK = new Object();
    private static Context ctx;

    private Diag() { }

    public static void init(Context c) {
        try { ctx = c.getApplicationContext(); } catch (Throwable ignored) { }
    }

    /** يسجل خطأ (وسم + الاستثناء) من غير ما يرمي أي حاجة. */
    public static void e(String where, Throwable t) {
        try {
            android.util.Log.w("ModeAgent", where, t);
        } catch (Throwable ignored) { }
        try {
            if (ctx == null) return;
            synchronized (LOCK) {
                java.io.File f = new java.io.File(ctx.getFilesDir(), "errors.log");
                if (f.length() > 200 * 1024) {
                    try { f.delete(); } catch (Throwable ignored) { }
                }
                String line = android.text.format.DateFormat.format("yyyy-MM-dd HH:mm:ss",
                        System.currentTimeMillis()) + " · " + where + " · "
                        + (t == null ? "?" : (t.getClass().getSimpleName() + ": " + t.getMessage())) + "\n";
                java.io.FileOutputStream fo = new java.io.FileOutputStream(f, true);
                try { fo.write(line.getBytes("UTF-8")); } finally { fo.close(); }
            }
        } catch (Throwable ignored) { }
    }
}
