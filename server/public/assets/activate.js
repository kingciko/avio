// Activation page: device id (from the QR code or typed) + licence code.
const T = {
  de: {
    title: 'Gerät aktivieren', device: 'Geräte-ID', code: 'Lizenzcode', submit: 'Aktivieren',
    intro: 'Die Geräte-ID findest du in der App unter Einstellungen → System & Info → Lizenz. Wenn du dort den QR-Code scannst, ist sie schon eingetragen.',
    nocode: 'Noch keinen Code?', buy: 'Lizenz kaufen', privacy: 'Datenschutz', imprint: 'Impressum', contact: 'Hilfe:',
    s_active: 'Aktiv', s_trial: 'Testphase', s_expired: 'Abgelaufen', s_blocked: 'Gesperrt',
    until: 'bis', forever: 'unbegrenzt', checking: 'Gerät wird gesucht …',
    ok: 'Fertig! AVIO ist aktiviert. Die App übernimmt das beim nächsten Start – oder sofort unter Lizenz → „Status prüfen“.',
    e_bad_device: 'Die Geräte-ID ist ungültig. Sie hat 12 Zeichen, z. B. K7Q2-9XFA-3MDP.',
    e_device_unknown: 'Dieses Gerät ist noch nicht bekannt. Starte AVIO einmal mit Internetverbindung und versuche es dann erneut.',
    e_bad_code: 'Der Lizenzcode ist ungültig. Er sieht so aus: AVIO-XXXX-XXXX-XXXX.',
    e_invalid_code: 'Diesen Lizenzcode gibt es nicht oder er wurde gesperrt.',
    e_code_expired: 'Dieser Lizenzcode ist abgelaufen.',
    e_code_in_use: 'Dieser Lizenzcode ist schon auf der maximalen Anzahl an Geräten aktiviert.',
    e_device_blocked: 'Dieses Gerät ist gesperrt. Bitte wende dich an den Support.',
    e_too_many_requests: 'Zu viele Versuche. Bitte warte ein paar Minuten.',
    e_other: 'Das hat nicht geklappt. Bitte später erneut versuchen.'
  },
  en: {
    title: 'Activate device', device: 'Device ID', code: 'Licence code', submit: 'Activate',
    intro: 'You find the device ID in the app under Settings → System & info → Licence. Scan the QR code there and it is filled in already.',
    nocode: 'No code yet?', buy: 'Buy a licence', privacy: 'Privacy', imprint: 'Imprint', contact: 'Help:',
    s_active: 'Active', s_trial: 'Trial', s_expired: 'Expired', s_blocked: 'Blocked',
    until: 'until', forever: 'unlimited', checking: 'Looking for the device …',
    ok: 'Done! AVIO is activated. The app picks this up on its next start – or right away via Licence → “Check status”.',
    e_bad_device: 'The device ID is not valid. It has 12 characters, e.g. K7Q2-9XFA-3MDP.',
    e_device_unknown: 'This device is not known yet. Start AVIO once with an internet connection, then try again.',
    e_bad_code: 'The licence code is not valid. It looks like AVIO-XXXX-XXXX-XXXX.',
    e_invalid_code: 'This licence code does not exist or has been blocked.',
    e_code_expired: 'This licence code has expired.',
    e_code_in_use: 'This licence code is already active on the maximum number of devices.',
    e_device_blocked: 'This device is blocked. Please contact support.',
    e_too_many_requests: 'Too many attempts. Please wait a few minutes.',
    e_other: 'That did not work. Please try again later.'
  },
  tr: {
    title: 'Cihazı etkinleştir', device: 'Cihaz kimliği', code: 'Lisans kodu', submit: 'Etkinleştir',
    intro: 'Cihaz kimliğini uygulamada Ayarlar → Sistem ve bilgi → Lisans altında bulursun. Oradaki QR kodu tararsan otomatik doldurulur.',
    nocode: 'Henüz kodun yok mu?', buy: 'Lisans satın al', privacy: 'Gizlilik', imprint: 'Künye', contact: 'Yardım:',
    s_active: 'Etkin', s_trial: 'Deneme', s_expired: 'Süresi doldu', s_blocked: 'Engellendi',
    until: 'bitiş', forever: 'sınırsız', checking: 'Cihaz aranıyor …',
    ok: 'Tamam! AVIO etkinleştirildi. Uygulama bunu bir sonraki açılışta alır – ya da hemen Lisans → “Durumu kontrol et” ile.',
    e_bad_device: 'Cihaz kimliği geçersiz. 12 karakterden oluşur, örn. K7Q2-9XFA-3MDP.',
    e_device_unknown: 'Bu cihaz henüz tanınmıyor. AVIO’yu bir kez internet bağlantısıyla başlat ve tekrar dene.',
    e_bad_code: 'Lisans kodu geçersiz. Şöyle görünür: AVIO-XXXX-XXXX-XXXX.',
    e_invalid_code: 'Bu lisans kodu yok veya engellenmiş.',
    e_code_expired: 'Bu lisans kodunun süresi dolmuş.',
    e_code_in_use: 'Bu lisans kodu zaten azami cihaz sayısında etkin.',
    e_device_blocked: 'Bu cihaz engellenmiş. Lütfen destekle iletişime geç.',
    e_too_many_requests: 'Çok fazla deneme. Lütfen birkaç dakika bekle.',
    e_other: 'Olmadı. Lütfen daha sonra tekrar dene.'
  },
  ar: {
    title: 'تفعيل الجهاز', device: 'معرّف الجهاز', code: 'رمز الترخيص', submit: 'تفعيل',
    intro: 'تجد معرّف الجهاز في التطبيق ضمن الإعدادات ← النظام والمعلومات ← الترخيص. عند مسح رمز QR هناك يُملأ تلقائيًا.',
    nocode: 'ليس لديك رمز بعد؟', buy: 'شراء ترخيص', privacy: 'الخصوصية', imprint: 'بيانات الناشر', contact: 'المساعدة:',
    s_active: 'مفعّل', s_trial: 'فترة تجريبية', s_expired: 'منتهي', s_blocked: 'محظور',
    until: 'حتى', forever: 'غير محدود', checking: 'جارٍ البحث عن الجهاز …',
    ok: 'تم! تم تفعيل AVIO. سيأخذ التطبيق ذلك عند التشغيل التالي – أو فورًا عبر الترخيص ← “التحقق من الحالة”.',
    e_bad_device: 'معرّف الجهاز غير صالح. يتكوّن من 12 حرفًا، مثل K7Q2-9XFA-3MDP.',
    e_device_unknown: 'هذا الجهاز غير معروف بعد. شغّل AVIO مرة مع اتصال بالإنترنت ثم حاول مجددًا.',
    e_bad_code: 'رمز الترخيص غير صالح. شكله: AVIO-XXXX-XXXX-XXXX.',
    e_invalid_code: 'رمز الترخيص هذا غير موجود أو محظور.',
    e_code_expired: 'انتهت صلاحية رمز الترخيص هذا.',
    e_code_in_use: 'رمز الترخيص هذا مفعّل بالفعل على الحد الأقصى من الأجهزة.',
    e_device_blocked: 'هذا الجهاز محظور. يرجى التواصل مع الدعم.',
    e_too_many_requests: 'محاولات كثيرة جدًا. يرجى الانتظار بضع دقائق.',
    e_other: 'لم ينجح ذلك. يرجى المحاولة لاحقًا.'
  },
  fr: {
    title: 'Activer l’appareil', device: 'ID de l’appareil', code: 'Code de licence', submit: 'Activer',
    intro: 'L’ID de l’appareil se trouve dans l’app sous Paramètres → Système et infos → Licence. En scannant le QR code, il est déjà rempli.',
    nocode: 'Pas encore de code ?', buy: 'Acheter une licence', privacy: 'Confidentialité', imprint: 'Mentions légales', contact: 'Aide :',
    s_active: 'Active', s_trial: 'Essai', s_expired: 'Expirée', s_blocked: 'Bloqué',
    until: 'jusqu’au', forever: 'illimitée', checking: 'Recherche de l’appareil …',
    ok: 'Terminé ! AVIO est activé. L’app le prend en compte au prochain démarrage – ou tout de suite via Licence → « Vérifier le statut ».',
    e_bad_device: 'L’ID de l’appareil n’est pas valide. Il compte 12 caractères, p. ex. K7Q2-9XFA-3MDP.',
    e_device_unknown: 'Cet appareil n’est pas encore connu. Lancez AVIO une fois avec internet, puis réessayez.',
    e_bad_code: 'Le code de licence n’est pas valide. Il ressemble à AVIO-XXXX-XXXX-XXXX.',
    e_invalid_code: 'Ce code de licence n’existe pas ou a été bloqué.',
    e_code_expired: 'Ce code de licence a expiré.',
    e_code_in_use: 'Ce code de licence est déjà actif sur le nombre maximal d’appareils.',
    e_device_blocked: 'Cet appareil est bloqué. Veuillez contacter le support.',
    e_too_many_requests: 'Trop de tentatives. Veuillez patienter quelques minutes.',
    e_other: 'Cela n’a pas fonctionné. Veuillez réessayer plus tard.'
  },
  es: {
    title: 'Activar dispositivo', device: 'ID del dispositivo', code: 'Código de licencia', submit: 'Activar',
    intro: 'El ID del dispositivo está en la app en Ajustes → Sistema e info → Licencia. Si escaneas el código QR, ya aparece rellenado.',
    nocode: '¿Aún no tienes código?', buy: 'Comprar licencia', privacy: 'Privacidad', imprint: 'Aviso legal', contact: 'Ayuda:',
    s_active: 'Activa', s_trial: 'Prueba', s_expired: 'Caducada', s_blocked: 'Bloqueado',
    until: 'hasta', forever: 'ilimitada', checking: 'Buscando el dispositivo …',
    ok: '¡Listo! AVIO está activado. La app lo aplica en el próximo inicio, o al momento en Licencia → “Comprobar estado”.',
    e_bad_device: 'El ID del dispositivo no es válido. Tiene 12 caracteres, p. ej. K7Q2-9XFA-3MDP.',
    e_device_unknown: 'Este dispositivo aún no se conoce. Inicia AVIO una vez con internet y vuelve a intentarlo.',
    e_bad_code: 'El código de licencia no es válido. Tiene este aspecto: AVIO-XXXX-XXXX-XXXX.',
    e_invalid_code: 'Este código de licencia no existe o ha sido bloqueado.',
    e_code_expired: 'Este código de licencia ha caducado.',
    e_code_in_use: 'Este código de licencia ya está activo en el número máximo de dispositivos.',
    e_device_blocked: 'Este dispositivo está bloqueado. Contacta con el soporte.',
    e_too_many_requests: 'Demasiados intentos. Espera unos minutos.',
    e_other: 'No ha funcionado. Inténtalo más tarde.'
  },
  it: {
    title: 'Attiva dispositivo', device: 'ID dispositivo', code: 'Codice di licenza', submit: 'Attiva',
    intro: 'L’ID del dispositivo si trova nell’app in Impostazioni → Sistema e info → Licenza. Scansionando il codice QR è già compilato.',
    nocode: 'Non hai ancora un codice?', buy: 'Acquista licenza', privacy: 'Privacy', imprint: 'Note legali', contact: 'Aiuto:',
    s_active: 'Attiva', s_trial: 'Prova', s_expired: 'Scaduta', s_blocked: 'Bloccato',
    until: 'fino al', forever: 'illimitata', checking: 'Ricerca del dispositivo …',
    ok: 'Fatto! AVIO è attivato. L’app lo applica al prossimo avvio, oppure subito da Licenza → “Verifica stato”.',
    e_bad_device: 'L’ID del dispositivo non è valido. Ha 12 caratteri, ad es. K7Q2-9XFA-3MDP.',
    e_device_unknown: 'Questo dispositivo non è ancora noto. Avvia AVIO una volta con internet e riprova.',
    e_bad_code: 'Il codice di licenza non è valido. Ha questo formato: AVIO-XXXX-XXXX-XXXX.',
    e_invalid_code: 'Questo codice di licenza non esiste o è stato bloccato.',
    e_code_expired: 'Questo codice di licenza è scaduto.',
    e_code_in_use: 'Questo codice di licenza è già attivo sul numero massimo di dispositivi.',
    e_device_blocked: 'Questo dispositivo è bloccato. Contatta l’assistenza.',
    e_too_many_requests: 'Troppi tentativi. Attendi qualche minuto.',
    e_other: 'Non ha funzionato. Riprova più tardi.'
  }
};

