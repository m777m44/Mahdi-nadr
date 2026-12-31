package com.apklive.app;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.view.View;
import android.webkit.ValueCallback;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceError;
import android.webkit.WebResourceRequest;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.EditText;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.TextView;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.InputStream;

/**
 * مشغّل HTML — عارض ويب حقيقي جوه التطبيق.
 *
 * • بيفتح ملفات HTML/HTM المحلية ويعرضها زي المتصفح (CSS · JS · صور).
 * • شريط عنوان فيه تكتب رابط وتفتحه، ورجوع/تقدّم/تحديث/تكبير.
 * • «عرض المصدر» يعرض كود الصفحة (من الملف أو من DOM الصفحة الحية).
 * • مشاركة · فتح خارجي · تكبير/تصغير · زر الرجوع بيرجع في تاريخ الصفحة.
 *
 * ملاحظة: دا مش WebView لواجهة التطبيق — واجهة التطبيق كلها Views أصلية.
 * الـ WebView هنا أداة معاينة لملفات المستخدم بس.
 */
public class HtmlViewerActivity extends Activity {

    private WebView web;
    private EditText urlBox;
    private ProgressBar progress;
    private TextView title, sub, zoomLabel, source, error;
    private ScrollView srcWrap;
    private String filePath = "";
    private String fileName = "";
    private File file;
    private int zoomPct = 100;
    private boolean showingSource = false;
    private String lastUrl = "";

    @Override
    protected void attachBaseContext(Context base) {
        super.attachBaseContext(Tr.wrap(base));
    }

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        UiKit.applyTheme(this);
        setContentView(R.layout.activity_html_viewer);

        web = (WebView) findViewById(R.id.hvWeb);
        urlBox = (EditText) findViewById(R.id.hvUrl);
        progress = (ProgressBar) findViewById(R.id.hvProgress);
        title = (TextView) findViewById(R.id.hvTitle);
        sub = (TextView) findViewById(R.id.hvSub);
        zoomLabel = (TextView) findViewById(R.id.hvZoom);
        source = (TextView) findViewById(R.id.hvSource);
        srcWrap = (ScrollView) findViewById(R.id.hvSrcWrap);
        error = (TextView) findViewById(R.id.hvError);

        String p = (getIntent() == null) ? null : getIntent().getStringExtra("path");
        String n = (getIntent() == null) ? null : getIntent().getStringExtra("name");
        filePath = (p == null) ? "" : p;
        if (n != null && !n.isEmpty()) fileName = n;
        else if (!filePath.isEmpty()) fileName = new File(filePath).getName();
        else fileName = "صفحة";
        if (!filePath.isEmpty()) file = new File(filePath);

        setText(title, fileName);
        setText(sub, "بنجهّز الصفحة…");
        setupWeb();
        bindActions();

