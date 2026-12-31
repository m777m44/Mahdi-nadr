package com.apklive.app;

import org.json.JSONArray;
import org.json.JSONObject;

import android.content.Context;
import android.os.Build;
import android.content.SharedPreferences;

import java.io.File;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Api — كل التعامل مع السيرفر في مكان واحد.
 * (نسخة أصلية Native بديلة لطبقة الـ JS القديمة — صفر WebView)
 */
public class Api {

    public static final String DEFAULT_SERVER = "http://107.172.78.104";

    private final Context ctx;
    private final SharedPreferences prefs;

    public Api(Context c) {
        ctx = c.getApplicationContext();
        prefs = ctx.getSharedPreferences("mode", Context.MODE_PRIVATE);
    }

    /* ---------------- إعدادات ---------------- */
    public String server() {
        String s = prefs.getString("server", DEFAULT_SERVER);
        if (s == null || s.trim().isEmpty()) s = DEFAULT_SERVER;
        s = s.trim();
        if (!s.matches("^[a-zA-Z][a-zA-Z0-9+.-]*://.*")) s = "http://" + s;
        int hash = s.indexOf('#');
        if (hash >= 0) s = s.substring(0, hash);
        while (s.endsWith("/")) s = s.substring(0, s.length() - 1);
        return s;
    }

    public void setServer(String s) {
        String v = s == null ? DEFAULT_SERVER : s.trim();
        if (v.isEmpty()) v = DEFAULT_SERVER;
        prefs.edit().putString("server", v).apply();
    }

    public String jwt() { return prefs.getString("jwt", ""); }
    public String password() { return prefs.getString("password", ""); }
    public String email() { return prefs.getString("email", ""); }
    public String user() { return prefs.getString("user", ""); }
    public boolean loggedIn() {
        String j = jwt();
        return j != null && !j.isEmpty();
    }

    /**
     * بصمة الجهاز — عتادية أولًا (ثابتة للأبد حتى بعد مسح التطبيق).
     * بنسجّلها في prefs + ملف media عشان تفضل.
     */
    public String deviceId() {
        try {
            // 1) محفوظة (من ملف media أو prefs — بتفضل بعد uninstall)
            String stored = prefs.getString("deviceId", "");
            if (stored != null && stored.startsWith("dk_") && stored.length() >= 16) {
                return stored;
            }
            // 2) من ملف التخزين المشترك
            String fromFile = DeviceKey.read(ctx);
            if (fromFile != null && fromFile.startsWith("dk_") && fromFile.length() >= 16) {
                prefs.edit().putString("deviceId", fromFile).apply();
                return fromFile;
            }
            // 3) بصمة عتادية ثابتة (نفس القيمة على نفس الجهاز دايمًا)
            String hw = DeviceKey.hardwareFingerprint(ctx);
            if (hw != null && hw.startsWith("dk_")) {
                prefs.edit().putString("deviceId", hw).commit();
                DeviceKey.write(ctx, hw);
                return hw;
            }
        } catch (Throwable t) {
            android.util.Log.e("ModeAgent", "deviceId: " + t);
        }
        return "dk_fallback_0000000000";
    }

    private static String friendlyNetworkError(String raw) {
        String e = raw == null ? "" : raw.trim();
        String low = e.toLowerCase();
        if (low.contains("connectexception") || low.contains("failed to connect")
                || low.contains("connection refused"))
            return "تعذّر الاتصال بالسيرفر — تأكد أن العنوان والمنفذ مفتوحان على الإنترنت";
        if (low.contains("unknownhost") || low.contains("unable to resolve host"))
            return "عنوان السيرفر غير قابل للوصول — راجع عنوان الـ API";
        if (low.contains("timeout") || low.contains("timed out"))
            return "انتهت مهلة الاتصال بالسيرفر — جرّب شبكة أخرى أو أعد المحاولة";
        if (low.contains("ssl") || low.contains("certificate"))
            return "شهادة HTTPS للسيرفر غير صالحة لهذا العنوان";
        return e.isEmpty() ? "تعذّر الاتصال بالسيرفر" : e;
    }

    private Map<String, String> auth() {
        Map<String, String> h = new HashMap<>();
        String j = jwt();
        if (j != null && !j.isEmpty()) h.put("Authorization", "Bearer " + j);
        // بعض نسخ بوابة السيرفر تعتمد session token بدل JWT، خصوصًا للتكاملات.
        String session = prefs.getString("session", "");
        if (session != null && !session.trim().isEmpty())
            h.put("X-Session-Token", session.trim());
        return h;
    }

    /* ---------------- الحساب ---------------- */

    public static class LoginResult {
        public boolean ok;
        public boolean needPassword;
        public boolean ipLimit;
        public String error = "";
        public String user = "", email = "", jwt = "", password = "";
        public String deviceId = "";
        public boolean existing;
    }

    /** تسجيل/دخول بالباسورد — الباسورد إجباري. */
    public LoginResult login(String pw) {
        return register(null, null, pw);
    }

    /**
     * تسجيل حساب جديد بالإيميل (والاسم) — أو دخول عادي لو الإيميل فاضي.
     * السيرفر هو اللي بيقرر يقبل الإيميل ولا لأ؛ لو رفضه بنعرض سبب الرفض.
     */
    public LoginResult register(String email, String name, String pw) {
        LoginResult r = new LoginResult();
        pw = pw == null ? "" : pw.trim();
        email = (email == null) ? "" : email.trim();
        name = (name == null) ? "" : name.trim();
        if (!email.isEmpty() && !email.contains("@")) {
            r.error = "الإيميل مش مظبوط — اكتبه صح";
            return r;
        }
        if (pw.isEmpty()) {
            r.needPassword = true;
            r.error = "اكتب الباسورد بتاعك عشان تدخل";
            return r;
        }
        if (pw.length() < 4) {
            r.error = "الباسورد لازم يكون 4 حروف على الأقل";
            return r;
        }
        try {
            JSONObject body = new JSONObject();
            body.put("password", pw);
            if (!email.isEmpty()) body.put("email", email);
            if (!name.isEmpty()) body.put("name", name);
            body.put("device", deviceId());
            try {
                String full = DeviceKey.fullFingerprint(ctx);
                if (full != null && full.startsWith("dk_") && !full.equals(deviceId()))
                    body.put("device_full", full);
            } catch (Throwable ignored) {}
            Net.Resp resp = Net.post(server() + "/accounts/api/signup",
                    body.toString(), null, 180);
            JSONObject d = new JSONObject(resp.body.isEmpty() ? "{}" : resp.body);

            if (!d.optBoolean("ok") && "ip_limit".equals(d.optString("code"))) {
                // جرّب استعادة صريحة
                JSONObject b2 = new JSONObject();
                b2.put("password", pw);
                Net.Resp r2 = Net.post(server() + "/accounts/api/restore",
                        b2.toString(), null, 380);
                JSONObject d2 = new JSONObject(r2.body.isEmpty() ? "{}" : r2.body);
                if (d2.optBoolean("ok")) d = d2;
                else {
                    r.ipLimit = true;
                    r.error = d2.optString("error", "الشبكة دي وصلت حد الحسابات الجديدة");
                    return r;
                }
            }
            if (!d.optBoolean("ok")) {
                r.error = friendlyNetworkError(d.optString("error", "الحساب مش متاح"));
                return r;
            }
            JSONObject acc = d.optJSONObject("account");
            if (acc == null) acc = new JSONObject();
            String tok = acc.optString("jwt", "").trim();
            if (tok.isEmpty()) {
                r.error = "السيرفر رجّع حساب من غير توكن";
                return r;
            }
            prefs.edit()
                    .putString("jwt", tok)
                    .putString("session", acc.optString("session_token", ""))
                    .putString("email", acc.optString("email", ""))
                    .putString("user", acc.optString("user", ""))
                    .putString("password", pw)
                    .commit();
            r.ok = true;
            r.user = acc.optString("user", "");
            r.email = acc.optString("email", "");
            r.jwt = tok;
            r.password = pw;
            r.existing = d.optBoolean("existing", false);
        } catch (Exception e) {
            r.error = friendlyNetworkError(String.valueOf(e));
        }
        return r;
    }

