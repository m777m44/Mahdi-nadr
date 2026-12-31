package com.apklive.app;

import android.animation.ValueAnimator;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.RadialGradient;
import android.graphics.Rect;
import android.graphics.Shader;
import android.graphics.drawable.Drawable;
import android.view.animation.LinearInterpolator;

/**
 * خلفية متحركة فاخرة — تدرّج ألوان يدور ببطء + توهّجان دافئان بيتنقلوا.
 * كل الألوان بتيجي من الثيم (منفصلين من الشاشة) — مفيش أي لون ثابت هنا،
 * و مفيش WebView ولا أي مكتبة خارجية: ValueAnimator + Canvas بس.
 */
public class AurumBg extends Drawable {

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final int c1, c2, c3, c4;     // ألوان التدرّج
    private final int glow1, glow2;       // ألوان التوهّج
    private float phase = 0f;
    private boolean running = false;
    private final ValueAnimator anim;

    public AurumBg(int c1, int c2, int c3, int c4, int glow1, int glow2) {
        this.c1 = c1;
        this.c2 = c2;
        this.c3 = c3;
        this.c4 = c4;
        this.glow1 = glow1;
        this.glow2 = glow2;
        anim = ValueAnimator.ofFloat(0f, 1f);
        anim.setDuration(22000);
        anim.setRepeatCount(ValueAnimator.INFINITE);
        anim.setInterpolator(new LinearInterpolator());
        anim.addUpdateListener(a -> {
            phase = (float) a.getAnimatedValue();
            invalidateSelf();
        });
    }

    /** لون بشفافية — من غير أي ثابت لون في الكود. */
    private static int withAlpha(int color, int alpha) {
        try {
            return (color & 0x00FFFFFF) | ((alpha & 0xFF) << 24);
        } catch (Throwable t) {
            return color;
        }
    }

    /** تشغيل الحركة. */
    public void start() {
        if (running) return;
        running = true;
        try { anim.start(); } catch (Throwable ignored) { }
    }

    /** إيقاف الحركة (لما الشاشة تختفي). */
    public void stop() {
        if (!running) return;
        running = false;
        try { anim.cancel(); } catch (Throwable ignored) { }
    }

    @Override
    public void draw(Canvas canvas) {
        try {
            Rect b = getBounds();
            int w = b.width(), h = b.height();
            if (w <= 0 || h <= 0) return;
            float cx = w / 2f, cy = h / 2f;
            float len = Math.max(w, h);
            double rad = Math.toRadians(phase * 360f);
            float dx = (float) Math.cos(rad);
            float dy = (float) Math.sin(rad);

            // ===== تدرّج خطّي يدور ببطء =====
            LinearGradient lg = new LinearGradient(
                    cx - dx * len * 0.65f, cy - dy * len * 0.65f,
                    cx + dx * len * 0.65f, cy + dy * len * 0.65f,
                    new int[]{c1, c2, c3, c4},
                    new float[]{0f, 0.36f, 0.72f, 1f},
                    Shader.TileMode.MIRROR);
            paint.setShader(lg);
            canvas.drawRect(b, paint);

            // ===== توهّج ذهبي بيتنقل =====
            float gx = cx + (float) Math.cos(rad * 1.3f) * w * 0.30f;
            float gy = cy + (float) Math.sin(rad * 1.7f) * h * 0.28f;
            paint.setShader(new RadialGradient(gx, gy, len * 0.55f,
                    new int[]{withAlpha(glow1, 0x4D), withAlpha(glow1, 0x00)},
                    new float[]{0f, 1f}, Shader.TileMode.CLAMP));
            canvas.drawRect(b, paint);

            // ===== توهّج نحاسي تاني =====
            float hx = cx - (float) Math.cos(rad * 1.1f) * w * 0.33f;
            float hy = cy - (float) Math.sin(rad * 0.9f) * h * 0.26f;
            paint.setShader(new RadialGradient(hx, hy, len * 0.5f,
                    new int[]{withAlpha(glow2, 0x3D), withAlpha(glow2, 0x00)},
                    new float[]{0f, 1f}, Shader.TileMode.CLAMP));
            canvas.drawRect(b, paint);

            paint.setShader(null);
        } catch (Throwable ignored) { }
    }

    @Override
    public void setAlpha(int alpha) { }

    @Override
    public void setColorFilter(android.graphics.ColorFilter cf) { }

    @Override
    public int getOpacity() { return PixelFormat.TRANSLUCENT; }
}
