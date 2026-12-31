package com.apklive.app;

import java.io.BufferedReader;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.HashMap;
import java.util.Map;

/** شبكة بسيطة — HttpURLConnection فقط، بدون مكتبات خارجية. */
public class Net {

    public static final int CONNECT_TIMEOUT = 30000;
    public static final String USER_AGENT = "ModeAgent-Android/" + BuildConfig.VERSION_NAME
            + " (" + BuildConfig.APPLICATION_ID + ")";

    public static class Resp {
        public int code;
        public String body = "";
        public Map<String, String> headers = new HashMap<>();
        public boolean ok() { return code >= 200 && code < 300; }
    }

    private static void applyHeaders(HttpURLConnection c, Map<String, String> h) {
        c.setRequestProperty("Accept", "application/json, text/event-stream, */*");
        c.setRequestProperty("User-Agent", USER_AGENT);
        if (h != null) {
            for (Map.Entry<String, String> e : h.entrySet()) {
                if (e.getValue() != null) c.setRequestProperty(e.getKey(), e.getValue());
            }
        }
    }

    /** أقل فاصل بين أي طلبين — يمنع الانفجار اللحظي (burst) اللي بيتحسب سبام. */
    private static final long MIN_GAP_MS = 150L;
    private static long lastCallAt = 0L;

    private static synchronized void throttle() {
        long now = System.currentTimeMillis();
        long wait = MIN_GAP_MS - (now - lastCallAt);
        if (wait > 0 && wait < MIN_GAP_MS) {
            try { Thread.sleep(wait); } catch (InterruptedException ignored) { }
        }
        lastCallAt = System.currentTimeMillis();
    }

    /** POST JSON وقراءة الرد كامل. */
    public static Resp post(String url, String json, Map<String, String> headers, int readTimeoutSec) {
        throttle();
        Resp r = new Resp();
        HttpURLConnection c = null;
        try {
            c = (HttpURLConnection) new URL(url).openConnection();
            c.setRequestMethod("POST");
            c.setConnectTimeout(CONNECT_TIMEOUT);
            c.setReadTimeout(readTimeoutSec * 1000);
            c.setDoOutput(true);
            applyHeaders(c, headers);
            c.setRequestProperty("Content-Type", "application/json; charset=utf-8");
            byte[] data = (json == null ? "{}" : json).getBytes("UTF-8");
            c.setFixedLengthStreamingMode(data.length);
            OutputStream os = c.getOutputStream();
            os.write(data);
            os.flush();
            os.close();
            r.code = c.getResponseCode();
            InputStream is = r.ok() ? c.getInputStream() : c.getErrorStream();
            r.body = readAll(is);
            for (Map.Entry<String, java.util.List<String>> e : c.getHeaderFields().entrySet()) {
                if (e.getKey() != null && e.getValue() != null && !e.getValue().isEmpty()) {
                    r.headers.put(e.getKey().toLowerCase(), e.getValue().get(0));
                }
            }
        } catch (Exception e) {
            // لا نعيد POST تلقائيًا عبر scheme آخر: قد يكون السيرفر نفّذ الطلب
            // ثم انقطع الرد، وإعادة الإرسال قد تنشئ محادثة/رسالة/تشغيلًا مكررًا.
            r.code = -1;
            r.body = "{\"ok\":false,\"error\":" + org.json.JSONObject.quote(String.valueOf(e)) + "}";
        } finally {
            if (c != null) c.disconnect();
        }
        return r;
    }

    /** PUT خام (للرفع على رابط التخزين الموقّع). */
    public static Resp put(String url, byte[] data, String contentType, int readTimeoutSec) {
        Resp r = new Resp();
        HttpURLConnection c = null;
        try {
            c = (HttpURLConnection) new URL(url).openConnection();
            c.setRequestMethod("PUT");
            c.setConnectTimeout(CONNECT_TIMEOUT);
            c.setReadTimeout(readTimeoutSec * 1000);
            c.setDoOutput(true);
            c.setFixedLengthStreamingMode(data.length);
            if (contentType != null && !contentType.isEmpty()) {
                c.setRequestProperty("Content-Type", contentType);
            }
            OutputStream os = c.getOutputStream();
            os.write(data);
            os.flush();
            os.close();
            r.code = c.getResponseCode();
            InputStream is = r.ok() ? c.getInputStream() : c.getErrorStream();
            r.body = readAll(is);
        } catch (Exception e) {
            r.code = -1;
            r.body = String.valueOf(e);
        } finally {
            if (c != null) c.disconnect();
        }
        return r;
    }

    /** GET خام (للتحقق من رابط تحميل). */
    public static Resp get(String url, Map<String, String> headers, int readTimeoutSec) {
        Resp r = new Resp();
        HttpURLConnection c = null;
        try {
            c = (HttpURLConnection) new URL(url).openConnection();
            c.setRequestMethod("GET");
            c.setConnectTimeout(CONNECT_TIMEOUT);
            c.setReadTimeout(readTimeoutSec * 1000);
            applyHeaders(c, headers);
            r.code = c.getResponseCode();
            InputStream is = r.ok() ? c.getInputStream() : c.getErrorStream();
            r.body = readAll(is);
        } catch (Exception e) {
            r.code = -1;
            r.body = String.valueOf(e);
        } finally {
            if (c != null) c.disconnect();
        }
        return r;
    }

