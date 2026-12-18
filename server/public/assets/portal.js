// AVIO customer portal. Credentials are encrypted here in the browser for the
// one device (ECDH P-256 + HKDF-SHA256 + AES-256-GCM); the server only sees the
// encrypted envelope and deletes it once the app picked it up.
const T = {
  de: {
    shopTitle: 'Lizenz kaufen', buyNow: 'Weiter zur Zahlung', p_month: '1 Monat', p_year: '1 Jahr', p_lifetime: 'Lifetime',
    waiver: 'Ich möchte, dass die Lizenz sofort aktiviert wird, und weiß, dass mein Widerrufsrecht damit erlischt.',
    payHint: 'Bezahlung über Stripe: Karte, Apple Pay, Google Pay, PayPal, Revolut Pay, Klarna u. a. Die Lizenz wird nach Zahlungseingang automatisch auf diesem Gerät aktiviert.',
    paying: 'Zahlung wird bestätigt …', paid: 'Zahlung eingegangen – die Lizenz ist auf diesem Gerät aktiv. Lizenzcode:', pendingPay: 'Die Zahlung ist noch in Bearbeitung (z. B. Banküberweisung). Die Lizenz wird aktiviert, sobald das Geld eingegangen ist.',
    canceled: 'Zahlung abgebrochen.', e_waiver_required: 'Bitte das Häkchen setzen.', e_payment_unavailable: 'Die Zahlung ist gerade nicht möglich. Bitte später erneut versuchen.', e_shop_closed: 'Der Shop ist gerade geschlossen.', e_failed: 'Die Zahlung ist fehlgeschlagen.',
    title: 'Kundenportal', logout: 'Abmelden', login: 'Anmelden', deviceId: 'Geräte-ID', deviceKey: 'Device Key',
    loginIntro: 'Geräte-ID und Device Key findest du in der App unter Einstellungen → System & Info → Kundenportal.',
    device: 'Gerät', tooOld: 'Bitte aktualisiere rlim auf dem Gerät und starte es einmal – dann kannst du hier Playlists senden.',
    activateTitle: 'Lizenz aktivieren', code: 'Lizenzcode', activate: 'Aktivieren', buy: 'Lizenz kaufen',
    playlistTitle: 'Playlist hinzufügen', name: 'Name', server: 'Server (http://…)', user: 'Benutzername', pass: 'Passwort',
    m3uUrl: 'M3U-Adresse (http://…)', epg: 'EPG-Adresse (optional, XMLTV)', send: 'An das Gerät senden',
    serverTitle: 'Mediaserver verbinden', plexHint: 'Plex verbindest du direkt in der App (Einstellungen → Mediathek) per QR-Code.',
    pendingTitle: 'Wartet auf das Gerät', pendingHint: 'Die App holt neue Einträge beim Start und alle paar Minuten ab. Danach werden sie hier gelöscht – rlim speichert deine Zugangsdaten nicht.',
    pendingEmpty: 'Nichts in Warteschlange.', remove: 'Entfernen',
    e2eNote: '🔒 Zugangsdaten werden in deinem Browser für dieses eine Gerät verschlüsselt. Der rlim-Server kann sie nicht lesen.',
    privacy: 'Datenschutz', imprint: 'Impressum',
    s_active: 'Aktiv', s_trial: 'Testphase', s_expired: 'Abgelaufen', s_blocked: 'Gesperrt', until: 'bis', forever: 'unbegrenzt',
    sent: 'Gesendet. Die App übernimmt es in wenigen Minuten oder beim nächsten Start.', activated: 'Lizenz aktiviert.',
    e_login_failed: 'Geräte-ID oder Device Key stimmen nicht.', e_bad_login: 'Bitte Geräte-ID und Device Key vollständig eingeben (je 12 Zeichen).',
    e_too_many_requests: 'Zu viele Versuche. Bitte warte ein paar Minuten.', e_need_url: 'Die Adresse muss mit http:// oder https:// beginnen.',
    e_need_fields: 'Bitte alle Pflichtfelder ausfüllen.', e_inbox_full: 'Zu viele Einträge warten schon. Starte zuerst die App.',
    e_app_too_old: 'Bitte zuerst die App aktualisieren.', e_insecure: 'Senden ist nur über https möglich.',
    e_invalid_code: 'Diesen Lizenzcode gibt es nicht oder er wurde gesperrt.', e_code_expired: 'Dieser Lizenzcode ist abgelaufen.',
    e_code_in_use: 'Dieser Lizenzcode ist schon auf der maximalen Anzahl an Geräten aktiviert.', e_bad_code: 'Der Code sieht so aus: AVIO-XXXX-XXXX-XXXX.',
    e_device_blocked: 'Dieses Gerät ist gesperrt.', e_other: 'Das hat nicht geklappt. Bitte später erneut versuchen.'
  },
  en: {
    shopTitle: 'Buy a licence', buyNow: 'Continue to payment', p_month: '1 month', p_year: '1 year', p_lifetime: 'Lifetime',
    waiver: 'I want the licence to be activated immediately and understand that I thereby lose my right of withdrawal.',
    payHint: 'Payment via Stripe: card, Apple Pay, Google Pay, PayPal, Revolut Pay, Klarna and more. The licence is activated on this device automatically once the payment arrives.',
    paying: 'Confirming payment …', paid: 'Payment received – the licence is active on this device. Licence code:', pendingPay: 'The payment is still being processed (e.g. bank transfer). The licence is activated as soon as the money arrives.',
    canceled: 'Payment cancelled.', e_waiver_required: 'Please tick the box.', e_payment_unavailable: 'Payment is not possible right now. Please try again later.', e_shop_closed: 'The shop is closed right now.', e_failed: 'The payment failed.',
    title: 'Customer portal', logout: 'Sign out', login: 'Sign in', deviceId: 'Device ID', deviceKey: 'Device key',
    loginIntro: 'You find the device ID and device key in the app under Settings → System & info → Customer portal.',
    device: 'Device', tooOld: 'Please update rlim on the device and start it once – then you can send playlists here.',
    activateTitle: 'Activate licence', code: 'Licence code', activate: 'Activate', buy: 'Buy a licence',
    playlistTitle: 'Add playlist', name: 'Name', server: 'Server (http://…)', user: 'Username', pass: 'Password',
    m3uUrl: 'M3U address (http://…)', epg: 'EPG address (optional, XMLTV)', send: 'Send to device',
    serverTitle: 'Connect media server', plexHint: 'Plex is connected directly in the app (Settings → Library) via QR code.',
    pendingTitle: 'Waiting for the device', pendingHint: 'The app picks up new entries on start and every few minutes. They are then deleted here – rlim does not store your login data.',
    pendingEmpty: 'Nothing waiting.', remove: 'Remove',
    e2eNote: '🔒 Login data is encrypted in your browser for this one device. The rlim server cannot read it.',
    privacy: 'Privacy', imprint: 'Imprint',
    s_active: 'Active', s_trial: 'Trial', s_expired: 'Expired', s_blocked: 'Blocked', until: 'until', forever: 'unlimited',
    sent: 'Sent. The app takes it over within a few minutes or on its next start.', activated: 'Licence activated.',
    e_login_failed: 'Device ID or device key is wrong.', e_bad_login: 'Please enter the full device ID and device key (12 characters each).',
    e_too_many_requests: 'Too many attempts. Please wait a few minutes.', e_need_url: 'The address must start with http:// or https://.',
    e_need_fields: 'Please fill in all required fields.', e_inbox_full: 'Too many entries are already waiting. Start the app first.',
    e_app_too_old: 'Please update the app first.', e_insecure: 'Sending only works over https.',
    e_invalid_code: 'This licence code does not exist or has been blocked.', e_code_expired: 'This licence code has expired.',
    e_code_in_use: 'This licence code is already active on the maximum number of devices.', e_bad_code: 'The code looks like AVIO-XXXX-XXXX-XXXX.',
    e_device_blocked: 'This device is blocked.', e_other: 'That did not work. Please try again later.'
  },
  tr: {
    shopTitle: 'Lisans satın al', buyNow: 'Ödemeye geç', p_month: '1 ay', p_year: '1 yıl', p_lifetime: 'Ömür boyu',
    waiver: 'Lisansın hemen etkinleştirilmesini istiyorum ve bununla cayma hakkımın sona erdiğini biliyorum.',
    payHint: 'Ödeme Stripe üzerinden: kart, Apple Pay, Google Pay, PayPal, Revolut Pay, Klarna vb. Ödeme ulaşınca lisans bu cihazda otomatik etkinleşir.',
    paying: 'Ödeme onaylanıyor …', paid: 'Ödeme alındı – lisans bu cihazda etkin. Lisans kodu:', pendingPay: 'Ödeme hâlâ işleniyor (örn. banka havalesi). Para ulaşınca lisans etkinleşir.',
    canceled: 'Ödeme iptal edildi.', e_waiver_required: 'Lütfen kutucuğu işaretle.', e_payment_unavailable: 'Şu anda ödeme yapılamıyor. Lütfen daha sonra tekrar dene.', e_shop_closed: 'Mağaza şu anda kapalı.', e_failed: 'Ödeme başarısız oldu.',
    title: 'Müşteri portalı', logout: 'Çıkış', login: 'Giriş', deviceId: 'Cihaz kimliği', deviceKey: 'Cihaz anahtarı',
    loginIntro: 'Cihaz kimliğini ve cihaz anahtarını uygulamada Ayarlar → Sistem ve bilgi → Müşteri portalı altında bulursun.',
    device: 'Cihaz', tooOld: 'Lütfen cihazdaki rlim’i güncelle ve bir kez başlat – sonra buradan liste gönderebilirsin.',
    activateTitle: 'Lisansı etkinleştir', code: 'Lisans kodu', activate: 'Etkinleştir', buy: 'Lisans satın al',
    playlistTitle: 'Liste ekle', name: 'Ad', server: 'Sunucu (http://…)', user: 'Kullanıcı adı', pass: 'Şifre',
    m3uUrl: 'M3U adresi (http://…)', epg: 'EPG adresi (isteğe bağlı, XMLTV)', send: 'Cihaza gönder',
    serverTitle: 'Medya sunucusu bağla', plexHint: 'Plex’i doğrudan uygulamada (Ayarlar → Kütüphane) QR kodla bağlarsın.',
    pendingTitle: 'Cihazı bekliyor', pendingHint: 'Uygulama yeni girişleri açılışta ve birkaç dakikada bir alır. Ardından buradan silinir – rlim giriş bilgilerini saklamaz.',
    pendingEmpty: 'Bekleyen yok.', remove: 'Kaldır',
    e2eNote: '🔒 Giriş bilgileri tarayıcında bu cihaz için şifrelenir. rlim sunucusu bunları okuyamaz.',
    privacy: 'Gizlilik', imprint: 'Künye',
    s_active: 'Etkin', s_trial: 'Deneme', s_expired: 'Süresi doldu', s_blocked: 'Engellendi', until: 'bitiş', forever: 'sınırsız',
    sent: 'Gönderildi. Uygulama birkaç dakika içinde veya bir sonraki açılışta alır.', activated: 'Lisans etkinleştirildi.',
    e_login_failed: 'Cihaz kimliği veya cihaz anahtarı yanlış.', e_bad_login: 'Lütfen cihaz kimliğini ve anahtarı tam gir (her biri 12 karakter).',
    e_too_many_requests: 'Çok fazla deneme. Lütfen birkaç dakika bekle.', e_need_url: 'Adres http:// veya https:// ile başlamalı.',
    e_need_fields: 'Lütfen tüm zorunlu alanları doldur.', e_inbox_full: 'Zaten çok fazla giriş bekliyor. Önce uygulamayı başlat.',
    e_app_too_old: 'Lütfen önce uygulamayı güncelle.', e_insecure: 'Gönderme yalnızca https üzerinden çalışır.',
    e_invalid_code: 'Bu lisans kodu yok veya engellenmiş.', e_code_expired: 'Bu lisans kodunun süresi dolmuş.',
    e_code_in_use: 'Bu lisans kodu zaten azami cihaz sayısında etkin.', e_bad_code: 'Kod şöyle görünür: AVIO-XXXX-XXXX-XXXX.',
    e_device_blocked: 'Bu cihaz engellendi.', e_other: 'Olmadı. Lütfen daha sonra tekrar dene.'
  },
  ar: {
    shopTitle: 'شراء ترخيص', buyNow: 'متابعة الدفع', p_month: 'شهر واحد', p_year: 'سنة واحدة', p_lifetime: 'مدى الحياة',
    waiver: 'أريد تفعيل الترخيص فورًا وأعلم أن حقي في الانسحاب ينتهي بذلك.',
    payHint: 'الدفع عبر Stripe: بطاقة، Apple Pay، Google Pay، PayPal، Revolut Pay، Klarna وغيرها. يُفعّل الترخيص تلقائيًا على هذا الجهاز بعد وصول الدفع.',
    paying: 'جارٍ تأكيد الدفع …', paid: 'تم استلام الدفع – الترخيص مفعّل على هذا الجهاز. رمز الترخيص:', pendingPay: 'الدفع قيد المعالجة (مثل التحويل البنكي). سيُفعّل الترخيص فور وصول المبلغ.',
    canceled: 'تم إلغاء الدفع.', e_waiver_required: 'يرجى تحديد المربع.', e_payment_unavailable: 'الدفع غير ممكن حاليًا. يرجى المحاولة لاحقًا.', e_shop_closed: 'المتجر مغلق حاليًا.', e_failed: 'فشل الدفع.',
    title: 'بوابة العملاء', logout: 'تسجيل الخروج', login: 'تسجيل الدخول', deviceId: 'معرّف الجهاز', deviceKey: 'مفتاح الجهاز',
    loginIntro: 'تجد معرّف الجهاز ومفتاح الجهاز في التطبيق ضمن الإعدادات ← النظام والمعلومات ← بوابة العملاء.',
    device: 'الجهاز', tooOld: 'يرجى تحديث rlim على الجهاز وتشغيله مرة – بعدها يمكنك إرسال القوائم من هنا.',
    activateTitle: 'تفعيل الترخيص', code: 'رمز الترخيص', activate: 'تفعيل', buy: 'شراء ترخيص',
    playlistTitle: 'إضافة قائمة تشغيل', name: 'الاسم', server: 'الخادم (http://…)', user: 'اسم المستخدم', pass: 'كلمة المرور',
    m3uUrl: 'عنوان M3U (http://…)', epg: 'عنوان EPG (اختياري، XMLTV)', send: 'إرسال إلى الجهاز',
    serverTitle: 'ربط خادم وسائط', plexHint: 'يتم ربط Plex مباشرة في التطبيق (الإعدادات ← المكتبة) عبر رمز QR.',
    pendingTitle: 'بانتظار الجهاز', pendingHint: 'يجلب التطبيق العناصر الجديدة عند التشغيل وكل بضع دقائق، ثم تُحذف من هنا – لا يحفظ rlim بيانات دخولك.',
    pendingEmpty: 'لا شيء بالانتظار.', remove: 'إزالة',
    e2eNote: '🔒 تُشفّر بيانات الدخول في متصفحك لهذا الجهاز فقط. لا يستطيع خادم rlim قراءتها.',
    privacy: 'الخصوصية', imprint: 'بيانات الناشر',
    s_active: 'مفعّل', s_trial: 'فترة تجريبية', s_expired: 'منتهي', s_blocked: 'محظور', until: 'حتى', forever: 'غير محدود',
    sent: 'تم الإرسال. سيأخذه التطبيق خلال دقائق أو عند التشغيل التالي.', activated: 'تم تفعيل الترخيص.',
    e_login_failed: 'معرّف الجهاز أو المفتاح غير صحيح.', e_bad_login: 'يرجى إدخال معرّف الجهاز والمفتاح كاملين (12 حرفًا لكل منهما).',
    e_too_many_requests: 'محاولات كثيرة جدًا. يرجى الانتظار بضع دقائق.', e_need_url: 'يجب أن يبدأ العنوان بـ http:// أو https://.',
    e_need_fields: 'يرجى ملء جميع الحقول المطلوبة.', e_inbox_full: 'هناك عناصر كثيرة بالانتظار. شغّل التطبيق أولًا.',
    e_app_too_old: 'يرجى تحديث التطبيق أولًا.', e_insecure: 'الإرسال ممكن فقط عبر https.',
    e_invalid_code: 'رمز الترخيص هذا غير موجود أو محظور.', e_code_expired: 'انتهت صلاحية رمز الترخيص هذا.',
    e_code_in_use: 'رمز الترخيص هذا مفعّل بالفعل على الحد الأقصى من الأجهزة.', e_bad_code: 'شكل الرمز: AVIO-XXXX-XXXX-XXXX.',
    e_device_blocked: 'هذا الجهاز محظور.', e_other: 'لم ينجح ذلك. يرجى المحاولة لاحقًا.'
  },
  fr: {
    shopTitle: 'Acheter une licence', buyNow: 'Continuer vers le paiement', p_month: '1 mois', p_year: '1 an', p_lifetime: 'À vie',
    waiver: 'Je souhaite que la licence soit activée immédiatement et je sais que je perds ainsi mon droit de rétractation.',
    payHint: 'Paiement via Stripe : carte, Apple Pay, Google Pay, PayPal, Revolut Pay, Klarna, etc. La licence est activée automatiquement sur cet appareil dès réception du paiement.',
    paying: 'Confirmation du paiement …', paid: 'Paiement reçu – la licence est active sur cet appareil. Code de licence :', pendingPay: 'Le paiement est en cours de traitement (p. ex. virement). La licence sera activée dès réception.',
    canceled: 'Paiement annulé.', e_waiver_required: 'Veuillez cocher la case.', e_payment_unavailable: 'Le paiement n’est pas possible pour le moment. Réessayez plus tard.', e_shop_closed: 'La boutique est fermée pour le moment.', e_failed: 'Le paiement a échoué.',
    title: 'Espace client', logout: 'Déconnexion', login: 'Connexion', deviceId: 'ID de l’appareil', deviceKey: 'Clé de l’appareil',
    loginIntro: 'L’ID et la clé de l’appareil se trouvent dans l’app sous Paramètres → Système et infos → Portail client.',
    device: 'Appareil', tooOld: 'Mettez rlim à jour sur l’appareil et lancez-le une fois – vous pourrez ensuite envoyer des playlists ici.',
    activateTitle: 'Activer la licence', code: 'Code de licence', activate: 'Activer', buy: 'Acheter une licence',
    playlistTitle: 'Ajouter une playlist', name: 'Nom', server: 'Serveur (http://…)', user: 'Nom d’utilisateur', pass: 'Mot de passe',
    m3uUrl: 'Adresse M3U (http://…)', epg: 'Adresse EPG (facultatif, XMLTV)', send: 'Envoyer à l’appareil',
    serverTitle: 'Connecter un serveur multimédia', plexHint: 'Plex se connecte directement dans l’app (Paramètres → Médiathèque) par QR code.',
    pendingTitle: 'En attente de l’appareil', pendingHint: 'L’app récupère les nouvelles entrées au démarrage et toutes les quelques minutes, puis elles sont supprimées ici – rlim ne conserve pas vos identifiants.',
    pendingEmpty: 'Rien en attente.', remove: 'Retirer',
    e2eNote: '🔒 Les identifiants sont chiffrés dans votre navigateur pour cet appareil. Le serveur rlim ne peut pas les lire.',
    privacy: 'Confidentialité', imprint: 'Mentions légales',
    s_active: 'Active', s_trial: 'Essai', s_expired: 'Expirée', s_blocked: 'Bloqué', until: 'jusqu’au', forever: 'illimitée',
    sent: 'Envoyé. L’app le récupère dans quelques minutes ou au prochain démarrage.', activated: 'Licence activée.',
    e_login_failed: 'ID ou clé de l’appareil incorrect.', e_bad_login: 'Saisissez l’ID et la clé complets (12 caractères chacun).',
    e_too_many_requests: 'Trop de tentatives. Veuillez patienter quelques minutes.', e_need_url: 'L’adresse doit commencer par http:// ou https://.',
    e_need_fields: 'Veuillez remplir tous les champs obligatoires.', e_inbox_full: 'Trop d’entrées en attente. Lancez d’abord l’app.',
    e_app_too_old: 'Veuillez d’abord mettre l’app à jour.', e_insecure: 'L’envoi ne fonctionne qu’en https.',
    e_invalid_code: 'Ce code de licence n’existe pas ou a été bloqué.', e_code_expired: 'Ce code de licence a expiré.',
    e_code_in_use: 'Ce code est déjà actif sur le nombre maximal d’appareils.', e_bad_code: 'Le code ressemble à AVIO-XXXX-XXXX-XXXX.',
    e_device_blocked: 'Cet appareil est bloqué.', e_other: 'Cela n’a pas fonctionné. Réessayez plus tard.'
  },
  es: {
    shopTitle: 'Comprar licencia', buyNow: 'Continuar al pago', p_month: '1 mes', p_year: '1 año', p_lifetime: 'De por vida',
    waiver: 'Quiero que la licencia se active de inmediato y sé que con ello pierdo mi derecho de desistimiento.',
    payHint: 'Pago con Stripe: tarjeta, Apple Pay, Google Pay, PayPal, Revolut Pay, Klarna y más. La licencia se activa automáticamente en este dispositivo al recibir el pago.',
    paying: 'Confirmando el pago …', paid: 'Pago recibido: la licencia está activa en este dispositivo. Código de licencia:', pendingPay: 'El pago aún se está procesando (p. ej. transferencia). La licencia se activará en cuanto llegue el dinero.',
    canceled: 'Pago cancelado.', e_waiver_required: 'Marca la casilla.', e_payment_unavailable: 'Ahora mismo no se puede pagar. Inténtalo más tarde.', e_shop_closed: 'La tienda está cerrada ahora mismo.', e_failed: 'El pago ha fallado.',
    title: 'Portal de clientes', logout: 'Cerrar sesión', login: 'Iniciar sesión', deviceId: 'ID del dispositivo', deviceKey: 'Clave del dispositivo',
    loginIntro: 'El ID y la clave del dispositivo están en la app en Ajustes → Sistema e info → Portal de cliente.',
    device: 'Dispositivo', tooOld: 'Actualiza rlim en el dispositivo e inícialo una vez; luego podrás enviar listas desde aquí.',
    activateTitle: 'Activar licencia', code: 'Código de licencia', activate: 'Activar', buy: 'Comprar licencia',
    playlistTitle: 'Añadir lista', name: 'Nombre', server: 'Servidor (http://…)', user: 'Usuario', pass: 'Contraseña',
    m3uUrl: 'Dirección M3U (http://…)', epg: 'Dirección EPG (opcional, XMLTV)', send: 'Enviar al dispositivo',
    serverTitle: 'Conectar servidor multimedia', plexHint: 'Plex se conecta directamente en la app (Ajustes → Biblioteca) con código QR.',
    pendingTitle: 'Esperando al dispositivo', pendingHint: 'La app recoge las entradas nuevas al iniciar y cada pocos minutos; después se borran aquí. rlim no guarda tus credenciales.',
    pendingEmpty: 'Nada pendiente.', remove: 'Quitar',
    e2eNote: '🔒 Las credenciales se cifran en tu navegador para este dispositivo. El servidor de rlim no puede leerlas.',
    privacy: 'Privacidad', imprint: 'Aviso legal',
    s_active: 'Activa', s_trial: 'Prueba', s_expired: 'Caducada', s_blocked: 'Bloqueado', until: 'hasta', forever: 'ilimitada',
    sent: 'Enviado. La app lo recoge en pocos minutos o en el próximo inicio.', activated: 'Licencia activada.',
    e_login_failed: 'ID o clave del dispositivo incorrectos.', e_bad_login: 'Introduce el ID y la clave completos (12 caracteres cada uno).',
    e_too_many_requests: 'Demasiados intentos. Espera unos minutos.', e_need_url: 'La dirección debe empezar por http:// o https://.',
    e_need_fields: 'Rellena todos los campos obligatorios.', e_inbox_full: 'Ya hay demasiadas entradas esperando. Inicia primero la app.',
    e_app_too_old: 'Actualiza primero la app.', e_insecure: 'El envío solo funciona por https.',
    e_invalid_code: 'Este código de licencia no existe o ha sido bloqueado.', e_code_expired: 'Este código de licencia ha caducado.',
    e_code_in_use: 'Este código ya está activo en el número máximo de dispositivos.', e_bad_code: 'El código tiene este aspecto: AVIO-XXXX-XXXX-XXXX.',
    e_device_blocked: 'Este dispositivo está bloqueado.', e_other: 'No ha funcionado. Inténtalo más tarde.'
  },
  it: {
    shopTitle: 'Acquista licenza', buyNow: 'Vai al pagamento', p_month: '1 mese', p_year: '1 anno', p_lifetime: 'A vita',
    waiver: 'Desidero che la licenza venga attivata subito e so che in questo modo perdo il diritto di recesso.',
    payHint: 'Pagamento con Stripe: carta, Apple Pay, Google Pay, PayPal, Revolut Pay, Klarna e altri. La licenza si attiva automaticamente su questo dispositivo al ricevimento del pagamento.',
    paying: 'Conferma del pagamento …', paid: 'Pagamento ricevuto: la licenza è attiva su questo dispositivo. Codice di licenza:', pendingPay: 'Il pagamento è ancora in elaborazione (es. bonifico). La licenza verrà attivata appena arriva il denaro.',
    canceled: 'Pagamento annullato.', e_waiver_required: 'Spunta la casella.', e_payment_unavailable: 'Al momento non è possibile pagare. Riprova più tardi.', e_shop_closed: 'Il negozio è chiuso al momento.', e_failed: 'Il pagamento non è riuscito.',
    title: 'Area clienti', logout: 'Esci', login: 'Accedi', deviceId: 'ID dispositivo', deviceKey: 'Chiave dispositivo',
    loginIntro: 'ID e chiave del dispositivo si trovano nell’app in Impostazioni → Sistema e info → Portale clienti.',
    device: 'Dispositivo', tooOld: 'Aggiorna rlim sul dispositivo e avvialo una volta, poi potrai inviare playlist da qui.',
    activateTitle: 'Attiva licenza', code: 'Codice di licenza', activate: 'Attiva', buy: 'Acquista licenza',
    playlistTitle: 'Aggiungi playlist', name: 'Nome', server: 'Server (http://…)', user: 'Nome utente', pass: 'Password',
    m3uUrl: 'Indirizzo M3U (http://…)', epg: 'Indirizzo EPG (facoltativo, XMLTV)', send: 'Invia al dispositivo',
    serverTitle: 'Collega media server', plexHint: 'Plex si collega direttamente nell’app (Impostazioni → Libreria) tramite codice QR.',
    pendingTitle: 'In attesa del dispositivo', pendingHint: 'L’app preleva le nuove voci all’avvio e ogni pochi minuti, poi vengono eliminate qui. rlim non conserva le tue credenziali.',
    pendingEmpty: 'Niente in attesa.', remove: 'Rimuovi',
    e2eNote: '🔒 Le credenziali vengono cifrate nel tuo browser per questo dispositivo. Il server rlim non può leggerle.',
    privacy: 'Privacy', imprint: 'Note legali',
    s_active: 'Attiva', s_trial: 'Prova', s_expired: 'Scaduta', s_blocked: 'Bloccato', until: 'fino al', forever: 'illimitata',
    sent: 'Inviato. L’app lo riceve entro pochi minuti o al prossimo avvio.', activated: 'Licenza attivata.',
    e_login_failed: 'ID o chiave del dispositivo errati.', e_bad_login: 'Inserisci ID e chiave completi (12 caratteri ciascuno).',
    e_too_many_requests: 'Troppi tentativi. Attendi qualche minuto.', e_need_url: 'L’indirizzo deve iniziare con http:// o https://.',
    e_need_fields: 'Compila tutti i campi obbligatori.', e_inbox_full: 'Ci sono già troppe voci in attesa. Avvia prima l’app.',
    e_app_too_old: 'Aggiorna prima l’app.', e_insecure: 'L’invio funziona solo tramite https.',
    e_invalid_code: 'Questo codice di licenza non esiste o è stato bloccato.', e_code_expired: 'Questo codice di licenza è scaduto.',
    e_code_in_use: 'Questo codice è già attivo sul numero massimo di dispositivi.', e_bad_code: 'Il codice ha questo formato: AVIO-XXXX-XXXX-XXXX.',
    e_device_blocked: 'Questo dispositivo è bloccato.', e_other: 'Non ha funzionato. Riprova più tardi.'
  }
};

