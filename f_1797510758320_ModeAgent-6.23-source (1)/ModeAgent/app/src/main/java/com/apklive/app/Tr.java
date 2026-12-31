package com.apklive.app;

import android.content.Context;
import android.content.SharedPreferences;
import android.content.res.Configuration;
import android.os.Build;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** ترجمة الواجهة على وقت التشغيل — حسب لغة الجهاز أو اختيار المستخدم. */
public class Tr {

    public static final String[] CODES = {"system", "ar", "en", "fr", "es", "de", "tr", "ru", "hi", "ur", "id"};
    public static final String[] NAMES = {"لغة الجهاز", "العربية", "English", "Français", "Español",
            "Deutsch", "Türkçe", "Русский", "हिन्दी", "اردو", "Bahasa Indonesia"};

    private static SharedPreferences prefs;
    private static String lang = "system";

    /** قاموس: العربي → {اللغة: الترجمة} */
    private static final Map<String, String[]> D = new HashMap<>();

    static {
        put("(تعذر قراءة السجل:", "(Could not read the log:", "(Impossible de lire le journal :", "(No se pudo leer el registro:", "(Protokoll nicht lesbar:", "(Günlük okunamadı:", "(Не удалось прочитать журнал:", "(लॉग पढ़ा नहीं जा सका:", "(لاگ پڑھا نہیں جا سکا:", "(Tidak bisa membaca log:");
        put("(مفيش أخطاء مسجلة — كل حاجة تمام)", "(No errors logged — all good)", "(Aucune erreur — tout va bien)", "(Sin errores — todo bien)", "(Keine Fehler — alles gut)", "(Hata yok — her şey yolunda)", "(Ошибок нет — всё хорошо)", "(कोई त्रुटि नहीं — सब ठीक)", "", "(Tidak ada error — semua aman)");
        put("(ملفات مرفقة)", "(attached files)", "(fichiers joints)", "(archivos adjuntos)", "(angehängte Dateien)", "(ekli dosyalar)", "(прикреплённые файлы)", "(संलग्न फ़ाइलें)", "(منسلک فائلیں)", "(berkas terlampir)");
        put("(ملفات)", "(files)", "(fichiers)", "(archivos)", "(Dateien)", "(dosyalar)", "(файлы)", "(फ़ाइलें)", "(فائلیں)", "(berkas)");
        put("APK → فك الـzip واقرأ المانيفست", "APK → unzip and read the manifest", "APK → dézipper et lire le manifeste", "APK → descomprime y lee el manifiesto", "APK → entpacken und Manifest lesen", "APK → zipi aç ve manifesti oku", "APK → распакуйте и прочтите манифест", "APK → ज़िप खोलें और मैनिफ़ेस्ट पढ़ें", "APK → زپ کھولیں اور مینی فیسٹ پڑھیں", "APK → buka zip dan baca manifes");
        put("APKs · استعادة الحساب · مزامنة.", "APKs · account restore · sync.", "APK · restauration du compte · synchro.", "APK · restaurar cuenta · sincronizar", "APKs · Konto wiederherstellen · Sync", "APK · hesap geri yükleme · eşitleme", "APK · восстановление аккаунта · синхронизация", "APK · खाता बहाली · सिंक", "APK · اکاؤنٹ بحالی · ہم آہنگی", "APK · pemulihan akun · sinkron");
        put("Office → python-docx/openpyxl أو فك الـzip", "Office → python-docx/openpyxl or unzip", "Office → python-docx/openpyxl ou dézipper", "Office → python-docx/openpyxl o descomprimir", "Office → python-docx/openpyxl oder entpacken", "Office → python-docx/openpyxl veya zipi aç", "Office → python-docx/openpyxl или распакуйте", "Office → python-docx/openpyxl या ज़िप खोलें", "Office → python-docx/openpyxl یا زپ کھولیں", "Office → python-docx/openpyxl atau buka zip");
        put("؟", "?", "?", "?", "?", "?", "?", "?", "?", "?");
        put("أداة", "tool", "outil", "herramienta", "Werkzeug", "araç", "инструмент", "टूल", "اوزار", "alat");
        put("أدوات وتشخيص", "Tools & diagnostics", "Outils et diagnostic", "Herramientas y diagnóstico", "Werkzeuge & Diagnose", "Araçlar ve tanılama", "Инструменты и диагностика", "टूल्स और जाँच", "اوزار اور تشخیص", "Alat & diagnostik");
        put("أرشيف → فك ضغطه ثم اقرأ", "Archive → extract then read", "Archive → extraire puis lire", "Archivo → extraer y leer", "Archiv → entpacken, dann lesen", "Arşiv → aç ve oku", "Архив → распакуйте и прочтите", "आर्काइव → खोलें फिर पढ़ें", "آرکائیو → کھولیں پھر پڑھیں", "Arsip → ekstrak lalu baca");
        put("أهلاً بيك 👋", "Welcome 👋", "Bienvenue 👋", "Bienvenido 👋", "Willkommen 👋", "Hoş geldin 👋", "Добро пожаловать 👋", "स्वागत है 👋", "خوش آمدید 👋", "Selamat datang 👋");
        put("أول ما الوكيل يبني تطبيق ويبعت APK\\nأو أرشيف سورس، هتلاقيه هنا جاهز للتحميل.", "When the agent ships an APK or a source archive, it shows up here ready to download.", "Dès que l'agent livre un APK ou une archive source, elle apparaît ici.", "Cuando el agente envíe un APK o un archivo fuente, aparecerá aquí.", "Sobald der Agent eine APK oder ein Quellarchiv liefert, erscheint sie hier.", "Ajan bir APK veya kaynak arşivi gönderdiğinde burada görünür.", "Когда агент пришлёт APK или архив исходников, он появится здесь.", "जैसे ही एजेंट APK या सोर्स आर्काइव भेजेगा, वह यहाँ दिखेगा।", "جیسے ہی ایجنٹ APK یا سورس آرکائیو بھیجے گا، وہ یہاں دکھے گا۔", "Saat agen mengirim APK atau arsip sumber, berkas muncul di sini.");
        put("إبقاء الشاشة مفتوحة", "Keep screen awake", "Garder l'écran allumé", "Mantener pantalla activa", "Bildschirm anlassen", "Ekranı açık tut", "Не гасить экран", "स्क्रीन चालू रखें", "اسکرین چالو رکھیں", "Layar tetap menyala");
        put("إخفاء", "Hide", "Masquer", "Ocultar", "Ausblenden", "Gizle", "Скрыть", "छिपाएँ", "چھپائیں", "Sembunyikan");
        put("إرسال", "Send", "Envoyer", "Enviar", "Senden", "Gönder", "Отправить", "भेजें", "بھیجیں", "Kirim");
        put("إرفاق", "Attach", "Joindre", "Adjuntar", "Anhängen", "Ekle", "Прикрепить", "संलग्न करें", "منسلک کریں", "Lampirkan");
        put("إشعار عند نهاية الرد", "Notify when a reply ends", "Notifier à la fin de la réponse", "Avisar al terminar la respuesta", "Hinweis am Ende der Antwort", "Yanıt bitince bildir", "Уведомить об окончании ответа", "जवाब पूरा होने पर सूचना", "جواب مکمل ہونے پر اطلاع", "Beri tahu saat balasan selesai");
        put("إعادة المحاولة", "Retry", "Réessayer", "Reintentar", "Erneut versuchen", "Tekrar dene", "Повторить", "फिर कोशिश करें", "دوبارہ کوشش", "Coba lagi");
        put("إعادة تسمية", "Rename", "Renommer", "Renombrar", "Umbenennen", "Yeniden adlandır", "Переименовать", "नाम बदलें", "نام بدلیں", "Ganti nama");
        put("إغلاق", "Close", "Fermer", "Cerrar", "Schließen", "Kapat", "Закрыть", "बंद करें", "بند کریں", "Tutup");
        put("إلغاء", "Cancel", "Annuler", "Cancelar", "Abbrechen", "İptal", "Отмена", "रद्द", "منسوخ", "Batal");
        put("ابحث في محادثاتك…", "Search your chats…", "Rechercher vos discussions…", "Busca en tus chats…", "Chats durchsuchen…", "Sohbetlerde ara…", "Поиск по чатам…", "अपनी चैट खोजें…", "اپنی گفتگو تلاش کریں…", "Cari obrolan Anda…");
        put("ابدأ أول محادثة", "Start your first chat", "Commencez votre première discussion", "Empieza tu primer chat", "Starte deinen ersten Chat", "İlk sohbetini başlat", "Начните первый чат", "पहली चैट शुरू करें", "پہلی گفتگو شروع کریں", "Mulai obrolan pertama");
        put("ابعتلي السورس + الـ APK", "Send me the source + APK", "Envoie-moi la source + l'APK", "Envíame el código + APK", "Schick mir Quelle + APK", "Kaynağı + APK'yı gönder", "Пришли исходники + APK", "सोर्स + APK भेजें", "سورس + APK بھیجیں", "Kirim sumber + APK");
        put("اتجاهل السؤال", "Skip the question", "Ignorer la question", "Ignorar la pregunta", "Frage überspringen", "Soruyu atla", "Пропустить вопрос", "सवाल छोड़ें", "سوال چھوڑیں", "Lewati pertanyaan");
        put("اتحذفت — تقدر ترجّعها", "Deleted — you can restore it", "Supprimée — vous pouvez la restaurer", "Eliminado — puedes restaurarlo", "Gelöscht — wiederherstellbar", "Silindi — geri getirebilirsin", "Удалено — можно восстановить", "हटा दिया — वापस ला सकते हैं", "حذف ہو گئی — واپس لا سکتے ہیں", "Terhapus — bisa dipulihkan");
        put("اتحفظ ✅", "Saved ✅", "Enregistré ✅", "Guardado ✅", "Gespeichert ✅", "Kaydedildi ✅", "Сохранено ✅", "सहेजा गया ✅", "محفوظ ✅", "Tersimpan ✅");
        put("اتمسح", "Cleared", "Effacé", "Borrado", "Geleert", "Temizlendi", "Очищено", "साफ़ किया", "صاف ہوا", "Dibersihkan");
        put("اتنسخ ✅", "Copied ✅", "Copié ✅", "Copiado ✅", "Kopiert ✅", "Kopyalandı ✅", "Скопировано ✅", "कॉपी हुआ ✅", "نقل ہوا ✅", "Tersalin ✅");
        put("اختار الإجابة المناسبة وهيكمّل الشغل", "Pick the right answer and the build continues", "Choisissez la bonne réponse et le travail continue", "Elige la respuesta y el trabajo continúa", "Antwort wählen, dann geht es weiter", "Doğru yanıtı seç, iş devam eder", "Выберите ответ — работа продолжится", "सही जवाब चुनें, काम आगे बढ़ेगा", "درست جواب منتخب کریں، کام آگے بڑھے گا", "Pilih jawaban dan pekerjaan berlanjut");
        put("استرجاع المحادثات المحذوفة", "Restore deleted chats", "Restaurer les discussions supprimées", "Restaurar chats eliminados", "Gelöschte Chats wiederherstellen", "Silinen sohbetleri geri getir", "Восстановить удалённые чаты", "हटाई चैट वापस लाएँ", "حذف شدہ گفتگو واپس لائیں", "Pulihkan obrolan terhapus");
        put("استعادة بالباسورد", "Restore with password", "Restaurer par mot de passe", "Restaurar con contraseña", "Mit Passwort wiederherstellen", "Şifreyle geri yükle", "Восстановить по паролю", "पासवर्ड से बहाल करें", "پاس ورڈ سے بحالی", "Pulihkan dengan sandi");
        put("استعادة بالباسورد (الإيميل)", "Restore with password (email)", "Restaurer par mot de passe (e-mail)", "Restaurar con contraseña (correo)", "Mit Passwort (E-Mail) wiederherstellen", "Şifreyle (e-posta) geri yükle", "Восстановить по паролю (e-mail)", "पासवर्ड से बहाल करें (ईमेल)", "پاس ورڈ سے بحالی (ای میل)", "Pulihkan dengan sandi (email)");
        put("استعادة تلقائية من الجهاز", "Automatic restore from device", "Restauration automatique depuis l'appareil", "Restauración automática del dispositivo", "Automatisch vom Gerät wiederherstellen", "Cihazdan otomatik geri yükleme", "Автовосстановление с устройства", "डिवाइस से ऑटो बहाली", "ڈیوائس سے خودکار بحالی", "Pemulihan otomatis dari perangkat");
        put("اسم المحادثة", "Chat name", "Nom de la discussion", "Nombre del chat", "Chat-Name", "Sohbet adı", "Название чата", "चैट का नाम", "گفتگو کا نام", "Nama obrolan");
        put("اضغط ＋ واطلب أي تطبيق — الوكيل يبنيه ويبعتلك الـ APK.\\nكل محادثة وملفاتها بتتحفظ", "Tap ＋ and request any app — the agent builds it and sends the APK. Every chat and its files are saved.", "Appuyez sur ＋ et demandez une app — l'agent la construit et envoie l'APK. Tout est sauvegardé.", "Pulsa ＋ y pide una app — el agente la crea y envía el APK. Todo se guarda.", "Tippe ＋ und wünsche eine App — der Agent baut sie und sendet die APK. Alles wird gespeichert.", "＋ bas ve bir uygulama iste — ajan yapar ve APK'yı gönderir. Her şey kaydedilir.", "Нажмите ＋ и закажите приложение — агент соберёт его и пришлёт APK. Всё сохраняется.", "＋ दबाएँ और ऐप माँगें — एजेंट उसे बनाकर APK भेजेगा। सब कुछ सहेजा जाता है।", "＋ دبائیں اور ایپ مانگیں — ایجنٹ اسے بنا کر APK بھیجے گا۔ سب محفوظ رہتا ہے۔", "Tekan ＋ dan minta aplikasi — agen membuatnya dan mengirim APK. Semua tersimpan.");
        put("اعرض آخر 40 خطأ لو حصل مشكلة", "Show the last 40 errors if something breaks", "Afficher les 40 dernières erreurs", "Ver los últimos 40 errores", "Letzte 40 Fehler anzeigen", "Son 40 hatayı göster", "Показать последние 40 ошибок", "आख़िरी 40 त्रुटियाँ दिखाएँ", "آخری 40 خرابیاں دکھائیں", "Tampilkan 40 error terakhir");
        put("اعمل لي تطبيق آلة حاسبة بواجهة عربية", "Build me a calculator app", "Crée-moi une application calculatrice", "Créame una calculadora", "Baue mir einen Taschenrechner", "Bana hesap makinesi yap", "Сделай мне калькулятор", "मुझे कैलकुलेटर ऐप बनाओ", "مجھے کیلکولیٹر ایپ بنائیں", "Buatkan aplikasi kalkulator");
        put("افتح التطبيق تشوف النتيجة", "Open the app to see the result", "Ouvrez l'app pour voir le résultat", "Abre la app para ver el resultado", "App öffnen, um das Ergebnis zu sehen", "Sonucu görmek için uygulamayı aç", "Откройте приложение, чтобы увидеть результат", "नतीजा देखने के लिए ऐप खोलें", "نتیجہ دیکھنے کے لیے ایپ کھولیں", "Buka aplikasi untuk melihat hasilnya");
        put("افتح المحادثة الأول", "Open a chat first", "Ouvrez d'abord une discussion", "Abre un chat primero", "Öffne zuerst einen Chat", "Önce bir sohbet aç", "Сначала откройте чат", "पहले चैट खोलें", "پہلے گفتگو کھولیں", "Buka obrolan dulu");
        put("اقرأ محتواه", "Read its content", "Lire son contenu", "Lee su contenido", "Inhalt lesen", "İçeriğini oku", "Прочитайте содержимое", "इसकी सामग्री पढ़ें", "اس کا مواد پڑھیں", "Baca isinya");
        put("اقرا محتوى كل ملف فعليًا قبل ما ترد.", "Actually read every file before replying.", "Lisez vraiment chaque fichier avant de répondre.", "Lee cada archivo de verdad antes de responder.", "Lies jede Datei wirklich, bevor du antwortest.", "Yanıtlamadan önce her dosyayı gerçekten oku.", "Прочитайте каждый файл, прежде чем отвечать.", "जवाब देने से पहले हर फ़ाइल पढ़ें।", "جواب دینے سے پہلے ہر فائل پڑھیں۔", "Baca setiap berkas sebelum menjawab.");
        put("اكتب إجابتك…", "Type your answer…", "Écrivez votre réponse…", "Escribe tu respuesta…", "Antwort eingeben…", "Yanıtını yaz…", "Введите ответ…", "अपना जवाब लिखें…", "اپنا جواب لکھیں…", "Tulis jawaban…");
        put("اكتب الباسورد بتاعك", "Enter your password", "Entrez votre mot de passe", "Escribe tu contraseña", "Passwort eingeben", "Şifreni gir", "Введите пароль", "अपना पासवर्ड डालें", "اپنا پاس ورڈ لکھیں", "Masukkan kata sandi");
        put("اكتب الباسورد فوق الأول", "Enter the password above first", "Entrez d'abord le mot de passe ci-dessus", "Escribe la contraseña de arriba primero", "Erst das Passwort oben eingeben", "Önce yukarıdaki şifreyi gir", "Сначала введите пароль выше", "पहले ऊपर वाला पासवर्ड डालें", "پہلے اوپر والا پاس ورڈ لکھیں", "Masukkan sandi di atas dulu");
        put("اكتب باسوردك الأول عشان نستعيد الحساب", "Enter your password first so we can restore the account", "Entrez votre mot de passe pour restaurer le compte", "Escribe tu contraseña para restaurar la cuenta", "Passwort eingeben, um das Konto wiederherzustellen", "Hesabı geri almak için şifreni gir", "Введите пароль, чтобы восстановить аккаунт", "खाता बहाल करने के लिए पासवर्ड डालें", "اکاؤنٹ بحال کرنے کے لیے پاس ورڈ لکھیں", "Masukkan sandi untuk memulihkan akun");
        put("اكتب طلبك تحت — أو ارفق ملف/صورة وحلّلها.\\nبيتبني أي تطبيق ويتبعتلك كـ APK جاهز.", "Type below — or attach a file/image to analyse. Any app gets built and sent as an APK.", "Écrivez ci-dessous — ou joignez un fichier à analyser. Toute app est construite et envoyée en APK.", "Escribe abajo — o adjunta un archivo para analizar. Cualquier app se crea y se envía como APK.", "Schreib unten — oder hänge eine Datei an. Jede App wird gebaut und als APK gesendet.", "Aşağıya yaz — ya da dosya ekle. Her uygulama yapılır ve APK olarak gönderilir.", "Напишите ниже — или прикрепите файл. Любое приложение собирается и приходит как APK.", "नीचे लिखें — या फ़ाइल संलग्न करें। कोई भी ऐप बनकर APK के रूप में भेजा जाता है।", "نیچے لکھیں — یا فائل منسلک کریں۔ کوئی بھی ایپ بنا کر APK بھیجی جاتی ہے۔", "Tulis di bawah — atau lampirkan berkas. Aplikasi apa pun dibuat dan dikirim sebagai APK.");
        put("اكتب طلبك…", "Type your request…", "Écrivez votre demande…", "Escribe tu solicitud…", "Anfrage eingeben…", "İsteğini yaz…", "Введите запрос…", "अनुरोध लिखें…", "درخواست لکھیں…", "Tulis permintaan…");
        put("الآن", "now", "maintenant", "ahora", "jetzt", "şimdi", "сейчас", "अभी", "ابھی", "sekarang");
        put("الإعدادات", "Settings", "Réglages", "Ajustes", "Einstellungen", "Ayarlar", "Настройки", "सेटिंग्स", "ترتیبات", "Pengaturan");
        put("الباسورد اتنسخ ✅", "Password copied ✅", "Mot de passe copié ✅", "Contraseña copiada ✅", "Passwort kopiert ✅", "Şifre kopyalandı ✅", "Пароль скопирован ✅", "पासवर्ड कॉपी हुआ ✅", "پاس ورڈ نقل ہوا ✅", "Sandi tersalin ✅");
        put("الباسورد لازم يكون 4 حروف على الأقل", "Password must be at least 4 characters", "Le mot de passe doit faire au moins 4 caractères", "La contraseña debe tener 4 caracteres", "Passwort braucht mindestens 4 Zeichen", "Şifre en az 4 karakter olmalı", "Пароль не короче 4 символов", "पासवर्ड कम से कम 4 अक्षर", "پاس ورڈ کم از کم 4 حروف", "Sandi minimal 4 karakter");
        put("الباسورد هو حسابك. نفس الباسورد على أي جهاز\\nأو شبكة أو VPN بيرجّع نفس الحساب وك", "The password is your account. The same password on any device or network restores the same account.", "Le mot de passe est votre compte. Le même mot de passe restaure le même compte partout.", "La contraseña es tu cuenta. La misma contraseña restaura la misma cuenta.", "Das Passwort ist dein Konto. Gleiches Passwort = gleiches Konto.", "Şifre hesabındır. Aynı şifre aynı hesabı geri getirir.", "Пароль — это ваш аккаунт. Тот же пароль возвращает тот же аккаунт.", "पासवर्ड ही आपका खाता है। वही पासवर्ड वही खाता लौटाता है।", "پاس ورڈ ہی آپ کا اکاؤنٹ ہے۔ وہی پاس ورڈ وہی اکاؤنٹ واپس دیتا ہے۔", "Sandi adalah akun Anda. Sandi sama mengembalikan akun sama.");
        put("الثيم", "Theme", "Thème", "Tema", "Design", "Tema", "Тема", "थीम", "تھیم", "Tema");
        put("الحساب والسيرفر", "Account & server", "Compte et serveur", "Cuenta y servidor", "Konto & Server", "Hesap ve sunucu", "Аккаунт и сервер", "खाता और सर्वर", "اکاؤنٹ اور سرور", "Akun & server");
        put("الحساب:", "Account:", "Compte :", "Cuenta:", "Konto:", "Hesap:", "Аккаунт:", "खाता:", "اکاؤنٹ:", "Akun:");
        put("الدخول مطلوب", "Sign-in required", "Connexion requise", "Inicio de sesión requerido", "Anmeldung nötig", "Giriş gerekli", "Требуется вход", "साइन इन ज़रूरी", "داخل ہونا ضروری", "Perlu masuk");
        put("السيرفر", "Server", "Serveur", "Servidor", "Server", "Sunucu", "Сервер", "सर्वर", "سرور", "Server");
        put("السيرفر:", "Server:", "Serveur :", "Servidor:", "Server:", "Sunucu:", "Сервер:", "सर्वर:", "سرور:", "Server:");
        put("اللي حذفته ولسه على السيرفر", "Deleted items still on the server", "Éléments supprimés encore sur le serveur", "Eliminados que siguen en el servidor", "Gelöscht, noch auf dem Server", "Sunucuda kalan silinmişler", "Удалённое, но ещё на сервере", "जो हटाया पर सर्वर पर है", "جو حذف ہوا مگر سرور پر ہے", "Yang terhapus masih di server");
        put("المحادثات", "Chats", "Discussions", "Chats", "Chats", "Sohbetler", "Чаты", "चैट", "گفتگو", "Obrolan");
        put("المحادثات والحساب", "Chats & account", "Discussions et compte", "Chats y cuenta", "Chats & Konto", "Sohbetler ve hesap", "Чаты и аккаунт", "चैट और खाता", "گفتگو اور اکاؤنٹ", "Obrolan & akun");
        put("المحادثة دي شغالة…", "This chat is running…", "Cette discussion est en cours…", "Este chat está en marcha…", "Dieser Chat läuft…", "Bu sohbet çalışıyor…", "Этот чат работает…", "यह चैट चल रही है…", "یہ گفتگو چل رہی ہے…", "Obrolan ini berjalan…");
        put("المظهر والسلوك", "Appearance & behavior", "Apparence et comportement", "Apariencia y comportamiento", "Aussehen & Verhalten", "Görünüm ve davranış", "Вид и поведение", "दिखावट और व्यवहार", "ظاہری شکل و رویہ", "Tampilan & perilaku");
        put("الملفات", "Files", "Fichiers", "Archivos", "Dateien", "Dosyalar", "Файлы", "फ़ाइलें", "فائلیں", "Berkas");
        put("النسخة", "Version", "Version", "Versión", "Version", "Sürüm", "Версия", "संस्करण", "ورژن", "Versi");
        put("✦ الوكيل", "✦ Assistant", "✦ Assistant", "✦ Asistente", "✦ Assistent", "✦ Asistan", "✦ Ассистент", "✦ सहायक", "✦ معاون", "✦ Asisten");
        put("أنت", "You", "Vous", "Tú", "Du", "Sen", "Вы", "आप", "آپ", "Anda");
        put("الوكيل بيكمل الشغل…", "The agent is continuing…", "L'agent continue…", "El agente continúa…", "Der Agent arbeitet weiter…", "Ajan devam ediyor…", "Агент продолжает…", "एजेंट काम कर रहा है…", "ایجنٹ کام کر رہا ہے…", "Agen melanjutkan…");
        put("الوكيل بيكمل…", "The agent continues…", "L'agent continue…", "El agente continúa…", "Der Agent macht weiter…", "Ajan devam ediyor…", "Агент продолжает…", "एजेंट जारी रख रहा है…", "ایجنٹ جاری رکھ رہا ہے…", "Agen melanjutkan…");
        put("الوكيل بيكمّل الشغل دلوقتي…", "The agent is working now…", "L'agent travaille…", "El agente trabaja ahora…", "Der Agent arbeitet jetzt…", "Ajan şimdi çalışıyor…", "Агент работает…", "एजेंट अभी काम कर रहा है…", "ایجنٹ ابھی کام کر رہا ہے…", "Agen sedang bekerja…");
        put("الوكيل بيكمّل الشغل…", "The agent is continuing…", "L'agent continue…", "El agente continúa…", "Der Agent arbeitet weiter…", "Ajan devam ediyor…", "Агент продолжает…", "एजेंट जारी रख रहा है…", "ایجنٹ جاری رکھ رہا ہے…", "Agen melanjutkan…");
        put("الوكيل عايز يتأكد من حاجة", "The agent needs to confirm something", "L'agent veut confirmer", "El agente quiere confirmar algo", "Der Agent möchte etwas klären", "Ajan bir şeyi onaylamak istiyor", "Агент хочет уточнить", "एजेंट कुछ पुष्टि करना चाहता है", "ایجنٹ کچھ تصدیق چاہتا ہے", "Agen ingin memastikan sesuatu");
        put("الوكيل عايز يكمّل — اكتب رسالتك أو انتظر", "The agent wants to continue — type or wait", "L'agent veut continuer — écrivez ou attendez", "El agente quiere continuar — escribe o espera", "Der Agent will weitermachen — schreib oder warte", "Ajan devam etmek istiyor — yaz veya bekle", "Агент хочет продолжить — напишите или подождите", "एजेंट आगे बढ़ना चाहता है — लिखें या रुकें", "ایجنٹ آگے بڑھنا چاہتا ہے — لکھیں یا انتظار کریں", "Agen ingin lanjut — tulis atau tunggu");
        put("الوكيل مستني إجابتك", "The agent is waiting for you", "L'agent attend votre réponse", "El agente espera tu respuesta", "Der Agent wartet auf dich", "Ajan seni bekliyor", "Агент ждёт ответа", "एजेंट आपके जवाब का इंतज़ार कर रहा है", "ایجنٹ آپ کے جواب کا منتظر ہے", "Agen menunggu jawaban");
        put("باسورد الحساب (إجباري)", "Account password (required)", "Mot de passe (obligatoire)", "Contraseña (obligatoria)", "Konto-Passwort (Pflicht)", "Hesap şifresi (zorunlu)", "Пароль аккаунта (обязательно)", "खाता पासवर्ड (ज़रूरी)", "اکاؤنٹ پاس ورڈ (لازمی)", "Sandi akun (wajib)");
        put("باسورد جديد؟ هيتعمل حساب جديد تلقائيًا.\\nجهاز واحد = حساب واحد.", "New password? A new account is created automatically. One device = one account.", "Nouveau mot de passe ? Un compte sera créé. Un appareil = un compte.", "¿Nueva contraseña? Se crea una cuenta nueva. Un dispositivo = una cuenta.", "Neues Passwort? Ein neues Konto wird erstellt. Ein Gerät = ein Konto.", "Yeni şifre? Yeni hesap açılır. Bir cihaz = bir hesap.", "Новый пароль? Аккаунт создастся автоматически. Одно устройство = один аккаунт.", "नया पासवर्ड? नया खाता बनेगा। एक डिवाइस = एक खाता।", "نیا پاس ورڈ؟ نیا اکاؤنٹ بنے گا۔ ایک ڈیوائس = ایک اکاؤنٹ۔", "Sandi baru? Akun baru dibuat otomatis. Satu perangkat = satu akun.");
        put("باسوردك", "Your password", "Votre mot de passe", "Tu contraseña", "Dein Passwort", "Şifren", "Ваш пароль", "आपका पासवर्ड", "آپ کا پاس ورڈ", "Sandi Anda");
        put("باسوردك (4 حروف على الأقل)", "Your password (4+ characters)", "Votre mot de passe (4 caractères min.)", "Tu contraseña (mín. 4 caracteres)", "Dein Passwort (min. 4 Zeichen)", "Şifren (en az 4 karakter)", "Ваш пароль (мин. 4 символа)", "आपका पासवर्ड (कम से कम 4)", "آپ کا پاس ورڈ (کم از کم 4)", "Sandi Anda (min. 4 karakter)");
        put("بترجّع الحساب والباسورد", "Restores the account and password", "Restaure le compte et le mot de passe", "Restaura la cuenta y la contraseña", "Stellt Konto und Passwort wieder her", "Hesabı ve şifreyi geri getirir", "Восстанавливает аккаунт и пароль", "खाता और पासवर्ड बहाल करता है", "اکاؤنٹ اور پاس ورڈ بحال کرتا ہے", "Mengembalikan akun dan sandi");
        put("بجيب الرد", "Fetching the reply", "Récupération de la réponse", "Obteniendo la respuesta", "Antwort wird geladen", "Yanıt alınıyor", "Получаю ответ", "जवाब लाया जा रहा है", "جواب لایا جا رہا ہے", "Mengambil balasan");
        put("بجيب محادثاتك من السيرفر…", "Loading your chats from the server…", "Chargement des discussions…", "Cargando tus chats…", "Chats werden geladen…", "Sohbetler yükleniyor…", "Загружаю чаты…", "चैट लोड हो रही हैं…", "گفتگو لوڈ ہو رہی ہے…", "Memuat obrolan…");
        put("بحث", "Search", "Rechercher", "Buscar", "Suchen", "Ara", "Поиск", "खोज", "تلاش", "Cari");
        put("بصمة الجهاز:", "Device fingerprint:", "Empreinte de l'appareil :", "Huella del dispositivo:", "Gerätefingerabdruck:", "Cihaz parmak izi:", "Отпечаток устройства:", "डिवाइस फिंगरप्रिंट:", "ڈیوائس فنگر پرنٹ:", "Sidik perangkat:");
        put("بنجيب الرد الكامل من السيرفر…", "Fetching the full reply from the server…", "Récupération de la réponse complète…", "Obteniendo la respuesta completa…", "Vollständige Antwort wird geladen…", "Tam yanıt alınıyor…", "Получаю полный ответ…", "पूरा जवाब लाया जा रहा है…", "پورا جواب لایا جا رہا ہے…", "Mengambil balasan lengkap…");
        put("بنجيب المحادثة من السيرفر…", "Loading the chat from the server…", "Chargement de la discussion…", "Cargando el chat…", "Chat wird geladen…", "Sohbet yükleniyor…", "Загружаю чат…", "चैट लोड हो रही है…", "گفتگو لوڈ ہو رہی ہے…", "Memuat obrolan…");
        put("بندخل على حسابك…", "Signing in…", "Connexion…", "Iniciando sesión…", "Anmeldung läuft…", "Giriş yapılıyor…", "Вхожу в аккаунт…", "साइन इन हो रहा है…", "داخل ہو رہے ہیں…", "Masuk ke akun…");
        put("بندوّر على حساب الجهاز ده…", "Looking for this device's account…", "Recherche du compte de cet appareil…", "Buscando la cuenta de este dispositivo…", "Konto dieses Geräts wird gesucht…", "Bu cihazın hesabı aranıyor…", "Ищу аккаунт этого устройства…", "इस डिवाइस का खाता खोजा जा रहा है…", "اس ڈیوائس کا اکاؤنٹ ڈھونڈا جا رہا ہے…", "Mencari akun perangkat ini…");
        put("بندوّر على ملفات على السيرفر…", "Looking for files on the server…", "Recherche de fichiers sur le serveur…", "Buscando archivos en el servidor…", "Dateien auf dem Server werden gesucht…", "Sunucuda dosya aranıyor…", "Ищу файлы на сервере…", "सर्वर पर फ़ाइलें खोजी जा रही हैं…", "سرور پر فائلیں ڈھونڈی جا رہی ہیں…", "Mencari berkas di server…");
        put("بنرفع", "Uploading", "Envoi", "Subiendo", "Wird hochgeladen", "Yükleniyor", "Загружаю", "अपलोड हो रहा है", "اپلوڈ ہو رہا ہے", "Mengunggah");
        put("بنزامن…", "Syncing…", "Synchronisation…", "Sincronizando…", "Synchronisiere…", "Eşitleniyor…", "Синхронизация…", "सिंक हो रहा है…", "ہم آہنگ ہو رہا ہے…", "Menyinkronkan…");
        put("بنستعيد الحساب… ممكن تاخد دقيقة", "Restoring the account… this can take a minute", "Restauration… cela peut prendre une minute", "Restaurando la cuenta… puede tardar un minuto", "Konto wird wiederhergestellt… kann eine Minute dauern", "Hesap geri yükleniyor… bir dakika sürebilir", "Восстанавливаю аккаунт… может занять минуту", "खाता बहाल हो रहा है… एक मिनट लग सकता है", "اکاؤنٹ بحال ہو رہا ہے… ایک منٹ لگ سکتا ہے", "Memulihkan akun… bisa satu menit");
        put("بنفتح محادثة جديدة…", "Creating a new chat…", "Création d'une nouvelle discussion…", "Creando un chat nuevo…", "Neuer Chat wird erstellt…", "Yeni sohbet açılıyor…", "Создаю новый чат…", "नई चैट बन रही है…", "نئی گفتگو بن رہی ہے…", "Membuat obrolan baru…");
        put("بيفكر…", "Thinking…", "Réflexion…", "Pensando…", "Denkt…", "Düşünüyor…", "Думает…", "सोच रहा है…", "سوچ رہا ہے…", "Berpikir…");
        put("بيكتب…", "Typing…", "Saisie…", "Escribiendo…", "Schreibt…", "Yazıyor…", "Печатает…", "लिख रहा है…", "لکھ رہا ہے…", "Menulis…");
        put("تأكيد الاختيارات", "Confirm choices", "Confirmer les choix", "Confirmar selección", "Auswahl bestätigen", "Seçimi onayla", "Подтвердить выбор", "चयन पक्का करें", "انتخاب کی تصدیق", "Konfirmasi pilihan");
        put("تثبيت", "Install", "Installer", "Instalar", "Installieren", "Kur", "Установить", "इंस्टॉल", "انسٹال", "Pasang");
        put("تحميل", "Download", "Télécharger", "Descargar", "Herunterladen", "İndir", "Скачать", "डाउनलोड", "ڈاؤن لوڈ", "Unduh");
        put("تخطّي — كمّل من غير أسئلة", "Skip — continue without answers", "Passer — continuer sans réponses", "Saltar — continuar sin respuestas", "Überspringen — ohne Antworten weiter", "Atla — yanıtsız devam", "Пропустить — продолжить без ответов", "छोड़ें — बिना जवाब आगे बढ़ें", "چھوڑیں — بغیر جواب آگے بڑھیں", "Lewati — lanjut tanpa jawaban");
        put("تسجيل خروج", "Sign out", "Se déconnecter", "Cerrar sesión", "Abmelden", "Çıkış yap", "Выйти", "साइन आउट", "خارج ہوں", "Keluar");
        put("تغيير السيرفر", "Change server", "Changer de serveur", "Cambiar servidor", "Server ändern", "Sunucuyu değiştir", "Сменить сервер", "सर्वर बदलें", "سرور بدلیں", "Ganti server");
        put("تم", "Done", "Terminé", "Hecho", "Fertig", "Tamam", "Готово", "पूर्ण", "مکمل", "Selesai");
        put("تم إرسال إجابتك ✅", "Your answer was sent ✅", "Votre réponse a été envoyée ✅", "Tu respuesta fue enviada ✅", "Antwort gesendet ✅", "Yanıtın gönderildi ✅", "Ответ отправлен ✅", "आपका जवाब भेजा गया ✅", "آپ کا جواب بھیج دیا گیا ✅", "Jawaban terkirim ✅");
        put("تم التخطي", "Skipped", "Passé", "Omitido", "Übersprungen", "Atlandı", "Пропущено", "छोड़ दिया", "چھوڑ دیا", "Dilewati");
        put("تمام", "OK", "D'accord", "Vale", "OK", "Tamam", "Хорошо", "ठीक", "ٹھیک", "Oke");
        put("جاهز للتحميل", "Ready to download", "Prêt à télécharger", "Listo para descargar", "Bereit zum Download", "İndirmeye hazır", "Готово к скачиванию", "डाउनलोड के लिए तैयार", "ڈاؤن لوڈ کے لیے تیار", "Siap diunduh");
        put("جاوب على كل الأسئلة وبعدها اضغط «إرسال الإجابات»", "Answer all questions, then tap “Send answers”", "Répondez à toutes les questions puis appuyez sur « Envoyer »", "Responde todas las preguntas y pulsa «Enviar respuestas»", "Beantworte alle Fragen und tippe «Antworten senden»", "Tüm soruları yanıtla, sonra «Yanıtları gönder»e bas", "Ответьте на все вопросы и нажмите «Отправить ответы»", "सभी सवालों के जवाब दें फिर «जवाब भेजें» दबाएँ", "سب سوالوں کے جواب دیں پھر «جوابات بھیجیں» دبائیں", "Jawab semua pertanyaan lalu tekan «Kirim jawaban»");
        put("جاوبت", "Answered", "Répondu", "Respondido", "Beantwortet", "Yanıtlandı", "Отвечено", "जवाब दिया", "جواب دیا", "Dijawab");
        put("جيب كل محادثاتك من السيرفر", "Fetch all your chats from the server", "Récupérer toutes vos discussions", "Traer todos tus chats", "Alle Chats vom Server holen", "Tüm sohbetleri sunucudan al", "Получить все чаты с сервера", "सभी चैट सर्वर से लाएँ", "سب گفتگو سرور سے لائیں", "Ambil semua obrolan dari server");
        put("حذف", "Delete", "Supprimer", "Eliminar", "Löschen", "Sil", "Удалить", "हटाएँ", "حذف", "Hapus");
        put("حساب تلقائي", "Automatic account", "Compte automatique", "Cuenta automática", "Automatisches Konto", "Otomatik hesap", "Автоаккаунт", "ऑटो खाता", "خودکار اکاؤنٹ", "Akun otomatis");
        put("حفظ", "Save", "Enregistrer", "Guardar", "Speichern", "Kaydet", "Сохранить", "सहेजें", "محفوظ", "Simpan");
        put("حفظ + دخول", "Save & sign in", "Enregistrer et se connecter", "Guardar e iniciar sesión", "Speichern & anmelden", "Kaydet ve giriş yap", "Сохранить и войти", "सहेजें और साइन इन", "محفوظ اور داخل", "Simpan & masuk");
        put("حوّل السكربت ده لتطبيق APK", "Turn this script into an APK", "Transforme ce script en APK", "Convierte este script en APK", "Mach aus dem Skript eine APK", "Bu betiği APK yap", "Преврати этот скрипт в APK", "इस स्क्रिप्ट को APK बनाओ", "اس اسکرپٹ کو APK بنائیں", "Ubah skrip ini jadi APK");
        put("خطأ", "Error", "Erreur", "Error", "Fehler", "Hata", "Ошибка", "त्रुटि", "خرابی", "Galat");
        put("خيارات", "Options", "Options", "Opciones", "Optionen", "Seçenekler", "Опции", "विकल्प", "اختیارات", "Opsi");
        put("خيارات المحادثة", "Chat options", "Options de la discussion", "Opciones del chat", "Chat-Optionen", "Sohbet seçenekleri", "Опции чата", "चैट विकल्प", "گفتگو کے اختیارات", "Opsi obrolan");
        put("د", "m", "min", "min", "Min", "dk", "мин", "मि", "منٹ", "mnt");
        put("داكن", "Dark", "Sombre", "Oscuro", "Dunkel", "Koyu", "Тёмная", "गहरा", "گہرا", "Gelap");
        put("دخول بالباسورد", "Sign in with password", "Connexion par mot de passe", "Entrar con contraseña", "Mit Passwort anmelden", "Şifreyle giriş", "Вход по паролю", "पासवर्ड से साइन इन", "پاس ورڈ سے داخل", "Masuk dengan sandi");
        put("دي ملفاتي", "These are my files", "Voici mes fichiers", "Estos son mis archivos", "Das sind meine Dateien", "Bunlar benim dosyalarım", "Это мои файлы", "ये मेरी फ़ाइलें हैं", "یہ میری فائلیں ہیں", "Ini berkas saya");
        put("رجوع", "Back", "Retour", "Atrás", "Zurück", "Geri", "Назад", "वापस", "واپس", "Kembali");
        put("رسالة", "message", "message", "mensaje", "Nachricht", "mesaj", "сообщение", "संदेश", "پیغام", "pesan");
        put("س", "h", "h", "h", "Std", "sa", "ч", "घं", "گھنٹہ", "j");
        put("سؤال", "question", "question", "pregunta", "Frage", "soru", "вопрос", "सवाल", "سوال", "pertanyaan");
        put("سجل الأخطاء", "Error log", "Journal d'erreurs", "Registro de errores", "Fehlerprotokoll", "Hata günlüğü", "Журнал ошибок", "त्रुटि लॉग", "خرابیوں کا لاگ", "Log galat");
        put("سجّل دخول الأول", "Sign in first", "Connectez-vous d'abord", "Inicia sesión primero", "Erst anmelden", "Önce giriş yap", "Сначала войдите", "पहले साइन इन करें", "پہلے داخل ہوں", "Masuk dulu");
        put("شغال", "running", "en cours", "en marcha", "läuft", "çalışıyor", "работает", "चालू", "چالو", "berjalan");
        put("متوقف", "Stopped", "Arrêté", "Detenido", "Gestoppt", "Durduruldu", "Остановлено", "रुका", "رکا", "Berhenti");
        put("صورة → استخدم view_image", "Image → use view_image", "Image → utiliser view_image", "Imagen → usar view_image", "Bild → view_image nutzen", "Görsel → view_image kullan", "Изображение → используйте view_image", "चित्र → view_image उपयोग करें", "تصویر → view_image استعمال کریں", "Gambar → gunakan view_image");
        put("طيّ ▴", "Collapse ▴", "Réduire ▴", "Contraer ▴", "Einklappen ▴", "Daralt ▴", "Свернуть ▴", "सिकोड़ें ▴", "سکیڑیں ▴", "Ciutkan ▴");
        put("عرض الكل ▾", "Show all ▾", "Tout afficher ▾", "Ver todo ▾", "Alles zeigen ▾", "Tümünü göster ▾", "Показать всё ▾", "सब दिखाएँ ▾", "سب دکھائیں ▾", "Lihat semua ▾");
        put("عن التطبيق", "About", "À propos", "Acerca de", "Über die App", "Uygulama hakkında", "О приложении", "ऐप के बारे में", "ایپ کے بارے میں", "Tentang");
        put("عنوان السيرفر", "Server URL", "Adresse du serveur", "URL del servidor", "Server-Adresse", "Sunucu adresi", "Адрес сервера", "सर्वर पता", "سرور کا پتہ", "Alamat server");
        put("فاتح", "Light", "Clair", "Claro", "Hell", "Açık", "Светлая", "हल्का", "ہلکا", "Terang");
        put("فتح", "Open", "Ouvrir", "Abrir", "Öffnen", "Aç", "Открыть", "खोलें", "کھولیں", "Buka");
        put("فصل", "disconnected", "déconnecté", "desconectado", "getrennt", "bağlantı koptu", "отключено", "डिस्कनेक्ट", "منقطع", "terputus");
        put("قطع اتصال", "Connection lost", "Connexion perdue", "Conexión perdida", "Verbindung verloren", "Bağlantı koptu", "Соединение потеряно", "कनेक्शन टूटा", "رابطہ ٹوٹا", "Koneksi terputus");
        put("كل الملفات اللي وصلتك", "All files you received", "Tous les fichiers reçus", "Todos los archivos recibidos", "Alle erhaltenen Dateien", "Gelen tüm dosyalar", "Все полученные файлы", "मिली सभी फ़ाइलें", "موصول تمام فائلیں", "Semua berkas diterima");
        put("كل الميزات محفوظة: محادثات · ملفات · مرفقات ·", "Everything is saved: chats · files · attachments", "Tout est sauvegardé : discussions · fichiers", "Todo se guarda: chats · archivos", "Alles gespeichert: Chats · Dateien", "Her şey kayıtlı: sohbetler · dosyalar", "Всё сохранено: чаты · файлы", "सब सहेजा गया: चैट · फ़ाइलें", "سب محفوظ: گفتگو · فائلیں", "Semua tersimpan: obrolan · berkas");
        put("لغة التطبيق", "App language", "Langue de l'application", "Idioma de la app", "App-Sprache", "Uygulama dili", "Язык приложения", "ऐप भाषा", "ایپ کی زبان", "Bahasa aplikasi");
        put("لغة التطبيق / App language", "App language", "Langue de l'application", "Idioma de la app", "App-Sprache", "Uygulama dili", "Язык приложения", "ऐप भाषा", "ایپ کی زبان", "Bahasa aplikasi");
        put("لو الجهاز اتغير", "If the device changed", "Si l'appareil a changé", "Si el dispositivo cambió", "Wenn das Gerät gewechselt hat", "Cihaz değiştiyse", "Если устройство сменилось", "अगर डिवाइस बदला", "اگر ڈیوائس بدل گئی", "Jika perangkat berubah");
        put("متصل بالسيرفر", "Connected to the server", "Connecté au serveur", "Conectado al servidor", "Mit Server verbunden", "Sunucuya bağlı", "Подключено к серверу", "सर्वर से जुड़ा", "سرور سے منسلک", "Terhubung ke server");
        put("متصل بالسيرفر ✓", "Connected ✓", "Connecté ✓", "Conectado ✓", "Verbunden ✓", "Bağlı ✓", "Подключено ✓", "जुड़ा ✓", "منسلک ✓", "Terhubung ✓");
        put("محادثة", "Chat", "Discussion", "Chat", "Chat", "Sohbet", "Чат", "चैट", "گفتگو", "Obrolan");
        put("محادثة بملفات", "Chat with files", "Discussion avec fichiers", "Chat con archivos", "Chat mit Dateien", "Dosyalı sohbet", "Чат с файлами", "फ़ाइलों वाली चैट", "فائلوں والی گفتگو", "Obrolan dengan berkas");
        put("محادثة جديدة", "New chat", "Nouvelle discussion", "Nuevo chat", "Neuer Chat", "Yeni sohbet", "Новый чат", "नई चैट", "نئی گفتگو", "Obrolan baru");
        put("محادثة فاضية — اضغط للفتح", "Empty chat — tap to open", "Discussion vide — appuyez pour ouvrir", "Chat vacío — pulsa para abrir", "Leerer Chat — tippen zum Öffnen", "Boş sohbet — açmak için bas", "Пустой чат — нажмите, чтобы открыть", "खाली चैट — खोलने के लिए दबाएँ", "خالی گفتگو — کھولنے کے لیے دبائیں", "Obrolan kosong — ketuk untuk buka");
        put("محفوظة في حسابك — اضغط للفتح", "Saved in your account — tap to open", "Enregistrée — appuyez pour ouvrir", "Guardado — pulsa para abrir", "Gespeichert — tippen zum Öffnen", "Hesabında kayıtlı — açmak için bas", "Сохранено — нажмите, чтобы открыть", "सहेजी गई — खोलने के लिए दबाएँ", "محفوظ — کھولنے کے لیے دبائیں", "Tersimpan — ketuk untuk buka");
        put("مزامنة", "Sync", "Synchroniser", "Sincronizar", "Synchronisieren", "Eşitle", "Синхронизация", "सिंक", "ہم آہنگ کریں", "Sinkron");
        put("مزامنة المحادثات", "Sync chats", "Synchroniser les discussions", "Sincronizar chats", "Chats synchronisieren", "Sohbetleri eşitle", "Синхронизировать чаты", "चैट सिंक करें", "گفتگو ہم آہنگ کریں", "Sinkron obrolan");
        put("مسح", "Clear", "Effacer", "Borrar", "Leeren", "Temizle", "Очистить", "साफ़ करें", "صاف کریں", "Hapus");
        put("مسح البيانات", "Clear data", "Effacer les données", "Borrar datos", "Daten löschen", "Verileri sil", "Очистить данные", "डेटा साफ़ करें", "ڈیٹا صاف کریں", "Hapus data");
        put("مسح السجل", "Clear log", "Effacer le journal", "Borrar registro", "Protokoll leeren", "Günlüğü temizle", "Очистить журнал", "लॉग साफ़ करें", "لاگ صاف کریں", "Hapus log");
        put("مش قادر أشارك", "Cannot share", "Partage impossible", "No puedo compartir", "Teilen nicht möglich", "Paylaşılamıyor", "Не могу поделиться", "साझा नहीं कर सकता", "شیئر نہیں کر سکتا", "Tidak bisa membagikan");
        put("مش قادر أشارك الملف", "Cannot share the file", "Impossible de partager le fichier", "No puedo compartir el archivo", "Datei kann nicht geteilt werden", "Dosya paylaşılamıyor", "Не могу поделиться файлом", "फ़ाइल साझा नहीं कर सकता", "فائل شیئر نہیں کر سکتا", "Tidak bisa membagikan berkas");
        put("مش قادر أفتح المثبت:", "Cannot open the installer:", "Impossible d'ouvrir l'installeur :", "No puedo abrir el instalador:", "Installer nicht verfügbar:", "Kurucu açılamıyor:", "Не могу открыть установщик:", "इंस्टॉलर नहीं खुल रहा:", "انسٹالر نہیں کھل رہا:", "Tidak bisa membuka pemasang:");
        put("مش قادر أفتح مدير الملفات", "Cannot open the file manager", "Impossible d'ouvrir le gestionnaire de fichiers", "No puedo abrir el gestor de archivos", "Dateimanager nicht verfügbar", "Dosya yöneticisi açılamıyor", "Не могу открыть файловый менеджер", "फ़ाइल मैनेजर नहीं खुल रहा", "فائل مینیجر نہیں کھل رہا", "Tidak bisa membuka pengelola berkas");
        put("مش لاقي الملف على السيرفر", "File not found on the server", "Fichier introuvable sur le serveur", "Archivo no encontrado en el servidor", "Datei nicht auf dem Server", "Dosya sunucuda yok", "Файл не найден на сервере", "सर्वर पर फ़ाइल नहीं मिली", "سرور پر فائل نہیں ملی", "Berkas tidak ada di server");
        put("مش مسجل دخول", "Not signed in", "Non connecté", "Sin sesión", "Nicht angemeldet", "Giriş yapılmadı", "Вход не выполнен", "साइन इन नहीं", "داخل نہیں", "Belum masuk");
        put("مشاركة المحادثة", "Share chat", "Partager la discussion", "Compartir chat", "Chat teilen", "Sohbeti paylaş", "Поделиться чатом", "चैट साझा करें", "گفتگو شیئر کریں", "Bagikan obrolan");
        put("مشاركة الملف", "Share file", "Partager le fichier", "Compartir archivo", "Datei teilen", "Dosyayı paylaş", "Поделиться файлом", "फ़ाइल साझा करें", "فائل شیئر کریں", "Bagikan berkas");
        put("مفعّل", "On", "Activé", "Activado", "An", "Açık", "Вкл", "चालू", "چالو", "Aktif");
        put("مفيش ملفات لسه", "No files yet", "Aucun fichier", "Aún no hay archivos", "Noch keine Dateien", "Henüz dosya yok", "Файлов пока нет", "अभी कोई फ़ाइल नहीं", "ابھی کوئی فائل نہیں", "Belum ada berkas");
        put("مقفول", "Off", "Désactivé", "Desactivado", "Aus", "Kapalı", "Выкл", "बंद", "بند", "Nonaktif");
        put("ملف", "file", "fichier", "archivo", "Datei", "dosya", "файл", "फ़ाइल", "فائل", "berkas");
        put("ملف جاهز", "File ready", "Fichier prêt", "Archivo listo", "Datei bereit", "Dosya hazır", "Файл готов", "फ़ाइल तैयार", "فائل تیار", "Berkas siap");
        put("ملف…", "file…", "fichier…", "archivo…", "Datei…", "dosya…", "файл…", "फ़ाइल…", "فائل…", "berkas…");
        put("من", "from", "de", "de", "von", "den", "из", "से", "سے", "dari");
        put("نسخ", "Copy", "Copier", "Copiar", "Kopieren", "Kopyala", "Копировать", "कॉपी", "نقل کریں", "Salin");
        put("نسخ بصمة الجهاز", "Copy device fingerprint", "Copier l'empreinte de l'appareil", "Copiar huella del dispositivo", "Gerätefingerabdruck kopieren", "Cihaz parmak izini kopyala", "Копировать отпечаток устройства", "डिवाइस फिंगरप्रिंट कॉपी करें", "ڈیوائس فنگر پرنٹ نقل کریں", "Salin sidik perangkat");
        put("هنجيب المحذوفات…", "Restoring deleted items…", "Restauration des éléments supprimés…", "Restaurando eliminados…", "Gelöschte werden wiederhergestellt…", "Silinenler getiriliyor…", "Восстанавливаю удалённое…", "हटाई गई चीज़ें लाई जा रही हैं…", "حذف شدہ چیزیں لائی جا رہی ہیں…", "Memulihkan yang terhapus…");
        put("هيتمسح من الجهاز (السيرفر لسه فيه)", "Removed from the device (still on the server)", "Supprimé de l'appareil (toujours sur le serveur)", "Borrado del dispositivo (sigue en el servidor)", "Vom Gerät gelöscht (noch auf dem Server)", "Cihazdan silindi (sunucuda duruyor)", "Удалено с устройства (осталось на сервере)", "डिवाइस से हटाया (सर्वर पर है)", "ڈیوائس سے حذف (سرور پر موجود)", "Dihapus dari perangkat (masih di server)");
        put("وقفنا الرد في المحادثة دي", "Stopped the reply in this chat", "Réponse arrêtée dans cette discussion", "Respuesta detenida en este chat", "Antwort in diesem Chat gestoppt", "Bu sohbette yanıt durduruldu", "Ответ остановлен в этом чате", "इस चैट में जवाब रोका गया", "اس گفتگو میں جواب روکا گیا", "Balasan dihentikan di obrolan ini");
        put("ي", "d", "j", "d", "T", "g", "д", "दि", "دن", "h");
        put("— كمّل الباقي الأول", "— answer the rest first", "— répondez au reste d'abord", "— responde lo demás primero", "— beantworte zuerst den Rest", "— önce kalanları yanıtla", "— сначала ответьте на остальное", "— पहले बाकी जवाब दें", "— پہلے باقی جواب دیں", "— jawab sisanya dulu");
        put("⏳ الوكيل بيكمّل الشغل…", "⏳ The agent is continuing…", "⏳ L'agent continue…", "⏳ El agente continúa…", "⏳ Der Agent arbeitet weiter…", "⏳ Ajan devam ediyor…", "⏳ Агент продолжает…", "⏳ एजेंट जारी रख रहा है…", "⏳ ایجنٹ جاری رکھ رہا ہے…", "⏳ Agen melanjutkan…");
        put("⏳ ببعت الإجابة…", "⏳ Sending the answer…", "⏳ Envoi de la réponse…", "⏳ Enviando la respuesta…", "⏳ Antwort wird gesendet…", "⏳ Yanıt gönderiliyor…", "⏳ Отправляю ответ…", "⏳ जवाब भेजा जा रहा है…", "⏳ جواب بھیجا جا رہا ہے…", "⏳ Mengirim jawaban…");
        put("⏳ بتخطّي…", "⏳ Skipping…", "⏳ Passage…", "⏳ Omitiendo…", "⏳ Wird übersprungen…", "⏳ Atlanıyor…", "⏳ Пропускаю…", "⏳ छोड़ा जा रहा है…", "⏳ چھوڑا جا رہا ہے…", "⏳ Melewati…");
        put("▶ إرسال الإجابات", "▶ Send answers", "▶ Envoyer les réponses", "▶ Enviar respuestas", "▶ Antworten senden", "▶ Yanıtları gönder", "▶ Отправить ответы", "▶ जवाब भेजें", "▶ جوابات بھیجیں", "▶ Kirim jawaban");
        put("☁️ مزامنة", "☁️ Sync", "☁️ Synchroniser", "☁️ Sincronizar", "☁️ Sync", "☁️ Eşitle", "☁️ Синхронизация", "☁️ सिंक", "☁️ ہم آہنگ", "☁️ Sinkron");
        put("☁️ مزامنة الآن", "☁️ Sync now", "☁️ Synchroniser", "☁️ Sincronizar ahora", "☁️ Jetzt synchronisieren", "☁️ Şimdi eşitle", "☁️ Синхронизировать", "☁️ अभी सिंक करें", "☁️ ابھی ہم آہنگ کریں", "☁️ Sinkron sekarang");
        put("⚙️ الإعدادات", "⚙️ Settings", "⚙️ Réglages", "⚙️ Ajustes", "⚙️ Einstellungen", "⚙️ Ayarlar", "⚙️ Настройки", "⚙️ सेटिंग्स", "⚙️ ترتیبات", "⚙️ Pengaturan");
        put("⚠ انقطع", "⚠ interrupted", "⚠ interrompu", "⚠ interrumpido", "⚠ unterbrochen", "⚠ kesildi", "⚠ прервано", "⚠ टूटा", "⚠ ٹوٹا", "⚠ terputus");
        put("⚠ انقطع الاتصال — بجيب الرد من السيرفر…", "⚠ Connection lost — fetching the reply from the server…", "⚠ Connexion perdue — récupération…", "⚠ Conexión perdida — obteniendo la respuesta…", "⚠ Verbindung verloren — Antwort wird geladen…", "⚠ Bağlantı koptu — yanıt alınıyor…", "⚠ Связь потеряна — получаю ответ…", "⚠ कनेक्शन टूटा — जवाब लाया जा रहा है…", "⚠ رابطہ ٹوٹا — جواب لایا جا رہا ہے…", "⚠ Koneksi hilang — mengambil balasan…");
        put("⚠ فشل إنشاء محادثة — جرّب تاني", "⚠ Could not create the chat — try again", "⚠ Création impossible — réessayez", "⚠ No se pudo crear el chat", "⚠ Chat konnte nicht erstellt werden", "⚠ Sohbet açılamadı", "⚠ Не удалось создать чат", "⚠ चैट नहीं बनी", "⚠ گفتگو نہیں بنی", "⚠ Gagal membuat obrolan");
        put("⚠ فشل الإرسال", "⚠ Send failed", "⚠ Envoi échoué", "⚠ Envío fallido", "⚠ Senden fehlgeschlagen", "⚠ Gönderilemedi", "⚠ Отправка не удалась", "⚠ भेजना विफल", "⚠ بھیجنا ناکام", "⚠ Gagal mengirim");
        put("⚠ فشل التحميل — جرّب تاني", "⚠ Download failed — try again", "⚠ Téléchargement échoué", "⚠ Descarga fallida", "⚠ Download fehlgeschlagen", "⚠ İndirilemedi", "⚠ Скачивание не удалось", "⚠ डाउनलोड विफल", "⚠ ڈاؤن لوڈ ناکام", "⚠ Gagal mengunduh");
        put("⚠ فشل رفع الملفات", "⚠ Upload failed", "⚠ Envoi des fichiers échoué", "⚠ Falló la subida", "⚠ Upload fehlgeschlagen", "⚠ Dosya yüklenemedi", "⚠ Загрузка файлов не удалась", "⚠ फ़ाइल अपलोड विफल", "⚠ فائل اپلوڈ ناکام", "⚠ Gagal mengunggah");
        put("⚠ مش قادر أتخطى", "⚠ Could not skip", "⚠ Passage impossible", "⚠ No puedo omitir", "⚠ Überspringen nicht möglich", "⚠ Atlanamadı", "⚠ Не удалось пропустить", "⚠ छोड़ नहीं सका", "⚠ چھوڑ نہیں سکا", "⚠ Tidak bisa melewati");
        put("⚠ مفيش محادثة نشطة", "⚠ No active chat", "⚠ Aucune discussion active", "⚠ No hay chat activo", "⚠ Kein aktiver Chat", "⚠ Aktif sohbet yok", "⚠ Нет активного чата", "⚠ कोई सक्रिय चैट नहीं", "⚠ کوئی فعال گفتگو نہیں", "⚠ Tidak ada obrolan aktif");
        put("✅ اتبعتت — الوكيل بيكمل الشغل", "✅ Sent — the agent continues", "✅ Envoyé — l'agent continue", "✅ Enviado — el agente continúa", "✅ Gesendet — der Agent macht weiter", "✅ Gönderildi — ajan devam ediyor", "✅ Отправлено — агент продолжает", "✅ भेजा गया — एजेंट जारी है", "✅ بھیج دیا — ایجنٹ جاری ہے", "✅ Terkirim — agen melanjutkan");
        put("✅ اكتمل التحميل", "✅ Download complete", "✅ Téléchargement terminé", "✅ Descarga completa", "✅ Download fertig", "✅ İndirme tamam", "✅ Скачивание завершено", "✅ डाउनलोड पूरा", "✅ ڈاؤن لوڈ مکمل", "✅ Unduhan selesai");
        put("✅ الرد خلص", "✅ Reply finished", "✅ Réponse terminée", "✅ Respuesta terminada", "✅ Antwort fertig", "✅ Yanıt bitti", "✅ Ответ завершён", "✅ जवाब पूरा", "✅ جواب مکمل", "✅ Balasan selesai");
        put("✅ تم استعادة حسابك", "✅ Account restored", "✅ Compte restauré", "✅ Cuenta restaurada", "✅ Konto wiederhergestellt", "✅ Hesap geri yüklendi", "✅ Аккаунт восстановлен", "✅ खाता बहाल हुआ", "✅ اکاؤنٹ بحال ہوا", "✅ Akun dipulihkan");
        put("✅ رجّعنا", "✅ Restored", "✅ Restauré", "✅ Restaurado", "✅ Wiederhergestellt", "✅ Geri getirildi", "✅ Восстановлено", "✅ बहाल हुआ", "✅ بحال ہوا", "✅ Dipulihkan");
        put("✅ رجّعنا الرد الكامل", "✅ Full reply restored", "✅ Réponse complète restaurée", "✅ Respuesta completa restaurada", "✅ Vollständige Antwort wiederhergestellt", "✅ Tam yanıt geri getirildi", "✅ Полный ответ восстановлен", "✅ पूरा जवाब बहाल", "✅ پورا جواب بحال", "✅ Balasan lengkap dipulihkan");
        put("✅ محدّث", "✅ Updated", "✅ À jour", "✅ Actualizado", "✅ Aktualisiert", "✅ Güncel", "✅ Обновлено", "✅ अपडेट", "✅ اپ ڈیٹ", "✅ Diperbarui");
        put("✏️ إعادة تسمية", "✏️ Rename", "✏️ Renommer", "✏️ Renombrar", "✏️ Umbenennen", "✏️ Yeniden adlandır", "✏️ Переименовать", "✏️ नाम बदलें", "✏️ نام بدلیں", "✏️ Ganti nama");
        put("➕ محادثة جديدة", "➕ New chat", "➕ Nouvelle discussion", "➕ Nuevo chat", "➕ Neuer Chat", "➕ Yeni sohbet", "➕ Новый чат", "➕ नई चैट", "➕ نئی گفتگو", "➕ Obrolan baru");
        put("⬇ تحميل", "⬇ Download", "⬇ Télécharger", "⬇ Descargar", "⬇ Herunterladen", "⬇ İndir", "⬇ Скачать", "⬇ डाउनलोड", "⬇ ڈاؤن لوڈ", "⬇ Unduh");
        put("⬇ تحميل الملف", "⬇ Download file", "⬇ Télécharger le fichier", "⬇ Descargar archivo", "⬇ Datei herunterladen", "⬇ Dosyayı indir", "⬇ Скачать файл", "⬇ फ़ाइल डाउनलोड", "⬇ فائل ڈاؤن لوڈ", "⬇ Unduh berkas");
        put("＋ محادثة جديدة", "＋ New chat", "＋ Nouvelle discussion", "＋ Nuevo chat", "＋ Neuer Chat", "＋ Yeni sohbet", "＋ Новый чат", "＋ नई चैट", "＋ نئی گفتگو", "＋ Obrolan baru");
        put("🏠 المحادثات", "🏠 Chats", "🏠 Discussions", "🏠 Chats", "🏠 Chats", "🏠 Sohbetler", "🏠 Чаты", "🏠 चैट", "🏠 گفتگو", "🏠 Obrolan");
        put("🐞 سجل الأخطاء", "🐞 Error log", "🐞 Journal d'erreurs", "🐞 Registro de errores", "🐞 Fehlerprotokoll", "🐞 Hata günlüğü", "🐞 Журнал ошибок", "🐞 त्रुटि लॉग", "🐞 خرابی لاگ", "🐞 Log galat");
        put("💬 0 محادثة", "💬 0 chats", "💬 0 discussion", "💬 0 chats", "💬 0 Chats", "💬 0 sohbet", "💬 0 чатов", "💬 0 चैट", "💬 0 گفتگو", "💬 0 obrolan");
        put("💾 تصدير كملف نصي", "💾 Export as text", "💾 Exporter en texte", "💾 Exportar a texto", "💾 Als Text exportieren", "💾 Metin olarak dışa aktar", "💾 Экспорт в текст", "💾 टेक्स्ट में निर्यात", "💾 متن میں برآمد", "💾 Ekspor teks");
        put("📁 المسار: —", "📁 Path: —", "📁 Chemin : —", "📁 Ruta: —", "📁 Pfad: —", "📁 Yol: —", "📁 Путь: —", "📁 पथ: —", "📁 راستہ: —", "📁 Lokasi: —");
        put("📂 فتح المحادثة", "📂 Open chat", "📂 Ouvrir la discussion", "📂 Abrir chat", "📂 Chat öffnen", "📂 Sohbeti aç", "📂 Открыть чат", "📂 चैट खोलें", "📂 گفتگو کھولیں", "📂 Buka obrolan");
        put("📋 انسخ", "📋 Copy", "📋 Copier", "📋 Copiar", "📋 Kopieren", "📋 Kopyala", "📋 Копировать", "📋 कॉपी", "📋 نقل", "📋 Salin");
        put("📌 تثبيت في الأعلى", "📌 Pin to top", "📌 Épingler", "📌 Fijar arriba", "📌 Anheften", "📌 Üste sabitle", "📌 Закрепить", "📌 ऊपर पिन करें", "📌 اوپر پن کریں", "📌 Sematkan");
        put("📌 مثبتة", "📌 Pinned", "📌 Épinglée", "📌 Fijado", "📌 Angeheftet", "📌 Sabit", "📌 Закреплён", "📌 पिन किया", "📌 پن شدہ", "📌 Disematkan");
        put("📍 إلغاء التثبيت", "📍 Unpin", "📍 Détacher", "📍 Quitar fijado", "📍 Lösen", "📍 Sabitlemeyi kaldır", "📍 Открепить", "📍 अनपिन", "📍 ان پن", "📍 Lepas semat");
        put("📜 استعراض من السيرفر", "📜 Reload from server", "📜 Recharger du serveur", "📜 Recargar del servidor", "📜 Vom Server laden", "📜 Sunucudan yükle", "📜 Загрузить с сервера", "📜 सर्वर से लोड", "📜 سرور سے لوڈ", "📜 Muat dari server");
        put("📦 0 ملف", "📦 0 files", "📦 0 fichier", "📦 0 archivos", "📦 0 Dateien", "📦 0 dosya", "📦 0 файлов", "📦 0 फ़ाइल", "📦 0 فائل", "📦 0 berkas");
        put("📦 الملفات", "📦 Files", "📦 Fichiers", "📦 Archivos", "📦 Dateien", "📦 Dosyalar", "📦 Файлы", "📦 फ़ाइलें", "📦 فائلیں", "📦 Berkas");
        put("📱 استعادة تلقائية من الجهاز", "📱 Auto restore from device", "📱 Restauration auto", "📱 Restauración automática", "📱 Auto-Wiederherstellung", "📱 Otomatik geri yükleme", "📱 Автовосстановление", "📱 ऑटो बहाली", "📱 خودکار بحالی", "📱 Pemulihan otomatis");
        put("📱 استعادة من الجهاز", "📱 Restore from device", "📱 Restaurer depuis l'appareil", "📱 Restaurar del dispositivo", "📱 Vom Gerät wiederherstellen", "📱 Cihazdan geri yükle", "📱 Восстановить с устройства", "📱 डिवाइस से बहाल", "📱 ڈیوائس سے بحالی", "📱 Pulihkan dari perangkat");
        put("📲 تثبيت", "📲 Install", "📲 Installer", "📲 Instalar", "📲 Installieren", "📲 Kur", "📲 Установить", "📲 इंस्टॉल", "📲 انسٹال", "📲 Pasang");
        put("🔗 نسخ المعرف", "🔗 Copy ID", "🔗 Copier l'ID", "🔗 Copiar ID", "🔗 ID kopieren", "🔗 Kimliği kopyala", "🔗 Копировать ID", "🔗 ID कॉपी", "🔗 شناخت نقل", "🔗 Salin ID");
        put("🗑 حذف", "🗑 Delete", "🗑 Supprimer", "🗑 Eliminar", "🗑 Löschen", "🗑 Sil", "🗑 Удалить", "🗑 हटाएँ", "🗑 حذف", "🗑 Hapus");
        put("🗑 حذف المحادثة؟", "🗑 Delete this chat?", "🗑 Supprimer cette discussion ?", "🗑 ¿Eliminar este chat?", "🗑 Chat löschen?", "🗑 Sohbet silinsin mi?", "🗑 Удалить чат?", "🗑 चैट हटाएँ?", "🗑 گفتگو حذف کریں؟", "🗑 Hapus obrolan?");
        put("🚪 خروج", "🚪 Sign out", "🚪 Déconnexion", "🚪 Salir", "🚪 Abmelden", "🚪 Çıkış", "🚪 Выйти", "🚪 साइन आउट", "🚪 خارج", "🚪 Keluar");
        put("🧠 تفكير الوكيل", "🧠 Agent thinking", "🧠 Réflexion de l'agent", "🧠 Razonamiento del agente", "🧠 Agent-Denken", "🧠 Ajan düşüncesi", "🧠 Размышления агента", "🧠 एजेंट की सोच", "🧠 ایجنٹ کی سوچ", "🧠 Pikiran agen");
        putEn("🧭 المرشد الذكي", "🧭 Smart execution guide");
        putEn("يوجّه الوكيل للتخطيط والتنفيذ والاختبار بدل الرد النظري", "Guides the agent to plan, execute, and test instead of giving theoretical replies");
        putEn("مفعّل", "Enabled");
        putEn("مقفول", "Disabled");
        putEn("برومبت بناء الواجهات", "UI build guide");
        putEn("برومبت النظام (الهوية)", "System guide (identity)");
        putEn("برومبت البناء مع كل رسالة", "Use build guide with every message");
        putEn("لغة التطبيق", "App language");
        putEn("المظهر والسلوك", "Appearance & behavior");
        putEn("أدوات وتشخيص", "Tools & diagnostics");
        putEn("عارض PDF", "PDF viewer");
        putEn("معاينة PDF", "PDF preview");
        putEn("صفحة PDF", "PDF page");
        putEn("المصدر", "Source");
        putEn("معاينة HTML", "HTML preview");
        putEn("مشغّل HTML", "HTML viewer");
        putEn("فتح خارجي", "Open externally");
        putEn("إعادة تحميل", "Reload");
        putEn("تكبير", "Zoom in");
        putEn("تصغير", "Zoom out");
        putEn("التالي", "Next");
        putEn("السابق", "Previous");
        putEn("حفظ", "Save");
        putEn("نسخ", "Copy");
        putEn("إرفاق للمحادثة", "Attach to chat");
        putEn("مستعرض الأرشيف", "Archive browser");
        putEn("ملفات الأرشيف", "Archive files");
        putEn("فك الضغط", "Extract");
        putEn("لا يمكن قراءة الأرشيف", "Cannot read archive");
        putEn("الأرشيف فارغ", "Archive is empty");
        putEn("اختار ملفًا لإرساله للنموذج", "Choose a file to send to the model");
        putEn("تمت إضافة الملف للمحادثة", "File added to the chat");
        putEn("أغلق", "Close");
        putEn("يحلل نوع الطلب ويضيف توجيهًا سياقيًا قبل الإرسال؛ يُخفى من فقاعة الرسالة داخل التطبيق",
                "Analyzes the request type and adds contextual guidance before sending; hidden from the message bubble");
        putEn("ملف الأرشيف", "Archive file");
        putEn("جارٍ فحص محتويات الأرشيف…", "Scanning archive contents…");
        putEn("ابحث باسم الملف أو المجلد…", "Search file or folder name…");
        putEn("الكل", "All");
        putEn("مستندات", "Documents");
        putEn("صور ووسائط", "Images & media");
        putEn("كود", "Code");
        putEn("أخرى", "Other");
        putEn("الترتيب", "Sort");
        putEn("الحجم", "Size");
        putEn("الاسم", "Name");
        putEn("النتائج", "Results");
        putEn("%d ملف", "%d files");
        putEn("تم عرض أول 10,000 ملف لتسريع التصفح", "Showing the first 10,000 files for faster browsing");
        putEn("يعرض أول 300", "showing first 300");
        putEn("استخدم البحث لتضييق القائمة المعروضة", "Use search to narrow the displayed list");
        putEn("المجلد الرئيسي", "Root folder");
        putEn("ضغط", "compressed");
        putEn("لا توجد ملفات تطابق البحث", "No files match your search");
        putEn("غيّر كلمات البحث أو نوع الملف", "Change the search or file type");
        putEn("جرّب أرشيفًا آخر أو تحقق من الملف", "Try another archive or check the file");
        putEn("اختر الملف المطلوب ثم اضغط إرفاق لإضافته إلى المحادثة",
                "Choose a file and tap Attach to add it to the chat");
        putEn("ملف كبير جدًا", "File is too large");
        putEn("حجم الملف يتجاوز حد الاستخراج الآمن البالغ 512 ميجابايت.",
                "The file exceeds the safe extraction limit of 512 MB.");
        putEn("حسنًا", "OK");
        putEn("جارٍ استخراج الملف…", "Extracting file…");
        putEn("تعذّر استخراج الملف؛ قد يكون تالفًا أو أكبر من الحد الآمن",
                "Could not extract the file; it may be damaged or exceed the safe limit");
        putEn("تعذر قراءة بيانات الأرشيف", "Could not read archive information");
        putEn("تأكد أن الملف ZIP صالح وغير تالف", "Make sure the ZIP file is valid and not damaged");
    }

