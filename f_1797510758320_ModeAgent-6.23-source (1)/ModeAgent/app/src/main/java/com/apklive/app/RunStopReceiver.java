package com.apklive.app;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;

/**
 * RunStopReceiver — يستقبل زرار «⏹ إيقاف» من إشعار الخدمة الأمامية.
 *
 * مستقبِل Broadcast (مش Activity) عشان:
 *  • يشتغل من غير ما يفتح التطبيق.
 *  • ما نحتاجش نبدأ خدمة من الخلفية — الأندرويد بيمنع ده (API 26+).
 *    إيقاف الخدمة من الخلفية مسموح ✓.
 *
 * ملاحظة: بنخلص بسرعة (من غير goAsync) لأن مهلة المستقبّل 10 ثواني بس،
 * والنداء الشبكي بياخد وقت أطول — فبنشغّله على خيط بعيد بعد ما نخلص.
 */
public class RunStopReceiver extends BroadcastReceiver {

    @Override
    public void onReceive(Context context, Intent intent) {
        if (context == null || intent == null) return;
        if (!RunService.ACTION_STOP.equals(intent.getAction())) return;
        final String cid = intent.getStringExtra(RunService.EXTRA_CID);
        if (cid == null || cid.isEmpty()) return;
        final Context app = context.getApplicationContext();

        // ===== 1) علامة الإيقاف — فورًا =====
        // لازم تكون قبل إقفال البث: خيط البث بيصحى فورًا وبيقرأ العلامة
        // دي؛ لو متأخرين ومشوفهاش هيعتبر الإيقاف «انقطاع شبكة» ويطلع
        // رسالة خطأ + هيحاول يستأنف الرد اللي المستخدم أوقفه.
        RunHub.requestStop(cid);
        try {
            MainActivity.Run r = RunHub.RUNS.get(cid);
            if (r != null) { r.cancelled = true; r.streaming = false; }
        } catch (Throwable ignored) { }

        // ===== 2) نقفل البث =====
        try {
            Net.Stream s = RunHub.stream(cid);
            if (s != null) { try { s.cancel(); } catch (Throwable ignored) { } }
        } catch (Throwable ignored) { }

        // ===== 3) علامة دائمة (عشان ما نكمّلش الرد لما المستخدم يرجع) =====
        try {
            SharedPreferences p = app.getSharedPreferences(MainActivity.PREF, Context.MODE_PRIVATE);
            p.edit().putBoolean("stopped:" + cid, true).apply();
        } catch (Throwable ignored) { }

        // ===== 4) الشبكة + إيقاف الخدمة — على خيط بعيد =====
        new Thread(() -> {
            try {
                Api api = new Api(app);
                for (int i = 0; i < 3; i++) {
                    boolean ok = false;
                    try { ok = api.stopResponse(cid); } catch (Throwable ignored) { }
                    if (ok) break;
                    try { Thread.sleep(700); } catch (InterruptedException ignored) { }
                }
            } catch (Throwable ignored) { }
            try { RunService.stop(app); } catch (Throwable ignored) { }
        }, "run-stop").start();
    }
}
