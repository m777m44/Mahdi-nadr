package com.apklive.app;

import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * RunHub — الحالة المشتركة للبث بين الشاشة والخدمة الأمامية.
 *
 * قبل الكود ده كانت خريطة البث جوه MainActivity بس (خريطة خاصة بكل نسخة من
 * الشاشة). النتيجة: أول ما المستخدم يخرج من التطبيق والشاشة بتتقفل،
 * الشغل على السيرفر كان بيتقفل معاها — لأن البث كان مربوط بعمر الشاشة.
 *
 * دلوقتي:
 *  • خريطة البث **ثابتة** — بتعيش طول عمر التطبيق مش عمر الشاشة.
 *  • كل محادثة ليها بثها الخاص (map: cid → stream) — عشان زرار الإيقاف
 *    في الإشعار يوقف المحادثة الصح لو أكتر من محادثة شغالة.
 *  • علامة «الإيقاف» لكل محادثة على حدة — عشان محادثة ما تأثرش على
 *    غيرها.
 */
final class RunHub {

    private RunHub() { }

    /** خريطة البث الحيّ — مشتركة بين كل نسخ الشاشة + الخدمة الأمامية. */
    static final Map<String, MainActivity.Run> RUNS = new ConcurrentHashMap<>();

    /** البث المفتوح لكل محادثة (cid → stream) — هو اللي بيحمي اتصال السيرفر. */
    private static final Map<String, Net.Stream> STREAMS = new ConcurrentHashMap<>();

    /** المحادثات اللي المستخدم طلب إيقاف ردها. */
    private static final Set<String> STOPPED =
            java.util.Collections.newSetFromMap(new ConcurrentHashMap<String, Boolean>());

    static void attachStream(String cid, Net.Stream s) {
        if (cid == null || cid.isEmpty() || s == null) return;
        STREAMS.put(cid, s);
    }

    /** يفصل البث ده بالظبط (من غير ما يلمس بث تاني). */
    static void detachStream(Net.Stream s) {
        if (s == null) return;
        for (Map.Entry<String, Net.Stream> e : STREAMS.entrySet()) {
            if (e.getValue() == s) {
                STREAMS.remove(e.getKey());
                return;
            }
        }
    }

    /** البث الخاص بالمحادثة دي (null لو مفيش). */
    static Net.Stream stream(String cid) {
        if (cid == null || cid.isEmpty()) return null;
        return STREAMS.get(cid);
    }

    /** كل البثات المفتوحة. */
    static Map<String, Net.Stream> streams() {
        return STREAMS;
    }

    static void requestStop(String cid) {
        if (cid == null || cid.isEmpty()) return;
        STOPPED.add(cid);
    }

    /** هل المستخدم طلب إيقاف الرد في المحادثة دي؟ */
    static boolean stopRequested(String cid) {
        if (cid == null || cid.isEmpty()) return false;
        return STOPPED.contains(cid);
    }

    /** message جديدة = طلب جديد → علامة الإيقاف القديمة ما لازمش. */
    static void clearStopRequest(String cid) {
        if (cid == null || cid.isEmpty()) return;
        STOPPED.remove(cid);
    }
}
