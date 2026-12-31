package com.apklive.app;

import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.graphics.pdf.PdfDocument;
import android.text.Layout;
import android.text.SpannableStringBuilder;
import android.text.StaticLayout;
import android.text.TextDirectionHeuristics;
import android.text.TextPaint;
import android.text.style.ForegroundColorSpan;
import android.text.style.RelativeSizeSpan;
import android.text.style.StyleSpan;

import java.io.File;
import java.io.FileOutputStream;
import java.util.List;
import java.util.UUID;

/** Builds a readable, paginated PDF transcript without external libraries. */
final class ConversationPdfExporter {
    private static final int PAGE_W = 595;
    private static final int PAGE_H = 842;
    private static final int MARGIN = 42;
    private static final int TOP = 56;
    private static final int BOTTOM = 48;
    private static final int MAX_CHARS = 300_000;

    private ConversationPdfExporter() { }

    static File create(File cacheDir, String title, String conversationId,
                       List<MainActivity.Msg> messages) {
        PdfDocument document = null;
        File output = null;
        try {
            if (cacheDir == null || messages == null) return null;
            File dir = new File(cacheDir, "conversation-pdf");
            if (!dir.exists() && !dir.mkdirs()) return null;
            output = new File(dir, "conversation-" + UUID.randomUUID() + ".pdf");

            SpannableStringBuilder content = new SpannableStringBuilder();
            String heading = (title == null || title.trim().isEmpty()) ? "محادثة" : title.trim();
            appendStyled(content, "Mode Agent\n", 1.35f, Color.rgb(16, 115, 91), true);
            appendStyled(content, heading + "\n", 1.15f, Color.rgb(26, 36, 48), true);
            appendStyled(content, "معرّف المحادثة: " + (conversationId == null ? "" : conversationId)
                    + "\n\n", 0.82f, Color.rgb(100, 112, 124), false);

            int included = 0;
            for (MainActivity.Msg message : messages) {
                if (message == null) continue;
                String text = message.text == null ? "" : message.text.trim();
                String kind = message.t == null ? "" : message.t;
                if (text.isEmpty() || !("user".equals(kind) || "ai".equals(kind)
                        || "tool".equals(kind) || "note".equals(kind) || "reason".equals(kind)))
                    continue;
                if (content.length() + text.length() > MAX_CHARS) {
                    content.append("\n\n[تم اختصار التصدير لحماية الذاكرة؛ المحادثة أطول من الحد الآمن.]\n");
                    break;
                }
                String role;
                int color;
                if ("user".equals(kind)) { role = "أنت"; color = Color.rgb(25, 107, 87); }
                else if ("ai".equals(kind)) { role = "الوكيل"; color = Color.rgb(39, 91, 155); }
                else if ("tool".equals(kind)) {
                    String tool = message.toolName == null || message.toolName.isEmpty()
                            ? "أداة" : message.toolName;
                    role = "نتيجة الأداة · " + tool;
                    color = Color.rgb(115, 82, 30);
                } else if ("reason".equals(kind)) { role = "تفكير الوكيل"; color = Color.rgb(94, 82, 126); }
                else { role = "ملاحظة"; color = Color.rgb(90, 100, 110); }
                appendStyled(content, role + "\n", 0.9f, color, true);
                content.append(text).append("\n\n");
                included++;
            }
            if (included == 0) content.append("لا توجد رسائل نصية محفوظة في هذه المحادثة.\n");

            TextPaint textPaint = new TextPaint(Paint.ANTI_ALIAS_FLAG | Paint.SUBPIXEL_TEXT_FLAG);
            textPaint.setColor(Color.rgb(35, 42, 50));
            textPaint.setTextSize(11.5f);
            textPaint.setTypeface(Typeface.create("sans-serif", Typeface.NORMAL));
            int textWidth = PAGE_W - MARGIN * 2;
            StaticLayout layout = StaticLayout.Builder.obtain(content, 0, content.length(),
                            textPaint, textWidth)
                    .setAlignment(Layout.Alignment.ALIGN_NORMAL)
                    .setTextDirection(TextDirectionHeuristics.FIRSTSTRONG_RTL)
                    .setLineSpacing(1.5f, 1.12f)
                    .setIncludePad(true)
                    .build();

            int contentHeight = PAGE_H - TOP - BOTTOM;
            int pageCount = Math.max(1, (layout.getHeight() + contentHeight - 1) / contentHeight);
            document = new PdfDocument();
            Paint rule = new Paint(Paint.ANTI_ALIAS_FLAG);
            rule.setColor(Color.rgb(218, 225, 231));
            rule.setStrokeWidth(1f);
            Paint footer = new Paint(Paint.ANTI_ALIAS_FLAG);
            footer.setColor(Color.rgb(110, 120, 130));
            footer.setTextSize(9f);

            for (int pageNumber = 0; pageNumber < pageCount; pageNumber++) {
                PdfDocument.Page page = document.startPage(new PdfDocument.PageInfo.Builder(
                        PAGE_W, PAGE_H, pageNumber + 1).create());
                Canvas canvas = page.getCanvas();
                canvas.drawColor(Color.WHITE);
                canvas.drawLine(MARGIN, 34, PAGE_W - MARGIN, 34, rule);
                int offset = pageNumber * contentHeight;
                canvas.save();
                canvas.clipRect(MARGIN, TOP, PAGE_W - MARGIN, PAGE_H - BOTTOM);
                canvas.translate(MARGIN, TOP - offset);
                layout.draw(canvas);
                canvas.restore();
                canvas.drawLine(MARGIN, PAGE_H - 31, PAGE_W - MARGIN, PAGE_H - 31, rule);
                canvas.drawText((pageNumber + 1) + " / " + pageCount,
                        PAGE_W - MARGIN - 42, PAGE_H - 14, footer);
                document.finishPage(page);
            }
            try (FileOutputStream stream = new FileOutputStream(output)) {
                document.writeTo(stream);
                stream.flush();
            }
            return output.length() > 0 ? output : null;
        } catch (Throwable failure) {
            if (output != null) try { output.delete(); } catch (Throwable ignored) { }
            return null;
        } finally {
            if (document != null) try { document.close(); } catch (Throwable ignored) { }
        }
    }

    private static void appendStyled(SpannableStringBuilder target, String text,
                                     float scale, int color, boolean bold) {
        int start = target.length();
        target.append(text);
        int end = target.length();
        target.setSpan(new RelativeSizeSpan(scale), start, end, 0);
        target.setSpan(new ForegroundColorSpan(color), start, end, 0);
        if (bold) target.setSpan(new StyleSpan(Typeface.BOLD), start, end, 0);
    }
}
