package com.apklive.app;

import android.app.Activity;
import java.io.File;
import android.app.AlertDialog;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.widget.BaseAdapter;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.HashMap;

/**
 * Mode Agent — واجهة أندرويد أصلية بالكامل (Native Views).
 *
 * • صفر WebView / HTML / JS
 * • 3 تبويبات سفلية: المحادثات · الملفات · الإعدادات (زي 4.31)
 * • تصميم مطابق للنسخة الأصلية: أخضر فيروزي، كروت، فقاعات، شيتات
 * • بدون أي ClassCastException — كل الوصول للـ views عبر v()/vv() آمنة
 */
public class MainActivity extends Activity {

    public static final String PREF = "mode";

    private SharedPreferences prefs;
    private Api api;
    private final Handler ui = new Handler(Looper.getMainLooper());

    /* ===================== الشريط العلوي ===================== */
    private TextView barTitle, barSub, statusText;
    private ProgressBar statusProgress;
    private LinearLayout statusBar;
    private View uploadWrap;
    private android.widget.ProgressBar uploadBar;
    private TextView uploadText;
    private ImageButton btnBack, btnChatMenu, btnMenu, btnSync;

    /* ===================== المحتوى ===================== */
    private FrameLayout content;
    private LinearLayout composer;
    private LinearLayout quickBar;          // شريط الاقتراحات الثابت تحت الشاشة
    private EditText input;
    private ImageButton btnSend, btnAttach, btnMic;
    private HorizontalScrollView attachScroll, quickScroll;
    private LinearLayout attachRow, quickRow;
    private String pendingQuick = "";           // اقتراح جاهز من الشاشة الرئيسية

    /* ===================== التبويبات ===================== */
    private LinearLayout tabHome, tabFiles, tabSettings, tabBar;
    private ImageView tiHome, tiFiles, tiSettings;
    private View dotHome, dotFiles, dotSettings;   // مؤشر التبويب النشط
    private TextView txtHome, txtFiles, txtSettings;

    /* ===================== الحالة ===================== */
    private String view = "gate";            // gate | home | chat | files | settings
    private String gatePw = "";              // آخر باسورد مكتوب — ما يضيعش عند الخطأ
    private String chatReturn = "home";       // الشاشة اللي جتِ منها للمحادثة (زر الرجوع)
    private String queuedText = null;         // رسالة مجمّلة لحد ما الرد يخلص
    private String queuedCid = null;          // المحادثة بتاعت الرسالة المجمّلة
    private boolean busy = false;             // يمنع تكرار الطلبات (دخول / محادثة جديدة)
    private boolean creatingChat = false;      // إنشاء محادثة لا يوقف بث محادثة أخرى
    private String sendButtonCid = "";         // هوية المحادثة التي ينتمي إليها شكل الزر الحالي
    /** حواجز طلبات الخلفية: تمنع ضغطًا متكررًا عند النقر أو إعادة إنشاء الشاشة. */
    private volatile boolean syncInFlight = false;
    private volatile boolean prefetchInFlight = false;
    private final List<Api.Conv> convs = new ArrayList<>();
    private List<Msg> msgs = new ArrayList<>();
    private Api.Conv currentConv;
    private boolean streaming = false;          // للتوافق فقط
    private boolean appForeground = true;        // التطبيق في المقدمة؟ (بيتحكم في الإشعارات)
    private volatile boolean cancelled = false; // للتوافق فقط
    /* ===== نصوص الأزرار الموحّدة (بتتستخدم في كل النوافذ) ===== */
    private static final String BTN_OK = "تمام";
    private static final String BTN_CLOSE = "إغلاق";
    private static final String BTN_SAVE = "حفظ";
    private static final String BTN_DELETE = "🗑 حذف";

    /** المحادثة اللي كان ردها شغال وقت ما التطبيق خرج — بنراجع حالتها لما نرجع. */
    private String backgroundCid = "";
    /** الشاشة لسه موجودة؟ — بعد onDestroy بنوقّف كل تحديثات الـ views. */
    private volatile boolean alive = true;
    /** البث اللي إحنا بتابعه دلوقتي (عشان متابعش نفس البث مرتين). */
    private Run adoptedRun = null;

    /** الملفات المنزّلة على الجهاز — مفتاح: cid#اسم الملف */
    // خريطة الملفات المحلية: بتتقرأ من الـUI وبتتكتب من خيوط التنزيل → لازم thread-safe
    private final java.util.Map<String, File> localFiles =
            new java.util.concurrent.ConcurrentHashMap<>();
    /** الخلفية المتحركة (ثيم Aurum فقط). */
    private AurumBg aurumBg;

    /** حالة بث مستقلة لكل محادثة — محادثة لا تؤثر على أخرى. */
    static class Run {
        String cid;
        List<Msg> msgs = new ArrayList<>();
        volatile boolean cancelled = false;
        boolean streaming = true;
        volatile boolean stopping = false;
        volatile Net.Stream networkStream;
        Msg reason = null;          // فقاعة التفكير الجارية
        String reasonId = "";       // معرّف كتلة التفكير (id)
        Msg ai = null;              // فقاعة رد الوكيل (عشان الترتيب)
        /** آخر لحظة وصل فيها نشاط حقيقي — للكشف عن الأثر الميت. */
        volatile long lastBeat = System.currentTimeMillis();
        /** متابعة بالاستفتاء (مش بث) — بتبقى حيّة بنبضها مش باتصال مفتوح. */
        volatile boolean polling = false;
        final Map<String, Msg> tools = new HashMap<>();
        final Map<Integer, Msg> parts = new HashMap<>();
    }
    /**
     * خريطة البث — **ثابتة** عشان تشترك فيها الشاشة والخدمة الأمامية.
     * (قبل كده كانت خريطة خاصة بكل نسخة من الشاشة، فأول ما المستخدم يخرج
     *  من التطبيق كان الشغل على السيرفر بيتقفل معاها.)
     */
    final Map<String, Run> runs = RunHub.RUNS;

    /** قائمة رسائل المحادثة: من البث الشغال، أو المعروضة، أو المحفوظة. */
    private List<Msg> msgsOf(String cid) {
        if (cid == null) return new ArrayList<>();
        Run r = runs.get(cid);
        if (r != null && r.msgs != null) return r.msgs;
        if (currentConv != null && cid.equals(currentConv.id) && msgs != null) return msgs;
        return loadMsgs(cid);
    }

    private boolean isStreaming(String cid) {
        if (cid == null) return false;
        return runIsLive(runs.get(cid));
    }

    /**
     * المحادثة دي فيها شغل حيّ فعلًا؟ — مش مجرد أثر قديم في الخريطة.
     *
     * خريطة البث `runs` ثابتة (بتعيش طول عمر العملية) والخدمة الأمامية بتحافظ
     * على العملية حيّة، فأي Run ما اتنضّفش (مثلًا لأن تنظيفه كان في ui.post
     * واتشال مع onDestroy) بيسيب المحادثة «شغالة» للأبد وإشعار الخدمة شغال.
     * هنا بنحكم على الحياة من دليل حقيقي: اتصال بث مفتوح، أو متابعة بالاستفتاء
     * نبضها لسه قريب. غير كده = أثر قديم.
     */
    private boolean runIsLive(Run r) {
        if (r == null || r.cancelled || r.stopping || !r.streaming) return false;
        // البث المفتوح = حيّ. (كان فيه شرط «نبض خلال 10 دقايق» وده كان بيعتبر
        // رد طويل شغّال أداة «ميت» فيقطعه فجأة.)
        if (r.networkStream != null) return true;
        String c = r.cid;
        if (c != null && !c.isEmpty() && RunHub.stream(c) != null) return true;
        long age = System.currentTimeMillis() - r.lastBeat;
        if (r.polling) return age < 120000L;               // متابعة بالاستفتاء
        return age < 20000L;                               // لسه بيفتح البث
    }

    /**
     * الرد ده لسه شغال فعلًا على السيرفر؟
     *
     * المشكلة اللي كانت: مجرد إن السيرفر بيرجّع `activeResponseId` كنا بنعتبره
     * شغال ونبدأ متابعة — حتى لو الرد خلص من زمان والـ id قديم. النتيجة إن
     * المحادثة تفضل «شغالة» وزر الإرسال يبقى إيقاف أحمر بدون أي شغل حقيقي.
     */
    private boolean responseIsActive(String cid, String rid) {
        try {
            if (cid == null || cid.isEmpty() || rid == null || rid.isEmpty()) return false;
            JSONObject st = api == null ? null : api.response(cid, rid);
            if (st == null) return false;
            String stt = st.optString("status", "").toLowerCase();
            if (stt.isEmpty()) {
                JSONArray parts = Api.assistantParts(st);
                return parts == null || parts.length() == 0;
            }
            return stt.contains("progress") || stt.contains("running")
                    || stt.contains("queued") || stt.contains("pending")
                    || stt.contains("start") || stt.contains("stream");
        } catch (Throwable t) {
            return false;
        }
    }

    /** يشيل من خريطة البث أي أثر قديم مش مربوط بشغل حيّ. */
    private void reapStaleRuns() {
        try {
            for (Map.Entry<String, Run> e : new ArrayList<>(runs.entrySet())) {
                Run r = e.getValue();
                if (r == null) { runs.remove(e.getKey()); continue; }
                if (runIsLive(r)) continue;
                r.streaming = false;
                runs.remove(e.getKey(), r);
            }
        } catch (Throwable ignored) { }
    }

    private boolean isOpen(String cid) {
        return cid != null && currentConv != null && cid.equals(currentConv.id)
                && "chat".equals(view);
    }

    private void renderRun(String cid, Run r) {
        if (!alive) return;                 // الشاشة اتقفلت — مفيش views نحدّثها
        if (r == null || !isOpen(cid)) return;
        msgs = r.msgs;
        renderMsgs();
    }
    private final List<Attachment> attachments = new ArrayList<>();
    private File pendingPdfExport;

    /* ===================== الصفحات ===================== */
    private View pageHome, pageChat, pageFiles, pageSettings, pageGate;
    private ListView convList, msgList;
    private View fabDown;
    private ConvAdapter convAdapter;
    private MsgAdapter msgAdapter;
    private EditText searchInput;
    private View emptyState, chatEmpty, chatEmptyScroll;
    private TextView statConvs, statFiles, statApk;
    private String search = "";

    private Msg reasonMsg = null;
    private int toolSeq = 0;
    private final java.util.HashMap<String, Msg> toolMsgs = new java.util.HashMap<>();

    static class Msg {
        String t;                    // user | ai | note | tool | reason | clarify
        String toolId = "";          // toolCallId
        String fileAid = "";         // artifactId للملف
        String fileCid = "";         // المحادثة اللي فيها الملف
        String fileName = "";
        long fileSize = 0;
        boolean expanded = false;    // عرض كامل
        boolean userFile = false;     // ملف أرفقه المستخدم، وليس ملفًا أنشأه الوكيل
        boolean guide = false;        // رد صادر من المرشد المحلي، وليس من الوكيل
        boolean queued = false;         // رسالة في طابور السيرفر
        String text = "";
        String toolName = "";
        String state = "";
        long ts = System.currentTimeMillis();
        // ===== استفتاء الوكيل (clarify) =====
        String clarifyReqId = "";            // requestId من SSE
        JSONObject clarifyQs = null;         // questions[] خام
        JSONObject clarifyAnswers = null;    // {qid: {choiceId|choiceIds|text}}
        boolean clarifySent = false;         // اتبعتت ولا لأ
        boolean clarifyDeclined = false;
        // ===== ربط تكامل خارجي (connect) =====
        String connectReqId = "";         // requestId من SSE
        String connectProvider = "";      // github
        String connectName = "";          // GitHub
        String connectScope = "";         // الصلاحيات المطلوبة
        String connectUrl = "";           // رابط التفويض
        String connectCid = "";           // المحادثة
        boolean connectDone = false;      // اتربط
        boolean connectDeclined = false;  // اترفض
        String connectAuthType = "";      // oauth | token | manual
        String connectIcon = "";          // إيموجي من السيرفر
        String connectDocs = "";          // رابط التعليمات
        JSONArray connectFields = null;   // حقول يدوية [{key,label,secret}]
        String connectAppId = "";         // appId/mcpId من السيرفر
        String connectStatus = "";        // auth_required | connected | …
        String connectToolId = "";        // toolCallId بتاع طلب الربط
        long connectExpires = 0;          // صلاحية الرابط بالثواني
        String connectIconUrl = "";       // صورة الأيقونة الحقيقية من السيرفر
        String connectError = "";         // رسالة فشل الربط
        boolean connectFromModel = false; // الكارت جاي من اقتراح الموديل
    }

    // ===== الربط中外 =====
    private String pendingProvider = "";    // المزوّد أثناء فتح صفحة التفويض
    private String pendingReqId = "";
    private String pendingCid = "";
    private boolean pendingConnect = false;   // في طلب ربط مفتوح (رجعنا من المتصفح)

    /** أول قيمة مش فاضية. */
    private static String firstNonEmpty(String... vals) {
        if (vals == null) return "";
        for (String v : vals) if (v != null && !v.trim().isEmpty()) return v.trim();
        return "";
    }

    /** أول قيمة موجودة في كائن JSON (بأسماء بديلة). */
    private static String pick(JSONObject o, String... keys) {
        if (o == null) return "";
        for (String k : keys) {
            if (k == null) continue;
            String v = o.optString(k, "");
            if (v != null && !v.trim().isEmpty()) return v.trim();
        }
        return "";
    }

    /** يدمج كائنين JSON (الأساسي تحت Secondary). */
    private static JSONObject mergeJson(JSONObject base, JSONObject over) {
        JSONObject out = new JSONObject();
        try {
            if (base != null) {
                for (java.util.Iterator<String> it = base.keys(); it.hasNext(); ) {
                    String k = it.next();
                    out.put(k, base.opt(k));
                }
            }
            if (over != null) {
                for (java.util.Iterator<String> it = over.keys(); it.hasNext(); ) {
                    String k = it.next();
                    out.put(k, over.opt(k));
                }
            }
        } catch (Throwable ignored) {}
        return out;
    }

    /**
     * يبني كارت الربط من payload طلب الربط (data-auth-request).
     * السيرفر بيبعت: integration,displayName,appId,status,authUrl,
     * expiresIn,toolCallId,panjaSessionId,authType.
     */
    private Msg connectCard(JSONObject d, String fallbackId) {
        Msg mm = new Msg();
        mm.t = "connect";
        mm.connectReqId = pick(d, "requestId", "toolCallId");
        if (mm.connectReqId.isEmpty()) mm.connectReqId = fallbackId == null ? "" : fallbackId;
        mm.connectProvider = pick(d, "integration", "provider", "app", "appId");
        if (mm.connectProvider.isEmpty()) mm.connectProvider = pick(d, "appId", "app_id");
        mm.connectAppId = pick(d, "appId", "app_id", "mcpId", "mcp_id");
        if (mm.connectAppId.isEmpty()) mm.connectAppId = mm.connectProvider;
        mm.connectName = pick(d, "displayName", "display_name", "name", "title");
        if (mm.connectName.isEmpty()) mm.connectName = providerLabel(mm.connectProvider);
        mm.connectScope = pick(d, "scope", "permissions", "description");
        mm.connectUrl = pick(d, "authUrl", "auth_url", "connectUrl", "oauthUrl", "url");
        mm.connectAuthType = pick(d, "authType", "auth_type", "mode");
        if (mm.connectAuthType.isEmpty()) mm.connectAuthType = "oauth";
        mm.connectStatus = pick(d, "status");
        if (mm.connectStatus.isEmpty()) mm.connectStatus = "auth_required";
        mm.connectToolId = pick(d, "toolCallId", "panjaSessionId");
        mm.connectIcon = pick(d, "icon", "emoji");
        mm.connectIconUrl = pick(d, "iconUrl", "icon_url", "logo");
        mm.connectDocs = pick(d, "docsUrl", "documentationUrl");
        mm.connectFields = (d == null) ? null : d.optJSONArray("fields");
        long exp = 0;
        if (d != null) {
            exp = d.optLong("expiresIn", 0);
            if (exp <= 0) exp = d.optLong("expires_in", 0);
        }
        mm.connectExpires = exp;
        enrichCardApp(mm);
        // ===== لو التطبيق ده مربوط قبل كده، متنسألهوش تاني =====
        try {
            String key = (mm.connectAppId != null && !mm.connectAppId.isEmpty())
                    ? mm.connectAppId : mm.connectProvider;
            if (isConnRemembered(key)) {
                mm.connectDone = true;
                mm.connectStatus = "connected";
            }
        } catch (Throwable ignored) { }
        return mm;
    }

    /**
     * كارت منصة من اقتراح الموديل (browse_addons / capability-suggestions).
     * الموديل بيبعت قوائم المنصات — إحنا بنحولها لكروت بأيقونات حقيقية
     * وزر ربط يشتغل مع أي منصة عندها رابط تفويض على السيرفر.
     */
    private Msg modelAppCard(String appId, String name, String desc, boolean connected) {
        Msg mm = new Msg();
        mm.t = "connect";
        String key = (appId == null || appId.trim().isEmpty()) ? "" : appId.trim();
        mm.connectReqId = "app:" + key;
        mm.connectProvider = key;
        mm.connectAppId = key;
        mm.connectName = (name == null || name.isEmpty()) ? providerLabel(key, "") : name;
        mm.connectScope = (desc == null) ? "" : desc;
        mm.connectCid = (currentConv == null) ? "" : currentConv.id;
        mm.connectStatus = connected ? "connected" : "auth_required";
        mm.connectDone = connected;
        mm.connectFromModel = true;
        try {
            Api.Integration g = (api == null) ? null : api.appByKeyCached(key);
            if (g != null) {
                if (g.id != null && !g.id.isEmpty()) {
                    mm.connectAppId = g.id;
                    mm.connectProvider = g.id;
                }
                if ((mm.connectName == null || mm.connectName.isEmpty()) && g.name != null)
                    mm.connectName = g.name;
                if ((mm.connectScope == null || mm.connectScope.isEmpty()) && g.description != null)
                    mm.connectScope = g.description;
                if (g.iconUrl != null && !g.iconUrl.isEmpty()) mm.connectIconUrl = g.iconUrl;
                if (g.connected) { mm.connectDone = true; mm.connectStatus = "connected"; }
                else if (isConnRemembered(key)) {
                    mm.connectDone = true;
                    mm.connectStatus = "connected";
                }
                if (g.setupRequired)
                    mm.connectError = "⛔ " + mm.connectName + " محتاج إعداد على السيرفر";
            }
        } catch (Throwable ignored) {}
        return mm;
    }

    /**
     * لو الموديل طلب تطبيقات (browse_addons) — نحوّل اللي لقاه لكروت.
     * كل منصة بتتقفل مرة واحدة بس (من غير تكرار).
     */
    private int addModelAppCards(List<Msg> list, JSONObject out, int max) {
        if (list == null || out == null) return 0;
        JSONArray mcps = out.optJSONArray("mcps");
        if (mcps == null) mcps = out.optJSONArray("apps");
        if (mcps == null) return 0;
        int added = 0;
        for (int i = 0; i < mcps.length() && added < max; i++) {
            JSONObject o = mcps.optJSONObject(i);
            if (o == null) continue;
            String id = firstNonEmpty(o.optString("id"), o.optString("appId"),
                    o.optString("mcpId"));
            String nm = firstNonEmpty(o.optString("name"), o.optString("displayName"));
            String ds = firstNonEmpty(o.optString("description"), o.optString("summary"));
            boolean conn = o.optBoolean("connected", false);
            if (id.isEmpty() && nm.isEmpty()) continue;
            Msg cm = modelAppCard(id, nm, ds, conn);
            int before = list.size();
            addConnectUnique(list, cm);
            if (list.size() > before) added++;
        }
        return added;
    }

    /** هل المستخدم طلب منصات/تطبيقات في آخر رسالة؟ (عشان متحطش كروت في كل رد) */
    private boolean askedForApps(List<Msg> list) {
        if (list == null) return false;
        for (int i = list.size() - 1; i >= 0; i--) {
            Msg m = list.get(i);
            if (!"user".equals(m.t)) continue;
            String t = (m.text == null) ? "" : m.text.toLowerCase();
            return t.contains("منصة") || t.contains("تطبيق")
                    || t.contains("تكامل") || t.contains("اربط")
                    || t.contains("github") || t.contains("notion") || t.contains("slack")
                    || t.contains("دريف") || t.contains("ايميل")
                    || t.contains("كارت") || t.contains("بطاقة")
                    || t.contains("app") || t.contains("integration");
        }
        return false;
    }

    /**
     * بعد ما السيرفر يبعت طلب ربط — نكمّل بيانات الكارت من قائمة التطبيقات:
     * الأيقونة الحقيقية (iconUrl) والاسم الصح ومعرف التطبيق عند السيرفر.
     */
    private void enrichCardApp(Msg cm) {
        if (cm == null) return;
        try {
            String key = firstNonEmpty(cm.connectAppId, cm.connectProvider, cm.connectName);
            if (key.isEmpty()) return;
            Api.Integration g = (api == null) ? null : api.appByKeyCached(key);
            if (g == null) return;
            if (g.iconUrl != null && !g.iconUrl.isEmpty()) cm.connectIconUrl = g.iconUrl;
            if (g.id != null && !g.id.isEmpty()) cm.connectAppId = g.id;
            if (g.name != null && !g.name.isEmpty() && cm.connectName != null
                    && (cm.connectName.isEmpty() || cm.connectName.equals(cm.connectProvider)))
                cm.connectName = g.name;
            if (g.description != null && !g.description.isEmpty()
                    && (cm.connectScope == null || cm.connectScope.isEmpty()))
                cm.connectScope = g.description;
            if (g.connected) { cm.connectDone = true; cm.connectStatus = "connected"; }
            if (g.setupRequired && (cm.connectError == null || cm.connectError.isEmpty()))
                cm.connectError = "⛔ " + cm.connectName + " محتاج إعداد على السيرفر";
        } catch (Throwable ignored) {}
    }

    /** يمنع تكرار كارت الربط لنفس الطلب. */
    private static void addConnectUnique(List<Msg> list, Msg cm) {
        if (list == null || cm == null) return;
        String rid = cm.connectReqId == null ? "" : cm.connectReqId;
        for (int i = list.size() - 1; i >= 0; i--) {
            Msg m = list.get(i);
            if (!"connect".equals(m.t)) continue;
            String r2 = m.connectReqId == null ? "" : m.connectReqId;
            if (rid.isEmpty() || r2.isEmpty() || rid.equals(r2)) return;
        }
        list.add(cm);
    }

    /** أيقونة المزوّد — الأولوية لأيقونة السيرفر، بعدين المعروفة، آخر حاجة أول حرف. */
    private static String providerIcon(String id) { return providerIcon(id, ""); }

    private static String providerIcon(String id, String serverIcon) {
        if (serverIcon != null && !serverIcon.trim().isEmpty()) return serverIcon.trim();
        String p = id == null ? "" : id.toLowerCase();
        if (p.contains("github")) return "🐙";
        if (p.contains("gitlab")) return "🦊";
        if (p.contains("google")) return "🔵";
        if (p.contains("slack")) return "💬";
        if (p.contains("notion")) return "📓";
        if (p.contains("jira")) return "🎫";
        if (p.contains("drive")) return "📁";
        if (p.contains("openai")) return "🤖";
        if (p.contains("figma")) return "🎨";
        if (p.contains("stripe")) return "💳";
        // أي منصة تانية: أول حرف من الاسم
        String lbl = providerLabel(id, null);
        return (lbl == null || lbl.isEmpty()) ? "🔗" : lbl.substring(0, 1).toUpperCase();
    }

    /** اسم المزوّد بشكل مقروء — اسم السيرفر أولوية، بعدين الأسماء المعروفة، آخر حاجة تحويل المعرّف. */
    private static String providerLabel(String id) { return providerLabel(id, ""); }

    private static String providerLabel(String id, String serverName) {
        if (serverName != null && !serverName.trim().isEmpty()) return serverName.trim();
        if (id == null || id.isEmpty()) return "حساب";
        String p = id.toLowerCase();
        if (p.contains("github")) return "GitHub";
        if (p.contains("gitlab")) return "GitLab";
        if (p.contains("google")) return "Google";
        if (p.contains("slack")) return "Slack";
        if (p.contains("notion")) return "Notion";
        if (p.contains("jira")) return "Jira";
        if (p.contains("drive")) return "Google Drive";
        if (p.contains("openai")) return "OpenAI";
        // أي اسم تاني: نحوّله لاسم مقروء (servicenow → Servicenow)
        String t = id.replace('-', ' ').replace('_', ' ').trim();
        if (t.isEmpty()) return id;
        return Character.toUpperCase(t.charAt(0)) + t.substring(1);
    }

    static class Attachment {
        Uri uri;
        String name;
        String mime;
        long size;
    }

    /* ===================================================================
       شبكة أمان — كل حاجة آمنة، مفيش كراش
       =================================================================== */

    @SuppressWarnings("unchecked")
    private <T extends View> T v(int id) {
        try { return (T) findViewById(id); }
        catch (Throwable t) { logError("v(" + id + "): " + t); return null; }
    }

    @SuppressWarnings("unchecked")
    private static <T extends View> T vv(View root, int id) {
        if (root == null) return null;
        try { return (T) root.findViewById(id); }
        catch (Throwable t) { return null; }
    }

    private void setTxt(TextView tv, String s) {
        if (tv != null) tv.setText(s == null ? "" : Tr.t(s));
    }

    void logError(String msg) {
        try {
            String line = new java.text.SimpleDateFormat("HH:mm:ss", java.util.Locale.US)
                    .format(new java.util.Date()) + "  " + msg + "\n";
            java.io.File f = new java.io.File(getFilesDir(), "errors.log");
            if (f.length() > 200_000) f.delete();
            java.io.FileOutputStream fo = new java.io.FileOutputStream(f, true);
            fo.write(line.getBytes("UTF-8"));
            fo.close();
        } catch (Throwable ignored) {}
        android.util.Log.e("ModeAgent", String.valueOf(msg));
    }

    String readErrors() {
        try {
            java.io.File f = new java.io.File(getFilesDir(), "errors.log");
            if (!f.exists()) return "(مفيش أخطاء مسجلة — كل حاجة تمام)";
            java.io.BufferedReader r = new java.io.BufferedReader(
                    new java.io.InputStreamReader(new java.io.FileInputStream(f), "UTF-8"));
            java.util.ArrayDeque<String> last = new java.util.ArrayDeque<>();
            String ln;
            while ((ln = r.readLine()) != null) {
                last.addLast(ln);
                if (last.size() > 40) last.removeFirst();
            }
            r.close();
            StringBuilder sb = new StringBuilder();
            for (String x : last) sb.append(x).append("\n");
            return sb.toString();
        } catch (Throwable t) {
            return "(تعذر قراءة السجل: " + t + ")";
        }
    }

    /* ===================================================================
       دورة الحياة
       =================================================================== */

    @Override
    protected void attachBaseContext(android.content.Context base) {
        Tr.init(base);
        super.attachBaseContext(Tr.wrap(base));
    }

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);

        installCrashHandler();

        try {
            prefs = getSharedPreferences(PREF, MODE_PRIVATE);
            loadLocalIndex();
            Tr.init(this);
            Img.init(this);
            applyChosenTheme();

            api = new Api(this);

            // ===== نحمّل قائمة التطبيقات في الخلفية (للأيقونات الحقيقية) =====
            try {
                new Thread(() -> {
                    try { if (api != null && api.loggedIn()) api.integrationsCached(); }
                    catch (Throwable ignored) {}
                }).start();
            } catch (Throwable ignored) {}

            try { Diag.init(this); } catch (Throwable ignored) { }

        setContentView(R.layout.activity_main);
            applyAppBackground();
            bindShell();

            // ===== إذن الإشعارات (أندرويد 13+) =====
            // من غيره إشعار «الوكيل بيكمل شغله» مش هيبان خالص، فالمستخدم
            // مش هيعرف إن شغله بيكمل في الخلفية.
            if (Build.VERSION.SDK_INT >= 33) {
                try {
                    if (checkSelfPermission("android.permission.POST_NOTIFICATIONS")
                            != android.content.pm.PackageManager.PERMISSION_GRANTED) {
                        requestPermissions(new String[]{
                                "android.permission.POST_NOTIFICATIONS"}, 9001);
                    }
                } catch (Throwable ignored) { }
            }

            // ===== رابط رجوع صفحة التفويض (OAuth) =====
            try {
                final android.net.Uri deep = getIntent() == null ? null : getIntent().getData();
                if (deep != null) ui.postDelayed(() -> handleConnectCallback(deep), 900);
            } catch (Throwable ignored) {}

            if (prefs.getBoolean("awake", false)) {
                try {
                    getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
                } catch (Throwable ignored) {}
            }

            String pw = api == null ? "" : api.password();
            if (api != null && (api.loggedIn() || (pw != null && !pw.isEmpty()))) {
                loadConvs();
                // رجّع نفس المحادثة اللي كان فيها المستخدم (مثلاً بعد اختيار ملف)
                String backCid = b != null
                        ? b.getString("openChat", "")
                        : prefs.getString("lastChat", "");
                Api.Conv back = backCid == null || backCid.isEmpty() ? null : findConv(backCid);
                if (b != null && back != null) {
                    openChat(back);
                } else {
                    showHome();
                }
                ensureLogin();
            } else {
                showGate(null);
            }

            // ضمان: الشاشة مش سودا أبدًا — لو المحتوى لسه فاضي نوري المستخدم
            if (content != null && content.getChildCount() == 0) {
                showFatal(new IllegalStateException("المحتوى فاضي — الصفحة متاعتش اتحمّلت"));
            }
        } catch (Throwable t) {
            logError("onCreate: " + t);
            showFatal(t);
        }
    }

    private void showFatal(Throwable t) {
        try {
            StringBuilder sb = new StringBuilder(t.toString()).append("\n\n");
            for (StackTraceElement e : t.getStackTrace()) {
                sb.append(e).append("\n");
                if (sb.length() > 1200) break;
            }
            ScrollView sv = new ScrollView(this);
            // ===== نفس خلفية التطبيق — بدل لون ثابت =====
            try { sv.setBackground(AppBg.build(this)); } catch (Throwable ignored) {}
            LinearLayout ll = new LinearLayout(this);
            ll.setOrientation(LinearLayout.VERTICAL);
            ll.setPadding(dp(24), dp(48), dp(24), dp(28));

            // ===== ترويسة بنفس شكل نوافذ التطبيق =====
            TextView head = new TextView(this);
            head.setText("⚠  حصل خطأ");
            head.setTextSize(17f);
            head.setTypeface(null, android.graphics.Typeface.BOLD);
            head.setTextColor(cText());
            ll.addView(head);

            TextView tv = new TextView(this);
            tv.setText(sb.toString());
            tv.setTextSize(11.5f);
            tv.setTextColor(themeColor("cErrorText", Color.parseColor("#FFB3B3")));
            tv.setTypeface(android.graphics.Typeface.MONOSPACE);
            tv.setTextIsSelectable(true);
            tv.setPadding(dp(14), dp(14), dp(14), dp(14));
            try { tv.setBackgroundResource(R.drawable.bg_card); } catch (Throwable ignored) {}
            LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            tlp.topMargin = dp(14);
            ll.addView(tv, tlp);

            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            lp.topMargin = dp(18);

            // ===== الأزرار الموحّدة (نفس شكل كل أزرار التطبيق) =====
            TextView retry = UiKit.btn(this, "🔄 إعادة المحاولة", UiKit.BTN_PRIMARY);
            if (retry != null) {
                retry.setOnClickListener(x -> recreate());
                ll.addView(retry, lp);
            }

            TextView clear = UiKit.btn(this, "🗑 مسح البيانات", UiKit.BTN_DANGER);
            if (clear != null) {
                clear.setOnClickListener(x -> {
                    prefs.edit().clear().apply();
                    recreate();
                });
                ll.addView(clear, lp);
            }

            sv.addView(ll);
            setContentView(sv);
        } catch (Throwable ignored) {}
    }

    /**
     * كاش الأخطاء: قبل كنا نبلعوا الخطأ ونسيب الشاشة سودا.
     * دلوقتي: بنسجّله في ملف، وبنوري المستخدم رسالة فيها الخطأ مع «إعادة التشغيل».
     */
    private void installCrashHandler() {
        Thread.setDefaultUncaughtExceptionHandler((th, ex) -> {
            String info = describeCrash(ex);
            try { logError("CRASH: " + info); } catch (Throwable ignored) {}
            try { saveCrashFile(info); } catch (Throwable ignored) {}
            try {
                ui.post(() -> {
                    try {
                        if (isFinishing()) return;
                        if (android.os.Build.VERSION.SDK_INT >= 17 && isDestroyed()) return;
                        // ===== النافذة الموحّدة (مش AlertDialog الافتراضي) =====
                        AlertDialog cd = showSheet("⚠️", "حصل خطأ في التطبيق", null,
                                "مقدرناش نكمّل. التفاصيل:\n\n" + shortText(info, 700),
                                null, "🔄 إعادة التشغيل", () -> restartApp(),
                                "اقفل", () -> {
                                    try { finishAndRemoveTask(); } catch (Throwable ignored) {}
                                });
                        try {
                            if (cd != null) {
                                // لازم المستخدم يختار — من غير زرار «إلغاء»
                                View cv = cd.findViewById(R.id.dlgCancel);
                                if (cv != null) cv.setVisibility(View.GONE);
                                cd.setCancelable(false);
                                cd.setCanceledOnTouchOutside(false);
                            }
                        } catch (Throwable ignored) {}
                    } catch (Throwable ignored) {}
                });
            } catch (Throwable ignored) {}
        });
    }

    private static String describeCrash(Throwable ex) {
        StringBuilder sb = new StringBuilder();
        try {
            sb.append(ex == null ? "خطأ مجهول" : String.valueOf(ex)).append("\n");
            if (ex != null) {
                for (StackTraceElement e : ex.getStackTrace()) {
                    sb.append("   at ").append(e).append("\n");
                    if (sb.length() > 3000) break;
                }
                Throwable c = ex.getCause();
                if (c != null && c != ex) sb.append("السبب: ").append(String.valueOf(c)).append("\n");
            }
        } catch (Throwable ignored) {}
        return sb.toString();
    }

    private static String shortText(String s, int max) {
        if (s == null) return "";
        return s.length() <= max ? s : s.substring(0, max) + "\n…";
    }

    /** بيحفظ آخر كراش في ملف عشان نقدر نقراه من الإعدادات. */
    private void saveCrashFile(String info) {
        try {
            java.io.File f = new java.io.File(getFilesDir(), "last_crash.txt");
            java.io.FileWriter w = new java.io.FileWriter(f, false);
            w.write(new java.util.Date().toString() + "\n" + info);
            w.flush();
            w.close();
        } catch (Throwable ignored) {}
    }

    /** إعادة تشغيل نضيفة للتطبيق. */
    private void restartApp() {
        try {
            Intent i = new Intent(this, SplashActivity.class);
            i.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TASK | Intent.FLAG_ACTIVITY_NEW_TASK);
            startActivity(i);
        } catch (Throwable ignored) {}
        try { finishAndRemoveTask(); } catch (Throwable ignored) {}
    }

    /** خلفية التطبيق الزجاجية (تدرّج + هالات نيون) — مبنية بالكود عشان تكون آمنة. */
    private void applyAppBackground() {
        try {
            View root = findViewById(R.id.root);
            if (root == null) return;
            // ===== ثيم Aurum: خلفية متحركة بدل الخلفية العادية =====
            if ("aurum".equals(themeName())) {
                applyAnimatedBg();
                return;
            }
            android.graphics.drawable.Drawable d = AppBg.build(this);
            if (d != null) root.setBackground(d);
        } catch (Throwable ignored) {}
    }

    private void bindShell() {
        barTitle = v(R.id.barTitle);
        barSub = v(R.id.barSub);
        statusBar = v(R.id.statusBar);
        uploadWrap = v(R.id.uploadWrap);
        uploadBar = v(R.id.uploadBar);
        uploadText = v(R.id.uploadText);
        statusText = v(R.id.statusText);
        statusProgress = v(R.id.statusProgress);
        content = v(R.id.content);
        composer = v(R.id.composer);
        quickBar = v(R.id.quickBar);
        input = v(R.id.input);
        btnSend = v(R.id.btnSend);
        btnAttach = v(R.id.btnAttach);
        btnMic = v(R.id.btnMic);
        btnBack = v(R.id.btnBack);
        btnChatMenu = v(R.id.btnChatMenu);
        btnMenu = v(R.id.btnMenu);
        btnSync = v(R.id.btnSync);
        attachScroll = v(R.id.attachScroll);
        attachRow = v(R.id.attachRow);
        quickScroll = v(R.id.quickScroll);
        quickRow = v(R.id.quickRow);

        tabHome = v(R.id.tabHome);
        tabFiles = v(R.id.tabFiles);
        tabSettings = v(R.id.tabSettings);
        tabBar = v(R.id.tabBar);
        tiHome = v(R.id.tiHome);
        tiFiles = v(R.id.tiFiles);
        tiSettings = v(R.id.tiSettings);
        txtHome = v(R.id.txtHome);
        txtFiles = v(R.id.txtFiles);
        txtSettings = v(R.id.txtSettings);
        dotHome = v(R.id.dotHome);
        dotFiles = v(R.id.dotFiles);
        dotSettings = v(R.id.dotSettings);

        safeClick(btnBack, this::onBackPressed);
        safeClick(btnMenu, this::openMenu);
        safeClick(btnChatMenu, this::chatMenu);
        safeClick(btnSync, () -> {
            if (!"home".equals(view)) showHome();
            syncConversations(true);
        });
        safeClick(btnSend, this::onSendClick);
        pressScale(btnSend);
        safeClick(btnAttach, this::pickFiles);
        safeClick(btnMic, this::voiceSheet);

        safeClick(tabHome, () -> { if (!"home".equals(view)) showHome(); });
        safeClick(tabFiles, () -> { if (!"files".equals(view)) showFiles(); });
        safeClick(tabSettings, () -> { if (!"settings".equals(view)) showSettings(); });

        if (input != null) {
            input.addTextChangedListener(new TextWatcher() {
                public void beforeTextChanged(CharSequence s, int a, int b2, int c) {}
                public void onTextChanged(CharSequence s, int a, int b2, int c) { updateSendIcon(); }
                public void afterTextChanged(Editable s) {}
            });
        }
        buildQuickChips();
        updateSendIcon();
    }


    /** اقتراحات سريعة فوق صندوق الكتابة — العنوان اللي يبان للمستخدم. */
    private static final String[] QUICK = {
            "🎨 تطبيق بواجهة مميزة",
            "🧮 تطبيق عملي بواجهة عربية",
            "🔁 حوّل السكربت لتطبيق APK",
            "📦 السورس + الـ APK"
    };

    /** ===== بدايات جاهزة على شاشة المحادثة الجديدة ===== */
    private static final String START_DESIGN =
            "ابني لي تطبيق أندرويد بواجهة قوية ومميزة: هوية بصرية واضحة (لون أساسي ولون تمييز مختلف عن البنفسجي الافتراضي)، "
            + "أيقونة launcher متجهية مش مربع لون، أزرار XML مخصّصة بحواف دائرية وحالات واضحة، RTL كامل، "
            + "وشاشة أولى عملية فيها الوظيفة الأساسية شغّالة. اقترح اتجاهين بصريين ونفّذ الأقوى، وسلّمني APK مبني ومختبَر.";

    private static final String START_APP =
            "ابني لي تطبيق عملي شغّال بالكامل: وظيفة واحدة بتعمل صح من غير أخطاء، شاشة أولى بسيطة فيها الزر الأساسي، "
            + "بيانات واقعية وحالة تحميل وحالة خطأ، وأيقونة launcher مميزة. سلّمني APK مبني ومختبَر.";

    private static final String START_IDEAS =
            "اقترح لي 3 أفكار تطبيقات مختلفة، ولكل فكرة: الاسم، الوظيفة في سطر، الاتجاه البصري، وصف الأيقونة، "
            + "وشكل الأزرار. وبعدين اختر الأقوى ونفّذها كامل وابني الـ APK.";

    /**
     * الطلب الكامل اللي يتبعت لكل اقتراح.
     * الأول ده «الفكرة»: طلب بناء كامل فيه الهوية البصرية والأيقونة
     * والأزرار والاتجاهات — عشان يوصّل لبرومبت البناء ويطلع فعلًا
     * تطبيق مش مجرد سكريبت.
     */
    private static final String[] QUICK_REQ = {
            "ابني لي تطبيق أندرويد عملي بواجهة قوية ومميزة: "
            + "اختار هوية بصرية واضحة (لون أساسي ولون تمييز مختلف عن البنفسجي الافتراضي)، "
            + "واقترح في ردك اتجاهين بصريين مختلفين ثم نفّذ الأقوى بالكامل من غير خلط. "
            + "الأيقونة لازم تكون أيقونة launcher حقيقية متجهية مش مربع لون، "
            + "والأزرار بأشكال XML مخصّصة بحواف دائرية وحالات (عادية · مضغوطة · معطّلة · جارٍ)، "
            + "والواجهة RTL بالكامل بخط عربي واضح وتباعد ثابت. "
            + "الشاشة الأولى لازم تكون عملية فيها الوظيفة الأساسية شغّالة فعليًا "
            + "(بيانات واقعية + تحميل + خطأ + نتيجة)، وكل زر ليه فعل حقيقي. "
            + "اختبر البناء بـ gradlew assembleDebug وسلّمني الـ APK مبني ومختبَر مع الأيقونة النهائية.",
            "اعمل لي تطبيق آلة حاسبة بواجهة عربية",
            "حوّل السكربت ده لتطبيق APK",
            "ابعتلي السورس + الـ APK"
    };

    /** بطلاصة البداية السريعة: تملأ صندوق الكتابة بطلب جاهز (أو تفتح منتقي الملفات). */
    private void bindStartTile(View v, final String text) {
        if (v == null) return;
        safeClick(v, () -> {
            try {
                if (text == null) { pickFiles(); return; }
                if (input == null) return;
                input.setText(text);
                input.setSelection(input.getText().length());
                input.requestFocus();
                showEmptyState(false);
                updateSendIcon();
            } catch (Throwable ignored) { }
        });
    }

    private void buildQuickChips() {
        if (quickRow == null) return;
        quickRow.removeAllViews();
        for (int ci = 0; ci < QUICK.length; ci++) {
            final String q = QUICK[ci];
            final String req = (ci < QUICK_REQ.length) ? QUICK_REQ[ci] : q;
            TextView chip = new TextView(this);
            chip.setText(q);
            chip.setTextSize(10.5f);
            chip.setTextColor(cMuted());
            chip.setBackgroundResource(R.drawable.bg_chip);
            chip.setPadding(dp(11), dp(7), dp(11), dp(7));
            chip.setSingleLine(true);
            chip.setEllipsize(android.text.TextUtils.TruncateAt.END);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            lp.setMargins(0, 0, dp(7), 0);
            chip.setLayoutParams(lp);
            chip.setOnClickListener(v -> {
                try {
                    boolean inChat = composer != null && composer.getVisibility() == View.VISIBLE;
                    if (input != null) {
                        input.setText(req);
                        input.setSelection(input.getText().length());
                    }
                    if (inChat) {
                        if (input != null) input.requestFocus();
                    } else {
                        // من الشاشة الرئيسية: افتح محادثة جديدة والاقتراح يبقى جاهز
                        pendingQuick = req;
                        newChat();
                    }
                } catch (Throwable t) { logError("quick: " + t); }
            });
            quickRow.addView(chip);
        }
        // الرجوع لبداية الشريط (في RTL البداية = أقصى اليمين) بدل ما يظهر
        // مقصوص من الطرفين زي ما كان بيحصل.
        try {
            final android.widget.HorizontalScrollView qs = v(R.id.quickScroll);
            if (qs != null) {
                qs.post(() -> {
                    try { qs.scrollTo(0, 0); } catch (Throwable ignored) { }
                    // تاني بعد ما القياس يخلص — القياس الأول بيرجّع عرض صفر
                    qs.postDelayed(() -> { try { qs.scrollTo(0, 0); } catch (Throwable ignored) { } }, 120);
                });
            }
        } catch (Throwable ignored) { }
    }

    /* ===================== ألوان حسب الثيم ===================== */

    /** هل الثيم فاتح؟ */
    private boolean isLight() {
        try { return prefs != null && prefs.getBoolean("light", false); }
        catch (Throwable t) { return false; }
    }

    /** لون نص أساسي حسب الثيم (بيتبع كل الثيمات من غير تكرار). */
    private int cText() {
        return themeColor("cText", Color.parseColor("#EDF3FB"));
    }

    /** لون نص ثانوي. */
    private int cText2() {
        return themeColor("cText2", Color.parseColor("#93A6BE"));
    }

    /** لون نص ثلاثي / وصف. */
    private int cMuted() {
        return themeColor("cMuted", Color.parseColor("#8B9EB6"));
    }

    /** لون باهت (أيقونات وحدود). */
    private int cMuted2() {
        return themeColor("cMuted2", Color.parseColor("#657A93"));
    }

    /** لون خط فاصل حسب الثيم. */
    private int cLine() {
        return themeColor("cLine", Color.parseColor("#1E2A3A"));
    }

    /** لون العلامة — بينضمّ لوني النيون. */
    private int cBrand() {
        return themeColor("cBrand", Color.parseColor("#2FD9A0"));
    }

    /** النيون الأساسي. */
    private int cNeon() {
        return themeColor("cNeon", Color.parseColor("#2FD9A0"));
    }

    /** النيون الثانوي. */
    private int cNeon2() {
        return themeColor("cNeon2", Color.parseColor("#22D3EE"));
    }

    /** لون النص فوق خلفية نيونية. */
    private int cOnBrand() {
        return themeColor("cOnBrand", Color.parseColor("#04120C"));
    }

    /** رد فعل ضغط ناعم للأزرار العائمة — بيعطي إحساس فاخر. */
    private void pressScale(final View v) {
        if (v == null) return;
        try {
            v.setOnTouchListener(new View.OnTouchListener() {
                @Override public boolean onTouch(View view, android.view.MotionEvent event) {
                    try {
                        int a = event.getActionMasked();
                        if (a == android.view.MotionEvent.ACTION_DOWN) {
                            view.animate().scaleX(0.93f).scaleY(0.93f).setDuration(90).start();
                        } else if (a == android.view.MotionEvent.ACTION_UP
                                || a == android.view.MotionEvent.ACTION_CANCEL) {
                            view.animate().scaleX(1f).scaleY(1f).setDuration(150).start();
                        }
                    } catch (Throwable ignored) {}
                    return false;
                }
            });
        } catch (Throwable ignored) {}
    }

    private void safeClickChips() { }

    private void safeClick(View b, Runnable r) {
        if (b != null) b.setOnClickListener(x -> {
            try { r.run(); }
            catch (Throwable t) { logError("click: " + t); toast("⚠ " + t); }
        });
    }

    /* ===================================================================
       أدوات الواجهة
       =================================================================== */

    private void setBar(String title, String sub, boolean back) {
        setTxt(barTitle, title);
        setTxt(barSub, sub);
        if (barSub != null) barSub.setVisibility(sub == null || sub.isEmpty() ? View.GONE : View.VISIBLE);
        if (btnBack != null) btnBack.setVisibility(back ? View.VISIBLE : View.GONE);
        if (btnMenu != null) btnMenu.setVisibility("chat".equals(view) ? View.GONE : View.VISIBLE);
        if (btnChatMenu != null) btnChatMenu.setVisibility("chat".equals(view) ? View.VISIBLE : View.GONE);
        if (btnSync != null) btnSync.setVisibility("home".equals(view) ? View.VISIBLE : View.GONE);
        try { applyTr(); } catch (Throwable ignored) {}
    }

    private void setStatus(String text) {
        if (!alive || statusBar == null) return;
        if (text != null) text = Tr.t(text);
        if (text == null || text.isEmpty()) {
            statusBar.setVisibility(View.GONE);
        } else {
            statusBar.setVisibility(View.VISIBLE);
            setTxt(statusText, text);
        }
    }

    /** يعرض دايلوج ويترجم نصوصه فورًا. */
    private AlertDialog showD(AlertDialog.Builder b) {
        AlertDialog d = b.create();
        d.show();
        try { Tr.applyTree(d.getWindow().getDecorView()); } catch (Throwable ignored) {}
        return d;
    }

    /**
     * نافذة موحّدة الشكل — الشكل نفسه لكل النوافذ:
     * أيقونة + عنوان + سطر وصف + متن + محتوى مخصص + صف أزرار مرتّب.
     *
     * @param icon   إيموجي صغير جنب العنوان
     * @param title  العنوان
     * @param sub    سطر وصف تحت العنوان (اختياري)
     * @param message متن النافذة (اختياري)
     * @param body   محتوى مخصص (حقل · قائمة) بيتضاف تحت المتن
     * @param okLabel نص الزر الأساسي
     * @param onOk   التنفيذ عند الضغط على الأساسي
     * @param neutralLabel نص الزر الثانوي (اختياري)
     * @param onNeutral التنفيذ عند الضغط على الثانوي (اختياري)
     */
    private AlertDialog showSheet(String icon, String title, String sub, String message,
                                  View body, String okLabel, Runnable onOk,
                                  String neutralLabel, Runnable onNeutral) {
        return showSheet(icon, title, sub, message, body, okLabel, onOk,
                neutralLabel, onNeutral, true);
    }

    /**
     * نافذة موحّدة — و dismissOnOk=false بتخلي النافذة مفتوحة بعد الضغط على الأساسي
     * (بنستخدمها في النماذج: لو في خطأ في الإدخال، النافذة تفضل مفتوحة وتكتب الخطأ).
     */
    /** نافذة موحّدة — بتوصّل بالمستوى اللي تحتها. */
    private AlertDialog showSheet(String icon, String title, String sub, String message,
                                  View body, String okLabel, Runnable onOk,
                                  String neutralLabel, Runnable onNeutral,
                                  boolean dismissOnOk) {
        return showSheet(icon, title, sub, message, body, okLabel, onOk,
                neutralLabel, onNeutral, dismissOnOk, false, false);
    }

    /**
     * النافذة الموحّدة — مع تحديد شكل الأزرار:
     *  • dismissOnOk=false → النافذة تفضل مفتوحة بعد الضغط على الأساسي
     *    (بنستخدمها في النماذج: لو في خطأ في الإدخال، النافذة تفضل مفتوحة
     *    وتكتب الخطأ).
     *  • dangerOk = الزر الأساسي خطر (حذف · فصل) → أحمر.
     *  • dangerNeutral = الزر الثانوي خطر (مسح · حذف).
     *  • نافذة معلومات (من غير أي إجراء) → زرار «إغلاق» واحد بس،
     *    من غير زرار «إلغاء» مكرر جنبه.
     */
    private AlertDialog showSheet(String icon, String title, String sub, String message,
                                  View body, String okLabel, Runnable onOk,
                                  String neutralLabel, Runnable onNeutral,
                                  boolean dismissOnOk, boolean dangerOk, boolean dangerNeutral) {
        try {
            View root = LayoutInflater.from(this).inflate(R.layout.dialog_sheet, null, false);
            TextView ic = vv(root, R.id.dlgIcon);
            TextView ti = vv(root, R.id.dlgTitle);
            TextView su = vv(root, R.id.dlgSub);
            TextView ms = vv(root, R.id.dlgMessage);
            LinearLayout bd = vv(root, R.id.dlgBody);
            TextView ok = vv(root, R.id.dlgOk);
            TextView cancel = vv(root, R.id.dlgCancel);
            TextView neu = vv(root, R.id.dlgNeutral);
            if (ic != null && icon != null) ic.setText(icon);
            setTxt(ti, title);
            if (su != null) {
                if (sub == null || sub.isEmpty()) su.setVisibility(View.GONE);
                else { su.setText(sub); su.setVisibility(View.VISIBLE); }
            }
            if (ms != null) {
                if (message == null || message.isEmpty()) ms.setVisibility(View.GONE);
                else { ms.setText(message); ms.setVisibility(View.VISIBLE); }
            }
            if (bd != null && body != null) bd.addView(body);
            final AlertDialog d = new AlertDialog.Builder(this).setView(root).create();
            d.setCanceledOnTouchOutside(true);
            // ===== الأزرار: نفس الشكل والمفتاح في كل النوافذ =====
            // نافذة معلومات (من غير أي إجراء) → زرار «إغلاق» واحد بس.
            final boolean info = (onOk == null);
            final String label = info ? BTN_CLOSE
                    : (okLabel == null || okLabel.isEmpty() ? BTN_OK : okLabel);
            if (ok != null) {
                ok.setText(label);
                if (dangerOk) {
                    // إجراء خطر (حذف · فصل) → لونه أحمر زي ما هو في باقي التطبيق
                    try { ok.setBackgroundResource(R.drawable.bg_btn_danger); } catch (Throwable ignored) { }
                    ok.setTextColor(themeColor("cOnDanger", Color.WHITE));
                }
                ok.setOnClickListener(v -> {
                    try { if (dismissOnOk) d.dismiss(); } catch (Throwable ignored) { }
                    if (onOk != null) onOk.run();
                });
            }
            if (cancel != null) {
                if (info || BTN_CLOSE.equals(label)) {
                    // زرار «إغلاق» وحده — من غير «إلغاء» مكرر جنبه
                    cancel.setVisibility(View.GONE);
                } else {
                    cancel.setOnClickListener(v -> {
                        try { d.dismiss(); } catch (Throwable ignored) { }
                    });
                }
            }
            if (neu != null) {
                if (neutralLabel == null || neutralLabel.isEmpty()) {
                    neu.setVisibility(View.GONE);
                } else {
                    neu.setText(neutralLabel);
                    neu.setVisibility(View.VISIBLE);
                    if (dangerNeutral)
                        neu.setTextColor(themeColor("cDanger", Color.parseColor("#EF4444")));
                    neu.setOnClickListener(v -> {
                        try { d.dismiss(); } catch (Throwable ignored) { }
                        if (onNeutral != null) onNeutral.run();
                    });
                }
            }
            d.show();
            try { Tr.applyTree(d.getWindow().getDecorView()); } catch (Throwable ignored) { }
            return d;
        } catch (Throwable t) {
            logError("sheet: " + t);
            return null;
        }
    }

    /** نافذة موحّدة بدون محتوى مخصص. */
    private AlertDialog showSheet(String icon, String title, String sub, String message,
                                  String okLabel, Runnable onOk) {
        return showSheet(icon, title, sub, message, null, okLabel, onOk, null, null);
    }

    /** نافذة موحّدة مع محتوى مخصص. */
    private AlertDialog showSheet(String icon, String title, String sub, String message,
                                  View body, String okLabel, Runnable onOk) {
        return showSheet(icon, title, sub, message, body, okLabel, onOk, null, null);
    }

    /** نافذة موحّدة مع زر ثانوي (من غير محتوى مخصص). */
    private AlertDialog showSheet(String icon, String title, String sub, String message,
                                  String okLabel, Runnable onOk,
                                  String neutralLabel, Runnable onNeutral) {
        return showSheet(icon, title, sub, message, null, okLabel, onOk, neutralLabel, onNeutral);
    }

    /** نافذة إجراء خطر (حذف · فصل) — الزر الأساسي أحمر. */
    private AlertDialog showSheetDanger(String icon, String title, String sub, String message,
                                        String okLabel, Runnable onOk) {
        return showSheet(icon, title, sub, message, null, okLabel, onOk,
                null, null, true, true, false);
    }

    /** نافذة فيها زر ثانوي خطر (زي «🗑 مسح السجل»). */
    private AlertDialog showSheetNeutralDanger(String icon, String title, String sub, String message,
                                               View body, String okLabel, Runnable onOk,
                                               String neutralLabel, Runnable onNeutral) {
        return showSheet(icon, title, sub, message, body, okLabel, onOk,
                neutralLabel, onNeutral, true, false, true);
    }

    /**
     * قائمة مرتّبة جوه النافذة الموحّدة — صفوف متساوية + فواصل بين كل صف.
     * كل القوائم اللي كانت AlertDialog بقت بنفس الشكل.
     */
    private AlertDialog showList(String icon, String title, String sub,
                                  List<String> items, List<Runnable> actions) {
        try {
            LinearLayout box = new LinearLayout(this);
            box.setOrientation(LinearLayout.VERTICAL);
            if (items != null) {
                for (int i = 0; i < items.size(); i++) {
                    if (i > 0) box.addView(dividerRow());
                    final int idx = i;
                    TextView row = new TextView(this);
                    row.setText(items.get(i));
                    row.setTextSize(13.5f);
                    row.setTextColor(cText());
                    row.setBackgroundResource(R.drawable.bg_row);
                    row.setPadding(dp(16), dp(14), dp(16), dp(14));
                    row.setOnClickListener(v -> {
                        try {
                            if (actions != null && idx < actions.size() && actions.get(idx) != null)
                                actions.get(idx).run();
                        } catch (Throwable t) { logError("listItem: " + t); }
                    });
                    box.addView(row, new LinearLayout.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT,
                            ViewGroup.LayoutParams.WRAP_CONTENT));
                }
            }
            ScrollView sv = new ScrollView(this);
            sv.addView(box);
            return showSheet(icon, title, sub, null, sv, "إغلاق", null);
        } catch (Throwable t) {
            logError("showList: " + t);
            return null;
        }
    }

    /** يبرز الكلمة المطابقة في اسم التطبيق (بحث التكاملات). */
    private CharSequence highlightMatch(String label, String q) {
        try {
            if (label == null) return "";
            if (q == null || q.trim().isEmpty()) return label;
            String needle = q.trim();
            int i = label.toLowerCase().indexOf(needle.toLowerCase());
            if (i < 0) return label;
            android.text.SpannableString ss = new android.text.SpannableString(label);
            ss.setSpan(new android.text.style.ForegroundColorSpan(cNeon()),
                    i, i + needle.length(),
                    android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            ss.setSpan(new android.text.style.StyleSpan(android.graphics.Typeface.BOLD),
                    i, i + needle.length(),
                    android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            return ss;
        } catch (Throwable t) {
            return label == null ? "" : label;
        }
    }

    /** نافذة إدخال نص — بنفس شكل النافذة الموحّدة. */
    private AlertDialog showInput(String icon, String title, String sub, String hint,
                                   String value, String okLabel, java.util.function.Consumer<String> onOk) {
        try {
            final EditText e = new EditText(this);
            e.setHint(hint);
            e.setText(value == null ? "" : value);
            e.setTextColor(cText());
            e.setHintTextColor(cMuted2());
            e.setTextSize(14f);
            e.setMaxLines(4);
            e.setPadding(dp(16), dp(14), dp(16), dp(14));
            try { e.setBackgroundResource(R.drawable.bg_input_field); } catch (Throwable ignored) { }
            LinearLayout box = new LinearLayout(this);
            box.setOrientation(LinearLayout.VERTICAL);
            box.addView(e, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            return showSheet(icon, title, sub, null, box, okLabel, () -> {
                try { if (onOk != null) onOk.accept(e.getText().toString()); }
                catch (Throwable t) { logError("input: " + t); }
            });
        } catch (Throwable t) {
            logError("showInput: " + t);
            return null;
        }
    }


    private void showUpload(String text, int pct) {
        if (uploadWrap == null) return;
        uploadWrap.setVisibility(View.VISIBLE);
        if (uploadText != null) uploadText.setText(Tr.t(text));
        if (uploadBar != null) uploadBar.setProgress(Math.max(0, Math.min(100, pct)));
    }

    private void hideUpload() {
        if (uploadWrap != null) uploadWrap.setVisibility(View.GONE);
    }

    /** الثيم الحالي: تلقائي، الثيمات اللونية، أو advanced_glass. */
    private String themeName() {
        return themeNameOf(this);
    }

    /** نفس المنطق بس static — عشان شاشة البداية تستخدمه كمان. */
    public static String themeNameOf(android.content.Context c) {
        String t = "auto";
        try {
            SharedPreferences sp = c.getSharedPreferences(PREF, android.content.Context.MODE_PRIVATE);
            t = sp.getString("theme", "auto");
        } catch (Throwable ignored) {}
        if (t == null || "auto".equals(t)) {
            // تلقائي: نهاري من 7 ص لـ 7 م، وليلي غير كده
            int h = java.util.Calendar.getInstance().get(java.util.Calendar.HOUR_OF_DAY);
            boolean day = h >= 7 && h < 19;
            try {
                int mode = c.getResources().getConfiguration().uiMode
                        & android.content.res.Configuration.UI_MODE_NIGHT_MASK;
                if (mode == android.content.res.Configuration.UI_MODE_NIGHT_NO) day = true;
                else if (mode == android.content.res.Configuration.UI_MODE_NIGHT_YES) day = false;
            } catch (Throwable ignored) {}
            return day ? "light" : "midnight";
        }
        return t;
    }

    /** style resource ID من اسم الثيم. */
    public static int themeResOf(String name) {
        if ("light".equals(name)) return R.style.AppTheme_Light;
        if ("ocean".equals(name)) return R.style.AppTheme_Ocean;
        if ("forest".equals(name)) return R.style.AppTheme_Forest;
        if ("sunset".equals(name)) return R.style.AppTheme_Sunset;
        if ("violet".equals(name)) return R.style.AppTheme_Violet;
        if ("cyberpunk".equals(name)) return R.style.AppTheme_Cyberpunk;
        if ("ruby".equals(name)) return R.style.AppTheme_Ruby;
        if ("arctic".equals(name)) return R.style.AppTheme_Arctic;
        if ("advanced_glass".equals(name)) return R.style.AppTheme_AdvancedGlass;
        if ("aurora".equals(name)) return R.style.AppTheme_Aurora;
        if ("noir_gold".equals(name)) return R.style.AppTheme_NoirGold;
        if ("sakura".equals(name)) return R.style.AppTheme_Sakura;
        if ("cobalt".equals(name)) return R.style.AppTheme_Cobalt;
        if ("sandstone".equals(name)) return R.style.AppTheme_Sandstone;
        if ("monolith".equals(name)) return R.style.AppTheme_Monolith;
        if ("aurum".equals(name)) return R.style.AppTheme_Aurum;
        if ("spectrum".equals(name)) return R.style.AppTheme_Spectrum;
        if ("prism".equals(name)) return R.style.AppTheme_Prism;
        return R.style.AppTheme;
    }

    private void applyChosenTheme() {
        String t = themeName();
        int res = themeResOf(t);
        try { setTheme(res); } catch (Throwable ignored) {}
        try {
            int bar = themeColor("cBg2", android.graphics.Color.parseColor("#0B1119"));
            getWindow().setStatusBarColor(bar);
            getWindow().setNavigationBarColor(bar);
        } catch (Throwable ignored) {}
    }

    /**
     * الخلفية المتحركة — بتتشغّل مع ثيم Aurum بس (الافتراضي بيكفي).
     * الألوان كلها من الثيم، والحركة بتوقف لما الشاشة تختفي عشان توفّر بطارية.
     */
    private void applyAnimatedBg() {
        try {
            String t = themeName();
            if (!"aurum".equals(t)) return;
            int c1 = themeColor("cBgDeep", 0xFF050308);
            int c2 = themeColor("cSurface2", 0xFF20162B);
            // النحاسي بيتخفّى شوية — الخلفية تفضل فاخرة غامقة مش برتقالية
            int c3 = dimColor(themeColor("cNeon2", 0xFFF0A868), 0.40f);
            int c4 = themeColor("cBg", 0xFF0A0710);
            int g1 = themeColor("cNeon", 0xFFE8C36A);
            int g2 = themeColor("cNeon2", 0xFFF0A868);
            aurumBg = new AurumBg(c1, c2, c3, c4, g1, g2);
            View root = findViewById(R.id.root);
            if (root != null) root.setBackground(aurumBg);
            aurumBg.start();
        } catch (Throwable t) {
            logError("animatedBg: " + t);
        }
    }

    /** يمزج لونين بنسبة 0..1 (0 = الأول، 1 = التاني). */
    private static int blendColors(int a, int b, float f) {
        try {
            int ar = (a >> 16) & 0xFF, ag = (a >> 8) & 0xFF, ab = a & 0xFF;
            int br = (b >> 16) & 0xFF, bg = (b >> 8) & 0xFF, bb = b & 0xFF;
            int r = (int) (ar + (br - ar) * f);
            int g = (int) (ag + (bg - ag) * f);
            int bl = (int) (ab + (bb - ab) * f);
            return 0xFF000000 | (r << 16) | (g << 8) | bl;
        } catch (Throwable t) {
            return a;
        }
    }

    /** يعتم لون (بيخفّف سطوعه) — من غير أي لون ثابت. */
    private static int dimColor(int c, float f) {
        try {
            int a = (c >>> 24) & 0xFF;
            int r = (int) (((c >> 16) & 0xFF) * f);
            int g = (int) (((c >> 8) & 0xFF) * f);
            int b = (int) ((c & 0xFF) * f);
            return (a << 24) | (r << 16) | (g << 8) | b;
        } catch (Throwable t) {
            return c;
        }
    }

    /** أكواد الثيمات — المصدر الوحيد للحقيقة (اختيار + اسم + تمييز فاتح). */
    private static final String[] THEME_CODES = {
            "auto", "midnight", "ocean", "forest", "sunset", "violet", "light",
            "cyberpunk", "ruby", "arctic", "advanced_glass", "aurora", "noir_gold",
            "sakura", "cobalt", "sandstone", "monolith", "aurum", "spectrum", "prism"};

    private static final String[] THEME_NAMES = {
            "🎨 تلقائي (نهار/ليل)", "🌙 Midnight", "🌊 Ocean", "🌲 Forest",
            "🌇 Sunset", "🔮 Violet", "☀️ Light", "⚡ Cyberpunk — بنفسجي/نيون",
            "💎 Ruby — قرمزي/ذهبي", "❄️ Arctic — جليدي/سماوي",
            "🫧 Advanced Glassmorphism — زجاج متقدم", "🌌 Aurora — زمردي/فيروزي",
            "🖤 Noir Gold — أسود/ذهبي", "🌸 Sakura — وردي فاتح", "🔷 Cobalt — أزرق ملكي",
            "🏜️ Sandstone — رملي دافئ", "🟠 Monolith — أسود/كهرماني",
            "👑 Aurum — ذهبي فاخر + خلفية متحركة",
            "🌈 Spectrum — طيف ملوّن (بنفسجي · وردي · سماوي)",
            "💠 Prism — سماوي · ليموني بارد"};

    /** الاسم المختصر للثيم (بيتعرض في صف «الثيم» في الإعدادات). */
    static String themeLabel(String code) {
        if (code == null) return "Midnight";
        if ("auto".equals(code)) return "تلقائي";
        if ("midnight".equals(code)) return "Midnight";
        if ("ocean".equals(code)) return "Ocean";
        if ("forest".equals(code)) return "Forest";
        if ("sunset".equals(code)) return "Sunset";
        if ("violet".equals(code)) return "Violet";
        if ("light".equals(code)) return "Light";
        if ("cyberpunk".equals(code)) return "Cyberpunk";
        if ("ruby".equals(code)) return "Ruby";
        if ("arctic".equals(code)) return "Arctic";
        if ("advanced_glass".equals(code)) return "Advanced Glass";
        if ("aurora".equals(code)) return "Aurora";
        if ("noir_gold".equals(code)) return "Noir Gold";
        if ("sakura".equals(code)) return "Sakura";
        if ("cobalt".equals(code)) return "Cobalt";
        if ("sandstone".equals(code)) return "Sandstone";
        if ("monolith".equals(code)) return "Monolith";
        if ("aurum".equals(code)) return "Aurum";
        if ("spectrum".equals(code)) return "Spectrum";
        if ("prism".equals(code)) return "Prism";
        return "Midnight";
    }

    /** اسم الثيم الحالي كما يظهر للمستخدم (تلقائي = الاسم بعد resolve + التسمية). */
    private String currentThemeLabel() {
        String code = prefs.getString("theme", "auto");
        if ("auto".equals(code)) return "تلقائي · " + themeLabel(themeName());
        return themeLabel(code);
    }

    private void pickTheme() {
        final String[] codes = THEME_CODES;
        final String[] names = THEME_NAMES;
        int cur = 0;
        String saved = prefs.getString("theme", "auto");
        for (int i = 0; i < codes.length; i++) if (codes[i].equals(saved)) cur = i;
        List<String> items = new ArrayList<>();
        List<Runnable> acts = new ArrayList<>();
        for (int i = 0; i < names.length; i++) {
            final int idx = i;
            items.add((i == cur ? "●  " : "○  ") + names[i]);
            acts.add(() -> {
                prefs.edit().putString("theme", codes[idx])
                        .putBoolean("light", "light".equals(codes[idx])).apply();
                recreate();
            });
        }
        showList("🎨", "الثيم", "اختار الثيم اللي يعجبك", items, acts);
    }

    /** ينزل لآخر رسالة — بيتنادى من الزر العائم أو من الإعداد. */
    private void scrollToBottom() {
        if (msgList == null || msgs.isEmpty()) return;
        try { msgList.setSelection(msgs.size() - 1); } catch (Throwable ignored) {}
    }

    /** النزول التلقائي مقفول افتراضيًا. */
    private boolean autoScroll() {
        // مفعّل افتراضيًا (كان مقفول فالمستخدم مكانش بيشوف الرد وهو بيكتب)
        return prefs != null && prefs.getBoolean("autoscroll", true);
    }

    /** بنتبع آخر الرد أثناء البث (إلا لو المستخدم طلع لفوق بنفسه). */
    private boolean streamFollow = true;

    private void maybeScroll() {
        try {
            // لو النزول التلقائي مقفول، أو المستخدم طلع لفوق بنفسه → ما ننزّلوش.
            // قبل كده كان بينزل لآخر رسالة مع **كل** إعادة رسم حتى لو مش شغال،
            // فالمستخدم ما كانش يقدر يتمرّر لفوق (كل حركة كانت بترجع تاني).
            if (!autoScroll() || !streamFollow) {
                if (fabDown != null) fabDown.setVisibility(View.VISIBLE);
                return;
            }
            scrollToBottom();
        } catch (Throwable ignored) { }
    }

    /** يفتح رابط جوه المتصفح الداخلي (HtmlViewerActivity) بدل الخروج للمتصفح. */
    private void openInAppBrowser(String url) {
        try {
            if (url == null || url.trim().isEmpty()) return;
            Intent i = new Intent(this, HtmlViewerActivity.class);
            i.putExtra("url", url.trim());
            i.putExtra("name", url.trim());
            startActivity(i);
        } catch (Throwable t) {
            try { startActivity(new Intent(Intent.ACTION_VIEW, android.net.Uri.parse(url))); }
            catch (Throwable ignored) { toast("مش قادر أفتح الرابط"); }
        }
    }

    /**
     * يخلّي أي رابط في نص الرسالة قابل للضغط ويفتح **جوه التطبيق**.
     * النص القابل للتحديد بيتقفل للحقول اللي فيها روابط لأن الاتنين بيتعارضوا.
     */
    private void bindLinks(final TextView tv, String text) {
        if (tv == null) return;
        try {
            if (text == null || !(text.contains("http://") || text.contains("https://")
                    || text.contains("www."))) {
                return;
            }
            tv.setTextIsSelectable(false);
            android.text.util.Linkify.addLinks(tv, android.text.util.Linkify.WEB_URLS);
            tv.setLinksClickable(true);
            tv.setFocusable(false);
            tv.setFocusableInTouchMode(false);
            tv.setMovementMethod(new android.text.method.LinkMovementMethod() {
                @Override
                public boolean onTouchEvent(TextView w, android.text.Spannable buf,
                                            android.view.MotionEvent e) {
                    try {
                        if (e.getAction() == android.view.MotionEvent.ACTION_UP) {
                            int x = (int) e.getX() - w.getTotalPaddingLeft() + w.getScrollX();
                            int y = (int) e.getY() - w.getTotalPaddingTop() + w.getScrollY();
                            android.text.Layout l = w.getLayout();
                            if (l != null) {
                                int line = l.getLineForVertical(y);
                                int off = l.getOffsetForHorizontal(line, x);
                                android.text.style.URLSpan[] sp =
                                        buf.getSpans(off, off, android.text.style.URLSpan.class);
                                if (sp.length > 0) {
                                    openInAppBrowser(sp[0].getURL());
                                    return true;
                                }
                            }
                        }
                    } catch (Throwable ignored) { }
                    return super.onTouchEvent(w, buf, e);
                }
            });
        } catch (Throwable ignored) { }
    }

    private void toast(String s) {
        Toast.makeText(this, Tr.t(s), Toast.LENGTH_SHORT).show();
    }

    /** ترجمة كل النصوص الظاهرة (بدون لمس رسائل المحادثة). */
    private void applyTr() {
        try {
            if (android.os.Build.VERSION.SDK_INT >= 17) {
                getWindow().getDecorView().setLayoutDirection(
                        "ar".equals(Tr.current()) ? View.LAYOUT_DIRECTION_RTL
                                : View.LAYOUT_DIRECTION_LTR);
            }
            if (Tr.current().equals("ar")) return;
            Tr.applyTree(getWindow().getDecorView(), msgList);
            ui.postDelayed(() -> {
                try { Tr.applyTree(getWindow().getDecorView(), msgList); } catch (Throwable ignored) {}
            }, 220);
        } catch (Throwable ignored) {}
    }

    private void swapPage(int layout) {
        if (content == null) return;
        try {
            content.removeAllViews();
            View v = LayoutInflater.from(this).inflate(layout, content, false);
            content.addView(v);
            applyTr();
        } catch (Throwable t) {
            // بدل ما نسيب الشاشة فاضية (سودا) — نوري المستخدم الخطأ
            try { logError("swapPage: " + t); } catch (Throwable ignored) {}
            try {
                content.removeAllViews();
                TextView tv = new TextView(this);
                tv.setText("مش قادر يعرض الشاشة دي:\n" + t);
                tv.setTextColor(themeColor("cErrorText", Color.parseColor("#FFB3B3")));
                tv.setTextSize(13f);
                tv.setPadding(dp(30), dp(60), dp(30), dp(30));
                content.addView(tv);
            } catch (Throwable ignored) {}
        }
    }

    /** يظلل تبويب نشط + يبيّن مؤشره. */
    private void setTab(String active) {
        int on = cBrand();
        int off = cMuted2();
        if (tiHome != null) tiHome.setColorFilter("home".equals(active) ? on : off);
        if (txtHome != null) txtHome.setTextColor("home".equals(active) ? on : off);
        if (tiFiles != null) tiFiles.setColorFilter("files".equals(active) ? on : off);
        if (txtFiles != null) txtFiles.setTextColor("files".equals(active) ? on : off);
        if (tiSettings != null) tiSettings.setColorFilter("settings".equals(active) ? on : off);
        if (txtSettings != null) txtSettings.setTextColor("settings".equals(active) ? on : off);
        // ===== مؤشر التبويب النشط =====
        if (dotHome != null) dotHome.setVisibility("home".equals(active) ? View.VISIBLE : View.GONE);
        if (dotFiles != null) dotFiles.setVisibility("files".equals(active) ? View.VISIBLE : View.GONE);
        if (dotSettings != null) dotSettings.setVisibility("settings".equals(active) ? View.VISIBLE : View.GONE);
        // النص النشط عريض وباقي التبويبات عادي
        if (txtHome != null) txtHome.setTypeface(null, "home".equals(active)
                ? android.graphics.Typeface.BOLD : android.graphics.Typeface.NORMAL);
        if (txtFiles != null) txtFiles.setTypeface(null, "files".equals(active)
                ? android.graphics.Typeface.BOLD : android.graphics.Typeface.NORMAL);
        if (txtSettings != null) txtSettings.setTypeface(null, "settings".equals(active)
                ? android.graphics.Typeface.BOLD : android.graphics.Typeface.NORMAL);
    }

    /** التبويبات تظهر في home/files/settings فقط. */
    private void setTabBarVisible(boolean on) {
        if (tabBar != null) tabBar.setVisibility(on ? View.VISIBLE : View.GONE);
    }

    private void updateSendIcon() {
        if (!alive || btnSend == null) return;
        final String cid = "chat".equals(view) && currentConv != null ? currentConv.id : "";
        sendButtonCid = cid == null ? "" : cid;
        if (creatingChat) {
            btnSend.setImageResource(R.drawable.ic_send);
            UiKit.styleIconBtn(this, btnSend, false);
            btnSend.setEnabled(false);
            btnSend.setAlpha(0.55f);
            return;
        }
        boolean has = (input != null && input.getText().length() > 0) || !attachments.isEmpty();
        boolean busyStream = !sendButtonCid.isEmpty() && isStreaming(sendButtonCid);
        Run activeRun = sendButtonCid.isEmpty() ? null : runs.get(sendButtonCid);
        boolean stopping = activeRun != null && activeRun.stopping;
        // أثناء البث: الزر يبقى «إيقاف» بس لو المستخدم ما كتبش حاجة
        if (busyStream && !has) {
            btnSend.setImageResource(R.drawable.ic_stop);
            UiKit.styleIconBtn(this, btnSend, true);        // زر إيقاف — أحمر
            btnSend.setEnabled(!stopping);
            btnSend.setAlpha(stopping ? 0.55f : 1f);
        } else {
            btnSend.setEnabled(true);
            btnSend.setImageResource(R.drawable.ic_send);
            UiKit.styleIconBtn(this, btnSend, false);       // زر إرسال — نيون
            btnSend.setAlpha(has ? 1f : 0.45f);
        }
        // الرد خلص → ابعت الرسالة اللي اتجمّلت أثناء البث
        if (!busyStream && queuedText != null) {
            try { ui.post(this::flushQueued); } catch (Throwable ignored) {}
        }
    }

    /* ===================================================================
       شاشة الدخول
       =================================================================== */

    private void showGate(String err) {
        view = "gate";
        if (composer != null) composer.setVisibility(View.GONE);
        if (quickBar != null) quickBar.setVisibility(View.GONE);
        setTabBarVisible(false);
        setBar("Mode Agent", "الدخول مطلوب", false);
        setStatus(null);
        swapPage(R.layout.page_gate);
        pageGate = content == null || content.getChildCount() == 0 ? null : content.getChildAt(0);

        EditText pass = vv(pageGate, R.id.gatePass);
        TextView errTv = vv(pageGate, R.id.gateError);
        String saved = api == null ? "" : api.password();
        // ما نمسحش اللي المستخدم كتبه — نرجّع آخر باسورد مكتوب قبل أي خطأ
        String fill = (gatePw != null && !gatePw.isEmpty()) ? gatePw : (saved == null ? "" : saved);
        if (pass != null && fill != null && !fill.isEmpty()) pass.setText(fill);
        if (errTv != null) {
            if (err != null && !err.isEmpty()) {
                errTv.setVisibility(View.VISIBLE);
                errTv.setText(err);
            } else {
                errTv.setVisibility(View.GONE);
                errTv.setText("");
            }
        }
        if (pass != null) {
            try {
                pass.setSelection(pass.getText().length());
                pass.requestFocus();
                // Enter = دخول
                pass.setOnEditorActionListener((v, actionId, ev) -> {
                    if (actionId == android.view.inputmethod.EditorInfo.IME_ACTION_GO
                            || actionId == android.view.inputmethod.EditorInfo.IME_ACTION_DONE
                            || (ev != null && ev.getKeyCode() == android.view.KeyEvent.KEYCODE_ENTER)) {
                        try { gateLogin(); } catch (Throwable ignored) {}
                        return true;
                    }
                    return false;
                });
            } catch (Throwable ignored) {}
        }

        // الأزرار TextView بنفس ستايل AppButton (مش أزرار أندرويد الافتراضية)
        TextView bLogin = vv(pageGate, R.id.btnGateLogin);
        TextView bNew = vv(pageGate, R.id.btnGateNew);
        TextView bDev = vv(pageGate, R.id.btnGateDevice);
        TextView bEmail = vv(pageGate, R.id.btnGateEmail);
        TextView bServer = vv(pageGate, R.id.btnGateServer);

        safeClick(bLogin, this::gateLogin);
        safeClick(bNew, this::showAccountSheet);
        safeClick(bDev, this::doRestoreDevice);
        safeClick(bEmail, () -> {
            String pw = pass == null ? "" : pass.getText().toString().trim();
            if (pw.isEmpty()) { gateError("اكتب باسوردك الأول عشان نستعيد الحساب"); return; }
            doRestoreEmail(pw);
        });
        safeClick(bServer, this::askServer);
        setGateBusy(false);
    }

    /** يتعامل مع ضغطة «دخول بالباسورد» — من الزر أو من Enter، بنفس المعالجة. */
    private void gateLogin() {
        if (busy) return;
        EditText pass = pageGate == null ? null : vv(pageGate, R.id.gatePass);
        String pw = pass == null ? "" : pass.getText().toString().trim();
        if (pw.length() < 4) { gateError("الباسورد لازم يكون 4 حروف على الأقل"); return; }
        gatePw = pw;
        doLogin(pw);
    }

    /** يعرض خطأ في البوابة من غير ما يعيد بناء الصفحة (يحافظ على التركيز والكتابة). */
    private void gateError(String msg) {
        if (msg == null || msg.isEmpty()) return;
        TextView errTv = ("gate".equals(view) && pageGate != null) ? vv(pageGate, R.id.gateError) : null;
        if (errTv == null) { showGate(msg); return; }
        errTv.setVisibility(View.VISIBLE);
        errTv.setText(msg);
        try {
            errTv.setAlpha(0f);
            errTv.animate().alpha(1f).setDuration(160).start();
        } catch (Throwable ignored) {}
    }

    /** يعطّل زر الدخول أثناء الطلب عشان متبعتش طلبين. */
    private void setGateBusy(boolean on) {
        try {
            TextView b = pageGate == null ? null : vv(pageGate, R.id.btnGateLogin);
            if (b != null) {
                b.setEnabled(!on);
                b.setText(on ? "بندخل…" : "دخول بالباسورد");
                b.setAlpha(on ? 0.8f : 1f);
            }
        } catch (Throwable ignored) {}
    }

    private void doLogin(String pw) {
        if (busy) return;
        busy = true;
        setGateBusy(true);
        setStatus("بندخل على حسابك…");
        new Thread(() -> {
            Api.LoginResult r = null;
            String err = null;
            try { r = api.login(pw); }
            catch (Throwable t) {
                logError("login: " + t);
                err = "تعذّر الوصول للسيرفر — اتأكد من النت";
            }
            final Api.LoginResult rr = r;
            final String ee = err;
            ui.post(() -> {
                setStatus(null);
                busy = false;
                setGateBusy(false);
                if (rr != null && rr.ok) onLoggedIn(rr);
                else gateError(rr != null && rr.error != null && !rr.error.isEmpty()
                        ? rr.error : (ee != null ? ee : "فشل تسجيل الدخول — جرّب تاني"));
            });
        }).start();
    }

    private void doRestoreDevice() {
        if (busy) return;
        busy = true;
        setStatus("بندوّر على حساب الجهاز ده…");
        new Thread(() -> {
            Api.LoginResult r = null;
            String err = null;
            try { r = api.restoreByDevice(); }
            catch (Throwable t) {
                logError("restoreDev: " + t);
                err = "تعذّر الوصول للسيرفر — اتأكد من النت";
            }
            final Api.LoginResult rr = r;
            final String ee = err;
            ui.post(() -> {
                setStatus(null);
                busy = false;
                if (rr != null && rr.ok) {
                    onLoggedIn(rr);
                    showPasswordDialog(rr.email, rr.password, rr.user);
                } else {
                    gateError(rr != null && rr.error != null && !rr.error.isEmpty()
                            ? rr.error : (ee != null ? ee : "مفيش حساب محفوظ على الجهاز"));
                }
            });
        }).start();
    }

    private void doRestoreEmail(String pw) {
        if (busy) return;
        busy = true;
        setStatus("بنستعيد الحساب… ممكن تاخد دقيقة");
        new Thread(() -> {
            Api.LoginResult r = null;
            String err = null;
            try { r = api.restoreAccount(pw); }
            catch (Throwable t) {
                logError("restoreMail: " + t);
                err = "تعذّر الوصول للسيرفر — اتأكد من النت";
            }
            final Api.LoginResult rr = r;
            final String ee = err;
            ui.post(() -> {
                setStatus(null);
                busy = false;
                if (rr != null && rr.ok) onLoggedIn(rr);
                else gateError(rr != null && rr.error != null && !rr.error.isEmpty()
                        ? rr.error : (ee != null ? ee : "مفيش حساب بهذا الباسورد"));
            });
        }).start();
    }

    private void onLoggedIn(Api.LoginResult r) {
        loadConvs();
        showHome();
        syncConversations(false);
    }

    private void showPasswordDialog(String email, String pw, String user) {
        if (pw == null || pw.isEmpty()) return;
        showSheet("✅", "تم استعادة حسابك",
                "احفظ الباسورد كويس — ده مفتاح حسابك.",
                "الحساب: " + (email == null || email.isEmpty() ? user : email) + "\n\n"
                        + "الباسورد:\n" + pw,
                "📋 انسخ الباسورد", () -> {
                    try {
                        android.content.ClipboardManager cm =
                                (android.content.ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
                        cm.setPrimaryClip(android.content.ClipData.newPlainText("password", pw));
                    } catch (Throwable t) { logError("copy: " + t); }
                }, "تمام", null);
    }

    private void askServer() {
        final EditText e = new EditText(this);
        e.setText(api.server());
        e.setHint("http://…");
        e.setSingleLine(true);
        e.setTextColor(cText());
        e.setHintTextColor(cMuted2());
        e.setInputType(android.text.InputType.TYPE_TEXT_VARIATION_URI);
        e.setPadding(dp(14), dp(12), dp(14), dp(12));
        try { e.setBackgroundResource(R.drawable.bg_input_field); } catch (Throwable ignored) {}
        showSheet("🌐", "عنوان السيرفر",
                "عنوان الـ API اللي بيتواصل معاه التطبيق.",
                null, e, BTN_SAVE, () -> {
                    api.setServer(e.getText().toString());
                });
    }

    /* ===================================================================
       الهوم
       =================================================================== */

    private void showHome() {
        stashDraft();
        view = "home";
        currentConv = null;
        if (composer != null) composer.setVisibility(View.GONE);
        // الاقتراحات تظهر جوه المحادثة بس — مش في قائمة المحادثات
        if (quickBar != null) quickBar.setVisibility(View.GONE);
        setTab("home");
        setTabBarVisible(true);
        setBar("Mode Agent", api == null ? "" : api.email(), false);
        setStatus(null);
        swapPage(R.layout.page_home);
        pageHome = content == null || content.getChildCount() == 0 ? null : content.getChildAt(0);

        convList = vv(pageHome, R.id.convList);
        emptyState = vv(pageHome, R.id.emptyState);
        statConvs = vv(pageHome, R.id.statConvs);
        statFiles = vv(pageHome, R.id.statFiles);
        statApk = vv(pageHome, R.id.statApk);
        searchInput = vv(pageHome, R.id.searchInput);
        ImageButton clearSearch = vv(pageHome, R.id.btnClearSearch);
        View qaNew = vv(pageHome, R.id.qaNew);
        View qaSync = vv(pageHome, R.id.qaSync);
        View qaFiles = vv(pageHome, R.id.qaFiles);
        View fabNew = vv(pageHome, R.id.fabNew);
        safeClick(vv(pageHome, R.id.emptyCta), this::newChat);

        convAdapter = new ConvAdapter();
        if (convList != null) {
            convList.setAdapter(convAdapter);
            convList.setOnItemClickListener((p, vw, pos, id) -> {
                try {
                    Object o = convAdapter.getItem(pos);
                    if (o instanceof Api.Conv) openChat((Api.Conv) o);
                } catch (Throwable t) { logError("itemClick: " + t); }
            });
            convList.setOnItemLongClickListener((p, vw, pos, id) -> {
                try {
                    Object o = convAdapter.getItem(pos);
                    if (o instanceof Api.Conv) convOptions((Api.Conv) o);
                } catch (Throwable t) { logError("itemLong: " + t); }
                return true;
            });
        }

        safeClick(fabNew, this::newChat);
        pressScale(fabNew);
        safeClick(qaNew, this::newChat);
        safeClick(qaSync, () -> syncConversations(true));
        safeClick(qaFiles, this::showFiles);

        if (searchInput != null) {
            searchInput.setText(search);
            searchInput.addTextChangedListener(new TextWatcher() {
                public void beforeTextChanged(CharSequence s, int a, int b2, int c) {}
                public void onTextChanged(CharSequence s, int a, int b2, int c) {
                    search = s.toString().trim().toLowerCase();
                    if (clearSearch != null)
                        clearSearch.setVisibility(search.isEmpty() ? View.GONE : View.VISIBLE);
                    try { renderHome(); } catch (Throwable t) { logError("renderHome: " + t); }
                }
                public void afterTextChanged(Editable s) {}
            });
        }
        safeClick(clearSearch, () -> { if (searchInput != null) searchInput.setText(""); });

        renderHome();
    }

    private List<Api.Conv> visibleConvs() {
        List<Api.Conv> l = new ArrayList<>();
        for (Api.Conv c : convs) {
            if (!search.isEmpty()) {
                String t = (c.title == null ? "" : c.title).toLowerCase();
                String s = (c.snippet == null ? "" : c.snippet).toLowerCase();
                String id = c.id == null ? "" : c.id.toLowerCase();
                if (!t.contains(search) && !s.contains(search) && !id.contains(search)) continue;
            }
            l.add(c);
        }
        Collections.sort(l, (a, b) -> {
            if (a.pinned != b.pinned) return a.pinned ? -1 : 1;
            if (b.updated != a.updated) return Long.compare(b.updated, a.updated);
            return Long.compare(b.created, a.created);
        });
        return l;
    }

    private void renderHome() {
        try {
            if (convAdapter == null) return;
            List<Api.Conv> l = visibleConvs();
            convAdapter.setData(l);

            boolean reallyEmpty = convs.isEmpty();
            boolean filteredOut = !reallyEmpty && l.isEmpty();
            if (emptyState != null) emptyState.setVisibility(reallyEmpty || filteredOut ? View.VISIBLE : View.GONE);
            if (convList != null) convList.setVisibility(l.isEmpty() ? View.GONE : View.VISIBLE);

            setTxt(statConvs, "💬 " + convs.size() + " محادثة");
            int files = 0, apks = 0;
            for (Api.Conv c : convs) {
                int n = c.files == null ? 0 : c.files.size();
                files += n;
                for (String fn : c.files) if (fn.toLowerCase().endsWith(".apk")) apks++;
            }
            setTxt(statFiles, "📦 " + files + " ملف");
            if (statApk != null) {
                statApk.setVisibility(apks > 0 ? View.VISIBLE : View.GONE);
                setTxt(statApk, "📱 " + apks + " APK");
            }
        } catch (Throwable t) {
            logError("renderHome: " + t);
        }
    }

    /** نص بينتبعت أول ما تفتح محادثة جديدة (لو المستخدم طلب «محادثة جديدة»). */
    private String pendingSend = "";

    /**
     * لو الرسالة نية «محادثة جديدة» — رجّع النص المتبقي (سلسلة فاضية = محادثة فاضية).
     * بيرجع null لو الرسالة مش طلب محادثة جديدة.
     */
    private String stripNewChatIntent(String text) {
        if (text == null) return null;
        String t = text.trim();
        if (t.isEmpty() || t.length() > 70) return null;
        String n = t.toLowerCase()
                .replace("\u0623", "\u0627").replace("\u0625", "\u0627").replace("\u0622", "\u0627")
                .replace("\u0649", "\u064a").replace("\u0629", "\u0647").replace("\u0624", "\u0648");
        String[] keys = {
                "\u0645\u062d\u0627\u062f\u062b\u0629 \u062c\u062f\u064a\u062f\u0629",
                "\u0645\u062d\u0627\u062f\u062b\u0629 \u0627\u062e\u0631\u0649",
                "\u0645\u062d\u0627\u062f\u062b\u0629 \u062c\u062f\u064a\u062f\u0647",
                "\u0634\u0627\u062a \u062c\u062f\u064a\u062f",
                "\u0627\u0628\u062f\u0623 \u0645\u062d\u0627\u062f\u062b\u0629",
                "\u0627\u0641\u062a\u062d \u0645\u062d\u0627\u062f\u062b\u0629",
                "\u0645\u062d\u0627\u062f\u062b\u0629 \u0641\u064a",
                "new chat", "new conversation", "start a new chat", "fresh chat"
        };
        for (String k : keys) {
            int idx = n.indexOf(k);
            if (idx < 0) continue;
            String pre = n.substring(0, idx).trim();
            if (!pre.isEmpty() && !pre.matches("^[\\p{P}\\p{S}\\s]*$")) continue;
            String rest = t.substring(idx + k.length()).trim();
            rest = rest.replaceFirst("^[\\p{P}\\p{S}\\s]+", "");
            return rest;
        }
        return null;
    }

    private void newChat() {
        if (busy) return;
        final String previousContext = capturePreviousContext();
        busy = true;
        creatingChat = true;
        updateSendIcon();
        setStatus("بنفتح محادثة جديدة…");
        new Thread(() -> {
            String cid = null;
            String err = null;
            try { cid = api.newConversation(); }
            catch (Throwable t) {
                logError("newConv: " + t);
                err = "تعذّر فتح محادثة جديدة — اتأكد من النت";
            }
            final String c2 = cid;
            final String e2 = err;
            ui.post(() -> {
                setStatus(null);
                busy = false;
                creatingChat = false;
                if (c2 == null || c2.isEmpty()) {
                    toast(e2 != null ? e2 : "⚠ فشل إنشاء محادثة — جرّب تاني");
                    updateSendIcon();
                    return;
                }
                Api.Conv c = new Api.Conv();
                c.id = c2;
                c.title = "";
                c.created = System.currentTimeMillis();
                c.updated = c.created;
                convs.add(0, c);
                // علامة محلية تمنع استعادة رد قديم/عام على شاشة محادثة جديدة وفارغة.
                prefs.edit().putBoolean("new_empty:" + c.id, true).apply();
                if (!previousContext.isEmpty())
                    prefs.edit().putString("previous_context:" + c.id, previousContext).apply();
                saveConvs();
                openChat(c);
                // لو الطلب كان «محادثة جديدة + كلام» — ابعت الكلام في المحادثة الجديدة
                final String ps = pendingSend;
                pendingSend = "";
                if (!ps.isEmpty()) sendMsg(ps);
            });
        }).start();
    }

    /** ينشئ سياقًا محدودًا من المحادثة الأخيرة فقط عند تفعيل الخيار صراحةً. */
    private String capturePreviousContext() {
        if (!prefs.getBoolean("rememberPreviousConversation", false)) return "";
        try {
            String sourceCid = currentConv == null ? prefs.getString("lastChat", "") : currentConv.id;
            if (sourceCid == null || sourceCid.isEmpty()) return "";
            List<Msg> source = currentConv != null && sourceCid.equals(currentConv.id)
                    ? new ArrayList<>(msgs) : loadMsgs(sourceCid);
            StringBuilder out = new StringBuilder();
            int start = Math.max(0, source.size() - 30);
            for (int i = start; i < source.size(); i++) {
                Msg m = source.get(i);
                if (m == null || !("user".equals(m.t) || "ai".equals(m.t))) continue;
                String text = m.text == null ? "" : m.text.trim();
                if (text.isEmpty()) continue;
                text = text.replaceAll("(?i)(bearer\\s+)[a-z0-9._~+/=-]+", "$1[محذوف]")
                        .replaceAll("(?i)(password|token|secret|api[_ -]?key)\\s*[:=]\\s*[^\\s,;]+", "$1=[محذوف]")
                        .replaceAll("https?://\\S+", "[رابط محذوف]");
                String line = ("user".equals(m.t) ? "المستخدم: " : "الوكيل: ") + text + "\n";
                if (out.length() + line.length() > 12000) break;
                out.append(line);
            }
            return out.toString().trim();
        } catch (Throwable t) {
            logError("capturePreviousContext: " + t);
            return "";
        }
    }

    private void clearPendingPreviousContexts() {
        try {
            android.content.SharedPreferences.Editor editor = prefs.edit();
            for (String key : prefs.getAll().keySet())
                if (key.startsWith("previous_context:")) editor.remove(key);
            editor.apply();
        } catch (Throwable t) { logError("clearPendingPreviousContexts: " + t); }
    }

    private void syncConversations(boolean announce) {
        if (api == null || !api.loggedIn()) {
            if (announce) toast("سجّل دخول الأول");
            return;
        }
        if (syncInFlight) {
            return;
        }
        syncInFlight = true;
        setStatus("بجيب محادثاتك من السيرفر…");
        new Thread(() -> {
            List<Api.Conv> fromServer = null;
            String err = null;
            try { fromServer = api.listConversations(); }
            catch (Throwable t) {
                logError("sync: " + t);
                err = "فشل الاتصال بالسيرفر";
            }
            final List<Api.Conv> fs = fromServer;
            final String ee = err;
            ui.post(() -> {
                syncInFlight = false;
                setStatus(null);
                if (fs == null) {
                    if (announce) toast(ee != null ? ee : "فشل المزامنة — جرّب تاني");
                    return;
                }
                int added = 0;
                List<String> deleted = deletedIds();
                for (Api.Conv s : fs) {
                    if (s.id == null || s.id.isEmpty()) continue;
                    if (deleted.contains(s.id)) continue;
                    Api.Conv ex = findConv(s.id);
                    if (ex == null) { convs.add(s); added++; }
                    else {
                        if (s.title != null && !s.title.isEmpty()) ex.title = s.title;
                        if (s.updated > ex.updated) ex.updated = s.updated;
                        // الحالة المحلية هي مصدر الحقيقة للمحادثة المعروفة؛ OR كان
                        // يعيد التثبيت بعد أن يختار المستخدم إلغاءه.
                    }
                }
                saveConvs();
                if ("home".equals(view)) renderHome();
                if (announce) toast(added > 0 ? "✅ رجّعنا " + added + " محادثة" : "✅ محدّث");
                prefetchPreviews();
            });
        }).start();
    }

    /**
     * يجيب معاينة أول رسالة للمحادثات الفاضية.
     *
     * مهم: ده كان بيقتل الاستريم. كل محادثة = رد ممكن يوصل 270KB،
     * و8 محادثات = 2MB+ على الشبكة والذاكرة في نفس وقت البث.
     * الحل:
     *   • مفيش مكالمات وقت الاستريم (streaming == true → نخرج)
     *   • حد 3 محادثات بدل 8
     *   • حد زمني كلي 25 ثانية
     *   • تأخير مهذّب بين كل مكالمة والتانية
     */
    private void prefetchPreviews() {
        if (streaming || prefetchInFlight) return; // ممنوع نزاحم البث أو نكرر المهمة
        prefetchInFlight = true;
        new Thread(() -> {
            int done = 0;
            long deadline = System.currentTimeMillis() + 25_000L;
            for (Api.Conv c : new ArrayList<>(convs)) {
                if (done >= 3) break;
                if (streaming) break;                       // البث بدأ → نوقف
                if (System.currentTimeMillis() > deadline) break;
                if (c.snippet != null && !c.snippet.isEmpty()) continue;
                try {
                    JSONArray arr = api.conversationMessages(c.id);
                    String first = "";
                    int count = 0;
                    for (int i = 0; i < arr.length(); i++) {
                        JSONObject m = arr.optJSONObject(i);
                        if (m == null) continue;
                        String role = m.optString("role");
                        JSONArray ps = m.optJSONArray("parts");
                        if (ps == null) continue;
                        for (int j = 0; j < ps.length(); j++) {
                            JSONObject p = ps.optJSONObject(j);
                            if (p == null || !"text".equals(p.optString("type"))) continue;
                            String tx = p.optString("text", "");
                            if (tx.trim().isEmpty()) continue;
                            if ("user".equals(role) && first.isEmpty()) first = tx;
                            count++;
                        }
                    }
                    c.snippet = clip(first.replaceAll("\\s+", " "), 130);
                    c.msgCount = count;
                    done++;
                    final Api.Conv fc = c;
                    ui.post(() -> { if ("home".equals(view)) renderHome(); });
                } catch (Throwable t) {
                    logError("prefetch: " + t);
                }
                try { Thread.sleep(600); } catch (InterruptedException ignored) {}
            }
            saveConvs();
            prefetchInFlight = false;
        }).start();
    }

    private Api.Conv findConv(String id) {
        for (Api.Conv c : convs) if (id.equals(c.id)) return c;
        return null;
    }

    private void convOptions(Api.Conv c) {
        String[] items = {
                "📂 فتح المحادثة",
                c.pinned ? "📍 إلغاء التثبيت على هذا الجهاز" : "📌 تثبيت على هذا الجهاز",
                "✏️ إعادة تسمية",
                "📜 استعراض من السيرفر",
                "💾 تصدير كملف نصي",
                "📄 حفظ المحادثة كـ PDF",
                "📋 نسخ آخر رد",
                "🔍 بحث داخل المحادثة",
                "🔗 نسخ المعرف",
                "🗑 حذف"
        };
        List<Runnable> acts = new ArrayList<>();
        acts.add(() -> openChat(c));
        acts.add(() -> {
            c.pinned = !c.pinned;
            saveConvs();
            renderHome();
            toast(c.pinned ? "📌 ثبّتنا المحادثة في الأعلى" : "ألغينا التثبيت");
        });
        acts.add(() -> renameConv(c));
        acts.add(() -> replayConv(c));
        acts.add(() -> exportConv(c));
        acts.add(() -> exportConvPdf(c));
        acts.add(() -> copyLastReply(c));
        acts.add(() -> searchInChat(c));
        acts.add(() -> copyText(c.id));
        acts.add(() -> confirmDelete(c));
        showList("💬", (c.title == null || c.title.isEmpty() ? "محادثة" : c.title),
                null, java.util.Arrays.asList(items), acts);
    }

    /** ينسخ آخر رد من الوكيل في المحادثة. */
    private void copyLastReply(Api.Conv c) {
        try {
            List<Msg> list = c.id.equals(currentConv == null ? "" : currentConv.id) ? msgs : loadMsgs(c.id);
            for (int i = list.size() - 1; i >= 0; i--) {
                Msg m = list.get(i);
                if ("ai".equals(m.t) && m.text != null && !m.text.trim().isEmpty()) {
                    copyText(m.text);
                    return;
                }
            }
        } catch (Throwable t) { logError("copyLastReply: " + t); }
    }

    /** بحث داخل رسائل المحادثة. */
    private void searchInChat(Api.Conv c) {
        showInput("🔍", "بحث داخل المحادثة", "اكتب الكلمة اللي تدور عليها",
                "اكتب كلمة…", "", "بحث", val -> {
                    String q = val == null ? "" : val.trim().toLowerCase();
                    if (q.isEmpty()) return;
                    List<Msg> list = c.id.equals(currentConv == null ? "" : currentConv.id) ? msgs : loadMsgs(c.id);
                    List<Msg> hits = new ArrayList<>();
                    for (Msg m : list) {
                        String tx = (m.text == null ? "" : m.text) + " " + (m.toolName == null ? "" : m.toolName);
                        if (tx.toLowerCase().contains(q)) hits.add(m);
                    }
                    if (hits.isEmpty()) { return; }
                    if (!c.id.equals(currentConv == null ? "" : currentConv.id)) openChat(c);
                    if (msgAdapter != null) {
                        msgAdapter.setData(hits);
                        showEmptyState(false);
                    }
                });
    }

    private void renameConv(Api.Conv c) {
        showInput("✏️", "إعادة تسمية", "اكتب اسم المحادثة الجديد",
                "اسم المحادثة", c.title, "حفظ", val -> {
                    String v = val == null ? "" : val.trim();
                    if (!v.isEmpty()) c.title = v;
                    saveConvs();
                    renderHome();
                });
    }

    private void replayConv(Api.Conv c) {
        setStatus("بنجيب المحادثة من السيرفر…");
        new Thread(() -> {
            JSONArray arr = api.conversationMessages(c.id);
            ui.post(() -> {
                setStatus(null);
                openChat(c);
                buildFromServer(arr);
                renderMsgs();
                saveMsgs();
            });
        }).start();
    }

    private void exportConv(Api.Conv c) {
        StringBuilder sb = new StringBuilder();
        sb.append("Mode Agent — ").append(c.title == null ? "محادثة" : c.title).append("\n");
        sb.append(c.id).append("\n");
        for (int i = 0; i < 50; i++) sb.append("=");
        sb.append("\n\n");
        String cached = prefs.getString("log:" + c.id, "");
        if (cached != null && !cached.isEmpty()) {
            try {
                JSONArray arr = new JSONArray(cached);
                for (int i = 0; i < arr.length(); i++) {
                    JSONObject o = arr.optJSONObject(i);
                    if (o == null) continue;
                    String t = o.optString("t");
                    String tx = o.optString("text");
                    if (tx.isEmpty()) continue;
                    if ("user".equals(t)) sb.append("👤 أنت:\n").append(tx).append("\n\n");
                    else if ("ai".equals(t)) sb.append("🤖 الوكيل:\n").append(tx).append("\n\n");
                    else if ("tool".equals(t)) sb.append("🔧 ").append(o.optString("toolName")).append("\n\n");
                }
            } catch (Exception ignored) {}
        }
        try {
            Intent i = new Intent(Intent.ACTION_SEND);
            i.setType("text/plain");
            i.putExtra(Intent.EXTRA_TEXT, sb.toString());
            startActivity(Intent.createChooser(i, "مشاركة المحادثة"));
        } catch (Throwable t) { toast("مش قادر أشارك"); }
    }

    /** يجهّز نسخة PDF مرتبة ثم يترك للمستخدم اختيار مكان الحفظ. */
    private void exportConvPdf(Api.Conv c) {
        if (c == null) return;
        final List<Msg> source = (currentConv != null && c.id.equals(currentConv.id))
                ? msgs : loadMsgs(c.id);
        final List<Msg> snapshot = new ArrayList<>();
        if (source != null) for (Msg old : source) {
            if (old == null) continue;
            Msg copy = new Msg();
            copy.t = old.t;
            copy.text = old.text;
            copy.toolName = old.toolName;
            copy.ts = old.ts;
            snapshot.add(copy);
        }
        if (snapshot.isEmpty()) { toast("لا توجد رسائل محفوظة لتصديرها"); return; }
        final String title = c.title == null || c.title.trim().isEmpty() ? "محادثة" : c.title.trim();
        final String cid = c.id;
        setStatus("بنجهّز ملف PDF…");
        new Thread(() -> {
            File pdf = ConversationPdfExporter.create(getCacheDir(), title, cid, snapshot);
            ui.post(() -> {
                setStatus(null);
                if (pdf == null || !pdf.exists() || pdf.length() == 0) {
                    toast("تعذر إنشاء ملف PDF");
                    return;
                }
                pendingPdfExport = pdf;
                String fileTitle = title.replaceAll("[^\\p{L}\\p{N}._-]+", "_");
                Intent save = new Intent(Intent.ACTION_CREATE_DOCUMENT);
                save.addCategory(Intent.CATEGORY_OPENABLE);
                save.setType("application/pdf");
                save.putExtra(Intent.EXTRA_TITLE, fileTitle + ".pdf");
                try { startActivityForResult(save, 1002); }
                catch (Throwable t) {
                    pendingPdfExport = null;
                    pdf.delete();
                    toast("تعذر فتح شاشة حفظ الملف");
                }
            });
        }, "conversation-pdf-export").start();
    }

    private void confirmDelete(Api.Conv c) {
        showSheetDanger("🗑", "حذف المحادثة؟",
                (c.title == null || c.title.isEmpty() ? "محادثة" : c.title),
                "هتتشال من الجهاز.\nلسه محفوظة في حسابك على السيرفر.\n"
                        + "تقدر ترجّعها من الإعدادات ← استرجاع المحذوفات.",
                BTN_DELETE, () -> deleteConv(c));
    }

    private void deleteConv(Api.Conv c) {
        convs.remove(c);
        markDeleted(c.id);
        prefs.edit().remove("log:" + c.id).apply();
        saveConvs();
        renderHome();
        toast("اتحذفت — تقدر ترجّعها");
    }

    /* ===================================================================
       المحادثة
       =================================================================== */

    private void openChat(Api.Conv c) {
        if (c == null) return;
        stashDraft();
        // زر الرجوع يرجّعنا لنفس الشاشة اللي جينا منها
        chatReturn = ("files".equals(view) || "settings".equals(view)) ? view : "home";
        view = "chat";
        currentConv = c;
        try { prefs.edit().putString("lastChat", c.id).apply(); } catch (Throwable ignored) {}
        Run live = runs.get(c.id);
        msgs = (live != null) ? live.msgs : new ArrayList<>();
        setTabBarVisible(false);
        if (composer != null) composer.setVisibility(View.VISIBLE);
        if (quickBar != null) quickBar.setVisibility(View.VISIBLE);
        setBar(c.title == null || c.title.isEmpty() ? "محادثة" : c.title, api == null ? "" : api.email(), true);
        setStatus(null);
        swapPage(R.layout.page_chat);
        pageChat = content == null || content.getChildCount() == 0 ? null : content.getChildAt(0);

        msgList = vv(pageChat, R.id.msgList);
        fabDown = vv(pageChat, R.id.fabDown);
        if (fabDown != null) {
            fabDown.setOnClickListener(v -> {
                scrollToBottom();
                fabDown.setVisibility(View.GONE);
            });
        }
        if (msgList != null) {
            msgList.setOnScrollListener(new android.widget.AbsListView.OnScrollListener() {
                public void onScrollStateChanged(android.widget.AbsListView l, int st) {}
                public void onScroll(android.widget.AbsListView l, int first, int visible, int total) {
                    if (fabDown == null) return;
                    boolean up = (first + visible) < total - 1;
                    fabDown.setVisibility(up ? View.VISIBLE : View.GONE);
                    // ===== لو المستخدم طلع لفوق، نوقف التتبع لحد ما يرجع =====
                    // لا نعيد تفعيل المتابعة إذا كان النزول التلقائي مقفولًا.
                    streamFollow = autoScroll() && !up;
                }
            });
        }
        chatEmpty = vv(pageChat, R.id.chatEmpty);
        chatEmptyScroll = vv(pageChat, R.id.chatEmptyScroll);
        safeClick(vv(pageChat, R.id.chatCta), () -> {
            try {
                if (input != null) input.requestFocus();
                showEmptyState(false);
            } catch (Throwable ignored) {}
        });
        // ===== بدايات جاهزة على شاشة المحادثة الجديدة =====
        bindStartTile(vv(pageChat, R.id.chatStart1), START_DESIGN);
        bindStartTile(vv(pageChat, R.id.chatStart2), START_APP);
        bindStartTile(vv(pageChat, R.id.chatStart3), null);   // فتح منتقي الملفات
        bindStartTile(vv(pageChat, R.id.chatStart4), START_IDEAS);
        msgAdapter = new MsgAdapter();
        if (msgList != null) msgList.setAdapter(msgAdapter);

        String cached = live != null ? "" : prefs.getString("log:" + c.id, "");
        if (cached != null && !cached.isEmpty()) {
            try {
                JSONArray arr = new JSONArray(cached);
                for (int i = 0; i < arr.length(); i++) {
                    JSONObject o = arr.optJSONObject(i);
                    if (o == null) continue;
                    Msg m = new Msg();
                    m.t = o.optString("t", "note");
                    m.text = o.optString("text");
                    m.toolName = o.optString("toolName");
                    m.state = o.optString("state");
                    m.ts = o.optLong("ts", System.currentTimeMillis());
                m.queued = o.optBoolean("queued", false);
                    m.fileAid = o.optString("fileAid", "");
                    m.fileCid = o.optString("fileCid", "");
                    m.fileName = o.optString("fileName", "");
                    m.fileSize = o.optLong("fileSize", 0);
                    m.userFile = o.optBoolean("userFile", false);
                    m.guide = o.optBoolean("guide", false);
                    // ===== استرجاع بطاقة الاستفتاء =====
                    m.clarifyReqId = o.optString("clarityReqId", "");
                    m.clarifyQs = o.optJSONObject("clarityQs");
                    m.clarifyAnswers = o.optJSONObject("clarityAnswers");
                    m.clarifySent = o.optBoolean("claritySent", false);
                    m.clarifyDeclined = o.optBoolean("clarityDeclined", false);
                    // ===== استرجاع بطاقة الربط =====
                    m.connectReqId = o.optString("connectReqId", "");
                    m.connectProvider = o.optString("connectProvider", "");
                    m.connectName = o.optString("connectName", "");
                    m.connectScope = o.optString("connectScope", "");
                    m.connectUrl = o.optString("connectUrl", "");
                    m.connectCid = o.optString("connectCid", "");
                    m.connectDone = o.optBoolean("connectDone", false);
                    m.connectDeclined = o.optBoolean("connectDeclined", false);

                    m.connectAuthType = o.optString("connectAuthType", "");

                    m.connectIcon = o.optString("connectIcon", "");

                    m.connectDocs = o.optString("connectDocs", "");

                    m.connectFields = o.optJSONArray("connectFields");
                    m.connectAppId = o.optString("connectAppId", "");
                    m.connectStatus = o.optString("connectStatus", "");
                    m.connectToolId = o.optString("connectToolId", "");
                    m.connectExpires = o.optLong("connectExpires", 0);
                    m.connectIconUrl = o.optString("connectIconUrl", "");
                    m.connectError = o.optString("connectError", "");
                    m.connectFromModel = o.optBoolean("connectFromModel", false);
                    msgs.add(m);
                }
            } catch (Exception ignored) {}
        }
        renderMsgs();

        if (msgs.isEmpty()) {
            setStatus("بنجيب المحادثة من السيرفر…");
            new Thread(() -> {
                JSONArray arr = api.conversationMessages(c.id);
                ui.post(() -> {
                    if (!"chat".equals(view) || currentConv != c) return;
                    setStatus(null);
                    buildFromServer(arr);
                    renderMsgs();
                    saveMsgs();
                });
            }).start();
        }

        // ===== لا تستعد ردًا على محادثة جديدة فارغة =====
        final boolean intentionallyEmpty = prefs.getBoolean("new_empty:" + c.id, false);
        // ===== لو فيه رد شغال على محادثة قديمة (المستخدم رجع للتطبيق) =====
        try {
            if (intentionallyEmpty) {
                // تبقى المحادثة الجديدة هادئة حتى يرسل المستخدم أول رسالة.
            } else {
            final String openCid = c.id;
            final boolean cachedHasUserTurn = hasUserTurn(msgs);
            new Thread(() -> {
                try {
                    if (api == null) return;
                    // ===== نحدّث من السيرفر دايمًا =====
                    // قبل التعديل: السيرفر كان بيتقرأ غير لو الكاش فاضي، فأي ملف
                    // أو APK اتبنى وال-app كانت مقفولة مكانش بيظهر خالص —
                    // المستخدم كان بيشوف «اتبعت» والملف مش موجود.
                    JSONArray serverMessages = api.conversationMessages(openCid);
                    if (!cachedHasUserTurn && !hasUserTurn(serverMessages)) {
                        // محادثة جديدة فاضية — ما نتبعش رد قديم
                        return;
                    }
                    if (serverMessages != null && serverMessages.length() > 0) {
                        final JSONArray sm = serverMessages;
                        ui.post(() -> {
                            if (!"chat".equals(view) || currentConv == null) return;
                            if (!openCid.equals(currentConv.id)) return;
                            mergeServerMsgs(openCid, sm);
                        });
                    }
                    // الملفات الجديدة (APK · سورس · أرشيف) تتسجل في المحادثة
                    try {
                        final List<Api.FileInfo> fis = api.fileInfos(openCid);
                        ui.post(() -> {
                            if (currentConv == null || !openCid.equals(currentConv.id)) return;
                            boolean changed = syncConversationFiles(openCid, fis);
                            if (changed) { saveConvs(); if ("home".equals(view)) renderHome(); }
                        });
                    } catch (Throwable ignored) {}
                    // المستخدم كان إوقف الرد — ما نكملوش
                    if (wasStopped(openCid)) return;
                    final String rid = api.activeResponseId(openCid);
                    if (rid == null || rid.isEmpty()) return;
                    // الـ id لوحده مش دليل إن فيه شغل — لازم الرد يكون لسه شغال
                    if (!responseIsActive(openCid, rid)) return;
                    ui.post(() -> {
                        if (!"chat".equals(view) || currentConv == null) return;
                        if (!openCid.equals(currentConv.id)) return;
                        if (runs.containsKey(openCid)) return;
                        if (serverMessages != null) {
                            mergeServerMsgs(openCid, serverMessages);
                        } else {
                            // نحدّث الرسائل من السيرفر الأول (عشان تظهر زي ما هي)
                            new Thread(() -> {
                                try {
                                    JSONArray arr = api.conversationMessages(openCid);
                                    ui.post(() -> mergeServerMsgs(openCid, arr));
                                } catch (Throwable ignored) {}
                            }).start();
                        }
                        resumeListen(openCid);
                    });
                } catch (Throwable ignored) {}
            }).start();
            }
        } catch (Throwable ignored) {}
        if (input != null) {
            String draft = "";
            try { draft = prefs.getString("draft:" + c.id, ""); } catch (Throwable ignored) {}
            input.setText(draft == null ? "" : draft);
            input.setSelection(input.getText().length());
            input.requestFocus();
        }
        // اقتراح جاهز جاي من الشاشة الرئيسية
        if (pendingQuick != null && !pendingQuick.isEmpty() && input != null) {
            input.setText(pendingQuick);
            input.setSelection(input.getText().length());
            pendingQuick = "";
        }
        updateSendIcon();
        reapStaleRuns();
        Run openedRun = runs.get(c.id);
        if (openedRun != null && openedRun.streaming && !openedRun.cancelled) {
            // ===== الشاشة اتعملت من جديد والبث لسه شغال =====
            // (رجوع من الإعدادات، أو المحادثة اتفتحت تاني) → نتبّع البث
            // الحيّ ونحدّث العرض كل ثانية ونص.
            adoptLiveRun(c.id, openedRun);
        }
    }

    /**
     * يتابع بث شغال في محادثة (لما الشاشة اتعملت من جديد) ويحدّث العرض.
     * بيقف لو البث خلص أو الشاشة اتقفلت.
     */
    private void adoptLiveRun(final String cid, final Run r) {
        if (adoptedRun == r) return;       // إحنا بتابعه أصلًا
        adoptedRun = r;
        new Thread(() -> {
            for (int i = 0; i < 1200; i++) {          // ~30 دقيقة
                if (!alive || r == null || !r.streaming) break;
                ui.post(() -> { if (alive) renderRun(cid, r); });
                sleepMs(1500);
            }
            if (adoptedRun == r) adoptedRun = null;    // خلص — نسيب التتبع
        }, "adopt-run").start();
    }

    /** المحادثة اللي كان فيها شغل في الخلفية — بنشيلها لما الشغل يخلص. */
    private void clearBgCid(String cid) {
        try {
            if (cid == null || cid.isEmpty()) return;
            String bg = prefs.getString("bgCid", "");
            if (cid.equals(bg)) prefs.edit().remove("bgCid").apply();
        } catch (Throwable ignored) { }
    }

    /** يدمج رسائل السيرفر اللي ناقصة في الشات (من غير تكرار). */
    private void mergeServerMsgs(String cid, JSONArray arr) {
        try {
            if (!"chat".equals(view) || currentConv == null) return;
            if (cid == null || !cid.equals(currentConv.id)) return;
            List<Msg> extra = parseServerMsgs(arr);
            if (extra.isEmpty()) return;
            for (Msg e : extra) {
                boolean exists = false;
                for (Msg m : msgs) {
                    if (m.t == null || !m.t.equals(e.t)) continue;
                    // كارت ملف: نقارن بمعرّف الملف نفسه
                    if ("file".equals(e.t)) {
                        String f1 = m.fileAid == null ? "" : m.fileAid;
                        String f2 = e.fileAid == null ? "" : e.fileAid;
                        String n1 = m.fileName == null ? "" : m.fileName;
                        String n2 = e.fileName == null ? "" : e.fileName;
                        if ((!f2.isEmpty() && f2.equals(f1)) || (!n2.isEmpty() && n2.equals(n1))) {
                            if (f1.isEmpty() && !f2.isEmpty()) m.fileAid = e.fileAid;
                            if (m.fileSize <= 0) m.fileSize = e.fileSize;
                            if (m.fileCid == null || m.fileCid.isEmpty()) m.fileCid = cid;
                            exists = true; break;
                        }
                        continue;
                    }
                    // كروت الطلب والربط نصها فاضي — المفتاح هو معرّف الطلب
                    if ("clarify".equals(e.t)) {
                        String r1 = m.clarifyReqId == null ? "" : m.clarifyReqId;
                        String r2 = e.clarifyReqId == null ? "" : e.clarifyReqId;
                        if (!r2.isEmpty() && r2.equals(r1)) { exists = true; break; }
                        continue;
                    }
                    if ("connect".equals(e.t)) {
                        String r1 = m.connectReqId == null ? "" : m.connectReqId;
                        String r2 = e.connectReqId == null ? "" : e.connectReqId;
                        if (!r2.isEmpty() && r2.equals(r1)) { exists = true; break; }
                        continue;
                    }
                    // كارت أداة: نقارن بالمعرّف لو موجود
                    if ("tool".equals(e.t)) {
                        String i1 = m.toolId == null ? "" : m.toolId;
                        String i2 = e.toolId == null ? "" : e.toolId;
                        if (!i2.isEmpty() && i2.equals(i1)) { exists = true; break; }
                    }
                    String a1 = m.text == null ? "" : m.text.trim();
                    String a2 = e.text == null ? "" : e.text.trim();
                    if (!a1.isEmpty() && a1.equals(a2)) { exists = true; break; }
                    // رسالة المستخدم محليًا بتكون «النص + أسطر 📎 الملفات»،
                    // والسيرفر بيرجّع النص لوحده — المقارنة الحرفية كانت بتفشل
                    // فتتضاف نسخة تانية من نفس الرسالة.
                    if (!a1.isEmpty() && !a2.isEmpty() && Math.min(a1.length(), a2.length()) >= 12
                            && (a1.startsWith(a2) || a2.startsWith(a1))) { exists = true; break; }
                }
                if (!exists) {
                    // رسالة مستخدم جاية من السيرفر لازم تتكتب **فوق** رد الوكيل
                    // الحالي، مش تتضاف آخر القائمة تحت الرد (كانت بتطلع مش مترتبة).
                    if ("user".equals(e.t)) {
                        int at = msgs.size();
                        for (int i = msgs.size() - 1; i >= 0; i--) {
                            if ("ai".equals(msgs.get(i).t)) { at = i; break; }
                        }
                        msgs.add(at, e);
                    } else {
                        msgs.add(e);
                        // ملف جديد جاي من السيرفر → ينزل لوحده برضه
                        if ("file".equals(e.t)) autoDownloadFile(cid, e.fileAid, e.fileName);
                    }
                }
            }
            renderMsgs();
            saveMsgs();
        } catch (Throwable t) { logError("mergeMsgs: " + t); }
    }

    private void chatMenu() {
        if (currentConv == null) return;
        convOptions(currentConv);
    }

    /** يربط قائمة الملفات الحقيقية بالرسائل حتى لو اكتمل البناء والتطبيق مغلق. */
    private boolean syncConversationFiles(String cid, List<Api.FileInfo> fis) {
        if (fis == null || fis.isEmpty()) return false;
        boolean changed = false;
        if (currentConv != null && currentConv.files == null) currentConv.files = new ArrayList<>();
        for (Api.FileInfo fi : fis) {
            if (fi == null || fi.name == null || fi.name.isEmpty()) continue;
            if (currentConv != null && !currentConv.files.contains(fi.name)) {
                currentConv.files.add(fi.name); changed = true;
            }
            Msg found = null;
            for (Msg m : msgs) {
                if (!"file".equals(m.t)) continue;
                if (fi.name.equals(m.fileName) || (!fi.aid.isEmpty() && fi.aid.equals(m.fileAid))) { found = m; break; }
            }
            if (found == null) {
                found = new Msg(); found.t = "file"; found.fileCid = cid;
                found.fileAid = fi.aid; found.fileName = fi.name; found.fileSize = fi.size;
                msgs.add(found); changed = true;
            } else {
                if (found.fileCid == null || found.fileCid.isEmpty()) { found.fileCid = cid; changed = true; }
                if (found.fileAid == null || found.fileAid.isEmpty()) { found.fileAid = fi.aid; changed = true; }
                if (found.fileSize <= 0 && fi.size > 0) { found.fileSize = fi.size; changed = true; }
            }
        }
        if (changed) { renderMsgs(); saveMsgsFor(cid, msgs); }
        return changed;
    }

    /** المحادثة الفارغة لا يجوز أن ترث معرّف رد نشط من السيرفر. */
    private boolean hasUserTurn(List<Msg> list) {
        if (list == null) return false;
        for (Msg m : list) {
            if (m != null && "user".equals(m.t)) return true;
        }
        return false;
    }

    private boolean hasUserTurn(JSONArray serverMessages) {
        if (serverMessages == null) return false;
        for (int i = 0; i < serverMessages.length(); i++) {
            JSONObject m = serverMessages.optJSONObject(i);
            if (m == null || !"user".equals(m.optString("role"))) continue;
            JSONArray parts = m.optJSONArray("parts");
            if (parts != null && parts.length() > 0) return true;
        }
        return false;
    }

    /**
     * يحوّل part واحد من رد السيرفر (أداة / بطاقة ربط / ملف) لرسالة ويضيفها للقائمة.
     *
     * الكود ده كان مكرر في مكانين: parseServerMsgs (سجل المحادثة من السيرفر)
     * و buildFromServer (لما تفتح المحادثة). التكرار ده مصدر خلفي — أي إصلاح في
     * واحد ممكن ما يتسرّب للاني — فجمعناه هنا والاتنين بقوا في حالة واحدة.
     *
     * @param trackFiles  لو true، سجّل اسم الملف على المحادثة الحالية
     * @return true لو الـ part اتعامل معاه
     */
    private boolean addPartTo(JSONObject p, String type, List<Msg> target, boolean trackFiles) {
        if (p == null || target == null) return false;
        try {
            if ("dynamic-tool".equals(type)) {
                // ===== طلب ربط (request_authorization) =====
                JSONObject dOut = p.optJSONObject("output");
                String tName = p.optString("toolName", "");
                if (dOut != null && ("request_authorization".equals(tName)
                        || "auth_required".equals(pick(dOut, "status")))) {
                    JSONObject merged = mergeJson(p.optJSONObject("input"), dOut);
                    addConnectUnique(target, connectCard(merged, p.optString("toolCallId", "")));
                } else {
                    Msg mm = new Msg();
                    mm.t = "tool";
                    mm.toolName = p.optString("toolName", "أداة");
                    mm.state = p.optString("errorText", "").isEmpty() ? "تم" : "خطأ";
                    mm.text = clip(fmt(p.opt("output")), 400);
                    target.add(mm);
                }
                return true;
            }
            if ("data-auth-request".equals(type)
                    || "data-connect-request".equals(type)
                    || "data-integration-request".equals(type)
                    || "data-oauth-request".equals(type)) {
                JSONObject cd = p.optJSONObject("data");
                if (cd == null) cd = p;
                addConnectUnique(target, connectCard(cd, p.optString("id", "")));
                return true;
            }
            // ===== ملفات الوكيل (APK · سورس · أرشيف) =====
            // قبل التعديل: الملف كان بيتحوّل لرسالة نصية عادية («📎 اسم»)
            // من غير زر فتح ولا تنزيل، فلو المستخدم خرج من التطبيق ورجع
            // كان الملف «اتبعت» في كلام الوكيل بس مش ظاهر ككارت.
            if ("file".equals(type) || "data-file-shared".equals(type)
                    || "file-shared".equals(type) || "artifact".equals(type)) {
                JSONObject fd = p.optJSONObject("data");
                if (fd == null) fd = p;
                String aid = firstNonEmpty(fd.optString("artifactId"),
                        p.optString("artifactId"), fd.optString("id"), p.optString("id"));
                String fn = firstNonEmpty(fd.optString("filename"), fd.optString("name"),
                        p.optString("filename"), p.optString("name"), "");
                if (aid.isEmpty() && fn.isEmpty()) return false;
                Msg mm = new Msg();
                mm.t = "file";
                mm.fileAid = aid;
                mm.fileName = fn.isEmpty() ? "ملف" : fn;
                mm.fileSize = fd.optLong("sizeBytes", p.optLong("sizeBytes", 0));
                mm.fileCid = currentConv != null ? currentConv.id : "";
                target.add(mm);
                if (trackFiles && currentConv != null && currentConv.files != null
                        && !currentConv.files.contains(mm.fileName)) {
                    currentConv.files.add(mm.fileName);
                }
                return true;
            }
            if ("connect".equals(type) || "integration".equals(type) || "oauth".equals(type)) {
                Msg mm = new Msg();
                mm.t = "connect";
                mm.connectReqId = p.optString("requestId", "");
                mm.connectProvider = firstNonEmpty(p.optString("provider"),
                        p.optString("service"), p.optString("app"));
                mm.connectName = firstNonEmpty(p.optString("name"),
                        p.optString("title"), providerLabel(mm.connectProvider));
                mm.connectScope = firstNonEmpty(p.optString("scope"),
                        p.optString("permissions"), p.optString("description"));
                mm.connectUrl = firstNonEmpty(p.optString("authUrl"),
                        p.optString("connectUrl"), p.optString("url"));
                mm.connectAuthType = firstNonEmpty(p.optString("authType"),
                        p.optString("mode"), "oauth");
                mm.connectFields = p.optJSONArray("fields");
                mm.connectDocs = firstNonEmpty(p.optString("docsUrl"),
                        p.optString("documentationUrl"));
                mm.connectIcon = p.optString("icon", "");
                target.add(mm);
                return true;
            }
        } catch (Throwable t) { logError("addPartTo: " + t); }
        return false;
    }

    /** يحوّل رد السيرفر لقائمة رسائل (بدون ما يلمس القائمة الحالية). */
    private List<Msg> parseServerMsgs(JSONArray arr) {
        List<Msg> out = new ArrayList<>();
        if (arr == null) return out;
        for (int i = 0; i < arr.length(); i++) {
            JSONObject m = arr.optJSONObject(i);
            if (m == null) continue;
            String role = m.optString("role");
            JSONArray ps = m.optJSONArray("parts");
            if (ps == null) continue;
            for (int j = 0; j < ps.length(); j++) {
                JSONObject p = ps.optJSONObject(j);
                if (p == null) continue;
                String type = p.optString("type");
                if ("text".equals(type)) {
                    String tx = "user".equals(role)
                            ? AgentPrompt.displayText(p.optString("text", ""))
                            : p.optString("text", "");
                    if (tx.trim().isEmpty()) continue;
                    Msg mm = new Msg();
                    mm.t = "user".equals(role) ? "user" : "ai";
                    mm.text = tx;
                    out.add(mm);
                } else if ("reasoning".equals(type)) {
                    String tx = p.optString("text", "");
                    if (tx.trim().isEmpty()) continue;
                    Msg mm = new Msg();
                    mm.t = "reason";
                    mm.text = tx;
                    out.add(mm);
                } else if (addPartTo(p, type, out, false)) {
                    // أداة / بطاقة ربط / ملف — الكود المشترك في addPartTo
                }
            }
        }
        return out;
    }

    private void buildFromServer(JSONArray arr) {
        msgs.clear();
        for (int i = 0; i < arr.length(); i++) {
            JSONObject m = arr.optJSONObject(i);
            if (m == null) continue;
            String role = m.optString("role");
            JSONArray ps = m.optJSONArray("parts");
            if (ps == null) continue;
            for (int j = 0; j < ps.length(); j++) {
                JSONObject p = ps.optJSONObject(j);
                if (p == null) continue;
                String type = p.optString("type");
                if ("text".equals(type)) {
                    String tx = "user".equals(role)
                            ? AgentPrompt.displayText(p.optString("text", ""))
                            : p.optString("text", "");
                    if (tx.trim().isEmpty()) continue;
                    Msg mm = new Msg();
                    mm.t = "user".equals(role) ? "user" : "ai";
                    mm.text = tx;
                    msgs.add(mm);
                } else if ("reasoning".equals(type)) {
                    String tx = p.optString("text", "");
                    if (tx.trim().isEmpty()) continue;
                    Msg mm = new Msg();
                    mm.t = "reason";
                    mm.text = tx;
                    msgs.add(mm);
                } else if (addPartTo(p, type, msgs, true)) {
                    // أداة / بطاقة ربط / ملف — الكود المشترك في addPartTo
                }
            }
        }
        String first = "";
        for (Msg m : msgs) {
            if ("user".equals(m.t) && m.text != null && !m.text.isEmpty()) { first = m.text; break; }
        }
        if (currentConv != null && !first.isEmpty())
            currentConv.snippet = clip(first.replaceAll("\\s+", " "), 130);
        saveConvs();
    }

    /** يحمّل رسائل محادثة من التخزين المحلي. */
    private List<Msg> loadMsgs(String cid) {
        List<Msg> out = new ArrayList<>();
        try {
            String cached = prefs.getString("log:" + cid, "");
            if (cached == null || cached.isEmpty()) return out;
            JSONArray arr = new JSONArray(cached);
            for (int i = 0; i < arr.length(); i++) {
                JSONObject o = arr.optJSONObject(i);
                if (o == null) continue;
                Msg m = new Msg();
                m.t = o.optString("t", "note");
                m.text = o.optString("text");
                m.toolName = o.optString("toolName");
                m.state = o.optString("state");
                m.ts = o.optLong("ts", System.currentTimeMillis());
                m.fileAid = o.optString("fileAid", "");
                m.fileCid = o.optString("fileCid", cid);
                m.fileName = o.optString("fileName", "");
                m.fileSize = o.optLong("fileSize", 0);
                m.userFile = o.optBoolean("userFile", false);
                m.guide = o.optBoolean("guide", false);
                m.clarifyReqId = o.optString("clarityReqId", "");
                m.clarifyQs = o.optJSONObject("clarityQs");
                m.clarifyAnswers = o.optJSONObject("clarityAnswers");
                m.clarifySent = o.optBoolean("claritySent", false);
                m.clarifyDeclined = o.optBoolean("clarityDeclined", false);
                m.connectReqId = o.optString("connectReqId", "");
                m.connectProvider = o.optString("connectProvider", "");
                m.connectName = o.optString("connectName", "");
                m.connectScope = o.optString("connectScope", "");
                m.connectUrl = o.optString("connectUrl", "");
                m.connectCid = o.optString("connectCid", "");
                m.connectDone = o.optBoolean("connectDone", false);
                m.connectDeclined = o.optBoolean("connectDeclined", false);
                m.connectAuthType = o.optString("connectAuthType", "");
                m.connectIcon = o.optString("connectIcon", "");
                m.connectDocs = o.optString("connectDocs", "");
                m.connectFields = o.optJSONArray("connectFields");
                m.connectAppId = o.optString("connectAppId", "");
                m.connectStatus = o.optString("connectStatus", "");
                m.connectToolId = o.optString("connectToolId", "");
                m.connectExpires = o.optLong("connectExpires", 0);
                m.connectIconUrl = o.optString("connectIconUrl", "");
                m.connectError = o.optString("connectError", "");
                m.connectFromModel = o.optBoolean("connectFromModel", false);
                out.add(m);
            }
        } catch (Throwable ignored) {}
        return out;
    }

    /** يظهر/يخفي شاشة البداية **وغلافها** مع بعض — الغلاف لو فضل ظاهر بيمنع تمرير الشات. */
    private void showEmptyState(boolean show) {
        try {
            if (chatEmpty != null) chatEmpty.setVisibility(show ? View.VISIBLE : View.GONE);
            if (chatEmptyScroll != null) chatEmptyScroll.setVisibility(show ? View.VISIBLE : View.GONE);
        } catch (Throwable ignored) { }
    }

    private void renderMsgs() {
        try {
            if (msgAdapter == null) return;
            msgAdapter.setData(msgs);
            boolean empty = msgs.isEmpty();
            showEmptyState(empty);
            if (msgList != null) {
                msgList.setVisibility(empty ? View.GONE : View.VISIBLE);
                if (!empty) maybeScroll();
            }
        } catch (Throwable t) {
            logError("renderMsgs: " + t);
        }
    }

    private void saveMsgsFor(String cid, List<Msg> list) {
        if (cid == null) return;
        try {
            // لقطة من القائمة — عشان ما يحصلش تعديل أثناء الحفظ
            List<Msg> snap = new ArrayList<>(list);
            JSONArray arr = new JSONArray();
            for (Msg m : snap) {
                JSONObject o = new JSONObject();
                o.put("t", m.t);
                o.put("text", m.text);
                o.put("toolName", m.toolName);
                o.put("state", m.state);
                o.put("ts", m.ts);
                o.put("queued", m.queued);
                if ("file".equals(m.t) || (m.fileName != null && !m.fileName.isEmpty())) {
                    o.put("fileAid", m.fileAid);
                    o.put("fileCid", m.fileCid);
                    o.put("fileName", m.fileName);
                    o.put("fileSize", m.fileSize);
                    o.put("userFile", m.userFile);
                    o.put("guide", m.guide);
                }
                if (m.clarifyReqId != null && !m.clarifyReqId.isEmpty()) {
                    o.put("clarityReqId", m.clarifyReqId);
                    if (m.clarifyQs != null) o.put("clarityQs", m.clarifyQs);
                    if (m.clarifyAnswers != null) o.put("clarityAnswers", m.clarifyAnswers);
                    o.put("claritySent", m.clarifySent);
                    o.put("clarityDeclined", m.clarifyDeclined);
                }
                // ===== بطاقة الربط =====
                if (m.connectProvider != null && !m.connectProvider.isEmpty()) {
                    o.put("connectReqId", m.connectReqId);
                    o.put("connectProvider", m.connectProvider);
                    o.put("connectName", m.connectName);
                    o.put("connectScope", m.connectScope);
                    o.put("connectUrl", m.connectUrl);
                    o.put("connectCid", m.connectCid);
                    o.put("connectDone", m.connectDone);
                    o.put("connectDeclined", m.connectDeclined);

                    o.put("connectAuthType", m.connectAuthType);

                    o.put("connectIcon", m.connectIcon);

                    o.put("connectDocs", m.connectDocs);

                    if (m.connectFields != null) o.put("connectFields", m.connectFields);
                    o.put("connectAppId", m.connectAppId);
                    o.put("connectStatus", m.connectStatus);
                    o.put("connectToolId", m.connectToolId);
                    o.put("connectExpires", m.connectExpires);
                    o.put("connectIconUrl", m.connectIconUrl);
                    o.put("connectError", m.connectError);
                    o.put("connectFromModel", m.connectFromModel);
                }
                arr.put(o);
            }
            prefs.edit().putString("log:" + cid, arr.toString()).apply();
        } catch (Throwable ignored) {}
    }

    /** يحدّث عنوان/ملخص المحادثة في القائمة. */
    private void updateConvMeta(String cid, List<Msg> list) {
        try {
            saveMsgsFor(cid, list);
            Api.Conv c = findConv(cid);
            if (c == null) return;
            String last = "";
            for (int i = list.size() - 1; i >= 0; i--) {
                Msg m = list.get(i);
                if (m.text != null && !m.text.trim().isEmpty()) { last = m.text.trim(); break; }
            }
            if (!last.isEmpty()) c.snippet = clip(last, 60);
            c.updated = System.currentTimeMillis();
            if (c.title == null || c.title.isEmpty()) c.title = clip(last, 38);
            saveConvs();
            if ("home".equals(view)) renderHome();
        } catch (Throwable ignored) {}
    }

    private boolean hasPendingClarify(List<Msg> list) {
        try {
            for (int i = list.size() - 1; i >= 0; i--) {
                Msg m = list.get(i);
                if ("clarify".equals(m.t)) return !m.clarifySent && !m.clarifyDeclined;
                if ("user".equals(m.t)) return false;
            }
        } catch (Throwable ignored) {}
        return false;
    }

    /** خيط واحد للحفظ على القرص — الحفظ على خيط الواجهة كان بيعمل تقطيع. */
    private final java.util.concurrent.ExecutorService ioExec =
            java.util.concurrent.Executors.newSingleThreadExecutor();
    private final java.util.concurrent.atomic.AtomicBoolean saveQueued =
            new java.util.concurrent.atomic.AtomicBoolean(false);

    private void saveMsgs() {
        if (currentConv == null || currentConv.id == null) return;
        final String cid = currentConv.id;
        final java.util.List<Msg> snap = new ArrayList<>(msgs);
        // debounce: نبني نسخة واحدة ونكتبها في الخلفية؛ الطلبات المتلاحقة تتجمّع
        if (!saveQueued.compareAndSet(false, true)) return;
        ioExec.execute(() -> {
            try { saveMsgsFor(cid, snap); }
            catch (Throwable t) { logError("saveMsgs: " + t); }
            finally { saveQueued.set(false); }
        });
    }

    private void saveMsgsNow() {
        if (currentConv == null || currentConv.id == null) return;
        try {
            JSONArray arr = new JSONArray();
            for (Msg m : msgs) {
                JSONObject o = new JSONObject();
                o.put("t", m.t);
                o.put("text", m.text);
                o.put("toolName", m.toolName);
                o.put("state", m.state);
                o.put("ts", m.ts);
                o.put("queued", m.queued);
                if (m.fileAid != null && !m.fileAid.isEmpty()) {
                    o.put("fileAid", m.fileAid);
                    o.put("fileCid", m.fileCid);
                    o.put("fileName", m.fileName);
                    o.put("fileSize", m.fileSize);
                    o.put("userFile", m.userFile);
                    o.put("guide", m.guide);
                }
                // ===== الاستفتاء: لازم يتحفظ عشان الكارت يرجع زي ما هو =====
                if (m.clarifyReqId != null && !m.clarifyReqId.isEmpty()) {
                    o.put("clarityReqId", m.clarifyReqId);
                    if (m.clarifyQs != null) o.put("clarityQs", m.clarifyQs);
                    if (m.clarifyAnswers != null) o.put("clarityAnswers", m.clarifyAnswers);
                    o.put("claritySent", m.clarifySent);
                    o.put("clarityDeclined", m.clarifyDeclined);
                }
                // ===== بطاقة الربط =====
                if (m.connectProvider != null && !m.connectProvider.isEmpty()) {
                    o.put("connectReqId", m.connectReqId);
                    o.put("connectProvider", m.connectProvider);
                    o.put("connectName", m.connectName);
                    o.put("connectScope", m.connectScope);
                    o.put("connectUrl", m.connectUrl);
                    o.put("connectCid", m.connectCid);
                    o.put("connectDone", m.connectDone);
                    o.put("connectDeclined", m.connectDeclined);

                    o.put("connectAuthType", m.connectAuthType);

                    o.put("connectIcon", m.connectIcon);

                    o.put("connectDocs", m.connectDocs);

                    if (m.connectFields != null) o.put("connectFields", m.connectFields);
                    o.put("connectAppId", m.connectAppId);
                    o.put("connectStatus", m.connectStatus);
                    o.put("connectToolId", m.connectToolId);
                    o.put("connectExpires", m.connectExpires);
                    o.put("connectIconUrl", m.connectIconUrl);
                    o.put("connectError", m.connectError);
                    o.put("connectFromModel", m.connectFromModel);
                }
                arr.put(o);
            }
            prefs.edit().putString("log:" + currentConv.id, arr.toString()).apply();
        } catch (Exception ignored) {}
    }

    /* ===================================================================
       الإرسال والبث
       =================================================================== */

    private void onSendClick() {
        if (creatingChat) return;
        final String cid = currentConv == null || currentConv.id == null ? "" : currentConv.id;
        if (currentConv != null && (!"chat".equals(view) || cid.isEmpty()
                || !cid.equals(sendButtonCid))) return;
        if (!cid.isEmpty() && isStreaming(cid)) {
            Run active = runs.get(cid);
            if (active != null && active.stopping) return;
            String pending = input == null ? "" : input.getText().toString().trim();
            if (pending.isEmpty()) {
                stopRun(cid);
                return;
            }
            // المستخدم كتب والوكيل شغال → الرسالة بتروح لطابور السيرفر
            // (بتشتغل بعد ما الرد الحالي يخلص) — من غير ما يقفل الرد
            if (input != null) input.setText("");
            queueMessage(cid, pending);
            return;
        }
        String text = input == null ? "" : input.getText().toString().trim();
        if (text.isEmpty() && attachments.isEmpty()) return;
        if (input != null) input.setText("");
        sendMsg(text);
    }

    /**
     * يوقف استقبال البث محليًا فورًا ثم يطلب من الخادم إلغاء التوليد نفسه.
     *
     * كان الخطأ هنا: البث بيتعلّق local ويفضل streaming=true جوّه خريطة البث،
     * فالمحادثة تفضل «شغالة» لما المستخدم يخرج من التطبيق ويرجع، وزر الإرسال
     * يفضل معروض كأنه «إيقاف». دلوقتي الإيقاف كامل: البث يتقفل، المحادثة
     * تخرج من خريطة البث، وعلامة دائمة تتسجل عشان ما نرجعاش
     * نكمل الرد اللي المستخدم اتوقف منه فعلًا.
     */
    private void stopRun(final String cid) {
        if (cid == null || cid.isEmpty()) return;
        final Run run = runs.get(cid);
        if (run != null && run.stopping) return;
        if (run != null) {
            run.cancelled = true;
            run.stopping = true;
            run.streaming = false;                 // ← المحادثة مبقتش «شغالة»
            markReasonDone(run.msgs);
            markToolsSettled(run.msgs);
            Net.Stream activeStream = run.networkStream;
            if (activeStream != null) activeStream.cancel();
            saveMsgsFor(cid, run.msgs);
            renderRun(cid, run);
        }
        runs.remove(cid);                          // ← خروج كامل من خريطة البث
        // علامة دائمة: لو المستخدم رجع للتطبيق، ما نكمّلش الرد اللي اتوقف
        try { prefs.edit().putBoolean("stopped:" + cid, true).apply(); } catch (Throwable ignored) {}
        setStatus("بنوقف الرد…");
        cancelProgress();
        updateSendIcon();
        new Thread(() -> {
            boolean confirmed = false;
            for (int i = 0; i < 3 && !confirmed; i++) {
                try { confirmed = api != null && api.stopResponse(cid); }
                catch (Throwable t) { logError("stopResponse: " + t); }
                if (!confirmed) sleepMs(700);
            }
            final boolean serverStopped = confirmed;
            ui.post(() -> {
                if (currentConv != null && cid.equals(currentConv.id)) setStatus(null);
            });
        }).start();
    }

    /** هل المستخدموقف الرد في هذه المحادثة قبل كده؟ (علامة دائمة) */
    private boolean wasStopped(String cid) {
        if (cid == null || cid.isEmpty()) return false;
        try { return prefs.getBoolean("stopped:" + cid, false); }
        catch (Throwable t) { return false; }
    }

    /**
     * خيار «استمر في الخلفية»: الشغل على السيرفر يكمّل بعد ما المستخدم
     * يخرج من التطبيق — مفعّل افتراضيًا (ده بالظبط اللي طلبه المستخدمين).
     */
    private boolean keepServerAlive() {
        try { return prefs.getBoolean("keepServerAlive", true); }
        catch (Throwable t) { return true; }
    }

    /**
     * المستخدم خرج من التطبيق والرد كان شغال — نراجع الحالة مع السيرفر
     * لما يرجع: يا الرد خلص (نجيب آخر الرسائل)، يا لسه شغال (نكمّل)،
     * يا المستخدم كان قد إوقفه (نأكد الإيقاف وما نكمّلش).
     */
    private void reconcileBackgroundRun() {
        String c0 = backgroundCid;
        backgroundCid = "";
        if (c0 == null || c0.isEmpty()) {
            // يمكن تكون العملية اتقتلت — بنجيب المحادثة من الحفظ
            try {
                c0 = prefs.getString("bgCid", "");
                if (c0 != null && !c0.isEmpty()) {
                    try { prefs.edit().remove("bgCid").apply(); } catch (Throwable ignored) { }
                }
            } catch (Throwable ignored) { }
        }
        if (c0 == null || c0.isEmpty()) return;
        final String cid = c0;
        if (isStreaming(cid)) return;
        new Thread(() -> {
            try {
                if (api == null) return;
                if (wasStopped(cid)) {
                    // المستخدم طلب إيقاف — نأكده على السيرفر ونقف أي استئناف
                    boolean ok = false;
                    try { ok = api.stopResponse(cid); } catch (Throwable ignored) {}
                    final boolean stoppedOk = ok;
                    ui.post(() -> {
                        // العلامة بتتشال بس لو الخادمأكد الإيقاف فعلًا
                        if (stoppedOk) {
                            try { prefs.edit().remove("stopped:" + cid).apply(); } catch (Throwable ignored) {}
                        }
                        if (isOpen(cid)) setStatus(null);
                        updateSendIcon();
                    });
                    return;
                }
                String rid = api.activeResponseId(cid);
                if (rid != null && !rid.isEmpty() && responseIsActive(cid, rid)) {
                    ui.post(() -> {
                        if (!isOpen(cid)) return;
                        if (runs.containsKey(cid)) return;
                        setStatus("بنكمّل الرد اللي خلّفته…");
                        resumeListen(cid);
                    });
                } else {
                    // الرد خلص — نجيب آخر الرسائل عشان الملفات/APK تبان
                    final JSONArray arr = api.conversationMessages(cid);
                    ui.post(() -> {
                        if (!isOpen(cid)) return;
                        mergeServerMsgs(cid, arr);
                        setStatus(null);
                    });
                }
            } catch (Throwable t) { logError("reconcile: " + t); }
        }).start();
    }

    /** يحط رسالة في طابور السيرفر — تشتغل بعد ما الرد الحالي يخلص. */
    /** لو فيه دور معلّق في السيرفر (رسالة اتبعت أثناء الرد) — نتابعه لحد ما يشتغل. */
    private void followQueuedTurn(final String cid) {
        new Thread(() -> {
            for (int i = 0; i < 10; i++) {
                try {
                    if (api == null) return;
                    String rid = api.activeResponseId(cid);
                    if (rid != null && !rid.isEmpty()) {
                        ui.post(() -> {
                            try {
                                if (!"chat".equals(view) || currentConv == null) return;
                                if (!cid.equals(currentConv.id)) return;
                                if (runs.containsKey(cid)) return;
                                setStatus("بنكمّل الرسالة المعلّقة…");
                                resumeListen(cid);
                            } catch (Throwable ignored) {}
                        });
                        return;
                    }
                } catch (Throwable ignored) {}
                sleepMs(1500);
            }
        }).start();
    }

    private void queueMessage(final String cid, final String text) {
        if (cid == null || cid.isEmpty() || text == null || text.trim().isEmpty()) return;
        // فقاعة المستخدم بتظهر في الشات وهي في الطابور
        final Msg u = new Msg();
        u.t = "user";
        u.text = text;
        u.queued = true;
        try {
            List<Msg> list = msgsOf(cid);
            list.add(u);
            if (currentConv != null && cid.equals(currentConv.id)) {
                msgs = list;
                renderMsgs();
            }
            saveMsgsFor(cid, list);
        } catch (Throwable ignored) {}
        setStatus("بنضيف الرسالة للطابور…");
        new Thread(() -> {
            JSONObject q = (api == null) ? null : api.queueMessage(cid, text);
            final boolean ok = q != null;
            ui.post(() -> {
                setStatus(null);
                if (!ok) {
                    // السيرفر مش قبلها → نجمّلها عندنا لحد ما يخلص
                    u.queued = false;
                    queuedText = text;
                    queuedCid = cid;
                    try { renderMsgs(); saveMsgsFor(cid, msgsOf(cid)); } catch (Throwable ignored) {}
                }
            });
        }).start();
    }

    /** يبعت الرسالة اللي اتجمّلت أثناء البث — أو بيحفظها مسودة لو مش في نفس المحادثة. */
    private void flushQueued() {
        if (queuedText == null || queuedCid == null) return;
        final String t = queuedText;
        final String cid = queuedCid;
        queuedText = null;
        queuedCid = null;
        try {
            if (currentConv != null && cid.equals(currentConv.id)) {
                // الرسالة كانت معروضة كفقاعة «في الطابور» — نشيلها قبل الإرسال
                // وإلا sendMsg بيضيف فقاعة تانية بنفس النص = رسالة مكرّرة.
                try {
                    List<Msg> list = msgsOf(cid);
                    for (int i = list.size() - 1; i >= 0; i--) {
                        Msg m = list.get(i);
                        if ("user".equals(m.t) && m.queued
                                && m.text != null && m.text.equals(t)) {
                            list.remove(i);
                            break;
                        }
                    }
                } catch (Throwable ignored) { }
                if (input != null) input.setText(t);
                setStatus("بنبعت رسالتك…");
                sendMsg(t);
            } else {
                prefs.edit().putString("draft:" + cid, t).apply();
            }
        } catch (Throwable e) { logError("flushQueued: " + e); }
    }

    /** يحفظ مسودة الكتابة للمحادثة عشان الكلام ما يضيعش لو خرجت من الشات. */
    private void stashDraft() {
        try {
            if (currentConv == null || input == null) return;
            String t = input.getText().toString();
            String key = "draft:" + currentConv.id;
            if (t == null || t.trim().isEmpty()) prefs.edit().remove(key).apply();
            else prefs.edit().putString(key, t).apply();
        } catch (Throwable ignored) {}
    }

    private void sendMsg(String text) {
        if (text == null || text.trim().isEmpty()) return;
        // ===== «محادثة جديدة» = محادثة جديدة فعلًا (مش استكمال) =====
        String rest = stripNewChatIntent(text);
        if (rest != null) {
            pendingSend = rest;
            newChat();
            return;
        }
        if (currentConv == null) { pendingSend = text; newChat(); return; }
        if (handleGuideCommand(text)) return;
        final String cid = currentConv.id;
        String context = "";
        if (prefs.getBoolean("rememberPreviousConversation", false)) {
            context = prefs.getString("previous_context:" + cid, "");
            if (context != null && !context.isEmpty()) {
                Msg note = new Msg();
                note.t = "note";
                note.text = "التذكّر مفعّل لهذا الإرسال؛ سيُرفق مقتطف محدود من المحادثة السابقة.";
                msgs.add(note);
            }
        }
        final String sendText = context == null || context.isEmpty() ? text
                : "سياق اختياري من محادثة سابقة (للاستئناس فقط، وليس طلبًا جديدًا):\n"
                + context + "\n\nطلب المستخدم الحالي:\n" + text;
        try { prefs.edit().remove("new_empty:" + cid).apply(); } catch (Throwable ignored) {}
        // رسالة جديدة من المستخدم = طلب جديد، فعلامة «الإيقاف» القديمة ما لازمش
        try { prefs.edit().remove("stopped:" + cid).apply(); } catch (Throwable ignored) {}
        RunHub.clearStopRequest(cid);    // الإيقاف القديم مالوش لازمة

        Run liveRun = runs.get(cid);
        if (liveRun != null) msgs = liveRun.msgs;
        Msg u = new Msg();
        u.t = "user";
        StringBuilder fileList = new StringBuilder();
        for (Attachment a : attachments) {
            if (fileList.length() > 0) fileList.append("\n");
            fileList.append("📎 ").append(a.name);
        }
        String filesTxt = fileList.toString();
        u.text = text.isEmpty() ? filesTxt : text + "\n" + filesTxt;
        msgs.add(u);
        try { prefs.edit().remove("draft:" + cid).apply(); } catch (Throwable ignored) {}
        renderMsgs();

        if (currentConv.title == null || currentConv.title.isEmpty()) {
            currentConv.title = clip(text.isEmpty() ? "محادثة بملفات" : text, 38);
            setBar(currentConv.title, api == null ? "" : api.email(), true);
        }
        currentConv.snippet = clip(text.isEmpty() ? "(ملفات)" : text, 60);
        currentConv.updated = System.currentTimeMillis();
        saveConvs();
        updateConvMeta(cid, msgs);

        if (attachments.isEmpty()) {
            streamReply(cid, null, sendText);
            return;
        }

        final List<Attachment> toSend = new ArrayList<>(attachments);
        attachments.clear();
        renderAttachRow();
        setStatus(null);
        showUpload("بنرفع 1/" + toSend.size() + "…", 0);
        streaming = true;
        updateSendIcon();

        new Thread(() -> {
            JSONArray parts = new JSONArray();
            List<String> names = new ArrayList<>();
            try {
                int idx = 0;
                for (Attachment a : toSend) {
                    idx++;
                    final int cur = idx;
                    byte[] data = readBytes(a.uri);
                    if (data == null) continue;
                    // نحفظ نسخة محلية ونربطها بكارت الملف عشان المعاينة والفتح
                    // يشتغلوا من محررات/مستكشفات التطبيق من غير تحميل تاني.
                    try {
                        File adir = new File(getExternalFilesDir(null), "attachments");
                        if (!adir.exists()) adir.mkdirs();
                        File local = new File(adir, a.name);
                        java.io.FileOutputStream fo = new java.io.FileOutputStream(local);
                        fo.write(data);
                        fo.flush();
                        fo.close();
                        localFiles.put(keyOf(cid, a.name), local);
                        saveLocalIndex();
                    } catch (Throwable ignored) { }
                    String mime = a.mime == null ? "application/octet-stream" : a.mime;
                    final String fn0 = a.name;
                    Api.Uploaded up = api.uploadFile(cid, a.name, mime, data,
                            (done, total) -> {
                                int pct = total > 0 ? (int) (done * 100 / total) : 0;
                                ui.post(() -> showUpload("بنرفع " + cur + "/" + toSend.size()
                                        + " · " + fn0 + " · " + pct + "%", pct));
                            });
                    if (up == null) continue;
                    final String aidF = up.aid;
                    final String nameF = up.name;
                    final long sizeF = up.size;
                    ui.post(() -> {
                        Msg fm = new Msg();
                        fm.t = "file";
                        fm.fileAid = aidF;
                        fm.fileCid = cid;
                        fm.fileName = nameF;
                        fm.fileSize = sizeF;
                        fm.userFile = true;
                        msgs.add(fm);
                        renderMsgs();
                        saveMsgs();
                    });
                    parts.put(new JSONObject()
                            .put("type", "file")
                            .put("artifactId", up.aid)
                            .put("mediaType", up.mime)
                            .put("filename", up.name));
                    names.add(up.name);
                    if (currentConv != null) {
                        final String fn = up.name;
                        ui.post(() -> {
                            if (currentConv != null && currentConv.files != null
                                    && !currentConv.files.contains(fn)) currentConv.files.add(fn);
                        });
                    }
                }
            } catch (Exception e) { logError("upload: " + e); }

            String manifest = buildManifest(names);
            String body = (sendText.isEmpty() ? "دي ملفاتي" : sendText) +
                    (manifest.isEmpty() ? "" : "\n\n" + manifest);
            try {
                parts.put(new JSONObject().put("type", "text").put("text", body));
            } catch (Exception ignored) {}

            final int nParts = parts.length();
            ui.post(() -> {
                hideUpload();
                setStatus(null);
                if (nParts <= 1) {
                    streaming = false;
                    updateSendIcon();
                    toast("⚠ فشل رفع الملفات");
                    return;
                }
                streaming = false;
                streamReply(cid, parts, null);
            });
        }).start();
    }

    private String buildManifest(List<String> names) {
        if (names.isEmpty()) return "";
        StringBuilder sb = new StringBuilder("الملفات المرفقة في /scratch/input/ — افتحها بالأدوات:\n");
        for (String n : names) {
            String low = n.toLowerCase();
            sb.append("• ").append(n).append(" — ");
            if (low.matches(".*\\.(png|jpg|jpeg|webp|gif|bmp|heic|avif)$"))
                sb.append("صورة → استخدم view_image");
            else if (low.matches(".*\\.(zip|rar|7z|tar|gz|tgz|xz|bz2)$"))
                sb.append("أرشيف → فك ضغطه ثم اقرأ");
            else if (low.endsWith(".pdf")) sb.append("PDF → pdftotext");
            else if (low.matches(".*\\.(docx?|xlsx?|pptx?|odt|ods|rtf)$"))
                sb.append("Office → python-docx/openpyxl أو فك الـzip");
            else if (low.endsWith(".apk")) sb.append("APK → فك الـzip واقرأ المانيفست");
            else sb.append("اقرأ محتواه");
            sb.append("\n");
        }
        sb.append("اقرا محتوى كل ملف فعليًا قبل ما ترد.");
        return sb.toString();
    }

    /**
     * المرشد المحلي: يعمل في كل محادثة ولا يستهلك دور الوكيل للرد على أمره.
     * وإذا كان السؤال طلب تنفيذ، يرسل للوكيل تعليمات تشغيلية منظمة بعد ظهور رد المرشد.
     */
    private boolean handleGuideCommand(String raw) {
        if (raw == null) return false;
        String t = raw.trim();
        if (!(t.equals("/مرشد") || t.startsWith("/مرشد ") || t.startsWith("/مرشد\n"))) return false;
        String q = t.length() <= 6 ? "" : t.substring(6).trim();
        Msg user = new Msg();
        user.t = "user";
        user.text = raw;
        msgs.add(user);
        Msg guideMsg = new Msg();
        guideMsg.t = "ai";
        guideMsg.guide = true;
        guideMsg.text = guideAnswer(q);
        msgs.add(guideMsg);
        renderMsgs();
        saveMsgs();
        updateConvMeta(currentConv.id, msgs);

        if (!q.isEmpty() && isGuideAction(q)) {
            final String guideCid = currentConv.id;
            final String instruction =
                    "أنت الوكيل التنفيذي. المطلوب تنفيذ كامل، مش شرح ولا خطة.\n\n"
                  + "الطلب:\n" + q + "\n\n"
                  + "قواعد التنفيذ (التزم بها كلها):\n"
                  + "1) اقرأ المشروع الحالي أولًا: الملفات، البنية، البناء، ونقاط الدخول. ما تفترضش حاجة من غير ما تشوفها.\n"
                  + "2) اكتب خطة قصيرة بخطوات مرقّمة، وبعدها نفّذها **بالكامل** في نفس الجولة.\n"
                  + "3) نفّذ كل ما طُلب — بند بند — ولا تسيب أي جزء ناقص، ولا TODO ولا placeholders ولا أزرار شكلية.\n"
                  + "4) رتّب الملفات والكود: أسماء واضحة، مسؤولية واحدة لكل ملف، دالة واحدة لكل مهمة، وإزالة الكود الميت والتكرار.\n"
                  + "5) حافظ على هوية المشروع وتصميمه الحالي؛ أي إضافة تبقى بنفس الأسلوب والمسافات والألوان والخطوط.\n"
                  + "6) واجهة عربية RTL، متجاوبة على الشاشات الصغيرة، تباين كافٍ، ومساحات لمس مريحة.\n"
                  + "7) غطِّ الحالات: تحميل · نجاح · خطأ · فراغ. مفيش حالة صامتة أو رسالة مبهمة.\n"
                  + "8) الأخطاء تظهر للمستخدم برسالة مفهومة وتتسجل في السجل — ممنوع بلع الاستثناءات في صمت.\n"
                  + "9) اختبر الناتج فعليًا (بناء/تشغيل/فحص) وأصلح أي خطأ يطلع قبل التسليم.\n"
                  + "10) ما تغيّرش أي شيء خارج المطلوب، وما تكسرش أي ميزة موجودة.\n\n"
                  + "التسليم: ملخّص مختصر + قائمة الملفات المعدّلة + نتيجة الاختبار + أي حاجة متبقية.";
            ui.postDelayed(() -> streamReply(guideCid, null, instruction), 120);
        }
        return true;
    }

    /** كل طلب غير فارغ بعد /مرشد هو طلب تنفيذي صالح، وليس قائمة كلمات محدودة. */
    private boolean isGuideAction(String q) {
        return q != null && !q.trim().isEmpty();
    }

    private String guideAnswer(String q) {
        if (q == null || q.trim().isEmpty()) {
            return "أنا المرشد، ولست الوكيل. اكتب بعد /مرشد ما تريد، مثل:\n"
                    + "/مرشد رتّب المشروع وصحّح الأخطاء\n"
                    + "/مرشد نسّق الملفات وابنِ نسخة Release\n\n"
                    + "سأحوّل طلب التنفيذ إلى تعليمات مرتبة للوكيل، بينما يظل هذا الرد صادرًا مني.";
        }
        if (isGuideAction(q)) {
            return "🧭 فهمت طلبك. سأحوّله الآن إلى أمر تنفيذي منظم للوكيل: ترتيب، ثم تصحيح، ثم تنسيق، ثم اختبار.\n"
                    + "سيظهر رد الوكيل التنفيذي بعد هذه الرسالة، أما هذه الرسالة فمن المرشد.";
        }
        return "🧭 تم استلام طلبك. سأرسله للوكيل كتعليمات تنفيذية منظمة، مع ترتيب الخطوات وفحص النتيجة.\n"
                + "سيبقى هذا الرد من المرشد، وسيظهر رد الوكيل التنفيذي بعده.";
    }

    /**
     * مراقب مستقل عن SSE. بعض البوابات لا ترسل [DONE] أو لا تغلق socket
     * بعد اكتمال الرد؛ وقتها تبقى الشاشة على «يعمل» حتى يعيد المستخدم فتحها.
     * نراقب حالة الرد من API ونغلق SSE العالق، ثم مسار finally يجلب النتيجة.
     */
    private void startCompletionWatchdog(final String cid, final Run run,
                                         final Net.Stream[] streamRef) {
        new Thread(() -> {
            int emptyActive = 0;
            // كان كل 3 ثواني (لحد 720 طلب لكل رد!) — ده اللي كان بيعمل سبام
            // على السيرفر ويحظر الآي بي. بقى كل 10 ثواني + نداء واحد لكل دورة.
            for (int i = 0; i < 120 && alive; i++) { // حتى 20 دقيقة
                sleepMs(10000);
                if (run == null || run.cancelled || !run.streaming) return;
                try {
                    String rid = api == null ? "" : api.activeResponseId(cid);
                    if (rid == null || rid.isEmpty()) {
                        emptyActive++;
                        // ثلاث قراءات متتالية تمنع إغلاق البث بسبب انقطاع عابر.
                        if (emptyActive >= 3 && streamRef[0] != null) {
                            streamRef[0].cancel();
                            return;
                        }
                        continue;
                    }
                    emptyActive = 0;
                    JSONObject state = api.response(cid, rid);
                    String status = state == null ? "" : state.optString("status", "");
                    if ("completed".equals(status) || "failed".equals(status)
                            || "cancelled".equals(status) || "error".equals(status)) {
                        if (streamRef[0] != null) streamRef[0].cancel();
                        return;
                    }
                } catch (Throwable ignored) { }
            }
        }, "response-watch-" + cid).start();
    }

    private void streamReply(final String cid, final JSONArray parts, final String text) {
        streamReply(cid, parts, text, true);
    }

    /**
     * withPrompt=false → إرسال من غير برومبت الوكيل.
     * بنستخدمها بس كإعادة محاولة: لو السيرفر رفض الطلب بسبب حجم البرومبت
     * بنعيد الإرسال من غيره بدل ما سيب المستخدم قدام فراغ.
     */
    private void streamReply(final String cid, final JSONArray parts, final String text,
                             final boolean withPrompt) {
        Run existingRun = runs.get(cid);
        if (existingRun != null && !runIsLive(existingRun)) {
            // أثر قديم مش مربوط ببث حي — ما يمنعش إرسال جديد
            existingRun.streaming = false;
            runs.remove(cid, existingRun);
            existingRun = null;
        }
        if (existingRun != null && existingRun.streaming && !existingRun.cancelled) return;
        if (existingRun != null) runs.remove(cid, existingRun); // تنظيف تشغيل قديم قبل دور جديد
        final Run run;
        if (existingRun != null && !existingRun.cancelled) {
            run = existingRun;
        } else {
            run = new Run();
            run.cid = cid;
            run.msgs = msgsOf(cid);                  // نكمّل على نفس الرسائل القديمة
            runs.put(cid, run);
        }
        run.reason = null;
        run.reasonId = "";
        run.ai = null;
        run.tools.clear();
        updateSendIcon();
        if (isOpen(cid)) setStatus("بيفكر…");

        final Msg ai = new Msg();
        ai.t = "ai";
        ai.text = "";
        run.msgs.add(ai);
        run.ai = ai;
        renderRun(cid, run);
        final boolean[] doneFlag = {false};
        final boolean[] broken = {false};
        final String[] serverError = {""};      // رسالة خطأ من السيرفر (لو بعتها) 
        final boolean[] restarted = {false};    // هل أعدنا الإرسال من غير برومبت؟

        new Thread(() -> {
            Net.Stream st = null;
            final Net.Stream[] streamRef = {null};
            Net.Stream hubStream = null;        // نفس البث المسجّل في RunHub
            final StringBuilder buf = new StringBuilder();
            final StringBuilder reasoningBuf = new StringBuilder();
            long lastTextUiPost = 0L;
            long lastReasonUiPost = 0L;
            final long[] lastLocalSave = {0L};      // آخر مرة حفظنا فيها المحادثة محليًا
            try {
                st = parts != null ? api.sendStreamParts(cid, parts, withPrompt)
                                   : api.sendStream(cid, text, withPrompt);
                streamRef[0] = st;
                startCompletionWatchdog(cid, run, streamRef);
                hubStream = st;
                run.networkStream = st;
                // ===== تسجيل البث + تشغيل الخدمة الأمامية =====
                // الخدمة بتحمي العملية من القتل → لو المستخدم خرج من التطبيق
                // (أو مسحه من قائمة التطبيقات) الاتصال بالسيرفر بيفضل حي
                // والشغل بيكمّل على السيرفر.
                RunHub.attachStream(cid, st);
                try { RunService.start(getApplicationContext(), cid); } catch (Throwable ignored) { }
                try { prefs.edit().remove("previous_context:" + cid).apply(); } catch (Throwable ignored) {}
                if (run.cancelled) st.cancel();
                String line;
                while ((line = st.reader.readLine()) != null) {
                    if (run.cancelled) break;
                    run.lastBeat = System.currentTimeMillis();   // نبض: البث لسه حي
                    String t = line.trim();
                    if (t.isEmpty()) continue;
                    String pl;
                    if (t.startsWith("data:")) pl = t.substring(5).trim();
                    else if (t.startsWith(":") || t.startsWith("id:") || t.startsWith("event:")) continue;
                    else pl = t;
                    if (pl.isEmpty()) continue;
                    if ("[DONE]".equals(pl)) { doneFlag[0] = true; break; }

                    JSONObject ev;
                    try { ev = new JSONObject(pl); } catch (Exception e) { continue; }
                    String type = ev.optString("type");
                    if ("finish".equals(type)) doneFlag[0] = true;

                    // ===== خطأ من السيرفر — لازم يبان للمستخدم مش يتبلع في صمت =====
                    if ("error".equals(type) || "response.error".equals(type)
                            || "data-error".equals(type) || "response.failed".equals(type)
                            || "failed".equals(type) || "status-error".equals(type)) {
                        String em = extractError(ev);
                        if (em.isEmpty()) em = "السيرفر رجّع خطأ من غير تفاصيل";
                        serverError[0] = em;
                        logError("server error event: " + em);
                        break;
                    }

                    if ("reasoning-start".equals(type) || "reasoning-delta".equals(type)) {
                        final String d = ev.optString("delta", "");
                        final String rid = ev.optString("id", "");
                        if ("reasoning-start".equals(type)) reasoningBuf.setLength(0);
                        if (!d.isEmpty()) reasoningBuf.append(d);
                        long now = android.os.SystemClock.uptimeMillis();
                        if (lastReasonUiPost == 0L || now - lastReasonUiPost >= 70L) {
                            lastReasonUiPost = now;
                            final String reasonText = reasoningBuf.toString();
                            ui.post(() -> {
                                try {
                                    if (run.reason == null) {
                                        run.reason = new Msg();
                                        run.reason.t = "reason";
                                        run.reason.state = "شغال";
                                        run.reasonId = rid;
                                        int at = run.msgs.size();
                                        if (run.ai != null) {
                                            int aiIdx = run.msgs.indexOf(run.ai);
                                            if (aiIdx >= 0) at = aiIdx;
                                        } else if (!run.msgs.isEmpty()) {
                                            at = run.msgs.size() - 1;
                                        }
                                        run.msgs.add(at, run.reason);
                                    }
                                    run.reason.text = reasonText;
                                    tickStream(cid, run, null);
                                    renderRun(cid, run);
                                    if (isOpen(cid) && msgList != null && !run.msgs.isEmpty())
                                        maybeScroll();
                                } catch (Throwable th) { logError("reasonEv: " + th); }
                            });
                        }
                    } else if ("reasoning-end".equals(type)) {
                        ui.post(() -> {
                            try {
                                // التفكير خلص — نوقف مؤشر «يفكّر» فورًا
                                if (run.reason != null) run.reason.state = "تم";
                                run.reasonId = "";
                                renderRun(cid, run);
                            } catch (Throwable th) { logError("reasonEnd: " + th); }
                        });
                    } else if ("text-delta".equals(type)) {
                        buf.append(ev.optString("delta", ""));
                        long now = android.os.SystemClock.uptimeMillis();
                        // خذ لقطة للنص وأعد رسم الرسالة بحد أقصى نحو 20 مرة/ثانية؛
                        // كان كل token ينسخ النص الكامل ويعيد ربط القائمة كلها.
                        if (lastTextUiPost == 0L || now - lastTextUiPost >= 50L) {
                            lastTextUiPost = now;
                            final String cur = buf.toString();
                            ui.post(() -> {
                                if (run.cancelled) return;
                                ai.text = cur;
                                tickStream(cid, run, cur);
                                if (isOpen(cid) && msgAdapter != null)
                                    msgAdapter.notifyDataSetChanged();
                                if (isOpen(cid) && msgList != null && !run.msgs.isEmpty())
                                    maybeScroll();
                                // ===== حفظ محلي أثناء البث =====
                                // كده لو التطبيق اتقفل، الرد بيفضل موجود على الجهاز
                                // ويظهر فورًا لما ترجع.
                                if (now - lastLocalSave[0] > 1500L) {
                                    lastLocalSave[0] = now;
                                    try {
                                        new Thread(() -> saveMsgsFor(cid, run.msgs),
                                                "cache-msgs").start();
                                    } catch (Throwable ignored) { }
                                }
                            });
                        }
                    } else if ("tool-input-start".equals(type)) {
                        final String tn = ev.optString("toolName", "أداة");
                        final String tcid = ev.optString("toolCallId", tn + "#" + (++toolSeq));
                        ui.post(() -> {
                            Msg tm = new Msg();
                            tm.t = "tool";
                            tm.toolName = tn;
                            tm.state = "شغال";
                            tm.toolId = tcid;
                            run.tools.put(tcid, tm);
                            addAboveAnswer(run, tm);
                            renderRun(cid, run);
                        });
                    } else if ("tool-input-delta".equals(type)) {
                        // مدخلات الأداة قد تصل على أجزاء قبل اكتمالها؛ هذا حدث طبيعي.
                        final String tcid = ev.optString("toolCallId", "");
                        final String d = ev.optString("delta", ev.optString("text", ""));
                        if (!d.isEmpty()) {
                            ui.post(() -> {
                                try {
                                    Msg tm = tcid.isEmpty() ? null : run.tools.get(tcid);
                                    if (tm == null) {
                                        tm = new Msg();
                                        tm.t = "tool";
                                        tm.toolName = ev.optString("toolName", "أداة");
                                        tm.toolId = tcid;
                                        tm.state = "شغال";
                                        run.tools.put(tcid, tm);
                                        addAboveAnswer(run, tm);
                                    }
                                    tm.text = (tm.text == null ? "" : tm.text) + d;
                                    renderRun(cid, run);
                                } catch (Throwable th) { logError("toolInputDelta: " + th); }
                            });
                        }
                    } else if ("tool-input-available".equals(type)) {
                        final String tn = ev.optString("toolName", "أداة");
                        final String tcid = ev.optString("toolCallId", "cur");
                        final String inStr = fmt(ev.opt("input"));
                        ui.post(() -> {
                            Msg tm = run.tools.get(tcid);
                            if (tm == null) {
                                tm = new Msg();
                                tm.t = "tool";
                                tm.toolName = tn;
                                tm.state = "شغال";
                                tm.toolId = tcid;
                                run.tools.put(tcid, tm);
                                addAboveAnswer(run, tm);
                            }
                            tm.text = inStr;
                            renderRun(cid, run);
                            if (msgList != null && !run.msgs.isEmpty())
                                maybeScroll();
                        });
                    } else if ("tool-output-available".equals(type)) {
                        final String tcid = ev.optString("toolCallId", "");
                        final String outStr = fmt(ev.opt("output"));
                        final JSONObject outObj = ev.optJSONObject("output");
                        ui.post(() -> {
                            Msg tm = tcid.isEmpty() ? null : run.tools.get(tcid);
                            if (tm == null) {
                                // لا نخمن أي أداة أصدرت النتيجة: قد تعمل عدة أدوات بالتوازي.
                                tm = new Msg();
                                tm.t = "tool";
                                tm.toolName = ev.optString("toolName", "نتيجة أداة غير مرتبطة");
                                tm.toolId = tcid;
                                tm.state = "تم";
                                tm.text = clip(outStr, 20000);
                                addAboveAnswer(run, tm);
                            } else {
                                tm.state = "تم";
                                tm.text = clip(outStr, 20000);
                            }
                            // ===== كرت المنصات الي الموديل طلبها =====
                            try {
                                if (outObj != null) {
                                    String tn = (tm == null || tm.toolName == null)
                                            ? "" : tm.toolName.toLowerCase();
                                    if (tn.contains("browse") || tn.contains("addon")
                                            || tn.contains("app") || outObj.has("mcps")) {
                                        int added = addModelAppCards(run.msgs, outObj, 4);
                                        if (added > 0)
                                            if (isOpen(cid)) setStatus("تم العثور على المنصات — اضغط لربطها");
                                    }
                                }
                            } catch (Throwable th) { logError("appCards: " + th); }
                            renderRun(cid, run);
                            if (msgList != null && !run.msgs.isEmpty())
                                maybeScroll();
                        });
                    } else if ("data-capability-suggestions".equals(type)) {
                        // ===== اقتراحات المنصات من السيرفر =====
                        JSONObject cd = ev.optJSONObject("data");
                        final JSONArray items = (cd == null) ? null : cd.optJSONArray("items");
                        ui.post(() -> {
                            try {
                                if (items == null || items.length() == 0) return;
                                if (!askedForApps(run.msgs)) return;
                                JSONArray mcps = new JSONArray();
                                for (int i = 0; i < items.length(); i++) {
                                    JSONObject it = items.optJSONObject(i);
                                    if (it == null) continue;
                                    if (!"mcp".equals(it.optString("kind", "mcp"))) continue;
                                    mcps.put(it);
                                }
                                if (mcps.length() == 0) return;
                                int added = addModelAppCards(run.msgs,
                                        new JSONObject().put("mcps", mcps), 3);
                                if (added > 0) renderRun(cid, run);
                            } catch (Throwable th) { logError("capsEv: " + th); }
                        });
                    } else if ("start".equals(type)) {
                        ui.post(() -> { if (isOpen(cid)) setStatus("بيكتب…"); });
                    } else if ("note".equals(type)) {
                        // السيرفر بيبعت ملاحظات إعادة الاتصال
                        final String noteTxt = ev.optString("text", "");
                        if (!noteTxt.isEmpty())
                            ui.post(() -> { if (isOpen(cid)) setStatus(noteTxt); });
                    } else if ("data-stop-requested".equals(type)) {
                        // السيرفر بيوقّف الرد (إحنا اللي طلبنا الإيقاف)
                        ui.post(() -> { if (!run.cancelled && isOpen(cid)) setStatus("بنوقف الرد…"); });
                    } else if ("data-stopped".equals(type)) {
                        ui.post(() -> {
                            try {
                                if (!run.cancelled) {
                                    if (isOpen(cid)) setStatus(null);
                                    Msg m = new Msg();
                                    m.t = "note";
                                    m.text = "⏹ تم إيقاف الرد";
                                    run.msgs.add(m);
                                    renderRun(cid, run);
                                }
                            } catch (Throwable th) { logError("stopEv: " + th); }
                        });
                    } else if ("data-citations".equals(type)) {
                        // المصادر اللي رجّعها البحث
                        JSONObject cd = ev.optJSONObject("data");
                        final JSONArray cites = (cd == null) ? null : cd.optJSONArray("citations");
                        ui.post(() -> {
                            try {
                                if (cites == null || cites.length() == 0) return;
                                Msg m = new Msg();
                                m.t = "note";
                                StringBuilder sb = new StringBuilder("🔗 المصادر:");
                                for (int i = 0; i < cites.length() && i < 5; i++) {
                                    JSONObject c = cites.optJSONObject(i);
                                    if (c == null) continue;
                                    sb.append("\n• ").append(c.optString("title", "مصدر"));
                                    String u = c.optString("url", "");
                                    if (!u.isEmpty()) sb.append("\n").append(u);
                                }
                                m.text = sb.toString();
                                run.msgs.add(m);
                                renderRun(cid, run);
                            } catch (Throwable th) { logError("citeEv: " + th); }
                        });
                    } else if ("data-session-title".equals(type)) {
                        // السيرفر بيبعت عنوان للمحادثة
                        JSONObject td = ev.optJSONObject("data");
                        final String ttl = (td == null)
                                ? ev.optString("title", "") : td.optString("title", "");
                        ui.post(() -> {
                            try {
                                if (ttl.isEmpty() || currentConv == null) return;
                                if (!cid.equals(currentConv.id)) return;
                                currentConv.title = ttl;
                                setBar(ttl, api == null ? "" : api.email(), true);
                                saveConvs();
                                if ("home".equals(view)) renderHome();
                            } catch (Throwable th) { logError("titleEv: " + th); }
                        });
                    } else if ("data-file-shared".equals(type)) {
                        JSONObject fd = ev.optJSONObject("data");
                        if (fd == null) fd = ev;
                        final JSONObject fdd = fd;
                        ui.post(() -> {
                            Msg fm = new Msg();
                            fm.t = "file";
                            fm.fileCid = cid;
                            fm.fileAid = fdd.optString("artifactId", "");
                            fm.fileName = fdd.optString("filename", "ملف");
                            fm.fileSize = fdd.optLong("sizeBytes", 0);
                            boolean duplicateUploaded = false;
                            for (Msg oldFile : run.msgs) {
                                if ("file".equals(oldFile.t) && oldFile.userFile
                                        && !fm.fileAid.isEmpty() && fm.fileAid.equals(oldFile.fileAid)) {
                                    duplicateUploaded = true;
                                    break;
                                }
                            }
                            if (duplicateUploaded) return;
                            run.msgs.add(fm);
                            // سجّل الملف في المحادثة عشان يظهر في شاشة الملفات
                            try {
                                if (currentConv != null && currentConv.files != null) {
                                    String fn2 = fm.fileName;
                                    if (fn2 != null && !fn2.isEmpty()
                                            && !currentConv.files.contains(fn2))
                                        currentConv.files.add(fn2);
                                    saveConvs();
                                }
                            } catch (Throwable ignored) {}
                            renderRun(cid, run);
                            if (msgList != null && !run.msgs.isEmpty())
                                maybeScroll();
                            // الملف ينزل لوحده فورًا — مش مستني المستخدم يدوس
                            autoDownloadFile(cid, fm.fileAid, fm.fileName);
                            if (prefs.getBoolean("notify", true)) notifyFile(fm.fileName);
                        });
                    } else if ("data-clarify-request".equals(type)) {
                        // ===== استفتاء الوكيل =====
                        // الوكيل بيسأل قبل ما يبدأ الشغل. الاستريم بيقفل
                        // بعدها بـ [DONE] — فلو ماعرضناهاش المستخدم شاف
                        // فقاعة فاضية والتطبيق "فصل".
                        JSONObject cd = ev.optJSONObject("data");
                        if (cd == null) cd = ev;
                        final JSONObject clarifyData = cd;
                        final String rid = cd.optString("requestId",
                                ev.optString("id", ""));
                        ui.post(() -> {
                            try {
                                // نفس الطلب وصل تاني (إعادة إرسال/استئناف)؟ نحدّث الكارت
                                if (!rid.isEmpty()) {
                                    for (Msg ex : run.msgs) {
                                        if ("clarify".equals(ex.t) && rid.equals(ex.clarifyReqId)) {
                                            ex.clarifyQs = clarifyData;
                                            ex.clarifyDeclined = false;
                                            renderRun(cid, run);
                                            return;
                                        }
                                    }
                                }
                                Msg cm = new Msg();
                                cm.t = "clarify";
                                cm.clarifyReqId = rid;
                                cm.clarifyQs = clarifyData;
                                cm.clarifyAnswers = new JSONObject();
                                cm.clarifySent = false;
                                cm.clarifyDeclined = false;
                                // لو فيه بطاقة استفتاء شغالة قبل كده — نعلمها
                                for (int i = run.msgs.size() - 1; i >= 0; i--) {
                                    Msg old = run.msgs.get(i);
                                    if ("clarify".equals(old.t) && !old.clarifySent
                                            && !old.clarifyDeclined) {
                                        old.clarifyDeclined = true;
                                    }
                                }
                                // نشيل أي فقاعة AI فاضية قبل الاستفتاء
                                for (int i = run.msgs.size() - 1; i >= 0; i--) {
                                    Msg m2 = run.msgs.get(i);
                                    if ("ai".equals(m2.t)
                                            && (m2.text == null || m2.text.trim().isEmpty())) {
                                        run.msgs.remove(i);
                                    } else break;
                                }
                                run.msgs.add(cm);
                                renderRun(cid, run);
                                if (isOpen(cid)) setStatus("الوكيل مستني إجابتك");
                            } catch (Throwable th) {
                                logError("clarifyEv: " + th);
                            }
                        });
                    } else if ("data-auth-request".equals(type)
                            || "data-connect-request".equals(type)
                            || "data-integration-request".equals(type)
                            || "data-oauth-request".equals(type)) {
                        // ===== طلب ربط تكامل خارجي =====
                        // السيرفر بيبعت data-auth-request بالـ payload ده:
                        // {integration,displayName,appId,status:"auth_required",
                        //  authUrl,expiresIn,toolCallId,panjaSessionId,authType}
                        JSONObject cd = ev.optJSONObject("data");
                        if (cd == null) cd = ev;
                        final JSONObject cdata = cd;
                        final String rid = firstNonEmpty(ev.optString("id"),
                                cd.optString("requestId"), cd.optString("toolCallId"));
                        final String provider = firstNonEmpty(
                                cd.optString("integration"), cd.optString("provider"),
                                cd.optString("app"), cd.optString("appId"));
                        final String pname = firstNonEmpty(cd.optString("displayName"),
                                cd.optString("name"), cd.optString("title"),
                                providerLabel(provider));
                        final String authUrl = firstNonEmpty(cd.optString("authUrl"),
                                cd.optString("auth_url"), cd.optString("connectUrl"),
                                cd.optString("oauthUrl"), cd.optString("url"));
                        final String pscope = firstNonEmpty(cd.optString("scope"),
                                cd.optString("permissions"), cd.optString("description"));
                        final String ptype = firstNonEmpty(cd.optString("authType"),
                                cd.optString("auth_type"), cd.optString("mode"), "oauth");
                        final String pstatus = firstNonEmpty(cd.optString("status"),
                                "auth_required");
                        final String ptool = firstNonEmpty(cd.optString("toolCallId"),
                                cd.optString("panjaSessionId"));
                        final String picon = firstNonEmpty(cd.optString("icon"),
                                cd.optString("emoji"));
                        final String pdocs = firstNonEmpty(cd.optString("docsUrl"),
                                cd.optString("documentationUrl"));
                        final long pexp = cd.optLong("expiresIn", cd.optLong("expires_in", 0));
                        final JSONArray pfields = cd.optJSONArray("fields");
                        ui.post(() -> {
                            try {
                                // نفس طلب الربط وصل تاني؟ نحدّث الكارت الموجود
                                if (!rid.isEmpty()) {
                                    for (Msg ex : run.msgs) {
                                        if ("connect".equals(ex.t) && rid.equals(ex.connectReqId)) {
                                            ex.connectUrl = authUrl;
                                            ex.connectStatus = pstatus;
                                            ex.connectDeclined = false;
                                            ex.connectDone = false;
                                            renderRun(cid, run);
                                            return;
                                        }
                                    }
                                }
                                Msg cm = new Msg();
                                cm.t = "connect";
                                cm.connectReqId = rid;
                                cm.connectProvider = provider;
                                cm.connectAppId = firstNonEmpty(cdata.optString("appId"),
                                        cdata.optString("app_id"), provider);
                                cm.connectName = pname;
                                cm.connectScope = pscope;
                                cm.connectUrl = authUrl;
                                cm.connectCid = cid;
                                cm.connectAuthType = ptype;
                                cm.connectStatus = pstatus;
                                cm.connectToolId = ptool;
                                cm.connectFields = pfields;
                                cm.connectDocs = pdocs;
                                cm.connectIcon = picon;
                                cm.connectExpires = pexp;
                                cm.connectDone = false;
                                cm.connectDeclined = false;
                                enrichCardApp(cm);
                                for (int i = run.msgs.size() - 1; i >= 0; i--) {
                                    Msg old = run.msgs.get(i);
                                    if ("connect".equals(old.t) && !old.connectDone
                                            && !old.connectDeclined) {
                                        old.connectDeclined = true;
                                    }
                                }
                                run.msgs.add(cm);
                                renderRun(cid, run);
                                if (isOpen(cid)) setStatus("الوكيل محتاج تربط " + pname);
                            } catch (Throwable th) {
                                logError("connectEv: " + th);
                            }
                        });
                    } else if ("text-start".equals(type) || "text-end".equals(type)
                            || "finish-step".equals(type)) {
                        // أحداث دورة حياة معروفة؛ لا تغيّر الاكتمال النهائي.
                    } else {
                        // ===== حدث غير معروف → نعرض نصّه بدل ما نبلعه في صمت =====
                        // (بيحصل لو السيرفر غيّر اسم الحدث)
                        String d = ev.optString("delta", "");
                        if (d.isEmpty() && type.startsWith("text")) d = ev.optString("text", "");
                        if (!d.isEmpty()) {
                            buf.append(d);
                            long now = android.os.SystemClock.uptimeMillis();
                            if (lastTextUiPost == 0L || now - lastTextUiPost >= 50L) {
                                lastTextUiPost = now;
                                final String cur = buf.toString();
                                ui.post(() -> {
                                    try {
                                        ai.text = cur;
                                        tickStream(cid, run, cur);
                                        if (isOpen(cid) && msgAdapter != null)
                                            msgAdapter.notifyDataSetChanged();
                                    } catch (Throwable th) { logError("unknownEv: " + th); }
                                });
                            }
                        } else {
                            logError("unknown event: " + type);
                        }
                    }
                }
                broken[0] = !doneFlag[0];
                if (!serverError[0].isEmpty()) {
                    final String se = serverError[0];
                    ui.post(() -> {
                        Msg m = new Msg();
                        if (run.cancelled) return;
                        m.t = "note";
                        m.text = "⚠ السيرفر رفض الطلب: " + clip(se, 300);
                        run.msgs.add(m);
                        renderRun(cid, run);
                    });
                }
            } catch (Exception e) {
                final String err = String.valueOf(e);
                logError("stream: " + err);
                final String friendly = friendlyError(err);
                // ===== إيقاف من الإشعار — مش خطأ ولا انقطاع =====
                final boolean stoppedByUser = RunHub.stopRequested(cid);
                if (!stoppedByUser) broken[0] = true;
                // ===== السيرفر رفض الطلب بسبب الحجم → نعيد الإرسال من غير برومبت =====
                if (!stoppedByUser && withPrompt && !restarted[0]
                        && isTooBigForPrompt(err, text, parts != null)) {
                    restarted[0] = true;
                    ui.post(() -> {
                        Msg m = new Msg();
                        if (run.cancelled) return;
                        m.t = "note";
                        m.text = "⚠ " + friendly + "\nبنعيد الإرسال من غير برومبت البناء…";
                        run.msgs.add(m);
                        renderRun(cid, run);
                    });
                    try { if (st != null) st.close(); } catch (Throwable ignored) { }
                    st = null;
                    // شيل الفقاعة الفاضية بتاعة المحاولة الأولى
                    try {
                        if (ai.text == null || ai.text.trim().isEmpty()) run.msgs.remove(ai);
                    } catch (Throwable ignored) { }
                    runs.remove(cid, run);
                    streamReply(cid, parts, text, false);
                } else if (!stoppedByUser) {
                    ui.post(() -> {
                        Msg m = new Msg();
                        if (run.cancelled) return;
                        m.t = "note";
                        m.text = "⚠ " + friendly;
                        run.msgs.add(m);
                        renderRun(cid, run);
                    });
                }
            } finally {
                try { if (st != null) st.close(); } catch (Throwable ignored) { }
                try { if (hubStream != null) RunHub.detachStream(hubStream); } catch (Throwable ignored) { }
                run.networkStream = null;
                if (restarted[0]) return;          // ← اتعملت إعادة إرسال من غير برومبت
                final String completeText = buf.toString();
                ui.post(() -> {
                    // أحداث SSE السابقة أُرسلت إلى UI قبل هذا الإغلاق؛ افحص الحالة هنا
                    // بعد تنفيذ callbacks التي قد تضيف بطاقة الاستيضاح.
                    if (!completeText.isEmpty()) ai.text = completeText;
                    if (isOpen(cid) && msgAdapter != null) msgAdapter.notifyDataSetChanged();
                    final boolean pendingClarify = hasPendingClarify(run.msgs);
                    run.streaming = false;
                    runs.remove(cid, run);
                    clearBgCid(cid);
                    markReasonDone(run.msgs);
                    markToolsSettled(run.msgs);
                    updateSendIcon();
                    // الإلغاء له أولوية على أي بطاقة توضيح معلّقة.
                    if (run.cancelled) {
                        if (!busy && currentConv != null && cid.equals(currentConv.id)) setStatus(null);
                        cancelProgress();
                        if (ai != null && (ai.text == null || ai.text.trim().isEmpty()))
                            run.msgs.remove(ai);
                        saveMsgsFor(cid, run.msgs);
                        renderRun(cid, run);
                        updateSendIcon();
                        return;
                    }
                    // ===== استفتاء معلّق؟ يبقى مفيش "قطع اتصال" ولا استئناف =====
                    // الاستريم بيقفل بـ [DONE] بعد ما الوكيل يسأل — ده طبيعي
                    // مش خطأ. لو عملنا setStatus(null) أو استئناف تلقائي هنا
                    // هنمسح بطاقة الأسئلة أو هنغطّي عليها.
                    if (pendingClarify) {
                        if (isOpen(cid)) setStatus("الوكيل مستني إجابتك");
                        if (msgAdapter != null) msgAdapter.notifyDataSetChanged();
                        // الوكيل واقف مستني إجابة المستخدم — مش شغال، فبنسيب الخدمة
                        stopServiceIfIdle();
                        return;
                    }
                    // ===== بنوقّف ourselves — مفيش استئناف ولا جلب رد =====
                    if (!busy && currentConv != null && cid.equals(currentConv.id)) setStatus(null);

                    // ===== استئناف تلقائي =====
                    // لو الاستريم اتقطع قبل [DONE] والرد لسه ناقص،
                    // نجيب المحادثة كاملة من السيرفر ونعرضها كأن حاجة محصلتش.
                    // الرد لسه فاضي؟ (بناء طويل / الوكيل بيشتغل) → نتابع من السيرفر
                    if (!pendingClarify && (ai.text == null || ai.text.trim().isEmpty())
                            && !run.cancelled && serverError[0].isEmpty()) {
                        if (isOpen(cid)) setStatus("بنتابع الرد من السيرفر…");
                        resumeListen(cid);
                        return;
                    }

                    if (broken[0]) {
                        if (isOpen(cid)) setStatus("بنجيب الرد الكامل من السيرفر…");
                        final String rescueCid = cid;
                        final Msg rescueAi = ai;
                        new Thread(() -> {
                            JSONArray arr = api.conversationMessages(rescueCid);
                            ui.post(() -> {
                                if (isOpen(rescueCid)) setStatus(null);
                                int before = run.msgs.size();
                                // شيل placeholder الـ ai الفاضي/الناقص
                                if (rescueAi.text == null || rescueAi.text.trim().isEmpty()) {
                                    run.msgs.remove(rescueAi);
                                }
                                // امزج أي رسائل جديدة جاية من السيرفر
                                List<Msg> extra = parseServerMsgs(arr);
                                if (!extra.isEmpty()) {
                                    // آخر رسالة من السيرفر = الرد الكامل
                                    Msg lastAi = null;
                                    for (Msg x : extra) if ("ai".equals(x.t)) lastAi = x;
                                    if (lastAi != null && !lastAi.text.trim().isEmpty()) {
                                        if (!run.msgs.contains(rescueAi)) run.msgs.add(rescueAi);
                                        rescueAi.text = lastAi.text;
                                    }
                                    if (run.msgs.size() == before) run.msgs.addAll(extra);
                                }
                                // شيل رسالة "بجيب الرد" المؤقتة
                                for (int i = run.msgs.size() - 1; i >= 0; i--) {
                                    Msg m = run.msgs.get(i);
                                    if ("note".equals(m.t) && m.text != null
                                            && m.text.startsWith("⚠ انقطع")) {
                                        run.msgs.remove(i);
                                    }
                                }
                                renderRun(cid, run);
                                saveMsgsFor(cid, run.msgs);
                                saveConvs();
                            });
                        }).start();
                    cancelProgress();
                    followQueuedTurn(cid);
                        if (prefs.getBoolean("notify", true)) notifyDone(cid);
                        return;
                    }

                    if (ai.text == null || ai.text.trim().isEmpty()) {
                        run.msgs.remove(ai);
                    } else if (currentConv != null
                            && (currentConv.title == null || currentConv.title.isEmpty())) {
                        currentConv.title = clip(ai.text.trim(), 38);
                        setBar(currentConv.title, api == null ? "" : api.email(), true);
                    }
                    updateConvMeta(cid, run.msgs);
                    if (currentConv != null && cid.equals(currentConv.id))
                        currentConv.updated = System.currentTimeMillis();
                    renderRun(cid, run);
                    saveMsgsFor(cid, run.msgs);
                    // ===== ضمان الوصول =====
                    // على شبكة ضعيفة أحداث كارت الملف ممكن تضيع قبل ما توصل.
                    // بعد كل رد بنعمل مزامنة واحدة من السيرفر: أي ملف ناقص
                    // يظهر ككارت وينزل لوحده (autoDownloadFile داخل الدمج).
                    try {
                        new Thread(() -> {
                            try {
                                if (api == null) return;
                                JSONArray arr = api.conversationMessages(cid);
                                if (arr == null || arr.length() == 0) return;
                                ui.post(() -> {
                                    try { mergeServerMsgs(cid, arr); } catch (Throwable ignored) { }
                                });
                            } catch (Throwable ignored) { }
                        }, "post-sync").start();
                    } catch (Throwable ignored) { }
                    saveConvs();
                    // الرد خلص → الخدمة الأمامية بتقفل وإشعار «جاري» يتشال
                    cancelProgress();
                    if (prefs.getBoolean("notify", true)) notifyDone(cid);
                });
            }
        }).start();
    }

    /** يحوّل مدخلات/مخرجات الأداة لنص مقروء — كل التفاصيل مش مختصرة. */
    private String fmt(Object o) {
        if (o == null) return "";
        if (o instanceof JSONObject) {
            JSONObject j = (JSONObject) o;
            StringBuilder sb = new StringBuilder();
            String cmd = j.optString("command", "");
            if (!cmd.isEmpty()) sb.append("$ ").append(cmd);
            String stdout = j.optString("stdout", "");
            String stderr = j.optString("stderr", "");
            String content = j.optString("content", "");
            String text = j.optString("text", "");
            if (!stdout.isEmpty()) sb.append(sb.length() > 0 ? "\n" : "").append(stdout);
            if (!stderr.isEmpty()) sb.append(sb.length() > 0 ? "\n" : "").append("[stderr] ").append(stderr);
            if (!content.isEmpty()) sb.append(sb.length() > 0 ? "\n" : "").append(content);
            if (!text.isEmpty()) sb.append(sb.length() > 0 ? "\n" : "").append(text);
            if (j.has("exit_code")) sb.append(sb.length() > 0 ? "\n" : "").append("exit ").append(j.optInt("exit_code"));
            if (sb.length() == 0) {
                java.util.Iterator<String> it = j.keys();
                while (it.hasNext()) {
                    String k = it.next();
                    String v = j.optString(k, "");
                    if (v.length() > 2000) v = v.substring(0, 2000) + "…";
                    sb.append(k).append(": ").append(v).append("\n");
                }
            }
            if (sb.length() > 0) return sb.toString().trim();
        }
        if (o instanceof JSONArray) {
            JSONArray a = (JSONArray) o;
            StringBuilder sb = new StringBuilder();
            for (int i = 0; i < a.length(); i++) sb.append(fmt(a.opt(i))).append("\n");
            return sb.toString().trim();
        }
        return String.valueOf(o);
    }

    private void notifyFile(String name) {
        try {
            // التطبيق مفتوح — مفيش داعي إشعار
            if (appForeground) return;
            android.app.NotificationManager nm =
                    (android.app.NotificationManager) getSystemService(NOTIFICATION_SERVICE);
            if (Build.VERSION.SDK_INT >= 26) {
                nm.createNotificationChannel(new android.app.NotificationChannel(
                        "mode", "Mode Agent", android.app.NotificationManager.IMPORTANCE_LOW));
            }
            android.app.Notification.Builder b = Build.VERSION.SDK_INT >= 26
                    ? new android.app.Notification.Builder(this, "mode")
                    : new android.app.Notification.Builder(this);
            b.setSmallIcon(android.R.drawable.stat_sys_download_done)
                    .setContentTitle("ملف جاهز")
                    .setContentText(name == null ? "" : name)
                    .setAutoCancel(true);
            nm.notify((int) (System.currentTimeMillis() % 90000), b.build());
        } catch (Throwable ignored) {}
    }

    /** يحفظ الحالة ويحدّث إشعار البث — مرة كل ~1.2 ثانية (من غير ما يثقّل). */
    private long lastTickAt = 0;

    private void tickStream(final String cid, final Run run, final String aiText) {
        long now = System.currentTimeMillis();
        // كل 1.2 ثانية كان بيكتب المحادثة على القرص ويحدّث إشعار الخدمة
        // ~50 مرة في الدقيقة — ده حمل زيادة على الجهاز والبطارية. بقى كل 3 ثواني.
        if (now - lastTickAt < 3000) return;
        lastTickAt = now;
        try { if (cid != null) saveMsgsFor(cid, run.msgs); } catch (Throwable ignored) {}
        notifyProgress(cid, aiText);
    }

    /**
     * إشعار جاري: بيعرض نص الرد الحالي وبيحدّث مع البث لحد ما يخلص.
     * الإشعار بقى بتاع الخدمة الأمامية (RunService) — عشان المستخدم يقدر
     * يوقف الرد من الإشعار من غير ما يفتح التطبيق.
     */
    private void notifyProgress(String cid, String text) {
        try {
            RunService.progress(getApplicationContext(), cid, text);
        } catch (Throwable ignored) {}
    }

    /** يشيل إشعار «الرد جاري» ويوقف الخدمة الأمامية. */
    private void cancelProgress() {
        stopServiceIfIdle();
    }

    /**
     * يوقف الخدمة الأمامية — بس لو مفيش أي بث تاني شغال.
     * (ممكن يكون أكتر من محادثة بتشتغل في نفس الوقت.)
     */
    private void stopServiceIfIdle() {
        try {
            for (Run r : runs.values()) {
                if (runIsLive(r)) return;   // فيه شغل تاني
            }
            RunService.stop(getApplicationContext());
        } catch (Throwable ignored) { }
    }
    private void notifyDone(String cid) {
        try {
            // التطبيق مفتوح — مفيش داعي إشعار
            try {
                // ما نمسحش إشعار الخدمة الأمامية وهو شغال — الخدمة هي اللي
                // بتقفله (وبتشيل الإشعار معاها).
                if (!RunService.isActive()) {
                    android.app.NotificationManager nmx =
                            (android.app.NotificationManager) getSystemService(NOTIFICATION_SERVICE);
                    nmx.cancel(2);
                }
            } catch (Throwable ignored) {}
            if (appForeground) return;
            android.app.NotificationManager nm =
                    (android.app.NotificationManager) getSystemService(NOTIFICATION_SERVICE);
            if (Build.VERSION.SDK_INT >= 26) {
                android.app.NotificationChannel ch = new android.app.NotificationChannel(
                        "mode", "Mode Agent", android.app.NotificationManager.IMPORTANCE_LOW);
                nm.createNotificationChannel(ch);
            }
            android.app.Notification.Builder b = Build.VERSION.SDK_INT >= 26
                    ? new android.app.Notification.Builder(this, "mode")
                    : new android.app.Notification.Builder(this);
            boolean stopped = RunHub.stopRequested(cid);
            b.setSmallIcon(android.R.drawable.stat_notify_chat)
                    .setContentTitle(stopped ? "⏹ الرد اتوقف" : "✅ الرد خلص")
                    .setContentText("افتح التطبيق تشوف النتيجة")
                    .setAutoCancel(true);
            nm.notify(1, b.build());
        } catch (Exception ignored) {}
    }

    /* ===================================================================
       المرفقات
       =================================================================== */

    private void pickFiles() {
        try {
            Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
            i.addCategory(Intent.CATEGORY_OPENABLE);
            i.setType("*/*");
            i.putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true);
            i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            startActivityForResult(i, 1001);
        } catch (Exception e) {
            toast("مش قادر أفتح مدير الملفات");
        }
    }

    @Override
    protected void onSaveInstanceState(Bundle out) {
        super.onSaveInstanceState(out);
        try {
            if (currentConv != null && "chat".equals(view)) out.putString("openChat", currentConv.id);
        } catch (Throwable ignored) {}
    }

    @Override
    protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if (req == REQ_VOICE) {
            handleVoiceResult(res, data);
            return;
        }
        if (req == 1002) {
            final File src = pendingPdfExport;
            pendingPdfExport = null;
            if (res != RESULT_OK || data == null || data.getData() == null || src == null) {
                if (src != null) try { src.delete(); } catch (Throwable ignored) {}
                return;
            }
            final Uri destination = data.getData();
            new Thread(() -> {
                boolean saved = false;
                try (java.io.InputStream in = new java.io.FileInputStream(src);
                     java.io.OutputStream out = getContentResolver().openOutputStream(destination, "w")) {
                    if (out != null) {
                        byte[] buffer = new byte[32 * 1024];
                        int n;
                        while ((n = in.read(buffer)) != -1) out.write(buffer, 0, n);
                        out.flush();
                        saved = true;
                    }
                } catch (Throwable t) { logError("savePdf: " + t); }
                finally { try { src.delete(); } catch (Throwable ignored) {} }
                final boolean result = saved;
                ui.post(() -> toast(result ? "✅ تم حفظ المحادثة كـ PDF" : "تعذر حفظ ملف PDF"));
            }, "conversation-pdf-save").start();
            return;
        }
        if (req == 1003 && res == RESULT_OK && data != null && data.getData() != null) {
            try {
                Attachment a = new Attachment();
                a.uri = data.getData();
                a.name = data.getStringExtra("name");
                if (a.name == null || a.name.isEmpty()) a.name = queryName(a.uri);
                a.mime = data.getStringExtra("mime");
                if (a.mime == null || a.mime.isEmpty()) a.mime = getContentResolver().getType(a.uri);
                if (a.mime == null) a.mime = "application/octet-stream";
                attachments.add(a);
                renderAttachRow();
            } catch (Throwable t) { logError("archive-result: " + t); }
            return;
        }
        if (req != 1001 || res != RESULT_OK || data == null) return;
        try {
            List<Uri> uris = new ArrayList<>();
            if (data.getClipData() != null) {
                for (int i = 0; i < data.getClipData().getItemCount(); i++)
                    uris.add(data.getClipData().getItemAt(i).getUri());
            } else if (data.getData() != null) {
                uris.add(data.getData());
            }
            for (Uri u : uris) {
                Attachment a = new Attachment();
                a.uri = u;
                a.name = queryName(u);
                a.mime = getContentResolver().getType(u);
                if (a.mime == null) a.mime = "application/octet-stream";
                attachments.add(a);
            }
            renderAttachRow();
        } catch (Throwable t) { logError("onActivityResult: " + t); }
    }

    private String queryName(Uri u) {
        String n = null;
        try {
            android.database.Cursor c = getContentResolver().query(u, null, null, null, null);
            if (c != null) {
                if (c.moveToFirst()) {
                    int idx = c.getColumnIndex(android.provider.OpenableColumns.DISPLAY_NAME);
                    if (idx >= 0) n = c.getString(idx);
                    int szIdx = c.getColumnIndex(android.provider.OpenableColumns.SIZE);
                    if (szIdx >= 0) {
                        for (Attachment a : attachments) if (u.equals(a.uri)) a.size = c.getLong(szIdx);
                    }
                }
                c.close();
            }
        } catch (Exception ignored) {}
        return n == null || n.isEmpty() ? "file" : n;
    }

    private byte[] readBytes(Uri u) {
        try {
            java.io.InputStream in = getContentResolver().openInputStream(u);
            if (in == null) return null;
            java.io.ByteArrayOutputStream bo = new java.io.ByteArrayOutputStream();
            byte[] buf = new byte[16384];
            int n;
            while ((n = in.read(buf)) > 0) bo.write(buf, 0, n);
            in.close();
            return bo.toByteArray();
        } catch (Exception e) {
            return null;
        }
    }

    /** زر الملفات: بيتلوّن بلون النيون لما يكون فيه مرفقات جاهزة للإرسال. */
    private void updateAttachButton() {
        if (btnAttach == null) return;
        try {
            boolean has = !attachments.isEmpty();
            btnAttach.setSelected(has);
            btnAttach.setColorFilter(has ? cNeon() : cMuted2(),
                    android.graphics.PorterDuff.Mode.SRC_IN);
            btnAttach.setAlpha(has ? 1f : 0.92f);
        } catch (Throwable ignored) { }
    }

    private void renderAttachRow() {
        if (attachRow == null) return;
        attachRow.removeAllViews();
        updateAttachButton();
        if (attachments.isEmpty()) {
            if (attachScroll != null) attachScroll.setVisibility(View.GONE);
            updateSendIcon();
            return;
        }
        if (attachScroll != null) attachScroll.setVisibility(View.VISIBLE);
        for (Attachment a : attachments) {
            LinearLayout cl = new LinearLayout(this);
            cl.setOrientation(LinearLayout.HORIZONTAL);
            cl.setGravity(android.view.Gravity.CENTER_VERTICAL);
            cl.setBackgroundResource(R.drawable.bg_chip);
            cl.setPadding(16, 11, 11, 11);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            lp.setMargins(0, 0, 8, 0);
            cl.setLayoutParams(lp);

            TextView tv = new TextView(this);
            tv.setText("📎 " + clip(a.name, 18));
            tv.setTextSize(11.5f);
            tv.setTextColor(cMuted());
            cl.addView(tv);

            TextView x = new TextView(this);
            x.setText("  ✕");
            x.setTextSize(13f);
            x.setPadding(8, 0, 4, 0);
            x.setTextColor(themeColor("cDanger", Color.parseColor("#EF4444")));
            x.setOnClickListener(v -> { attachments.remove(a); renderAttachRow(); });
            cl.addView(x);

            attachRow.addView(cl);
        }
        updateSendIcon();
    }

    /* ===================================================================
       شاشة الملفات
       =================================================================== */

    private void showFiles() {
        stashDraft();
        view = "files";
        currentConv = null;
        if (composer != null) composer.setVisibility(View.GONE);
        if (quickBar != null) quickBar.setVisibility(View.GONE);
        setTab("files");
        setTabBarVisible(true);
        setBar("📦 الملفات", "كل الملفات اللي وصلتك", false);
        setStatus(null);
        swapPage(R.layout.page_files);
        pageFiles = content == null || content.getChildCount() == 0 ? null : content.getChildAt(0);

        LinearLayout host = vv(pageFiles, R.id.filesHost);
        View emptyV = vv(pageFiles, R.id.filesEmpty);
        safeClick(vv(pageFiles, R.id.filesCta), this::newChat);
        if (host == null) return;
        host.removeAllViews();

        // ===== مصدر الملفات الحقيقي: /mode/api/files/list لكل محادثة =====
        final List<String> localNames = new ArrayList<>();
        for (Api.Conv c : convs) {
            if (c.files == null) continue;
            for (String fn : c.files) {
                if (fn != null && !fn.isEmpty() && !localNames.contains(fn)) localNames.add(fn);
            }
        }
        if (api != null && api.loggedIn() && !convs.isEmpty()) {
            setStatus("بنجيب الملفات من السيرفر…");
            // بنجيب من أحدث 25 محادثة بس (تلميح lightest)
            List<Api.Conv> sorted = new ArrayList<>(convs);
            try {
                java.util.Collections.sort(sorted, new java.util.Comparator<Api.Conv>() {
                        @Override public int compare(Api.Conv a, Api.Conv b) {
                        return Long.compare(b.updated, a.updated);
                    }
                });
            } catch (Throwable ignored) {}
            final List<Api.Conv> recent = (sorted.size() > 25)
                    ? new ArrayList<>(sorted.subList(0, 25)) : sorted;
            new Thread(() -> {
                final List<Api.FileInfo> found = new ArrayList<>();
                for (Api.Conv c : new ArrayList<>(recent)) {
                    try {
                        for (Api.FileInfo f : api.fileInfos(c.id)) {
                            boolean dup = false;
                            for (Api.FileInfo o : found) {
                                if (o.name.equals(f.name) && o.cid.equals(f.cid)) { dup = true; break; }
                            }
                            if (!dup) found.add(f);
                        }
                    } catch (Throwable ignored) {}
                }
                // ترتيب: الاسم الأول (أبجدى) — «مرتّب»
                try {
                    java.util.Collections.sort(found, new java.util.Comparator<Api.FileInfo>() {
                        @Override public int compare(Api.FileInfo a, Api.FileInfo b) {
                            return a.name.compareToIgnoreCase(b.name);
                        }
                    });
                } catch (Throwable ignored) {}
                ui.post(() -> {
                    setStatus(null);
                    if (!"files".equals(view)) return;
                    renderFiles(host, emptyV, found, localNames);
                });
            }).start();
            return;
        }
        renderFiles(host, emptyV, new ArrayList<>(), localNames);
    }

    /** يرسم قائمة الملفات — من السيرفر + الأسماء المحلية. */
    private void renderFiles(LinearLayout host, View emptyV,
                             List<Api.FileInfo> files, List<String> localNames) {
        if (host == null) return;
        host.removeAllViews();
        List<Api.FileInfo> list = (files == null) ? new ArrayList<Api.FileInfo>() : files;
        if (list.isEmpty()) {
            if (emptyV != null) {
                emptyV.setVisibility(View.VISIBLE);
                boolean cachedNames = localNames != null && !localNames.isEmpty();
                setTxt(vv(emptyV, R.id.filesEmptyTitle), cachedNames
                        ? "لا توجد ملفات قابلة للتنزيل حاليًا" : "مفيش ملفات لسه");
                setTxt(vv(emptyV, R.id.filesEmptyDesc), cachedNames
                        ? "يوجد " + localNames.size() + " اسم ملف محفوظ في سجل المحادثات، لكن روابط الملفات غير متاحة من السيرفر الآن. جرّب تحديث المحادثات أو تحقق من اتصالك."
                        : "أول ما الوكيل يبني تطبيق ويبعت APK أو أرشيف سورس، هتلاقيه هنا جاهز للتحميل.");
            }
            return;
        }
        if (emptyV != null) emptyV.setVisibility(View.GONE);
        for (final Api.FileInfo f : list) {
            final View card = LayoutInflater.from(this).inflate(R.layout.item_file, host, false);
            TextView icon = vv(card, R.id.fiIcon);
            TextView name = vv(card, R.id.fiName);
            TextView sub = vv(card, R.id.fiSub);
            ImageView dl = vv(card, R.id.fiDownload);
            TextView more = vv(card, R.id.fiAction);

            setTxt(name, f.name);
            setTxt(icon, fileIcon(f.name));
            String convTitle = "";
            for (Api.Conv c : convs) {
                if (c.id.equals(f.cid)) { convTitle = c.title; break; }
            }
            String subTxt = clip((convTitle == null || convTitle.isEmpty()) ? "محادثة" : convTitle, 24);
            if (f.size > 0) subTxt = subTxt + " · " + human(f.size);
            setTxt(sub, subTxt);

            card.setOnClickListener(x -> fetchFile(card, f.cid, f.aid, f.name, "open"));
            if (dl != null) dl.setOnClickListener(x -> fetchFile(card, f.cid, f.aid, f.name, "download"));
            if (more != null) more.setOnClickListener(v -> fileMenu(card, f.cid, f.aid, f.name));
            host.addView(card);
        }
    }

    private static String fileIcon(String n) {
        String l = n.toLowerCase();
        if (l.endsWith(".apk")) return "📱";
        if (l.endsWith(".aab")) return "📦";
        if (l.matches(".*\\.(zip|rar|7z|tar|gz|tgz)$")) return "🗜";
        if (l.matches(".*\\.(png|jpg|jpeg|webp|gif|bmp)$")) return "🖼";
        if (l.endsWith(".pdf")) return "📕";
        if (l.matches(".*\\.(docx?|rtf|odt)$")) return "📄";
        if (l.matches(".*\\.(xlsx?|csv|ods)$")) return "📊";
        if (l.matches(".*\\.(pptx?|odp)$")) return "📽";
        if (l.matches(".*\\.(mp3|wav|ogg|m4a)$")) return "🎵";
        if (l.matches(".*\\.(mp4|mkv|avi|mov)$")) return "🎬";
        if (l.matches(".*\\.(html|htm|xhtml)$")) return "🌐";
        if (l.matches(".*\\.(java|py|js|kt|xml|json|css|cpp|c|h)$")) return "⌨️";
        if (l.endsWith(".txt") || l.endsWith(".md")) return "📝";
        return "📄";
    }

    /* ===================================================================
       الإعدادات
       =================================================================== */

    private void showSettings() {
        stashDraft();
        view = "settings";
        currentConv = null;
        if (composer != null) composer.setVisibility(View.GONE);
        if (quickBar != null) quickBar.setVisibility(View.GONE);
        setTab("settings");
        setTabBarVisible(true);
        setBar("⚙️ الإعدادات", "النسخة " + versionName(), false);
        setStatus(null);
        swapPage(R.layout.page_settings);
        pageSettings = content == null || content.getChildCount() == 0 ? null : content.getChildAt(0);
        if (pageSettings == null) return;

        setTxt(vv(pageSettings, R.id.setEmail),
                (api == null || api.email().isEmpty()) ? "حساب تلقائي" : api.email());
        setTxt(vv(pageSettings, R.id.setStatus),
                api != null && api.loggedIn() ? "متصل بالسيرفر ✓" : "مش مسجل دخول");
        setTxt(vv(pageSettings, R.id.setDevice),
                "بصمة الجهاز: " + (api == null ? "—" : api.deviceId()));
        setTxt(vv(pageSettings, R.id.setVersion), "Mode Agent " + versionName() + " · Native UI");

        EditText srv = vv(pageSettings, R.id.setServer);
        EditText pass = vv(pageSettings, R.id.setPass);
        if (srv != null) srv.setText(api == null ? "" : api.server());
        if (pass != null) pass.setText(api == null ? "" : api.password());

        TextView bSave = vv(pageSettings, R.id.btnSave);
        safeClick(bSave, () -> {
            if (srv != null) api.setServer(srv.getText().toString());
            String pw = pass == null ? "" : pass.getText().toString().trim();
            if (!pw.isEmpty() && !pw.equals(api.password())) doLogin(pw);
        });

        /* -------- مجموعة المحادثات -------- */
        LinearLayout convGroup = vv(pageSettings, R.id.setConvsGroup);
        if (convGroup != null) {
            convGroup.removeAllViews();
            convGroup.addView(settingRow("🧠", "تذكّر سياق المحادثة السابقة",
                    "مقفول افتراضيًا؛ عند تفعيله ينقل مقتطفًا نصيًا محدودًا لأول رسالة في المحادثة الجديدة",
                    prefs.getBoolean("rememberPreviousConversation", false) ? "مفعّل" : "مقفول",
                    true, () -> {
                        boolean enabled = !prefs.getBoolean("rememberPreviousConversation", false);
                        prefs.edit().putBoolean("rememberPreviousConversation", enabled).apply();
                        if (!enabled) clearPendingPreviousContexts();
                        showSettings();
                    }));
            convGroup.addView(dividerRow());
            convGroup.addView(settingRow("☁️", "مزامنة المحادثات", "جيب كل محادثاتك من السيرفر",
                    null, true, () -> syncConversations(true) ));
            convGroup.addView(dividerRow());
            convGroup.addView(settingRow("♻️", "استرجاع المحادثات المحذوفة", "اللي حذفته ولسه على السيرفر",
                    null, true, () -> {
                        prefs.edit().putString("deleted", "[]").apply();
                        syncConversations(true);
                    }));
            convGroup.addView(dividerRow());
            convGroup.addView(settingRow("📱", "استعادة تلقائية من الجهاز", "بترجّع الحساب والباسورد",
                    null, true, this::doRestoreDevice));
            convGroup.addView(dividerRow());
            convGroup.addView(settingRow("🔄", "استعادة بالباسورد", "لو الجهاز اتغير",
                    null, true, () -> {
                        String pw = pass == null ? "" : pass.getText().toString().trim();
                        if (pw.isEmpty()) { toast("اكتب الباسورد فوق الأول"); return; }
                        doRestoreEmail(pw);
                    }));
            convGroup.addView(dividerRow());
            convGroup.addView(settingRow("✨", "حساب جديد", "اعمل حساب بالإيميل أو بحساب جوجل",
                    null, true, this::showAccountSheet));
            convGroup.addView(dividerRow());
            convGroup.addView(settingRow("🚪", "تسجيل خروج", "هيتمسح من الجهاز (السيرفر لسه فيه)",
                    null, true, () -> {
                        api.logout();
                        convs.clear();
                        saveConvs();
                        showGate(null);
                    }));
        }

        /* -------- مجموعة المظهر -------- */
        LinearLayout lookGroup = vv(pageSettings, R.id.setLookGroup);
        if (lookGroup != null) {
            lookGroup.removeAllViews();
            // ===== اسم الثيم الفعلي (كان كل الثيمات بتظهر «Midnight») =====
            String tLabel = currentThemeLabel();
            lookGroup.addView(settingRow("🎨", "الثيم", tLabel, null, true, this::pickTheme));
            lookGroup.addView(dividerRow());
            lookGroup.addView(settingRow("💡", "إبقاء الشاشة مفتوحة",
                    prefs.getBoolean("awake", false) ? "مفعّل" : "مقفول", null, true, () -> {
                        boolean on = !prefs.getBoolean("awake", false);
                        prefs.edit().putBoolean("awake", on).apply();
                        if (on) getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
                        else getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
                        showSettings();
                    }));
            lookGroup.addView(dividerRow());
            lookGroup.addView(settingRow("🌍", "لغة التطبيق", Tr.NAMES[indexOfLang()],
                    null, true, this::pickLanguage));
            lookGroup.addView(dividerRow());
            lookGroup.addView(settingRow("⬇", "النزول التلقائي لآخر رسالة",
                    prefs.getBoolean("autoscroll", true) ? "مفعّل" : "مقفول", null, true, () -> {
                        prefs.edit().putBoolean("autoscroll", !prefs.getBoolean("autoscroll", true)).apply();
                        showSettings();
                    }));
            lookGroup.addView(dividerRow());
            lookGroup.addView(settingRow("🔔", "إشعار عند نهاية الرد",
                    prefs.getBoolean("notify", true) ? "مفعّل" : "مقفول", null, true, () -> {
                        prefs.edit().putBoolean("notify", !prefs.getBoolean("notify", true)).apply();
                        showSettings();
                    }));
            lookGroup.addView(dividerRow());
            lookGroup.addView(settingRow("🛠", "استمر في الخلفية",
                    "خلّي الشغل على السيرفر يكمّل حتى لو خرجت من التطبيق",
                    prefs.getBoolean("keepServerAlive", true) ? "مفعّل" : "مقفول", null, true, () -> {
                        prefs.edit().putBoolean("keepServerAlive",
                                !prefs.getBoolean("keepServerAlive", true)).apply();
                        showSettings();
                    }));
        }

        /* -------- مجموعة الأدوات -------- */
        LinearLayout toolsGroup = vv(pageSettings, R.id.setToolsGroup);
        if (toolsGroup != null) {
            toolsGroup.removeAllViews();
            toolsGroup.addView(settingRow("🧭", "المرشد",
                    "اضغط لفتح المحادثة وجاهز بـ /مرشد — اكتب طلبك وهو يحوّله لتعليمات تنفيذية للوكيل",
                    "افتح", null, true, () -> {
                        if (currentConv == null) { pendingQuick = "/مرشد "; newChat(); }
                        else {
                            openChat(currentConv);
                            if (input != null) {
                                input.setText("/مرشد ");
                                input.setSelection(input.getText().length());
                                input.requestFocus();
                            }
                        }
                    }));
            toolsGroup.addView(dividerRow());
            toolsGroup.addView(settingRow("📊", "حالة المشروع",
                    "نسخة التطبيق · السيرفر · المحادثات · الملفات · الأخطاء — كله في شاشة واحدة",
                    null, true, this::showProjectStatus));
            toolsGroup.addView(dividerRow());
            toolsGroup.addView(settingRow("🩺", "تشخيص الاتصال",
                    "شوف فين المشكلة بالظبط: السيرفر · الدخول · حجم البرومبت · آخر خطأ",
                    null, true, this::showDiagnostics));
            toolsGroup.addView(dividerRow());
            toolsGroup.addView(settingRow("🐞", "سجل الأخطاء", "اعرض آخر 40 خطأ لو حصل مشكلة",
                    null, true, this::showErrors));
            toolsGroup.addView(dividerRow());
            toolsGroup.addView(settingRow("📋", "نسخ بصمة الجهاز", null,
                    null, true, () -> copyText(api.deviceId())));
            toolsGroup.addView(dividerRow());
            toolsGroup.addView(settingRow("ℹ️", "عن التطبيق",
                    "Mode Agent " + versionName() + " · Native", null, true, () -> {
                        showSheet("ℹ️", "Mode Agent " + versionName(),
                                "واجهة أندرويد أصلية 100% — بدون WebView.",
                                "Java + XML Views · بدون أي مكتبة خارجية.\n"
                                        + "السيرفر: " + api.server() + "\n\n"
                                        + "محفوظ في حسابك: محادثات · ملفات · مرفقات · "
                                        + "APKs · تكاملات · استعادة الحساب · مزامنة.",
                                "تمام", null);
                    }));
        }

        /* -------- مجموعة التكاملات -------- */
        LinearLayout intGroup = vv(pageSettings, R.id.setIntegrationsGroup);
        if (intGroup != null) {
            intGroup.removeAllViews();
            intGroup.addView(settingRow("🔗", "التكاملات", "اربط حساباتك للوكيل (GitHub · Google · …)",
                    null, false, null));
            intGroup.addView(dividerRow());
            loadIntegrationRows(intGroup);
        }
    }

    private int indexOfLang() {
        String cur = prefs.getString("lang", "system");
        for (int i = 0; i < Tr.CODES.length; i++) if (Tr.CODES[i].equals(cur)) return i;
        return 0;
    }

    private void pickLanguage() {
        final String[] names = Tr.NAMES;
        int cur = indexOfLang();
        List<String> items = new ArrayList<>();
        List<Runnable> acts = new ArrayList<>();
        for (int i = 0; i < names.length; i++) {
            final int idx = i;
            items.add((i == cur ? "●  " : "○  ") + names[i]);
            acts.add(() -> {
                Tr.setLang(this, Tr.CODES[idx]);
                toast("Language: " + Tr.NAMES[idx]);
                recreate();
            });
        }
        showList("🌍", "لغة التطبيق / App language", null, items, acts);
    }

    private View settingRow(String icon, CharSequence label, String desc,
                            String value, boolean chev, Runnable action) {
        return settingRow(icon, null, label, desc, value, chev, action);
    }

    /** صف إعداد — وممكن يكون عنده أيقونة صورة حقيقية (iconUrl من السيرفر). */
    private View settingRow(String icon, String iconUrl, CharSequence label, String desc,
                            String value, boolean chev, Runnable action) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(android.view.Gravity.CENTER_VERTICAL);
        row.setMinimumHeight(dp(52));
        row.setBackgroundResource(R.drawable.bg_row);
        row.setPadding(dp(14), dp(11), dp(14), dp(11));
        row.setClickable(true);

        // ===== الأيقونة: صورة حقيقية (iconUrl) أو إيموجي =====
        FrameLayout iconBox = new FrameLayout(this);
        LinearLayout.LayoutParams ibp = new LinearLayout.LayoutParams(dp(28), dp(28));
        ibp.rightMargin = dp(4);
        iconBox.setLayoutParams(ibp);

        final TextView ic = new TextView(this);
        ic.setText(icon);
        ic.setTextSize(15);
        ic.setGravity(android.view.Gravity.CENTER);
        FrameLayout.LayoutParams fp = new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT);
        ic.setLayoutParams(fp);
        iconBox.addView(ic);

        if (iconUrl != null && !iconUrl.trim().isEmpty()) {
            final ImageView iv = new ImageView(this);
            iv.setScaleType(ImageView.ScaleType.FIT_CENTER);
            iv.setContentDescription("");
            iv.setPadding(dp(1), dp(1), dp(1), dp(1));
            iv.setLayoutParams(fp);
            iconBox.addView(iv);
            final String u = iconUrl.trim();
            Img.load(iv, u, 192, new Img.Callback() {
                @Override public void onLoaded(android.graphics.Bitmap b) {
                    if (ic != null) ic.setVisibility(View.GONE);
                }
                @Override public void onFailed() {
                    iv.setVisibility(View.GONE);
                    if (ic != null) ic.setVisibility(View.VISIBLE);
                }
            });
        }
        row.addView(iconBox);

        LinearLayout textCol = new LinearLayout(this);
        textCol.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        tlp.leftMargin = dp(10);
        textCol.setLayoutParams(tlp);

        TextView lb = new TextView(this);
        lb.setText(label);
        lb.setTextColor(cText());
        lb.setTextSize(13.5f);
        textCol.addView(lb);

        if (desc != null && !desc.isEmpty()) {
            TextView ds = new TextView(this);
            ds.setText(desc);
            ds.setTextColor(cMuted2());
            ds.setTextSize(10.5f);
            LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            dlp.topMargin = dp(2);
            ds.setLayoutParams(dlp);
            textCol.addView(ds);
        }
        row.addView(textCol);

        if (value != null) {
            TextView vvT = new TextView(this);
            vvT.setText(value);
            vvT.setTextColor(cMuted2());
            vvT.setTextSize(11.5f);
            row.addView(vvT);
        }

        if (chev) {
            ImageView ch = new ImageView(this);
            ch.setImageResource(R.drawable.ic_back);
            ch.setRotation(180);
            ch.setColorFilter(cMuted2());
            LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(dp(15), dp(15));
            clp.leftMargin = dp(6);
            ch.setLayoutParams(clp);
            row.addView(ch);
        }

        row.setOnClickListener(v -> {
            try { if (action != null) action.run(); }
            catch (Throwable t) { logError("row: " + t); toast("⚠ " + t); }
        });
        return row;
    }

    private View dividerRow() {
        View d = new View(this);
        d.setBackgroundColor(cLine());
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(1));
        lp.leftMargin = dp(14);
        d.setLayoutParams(lp);
        return d;
    }

    private int dp(int n) {
        return Math.round(n * getResources().getDisplayMetrics().density);
    }

    private void showErrors() {
        final String log = readErrors();
        TextView tv = new TextView(this);
        tv.setText(log);
        tv.setTextSize(10.5f);
        tv.setTypeface(android.graphics.Typeface.MONOSPACE);
        tv.setTextIsSelectable(true);
        tv.setPadding(dp(14), dp(12), dp(14), dp(12));
        tv.setTextColor(cMuted());
        try { tv.setBackgroundResource(R.drawable.bg_input_field); } catch (Throwable ignored) {}
        ScrollView sv = new ScrollView(this);
        sv.addView(tv);
        showSheetNeutralDanger("🐞", "سجل الأخطاء",
                "آخر 40 خطأ اتسجلت — لو في مشكلة بتفتحها تقدر تنسخها وتبعتها.",
                null, sv, "📋 نسخ", () -> copyText(log), "🗑 مسح السجل", () -> {
                    try { new java.io.File(getFilesDir(), "errors.log").delete(); } catch (Throwable ignored) {}
                });
    }

    /** اسم اللغة من كودها (من جدول Tr). */
    private String langLabel(String code) {
        try {
            for (int i = 0; i < Tr.CODES.length; i++) {
                if (Tr.CODES[i].equals(code)) return Tr.NAMES[i];
            }
        } catch (Throwable ignored) { }
        return code == null ? "—" : code;
    }

    /** رقم الإصدار (versionCode) — متوافق مع كل الإصدارات. */
    private int versionCodeInt() {
        try {
            android.content.pm.PackageInfo pi = getPackageManager().getPackageInfo(getPackageName(), 0);
            if (android.os.Build.VERSION.SDK_INT >= 28) return (int) pi.getLongVersionCode();
            return pi.versionCode;
        } catch (Throwable t) {
            return 0;
        }
    }

    private String versionName() {
        try {
            return getPackageManager().getPackageInfo(getPackageName(), 0).versionName;
        } catch (Exception e) { return "?"; }
    }

    /* ===================================================================
       القوائم
       =================================================================== */

    private void openMenu() {
        List<String> items = new ArrayList<>();
        final List<Runnable> actions = new ArrayList<>();

        if (!"home".equals(view)) { items.add("🏠 المحادثات"); actions.add(this::showHome); }
        if (!"files".equals(view)) { items.add("📦 الملفات"); actions.add(this::showFiles); }
        if (!"settings".equals(view)) { items.add("⚙️ الإعدادات"); actions.add(this::showSettings); }
        items.add("➕ محادثة جديدة"); actions.add(this::newChat);
        items.add("☁️ مزامنة الآن"); actions.add(() -> syncConversations(true));
        items.add("📱 استعادة من الجهاز"); actions.add(this::doRestoreDevice);
        items.add("🚪 خروج"); actions.add(this::exitApp);

        showList("🧭", "Mode Agent", null, items, actions);
    }

    private void exitApp() {
        if (Build.VERSION.SDK_INT >= 21) finishAndRemoveTask();
        else finish();
    }

    /* ===================================================================
       تخزين محلي
       =================================================================== */

    private void saveConvs() {
        final java.util.List<Api.Conv> snap = new ArrayList<>(convs);
        ioExec.execute(() -> saveConvsNow(snap));
    }

    private void saveConvsNow(java.util.List<Api.Conv> list) {
        try {
            JSONArray arr = new JSONArray();
            for (Api.Conv c : list) {
                JSONObject o = new JSONObject();
                o.put("id", c.id);
                o.put("title", c.title);
                o.put("snippet", c.snippet);
                o.put("created", c.created);
                o.put("updated", c.updated);
                o.put("pinned", c.pinned);
                o.put("msgCount", c.msgCount);
                JSONArray fl = new JSONArray();
                if (c.files != null) for (String f : c.files) fl.put(f);
                o.put("files", fl);
                arr.put(o);
            }
            prefs.edit().putString("convs", arr.toString()).apply();
        } catch (Exception ignored) {}
    }

    private void loadConvs() {
        convs.clear();
        try {
            String s = prefs.getString("convs", "");
            if (s == null || s.isEmpty()) return;
            JSONArray arr = new JSONArray(s);
            List<String> del = deletedIds();
            for (int i = 0; i < arr.length(); i++) {
                JSONObject o = arr.optJSONObject(i);
                if (o == null) continue;
                Api.Conv c = new Api.Conv();
                c.id = o.optString("id");
                if (c.id.isEmpty() || del.contains(c.id)) continue;
                c.title = o.optString("title");
                c.snippet = o.optString("snippet");
                c.created = o.optLong("created");
                c.updated = o.optLong("updated");
                c.pinned = o.optBoolean("pinned");
                c.msgCount = o.optInt("msgCount");
                JSONArray fl = o.optJSONArray("files");
                if (fl != null) for (int j = 0; j < fl.length(); j++) c.files.add(fl.optString(j));
                convs.add(c);
            }
        } catch (Exception ignored) {}
    }

    private List<String> deletedIds() {
        List<String> out = new ArrayList<>();
        try {
            JSONArray a = new JSONArray(prefs.getString("deleted", "[]"));
            for (int i = 0; i < a.length(); i++) out.add(a.optString(i));
        } catch (Exception ignored) {}
        return out;
    }

    private void markDeleted(String id) {
        List<String> l = deletedIds();
        if (!l.contains(id)) l.add(id);
        try {
            JSONArray a = new JSONArray();
            for (int i = Math.max(0, l.size() - 500); i < l.size(); i++) a.put(l.get(i));
            prefs.edit().putString("deleted", a.toString()).apply();
        } catch (Exception ignored) {}
    }

    /* ===================================================================
       أدوات
       =================================================================== */

    static String clip(String s, int n) {
        if (s == null) return "";
        return s.length() > n ? s.substring(0, n) + "…" : s;
    }

    private void copyText(String s) {
        try {
            android.content.ClipboardManager cm =
                    (android.content.ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
            cm.setPrimaryClip(android.content.ClipData.newPlainText("mode", s));
        } catch (Throwable t) { logError("copy: " + t); }
    }

    /** رابط عميق يرجعنا من صفحة تفويض التكامل. */
    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        try { setIntent(intent); } catch (Throwable ignored) {}
        try {
            android.net.Uri d = intent == null ? null : intent.getData();
            if (d != null) handleConnectCallback(d);
        } catch (Throwable t) { logError("newIntent: " + t); }
    }

    @Override
    public void onBackPressed() {
        if ("chat".equals(view)) {
            // رجوع لنفس الشاشة اللي جينا منها (مش دايمًا الرئيسية)
            if ("files".equals(chatReturn)) showFiles();
            else if ("settings".equals(chatReturn)) showSettings();
            else showHome();
        } else if ("settings".equals(view) || "files".equals(view)) {
            showHome();
        } else if (!"gate".equals(view)) {
            moveTaskToBack(true);
        } else super.onBackPressed();
    }

    /* ===================================================================
       Adapters
       =================================================================== */

    class ConvAdapter extends BaseAdapter {
        List<Api.Conv> data = new ArrayList<>();
        /**
         * صفوف القائمة: يا Api.Conv (محادثة) يا String (عنوان قسم).
         * كان كل المحادثات في قائمة واحدة والمثبّتة متلخبطة فوق —
         * دلوقتي قسم واضح للمثبّتة وقسم للمحادثات.
         */
        final List<Object> rows = new ArrayList<>();

        void setData(List<Api.Conv> l) {
            data = (l == null) ? new ArrayList<Api.Conv>() : l;
            rows.clear();
            int pinned = 0;
            for (Api.Conv c : data) if (c.pinned) pinned++;
            if (pinned > 0) {
                rows.add("📌  المثبتة");
                for (Api.Conv c : data) if (c.pinned) rows.add(c);
            }
            if (data.size() > pinned) {
                rows.add("🕘  المحادثات");
                for (Api.Conv c : data) if (!c.pinned) rows.add(c);
            }
            notifyDataSetChanged();
        }

        public int getCount() { return rows.size(); }
        public Object getItem(int p) { return (p >= 0 && p < rows.size()) ? rows.get(p) : null; }
        public long getItemId(int p) { return p; }
        public int getViewTypeCount() { return 2; }
        public int getItemViewType(int p) {
            Object o = getItem(p);
            return (o instanceof Api.Conv) ? 0 : 1;
        }

        /** عنوان قسم (المثبّتة · المحادثات). */
        private View headerView(String title, View cv) {
            TextView tv;
            if (cv instanceof TextView) {
                tv = (TextView) cv;
            } else {
                tv = new TextView(MainActivity.this);
                tv.setTextSize(11.5f);
                tv.setTextColor(cMuted2());
                tv.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
                tv.setPadding(dp(6), dp(10), dp(6), dp(2));
                tv.setGravity(android.view.Gravity.START);
                tv.setLayoutParams(new android.widget.AbsListView.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT));
            }
            tv.setText(title);
            return tv;
        }

        public View getView(int pos, View cv, ViewGroup parent) {
            Object item = getItem(pos);
            if (!(item instanceof Api.Conv)) return headerView(item == null ? "" : item.toString(), cv);
            if (cv == null)
                cv = LayoutInflater.from(MainActivity.this).inflate(R.layout.item_conv, parent, false);
            Api.Conv c = (Api.Conv) item;
            if (c == null) return cv;
            try {

            cv.setBackgroundResource(c.pinned ? R.drawable.bg_card_pinned : R.drawable.bg_card);

            TextView title = vv(cv, R.id.cvTitle);
            if (title != null)
                title.setText(c.title == null || c.title.isEmpty() ? "محادثة جديدة" : c.title);

            TextView sn = vv(cv, R.id.cvSnippet);
            String snip = c.snippet == null ? "" : c.snippet;
            if (sn != null)
                sn.setText(snip.isEmpty()
                        ? (c.msgCount > 0 ? "محفوظة في حسابك — اضغط للفتح" : "محادثة فاضية — اضغط للفتح")
                        : snip);

            TextView time = vv(cv, R.id.cvTime);
            if (time != null) time.setText(when(c.updated));

            TextView cnt = vv(cv, R.id.cvCount);
            if (cnt != null) {
                if (c.msgCount > 0) {
                    cnt.setVisibility(View.VISIBLE);
                    cnt.setText(c.msgCount + " رسالة");
                } else cnt.setVisibility(View.GONE);
            }

            TextView pin = vv(cv, R.id.cvPin);
            if (pin != null) pin.setVisibility(c.pinned ? View.VISIBLE : View.GONE);

            // شريط التمييز جنب الكارت — واضح إن المحادثة مثبّتة
            View accent = vv(cv, R.id.cvAccent);
            if (accent != null) accent.setVisibility(c.pinned ? View.VISIBLE : View.GONE);

            // شارة عدد الملفات (APK/سورس) عشان تبان من غير فتح المحادثة
            TextView files = vv(cv, R.id.cvFiles);
            if (files != null) {
                int n = (c.files == null) ? 0 : c.files.size();
                if (n > 0) {
                    files.setVisibility(View.VISIBLE);
                    files.setText("📦 " + n);
                } else files.setVisibility(View.GONE);
            }

            TextView avatar = vv(cv, R.id.cvAvatar);
            if (avatar != null) {
                boolean hasApk = false;
                if (c.files != null) for (String f : c.files)
                    if (f.toLowerCase().endsWith(".apk")) { hasApk = true; break; }
                // أيقونة حيّة: تدرّج بلون ثابت لكل محادثة + أول حرف من عنوانها
                String tt = (c.title == null || c.title.trim().isEmpty()) ? "" : c.title.trim();
                String initial = tt.isEmpty() ? (hasApk ? "📱" : "✦")
                        : tt.substring(0, 1).toUpperCase();
                avatar.setText(initial);
                int n1 = themeColor("cNeon", 0xFF7C4DFF);
                int n2 = themeColor("cNeon2", 0xFFFF3D81);
                int mix = blendColors(n1, n2, (Math.abs(c.id == null ? 0 : c.id.hashCode()) % 100) / 100f);
                android.graphics.drawable.GradientDrawable gd =
                        new android.graphics.drawable.GradientDrawable(
                                android.graphics.drawable.GradientDrawable.Orientation.TL_BR,
                                new int[]{mix, dimColor(mix, 0.55f)});
                gd.setShape(android.graphics.drawable.GradientDrawable.OVAL);
                gd.setStroke(dp(1), themeColor("cGlassLine2", 0x55FFFFFF));
                avatar.setBackground(gd);
                avatar.setTextColor(0xFFFFFFFF);
            }

            TextView more = vv(cv, R.id.cvMore);
            if (more != null) {
                more.setOnClickListener(v -> convOptions(c));
                more.setFocusable(false);
                more.setFocusableInTouchMode(false);
            }

            ImageButton del = vv(cv, R.id.cvDelete);
            if (del != null) {
                del.setOnClickListener(v -> confirmDelete(c));
                del.setFocusable(false);
                del.setFocusableInTouchMode(false);
            }
            } catch (Throwable t) { logError("convRow: " + t); }
            return cv;
        }
    }

    /* ===================================================================
       تذكّر حالة ربط التكاملات — في كل المحادثات والإعدادات
       =================================================================== */

    /** بنحفظ حالة الربط محليًا: «conn:<appId>» = 1 مربوط / 0 مفصول. */
    private void rememberConn(String appId, boolean connected) {
        try {
            String id = resolveAppId(appId == null ? "" : appId);
            if (id == null || id.isEmpty()) return;
            prefs.edit().putString("conn:" + id, connected ? "1" : "0").apply();
        } catch (Throwable ignored) { }
    }

    /** هل التطبيق ده متذكر إنه مربوط؟ */
    private boolean isConnRemembered(String appId) {
        try {
            String id = resolveAppId(appId == null ? "" : appId);
            if (id == null || id.isEmpty()) return false;
            return "1".equals(prefs.getString("conn:" + id, ""));
        } catch (Throwable t) {
            return false;
        }
    }

    /**
     * ترتيب العرض: التفكير ثم الأدوات **فوق** رد الوكيل، والرد النهائي آخر حاجة.
     * كارت الربط/الاستفتاء بيفضل بعد الرد.
     */
    private static List<Msg> orderMessages(List<Msg> src) {
        try {
            if (src == null || src.size() < 2) return src;
            List<Msg> out = new ArrayList<>();
            boolean changed = false;
            int i = 0;
            while (i < src.size()) {
                Msg m = src.get(i);
                if (!"user".equals(m.t)) { out.add(m); i++; continue; }
                out.add(m);            // رسالة المستخدم أول الجولة
                i++;
                // ===== جولة الرد: ملفات المستخدم أولًا، ثم التفكير والأدوات، ثم الرد =====
                // هذا يمنع بطاقات الملفات من الظهور تحت التفكير أو تحت جواب الوكيل.
                List<Msg> userFiles = new ArrayList<>();
                List<Msg> agentFiles = new ArrayList<>();   // ملفات الوكيل → آخر المحادثة
                List<Msg> reasons = new ArrayList<>();
                List<Msg> tools = new ArrayList<>();
                List<Msg> answers = new ArrayList<>();
                List<Msg> rest = new ArrayList<>();
                int start = i;
                while (i < src.size() && !"user".equals(src.get(i).t)) {
                    Msg x = src.get(i);
                    String t = x.t == null ? "" : x.t;
                    // ملفاتك أنت فوق التفكير، وملفات الوكيل في آخر المحادثة
                    if ("file".equals(t)) {
                        if (x.userFile) userFiles.add(x);
                        else agentFiles.add(x);
                    }
                    else if ("reason".equals(t)) reasons.add(x);
                    else if ("tool".equals(t)) tools.add(x);
                    else if ("ai".equals(t)) answers.add(x);
                    else rest.add(x);
                    i++;
                }
                if (userFiles.isEmpty() && reasons.isEmpty() && tools.isEmpty()
                        && agentFiles.isEmpty()) {
                    for (int k = start; k < i; k++) out.add(src.get(k));
                } else {
                    changed = true;
                    out.addAll(userFiles);
                    out.addAll(reasons);   // التفكير فوق دايمًا
                    out.addAll(tools);     // بعده الأدوات
                    out.addAll(answers);   // الرد
                    out.addAll(rest);
                    out.addAll(agentFiles); // وملفات الوكيل في النهاية
                }
            }
            return changed ? out : src;
        } catch (Throwable t) {
            return src;
        }
    }

    class MsgAdapter extends BaseAdapter {
        List<Msg> data = new ArrayList<>();
        void setData(List<Msg> l) { data = orderMessages(l); notifyDataSetChanged(); }
        public int getCount() { return data.size(); }
        public Object getItem(int p) { return data.get(p); }
        public long getItemId(int p) { return p; }
        public int getViewTypeCount() { return 8; }

        public int getItemViewType(int p) {
            String t = data.get(p).t == null ? "note" : data.get(p).t;
            if ("user".equals(t)) return 0;
            if ("ai".equals(t)) return 1;
            if ("tool".equals(t)) return 2;
            if ("reason".equals(t)) return 3;
            if ("clarify".equals(t)) return 5;
            if ("file".equals(t)) return 6;
            if ("connect".equals(t)) return 7;
            return 4;
        }

        public View getView(int pos, View cv, ViewGroup parent) {
            if (pos < 0 || pos >= data.size()) return cv == null ? new View(MainActivity.this) : cv;
            Msg m = data.get(pos);
            int type = getItemViewType(pos);
            try {
            int layout;
            if (type == 0) layout = R.layout.item_msg_user;
            else if (type == 1) layout = R.layout.item_msg_ai;
            else if (type == 2) layout = R.layout.item_msg_tool;
            else if (type == 3) layout = R.layout.item_msg_reason;
            else if (type == 5) layout = R.layout.item_msg_clarify;
            else if (type == 6) layout = R.layout.item_msg_file;
            else if (type == 7) layout = R.layout.item_msg_connect;
            else layout = R.layout.item_msg_note;

            if (cv == null)
                cv = LayoutInflater.from(MainActivity.this).inflate(layout, parent, false);

            TextView role = vv(cv, R.id.msgRole);
            if (role != null) role.setText(m.guide ? "🧭 المرشد" : "✦ الوكيل");
            TextView roleUser = vv(cv, R.id.msgRoleUser);
            if (roleUser != null) roleUser.setVisibility(View.GONE);
            TextView txt = vv(cv, R.id.msgText);
            boolean emptyAi = type == 1 && (m.text == null || m.text.trim().isEmpty());
            if (txt != null) {
                // رد الوكيل بيتنسّق (عريض/كود/نقاط/عناوين) بدل ما تظهر ** و # خام
                CharSequence body = (type == 1 || type == 4)
                        ? Md.render(m.text == null ? "" : m.text)
                        : (m.text == null ? "" : m.text);
                txt.setText(body);
                txt.setVisibility(emptyAi ? View.GONE : View.VISIBLE);
                if (type == 0 || type == 1 || type == 4) bindLinks(txt, m.text);
                // فقاعات الوكيل والمستخدم: عرض محدود مش بعرض الشاشة
                if (type == 0 || type == 1) txt.setMaxWidth(bubbleMaxWidth());
            TextView qBadge = vv(cv, R.id.msgQueued);
            if (qBadge != null)
                qBadge.setVisibility(("user".equals(type) && m.queued) ? View.VISIBLE : View.GONE);
            }

            // شكل وحجم موحّد: فقاعات الوكيل والمستخدم وكروت الأدوات والتفكير
            // كلهم بنفس العرض — كانت الكروت بعرض الشاشة والفقاعات أضيق.
            View card = null;
            if (type == 0) card = vv(cv, R.id.userBubble);
            else if (type == 1) card = vv(cv, R.id.aiBubble);
            else if (type == 2) card = vv(cv, R.id.toolCard);
            else if (type == 3) card = vv(cv, R.id.reasonCard);
            else if (type == 5) card = vv(cv, R.id.clarifyCard);
            else if (type == 6) card = vv(cv, R.id.fileCard);
            else if (type == 7) card = vv(cv, R.id.connectCard);
            // كارت ملف رفعه المستخدم يبقى في جهته (شمال) زي رسايله
            if (type == 6 && m.userFile && cv instanceof LinearLayout) {
                ((LinearLayout) cv).setGravity(android.view.Gravity.LEFT);
            }
            if (card != null) {
                ViewGroup.LayoutParams lp = card.getLayoutParams();
                // فقاعة المستخدم على قد نصها (بس بحد أقصى) — كانت بعرض ثابت كبير
                int want = (type == 0) ? ViewGroup.LayoutParams.WRAP_CONTENT : bubbleMaxWidth();
                if (lp != null && lp.width != want) {
                    lp.width = want;
                    card.setLayoutParams(lp);
                }
            }

            TextView typing = vv(cv, R.id.msgTyping);
            if (typing != null)
                typing.setVisibility(emptyAi && convStreaming() ? View.VISIBLE : View.GONE);

            // فقاعة رد فاضية (لسه مفيش نص ولا مؤشر كتابة) = كارت فاضي في وسط
            // الشات بين التفكير والرد — نخفيها كلها لحد ما ييجي نص.
            View aiBubble = vv(cv, R.id.aiBubble);
            if (aiBubble != null)
                aiBubble.setVisibility((emptyAi && !convStreaming()) ? View.GONE : View.VISIBLE);

            TextView time = vv(cv, R.id.msgTime);
            if (time != null) {
                if (m.ts > 0) {
                    time.setText(clock(m.ts));
                    time.setVisibility(View.VISIBLE);
                } else time.setVisibility(View.GONE);
            }

            // ===== زر نسخ الرسالة (رد الوكيل أو رسالتك) =====
            ImageButton copy = vv(cv, R.id.msgCopy);
            if (copy != null) {
                boolean hasText = m.text != null && !m.text.trim().isEmpty();
                copy.setVisibility(hasText ? View.VISIBLE : View.GONE);
                copy.setImageResource(R.drawable.ic_copy);
                copy.setColorFilter(cMuted2(), android.graphics.PorterDuff.Mode.SRC_IN);
                copy.setOnClickListener(v -> {
                    try {
                        String ct = m.text == null ? "" : m.text;
                        if (ct.trim().isEmpty()) return;
                        copyText(ct);
                        // علامة صح لمدة ثانية بعد النسخ
                        copy.setImageResource(R.drawable.ic_check);
                        copy.setColorFilter(cNeon(), android.graphics.PorterDuff.Mode.SRC_IN);
                        ui.postDelayed(() -> {
                            try {
                                copy.setImageResource(R.drawable.ic_copy);
                                copy.setColorFilter(cMuted2(), android.graphics.PorterDuff.Mode.SRC_IN);
                            } catch (Throwable ignored) { }
                        }, 1300);
                    } catch (Throwable t) { logError("copyMsg: " + t); }
                });
            }

            if (type == 6) {
                try { bindFileCard(cv, m); } catch (Throwable t) { logError("bindFile: " + t); }
            }

            if (type == 5) {
                try { bindClarify(cv, m); } catch (Throwable t) { logError("bindClarify: " + t); }
            }

            if (type == 7) {
                try { bindConnectCard(cv, m); } catch (Throwable t) { logError("bindConnect: " + t); }
            }

            if (type == 3) {
                try { bindReason(cv, m); } catch (Throwable t) { logError("bindReason: " + t); }
            }

            if (type == 2) {
                TextView body0 = vv(cv, R.id.toolBody);
                TextView toggle = vv(cv, R.id.toolToggle);
                if (body0 != null && toggle != null) {
                    boolean longText = m.text != null && m.text.length() > 220;
                    toggle.setVisibility(longText ? View.VISIBLE : View.GONE);
                    toggle.setText(m.expanded ? "طيّ ▴" : "عرض الكل ▾");
                    body0.setMaxLines(m.expanded ? 400 : 6);
                    toggle.setOnClickListener(v -> {
                        m.expanded = !m.expanded;
                        notifyDataSetChanged();
                    });
                }
                TextView tn = vv(cv, R.id.toolName);
                if (tn != null) tn.setText(m.toolName == null ? "" : m.toolName);
                TextView st = vv(cv, R.id.toolState);
                if (st != null) {
                    st.setText(m.state == null ? "" : m.state);
                    st.setTextColor("تم".equals(m.state)
                            ? themeColor("cSuccess", Color.parseColor("#10B981"))
                            : themeColor("cWarn", Color.parseColor("#F59E0B")));
                }
                TextView body = vv(cv, R.id.toolBody);
                if (body != null) {
                    if (m.text == null || m.text.trim().isEmpty()) body.setVisibility(View.GONE);
                    else { body.setVisibility(View.VISIBLE); body.setText(m.text); }
                }
            }
            } catch (Throwable t) { logError("msgRow: " + t); }
            return cv;
        }
    }

    /* ===================================================================
       استفتاء الوكيل (clarify) — أسئلة + اختيارات قابلة للضغط
       ===================================================================
       البروتوكول:
         SSE: {"type":"data-clarify-request","data":{"requestId":"…",
                "questions":[{"id":"…","prompt":"…","inputType":"choice",
                              "choices":["…", …]}]}}
         الرد: POST /mode/api/call  {service:"chat", method:"POST",
                path:"/v1/conversations/{cid}/clarify",
                body:{requestId,action:"answer",answers:{qid:{choiceId}}}}
       السيرفر بيرجّع فورًا (fire-and-forget) والوكيل بيكمّل في الخلفية.
       =================================================================== */


    /* ===================================================================
       التكاملات (Integrations) — ربط حسابات خارجية زي GitHub
       -------------------------------------------------------------------
       كارت الربط بيظهر في الشات لما الوكيل يطلب صلاحية، والإعدادات
       بتعرض كل التكاملات المتاحة. الربط بيتم من المتصفح (OAuth) وبيرجع
       للتطبيق برابط عميق modeagent://connect?code=…
       =================================================================== */

    /** كارت التفكير: مطوي افتراضيًا، والمستخدم يفتحه ويقرأ النص كامل ملفوف. */
    /** إعادة رسم قائمة الرسائل (بعد تغيير حالة رسالة). */
    private void refreshMsgs() {
        try {
            renderMsgs();
        } catch (Throwable t) {
            logError("refreshMsgs: " + t);
        }
    }
    /** فيه رد شغال في المحادثة الحالية؟ (مش بتاع محادثة تانية) */
    /** أقصى عرض لفقاعة رسالة (وكيل/مستخدم) — محسوب مرة واحدة. */
    private int bubbleMaxPx = 0;

    /**
     * الفقاعة كانت بتاخد عرض الشاشة كله لأن `android:maxWidth` على LinearLayout
     * مش مدعوم أصلًا (خاصية TextView بس). فبنحدّد السقف على النص نفسه:
     * 76% من عرض الشاشة وبحد أقصى 380dp على الشاشات الكبيرة.
     */
    private int bubbleMaxWidth() {
        if (bubbleMaxPx > 0) return bubbleMaxPx;
        try {
            android.util.DisplayMetrics dm = getResources().getDisplayMetrics();
            int byScreen = (int) (dm.widthPixels * 0.76f);
            int cap = (int) (380 * dm.density);
            bubbleMaxPx = Math.min(byScreen, cap);
        } catch (Throwable t) {
            bubbleMaxPx = 900;
        }
        return bubbleMaxPx;
    }

    private boolean convStreaming() {
        try {
            if (currentConv != null) {
                Run r = runs.get(currentConv.id);
                if (r != null) return runIsLive(r);
            }
        } catch (Throwable ignored) {}
        return streaming;
    }

    private void bindReason(View cv, final Msg m) {
        TextView txt = vv(cv, R.id.msgText);
        TextView toggle = vv(cv, R.id.reasonToggle);
        TextView live = vv(cv, R.id.reasonLive);
        View fade = vv(cv, R.id.reasonFade);

        // المؤشر يعتمد على حالة الفقاعة نفسها — مش على علم عام بيبقى false دايمًا
        boolean liveNow = "شغال".equals(m.state);
        String body = m.text == null ? "" : m.text.trim();
        boolean longText = body.length() > 150;
        // أثناء التفكير: مفتوح بالكامل + مؤشر شغّال
        boolean open = m.expanded || liveNow;

        if (txt != null) {
            txt.setText(body);
            txt.setVisibility(body.isEmpty() ? View.GONE : View.VISIBLE);
            txt.setMaxLines(open ? Integer.MAX_VALUE : 3);
            if (android.os.Build.VERSION.SDK_INT >= 23) txt.setBreakStrategy(android.text.Layout.BREAK_STRATEGY_SIMPLE);
            txt.setHorizontallyScrolling(false);
            txt.setEllipsize(open ? null : android.text.TextUtils.TruncateAt.END);
            txt.setOnClickListener(v -> { m.expanded = !m.expanded; refreshMsgs(); });
        }
        if (live != null) {
            live.setVisibility(liveNow ? View.VISIBLE : View.GONE);
            if (liveNow) live.setText("● يفكّر…");
        }
        if (toggle != null) {
            toggle.setVisibility((longText || liveNow || m.expanded) ? View.VISIBLE : View.GONE);
            toggle.setText(open ? "طيّ ▴" : "عرض الكل ▾");
            toggle.setOnClickListener(v -> { m.expanded = !m.expanded; refreshMsgs(); });
        }
        if (fade != null) {
            fade.setVisibility((open || !longText) ? View.GONE : View.VISIBLE);
        }
    }

    /** يوقف مؤشر «يفكّر» لما الرد يخلص. */
    private static void markReasonDone(List<Msg> list) {
        if (list == null) return;
        for (int i = 0; i < list.size(); i++) {
            Msg m = list.get(i);
            if ("reason".equals(m.t) && "شغال".equals(m.state))
                m.state = "تم";
        }
    }

    /**
     * يقفل كروت الأدوات اللي لسه «شغال» لما التشغيل يخلص.
     *
     * من غير السطر ده، أي أداة ما وصلش حدث tool-output-available بتاعها
     * (إيقاف من المستخدم · انقطاع البث · متابعة خلصت من غير الحدث) تفضل
     * بتلف على «شغال» للأبد — والحالة بتتحفظ على الجهاز، فتظهر كده كمان
     * بعد إعادة فتح المحادثة. بنعلّمها «متوقف» مش «تم» عشان ما نكذبش على
     * المستخدم: إحنا فعلاً ما استلمناش نتيجة الأداة.
     */
    private static void markToolsSettled(List<Msg> list) {
        if (list == null) return;
        for (int i = 0; i < list.size(); i++) {
            Msg m = list.get(i);
            if ("tool".equals(m.t) && "شغال".equals(m.state))
                m.state = "متوقف";
        }
    }

    /**
     * يحط كارت (أداة/ملاحظة) **فوق** فقاعة رد الوكيل مباشرة.
     * الترتيب المطلوب: تفكير ← أدوات ← رد. من غير كده الكارت بيتضاف آخر
     * القائمة فيبان تحت الرد وهو بيُكتب.
     */
    private static void addAboveAnswer(Run run, Msg m) {
        if (run == null || m == null) return;
        int at = run.msgs.size();
        if (run.ai != null) {
            int aiIdx = run.msgs.indexOf(run.ai);
            if (aiIdx >= 0) at = aiIdx;
        }
        run.msgs.add(at, m);
    }

    /** كارت «اربط حسابك» — بيشتغل مع أي منصة وأنواع مصادقة مختلفة. */
    private void bindConnectCard(View cv, final Msg m) {
        TextView icon = vv(cv, R.id.cnIcon);
        final ImageView logo = vv(cv, R.id.cnLogo);
        TextView title = vv(cv, R.id.cnTitle);
        TextView desc = vv(cv, R.id.cnDesc);
        TextView state = vv(cv, R.id.cnState);
        TextView btn = vv(cv, R.id.cnConnect);
        TextView later = vv(cv, R.id.cnLater);
        TextView hint = vv(cv, R.id.cnHint);
        TextView docs = vv(cv, R.id.cnDocs);
        TextView check = vv(cv, R.id.cnCheck);
        LinearLayout fieldsBox = vv(cv, R.id.cnFields);

        final String label = providerLabel(m.connectProvider, m.connectName);

        setTxt(icon, providerIcon(m.connectProvider, m.connectIcon));
        // ===== الأيقونة الحقيقية من السيرفر (iconUrl) — وبن fallback للإيموجي =====
        final String iconUrl = (m.connectIconUrl == null) ? "" : m.connectIconUrl.trim();
        if (logo != null) {
            if (iconUrl.isEmpty()) {
                logo.setVisibility(View.GONE);
                if (icon != null) icon.setVisibility(View.VISIBLE);
            } else {
                logo.setVisibility(View.VISIBLE);
                if (icon != null) icon.setVisibility(View.VISIBLE);
                Img.load(logo, iconUrl, 192, new Img.Callback() {
                    @Override public void onLoaded(android.graphics.Bitmap b) {
                        if (icon != null) icon.setVisibility(View.GONE);
                    }
                    @Override public void onFailed() {
                        if (icon != null) icon.setVisibility(View.VISIBLE);
                        logo.setVisibility(View.GONE);
                    }
                });
            }
        }
        setTxt(title, label);
        String descTxt = (m.connectScope == null || m.connectScope.isEmpty())
                ? "الوكيل محتاج يوصل لحسابك على " + label : m.connectScope;
        if (m.connectFromModel) descTxt = "اقتراح من الموديل — " + descTxt;
        setTxt(desc, descTxt);

        boolean done = m.connectDone, declined = m.connectDeclined;
        String status = m.connectStatus == null ? "" : m.connectStatus;
        if (!done && !declined && !status.isEmpty()
                && (status.contains("connected") || status.contains("authorized")
                || status.contains("active") || status.contains("success"))) {
            done = true;
            m.connectDone = true;
        }

        if (state != null) {
            state.setVisibility(View.VISIBLE);
            if (done) {
                state.setText("مربوط ✅");
                state.setTextColor(cNeon());
            } else if (declined) {
                state.setText("اترفض");
                state.setTextColor(cMuted2());
            } else if (m.connectError != null && !m.connectError.isEmpty()) {
                state.setText("❌ فشل الربط");
                state.setTextColor(cMuted2());
            } else {
                state.setText("بانتظار موافقتك");
                state.setTextColor(cMuted2());
            }
        }

        // ===== حقول يدوية (بعض التطبيقات بتطلب مفتاح) =====
        if (fieldsBox != null) {
            fieldsBox.removeAllViews();
            fieldsBox.setVisibility(View.GONE);
        }

        if (btn != null) {
            btn.setVisibility(done || declined ? View.GONE : View.VISIBLE);
            boolean failed = (m.connectError != null && !m.connectError.isEmpty());
            btn.setText(failed ? "🔁 جرّب تاني — " + label : "🔗 اربط " + label);
            btn.setOnClickListener(v -> startConnect(m.connectProvider, cidOf(m),
                    m.connectReqId, m.connectUrl));
        }
        if (later != null) {
            later.setVisibility(done || declined ? View.GONE : View.VISIBLE);
            later.setOnClickListener(v -> declineConnect(m));
        }
        if (docs != null) {
            boolean hasDocs = (m.connectDocs != null && !m.connectDocs.isEmpty());
            docs.setVisibility(hasDocs ? View.VISIBLE : View.GONE);
            if (hasDocs) docs.setOnClickListener(v -> openLink(m.connectDocs));
        }
        if (check != null) {
            // زر «فحص حالة الربط» — مفيد لو صفحة التفويض رجعت 404 والربط تم في الخلفية
            boolean showCheck = !done && !declined;
            check.setVisibility(showCheck ? View.VISIBLE : View.GONE);
            if (showCheck) {
                check.setOnClickListener(v -> {
                    refreshConnectStatus(cidOf(m), m.connectProvider, m.connectReqId);
                });
            }
        }
        if (hint != null) {
            hint.setVisibility(View.VISIBLE);
            if (done) hint.setText("✅ الحساب مربوط — الوكيل يقدر يشتغل عليه.");
            else if (declined) hint.setText("اترفض الربط — الوكيل هيكمّل من غيره.");
            else if (m.connectError != null && !m.connectError.isEmpty())
                hint.setText(m.connectError);
            else if (m.connectExpires > 0)
                hint.setText("دوس «اربط» → هيفتح صفحة " + label + " → وافق → ارجع للتطبيق"
                        + " (الرابط صالح " + Math.max(1, m.connectExpires / 60) + " دقايق).");
            else hint.setText("دوس «اربط» → هيفتح صفحة " + label + " → وافق → ارجع للتطبيق.");
        }
    }

    /** المحادثة بتاعت كارت الربط. */
    private String cidOf(Msg m) {
        if (m != null && m.connectCid != null && !m.connectCid.isEmpty()) return m.connectCid;
        return currentConv == null ? "" : currentConv.id;
    }



    /** فتح رابط خارجي (تعليمات التكامل). */
    private void openLink(String url) {
        try {
            if (url == null || url.trim().isEmpty()) return;
            Intent i = new Intent(Intent.ACTION_VIEW, android.net.Uri.parse(url.trim()));
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            startActivity(i);
        } catch (Throwable t) {
            logError("openLink: " + t);
            toast("❌ مقدرنش نفتح الرابط");
        }
    }

    /** يفحص رابط بسرعة (HEAD) — رجّع كود الحالة، أو -1 لو الفشل/مفيش إنترنت. */
    private int headStatus(String url) {
        if (url == null || url.trim().isEmpty()) return -1;
        java.net.HttpURLConnection c = null;
        try {
            c = (java.net.HttpURLConnection) new java.net.URL(url.trim()).openConnection();
            c.setRequestMethod("HEAD");
            c.setConnectTimeout(12000);
            c.setReadTimeout(12000);
            c.setInstanceFollowRedirects(true);
            c.setRequestProperty("User-Agent", Net.USER_AGENT);
            return c.getResponseCode();
        } catch (Throwable t) {
            return -1;
        } finally {
            if (c != null) { try { c.disconnect(); } catch (Throwable ignored) {} }
        }
    }

    /** رسالة واضحة لما السيرفر معندوش التطبيق ده. */
    private String missingAppMsg(String provider) {
        String p = (provider == null) ? "" : provider.toLowerCase();
        if (p.contains("youtube"))
            return "⛔ YouTube مش متاح في تكاملات السيرفر (113 تطبيق من غير YouTube). "
                 + "تطبيقات فيديو قريبة: Runway · VEED — وإلا لازم إدارة السيرفر تضيف YouTube.";
        if (p.contains("github"))
            return "⛔ GitHub App على السيرفر مش مفعّل (GitHub رجّع 404). "
                 + "جرّب Notion · Google Drive · Slack من الإعدادات.";
        try {
            Api.Integration g = (api == null) ? null : api.appByKeyCached(provider);
            if (g != null && g.setupRequired)
                return "⛔ " + providerLabel(g.id, g.name) + " محتاج إعداد على السيرفر";
            if (g != null)
                return "❌ السيرفر مش راجع رابط ربط لـ " + providerLabel(g.id, g.name);
        } catch (Throwable ignored) {}
        return "❌ مفيش تطبيق بالاسم ده على السيرفر — اكتب اسم منصة موجودة (شوف الإعدادات)";
    }

    /** رسالة رابط التفويض الميت (404/410). */
    private String deadLinkMsg(String provider) {
        return "⚠️ رابط تفويض " + providerLabel(provider) + " رجّع 404 — الرابط منتهٍ أو "
             + "الـ redirect_uri عند المزوّد مش متظبط على النسخة دي. "
             + "دوس «جرّب تاني» (هنجدد الرابط) أو جرّب منصة تانية (Notion · Google Drive · Slack).";
    }

    /** يفتح صفحة تفويض التطبيق في المتصفح. */
    private void startConnect(final String provider, final String cid,
                               final String reqId, String url) {
        if (provider == null || provider.isEmpty()) { toast("❌ التكامل مش معروف"); return; }
        setStatus("بنجهّز رابط الربط…");
        new Thread(() -> {
            String u = (url == null) ? "" : url.trim();
            if (u.isEmpty() && api != null) {
                // السيرفر هو اللي بيعرف رابط التفويض الخاص بكل تطبيق
                String appId = resolveAppId(provider);
                JSONObject d = api.connectApp(appId);
                if (d != null)
                    u = firstNonEmpty(d.optString("authUrl"), d.optString("auth_url"),
                            d.optString("url"));
            }
            // فحص الرابط قبل الفتح — لو رجع 404/410 يبقى ميت ونتجدد من السيرفر
            int code = headStatus(u);
            String u2 = u;
            if ((code == 404 || code == 410) && api != null) {
                JSONObject d2 = api.connectApp(resolveAppId(provider));
                if (d2 != null) {
                    String fresh = firstNonEmpty(d2.optString("authUrl"), d2.optString("auth_url"),
                            d2.optString("url"));
                    if (!fresh.isEmpty() && !fresh.equals(u)) {
                        int c2 = headStatus(fresh);
                        if (c2 != 404 && c2 != 410) { u2 = fresh; code = c2; }
                    }
                }
            }
            final String urlF = u2;
            final int codeF = code;
            final String provF = provider;
            ui.post(() -> {
                setStatus(null);
                if (urlF.isEmpty()) {
                    // السيرفر رجّعش رابط — نعرف السبب (تطبيق محتاج إعداد؟ ولا مش موجود؟)
                    String msg = missingAppMsg(provF);
                    setConnectError(cid, provF, reqId, msg);
                    toast(msg);
                    return;
                }
                if (codeF == 404 || codeF == 410) {
                    // رابط التفويض ميت — ما نفتحش المتصفح، ونقوله السبب
                    String msg = deadLinkMsg(provF);
                    setConnectError(cid, provF, reqId, msg);
                    toast("⚠️ رابط التفويض ميت — شوف الكارت");
                    return;
                }
                try {
                    Intent i = new Intent(Intent.ACTION_VIEW, android.net.Uri.parse(urlF));
                    i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                    startActivity(i);
                    pendingProvider = provider;
                    pendingReqId = reqId == null ? "" : reqId;
                    pendingCid = cid == null ? "" : cid;
                    pendingConnect = true;
                } catch (Throwable t) {
                    logError("startConnect: " + t);
                    toast("❌ مقدرنش نفتح صفحة الربط");
                }
            });
        }).start();
    }

    /** بيرجعنا من صفحة التفويض برابط عميق فيه كود التفويض. */
    /** بيرجعنا من صفحة التفويض برابط عميق (لو المزوّد رجّع للتطبيق). */
    private void handleConnectCallback(android.net.Uri data) {
        if (data == null) return;
        try {
            String provider = firstNonEmpty(data.getQueryParameter("provider"),
                    data.getQueryParameter("app"), pendingProvider);
            String reqId = firstNonEmpty(data.getQueryParameter("requestId"), pendingReqId);
            String cid = firstNonEmpty(data.getQueryParameter("conversation_id"),
                    pendingCid, currentConv == null ? "" : currentConv.id);
            if (provider.isEmpty()) { toast("❌ رابط الربط ناقص"); return; }
            String providerErr = data.getQueryParameter("error");
            if (providerErr != null && !providerErr.isEmpty()) {
                toast("❌ " + providerErr);
                declineConnectById(cid, provider, reqId);
                return;
            }
            // السيرفر هو اللي بيستلم كود التفويض — إحنا بنحدّث الحالة بس
            pendingConnect = false;
            refreshConnectStatus(cid, provider, reqId);
        } catch (Throwable t) { logError("connectCb: " + t); }
    }

    /** رفض الربط من كارت الشات. */
    /** رفض الربط من كارت الشات. */
    private void declineConnect(final Msg m) {
        m.connectDeclined = true;
        try { renderMsgs(); saveMsgs(); } catch (Throwable ignored) {}
    }

    /** رفض الربط من رابط عميق (المزوّد رجّع من غير كود). */
    /** رفض الربط من رابط عميق (المزوّد رجّع من غير كود). */
    private void declineConnectById(String cid, String provider, String reqId) {
        try {
            markConnect(cid, provider, reqId, false, true);
        } catch (Throwable t) { logError("declineById: " + t); }
    }

    /** يحدّث حالة كارت الربط في الشات. */
    /** يحدّث حالة كارت الربط في الشات. */
    private void markConnect(String cid, String provider, String reqId,
                             boolean done, boolean declined) {
        try {
            String cur = currentConv == null ? "" : currentConv.id;
            List<Msg> list = (cid != null && cid.equals(cur)) ? msgs : loadMsgs(cid);
            for (int i = list.size() - 1; i >= 0; i--) {
                Msg m = list.get(i);
                if (!"connect".equals(m.t)) continue;
                boolean okProv = (provider == null || provider.isEmpty()
                        || provider.equals(m.connectProvider)
                        || provider.equals(m.connectAppId)
                        || provider.equals(m.connectName));
                boolean okReq = (reqId == null || reqId.isEmpty()
                        || reqId.equals(m.connectReqId)
                        || reqId.equals(m.connectToolId));
                if (!okProv || !okReq) continue;
                m.connectDone = done;
                if (declined) m.connectDeclined = true;
                break;
            }
            if (cid != null && cid.equals(cur)) { renderMsgs(); saveMsgs(); }
        } catch (Throwable t) { logError("markConnect: " + t); }
    }

    /** يحوّل اسم/معرّف التطبيق للمعرّف الصح عند السيرفر (github-app → github_app). */
    private String resolveAppId(String key) {
        if (key == null || key.trim().isEmpty()) return "";
        try {
            String norm = key.trim().toLowerCase().replace('-', '_').replace(' ', '_');
            // ممنوع أي نداء شبكة هنا: الدالة بتتنادى من خيط الواجهة (كروت الربط
            // والإعدادات) وكانت بتجمّد التطبيق لحد ما الطلب يخلّص أو يعمل timeout.
            java.util.List<Api.Integration> cached = api == null ? null : api.cachedApps();
            if (cached == null) cached = new java.util.ArrayList<>();
            for (Api.Integration g : cached) {
                if (g.id.equalsIgnoreCase(key)) return g.id;
                if (!g.mcpId.isEmpty() && g.mcpId.equalsIgnoreCase(key)) return g.id;
                if (g.name != null && g.name.equalsIgnoreCase(key)) return g.id;
                if (norm.equals(g.id.toLowerCase().replace('-', '_'))) return g.id;
            }
        } catch (Throwable ignored) {}
        return key.trim();
    }

    /** بعد ما المستخدم يرجع من صفحة التفويض — بنحدّث حالة الربط. */
    /** بعد ما المستخدم يرجع من صفحة التفويض — بنحدّث حالة الربط. */
    private void refreshConnectStatus(final String cid, final String provider, final String reqId) {
        new Thread(() -> {
            // المفتاح اللي جوّه الحدث ممكن يكون integration (github-app) أو mcpId
            // → بنحوّله لـ appId الصح عند السيرفر (github_app) قبل البحث
            final String key = resolveAppId(provider == null ? "" : provider);
            if (api != null) api.invalidateConnectionStatusCache();
            boolean connected = false;
            boolean checkedSuccessfully = false;
            int lastKnownStatus = -1;
            // بنستنى أطول شوية — الـ OAuth ممكن يكمّل في السيرفر بعد ما المستخدم يقفل الصفحة
            for (int i = 0; i < 14; i++) {
                if (api == null) break;
                try {
                    int state = api.appConnectionStatus(key);
                    if (state >= 0) {
                        checkedSuccessfully = true;
                        lastKnownStatus = state;
                    }
                    if (state == 1) { connected = true; break; }
                } catch (Throwable ignored) {}
                sleepMs(2500);
            }
            final boolean ok = connected;
            final boolean confirmedDisconnected = checkedSuccessfully && lastKnownStatus == 0;
            ui.post(() -> {
                if (ok) {
                    markConnect(cid, provider, reqId, true, false);
                    rememberConn(provider, true);
                } else if (confirmedDisconnected) {
                    markConnect(cid, provider, reqId, false, false);
                    String msg = connectFailMsg(provider);
                    setConnectError(cid, provider, reqId, msg);
                    toast(msg);
                } else {
                    toast("لم نتمكن من التحقق من حالة التكامل. لم نعتبره غير مربوط؛ حدّث الحالة وحاول مجددًا.");
                }
                if (cid != null && !cid.isEmpty()) resumeListen(cid);
            });
        }).start();
    }

    /** رجعنا للتطبيق — لو في طلب ربط مفتوح بنحدّث حالته. */
    /**
     * تنظيف عند تدمير الشاشة: نوقف كل البثات الجارية ونلغيCallbacks
     * معلّقة. من غير كده الـ Handler والخيوط بتفضل ماسكة مرجع للشاشة
     * المدمَّرة، وكمان أي نتيجة بث جاية كانت هتتحط على شاشة مش موجودة.
     */
    @Override
    protected void onDestroy() {
        // الشاشة بتتقفل — بس الشغل على السيرفر لازم يكمّل!
        // الخدمة الأمامية شايلة العملية، فالبث يفضل مفتوح والسيرفر بيكمل.
        alive = false;
        try {
            for (Run r : runs.values()) {
                if (r == null) continue;
                if (RunService.isActive() && !r.cancelled) continue;   // الخدمة شايلة البث
                // بث لسه شغال: نجرب نشغّل الخدمة الأمامية الأول بدل ما نقطعه
                if (!r.cancelled && r.networkStream != null) {
                    try {
                        RunService.start(getApplicationContext(), r.cid);
                        if (RunService.isActive()) continue;
                    } catch (Throwable ignored) { }
                }
                r.cancelled = true;
                Net.Stream s = r.networkStream;
                if (s != null) {
                    try { s.cancel(); } catch (Throwable ignored) { }
                }
            }
            // الشاشة بتتقفل و callbacks التنظيف في ui.post بتتشال — ننضّف
            // الخريطة دلوقتي عشان ما تفضلش محادثة «شغالة» بلا شغل.
            reapStaleRuns();
        } catch (Throwable ignored) { }
        try { ui.removeCallbacksAndMessages(null); } catch (Throwable ignored) { }
        try { if (prefs != null) prefs.edit().apply(); } catch (Throwable ignored) { }
        super.onDestroy();
    }

    @Override
    protected void onResume() {
        super.onResume();
        try { if (aurumBg != null) aurumBg.start(); } catch (Throwable ignored) { }
        if (!pendingConnect) return;
        pendingConnect = false;
        String cid = pendingCid;
        String prov = pendingProvider;
        String rid = pendingReqId;
        if (cid == null || cid.isEmpty()) cid = currentConv == null ? "" : currentConv.id;
        refreshConnectStatus(cid, prov, rid);
    }
    /** بنحفظ الحالة قبل ما التطبيق يتقفل — الرد ممكن يكمّل على السيرفر. */
    @Override
    protected void onStart() {
        super.onStart();
        final boolean wasBackground = !appForeground;
        appForeground = true;
        // ===== رجعنا والتطبيق — ننضّف أي أثر قديم بدل ما نعلن شغل مش موجود =====
        reapStaleRuns();
        // رجعنا للتطبيق — نراجع الرد اللي كان شغال وقت ما خرجنا
        try { reconcileBackgroundRun(); } catch (Throwable ignored) {}
    }

    @Override
    protected void onStop() {
        super.onStop();
        // حفظ فوري عند مغادرة الشاشة (الحفظ الدوري بقى على خيط خلفي)
        try { saveMsgsNow(); } catch (Throwable ignored) { }
        try { if (aurumBg != null) aurumBg.stop(); } catch (Throwable ignored) { }
        appForeground = false;
        try {
            if (currentConv != null) {
                Run cur = runs.get(currentConv.id);
                List<Msg> list = (cur != null && cur.msgs != null) ? cur.msgs : msgs;
                if (list != null && !list.isEmpty()) saveMsgsFor(currentConv.id, list);
            }
            // ===== الشغل على السيرفر يفضل شغال بعد ما نخرج من التطبيق =====
            // المشكلة اللي كان المستخدمين بيشتكونوا منها: البث (SSE) كان بيقفل
            // مع خروج التطبيق → السيرفر بيوقّف الرد → المستخدم بيرجع ويلاقي
            // الشغل واقف. دلوقتي: البث يفضل مفتوح + خدمة أمامية بتحمي العملية،
            // فالسيرفر بيكمل شغله لوحده.
            for (Run r : runs.values()) {
                if (!runIsLive(r)) continue;
                backgroundCid = r.cid;
                try { prefs.edit().putString("bgCid", r.cid).apply(); } catch (Throwable ignored) { }
                if (keepServerAlive()) {
                    // الخدمة الأمامية: بتحمي العملية من القتل → الاتصال بيفضل حي
                    try {
                        if (!RunService.isActive()) RunService.start(getApplicationContext(), r.cid);
                    } catch (Throwable ignored) { }
                    if (isOpen(r.cid)) setStatus("الوكيل بيكمل شغله في الخلفية ⚙️");
                } else {
                    // السلوك القديم (اختياري من الإعدادات): نقفل البث ونكمّل
                    // من السيرفر لما المستخدم يرجع.
                    r.cancelled = true;          // عشان متظهرش رسالة «انقطع الاتصال»
                    Net.Stream s = r.networkStream;
                    if (s != null) { try { s.cancel(); } catch (Throwable ignored) { } }
                    r.streaming = false;
                    runs.remove(r.cid, r);
                    updateSendIcon();
                }
            }
        } catch (Throwable ignored) {}
    }

    /** رسالة فشل الربط — ورا خاصة بـ GitHub (404 من GitHub نفسه). */
    /** رسالة فشل الربط — ورا خاصة بـ GitHub و YouTube وسبب صفحة الـ 404. */
    private String connectFailMsg(String provider) {
        String p = (provider == null) ? "" : provider.toLowerCase();
        if (p.contains("github"))
            return "❌ GitHub رجّع 404 — تطبيق GitHub على السيرفر مش مفعّل. "
                 + "جرّب منصة تانية (Notion · Slack · Google Drive) من الإعدادات";
        if (p.contains("youtube"))
            return "⛔ YouTube مش موجود في تكاملات السيرفر (113 تطبيق من غيره) — "
                 + "محتاج إضافته من إدارة السيرفر قبل ما يشتغل";
        return "⚠️ الربط ما تمّش — غالبًا صفحة التفويض رجعت 404 لأن الـ redirect_uri "
             + "بتاع النسخة دي (107.172.78.104) مش متظبط عند المزوّد. "
             + "دوس «🔎 فحص حالة الربط» — لو الربط تم في الخلفية هيتحدّث فورًا، "
             + "وإلا جرّب منصة تانية (Notion · Google Drive · Slack).";
    }

    /** يحط رسالة الخطأ على كارت الربط. */
    private void setConnectError(String cid, String provider, String reqId, String msg) {
        try {
            String cur = (currentConv == null) ? "" : currentConv.id;
            List<Msg> list = (cid != null && cid.equals(cur)) ? msgs : loadMsgs(cid);
            if (list == null) return;
            for (int i = list.size() - 1; i >= 0; i--) {
                Msg m = list.get(i);
                if (!"connect".equals(m.t)) continue;
                boolean okProv = (provider == null || provider.isEmpty()
                        || provider.equals(m.connectProvider)
                        || provider.equals(m.connectAppId)
                        || provider.equals(m.connectName));
                boolean okReq = (reqId == null || reqId.isEmpty()
                        || reqId.equals(m.connectReqId)
                        || reqId.equals(m.connectToolId));
                if (!okProv || !okReq) continue;
                m.connectError = msg == null ? "" : msg;
                break;
            }
            if (cid != null && cid.equals(cur)) { renderMsgs(); saveMsgs(); }
        } catch (Throwable t) { logError("setConnectError: " + t); }
    }

    /* ===================================================================
       الإدخال الصوتي — ميكروفون جنب صندوق الكتابة
       =================================================================== */

    private static final int REQ_VOICE = 1003;
    private String voiceLang = "ar";       // لغة الإملاء المختارة

    /** فيه تطبيق إملاء على الجهاز؟ */
    private boolean voiceAvailable() {
        try {
            Intent i = new Intent(android.speech.RecognizerIntent.ACTION_RECOGNIZE_SPEECH);
            List<android.content.pm.ResolveInfo> l =
                    getPackageManager().queryIntentActivities(i, 0);
            return l != null && !l.isEmpty();
        } catch (Throwable t) {
            try {
                Intent i = new Intent(android.speech.RecognizerIntent.ACTION_RECOGNIZE_SPEECH);
                return i.resolveActivity(getPackageManager()) != null;
            } catch (Throwable t2) { return false; }
        }
    }

    /** نافذة مرتّبة: اختيار لغة الكلام + زر البدء. */
    private void voiceSheet() {
        try {
            if (!voiceAvailable()) {
                showSheet("🎤", "الإدخال الصوتي غير متاح",
                        "مفيش تطبيق إملاء على الجهاز.",
                        "عشان تكتب بصوتك لازم يكون فيه تطبيق إملاء مثبّت "
                                + "(زي Google أو «التعرّف على الصوت» المدمج في الجهاز). "
                                + "تقدر تكتب عادي برضه، أو تنصّب Google وتفضل ترجع تاني.",
                        "📝 اكتب بدل ما تتكلم", this::focusInput);
                return;
            }
            LinearLayout box = new LinearLayout(this);
            box.setOrientation(LinearLayout.VERTICAL);

            TextView tip = new TextView(this);
            tip.setText("🗣  اختار لغة الكلام");
            tip.setTextSize(12.5f);
            tip.setTypeface(android.graphics.Typeface.DEFAULT, android.graphics.Typeface.BOLD);
            tip.setTextColor(cText2());
            tip.setPadding(dp(4), dp(2), dp(4), dp(10));
            box.addView(tip);

            LinearLayout chips = new LinearLayout(this);
            chips.setOrientation(LinearLayout.HORIZONTAL);
            final TextView cAr = voiceChip("عربي", true);
            final TextView cEn = voiceChip("English", false);
            cAr.setOnClickListener(v -> {
                voiceLang = "ar";
                paintVoiceChip(cAr, true);
                paintVoiceChip(cEn, false);
            });
            cEn.setOnClickListener(v -> {
                voiceLang = "en-US";
                paintVoiceChip(cEn, true);
                paintVoiceChip(cAr, false);
            });
            chips.addView(cAr);
            chips.addView(cEn);
            box.addView(chips);

            TextView note = new TextView(this);
            note.setText("🎙  النص بينكتب في صندوق الكتابة — راجعه وابعت بإيدك.");
            note.setTextSize(11f);
            note.setTextColor(cMuted());
            note.setLineSpacing(dp(2), 1f);
            note.setPadding(dp(4), dp(12), dp(4), dp(2));
            box.addView(note);

            showSheet("🎤", "الإدخال الصوتي",
                    "قول طلبك والوكيل هيكتبه قبل ما تبعت.",
                    null, box, "🎤 ابدأ التسجيل", this::startVoice);
        } catch (Throwable t) {
            logError("voiceSheet: " + t);
            toast("⚠ " + t);
        }
    }

    /** زر لغة على شكل شريحة. */
    private TextView voiceChip(String label, boolean on) {
        TextView t = new TextView(this);
        t.setText(label);
        t.setTextSize(12.5f);
        t.setTypeface(android.graphics.Typeface.DEFAULT, android.graphics.Typeface.BOLD);
        t.setGravity(android.view.Gravity.CENTER);
        t.setPadding(dp(20), dp(9), dp(20), dp(9));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.setMarginEnd(dp(8));
        t.setLayoutParams(lp);
        paintVoiceChip(t, on);
        return t;
    }

    /** لوّن شريحة اللغة (مختارة / غير مختارة). */
    private void paintVoiceChip(TextView v, boolean on) {
        try {
            v.setBackgroundResource(on ? R.drawable.bg_pill_accent : R.drawable.bg_chip);
            v.setTextColor(on ? cOnBrand() : cText2());
        } catch (Throwable ignored) { }
    }

    /** يفتح نافذة التسجيل. */
    private void startVoice() {
        try {
            Intent i = new Intent(android.speech.RecognizerIntent.ACTION_RECOGNIZE_SPEECH);
            i.putExtra(android.speech.RecognizerIntent.EXTRA_LANGUAGE_MODEL,
                    android.speech.RecognizerIntent.LANGUAGE_MODEL_FREE_FORM);
            i.putExtra(android.speech.RecognizerIntent.EXTRA_LANGUAGE, voiceLang);
            i.putExtra(android.speech.RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, voiceLang);
            i.putExtra(android.speech.RecognizerIntent.EXTRA_ONLY_RETURN_LANGUAGE_PREFERENCE, false);
            i.putExtra(android.speech.RecognizerIntent.EXTRA_PROMPT, "قول طلبك…");
            i.putExtra(android.speech.RecognizerIntent.EXTRA_MAX_RESULTS, 1);
            startActivityForResult(i, REQ_VOICE);
        } catch (Throwable t) {
            logError("startVoice: " + t);
            toast("مش قادر أفتح الميكروفون");
        }
    }

    /** نتيجة الإملاء → نص في صندوق الكتابة. */
    private void handleVoiceResult(int res, Intent data) {
        try {
            if (res != RESULT_OK || data == null) {
                return;
            }
            ArrayList<String> r = data.getStringArrayListExtra(
                    android.speech.RecognizerIntent.EXTRA_RESULTS);
            String text = (r == null || r.isEmpty()) ? "" : String.valueOf(r.get(0));
            if (text.trim().isEmpty()) {
                return;
            }
            insertVoiceText(text.trim());
        } catch (Throwable t) {
            logError("voiceResult: " + t);
        }
    }

    /** يكتب النص المتقرا في صندوق الكتابة (من غير ما يبعت). */
    private void insertVoiceText(String t) {
        try {
            if (t == null || t.trim().isEmpty()) return;
            if (input == null) { copyText(t); return; }
            Editable e = input.getText();
            String cur = (e == null) ? "" : e.toString();
            String sep = cur.trim().isEmpty() ? "" : " ";
            input.setText(cur + sep + t.trim());
            input.setSelection(input.getText().length());
        } catch (Throwable th) {
            logError("voiceText: " + th);
        }
    }

    /** رجوع التركيز لصندوق الكتابة. */
    private void focusInput() {
        try { if (input != null) input.requestFocus(); }
        catch (Throwable ignored) { }
    }

    /* ===================================================================
       تسجيل حساب جديد — إيميل أو حساب جوجل
       =================================================================== */

    /** نافذة إنشاء حساب جديد — قسمين مرتّبين: إيميل / حساب جوجل. */
    private void showAccountSheet() {
        try {
            View root = LayoutInflater.from(this).inflate(R.layout.sheet_account, null, false);
            final TextView segEmail = vv(root, R.id.accSegEmail);
            final TextView segGoogle = vv(root, R.id.accSegGoogle);
            final LinearLayout emailBox = vv(root, R.id.accEmailBox);
            final LinearLayout googleBox = vv(root, R.id.accGoogleBox);
            final EditText fName = vv(root, R.id.accName);
            final EditText fEmail = vv(root, R.id.accEmail);
            final EditText fPass = vv(root, R.id.accPass);
            final EditText fPass2 = vv(root, R.id.accPass2);
            final LinearLayout gList = vv(root, R.id.accGoogleList);
            final EditText gPass = vv(root, R.id.accGooglePass);
            final TextView gNote = vv(root, R.id.accGoogleNote);
            final TextView err = vv(root, R.id.accError);

            final boolean[] googleMode = {false};
            final String[] pickedEmail = {""};
            final List<TextView> gRows = new ArrayList<>();
            final AlertDialog[] sheet = new AlertDialog[1];

            // ===== تبديل الوضع + تلوين المبدّل =====
            Runnable paint = () -> {
                try {
                    boolean g = googleMode[0];
                    if (segEmail != null) paintVoiceChip(segEmail, !g);
                    if (segGoogle != null) paintVoiceChip(segGoogle, g);
                    if (emailBox != null) emailBox.setVisibility(g ? View.GONE : View.VISIBLE);
                    if (googleBox != null) googleBox.setVisibility(g ? View.VISIBLE : View.GONE);
                } catch (Throwable ignored) { }
            };
            if (segEmail != null) segEmail.setOnClickListener(v -> {
                googleMode[0] = false;
                paint.run();
            });
            if (segGoogle != null) segGoogle.setOnClickListener(v -> {
                googleMode[0] = true;
                paint.run();
            });

            // ===== حسابات جوجل الموجودة على الجهاز =====
            List<String> accs = deviceGoogleAccounts();
            if (accs.isEmpty()) {
                if (gNote != null)
                    gNote.setText("مفيش حساب جوجل متعرّف عليه على الجهاز. "
                            + "اكتب الإيميل بإيدك في تبويب «إيميل».");
            } else {
                for (String em : accs) {
                    final String mail = em;
                    TextView row = new TextView(this);
                    row.setText("👤  " + mail);
                    row.setTextSize(13f);
                    row.setTextColor(cText());
                    row.setBackgroundResource(R.drawable.bg_row);
                    row.setPadding(dp(14), dp(13), dp(14), dp(13));
                    row.setTag(mail);
                    row.setOnClickListener(v -> {
                        pickedEmail[0] = mail;
                        if (gPass != null && gPass.getText().toString().trim().isEmpty())
                            gPass.setText(genPassword());
                        for (TextView r : gRows)
                            paintVoiceChip(r, mail.equals(String.valueOf(r.getTag())));
                    });
                    gRows.add(row);
                    if (gList != null) gList.addView(row, new LinearLayout.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT,
                            ViewGroup.LayoutParams.WRAP_CONTENT));
                }
            }
            paint.run();

            sheet[0] = showSheet("✨", "حساب جديد",
                    "اعمل حساب بالإيميل أو بحساب جوجل — وتاني كلمة السر هترجّعك في أي جهاز.",
                    null, root, "✨ إنشاء الحساب", () -> {
                        String email, name, pw;
                        if (googleMode[0]) {
                            email = pickedEmail[0];
                            name = "";
                            pw = gPass == null ? "" : gPass.getText().toString().trim();
                            if (email.isEmpty()) { accErr(err, "اختار حساب جوجل الأول"); return; }
                            if (pw.length() < 4) { accErr(err, "اكتب باسورد (4 حروف على الأقل)"); return; }
                        } else {
                            email = fEmail == null ? "" : fEmail.getText().toString().trim();
                            name = fName == null ? "" : fName.getText().toString().trim();
                            pw = fPass == null ? "" : fPass.getText().toString();
                            String pw2 = fPass2 == null ? "" : fPass2.getText().toString();
                            if (email.isEmpty()) { accErr(err, "اكتب الإيميل"); return; }
                            if (!email.contains("@") || email.length() < 6) {
                                accErr(err, "الإيميل مش مظبوط"); return;
                            }
                            if (pw.length() < 4) { accErr(err, "الباسورد 4 حروف على الأقل"); return; }
                            if (!pw.equals(pw2)) { accErr(err, "الباسوردين مش متساويين"); return; }
                        }
                        doRegister(email, name, pw, err, sheet);
                    }, null, null, false);
        } catch (Throwable t) {
            logError("accountSheet: " + t);
            toast("⚠ " + t);
        }
    }

    /** حسابات جوجل على الجهاز (الإيميل بس — من غير أي توكن أو صلاحية). */
    private List<String> deviceGoogleAccounts() {
        List<String> out = new ArrayList<>();
        try {
            android.accounts.AccountManager am = android.accounts.AccountManager.get(this);
            android.accounts.Account[] accs = am.getAccountsByType("com.google");
            if (accs != null) {
                for (android.accounts.Account a : accs) {
                    if (a == null) continue;
                    String e = a.name;
                    if (e == null || e.trim().isEmpty()) continue;
                    if (!out.contains(e)) out.add(e);
                }
            }
        } catch (Throwable t) { logError("googleAcc: " + t); }
        return out;
    }

    /** باسورد عشوائي قوي — بيتولّد تلقائيًا مع حساب جوجل. */
    private static String genPassword() {
        try {
            String abc = "abcdefghijkmnpqrstuvwxyzABCDEFGHJKLMNPQRSTUVWXYZ23456789";
            java.security.SecureRandom rnd = new java.security.SecureRandom();
            StringBuilder sb = new StringBuilder();
            for (int i = 0; i < 12; i++) sb.append(abc.charAt(rnd.nextInt(abc.length())));
            return sb.toString();
        } catch (Throwable t) {
            return "mode" + (int) (System.currentTimeMillis() % 100000);
        }
    }

    /** يعرض خطأ جوه نموذج الحساب من غير ما يقفل النافذة. */
    private void accErr(TextView err, String msg) {
        try {
            if (err == null) return;
            err.setText(msg == null ? "" : msg);
            err.setVisibility(View.VISIBLE);
        } catch (Throwable ignored) { }
    }

    /** ينفّذ إنشاء الحساب في خيط مستقل. */
    private void doRegister(final String email, final String name, final String pw,
                             final TextView err, final AlertDialog[] sheet) {
        try {
            busy = true;
            accErr(err, "⏳ بنعمل الحساب…");
            new Thread(() -> {
                Api.LoginResult r = null;
                String e = null;
                try { r = api.register(email, name, pw); }
                catch (Throwable t) {
                    logError("register: " + t);
                    e = "تعذّر الوصول للسيرفر — اتأكد من النت";
                }
                final Api.LoginResult rr = r;
                final String ee = e;
                ui.post(() -> {
                    busy = false;
                    if (rr != null && rr.ok) {
                        try { if (sheet != null && sheet[0] != null) sheet[0].dismiss(); }
                        catch (Throwable ignored) { }
                        onLoggedIn(rr);
                        toast("✨ اتعمل الحساب");
                    } else {
                        String m = (rr != null && rr.error != null && !rr.error.isEmpty())
                                ? rr.error : (ee != null ? ee : "فشل إنشاء الحساب — جرّب تاني");
                        accErr(err, m);
                    }
                });
            }).start();
        } catch (Throwable t) {
            busy = false;
            logError("register: " + t);
        }
    }

    /* ===================================================================
       تشخيص الأخطاء — عشان المستخدم يشوف السبب بدل «مفيش رد»
       =================================================================== */

    /** يستخرج رسالة الخطأ من حدث السيرفر (SSE). */
    private static String extractError(JSONObject ev) {
        if (ev == null) return "";
        try {
            String m = ev.optString("message", "");
            if (!m.isEmpty() && !m.startsWith("{")) return m;
            // بروتوكول بث AI: رسالة الخطأ بتبعت في errorText
            String et = ev.optString("errorText", "");
            if (!et.isEmpty()) return et;
            JSONObject e = ev.optJSONObject("error");
            if (e != null) {
                String em = e.optString("message", e.optString("detail", ""));
                if (!em.isEmpty()) return em;
                String code = e.optString("code", "");
                if (!code.isEmpty()) return code;
            }
            JSONObject d = ev.optJSONObject("data");
            if (d != null) {
                String dm = d.optString("message", "");
                if (!dm.isEmpty()) return dm;
                JSONObject de = d.optJSONObject("error");
                if (de != null) {
                    String dem = de.optString("message", "");
                    if (!dem.isEmpty()) return dem;
                }
            }
            JSONObject resp = ev.optJSONObject("response");
            if (resp != null) {
                JSONObject rerr = resp.optJSONObject("error");
                if (rerr != null) {
                    String rm = rerr.optString("message", "");
                    if (!rm.isEmpty()) return rm;
                }
            }
            String s = ev.optString("error", "");
            if (!s.isEmpty() && !s.startsWith("{")) return s;
        } catch (Throwable ignored) { }
        return "";
    }

    /** يحوّل خطأ تقني لرسالة واضحة للمستخدم. */
    private String friendlyError(String err) {
        String e = (err == null) ? "" : err.trim();
        if (e.isEmpty()) return "مفيش رد من السيرفر — اتأكد من الاتصال وجرّب تاني";
        String low = e.toLowerCase();
        try {
            if (low.startsWith("http 401") || low.startsWith("http 403"))
                return "الجلسة مش مصرّح بها — سجّل دخول تاني من الإعدادات";
            if (low.startsWith("http 413"))
                return "الطلب كبير جدًا على السيرفر (البرومبت طويل)";
            if (low.startsWith("http 429"))
                return "السيرفر طلب استراحة — استنى شوية وجرّب تاني";
            if (low.startsWith("http 404"))
                return "المحادثة مش موجودة على السيرفر";
            if (low.startsWith("http 5"))
                return "السيرفر واقع (خطأ داخلي) — جرّب تاني بعد شوية";
            if (low.startsWith("http 4"))
                return "السيرفر رفض الطلب: " + clip(errBody(e), 240);
            if (low.contains("unknownhost") || low.contains("unable to resolve host"))
                return "مفيش اتصال بالسيرفر — اتأكد من العنوان والنت";
            if (low.contains("timed out") || low.contains("timeout"))
                return "الاتصال بطيء والطلب خلص الوقت — جرّب تاني";
            if (low.contains("connection refused") || low.contains("failed to connect")
                    || low.contains("connectexception"))
                return "الاتصال اترفض — السيرفر مش شغال أو العنوان غلط";
            if (low.contains("ssl") || low.contains("certificate"))
                return "مشكلة شهادة السيرفر (SSL) — جرّب عنوان تاني";
            if (low.contains("stream was closed") || low.contains("closed"))
                return "البث اتقفل قبل ما يخلص — بنجيب الرد من السيرفر";
        } catch (Throwable ignored) { }
        return clip(e, 240);
    }

    /** جزء الرسالة اللي بعد كود HTTP (رد السيرفر). */
    private static String errBody(String e) {
        try {
            int i = e.indexOf(':');
            if (i > 0 && i + 1 < e.length()) return e.substring(i + 1).trim();
        } catch (Throwable ignored) { }
        return e;
    }

    /** هل الخطأ ده بسبب حجم البرومبت؟ (يعني ينفع نعيد الإرسال من غيره) */
    private boolean isTooBigForPrompt(String err, String sentText, boolean hasParts) {
        try {
            String low = (err == null) ? "" : err.toLowerCase();
            if (!low.startsWith("http 413") && !low.startsWith("http 400")
                    && !low.startsWith("http 422")) return false;
            if (hasParts) return true;          // البرومبت بيتحقن في الأجزاء دايمًا
            int len = (api == null) ? 0 : api.wireSize(sentText);
            return len > 40000;
        } catch (Throwable t) { return false; }
    }

    /* ===================================================================
       تشخيص الاتصال — عشان المستخدم يعرف سبب «مفيش رد»
       =================================================================== */

    /**
     * شاشة تشخيص الاتصال: حالة السيرفر + الجلسة + حجم البرومبت + آخر خطأ.
     * المستخدم كان بيستنى ردّ مبيردش وماعرفش السبب — دلوقتي كل حاجة واضحة.
     */
    /** حجم مجلد بالبايت (بيمشي على الملفات مرة واحدة). */
    private long dirSize(java.io.File f) {
        if (f == null || !f.exists()) return 0;
        if (f.isFile()) return f.length();
        long t = 0;
        java.io.File[] kids = f.listFiles();
        if (kids != null) for (java.io.File k : kids) t += dirSize(k);
        return t;
    }

    /** تقرير حالة المشروع كنص — بيتبني كله محليًا من غير أي شبكة. */
    private String projectStatusText() {
        StringBuilder sb = new StringBuilder();
        try {
            sb.append("📦 الإصدار: ").append(versionName())
              .append("  ·  كود ").append(versionCodeInt()).append('\n');
            try {
                android.content.pm.PackageInfo pi = getPackageManager().getPackageInfo(getPackageName(), 0);
                sb.append("🗓 آخر تحديث للتطبيق: ")
                  .append(android.text.format.DateFormat.format("yyyy-MM-dd HH:mm",
                          pi.lastUpdateTime)).append('\n');
            } catch (Throwable ignored) { }
            sb.append("🎨 الثيم: ").append(themeLabel(themeName()))
              .append("  ·  🌐 اللغة: ").append(langLabel(Tr.current())).append("\n\n");

            String srv = api == null ? "—" : api.server();
            sb.append("🌐 السيرفر: ").append(srv).append('\n');
            sb.append("🔑 الجلسة: ")
              .append(api != null && api.loggedIn() ? "✅ مسجّل" : "❌ غير مسجّل");
            if (api != null && api.loggedIn() && api.email() != null && !api.email().isEmpty())
                sb.append(" (").append(api.email()).append(')');
            sb.append("\n\n");

            int totalMsgs = 0;
            if (convs != null) for (Api.Conv c : convs) totalMsgs += Math.max(0, c.msgCount);
            sb.append("💬 المحادثات: ").append(convs == null ? 0 : convs.size())
              .append("  ·  الرسائل: ").append(totalMsgs).append('\n');

            java.io.File filesDir = getFilesDir();
            java.io.File msgDir = new java.io.File(filesDir, "msgs");
            sb.append("📁 ملفات محلية: ").append(localFiles == null ? 0 : localFiles.size())
              .append("  ·  حجم ملفات المحادثات: ").append(FileTools.human(dirSize(msgDir)))
              .append("  ·  إجمالي مساحة التطبيق: ").append(FileTools.human(dirSize(filesDir)))
              .append('\n');

            int errs = 0;
            try {
                java.io.File log = new java.io.File(filesDir, "errors.log");
                if (log.exists()) {
                    java.io.BufferedReader r = new java.io.BufferedReader(
                            new java.io.InputStreamReader(new java.io.FileInputStream(log), "UTF-8"));
                    try { while (r.readLine() != null) errs++; } finally { r.close(); }
                }
            } catch (Throwable ignored) { }
            sb.append("🐞 الأخطاء المسجلة: ").append(errs).append('\n');
            String last = lastErrorLine();
            if (!last.isEmpty()) sb.append("   آخر خطأ: ").append(last).append('\n');

            // الشبكة
            sb.append("📶 الشبكة: ").append(netType()).append('\n');

            // المساحة: مساحة التطبيق مقابل المتاح على الجهاز
            try {
                long used = dirSize(filesDir);
                java.io.File data = android.os.Environment.getDataDirectory();
                android.os.StatFs st = new android.os.StatFs(data.getPath());
                long free = st.getAvailableBytes();
                sb.append("💾 المساحة: التطبيق ").append(FileTools.human(used))
                  .append("  ·  المتاح على الجهاز ").append(FileTools.human(free)).append('\n');
            } catch (Throwable ignored) { }

            // أكبر 3 محادثات
            try {
                if (convs != null && convs.size() > 1) {
                    java.util.List<Api.Conv> top = new java.util.ArrayList<>(convs);
                    java.util.Collections.sort(top, (a, b) -> Integer.compare(b.msgCount, a.msgCount));
                    sb.append("📈 أكبر المحادثات: ");
                    for (int i = 0; i < Math.min(3, top.size()); i++) {
                        if (i > 0) sb.append(" · ");
                        String tt = top.get(i).title == null ? "بدون عنوان" : top.get(i).title;
                        if (tt.length() > 18) tt = tt.substring(0, 18) + "…";
                        sb.append(tt).append(" (").append(top.get(i).msgCount).append(')');
                    }
                    sb.append('\n');
                }
            } catch (Throwable ignored) { }

            int live = 0;
            if (runs != null) for (Run r : runs.values()) if (runIsLive(r)) live++;
            sb.append("\n⚙️ ردود شغالة الآن: ").append(live)
              .append("  ·  رسالة في الطابور: ").append(queuedText == null || queuedText.isEmpty() ? "لا" : "نعم")
              .append('\n');
            sb.append("🔔 الخدمة الأمامية: ")
              .append(RunService.isActive() ? "شغالة" : "متوقفة").append('\n');
        } catch (Throwable t) {
            sb.append("(تعذّر قراءة بعض البيانات: ").append(t).append(')');
        }
        return sb.toString();
    }

    /** نوع الاتصال الحالي (واي فاي / بيانات / بدون). */
    private String netType() {
        try {
            android.net.ConnectivityManager cm = (android.net.ConnectivityManager)
                    getSystemService(android.content.Context.CONNECTIVITY_SERVICE);
            android.net.NetworkInfo ni = cm == null ? null : cm.getActiveNetworkInfo();
            if (ni == null || !ni.isConnected()) return "❌ مفيش اتصال";
            int t = ni.getType();
            if (t == android.net.ConnectivityManager.TYPE_WIFI) return "✅ واي فاي";
            if (t == android.net.ConnectivityManager.TYPE_MOBILE) return "✅ بيانات";
            return "✅ متصل";
        } catch (Throwable t) {
            return "؟";
        }
    }

    /** يقيس زمن استجابة السيرفر بالمللي ثانية (في الخلفية). */
    private void pingServerAsync(final TextView out) {
        if (out == null) return;
        out.setText("⏱ بفحص السيرفر…");
        new Thread(() -> {
            long t0 = System.currentTimeMillis();
            String res;
            try {
                String base = api == null ? "" : api.server();
                if (base == null || base.isEmpty()) {
                    res = "❌ مفيش عنوان سيرفر";
                } else {
                    java.net.HttpURLConnection c =
                            (java.net.HttpURLConnection) new java.net.URL(base).openConnection();
                    c.setConnectTimeout(8000);
                    c.setReadTimeout(8000);
                    c.setRequestMethod("HEAD");
                    int code = c.getResponseCode();
                    long ms = System.currentTimeMillis() - t0;
                    c.disconnect();
                    res = "✅ السيرفر رد " + code + " في " + ms + " مللي";
                }
            } catch (Throwable t) {
                long ms = System.currentTimeMillis() - t0;
                res = "❌ فشل الاتصال بعد " + ms + " مللي (" + t.getClass().getSimpleName() + ")";
                Diag.e("pingServer", t);
            }
            final String r = res;
            ui.post(() -> out.setText(r));
        }).start();
    }

    /** تنظيف: سجل الأخطاء + الكاش المؤقت (ما يمسش المحادثات ولا الملفات). */
    private void cleanTemps() {
        try {
            int n = 0;
            java.io.File log = new java.io.File(getFilesDir(), "errors.log");
            if (log.exists() && log.delete()) n++;
            java.io.File cache = getCacheDir();
            java.io.File[] kids = cache == null ? null : cache.listFiles();
            if (kids != null) for (java.io.File k : kids) if (dirDelete(k)) n++;
            toast("🧹 اتنضف " + n + " عنصر");
            showProjectStatus();
        } catch (Throwable t) {
            Diag.e("cleanTemps", t);
            toast("⚠ " + t);
        }
    }

    private boolean dirDelete(java.io.File f) {
        if (f == null || !f.exists()) return false;
        if (f.isDirectory()) {
            java.io.File[] kids = f.listFiles();
            if (kids != null) for (java.io.File k : kids) dirDelete(k);
        }
        return f.delete();
    }

    private void showProjectStatus() {
        try {
            LinearLayout box = new LinearLayout(this);
            box.setOrientation(LinearLayout.VERTICAL);

            TextView info = new TextView(this);
            info.setText(projectStatusText());
            info.setTextSize(11.5f);
            info.setTextColor(cText2());
            info.setLineSpacing(dp(3), 1f);
            info.setTextIsSelectable(true);
            info.setPadding(dp(2), dp(2), dp(2), dp(6));
            box.addView(info);

            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setPadding(0, dp(10), 0, 0);

            final TextView pingOut = new TextView(this);
            pingOut.setText("⏱ لسه ما فحصتش السيرفر");
            pingOut.setTextSize(11.5f);
            pingOut.setTextColor(cMuted());
            pingOut.setPadding(dp(12), dp(8), dp(12), dp(8));
            try { pingOut.setBackgroundResource(R.drawable.bg_input_field); } catch (Throwable ignored) { }
            box.addView(pingOut);

            TextView b0 = diagButton("⏱ فحص السيرفر");
            b0.setOnClickListener(v -> pingServerAsync(pingOut));
            row.addView(b0, new LinearLayout.LayoutParams(0, dp(44), 1f));

            TextView b1 = diagButton("🔄 تحديث");
            b1.setOnClickListener(v -> showProjectStatus());
            LinearLayout.LayoutParams lp1 = new LinearLayout.LayoutParams(0, dp(44), 1f);
            lp1.setMarginStart(dp(8));
            row.addView(b1, lp1);

            TextView b2 = diagButton("🧹 تنظيف");
            b2.setOnClickListener(v -> cleanTemps());
            LinearLayout.LayoutParams lp2 = new LinearLayout.LayoutParams(0, dp(44), 1f);
            lp2.setMarginStart(dp(8));
            row.addView(b2, lp2);
            box.addView(row);

            showSheet("📊", "حالة المشروع",
                    "ملخص سريع للتطبيق: النسخة · الاتصال · البيانات · الأخطاء.",
                    null, box, "📋 نسخ التقرير", () -> copyText(projectStatusText()),
                    "🐞 السجل", () -> showErrors());
        } catch (Throwable t) {
            logError("projectStatus: " + t);
            toast("⚠ " + t);
        }
    }

    private void showDiagnostics() {
        try {
            LinearLayout box = new LinearLayout(this);
            box.setOrientation(LinearLayout.VERTICAL);

            TextView info = new TextView(this);
            info.setText(diagInfo());
            info.setTextSize(11f);
            info.setTextColor(cMuted());
            info.setLineSpacing(dp(2), 1f);
            info.setTextIsSelectable(true);
            info.setPadding(dp(2), dp(2), dp(2), dp(10));
            box.addView(info);

            final TextView status = new TextView(this);
            status.setText("اضغط «🔎 فحص الاتصال» عشان تعرف السيرفر شغال ولا لأ.");
            status.setTextSize(12f);
            status.setTextColor(cText2());
            status.setLineSpacing(dp(3), 1f);
            status.setPadding(dp(12), dp(10), dp(12), dp(10));
            try { status.setBackgroundResource(R.drawable.bg_input_field); }
            catch (Throwable ignored) { }
            box.addView(status);

            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(android.view.Gravity.CENTER_VERTICAL);
            row.setPadding(0, dp(12), 0, 0);

            TextView b1 = diagButton("🔎 فحص الاتصال");
            b1.setOnClickListener(v -> runPing(status));
            row.addView(b1, new LinearLayout.LayoutParams(0, dp(44), 1f));

            TextView b2 = diagButton("🧪 اختبار الرد");
            b2.setOnClickListener(v -> runModelTest(status));
            LinearLayout.LayoutParams lp2 = new LinearLayout.LayoutParams(0, dp(44), 1f);
            lp2.setMarginStart(dp(10));
            row.addView(b2, lp2);
            box.addView(row);

            showSheet("🩺", "تشخيص الاتصال",
                    "بنتحقق من السيرفر والجلسة والرد — عشان تعرف السبب بالظبط.",
                    null, box, "📋 نسخ التقرير", () -> copyText(diagReport()),
                    "🐞 السجل", () -> showErrors());
        } catch (Throwable t) {
            logError("diagnostics: " + t);
            toast("⚠ " + t);
        }
    }

    /** زر صغير بنفس ستايل أزرار التطبيق. */
    private TextView diagButton(String label) {
        // الزر الموحّد — نفس شكل كل أزرار التطبيق
        TextView t = UiKit.btn(this, label, UiKit.BTN_PRIMARY);
        return t == null ? new TextView(this) : t;
    }

    /** ملخص سريع: السيرفر · الجلسة · البرومبت · آخر خطأ. */
    private String diagInfo() {
        StringBuilder sb = new StringBuilder();
        try {
            String server = (api == null) ? "?" : api.server();
            sb.append("🌐 السيرفر: ").append(server).append('\n');
            sb.append("🔒 النقل: ").append(server.toLowerCase().startsWith("https://")
                    ? "HTTPS" : "HTTP غير مشفّر — يلزم عنوان HTTPS موثوق").append('\n');
            boolean logged = (api != null && api.loggedIn());
            sb.append("🔑 الجلسة: ").append(logged ? "✅ مسجّل دخول" : "❌ مش مسجّل دخول");
            if (logged && api != null && api.email() != null && !api.email().isEmpty())
                sb.append(" (").append(api.email()).append(')');
            sb.append('\n');
            String build = prefs.getString("buildPrompt", AgentPrompt.DEFAULT_BUILD_PROMPT);
            String core = prefs.getString("corePrompt", AgentPrompt.DEFAULT_CORE_PROMPT);
            sb.append("📝 برومبت البناء: ").append(promptStats(build)).append('\n');
            sb.append("🎭 برومبت النظام: ").append(promptStats(core)).append('\n');
            boolean always = prefs.getBoolean("promptAlways", false);
            sb.append("⚡ برومبت البناء مع كل رسالة: ")
              .append(always ? "نعم" : "لأ (بس عند طلب بناء)").append('\n');
            int total = (build == null ? 0 : build.length()) + (core == null ? 0 : core.length());
            sb.append("📦 حجم البرومبت الكلي: ").append(total).append(" حرف");
            if (total > 40000) sb.append("  ⚠ كبير — السيرفر ممكن يرفضه");
            sb.append('\n');
            String last = lastErrorLine();
            sb.append("🐞 آخر خطأ: ").append(last.isEmpty() ? "مفيش أخطاء مسجلة" : last);
        } catch (Throwable t) {
            sb.append("(تعذّر قراءة المعلومات: ").append(t).append(')');
        }
        return sb.toString();
    }

    /** آخر سطر خطأ في السجل — مختصر. */
    private String lastErrorLine() {
        try {
            java.io.File f = new java.io.File(getFilesDir(), "errors.log");
            if (!f.exists()) return "";
            java.io.BufferedReader r = new java.io.BufferedReader(
                    new java.io.InputStreamReader(new java.io.FileInputStream(f), "UTF-8"));
            String ln, last = "";
            while ((ln = r.readLine()) != null) {
                if (!ln.trim().isEmpty()) last = ln;
            }
            r.close();
            return clip(last, 150);
        } catch (Throwable t) { return ""; }
    }

    /** تقرير كامل — يتنسخ ويتحدَّث مع المشكلة. */
    private String diagReport() {
        StringBuilder sb = new StringBuilder();
        try {
            sb.append("=== تشخيص ModeAgent ").append(versionName()).append(" ===\n");
            sb.append(diagInfo()).append("\n\n--- آخر سطور السجل ---\n");
            String[] ls = readErrors().split("\n");
            int from = Math.max(0, ls.length - 15);
            for (int i = from; i < ls.length; i++) sb.append(ls[i]).append('\n');
        } catch (Throwable t) {
            sb.append("(خطأ: ").append(t).append(')');
        }
        return sb.toString();
    }

    /** فحص الاتصال بالسيرفر (GET /v1/conversations) + قياس الوقت. */
    private void runPing(final TextView status) {
        try {
            status.setText("⏳ بنفحص السيرفر…");
            new Thread(() -> {
                String out;
                try {
                    Net.Resp r = (api == null) ? null : api.ping();
                    out = describePing(r);
                } catch (Throwable t) {
                    out = "❌ " + friendlyError(String.valueOf(t));
                }
                final String res = out;
                ui.post(() -> {
                    try { if (status != null) status.setText(res); }
                    catch (Throwable ignored) { }
                });
            }).start();
        } catch (Throwable t) { logError("ping: " + t); }
    }

    /** يحوّل رد الفحص لرسالة مفهومة للمستخدم. */
    private String describePing(Net.Resp r) {
        if (r == null) return "❌ مفيش اتصال بالشبكة";
        String ms = r.headers.get("ms");
        String tm = (ms == null) ? "" : ("⏱ " + ms + " ms\n");
        String requestId = firstNonEmpty(r.headers.get("x-request-id"),
                r.headers.get("request-id"), r.headers.get("cf-ray"));
        String trace = requestId.isEmpty() ? "" : ("معرّف الطلب: " + clip(requestId, 100) + "\n");
        if (r.code == -1) return "❌ الاتصال بالسيرفر فشل\n" + tm + friendlyError(r.body);
        if (r.code == 401)
            return "❌ رفض المصادقة (401) — تحقّق من الجلسة أو سجّل دخولًا من جديد\n" + tm + trace;
        if (r.code == 403)
            return "⛔ السيرفر منع هذا الطلب (403) — افحص صلاحية الحساب وسياسة الوصول؛ لا تغيّر هوية الجهاز لتجاوز المنع\n"
                    + tm + trace + clip(errBody(r.body), 220);
        if (r.code == 429) {
            String retry = r.headers.get("retry-after");
            String wait = retry == null || retry.trim().isEmpty() ? ""
                    : ("تعليمات Retry-After: " + clip(retry, 40) + "\n");
            return "⏳ حدّ المعدل (429) — أوقف المحاولات المتكررة واتبع تعليمات السيرفر\n"
                    + wait + tm + trace + clip(errBody(r.body), 220);
        }
        if (r.ok()) return "✅ السيرفر شغال (" + r.code + ") والجلسة مقبولة\n" + tm + trace;
        return "⚠ السيرفر رد بكود " + r.code + "\n" + tm + trace + clip(errBody(r.body), 220);
    }

    /**
     * اختبار فعلي للرد: محادثة مؤقتة + رسالة قصيرة + قراءة أول رد.
     * بيقول للمستخدم إن المشكلة في الشبكة ولا في الموديل نفسه.
     */
    private void runModelTest(final TextView status) {
        try {
            if (api == null || !api.loggedIn()) {
                status.setText("❌ لازم تكون مسجّل دخول الأول (من الإعدادات)");
                return;
            }
            status.setText("⏳ بنبعت رسالة اختبار للموديل…");
            new Thread(() -> {
                String out;
                try {
                    String cid = api.newConversation();
                    if (cid == null || cid.isEmpty()) {
                        out = "❌ السيرفر رفض إنشاء محادثة اختبار";
                    } else {
                        out = modelTest(cid);
                        try { api.deleteConversation(cid); } catch (Throwable ignored) { }
                    }
                } catch (Throwable t) {
                    out = "❌ " + friendlyError(String.valueOf(t));
                }
                final String res = out;
                ui.post(() -> {
                    try { if (status != null) status.setText(res); }
                    catch (Throwable ignored) { }
                });
            }).start();
        } catch (Throwable t) { logError("modelTest: " + t); }
    }

    /** يبعت رسالة قصيرة ويقرا أول رد — من غير ما يلمس محادثات المستخدم. */
    private String modelTest(String cid) {
        long t0 = System.currentTimeMillis();
        StringBuilder txt = new StringBuilder();
        boolean err = false;
        String errMsg = "";
        try {
            Net.Stream st = api.sendStream(cid, "رد بكلمة واحدة بس: تمام", false);
            try {
                String line;
                while ((line = st.reader.readLine()) != null) {
                    if (System.currentTimeMillis() - t0 > 60000) {
                        errMsg = "⏱ الوقت خلص من غير ما يرد";
                        break;
                    }
                    String pl = line.trim();
                    if (pl.startsWith("data:")) pl = pl.substring(5).trim();
                    if (pl.isEmpty() || pl.startsWith(":") || pl.startsWith("event:")
                            || pl.startsWith("id:")) continue;
                    if ("[DONE]".equals(pl)) break;
                    try {
                        JSONObject ev = new JSONObject(pl);
                        String type = ev.optString("type");
                        if ("error".equals(type) || "failed".equals(type)
                                || "response.failed".equals(type)) {
                            err = true;
                            errMsg = clip(extractError(ev), 200);
                            break;
                        }
                        String d = ev.optString("delta", "");
                        if (!d.isEmpty()) txt.append(d);
                    } catch (Exception ignored) { }
                }
            } finally {
                try { st.close(); } catch (Throwable ignored) { }
            }
        } catch (Throwable t) {
            return "❌ " + friendlyError(String.valueOf(t));
        }
        long ms = System.currentTimeMillis() - t0;
        if (err) return "❌ السيرفر رفض رسالة الاختبار\n" + errMsg;
        if (txt.toString().trim().isEmpty())
            return "⚠ السيرفر قبل الطلب بس مفيش رد (" + ms + " ms)\n" + errMsg;
        return "✅ الموديل ردّ خلال " + ms + " ms\n📝 «"
                + clip(txt.toString().trim(), 120) + "»";
    }

    /** إحصاء نص البرومبت: حروف + سطور. */
    private static String promptStats(String t) {
        if (t == null) t = "";
        int lines = t.isEmpty() ? 0 : t.split("\n", -1).length;
        return t.length() + " حرف · " + lines + " سطر";
    }

    /**
     * محرّر البرومبت — نافذة موحّدة فيها الحقل + عدّاد مباشر + استعادة الافتراضي.
     * كان AlertDialog افتراضي بحقل واحد من غير توضيح ولا عدّاد.
     */

    /* ---------------- التكاملات في الإعدادات ---------------- */

    /** يحمّل قائمة التكاملات من السيرفر ويعرضها داخل الإعدادات. */
    private void loadIntegrationRows(final LinearLayout group) {
        if (group == null) return;
        if (api == null || !api.loggedIn()) {
            group.addView(settingRow("ℹ️", "سجّل دخول الأول", "التكاملات محتاجة حساب", null, false, null));
            return;
        }
        setStatus("بجيب التكاملات…");
        new Thread(() -> {
            final List<Api.Integration> list = api.integrations();
            ui.post(() -> {
                setStatus(null);
                try {
                    // نمسح الصفوف القديمة (أول صفين هما العنوان والفاصل)
                    while (group.getChildCount() > 2)
                        group.removeViewAt(group.getChildCount() - 1);
                    if (list == null || list.isEmpty()) {
                        if (!api.integrationsFetchSuccessful()) {
                            group.addView(settingRow("⚠️", "تعذّر التحقق من التكاملات",
                                    "الحالة غير معروفة؛ أعد المحاولة قبل بدء ربط جديد",
                                    null, true, () -> loadIntegrationRows(group)));
                            return;
                        }
                        group.addView(settingRow("ℹ️", "مفيش تكاملات",
                                "السيرفر مش راجع تكاملات حاليًا", null, false, null));
                        return;
                    }

                    java.util.Collections.sort(list, new java.util.Comparator<Api.Integration>() {
                        @Override public int compare(Api.Integration a, Api.Integration b) {
                            if (a.connected != b.connected) return a.connected ? -1 : 1;
                            String an = a.name == null ? "" : a.name;
                            String bn = b.name == null ? "" : b.name;
                            return an.compareToIgnoreCase(bn);
                        }
                    });

                    // ===== حقل بحث مرتّب: أيقونة + حقل + عدّاد جوّه + زر مسح =====
                    // العدّاد بقى جوّه نفس الصف (مش سطر لوحده) والصفوف ليها هوامش،
                    // وفيه فلترة سريعة (الكل / مربوط / متاح) وتظليل لكلمة البحث.
                    final Runnable[] renderRef = new Runnable[1];

                    LinearLayout searchBox = new LinearLayout(this);
                    searchBox.setOrientation(LinearLayout.HORIZONTAL);
                    searchBox.setGravity(android.view.Gravity.CENTER_VERTICAL);
                    searchBox.setPadding(dp(13), 0, dp(6), 0);
                    try { searchBox.setBackgroundResource(R.drawable.bg_search); } catch (Throwable ignored) {}
                    LinearLayout.LayoutParams sbp = new LinearLayout.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT, dp(50));
                    sbp.setMarginStart(dp(4));
                    sbp.setMarginEnd(dp(4));
                    sbp.bottomMargin = dp(8);
                    searchBox.setLayoutParams(sbp);

                    ImageView sIcon = new ImageView(this);
                    sIcon.setImageResource(R.drawable.ic_search);
                    sIcon.setColorFilter(cMuted2());
                    sIcon.setContentDescription("بحث");
                    LinearLayout.LayoutParams sip = new LinearLayout.LayoutParams(dp(18), dp(18));
                    sIcon.setLayoutParams(sip);
                    searchBox.addView(sIcon);

                    final EditText search = new EditText(this);
                    search.setHint("دوّر على تطبيق…");
                    search.setSingleLine(true);
                    search.setBackgroundColor(android.graphics.Color.TRANSPARENT);
                    search.setTextColor(cText());
                    search.setHintTextColor(cMuted2());
                    search.setTextSize(13.5f);
                    search.setPadding(dp(10), 0, dp(6), 0);
                    search.setImeOptions(android.view.inputmethod.EditorInfo.IME_ACTION_SEARCH);
                    LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(0,
                            ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
                    search.setLayoutParams(slp);
                    searchBox.addView(search);

                    final TextView countInline = new TextView(this);
                    countInline.setTextColor(cMuted2());
                    countInline.setTextSize(10.5f);
                    countInline.setMaxLines(1);
                    LinearLayout.LayoutParams cip = new LinearLayout.LayoutParams(
                            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                    cip.setMarginEnd(dp(4));
                    countInline.setLayoutParams(cip);
                    searchBox.addView(countInline);

                    final ImageButton sClear = new ImageButton(this);
                    sClear.setImageResource(R.drawable.ic_close);
                    sClear.setColorFilter(cMuted2());
                    try { sClear.setBackgroundResource(R.drawable.bg_icon_btn); } catch (Throwable ignored) {}
                    sClear.setPadding(dp(7), dp(7), dp(7), dp(7));
                    sClear.setContentDescription("مسح البحث");
                    sClear.setVisibility(View.GONE);
                    sClear.setFocusable(false);
                    LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(dp(30), dp(30));
                    sClear.setLayoutParams(clp);
                    searchBox.addView(sClear);
                    safeClick(sClear, () -> { if (search != null) search.setText(""); });

                    group.addView(searchBox);

                    // ===== فلترة سريعة =====
                    final String[] filters = {"الكل", "✅ مربوط", "🔗 متاح"};
                    final int[] filterMode = {0};
                    final List<TextView> fChips = new ArrayList<>();
                    LinearLayout filterRow = new LinearLayout(this);
                    filterRow.setOrientation(LinearLayout.HORIZONTAL);
                    for (int i = 0; i < filters.length; i++) {
                        final int idx = i;
                        TextView chip = voiceChip(filters[i], i == 0);
                        chip.setOnClickListener(v -> {
                            filterMode[0] = idx;
                            for (int k = 0; k < fChips.size(); k++)
                                paintVoiceChip(fChips.get(k), k == idx);
                            if (renderRef[0] != null) renderRef[0].run();
                        });
                        fChips.add(chip);
                        filterRow.addView(chip);
                    }
                    LinearLayout.LayoutParams frp = new LinearLayout.LayoutParams(
                            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                    frp.setMarginStart(dp(4));
                    frp.bottomMargin = dp(8);
                    filterRow.setLayoutParams(frp);
                    group.addView(filterRow);

                    // ===== النتائج في كارت واحد مرتّب =====
                    final LinearLayout rows = new LinearLayout(this);
                    rows.setOrientation(LinearLayout.VERTICAL);
                    rows.setPadding(dp(5), dp(5), dp(5), dp(5));
                    try { rows.setBackgroundResource(R.drawable.bg_card); } catch (Throwable ignored) {}
                    group.addView(rows);

                    final Runnable render = new Runnable() {
                        @Override public void run() {
                            try {
                                String q = search.getText().toString().trim().toLowerCase();
                                rows.removeAllViews();
                                int shown = 0;
                                for (final Api.Integration g : list) {
                                    String hay = ((g.name == null ? "" : g.name) + " "
                                            + (g.description == null ? "" : g.description) + " "
                                            + (g.category == null ? "" : g.category) + " "
                                            + (g.id == null ? "" : g.id)).toLowerCase();
                                    if (!q.isEmpty() && !hay.contains(q)) continue;
                                    if (filterMode[0] == 1 && !g.connected) continue;
                                    if (filterMode[0] == 2 && g.connected) continue;
                                    if (shown > 80) break;
                                    // فاصل بين الصفوف بس — من غير فاصل فوق أول صف
                                    if (shown > 0) rows.addView(dividerRow());
                                    shown++;
                                    // ===== نتذكر الربط حتى لو السيرفر لسه ما ردّش =====
                                    boolean conn = g.connected || isConnRemembered(g.id);
                                    String desc = conn
                                            ? ("جاهز للوكيل" + (g.account == null || g.account.isEmpty() ? "" : " · " + g.account))
                                            : (g.description == null || g.description.isEmpty()
                                                    ? "غير مربوط — اضغط للربط" : g.description);
                                    rows.addView(settingRow(providerIcon(g.id, g.icon),
                                            (g.iconUrl == null) ? "" : g.iconUrl,
                                            highlightMatch(providerLabel(g.id, g.name), q),
                                            desc,
                                            conn ? "✅ جاهز · مربوط" : null, true,
                                            () -> onIntegrationTap(g)));
                                }
                                if (shown == 0) {
                                    rows.addView(settingRow("ℹ️", "مفيش نتائج", "جرّب كلمة تانية",
                                            null, false, null));
                                }
                                setTxt(countInline, q.isEmpty()
                                        ? (list.size() + " تطبيق")
                                        : (shown + " نتيجة"));
                                sClear.setVisibility(q.isEmpty() ? View.GONE : View.VISIBLE);
                            } catch (Throwable t) { logError("integrRows: " + t); }
                        }
                    };
                    renderRef[0] = render;
                    search.addTextChangedListener(new android.text.TextWatcher() {
                        @Override public void beforeTextChanged(CharSequence s, int a, int b, int c) {}
                        @Override public void onTextChanged(CharSequence s, int a, int b, int c) {}
                        @Override public void afterTextChanged(android.text.Editable s) { render.run(); }
                    });
                    // البحث من الكيبورد يقفل الكيبورد ويحدّث النتائج
                    try {
                        search.setOnEditorActionListener((v, actionId, ev) -> {
                            try {
                                android.view.inputmethod.InputMethodManager imm =
                                        (android.view.inputmethod.InputMethodManager)
                                                getSystemService(INPUT_METHOD_SERVICE);
                                if (imm != null) imm.hideSoftInputFromWindow(v.getWindowToken(), 0);
                            } catch (Throwable ignored) { }
                            render.run();
                            return true;
                        });
                    } catch (Throwable ignored) { }
                    render.run();

                    group.addView(dividerRow());
                    group.addView(settingRow("➕", "أضف تكامل مخصص",
                            "أي منصة تانية — اكتب اسمها والسيرفر بيجيب رابط الربط",
                            null, true, this::addCustomIntegration));
                    group.addView(dividerRow());
                    group.addView(settingRow("🔄", "تحديث القائمة", null, null, false,
                            () -> loadIntegrationRows(group)));
                } catch (Throwable t) { logError("integrations: " + t); }
            });
        }).start();
    }

    /** إضافة تكامل مخصص بأي اسم — السيرفر بيجيب له رابط تفويض. */
    private void addCustomIntegration() {
        showInput("➕", "أضف تكامل",
                "اكتب اسم المنصة؛ لو السيرفر عارفها هيفتح لك صفحة الربط فورًا.",
                "اسم المنصة (مثال: gitlab)", "", "اربط", val -> {
                    String slug = val == null ? "" : val.trim();
                    if (slug.isEmpty()) { toast("اكتب اسم المنصة"); return; }
                    startConnect(slug, currentConv == null ? "" : currentConv.id, "", "");
                });
    }

    /** ضغطة على تكامل: ربط أو فصل. */
    /** ضغطة على تكامل: ربط أو فصل. */
    private void onIntegrationTap(final Api.Integration g) {
        if (g.connected) {
            showSheetDanger("🔓", "فصل " + providerLabel(g.id, g.name) + "؟",
                    "الوكيل هيقدر يسيب يستخدم الحساب ده.",
                    null, "فصل", () -> {
                        setStatus("بنفصل التكامل…");
                        new Thread(() -> {
                            final boolean ok = api.disconnect(g.id);
                            ui.post(() -> {
                                setStatus(null);
                                if (ok) rememberConn(g.id, false);
                                toast(ok ? "✅ اتفصل" : "❌ فشل الفصل");
                                showSettings();
                            });
                        }).start();
                    });
            return;
        }
        setStatus("بنتأكد من حالة الربط…");
        new Thread(() -> {
            final int status = api == null ? -1 : api.appConnectionStatus(g.id);
            ui.post(() -> {
                setStatus(null);
                if (status == 1) {
                    toast("✅ التكامل مربوط بالفعل");
                    showSettings();
                } else if (status < 0) {
                    toast("تعذّر التحقق من الحالة؛ حدّث القائمة قبل محاولة الربط");
                    showSettings();
                } else {
                    startConnect(g.id, currentConv == null ? "" : currentConv.id, "", g.authUrl);
                }
            });
        }).start();
    }

    /* ===================================================================
       الملفات: كارت في الشات + تنزيل بشريط تقدم + تثبيت
       =================================================================== */

    private void bindFileCard(View cv, final Msg m) {
        TextView icon = vv(cv, R.id.mfIcon);
        TextView name = vv(cv, R.id.mfName);
        TextView size = vv(cv, R.id.mfSize);
        TextView open = vv(cv, R.id.mfOpen);
        TextView share = vv(cv, R.id.mfShare);
        TextView more = vv(cv, R.id.mfMore);

        setTxt(icon, fileIcon(m.fileName));
        setTxt(name, m.fileName);
        setTxt(size, m.fileSize > 0 ? human(m.fileSize) : "جاهز للفتح");

        final String cid = fileCidOf(m);
        final String aid = m.fileAid == null ? "" : m.fileAid;
        final String fn = m.fileName == null ? "" : m.fileName;

        boolean apk = fn.toLowerCase().endsWith(".apk");
        if (open != null) {
            open.setText(FileTools.openLabel(fn));
            // زر primari للتطبيقات، وعادي لغيرها
            try {
                open.setBackgroundResource(apk ? R.drawable.bg_neon_pill : R.drawable.bg_chip);
                open.setTextColor(apk ? themeColor("cOnBrand", 0xFF04120C)
                        : themeColor("cText", 0xFFEDF3FB));
            } catch (Throwable ignored) {}
            open.setOnClickListener(v -> fetchFile(cv, cid, aid, fn, "open"));
        }
        if (share != null) share.setOnClickListener(v -> fetchFile(cv, cid, aid, fn, "share"));
        if (more != null) more.setOnClickListener(v -> fileMenu(cv, cid, aid, fn));

        File local = localFiles.get(keyOf(cid, fn));
        if (local != null && local.exists())
            setTxt(size, human(local.length()) + " · موجود على الجهاز");
    }

    /**
     * فهرس الملفات المنزّلة — بيتحفظ على الجهاز عشان الملف يظهر «موجود عندك»
     * فورًا حتى بعد ما التطبيق يقفل، من غير ما ينزّل تاني.
     */
    private void saveLocalIndex() {
        try {
            JSONArray arr = new JSONArray();
            for (java.util.Map.Entry<String, File> e : localFiles.entrySet()) {
                File f = e.getValue();
                if (f == null || !f.exists()) continue;
                JSONObject o = new JSONObject();
                o.put("k", e.getKey());
                o.put("p", f.getAbsolutePath());
                arr.put(o);
            }
            prefs.edit().putString("localfiles", arr.toString()).apply();
        } catch (Throwable ignored) { }
    }

    /** قراءة فهرس الملفات المنزّلة من الكاش. */
    private void loadLocalIndex() {
        try {
            String s = prefs.getString("localfiles", "");
            if (s == null || s.isEmpty()) return;
            JSONArray arr = new JSONArray(s);
            for (int i = 0; i < arr.length(); i++) {
                JSONObject o = arr.optJSONObject(i);
                if (o == null) continue;
                String k = o.optString("k");
                String p = o.optString("p");
                if (k.isEmpty() || p.isEmpty()) continue;
                File f = new File(p);
                if (f.exists()) localFiles.put(k, f);
            }
        } catch (Throwable ignored) { }
    }

    /** مفتاح التخزين المحلي. */
    private static String keyOf(String cid, String name) {
        return (cid == null ? "" : cid) + "#" + (name == null ? "" : name);
    }

    /** المحادثة اللي فيها الملف. */
    private String fileCidOf(Msg m) {
        if (m.fileCid != null && !m.fileCid.isEmpty()) return m.fileCid;
        return currentConv != null ? currentConv.id : "";
    }

    /**
     * تنزيل تلقائي فور وصول كارت ملف من الوكيل — من غير ما المستخدم يدوس.
     * بيعيد المحاولة 5 مرات (Api.downloadWithProgress) فبيشتغل على شبكة ضعيفة،
     * والملف بيتحفظ محليًا فالكارت يبقى «موجود على الجهاز» جاهز للفتح/التثبيت.
     */
    private void autoDownloadFile(final String cid, final String aid, final String name) {
        if (cid == null || cid.isEmpty() || name == null || name.isEmpty()) return;
        if (localFiles.containsKey(keyOf(cid, name))) return;      // موجود
        new Thread(() -> {
            try {
                File local = localFiles.get(keyOf(cid, name));
                if (local != null && local.exists()) return;
                fetchFile(null, cid, aid, name, "download");
            } catch (Throwable ignored) { }
        }, "auto-dl").start();
    }

    /**
     * ينزّل الملف (لو مش موجود) ويحدّث شريط تقدّم صغير جوّه الكارت،
     * وبعدين ينفّذ المطلوب: فتح / تثبيت / مشاركة.
     */
    private void fetchFile(final View card, final String cid, final String aid0,
                           final String name, final String action) {
        if (cid == null || cid.isEmpty()) { toast("افتح المحادثة الأول"); return; }
        final String fn = (name == null || name.isEmpty()) ? "ملف" : name;
        final String key = keyOf(cid, fn);

        File local = localFiles.get(key);
        if (local != null && local.exists()) { doFileAction(action, local, fn); return; }

        final android.widget.ProgressBar bar = progressOf(card);
        final TextView st = statusOf(card);
        if (bar != null) { bar.setVisibility(View.VISIBLE); bar.setProgress(0); }
        if (st != null) { st.setVisibility(View.VISIBLE); setTxt(st, "⏳ بنحمّل…"); }

        new Thread(() -> {
            String aid = aid0;
            String url = "", alt = "";
            // السيرفر بيدي روابط التحميل الجاهزة — بنستخدمها + رابط بديل
            try {
                for (Api.FileInfo fi : api.fileInfos(cid)) {
                    if (!fn.equals(fi.name)) continue;
                    if (aid == null || aid.isEmpty()) aid = fi.aid;
                    url = fi.url;
                    alt = fi.directUrl;
                    if (alt.isEmpty()) alt = fi.fullUrl;
                    break;
                }
            } catch (Throwable ignored) {}
            if (aid == null || aid.isEmpty()) {
                try { aid = api.fileId(cid, fn); } catch (Throwable t) { aid = ""; }
            }
            if (aid == null || aid.isEmpty()) {
                ui.post(() -> {
                    if (bar != null) bar.setVisibility(View.GONE);
                    if (st != null) { st.setVisibility(View.VISIBLE); setTxt(st, "⚠ مش لاقي الملف على السيرفر"); }
                });
                return;
            }
            final String aidF = aid;
            final String urlF = url;
            final String altF = alt;
            File f = null;
            try {
                String primary = urlF.isEmpty() ? Api.fileUrl(api.server(), cid, aidF) : urlF;
                String backup = altF.isEmpty() ? Api.fileUrl(api.server(), cid, aidF) : altF;
                f = api.downloadWithProgress(primary, fn, this,
                        (done, total) -> ui.post(() -> {
                            int p = total > 0 ? (int) (done * 100 / total) : 0;
                            if (bar != null) {
                                if (total > 0) bar.setProgress(p);
                                else bar.setProgress((int) Math.min(95, done / 4096));
                            }
                            if (st != null) {
                                String tail = total > 0 ? (" " + p + "% · ") : "";
                                setTxt(st, "⏳ بنحمّل…" + tail + human(done));
                            }
                        }), backup);
            } catch (Throwable t) {
                f = null;
            }
            final File ff = f;
            ui.post(() -> {
                if (ff == null || !ff.exists()) {
                    if (bar != null) bar.setVisibility(View.GONE);
                    if (st != null) { st.setVisibility(View.VISIBLE); setTxt(st, "⚠ فشل التحميل — الرابط مش متاح أو الملف اتمسح من السيرفر"); }
                    toast("❌ فشل التحميل — جرّب تاني");
                    return;
                }
                localFiles.put(key, ff);
                saveLocalIndex();
                if (bar != null) { bar.setProgress(100); bar.setVisibility(View.GONE); }
                if (st != null) { st.setVisibility(View.VISIBLE); setTxt(st, "✅ جاهز داخل التطبيق · " + human(ff.length())); }
                if (!"download".equals(action)) doFileAction(action, ff, fn);
            });
        }).start();
    }

    /** شريط التقدّم جوّه الكارت (لو موجود). */
    private android.widget.ProgressBar progressOf(View card) {
        if (card == null) return null;
        View v = vv(card, R.id.mfProgress);
        if (v instanceof android.widget.ProgressBar) return (android.widget.ProgressBar) v;
        v = vv(card, R.id.fiProgress);
        if (v instanceof android.widget.ProgressBar) return (android.widget.ProgressBar) v;
        return null;
    }

    /** سطر الحالة جوّه الكارت (لو موجود). */
    private TextView statusOf(View card) {
        if (card == null) return null;
        TextView t = vv(card, R.id.mfStatus);
        if (t != null) return t;
        t = vv(card, R.id.fiStatus);
        if (t != null) return t;
        return vv(card, R.id.fiSub);
    }

    /** تنفيذ الإجراء على ملف موجود. */
    private void doFileAction(String action, File f, String name) {
        if (action == null || f == null || !f.exists()) return;
        if ("download".equals(action)) {
            return;                       // اتنزّل وخلاص — مفيش فتح
        }
        if ("open".equals(action)) {
            // التطبيق/APK بيفتح في المثبّت الداخلي، والباقي بأداته الداخلية
            if (FileTools.kind(name) == FileTools.K_ARCHIVE) {
                Intent z = new Intent(this, ArchiveViewerActivity.class);
                z.putExtra("path", f.getAbsolutePath());
                startActivityForResult(z, 1003);
            } else if (!FileTools.openInside(this, f, name)) openAnyFile(f, name);
        } else if ("install".equals(action)) {
            installApkFile(f);
        } else if ("share".equals(action)) {
            shareFile(f);
        } else if ("external".equals(action)) {
            openAnyFile(f, name);
        } else if ("text".equals(action)) {
            // ===== محرر نصي لكل الملفات (حتى الثنائية) =====
            FileTools.openInEditor(this, f, name);
        }
    }

    /** قائمة خيارات مضغوطة للملف. */
    private void fileMenu(final View card, final String cid, final String aid, final String name) {
        try {
            final String fn = (name == null || name.isEmpty()) ? "ملف" : name;
            final File local = localFiles.get(keyOf(cid, fn));
            final boolean has = local != null && local.exists();
            List<String> items = new ArrayList<>();
            List<Runnable> acts = new ArrayList<>();
            // ===== الإجراء الأساسي بييجي أولًا (تثبيت الـ APK قبل أي حاجة تانية) =====
            boolean apkFile = fn.toLowerCase().endsWith(".apk");
            if (apkFile) {
                items.add("⬇  تثبيت التطبيق");
                acts.add(() -> fetchFile(card, cid, aid, fn, "install"));
            }
            if (FileTools.canOpenInside(local, fn)) {
                items.add("📂  فتح جوه التطبيق");
                acts.add(() -> fetchFile(card, cid, aid, fn, "open"));
            }
            // ===== محرر نصي لأي ملف — حتى الـ APK والصور وملفات الأرشيف =====
            items.add("✏️  فتح في محرر النص");
            acts.add(() -> fetchFile(card, cid, aid, fn, "text"));
            items.add("🌐  فتح خارجي");
            acts.add(() -> fetchFile(card, cid, aid, fn, "external"));
            items.add("🔗  نسخ رابط التحميل");
            acts.add(() -> copyLink(cid, aid));
            items.add("🧭  فتح في المتصفح");
            acts.add(() -> openInBrowser(cid, aid));
            if (has) {
                items.add("📋  نسخ المسار");
                acts.add(() -> copyText(local.getAbsolutePath()));
                items.add("🗑  حذف النسخة المحلية");
                acts.add(() -> deleteLocal(card, cid, fn));
            }
            showList("📦", fn, "اختار اللي عايز تعمله بالملف", items, acts);
        } catch (Throwable ignored) {}
    }

    private void copyLink(String cid, String aid) {
        if (cid == null || cid.isEmpty() || aid == null || aid.isEmpty()) {
            toast("الرابط مش متاح للملف ده");
            return;
        }
        copyText(Api.fileUrl(api.server(), cid, aid));
    }

    private void openInBrowser(String cid, String aid) {
        if (cid == null || cid.isEmpty() || aid == null || aid.isEmpty()) {
            toast("الرابط مش متاح للملف ده");
            return;
        }
        try {
            startActivity(new Intent(Intent.ACTION_VIEW,
                    android.net.Uri.parse(Api.fileUrl(api.server(), cid, aid))));
        } catch (Throwable t) { toast("مش قادر أفتح المتصفح"); }
    }

    private void deleteLocal(View card, String cid, String name) {
        File f = localFiles.get(keyOf(cid, name));
        if (f != null) { try { f.delete(); } catch (Throwable ignored) {} }
        localFiles.remove(keyOf(cid, name));
        saveLocalIndex();
        android.widget.ProgressBar bar = progressOf(card);
        if (bar != null) { bar.setProgress(0); bar.setVisibility(View.GONE); }
        TextView st = statusOf(card);
        if (st != null) setTxt(st, "اتمسح من الجهاز");
    }

    private Uri serveFile(File f) throws Exception {
        File dir = ApkProvider.dir(this);
        File out = new File(dir, "f_" + System.currentTimeMillis() + "_" + f.getName());
        java.io.FileInputStream in = new java.io.FileInputStream(f);
        java.io.FileOutputStream fo = new java.io.FileOutputStream(out);
        byte[] buf = new byte[32768];
        int n;
        while ((n = in.read(buf)) > 0) fo.write(buf, 0, n);
        fo.close();
        in.close();
        return Uri.parse("content://" + ApkProvider.AUTHORITY + "/" + out.getName());
    }

    private void installApkFile(File f) {
        if (f == null || !f.exists()) { toast("الملف مش موجود"); return; }
        // ===== المثبت الداخلي الأول (بيانات التطبيق + تثبيت من جوه) =====
        try {
            Intent in = new Intent(this, ApkInstallerActivity.class);
            in.putExtra("path", f.getAbsolutePath());
            in.putExtra("name", f.getName());
            in.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            startActivity(in);
            return;
        } catch (Throwable ignored) {}
        // ===== fallback: المثبت النظامي =====
        try {
            Uri uri = serveFile(f);
            Intent i = new Intent(Intent.ACTION_VIEW);
            i.setDataAndType(uri, "application/vnd.android.package-archive");
            i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_ACTIVITY_NEW_TASK);
            startActivity(i);
        } catch (Throwable t) {
            toast("مش قادر أفتح المثبت: " + clip(String.valueOf(t), 80));
        }
    }

    private void openAnyFile(File f, String name) {
        try {
            Uri uri = serveFile(f);
            String mime = FileTools.mime(name);
            if (mime == null || "application/octet-stream".equals(mime)) {
                String m2 = android.webkit.MimeTypeMap.getSingleton()
                        .getMimeTypeFromExtension(ext(name));
                if (m2 != null) mime = m2;
            }
            Intent i = new Intent(Intent.ACTION_VIEW);
            i.setDataAndType(uri, mime == null ? "*/*" : mime);
            i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_ACTIVITY_NEW_TASK);
            startActivity(i);
        } catch (Throwable t) {
            shareFile(f);
        }
    }

    private void shareFile(File f) {
        try {
            Uri uri = serveFile(f);
            Intent i = new Intent(Intent.ACTION_SEND);
            i.setType("*/*");
            i.putExtra(Intent.EXTRA_STREAM, uri);
            i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            startActivity(Intent.createChooser(i, "مشاركة الملف"));
        } catch (Throwable t) {
            toast("مش قادر أشارك الملف");
        }
    }

    private static String ext(String n) {
        if (n == null) return "";
        int i = n.lastIndexOf('.');
        return i < 0 ? "" : n.substring(i + 1).toLowerCase();
    }

    private static String human(long n) {
        if (n < 1024) return n + " B";
        if (n < 1048576) return String.format(java.util.Locale.US, "%.1f KB", n / 1024.0);
        if (n < 1073741824L) return String.format(java.util.Locale.US, "%.1f MB", n / 1048576.0);
        return String.format(java.util.Locale.US, "%.2f GB", n / 1073741824.0);
    }

    /** بيرسم بطاقة الاستفتاء: سؤال لكل مجموعة اختيارات. */
    private void bindClarify(View root, Msg m) {
        LinearLayout box = vv(root, R.id.clarifyQuestions);
        TextView title = vv(root, R.id.clarifyTitle);
        TextView hint = vv(root, R.id.clarifyHint);
        TextView stat = vv(root, R.id.clarifyStatus);
        if (box == null || m.clarifyQs == null) return;

        // نبدأ من نظيف كل مرة (الـ getView بيعيد استخدام الكارت)
        box.removeAllViews();

        boolean done = m.clarifySent || m.clarifyDeclined;
        if (title != null) {
            title.setText(done
                    ? (m.clarifyDeclined ? "اتجاهل السؤال" : "تم إرسال إجابتك ✅")
                    : "الوكيل عايز يتأكد من حاجة");
        }
        if (hint != null) {
            hint.setText(done
                    ? "الوكيل بيكمّل الشغل دلوقتي…"
                    : "جاوب على كل الأسئلة وبعدها اضغط «إرسال الإجابات»");
            hint.setVisibility(View.VISIBLE);
        }

        // أول ما تبعت إجابتك، قائمة الأسئلة تختفي فورًا ويفضل سطر الحالة بس
        if (done) {
            box.setVisibility(View.GONE);
            return;
        }
        box.setVisibility(View.VISIBLE);

        JSONArray qs = m.clarifyQs.optJSONArray("questions");
        if (qs == null || qs.length() == 0) {
            // بعض الردود بتبعت السؤال نفسه ككائن مباشر بدل ما بداخل questions
            if (m.clarifyQs.has("prompt") || m.clarifyQs.has("question")) {
                qs = new JSONArray();
                qs.put(m.clarifyQs);
            } else {
                // مفيش أسئلة — نعرض رسالة واضحة بدل كارت فاضي
                TextView none = new TextView(this);
                none.setText("الوكيل عايز يكمّل — اكتب رسالتك أو انتظر");
                none.setTextColor(themeColor("cMuted2", 0xFF63758B));
                none.setTextSize(11.5f);
                box.addView(none);
                return;
            }
        }

        for (int i = 0; i < qs.length(); i++) {
            JSONObject q = qs.optJSONObject(i);
            if (q == null) continue;
            String qid = q.optString("id", "q" + i);
            String prompt = q.optString("prompt", q.optString("question", "سؤال"));
            String inputType = q.optString("inputType", "choice");
            JSONArray choices = q.optJSONArray("choices");

            // ---- نص السؤال ----
            TextView qt = new TextView(this);
            qt.setText(prompt);
            qt.setTextColor(themeColor("cText", 0xFFE9F0F9));
            qt.setTextSize(12.5f);
            qt.setTypeface(null, android.graphics.Typeface.BOLD);
            LinearLayout.LayoutParams qlp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            qlp.topMargin = i == 0 ? 0 : dp(12);
            qlp.bottomMargin = dp(6);
            qt.setLayoutParams(qlp);
            box.addView(qt);

            // ---- عندنا إجابة محفوظة؟ ----
            JSONObject saved = m.clarifyAnswers == null ? null
                    : m.clarifyAnswers.optJSONObject(qid);
            String savedChoice = saved == null ? "" : saved.optString("choiceId", "");
            String savedText = saved == null ? "" : saved.optString("text", "");

            if ("text".equals(inputType) || choices == null || choices.length() == 0) {
                // ---- إدخال نصي ----
                EditText et = new EditText(this);
                et.setHint("اكتب إجابتك…");
                et.setText(savedText);
                et.setTextColor(themeColor("cText", 0xFFE9F0F9));
                et.setHintTextColor(themeColor("cMuted2", 0xFF63758B));
                et.setTextSize(12f);
                et.setSingleLine(false);
                et.setMaxLines(4);
                et.setPadding(dp(11), dp(9), dp(11), dp(9));
                try { et.setBackgroundResource(R.drawable.bg_clarify_choice); } catch (Throwable ignored) {}
                et.setEnabled(!done);
                LinearLayout.LayoutParams elp = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                elp.bottomMargin = dp(4);
                et.setLayoutParams(elp);
                et.addTextChangedListener(new android.text.TextWatcher() {
                    public void beforeTextChanged(CharSequence c, int a, int b2, int d) {}
                    public void onTextChanged(CharSequence c, int a, int b2, int d) {}
                    public void afterTextChanged(android.text.Editable e2) {
                        setClarifyAnswer(m, qid, null, e2.toString().trim());
                    }
                });
                box.addView(et);
                continue;
            }

            // ---- اختيارات (choice / multi) ----
            boolean multi = "multi".equals(inputType)
                    || "multi-choice".equals(inputType)
                    || "checkbox".equals(inputType);

            java.util.List<TextView> chips = new java.util.ArrayList<>();
            for (int c = 0; c < choices.length(); c++) {
                String choice = choices.optString(c, "");
                if (choice.isEmpty()) continue;

                final String choiceVal = choice;
                final String qidF = qid;
                final boolean multiF = multi;

                TextView chip = new TextView(this);
                chip.setText(choice);
                chip.setTextSize(12f);
                chip.setTextColor(themeColor("cText", 0xFFE9F0F9));
                chip.setPadding(dp(13), dp(10), dp(13), dp(10));
                try { chip.setBackgroundResource(R.drawable.bg_clarify_choice); }
                catch (Throwable ignored) {}
                chip.setClickable(true);
                chip.setFocusable(true);
                chip.setGravity(android.view.Gravity.CENTER_VERTICAL);

                boolean sel = !done && choice.equals(savedChoice);
                chip.setSelected(sel);
                if (sel) chip.setTextColor(themeColor("cNeon", 0xFF2FD9A0));
                chip.setEnabled(!done);
                if (done) chip.setAlpha(0.55f);

                LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                clp.bottomMargin = dp(6);
                chip.setLayoutParams(clp);

                chip.setOnClickListener(v -> {
                    if (m.clarifySent || m.clarifyDeclined) return;
                    if (multiF) {
                        // تبديل
                        java.util.List<String> cur = getClarifyMulti(m, qidF);
                        if (cur.contains(choiceVal)) cur.remove(choiceVal);
                        else cur.add(choiceVal);
                        setClarifyMulti(m, qidF, cur);
                        updateChipStates(chips, cur, m, qidF);
                    } else {
                        // اختيار واحد → نرسل فورًا
                        for (TextView other : chips) {
                            other.setSelected(false);
                            other.setTextColor(themeColor("cText", 0xFFE9F0F9));
                        }
                        v.setSelected(true);
                        ((TextView) v).setTextColor(themeColor("cBrand", 0xFF10B981));
                        setClarifyAnswer(m, qidF, choiceVal, null);
                        maybeSendClarify(m, stat);
                    }
                });
                chips.add(chip);
                box.addView(chip);
            }

            if (multi) {
                TextView send = UiKit.btn(this, "تأكيد الاختيارات", UiKit.BTN_PRIMARY);
                if (send == null) return;
                LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                slp.topMargin = dp(2);
                slp.bottomMargin = dp(4);
                send.setLayoutParams(slp);
                send.setEnabled(!done);
                if (done) send.setAlpha(0.55f);
                send.setOnClickListener(v -> {
                    if (m.clarifySent || m.clarifyDeclined) return;
                    maybeSendClarify(m, stat);
                });
                box.addView(send);
            }
        }

        // ---- زر إرسال الإجابات ----
        if (!done) {
            TextView sendAll = UiKit.btn(this, "▶ إرسال الإجابات", UiKit.BTN_PRIMARY);
            if (sendAll == null) return;
            LinearLayout.LayoutParams salp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            salp.topMargin = dp(10);
            salp.bottomMargin = dp(2);
            sendAll.setLayoutParams(salp);
            sendAll.setOnClickListener(v -> maybeSendClarify(m, stat));
            box.addView(sendAll);
        }

        // ---- زر التخطي ----
        if (!done) {
            TextView skip = new TextView(this);
            skip.setText("تخطّي — كمّل من غير أسئلة");
            skip.setTextSize(11.5f);
            skip.setTextColor(themeColor("cMuted2", 0xFF63758B));
            skip.setGravity(android.view.Gravity.CENTER);
            skip.setPadding(dp(8), dp(10), dp(8), dp(6));
            skip.setOnClickListener(v -> declineClarify(m, stat));
            LinearLayout.LayoutParams klp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            klp.topMargin = dp(6);
            skip.setLayoutParams(klp);
            box.addView(skip);
        }

        if (stat != null) {
            if (m.clarifySent) {
                stat.setText("⏳ الوكيل بيكمّل الشغل…");
                stat.setVisibility(View.VISIBLE);
            } else if (m.clarifyDeclined) {
                stat.setText("تم التخطي");
                stat.setVisibility(View.VISIBLE);
            } else {
                stat.setVisibility(View.GONE);
            }
        }
    }

    private java.util.List<String> getClarifyMulti(Msg m, String qid) {
        java.util.List<String> out = new java.util.ArrayList<>();
        try {
            JSONObject a = m.clarifyAnswers == null ? null : m.clarifyAnswers.optJSONObject(qid);
            JSONArray arr = a == null ? null : a.optJSONArray("choiceIds");
            if (arr != null) for (int i = 0; i < arr.length(); i++) {
                String v = arr.optString(i, "");
                if (!v.isEmpty()) out.add(v);
            }
        } catch (Exception ignored) {}
        return out;
    }

    private void setClarifyMulti(Msg m, String qid, java.util.List<String> vals) {
        try {
            if (m.clarifyAnswers == null) m.clarifyAnswers = new JSONObject();
            JSONObject a = new JSONObject();
            a.put("choiceIds", new JSONArray(vals));
            if (!vals.isEmpty()) a.put("choiceId", vals.get(0));
            m.clarifyAnswers.put(qid, a);
        } catch (Exception ignored) {}
    }

    private void setClarifyAnswer(Msg m, String qid, String choice, String txt) {
        try {
            if (m.clarifyAnswers == null) m.clarifyAnswers = new JSONObject();
            JSONObject a = new JSONObject();
            if (choice != null && !choice.isEmpty()) a.put("choiceId", choice);
            if (txt != null && !txt.isEmpty()) a.put("text", txt);
            m.clarifyAnswers.put(qid, a);
        } catch (Exception ignored) {}
    }

    private void updateChipStates(java.util.List<TextView> chips, java.util.List<String> sel,
                                  Msg m, String qid) {
        for (TextView c : chips) {
            boolean on = sel.contains(c.getText().toString());
            c.setSelected(on);
            c.setTextColor(on ? themeColor("cBrand", 0xFF10B981)
                              : themeColor("cText", 0xFFE9F0F9));
        }
    }

    /** يبعت الإجابة لو كل سؤال ليه إجابة. */
    private void maybeSendClarify(Msg m, TextView stat) {
        if (m.clarifySent || m.clarifyDeclined) return;
        int total = 0, answered = 0;
        try {
            JSONArray qs = m.clarifyQs == null ? null : m.clarifyQs.optJSONArray("questions");
            if (qs == null && m.clarifyQs != null) { qs = new JSONArray(); qs.put(m.clarifyQs); }
            if (qs != null) for (int i = 0; i < qs.length(); i++) {
                JSONObject q = qs.optJSONObject(i);
                if (q == null) continue;
                total++;
                String qid = q.optString("id", "q" + i);
                JSONObject a = m.clarifyAnswers == null ? null : m.clarifyAnswers.optJSONObject(qid);
                if (a != null && (a.has("choiceId") || a.has("choiceIds") || a.has("text"))
                        && a.length() > 0) answered++;
            }
        } catch (Exception ignored) {}

        if (total == 0) return;
        if (answered < total) {
            if (stat != null) {
                stat.setText("جاوبت " + answered + " من " + total + " — كمّل الباقي الأول");
                stat.setVisibility(View.VISIBLE);
            }
            return;
        }
        m.clarifySent = true;
        sendClarify(m, stat);
    }

    /** يرسل الإجابة للسيرفر — السيرفر بيرجّع فورًا والخيط بيكمّل في الخلفية. */
    private void sendClarify(Msg m, TextView stat) {
        final String rid = m.clarifyReqId;
        final JSONObject answers = m.clarifyAnswers;
        final String cid = currentConv == null ? null : currentConv.id;
        if (stat != null) { stat.setText("⏳ ببعت الإجابة…"); stat.setVisibility(View.VISIBLE); }
        if (msgAdapter != null) msgAdapter.notifyDataSetChanged();
        if (cid == null || rid == null || rid.isEmpty()) {
            if (stat != null) stat.setText("⚠ مفيش محادثة نشطة");
            return;
        }
        new Thread(() -> {
            boolean ok = false;
            String err = "";
            try {
                ok = api.clarify(cid, rid, "answer", answers);
            } catch (Throwable t) {
                err = String.valueOf(t);
                logError("clarify: " + err);
            }
            final boolean okF = ok;
            final String errF = err;
            ui.post(() -> {
                if (stat != null) {
                    if (okF) stat.setText("✅ اتبعتت — الوكيل بيكمل الشغل");
                    else stat.setText("⚠ فشل الإرسال" + (errF.isEmpty() ? "" : ": " + clip(errF, 90)));
                }
                if (msgAdapter != null) msgAdapter.notifyDataSetChanged();
                saveMsgs();
                if (okF) {
                    setStatus("الوكيل بيكمل الشغل…");
                    // بعد الإجابة الوكيل بيكمّل في نفس المحادثة — نستأنف الاستماع
                    resumeListen(cid);
                }
            });
        }).start();
    }

    /** تخطي السؤال — الوكيل يكمّل من غير تفاصيل. */
    private void declineClarify(Msg m, TextView stat) {
        if (m.clarifySent || m.clarifyDeclined) return;
        m.clarifyDeclined = true;
        final String rid = m.clarifyReqId;
        final String cid = currentConv == null ? null : currentConv.id;
        if (stat != null) { stat.setText("⏳ بتخطّي…"); stat.setVisibility(View.VISIBLE); }
        if (msgAdapter != null) msgAdapter.notifyDataSetChanged();
        if (cid == null || rid == null) return;
        new Thread(() -> {
            boolean ok = false;
            try { ok = api.clarify(cid, rid, "decline", null); }
            catch (Throwable t) { logError("decline: " + t); }
            final boolean okF = ok;
            ui.post(() -> {
                if (stat != null) stat.setText(okF ? "تم التخطي" : "⚠ مش قادر أتخطى");
                if (msgAdapter != null) msgAdapter.notifyDataSetChanged();
                saveMsgs();
                if (okF) { setStatus("الوكيل بيكمل…"); resumeListen(cid); }
            });
        }).start();
    }

    /** فيه بطاقة استفتاء لسه مستنية إجابة؟ */
    private boolean hasPendingClarify() {
        try {
            for (int i = msgs.size() - 1; i >= 0; i--) {
                Msg m = msgs.get(i);
                if ("clarify".equals(m.t)) {
                    return !m.clarifySent && !m.clarifyDeclined;
                }
                // لو لقينا رسالة مستخدم بعد الاستفتاء يبقى اترد عليها
                if ("user".equals(m.t)) return false;
            }
        } catch (Throwable ignored) {}
        return false;
    }

    /** يقرأ لون من الثيم بالاسم، وبيرجع الافتراضي لو مش موجود (مفيش كراش). */
    private int themeColor(String attr, int fallback) {
        try {
            int id = getResources().getIdentifier(attr, "attr", getPackageName());
            if (id == 0) return fallback;
            android.util.TypedValue tv = new android.util.TypedValue();
            if (getTheme().resolveAttribute(id, tv, true)) {
                if (tv.type >= android.util.TypedValue.TYPE_FIRST_COLOR_INT
                        && tv.type <= android.util.TypedValue.TYPE_LAST_COLOR_INT)
                    return tv.data;
                return tv.resourceId != 0 ? getColor(tv.resourceId) : fallback;
            }
        } catch (Throwable ignored) {}
        return fallback;
    }

    /**
     * يستأنف الاستماع للمحادثة بعد إجابة استفتاء.
     *
     * الوكيل بيكمّل الشغل في الخلفية والسيرفر بيبعت الأحداث على الاستريم —
     * بس الاستريم الأصلي اتقفل بـ [DONE] بعد ما الوكيل سأل. فبنفتح استريم
     * جديد ونعرض اللي بيوصل. لو مفيش استريم متاح، بنسحب الرسائل بالـ polling.
     */
    /** متابعة الرد بعد الاستفتاء: نص + تفكير + أدوات + ملفات — كله حي. */
    private final java.util.HashMap<Integer, Msg> partMsg = new java.util.HashMap<>();
    private Msg watchAi = null, watchReason = null;

    private void resumeListen(final String cid) {
        if (cid == null || cid.isEmpty()) return;
        if (wasStopped(cid)) return;      // المستخدم إوقف الرد — ما نرجعوش نشغّله
        Run existing = runs.get(cid);
        if (existing != null && existing.cancelled) return;
        if (existing != null && existing.streaming) {
            if (runIsLive(existing)) return;      // فيه شغل حي فعلاً
            existing.streaming = false;           // أثر قديم — نكمّل فوقه
            runs.remove(cid, existing);
            existing = null;
        }
        final Run R = existing != null ? existing : new Run();
        R.cid = cid;
        if (existing == null) {
            R.msgs = msgsOf(cid);        // نكمّل على نفس الرسائل القديمة
            runs.put(cid, R);
        }
        R.streaming = true;
        R.stopping = false;
        R.polling = true;                       // متابعة بالاستفتاء — حيّة بنبضها
        R.lastBeat = System.currentTimeMillis();
        updateSendIcon();
        if (isOpen(cid)) setStatus("الوكيل بيكمّل الشغل…");
        // الخدمة الأمامية: عشان المتابعة دي تكمل حتى لو الشاشة اتقفلت
        try { RunService.start(getApplicationContext(), cid); } catch (Throwable ignored) { }
        partMsg.clear();
        watchAi = null;
        watchReason = null;

        new Thread(() -> {
            String rid = "";
            for (int i = 0; i < 3 && rid.isEmpty(); i++) {
                if (R.cancelled) break;
                rid = api.activeResponseId(cid);
                if (rid.isEmpty()) sleepMs(3500);
            }
            // الـ id ممكن يكون قديم والرد خلص — نتحقق قبل ما نبدأ متابعة طويلة
            if (!rid.isEmpty() && !responseIsActive(cid, rid)) rid = "";
            if (rid.isEmpty()) {
                // مفيش رد نشط (خلص بسرعة) → نسحب آخر رسالة من السيرفر
                String last = "";
                for (int i = 0; i < 20; i++) {
                    if (R.cancelled) break;
                    R.lastBeat = System.currentTimeMillis();
                    JSONArray arr = api.conversationMessages(cid);
                    String txt = lastAssistantText(arr);
                    if (!txt.isEmpty() && !txt.equals(last)) {
                        last = txt;
                        final String cur = txt;
                        ui.post(() -> {
                            if (watchAi == null) {
                                watchAi = new Msg();
                                watchAi.t = "ai";
                                R.msgs.add(watchAi);
                            }
                            if (cur.length() >= (watchAi.text == null ? 0 : watchAi.text.length()))
                                watchAi.text = cur;
                            renderRun(R.cid, R);
                        });
                    } else if (!last.isEmpty()) {
                        break;
                    }
                    sleepMs(Math.min(12000, 5000 + i * 700L));
                }
                ui.post(() -> {
                    R.streaming = false;
                    R.polling = false;
                    runs.remove(cid, R);
                    clearBgCid(cid);
                    streaming = false;
                    markReasonDone(R.msgs);
                    markToolsSettled(R.msgs);
                    updateSendIcon();
                    if (!busy && currentConv != null && cid.equals(currentConv.id)) setStatus(null);
                    saveMsgsFor(cid, R.msgs);
                    cancelProgress();
                    if (!R.cancelled) notifyDone(cid);
                    updateConvMeta(cid, R.msgs);
                });
                return;
            }

            String lastSnapshot = "";
            int unchangedPolls = 0;
            int nullPolls = 0;
            long pollingDeadline = System.currentTimeMillis() + 20L * 60L * 1000L;
            for (int i = 0; i < 180 && System.currentTimeMillis() < pollingDeadline; i++) {
                if (R.cancelled) break;
                R.lastBeat = System.currentTimeMillis();
                JSONObject d = api.response(cid, rid);
                if (d == null) {
                    nullPolls++;
                    // فشل endpoint المتابعة لا يعني أن المحادثة تعمل للأبد.
                    if (nullPolls >= 8) break;
                    sleepMs(Math.min(20000, 6000 + nullPolls * 1500L));
                    continue;
                }
                nullPolls = 0;
                JSONArray parts = Api.assistantParts(d);
                final JSONArray snapshot = parts;
                ui.post(() -> applyParts(R, snapshot));
                try {
                    StringBuilder tb = new StringBuilder();
                    if (snapshot != null) {
                        for (int kk = 0; kk < snapshot.length(); kk++) {
                            JSONObject pj = snapshot.optJSONObject(kk);
                            if (pj != null && "text".equals(pj.optString("type")))
                                tb.append(pj.optString("text", ""));
                        }
                    }
                    if (tb.length() > 0) notifyProgress(cid, tb.toString());
                } catch (Throwable ignored) {}
                String st = d.optString("status", "");
                if ("completed".equals(st) || "failed".equals(st)
                        || "cancelled".equals(st) || "error".equals(st)) break;
                String currentSnapshot = st + "|" + (snapshot == null ? "" : snapshot.toString());
                if (currentSnapshot.equals(lastSnapshot)) unchangedPolls++;
                else { lastSnapshot = currentSnapshot; unchangedPolls = 0; }
                sleepMs(Math.min(20000, 6000 + unchangedPolls * 1500L));
            }
            ui.post(() -> {
                R.streaming = false;
                R.polling = false;
                streaming = false;
                runs.remove(cid, R);
                clearBgCid(cid);
                markReasonDone(R.msgs);
                markToolsSettled(R.msgs);
                updateSendIcon();
                if (!busy && currentConv != null && cid.equals(currentConv.id)) setStatus(null);
                renderRun(cid, R);
                saveMsgsFor(cid, R.msgs);
                cancelProgress();
                if (!R.cancelled) notifyDone(cid);
                updateConvMeta(cid, R.msgs);
            });
        }).start();
    }

    private String lastAssistantText(JSONArray arr) {
        if (arr == null) return "";
        for (int k = arr.length() - 1; k >= 0; k--) {
            JSONObject mm = arr.optJSONObject(k);
            if (mm == null) continue;
            if (!"assistant".equals(mm.optString("role"))) continue;
            JSONArray parts = mm.optJSONArray("parts");
            StringBuilder sb = new StringBuilder();
            if (parts != null) for (int i = 0; i < parts.length(); i++) {
                JSONObject po = parts.optJSONObject(i);
                if (po != null && "text".equals(po.optString("type")))
                    sb.append(po.optString("text", ""));
            }
            return sb.toString();
        }
        return "";
    }

    private static void sleepMs(long ms) {
        try { Thread.sleep(ms); } catch (InterruptedException ignored) {}
    }

    /** يحدّث الكروت من أجزاء الرد (نص/تفكير/أدوات/ملفات). */
    private void applyParts(Run R, JSONArray parts) {
        if (parts == null) return;
        boolean changed = false;
        for (int k = 0; k < parts.length(); k++) {
            JSONObject p = parts.optJSONObject(k);
            if (p == null) continue;
            String t = p.optString("type");
            Msg m = partMsg.get(k);

            if ("reasoning".equals(t)) {
                String tx = p.optString("text", "");
                if (m == null) {
                    m = new Msg();
                    m.t = "reason";
                    m.text = "";
                    partMsg.put(k, m);
                    int at = Math.max(0, R.msgs.size() - (watchAi == null ? 0 : 1));
                    R.msgs.add(at, m);
                }
                if (!tx.equals(m.text)) { m.text = tx; changed = true; }
                if (!"شغال".equals(m.state)) { m.state = "شغال"; changed = true; }
            } else if ("text".equals(t)) {
                String tx = p.optString("text", "");
                if (m == null) {
                    m = new Msg();
                    m.t = "ai";
                    m.text = "";
                    partMsg.put(k, m);
                    R.msgs.add(m);
                    watchAi = m;
                    // الرسالة المعلّقة بدأت تشتغل — شيل شارة الطابور
                    for (Msg qm : R.msgs) if ("user".equals(qm.t)) qm.queued = false;
                }
                if (!tx.equals(m.text)) { m.text = tx; changed = true; }
            } else if ("dynamic-tool".equals(t)) {
                String state = p.optString("state", "");
                String in = fmt(p.opt("input"));
                String out = p.opt("output") == null ? "" : fmt(p.opt("output"));
                String body = (in == null ? "" : in) + (out.isEmpty() ? "" : "\n" + out);
                if (m == null) {
                    m = new Msg();
                    m.t = "tool";
                    m.toolName = p.optString("toolName", "أداة");
                    partMsg.put(k, m);
                    R.msgs.add(m);
                }
                m.toolName = p.optString("toolName", m.toolName);
                m.state = ("output-available".equals(state) || "done".equals(state)
                        || "output-error".equals(state)) ? "تم" : "شغال";
                if (!body.equals(m.text)) { m.text = body; changed = true; }
            } else if ("data-file-shared".equals(t) || "file".equals(t)
                    || "file-shared".equals(t) || "artifact".equals(t)) {
                JSONObject fd = p.optJSONObject("data");
                if (fd != null && m == null) {
                    m = new Msg();
                    m.t = "file";
                    m.fileCid = R.cid;
                    m.fileAid = fd.optString("artifactId", "");
                    m.fileName = fd.optString("filename", "ملف");
                    m.fileSize = fd.optLong("sizeBytes", 0);
                    partMsg.put(k, m);
                    R.msgs.add(m);
                    changed = true;
                }
            }
        }
        if (changed) {
            renderRun(R.cid, R);
            try { saveMsgsFor(R.cid, R.msgs); } catch (Throwable ignored) {}
            maybeScroll();
        }
    }

    static String clock(long ts) {
        try {
            return new java.text.SimpleDateFormat("HH:mm", java.util.Locale.US)
                    .format(new java.util.Date(ts));
        } catch (Exception e) { return ""; }
    }

    static String when(long ts) {
        if (ts <= 0) return "";
        long diff = System.currentTimeMillis() - ts;
        if (diff < 60000) return "الآن";
        if (diff < 3600000) return (diff / 60000) + " د";
        if (diff < 86400000) return (diff / 3600000) + " س";
        if (diff < 604800000) return (diff / 86400000) + " ي";
        try {
            return new java.text.SimpleDateFormat("d/M", java.util.Locale.US)
                    .format(new java.util.Date(ts));
        } catch (Exception e) { return ""; }
    }

    private void ensureLogin() {
        new Thread(() -> {
            String pw = api.password();
            if (pw == null || pw.isEmpty()) {
                ui.post(() -> showGate(null));
                return;
            }
            Api.LoginResult r = null;
            try { r = api.login(pw); }
            catch (Throwable t) { logError("ensureLogin: " + t); }
            final Api.LoginResult rr = r;
            ui.post(() -> {
                if (rr != null && rr.ok) {
                    setBar("Mode Agent", api.email(), false);
                    syncConversations(false);
                } else if (!api.loggedIn()) {
                    gateError(rr != null && rr.error != null && !rr.error.isEmpty()
                            ? rr.error : "مقدرناش نوصل للسيرفر — اتأكد من النت");
                }
            });
        }).start();
    }
}
