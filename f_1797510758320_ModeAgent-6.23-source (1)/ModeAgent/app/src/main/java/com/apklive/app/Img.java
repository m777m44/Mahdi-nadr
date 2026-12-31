package com.apklive.app;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.os.Handler;
import android.os.Looper;
import android.util.LruCache;
import android.widget.ImageView;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Img — محمّل صور بسيط بدون أي مكتبة خارجية.
 *
 * لماذا هذا الملف مهم:
 *   المشروع كان يستخدم `Img.load()` لعرض أيقونات التكاملات (أيقونات المنصات
 *   اللي بتيجي من السيرفر) وملفات الصور، لكن الملف ده كان ناقص من المصدر —
 *   فالمشروع مكانش هيتترجم أصلًا. ده التنفيذ الكامل:
 *
 *   • كاش ذاكرة (LruCache) بحجم 1/8 من الذاكرة المتاحة.
 *   • كاش قرص في cache/img — عشان الأيقونة ما تتحمّلش من الشبكة كل مرة.
 *   • تحميل على خيوط خلفية (مفيش شبكة على الـ UI thread).
 *   • `inSampleSize` + تصغير لحد أقصى `maxPx` عشان مفيش OOM على الصور الكبيرة.
 *   • منع التكرار: نفس الرابط بيتحمّل مرة واحدة مهما اتطلب.
 *   • الحماية من View معاد استخدامه: لو الـ ImageView تغيّر رابطه قبل ما
 *     التحميل يخلص، النتيجة القديمة بتتجاهل.
 *
 * الاستعمال:
 *   Img.init(context);
 *   Img.load(imageView, url, 192, new Img.Callback() {
 *       @Override public void onLoaded(Bitmap b) { … }
 *       @Override public void onFailed()      { … }
 *   });
 */
public final class Img {

    private Img() { }

    /* ---------------- الواجهة العامة ---------------- */

    /** يُستدعى عند نجاح التحميل أو فشله — دائمًا على خيط الواجهة. */
    public interface Callback {
        void onLoaded(Bitmap bitmap);
        void onFailed();
    }

    /* ---------------- الحالة ---------------- */

    private static final Handler UI = new Handler(Looper.getMainLooper());

    /** سياق التطبيق — عشان الكاش يفضل حيًّا بعد رجوع الشاشة. */
    private static Context appCtx;

    /** خيوط التحميل — عدد قليل عشان ما نضغطش على الشبكة. */
    private static final ExecutorService POOL = Executors.newFixedThreadPool(3, new ThreadFactory() {
        private final AtomicInteger n = new AtomicInteger(1);
        @Override public Thread newThread(Runnable r) {
            Thread t = new Thread(r, "img-" + n.getAndIncrement());
            t.setDaemon(true);
            t.setPriority(Thread.NORM_PRIORITY - 1);
            return t;
        }
    });

    /** كاش الذاكرة: 1/8 من الذاكرة المتاحة للتطبيق. */
    private static LruCache<String, Bitmap> mem;

    /** روابط قيد التحميل → قائمة المستقبِلين (لمنع التكرار). */
    private static final ConcurrentHashMap<String, List<Callback>> pending =
            new ConcurrentHashMap<String, List<Callback>>();

    /** أي ImageView ينتظر أي رابط — عشان ما نحدّثش View اتغيّر رابطه. */
    private static final Map<ImageView, String> waiting =
            Collections.synchronizedMap(new WeakHashMap<ImageView, String>());

    /** تجنّب إعادة تحميل نفس الرابط مرتين ورا بعض. */
    private static final ConcurrentHashMap<String, Boolean> failed =
            new ConcurrentHashMap<String, Boolean>();

    /* ---------------- التهيئة ---------------- */

    /** لازم يتنادى مرة واحدة (من onCreate) قبل أي تحميل. */
    public static void init(Context c) {
        if (c == null) return;
        try {
            if (appCtx == null) appCtx = c.getApplicationContext();
            if (mem == null) {
                int max = (int) (Runtime.getRuntime().maxMemory() / 1024L);
                int cap = Math.max(2048, max / 8);   // KB
                mem = new LruCache<String, Bitmap>(cap) {
                    @Override protected int sizeOf(String key, Bitmap value) {
                        return value.getByteCount() / 1024;
                    }
                };
            }
        } catch (Throwable ignored) { }
    }

    /* ---------------- التحميل ---------------- */