    /** يفتح اتصال بث (SSE) ويرجّع قارئ أسطر جاهز. */
    /** PUT مع نسبة تقدم (لرفع الملفات). */
    public interface Prog { void onProgress(long done, long total); }

    public static Resp putProgress(String url, byte[] data, String contentType,
                                   int readTimeoutSec, Prog prog) {
        Resp r = new Resp();
        HttpURLConnection c = null;
        try {
            c = (HttpURLConnection) new URL(url).openConnection();
            c.setRequestMethod("PUT");
            c.setConnectTimeout(CONNECT_TIMEOUT);
            c.setReadTimeout(readTimeoutSec * 1000);
            c.setDoOutput(true);
            c.setFixedLengthStreamingMode(data.length);
            if (contentType != null && !contentType.isEmpty())
                c.setRequestProperty("Content-Type", contentType);
            OutputStream os = c.getOutputStream();
            int chunk = 32768, off = 0;
            while (off < data.length) {
                int n = Math.min(chunk, data.length - off);
                os.write(data, off, n);
                off += n;
                if (prog != null) prog.onProgress(off, data.length);
            }
            os.flush();
            os.close();
            r.code = c.getResponseCode();
            r.body = readAll(r.code >= 400 ? c.getErrorStream() : c.getInputStream());
        } catch (Exception e) {
            r.code = -1;
            r.body = String.valueOf(e);
        } finally {
            if (c != null) try { c.disconnect(); } catch (Exception ignored) {}
        }
        return r;
    }

    public static Stream openStream(String url, String json, Map<String, String> headers, int readTimeoutSec) throws Exception {
        // البث يبدأ بPOST؛ لا نعيده عبر scheme آخر بعد فشل النقل، حتى لا
        // يبدأ السيرفر تشغيلًا ثانيًا إذا كان الطلب الأول وصل بالفعل.
        return openStreamOnce(url, json, headers, readTimeoutSec);
    }

    private static Stream openStreamOnce(String url, String json, Map<String, String> headers, int readTimeoutSec) throws Exception {
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        c.setRequestMethod("POST");
        c.setConnectTimeout(CONNECT_TIMEOUT);
        c.setReadTimeout(readTimeoutSec * 1000);
        c.setDoOutput(true);
        applyHeaders(c, headers);
        c.setRequestProperty("Content-Type", "application/json; charset=utf-8");
        c.setRequestProperty("Accept", "text/event-stream");
        byte[] data = (json == null ? "{}" : json).getBytes("UTF-8");
        c.setFixedLengthStreamingMode(data.length);
        OutputStream os = c.getOutputStream();
        os.write(data);
        os.flush();
        os.close();
        int code = c.getResponseCode();
        if (code < 200 || code >= 300) {
            String err = readAll(c.getErrorStream());
            c.disconnect();
            throw new Exception("HTTP " + code + ": " + (err == null ? "" : err.substring(0, Math.min(200, err.length()))));
        }
        return new Stream(c, new BufferedReader(new InputStreamReader(c.getInputStream(), "UTF-8"), 8192));
    }

    public static class Stream {
        public final HttpURLConnection conn;
        public final BufferedReader reader;
        private volatile boolean closed;
        Stream(HttpURLConnection c, BufferedReader r) { conn = c; reader = r; }
        /** يفصل المقبس فورًا كي لا يبقى readLine() معلّقًا على حدث SSE جديد. */
        public void cancel() {
            try { conn.disconnect(); } catch (Exception ignored) {}
        }
        public void close() {
            if (closed) return;
            cancel();
            closed = true;
            try { reader.close(); } catch (Exception ignored) {}
        }
    }

    /** يحمّل رابط لملف على القرص (بالبايت) — بيرجّع HTTP code. */
    public static int downloadTo(String url, java.io.File out) {
        HttpURLConnection c = null;
        try {
            c = (HttpURLConnection) new URL(url).openConnection();
            c.setConnectTimeout(CONNECT_TIMEOUT);
            c.setReadTimeout(120000);
            applyHeaders(c, null);
            int code = c.getResponseCode();
            if (code < 200 || code >= 300) { c.disconnect(); return code; }
            InputStream in = c.getInputStream();
            java.io.FileOutputStream fo = new java.io.FileOutputStream(out);
            try {
                byte[] buf = new byte[32768];
                int n;
                while ((n = in.read(buf)) > 0) fo.write(buf, 0, n);
                fo.flush();
            } finally {
                try { fo.close(); } catch (Exception ignored) { }
                try { in.close(); } catch (Exception ignored) { }
            }
            return code;
        } catch (Exception e) {
            Diag.e("Net.downloadTo", e);
            return -1;
        } finally {
            if (c != null) c.disconnect();
        }
    }

    private static String readAll(InputStream is) {
        if (is == null) return "";
        try {
            ByteArrayOutputStream bo = new ByteArrayOutputStream();
            byte[] buf = new byte[8192];
            int n;
            while ((n = is.read(buf)) > 0) bo.write(buf, 0, n);
            return new String(bo.toByteArray(), "UTF-8");
        } catch (Exception e) {
            return "";
        } finally {
            try { is.close(); } catch (Exception ignored) {}
        }
    }
}
