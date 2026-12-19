"use strict";
// Revive Deck layout editor: pages of the tablet as a grid; widgets are dragged, resized and saved automatically.
// Uses api(), toast(), esc() and the `shortcuts` list from app.js.

// group: section in the "add widget" list; mi: its Google icon (Material Symbols)
const WGROUPS = ["Bilgisayar", "Kısayollar", "Müzik", "Oyun", "Saat ve Zaman", "Bilgi", "Yapay Zeka", "Spor", "OBS ve Yayın"];
const WTYPES = {
  system: { name: "Performans", mi: "monitor_heart", group: "Bilgisayar", size: [3, 2] },
  disks: { name: "Bellek ve Diskler", mi: "hard_drive", group: "Bilgisayar", size: [3, 2] },
  notify: { name: "Bildirimler", mi: "notifications", group: "Bilgisayar", size: [3, 3] },
  netq: { name: "Bağlantı Kalitesi", mi: "network_ping", group: "Bilgisayar", size: [3, 2] },
  procs: { name: "En Ağır İşlemler", mi: "memory", group: "Bilgisayar", size: [3, 3] },
  power: { name: "Güç Düğmeleri", mi: "power_settings_new", group: "Bilgisayar", size: [3, 1] },
  touchpad: { name: "Touchpad (Fare)", mi: "mouse", group: "Bilgisayar", size: [4, 3] },
  keyboard: { name: "Klavye (Türkçe Q)", mi: "keyboard", group: "Bilgisayar", size: [8, 3] },
  mixer: { name: "Uygulama Sesleri", mi: "tune", group: "Bilgisayar", size: [3, 3] },
  mic: { name: "Mikrofon", mi: "mic", group: "Bilgisayar", size: [2, 2] },
  shortcuts: { name: "Kısayollar (Hepsi)", mi: "apps", group: "Kısayollar", size: [4, 3] },
  shortcut: { name: "Tek Kısayol", mi: "touch_app", group: "Kısayollar", size: [1, 1] },
  media: { name: "Müzik Çalar", mi: "music_note", group: "Müzik", size: [3, 2] },
  games: { name: "Oyunlar (Steam + Diğer)", mi: "sports_esports", group: "Oyun", size: [4, 3] },
  discord: { name: "Discord", mi: "headset_mic", group: "Oyun", size: [3, 3] },
  clock: { name: "Saat ve Tarih", mi: "schedule", group: "Saat ve Zaman", size: [3, 1] },
  analog: { name: "Analog Saat", mi: "nest_clock_farsight_analog", group: "Saat ve Zaman", size: [2, 2] },
  worldclock: { name: "Dünya Saatleri", mi: "public", group: "Saat ve Zaman", size: [3, 1] },
  countdown: { name: "Geri Sayım", mi: "hourglass_top", group: "Saat ve Zaman", size: [2, 1] },
  stopwatch: { name: "Kronometre", mi: "av_timer", group: "Saat ve Zaman", size: [2, 1] },
  calendar: { name: "Takvim", mi: "calendar_month", group: "Saat ve Zaman", size: [3, 3] },
  pomodoro: { name: "Pomodoro", mi: "timelapse", group: "Saat ve Zaman", size: [2, 2] },
  weather: { name: "Hava Durumu", mi: "partly_cloudy_day", group: "Bilgi", size: [2, 2] },
  forecast: { name: "Hava Tahmini", mi: "cloud", group: "Bilgi", size: [6, 3] },
  football: { name: "Futbol (Canlı Skor)", mi: "sports_soccer", group: "Spor", size: [3, 2] },
  basketball: { name: "Basketbol (Canlı Skor)", mi: "sports_basketball", group: "Spor", size: [3, 2] },
  f1: { name: "Formula 1", mi: "sports_motorsports", group: "Spor", size: [3, 3] },
  water: { name: "Su Hatırlatıcı", mi: "water_drop", group: "Bilgi", size: [2, 2] },
  market: { name: "Piyasa", mi: "finance", group: "Bilgi", size: [3, 3] },
  vault: { name: "Şifreler", mi: "password", group: "Bilgi", size: [3, 3] },
  agents: { name: "Ajan Paneli", mi: "smart_toy", group: "Yapay Zeka", size: [3, 3] },
  mail: { name: "Posta Kutusu", mi: "mail", group: "Bilgi", size: [3, 2] },
  usage: { name: "Uygulama Kullanımı", mi: "donut_large", group: "Bilgi", size: [3, 2] },
  todo: { name: "Yapılacaklar", mi: "checklist", group: "Bilgi", size: [3, 3] },
  photo: { name: "Fotoğraf Çerçevesi", mi: "photo_library", group: "Bilgi", size: [3, 3] },
  quote: { name: "Söz", mi: "format_quote", group: "Bilgi", size: [4, 2] },
  quota: { name: "Claude", mi: "psychology", group: "Yapay Zeka", size: [3, 2] },
  codex: { name: "Codex (ChatGPT)", mi: "terminal", group: "Yapay Zeka", size: [3, 2] },
  copilot: { name: "GitHub Copilot", mi: "smart_toy", group: "Yapay Zeka", size: [3, 2] },
  obs: { name: "OBS", mi: "videocam", group: "OBS ve Yayın", size: [3, 2] },
  "obs-replay": { name: "OBS Replay ve Sanal Kamera", mi: "replay", group: "OBS ve Yayın", size: [3, 1] },
  "obs-sources": { name: "OBS Kaynakları", mi: "layers", group: "OBS ve Yayın", size: [3, 2] },
  "obs-mixer": { name: "OBS Ses Mikseri", mi: "graphic_eq", group: "OBS ve Yayın", size: [3, 2] },
  onair: { name: "Yayındayım Işığı", mi: "radio_button_checked", group: "OBS ve Yayın", size: [2, 1] },
};
const wIcon = (type, size = 20) => iconSvg(WTYPES[type]?.mi || "widgets", size);