    /** استعادة تلقائية ببصمة الجهاز. */
    public LoginResult restoreByDevice() {
        LoginResult r = new LoginResult();
        try {
            String dev = deviceId();
            r.deviceId = dev;
            android.util.Log.i("ModeAgent", "restore-device device=" + dev);
            JSONObject body = new JSONObject();
            body.put("device", dev);
            // نبعت البصمة الكاملة كمان (توافق مع نسخ 4.x اللي كانت بتحفظها)
            try {
                String full = DeviceKey.fullFingerprint(ctx);
                if (full != null && full.startsWith("dk_") && !full.equals(dev))
                    body.put("device_full", full);
            } catch (Throwable ignored) {}
            Net.Resp resp = Net.post(server() + "/accounts/api/restore-device",
                    body.toString(), null, 380);
            JSONObject d = new JSONObject(resp.body.isEmpty() ? "{}" : resp.body);
            if (!d.optBoolean("ok")) {
                r.error = d.optString("error", "الجهاز ده مش مربوط بأي حساب");
                return r;
            }
            JSONObject acc = d.optJSONObject("account");
            if (acc == null) acc = new JSONObject();
            String token = acc.optString("jwt", "").trim();
            if (token.isEmpty()) {
                r.error = "السيرفر أكد الاستعادة لكنه لم يُرجع رمز دخول صالحًا";
                return r;
            }
            String pw = acc.optString("password", "");
            prefs.edit()
                    .putString("jwt", token)
                    .putString("session", acc.optString("session_token", ""))
                    .putString("email", acc.optString("email", ""))
                    .putString("user", acc.optString("user", ""))
                    .putString("password", pw)
                    .commit();
            r.ok = true;
            r.user = acc.optString("user", "");
            r.email = acc.optString("email", "");
            r.jwt = token;
            r.password = pw;
        } catch (Exception e) {
            r.error = friendlyNetworkError(String.valueOf(e));
        }
        return r;
    }

    /** استعادة بالباسورد عبر الإيميل. */
    public LoginResult restoreAccount(String pw) {
        LoginResult r = new LoginResult();
        pw = pw == null ? "" : pw.trim();
        if (pw.isEmpty()) { r.needPassword = true; r.error = "اكتب الباسورد الأول"; return r; }
        try {
            JSONObject body = new JSONObject();
            body.put("password", pw);
            Net.Resp resp = Net.post(server() + "/accounts/api/restore",
                    body.toString(), null, 380);
            JSONObject d = new JSONObject(resp.body.isEmpty() ? "{}" : resp.body);
            if (!d.optBoolean("ok")) {
                r.error = friendlyNetworkError(d.optString("error", "الاستعادة فشلت"));
                return r;
            }
            JSONObject acc = d.optJSONObject("account");
            if (acc == null) acc = new JSONObject();
            String token = acc.optString("jwt", "").trim();
            if (token.isEmpty()) {
                r.error = "السيرفر أكد الاستعادة لكنه لم يُرجع رمز دخول صالحًا";
                return r;
            }
            prefs.edit()
                    .putString("jwt", token)
                    .putString("session", acc.optString("session_token", ""))
                    .putString("email", acc.optString("email", ""))
                    .putString("user", acc.optString("user", ""))
                    .putString("password", pw)
                    .commit();
            r.ok = true;
            r.user = acc.optString("user", "");
            r.email = acc.optString("email", "");
            r.jwt = token;
            r.password = pw;
        } catch (Exception e) {
            r.error = friendlyNetworkError(String.valueOf(e));
        }
        return r;
    }

    public void logout() {
        prefs.edit().remove("jwt").remove("session").remove("email").remove("user").apply();
    }

    /* ---------------- محادثات ---------------- */

    public static class Conv {
        public String id = "";
        public String title = "";
        public String snippet = "";
        public long created = 0, updated = 0;
        public boolean pinned = false;
        public int msgCount = 0;
        public boolean unread = false;
        public List<String> files = new ArrayList<>();
    }

    /** كل محادثات الحساب من السيرفر (بكل الصفحات). */
    public List<Conv> listConversations() {
        List<Conv> out = new ArrayList<>();
        String cursor = null;
        try {
            for (int page = 0; page < 20; page++) {
                String path = "/v1/conversations?limit=50";
                if (cursor != null && !cursor.isEmpty())
                    path += "&cursor=" + android.net.Uri.encode(cursor);
                JSONObject env = new JSONObject();
                env.put("service", "chat");
                env.put("method", "GET");
                env.put("path", path);
                Net.Resp resp = Net.post(server() + "/mode/api/call",
                        env.toString(), auth(), 90);
                JSONObject d = new JSONObject(resp.body.isEmpty() ? "{}" : resp.body);
                JSONObject data = d.optJSONObject("data");
                if (data == null) break;
                JSONArray arr = data.optJSONArray("data");
                if (arr == null) break;
                for (int i = 0; i < arr.length(); i++) {
                    JSONObject it = arr.optJSONObject(i);
                    if (it == null) continue;
                    Conv c = new Conv();
                    c.id = it.optString("id", "");
                    if (c.id.isEmpty()) continue;
                    c.title = it.optString("title", "");
                    c.pinned = it.optBoolean("pinned", false);
                    c.created = parseTs(it.optString("createdAt", ""));
                    c.updated = parseTs(it.optString("lastActiveAt", ""));
                    if (c.updated == 0) c.updated = c.created;
                    out.add(c);
                }
                boolean more = data.optBoolean("hasMore", false);
                cursor = data.optString("nextCursor", "");
                if (!more || cursor.isEmpty()) break;
            }
        } catch (Exception ignored) {}
        return out;
    }

    public String newConversation() {
        // بنبعت عنوان من الأول: بعض السيرفرات ما بتسجّلش المحادثة الفاضية،
        // فالمحادثة كانت تختفي من القائمة لحد أول رسالة.
        String id = createConversation("محادثة جديدة");
        if (id != null && !id.isEmpty()) return id;
        return createConversation(null);        // احتياطي: جسم فاضي زي الأول
    }

    private String createConversation(String title) {
        try {
            JSONObject env = new JSONObject();
            env.put("service", "chat");
            env.put("method", "POST");
            env.put("path", "/v1/conversations");
            JSONObject body = new JSONObject();
            if (title != null && !title.isEmpty()) {
                body.put("title", title);
                body.put("name", title);
            }
            env.put("body", body);
            Net.Resp resp = Net.post(server() + "/mode/api/call",
                    env.toString(), auth(), 90);
            JSONObject d = new JSONObject(resp.body.isEmpty() ? "{}" : resp.body);
            JSONObject data = d.optJSONObject("data");
            if (data == null) data = d;
            String id = data.optString("id", "");
            if (id.isEmpty()) id = data.optString("conversationId", "");
            return id;
        } catch (Exception e) {
            Diag.e("Api.newConversation", e);
            return "";
        }
    }