const $ = (id) => document.getElementById(id);
let lang = 'de';
let me = null;
let playlistType = 'xtream';
let serverType = 'jellyfin';

const t = (key) => (T[lang] && T[lang][key]) || T.en[key] || key;
const errText = (code) => (T.en['e_' + code] ? t('e_' + code) : t('e_other'));

function pickLanguage() {
  const p = new URLSearchParams(location.search).get('lang');
  const wanted = [p, ...(navigator.languages || [navigator.language])].filter(Boolean).map((l) => l.slice(0, 2).toLowerCase());
  return wanted.find((l) => T[l]) || 'en';
}

function applyLanguage() {
  document.documentElement.lang = lang;
  document.documentElement.dir = lang === 'ar' ? 'rtl' : 'ltr';
  document.querySelectorAll('[data-t]').forEach((el) => { el.textContent = t(el.dataset.t); });
  document.title = 'rlim · ' + t('title');
  $('lang').value = lang;
  if (me) { render(); renderShop(); }
}

function fmt12(v) {
  const raw = v.toUpperCase().replace(/[^A-Z0-9]/g, '').slice(0, 12);
  return raw.match(/.{1,4}/g)?.join('-') || '';
}
function fmtCode(v) {
  let raw = v.toUpperCase().replace(/[^A-Z0-9]/g, '');
  if (raw.startsWith('AVIO')) raw = raw.slice(4);
  raw = raw.slice(0, 12);
  return raw ? 'AVIO-' + raw.match(/.{1,4}/g).join('-') : '';
}

