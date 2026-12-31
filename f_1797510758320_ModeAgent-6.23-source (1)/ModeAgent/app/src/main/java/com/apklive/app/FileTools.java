package com.apklive.app;

import android.content.Context;
import android.content.Intent;

import java.io.File;
import java.util.HashMap;
import java.util.Locale;

/**
 * أدوات الملفات الداخلية.
 * بتصنّف الملف (نص / PDF / صورة / APK) وبتقرّر هل ينفتح بأداة جوه التطبيق
 * ولا لازم يتفتح برا — من غير أي مكتبة خارجية.
 */
public final class FileTools {

    public static final int K_UNKNOWN = 0;
    public static final int K_APK = 1;
    public static final int K_TEXT = 2;
    public static final int K_PDF = 3;
    public static final int K_IMAGE = 4;
    public static final int K_AUDIO = 5;
    public static final int K_VIDEO = 6;
    public static final int K_ARCHIVE = 7;
    public static final int K_HTML = 8;      // صفحة ويب — ليها مشغّل خاص

    private static final HashMap<String, Boolean> TEXT_EXT = new HashMap<>();

    static {
        String[] t = {"txt", "md", "markdown", "json", "xml", "yaml", "yml", "ini", "cfg",
                "conf", "properties", "gradle", "java", "kt", "kts", "js", "jsx", "ts", "tsx",
                "html", "htm", "css", "scss", "py", "rb", "go", "rs", "c", "h", "cpp", "hpp",
                "cs", "php", "sh", "bash", "zsh", "sql", "log", "csv", "tsv", "env", "pro",
                "lua", "dart", "swift", "toml", "lock", "diff", "patch", "srt", "vtt", "svg",
                "bat", "ps1", "tex", "r", "m", "mm", "gitignore", "editorconfig"};
        for (String e : t) TEXT_EXT.put(e, true);
    }

    private FileTools() { }

    /** امتداد الملف بحروف صغيرة (من غير نقطة). */
    public static String ext(String name) {
        if (name == null) return "";
        int i = name.lastIndexOf('.');
        if (i < 0 || i == name.length() - 1) return "";
        return name.substring(i + 1).toLowerCase(Locale.US);
    }

    /** نوع الملف. */
    public static int kind(String name) {
        String e = ext(name);
        if (e.isEmpty()) return K_UNKNOWN;
        if (e.equals("apk")) return K_APK;
        if (e.equals("pdf")) return K_PDF;
        if (e.equals("png") || e.equals("jpg") || e.equals("jpeg") || e.equals("webp")
                || e.equals("gif") || e.equals("bmp")) return K_IMAGE;
        if (e.equals("mp3") || e.equals("wav") || e.equals("ogg") || e.equals("m4a")
                || e.equals("aac") || e.equals("flac")) return K_AUDIO;
        if (e.equals("mp4") || e.equals("mkv") || e.equals("avi") || e.equals("mov")
                || e.equals("webm") || e.equals("3gp")) return K_VIDEO;
        if (e.equals("zip") || e.equals("rar") || e.equals("7z") || e.equals("tar")
                || e.equals("gz") || e.equals("tgz") || e.equals("aab")) return K_ARCHIVE;
        // ===== HTML صفحة ويب — مش نص عادي (المفروض تفتح في المشغّل) =====
        if (e.equals("html") || e.equals("htm") || e.equals("xhtml")) return K_HTML;
        if (TEXT_EXT.containsKey(e)) return K_TEXT;
        return K_UNKNOWN;
    }

    public static boolean isText(String name) { return kind(name) == K_TEXT; }

    /** نوع MIME تقريبي (للمشاركة والفتح الخارجي). */
    public static String mime(String name) {
        String e = ext(name);
        if (e.equals("apk")) return "application/vnd.android.package-archive";
        if (e.isEmpty() && name != null) {
            String low = name.toLowerCase(Locale.US);
            if (low.endsWith(".apk")) return "application/vnd.android.package-archive";
        }
        if (e.equals("pdf")) return "application/pdf";
        if (e.equals("png")) return "image/png";
        if (e.equals("jpg") || e.equals("jpeg")) return "image/jpeg";
        if (e.equals("webp")) return "image/webp";
        if (e.equals("gif")) return "image/gif";
        if (e.equals("json")) return "application/json";
        if (e.equals("html") || e.equals("htm") || e.equals("xhtml")) return "text/html";
        if (e.equals("zip")) return "application/zip";
        if (e.equals("mp4")) return "video/mp4";
        if (e.equals("mp3")) return "audio/mpeg";
        if (kind(name) == K_TEXT) return "text/plain";
        return "application/octet-stream";
    }

    /** في أداة جوه التطبيق تقدر تفتح الملف ده؟ */
    public static boolean canOpenInside(String name) {
        int k = kind(name);
        return k == K_APK || k == K_TEXT || k == K_PDF || k == K_IMAGE || k == K_HTML || k == K_ARCHIVE;
    }