/** Settings per widget type, edited in the inspector and stored in widget.opt. */
const SIZES3 = [["s", "Küçük"], ["", "Normal"], ["l", "Büyük"]];
const WOPTS = {

  clock: [
    { key: "style", label: "Tasarım", type: "seg", choices: [["", "Sade"], ["flip", "Flip"], ["lcd", "LCD"], ["duo", "İkili"], ["ring", "Saniye Halkası"], ["color", "Renkli"], ["dots", "Nokta Matris"], ["bold", "Renkli Rakamlar"]], wrap: true,
      help: "Sade: saat ve altında tarih; konum yalnız burada geçerli. Flip: yuvarlak kartlar ortadan şeffaf bir boşlukla bölünür, değişince yaprak düşer; saniye açıksa saniye de aynı büyüklükte üçüncü kart olur ve her saniye düşer; köşelerde küçük tarih ve gün (kart rengi: Görünüm → arka plan, rakam rengi: yazı rengi). LCD: yedi parçalı dijital saat, altında haftanın günleri (renk: Görünüm → yazı rengi). İkili: kalın saat, ince renkli dakika. Saniye Halkası: saatin çevresinde 60 çizgi, her saniye bir çizgi yanar. Renkli: tek renk kart, üstte tarih, altta büyük saat, arkada soluk ÖÖ/ÖS ya da gün. Nokta Matris: kare noktalardan rakamlar, sönük noktalar hafifçe görünür; 12 saatte üstte ÖÖ/ÖS (renk: Görünüm → yazı rengi). Renkli Rakamlar: gece saatindeki gibi iç içe geçen büyük renkli rakamlar." },
    { key: "pal", label: "Rakam renkleri", type: "seg", choices: [["red", "Kırmızı"], ["blue", "Mavi"], ["mix", "Mavi-Turuncu"], ["green", "Yeşil"], ["purple", "Mor"], ["pink", "Pembe"], ["yellow", "Sarı"], ["grey", "Gri"]], def: "red", wrap: true, when: (o) => o.style === "bold" },
    { key: "align", label: "Konum", type: "seg", choices: [["left", "Sol"], ["center", "Orta"], ["right", "Sağ"]], def: "left", when: (o) => !o.style },
    { key: "c1", label: "Çizgi rengi", type: "color", colors: ["#FFFFFF", "#3DFFA8", "#00D1FF", "#FFB020", "#FF5D6C", "#C792EA", "#FF7AB6"], when: (o) => o.style === "ring" },
    { key: "c2", label: "Rakam rengi", type: "color", colors: ["#FFFFFF", "#111111", "#3DFFA8", "#00D1FF", "#FFB020", "#FF5D6C"], when: (o) => o.style === "ring" },
    { key: "c1", label: "Kart rengi", type: "color", colors: ["#13C76A", "#FF4B4B", "#2F7BFF", "#FFB020", "#9B5CFF", "#FF7AB6", "#111111", "#FFFFFF"], when: (o) => o.style === "color" },
    { key: "c2", label: "Yazı rengi", type: "color", colors: ["#FFFFFF", "#111111", "#4A4A4A", "#F2C94C", "#56CCF2"], when: (o) => o.style === "color" },
    { key: "hours", label: "Saat biçimi", type: "seg", choices: [["", "Tabletteki gibi"], ["24", "24 saat"], ["12", "12 saat"]] },
    { key: "seconds", label: "Saniyeleri göster", type: "check", def: false },
    { key: "date", label: "Tarihi göster", type: "check", def: true },
  ],
  analog: [
    { key: "style", label: "Tasarım", type: "seg", choices: [["", "Kare"], ["numbers", "Rakamlı"], ["lines", "Çizgili"], ["chrono", "Kronograf"], ["ring", "Halka"], ["pure", "Saf"], ["fragment", "Parçalı"], ["bauhaus", "Bauhaus"], ["duotone", "İki Renk"], ["petal", "Çiçek"], ["rays", "Işınlar"], ["wavy", "Dalgalı"]], wrap: true,
      help: "Kare: köşeleri yuvarlak kadran, turuncu saniye. Rakamlı: 1–12 ve dakika rakamları. Çizgili: widget'ın tamamına yayılan çizgiler (geniş widget'a koy). Kronograf: renkli çerçeve, iki küçük kadran ve tarih penceresi. Halka: dakikayla dolan renkli halka. Saf: beyaz kadran, kırmızı saniye. Parçalı: farklı boy ve açılarda dağınık rakamlar, 12-3-6-9 renkli. Bauhaus: kırmızı ve sarı yarımlar, lacivert merkez. İki Renk: iki renkli zemin, gölgeli mavi kadran. Çiçek: üst üste binen yapraklar. Işınlar: ince ışınlar ve 12-3-6-9. Dalgalı: dalgalı kenarlı sarı kadran. Açık modda zeminler açık tonlara geçer, rakamlar ve ibreler koyulaşır." },
    { key: "zone", label: "Saat dilimi (boş = tabletin saati)", type: "text", placeholder: "Europe/Istanbul" },
    { key: "seconds", label: "Saniye ibresi", type: "check", def: true },
  ],
  system: [
    { key: "cpu", label: "CPU", type: "check", def: true },
    { key: "gpu", label: "GPU (sıcaklık ve VRAM ile)", type: "check", def: true },
    { key: "ram", label: "RAM", type: "check", def: true },
    { key: "net", label: "Ağ (indirme ve yükleme hızı)", type: "check", def: true },
    { key: "ping", label: "Ağ satırında ping (1.1.1.1)", type: "check", def: false },
    { key: "chart", label: "Geçmiş grafiği (son 90 sn)", type: "check", def: true,
      help: "Grafik widget en az 2 satır yüksekken görünür. Tablette bir karta dokununca grafik o göstergeye geçer." },
  ],
  media: [
    { key: "style", label: "Görünüm", type: "seg", choices: [["", "Sade"], ["art", "Kapak renkleri"]],
      help: "Kapak renkleri: kartın arka planı albüm kapağının yumuşak bir bulanığı olur, oynat düğmesi kapağın en canlı rengini alır." },
    { key: "cover", label: "Kapak köşeleri", type: "seg", choices: [["0", "Keskin"], ["", "Yuvarlak"], ["28", "Çok yuvarlak"], ["round", "Daire"]] },
    { key: "volume", label: "Ses ayarı", type: "check", def: true },
    { key: "app", label: "Uygulama adı (Spotify, Chrome…)", type: "check", def: true },
    { key: "loop", label: "Karışık ve Tekrarla düğmeleri", type: "check", def: true },
    { key: "sleep", label: "Uyku zamanlayıcı düğmesi", type: "check", def: true,
      help: "Ay simgesine her dokunuş: 15 dk → 30 dk → 60 dk → şarkı bitince → kapalı. Süre dolunca ses 5 saniyede kısılır, müzik durur, ses eski hâline döner." },
    { key: "lyrics", label: "Şarkı sözlerini göster", type: "check", def: true,
      help: "Kapağa dokununca o anki satır vurgulu senkron sözler görünür (lrclib.net, ücretsiz ve açık arşiv; Spotify ve YouTube Music'in resmî bir söz yolu yok). Kapalıyken hiç istek atılmaz." },
  ],
  shortcuts: [
    { key: "labels", label: "Düğmeler", type: "seg", choices: [["", "İkon ve başlık"], ["0", "Sadece ikon"]] },
    { key: "tile", label: "Düğme boyutu", type: "seg", choices: SIZES3 },
  ],
  shortcut: [
    { key: "labels", label: "Düğme", type: "seg", choices: [["", "İkon ve başlık"], ["0", "Sadece ikon"]] },
  ],
  mixer: [{ key: "show", label: "Gösterilenler", type: "seg", choices: [["", "Tüm Uygulamalar"], ["master", "Sadece Ana Ses"]], help: "Sadece Ana Ses: tek bir ses çubuğu, altında sessize alma düğmesi." }],
  photo: [
    { key: "mode", label: "Kaynak", type: "seg", choices: [["", "Klasör (Slayt)"], ["one", "Tek Fotoğraf"]] },
    { key: "folder", label: "Fotoğraf klasörü", type: "path", pick: "folder", when: (o) => o.mode !== "one", placeholder: "Klasör seçilmedi", help: "Alt klasörlerdeki fotoğraflar da gösterilir. Fotoğraflar tablete küçültülerek gönderilir." },
    { key: "file", label: "Fotoğraf", type: "path", pick: "image", when: (o) => o.mode === "one", placeholder: "Fotoğraf seçilmedi" },
    { key: "secs", label: "Slayt süresi (saniye)", type: "number", placeholder: "10", min: 5, when: (o) => o.mode !== "one", help: "En az 5 saniye. Fotoğrafa dokununca sonrakine geçer." },
    { key: "fit", label: "Yerleşim", type: "seg", choices: [["", "Kartı Doldur"], ["fit", "Tamamını Göster"]] },
    { key: "shuffle", label: "Karışık sırayla göster", type: "check", when: (o) => o.mode !== "one" },
  ],
  water: [
    { key: "goal", label: "Günlük hedef (bardak)", type: "number", placeholder: "8" },
    { key: "every", label: "Hatırlatma aralığı (dakika)", type: "number", placeholder: "60" },
    { key: "from", label: "Hatırlatma başlar", type: "time", placeholder: "09:00" },
    { key: "to", label: "Hatırlatma biter", type: "time", placeholder: "22:00" },
  ],
  games: [
    { key: "tile", label: "Kapak boyutu", type: "seg", choices: SIZES3 },
    { key: "show", label: "Hangi oyunlar?", type: "seg", choices: [["", "Hepsi"], ["steam", "Sadece Steam"]] },
  ],
  touchpad: [{ key: "speed", label: "Fare hızı", type: "range", min: 0.3, max: 4, step: 0.1, def: 1, fmt: (n) => "×" + n.toFixed(1).replace(".", ","),
    help: "İmlecin PC ekranında ne kadar hızlı gittiği: parmağın kaydığı yol bu sayıyla çarpılır. Sola: yavaş, sağa: hızlı. ×1,0 varsayılan." }],
  countdown: [
    { key: "label", label: "Ne için?", type: "text", placeholder: "ör. Tatil" },
    { key: "labelSize", label: "Yazı boyutu", type: "range", min: 10, max: 32, step: 1, def: 16, fmt: (v) => v + " px", help: "\"Ne için?\" yazısının boyutu." },
    { key: "at", label: "Tarih ve saat", type: "datetime-local" },
  ],
  calendar: [
    { key: "style", label: "Tasarım", type: "seg", choices: [["", "Ay"], ["week", "Gün Şeridi Açık"], ["weekdark", "Gün Şeridi Koyu"], ["page", "Yaprak"]],
      help: "Ay: ayın tamamı, bugün renkli kutuda; oklarla ya da widget'ın sol/sağ yarısına dokunarak ay değişir. Gün Şeridi: bugün ortada, önceki üç ve sonraki dört gün tek sırada; hafta sonu kırmızı (geniş ve alçak widget'a koy). Açık: beyaz kart, mor bugün; Koyu: lacivert kart. Yaprak: duvar takvimi yaprağı, üstte ay, ortada büyük gün." },
  ],
  pomodoro: [
    { key: "focus", label: "Odak (dakika)", type: "number", placeholder: "25" },
    { key: "break", label: "Mola (dakika)", type: "number", placeholder: "5" },
  ],
  worldclock: [{ key: "zones", label: "Saat dilimleri (virgülle)", type: "text", placeholder: "Europe/London, America/New_York, Asia/Tokyo" }],
  mail: [
    { key: "accounts", label: "Görünen hesaplar (adlarıyla, virgülle)", type: "text", placeholder: "Boş: hepsi", help: "Hesaplar Ayarlar › Posta'da eklenir. Örnek: Kişisel, İş" },
    { key: "list", label: "Son okunmamışları göster", type: "check", def: true, help: "Widget en az 3×3 iken en yeni 5 okunmamış mailin göndericisi ve konusu görünür (sığdığı kadar); küçükken yalnız hesaplar ve okunmamış sayısı. PC sadece gönderen ve konu satırını okur; içerik asla indirilmez, mailler okunmamış kalır." },
    { key: "sender", label: "Önemli göndericinin adını göster", type: "check", def: false, help: "Kapalıyken yalnız yıldız çıkar; açıkken PC sadece o mesajın gönderen satırını okur (konu ve içerik asla okunmaz)." },
  ],
  notify: [
    { key: "text", label: "Bildirim metni", type: "check", def: true, help: "Kapalıyken listede yalnız başlık görünür. Hangi uygulamaların geleceği Ayarlar › Bildirimler'de seçilir." },
  ],
  usage: [
    { key: "range", label: "Açılışta", type: "seg", choices: [["", "Bugün"], ["week", "7 Gün"]], help: "Karta dokununca Bugün ile 7 Gün arasında geçer." },
    { key: "goals", label: "Hedef durumları", type: "check", def: true },
  ],
  market: [
    { key: "assets", label: "Varlıklar", type: "assets",
      help: "Listeden seç, Ekle'ye bas; en fazla 12. Seçmezsen: Dolar, Euro, Gram Altın, BTC, ETH, SOL, BNB, XRP. Tablette Altın, Döviz, Gümüş, Kripto sırasıyla gruplanır. Altın fiyatları ons ve kurdan hesaplanır, yaklaşıktır (kuyumcu fiyatı değil)." },
    { key: "view", label: "Görünüm", type: "seg", choices: [["", "Otomatik"], ["one", "Tek varlık büyük"], ["list", "Liste"]],
      help: "Otomatik: 1×1 ve 2×1'de ilk varlık büyük, daha büyükte liste. Tek görünümde dokununca sıradaki varlığa geçer; listede dokununca değişim ve grafik arasında geçer." },
    { key: "portfolio", label: "Portföy toplamını göster", type: "check", def: true },
    { key: "hide", label: "Tutarları gizle (dokununca 10 sn görünür)", type: "check", def: false },
  ],
  netq: [
    { key: "target", label: "Ping hedefi (boş = 1.1.1.1)", type: "text", placeholder: "1.1.1.1",
      help: "İnternet gecikmesi bu adrese ölçülür. 8.8.8.8 (Google), 9.9.9.9 ya da modemin adresi (ör. 192.168.1.1) yazılabilir." },
    { key: "game", label: "Oyun açıkken sunucusuna ping", type: "check", def: true,
      help: "Steam ya da diğer mağazalardan bir oyun açıkken, oyunun bağlı olduğu sunucu bulunur ve ona ping atılır. Sadece UDP kullanan oyunlarda sunucu bulunamaz, internet pingi gösterilir." },
    { key: "good", label: "Yeşil sınırı (ms)", type: "seg", choices: [["40", "40"], ["", "60"], ["80", "80"], ["100", "100"]] },
    { key: "bad", label: "Kırmızı sınırı (ms)", type: "seg", choices: [["80", "80"], ["", "120"], ["150", "150"], ["200", "200"]] },
    { key: "wifi", label: "Tabletin Wi-Fi sinyali", type: "check", def: true },
  ],
  power: [
    { key: "b_lock", label: "Kilitle", type: "check", def: "1" },
    { key: "b_monitors", label: "Ekranı Kapat", type: "check", def: "1" },
    { key: "b_sleep", label: "Uyku", type: "check", def: "1" },
    { key: "b_airplane", label: "Uçak Modu", type: "check", def: "1", help: "Bilgisayarın Wi-Fi ve Bluetooth'unu kapatır ya da yeniden açar." },
    { key: "b_restart", label: "Yeniden Başlat", type: "check", def: "1" },
    { key: "b_shutdown", label: "Kapat", type: "check", def: "1", help: "Uyku, Yeniden Başlat ve Kapat için düğmeye 1 saniye basılı tut." },
  ],
};
// widgets drawn as tiles only (no card of their own): no colour settings
const NO_CARD = new Set(["shortcuts", "shortcut", "games"]);
const CARD_COLORS = ["#131821", "#1A212C", "#0B0E13", "#1E2A3A", "#2A1E3A", "#3A1E28", "#1E3A2C", "#3A321E", "#000000"];
const TEXT_COLORS = ["#E8EDF3", "#FFFFFF", "#8592A3", "#3DFFA8", "#00D1FF", "#FFB020", "#FF5D6C", "#C792EA"];