function notice(el, ok, text) {
  el.className = 'notice ' + (ok ? 'ok' : 'bad');
  el.textContent = text;
  el.hidden = false;
}

async function api(path, options = {}) {
  const res = await fetch('/api/portal/' + path, {
    method: options.method || 'GET',
    headers: { 'X-Avio': '1', ...(options.body ? { 'Content-Type': 'application/json' } : {}) },
    body: options.body ? JSON.stringify(options.body) : undefined,
    credentials: 'same-origin'
  });
  const body = await res.json().catch(() => ({}));
  if (res.status === 401 && path !== 'login') { showLogin(); throw new Error('login_required'); }
  if (!res.ok) throw new Error(body.error || 'other');
  return body;
}

// ---------- end-to-end encryption for the device

const b64 = (buf) => btoa(String.fromCharCode(...new Uint8Array(buf)));
const unb64 = (s) => Uint8Array.from(atob(s), (c) => c.charCodeAt(0));

async function encryptForDevice(spkiBase64, data) {
  const subtle = window.crypto && window.crypto.subtle;
  if (!subtle) throw new Error('insecure');
  const devicePub = await subtle.importKey('spki', unb64(spkiBase64), { name: 'ECDH', namedCurve: 'P-256' }, false, []);
  const eph = await subtle.generateKey({ name: 'ECDH', namedCurve: 'P-256' }, true, ['deriveBits']);
  const shared = await subtle.deriveBits({ name: 'ECDH', public: devicePub }, eph.privateKey, 256);
  const hkdf = await subtle.importKey('raw', shared, 'HKDF', false, ['deriveKey']);
  const key = await subtle.deriveKey(
    { name: 'HKDF', hash: 'SHA-256', salt: new Uint8Array(0), info: new TextEncoder().encode('avio-inbox-v1') },
    hkdf, { name: 'AES-GCM', length: 256 }, false, ['encrypt']);
  const iv = crypto.getRandomValues(new Uint8Array(12));
  const ct = await subtle.encrypt({ name: 'AES-GCM', iv }, key, new TextEncoder().encode(JSON.stringify(data)));
  return { epk: b64(await subtle.exportKey('spki', eph.publicKey)), iv: b64(iv), ct: b64(ct) };
}