    private static void put(String ar, String en, String fr, String es, String de, String tr,
                            String ru, String hi, String ur, String id) {
        D.put(ar, new String[]{en, fr, es, de, tr, ru, hi, ur, id});
    }

    /** إنجليزية فقط — باقي اللغات ترجع للإنجليزية. */
    private static void putEn(String ar, String en) {
        if (D.containsKey(ar)) return;
        D.put(ar, new String[]{en, "", "", "", "", "", "", "", ""});
    }

    public static void init(Context c) {
        if (prefs == null) prefs = c.getSharedPreferences("modeagent", Context.MODE_PRIVATE);
        lang = prefs.getString("lang", "system");
    }

    public static String current() {
        if (lang == null || "system".equals(lang)) {
            String l = Locale.getDefault().getLanguage();
            for (String code : CODES) if (code.equals(l)) return l;
            return "en";
        }
        return lang;
    }

    public static void setLang(Context c, String code) {
        init(c);
        prefs.edit().putString("lang", code).apply();
        lang = code;
    }

    /** يلف الـ Context بلغة التطبيق (للموارد والنصوص الافتراضية). */
    public static Context wrap(Context base) {
        init(base);
        String code = current();
        Locale locale = new Locale(code);
        Locale.setDefault(locale);
        Configuration cfg = new Configuration(base.getResources().getConfiguration());
        if (Build.VERSION.SDK_INT >= 17) cfg.setLocale(locale);
        else cfg.locale = locale;
        return base.createConfigurationContext(cfg);
    }


