import com.apklive.app.AgentPrompt;

public class PromptWireTest {
    static int pass = 0, fail = 0;

    static void check(String name, boolean cond, String extra) {
        if (cond) { pass++; System.out.println("  ok   " + name); }
        else { fail++; System.out.println("  FAIL " + name + (extra.isEmpty() ? "" : " :: " + extra)); }
    }

    public static void main(String[] a) {
        String core = "CORE_MARKER";
        String build = "BUILD_MARKER";

        String q = "ما هو الفرق بين JVM و Dalvik؟";
        String out1 = AgentPrompt.wire(q, build, core, false);
        check("سؤال عادي: التحليل السياقي يضاف داخليًا", out1.contains("[[MODEAGENT_GUIDE_START]]"), "");
        check("عرض السؤال العادي: النص الأصلي فقط", AgentPrompt.displayText(out1).equals(q),
                AgentPrompt.displayText(out1));

        String b = "ابني لي تطبيق اندرويد لعرض الطقس";
        String out2 = AgentPrompt.wire(b, build, core, false);
        check("طلب بناء: البرومبت النظام موجود", out2.contains(core), "len=" + out2.length());
        check("طلب بناء: برومبت البناء موجود", out2.contains(build), "");
        check("طلب بناء: توجيه المرشد يأتي بعد طلب المستخدم",
                out2.indexOf(b) >= 0 && out2.indexOf(b) < out2.indexOf("[[MODEAGENT_GUIDE_START]]"), "");
        check("طلب بناء: دليل المرشد محصور بعلامات داخلية",
                out2.contains("[[MODEAGENT_GUIDE_START]]") && out2.contains("[[MODEAGENT_GUIDE_END]]"), "");
        check("عرض السجل: يظهر نص الطلب فقط", AgentPrompt.displayText(out2).equals(b),
                AgentPrompt.displayText(out2));

        String blocked = "السيرفر يمنع التطبيق برمز 403";
        String blockedWire = AgentPrompt.wire(blocked, build, core, false, true);
        check("تحليل حظر السيرفر: توجيه خاص بلا تجاوز للقيود",
                blockedWire.contains("لا تتجاوز الحظر") && AgentPrompt.displayText(blockedWire).equals(blocked), "");
        String archive = "افحص الملف المرفق ModeAgent.zip";
        String archiveWire = AgentPrompt.wire(archive, build, core, false, true);
        check("تحليل المرفقات: توجيه خاص لفحص الملفات",
                archiveWire.contains("افحص المرفقات") && AgentPrompt.displayText(archiveWire).equals(archive), "");

        String out3 = AgentPrompt.wire(q, build, core, true);
        check("always: نظام + بناء", out3.contains(core) && out3.contains(build), "");

        String out4 = AgentPrompt.wire(b, build, "", false);
        check("نظام فاضي: بناء بس", !out4.contains(core) && out4.contains(build), "");

        String out5 = AgentPrompt.wire(b, "", core, false);
        check("بناء فاضي: نظام بس", out5.contains(core) && !out5.contains(build), "");

        check("looksLikeBuild: ابني تطبيق", AgentPrompt.looksLikeBuild("ابني تطبيق إدارة المهام"), "");
        check("looksLikeBuild: ساعدني = false", !AgentPrompt.looksLikeBuild("ساعدني من فضلك"), "");
        check("looksLikeBuild: ايه رايك = false", !AgentPrompt.looksLikeBuild("ايه رايك في الموضوع ده؟"), "");
        check("looksLikeBuild: create a website", AgentPrompt.looksLikeBuild("create a landing page for my shop"), "");
        check("looksLikeBuild: fix a bug", AgentPrompt.looksLikeBuild("fix the bug in the login screen"), "");
        check("looksLikeBuild: improve an app", AgentPrompt.looksLikeBuild("improve the ui of my app"), "");
        check("looksLikeBuild: سؤال تقني = false", !AgentPrompt.looksLikeBuild("اشرح لي الفرق بين thread و coroutine"), "");
        // ===== لهجات ولغة تصميم بتكتشف طلب البناء =====
        check("looksLikeBuild: اعمل تطبيق", AgentPrompt.looksLikeBuild("اعمل تطبيق عملي بواجهه زفت وازرار وايقونه"), "");
        check("looksLikeBuild: اريد تطبيق بواجهه", AgentPrompt.looksLikeBuild("اريد تطبيق بواجهه مميزه وازرار حلوه"), "");
        check("looksLikeBuild: حوّل لتطبيق", AgentPrompt.looksLikeBuild("حول السكربت ده لتطبيق APK"), "");
        check("looksLikeBuild: سوي تطبيق", AgentPrompt.looksLikeBuild("سوي تطبيق قائمة مهام"), "");
        check("looksLikeBuild: محتاج تطبيق", AgentPrompt.looksLikeBuild("محتاج تطبيق انجليزي"), "");
        check("looksLikeBuild: شكوى زر مش شغال = false", !AgentPrompt.looksLikeBuild("الزر مش شغال في التطبيق"), "");
        check("looksLikeBuild: شكوى تقفل = false", !AgentPrompt.looksLikeBuild("التطبيق بيقفل لما بفتح الملفات"), "");

        // سياق المحادثة: الطلب الحالي بس هو اللي بيتصنَّف
        String ctx = "سؤال سابق: ابني تطبيق\n\nطلب المستخدم الحالي:\nايه الطقس دلوقتي؟";
        check("سياق: الطلب الحالي بيحدد التصنيف", !AgentPrompt.looksLikeBuild(ctx), "");
        String ctx2 = "سؤال سابق: ابني تطبيق\n\nطلب المستخدم الحالي:\nابني صفحة هبوط";
        check("سياق: طلب بناء جاي = true", AgentPrompt.looksLikeBuild(ctx2), "");

        // البرومبتات الافتراضية فيها عناوين الأقسام
        check("CORE: 30 قسم", AgentPrompt.DEFAULT_CORE_PROMPT.contains("## 1."),
                " head=" + AgentPrompt.DEFAULT_CORE_PROMPT.substring(0, 40));
        check("CORE: آخر قسم 30", AgentPrompt.DEFAULT_CORE_PROMPT.contains("## 30."), "");
        check("BUILD: 34 قسم", AgentPrompt.DEFAULT_BUILD_PROMPT.contains("## 34."), "");
        int coreHeads = 0, buildHeads = 0;
        for (String line : AgentPrompt.DEFAULT_CORE_PROMPT.split("\\n")) if (line.startsWith("## ")) coreHeads++;
        for (String line : AgentPrompt.DEFAULT_BUILD_PROMPT.split("\\n")) if (line.startsWith("## ")) buildHeads++;
        check("CORE: عدد العناوين = 30", coreHeads == 30, "heads=" + coreHeads);
        check("BUILD: عدد العناوين = 34", buildHeads == 34, "heads=" + buildHeads);
        int coreLines = AgentPrompt.DEFAULT_CORE_PROMPT.split("\\n").length;
        int buildLines = AgentPrompt.DEFAULT_BUILD_PROMPT.split("\\n").length;
        System.out.println("CORE: lines=" + coreLines + " chars=" + AgentPrompt.DEFAULT_CORE_PROMPT.length());
        System.out.println("BUILD: lines=" + buildLines + " chars=" + AgentPrompt.DEFAULT_BUILD_PROMPT.length());
        check("CORE: حجم متوسط (1500-3000 سطر)", coreLines > 1500 && coreLines < 3000, "lines=" + coreLines);
        check("BUILD: حجم متوسط (1500-3000 سطر)", buildLines > 1500 && buildLines < 3000, "lines=" + buildLines);

        System.out.println("---- pass=" + pass + " fail=" + fail);
        if (fail > 0) System.exit(1);
    }
}
