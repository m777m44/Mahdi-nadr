# التكاملات (Integrations) — عقد السيرفر الحقيقي

العميل بقى فاهم ربط **أي تطبيق** — مفيش قائمة ثابتة في الكود، وكل حاجة
بتتحمّل من رد السيرفر: الاسم، الأيقونة، نوع المصادقة، والصلاحيات.

> **مهم:** المسارات القديمة (`/v1/integrations` …) **مش موجودة** على السيرفر
> وبترجّع 404. العقد الصح هو اللي تحت، وهو اللي **متأكد منه من السيرفر نفسه**.
> وكمان `service: "indus"` مرفوض من الـ gateway (403 Cloudflare) —
> كل مسارات التكاملات بتروح على `service: "chat"`.

## 1) قائمة التطبيقات (التكاملات)

    POST {server}/mode/api/call
    { "service": "chat", "method": "GET", "path": "/v1/apps?limit=100" }

الرد:

    { "data": { "data": [ { ... } ], "hasMore": false } }

كل عنصر:

    {
      "appId": "github_app",        // مفتاح التطبيق — ده اللي بنستخدمه في المسارات
      "name": "GitHub",              // اسم مقروء — بيظهر في الكارت والقائمة
      "description": "Connect Indus to GitHub and access repositories…",
      "iconUrl": "https://cdn.sarvam.ai/mcp-icons/github-app",
      "category": "productivity",
      "scope": null,
      "authType": "oauth",          // oauth | token | manual
      "connected": false,           // مربوط قبل كده ولا لأ
      "connectable": true,
      "requiresConnection": true,
      "mcpId": "01M5551JWRVWHPPYKDFG040ZF2",
      "connectorMode": "github"
    }

## 2) بدء الربط (رابط التفويض)

    POST {server}/mode/api/call
    { "service": "chat", "method": "POST",
      "path": "/v1/apps/{appId}/connect", "body": {} }

الرد:

    { "data": { "authUrl": "https://…", "expiresIn": 600, "state": "…" } }

- `{appId}` = قيمة `appId` من القائمة (`github_app`) — **مش** `mcpId`.
- السيرفر هو اللي بيعرف نوع المصادقة لكل تطبيق، فبيجيب الرابط المناسب.
- الرابط صالح 600 ثانية (10 دقايق).

## 3) فصل التطبيق (إلغاء الربط)

    POST {server}/mode/api/call
    { "service": "chat", "method": "DELETE",
      "path": "/v1/apps/{appId}/connection", "body": {} }

الرد: `204 No Content`.

## 4) طلب الربط أثناء الشات (SSE)

الوكيل بنادي أداة `request_authorization`، والسيرفر بيبعت الحدث ده في
ستريم الـ SSE:

    { "type": "data-auth-request",
      "id": "auth_<toolCallId>",
      "data": {
        "integration": "github-app",
        "displayName": "GitHub",
        "appId": "01M5551JWRVWHPPYKDFG040ZF2",   // = mcpId
        "status": "auth_required",
        "authUrl": "https://github.com/login/oauth/authorize?…",
        "expiresIn": 600,
        "toolCallId": "call-…",
        "panjaSessionId": "…",
        "authType": "oauth"
      } }

- **اسم الحدث:** `data-auth-request` — الأسماء القديمة `data-connect-request`
  و `data-integration-request` و `data-oauth-request` لسه مقبولة في الكود.
- `appId` جوّه الحدث ده = `mcpId` (مش `appId`)، فالتطبيق بيطابق بالاسم
  وبالـ `mcpId` لما يدوّر على التطبيق في القائمة.
- المزوّد بيرجّع كود التفويض **للسيرفر** (`mcp-gateway`)، فالتطبيق مش
  بياخد كود — بيكتفي إنه يفتح `authUrl` وبعدين يرجع يحدّث الحالة.

## 5) إعادة بناء الكارت من السجل

الرسالة المحفوظة عند السيرفر فيها part من نوع `data-auth-request` (نفس
الـ payload) و/أو part من نوع `dynamic-tool` باسم `request_authorization`
و `output` فيه:

    { "status": "auth_required", "auth_url": "https://…",
      "auth_type": "oauth", "expires_in": 600, "integration": "github-app",
      "display_name": "GitHub", "app_id": "01M5551…" }