    /** وحدات الجمع لكل لغة: {محادثة, ملف, رسالة, سؤال}. */
    private static final Map<String, String[]> UNITS = new HashMap<>();
    static {
        UNITS.put("en", new String[]{"chats", "files", "messages", "questions"});
        UNITS.put("fr", new String[]{"discussions", "fichiers", "messages", "questions"});
        UNITS.put("es", new String[]{"chats", "archivos", "mensajes", "preguntas"});
        UNITS.put("de", new String[]{"Chats", "Dateien", "Nachrichten", "Fragen"});
        UNITS.put("tr", new String[]{"sohbet", "dosya", "mesaj", "soru"});
        UNITS.put("ru", new String[]{"чатов", "файлов", "сообщений", "вопросов"});
        UNITS.put("hi", new String[]{"चैट", "फ़ाइलें", "संदेश", "सवाल"});
        UNITS.put("ur", new String[]{"گفتگو", "فائلیں", "پیغامات", "سوالات"});
        UNITS.put("id", new String[]{"obrolan", "berkas", "pesan", "pertanyaan"});
    }

    /** ترجمة الأنماط المتغيّرة: أعداد، "من X"، وبادئات قبل النقطتين. */
    private static String dynamic(String key, String code, String[] row) {
        // أعداد + وحدة
        java.util.regex.Matcher m = java.util.regex.Pattern
                .compile("^(.*?)(\\d+)\\s*(محادثة|ملف|رسالة|سؤال)$").matcher(key);
        if (m.matches()) {
            String[] u = UNITS.get(code);
            if (u != null) {
                int idx = "محادثة".equals(m.group(3)) ? 0 : "ملف".equals(m.group(3)) ? 1
                        : "رسالة".equals(m.group(3)) ? 2 : 3;
                String pre = m.group(1);
                String preTr = pre.trim().isEmpty() ? pre : t(pre.trim()) + " ";
                return preTr + m.group(2) + " " + u[idx];
            }
        }
        // بادئة قبل ":" مثل "السيرفر: …"
        int c = key.indexOf(':');
        if (c > 0 && c < key.length() - 1) {
            String head = key.substring(0, c).trim();
            String h = t(head);
            if (h != null && !h.equals(head)) return h + ":" + key.substring(c + 1);
        }
        // بادئة قبل " — "
        int d = key.indexOf(" — ");
        if (d > 0) {
            String head = key.substring(0, d).trim();
            String h = t(head);
            if (h != null && !h.equals(head)) return h + " — " + key.substring(d + 3);
        }
        return null;
    }