// ---------- views

function showLogin() {
  me = null;
  $('dash').hidden = true;
  $('logout').hidden = true;
  $('login').hidden = false;
}

function render() {
  $('login').hidden = true;
  $('dash').hidden = false;
  $('logout').hidden = false;
  $('dModel').textContent = me.model || 'rlim';
  $('dId').textContent = me.device_id;
  $('dDot').className = 'dot ' + me.state;
  const date = me.until ? new Date(me.until).toLocaleDateString(lang, { day: '2-digit', month: 'long', year: 'numeric' }) : null;
  const when = me.state === 'active' && !me.until ? t('forever') : date ? `${t('until')} ${date}` : '';
  $('dState').textContent = [t('s_' + me.state), when].filter(Boolean).join(' · ');
  $('tooOld').hidden = !!me.enc_key;
  const list = $('pending');
  list.replaceChildren();
  if (!me.pending.length) {
    const p = document.createElement('p');
    p.className = 'muted';
    p.textContent = t('pendingEmpty');
    list.append(p);
  }
  for (const item of me.pending) {
    const row = document.createElement('div');
    row.className = 'pending-item';
    const label = document.createElement('span');
    label.textContent = item.label;
    const btn = document.createElement('button');
    btn.className = 'btn small danger';
    btn.type = 'button';
    btn.textContent = t('remove');
    btn.addEventListener('click', async () => {
      try { me = await api('inbox/' + item.id, { method: 'DELETE' }); render(); } catch { /* shown on next load */ }
    });
    row.append(label, btn);
    list.append(row);
  }
}

