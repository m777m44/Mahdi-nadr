package com.apklive.app;

import android.app.Activity;
import android.graphics.Color;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.LayerDrawable;
import android.view.Gravity;

/**
 * خلفية التطبيق الزجاجية/النيونية — مبنية بالكود مش بالـ XML.
 *
 * ليه بالكود؟
 * لأن {@code android:gradientRadius} في الفريم ورك بيتقرا بـ
 * {@code TypedArray.getFloat()}، وأي قيمة dp بترجّع 0، فتبقى
 * {@code RadialGradient} بنصف قطر 0 → IllegalArgumentException على
 * أندرويد 7/8/9 (API 24-28). ولما الخلفية كانت windowBackground، الأندرويد
 * كان بيبلع الاستثناء في سكات → شاشة سودا من غير أي رسالة.
 *
 * هنا بنعمل الهالات بـ {@code GradientDrawable.setGradientRadius()} اللي
 * مفيش فيها مشكلة الأبعاد إطلاقًا — شغّال على كل الإصدارات.
 */
public final class AppBg {

    private AppBg() { }

    /** الخلفية: تدرّج عميق + هالة نيون فوق يمين + هالة نيون تحت شمال. */
    public static Drawable build(Activity a) {
        if (a == null) return null;
        try {
            int bg = UiKit.color(a, "cBg", Color.parseColor("#070A11"));
            int deep = UiKit.color(a, "cBgDeep", Color.parseColor("#04070D"));
            int soft = UiKit.color(a, "cNeonSoft", Color.parseColor("#2622D3EE"));
            int tint = UiKit.color(a, "cNeonTint", Color.parseColor("#2E2FD9A0"));

            GradientDrawable base = new GradientDrawable(
                    GradientDrawable.Orientation.TOP_BOTTOM, new int[]{bg, deep});
            base.setGradientType(GradientDrawable.LINEAR_GRADIENT);

            int s1 = Math.max(1, UiKit.dp(a, 340));
            GradientDrawable g1 = new GradientDrawable();
            g1.setShape(GradientDrawable.OVAL);
            g1.setSize(s1, s1);
            g1.setColors(new int[]{soft, Color.TRANSPARENT});
            g1.setGradientRadius(s1 / 2f);

            int s2 = Math.max(1, UiKit.dp(a, 300));
            GradientDrawable g2 = new GradientDrawable();
            g2.setShape(GradientDrawable.OVAL);
            g2.setSize(s2, s2);
            g2.setColors(new int[]{tint, Color.TRANSPARENT});
            g2.setGradientRadius(s2 / 2f);

            LayerDrawable layer = new LayerDrawable(new Drawable[]{base, g1, g2});
            layer.setLayerGravity(0, Gravity.FILL);
            layer.setLayerGravity(1, Gravity.TOP | Gravity.END);
            layer.setLayerGravity(2, Gravity.BOTTOM | Gravity.START);
            return layer;
        } catch (Throwable t) {
            // آخر خطة: الرسم الجاهز (الآمن دلوقتي)
            try {
                return a.getResources().getDrawable(R.drawable.bg_app);
            } catch (Throwable ignored) {
                return null;
            }
        }
    }
}
