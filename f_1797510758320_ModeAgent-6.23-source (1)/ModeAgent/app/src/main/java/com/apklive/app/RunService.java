package com.apklive.app;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.ServiceInfo;
import android.os.Build;
import android.os.IBinder;

/**
 * RunService — خدمة أمامية بتخلّي الشغل على السيرفر يكمّل بعد ما المستخدم يخرج.
 *
 * المشكلة اللي كان المستخدمين بيشتكونوا منها:
 *   أول ما يخرجوا من التطبيق كان الـ SSE (بث الرد) بيقفل → السيرفر بيوقّف
 *   الرد → لما يرجعوا بيلقوا الشغل واقف. وكمان مفيش أي حماية للعملية، فـ
 *   أندرويد كان بيقتلها ويقطع الاتصال كمان.
 *
 * الحل:
 *   1) الشاشة ما بتقفلش البث تاني (onStop / onDestroy).
 *   2) الخدمة الأمامية بتحمي العملية → الاتصال بالسيرفر بيفضل حي.
 *   3) إشعار ongoing: "الوكيل بيكمل شغله" + زرار ⏹ إيقاف + زرار فتح.
 *   4) زرار الإيقاف: بيقفل البث + يوقف الرد على السيرفر + يسجّل علامة دائمة.
 */
public class RunService extends Service {

    public static final String CHANNEL = "mode_run";
    /** نفس رقم إشعار البث القديم — عشان ما يحصلش إشعارين فوق بعض. */
    public static final int NOTIF_ID = 2;
    public static final String ACTION_STOP = "com.apklive.app.STOP_RUN";
    public static final String EXTRA_CID = "cid";
    public static final String EXTRA_TEXT = "text";

    private static volatile boolean active = false;
    private static volatile String cid = "";
    private static volatile String text = "";
    /** نسخة الخدمة الجارية — عشان نحدّث إشعارها الأمامي صح. */
    private static volatile RunService instance = null;

    public static boolean isActive() { return active; }

    public static String activeCid() { return cid; }

    /** تشغيل الخدمة — لازم يكون من الشاشة (التطبيق في المقدمة). */
    public static void start(Context ctx, String convId) {
        if (ctx == null) return;
        try {
            Context app = ctx.getApplicationContext();
            final boolean wasActive = active;
            // شايلة الشغل ده بالفعل؟ متعملش start تاني (الأندرويد بيمنع
            // تشغيل خدمة من الخلفية، وما فيش داعي نخاطر).
            if (wasActive && convId != null && convId.equals(cid)) return;
            Intent i = new Intent(app, RunService.class);
            i.putExtra(EXTRA_CID, convId == null ? "" : convId);
            active = true;
            cid = convId == null ? "" : convId;
            try {
                if (Build.VERSION.SDK_INT >= 26) app.startForegroundService(i);
                else app.startService(i);
            } catch (Throwable t) {
                // الأندرويد منع تشغيلها (من الخلفية مثلًا) — لو كانت شايلة
                // الشغل قبل كده ما نلغيش حمايتها.
                if (!wasActive) active = false;
            }
        } catch (Throwable ignored) { }
    }

    /** إيقاف الخدمة — الشغل خلص. */
    public static void stop(Context ctx) {
        if (ctx == null) return;
        try {
            active = false;                 // نوقفها فورًا (حتى قبل ما تتقفل)
            Context app = ctx.getApplicationContext();
            app.stopService(new Intent(app, RunService.class));
        } catch (Throwable ignored) { }
    }

    /** تحديث نص الإشعار (آخر جزء من الرد). */
    public static void progress(Context ctx, String convId, String body) {
        if (ctx == null) return;
        try {
            if (convId != null && !convId.isEmpty()) cid = convId;
            text = body == null ? "" : body;
            RunService svc = instance;
            if (svc != null) {
                // الخدمة شايلة الشغل → نحدّث إشعارها الأمامي (startForeground)
                svc.updateNotification();
                return;
            }
            Context app = ctx.getApplicationContext();
            NotificationManager nm = (NotificationManager) app.getSystemService(Context.NOTIFICATION_SERVICE);
            ensureChannel(app);
            // الخدمة مش شايلة الشغل → إشعار عادي (مش ongoing) عشان المستخدم
            // يقدر يمسحه لوحده.
            nm.notify(NOTIF_ID, build(app, cid, text, false));
        } catch (Throwable ignored) { }
    }