async function load() {
  try { me = await api('me'); render(); } catch (e) { if (e.message !== 'login_required') showLogin(); return; }
  loadShop();
  if (paidSession) watchPayment(paidSession);
  else if (canceled) notice($('shopMsg'), false, t('canceled'));
  if (paidSession || canceled) history.replaceState(null, '', location.pathname);
}

// ---------- shop

let shop = null;
let chosenPlan = null;

function money(amount, currency) {
  return new Intl.NumberFormat(lang, { style: 'currency', currency: currency.toUpperCase() }).format(amount / 100);
}

function renderShop() {
  if (true || !shop || !shop.enabled) { $('shopCard').hidden = true; return; }
  $('shopCard').hidden = false;
  if (!shop.plans.some((p) => p.plan === chosenPlan)) chosenPlan = (shop.plans.find((p) => p.plan === 'year') || shop.plans[0]).plan;
  $('plans').replaceChildren(...shop.plans.map((p) => {
    const b = document.createElement('button');
    b.type = 'button';
    b.className = 'plan' + (p.plan === chosenPlan ? ' on' : '');
    const name = document.createElement('b');
    name.textContent = t('p_' + p.plan);
    const price = document.createElement('div');
    price.className = 'price';
    price.textContent = money(p.amount, shop.currency);
    b.append(name, price);
    b.addEventListener('click', () => { chosenPlan = p.plan; renderShop(); });
    return b;
  }));
  $('priceNote').textContent = shop.note || '';
}

