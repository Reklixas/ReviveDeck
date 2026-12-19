# Revive Deck — Claude Code için proje notları

Revive Deck: eski Android (4.x) tabletleri bir Windows PC'nin kontrol paneline çeviren uygulama.
GitHub: Reklixas/ReviveDeck (açık/public depo — kullanıcının kararı). Commit mesajlarına Claude oturum linki (Claude-Session) ekleme.

## Konuşma ve onay
- Kullanıcıyla her zaman Türkçe konuş. Kodda yorumlar, dosya/klasör adları ve CHANGELOG İngilizce.
- Mantıklı ve zararsız kararlarda soru sorma, en kullanışlı ve kararlı yolu seç.
- Bir özellik kasma, donma, gecikme yapacaksa ya da uygulama boyutunu ciddi büyütecekse BAŞLAMADAN ÖNCE uyar ve öneri ver.

## Yapı
- agent/ReviveDeck.Agent: C# .NET 10 WinForms tepsi uygulaması + ASP.NET Core Kestrel.
  - 47800: yerel ayar sayfası (wwwroot: index.html, app.js, settings.js, editor.js, app.css — exe'ye gömülü)
  - 47801: tablet bağlantısı (HTTPS + WebSocket), DeckHub.cs mesajları işler.
  - Config.cs: DeckSettings (%AppData%\ReviveDeck\config.json). Pages.cs: widget türleri ve en küçük boyutları.
  - Info.cs / DeckHub.InfoBytes: tablete giden bilgi mesajları ({t:"<tür>", ...}); BroadcastInfo("<tür>").
  - WebServer.cs: /api/... uç noktaları (POST/PUT için X-RD başlığı gerekli).
- android/app/src/main/java/app/revivedeck: Java, minSdk 16, test tableti Android 4.4.2 (API 19).
  - MainActivity.java: mesaj yönlendirme; yeni bilgi türlerini yeniden oynatma listesine ekle.
  - Widgets.java create(), MoreWidgets.java: widget sınıfları. Ui.java: tema, renkler, yardımcılar.
  - Tüm görünümler elle çizilir (Canvas). Ağır kütüphane yok.
- Editör: editor.js WTYPES (ad, ikon, grup, varsayılan boyut) ve WOPTS (widget ayarları).

## Bilinen tuzaklar
- Paint, son setColor'ın alfasını tutar: setShader'dan önce p.setColor(0xFFFFFFFF).
- Yuvarlak kırpma için Ui.soft(view) + clipPath.
- Tabletin kendi arayüzündeki değişiklik, onu içeren APK yüklenince görünür.
- İkonlar: web'de icons.json.gz'de olmayan ad boş çıkar; kullanmadan önce kontrol et.

## Tasarım kuralları
- Simetri, eşit boyutlar, Başlıklarda Her Kelime Büyük (Title Case), tema renklerine uyum.
- Açık ve koyu modda okunabilirlik (Ui.deep ile koyulaştırma).

## Sürüm ve derleme
- Her değişiklikte VERSION'ı artır (tablet ancak yeni numarada güncelleme önerir) ve CHANGELOG.md'ye İngilizce not ekle.
- Derleme: Revive Deck'i tepsiden kapat → build-agent.bat → build-apk.bat → yeni exe'yi aç.
- .bat dosyaları, imza anahtarı, sertifikalar ve config GitHub'a yüklenmez.
- PhoneBox'tan kod alınmaz; tüm kod bize ait olmalı.

## Özellik promptları
- Yapılacak özelliklerin promptları docs/feature-prompts.md dosyasında (1-13). Kullanıcı "X numaralı özelliği yap" derse oradaki promptu uygula.