const ed = {
  grid: { cols: 8, rows: 5 },
  pages: [],
  min: {},       // type -> [minW, minH] from the agent
  page: 0,       // index of the page being edited
  selected: null, // widget id
  saveTimer: 0,
  rev: 0,        // counts local changes, so a late server answer never undoes a newer one
  dragging: false,
  orient: "landscape", // which layout is on the canvas: sideways or upright
  portraitOn: false,
};

/** The device being edited ("" = the shared layout) and whether it has its own. */
function edDevQuery() {
  const q = [];
  if (ed.device && ed.own) q.push("device=" + encodeURIComponent(ed.device));
  if (ed.orient === "portrait") q.push("orient=portrait");
  return q.length ? "?" + q.join("&") : "";
}

async function edLoad() {
  const q = [];
  if (ed.device) q.push("device=" + encodeURIComponent(ed.device));
  if (ed.orient === "portrait") q.push("orient=portrait");
  const r = await api("/api/pages" + (q.length ? "?" + q.join("&") : ""));
  ed.grid = r.grid;
  ed.pages = r.pages;
  ed.own = !!r.own;
  ed.portraitOn = !!r.portraitOn;
  edOrientBar();
  edDevices(r.devices || []);
  for (const t of r.types) ed.min[t.type] = [t.minW, t.minH];
  ed.page = Math.min(ed.page, ed.pages.length - 1);
  edDraw();
}

function edSave() {
  const rev = ++ed.rev;
  clearTimeout(ed.saveTimer);
  ed.saveTimer = setTimeout(async () => {
    try {
      // What is on screen stays the truth: the widgets on the canvas hold these very objects, so the server's
      // copy is not swapped in (that is what made resizing "forget" changes). The PC only checks and stores it.
      await api("/api/pages" + edDevQuery(), { method: "PUT", body: { grid: ed.grid, pages: ed.pages } });
      // a change to the upright preview saves it: from now on the tablet may turn
      if (ed.orient === "portrait" && !ed.portraitOn) { ed.portraitOn = true; edOrientBar(); }
      if (rev !== ed.rev) return;
      $("edSaved").textContent = "Kaydedildi, tablete gönderildi ✓";
      setTimeout(() => ($("edSaved").textContent = ""), 2000);
    } catch {
      toast("Yerleşim kaydedilemedi");
    }
  }, 300);
}

const curPage = () => ed.pages[ed.page];
const newId = () => Math.random().toString(36).slice(2, 12);

// ------------------------------------------------------------------ geometry

function overlaps(a, b) {
  return a.x < b.x + b.w && b.x < a.x + a.w && a.y < b.y + b.h && b.y < a.y + a.h;
}

/** Fits inside the grid and touches no other widget on the page. */
function fits(rect, ignoreId) {
  if (rect.x < 0 || rect.y < 0 || rect.x + rect.w > ed.grid.cols || rect.y + rect.h > ed.grid.rows) return false;
  return !curPage().widgets.some((w) => w.id !== ignoreId && overlaps(rect, w));
}

/** The first free spot for a new widget: its usual size if possible, else down to its minimum. */
function freeSpot(type) {
  const [dw, dh] = WTYPES[type].size;
  const [mw, mh] = ed.min[type] || [1, 1];
  for (let w = Math.min(dw, ed.grid.cols); w >= Math.min(mw, dw); w--)
    for (let h = Math.min(dh, ed.grid.rows); h >= Math.min(mh, dh); h--)
      for (let y = 0; y + h <= ed.grid.rows; y++)
        for (let x = 0; x + w <= ed.grid.cols; x++)
          if (fits({ x, y, w, h })) return { x, y, w, h };
  return null;
}

// ------------------------------------------------------------------ drawing

function edDraw() {
  // page tabs
  const tabs = $("edTabs");
  tabs.innerHTML = "";
  ed.pages.forEach((p, i) => {
    const b = document.createElement("button");
    b.className = "btn pill" + (i === ed.page ? " on" : "");
    b.innerHTML = (p.icon ? iconSvg(p.icon, 18) : "") + esc(p.name);
    b.title = i === ed.page ? "Adını ve ikonunu değiştirmek için tıkla" : "Sayfayı aç";
    // a click opens the page; a click on the open page opens its name and icon
    b.onclick = () => {
      if (i === ed.page) { togglePageEdit(); return; }
      ed.page = i; ed.selected = null; edDraw();
    };
    tabs.appendChild(b);
  });

  $("edCols").value = ed.grid.cols;
  $("edRows").value = ed.grid.rows;

  // canvas
  const canvas = $("edCanvas");
  canvas.style.setProperty("--cols", ed.grid.cols);
  canvas.style.setProperty("--rows", ed.grid.rows);
  canvas.innerHTML = "";
  for (let i = 0; i < ed.grid.cols * ed.grid.rows; i++) canvas.appendChild(Object.assign(document.createElement("div"), { className: "cell" }));
  for (const w of curPage().widgets) canvas.appendChild(widgetEl(w));

  edInspector();
  syncInfoCards();
  if (!$("edPageEdit").hidden) drawPageEdit();
}