async function loadShop() {
  try { shop = await api('shop'); } catch { shop = null; }
  renderShop();
}

$('buy').addEventListener('click', async () => {
  const msg = $('shopMsg');
  if (!$('waiver').checked) return notice(msg, false, t('e_waiver_required'));
  $('buy').disabled = true;
  try {
    const r = await api('checkout', { method: 'POST', body: { plan: chosenPlan, waiver: true } });
    location.href = r.url;
  } catch (err) {
    notice(msg, false, errText(err.message));
    $('buy').disabled = false;
  }
});

async function watchPayment(session) {
  const msg = $('shopMsg');
  $('shopCard').hidden = false;
  msg.className = 'notice info';
  msg.textContent = t('paying');
  msg.hidden = false;
  for (let i = 0; i < 40; i++) {
    let o;
    try { o = await api('order?session=' + encodeURIComponent(session)); } catch { o = null; }
    if (o && o.status === 'paid') {
      me = await api('me'); render(); renderShop();
      notice(msg, true, `${t('paid')} ${o.license_code}`);
      return;
    }
    if (o && (o.status === 'failed' || o.status === 'expired')) return notice(msg, false, t('e_failed'));
    await new Promise((r) => setTimeout(r, 3000));
  }
  msg.className = 'notice info';
  msg.textContent = t('pendingPay');
}

