package com.apklive.app;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.Intent;
import android.graphics.Typeface;
import android.net.Uri;
import android.os.Bundle;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.View;
import android.widget.EditText;
import android.widget.TextView;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.OutputStream;

/**
 * محرّر نص داخلي: بيفتح ملفات نص/كود، بيسمح بالتحرير والحفظ،
 * وبيحفظ نسخة جديدة من غير ما نخرج للتطبيقات التانية.
 *
 * التنظيم: شريط علوي (هوية + حجم + حفظ) · منطقة تحرير · شريط سفلي
 * (حجم الخط · لفّ النص · تراجع/إعادة · موضع المؤشر والعدادات).
 *
 * ملاحظة أداء: عدد الأسطر بيتحسب **تزايديًا** من نطاق التعديل بس،
 * مش بمسح النص كله مع كل ضغطة مفتاح — عشان يفضل سلس حتى في الملفات الكبيرة.
 */
public class TextEditorActivity extends Activity {

    private static final int REQ_SAVE_AS = 91;
    private static final int MAX_BYTES = 3 * 1024 * 1024;

    private File file;
    private String name = "ملف";
    private CursorEditText ed;
    private TextView title, subtitle, stat, wrapBtn;
    private int sizeSp = 13;
    private boolean wrap = true;
    private boolean dirty = false;
    /** الملف ثنائي (مش نص) — بنحذّر قبل الحفظ. */
    private boolean binary = false;
    /** عدد الأسطر — بيتحدّث تزايديًا. */
    private int lineCount = 1;
    /** موضع المؤشر (سطر، عمود، بداية السطر). */
    private int curLine = 1, curCol = 1, curLineStart = 0;

    @Override
    protected void attachBaseContext(Context base) {
        super.attachBaseContext(Tr.wrap(base));
    }

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        UiKit.applyTheme(this);
        setContentView(R.layout.activity_text_editor);

        ed = (CursorEditText) findViewById(R.id.teText);
        title = (TextView) findViewById(R.id.teTitle);
        subtitle = (TextView) findViewById(R.id.teSubtitle);
        stat = (TextView) findViewById(R.id.teStat);
        wrapBtn = (TextView) findViewById(R.id.teWrap);

        String p = getIntent().getStringExtra("path");
        String n = getIntent().getStringExtra("name");
        file = (p != null && !p.isEmpty()) ? new File(p) : null;
        if (n != null && !n.isEmpty()) name = n;
        else if (file != null) name = file.getName();

        setText(title, name);

        View back = findViewById(R.id.teBack);
        if (back != null) back.setOnClickListener(v -> confirmExit());
        View save = findViewById(R.id.teSave);
        if (save != null) save.setOnClickListener(v -> save());
        View more = findViewById(R.id.teMore);
        if (more != null) more.setOnClickListener(v -> menu());
        View plus = findViewById(R.id.tePlus);
        if (plus != null) plus.setOnClickListener(v -> setSize(sizeSp + 1));
        View minus = findViewById(R.id.teMinus);
        if (minus != null) minus.setOnClickListener(v -> setSize(sizeSp - 1));
        View undoBtn = findViewById(R.id.teUndo);
        if (undoBtn != null) undoBtn.setOnClickListener(v -> undo());
        View redoBtn = findViewById(R.id.teRedo);
        if (redoBtn != null) redoBtn.setOnClickListener(v -> redo());
        if (wrapBtn != null) wrapBtn.setOnClickListener(v -> {
            wrap = !wrap;
            if (ed != null) ed.setHorizontallyScrolling(!wrap);
            setText(wrapBtn, wrap ? "لفّ النص" : "سطر واحد");
        });

        if (ed != null) {
            ed.setTypeface(Typeface.MONOSPACE);
            ed.setTextSize(sizeSp);
            ed.setOnCursorListener((line, col, lineStart) -> {
                curLine = line; curCol = col; curLineStart = lineStart;
                updateStat();
            });
            ed.addTextChangedListener(new TextWatcher() {
                int removed = 0;
                @Override public void beforeTextChanged(CharSequence s, int st, int cnt, int after) {
                    removed = countNl(s, st, cnt);
                }
                @Override public void onTextChanged(CharSequence s, int st, int before, int cnt) {
                    // التحديث التزايدي: عدد الأسطر اللي اتضافت ناقص اللي اتشالت
                    lineCount += countNl(s, st, cnt) - removed;
                    removed = 0;
                    if (lineCount < 1) lineCount = 1;
                }
                @Override public void afterTextChanged(Editable s) {
                    dirty = true;
                    updateStat();
                }
            });
        }