function place(el, r) {
  el.style.left = (100 * r.x / ed.grid.cols) + "%";
  el.style.top = (100 * r.y / ed.grid.rows) + "%";
  el.style.width = (100 * r.w / ed.grid.cols) + "%";
  el.style.height = (100 * r.h / ed.grid.rows) + "%";
}

function widgetLabel(w) {
  if (w.type === "shortcut") {
    const s = (typeof shortcuts !== "undefined" ? shortcuts : []).find((x) => x.id === (w.opt || {}).shortcut);
    return s ? s.label : "Kısayol seç";
  }
  if (w.type === "football" || w.type === "basketball") {
    const sport = w.type === "football" ? "Futbol" : "Basketbol";
    return (w.opt || {}).teamName ? sport + " · " + w.opt.teamName : sport + ": takım seç";
  }
  return WTYPES[w.type]?.name || w.type;
}

function widgetEl(w) {
  const el = document.createElement("div");
  el.className = "wd" + (w.id === ed.selected ? " sel" : "");
  el.dataset.id = w.id;
  place(el, w);
  el.innerHTML = `<div class="wd-in"><span class="wd-icon">${wIcon(w.type, 26)}</span><span class="wd-name">${esc(widgetLabel(w))}</span><span class="wd-size">${w.w}×${w.h}</span></div>`
    + `<div class="wd-h e" data-h="e" title="Genişlik"></div><div class="wd-h s" data-h="s" title="Yükseklik"></div><div class="wd-h se" data-h="se" title="Boyut"></div>`;
  // a preview of the widget's own colours
  const o = w.opt || {}, inner = el.querySelector(".wd-in");
  if (o.bg && o.bg.startsWith("#")) inner.style.background = o.bg;
  if (o.bg === "none") { inner.style.background = "transparent"; inner.style.borderStyle = "dashed"; }
  if (o.fg) inner.style.color = o.fg;
  el.addEventListener("pointerdown", (e) => startDrag(e, w, e.target.dataset.h || "move"));
  return el;
}

// ------------------------------------------------------------------ drag to move / resize (snaps to cells)

/** The cell under a screen point (may be outside the grid). */
function cellAt(clientX, clientY) {
  const box = $("edCanvas").getBoundingClientRect();
  return {
    x: Math.floor((clientX - box.left) / (box.width / ed.grid.cols)),
    y: Math.floor((clientY - box.top) / (box.height / ed.grid.rows)),
    inside: clientX >= box.left && clientX <= box.right && clientY >= box.top && clientY <= box.bottom,
  };
}

/** The dashed outline that shows where a widget will land: green fits, blue swaps, red is not possible. */
function ghost(r, kind) {
  const canvas = $("edCanvas");
  let g = canvas.querySelector(".drop");
  if (!r) { g?.remove(); return; }
  if (!g) { g = document.createElement("div"); g.className = "drop"; canvas.appendChild(g); }
  g.className = "drop " + kind;
  place(g, r);
}

/**
 * Moving onto other widgets: if it covers exactly one widget, the two change places. Widgets of different sizes
 * are swapped too: the other one goes where this one was (top-left or bottom-right aligned) and this one goes to
 * the drop spot or right next to it. Returns the plan, or null.
 */
function movePlan(w, r) {
  const inGrid = (q) => q.x >= 0 && q.y >= 0 && q.x + q.w <= ed.grid.cols && q.y + q.h <= ed.grid.rows;
  if (!inGrid(r)) return null;
  const hit = curPage().widgets.filter((o) => o.id !== w.id && overlaps(r, o));
  if (hit.length === 0) return { r };
  if (hit.length !== 1) return null;
  const o = hit[0];
  const others = curPage().widgets.filter((x) => x.id !== w.id && x.id !== o.id);
  const free = (q) => inGrid(q) && !others.some((x) => overlaps(q, x));
  const forO = [
    { x: w.x, y: w.y },
    { x: w.x + w.w - o.w, y: w.y + w.h - o.h },
    { x: w.x, y: w.y + w.h - o.h },
    { x: w.x + w.w - o.w, y: w.y },
  ];
  for (const p of forO) {
    const oTo = { ...p, w: o.w, h: o.h };
    if (!free(oTo)) continue;
    const forW = [
      r,
      { x: r.x, y: oTo.y + oTo.h, w: w.w, h: w.h },
      { x: r.x, y: oTo.y - w.h, w: w.w, h: w.h },
      { x: oTo.x + oTo.w, y: r.y, w: w.w, h: w.h },
      { x: oTo.x - w.w, y: r.y, w: w.w, h: w.h },
      { x: o.x, y: o.y, w: w.w, h: w.h },
    ];
    for (const wTo of forW) if (free(wTo) && !overlaps(wTo, oTo)) return { r: wTo, swap: o, swapTo: oTo };
  }
  return null;
}

/** The biggest size up to the wanted one (and not under the minimum) that fits at r.x, r.y. */
function bestSize(w, r, wantW, wantH) {
  const [mw, mh] = ed.min[w.type] || [1, 1];
  let best = null;
  for (let h = Math.min(wantH, ed.grid.rows - r.y); h >= 1; h--)
    for (let ww = Math.min(wantW, ed.grid.cols - r.x); ww >= 1; ww--) {
      if ((ww < mw && ww < wantW) || (h < mh && h < wantH)) continue;
      const c = { x: r.x, y: r.y, w: ww, h };
      if (fits(c, w.id) && (!best || ww * h > best.w * best.h)) best = c;
    }
  return best;
}

function startDrag(e, w, mode) {
  if (e.button !== 0) return;
  e.preventDefault();
  ed.selected = w.id;
  ed.dragging = true;
  const canvas = $("edCanvas");
  const box = canvas.getBoundingClientRect();
  const cw = box.width / ed.grid.cols, ch = box.height / ed.grid.rows;
  const el = canvas.querySelector(`.wd[data-id="${w.id}"]`);
  canvas.querySelectorAll(".wd").forEach((x) => x.classList.toggle("sel", x === el));
  el.classList.add("drag");
  el.setPointerCapture(e.pointerId);
  const start = { x: e.clientX, y: e.clientY, r: { x: w.x, y: w.y, w: w.w, h: w.h } };
  const grab = { x: Math.floor((e.clientX - box.left) / cw) - w.x, y: Math.floor((e.clientY - box.top) / ch) - w.y };
  let plan = null;
  let moved = false;

  const move = (ev) => {
    if (Math.abs(ev.clientX - start.x) + Math.abs(ev.clientY - start.y) > 4) moved = true;
    if (!moved) return;
    if (mode === "move") {
      // the widget follows the finger; the outline shows the cells it will take
      el.style.left = (100 * (w.x * cw + ev.clientX - start.x) / box.width) + "%";
      el.style.top = (100 * (w.y * ch + ev.clientY - start.y) / box.height) + "%";
      const c = cellAt(ev.clientX, ev.clientY);
      const r = {
        x: Math.max(0, Math.min(ed.grid.cols - w.w, c.x - grab.x)),
        y: Math.max(0, Math.min(ed.grid.rows - w.h, c.y - grab.y)),
        w: w.w, h: w.h,
      };
      plan = movePlan(w, r);
      ghost(r, !plan ? "bad" : plan.swap ? "swap" : "ok");
    } else {
      const c = cellAt(ev.clientX, ev.clientY);
      const wantW = mode === "s" ? w.w : Math.max(1, c.x - w.x + 1);
      const wantH = mode === "e" ? w.h : Math.max(1, c.y - w.y + 1);
      const r = bestSize(w, start.r, wantW, wantH);
      plan = r ? { r } : null;
      if (r) {
        place(el, r);
        el.querySelector(".wd-size").textContent = `${r.w}×${r.h}`;
        ghost(r, r.w === wantW && r.h === wantH ? "ok" : "limit");
      }
    }
  };
  const up = () => {
    el.removeEventListener("pointermove", move);
    el.removeEventListener("pointerup", up);
    el.removeEventListener("pointercancel", up);
    ed.dragging = false;
    ghost(null);
    if (moved && plan) {
      const r = plan.r;
      const changed = r.x !== w.x || r.y !== w.y || r.w !== w.w || r.h !== w.h;
      if (plan.swap) Object.assign(plan.swap, plan.swapTo);
      Object.assign(w, r);
      if (changed || plan.swap) edSave();
    } else if (moved && mode === "move") {
      toast("Oraya sığmıyor. Boş bir yere ya da tek bir widget'ın üstüne bırak (yer değiştirirler).");
    }
    edDraw();
  };
  el.addEventListener("pointermove", move);
  el.addEventListener("pointerup", up);
  el.addEventListener("pointercancel", up);
}