    /** رسائل محادثة (للاستعادة بعد إعادة التثبيت). */
    /** كاش قصير للقراءات المتكررة — يمنع نفس الطلب 3-4 مرات في ثانية واحدة. */
    private static final java.util.Map<String, Object[]> SHORT_CACHE =
            new java.util.concurrent.ConcurrentHashMap<>();

    private static Object[] cacheGet(String key, long ttlMs) {
        Object[] c = SHORT_CACHE.get(key);
        if (c == null) return null;
        if (System.currentTimeMillis() - ((Long) c[0]) > ttlMs) { SHORT_CACHE.remove(key); return null; }
        return c;
    }

    private static void cachePut(String key, Object val) {
        // سقف بسيط عشان الكاش ما يكبرش مع كثرة المحادثات
        if (SHORT_CACHE.size() > 200) SHORT_CACHE.clear();
        SHORT_CACHE.put(key, new Object[]{System.currentTimeMillis(), val});
    }

    public JSONArray conversationMessages(String cid) {
        String ck = "msgs:" + cid;
        Object[] hit = cacheGet(ck, 5000L);
        if (hit != null) return (JSONArray) hit[1];
        try {
            JSONObject env = new JSONObject();
            env.put("service", "chat");
            env.put("method", "GET");
            env.put("path", "/v1/conversations/" + cid + "/messages?limit=200");
            Net.Resp resp = Net.post(server() + "/mode/api/call",
                    env.toString(), auth(), 120);
            JSONObject d = new JSONObject(resp.body.isEmpty() ? "{}" : resp.body);
            JSONObject data = d.optJSONObject("data");
            if (data == null) return new JSONArray();
            JSONArray arr = data.optJSONArray("data");
            if (arr == null) arr = data.optJSONArray("messages");
            JSONArray outArr = arr == null ? new JSONArray() : arr;
            cachePut(ck, outArr);
            return outArr;
        } catch (Exception e) {
            return new JSONArray();
        }
    }



    /* ---------------- تنزيل مع نسبة تقدم ---------------- */

    public interface Progress { void onProgress(long done, long total); }

    /** ينسخ الملف لمجلد Downloads العام (يظهر في تطبيق الملفات). */
    public static String mimeOf(String name) {
        String n = name == null ? "" : name.toLowerCase();
        if (n.endsWith(".apk")) return "application/vnd.android.package-archive";
        if (n.endsWith(".zip")) return "application/zip";
        if (n.endsWith(".txt") || n.endsWith(".md") || n.endsWith(".log")) return "text/plain";
        if (n.endsWith(".json")) return "application/json";
        if (n.endsWith(".png")) return "image/png";
        if (n.endsWith(".jpg") || n.endsWith(".jpeg")) return "image/jpeg";
        if (n.endsWith(".pdf")) return "application/pdf";
        if (n.endsWith(".mp4")) return "video/mp4";
        if (n.endsWith(".mp3")) return "audio/mpeg";
        return "application/octet-stream";
    }

    public static String copyToDownloads(Context ctx, File src, String name) {
        try {
            String mime = mimeOf(name);
            if (Build.VERSION.SDK_INT >= 29) {
                android.content.ContentValues v = new android.content.ContentValues();
                v.put(android.provider.MediaStore.MediaColumns.DISPLAY_NAME, name);
                v.put(android.provider.MediaStore.MediaColumns.MIME_TYPE, mime);
                v.put(android.provider.MediaStore.MediaColumns.RELATIVE_PATH,
                        android.os.Environment.DIRECTORY_DOWNLOADS);
                android.net.Uri uri = ctx.getContentResolver()
                        .insert(android.provider.MediaStore.Downloads.EXTERNAL_CONTENT_URI, v);
                if (uri == null) return "";
                java.io.OutputStream os = ctx.getContentResolver().openOutputStream(uri);
                java.io.FileInputStream fis = new java.io.FileInputStream(src);
                byte[] b = new byte[32768];
                int n;
                while ((n = fis.read(b)) > 0) os.write(b, 0, n);
                fis.close();
                os.close();
                return android.os.Environment.DIRECTORY_DOWNLOADS + "/" + name;
            } else {
                File dir = android.os.Environment
                        .getExternalStoragePublicDirectory(android.os.Environment.DIRECTORY_DOWNLOADS);
                if (dir != null && (dir.exists() || dir.mkdirs())) {
                    File dst = new File(dir, name);
                    java.io.FileInputStream fis = new java.io.FileInputStream(src);
                    java.io.FileOutputStream fos = new java.io.FileOutputStream(dst);
                    byte[] b = new byte[32768];
                    int n;
                    while ((n = fis.read(b)) > 0) fos.write(b, 0, n);
                    fis.close();
                    fos.close();
                    return dst.getAbsolutePath();
                }
            }
        } catch (Throwable ignored) {}
        return "";
    }

    public static String fileUrl(String server, String cid, String aid) {
        return server + "/d/" + cid + "/" + aid;
    }

    /** ينزّل ملف لمجلد التطبيق ويرجّع الملف (أو null). */
    public File downloadWithProgress(String url, String name, Context ctx, Progress cb) {
        return downloadWithProgress(url, name, ctx, cb, null);
    }

    /**
     * ينزّل من رابط، ولو فشل يجرّب رابط بديل (زي رابط الـ CDN).
     *
     * على شبكة ضعيفة المحاولة الواحدة بتفشل كتير، فبقى فيه 5 محاولات
     * بفواصل متزايدة (0 · 1.2 · 3 · 6 · 10 ثانية) وكل محاولة بتجرّب
     * الرابط الأساسي والبديل. الملف ما بيُعتبر ناجحًا غير لو نزل حجمه > 0.
     */
    public File downloadWithProgress(String url, String name, Context ctx, Progress cb,
                                     String altUrl) {
        final long[] backoff = {0L, 1200L, 3000L, 6000L, 10000L};
        for (int i = 0; i < backoff.length; i++) {
            if (backoff[i] > 0) {
                try { Thread.sleep(backoff[i]); } catch (InterruptedException ignored) { }
            }
            File f = tryDownload(url, name, ctx, cb);
            if (f == null && altUrl != null && !altUrl.isEmpty() && !altUrl.equals(url))
                f = tryDownload(altUrl, name, ctx, cb);
            if (f != null && f.exists() && f.length() > 0) return f;
        }
        return null;
    }