    public static String t(String ar) {
        if (ar == null) return "";
        String code = current();
        if ("ar".equals(code)) return ar;
        String key = ar.trim();
        String[] row = D.get(key);
        if (row == null) {
            String norm = key.replaceAll("\\s+", " ").trim();
            row = D.get(norm);
            if (row != null) key = norm;
        }
        if (row == null) {
            // نشيل أي إيموجي/رموز في الأول ونحاول تاني
            String stripped = key.replaceAll("^[^\\u0600-\\u06FF]+", "").trim();
            if (!stripped.isEmpty()) row = D.get(stripped);
            if (row == null) {
                String dyn = dynamic(key, code, null);
                if (dyn != null) return dyn;
                return ar;
            }
            String pre = key.substring(0, key.length() - stripped.length());
            String[] r2 = row;
            int i2 = Arrays.asList("en", "fr", "es", "de", "tr", "ru", "hi", "ur", "id").indexOf(code);
            if (i2 < 0 || i2 >= r2.length) return ar;
            String v2 = r2[i2];
            if (v2 == null || v2.trim().isEmpty()) v2 = r2[0];
            return pre + (v2 == null ? "" : v2);
        }
        int idx = Arrays.asList("en", "fr", "es", "de", "tr", "ru", "hi", "ur", "id").indexOf(code);
        if (idx < 0 || idx >= row.length) return ar;
        String val = row[idx];
        if (val == null || val.trim().isEmpty()) val = row[0];   // رجوع للإنجليزية
        return (val == null || val.isEmpty()) ? ar : val;
    }

