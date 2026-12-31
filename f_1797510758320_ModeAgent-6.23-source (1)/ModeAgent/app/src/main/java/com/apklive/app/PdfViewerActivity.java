package com.apklive.app;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.pdf.PdfRenderer;
import android.net.Uri;
import android.os.Bundle;
import android.os.Environment;
import android.os.Handler;
import android.os.Looper;
import android.os.ParcelFileDescriptor;
import android.text.InputType;
import android.view.GestureDetector;
import android.view.MotionEvent;
import android.view.View;
import android.widget.EditText;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;

/**
 * عارض/محرّر PDF داخلي: بيعرض الصفحات جوّه التطبيق (من غير متصفح).
 *
 * التنظيم (نسخة مرتبة):
 *   • شريط علوي: رجوع + اسم الملف + سطر الوصف (الحجم وعدد الصفحات) + قائمة إجراءات.
 *   • منطقة عرض: الصفحة + شارة «فيه ملاحظة» + رسالة خطأ/حالة.
 *   • شريط سفلي: مجموعة تكبير (− / النسبة / +) ثم تنقّل بين الصفحات ثم زر «ملاحظة».
 *   • قائمة «⋯»: ملاحظة · تصدير الصفحة صورة · كل الملاحظات · نسخ المسار · فتح خارجي.
 *
 * كل الألوان بتيجي من الثيم عن طريق `UiKit.color(...)` — مفيش لون ثابت في الشاشة.
 */
public class PdfViewerActivity extends Activity {

    /** لون نص داكن (للخلفيات الفاتحة). */
    private static final int DARK_TEXT = 0xFF0B1626;
    /** لون نص فاتح (للخلفيات الداكنة). */
    private static final int LIGHT_TEXT = 0xFFFFFFFF;

    private PdfRenderer renderer;
    private ParcelFileDescriptor pfd;
    private File file;
    private String name = "ملف.pdf";
    private int index = 0;
    private int count = 0;
    private float zoom = 1f;

    private ImageView img;
    private TextView pageTv, msg, titleTv, subtitleTv, zoomLabelTv, noteBadgeTv;
    private Bitmap current;
    private File pendingPageExport;
    private final Handler ui = new Handler(Looper.getMainLooper());
    // PdfRenderer مش thread-safe → كل شغله على خيط واحد
    private final java.util.concurrent.ExecutorService pool =
            java.util.concurrent.Executors.newSingleThreadExecutor();
    private volatile int job = 0;
    private GestureDetector gestures;
    private android.view.ScaleGestureDetector scaleGestures;
    private HorizontalScrollView hs;
    private ScrollView vs;
    /** آخر موضع تمرير — بنحفظه ونرجّعه بعد كل رسم جديد عشان ما تقفزش الصفحة. */
    private int keepScrollX = 0, keepScrollY = 0;
    private final java.util.concurrent.ConcurrentHashMap<Integer, String> notes =
            new java.util.concurrent.ConcurrentHashMap<Integer, String>();

    @Override
    protected void attachBaseContext(Context base) {
        super.attachBaseContext(Tr.wrap(base));
    }

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        UiKit.applyTheme(this);
        setContentView(R.layout.activity_pdf_viewer);

        img = (ImageView) findViewById(R.id.pdfImg);
        hs = (HorizontalScrollView) findViewById(R.id.pdfHS);
        vs = (ScrollView) findViewById(R.id.pdfVS);
        pageTv = (TextView) findViewById(R.id.pdfPage);
        msg = (TextView) findViewById(R.id.pdfMsg);
        titleTv = (TextView) findViewById(R.id.pdfTitle);
        subtitleTv = (TextView) findViewById(R.id.pdfSubtitle);
        zoomLabelTv = (TextView) findViewById(R.id.pdfZoomLabel);
        noteBadgeTv = (TextView) findViewById(R.id.pdfNoteBadge);

        String p = getIntent().getStringExtra("path");
        String n = getIntent().getStringExtra("name");
        if (n != null && !n.isEmpty()) name = n;
        file = (p != null && !p.isEmpty()) ? new File(p) : null;