// ---------- events

$('lid').addEventListener('input', (e) => { e.target.value = fmt12(e.target.value); });
$('lkey').addEventListener('input', (e) => { e.target.value = fmt12(e.target.value); });
$('code').addEventListener('input', (e) => { e.target.value = fmtCode(e.target.value); });
$('lang').addEventListener('change', (e) => { lang = e.target.value; applyLanguage(); });

async function doLogin(id, key) {
  $('loginError').hidden = true;
  try {
    await api('login', { method: 'POST', body: { device_id: id, device_key: key } });
    $('lkey').value = '';
    history.replaceState(null, '', location.pathname);
    await load();
  } catch (err) {
    notice($('loginError'), false, errText(err.message));
  }
}

$('loginForm').addEventListener('submit', (e) => { e.preventDefault(); doLogin($('lid').value, $('lkey').value); });

$('logout').addEventListener('click', async () => { await api('logout', { method: 'POST' }).catch(() => {}); showLogin(); });

$('actForm').addEventListener('submit', async (e) => {
  e.preventDefault();
  try {
    me = await api('activate', { method: 'POST', body: { code: $('code').value } });
    $('code').value = '';
    render();
    notice($('actMsg'), true, t('activated'));
  } catch (err) { notice($('actMsg'), false, errText(err.message)); }
});

