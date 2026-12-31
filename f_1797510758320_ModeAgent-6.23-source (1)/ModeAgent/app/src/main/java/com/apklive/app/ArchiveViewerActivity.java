package com.apklive.app;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.Enumeration;
import java.util.List;
import java.util.Locale;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/** مستعرض ZIP داخلي: بحث وتصنيف وفرز، ثم استخراج آمن لملف واحد وإرفاقه للمحادثة. */
public class ArchiveViewerActivity extends Activity {
    private static final int MAX_ENTRIES = 10000;
    private static final int MAX_RENDERED = 300;
    // ألوان الشاشة بقت من الثيم النشط (كانت ثابتة غامقة على أي ثيم)
    private int BG, PANEL, MUTED, ACCENT, TEXT;

    private File archive;
    private LinearLayout list;
    private EditText searchInput;
    private TextView summary, status, resultCount;
    private Button sortButton;
    private final Handler searchHandler = new Handler(Looper.getMainLooper());
    private Runnable pendingSearch;
    private final List<ZipEntry> entries = new ArrayList<>();
    private String activeFilter = "all";
    private boolean sortBySize = false;
    private boolean truncated = false;
    private long totalBytes = 0;

    @Override protected void attachBaseContext(Context base) {
        super.attachBaseContext(Tr.wrap(base));
    }

    @Override public void onCreate(Bundle b) {
        super.onCreate(b);
        UiKit.applyTheme(this);
        BG = UiKit.color(this, "cBg", Color.rgb(8, 12, 18));
        PANEL = UiKit.color(this, "cSurface", Color.rgb(19, 27, 38));
        MUTED = UiKit.color(this, "cMuted2", Color.rgb(155, 170, 190));
        ACCENT = UiKit.color(this, "cNeon", Color.rgb(92, 151, 255));
        TEXT = UiKit.color(this, "cText", Color.WHITE);
        String path = getIntent().getStringExtra("path");
        archive = new File(path == null ? "" : path);
        buildUi();
        loadEntries();
    }

    private void buildUi() {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(BG);
        root.setPadding(dp(16), dp(12), dp(16), dp(10));
        root.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);

        LinearLayout top = new LinearLayout(this);
        top.setGravity(Gravity.CENTER_VERTICAL);
        TextView icon = label("🗜", 22, TEXT);
        icon.setPadding(0, 0, dp(10), 0);
        top.addView(icon);
        TextView title = label(Tr.t("مستعرض الأرشيف"), 20, TEXT);
        title.setTypeface(null, Typeface.BOLD);
        top.addView(title, new LinearLayout.LayoutParams(0, -2, 1));
        Button close = button(Tr.t("إغلاق"), false);
        close.setOnClickListener(v -> finish());
        top.addView(close, new LinearLayout.LayoutParams(-2, dp(42)));
        root.addView(top);

        LinearLayout hero = new LinearLayout(this);
        hero.setOrientation(LinearLayout.VERTICAL);
        hero.setPadding(dp(15), dp(13), dp(15), dp(13));
        hero.setBackground(rounded(Color.rgb(21, 38, 61), dp(16), Color.rgb(42, 68, 103)));
        LinearLayout.LayoutParams heroLp = new LinearLayout.LayoutParams(-1, -2);
        heroLp.topMargin = dp(14);
        root.addView(hero, heroLp);
        TextView archiveName = label(archive.getName().isEmpty() ? Tr.t("ملف الأرشيف") : archive.getName(), 15, TEXT);
        archiveName.setTypeface(null, Typeface.BOLD);
        archiveName.setMaxLines(2);
        hero.addView(archiveName);
        summary = label(Tr.t("جارٍ فحص محتويات الأرشيف…"), 12, Color.rgb(205, 218, 235));
        summary.setPadding(0, dp(7), 0, 0);
        hero.addView(summary);