    /** يترجم كل النصوص الظاهرة داخل أي View (بعد التضخيم). */
    public static void applyTree(View root) { applyTree(root, null); }

    public static void applyTree(View root, View skip) {
        if (root == null) return;
        String code = current();
        if ("ar".equals(code)) return;
        try {
            List<View> stack = new ArrayList<>();
            stack.add(root);
            int guard = 0;
            while (!stack.isEmpty() && guard++ < 4000) {
                View v = stack.remove(stack.size() - 1);
                if (skip != null && v == skip) continue;
                if (v instanceof TextView) {
                    TextView tv = (TextView) v;
                    CharSequence txt = tv.getText();
                    if (txt != null) {
                        String tr = t(txt.toString());
                        if (tr != null && !tr.equals(txt.toString())) tv.setText(tr);
                    }
                    CharSequence hint = tv.getHint();
                    if (hint != null) {
                        String tr = t(hint.toString());
                        if (tr != null && !tr.equals(hint.toString())) tv.setHint(tr);
                    }
                }
                if (v instanceof ViewGroup) {
                    ViewGroup g = (ViewGroup) v;
                    for (int i = 0; i < g.getChildCount(); i++) stack.add(g.getChildAt(i));
                }
            }
        } catch (Throwable ignored) {}
    }
}