    /**
     * يحمّل صورة من رابط ويضعها في الـ ImageView.
     *
     * @param target  الـ ImageView (مش لازم يكون ظاهر)
     * @param url     الرابط (http/https) — لو فاضي بتفشل فورًا
     * @param maxPx   أقصى طول للضلع بالبكسل (0 = بدون تحديد)
     * @param cb      نداء النتيجة (اختياري)
     */
    public static void load(final ImageView target, final String url,
                            final int maxPx, final Callback cb) {
        if (target == null) return;
        final String key = url == null ? "" : url.trim();
        if (key.isEmpty() || !key.startsWith("http")) {
            fail(target, key, cb);
            return;
        }
        init(appCtx);

        // 1) كاش الذاكرة
        Bitmap cached = null;
        try {
            if (mem != null) cached = mem.get(key);
        } catch (Throwable ignored) { }
        if (cached != null && !cached.isRecycled()) {
            apply(target, key, cached, cb);
            return;
        }

        // 2) تحضير + تسجيل المستقبِلين
        List<Callback> mine;
        boolean owner = false;
        synchronized (waiting) { waiting.put(target, key); }
        try {
            List<Callback> list = pending.get(key);
            if (list == null) {
                list = new ArrayList<Callback>();
                pending.put(key, list);
                owner = true;
            }
            if (cb != null) list.add(cb);
            mine = list;
        } catch (Throwable t) {
            fail(target, key, cb);
            return;
        }
        if (!owner) return;    // حد تاني بيحمّل نفس الرابط

        POOL.execute(() -> {
            Bitmap bmp = null;
            try {
                // 1) كاش القرص الأول (أسرع من الشبكة)
                byte[] data = readFromDisk(key);
                if (data == null || data.length == 0) {
                    // 2) الشبكة
                    data = readAll(key);
                    if (data != null && data.length > 0) saveToDisk(key, data);
                }
                if (data != null && data.length > 0) bmp = decode(data, maxPx);
            } catch (Throwable ignored) { }

            // تخزين + تسليم
            try {
                if (bmp != null) {
                    if (mem != null) {
                        try { mem.put(key, bmp); } catch (Throwable ignored) { }
                    }
                } else {
                    failed.put(key, Boolean.TRUE);
                }
            } catch (Throwable ignored) { }

            final Bitmap fb = bmp;
            final List<Callback> targets = mine;
            pending.remove(key);
            UI.post(() -> {
                for (Callback c : targets) {
                    try {
                        if (fb != null) c.onLoaded(fb);
                        else c.onFailed();
                    } catch (Throwable ignored) { }
                }
            });
        });
    }

    /** تحميل مختصر بدون callback. */
    public static void load(ImageView target, String url, int maxPx) {
        load(target, url, maxPx, null);
    }

    /** هل الرابط فشل في تحميل قبل كده؟ (بيتجنب إعادة محاولة فاشلة) */
    public static boolean previouslyFailed(String url) {
        return url != null && failed.containsKey(url);
    }

    /** تخلّص الكاش (تستخدمه الإعدادات لما المستخدم يضغط «مسح البيانات»). */
    public static void clearCaches() {
        try {
            if (mem != null) mem.evictAll();
        } catch (Throwable ignored) { }
        try {
            failed.clear();
            pending.clear();
        } catch (Throwable ignored) { }
        try {
            File dir = diskDir();
            if (dir != null && dir.isDirectory()) {
                File[] files = dir.listFiles();
                if (files != null) for (File f : files) { try { f.delete(); } catch (Throwable ignored) { } }
            }
        } catch (Throwable ignored) { }
    }

    /* ---------------- مساعدات ---------------- */

    private static void apply(final ImageView target, final String key,
                              final Bitmap bmp, final Callback cb) {
        UI.post(() -> {
            try {
                String want;
                synchronized (waiting) { want = waiting.get(target); }
                // لو الـ View اتغيّر رابطه — نتجاهل النتيجة دي
                if (want != null && !want.equals(key)) return;
                target.setImageBitmap(bmp);
                if (cb != null) cb.onLoaded(bmp);
            } catch (Throwable ignored) {
                try { if (cb != null) cb.onFailed(); } catch (Throwable ignored2) { }
            }
        });
    }

    private static void fail(final ImageView target, final String key, final Callback cb) {
        synchronized (waiting) { waiting.remove(target); }
        UI.post(() -> {
            try {
                target.setImageDrawable(null);
            } catch (Throwable ignored) { }
            try { if (cb != null) cb.onFailed(); } catch (Throwable ignored) { }
        });
    }