/** A palette item dragged onto the tablet screen lands on that cell, as big as it can there. */
function startPaletteDrag(e, type, onClick) {
  if (e.button !== 0) return;
  const start = { x: e.clientX, y: e.clientY };
  let floating = null, spot = null;
  const probe = { id: "", type };
  const move = (ev) => {
    if (!floating && Math.abs(ev.clientX - start.x) + Math.abs(ev.clientY - start.y) < 6) return;
    if (!floating) {
      floating = document.createElement("div");
      floating.className = "pal-float";
      floating.innerHTML = `${wIcon(type, 18)} ${esc(WTYPES[type].name)}`;
      document.body.appendChild(floating);
    }
    floating.style.left = ev.clientX + 12 + "px";
    floating.style.top = ev.clientY + 12 + "px";
    const c = cellAt(ev.clientX, ev.clientY);
    spot = null;
    if (c.inside) {
      const [dw, dh] = WTYPES[type].size;
      const at = { x: Math.min(c.x, ed.grid.cols - 1), y: Math.min(c.y, ed.grid.rows - 1) };
      spot = bestSize(probe, at, dw, dh);
      ghost(spot || { ...at, w: 1, h: 1 }, spot ? "ok" : "bad");
    } else ghost(null);
  };
  const up = () => {
    document.removeEventListener("pointermove", move);
    document.removeEventListener("pointerup", up);
    ghost(null);
    if (!floating) { onClick(); return; }
    floating.remove();
    if (spot) addWidget(type, spot);
    else if (cellAt(start.x, start.y).inside === false) toast("Boş bir hücreye bırak");
  };
  document.addEventListener("pointermove", move);
  document.addEventListener("pointerup", up);
}

function addWidget(type, spot) {
  const w = { id: newId(), type, ...spot, opt: {} };
  if (type === "shortcut" && typeof shortcuts !== "undefined" && shortcuts.length) w.opt.shortcut = shortcuts[0].id;
  curPage().widgets.push(w);
  ed.selected = w.id;
  edSave();
  edDraw();
}

// ------------------------------------------------------------------ inspector + palette

function optVal(w, o) {
  const v = (w.opt || {})[o.key];
  return v === undefined || v === "" ? (o.def !== undefined ? o.def : "") : v;
}

/** Every asset the market card can show (code, name, category), from the PC; loaded once. */
let assetCatalog = [];
async function loadAssetCatalog() {
  try { assetCatalog = (await api("/api/market/catalog")).assets || []; } catch { assetCatalog = []; }
}

function optField(w, o) {
  if (o.when && !o.when(w.opt || {})) return "";
  const v = optVal(w, o);
  const help = o.help ? `<small class="muted">${esc(o.help)}</small>` : "";
  if (o.type === "check")
    return `<label class="check"><input type="checkbox" data-opt="${o.key}" data-kind="check" ${v === true || v === "1" ? "checked" : ""}> ${esc(o.label)}</label>${help}`;
  if (o.type === "seg")
    return `<div class="fld"><span>${esc(o.label)}</span><div class="seg">${o.choices.map(([val, txt]) =>
      `<button type="button" data-seg="${o.key}" data-val="${esc(val)}" class="${String(v) === val ? "on" : ""}">${esc(txt)}</button>`).join("")}</div>${help}</div>`;
  if (o.type === "path")
    return `<label>${esc(o.label)}<span class="pathrow"><input data-opt="${o.key}" type="text" value="${esc(v)}" placeholder="${esc(o.placeholder || "")}"><button type="button" class="btn" data-pick="${o.pick}" data-for="${o.key}">${iconSvg("folder_open")} Seç</button></span>${help}</label>`;
  if (o.type === "color")
    return `<div class="fld"><span>${esc(o.label)}</span>${colorRow(o.key, String(v), o.colors, false)}${help}</div>`;
  if (o.type === "range") {
    const n = v === "" ? o.def : +v;
    return `<label>${esc(o.label)} <span class="muted" data-rv="${o.key}">${esc(o.fmt(n))}</span><input data-opt="${o.key}" type="range" min="${o.min}" max="${o.max}" step="${o.step}" value="${n}">${help}</label>`;
  }
  if (o.type === "assets") {
    // the chosen assets as removable chips, and one drop-down with every asset the PC knows, grouped
    const chosen = String(v || "").split(",").map((x) => x.trim()).filter(Boolean);
    const name = (c) => (assetCatalog.find((a) => a.code === c) || { name: c }).name;
    const groups = [["gold", "Altın"], ["fx", "Döviz"], ["silver", "Gümüş"], ["crypto", "Kripto"]];
    const opts = groups.map(([k, n]) => `<optgroup label="${n}">` + assetCatalog.filter((a) => a.cat === k && !chosen.includes(a.code))
      .map((a) => `<option value="${esc(a.code)}">${esc(a.name)} (${esc(a.code)})</option>`).join("") + "</optgroup>").join("");
    return `<div class="fld"><span>${esc(o.label)}</span><div class="chips">${chosen.map((c, i) =>
      `<button type="button" class="chip" data-asset-del="${i}" title="Kaldır">${esc(name(c))} ✕</button>`).join("") || '<span class="muted">Varsayılan liste</span>'}</div>
      <div class="row"><select id="edAssetPick" style="flex:1">${opts}</select><button type="button" class="btn" id="edAssetAdd" ${chosen.length >= 12 ? "disabled" : ""}>Ekle</button></div>${help}</div>`;
  }
  if (o.type === "number")
    return `<label>${esc(o.label)}<input data-opt="${o.key}" type="number" ${o.min != null ? `min="${o.min}"` : ""} value="${esc(v)}" placeholder="${esc(o.placeholder || "")}">${help}</label>`;
  if (o.type === "textarea")
    return `<label>${esc(o.label)}<textarea data-opt="${o.key}" rows="3" maxlength="500" placeholder="${esc(o.placeholder || "")}">${esc(v)}</textarea>${help}</label>`;
  return `<label>${esc(o.label)}<input data-opt="${o.key}" type="${o.type}" value="${esc(v)}" placeholder="${esc(o.placeholder || "")}">${help}</label>`;
}

/**
 * Which of the look's colours the widget really uses in its current design: the designed faces and the cards that
 * paint their own background ignore the card colour, some draw their text in the theme's colours.
 */
function lookSupport(w) {
  const o = w.opt || {}, t = w.type;
  if (t === "analog") return { bg: false, fg: false, why: "Analog saat tasarımları kendi kadranını ve renklerini çizer." };
  if (t === "weather" || t === "forecast") return { bg: false, fg: false, why: "Hava durumu kartı gökyüzünü ve yazılarını kendisi çizer." };
  if (t === "clock" && o.style === "color") return { bg: false, fg: false, why: "Renkli tasarımın renkleri yukarıdaki Kart rengi ve Yazı rengiyle seçilir." };
  if (t === "clock" && o.style === "ring") return { bg: true, fg: false, why: "Saniye Halkası'nın renkleri yukarıdaki Çizgi rengi ve Rakam rengiyle seçilir." };
  if (t === "clock" && o.style === "lcd") return { bg: false, fg: true, why: "LCD kendi koyu panelini çizer; yazı rengi rakamların rengidir." };
  if (t === "clock" && o.style === "bold") return { bg: false, fg: false, why: "Çerçevesiz tasarım: rakam renkleri yukarıdaki Rakam renkleri seçimiyle belirlenir." };
  if (t === "clock" && o.style === "dots") return { bg: false, fg: true, why: "Çerçevesiz tasarım: yazı rengi noktaların rengidir." };
  if (t === "clock" && o.style === "flip") return { bg: true, fg: true, why: "Flip'te arka plan kartların, yazı rengi rakamların rengidir." };
  if (t === "calendar" && (o.style === "week" || o.style === "weekdark")) return { bg: false, fg: false, why: "Gün şeridi kendi kartını ve renklerini çizer (Açık ya da Koyu)." };
  if (t === "calendar" && o.style === "page") return { bg: false, fg: false, why: "Yaprak tasarımı çerçevesizdir, kendi kırmızı ve beyaz renklerini çizer." };
  if (t === "keyboard") return { bg: true, fg: true, why: "Tuş yazıları, seçtiğin renk tuşun üstünde okunmuyorsa açık ya da koyu olur." };
  if (["f1", "football", "basketball", "quote"].includes(t)) return { bg: false, fg: true, why: "Bu kart arka planını kendisi çizer." };
  if (t === "media" && o.style === "art") return { bg: false, fg: true, why: "Kapak renkleri seçiliyken arka plan albüm kapağından gelir." };
  if (["mixer", "power", "photo"].includes(t)) return { bg: true, fg: false, why: "Bu widget yazılarını kendi renkleriyle çizer." };
  return { bg: true, fg: true, why: "" };
}