const $ = (id) => document.getElementById(id);
let lang = 'de';
let lastStatus = null;

function pickLanguage() {
  const params = new URLSearchParams(location.search);
  const wanted = [params.get('lang'), ...(navigator.languages || [navigator.language])]
    .filter(Boolean).map((l) => l.slice(0, 2).toLowerCase());
  return wanted.find((l) => T[l]) || 'en';
}

function t(key) { return (T[lang] && T[lang][key]) || T.en[key] || key; }

function applyLanguage() {
  document.documentElement.lang = lang;
  document.documentElement.dir = lang === 'ar' ? 'rtl' : 'ltr';
  document.querySelectorAll('[data-t]').forEach((el) => { el.textContent = t(el.dataset.t); });
  document.title = 'AVIO · ' + t('title');
  $('lang').value = lang;
  if (lastStatus) showStatus(lastStatus);
}

function formatDevice(v) {
  const raw = v.toUpperCase().replace(/[^A-Z0-9]/g, '').slice(0, 12);
  return raw.match(/.{1,4}/g)?.join('-') || '';
}
function formatCode(v) {
  let raw = v.toUpperCase().replace(/[^A-Z0-9]/g, '');
  if (raw.startsWith('AVIO')) raw = raw.slice(4);
  raw = raw.slice(0, 12);
  return raw ? 'AVIO-' + raw.match(/.{1,4}/g).join('-') : '';
}