فالتطبيق بيعيد بناء كارت الربط لما تفتح المحادثة تاني.

## 6) المسارات اللي **مش** موجودة

- `GET  /v1/integrations`               → 404
- `POST /v1/integrations/{id}/authorize` → 404
- `POST /v1/conversations/{id}/connect`  → 404 (مفيش endpoint رفض/تأكيد)
- `service: "indus"`                     → 403 (Cloudflare)

## ملاحظات

- التطبيق **مش بيخزّن أي سر** — كله عندك في السيرفر.
- كل نداءات التكامل بترجع `false`/فارغة بدل ما ترمي، فأي endpoint ناقص
  بيظهر رسالة واضحة للمستخدم ومش بيوقع التطبيق.
- بعد ما المستخدم يوافق ويرجع للتطبيق: التطبيق بيعمل `resumeListen`
  (عشان يكمّل رد الوكيل) وبيتحقق من حالة الربط من `GET /v1/apps`.

---

## 7) كروت التطبيقات من الموديل (المستخدم يطلب كارت منصة)

لما المستخدم يقول للوكيل «ابعتلي كارت Notion» (أو «اربطني بـ Slack»)،
الوكيل بيستدعي أدوات من السيرفر، والسيرفر بيبعت النتيجة في الستريم:

    { "type": "tool-input-available", "toolName": "browse_addons",
      "toolCallId": "call-…",
      "input": { "query": "notion", "kind": "mcp" } }

    { "type": "tool-output-available", "toolCallId": "call-…",
      "output": { "query": "notion", "skills": [], "mcps": [
          { "id": "01KS5F6ZPZ2JX7N8950KR85MSB",   // = mcpId
            "name": "Notion",
            "description": "…",
            "authType": "oauth",
            "connected": false } ],
        "kbs": [], "match_count": 1 } }

- الـ id جوّه mcps[] هو mcpId (مش appId) — التطبيق بيحوّله لـ appId بالبحث
  في GET /v1/apps (وبكده بيعرف الأيقونة الحقيقية iconUrl).
- recommend_addons بيرجّع { "shown": [...] } — نفس الـ ids.
- السيرفر كمان بيبعت data-capability-suggestions:
  { "data": { "items": [ { "id": "<mcpId>", "kind": "mcp",
                          "name": "Notion", "description": "…",
                          "reason": "…" } ] } }
  — التطبيق بيعرضها كروت ربط برضه (3 على الأكثر).
- لما الموديل يقرر إنه محتاج تفويض بعينه، السيرفر بيبعت
  data-auth-request فيه authUrl جاهز — وده كارت الربط الأساسي.
- التطبيق بيعرض الكارت بأيقونة المنصة الحقيقية، وزر «اربط» بيشتغل مع
  أي منصة (بيطلب الرابط من السيرفر وقت الضغط).

## 8) حالة GitHub على السيرفر (404) — اتشخّصت حيًا

POST /v1/apps/github_app/connect بيرجّع رابط تفويض صحيح من GitHub:

    https://github.com/login/oauth/authorize?client_id=Iv23liBQVlco4nd0pyTF&…

لكن GET https://api.github.com/apps/Iv23liBQVlco4nd0pyTF بيرجّع
404 Not Found ⇒ الـ GitHub App نفسه مش موجود/محذوف على السيرفر،
فبيظهر 404 بعد ما المستخدم يسجّل دخول على GitHub.

- المشكلة مش في التطبيق — محتاجة تسجيل GitHub App جديد أو تصحيح
  الـ client_id على السيرفر.
- كل المنصات التانية شغالة (اتأكدت حيًا): notion (mcp.notion.com)،
  slack-composio · googledrive · gmail · googlecalendar · ahrefs ·
  canva (connect.composio.dev)، apify (console.apify.com)، one_drive.
- zoho بيرجّع 409 لأن setupRequired: true (محتاج إعداد على السيرفر).
- سِد التطبيق: لو الربط فشل، الكارت بيقول «❌ فشل الربط» وزر «🔁 جرّب تاني»،
  ولـ GitHub بالذات رسالة صريحة + توجيه لتجربة منصة تانية.