/** A row of colour dots; "" is the default, "none" (backgrounds only) is no card. */
function colorRow(key, current, colors, withNone) {
  const dot = (val, style, title) => `<button type="button" class="cdot ${current === val ? "on" : ""}" data-color="${key}" data-val="${val}" title="${title}" style="${style}"></button>`;
  const custom = current && current.startsWith("#") && !colors.includes(current);
  return `<div class="crow">${dot("", "", "Varsayılan")}${withNone ? dot("none", "", "Şeffaf (kart yok)") : ""}`
    + colors.map((c) => dot(c, `background:${c}`, c)).join("")
    + `<label class="cdot pick ${custom ? "on" : ""}" title="Başka bir renk" style="${custom ? `background:${current}` : ""}"><input type="color" data-color="${key}" value="${custom ? current : "#3dffa8"}"></label></div>`;
}

/** A widget's connection settings (city, Claude, OBS, Discord, games) live in hidden blocks; the inspector borrows them. */
function svcBodyFor(type) {
  for (const d of document.querySelectorAll("#svcHolder details.svc")) {
    if (d.dataset.widgets.split(" ").includes(type)) {
      const body = d._body || (d._body = d.querySelector(".svc-body"));
      body._home = d;
      return { body, title: d.querySelector("summary span").textContent };
    }
  }
  return null;
}
function svcReturn() {
  document.querySelectorAll("#edInspector .svc-body").forEach((b) => b._home && b._home.appendChild(b));
}

function edInspector() {
  const box = $("edInspector");
  svcReturn();
  const w = curPage().widgets.find((x) => x.id === ed.selected);
  if (!w) {
    box.classList.remove("open");
    box.innerHTML = `<p class="muted">Taşımak için sürükle: boş bir yere ya da başka bir widget'ın üstüne bırak (yer değiştirirler). Boyutu sağ kenardan, alt kenardan ya da köşeden çek. Bir widget'a tıklayınca ayarları burada, tablet ekranının altında açılır. Sağdaki listeden bir widget'ı tablet ekranına sürükleyebilirsin.</p>`;
    ed.inspected = null;
    return;
  }
  const [mw, mh] = ed.min[w.type] || [1, 1];
  const opt = w.opt || {};
  let extra = "";
  if (w.type === "shortcut") {
    const opts = (typeof shortcuts !== "undefined" ? shortcuts : [])
      .map((s) => `<option value="${esc(s.id)}" ${s.id === opt.shortcut ? "selected" : ""}>${esc(s.label)}</option>`).join("");
    extra = `<label>Hangi kısayol?<select id="edShortcut"><option value="">— seç —</option>${opts}</select></label>`;
  }
  if (w.type === "football" || w.type === "basketball") {
    extra = `<label>Lig<select id="edLeague"><option value="">— lig seç —</option></select></label>
      <label>Takım<select id="edTeam" disabled><option value="">önce lig seç</option></select></label>
      ${w.type === "football" ? optField(w, { key: "cups", label: "Avrupa maçları da (Şampiyonlar, Avrupa, Konferans Ligi)", type: "check", def: true }) : ""}
      <small class="muted">Takımın maçı başlayınca skor tablette kendiliğinden görünür, maç yokken sıradaki maç yazar. Skorlar ESPN'den gelir; maç sırasında 30 saniyede bir yenilenir.</small>`;
  }
  if (w.type === "quote") extra = quoteField(w);
  if (w.type === "f1") {
    extra = `<small class="muted">Ayar gerekmez. Yarış haftası seansların saatleri (sıradakine geri sayım), seans sırasında canlı sıralama, yarıştan sonra podyum görünür. Veriler ESPN'den gelir.</small>`;
  }
  for (const o of WOPTS[w.type] || []) extra += optField(w, o);
  let look = "";
  if (!NO_CARD.has(w.type)) {
    // a colour the widget (in this design) does not use is shown faded and cannot be picked
    const ls = lookSupport(w);
    look = `<div class="fld ${ls.bg ? "" : "off"}"><span>Arka plan</span>${colorRow("bg", opt.bg || "", CARD_COLORS, true)}</div>
      <div class="fld ${ls.fg ? "" : "off"}"><span>Yazı rengi</span>${colorRow("fg", opt.fg || "", TEXT_COLORS, false)}</div>
      ${ls.why ? `<small class="muted">${esc(ls.why)}</small>` : ""}`;
  }
  // under the tablet screen, side by side: the widget, its settings, its look
  box.classList.add("open");
  box.innerHTML = `<div class="insp-col insp-head">
      <h3>${wIcon(w.type, 20)} ${esc(WTYPES[w.type]?.name || w.type)}</h3>
      <p class="muted">Boyut: ${w.w}×${w.h} hücre · en küçük ${mw}×${mh}</p>
      <button class="btn danger" id="edDelete">Widget'ı Kaldır</button>
    </div>
    ${extra ? `<div class="insp-col insp-opts"><h4>Ayarlar</h4><div class="insp-grid">${extra}</div></div>` : ""}
    ${look ? `<div class="insp-col"><h4>Görünüm</h4>${look}</div>` : ""}`;
  const svc = svcBodyFor(w.type);
  if (svc) {
    const col = document.createElement("div");
    col.className = "insp-col insp-svc";
    col.innerHTML = `<h4>${esc(svc.title)}</h4>`;
    col.appendChild(svc.body);
    box.insertBefore(col, box.children[1] || null);
  }
  if (ed.inspected !== w.id) {
    ed.inspected = w.id;
    requestAnimationFrame(() => box.scrollIntoView({ block: "nearest", behavior: "smooth" }));
  }

  const set = (key, value) => {
    const o = { ...(w.opt || {}) };
    if (value === "" || value === undefined) delete o[key]; else o[key] = value;
    w.opt = o;
    edSave();
    const old = $("edCanvas").querySelector(`.wd[data-id="${w.id}"]`);
    if (old) old.replaceWith(widgetEl(w));
  };
  box.querySelectorAll('input[type="range"][data-opt]').forEach((el) => {
    const o = (WOPTS[w.type] || []).find((x) => x.key === el.dataset.opt), out = box.querySelector(`[data-rv="${el.dataset.opt}"]`);
    el.oninput = () => { if (o && out) out.textContent = o.fmt(+el.value); };
  });
  box.querySelectorAll("[data-opt]").forEach((el) => {
    el.onchange = () => set(el.dataset.opt, el.dataset.kind === "check" ? (el.checked ? "1" : "0") : el.value);
  });
  box.querySelectorAll("[data-pick]").forEach((el) => {
    el.onclick = async () => {
      el.disabled = true;
      try {
        const cur = (w.opt || {})[el.dataset.for] || "";
        const path = await pickPath(el.dataset.pick, cur);
        if (path) { set(el.dataset.for, path); edInspector(); }
      } catch { toast("Klasörler okunamadı"); }
      el.disabled = false;
    };
  });
  box.querySelectorAll("[data-seg]").forEach((el) => {
    el.onclick = () => { set(el.dataset.seg, el.dataset.val); edInspector(); };
  });
  box.querySelectorAll("button[data-color]").forEach((el) => {
    el.onclick = () => { set(el.dataset.color, el.dataset.val); edInspector(); };
  });
  box.querySelectorAll("input[data-color]").forEach((el) => {
    el.onchange = () => { set(el.dataset.color, el.value.toUpperCase()); edInspector(); };
  });
  $("edDelete").onclick = () => {
    curPage().widgets = curPage().widgets.filter((x) => x.id !== w.id);
    ed.selected = null;
    edSave();
    edDraw();
  };
  if (w.type === "market") {
    const cur = () => String((w.opt || {}).assets || "").split(",").map((x) => x.trim()).filter(Boolean);
    const add = $("edAssetAdd");
    if (add) add.onclick = () => { const v = $("edAssetPick").value; if (!v) return; set("assets", [...cur(), v].join(",")); edInspector(); };
    box.querySelectorAll("[data-asset-del]").forEach((b) => (b.onclick = () => { const l = cur(); l.splice(+b.dataset.assetDel, 1); set("assets", l.join(",")); edInspector(); }));
    if (!assetCatalog.length) loadAssetCatalog().then(() => { if (assetCatalog.length) edInspector(); });
  }
  if (w.type === "football" || w.type === "basketball") footballPickers(w, set);
  if (w.type === "quote") quoteRows(w, set);
  const sel = $("edShortcut");
  if (sel) sel.onchange = () => { set("shortcut", sel.value); edDraw(); };
}

// ------------------------------------------------------------------ quotes: one row per quote, Enter adds the next

/** The widget's quotes as [words, author] pairs; older settings kept one quote in "text" and "author". */
function quoteList(w) {
  const o = w.opt || {};
  try { const l = JSON.parse(o.quotes || "[]"); if (Array.isArray(l) && l.length) return l; } catch { }
  return o.text ? [[o.text, o.author || ""]] : [];
}

