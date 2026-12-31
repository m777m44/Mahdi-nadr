package com.apklive.app;

import android.app.Activity;
import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Color;

/** أدوات مشتركة للشاشات الداخلية: الثيم + الألوان + المسافات + الأزرار. */
public final class UiKit {

    private UiKit() { }

    /** يطبّق ثيم التطبيق المختار على أي شاشة داخلية. */
    public static void applyTheme(Activity a) {
        try {
            String t = "auto";
            try {
                SharedPreferences p = a.getSharedPreferences(MainActivity.PREF, Context.MODE_PRIVATE);
                t = p.getString("theme", "auto");
            } catch (Throwable ignored) {}
            if (t == null) t = "auto";
            if ("auto".equals(t)) {
                int h = java.util.Calendar.getInstance().get(java.util.Calendar.HOUR_OF_DAY);
                boolean day = h >= 7 && h < 19;
                try {
                    int mode = a.getResources().getConfiguration().uiMode
                            & android.content.res.Configuration.UI_MODE_NIGHT_MASK;
                    if (mode == android.content.res.Configuration.UI_MODE_NIGHT_NO) day = true;
                    else if (mode == android.content.res.Configuration.UI_MODE_NIGHT_YES) day = false;
                } catch (Throwable ignored) {}
                t = day ? "light" : "midnight";
            }
            int res;
            if ("light".equals(t)) res = R.style.AppTheme_Light;
            else if ("ocean".equals(t)) res = R.style.AppTheme_Ocean;
            else if ("forest".equals(t)) res = R.style.AppTheme_Forest;
            else if ("sunset".equals(t)) res = R.style.AppTheme_Sunset;
            else if ("violet".equals(t)) res = R.style.AppTheme_Violet;
            else if ("cyberpunk".equals(t)) res = R.style.AppTheme_Cyberpunk;
            else if ("ruby".equals(t)) res = R.style.AppTheme_Ruby;
            else if ("arctic".equals(t)) res = R.style.AppTheme_Arctic;
            else if ("advanced_glass".equals(t)) res = R.style.AppTheme_AdvancedGlass;
            else if ("aurora".equals(t)) res = R.style.AppTheme_Aurora;
            else if ("noir_gold".equals(t)) res = R.style.AppTheme_NoirGold;
            else if ("sakura".equals(t)) res = R.style.AppTheme_Sakura;
            else if ("cobalt".equals(t)) res = R.style.AppTheme_Cobalt;
            else if ("sandstone".equals(t)) res = R.style.AppTheme_Sandstone;
            else if ("aurum".equals(t)) res = R.style.AppTheme_Aurum;
            else if ("spectrum".equals(t)) res = R.style.AppTheme_Spectrum;
            else if ("prism".equals(t)) res = R.style.AppTheme_Prism;
            else res = R.style.AppTheme;
            a.setTheme(res);
            int bar = color(a, "cBg2", Color.parseColor("#0B1119"));
            a.getWindow().setStatusBarColor(bar);
            a.getWindow().setNavigationBarColor(bar);
        } catch (Throwable ignored) {}
    }

    /** لون من الثيم بالاسم (من غير كراش). */
    public static int color(Activity a, String attr, int fallback) {
        try {
            int id = a.getResources().getIdentifier(attr, "attr", a.getPackageName());
            if (id == 0) return fallback;
            android.util.TypedValue tv = new android.util.TypedValue();
            if (a.getTheme().resolveAttribute(id, tv, true)) {
                if (tv.type >= android.util.TypedValue.TYPE_FIRST_COLOR_INT
                        && tv.type <= android.util.TypedValue.TYPE_LAST_COLOR_INT)
                    return tv.data;
                return tv.resourceId != 0 ? a.getColor(tv.resourceId) : fallback;
            }
        } catch (Throwable ignored) {}
        return fallback;
    }

    public static int dp(Activity a, int n) {
        try {
            return Math.round(n * a.getResources().getDisplayMetrics().density);
        } catch (Throwable t) {
            return n;
        }
    }

    public static void toast(Activity a, String s) {
        try {
            android.widget.Toast.makeText(a, s, android.widget.Toast.LENGTH_SHORT).show();
        } catch (Throwable ignored) {}
    }

    /* =========================================================
       أزرار موحّدة — كل زر في التطبيق بيتعمل بنفس الطريقة.
       (قبل كده كل زر كان بيتعمل في مكانه: XML أو كود مكرر —
        والنتيجة إن الشكل كان بيختلف من مكان لمكان.)
       ========================================================= */

    public static final int BTN_PRIMARY = 0;   // أساسي (نيون)
    public static final int BTN_GHOST = 1;      // ثانوي (زجاجي)
    public static final int BTN_DANGER = 2;     // خطر (أحمر)

    /**
     * زر نصّي بنفس ستايل أزرار التطبيق — بدل أزرار أندرويد
     * الافتراضية (اللي شكلها بيلفت وسط التصميم كله).
     */
    public static android.widget.TextView btn(Activity a, String label, int kind) {
        try {
            android.widget.TextView t = new android.widget.TextView(a);
            t.setText(label == null ? "" : label);
            t.setTextSize(13f);
            t.setGravity(android.view.Gravity.CENTER);
            t.setMaxLines(1);
            t.setEllipsize(android.text.TextUtils.TruncateAt.END);
            t.setPadding(dp(a, 16), dp(a, 11), dp(a, 16), dp(a, 11));
            t.setTypeface(null, android.graphics.Typeface.BOLD);
            int bg, fg;
            if (kind == BTN_GHOST) {
                bg = R.drawable.bg_btn_ghost;
                fg = color(a, "cText", Color.parseColor("#EDF3FB"));
            } else if (kind == BTN_DANGER) {
                bg = R.drawable.bg_btn_danger;
                fg = color(a, "cOnDanger", Color.WHITE);
            } else {
                bg = R.drawable.bg_btn_primary;
                fg = color(a, "cOnBrand", Color.parseColor("#04120C"));
            }
            try { t.setBackgroundResource(bg); } catch (Throwable ignored) { }
            t.setTextColor(fg);
            return t;
        } catch (Throwable t) {
            // مينفعش نرجّع null — الزر لازم يبقى موجود عشان الكود اللي
            // بيستخدمه ما يبقاش فيه NPE.
            try {
                android.widget.TextView t2 = new android.widget.TextView(a);
                t2.setText(label == null ? "" : label);
                t2.setTextSize(13f);
                t2.setGravity(android.view.Gravity.CENTER);
                return t2;
            } catch (Throwable ignored) {
                return null;
            }
        }
    }

    /** زر أيقونة (إرسال / إيقاف) — نفس الخلفية والتلوين في كل مكان. */
    public static void styleIconBtn(Activity a, android.widget.ImageButton b, boolean danger) {
        try {
            if (a == null || b == null) return;
            if (danger) {
                b.setBackgroundResource(R.drawable.bg_btn_danger);
                b.setColorFilter(color(a, "cOnDanger", Color.WHITE),
                        android.graphics.PorterDuff.Mode.SRC_IN);
            } else {
                b.setBackgroundResource(R.drawable.bg_btn_send);
                b.setColorFilter(color(a, "cOnBrand", Color.parseColor("#04120C")),
                        android.graphics.PorterDuff.Mode.SRC_IN);
            }
        } catch (Throwable ignored) { }
    }
}