    /** نفس الكلام، بس بنفحص محتوى الملف كمان (APK بامتداد غريب مثلاً). */
    public static boolean canOpenInside(File f, String name) {
        if (canOpenInside(name)) return true;
        try {
            return kind(name) == K_UNKNOWN && looksLikeApk(f);
        } catch (Throwable t) { return false; }
    }

    /**
     * هل الملف APK فعلًا؟ بننقرا أول 4 بايت (توقيع ZIP: PK\x03\x04).
     * ده بيسلّمنا من الملفات اللي اسمها APK بس ومحتواها صفحة خطأ.
     */
    public static boolean looksLikeApk(File f) {
        return looksLikeZip(f);
    }

    /** هل الملف يبدأ بتوقيع ZIP؟ */
    public static boolean looksLikeZip(File f) {
        try {
            if (f == null || !f.exists() || f.length() < 4) return false;
            java.io.FileInputStream in = new java.io.FileInputStream(f);
            try {
                byte[] h = new byte[4];
                int n = in.read(h);
                return n == 4 && h[0] == 'P' && h[1] == 'K' && h[2] == 3 && h[3] == 4;
            } finally { try { in.close(); } catch (Throwable ignored) {} }
        } catch (Throwable t) { return false; }
    }

    /** اسم الزر المناسب حسب نوع الملف. */
    public static String openLabel(String name) {
        switch (kind(name)) {
            case K_APK: return "تثبيت";
            case K_TEXT: return "تحرير";
            case K_PDF: return "PDF";
            case K_IMAGE: return "معاينة";
            case K_HTML: return "مشغّل";
            default: return "فتح";
        }
    }

    /**
     * يفتح الملف بالأداة الداخلية (محرر نص / PDF / صورة / مثبت).
     * بيرجع false لو مفيش أداة داخلية مناسبة للنوع ده.
     */
    public static boolean openInside(Context c, File f, String name) {
        if (c == null || f == null || !f.exists()) return false;
        int k = kind(name);
        // الامتداد مش واضح → نفحص المحتوى (ملف APK باسم غريب)
        if (k == K_UNKNOWN && looksLikeApk(f)) k = K_APK;
        Intent i;
        switch (k) {
            case K_APK: i = new Intent(c, ApkInstallerActivity.class); break;
            case K_TEXT: i = new Intent(c, TextEditorActivity.class); break;
            case K_PDF: i = new Intent(c, PdfViewerActivity.class); break;
            case K_IMAGE: i = new Intent(c, ImageViewerActivity.class); break;
            case K_HTML: i = new Intent(c, HtmlViewerActivity.class); break;
            case K_ARCHIVE: i = new Intent(c, ArchiveViewerActivity.class); break;
            default: return false;
        }
        i.putExtra("path", f.getAbsolutePath());
        i.putExtra("name", name);
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        try {
            c.startActivity(i);
            return true;
        } catch (Throwable t) {
            return false;
        }
    }

    /**
     * يفتح أي ملف في محرر النص — حتى الـ APK والصور والأرشيف.
     * (المحرر بيعرض الملف الثنائي كنص مع تنبيه، عشان تقدر تفحصه أو تعدّله.)
     */
    public static boolean openInEditor(Context c, File f, String name) {
        if (c == null || f == null || !f.exists()) return false;
        try {
            Intent i = new Intent(c, TextEditorActivity.class);
            i.putExtra("path", f.getAbsolutePath());
            i.putExtra("name", name == null ? f.getName() : name);
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            c.startActivity(i);
            return true;
        } catch (Throwable t) {
            return false;
        }
    }

    /** بيخزّن نسخة من الملف ويجيب رابط content:// للمشاركة أو الفتح الخارجي. */
    public static android.net.Uri serve(Context c, File f) {
        java.io.FileInputStream in = null;
        java.io.FileOutputStream fo = null;
        try {
            File dir = ApkProvider.dir(c);
            File out = new File(dir, "f_" + System.currentTimeMillis() + "_" + f.getName());
            in = new java.io.FileInputStream(f);
            fo = new java.io.FileOutputStream(out);
            byte[] buf = new byte[32768];
            int n;
            while ((n = in.read(buf)) > 0) fo.write(buf, 0, n);
            fo.flush();
            return android.net.Uri.parse("content://" + ApkProvider.AUTHORITY + "/" + out.getName());
        } catch (Throwable t) {
            return null;
        } finally {
            try { if (fo != null) fo.close(); } catch (Throwable ignored) { }
            try { if (in != null) in.close(); } catch (Throwable ignored) { }
        }
    }

    /** حجم الملف كنص مقروء. */
    public static String human(long n) {
        if (n < 1024) return n + " B";
        if (n < 1048576) return String.format(Locale.US, "%.1f KB", n / 1024.0);
        if (n < 1073741824L) return String.format(Locale.US, "%.1f MB", n / 1048576.0);
        return String.format(Locale.US, "%.2f GB", n / 1073741824.0);
    }
}