        if (file == null || !file.exists()) {
            setText(subtitle, "ملف جديد");
            setText(stat, "الملف مش موجود");
            if (ed != null) ed.setEnabled(false);
            return;
        }
        final String content = read(file);
        if (ed != null) ed.setText(content);
        lineCount = countNl(content, 0, content.length()) + 1;
        dirty = false;
        updateStat();
    }

    /** عدد أسطر \n في نطاق محدد. */
    private static int countNl(CharSequence s, int start, int count) {
        if (s == null || count <= 0) return 0;
        int from = Math.max(0, start);
        int to = Math.min(s.length(), from + count);
        int n = 0;
        for (int i = from; i < to; i++) if (s.charAt(i) == '\n') n++;
        return n;
    }

    private void setSize(int v) {
        sizeSp = Math.max(8, Math.min(30, v));
        if (ed != null) ed.setTextSize(sizeSp);
        updateStat();
    }

    /** الشريط السفلي: الموضع + العدادات + حالة الحفظ. */
    private void updateStat() {
        if (stat == null) return;
        String pos = "سطر " + curLine + " · عمود " + curCol;
        String counts = lineCount + " سطر";
        if (ed != null) counts += " · " + ed.getText().length() + " حرف";
        counts += " · " + sizeSp + "sp";
        setText(stat, pos + " · " + counts);

        if (subtitle == null) return;
        StringBuilder sb = new StringBuilder();
        sb.append(FileTools.mime(name));
        if (file != null && file.exists()) {
            sb.append(" · ");
            sb.append(FileTools.human(file.length()));
        }
        if (binary) {
            sb.append(" · ⚠ ملف ثنائي (عرض كنص)");
        }
        if (dirty) {
            sb.append(" · ● ");
            sb.append("تعديلات مش متحفوظة");
        }
        setText(subtitle, sb.toString());
    }

    private void setText(TextView tv, String s) {
        if (tv != null) tv.setText(s == null ? "" : s);
    }

    private String read(File f) {
        try {
            FileInputStream in = new FileInputStream(f);
            ByteArrayOutputStream bo = new ByteArrayOutputStream();
            byte[] buf = new byte[32768];
            int n, total = 0;
            while ((n = in.read(buf)) > 0) {
                bo.write(buf, 0, n);
                total += n;
                if (total >= MAX_BYTES) break;
            }
            in.close();
            String txt = bo.toString("UTF-8");
            // ===== الملف ثنائي؟ بنكتشفه من محارف التحكم/NUL =====
            try {
                int ctrl = 0;
                int scan = Math.min(txt.length(), 4096);
                for (int i = 0; i < scan; i++) {
                    char ch = txt.charAt(i);
                    if (ch == 0) { binary = true; break; }
                    if (ch < 9 || (ch > 13 && ch < 32)) ctrl++;
                }
                if (!binary && scan > 0 && ctrl * 100 / scan > 5) binary = true;
            } catch (Throwable ignored) { }
            return txt;
        } catch (Throwable t) {
            return "";
        }
    }

    private void save() {
        if (ed == null) return;
        if (file == null || !file.exists()) { saveAs(); return; }
        // ===== ملف ثنائي: بنحذّر قبل ما نكتب فوقه (ممكن يبقى تالف) =====
        if (binary) {
            try {
                new AlertDialog.Builder(this)
                        .setTitle("⚠ ملف ثنائي")
                        .setMessage("الملف ده مش نص — لو حفظته كده ممكن يبقى تالف.\n"
                                + "تحب تكمل؟")
                        .setPositiveButton("احفظ برضه", (d, w) -> writeFile())
                        .setNegativeButton("إلغاء", null)
                        .show();
            } catch (Throwable ignored) { }
            return;
        }
        writeFile();
    }

    /** الكتابة على القرص. */
    private void writeFile() {
        try {
            FileOutputStream fo = new FileOutputStream(file);
            fo.write(ed.getText().toString().getBytes("UTF-8"));
            fo.close();
            dirty = false;
            updateStat();
            toast("اتحفظ ✓");
        } catch (Throwable t) {
            toast("مش قادر يحفظ — جرّب «حفظ كنسخة»");
        }
    }

    private void saveAs() {
        try {
            Intent i = new Intent(Intent.ACTION_CREATE_DOCUMENT);
            i.addCategory(Intent.CATEGORY_OPENABLE);
            i.setType("text/plain");
            i.putExtra(Intent.EXTRA_TITLE, name);
            startActivityForResult(i, REQ_SAVE_AS);
        } catch (Throwable t) {
            toast("مش قادر يفتح نافذة الحفظ");
        }
    }

    private void menu() {
        try {
            String[] items = {"نسخ الكل", "بحث واستبدال", "الانتقال لسطر…", "حفظ كنسخة",
                    "حفظ في Downloads", "تراجع", "إعادة", "معلومات الملف", "إعادة ضبط"};
            new AlertDialog.Builder(this)
                    .setItems(items, (d, which) -> {
                        if (which == 0) copyAll();
                        else if (which == 1) findReplace();
                        else if (which == 2) goToLine();
                        else if (which == 3) saveAs();
                        else if (which == 4) saveToDownloads();
                        else if (which == 5) undo();
                        else if (which == 6) redo();
                        else if (which == 7) info();
                        else if (which == 8) reload();
                    })
                    .show();
        } catch (Throwable ignored) {}
    }

    private int dp(int n) {
        return Math.round(n * getResources().getDisplayMetrics().density);
    }

    /** بحث واستبدال + الانتقال للمطابقة التالية. */
    private void findReplace() {
        if (ed == null) return;
        android.widget.LinearLayout box = new android.widget.LinearLayout(this);
        box.setOrientation(android.widget.LinearLayout.VERTICAL);
        final EditText find = new EditText(this);
        find.setHint("دوّر على");
        final EditText rep = new EditText(this);
        rep.setHint("استبدل بـ (فاضي = احذف)");
        box.addView(find);
        box.addView(rep);
        int pad = dp(12);
        box.setPadding(pad, pad, pad, 0);
        new AlertDialog.Builder(this)
                .setTitle("بحث واستبدال")
                .setView(box)
                .setPositiveButton("استبدال الكل", (d, w) -> {
                    String q = find.getText().toString();
                    if (q.isEmpty()) { toast("اكتب اللي تدور عليه"); return; }
                    String r = rep.getText().toString();
                    String t = ed.getText().toString();
                    int count = 0, idx = 0;
                    StringBuilder sb = new StringBuilder();
                    while (true) {
                        int f = t.indexOf(q, idx);
                        if (f < 0) { sb.append(t.substring(idx)); break; }
                        sb.append(t, idx, f).append(r);
                        idx = f + q.length();
                        count++;
                    }
                    if (count == 0) { toast("مفيش «" + q + "» في النص"); return; }
                    int sel = ed.getSelectionStart();
                    ed.setText(sb.toString());
                    ed.setSelection(Math.min(sel, ed.getText().length()));
                    dirty = true;
                    updateStat();
                    toast("اتستبدل " + count + " مرة ✓");
                })
                .setNeutralButton("التالي", (d, w) -> findNext(find.getText().toString()))
                .setNegativeButton("إلغاء", null)
                .show();
    }

    /** يحدّد المطابقة التالية في النص. */
    private void findNext(String q) {
        if (ed == null || q == null || q.isEmpty()) { toast("اكتب اللي تدور عليه"); return; }
        try {
            String t = ed.getText().toString();
            int from = Math.max(0, ed.getSelectionEnd());
            int f = t.indexOf(q, from);
            if (f < 0) f = t.indexOf(q, 0);           // لفّ من الأول
            if (f < 0) { toast("مفيش «" + q + "» في النص"); return; }
            ed.requestFocus();
            ed.setSelection(f, f + q.length());
            toast("سطر " + curLine);
        } catch (Throwable t) { toast("مقدرنش نكمّل البحث"); }
    }

    /** القفز لسطر بعينه. */
    private void goToLine() {
        if (ed == null) return;
        try {
            final EditText inp = new EditText(this);
            inp.setInputType(android.text.InputType.TYPE_CLASS_NUMBER);
            inp.setHint("من 1 إلى " + lineCount);
            inp.setText(String.valueOf(curLine));
            new AlertDialog.Builder(this)
                    .setTitle("الانتقال لسطر")
                    .setView(inp)
                    .setPositiveButton("روح", (d, w) -> {
                        try {
                            int want = Integer.parseInt(inp.getText().toString().trim());
                            if (want < 1) want = 1;
                            if (want > lineCount) want = lineCount;
                            jumpToLine(want);
                        } catch (Throwable ignored) {
                            toast("اكتب رقم سطر صحيح");
                        }
                    })
                    .setNegativeButton("إلغاء", null)
                    .show();
        } catch (Throwable ignored) {}
    }

    /** ينقل المؤشر لبداية السطر المطلوب. */
    private void jumpToLine(int want) {
        try {
            String t = ed.getText().toString();
            int line = 1;
            int idx = 0;
            for (int i = 0; i < t.length() && line < want; i++) {
                if (t.charAt(i) == '\n') { line++; idx = i + 1; }
            }
            ed.requestFocus();
            ed.setSelection(idx);
        } catch (Throwable t) { toast("مقدرنش ننتقل"); }
    }

    /** تراجع (لو الجهاز بيدعمه). */
    private void undo() {
        if (ed == null) return;
        try {
            if (ed.onTextContextMenuItem(android.R.id.undo)) { dirty = true; updateStat(); toast("تراجع ↩"); }
            else toast("مفيش تراجع متاح");
        } catch (Throwable t) { toast("التراجع مش مدعوم هنا"); }
    }

    /** إعادة (لو الجهاز بيدعمها). */
    private void redo() {
        if (ed == null) return;
        try {
            if (ed.onTextContextMenuItem(android.R.id.redo)) { dirty = true; updateStat(); toast("إعادة ↪"); }
            else toast("مفيش إعادة متاحة");
        } catch (Throwable t) { toast("الإعادة مش مدعومة هنا"); }
    }

    /** يحفظ نسخة في مجلد Downloads العام (شوفها من أي تطبيق). */
    private void saveToDownloads() {
        if (ed == null) return;
        try {
            String nm = name;
            if (nm == null || nm.isEmpty()) nm = "ملف.txt";
            if (!nm.contains(".")) nm = nm + ".txt";
            byte[] data = ed.getText().toString().getBytes("UTF-8");
            if (android.os.Build.VERSION.SDK_INT >= 29) {
                android.content.ContentValues v = new android.content.ContentValues();
                v.put(android.provider.MediaStore.MediaColumns.DISPLAY_NAME, nm);
                v.put(android.provider.MediaStore.MediaColumns.MIME_TYPE, FileTools.mime(nm));
                v.put(android.provider.MediaStore.MediaColumns.RELATIVE_PATH,
                        android.os.Environment.DIRECTORY_DOWNLOADS);
                Uri u = getContentResolver().insert(
                        android.provider.MediaStore.Downloads.EXTERNAL_CONTENT_URI, v);
                if (u == null) { toast("❌ فشل الحفظ"); return; }
                OutputStream os = getContentResolver().openOutputStream(u);
                if (os == null) { toast("❌ فشل الحفظ"); return; }
                os.write(data);
                os.flush();
                os.close();
            } else {
                File dir = android.os.Environment.getExternalStoragePublicDirectory(
                        android.os.Environment.DIRECTORY_DOWNLOADS);
                if (dir == null || !(dir.exists() || dir.mkdirs())) { toast("❌ فشل الحفظ"); return; }
                FileOutputStream fo = new FileOutputStream(new File(dir, nm));
                fo.write(data);
                fo.close();
            }
            dirty = false;
            updateStat();
            toast("✅ اتحفظ في Downloads");
        } catch (Throwable t) {
            toast("❌ فشل الحفظ");
        }
    }

    private void copyAll() {
        try {
            if (ed == null) return;
            android.content.ClipboardManager cm =
                    (android.content.ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
            cm.setPrimaryClip(android.content.ClipData.newPlainText("mode", ed.getText().toString()));
            toast("اتنسخ ✓");
        } catch (Throwable ignored) {}
    }

    private void info() {
        try {
            long len = file != null && file.exists() ? file.length() : 0;
            String msg = "الاسم: " + name + "\n"
                    + "الحجم: " + FileTools.human(len) + "\n"
                    + "النوع: " + FileTools.mime(name) + "\n"
                    + "الأسطر: " + lineCount + "\n"
                    + "المسار: " + (file != null ? file.getAbsolutePath() : "—");
            new AlertDialog.Builder(this).setTitle("معلومات الملف").setMessage(msg).show();
        } catch (Throwable ignored) {}
    }

    private void reload() {
        if (file == null || !file.exists()) return;
        if (ed != null) ed.setText(read(file));
        dirty = false;
        updateStat();
    }

    private void confirmExit() {
        if (!dirty) { finish(); return; }
        try {
            new AlertDialog.Builder(this)
                    .setTitle("فيه تعديلات مش متحفوظة")
                    .setMessage("تحب تحفظ قبل ما تقفل؟")
                    .setPositiveButton("احفظ", (d, w) -> { save(); finish(); })
                    .setNegativeButton("اقفل", (d, w) -> finish())
                    .setNeutralButton("ارجع", null)
                    .show();
        } catch (Throwable t) {
            finish();
        }
    }

    private void toast(String s) {
        try {
            android.widget.Toast.makeText(this, s, android.widget.Toast.LENGTH_SHORT).show();
        } catch (Throwable ignored) {}
    }

    @Override
    protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if (req != REQ_SAVE_AS) return;
        if (res != RESULT_OK || data == null || data.getData() == null) return;
        try {
            Uri u = data.getData();
            OutputStream os = getContentResolver().openOutputStream(u, "wt");
            if (os == null) os = getContentResolver().openOutputStream(u);
            if (os == null) { toast("فشل الحفظ"); return; }
            os.write(ed.getText().toString().getBytes("UTF-8"));
            os.flush();
            os.close();
            toast("اتحفظ نسخة ✓");
        } catch (Throwable t) {
            toast("فشل الحفظ");
        }
    }

    @Override
    public void onBackPressed() {
        confirmExit();
    }
}