document.querySelectorAll('[data-ptype]').forEach((b) => b.addEventListener('click', () => {
  playlistType = b.dataset.ptype;
  document.querySelectorAll('[data-ptype]').forEach((x) => x.classList.toggle('on', x === b));
  document.querySelectorAll('[data-for]').forEach((x) => { x.hidden = x.dataset.for !== playlistType; });
}));
document.querySelectorAll('[data-stype]').forEach((b) => b.addEventListener('click', () => {
  serverType = b.dataset.stype;
  document.querySelectorAll('[data-stype]').forEach((x) => x.classList.toggle('on', x === b));
}));

const isUrl = (v) => /^https?:\/\/\S+$/i.test(v.trim());

async function sendItem(kind, label, data, msgEl, form) {
  try {
    if (!me.enc_key) throw new Error('app_too_old');
    const blob = await encryptForDevice(me.enc_key, data);
    me = await api('inbox', { method: 'POST', body: { kind, label, blob } });
    render();
    form.reset();
    notice(msgEl, true, t('sent'));
  } catch (err) { notice(msgEl, false, errText(err.message)); }
}

$('plForm').addEventListener('submit', (e) => {
  e.preventDefault();
  const msg = $('plMsg');
  const name = $('plName').value.trim();
  const epg = $('plEpg').value.trim();
  if (epg && !isUrl(epg)) return notice(msg, false, t('e_need_url'));
  let data;
  if (playlistType === 'xtream') {
    const server = $('xServer').value.trim();
    if (!server || !$('xUser').value.trim() || !$('xPass').value) return notice(msg, false, t('e_need_fields'));
    if (!isUrl(server)) return notice(msg, false, t('e_need_url'));
    data = { type: 'xtream', name: name || 'Xtream', server, username: $('xUser').value.trim(), password: $('xPass').value, epg };
  } else {
    const url = $('mUrl').value.trim();
    if (!url) return notice(msg, false, t('e_need_fields'));
    if (!isUrl(url)) return notice(msg, false, t('e_need_url'));
    data = { type: 'm3u', name: name || 'M3U', url, epg };
  }
  sendItem('playlist', `Playlist: ${data.name}`, data, msg, $('plForm'));
});

// IPTV-only edition: no media server section (Jellyfin / Emby).
$('svForm')?.addEventListener('submit', (e) => {
  e.preventDefault();
  const msg = $('svMsg');
  const server = $('sUrl').value.trim();
  if (!server || !$('sUser').value.trim()) return notice(msg, false, t('e_need_fields'));
  if (!isUrl(server)) return notice(msg, false, t('e_need_url'));
  const label = serverType === 'jellyfin' ? 'Jellyfin' : 'Emby';
  sendItem(serverType, label, { server, username: $('sUser').value.trim(), password: $('sPass').value }, msg, $('svForm'));
});

// ---------- start: language, data from the app's QR code (?d=ID&k=KEY), shop link

lang = pickLanguage();
applyLanguage();
const params = new URLSearchParams(location.search);
if (params.get('d')) $('lid').value = fmt12(params.get('d'));
const paidSession = params.get('paid');
const canceled = params.get('canceled');
if (params.get('d') && params.get('k')) doLogin(params.get('d'), params.get('k'));
else load();
