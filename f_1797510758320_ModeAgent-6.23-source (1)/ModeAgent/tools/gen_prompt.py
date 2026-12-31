#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""يولّد AgentPrompt.java من ملفات prompts/*.txt

كل قسم (##) بيتولّد مصفوفة String مستقلة — عشان كل method في الـ class
يفضل تحت حد الـ 64KB اللي الدايليوم بيسمح بيه.
"""
import io, os, sys, re

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
PROMPTS = os.path.join(ROOT, 'prompts')
OUT = os.path.join(ROOT, 'app/src/main/java/com/apklive/app/AgentPrompt.java')

def read_parts(names):
    """بيرجّع نص مجمّع + قائمة الأقسام."""
    secs = []      # (header, [lines])
    for n in names:
        p = os.path.join(PROMPTS, n)
        if not os.path.exists(p):
            print('  ! missing:', n); continue
        cur = ('', [])
        for raw in io.open(p, encoding='utf-8').read().split('\n'):
            line = raw.rstrip()
            if line.startswith('## '):
                if cur[0] or cur[1]:
                    secs.append(cur)
                cur = (line[3:].strip(), [])
                cur[1].append(line)   # عنوان القسم جوه النص (عشان يبان في البرومبت)
            elif line.startswith('# '):
                continue          # عنوان الملف — يتجاهل
            elif line.strip() == '':
                continue          # فواصل
            else:
                cur[1].append(line)
        if cur[0] or cur[1]:
            secs.append(cur)
    return secs

def jstr(s):
    out = s.replace('\\', '\\\\').replace('"', '\\"')
    out = out.replace('\t', '\\t')
    return '"' + out + '"'

def emit(varname, secs):
    lines = []
    lines.append('    /* ===== %s ===== */' % varname)
    for i, (hdr, body) in enumerate(secs):
        lines.append('    private static final String[] %s_S%d = {' % (varname, i + 1))
        for b in body:
            lines.append('            %s,' % jstr(b))
        lines.append('    };')
        lines.append('')
    return lines, len(secs)

CORE_FILES = ['core.txt', 'core_b.txt', 'core_c.txt', 'core_d.txt', 'core_e.txt']
BUILD_FILES = ['build_a.txt', 'build_b.txt', 'build_c.txt', 'build_d.txt', 'build_e.txt']

core = read_parts(CORE_FILES)
build = read_parts(BUILD_FILES)

# نأخذ الأقسام 1-5 من core.txt كما هي، والباقي من core_b/core_c
# لو core_b/core_c لسه شغالين، هنكمل باللي اتكتب
core_lines = sum(len(b) for _, b in core)
build_lines = sum(len(b) for _, b in build)
print('core sections: %d, lines: %d' % (len(core), core_lines))
print('build sections: %d, lines: %d' % (len(build), build_lines))
if not core or not build:
    print('!! prompt files missing'); sys.exit(1)

cl, cn = emit('CORE', core)
bl, bn = emit('BUILD', build)

out = []
out.append('package com.apklive.app;')
out.append('')
out.append('/**')
out.append(' * AgentPrompt — برومبت الوكيل.')
out.append(' *')
out.append(' * ملف الكود ده **متولّد** من prompts/core.txt و prompts/build.txt')
out.append(' * (شغّل tools/gen_prompt.py بعد أي تعديل على ملفات المصدر).')
out.append(' *')
out.append(' *  • DEFAULT_CORE_PROMPT  = برومبت النظام (الهوية + أسلوب الرد + قواعد عامة).')
out.append(' *    بيتبعت مع **طلبات البناء بس** — الأسئلة العادية بتفضل خفيفة وسريعة.')
out.append(' *  • DEFAULT_BUILD_PROMPT = برومبت بناء التطبيقات والملفات والمواقع.')
out.append(' *    بيتبعت مع كل طلب فيه بناء (أو دايمًا لو المستخدم فعّل الإعداد).')
out.append(' *')
out.append(' * البرومبت بيتحقن جوّه نص رسالة المستخدم نفسه (مش حقل system مستقل)،')
out.append(' * ويُخفى من فقاعات المستخدم داخل التطبيق فقط؛ يظل جزءًا من الطلب المرسل للسيرفر.')
out.append(' */')
out.append('public final class AgentPrompt {')
out.append('')
out.append('    private AgentPrompt() { }')
out.append('')
out.append('    private static final String NL = "\\n";')
out.append('    private static final String GUIDE_START = "[[MODEAGENT_GUIDE_START]]";')
out.append('    private static final String GUIDE_END = "[[MODEAGENT_GUIDE_END]]";')
out.append('')
out.extend(cl)
out.extend(bl)
out.append('    public static final String DEFAULT_CORE_PROMPT;')
out.append('    public static final String DEFAULT_BUILD_PROMPT;')
out.append('    /** برومبت صغير لطلبات البناء؛ يمنع إرسال مئات آلاف الأحرف داخل رسالة المستخدم. */')
out.append('    public static final String FAST_BUILD_PROMPT =')
out.append('            "أنت وكيل تنفيذ عملي ومصمم منتجات. نفّذ الطلب فعليًا ولا تكتفِ بالشرح.\\n" +')
out.append('            "إذا كان هناك ملف مرفق فاقرأه بالأداة المناسبة قبل الحكم عليه، وإذا كان مشروعًا موجودًا فحافظ على بنيته وحسّنها بدل إعادة بنائه عشوائيًا.\\n" +')
out.append('            "عند بناء تطبيق أو واجهة: ابدأ بتحديد الوظيفة الأساسية، ثم نفّذ شاشة أولى واضحة، تنقّل منطقي، مسافات متسقة، خطًا مقروءًا، وألوانًا متناسقة غير افتراضية.\\n" +')
out.append('            "صمّم أيقونة حقيقية مناسبة للمنصة، وأزرارًا واضحة، وحالات تحميل ونجاح وخطأ وحالة فارغة؛ لا تترك placeholders أو أزرارًا شكلية.\\n" +')
out.append('            "اجعل الواجهة RTL عندما تكون عربية، responsive على الشاشات الصغيرة، وراعِ سهولة اللمس والتباين وإمكانية القراءة.\\n" +')
out.append('            "افحص النتيجة بصريًا ووظيفيًا، شغّل البناء والاختبارات، أصلح الأخطاء، ثم سلّم الملفات الفعلية واذكر ما نُفّذ وما فشل بدقة.\\n" +')
out.append('            "ابدأ التنفيذ فورًا، ولا تكتب مقدمة طويلة ولا تسأل عن معلومات يمكن اكتشافها من الملفات.";')
out.append('')
out.append('    static {')
out.append('        StringBuilder cb = new StringBuilder(' + str(max(4096, core_lines * 70)) + ');')
for i in range(cn):
    out.append('        appendAll(cb, CORE_S%d);' % (i + 1))
    if i + 1 < cn: out.append('        cb.append(NL);')
out.append('        DEFAULT_CORE_PROMPT = cb.toString();')
out.append('')
out.append('        StringBuilder bb = new StringBuilder(' + str(max(4096, build_lines * 70)) + ');')
for i in range(bn):
    out.append('        appendAll(bb, BUILD_S%d);' % (i + 1))
    if i + 1 < bn: out.append('        bb.append(NL);')
out.append('        DEFAULT_BUILD_PROMPT = bb.toString();')
out.append('    }')
out.append('')
out.append('    private static void appendAll(StringBuilder sb, String[] lines) {')
out.append('        for (int i = 0; i < lines.length; i++) {')
out.append('            if (i > 0) sb.append(NL);')
out.append('            sb.append(lines[i]);')
out.append('        }')
out.append('    }')
out.append('')
# ---------- المنطق (نفس اللي كان، مع تعديل مهم) ----------
out.append('''
    /* =============================================================
       2) برومبت أساسي اختياري — هوية الوكيل وأسلوب الرد
       ============================================================= */

    /* أفعال بناء صريحة؛ لا نستخدم أفعالًا عامة مثل «ساعدني» أو «make» وحدها. */
    private static final String[] BUILD_ACTIONS = {
        "ابني", "ابن", "انشئ", "انشاء", "اصنع", "صمم", "طور", "برمج", "نفذ",
        "حسن", "حسّن", "عدل", "عدّل", "اصلح", "أصلح", "طور التطبيق",
        "اعمللي", "اعملي", "اعمل لي", "اكتبلي", "اكتب لي", "اكتب كود",
        "جهزلي", "جهز لي", "ركب", "اعمل نسخه", "ارسم",
        /* ===== لهجات شائعة كانت بتفلت من الكشف ===== */
        "اعمل", "أعمل", "سوي", "سوّي", "ابغي", "أبغى", "محتاج", "عايز",
        "يعمل", "ابدا", "ابدأ", "حول", "حوّل", "زود", "زوّد", "ضيف",
        "صمملي", "بني", "بنيلي", "انشئلي", "اعمله", "اكتب", "جهز",
        "build", "create", "develop", "implement", "scaffold", "generate",
        "improve", "enhance", "upgrade", "fix", "polish", "customize", "redesign",
        "design", "code", "set up", "setup", "prototype", "mockup", "wireframe",
        "install", "deploy", "publish", "refactor", "port", "convert"
    };

    /* كلمات بتدل على شغل تصميم/واجهة — بتخلّي الطلب يُكتشف من غير فعل صريح. */
    private static final String[] BUILD_DESIGN_HINTS = {
        "واجهه", "تصميم", "ايقونه", "ثيم", "الوان", "ازرار", "apk", "هبوط",
        "صفحه هبوط", "لوحه تحكم", "متجر", "صفحه تحميل", "شاشه تحميل"
    };

    /* كلمات شكاوى — الطلب ده دعم مش بناء، فميتجاهلش الكشف التلقائي. */
    private static final String[] TROUBLE_WORDS = {
        "مش شغال", "ما يشتغل", "مايشتغل", "خطا", "مشكلة", "مش ظاهر",
        "بايظ", "بيقفل", "بيطير", "كراش", "يقفل", "مش بي", "مش بيفتح"
    };

    /* يلزم وجود شيء محدد مطلوب بناؤه أو تغييره، وليس مجرد ذكره في السؤال. */
    private static final String[] BUILD_TARGETS = {
        "تطبيق", "اپلكيشن", "موقع", "صفحه", "واجهه", "واجهات", "لوحه", "داشبورد",
        "برنامج", "مشروع", "قالب", "مكون", "ملف", "كود", "سكريبت", "سكربت",
        "وظيفه", "خدمه", "نظام", "شاشه", "صفحات", "اداه", "بوت", "اضافه",
        "امتداد", "سيرفر", "لعبه", "apk",
        "قاعده", "بيانات", "زر", "حقل", "نموذج", "تدفق", "خريجه", "مهمه",
        "app", "application", "website", "site", "page", "ui", "ux", "dashboard",
        "admin panel", "landing page", "component", "template", "theme", "plugin",
        "extension", "script", "backend", "frontend", "microservice", "bot", "cli",
        "sdk", "spreadsheet", "automation", "workflow", "tool", "game", "code", "project",
        "screen", "bug", "feature", "flow", "layout", "form", "api", "database",
        "endpoint", "query", "migration", "notification", "widget", "chart",
        "menu", "settings", "onboarding", "checkout", "profile", "integration",
        "backend service", "web app", "mobile app", "landing", "email", "pdf",
        "spreadsheet file", "script file", "rest api", "graphql", "schema"
    };

    /** تطبيع النص: نفس الهمزات، وحروف صغيرة. */
    private static String norm(String s) {
        if (s == null) return "";
        String t = s.toLowerCase(java.util.Locale.ROOT);
        t = t.replace('\u0623', '\u0627').replace('\u0625', '\u0627').replace('\u0622', '\u0627')
                .replace('\u0649', '\u064a').replace('\u0629', '\u0647').replace('\u0624', '\u0648')
                .replace('\u0626', '\u064a');
        return t;
    }

    private static boolean hasWholePhrase(String t, String[] arr) {
        String words = " " + t.replaceAll("[^\\\\p{L}\\\\p{N}]+", " ").trim() + " ";
        for (int i = 0; i < arr.length; i++) {
            String phrase = norm(arr[i]).replaceAll("[^\\\\p{L}\\\\p{N}]+", " ").trim();
            if (!phrase.isEmpty() && words.contains(" " + phrase + " ")) return true;
        }
        return false;
    }

    /** مطابقة بدون حدود كلمات — للحروف العربية اللي بتت 붙ق بالكلمة (ب/ل/و). */
    private static boolean hasPhrase(String t, String[] arr) {
        String s = " " + t.replaceAll("[^\\\\p{L}\\\\p{N}]+", " ").replaceAll("\\\\s+", " ").trim() + " ";
        for (int i = 0; i < arr.length; i++) {
            String phrase = norm(arr[i]).replaceAll("[^\\\\p{L}\\\\p{N}]+", " ").replaceAll("\\\\s+", " ").trim();
            if (!phrase.isEmpty() && s.contains(phrase)) return true;
        }
        return false;
    }

    /** هل الرسالة دي طلب بناء؟ */
    public static boolean looksLikeBuild(String text) {
        String t = norm(text);
        if (t.isEmpty()) return false;
        // عند تفعيل سياق المحادثة السابقة، صنّف الطلب الحالي فقط؛ لا تجعل
        // طلب بناء قديم يغيّر طريقة الرد على سؤال المستخدم الجديد.
        String currentMarker = norm("طلب المستخدم الحالي:");
        int currentAt = t.lastIndexOf(currentMarker);
        if (currentAt >= 0) t = t.substring(currentAt + currentMarker.length());
        if (hasWholePhrase(t, BUILD_ACTIONS) && hasWholePhrase(t, BUILD_TARGETS)) return true;
        /* ===== طلب تصميم بدون فعل صريح ===== */
        /* «اريد تطبيق بواجهه زفت وازرار وايقونه» — مفيش «ابني» في الكلام،
           بس الطلب طلب بناء واضح. بنكتشفه من كلمات التصميم. */
        if (hasWholePhrase(t, BUILD_TARGETS) && hasPhrase(t, BUILD_DESIGN_HINTS)
                && !hasPhrase(t, TROUBLE_WORDS)) return true;
        return false;
    }

    /**
     * يبني نص الرسالة اللي هيتبعت للسيرفر.
     *
     * مهم: برومبت **النظام** (الهوية والأسلوب) بيتبعت مع **طلبات البناء بس**،
     * عشان الأسئلة العادية تفضل خفيفة وسريعة. لو المستخدم فعّل «البرومبت مع كل
     * رسالة» فده بيعني إنه عايز يعامل الرسالة كأنها طلب بناء.
     */
    public static String wire(String userText, String buildPrompt,
                              String corePrompt, boolean always) {
        return wire(userText, buildPrompt, corePrompt, always, false);
    }

    /** نفس wire مع وضع مختصر لتقليل زمن الطلبات الثقيلة. */
    public static String wire(String userText, String buildPrompt,
                              String corePrompt, boolean always, boolean compact) {
        String core = (corePrompt == null) ? "" : corePrompt.trim();
        String build = (buildPrompt == null) ? "" : buildPrompt.trim();

        boolean wantBuild = always || looksLikeBuild(userText);
        String contextualGuide = taskGuidance(userText);
        if (compact && wantBuild) {
            return wrapGuide(FAST_BUILD_PROMPT + NL + NL + contextualGuide, userText);
        }
        // الوضع الكامل متاح للتوافق، لكنه ليس المسار الافتراضي.
        StringBuilder guide = new StringBuilder();
        if (!core.isEmpty() && wantBuild) {
            guide.append(core);
        }
        if (wantBuild && !build.isEmpty()) {
            if (guide.length() > 0) guide.append(NL).append(NL);
            guide.append(build);
        }
        if (!contextualGuide.isEmpty()) {
            if (guide.length() > 0) guide.append(NL).append(NL);
            guide.append(contextualGuide);
        }
        if (guide.length() == 0) return userText == null ? "" : userText;
        return wrapGuide(guide.toString(), userText);
    }

    /** تحليل محلي خفيف للنية؛ لا يرسل طلبًا ثانيًا إلى أي خدمة. */
    private static String taskGuidance(String userText) {
        String t = norm(userText);
        if (hasAny(t, "403", "429", "حظر", "محظور", "منع", "السيرفر", "server", "http", "api", "اتصال", "شبكه"))
            return "توجيه هذه الرسالة: حلّل حالة الشبكة والسيرفر من الأدلة والرموز وسجلات الطلبات؛ فرّق بين المصادقة والصلاحيات وحد المعدل. لا تتجاوز الحظر ولا تعاود الطلب بإلحاح؛ اقترح إصلاحًا متوافقًا مع سياسة السيرفر.";
        if (hasAny(t, "مشكله", "خطا", "عطل", "مش شغال", "bug", "error", "crash", "لا يعمل", "fix", "اصلح"))
            return "توجيه هذه الرسالة: حدّد السبب الجذري من الكود أو السجل، افصل المؤكد عن المحتمل، نفّذ أصغر إصلاح مناسب، ثم شغّل تحققًا مرتبطًا به.";
        if (hasAny(t, "zip", "ارشيف", "مرفق", "ملف", "apk", "docx", "pdf"))
            return "توجيه هذه الرسالة: افحص المرفقات والملفات ذات الصلة فعليًا قبل الاستنتاج؛ استخدم الأداة المناسبة، وحافظ على الملفات غير الموثوقة دون تشغيلها.";
        if (looksLikeBuild(userText)) {
            if (hasAny(t, "واجهه", "تصميم", "ui", "ux", "صفحه", "موقع"))
                return "توجيه هذه الرسالة: استخرج الهدف والجمهور وأهم التدفقات من الطلب، ثم نفّذ واجهة متناسقة وسهلة الاستخدام واختبر الحالات الأساسية.";
            return "توجيه هذه الرسالة: استخرج النتيجة المطلوبة والقيود من النص، ثم نفّذها على المشروع الموجود واختبر الناتج قبل التسليم.";
        }
        if (hasAny(t, "ابحث", "بحث", "احدث", "حديث", "اليوم", "الان", "research", "latest", "current"))
            return "توجيه هذه الرسالة: تحقّق من المعلومات الحالية من مصادر موثوقة، واذكر المصدر والتاريخ، ولا تعرض التخمين كحقيقة.";
        return "توجيه هذه الرسالة: استنتج المطلوب المباشر من كلام المستخدم، أجب بلغة رسالته، وكن دقيقًا ومختصرًا؛ اسأل فقط إذا كان نقص معلومة يمنع إجابة صحيحة.";
    }

    private static boolean hasAny(String text, String... terms) {
        for (String term : terms) if (text.contains(term)) return true;
        return false;
    }

    private static String wrapGuide(String guide, String userText) {
        return (userText == null ? "" : userText) + NL + NL
                + GUIDE_START + NL + guide + NL + GUIDE_END;
    }

    /** يخفي سياق المرشد من فقاعات المستخدم عند استعادة سجل السيرفر. */
    public static String displayText(String wireText) {
        if (wireText == null || wireText.isEmpty()) return wireText == null ? "" : wireText;
        int start = wireText.indexOf(GUIDE_START);
        int end = (start < 0) ? -1 : wireText.indexOf(GUIDE_END, start + GUIDE_START.length());
        if (start < 0 || end < 0) return wireText;
        int before = start;
        if (before >= 2 && wireText.charAt(before - 1) == '\\n'
                && wireText.charAt(before - 2) == '\\n') before -= 2;
        else if (before >= 1 && (wireText.charAt(before - 1) == '\\n' || wireText.charAt(before - 1) == '\\r')) before--;
        int after = end + GUIDE_END.length();
        while (after < wireText.length() && (wireText.charAt(after) == '\\n' || wireText.charAt(after) == '\\r')) after++;
        return wireText.substring(0, before) + wireText.substring(after);
    }
}''')

io.open(OUT, 'w', encoding='utf-8').write('\n'.join(out) + '\n')
print('wrote', OUT)
print('core lines: %d   build lines: %d   total: %d' % (core_lines, build_lines, core_lines + build_lines))
