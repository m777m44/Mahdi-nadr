package com.apklive.app;

import android.app.Activity;
import android.app.ActivityManager;
import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.widget.TextView;

/**
 * شاشة البداية — بتضمن إن التطبيق ميفتحش شاشة سودا أبدًا.
 *
 * الفكرة: أول إطار بيتحسب دايمًا بواجهة زجاج/نيون واضحة، وبعدها بنودّي
 * المستخدم للشاشة الرئيسية. ولو التطبيق شغال أصلًا بنرجع فورًا.
 */
public class SplashActivity extends Activity {

    private final Handler ui = new Handler(Looper.getMainLooper());
    private boolean forwarded = false;

    @Override
    protected void attachBaseContext(Context base) {
        super.attachBaseContext(Tr.wrap(base));
    }

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        try {
            // نفس ثيم التطبيق بالظبط — بما فيه لون شريط الحالة والتنقل
            UiKit.applyTheme(this);
            Img.init(this);
            setContentView(R.layout.activity_splash);
            try {
                android.view.View root = findViewById(R.id.splashRoot);
                if (root != null) {
                    android.graphics.drawable.Drawable d = AppBg.build(this);
                    if (d != null) root.setBackground(d);
                }
            } catch (Throwable ignored) {}
        } catch (Throwable t) {
            go();
            return;
        }
        // التطبيق شغال خلاص؟ نرجع فورًا من غير شاشة بداية
        if (alreadyRunning()) {
            go();
            return;
        }
        ui.postDelayed(this::go, 650);
    }

    /** بتشيّك إن الشاشة الرئيسية موجودة فوق بالفعل. */
    private boolean alreadyRunning() {
        try {
            ActivityManager am = (ActivityManager) getSystemService(ACTIVITY_SERVICE);
            if (am == null) return false;
            java.util.List<ActivityManager.RunningTaskInfo> tasks = am.getRunningTasks(1);
            if (tasks == null || tasks.isEmpty()) return false;
            android.content.ComponentName top = tasks.get(0).topActivity;
            return top != null && MainActivity.class.getName().equals(top.getClassName());
        } catch (Throwable ignored) {}
        return false;
    }

    private void go() {
        if (forwarded) return;
        forwarded = true;
        try {
            Intent i = new Intent(this, MainActivity.class);
            i.addFlags(Intent.FLAG_ACTIVITY_NO_ANIMATION);
            startActivity(i);
        } catch (Throwable ignored) {}
        try { finish(); } catch (Throwable ignored) {}
        try { overridePendingTransition(0, 0); } catch (Throwable ignored) {}
    }

    @Override
    protected void onNewIntent(Intent i) {
        super.onNewIntent(i);
        go();
    }

    @Override
    public void onBackPressed() {
        // ما نسمحش بالرجوع من شاشة البداية
    }
}