    /** تنزيل واحد — بيتأكد إنه ملف حقيقي مش صفحة خطأ. */
    private File tryDownload(String url, String name, Context ctx, Progress cb) {
        java.net.HttpURLConnection c = null;
        try {
            // اسم الملف من السيرفر — ننقّيه عشان ما يقدرش يخرج من المجلد
            String safe = new File(name == null ? "" : name).getName();
            if (safe.isEmpty()) safe = "file";
            boolean apkName = safe.toLowerCase().endsWith(".apk");
            String folder = apkName ? "apk" : "downloads";
            File dir = ctx.getExternalFilesDir(folder);
            // مش الكاش — الكاش بيتمسح من النظام في أي وقت و.APK ممكن يضيع قبل التثبيت
            if (dir == null) dir = new File(ctx.getFilesDir(), folder);
            dir.mkdirs();
            File out = new File(dir, safe);
            if (out.exists() && out.length() > 0) return out;   // موجود بالفعل
            // ملف جزئي من محاولة سابقة → نكمّل من عنده (استكمال) بدل ما نبدأ من الصفر
            File part = new File(dir, safe + ".part");
            long have = part.exists() ? part.length() : 0;

            c = (java.net.HttpURLConnection) new java.net.URL(url).openConnection();
            c.setConnectTimeout(30000);
            c.setReadTimeout(120000);
            c.setRequestProperty("User-Agent", Net.USER_AGENT);
            // نفس التوثيق بتاع باقي النداءات — بعض المسارات بترفض بدونه
            try {
                String j = jwt();
                if (j != null && !j.isEmpty()) c.setRequestProperty("Authorization", "Bearer " + j);
            } catch (Throwable ignored) {}
            c.setInstanceFollowRedirects(true);
            // ===== استكمال التحميل =====
            // على شبكة ضعيفة التحميل الكبير بيتقطع؛ بنكمّل من آخر بايت وصلنا له
            // بدل ما نبدأ من أول الملف كل مرة.
            if (have > 0) c.setRequestProperty("Range", "bytes=" + have + "-");
            int code = c.getResponseCode();
            if (code == 416) {                       // الملف الجزئي مكتمل
                if (part.renameTo(out)) return out;
                try { part.delete(); } catch (Throwable ignored) {}
                return null;
            }
            boolean resumed = (code == 206);
            if (have > 0 && !resumed) {              // السيرفر رفض الاستكمال → من الأول
                try { part.delete(); } catch (Throwable ignored) {}
                have = 0;
            }
            if (code < 200 || code >= 300) return null;
            String ctype = c.getContentType() == null ? "" : c.getContentType().toLowerCase();
            String disp = c.getHeaderField("Content-Disposition");
            disp = disp == null ? "" : disp.toLowerCase();
            long total = c.getContentLength();
            if (resumed && total > 0) total += have;    // الحجم الكلي بعد الاستكمال
            java.io.InputStream in = c.getInputStream();
            java.io.FileOutputStream fo = new java.io.FileOutputStream(part, resumed && have > 0);
            byte[] buf = new byte[32768];
            long done = have;
            int n;
            int lastPct = -1;
            java.io.ByteArrayOutputStream head = new java.io.ByteArrayOutputStream();
            try {
                while ((n = in.read(buf)) > 0) {
                    fo.write(buf, 0, n);
                    done += n;
                    if (head.size() < 1024) head.write(buf, 0, Math.min(n, 1024 - head.size()));
                    if (cb != null) {
                        int pct = total > 0 ? (int) (done * 100 / total) : -1;
                        if (pct != lastPct) { lastPct = pct; cb.onProgress(done, total); }
                    }
                }
                fo.flush();
            } finally {
                // لازم نقفل مهما حصل — الستريم المفتوح كان بيتراكم مع كل محاولة فاشلة
                try { fo.close(); } catch (Throwable ignored) { }
                try { in.close(); } catch (Throwable ignored) { }
            }
            if (total > 0 && part.length() < total) {
                // ناقص — نسيب الجزئي للمحاولة الجاية ونرجّع فشل
                return null;
            }
            if (out.exists()) out.delete();
            if (!part.renameTo(out)) return null;
            // صفحة خطأ أو تسجيل دخول بدل الملف؟
            String h = head.toString("UTF-8").trim().toLowerCase();
            boolean looksHtml = h.startsWith("<!doctype html") || h.startsWith("<html")
                    || h.startsWith("{") || h.startsWith("[") || h.startsWith("<?xml");
            if (looksHtml && !disp.contains("filename") && !disp.contains("attachment")) {
                try { out.delete(); } catch (Throwable ignored) {}
                try { part.delete(); } catch (Throwable ignored) {}
                return null;
            }
            // لو ده APK لازم يكون ZIP فعلًا (PK\x03\x04) — غير كده ده رد سيرفر مش ملف
            if (apkName && !FileTools.looksLikeZip(out)) {
                try { out.delete(); } catch (Throwable ignored) {}
                return null;
            }
            if (out.exists() && out.length() > 0) {
                // التخزين داخلي داخل مساحة التطبيق فقط؛ الفتح/المعاينة/التثبيت
                // يتم مباشرة من الملف من غير نسخ تلقائي إلى Downloads.
                return out;
            }
            return null;
        } catch (Exception e) {
            Diag.e("Api.download", e);
            return null;
        } finally {
            if (c != null) try { c.disconnect(); } catch (Exception ignored) {}
        }
    }


    /** يرجّع artifactId لملف بالاسم داخل محادثة (أو ""). */
    /** قائمة ملفات المحادثة من السيرفر (mode endpoint الصحيح). */
    /** ملف من السيرفر — مع روابط التحميل اللي السيرفر بيديها. */
    public static class FileInfo {
        public String cid = "";
        public String name = "";
        public String aid = "";
        public long size = 0;
        public String mime = "";
        public String url = "";        // رابط التحميل المباشر
        public String directUrl = "";  // رابط فيه إعادة توجيه للـ CDN
        public String fullUrl = "";    // رابط mode/files
    }

    /** كل ملفات المحادثة من السيرفر (الاسم + الحجم + روابط التحميل). */
    public List<FileInfo> fileInfos(String cid) {
        List<FileInfo> out = new ArrayList<>();
        if (cid == null || cid.isEmpty()) return out;
        try {
            JSONObject body = new JSONObject();
            body.put("conversation_id", cid);
            Net.Resp r = Net.post(server() + "/mode/api/files/list",
                    body.toString(), auth(), 60);
            JSONObject d = new JSONObject(r.body.isEmpty() ? "{}" : r.body);
            JSONArray arr = d.optJSONArray("files");
            if (arr == null) {
                JSONObject data = d.optJSONObject("data");
                if (data != null) arr = data.optJSONArray("files");
            }
            if (arr == null) return out;
            for (int i = 0; i < arr.length(); i++) {
                JSONObject o = arr.optJSONObject(i);
                if (o == null) continue;
                FileInfo f = new FileInfo();
                f.cid = cid;
                f.name = pick(o, "filename", "name");
                f.aid = pick(o, "artifactId", "id");
                f.size = o.optLong("sizeBytes", 0);
                f.mime = pick(o, "mimeType", "mime");
                f.url = pick(o, "download_url", "downloadUrl");
                f.directUrl = pick(o, "direct_link", "directLink");
                f.fullUrl = pick(o, "download_url_full", "downloadUrlFull");
                if (f.url.startsWith("/")) f.url = server() + f.url;
                if (f.directUrl.startsWith("/")) f.directUrl = server() + f.directUrl;
                if (f.fullUrl.startsWith("/")) f.fullUrl = server() + f.fullUrl;
                if (f.name.isEmpty()) continue;
                out.add(f);
            }
        } catch (Exception ignored) {}
        return out;
    }

    public JSONArray files(String cid) {
        try {
            JSONObject body = new JSONObject();
            body.put("conversation_id", cid);
            Net.Resp r = Net.post(server() + "/mode/api/files/list",
                    body.toString(), auth(), 60);
            JSONObject d = new JSONObject(r.body.isEmpty() ? "{}" : r.body);
            JSONArray arr = d.optJSONArray("files");
            if (arr == null) {
                JSONObject data = d.optJSONObject("data");
                if (data != null) arr = data.optJSONArray("files");
            }
            return arr == null ? new JSONArray() : arr;
        } catch (Exception e) { return new JSONArray(); }
    }