## 9) برومبت الوكيل (لا يوجد instructions على السيرفر)

- POST /v1/responses بيتجاهل أي حقل زي instructions / system /
  systemPrompt / prompt / context (اتأكدت حيًا: الرد بيتجاهل التعليمات).
- PATCH /v1/conversations/{id} بيخزّن metadata.instructions بس
  مش بيوصل للوكيل (اتأكدت: الرد بيتجاهلها).
- اللي بيشتغل: تعليمة طبيعية جوه نص رسالة المستخدم (بالعامية أو
  بالإنجليزي) — بيتبعها فورًا.
- اللي مش بيشتغل: أي نص شكله system prompt مزوّر ([تعليمات النظام]،
  SYSTEM:، XML tags) — الوكيل بيقول إنه prompt injection ومبيتبعوش.
- التطبيق كده: **برومبتين** منفصلين بيتضافوا لرسالة المستخدم على السلك (wire):
  - `AgentPrompt.DEFAULT_CORE_PROMPT` — برومبت **النظام** (الهوية + شكل الرد + القواعد
    العامة): **30 قسم · 2122 قاعدة** — بيتضاف مع **طلبات البناء بس**.
  - `AgentPrompt.DEFAULT_BUILD_PROMPT` — برومبت **البناء** (تطبيقات/ملفات/مواقع):
    **32 قسم · 2177 قاعدة** — بيتضاف مع كل رسالة تكون طلب بناء فعلي
    (`looksLikeBuild()` = فعل بناء + هدف محدّد)، أو مع كل رسالة لو المستخدم فعّل
    الإعداد «برومبت البناء مع كل رسالة».
  - المصدر النصّي في `prompts/*.txt` والملف `AgentPrompt.java` **متولّد** منه
    بـ `tools/gen_prompt.py` (كل قسم في مصفوفة `String[]` مستقلة عشان حد الـ 64KB).
  - المستخدم بيقدر يعدّل كل واحد فيهم لوحده من: الإعدادات ← «🎭 برومبت النظام (الهوية)»
    و«برومبت البناء مع كل رسالة».
  - النص اللي بيشوفه المستخدم في الشات هو طلبه الأصلي بس — البرومبت
    بيتضاف على السلك (wire) فقط.

---

## 10) الملفات والتحميل (اتأكدت منه حيًا)

قائمة ملفات المحادثة:

    POST {server}/mode/api/files/list
    body: { "conversation_id": "<cid>" }

الرد:

    { "count": 1, "ok": true, "files": [ {
        "artifactId": "1SQ2GJ4K4DYTJZZZ31AY3CDAC7",
        "filename": "index.html",
        "mimeType": "text/html",
        "sizeBytes": 66372,
        "download_url":      "http://…/d/<cid>/<aid>",
        "direct_link":       "http://…/d/<cid>/<aid>?redirect=1",
        "download_url_full": "http://…/mode/api/files/<cid>/<aid>"
    } ] }

- الـ appId جوّه السجل هو **معرّف القطعة (artifactId)** مش معرّف المحادثة.
- التلات روابط بيرجّعوا نفس الملف (200) — التطبيق بيستخدم الأول وبيحفظ
  الثاني كبديل لو فشل.
- الاستجابة فيها `content-disposition: attachment; filename*=…` و
  `content-length` — وده اللي بيخلّي التطبيق يفرّق بين الملف وصفحة الخطأ.
- وكمان في المسار الرسمي:
  `GET /v1/conversations/{cid}/artifacts/{aid}/download-url?disposition=attachment`
  → رابط CDN موقّع (files.sarvamusercontent.com) صالح لساعتين.

## أدوات إدارة الرد (اتأكدت منها على السيرفر)

### إيقاف الرد

    POST {server}/mode/api/call
    { "service": "chat", "method": "POST",
      "path": "/v1/conversations/{cid}/stop", "body": {} }

الرد: `202 {"data":{"ok":true}}` — والسيرفر بيبعت في الستريم:
`data-stop-requested` ثم `data-stopped` ثم `finish`.

### إرسال رسالة أثناء الرد (طابور)

    POST {server}/mode/api/call
    { "service": "chat", "method": "POST",
      "path": "/v1/conversations/{cid}/queue",
      "body": { "message": { "id": "…", "role": "user",
                "parts": [{ "type": "text", "text": "…" }] } } }