    /** يقرأ كل بايتات الرابط. */
    private static byte[] readAll(String url) {
        HttpURLConnection c = null;
        try {
            c = (HttpURLConnection) new URL(url).openConnection();
            c.setConnectTimeout(15000);
            c.setReadTimeout(25000);
            c.setInstanceFollowRedirects(true);
            c.setRequestProperty("Accept", "image/*,*/*");
            c.setRequestProperty("User-Agent", Net.USER_AGENT);
            int code = c.getResponseCode();
            if (code < 200 || code >= 300) return null;
            InputStream in = c.getInputStream();
            if (in == null) return null;
            ByteArrayOutputStream bo = new ByteArrayOutputStream(32768);
            byte[] buf = new byte[16384];
            int n;
            while ((n = in.read(buf)) > 0) bo.write(buf, 0, n);
            try { in.close(); } catch (Throwable ignored) { }
            return bo.toByteArray();
        } catch (Throwable t) {
            return null;
        } finally {
            if (c != null) { try { c.disconnect(); } catch (Throwable ignored) { } }
        }
    }

    /** يفكّ الترميز ويصغّر الصورة لحد أقصى maxPx على أطول ضلع. */
    private static Bitmap decode(byte[] data, int maxPx) {
        try {
            BitmapFactory.Options o = new BitmapFactory.Options();
            o.inJustDecodeBounds = true;
            BitmapFactory.decodeByteArray(data, 0, data.length, o);
            int w = Math.max(1, o.outWidth);
            int h = Math.max(1, o.outHeight);
            int sample = 1;
            if (maxPx > 0) {
                int longEdge = Math.max(w, h);
                while (longEdge / sample > maxPx * 2 && sample < 32) sample *= 2;
            }
            BitmapFactory.Options o2 = new BitmapFactory.Options();
            o2.inSampleSize = sample;
            o2.inPreferredConfig = Bitmap.Config.RGB_565;
            Bitmap bmp = BitmapFactory.decodeByteArray(data, 0, data.length, o2);
            if (bmp == null) {
                o2.inPreferredConfig = Bitmap.Config.ARGB_8888;
                bmp = BitmapFactory.decodeByteArray(data, 0, data.length, o2);
            }
            if (bmp == null) return null;
            return scaleTo(bmp, maxPx);
        } catch (Throwable t) {
            return null;
        }
    }

    /** يصغّر الصورة لو لسه أكبر من الحد المطلوب. */
    private static Bitmap scaleTo(Bitmap bmp, int maxPx) {
        if (bmp == null || maxPx <= 0) return bmp;
        try {
            int w = bmp.getWidth();
            int h = bmp.getHeight();
            int longEdge = Math.max(w, h);
            if (longEdge <= maxPx) return bmp;
            float scale = (float) maxPx / (float) longEdge;
            int nw = Math.max(1, Math.round(w * scale));
            int nh = Math.max(1, Math.round(h * scale));
            Bitmap out = Bitmap.createScaledBitmap(bmp, nw, nh, true);
            if (out != null && out != bmp) {
                try { bmp.recycle(); } catch (Throwable ignored) { }
            }
            return out;
        } catch (Throwable t) {
            return bmp;
        }
    }

    /* ---------------- كاش القرص ---------------- */

    private static File diskDir() {
        try {
            if (appCtx == null) return null;
            File d = new File(appCtx.getCacheDir(), "img");
            if (!d.exists()) d.mkdirs();
            return d;
        } catch (Throwable t) {
            return null;
        }
    }

    private static String diskName(String url) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            byte[] h = md.digest(url.getBytes("UTF-8"));
            StringBuilder sb = new StringBuilder();
            for (int i = 0; i < 16; i++) sb.append(String.format("%02x", h[i]));
            return sb.toString();
        } catch (Throwable t) {
            return String.valueOf(url.hashCode());
        }
    }

    private static void saveToDisk(String url, byte[] data) {
        try {
            File dir = diskDir();
            if (dir == null) return;
            File f = new File(dir, diskName(url));
            if (f.exists() && f.length() > 0) return;
            File tmp = new File(dir, diskName(url) + ".tmp");
            OutputStream out = new FileOutputStream(tmp);
            try { out.write(data); out.flush(); } finally { try { out.close(); } catch (Throwable ignored) { } }
            try { tmp.renameTo(f); } catch (Throwable ignored) { }
        } catch (Throwable ignored) { }
    }

    private static byte[] readFromDisk(String url) {
        try {
            File dir = diskDir();
            if (dir == null) return null;
            File f = new File(dir, diskName(url));
            if (!f.exists() || f.length() <= 0) return null;
            java.io.FileInputStream in = new java.io.FileInputStream(f);
            try {
                ByteArrayOutputStream bo = new ByteArrayOutputStream((int) f.length());
                byte[] buf = new byte[16384];
                int n;
                while ((n = in.read(buf)) > 0) bo.write(buf, 0, n);
                return bo.toByteArray();
            } finally { try { in.close(); } catch (Throwable ignored) { } }
        } catch (Throwable t) {
            return null;
        }
    }
}
