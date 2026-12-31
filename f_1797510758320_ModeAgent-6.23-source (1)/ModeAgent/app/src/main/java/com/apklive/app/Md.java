package com.apklive.app;

import android.graphics.Color;
import android.graphics.Typeface;
import android.text.Spannable;
import android.text.SpannableStringBuilder;
import android.text.style.BackgroundColorSpan;
import android.text.style.BulletSpan;
import android.text.style.RelativeSizeSpan;
import android.text.style.StrikethroughSpan;
import android.text.style.StyleSpan;
import android.text.style.TypefaceSpan;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * عرض بسيط ومرتّب لرد الوكيل: يشيل علامات Markdown الخام (** # ` - …)
 * ويحوّلها لتنسيق حقيقي (عريض · مائل · كود · عناوين · نقاط · شطب).
 * بدون أي مكتبة خارجية.
 */
public final class Md {

    private static final Pattern BOLD   = Pattern.compile("\\*\\*(.+?)\\*\\*", Pattern.DOTALL);
    private static final Pattern ITAL   = Pattern.compile("(?<!\\*)\\*([^*\\n]+?)\\*(?!\\*)");
    private static final Pattern UNDER  = Pattern.compile("(?<!_)_([^_\\n]+?)_(?!_)");
    private static final Pattern STRIKE = Pattern.compile("~~(.+?)~~", Pattern.DOTALL);
    private static final Pattern CODE   = Pattern.compile("`([^`\\n]+)`");
    private static final Pattern HEAD   = Pattern.compile("(?m)^\\s{0,3}#{1,6}\\s+(.*)$");
    private static final Pattern BULLET = Pattern.compile("(?m)^\\s*[-*•]\\s+");
    private static final Pattern HR     = Pattern.compile("(?m)^\\s*([-*_])\\1{2,}\\s*$");
    private static final Pattern LONGTICK = Pattern.compile("```[a-zA-Z0-9]*\\n?([\\s\\S]*?)```");

    private Md() { }

    public static CharSequence render(CharSequence raw) {
        if (raw == null) return "";
        String s = raw.toString();
        if (s.isEmpty()) return s;

        // كتل الكود الثلاثية: نعرضها كنص عادي من غير علامات ``` وبلون خفيف
        s = LONGTICK.matcher(s).replaceAll("$1");

        // عناوين: نشيل # ونخلّي السطر عنوان
        s = HEAD.matcher(s).replaceAll("$1");

        // نقاط: - أو * في أول السطر → •
        s = BULLET.matcher(s).replaceAll("• ");

        // خط فاصل
        s = HR.matcher(s).replaceAll("");

        SpannableStringBuilder b = new SpannableStringBuilder(s);

        apply(b, CODE, 0);
        apply(b, BOLD, 1);
        apply(b, STRIKE, 2);
        apply(b, UNDER, 3);
        apply(b, ITAL, 3);

        // أي نجوم متبقية من Markdown مكسور تتشال — بالحذف في المكان
        // (SpannableStringBuilder بيعدّل مواضع السبانات لوحده، فالتنسيق بيفضل سليم)
        dropAll(b, "**");
        dropAll(b, "~~");
        return b;
    }

    private static void dropAll(SpannableStringBuilder b, String token) {
        int i;
        while ((i = b.toString().indexOf(token)) >= 0) {
            b.delete(i, i + token.length());
        }
    }

    /** يطبّق تنسيق لنوع واحد ويشيل علاماته. */
    private static void apply(SpannableStringBuilder b, Pattern p, int kind) {
        Matcher m = p.matcher(b);
        java.util.List<int[]> ranges = new java.util.ArrayList<>();
        java.util.List<String> texts = new java.util.ArrayList<>();
        while (m.find()) {
            ranges.add(new int[]{m.start(), m.end()});
            texts.add(m.group(1));
        }
        for (int i = ranges.size() - 1; i >= 0; i--) {
            int[] r = ranges.get(i);
            String txt = texts.get(i);
            b.replace(r[0], r[1], txt);
            int st = r[0], en = r[0] + txt.length();
            switch (kind) {
                case 0: b.setSpan(new TypefaceSpan("monospace"), st, en, Spannable.SPAN_EXCLUSIVE_EXCLUSIVE);
                        b.setSpan(new BackgroundColorSpan(0x22888888), st, en, Spannable.SPAN_EXCLUSIVE_EXCLUSIVE);
                        break;
                case 1: b.setSpan(new StyleSpan(Typeface.BOLD), st, en, Spannable.SPAN_EXCLUSIVE_EXCLUSIVE);
                        break;
                case 2: b.setSpan(new StrikethroughSpan(), st, en, Spannable.SPAN_EXCLUSIVE_EXCLUSIVE);
                        break;
                default: b.setSpan(new StyleSpan(Typeface.ITALIC), st, en, Spannable.SPAN_EXCLUSIVE_EXCLUSIVE);
                        break;
            }
        }
    }
}