    /** يحدّث إشعار الخدمة الأمامي (من غير ما يغيّر حالتها). */
    private void updateNotification() {
        try {
            final Notification n = build(this, cid, text);
            new android.os.Handler(android.os.Looper.getMainLooper()).post(() -> {
                try { startForegroundCompat(n); } catch (Throwable ignored) { }
            });
        } catch (Throwable ignored) { }
    }

    /** يضمن إن قناة الإشعارات موجودة (من غير تكرار). */
    public static void ensureChannel(Context ctx) {
        try {
            if (Build.VERSION.SDK_INT < 26) return;
            NotificationManager nm = (NotificationManager) ctx.getSystemService(Context.NOTIFICATION_SERVICE);
            if (nm == null) return;
            NotificationChannel ch = new NotificationChannel(CHANNEL,
                    "Mode Agent — شغل في الخلفية", NotificationManager.IMPORTANCE_LOW);
            ch.setShowBadge(false);
            ch.setDescription("بيظهر وأنت خارج التطبيق لما الوكيل يكون شغال");
            nm.createNotificationChannel(ch);
        } catch (Throwable ignored) { }
    }

    private static int piFlags() {
        int f = PendingIntent.FLAG_UPDATE_CURRENT;
        if (Build.VERSION.SDK_INT >= 23) f |= PendingIntent.FLAG_IMMUTABLE;
        return f;
    }

    /** إشعار «الشغل شغال في الخلفية». */
    private static Notification build(Context ctx, String convId, String body) {
        return build(ctx, convId, body, true);
    }

    /** إشعار «الشغل شغال في الخلفية» — ongoing يعني ما ينفعش يتشال بإيد المستخدم. */
    private static Notification build(Context ctx, String convId, String body, boolean ongoing) {
        ensureChannel(ctx);
        String b = body == null ? "" : body.trim();
        if (b.length() > 160) b = b.substring(b.length() - 160);

        Intent open = new Intent(ctx, MainActivity.class);
        open.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK
                | Intent.FLAG_ACTIVITY_CLEAR_TOP
                | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        PendingIntent openPi = PendingIntent.getActivity(ctx, 10, open, piFlags());

        // زرار الإيقاف → BroadcastReceiver (أأمن من تشغيل خدمة من الخلفية)
        Intent stop = new Intent(ctx, RunStopReceiver.class);
        stop.setAction(ACTION_STOP);
        stop.putExtra(EXTRA_CID, convId == null ? "" : convId);
        PendingIntent stopPi = PendingIntent.getBroadcast(ctx, 11, stop, piFlags());

        Notification.Builder nb = Build.VERSION.SDK_INT >= 26
                ? new Notification.Builder(ctx, CHANNEL)
                : new Notification.Builder(ctx);
        nb.setSmallIcon(android.R.drawable.stat_notify_chat)
                .setContentTitle("🤖 الوكيل بيكمل شغله")
                .setContentText(b.isEmpty()
                        ? "الشغال شغال على السيرفر — تقدر تقفل التطبيق" : b)
                .setOngoing(ongoing)
                .setOnlyAlertOnce(true)
                .setAutoCancel(!ongoing)
                .setContentIntent(openPi);
        try {
            nb.addAction(new Notification.Action.Builder(
                    android.R.drawable.ic_menu_close_clear_cancel, "⏹ إيقاف", stopPi).build());
        } catch (Throwable ignored) { }
        return nb.build();
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        instance = this;
        String action = intent == null ? null : intent.getAction();
        String c = intent == null ? "" : intent.getStringExtra(EXTRA_CID);
        if (c == null || c.isEmpty()) c = cid;
        cid = c;

        if (ACTION_STOP.equals(action)) {
            handleStop(c);
            return START_NOT_STICKY;
        }

        active = true;
        String t = intent == null ? "" : intent.getStringExtra(EXTRA_TEXT);
        if (t != null && !t.isEmpty()) text = t;
        // لو startForeground فشل (مثلاً الأندرويد منع تشغيل خدمة من الخلفية)
        // لازم نوقف الخدمة فورًا — وإلا النظام هيقتل التطبيق بعد 5 ثواني.
        if (!startForegroundCompat(build(this, cid, text))) {
            active = false;
            stopSelf();
            return START_NOT_STICKY;
        }

        if (intent == null) {
            // إعادة تشغيل تلقائية بعد ما النظام قتل العملية — مفيش بث نكمّله هنا.
            // الشاشة هي اللي ترجّع الحالة مع السيرفر لما المستخدم يفتح التطبيق.
            stopSelf();
            return START_NOT_STICKY;
        }
        return START_STICKY;
    }