    /** يرجّع artifactId لملف بالاسم داخل محادثة (أو ""). */
    public String fileId(String cid, String name) {
        try {
            JSONArray arr = files(cid);
            for (int i = 0; i < arr.length(); i++) {
                JSONObject o = arr.optJSONObject(i);
                if (o == null) continue;
                String fn = o.optString("filename", o.optString("name", ""));
                if (name.equals(fn))
                    return o.optString("artifactId", o.optString("id", ""));
            }
            // مطابقة جزئية (لو الاسم اتغيّر شوية)
            for (int i = 0; i < arr.length(); i++) {
                JSONObject o = arr.optJSONObject(i);
                if (o == null) continue;
                String fn = o.optString("filename", o.optString("name", ""));
                if (!fn.isEmpty() && (fn.contains(name) || name.contains(fn)))
                    return o.optString("artifactId", o.optString("id", ""));
            }
        } catch (Exception ignored) {}
        return "";
    }

    /* ---------------- متابعة رد شغال (بدون SSE) ---------------- */

    /** معرّف الرد النشط في المحادثة (أو "" لو مفيش). */
    public String activeResponseId(String cid) {
        if (cid == null || cid.isEmpty()) return "";
        String ck = "rid:" + cid;
        Object[] hit = cacheGet(ck, 5000L);
        if (hit != null) return (String) hit[1];
        try {
            JSONObject env = new JSONObject();
            env.put("service", "chat");
            env.put("method", "GET");
            env.put("path", "/v1/conversations/" + cid);
            Net.Resp r = Net.post(server() + "/mode/api/call",
                    env.toString(), auth(), 45);
            JSONObject d = new JSONObject(r.body.isEmpty() ? "{}" : r.body);
            JSONObject data = d.optJSONObject("data");
            if (data == null) data = d;
            String rid = data.optString("activeResponseId", "");
            if (rid.isEmpty()) rid = data.optString("active_response_id", "");
            cachePut(ck, rid);
            return rid;
        } catch (Exception e) { return ""; }
    }

    /** حالة رد معيّن + الأجزاء (reasoning / text / dynamic-tool …). */
    public JSONObject response(String cid, String rid) {
        try {
            JSONObject env = new JSONObject();
            env.put("service", "chat");
            env.put("method", "GET");
            env.put("path", "/v1/conversations/" + cid + "/responses/" + rid);
            Net.Resp r = Net.post(server() + "/mode/api/call", env.toString(), auth(), 60);
            JSONObject d = new JSONObject(r.body.isEmpty() ? "{}" : r.body);
            JSONObject data = d.optJSONObject("data");
            return data == null ? d : data;
        } catch (Exception e) { return null; }
    }

    /** أجزاء آخر رسالة assistant داخل رد. */
    public static JSONArray assistantParts(JSONObject resp) {
        JSONArray out = new JSONArray();
        if (resp == null) return out;
        JSONArray direct = resp.optJSONArray("parts");
        if (direct != null) return direct;
        JSONArray outArr = resp.optJSONArray("output");
        if (outArr == null) return out;
        for (int i = 0; i < outArr.length(); i++) {
            JSONObject blk = outArr.optJSONObject(i);
            if (blk == null) continue;
            if (!"assistant".equals(blk.optString("role"))) continue;
            JSONArray ps = blk.optJSONArray("parts");
            if (ps != null) out = ps;
        }
        return out;
    }

    /* ---------------- استفتاء الوكيل (clarify) ---------------- */