function quoteRow(q) {
  return `<div class="qrow"><textarea class="q-text" rows="1" maxlength="500" placeholder="Söz">${esc(q[0] || "")}</textarea>`
    + `<input class="q-author" type="text" maxlength="80" placeholder="Söyleyen" value="${esc(q[1] || "")}">`
    + `<button type="button" class="btn q-del" title="Bu sözü sil">${iconSvg("close", 16)}</button></div>`;
}

function quoteField(w) {
  const list = quoteList(w);
  return `<div class="fld quotes"><span>Sözler</span><div id="edQuotes">${(list.length ? list : [["", ""]]).map(quoteRow).join("")}</div>
    <small class="muted">Enter: altına yeni söz satırı açar. Birden çok söz varsa her saat sıradaki çıkar, dokununca değişir. Hepsini boş bırakırsan ünlü sözler gösterilir.</small></div>`;
}

function quoteRows(w, set) {
  const box = $("edQuotes");
  const save = () => {
    const list = [...box.querySelectorAll(".qrow")].map((r) => [r.querySelector(".q-text").value.trim(), r.querySelector(".q-author").value.trim()]).filter((q) => q[0]);
    const o = { ...(w.opt || {}) };
    delete o.text; delete o.author; // moved into "quotes"
    w.opt = o;
    set("quotes", list.length ? JSON.stringify(list) : "");
  };
  const grow = (t) => { t.style.height = "auto"; t.style.height = t.scrollHeight + "px"; };
  const wire = (row) => {
    const t = row.querySelector(".q-text"), a = row.querySelector(".q-author");
    grow(t);
    t.oninput = () => grow(t);
    t.onchange = a.onchange = save;
    const onKey = (e) => {
      if (e.key === "Enter" && !e.shiftKey) {
        e.preventDefault();
        row.insertAdjacentHTML("afterend", quoteRow(["", ""]));
        const next = row.nextElementSibling;
        wire(next);
        next.querySelector(".q-text").focus();
        save();
      } else if (e.key === "Backspace" && e.target === t && !t.value && !a.value && box.children.length > 1) {
        e.preventDefault();
        const prev = row.previousElementSibling || row.nextElementSibling;
        row.remove();
        prev.querySelector(".q-text").focus();
        save();
      }
    };
    t.onkeydown = a.onkeydown = onKey;
    row.querySelector(".q-del").onclick = () => {
      if (box.children.length > 1) row.remove(); else { t.value = ""; a.value = ""; grow(t); }
      save();
    };
  };
  box.querySelectorAll(".qrow").forEach(wire);
}

function edPalette() {
  const box = $("edPalette");
  box.innerHTML = "";
  for (const group of WGROUPS) {
    const h = document.createElement("div");
    h.className = "pal-group";
    h.textContent = group;
    box.appendChild(h);
    for (const [type, t] of Object.entries(WTYPES)) {
      if (t.group !== group) continue;
      const b = document.createElement("button");
      b.className = "btn pal";
      b.innerHTML = `${wIcon(type, 20)}<span>${esc(t.name)}</span>`;
      b.title = "Tıkla: ilk boş yere ekle · Sürükle: istediğin hücreye bırak";
      b.addEventListener("pointerdown", (e) => startPaletteDrag(e, type, () => {
        const spot = freeSpot(type);
        if (!spot) { toast("Bu sayfada yer kalmadı. Bir widget'ı küçült ya da yeni sayfa aç."); return; }
        addWidget(type, spot);
      }));
      box.appendChild(b);
    }
  }
}

/** Some settings appear only for widgets that are on a page. */
function syncInfoCards() {
  const used = new Set(ed.pages.flatMap((p) => p.widgets.map((w) => w.type)));
  document.querySelectorAll("[data-widgets]:not(.svc)").forEach((el) => {
    el.hidden = !el.dataset.widgets.split(" ").some((t) => used.has(t));
  });
}

// ------------------------------------------------------------------ one layout for all devices, or one per device

function edDevices(list) {
  const sel = $("edDevice");
  const keep = ed.device || "";
  sel.innerHTML = `<option value="">Tüm cihazlar (ortak düzen)</option>` +
    list.map((d) => `<option value="${esc(d.id)}">${esc(d.name)}${d.own ? " · kendi düzeni" : ""}</option>`).join("");
  sel.value = list.some((d) => d.id === keep) ? keep : "";
  ed.device = sel.value;
  const own = $("edOwn"), note = $("edDeviceNote");
  own.hidden = !ed.device;
  if (ed.device) {
    own.innerHTML = ed.own ? `${typeof iconSvg === "function" ? iconSvg("link", 16) : ""} Ortak Düzene Dön` : `${typeof iconSvg === "function" ? iconSvg("devices", 16) : ""} Bu Cihaza Özel Düzen`;
    note.hidden = false;
    note.textContent = ed.own
      ? "Bu cihazın kendi düzenini düzenliyorsun; diğer cihazlar etkilenmez."
      : "Bu cihaz ortak düzeni kullanıyor. Büyük bir tablete daha çok, telefona daha az widget koymak için ona özel bir düzen aç.";
  } else note.hidden = true;
}
// ------------------------------------------------------------------ sideways and upright

/** The Yatay / Dikey switch, the canvas shape and the note about the upright layout. */
function edOrientBar() {
  const portrait = ed.orient === "portrait";
  $("edOrient").querySelectorAll("button").forEach((b) => b.classList.toggle("on", b.dataset.o === (portrait ? "portrait" : "landscape")));
  $("edCanvas").classList.toggle("portrait", portrait);
  $("layout").classList.toggle("is-portrait", portrait);
  $("edPortraitBar").hidden = !portrait;
  if (!portrait) return;
  $("edPortraitNote").textContent = ed.portraitOn
    ? "Dikey düzen açık: tablet dikey tutulunca bu sayfaları gösterir, yatay tutulunca yatay düzeni."
    : "Dikey düzen kapalı, tablet hep yatay kalır. Bu önizleme yatay düzenden hazırlandı; açınca ya da bir değişiklik yapınca dikey kullanım açılır.";
  $("edPortraitOn").innerHTML = (ed.portraitOn ? iconSvg("mobile_lock_landscape", 16) + " Dikey Kullanımı Kapat" : iconSvg("screen_rotation_alt", 16) + " Dikey Kullanımı Aç");
  $("edPortraitOn").classList.toggle("accent", !ed.portraitOn);
}
$("edOrient").querySelectorAll("button").forEach((b) => (b.onclick = async () => {
  if (ed.orient === b.dataset.o) return;
  ed.orient = b.dataset.o;
  ed.page = 0;
  ed.selected = null;
  await edLoad();
}));
$("edPortraitOn").onclick = async () => {
  const q = ed.device && ed.own ? "device=" + encodeURIComponent(ed.device) + "&" : "";
  if (ed.portraitOn && !(await uiConfirm("Dikey kullanım kapatılsın mı?", "Dikey sayfalar silinir; tablet yeniden hep yatay kalır.", { ok: "Kapat", danger: true, icon: "mobile_lock_landscape" }))) return;
  await api(`/api/pages/portrait?${q}on=${ed.portraitOn ? "false" : "true"}`, { method: "POST" });
  ed.page = 0;
  ed.selected = null;
  await edLoad();
  toast(ed.portraitOn ? "Dikey kullanım açıldı; tablet döndürülünce dikey sayfalar gelir" : "Tablet yeniden hep yatay");
};

$("edDevice").onchange = async () => {
  ed.device = $("edDevice").value;
  ed.page = 0;
  ed.selected = null;
  await edLoad();
};
$("edOwn").onclick = async () => {
  if (!ed.device) return;
  if (ed.own && !(await uiConfirm("Ortak düzene dönülsün mü?", "Bu cihaza özel sayfalar silinir, cihaz yeniden ortak düzeni gösterir.", { ok: "Ortak Düzene Dön", danger: true }))) return;
  await api(`/api/pages/own?device=${encodeURIComponent(ed.device)}&on=${ed.own ? "false" : "true"}`, { method: "POST" });
  ed.page = 0;
  ed.selected = null;
  await edLoad();
  toast(ed.own ? "Bu cihaza özel düzen açıldı; ortak düzenden kopyalandı" : "Cihaz ortak düzene döndü");
};

// ------------------------------------------------------------------ page and grid buttons