    /**
     * إيقاف الرد: نقفل البث + نوقفه على السيرفر + علامة دائمة.
     *
     * الترتيب مهم: الأول بنعلّم إن الإيقاف طلب (عشان خيط البث ما يعتبرهوش
     * «انقطاع شبكة» ويطلع رسالة خطأ)، وبعدين نقفل البث، وبعدين الشبكة.
     */
    private void handleStop(final String convId) {
        // 1) علامة الإيقاف — فورًا
        RunHub.requestStop(convId);
        try {
            MainActivity.Run r = RunHub.RUNS.get(convId);
            if (r != null) { r.cancelled = true; r.streaming = false; }
        } catch (Throwable ignored) { }

        // 2) نقفل البث
        try {
            Net.Stream s = RunHub.stream(convId);
            if (s != null) {
                try { s.cancel(); } catch (Throwable ignored) { }
            }
        } catch (Throwable ignored) { }

        // 3) علامة دائمة (عشان ما نكمّلش الرد لما المستخدم يرجع)
        try {
            SharedPreferences p = getSharedPreferences(MainActivity.PREF, MODE_PRIVATE);
            p.edit().putBoolean("stopped:" + convId, true).apply();
        } catch (Throwable ignored) { }

        // 4) الخدمة الأمامية خلصت مهمتها
        active = false;
        stopForegroundCompat();
        stopSelf();

        // 5) الشبكة على خيط بعيد — عشان ما نوقّفش الـ main thread
        final Context app = getApplicationContext();
        new Thread(() -> {
            try {
                Api api = new Api(app);
                for (int i = 0; i < 3; i++) {
                    boolean ok = false;
                    try { ok = api.stopResponse(convId); } catch (Throwable ignored) { }
                    if (ok) break;
                    try { Thread.sleep(700); } catch (InterruptedException ignored) { }
                }
            } catch (Throwable ignored) { }
        }, "run-stop-net").start();
    }

    /** يبدأ وضع الخدمة الأمامية — بيرجع true لو نجح. */
    private boolean startForegroundCompat(Notification n) {
        try {
            if (Build.VERSION.SDK_INT >= 29) {
                startForeground(NOTIF_ID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC);
            } else {
                startForeground(NOTIF_ID, n);
            }
            return true;
        } catch (Throwable t) {
            try { startForeground(NOTIF_ID, n); return true; } catch (Throwable ignored) { }
            return false;
        }
    }

    private void stopForegroundCompat() {
        try {
            if (Build.VERSION.SDK_INT >= 24) stopForeground(Service.STOP_FOREGROUND_REMOVE);
            else stopForeground(true);
        } catch (Throwable ignored) { }
    }

    @Override
    public void onDestroy() {
        active = false;
        if (instance == this) instance = null;
        stopForegroundCompat();
        super.onDestroy();
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }
}