    /**
     * يبعت إجابة/تخطي لاستفتاء الوكيل.
     *
     * السيرفر بيرجّع فورًا (fire-and-forget) لأن الوكيل بيكمّل الشغل في
     * الخلفية — ممكن ياخد دقايق (بناء تطبيق). التطبيق بعد كده بيستأنف
     * الاستماع للمحادثة عبر resumeListen().
     *
     * @param cid     المحادثة
     * @param rid     requestId من حدث data-clarify-request
     * @param action  answer | decline | cancel
     * @param answers {questionId: {choiceId|choiceIds|text}} — null للتخطي
     */
    public boolean clarify(String cid, String rid, String action, JSONObject answers) {
        try {
            JSONObject body = new JSONObject();
            body.put("requestId", rid);
            body.put("action", action == null || action.isEmpty() ? "answer" : action);
            if (answers != null) body.put("answers", answers);

            JSONObject env = new JSONObject();
            env.put("service", "chat");
            env.put("method", "POST");
            env.put("path", "/v1/conversations/" + cid + "/clarify");
            env.put("body", body);

            Net.Resp resp = Net.post(server() + "/mode/api/call",
                    env.toString(), auth(), 90);
            if (resp.code < 200 || resp.code >= 300) return false;
            // السيرفر بيرجّع {"ok":true,"accepted":true,...}
            try {
                JSONObject d = new JSONObject(resp.body.isEmpty() ? "{}" : resp.body);
                if (d.has("ok") && !d.optBoolean("ok", true)) return false;
                if (d.has("error")) return false;
            } catch (Exception ignored) {}
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    /* ---------------- الرسائل ---------------- */

    /** يرسل رسالة نصية ويرجّع ردّ البث (SSE) للقراءة. */
    public Net.Stream sendStream(String cid, String text) throws Exception {
        return sendStream(cid, text, true);
    }

    /**
     * يرسل رسالة — و withPrompt=false يعني من غير ما نضيف برومبت الوكيل.
     * بنستخدمها لما السيرفر يرفض الطلب بسبب حجم البرومبت: بنعيد الإرسال
     * من غيره عشان المستخدم مايقعدش مستني ردّ مش هيوصل.
     */
    public Net.Stream sendStream(String cid, String text, boolean withPrompt) throws Exception {
        JSONObject msg = new JSONObject();
        msg.put("id", UUID.randomUUID().toString());
        msg.put("role", "user");
        JSONArray parts = new JSONArray();
        parts.put(new JSONObject().put("type", "text")
                // البرومبتات اتشالت: الرسالة بتتبعت زي ما المستخدم كتبها
                .put("text", text));
        msg.put("parts", parts);

        JSONObject body = new JSONObject();
        body.put("id", cid);
        body.put("message", msg);

        JSONObject env = new JSONObject();
        env.put("service", "chat");
        env.put("method", "POST");
        env.put("path", "/v1/responses");
        env.put("body", body);
        env.put("stream", true);

        return Net.openStream(server() + "/mode/api/call", env.toString(), auth(), 1800);
    }

    /** يبعت رسالة فيها أجزاء جاهزة (نص + ملفات). */
    public Net.Stream sendStreamParts(String cid, JSONArray parts) throws Exception {
        return sendStreamParts(cid, parts, true);
    }

    /** نفس الكلام، مع خيار إن messaging يروح من غير برومبت الوكيل. */
    public Net.Stream sendStreamParts(String cid, JSONArray parts, boolean withPrompt) throws Exception {
        JSONObject msg = new JSONObject();
        msg.put("id", UUID.randomUUID().toString());
        msg.put("role", "user");
        msg.put("parts", parts);   // من غير أي برومبت محقون
        JSONObject body = new JSONObject();
        body.put("id", cid);
        body.put("message", msg);
        JSONObject env = new JSONObject();
        env.put("service", "chat");
        env.put("method", "POST");
        env.put("path", "/v1/responses");
        env.put("body", body);
        env.put("stream", true);
        return Net.openStream(server() + "/mode/api/call", env.toString(), auth(), 1800);
    }

    /* ---------------- برومبت الوكيل ---------------- */

    /**
     * فحص سريع للاتصال بالسيرفر — بيرجّع كود الرد + جسمه + الوقت المستغرق.
     * بيستخدمه شاشة «تشخيص الاتصال» عشان المستخدم يعرف فين المشكلة بالظبط.
     */
    public Net.Resp ping() {
        long t0 = System.currentTimeMillis();
        Net.Resp r;
        try {
            JSONObject env = new JSONObject();
            env.put("service", "chat");
            env.put("method", "GET");
            env.put("path", "/v1/conversations");
            env.put("body", new JSONObject());
            r = Net.post(server() + "/mode/api/call", env.toString(), auth(), 20);
        } catch (Throwable t) {
            r = new Net.Resp();
            r.code = -1;
            r.body = String.valueOf(t);
        }
        try { r.headers.put("ms", String.valueOf(System.currentTimeMillis() - t0)); } catch (Throwable ignored) { }
        return r;
    }

    /**
     * حذف محادثة من السيرفر (بأقصى مجهود) — بنستخدمه لمحادثة الاختبار
     * في شاشة التشخيص عشان ما نسيبش أثر في حساب المستخدم.
     */
    public boolean deleteConversation(String cid) {
        try {
            if (cid == null || cid.isEmpty()) return false;
            JSONObject env = new JSONObject();
            env.put("service", "chat");
            env.put("method", "DELETE");
            env.put("path", "/v1/conversations/" + cid);
            env.put("body", new JSONObject());
            Net.Resp resp = Net.post(server() + "/mode/api/call", env.toString(), auth(), 30);
            return (resp.code >= 200 && resp.code < 300) || resp.code == 404;
        } catch (Throwable t) { return false; }
    }

    /** حجم النص اللي هيتبعت فعليًا (مع البرومبت) — للتشخيص. */
    public int wireSize(String text) {
        try { return wireText(text == null ? "" : text).length(); }
        catch (Throwable t) { return (text == null ? 0 : text.length()); }
    }

    /**
     * نص الرسالة اللي هيتبعت للسيرفر.
     * لو الطلب فيه بناء (ملف/تطبيق/صفحة) بنضيف برومبت الوكيل القوي.
     * ملحوظة: السيرفر مفيش فيه حقل instructions — والوكيل بيرفض أي نص
     * شكله system prompt مزوّر، فبنبعته كشرط طبيعي جوه رسالة المستخدم.
     */
    private String wireText(String text) {
        try {
            String build = prefs.getString("buildPrompt", AgentPrompt.DEFAULT_BUILD_PROMPT);
            String core = prefs.getString("corePrompt", AgentPrompt.DEFAULT_CORE_PROMPT);
            boolean always = prefs.getBoolean("promptAlways", false);
            // الوضع المختصر يمنع إرسال البرومبت الكامل (~300KB) داخل رسالة المستخدم.
            // يمكن تعطيله يدويًا عبر compactPrompt=false عند الحاجة للتشخيص.
            boolean compact = prefs.getBoolean("compactPrompt", true);
            return AgentPrompt.wire(text, build, core, always, compact);
        } catch (Throwable t) {
            return text == null ? "" : text;
        }
    }

    /** نسخة من الأجزاء وفيها البرومبت مضاف لأول جزء نصي. */
    private JSONArray injectPrompt(JSONArray parts) {
        if (parts == null) return parts;
        try {
            JSONArray out = new JSONArray();
            boolean done = false;
            for (int i = 0; i < parts.length(); i++) {
                JSONObject p = parts.optJSONObject(i);
                if (p == null) continue;
                JSONObject c = new JSONObject();
                java.util.Iterator<String> it = p.keys();
                while (it.hasNext()) {
                    String k = it.next();
                    c.put(k, p.opt(k));
                }
                if (!done && "text".equals(c.optString("type"))) {
                    String t = c.optString("text", "");
                    if (!t.trim().isEmpty()) {
                        c.put("text", wireText(t));
                        done = true;
                    }
                }
                out.put(c);
            }
            return out;
        } catch (Throwable t) {
            return parts;
        }
    }

    /* ---------------- رفع الملفات ---------------- */

    public static class Uploaded {
        public String aid, name, mime;
        public long size;
    }

    /** يرفع ملفًا واحدًا (upload-url → PUT → commit). */
    public Uploaded uploadFile(String cid, String name, String mime, byte[] data) {
        return uploadFile(cid, name, mime, data, null);
    }

    public Uploaded uploadFile(String cid, String name, String mime, byte[] data,
                               final Net.Prog prog) {
        try {
            JSONObject b1 = new JSONObject();
            b1.put("conversationId", cid);
            b1.put("filename", name);
            b1.put("mimeType", mime);
            b1.put("sizeBytes", data.length);

            JSONObject env = new JSONObject();
            env.put("service", "chat");
            env.put("method", "POST");
            env.put("path", "/v1/artifacts/upload-url");
            env.put("body", b1);
            Net.Resp r1 = Net.post(server() + "/mode/api/call", env.toString(), auth(), 180);
            JSONObject d1 = new JSONObject(r1.body.isEmpty() ? "{}" : r1.body)
                    .optJSONObject("data");
            if (d1 == null) return null;
            String url = d1.optString("uploadUrl", "");
            String aid = d1.optString("artifactId", "");
            String storage = d1.optString("storagePath", "");
            if (url.isEmpty()) return null;
            if (url.startsWith("/")) url = server() + url;

            Net.Resp r2 = Net.putProgress(url, data, mime, 600, prog);
            if (!r2.ok()) r2 = Net.putProgress(url, data, "application/octet-stream", 600, null);
            if (!r2.ok()) return null;

            JSONObject b3 = new JSONObject();
            b3.put("conversationId", cid);
            b3.put("artifactId", aid);
            b3.put("storagePath", storage);
            b3.put("filename", name);
            b3.put("mimeType", mime);
            b3.put("sizeBytes", data.length);
            b3.put("sha256Hex", sha256(data));

            JSONObject env3 = new JSONObject();
            env3.put("service", "chat");
            env3.put("method", "POST");
            env3.put("path", "/v1/artifacts/commit");
            env3.put("body", b3);
            Net.Resp r3 = Net.post(server() + "/mode/api/call", env3.toString(), auth(), 180);
            JSONObject d3 = new JSONObject(r3.body.isEmpty() ? "{}" : r3.body)
                    .optJSONObject("data");
            String faid = d3 == null ? "" : d3.optString("artifactId", "");
            if (faid.isEmpty()) faid = aid;
            if (faid.isEmpty()) return null;

            Uploaded u = new Uploaded();
            u.aid = faid;
            u.name = name;
            u.mime = mime;
            u.size = data.length;
            return u;
        } catch (Exception e) {
            Diag.e("Api.download", e);
            return null;
        }
    }

    /* ---------------- أدوات ---------------- */

    public static String sha256(byte[] data) {
        try {
            java.security.MessageDigest md = java.security.MessageDigest.getInstance("SHA-256");
            byte[] h = md.digest(data);
            StringBuilder sb = new StringBuilder();
            for (byte b : h) sb.append(String.format("%02x", b));
            return sb.toString();
        } catch (Exception e) {
            return "";
        }
    }

    public static long parseTs(String iso) {
        if (iso == null || iso.isEmpty()) return 0;
        try {
            String s = iso.replace("Z", "+00:00");
            int dot = s.indexOf('.');
            if (dot > 0) {
                int end = dot + 1;
                while (end < s.length() && Character.isDigit(s.charAt(end))) end++;
                s = s.substring(0, dot) + s.substring(end);
            }
            java.text.SimpleDateFormat f =
                    new java.text.SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ssXXX", java.util.Locale.US);
            java.util.Date d = f.parse(s);
            return d == null ? 0 : d.getTime();
        } catch (Exception e) {
            return 0;
        }
    }
    /* ===================================================================
       التكاملات (Integrations) — ربط حسابات خارجية (تطبيقات الوكيل)
       -------------------------------------------------------------------
       العقد الحقيقي (اتأكد من السيرفر نفسه — service: "chat"):
         GET    /v1/apps?limit=100
                → data:{data:[{appId,name,description,iconUrl,category,scope,
                               authType,connected,connectable,requiresConnection,
                               mcpId,connectorMode}]}
         POST   /v1/apps/{appId}/connect   body:{}
                → data:{authUrl:"https://…", expiresIn:600, state:"…"}
         DELETE /v1/apps/{appId}/connection → 204
         طلب الربط أثناء الشات (SSE):
                {"type":"data-auth-request","id":"auth_<toolCallId>",
                 "data":{integration,displayName,appId,status:"auth_required",
                         authUrl,expiresIn,toolCallId,panjaSessionId,authType}}
       كل الدوال بترجع false/فارغة بدل ما ترمي — عشان ما يوقعش التطبيق.
       =================================================================== */

    /** حالة تكامل واحد — أي تطبيق بيرجّعه السيرفر. */
    public static class Integration {
        public String id = "";            // appId — مفتاح التطبيق عند السيرفر
        public String mcpId = "";         // معرّف التطبيق الداخلي (mcpId)
        public String name = "";          // GitHub
        public String description = "";   // وصف مختصر
        public String icon = "";          // إيموجي (لو السيرفر بعتّه)
        public String iconUrl = "";       // صورة الأيقونة من السيرفر
        public String category = "";      // productivity · sales · …
        public String scope = "";         // الصلاحيات المطلوبة
        public String account = "";       // اسم الحساب بعد الربط
        public boolean connected = false;
        public boolean connectable = true;
        public boolean setupRequired = false;   // محتاج إعداد على السيرفر (مثل zoho)
        public boolean managed = false;          // موصّل مُدار (مثل GitHub)
        public String authUrl = "";       // رابط التفويض (لو السيرفر بعتّه)

        // ===== نوع المصادقة =====
        public String authType = "oauth"; // oauth | token | manual
        public JSONArray fields = null;   // حقول يدوية: [{key,label,secret}]
        public String docsUrl = "";       // رابط التعليمات
        public String color = "";         // لون العلامة (اختياري)
    }

    /** أول قيمة موجودة في الكائن (بأسماء بديلة). */
    private static String pick(JSONObject o, String... keys) {
        if (o == null) return "";
        for (String k : keys) {
            if (k == null) continue;
            String v = o.optString(k, "");
            if (v != null && !v.trim().isEmpty()) return v.trim();
        }
        return "";
    }

    /** كل التطبيقات المتاحة وحالتها. */
    private volatile boolean integrationsFetchSuccessful = false;

    public boolean integrationsFetchSuccessful() { return integrationsFetchSuccessful; }

    public List<Integration> integrations() {
        integrationsFetchSuccessful = false;
        List<Integration> out = new ArrayList<>();
        try {
            JSONObject env = new JSONObject();
            env.put("service", "chat");
            env.put("method", "GET");
            env.put("path", "/v1/apps?limit=100");
            Net.Resp resp = Net.post(server() + "/mode/api/call",
                    env.toString(), auth(), 60);
            if (resp == null || resp.code < 200 || resp.code >= 300) return out;
            JSONObject d = new JSONObject(resp.body.isEmpty() ? "{}" : resp.body);
            if (d.has("ok") && !d.optBoolean("ok", false)) return out;
            JSONObject data = d.optJSONObject("data");
            if (data == null) data = d;
            JSONArray arr = data.optJSONArray("data");
            if (arr == null) arr = data.optJSONArray("apps");
            if (arr == null) arr = data.optJSONArray("integrations");
            if (arr == null) return out;
            for (int i = 0; i < arr.length(); i++) {
                JSONObject o = arr.optJSONObject(i);
                if (o == null) continue;
                Integration g = new Integration();
                g.id = pick(o, "appId", "id", "key", "slug");
                if (g.id.isEmpty()) continue;
                g.mcpId = pick(o, "mcpId", "mcp_id");
                g.name = pick(o, "name", "title");
                if (g.name.isEmpty()) g.name = g.id;
                g.description = pick(o, "description", "summary");
                g.icon = pick(o, "icon", "emoji");
                g.iconUrl = pick(o, "iconUrl", "icon_url", "logo");
                g.category = pick(o, "category", "group");
                g.scope = pick(o, "scope", "permissions");
                g.account = pick(o, "account", "username", "login");
                g.connected = o.optBoolean("connected", o.optBoolean("linked", false));
                g.setupRequired = o.optBoolean("setupRequired", false);
                g.managed = o.optBoolean("isManagedConnector", false);
                g.connectable = o.optBoolean("connectable", true);
                g.authUrl = pick(o, "authUrl", "connectUrl", "oauthUrl");
                g.authType = pick(o, "authType", "auth_type", "type", "mode");
                if (g.authType.isEmpty()) g.authType = "oauth";
                g.authType = g.authType.toLowerCase();
                JSONArray fs = o.optJSONArray("fields");
                if (fs == null) fs = o.optJSONArray("inputs");
                g.fields = fs;
                g.docsUrl = pick(o, "docsUrl", "documentationUrl", "helpUrl");
                g.color = pick(o, "color");
                out.add(g);
            }
            integrationsFetchSuccessful = true;
            if (!out.isEmpty()) { appsCache = out; appsCacheAt = System.currentTimeMillis(); }
        } catch (Exception ignored) {}
        return out;
    }

    /* كاش قصير للقائمة (60 ثانية) — عشان ما نطلبش 113 تطبيق كل مرة. */
    /**
     * كاش قصير للقائمة (60 ثانية) — عشان ما نطلبش 113 تطبيق كل مرة.
     * volatile ضرورية: الخلفية بتكتبه وخيط الواجهة بيقراه (appByKeyCached)،
     * ومن غيرها خيط الواجهة ممكن ما يشوفش التحديث خالص.
     */
    private volatile List<Integration> appsCache = null;
    private volatile long appsCacheAt = 0;

    /** قائمة التطبيقات من الكاش (بتتجدد كل دقيقة). */
    /** كل التطبيقات من الكاش (من غير شبكة) — آمن على خيط الواجهة. */
    public List<Integration> cachedApps() { return appsCache; }

    /** بحث من الكاش بس (من غير شبكة) — ينفع على الـ UI thread. */
    public Integration appByKeyCached(String key) {
        if (key == null || key.trim().isEmpty()) return null;
        List<Integration> l = appsCache;
        if (l == null || l.isEmpty()) return null;
        String k = key.trim();
        for (int i = 0; i < l.size(); i++) {
            Integration g = l.get(i);
            if (k.equals(g.id) || k.equals(g.mcpId)) return g;
        }
        for (int i = 0; i < l.size(); i++) {
            String n = l.get(i).name;
            if (n != null && n.equalsIgnoreCase(k)) return l.get(i);
        }
        String norm = k.toLowerCase().replace('-', '_').replace(' ', '_');
        for (int i = 0; i < l.size(); i++) {
            String id = l.get(i).id;
            if (id != null && id.toLowerCase().replace('-', '_').equals(norm)) return l.get(i);
        }
        return null;
    }
    public List<Integration> integrationsCached() {
        long now = System.currentTimeMillis();
        if (appsCache != null && !appsCache.isEmpty() && (now - appsCacheAt) < 60000)
            return appsCache;
        List<Integration> l = integrations();
        if (l != null && !l.isEmpty()) { appsCache = l; appsCacheAt = now; }
        return l;
    }

    /** يدوّر على تطبيق بالمعرّف (appId / mcpId / الاسم). */
    public Integration appByKey(String key) {
        if (key == null || key.trim().isEmpty()) return null;
        String k = key.trim();
        List<Integration> l = integrationsCached();
        if (l == null || l.isEmpty()) return null;
        for (int i = 0; i < l.size(); i++) {
            Integration g = l.get(i);
            if (k.equals(g.id) || k.equals(g.mcpId)) return g;
        }
        for (int i = 0; i < l.size(); i++) {
            String n = l.get(i).name;
            if (n != null && n.equalsIgnoreCase(k)) return l.get(i);
        }
        String norm = k.toLowerCase().replace('-', '_').replace(' ', '_');
        for (int i = 0; i < l.size(); i++) {
            String id = l.get(i).id;
            if (id != null && id.toLowerCase().replace('-', '_').equals(norm)) return l.get(i);
        }
        return null;
    }

    /** يبدأ ربط تطبيق — السيرفر بيرجّع رابط التفويض (data:{authUrl,expiresIn,state}). */
    public JSONObject connectApp(String appId) {
        if (appId == null || appId.trim().isEmpty()) return null;
        JSONObject d = connectAppRaw(appId);
        if (d != null) return d;
        // ممكن السيرفر يعرف التطبيق بـ mcpId مش appId → نجرب التنين
        try {
            Integration g = appByKey(appId);
            if (g != null) {
                if (!g.id.equals(appId)) {
                    d = connectAppRaw(g.id);
                    if (d != null) return d;
                }
                if (!g.mcpId.isEmpty() && !g.mcpId.equals(appId)) {
                    d = connectAppRaw(g.mcpId);
                    if (d != null) return d;
                }
            }
        } catch (Throwable ignored) {}
        return null;
    }

    /** طلب ربط خام بمعرّف واحد. */
    private JSONObject connectAppRaw(String appId) {
        if (appId == null || appId.trim().isEmpty()) return null;
        try {
            JSONObject env = new JSONObject();
            env.put("service", "chat");
            env.put("method", "POST");
            env.put("path", "/v1/apps/" + appId.trim() + "/connect");
            env.put("body", new JSONObject());
            Net.Resp resp = Net.post(server() + "/mode/api/call",
                    env.toString(), auth(), 60);
            if (resp.code < 200 || resp.code >= 300) return null;
            JSONObject d = new JSONObject(resp.body.isEmpty() ? "{}" : resp.body);
            if (!d.optBoolean("ok", true)) return null;
            JSONObject data = d.optJSONObject("data");
            if (data == null) data = d;
            if (pick(data, "authUrl", "auth_url", "url").isEmpty()) return null;
            return data;
        } catch (Exception e) {
            Diag.e("Api.download", e);
            return null;
        }
    }

    /** رابط تفويض التطبيق بس (اختصار). */
    public String authorizeUrl(String provider, String cid) {
        JSONObject d = connectApp(provider);
        if (d == null) return "";
        return pick(d, "authUrl", "auth_url", "url");
    }

    /** فصل التطبيق (إلغاء الربط). */
    public boolean disconnect(String appId) {
        if (appId == null || appId.trim().isEmpty()) return false;
        try {
            JSONObject env = new JSONObject();
            env.put("service", "chat");
            env.put("method", "DELETE");
            env.put("path", "/v1/apps/" + appId.trim() + "/connection");
            env.put("body", new JSONObject());
            Net.Resp resp = Net.post(server() + "/mode/api/call",
                    env.toString(), auth(), 60);
            return resp.code >= 200 && resp.code < 300;
        } catch (Exception e) {
            return false;
        }
    }
    /** يوقف الرد الشغال على السيرفر (آخر رد في المحادثة). */
    public boolean stopResponse(String cid) {
        if (cid == null || cid.isEmpty()) return false;
        try {
            JSONObject env = new JSONObject();
            env.put("service", "chat");
            env.put("method", "POST");
            env.put("path", "/v1/conversations/" + cid + "/stop");
            env.put("body", new JSONObject());
            Net.Resp resp = Net.post(server() + "/mode/api/call",
                    env.toString(), auth(), 20);
            if (!resp.ok()) return false;
            if (resp.body != null && !resp.body.trim().isEmpty()) {
                JSONObject result = new JSONObject(resp.body);
                if (result.has("ok") && !result.optBoolean("ok", false)) return false;
                JSONObject data = result.optJSONObject("data");
                if (data != null && data.has("ok") && !data.optBoolean("ok", false)) return false;
            }
            return true;
        } catch (Exception e) {
            return false;
        }
    }
    /** يحط رسالة في طابور المحادثة — بتشتغل بعد ما الرد الحالي يخلص. */
    public JSONObject queueMessage(String cid, String text) {
        if (cid == null || cid.isEmpty() || text == null || text.isEmpty()) return null;
        try {
            JSONObject msg = new JSONObject();
            msg.put("id", UUID.randomUUID().toString());
            msg.put("role", "user");
            JSONArray parts = new JSONArray();
            parts.put(new JSONObject().put("type", "text").put("text", text));
            msg.put("parts", parts);

            JSONObject body = new JSONObject();
            body.put("message", msg);
            JSONObject env = new JSONObject();
            env.put("service", "chat");
            env.put("method", "POST");
            env.put("path", "/v1/conversations/" + cid + "/queue");
            env.put("body", body);
            Net.Resp resp = Net.post(server() + "/mode/api/call",
                    env.toString(), auth(), 60);
            JSONObject d = new JSONObject(resp.body.isEmpty() ? "{}" : resp.body);
            if (!d.optBoolean("ok", false)) return null;
            JSONObject data = d.optJSONObject("data");
            return data == null ? d : data;
        } catch (Exception e) {
            Diag.e("Api.download", e);
            return null;
        }
    }

    /** هل التطبيق ده مربوط؟ (بحث في قائمة السيرفر). */
    public boolean appConnected(String appId) {
        return appConnectionStatus(appId) == 1;
    }

    private static final long CONNECTION_STATUS_CACHE_MS = 10000L;
    private volatile List<Integration> connectionStatusCache = null;
    private volatile long connectionStatusCacheAt = 0L;

    /** يجبر الفحص التالي بعد OAuth على طلب حالة حديثة من السيرفر. */
    public void invalidateConnectionStatusCache() {
        connectionStatusCache = null;
        connectionStatusCacheAt = 0L;
    }

    /** 1=متصل، 0=غير متصل بعد استعلام ناجح، -1=الحالة غير معروفة بسبب فشل الاستعلام. */
    public int appConnectionStatus(String appId) {
        if (appId == null || appId.trim().isEmpty()) return -1;
        long now = System.currentTimeMillis();
        List<Integration> all = connectionStatusCache;
        if (all != null && now - connectionStatusCacheAt < CONNECTION_STATUS_CACHE_MS) {
            integrationsFetchSuccessful = true;
        } else {
            all = integrations();
            if (integrationsFetchSuccessful) {
                connectionStatusCache = all;
                connectionStatusCacheAt = now;
            }
        }
        if (!integrationsFetchSuccessful) return -1;
        String key = normalizeIntegrationKey(appId);
        for (Integration g : all) {
            if (key.equals(normalizeIntegrationKey(g.id))
                    || key.equals(normalizeIntegrationKey(g.mcpId))
                    || key.equals(normalizeIntegrationKey(g.name))) return g.connected ? 1 : 0;
        }
        return 0;
    }

    private static String normalizeIntegrationKey(String value) {
        if (value == null) return "";
        return value.trim().toLowerCase().replace('-', '_').replace(' ', '_');
    }
}