        String u = (getIntent() == null) ? null : getIntent().getStringExtra("url");
        if (file != null && file.exists()) {
            loadLocal(file);
        } else if (u != null && !u.isEmpty()) {
            loadUrl(u);
        } else {
            showError("الملف مش موجود:\n" + (filePath.isEmpty() ? "—" : filePath));
        }
    }

    private void setText(TextView tv, String s) {
        if (tv != null) tv.setText(s == null ? "" : s);
    }

    /* ===================================================================
       إعداد الـ WebView
       =================================================================== */
    private void setupWeb() {
        try {
            WebSettings s = web.getSettings();
            s.setJavaScriptEnabled(true);
            s.setDomStorageEnabled(true);
            s.setDatabaseEnabled(true);
            s.setLoadWithOverviewMode(true);
            s.setUseWideViewPort(true);
            s.setSupportZoom(true);
            s.setBuiltInZoomControls(false);
            s.setDisplayZoomControls(false);
            // ملفات محلية: لازم نسمح بالوصول للملفات المجاورة (CSS/JS/صور)
            s.setAllowFileAccess(true);
            s.setAllowContentAccess(true);
            // أمان: ممنوع وصول الصفحات البعيدة لملفات التطبيق.
            // كان setAllowUniversalAccessFromFileURLs(true) يعني أي HTML جاي من
            // الشات يقدر يقرأ ملفات التطبيق ويبعتها لبره.
            s.setAllowFileAccessFromFileURLs(false);
            s.setAllowUniversalAccessFromFileURLs(false);
            s.setMediaPlaybackRequiresUserGesture(false);
            s.setMixedContentMode(WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE);
            try { s.setUserAgentString(s.getUserAgentString() + " ModeAgent"); } catch (Throwable ignored) { }
            try { web.setBackgroundColor(UiKit.color(this, "cBg", 0xFF070A11)); } catch (Throwable ignored) { }
            web.setOverScrollMode(View.OVER_SCROLL_NEVER);

            web.setWebViewClient(new WebViewClient() {
                @Override
                public void onPageStarted(WebView view, String url, android.graphics.Bitmap fav) {
                    lastUrl = (url == null || url.isEmpty()) ? lastUrl : url;
                    if (urlBox != null && !showingSource) urlBox.setText(lastUrl);
                    hideError();
                    if (srcWrap != null) srcWrap.setVisibility(View.GONE);
                    if (web != null) { web.setVisibility(View.VISIBLE); web.bringToFront(); }
                    if (progress != null) progress.setVisibility(View.VISIBLE);
                    setText(sub, "بنجيب الصفحة… " + lastUrl);
                }

                @Override
                public void onReceivedHttpError(WebView view, WebResourceRequest req,
                                                android.webkit.WebResourceResponse res) {
                    try {
                        if (req != null && req.isForMainFrame()) {
                            int code = res == null ? 0 : res.getStatusCode();
                            showError("السيرفر رجّع خطأ " + code + "\n" + lastUrl
                                    + "\n\nجرّب تفتحه في المتصفح الخارجي من الزر فوق.");
                        }
                    } catch (Throwable ignored) { }
                }

                @Override
                public void onPageFinished(WebView view, String url) {
                    lastUrl = (url == null || url.isEmpty()) ? lastUrl : url;
                    if (urlBox != null && !showingSource) urlBox.setText(lastUrl);
                    updateZoom();
                    if (progress != null) progress.setProgress(100);
                    hideError();
                    if (file != null && file.exists()) {
                        setText(sub, (file.getParent() == null ? file.getName()
                                : parentName(file)) + " · " + FileTools.human(file.length()));
                    } else {
                        setText(sub, lastUrl);
                    }
                }

                @Override
                public boolean shouldOverrideUrlLoading(WebView view, String url) {
                    return handleUrl(url);
                }

                @Override
                public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest req) {
                    String u = (req == null || req.getUrl() == null) ? "" : req.getUrl().toString();
                    return handleUrl(u);
                }

                @Override
                public void onReceivedError(WebView view, WebResourceRequest req,
                                             WebResourceError err) {
                    try {
                        if (req != null && req.isForMainFrame()) {
                            showError("فشل تحميل الصفحة\n" + (err != null ? String.valueOf(err.getDescription()) : ""));
                        }
                    } catch (Throwable ignored) { }
                }
            });

            web.setWebChromeClient(new WebChromeClient() {
                @Override
                public void onProgressChanged(WebView view, int newProgress) {
                    if (progress != null) progress.setProgress(newProgress);
                }
            });
        } catch (Throwable t) {
            showError("المشغّل مش جاهز: " + t);
        }
    }

    /** روابط http تفضل جوّه المشغّل، وأي مخطط تانية بتفتح بالتطبيق المناسب. */
    /** مواقع بتمنع العرض جوه WebView (Google/Drive/يوتيوب...) → المتصفح الخارجي أنجح. */
    private boolean blocksWebView(String u) {
        String l = u == null ? "" : u.toLowerCase();
        String[] bad = {"drive.google.com", "docs.google.com", "accounts.google.com",
                "youtube.com", "youtu.be", "instagram.com", "facebook.com", "x.com",
                "twitter.com", "tiktok.com", "whatsapp.com", "telegram.org"};
        for (String b : bad) if (l.contains(b)) return true;
        return false;
    }

    private boolean handleUrl(String url) {
        if (url == null || url.isEmpty()) return false;
        String u = url.trim();
        String low = u.toLowerCase();
        if (blocksWebView(u)) {
            try { startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(u))); return true; }
            catch (Throwable ignored) { }
        }
        if (low.startsWith("http://") || low.startsWith("https://")
                || low.startsWith("file://") || low.startsWith("about:")) return false;
        if (low.startsWith("javascript:")) return true;     // نمنع التنقل عن طريق javascript
        try {
            Intent i = new Intent(Intent.ACTION_VIEW, Uri.parse(u));
            startActivity(i);
        } catch (Throwable ignored) {
            UiKit.toast(this, "مفيش تطبيق يفتح الرابط ده");
        }
        return true;
    }

    /* ===================================================================
       التحميل
       =================================================================== */
    private void loadLocal(File f) {
        try {
            String url = Uri.fromFile(f).toString();
            lastUrl = url;
            // شريط العنوان بيعرض المسار الحقيقي — لو ضغط «↵» بيفتح نفس الملف
            if (urlBox != null) urlBox.setText(url);
            if (file != null && file.exists()) {
                setText(sub, (f.getParent() == null ? f.getName() : parentName(f))
                        + " · " + FileTools.human(f.length()));
            }
            web.loadUrl(url);
        } catch (Throwable t) {
            showError("مش قادر أفتح الملف:\n" + t);
        }
    }

    private void loadUrl(String raw) {
        try {
            String u = (raw == null) ? "" : raw.trim();
            if (u.isEmpty()) return;
            if (u.startsWith("file://")) {
                File f = new File(u.substring(7));
                if (f.exists()) { loadLocal(f); return; }
            }
            // مسار محلي مكتوب؟
            if (!u.startsWith("http://") && !u.startsWith("https://")) {
                File f = new File(u);
                if (f.exists() && f.isFile()) { loadLocal(f); return; }
                u = "https://" + u;
            }
            lastUrl = u;
            if (title != null) title.setText(u);
            if (blocksWebView(u)) {
                try { startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(u))); } catch (Throwable ignored) { }
                setText(sub, "الموقع ده بيمنع العرض جوه التطبيق — فتحناه في المتصفح");
                return;
            }
            setText(sub, "بنجيب الصفحة… " + u);
            if (web != null) { web.setVisibility(View.VISIBLE); web.bringToFront(); }
            web.loadUrl(u);
        } catch (Throwable t) {
            showError("الرابط مش صالح");
        }
    }

    /* ===================================================================
       الأزرار
       =================================================================== */
    private void bindActions() {
        View back = findViewById(R.id.hvBack);
        if (back != null) back.setOnClickListener(v -> finish());
        View code = findViewById(R.id.hvCode);
        if (code != null) code.setOnClickListener(v -> toggleSource());
        View reload = findViewById(R.id.hvReload);
        if (reload != null) reload.setOnClickListener(v -> {
            try {
                if (showingSource) toggleSource();
                if (lastUrl.startsWith("file://")) web.reload();
                else web.loadUrl(lastUrl);
            } catch (Throwable ignored) { }
        });
        View share = findViewById(R.id.hvShare);
        if (share != null) share.setOnClickListener(v -> share());
        View ext = findViewById(R.id.hvExternal);
        if (ext != null) ext.setOnClickListener(v -> openExternal());
        View go = findViewById(R.id.hvGo);
        if (go != null) go.setOnClickListener(v -> {
            if (urlBox != null) loadUrl(urlBox.getText().toString());
        });
        View navBack = findViewById(R.id.hvNavBack);
        if (navBack != null) navBack.setOnClickListener(v -> {
            try { if (web.canGoBack()) web.goBack(); } catch (Throwable ignored) { }
        });
        View fwd = findViewById(R.id.hvFwd);
        if (fwd != null) fwd.setOnClickListener(v -> {
            try { if (web.canGoForward()) web.goForward(); } catch (Throwable ignored) { }
        });
        View zin = findViewById(R.id.hvZoomIn);
        if (zin != null) zin.setOnClickListener(v -> {
            try { web.zoomIn(); zoomPct = Math.min(200, zoomPct + 10); updateZoom(); }
            catch (Throwable ignored) { }
        });
        View zout = findViewById(R.id.hvZoomOut);
        if (zout != null) zout.setOnClickListener(v -> {
            try { web.zoomOut(); zoomPct = Math.max(50, zoomPct - 10); updateZoom(); }
            catch (Throwable ignored) { }
        });
        View open = findViewById(R.id.hvOpen);
        if (open != null) open.setOnClickListener(v -> openExternal());
        View edit = findViewById(R.id.hvEdit);
        if (edit != null) edit.setOnClickListener(v -> editSource());
        if (urlBox != null) {
            urlBox.setOnEditorActionListener((v, actionId, ev) -> {
                if (actionId == android.view.inputmethod.EditorInfo.IME_ACTION_GO
                        || actionId == android.view.inputmethod.EditorInfo.IME_ACTION_DONE
                        || (ev != null && ev.getKeyCode() == android.view.KeyEvent.KEYCODE_ENTER)) {
                    try { loadUrl(urlBox.getText().toString()); } catch (Throwable ignored) { }
                    return true;
                }
                return false;
            });
        }
    }

    /** يبدّل بين المعاينة وعرض الكود المصدر. */
    private void toggleSource() {
        try {
            if (showingSource) {
                showingSource = false;
                if (srcWrap != null) srcWrap.setVisibility(View.GONE);
                if (web != null) web.setVisibility(View.VISIBLE);
                setText(title, fileName);
                return;
            }
            showingSource = true;
            if (web != null) web.setVisibility(View.GONE);
            if (srcWrap != null) srcWrap.setVisibility(View.VISIBLE);
            setText(title, "كود المصدر");
            if (file != null && file.exists()) {
                setText(source, readText(file));
            } else {
                setText(source, "بنجيب الكود…");
                web.evaluateJavascript(
                        "(function(){try{return document.documentElement.outerHTML}catch(e){return ''}})()",
                        new ValueCallback<String>() {
                            @Override
                            public void onReceiveValue(String value) {
                                setText(source, (value == null) ? "" : value);
                            }
                        });
            }
        } catch (Throwable t) {
            showError("مش قادر أعرض المصدر: " + t);
        }
    }

    private String readText(File f) {
        try {
            ByteArrayOutputStream bo = new ByteArrayOutputStream();
            InputStream in = new FileInputStream(f);
            byte[] buf = new byte[16384];
            int n, total = 0;
            while ((n = in.read(buf)) > 0 && total < 1500000) { bo.write(buf, 0, n); total += n; }
            try { in.close(); } catch (Throwable ignored) { }
            return bo.toString("UTF-8");
        } catch (Throwable t) {
            return "مش قادر أقرا الملف: " + t;
        }
    }

    /** يفتح الملف في محرّر النص لتعديل الكود جوه التطبيق. */
    private void editSource() {
        try {
            if (file == null || !file.exists()) {
                UiKit.toast(this, "مفيش ملف محلي تتحرره");
                return;
            }
            Intent i = new Intent(this, TextEditorActivity.class);
            i.putExtra("path", file.getAbsolutePath());
            i.putExtra("name", file.getName());
            startActivity(i);
        } catch (Throwable t) {
            UiKit.toast(this, "مش قادر يفتح المحرّر");
        }
    }

    private void share() {
        try {
            Uri uri;
            String type;
            if (file != null && file.exists()) {
                uri = FileTools.serve(this, file);
                type = "text/html";
            } else {
                uri = Uri.parse(lastUrl);
                type = "text/plain";
            }
            if (uri == null) { UiKit.toast(this, "مفيش ملف للمشاركة"); return; }
            Intent i = new Intent(Intent.ACTION_SEND);
            i.setType(type);
            i.putExtra(Intent.EXTRA_STREAM, uri);
            i.putExtra(Intent.EXTRA_SUBJECT, fileName);
            i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            startActivity(Intent.createChooser(i, "مشاركة"));
        } catch (Throwable t) {
            UiKit.toast(this, "المشاركة مش متاحة");
        }
    }

    private void openExternal() {
        try {
            Uri uri;
            if (file != null && file.exists()) {
                uri = FileTools.serve(this, file);
            } else {
                uri = Uri.parse(lastUrl);
            }
            if (uri == null) { loadUrl(lastUrl); return; }
            Intent i = new Intent(Intent.ACTION_VIEW);
            i.setDataAndType(uri, "text/html");
            i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            startActivity(i);
        } catch (Throwable t) {
            try { loadUrl(lastUrl); } catch (Throwable ignored) { }
        }
    }

    /** اسم المجلد اللي فيه الملف (من غير ما نعمل File جديد). */
    private static String parentName(File f) {
        try {
            if (f == null) return "";
            String p = f.getParent();
            if (p == null || p.isEmpty()) return "";
            String n = new File(p).getName();
            return (n == null || n.isEmpty()) ? p : n;
        } catch (Throwable t) { return ""; }
    }

    /** نسبة الزووم — بنتتبعها بنفسي لأن WebView مافيهاش getZoom(). */
    private void updateZoom() {
        try {
            if (zoomLabel != null) zoomLabel.setText(zoomPct + "%");
        } catch (Throwable ignored) { }
    }

    private void showError(String msg) {
        try {
            if (error != null) {
                error.setText(msg);
                error.setVisibility(View.VISIBLE);
            }
            setText(sub, "في مشكلة");
        } catch (Throwable ignored) { }
    }

    private void hideError() {
        try { if (error != null) error.setVisibility(View.GONE); } catch (Throwable ignored) { }
    }

    /* ===================================================================
       دورة الحياة
       =================================================================== */
    @Override
    public void onBackPressed() {
        if (showingSource) { toggleSource(); return; }
        try {
            if (web != null && web.canGoBack()) { web.goBack(); return; }
        } catch (Throwable ignored) { }
        super.onBackPressed();
    }

    @Override
    protected void onPause() {
        super.onPause();
        try { if (web != null) web.onPause(); } catch (Throwable ignored) { }
    }

    @Override
    protected void onResume() {
        super.onResume();
        try { if (web != null) web.onResume(); } catch (Throwable ignored) { }
    }

    @Override
    protected void onDestroy() {
        try {
            if (web != null) {
                web.stopLoading();
                web.setWebChromeClient(null);
                web.destroy();
                web = null;
            }
        } catch (Throwable ignored) { }
        super.onDestroy();
    }
}