$("edAddPage").onclick = () => {
  if (ed.pages.length >= 12) { toast("En fazla 12 sayfa"); return; }
  ed.pages.push({ id: newId(), name: "Sayfa " + (ed.pages.length + 1), widgets: [] });
  ed.page = ed.pages.length - 1;
  ed.selected = null;
  edSave();
  edDraw();
};
$("edDelPage").onclick = async () => {
  if (ed.pages.length <= 1) { toast("En az bir sayfa kalmalı"); return; }
  if (!(await uiConfirm(`"${curPage().name}" sayfası silinsin mi?`, "Üzerindeki widget'lar da silinir.", { ok: "Sil", danger: true }))) return;
  ed.pages.splice(ed.page, 1);
  ed.page = Math.max(0, ed.page - 1);
  ed.selected = null;
  edSave();
  edDraw();
};
function togglePageEdit(force) {
  const box = $("edPageEdit");
  box.hidden = force === undefined ? !box.hidden : !force;
  if (!box.hidden) { drawPageEdit(); $("edPageName").focus(); $("edPageName").select(); }
}
function drawPageEdit() {
  if (document.activeElement !== $("edPageName")) $("edPageName").value = curPage().name;
  iconPicker($("edIconPick"), curPage().icon, (name) => {
    curPage().icon = name;
    edSave();
    edDraw();
  }, "Yok");
}
$("edPageName").oninput = () => {
  const v = $("edPageName").value.trim();
  if (!v) return;
  curPage().name = v.slice(0, 24);
  edSave();
  // only the tabs: the name field keeps its focus
  const tab = $("edTabs").children[ed.page];
  if (tab) tab.innerHTML = (curPage().icon ? iconSvg(curPage().icon, 18) : "") + esc(curPage().name);
};
$("edPageName").onkeydown = (e) => { if (e.key === "Enter" || e.key === "Escape") togglePageEdit(false); };
$("edPageDone").onclick = () => togglePageEdit(false);
$("edLeft").onclick = () => edMovePage(-1);
$("edRight").onclick = () => edMovePage(1);
function edMovePage(d) {
  const j = ed.page + d;
  if (j < 0 || j >= ed.pages.length) return;
  [ed.pages[ed.page], ed.pages[j]] = [ed.pages[j], ed.pages[ed.page]];
  ed.page = j;
  edSave();
  edDraw();
}
function edResizeGrid() {
  const cols = Number($("edCols").value), rows = Number($("edRows").value);
  // a smaller grid must still hold every widget
  const tooBig = ed.pages.some((p) => p.widgets.some((w) => w.x + w.w > cols || w.y + w.h > rows));
  if (tooBig) {
    toast("Bazı widget'lar yeni ızgaraya sığmıyor. Önce onları küçült ya da taşı.");
    $("edCols").value = ed.grid.cols;
    $("edRows").value = ed.grid.rows;
    return;
  }
  ed.grid = { cols, rows };
  edSave();
  edDraw();
}
$("edCols").onchange = edResizeGrid;
$("edRows").onchange = edResizeGrid;
$("edReset").onclick = async () => {
  const portrait = ed.orient === "portrait";
  if (!(await uiConfirm(portrait ? "Dikey düzen yeniden hazırlansın mı?" : "Varsayılan düzene dönülsün mü?",
    portrait ? "Dikey sayfalar yatay düzenden yeniden oluşturulur." : "Bu düzendeki bütün sayfalar ilk hâline döner.",
    { ok: portrait ? "Yeniden Hazırla" : "Varsayılana Dön", danger: true, icon: "restart_alt" }))) return;
  await api("/api/pages/reset" + edDevQuery(), { method: "POST" });
  ed.page = 0;
  ed.selected = null;
  await edLoad();
  toast("Varsayılan düzen yüklendi");
};
document.addEventListener("keydown", (e) => {
  if ((e.key === "Delete" || e.key === "Backspace") && ed.selected && !/INPUT|SELECT|TEXTAREA/.test(document.activeElement.tagName)) {
    $("edDelete")?.click();
  }
});

edPalette();
edLoad().catch(() => toast("Yerleşim yüklenemedi"));
iconsReady.then(() => { edPalette(); if (ed.pages.length) edDraw(); });

// ------------------------------------------------------------------ football: league → team pickers

const fbLeagues = {};
const fbTeams = {};

async function footballPickers(w, set) {
  const lg = $("edLeague"), tm = $("edTeam");
  if (!lg) return;
  const opt = w.opt || {};
  const sport = w.type === "basketball" ? "basketball" : "soccer";
  try { fbLeagues[sport] = fbLeagues[sport] || (await api("/api/football/leagues?sport=" + sport)); } catch { fbLeagues[sport] = []; }
  lg.innerHTML = `<option value="">— lig seç —</option>` + fbLeagues[sport].map((l) =>
    `<option value="${esc(l.id)}" ${l.id === opt.league ? "selected" : ""}>${esc(l.name)}</option>`).join("");
  const fillTeams = async (league) => {
    tm.disabled = true;
    if (!league) { tm.innerHTML = `<option value="">önce lig seç</option>`; return; }
    tm.innerHTML = `<option value="">yükleniyor…</option>`;
    try { fbTeams[league] = fbTeams[league] || (await api("/api/football/teams?league=" + encodeURIComponent(league))); }
    catch { fbTeams[league] = null; }
    const list = fbTeams[league] || [];
    if (!list.length) { tm.innerHTML = `<option value="">takımlar alınamadı (internet?)</option>`; return; }
    const cur = (w.opt || {}).team;
    tm.innerHTML = `<option value="">— takım seç —</option>` + list.map((t) =>
      `<option value="${esc(t.id)}" ${t.id === cur ? "selected" : ""}>${esc(t.name)}</option>`).join("");
    tm.disabled = false;
  };
  await fillTeams(opt.league);
  lg.onchange = async () => {
    const o = { ...(w.opt || {}) };
    if (lg.value) o.league = lg.value; else delete o.league;
    delete o.team; delete o.teamName;
    w.opt = o;
    edSave();
    await fillTeams(lg.value);
  };
  tm.onchange = () => {
    const t = (fbTeams[lg.value] || []).find((x) => x.id === tm.value);
    const o = { ...(w.opt || {}) };
    if (t) { o.team = t.id; o.teamName = t.short || t.name; } else { delete o.team; delete o.teamName; }
    w.opt = o;
    edSave();
    const old = $("edCanvas").querySelector(`.wd[data-id="${w.id}"]`);
    if (old) old.replaceWith(widgetEl(w));
  };
}


/**
 * The folder browser for the photo frame, in the page's own style: the usual places and drives first, then folders
 * one level at a time. kind "folder" picks the open folder; kind "image" picks a photo in it (with small previews).
 * Resolves to the chosen path, or "" when cancelled.
 */
function pickPath(kind, start) {
  const dlg = $("fsDialog"), image = kind === "image";
  $("fsTitle").textContent = image ? "Fotoğraf Seç" : "Klasör Seç";
  $("fsIcon").innerHTML = iconSvg(image ? "image" : "folder_open", 22);
  $("fsClose").innerHTML = iconSvg("close", 18);
  $("fsUp").innerHTML = iconSvg("arrow_upward", 18);
  $("fsOk").hidden = image;
  let cur = "";
  return new Promise((resolve) => {
    const done = (v) => { dlg.close(); resolve(v); };
    const open = async (path) => {
      $("fsList").innerHTML = `<p class="muted fs-empty">Yükleniyor…</p>`;
      let r;
      try { r = await api("/api/fs?path=" + encodeURIComponent(path || "") + (image ? "&images=true" : "")); }
      catch { $("fsList").innerHTML = `<p class="muted fs-empty">Bu klasör açılamadı.</p>`; return; }
      cur = r.path;
      $("fsPath").textContent = r.path || "Bu Bilgisayar";
      $("fsUp").disabled = !r.path;
      $("fsOk").disabled = !r.path;
      $("fsInfo").textContent = r.path ? (r.pictures ? `${r.pictures} fotoğraf` : "Bu klasörde fotoğraf yok") : "Bir yer seç";
      const rows = r.dirs.map((d) => `<button type="button" class="fs-row" data-dir="${esc(d.path)}">${iconSvg(r.path ? "folder" : "hard_drive", 20)}<span>${esc(d.name)}</span></button>`);
      const pics = (r.files || []).map((f) => `<button type="button" class="fs-pic" data-file="${esc(f.path)}" title="${esc(f.name)}"><img loading="lazy" alt="" src="/api/thumb?path=${encodeURIComponent(f.path)}"><span>${esc(f.name)}</span></button>`);
      $("fsList").innerHTML = rows.join("") + (pics.length ? `<div class="fs-pics">${pics.join("")}</div>` : "")
        || `<p class="muted fs-empty">Alt klasör yok.</p>`;
      $("fsList").querySelectorAll("[data-dir]").forEach((b) => (b.onclick = () => open(b.dataset.dir)));
      $("fsList").querySelectorAll("[data-file]").forEach((b) => (b.onclick = () => done(b.dataset.file)));
      $("fsUp").onclick = () => open(r.parent === r.path ? "" : r.parent);
    };
    $("fsOk").onclick = () => done(cur);
    $("fsCancel").onclick = $("fsClose").onclick = () => done("");
    dlg.oncancel = (e) => { e.preventDefault(); done(""); };
    dlg.showModal();
    // start where the current choice is (its folder for a photo), else at the usual places
    open(start ? (image ? start.replace(/[\\/][^\\/]*$/, "") : start) : "");
  });
}