        setText(titleTv, name);
        setText(subtitleTv, describeFile());

        View back = findViewById(R.id.pdfBack);
        if (back != null) back.setOnClickListener(v -> finish());
        View more = findViewById(R.id.pdfMore);
        if (more != null) more.setOnClickListener(v -> showMoreMenu());
        View zin = findViewById(R.id.pdfZoomIn);
        if (zin != null) zin.setOnClickListener(v -> setZoom(zoom + 0.25f));
        View zout = findViewById(R.id.pdfZoomOut);
        if (zout != null) zout.setOnClickListener(v -> setZoom(zoom - 0.25f));
        View prev = findViewById(R.id.pdfPrev);
        if (prev != null) prev.setOnClickListener(v -> go(-1));
        View next = findViewById(R.id.pdfNext);
        if (next != null) next.setOnClickListener(v -> go(1));
        View note = findViewById(R.id.pdfNote);
        if (note != null) note.setOnClickListener(v -> addNote());
        // الضغط على رقم الصفحة → القفز لأي صفحة
        if (pageTv != null) pageTv.setOnClickListener(v -> askPage());

        if (file == null || !file.exists()) {
            showMsg("ملف الـ PDF مش موجود");
            return;
        }
        // سحب يمين/شمال للتنقّل بين الصفحات
        try {
            gestures = new GestureDetector(this, new GestureDetector.SimpleOnGestureListener() {
                @Override public boolean onDown(MotionEvent e) { return true; }
                @Override public boolean onFling(MotionEvent e1, MotionEvent e2, float vx, float vy) {
                    if (e1 == null || e2 == null) return false;
                    float dx = e2.getX() - e1.getX();
                    if (Math.abs(dx) < 90 || Math.abs(vx) < 220) return false;
                    go(dx < 0 ? 1 : -1);
                    return true;
                }
                /** دبل-تاب: تكبير أو رجوع للوضع الأصلي. */
                @Override public boolean onDoubleTap(MotionEvent e) {
                    try {
                        setZoom(zoom >= 2f ? 1f : zoom + 1f);
                    } catch (Throwable ignored) {}
                    return true;
                }
            });
            // قرص إصبعين: تكبير/تصغير سلس
            scaleGestures = new android.view.ScaleGestureDetector(this,
                    new android.view.ScaleGestureDetector.SimpleOnScaleGestureListener() {
                        @Override public boolean onScale(android.view.ScaleGestureDetector d) {
                            try {
                                float next = zoom * d.getScaleFactor();
                                next = Math.max(0.5f, Math.min(3f, next));
                                if (Math.abs(next - zoom) > 0.01f) { zoom = next; updateHeader(); }
                            } catch (Throwable ignored) {}
                            return true;
                        }
                        @Override public void onScaleEnd(android.view.ScaleGestureDetector d) {
                            try { render(); } catch (Throwable ignored) {}
                        }
                    });
            if (img != null) {
                img.setOnTouchListener((v, ev) -> {
                    if (scaleGestures != null) scaleGestures.onTouchEvent(ev);
                    if (gestures != null) gestures.onTouchEvent(ev);
                    return true;
                });
            }
        } catch (Throwable ignored) {}
        loadNotes();
        updateHeader();
        open();
    }

    /* ---------------- الوصف والرأس ---------------- */

    /** سطر الوصف تحت العنوان: حجم الملف + عدد الصفحات (قبل ما تفتح الصفحات). */
    private String describeFile() {
        StringBuilder sb = new StringBuilder();
        try {
            if (file != null && file.exists()) {
                sb.append(FileTools.human(file.length()));
                sb.append(" · ");
            }
            sb.append("جارٍ الفتح…");
        } catch (Throwable ignored) {
            sb.append("—");
        }
        return sb.toString();
    }

    /** تحديث الشريط العلوي والسفلي بعد أي تغيّر. */
    private void updateHeader() {
        try {
            if (subtitleTv != null) {
                StringBuilder sb = new StringBuilder();
                if (file != null && file.exists()) {
                    sb.append(FileTools.human(file.length()));
                    sb.append(" · ");
                }
                if (count > 0) {
                    sb.append(count);
                    sb.append(count == 1 ? " صفحة" : " صفحات");
                } else {
                    sb.append("—");
                }
                int n = notes.size();
                if (n > 0) {
                    sb.append(" · ");
                    sb.append(n);
                    sb.append(n == 1 ? " ملاحظة" : " ملاحظات");
                }
                subtitleTv.setText(sb.toString());
            }
            if (zoomLabelTv != null) {
                zoomLabelTv.setText(Math.round(zoom * 100f) + "%");
            }
            if (noteBadgeTv != null) {
                String cur = notes.get(index);
                boolean has = cur != null && !cur.trim().isEmpty();
                noteBadgeTv.setVisibility(has ? View.VISIBLE : View.GONE);
            }
            if (pageTv != null) {
                setText(pageTv, count > 0 ? ((index + 1) + " / " + count) : "—");
            }
            // حالة أزرار التنقّل
            setEnabled(R.id.pdfPrev, count > 0 && index > 0);
            setEnabled(R.id.pdfNext, count > 0 && index < count - 1);
        } catch (Throwable ignored) {}
    }

    private void setEnabled(int id, boolean on) {
        try {
            View v = findViewById(id);
            if (v == null) return;
            v.setEnabled(on);
            v.setAlpha(on ? 1f : 0.4f);
        } catch (Throwable ignored) {}
    }

    private void setZoom(float z) {
        float v = Math.max(0.5f, Math.min(3f, z));
        if (Math.abs(v - zoom) < 0.001f) return;
        zoom = v;
        updateHeader();
        render();
    }

    /* ---------------- الفتح والرسم ---------------- */

    private void open() {
        pool.execute(() -> {
            String err = null;
            int n = 0;
            try {
                pfd = ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY);
                renderer = new PdfRenderer(pfd);
                n = renderer.getPageCount();
            } catch (SecurityException se) {
                err = "الملف محمي بكلمة مرور — مش هينفتح من غيرها";
            } catch (Throwable t) {
                err = "مش قادر يفتح الـ PDF — الملف مش PDF صالح؟";
            }
            final String fe = err;
            final int fn = n;
            ui.post(() -> {
                count = fn;
                if (fe != null) { showMsg(fe); updateHeader(); return; }
                if (count <= 0) { showMsg("الملف فاضي"); updateHeader(); return; }
                updateHeader();
                render();
            });
        });
    }

    private void render() {
        // نحفظ موضع التمرير عشان ما تقفزش الصفحة لما نعيد الرسم
        try {
            if (hs != null) keepScrollX = hs.getScrollX();
            if (vs != null) keepScrollY = vs.getScrollY();
        } catch (Throwable ignored) {}
        final int myJob = ++job;
        final int pg = index;
        final float z = Math.max(0.5f, Math.min(3f, zoom));
        pool.execute(() -> {
            Bitmap bmp = null;
            String err = null;
            try {
                if (renderer == null) throw new IllegalStateException("renderer");
                PdfRenderer.Page page = renderer.openPage(pg);
                int w = Math.max(1, page.getWidth());
                int h = Math.max(1, page.getHeight());
                int bw = Math.max(1, Math.min(4096, (int) (w * z)));
                int bh = Math.max(1, Math.min(4096, (int) (h * z)));
                Bitmap out = Bitmap.createBitmap(bw, bh, Bitmap.Config.ARGB_8888);
                out.eraseColor(Color.WHITE);
                Matrix m = new Matrix();
                m.setScale(bw / (float) w, bh / (float) h);
                page.render(out, null, m, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY);
                page.close();
                drawNote(out, pg);
                bmp = out;
            } catch (Throwable t) {
                err = "مش قادر يرسم الصفحة";
            }
            final Bitmap fb = bmp;
            final String fe = err;
            ui.post(() -> {
                if (myJob != job) return;   // render أحدث — اسكت ده
                if (fb == null) { showMsg(fe == null ? "مش قادر يرسم الصفحة" : fe); return; }
                Bitmap previous = current;
                current = fb;
                if (img != null) { img.setVisibility(View.VISIBLE); img.setImageBitmap(fb); }
                if (previous != null && previous != fb && !previous.isRecycled()) previous.recycle();
                if (msg != null) msg.setVisibility(View.GONE);
                // نرجّع موضع التمرير بعد ما الصفحة الجديدة اتحمّلت
                try {
                    if (hs != null) hs.post(() -> { try { hs.scrollTo(keepScrollX, 0); } catch (Throwable ignored) {} });
                    if (vs != null) vs.post(() -> { try { vs.scrollTo(0, keepScrollY); } catch (Throwable ignored) {} });
                } catch (Throwable ignored) {}
                updateHeader();
            });
        });
    }

    private void go(int d) {
        if (renderer == null) return;
        int n = index + d;
        if (n < 0 || n >= count) return;
        index = n;
        updateHeader();
        render();
    }

    /** القفز لصفحة بعينها. */
    private void jumpTo(int pg) {
        if (renderer == null || count <= 0) return;
        int n = Math.max(0, Math.min(count - 1, pg));
        if (n == index) return;
        index = n;
        updateHeader();
        render();
    }

    /** حوار «روح لصفحة». */
    private void askPage() {
        if (count <= 0) { toast("الملف لسه بيّفتح"); return; }
        try {
            final EditText inp = new EditText(this);
            inp.setInputType(InputType.TYPE_CLASS_NUMBER);
            inp.setHint("من 1 إلى " + count);
            inp.setText(String.valueOf(index + 1));
            new AlertDialog.Builder(this)
                    .setTitle("الانتقال لصفحة")
                    .setView(inp)
                    .setPositiveButton("روح", (d, w) -> {
                        try {
                            int p = Integer.parseInt(inp.getText().toString().trim());
                            jumpTo(p - 1);
                        } catch (Throwable ignored) {
                            toast("اكتب رقم صفحة صحيح");
                        }
                    })
                    .setNegativeButton("إلغاء", null)
                    .show();
        } catch (Throwable ignored) {}
    }

    private void showMsg(String s) {
        if (msg == null) return;
        msg.setText(s);
        msg.setVisibility(View.VISIBLE);
        if (img != null) img.setVisibility(View.GONE);
    }

    private void setText(TextView tv, String s) {
        if (tv != null) tv.setText(s == null ? "" : s);
    }

    /* ---------------- الملاحظات ---------------- */

    private File notesFile() {
        if (file == null) return null;
        return new File(file.getAbsolutePath() + ".notes");
    }

    private void loadNotes() {
        try {
            File nf = notesFile();
            if (nf == null || !nf.exists()) return;
            BufferedReader br = new BufferedReader(new InputStreamReader(new FileInputStream(nf), "UTF-8"));
            String line;
            StringBuilder raw = new StringBuilder();
            while ((line = br.readLine()) != null) raw.append(line).append('\n');
            br.close();
            try {
                org.json.JSONObject json = new org.json.JSONObject(raw.toString());
                for (java.util.Iterator<String> it = json.keys(); it.hasNext();) {
                    String key = it.next();
                    try { notes.put(Integer.parseInt(key), json.optString(key, "")); }
                    catch (Throwable ignored) {}
                }
                return;
            } catch (Throwable legacy) {
                // الصيغة القديمة: رقم الصفحة<TAB>الملاحظة
            }
            String[] lines = raw.toString().split("\n");
            for (String old : lines) {
                int t = old.indexOf('\t');
                if (t <= 0) continue;
                try { notes.put(Integer.parseInt(old.substring(0, t).trim()), old.substring(t + 1)); }
                catch (Throwable ignored) {}
            }
        } catch (Throwable ignored) {}
    }

    private void saveNote(int pg, String text) {
        try {
            File nf = notesFile();
            if (nf == null) return;
            String value = text == null ? "" : text.trim();
            if (value.isEmpty()) notes.remove(pg);
            else notes.put(pg, value);
            org.json.JSONObject json = new org.json.JSONObject();
            for (Map.Entry<Integer, String> e : notes.entrySet())
                json.put(String.valueOf(e.getKey()), e.getValue());
            try (FileOutputStream fo = new FileOutputStream(nf)) {
                fo.write(json.toString().getBytes("UTF-8"));
            }
        } catch (Throwable ignored) {}
    }

    /** يرسم الملاحظة فوق الصفحة — ألوانها من الثيم、根据 التباين. */
    private void drawNote(Bitmap bmp, int pg) {
        String n = notes.get(pg);
        if (n == null || n.trim().isEmpty() || bmp == null) return;
        try {
            Canvas c = new Canvas(bmp);
            int pad = Math.max(12, bmp.getWidth() / 60);
            int boxColor = UiKit.color(this, "cBgDeep", 0xFF04070D);
            int textColor = readableOn(boxColor);
            android.text.TextPaint text = new android.text.TextPaint(Paint.ANTI_ALIAS_FLAG);
            text.setColor(textColor);
            text.setTextSize(Math.max(18f, bmp.getWidth() / 45f));
            String note = n.length() > 2400 ? n.substring(0, 2400) + "…" : n;
            android.text.StaticLayout layout = android.text.StaticLayout.Builder.obtain(
                            note, 0, note.length(), text, Math.max(1, bmp.getWidth() - pad * 2))
                    .setAlignment(android.text.Layout.Alignment.ALIGN_NORMAL)
                    .setTextDirection(android.text.TextDirectionHeuristics.FIRSTSTRONG_RTL)
                    .setIncludePad(true)
                    .setLineSpacing(2f, 1.08f)
                    .build();
            int maxTextHeight = Math.max(1, Math.min(layout.getHeight(), bmp.getHeight() / 3));
            int boxHeight = maxTextHeight + pad * 2;
            Paint bg = new Paint(Paint.ANTI_ALIAS_FLAG);
            bg.setColor(withAlpha(boxColor, 0xCC));
            c.drawRoundRect(new RectF(0, 0, bmp.getWidth(), boxHeight), 12, 12, bg);
            c.save();
            c.clipRect(pad, pad, bmp.getWidth() - pad, pad + maxTextHeight);
            c.translate(pad, pad);
            layout.draw(c);
            c.restore();
        } catch (Throwable ignored) {}
    }

    /** لون مقروء فوق خلفية معيّنة (داكنة أو فاتحة حسب إضاءة الخلفية). */
    private static int readableOn(int bg) {
        try {
            int r = (bg >> 16) & 0xFF;
            int g = (bg >> 8) & 0xFF;
            int b = bg & 0xFF;
            double lum = (0.299 * r + 0.587 * g + 0.114 * b) / 255.0;
            return lum > 0.55 ? DARK_TEXT : LIGHT_TEXT;
        } catch (Throwable ignored) {
            return LIGHT_TEXT;
        }
    }

    /** يحط شفافية على لون معيّن مع الحفاظ على RGB. */
    private static int withAlpha(int color, int alpha) {
        return ((alpha & 0xFF) << 24) | (color & 0x00FFFFFF);
    }

    /** محرّر الملاحظة: حفظ + حذف. */
    private void addNote() {
        if (renderer == null) { toast("الملف لسه بيّفتح"); return; }
        try {
            final EditText inp = new EditText(this);
            inp.setHint("اكتب ملاحظتك على الصفحة " + (index + 1));
            inp.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE);
            inp.setMinLines(3);
            inp.setGravity(android.view.Gravity.TOP | android.view.Gravity.START);
            String cur = notes.get(index);
            if (cur != null) inp.setText(cur);

            final boolean hasOld = cur != null && !cur.trim().isEmpty();
            AlertDialog.Builder bd = new AlertDialog.Builder(this)
                    .setTitle("ملاحظة على الصفحة " + (index + 1))
                    .setView(inp)
                    .setPositiveButton("حفظ", (d, w) -> {
                        saveNote(index, inp.getText().toString());
                        updateHeader();
                        render();
                    })
                    .setNegativeButton("إلغاء", null);
            if (hasOld) {
                bd.setNeutralButton("حذف", (d, w) -> {
                    saveNote(index, "");
                    updateHeader();
                    render();
                    toast("اتحذفت الملاحظة");
                });
            }
            bd.show();
        } catch (Throwable ignored) {}
    }

    /** مدير الملاحظات: كل الملاحظات مرتّبة برقم الصفحة + قفز + حذف. */
    private void showNotesManager() {
        try {
            if (notes.isEmpty()) { toast("مفيش ملاحظات على الملف ده"); return; }
            List<Integer> pages = new ArrayList<Integer>(notes.keySet());
            Collections.sort(pages);
            final List<Integer> ordered = pages;
            String[] items = new String[ordered.size()];
            for (int i = 0; i < ordered.size(); i++) {
                int pg = ordered.get(i);
                String body = notes.get(pg);
                if (body == null) body = "";
                body = body.replace('\n', ' ').trim();
                if (body.length() > 60) body = body.substring(0, 60) + "…";
                items[i] = ("صفحة " + (pg + 1) + " — " + body);
            }
            final int[] chosen = { -1 };
            new AlertDialog.Builder(this)
                    .setTitle("الملاحظات (" + ordered.size() + ")")
                    .setItems(items, (d, which) -> {
                        chosen[0] = which;
                        int pg = ordered.get(which);
                        jumpTo(pg);
                        String body = notes.get(pg);
                        new AlertDialog.Builder(this)
                                .setTitle("صفحة " + (pg + 1))
                                .setMessage(body == null ? "" : body)
                                .setPositiveButton("تمام", null)
                                .setNeutralButton("حذف", (d2, w2) -> {
                                    saveNote(pg, "");
                                    updateHeader();
                                    render();
                                    toast("اتحذفت الملاحظة");
                                })
                                .show();
                    })
                    .setNegativeButton("إغلاق", null)
                    .show();
        } catch (Throwable ignored) {}
    }

    /* ---------------- قائمة الإجراءات ---------------- */

    private void showMoreMenu() {
        try {
            String[] items = {
                    "✏️ ملاحظة على الصفحة " + (index + 1),
                    "🖼️ تصدير الصفحة صورة",
                    "📒 كل الملاحظات (" + notes.size() + ")",
                    "📋 نسخ مسار الملف",
                    "↗️ فتح خارجي"
            };
            new AlertDialog.Builder(this)
                    .setTitle("الإجراءات")
                    .setItems(items, (d, which) -> {
                        switch (which) {
                            case 0: addNote(); break;
                            case 1: exportPage(); break;
                            case 2: showNotesManager(); break;
                            case 3: copyPath(); break;
                            case 4: openExternally(); break;
                            default: break;
                        }
                    })
                    .setNegativeButton("إلغاء", null)
                    .show();
        } catch (Throwable ignored) {}
    }

    private void copyPath() {
        try {
            if (file == null) { toast("مفيش مسار"); return; }
            ClipboardManager cm = (ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
            if (cm != null) {
                cm.setPrimaryClip(ClipData.newPlainText("path", file.getAbsolutePath()));
                toast("اتنسخ المسار ✓");
            }
        } catch (Throwable ignored) {}
    }

    private void openExternally() {
        try {
            if (file == null || !file.exists()) { toast("الملف مش موجود"); return; }
            Uri uri = FileTools.serve(this, file);
            if (uri == null) { toast("مقدرنش نجهّز الملف للفتح"); return; }
            Intent i = new Intent(Intent.ACTION_VIEW);
            i.setDataAndType(uri, FileTools.mime(file.getName()));
            i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            startActivity(i);
        } catch (Throwable t) {
            try {
                Intent i = new Intent(Intent.ACTION_VIEW);
                i.setDataAndType(Uri.fromFile(file), "application/pdf");
                startActivity(i);
            } catch (Throwable ignored) {
                toast("مفيش تطبيق يقدر يفتح الملف");
            }
        }
    }

    /* ---------------- التصدير ---------------- */

    private void exportPage() {
        if (current == null) { toast("مفيش صفحة اتعرضت"); return; }
        final Bitmap page = current;
        String base = name;
        if (base.toLowerCase().endsWith(".pdf")) base = base.substring(0, base.length() - 4);
        final String fileName = base + "_p" + (index + 1) + ".png";
        pool.execute(() -> {
            File temp = new File(getCacheDir(), "pdf-page-" + System.currentTimeMillis() + ".png");
            boolean written = false;
            try (FileOutputStream out = new FileOutputStream(temp)) {
                written = page.compress(Bitmap.CompressFormat.PNG, 100, out);
                out.flush();
            } catch (Throwable t) { logPdfError("pageExport: " + t); }
            final boolean ready = written && temp.exists() && temp.length() > 0;
            ui.post(() -> {
                if (!ready) { try { temp.delete(); } catch (Throwable ignored) {} toast("فشل تجهيز صورة الصفحة"); return; }
                pendingPageExport = temp;
                Intent save = new Intent(Intent.ACTION_CREATE_DOCUMENT);
                save.addCategory(Intent.CATEGORY_OPENABLE);
                save.setType("image/png");
                save.putExtra(Intent.EXTRA_TITLE, fileName);
                try { startActivityForResult(save, 701); }
                catch (Throwable t) {
                    pendingPageExport = null;
                    temp.delete();
                    toast("تعذر فتح شاشة الحفظ");
                }
            });
        });
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode != 701) return;
        final File source = pendingPageExport;
        pendingPageExport = null;
        if (resultCode != RESULT_OK || data == null || data.getData() == null || source == null) {
            if (source != null) try { source.delete(); } catch (Throwable ignored) {}
            return;
        }
        final Uri destination = data.getData();
        new Thread(() -> {
            boolean saved = false;
            try (java.io.InputStream in = new FileInputStream(source);
                 OutputStream out = getContentResolver().openOutputStream(destination, "w")) {
                if (out != null) {
                    byte[] buffer = new byte[16 * 1024];
                    int n;
                    while ((n = in.read(buffer)) != -1) out.write(buffer, 0, n);
                    out.flush();
                    saved = true;
                }
            } catch (Throwable t) { logPdfError("pageSave: " + t); }
            finally { try { source.delete(); } catch (Throwable ignored) {} }
            final boolean result = saved;
            ui.post(() -> toast(result ? "تم حفظ صورة الصفحة ✓" : "تعذر حفظ الصورة"));
        }, "pdf-page-save").start();
    }

    private void logPdfError(String error) {
        try { android.util.Log.e("ModeAgent.PDF", error); } catch (Throwable ignored) { }
    }

    private void toast(String s) {
        try {
            android.widget.Toast.makeText(this, s, android.widget.Toast.LENGTH_SHORT).show();
        } catch (Throwable ignored) {}
    }

    @Override
    protected void onDestroy() {
        final Bitmap dispose = current;
        current = null;
        try {
            pool.execute(() -> {
                try { if (renderer != null) renderer.close(); } catch (Throwable ignored) {}
                try { if (pfd != null) pfd.close(); } catch (Throwable ignored) {}
                try { if (dispose != null && !dispose.isRecycled()) dispose.recycle(); }
                catch (Throwable ignored) {}
            });
            pool.shutdown();
        } catch (Throwable ignored) {
            try { if (renderer != null) renderer.close(); } catch (Throwable ignored2) {}
            try { if (pfd != null) pfd.close(); } catch (Throwable ignored2) {}
            try { if (dispose != null && !dispose.isRecycled()) dispose.recycle(); }
            catch (Throwable ignored2) {}
        }
        super.onDestroy();
    }

    @Override
    public void onBackPressed() {
        finish();
    }
}