الرد: `202 {"data":{"position":1,"responseId":"…","status":"queued"}}`

- لو مفيش رد شغال بيرجّع `409 CHAT_CONFLICT / NO_ACTIVE_TURN` —
  يعني ابعت الرسالة عادي كـ response جديد.
- بعد ما يخلص الرد الحالي، الدور المعلّق بيشتغل لوحده.
- `GET /v1/conversations/{cid}` بيرجّع `activeResponseId` و `queuedTurns`
  (و `title` و `requiredActions`).

### متابعة الرد الشغال

    GET {server}/mode/api/call
    { "service": "chat", "method": "GET",
      "path": "/v1/conversations/{cid}/responses/{rid}" }

الرد: `{"data":{"output":[{"role":"assistant","parts":[{"type":"text","text":"…"}]}],"status":"in_progress"}}`

### أحداث إضافية في الستريم

- `data-session-title` → `{"data":{"title":"…"}}` — عنوان المحادثة.
- `data-citations` → `{"data":{"citations":[{"title":"…","url":"…","snippet":"…"}]}}`
  — مصادر البحث.
- `data-stop-requested` / `data-stopped` — حالة الإيقاف.

---

## تشخيص رابط التفويض (صفحة 404 بعد الضغط على Authorize) — فحص حي

**الروابط الفعلية:**

- `POST {server}/mode/api/call` → `{ "service":"chat", "method":"POST", "path":"/v1/apps/<id>/connect", "body":{} }`
  بيرجّع:
  `{ "data": { "authUrl": "https://connect.composio.dev/link/lk_XXXX", "expiresIn": 600, "state": "…" } }`
- صفحة الرابط نفسها سليمة (200): `https://dashboard.composio.dev/link/lk_XXXX`.
- الـ `redirect_uri` اللي جوّه صفحة الرابط:
  `https://mcp-gateway.sarvamclaw.sarvam.ai/v1/oauth/callback?state=…`
  — **مش** عنوان النسخة المحلية `http://107.172.78.104`.

**اللي بيحصل:**

- `https://mcp-gateway.sarvamclaw.sarvam.ai/v1/oauth/callback?state=<حقيقي>` ← `400 "Connection link expired"`
  (الـ state صادر من النسخة المحلية والسيرفر العام مش شايفه) — وده سبب صفحة الخطأ في المتصفح.
- خدمة `chat` نفسها مافيش لها route للـ callback:
  `GET /v1/oauth/callback` ← `404 "no Route matched with those values"`.
- الـ `body` بتاع الـ connect بيتجاهل أي `redirect_uri` / `redirectUrl` / `callbackUrl` —
  الـ redirect ثابت في إعدادات Composio على السيرفر، مش من الطلب.

**إصلاح السيرفر (مطلوب من الأدمن):**

1. ضبط `redirect_uri` في اتصال Composio على عنوان النسخة المحلية (أو إضافة route للـ callback
   في خدمة `chat` يستقبل الـ `code` ويرجّع الـ connection مربوط).
2. التأكد إن `GET /v1/apps` بيرجّع `connected: true` بعد موافقة المزوّد.

**من جهّة التطبيق (اتعمل في الجولة دي):**

- فحص HEAD للرابط قبل الفتح + تجديد الرابط الميت (404/410) تلقائيًا من السيرفر.
- زر «🔎 فحص حالة الربط» على الكارت — لو الـ OAuth اتكمل في السيرفر ورجع المتصفح بصفحة خطأ،
  الحالة بتتحدّث لما المستخدم يدوس الزر (أو لما يرجع للتطبيق).
- رسالة واضحة لمنصة مش موجودة على السيرفر بدل صفحة فاضية.

## YouTube

- السيرفر الحالي فيه **113 تكامل**، ومفيش YouTube فيهم، و
  `POST /v1/apps/youtube/connect` بيرجّع `400 Unknown integration "youtube"`.
- يعني ربط YouTube لازم يتضاف في تكاملات السيرفر (Composio Toolkit) الأول.
- تطبيقات فيديو موجودة حاليًا: `Runway` · `VEED`.