        searchInput = new EditText(this);
        searchInput.setSingleLine(true);
        searchInput.setTextSize(14);
        searchInput.setTextColor(TEXT);
        searchInput.setHintTextColor(MUTED);
        searchInput.setHint(Tr.t("ابحث باسم الملف أو المجلد…"));
        searchInput.setPadding(dp(13), 0, dp(13), 0);
        searchInput.setBackground(rounded(Color.rgb(18, 24, 34), dp(12), Color.rgb(40, 51, 67)));
        LinearLayout.LayoutParams searchLp = new LinearLayout.LayoutParams(-1, dp(48));
        searchLp.topMargin = dp(12);
        root.addView(searchInput, searchLp);
        searchInput.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) { }
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) {
                if (pendingSearch != null) searchHandler.removeCallbacks(pendingSearch);
                pendingSearch = ArchiveViewerActivity.this::renderEntries;
                searchHandler.postDelayed(pendingSearch, 180);
            }
            @Override public void afterTextChanged(Editable s) { }
        });

        HorizontalScrollView filtersScroll = new HorizontalScrollView(this);
        filtersScroll.setHorizontalScrollBarEnabled(false);
        LinearLayout filters = new LinearLayout(this);
        filters.setGravity(Gravity.CENTER_VERTICAL);
        addFilter(filters, "الكل", "all");
        addFilter(filters, "مستندات", "docs");
        addFilter(filters, "صور ووسائط", "media");
        addFilter(filters, "كود", "code");
        addFilter(filters, "أخرى", "other");
        filtersScroll.addView(filters);
        LinearLayout.LayoutParams filtersLp = new LinearLayout.LayoutParams(-1, dp(44));
        filtersLp.topMargin = dp(7);
        root.addView(filtersScroll, filtersLp);

        LinearLayout controls = new LinearLayout(this);
        controls.setGravity(Gravity.CENTER_VERTICAL);
        resultCount = label("", 12, MUTED);
        controls.addView(resultCount, new LinearLayout.LayoutParams(0, -2, 1));
        sortButton = button(sortLabel(), false);
        sortButton.setOnClickListener(v -> {
            sortBySize = !sortBySize;
            sortButton.setText(sortLabel());
            renderEntries();
        });
        controls.addView(sortButton, new LinearLayout.LayoutParams(-2, dp(38)));
        root.addView(controls);

        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        list.setPadding(0, dp(5), 0, dp(8));
        scroll.addView(list);
        LinearLayout.LayoutParams scrollLp = new LinearLayout.LayoutParams(-1, 0, 1);
        scrollLp.topMargin = dp(4);
        root.addView(scroll, scrollLp);

        status = label("", 12, MUTED);
        status.setVisibility(View.GONE);
        status.setGravity(Gravity.CENTER);
        status.setPadding(dp(8), dp(8), dp(8), dp(8));
        root.addView(status, new LinearLayout.LayoutParams(-1, -2));

        TextView footer = label(Tr.t("اختر الملف المطلوب ثم اضغط إرفاق لإضافته إلى المحادثة"), 11, MUTED);
        footer.setGravity(Gravity.CENTER);
        footer.setPadding(0, dp(5), 0, 0);
        root.addView(footer);
        setContentView(root);
    }

    private void addFilter(LinearLayout parent, String title, String id) {
        Button chip = button(Tr.t(title), false);
        chip.setTag(id);
        chip.setOnClickListener(v -> {
            activeFilter = id;
            updateFilterAppearance(parent);
            renderEntries();
        });
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, dp(34));
        lp.setMargins(0, 0, dp(7), 0);
        parent.addView(chip, lp);
        chip.setSelected("all".equals(id));
        updateChip(chip, "all".equals(id));
    }

    private void updateFilterAppearance(LinearLayout parent) {
        for (int i = 0; i < parent.getChildCount(); i++) {
            View v = parent.getChildAt(i);
            if (!(v instanceof Button)) continue;
            boolean selected = activeFilter.equals(String.valueOf(v.getTag()));
            v.setSelected(selected);
            updateChip((Button) v, selected);
        }
    }

    private void updateChip(Button chip, boolean selected) {
        chip.setBackground(rounded(selected ? Color.rgb(39, 85, 148) : Color.rgb(24, 32, 44),
                dp(18), selected ? Color.rgb(85, 145, 226) : Color.rgb(48, 60, 77)));
        chip.setTextColor(selected ? TEXT : Color.rgb(195, 207, 222));
    }

    private String sortLabel() {
        return Tr.t("الترتيب") + ": " + Tr.t(sortBySize ? "الحجم" : "الاسم");
    }

    private void loadEntries() {
        if (!archive.exists() || !archive.isFile()) {
            showEmpty(Tr.t("لا يمكن قراءة الأرشيف"));
            return;
        }
        status.setVisibility(View.VISIBLE);
        status.setText(Tr.t("جارٍ فحص محتويات الأرشيف…"));
        new Thread(() -> {
            List<ZipEntry> found = new ArrayList<>();
            long bytes = 0;
            boolean cut = false;
            try (ZipFile z = new ZipFile(archive)) {
                Enumeration<? extends ZipEntry> en = z.entries();
                while (en.hasMoreElements()) {
                    ZipEntry e = en.nextElement();
                    if (e.isDirectory()) continue;
                    if (found.size() >= MAX_ENTRIES) { cut = true; break; }
                    found.add(e);
                    if (e.getSize() > 0 && Long.MAX_VALUE - bytes > e.getSize()) bytes += e.getSize();
                }
                final long total = bytes;
                final boolean limited = cut;
                runOnUiThread(() -> {
                    entries.clear();
                    entries.addAll(found);
                    totalBytes = total;
                    truncated = limited;
                    status.setVisibility(limited ? View.VISIBLE : View.GONE);
                    if (limited) status.setText(Tr.t("تم عرض أول 10,000 ملف لتسريع التصفح"));
                    summary.setText(String.format(Locale.getDefault(), "%s · %s",
                            String.format(Locale.getDefault(), Tr.t("%d ملف"), entries.size()),
                            FileTools.human(totalBytes)));
                    renderEntries();
                });
            } catch (Throwable t) {
                runOnUiThread(() -> showEmpty(Tr.t("الأرشيف تالف أو غير مدعوم")));
            }
        }, "zip-list").start();
    }

    private void renderEntries() {
        if (list == null) return;
        list.removeAllViews();
        String query = searchInput == null || searchInput.getText() == null
                ? "" : searchInput.getText().toString().trim().toLowerCase(Locale.ROOT);
        List<ZipEntry> visible = new ArrayList<>();
        for (ZipEntry e : entries) {
            String name = e.getName() == null ? "" : e.getName();
            if (!query.isEmpty() && !name.toLowerCase(Locale.ROOT).contains(query)) continue;
            if (!matchesFilter(name, activeFilter)) continue;
            visible.add(e);
        }
        Collections.sort(visible, new Comparator<ZipEntry>() {
            @Override public int compare(ZipEntry a, ZipEntry b) {
                if (sortBySize) return Long.compare(b.getSize(), a.getSize());
                return a.getName().compareToIgnoreCase(b.getName());
            }
        });
        int matchCount = visible.size();
        boolean renderLimited = matchCount > MAX_RENDERED;
        if (renderLimited) visible = new ArrayList<>(visible.subList(0, MAX_RENDERED));
        resultCount.setText(String.format(Locale.getDefault(), "%s: %d%s / %d",
                Tr.t("النتائج"), matchCount,
                renderLimited ? " · " + Tr.t("يعرض أول 300") : "", entries.size()));
        if (status != null && !truncated) {
            status.setVisibility(renderLimited ? View.VISIBLE : View.GONE);
            if (renderLimited) status.setText(Tr.t("استخدم البحث لتضييق القائمة المعروضة"));
        }
        if (visible.isEmpty()) {
            addEmptyCard(entries.isEmpty() ? Tr.t("الأرشيف فارغ") : Tr.t("لا توجد ملفات تطابق البحث"),
                    entries.isEmpty() ? Tr.t("جرّب أرشيفًا آخر أو تحقق من الملف") : Tr.t("غيّر كلمات البحث أو نوع الملف"));
            return;
        }
        String lastFolder = null;
        for (ZipEntry entry : visible) {
            String folder = parentPath(entry.getName());
            if (!folder.equals(lastFolder)) {
                addFolderHeading(folder);
                lastFolder = folder;
            }
            entryCard(entry);
        }
    }

    private void addFolderHeading(String folder) {
        TextView heading = label("▸  " + (folder.isEmpty() ? Tr.t("المجلد الرئيسي") : folder), 12,
                Color.rgb(137, 174, 225));
        heading.setTypeface(null, Typeface.BOLD);
        heading.setPadding(dp(5), dp(12), dp(5), dp(6));
        list.addView(heading);
    }

    private void entryCard(ZipEntry entry) {
        LinearLayout card = new LinearLayout(this);
        card.setGravity(Gravity.CENTER_VERTICAL);
        card.setPadding(dp(11), dp(10), dp(10), dp(10));
        card.setBackground(rounded(PANEL, dp(13), Color.rgb(37, 48, 64)));
        LinearLayout.LayoutParams cardLp = new LinearLayout.LayoutParams(-1, -2);
        cardLp.bottomMargin = dp(7);

        TextView fileIcon = label(fileIcon(entry.getName()), 23, TEXT);
        fileIcon.setGravity(Gravity.CENTER);
        card.addView(fileIcon, new LinearLayout.LayoutParams(dp(38), dp(42)));

        LinearLayout details = new LinearLayout(this);
        details.setOrientation(LinearLayout.VERTICAL);
        details.setPadding(dp(9), 0, dp(8), 0);
        card.addView(details, new LinearLayout.LayoutParams(0, -2, 1));
        String base = new File(entry.getName()).getName();
        TextView name = label(base, 13, TEXT);
        name.setTypeface(null, Typeface.BOLD);
        name.setMaxLines(2);
        name.setTextDirection(View.TEXT_DIRECTION_FIRST_STRONG);
        details.addView(name);
        String folder = parentPath(entry.getName());
        TextView path = label(folder.isEmpty() ? Tr.t("المجلد الرئيسي") : folder, 10, MUTED);
        path.setMaxLines(1);
        path.setEllipsize(android.text.TextUtils.TruncateAt.END);
        details.addView(path);
        TextView meta = label(FileTools.human(Math.max(0, entry.getSize()))
                + compressionInfo(entry), 10, Color.rgb(132, 151, 174));
        details.addView(meta);

        Button attach = button(Tr.t("إرفاق"), true);
        attach.setOnClickListener(v -> extractAndReturn(entry));
        card.addView(attach, new LinearLayout.LayoutParams(-2, dp(40)));
        card.setContentDescription(base + " · " + FileTools.human(Math.max(0, entry.getSize())));
        list.addView(card, cardLp);
    }

    private String compressionInfo(ZipEntry entry) {
        long compressed = entry.getCompressedSize();
        long size = entry.getSize();
        if (compressed <= 0 || size <= 0 || compressed >= size) return "";
        int pct = (int) Math.min(99, Math.max(0,
                ((double) (size - compressed) * 100d) / (double) size));
        return " · " + pct + "% " + Tr.t("ضغط");
    }

    private boolean matchesFilter(String name, String filter) {
        if ("all".equals(filter)) return true;
        String ext = extension(name);
        if ("media".equals(filter)) return in(ext, "png", "jpg", "jpeg", "gif", "webp", "bmp", "svg", "heic", "avif", "mp3", "wav", "ogg", "m4a", "mp4", "mkv", "mov", "webm");
        if ("docs".equals(filter)) return in(ext, "pdf", "txt", "md", "doc", "docx", "xls", "xlsx", "ppt", "pptx", "rtf", "odt", "ods", "csv", "json", "xml");
        if ("code".equals(filter)) return in(ext, "java", "kt", "kts", "py", "js", "ts", "html", "css", "xml", "gradle", "properties", "sh", "c", "cpp", "h", "hpp", "go", "rs", "swift", "dart", "yaml", "yml", "toml");
        return "other".equals(filter) && !matchesFilter(name, "media")
                && !matchesFilter(name, "docs") && !matchesFilter(name, "code");
    }

    private boolean in(String value, String... choices) {
        for (String choice : choices) if (choice.equals(value)) return true;
        return false;
    }

    private String extension(String name) {
        int slash = name.lastIndexOf('/');
        int dot = name.lastIndexOf('.');
        return dot <= slash ? "" : name.substring(dot + 1).toLowerCase(Locale.ROOT);
    }

    private String fileIcon(String name) {
        String ext = extension(name);
        if (in(ext, "png", "jpg", "jpeg", "gif", "webp", "bmp", "svg", "heic")) return "🖼";
        if (in(ext, "mp3", "wav", "ogg", "m4a", "mp4", "mkv", "mov", "webm")) return "🎞";
        if (in(ext, "pdf", "doc", "docx", "xls", "xlsx", "ppt", "pptx", "txt", "md")) return "📄";
        if (in(ext, "java", "kt", "py", "js", "ts", "html", "css", "xml", "gradle", "json", "sh")) return "⌘";
        if (in(ext, "apk", "aab")) return "📦";
        return "📃";
    }

    private String parentPath(String name) {
        if (name == null) return "";
        int slash = name.lastIndexOf('/');
        return slash < 0 ? "" : name.substring(0, slash + 1);
    }

    private void extractAndReturn(ZipEntry chosen) {
        if (chosen == null || chosen.getSize() > 536870912L) {
            new AlertDialog.Builder(this)
                    .setTitle(Tr.t("ملف كبير جدًا"))
                    .setMessage(Tr.t("حجم الملف يتجاوز حد الاستخراج الآمن البالغ 512 ميجابايت."))
                    .setPositiveButton(Tr.t("حسنًا"), null).show();
            return;
        }
        status.setVisibility(View.VISIBLE);
        status.setText(Tr.t("جارٍ استخراج الملف…"));
        new Thread(() -> {
            File out = null;
            try (ZipFile z = new ZipFile(archive); InputStream in = z.getInputStream(chosen)) {
                String safe = new File(chosen.getName()).getName();
                if (safe.isEmpty()) safe = "archive-file";
                out = new File(ApkProvider.dir(this), "zip_" + System.currentTimeMillis() + "_" + safe);
                try (FileOutputStream fo = new FileOutputStream(out)) {
                    byte[] buf = new byte[32768];
                    int n;
                    long written = 0;
                    while ((n = in.read(buf)) > 0) {
                        written += n;
                        if (written > 536870912L) throw new java.io.IOException("entry exceeds extraction limit");
                        fo.write(buf, 0, n);
                    }
                }
                Uri uri = Uri.parse("content://" + ApkProvider.AUTHORITY + "/" + out.getName());
                Intent result = new Intent();
                result.setData(uri);
                result.putExtra("name", safe);
                result.putExtra("mime", FileTools.mime(safe));
                runOnUiThread(() -> {
                    setResult(RESULT_OK, result);
                    finish();
                });
            } catch (Throwable t) {
                if (out != null) try { out.delete(); } catch (Throwable ignored) { }
                runOnUiThread(() -> {
                    status.setText(Tr.t("تعذّر استخراج الملف؛ قد يكون تالفًا أو أكبر من الحد الآمن"));
                    status.setTextColor(Color.rgb(255, 161, 128));
                });
            }
        }, "zip-extract").start();
    }

    private void showEmpty(String message) {
        if (status != null) status.setVisibility(View.GONE);
        if (summary != null) summary.setText(Tr.t("تعذر قراءة بيانات الأرشيف"));
        addEmptyCard(message, Tr.t("تأكد أن الملف ZIP صالح وغير تالف"));
    }

    private void addEmptyCard(String title, String subtitle) {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setGravity(Gravity.CENTER);
        card.setPadding(dp(20), dp(28), dp(20), dp(28));
        card.setBackground(rounded(PANEL, dp(15), Color.rgb(37, 48, 64)));
        TextView main = label("📂  " + title, 15, TEXT);
        main.setTypeface(null, Typeface.BOLD);
        main.setGravity(Gravity.CENTER);
        card.addView(main);
        TextView help = label(subtitle, 12, MUTED);
        help.setGravity(Gravity.CENTER);
        help.setPadding(0, dp(8), 0, 0);
        card.addView(help);
        list.addView(card, new LinearLayout.LayoutParams(-1, -2));
    }

    private GradientDrawable rounded(int color, int radius, int stroke) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(color);
        d.setCornerRadius(radius);
        d.setStroke(dp(1), stroke);
        return d;
    }

    private TextView label(String text, float size, int color) {
        TextView v = new TextView(this);
        v.setText(text);
        v.setTextSize(size);
        v.setTextColor(color);
        v.setGravity(Gravity.CENTER_VERTICAL);
        return v;
    }

    private Button button(String text, boolean primary) {
        Button b = new Button(this);
        b.setText(text);
        b.setTextSize(primary ? 12 : 11);
        b.setAllCaps(false);
        b.setMinWidth(0);
        b.setMinimumWidth(0);
        b.setPadding(dp(primary ? 11 : 10), 0, dp(primary ? 11 : 10), 0);
        b.setTextColor(primary ? TEXT : Color.rgb(205, 217, 233));
        b.setBackground(rounded(primary ? Color.rgb(40, 105, 190) : Color.rgb(25, 34, 47),
                dp(11), primary ? Color.rgb(83, 148, 225) : Color.rgb(48, 62, 82)));
        return b;
    }

    private int dp(int n) {
        return (int) (n * getResources().getDisplayMetrics().density + 0.5f);
    }
}