function showStatus(s) {
  lastStatus = s;
  const box = $('status');
  const date = s.until ? new Date(s.until).toLocaleDateString(lang, { day: '2-digit', month: 'long', year: 'numeric' }) : null;
  const when = s.state === 'active' && !s.until ? t('forever') : date ? `${t('until')} ${date}` : '';
  box.innerHTML = '';
  const row = document.createElement('div');
  row.className = 'state';
  const dot = document.createElement('span');
  dot.className = 'dot ' + s.state;
  const text = document.createElement('span');
  text.textContent = [s.model, t('s_' + s.state), when].filter(Boolean).join(' · ');
  row.append(dot, text);
  box.append(row);
  box.hidden = false;
}

function showResult(ok, message) {
  const r = $('result');
  r.className = 'notice ' + (ok ? 'ok' : 'bad');
  r.textContent = message;
  r.hidden = false;
}

let lookupTimer;
async function lookup() {
  const id = $('device').value;
  lastStatus = null;
  $('status').hidden = true;
  if (id.replace(/-/g, '').length !== 12) return;
  try {
    const res = await fetch('/api/v1/status?device=' + encodeURIComponent(id));
    if (res.ok) showStatus(await res.json());
  } catch { /* offline: nothing to show */ }
}

$('device').addEventListener('input', (e) => {
  e.target.value = formatDevice(e.target.value);
  clearTimeout(lookupTimer);
  lookupTimer = setTimeout(lookup, 400);
});
$('code').addEventListener('input', (e) => { e.target.value = formatCode(e.target.value); });
$('lang').addEventListener('change', (e) => { lang = e.target.value; applyLanguage(); });

$('form').addEventListener('submit', async (e) => {
  e.preventDefault();
  $('result').hidden = true;
  const button = $('submit');
  button.disabled = true;
  try {
    const res = await fetch('/api/v1/activate', {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({ device_id: $('device').value, code: $('code').value })
    });
    const body = await res.json().catch(() => ({}));
    if (res.ok) {
      showStatus(body);
      showResult(true, t('ok'));
    } else {
      showResult(false, T.en['e_' + body.error] ? t('e_' + body.error) : t('e_other'));
    }
  } catch {
    showResult(false, t('e_other'));
  } finally {
    button.disabled = false;
  }
});

// Start: language, device id from the app's QR code (?d=…), shop link.
lang = pickLanguage();
applyLanguage();
const fromQr = new URLSearchParams(location.search).get('d');
if (fromQr) {
  $('device').value = formatDevice(fromQr);
  lookup();
  $('code').focus();
}
fetch('/api/v1/info').then((r) => r.json()).then((info) => {
  if (info.shop_url) { $('shop').href = info.shop_url; $('shop').hidden = false; }
  if (info.contact) $('contact').textContent = ' · ' + t('contact') + ' ' + info.contact;
}).catch(() => {});
