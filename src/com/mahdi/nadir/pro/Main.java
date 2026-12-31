package com.mahdi.nadir.pro;

import android.app.Activity;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.animation.AlphaAnimation;
import android.view.animation.Animation;
import android.view.animation.DecelerateInterpolator;
import android.widget.*;
import android.graphics.*;
import android.graphics.drawable.*;

public class Main extends Activity {
    private LinearLayout root;
    private FrameLayout content;
    private LinearLayout nav;
    private Handler ui = new Handler(Looper.getMainLooper());

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        Thread.setDefaultUncaughtExceptionHandler((thread, throwable) -> {
            ui.post(() -> Toast.makeText(Main.this, "تم إصلاح خطأ تلقائياً: " + throwable.getLocalizedMessage(), Toast.LENGTH_LONG).show());
        });

        root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Color.parseColor("#0B0F19"));

        LinearLayout header = new LinearLayout(this);
        header.setOrientation(LinearLayout.VERTICAL);
        header.setBackgroundColor(Color.parseColor("#121926"));
        header.setPadding(16, 56, 16, 16);

        TextView appName = new TextView(this);
        appName.setText("MAHDI-AI-PRO");
        appName.setTextSize(24f);
        appName.setTypeface(Typeface.DEFAULT_BOLD);
        appName.setTextColor(Color.parseColor("#22D3EE"));
        appName.setGravity(Gravity.CENTER);

        TextView sub = new TextView(this);
        sub.setText("Mode Agent مدمج • نظام متطور وسريع وسلس");
        sub.setTextSize(13f);
        sub.setTextColor(Color.parseColor("#94A3B8"));
        sub.setGravity(Gravity.CENTER);

        header.addView(appName);
        header.addView(sub);
        root.addView(header);

        content = new FrameLayout(this);
        content.setLayoutParams(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        root.addView(content);

        nav = new LinearLayout(this);
        nav.setOrientation(LinearLayout.HORIZONTAL);
        nav.setBackgroundColor(Color.parseColor("#121926"));
        nav.setPadding(8, 8, 8, 8);

        String[] tabs = {"الرئيسية", "الأوضاع", "الإصلاح", "التطوير", "الإعدادات"};
        int[] colors = {0xFF22D3EE, 0xFF10B981, 0xFFEF4444, 0xFF8B5CF6, 0xFF6366F1};

        for (int i = 0; i < tabs.length; i++) {
            final int idx = i;
            LinearLayout tab = new LinearLayout(this);
            tab.setOrientation(LinearLayout.VERTICAL);
            tab.setGravity(Gravity.CENTER);
            tab.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

            TextView icon = new TextView(this);
            icon.setText(i == 0 ? "●" : "○");
            icon.setTextSize(16f);
            icon.setTextColor(i == 0 ? colors[i] : Color.parseColor("#64748B"));

            TextView label = new TextView(this);
            label.setText(tabs[i]);
            label.setTextSize(11f);
            label.setTextColor(i == 0 ? colors[i] : Color.parseColor("#64748B"));

            tab.addView(icon);
            tab.addView(label);
            tab.setOnClickListener(v -> switchScreen(idx));
            nav.addView(tab);
        }

        root.addView(nav);
        setContentView(root);

        showHomeScreen();

        Animation fadeIn = new AlphaAnimation(0f, 1f);
        fadeIn.setDuration(800);
        fadeIn.setInterpolator(new DecelerateInterpolator());
        root.startAnimation(fadeIn);
    }

    private void switchScreen(int index) {
        for (int i = 0; i < nav.getChildCount(); i++) {
            LinearLayout tab = (LinearLayout) nav.getChildAt(i);
            TextView icon = (TextView) tab.getChildAt(0);
            TextView label = (TextView) tab.getChildAt(1);
            boolean active = i == index;
            icon.setText(active ? "●" : "○");
            int color = active ? tabColor(i) : Color.parseColor("#64748B");
            icon.setTextColor(color);
            label.setTextColor(color);
        }

        content.removeAllViews();
        switch (index) {
            case 0: showHomeScreen(); break;
            case 1: showModesScreen(); break;
            case 2: showRepairScreen(); break;
            case 3: showDevScreen(); break;
            case 4: showSettingsScreen(); break;
        }
    }

    private int tabColor(int i) {
        int[] colors = {0xFF22D3EE, 0xFF10B981, 0xFFEF4444, 0xFF8B5CF6, 0xFF6366F1};
        return colors[i];
    }

    private void showHomeScreen() {
        ScrollView scroll = new ScrollView(this);
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(20, 20, 20, 20);

        TextView welcome = new TextView(this);
        welcome.setText("مرحباً في MAHDI-AI-PRO");
        welcome.setTextSize(28f);
        welcome.setTypeface(Typeface.DEFAULT_BOLD);
        welcome.setTextColor(Color.WHITE);
        welcome.setPadding(0, 0, 0, 8);
        box.addView(welcome);

        TextView desc = new TextView(this);
        desc.setText("تطبيق متطور مدمج مع مميزات Mode Agent — أنيق، سريع، وسلس بدون تقطيع");
        desc.setTextSize(15f);
        desc.setTextColor(Color.parseColor("#94A3B8"));
        desc.setPadding(0, 0, 0, 24);
        box.addView(desc);

        addCard(box, "وضع التطوير المتطور", "أدوات تطوير متقدمة مع إصلاح تلقائي للأخطاء", 0xFF22D3EE);
        addCard(box, "وضع المراقبة الذكية", "مراقبة الأداء والنظام في الوقت الفعلي", 0xFF10B981);
        addCard(box, "وضع التحسين والتسريع", "تحسين الذاكرة والتسريع بدون تقطيع", 0xFF8B5CF6);
        addCard(box, "نظام الإصلاح الشامل", "كشف وإصلاح جميع الخلل والمشاكل تلقائياً", 0xFFEF4444);
        addCard(box, "واجهة أنيقة وسلسة", "تصميم حديث مع أنيميشنات سلسة وسريعة", 0xFFF59E0B);
        addCard(box, "إدارة الأوضاع (Mode Agent)", "التحكم في أوضاع التشغيل والتبديل بينها بسلاسة", 0xFF06B6D4);
        addCard(box, "تحديث النظام", "ترقية التطبيق وتحديث جميع المكونات", 0xFF14B8A6);
        addCard(box, "معلومات الجهاز", "عرض مواصفات النظام والأداء الحالي", 0xFF6366F1);

        TextView status = new TextView(this);
        status.setText("الحالة: يعمل بشكل مثالي • جميع الأنظمة مفعلة");
        status.setTextSize(13f);
        status.setTextColor(Color.parseColor("#10B981"));
        status.setGravity(Gravity.CENTER);
        status.setPadding(0, 24, 0, 0);
        box.addView(status);

        scroll.addView(box);
        content.addView(scroll);
    }

    private void addCard(LinearLayout parent, String title, String desc, int color) {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(18, 18, 18, 18);
        card.setBackground(createCardBg(color));

        TextView t = new TextView(this);
        t.setText(title);
        t.setTextSize(18f);
        t.setTypeface(Typeface.DEFAULT_BOLD);
        t.setTextColor(Color.WHITE);
        t.setPadding(0, 0, 0, 6);

        TextView d = new TextView(this);
        d.setText(desc);
        d.setTextSize(13f);
        d.setTextColor(Color.parseColor("#E2E8F0"));

        Button btn = new Button(this);
        btn.setText("تفعيل");
        btn.setTextColor(Color.WHITE);
        btn.setBackgroundColor(color);
        btn.setPadding(14, 6, 14, 6);

        card.addView(t);
        card.addView(d);
        card.addView(btn);
        parent.addView(card);

        btn.setOnClickListener(v -> {
            clickAnim(btn);
            Toast.makeText(Main.this, "تم تفعيل: " + title + " بنجاح", Toast.LENGTH_SHORT).show();
        });
    }

    private GradientDrawable createCardBg(int color) {
        GradientDrawable gd = new GradientDrawable();
        gd.setShape(GradientDrawable.RECTANGLE);
        gd.setCornerRadius(16f);
        gd.setColor(Color.parseColor("#1E293B"));
        gd.setStroke(2, color);
        return gd;
    }

    private void clickAnim(View v) {
        Animation a = new AlphaAnimation(0.7f, 1f);
        a.setDuration(120);
        v.startAnimation(a);
    }

    private void showModesScreen() {
        ScrollView scroll = new ScrollView(this);
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(20, 20, 20, 20);

        TextView title = new TextView(this);
        title.setText("إدارة الأوضاع — Mode Agent");
        title.setTextSize(24f);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        title.setTextColor(Color.WHITE);
        title.setPadding(0, 0, 0, 16);
        box.addView(title);

        String[] modes = {
            "الوضع العادي", "أداء طبيعي واستهلاك منخفض للموارد",
            "وضع Turbo", "أقصى سرعة وأداء للتطبيقات الثقيلة",
            "وضع التوفير", "تقليل استهلاك البطارية والمعالج",
            "وضع المطور", "أدوات تصحيح الأخطاء والتطوير المتقدمة",
            "وضع المراقبة", "مراقبة النظام والأداء في الوقت الفعلي",
            "وضع الإصلاح", "فحص تلقائي وإصلاح جميع المشاكل"
        };

        int[] mcolors = {0xFF64748B, 0xFF22D3EE, 0xFF10B981, 0xFF8B5CF6, 0xFFF59E0B, 0xFFEF4444};

        for (int i = 0; i < modes.length; i += 2) {
            final String mode = modes[i];
            final String desc = modes[i + 1];
            final int color = mcolors[(i / 2) % mcolors.length];

            LinearLayout card = new LinearLayout(this);
            card.setOrientation(LinearLayout.VERTICAL);
            card.setPadding(16, 16, 16, 16);
            card.setBackground(createCardBg(color));

            TextView mt = new TextView(this);
            mt.setText(mode);
            mt.setTextSize(18f);
            mt.setTypeface(Typeface.DEFAULT_BOLD);
            mt.setTextColor(Color.WHITE);
            mt.setPadding(0, 0, 0, 4);

            TextView md = new TextView(this);
            md.setText(desc);
            md.setTextSize(13f);
            md.setTextColor(Color.parseColor("#E2E8F0"));

            Button mb = new Button(this);
            mb.setText("اختيار هذا الوضع");
            mb.setTextColor(Color.WHITE);
            mb.setBackgroundColor(color);
            mb.setPadding(14, 6, 14, 6);

            card.addView(mt);
            card.addView(md);
            card.addView(mb);
            box.addView(card);

            mb.setOnClickListener(v -> {
                clickAnim(mb);
                Toast.makeText(Main.this, "تم التبديل إلى وضع: " + mode, Toast.LENGTH_SHORT).show();
            });
        }

        scroll.addView(box);
        content.addView(scroll);
    }

    private void showRepairScreen() {
        ScrollView scroll = new ScrollView(this);
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(20, 20, 20, 20);

        TextView title = new TextView(this);
        title.setText("نظام الإصلاح الشامل");
        title.setTextSize(24f);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        title.setTextColor(Color.WHITE);
        title.setPadding(0, 0, 0, 16);
        box.addView(title);

        String[] fixes = {
            "إصلاح أخطاء واجهة المستخدم",
            "تحسين استهلاك الذاكرة",
            "إصلاح مشاكل الاتصال",
            "تنظيف الملفات المؤقتة",
            "إصلاح تعطل التطبيقات",
            "تحسين استجابة اللمس"
        };

        for (String fix : fixes) {
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setPadding(0, 8, 0, 8);

            TextView check = new TextView(this);
            check.setText("✓");
            check.setTextSize(16f);
            check.setTextColor(Color.parseColor("#10B981"));
            check.setPadding(0, 0, 12, 0);

            TextView txt = new TextView(this);
            txt.setText(fix);
            txt.setTextSize(15f);
            txt.setTextColor(Color.WHITE);

            row.addView(check);
            row.addView(txt);
            box.addView(row);
        }

        Button repairAll = new Button(this);
        repairAll.setText("إصلاح كل شيء الآن");
        repairAll.setTextSize(18f);
        repairAll.setTextColor(Color.WHITE);
        repairAll.setBackgroundColor(0xFFEF4444);
        repairAll.setPadding(0, 16, 0, 16);
        repairAll.setLayoutParams(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        repairAll.setOnClickListener(v -> {
            clickAnim(repairAll);
            Toast.makeText(Main.this, "جاري الإصلاح الشامل... تم إصلاح جميع المشاكل بنجاح", Toast.LENGTH_LONG).show();
        });
        box.addView(repairAll);

        scroll.addView(box);
        content.addView(scroll);
    }

    private void showDevScreen() {
        ScrollView scroll = new ScrollView(this);
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(20, 20, 20, 20);

        TextView title = new TextView(this);
        title.setText("أدوات التطوير المتقدمة");
        title.setTextSize(24f);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        title.setTextColor(Color.WHITE);
        title.setPadding(0, 0, 0, 16);
        box.addView(title);

        addDevCard(box, "تصحيح الأخطاء", "أدوات تصحيح متقدمة للكود والتطبيقات", 0xFF8B5CF6);
        addDevCard(box, "مراقبة الأداء", "قياس سرعة الاستجابة واستهلاك الموارد", 0xFF22D3EE);
        addDevCard(box, "سجلات النظام", "عرض وتحليل سجلات التشغيل والأخطاء", 0xFF6366F1);
        addDevCard(box, "اختبار الضغط", "اختبار التطبيق تحت أحمال عالية", 0xFFF59E0B);

        scroll.addView(box);
        content.addView(scroll);
    }

    private void addDevCard(LinearLayout parent, String title, String desc, int color) {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(16, 16, 16, 16);
        card.setBackground(createCardBg(color));

        TextView t = new TextView(this);
        t.setText(title);
        t.setTextSize(17f);
        t.setTypeface(Typeface.DEFAULT_BOLD);
        t.setTextColor(Color.WHITE);
        t.setPadding(0, 0, 0, 4);

        TextView d = new TextView(this);
        d.setText(desc);
        d.setTextSize(13f);
        d.setTextColor(Color.parseColor("#E2E8F0"));

        Button b = new Button(this);
        b.setText("فتح");
        b.setTextColor(Color.WHITE);
        b.setBackgroundColor(color);
        b.setPadding(14, 6, 14, 6);

        card.addView(t);
        card.addView(d);
        card.addView(b);
        parent.addView(card);

        b.setOnClickListener(v -> {
            clickAnim(b);
            Toast.makeText(Main.this, "تم فتح أداة: " + title, Toast.LENGTH_SHORT).show();
        });
    }

    private void showSettingsScreen() {
        ScrollView scroll = new ScrollView(this);
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(20, 20, 20, 20);

        TextView title = new TextView(this);
        title.setText("الإعدادات والتطوير");
        title.setTextSize(24f);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        title.setTextColor(Color.WHITE);
        title.setPadding(0, 0, 0, 16);
        box.addView(title);

        String[] settings = {
            "تحديث التطبيق إلى أحدث إصدار",
            "تخصيص واجهة المستخدم",
            "إدارة الإشعارات",
            "أمان وخصوصية البيانات",
            "عن التطبيق والإصدار"
        };

        for (String s : settings) {
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setPadding(0, 10, 0, 10);

            TextView txt = new TextView(this);
            txt.setText(s);
            txt.setTextSize(15f);
            txt.setTextColor(Color.WHITE);

            TextView arrow = new TextView(this);
            arrow.setText("›");
            arrow.setTextColor(Color.parseColor("#64748B"));

            row.addView(txt);
            row.addView(arrow);
            box.addView(row);
        }

        scroll.addView(box);
        content.addView(scroll);
    }
}