# Revive Deck — Claude Code Özellik Promptları

Dec 15, 2026 · @ilker

## Nasıl Kullanılır

Her özellik için Claude Code'a tek başına verilebilecek bir prompt var; sırayla, her biri ayrı bir sürüm olarak (0.9.20, 0.9.21 …) verilmesi önerilir. Promptlar projeyi bilmeyen bir Claude Code oturumuna göre yazıldı; ortak kurallar aşağıdaki **CLAUDE.md** dosyasında.

1. Aşağıdaki metni `D:\Claude\Projects\ReviveDeck\CLAUDE.md` olarak kaydet. Claude Code bu dosyayı her oturumda kendiliğinden okur.
2. Claude Code'u `D:\Claude\Projects\ReviveDeck` klasöründe aç.
3. Bir özelliğin promptunu kopyalayıp yapıştır. Claude Code önce bir plan sunar, onayladıktan sonra yazar, derler ve sürümü artırır.
4. Bitince tableti güncelle, dene, sonra sıradaki prompta geç.

Promptlardaki ekleri dilediğin gibi çıkarabilir ya da değiştirebilirsin; her prompt bölümleri bağımsız kalacak şekilde yazıldı.

### CLAUDE.md (Ortak Bağlam)

```markdown
# Revive Deck — Claude Code için proje notları

Revive Deck: eski Android (4.x) tabletleri bir Windows PC'nin kontrol paneline çeviren uygulama.
GitHub: Reklixas/ReviveDeck (GİZLİ depo — asla public yapma).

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
```

## 1. Masa Başında Olma Algılama

PC kilitlenince ya da boşta kalınca tablet kademeli kararır, dönünce bir özetle uyanır.

```text
Revive Deck'e "Masa Başında Olma Algılama" özelliğini ekle. Önce kodu incele ve bana kısa bir plan sun, onaylayınca başla.

Amaç: Kullanıcı masadan kalkınca tablet boşuna yanmasın, dönünce kaçırdıklarını görsün.

1) Algılama (agent)
- PC'nin durumunu izle: kilitli (SystemEvents.SessionSwitch), uyku/uyanma (PowerModeChanged) ve boşta kalma süresi (GetLastInputInfo; ScreenTime.cs bunu zaten kullanıyor, oradan yararlan).
- Durumlar: "present" (masada), "idle" (boşta), "locked" (kilitli/uyuyor). Tablete {t:"presence", state, since} mesajı gönder, bağlanınca da gönder.

2) Kademeli karartma (tablet)
- idle olduktan X dakika sonra ekranı kıs, Y dakika sonra ya da kilitlenince "Gece Saati" ekranına geç: siyah zemin, büyük saat, tarih, istenirse sıcaklık. OLED/LCD yanmasın diye saat birkaç dakikada bir birkaç piksel kaysın.
- "present" olunca hemen normal parlaklığa ve panele dön. Tablete dokunmak da paneli geri getirsin.

3) İstisnalar
- Tam ekran bir uygulama ön plandaysa (film, oyun) idle sayma. Ayarlarda kapatılabilsin.

4) Hoş geldin özeti
- Kullanıcı yokken olanları biriktir: tamamlanan Claude/Codex oturumları, OBS kaydının bitmesi, Discord'da adının geçtiği mesaj sayısı (varsa), indirme klasörüne düşen dosyalar (Downloads klasörü izleme).
- "present"e dönünce tablette birkaç saniyelik, temaya uygun bir özet kartı göster ("Sen yokken: ..."). Hiçbir şey olmadıysa gösterme. Dokununca kapansın.

5) Ayarlar (Ayarlar > Görünüm ya da yeni bir "Masa Başı" bölümü)
- Aç/kapat, kısma süresi (varsayılan 2 dk), gece saati süresi (varsayılan 5 dk), kısık parlaklık yüzdesi, tam ekran istisnası, hoş geldin özeti aç/kapat.

Kısıtlar
- Android 4.4 tablette akıcı kalsın; gece saati ekranı saniyede bir kez çizilsin.
- Mevcut gece kısma ayarı (NightDim) ile çakışmasın; ikisi birlikte açıksa daha karanlık olan geçerli olsun.

Bitince: VERSION'ı artır, CHANGELOG'a İngilizce not yaz, build-agent.bat ve build-apk.bat ile derle, hataları düzelt ve bana neyi nasıl deneyeceğimi Türkçe anlat.
```

## 2. Akıllı Eşleştirme

Kod yazmadan eşleştirme: tablet PC'yi ağda kendisi bulur; yedek olarak QR ve 6 haneli kod kalır.

```text
Revive Deck'e "Akıllı Eşleştirme" özelliğini ekle. Önce mevcut eşleştirmeyi (Security.cs Pairing, tablet tarafındaki eşleştirme ekranı, docs/PROTOCOL.md) incele ve bana kısa bir plan sun, onaylayınca başla.

Amaç: Yeni bir tableti eşleştirmek kod yazmadan, birkaç dokunuşla olsun. Mevcut 6 haneli kod yedek olarak kalsın.

1) Ağda otomatik bulma
- PC, yerel ağda kendini duyursun (UDP yayın ya da mDNS; Android 4.4'te çalışacak en basit ve güvenilir yolu seç). Duyuruda: PC adı, port, sertifika parmak izinin kısa hâli.
- Tabletin eşleştirme ekranında bulunan PC'ler liste olarak çıksın; birine dokununca PC'de "Bu tableti eşleştir? [İzin Ver] [Reddet]" onayı çıksın (tepsi bildirimi + ayar sayfası açıksa sayfada temalı pencere). Onaylanınca eşleşme tamamlansın.
- Güvenlik: Onay PC'de verilmeden hiçbir şey eşleşmesin; parmak izi tablette de gösterilsin.

2) QR ile eşleştirme
- Ayarlar > Cihazlar > "+ Cihaz Eşleştir" penceresinde 6 haneli kodun yanında bir QR göster (QR'ı harici kütüphane olmadan ya da çok küçük bir kütüphaneyle üret; boyutu kontrol et). QR'ın içinde: adres, port, kod, parmak izi.
- Tablette kamera varsa "QR Okut" düğmesi; kamera yoksa düğme görünmesin. Kamera çözümü Android 4.4'te çalışmalı ve APK'yı ciddi büyütmemeli; büyütecekse önce beni uyar.

3) Yeni Tablet Sihirbazı (ayar sayfası)
- Adım adım: (a) tableti USB ile bağla, (b) APK'yı yükle (install-apk.bat'ın yaptığını sayfadan başlat; adb yoksa nasıl kurulacağını anlat), (c) eşleştir, (d) bu tablete ortak düzen mi, kendine özel düzen mi.

4) Cihaz kartları (Ayarlar > Cihazlar)
- Her eşleşmiş tablet için kart: ad, model, Android sürümü, uygulama sürümü, pil yüzdesi ve şarjda mı, Wi-Fi sinyal gücü, son görülme. Tablet bunları bağlanınca ve birkaç dakikada bir göndersin.
- Kartta: adı değiştir, kendi düzeni aç/kapat, eşleşmeyi kaldır.

Kısıtlar: Mevcut eşleşmiş cihazlar bozulmasın. Duyuru trafiği çok hafif olsun (birkaç saniyede bir, sadece eşleştirme ekranı açıkken dinlensin).

Bitince: VERSION'ı artır, CHANGELOG'a İngilizce not yaz, derle, hataları düzelt ve bana neyi nasıl deneyeceğimi Türkçe anlat.
```

## 3. Bağlantı Kalitesi

İnternet gecikmesi, açık oyunun sunucusuna ping, kopmalar ve tabletin kendi Wi-Fi sinyali tek widget'ta.

```text
Revive Deck'e "Bağlantı Kalitesi" widget'ını ekle. Önce kodu incele (performans widget'ı, Running.cs, StoreGames/OtherGames) ve bana kısa bir plan sun, onaylayınca başla.

Amaç: Oyuncunun "neden takılıyor?" sorusuna tek bakışta cevap vermek.

1) Ölçümler (agent, saniyede bir değil 2-5 saniyede bir)
- İnternet gecikmesi: ayarlanabilir bir hedefe ICMP ping (varsayılan 1.1.1.1; ayarlardan 8.8.8.8 ya da özel adres).
- Oyun sunucusu pingi: Bir oyun açıkken (oyun listesindeki exe'lerden biri çalışıyorsa) o sürecin kurduğu uzak UDP/TCP bağlantılarını bul (GetExtendedTcpTable/UdpTable ya da eşdeğeri), en çok trafik olan uzak adrese ping at. Bulunamazsa sadece internet pingi göster. Ping yanıt vermeyen sunucularda bunu dürüstçe göster ("Sunucu ping'e kapalı").
- Paket kaybı (son 50 ölçümde yüzde) ve dalgalanma (jitter, ms).
- Tabletin kendi Wi-Fi sinyali: tablet WifiManager'dan RSSI'yi (dBm) ve bağlantı hızını göndersin.

2) Widget (tablet)
- Büyük rakamla anlık ping, altında son 1 saatin küçük çizgi grafiği; kayıp ve jitter küçük satırlar.
- Renk: 60 ms altı yeşil, 60-120 sarı, üstü kırmızı (eşikler ayarlanabilir). Kopma (zaman aşımı) olursa kart kırmızı yanıp sönsün.
- Oyun açıkken başlıkta oyunun adı ve sunucu pingi; değilse "İnternet".
- Küçük bir satırda tabletin Wi-Fi'si: sinyal çubuğu + dBm.
- Boyutlar: 2×1 (sadece rakam + renk), 2×2 ve üstü (grafikli). Tek sütun 1×1'de sadece rakam.

3) Performans widget'ına küçük entegrasyon
- Ayarlardan açılırsa performans widget'ında ağ satırının yanında ping de görünsün.

4) Editör
- WTYPES'a "Bağlantı Kalitesi" (grup: Bilgisayar), WOPTS: hedef adres, eşikler, oyun pingi açık/kapalı.

Kısıtlar: Ping'ler ayrı bir arka plan görevinde, kartı gösteren tablet yoksa ölçüm yapılmasın. Yönetici izni isteyen bir yöntem kullanma.

Bitince: VERSION'ı artır, CHANGELOG'a İngilizce not yaz, derle, hataları düzelt ve bana neyi nasıl deneyeceğimi Türkçe anlat.
```

## 4. Gelişmiş Müzik Kontrolü

Şarkıda konum değiştirme, tekrar ve karışık çalma, isteğe bağlı senkron sözler, uyku zamanlayıcı ve hangi uygulamanın kontrol edileceğini seçme.

```text
Revive Deck'in müzik widget'ını geliştir. Önce Media.cs ve tablet tarafındaki MediaWidget.java'yı incele ve bana kısa bir plan sun, onaylayınca başla.

1) Şarkıda konum değiştirme (seek)
- Windows medya oturumundan (GlobalSystemMediaTransportControls) konum ve süreyi al. Saniyede bir tablete gönderme: tablet başlangıç konumu + zaman damgasından kendisi saysın; sadece duraklat/oynat/atla/konum değişince güncelleme gelsin.
- Tablette ilerleme çubuğu: dokunarak ya da sürükleyerek konum seç; sürüklerken üstünde dakika:saniye balonu. Bırakınca TryChangePlaybackPositionAsync.
- Uzun basış: ileri/geri düğmelerinde 10 sn atla. Uygulama konum değiştirmeyi desteklemiyorsa çubuk sadece gösterge olsun.

2) Tekrar ve karışık çalma
- Oynat/duraklat sırasının iki yanına "Tekrarla" (kapalı → listeyi tekrarla → tek şarkıyı tekrarla, üçlü döngü; tek şarkı modunda ikonun üstünde küçük "1") ve "Karışık" düğmeleri ekle.
- Durumları medya oturumundan oku (AutoRepeatMode, IsShuffleActive), değiştir (TryChangeAutoRepeatModeAsync, TryChangeShuffleActiveAsync). Açıkken ikon tema renginde, kapalıyken soluk.
- Uygulama desteklemiyorsa (IsRepeatEnabled/IsShuffleEnabled false) düğme soluk ve dokunulamaz olsun.
- Düğmeler oynat/duraklat'a göre simetrik dizilsin; küçük boyutlarda (2×1) gizlenebilsin.

3) Senkron şarkı sözleri (İSTEĞE BAĞLI, ayardan kapatılabilir)
- Önce araştır: Spotify ve YouTube Music gibi çok kullanılan müzik uygulamalarının şarkı sözlerini RESMİ ve kullanım koşullarına UYGUN bir yolla (herkese açık API, Windows medya oturumunun verdiği bilgi vb.) almak mümkün mü? Bulgularını bana anlat.
- Sadece resmi ve izin verilen bir yol varsa onu kullan. Tarayıcı çerezi/hesap anahtarı kullanma, uygulama belleğini ya da trafiğini okuma, belgelenmemiş iç API'lere istek atma gibi yollar KULLANILMAYACAK (hesap kısıtlanması ve sık bozulma riski).
- Resmi yol yoksa: ücretsiz ve açık LRCLIB API'si (lrclib.net) ile sanatçı + şarkı + süreye göre senkron sözleri ara. Benzer açık bir alternatif varsa yedek olarak öner. Sonuçları PC'de önbelleğe al (%AppData%\ReviveDeck\lyrics).
- Widget'ta "Sözler" görünümü: o anki satır büyük ve vurgulu, önceki ve sonraki soluk; satır değişince yumuşak kayma. Bulunamazsa görünüm gizlensin.
- Sözleri sadece ekranda göster, hiçbir yere kaydetme ya da paylaşma (önbellek hariç).
- Ayar: "Şarkı sözlerini göster" aç/kapat (varsayılan açık). Kapalıyken hiçbir istek atılmasın.

4) Uyku zamanlayıcı
- Widget'ta küçük bir saat düğmesi: 15 / 30 / 60 dk ya da "şarkı bitince". Süre dolunca müzik yavaşça kısılıp (5 sn) duraklatılsın, ses seviyesi eski hâline dönsün.

5) Kaynak seçimi
- Birden çok medya oturumu varsa (Spotify, tarayıcı, oyun) widget'ta uygulama ikonlarıyla küçük bir seçici; seçilen oturum kontrol edilsin. Varsayılan: Windows'un şu anki oturumu.

6) Editör
- WOPTS: şarkı sözleri açık/kapalı, tekrar/karışık düğmeleri göster/gizle, uyku zamanlayıcı düğmesi göster/gizle.

Kısıtlar: Android 4.4'te akıcı olsun; sözler görünümü sadece görünürken animasyon yapsın. Görselleştirici (spektrum) ile çakışmasın.

Bitince: VERSION'ı artır, CHANGELOG'a İngilizce not yaz, derle, hataları düzelt ve bana neyi nasıl deneyeceğimi Türkçe anlat.
```

## 5. Ekran Koruma

Sabit görüntüyü kaydırma, gün içinde otomatik parlaklık ve gece kısa bir ekran tazeleme.

```text
Revive Deck'e "Ekran Koruma" özelliğini ekle. Tablet 7/24 açık kaldığı için ekranı korumak amaç. Önce MainActivity.java (parlaklık/Dim, NightDim) ve sayfa çizimini incele ve bana kısa bir plan sun, onaylayınca başla.

1) Piksel kaydırma
- Tüm panel içeriği (menü ve sayfa) birkaç dakikada bir (varsayılan 3 dk) 1-2 dp kaysın; 9 konumluk küçük bir döngü izlesin, böylece ortalama yine merkezde olsun. Kayma göze batıp zıplamasın (ani değil, 1 sn içinde yumuşak).
- Kenarlarda kayma payı kadar boşluk bırak ki içerik kesilmesin.

2) Gün içinde otomatik parlaklık
- Saate göre parlaklık eğrisi: gündüz yüksek, akşam kademeli düşük. Gün doğumu/batımı hava durumunda kullanılan konumdan hesaplansın (internet gerektirmeyen basit formül).
- Tabletin ışık sensörü varsa ve kullanıcı seçerse onu kullan.
- Mevcut "Dim" ve "Gece Kısma" ayarlarıyla birleşsin: hangisi daha karanlık istiyorsa o geçerli.

3) Gece ekran tazeleme (isteğe bağlı, varsayılan kapalı)
- Belirlenen saatte (varsayılan 03:00) 30 saniyelik yumuşak bir renk döngüsü (siyah → kırmızı → yeşil → mavi → beyaz → siyah). Bu sırada dokunulursa hemen panele dön.

4) Sabit beyaz alanlar
- Uzun süre değişmeyen çok parlak alanları azaltmak için gece (NightDim aralığında) açık tema kullanılıyorsa koyu moda geçme seçeneği.

5) Ayarlar (Ayarlar > Görünüm > "Ekran Koruma" bölümü)
- Piksel kaydırma aç/kapat ve süre, otomatik parlaklık (Kapalı / Saate Göre / Işık Sensörü), gece tazeleme aç/kapat ve saati, gece koyu moda geç.

Kısıtlar: Kaydırma tüm sayfayı yeniden çizdirmesin; tek bir üst görünümün translation değerini değiştir. Android 4.4'te çalışsın.

Bitince: VERSION'ı artır, CHANGELOG'a İngilizce not yaz, derle, hataları düzelt ve bana neyi nasıl deneyeceğimi Türkçe anlat.
```

## 6. Uygulama Kullanım Raporu

Hangi programda ne kadar zaman geçtiği; kategoriler, günlük hedefler, haftalık özet ve odak puanı.

```text
Revive Deck'e "Uygulama Kullanım Raporu" özelliğini ekle. Önce ScreenTime.cs (aktif süre ölçümü), Running.cs ve oyun listesini (StoreGames/OtherGames) incele ve bana kısa bir plan sun, onaylayınca başla.

Amaç: Kullanıcı bilgisayarda zamanını nereye harcadığını görsün ve kendine hedef koyabilsin.

1) Ölçüm (agent)
- Ön plandaki pencerenin sürecini saniyede bir oku (GetForegroundWindow); sadece kullanıcı aktifken say (ScreenTime'ın boşta kalma mantığıyla). Oyunlar tam ekranken boşta sayılmasın.
- Verileri gün gün küçük bir JSON dosyasında tut (%AppData%\ReviveDeck\usage), en fazla 60 gün. Kayıt sadece özellik açıkken yapılsın; ayarlardan geçmişi silme ve uygulama hariç tutma.

2) Kategoriler
- Otomatik: oyun listesindekiler "Oyun"; bilinen uygulamalar için küçük bir eşleme tablosu (Discord/WhatsApp/Telegram → Sosyal, tarayıcılar/Spotify/VLC → Eğlence, VS Code/Visual Studio/Office/Excel → İş). Kalanlar "Diğer".
- Ayar sayfasında her uygulamanın kategorisi değiştirilebilsin.

3) Hedefler
- Kategori ya da uygulama için günlük sınır (örn. Oyun en fazla 3 saat). Aşılınca widget'ta uyarı ve Ekran Süresi widget'ının yüzü üzgün olsun.

4) Odak puanı
- İş kategorisinde kesintisiz geçen sürelere göre günlük 0-100 puan (örneğin 25 dk ve üstü kesintisiz bloklar puan kazandırır, sık uygulama değişimi düşürür). Formülü basit ve açıklanabilir tut, ayar sayfasında bir cümleyle anlat.

5) Widget (tablet)
- 2×2: bugünün toplamı ve kategori halkası. 3×2 ve üstü: en çok kullanılan 5 uygulama (ikon + süre + ince çubuk), hedef durumları. Dokununca Bugün / 7 Gün arasında geç.
- İkonlar için uygulama seslerindeki gibi PC'den bir kez gönderilen 64 px ikon önbelleğini kullan.

6) Haftalık özet
- Pazar akşamı (saat ayarlanabilir) tablette bir kez özet kartı: haftanın toplamı, önceki haftaya göre fark, en çok oynanan oyun, en yüksek odak günü. Dokununca kapansın.

7) Ayar sayfası
- Ayarlar'da "Kullanım" bölümü: 7 günlük grafik, uygulama listesi, kategori ve hariç tutma, hedefler, geçmişi temizle.

Kısıtlar: Ölçüm hafif olsun (saniyede tek API çağrısı), dosya yazımı dakikada bir. Pencere başlıklarını KAYDETME, sadece uygulama adı.

Bitince: VERSION'ı artır, CHANGELOG'a İngilizce not yaz, derle, hataları düzelt ve bana neyi nasıl deneyeceğimi Türkçe anlat.
```

## 7. Piyasa Widget'ı

Türkiye'ye özel: döviz, gram ve çeyrek altın, kripto; portföy değeri, alarm ve mini grafik.

```text
Revive Deck'e "Piyasa" widget'ını ekle. Önce Info.cs'teki mevcut veri kaynaklarını (hava durumu, futbol) ve önbellek düzenini incele ve bana kısa bir plan sun, onaylayınca başla.

1) Veri kaynakları (agent; kartları gösteren tablet varken 1-5 dakikada bir)
- Döviz (USD, EUR, GBP vb. / TRY): TCMB'nin herkese açık günlük kurları (today.xml) temel kaynak; gün içi için ücretsiz ve anahtar gerektirmeyen bir kaynak bul ve kullanmadan önce bana öner.
- Altın: ons fiyatı + USD/TRY'den gram altın (24 ayar, ons/31.1035) hesapla; çeyrek, yarım, tam altın için yaygın gram/ayar çarpanlarını kullan ve bunun yaklaşık olduğunu widget'ta küçük bir notla belirt (kuyumcu fiyatı değil).
- Kripto: CoinGecko'nun anahtar gerektirmeyen uç noktası (BTC, ETH ve kullanıcının ekledikleri), TRY ve USD karşılığı.
- Her kaynak için son değeri ve son 24 saatin noktalarını PC'de sakla; kaynak çökerse son değer "x dk önce" etiketiyle kalsın.

2) Widget (tablet)
- Seçilen varlıkların listesi: ad, fiyat (TRY biçiminde, örn. 36,42 ₺), günlük değişim yüzdesi (yeşil ↑ / kırmızı ↓) ve son 24 saatin minik çizgi grafiği.
- 1×1 ya da 2×1: tek varlık büyük. 2×2 ve üstü: liste. Dokununca değişim / grafik görünümü arasında geç.

3) Portföy
- Ayarlarda "3 gram altın, 500 USD, 0,01 BTC" gibi miktarlar girilsin; widget'ta toplam TRY değeri ve günlük değişimi gösterilsin. İsteğe bağlı "tutarları gizle" (dokununca göster).
- Portföy bilgisi sadece PC'de config'te tutulsun, tablete sadece toplamlar gitsin.

4) Alarm
- "USD 36'yı geçerse" / "BTC 2.500.000 ₺ altına inerse" gibi kurallar; tetiklenince kart parlasın ve tablet bir kez titreşsin. Aynı alarm tekrar tekrar çalmasın (geri dönüş eşiği).

5) Editör
- WTYPES'a "Piyasa" (grup: Bilgi). WOPTS: varlık seçimi (sıralanabilir), görünüm (liste / tek), portföy göster, alarmlar.

Kısıtlar: Yatırım tavsiyesi gibi metin yazma; sadece veri. API anahtarı isteyen kaynak kullanma. İstek sıklığı kaynakların ücretsiz sınırlarını aşmasın.

Bitince: VERSION'ı artır, CHANGELOG'a İngilizce not yaz, derle, hataları düzelt ve bana neyi nasıl deneyeceğimi Türkçe anlat.
```

## 8. Posta Kutusu

Birden çok hesabın okunmamış sayısı, önemli göndericilerde parlama ve sessiz saatler; içerik okunmaz.

```text
Revive Deck'e "Posta Kutusu" widget'ını ekle. Önce Info.cs'teki veri kaynaklarını ve Config.cs'teki ayar saklama düzenini incele ve bana kısa bir plan sun, onaylayınca başla.

Amaç: Posta kutusunu açmadan kaç okunmamış mesaj olduğunu ve önemli birinden mesaj gelip gelmediğini görmek. Mesaj içeriği asla okunmaz.

1) Hesaplar (agent)
- IMAP ile bağlan (Gmail, Outlook/Hotmail, Yandex ve özel sunucu için hazır ayarlar). Harici kütüphane gerekiyorsa MailKit gibi yaygın ve küçük bir tanesini öner; exe boyutunu çok büyütüyorsa önce uyar.
- Sadece okunmamış sayısını (STATUS UNSEEN) ve önemli gönderici kontrolü için okunmamışların yalnızca FROM başlığını al. Gövde, konu ve ek indirilmesin.
- Gmail için "uygulama şifresi" ile giriş; ayar sayfasında nasıl alınacağını anlatan kısa bir yardım metni ve bağlantı.
- Şifreler Windows'un şifreli kasasında (DPAPI / ProtectedData ya da Credential Manager) saklansın; config.json'a düz metin yazılmasın, tablete hiç gitmesin.
- Kontrol aralığı: 2-5 dakika (ayarlanabilir); IMAP IDLE destekleniyorsa onu kullan.

2) Widget (tablet)
- Her hesap kendi renginde bir satır: hesap adı (örn. "Kişisel", "İş") ve okunmamış sayısı. 1×1: toplam sayı büyük bir rozetle.
- Önemli gönderici listesinden mesaj varsa kart yumuşakça parlasın ve o hesabın satırında küçük bir yıldız çıksın (gönderen adı gösterilsin mi ayarı: varsayılan kapalı).
- Karta dokununca PC'de o hesabın web posta sayfası ya da varsayılan posta uygulaması açılsın.

3) Sessiz saatler
- Ayarlanan saatlerde (varsayılan 23:00-07:00) parlama ve titreşim olmasın; sayı yine güncellensin.

4) Ayar sayfası
- Ayarlar'da "Posta" bölümü: hesap ekle/düzenle/sil, bağlantıyı dene düğmesi, önemli göndericiler (e-posta adresleri), sessiz saatler.
- Editör WTYPES'a "Posta Kutusu" (grup: Bilgi), WOPTS: hangi hesaplar görünsün.

Kısıtlar: Hata durumlarını (yanlış şifre, sunucuya ulaşılamıyor) kartın içinde açıkça göster. Bağlantılar TLS ile olsun.

Bitince: VERSION'ı artır, CHANGELOG'a İngilizce not yaz, derle, hataları düzelt ve bana neyi nasıl deneyeceğimi Türkçe anlat.
```

## 9. Bildirim Merkezi

Seçilen uygulamaların PC bildirimleri tablete düşer; oyun modunda PC ekranına hiç çıkmaz.

```text
Revive Deck'e "Bildirim Merkezi" özelliğini ekle. Önce kodu incele ve Windows'ta bildirimleri okumanın yollarını (UserNotificationListener, gereken izinler, paketlenmemiş masaüstü uygulamasında çalışıp çalışmadığı) araştır. Bana bulgularını ve kısa bir plan sun; bir kısıt varsa (örn. paket kimliği gerekiyorsa) önce söyle, onaylayınca başla.

Amaç: Tablet ikinci ekran gibi çalışsın; oyun ya da iş bölünmeden bildirimler tabletten takip edilsin.

1) Okuma (agent)
- Windows bildirimlerini oku (ilk seferde Windows'un izin istemine yönlendir). Her bildirim: uygulama adı, ikon, başlık, metin, zaman.
- Sadece izin listesindeki uygulamalar tablete gitsin (varsayılan boş; ayar sayfasında son bildirim gönderen uygulamalar listelenip tek tıkla eklenebilsin).
- Gizlilik seçeneği uygulama bazında: "Başlık ve metin" / "Sadece başlık" / "Sadece uygulama adı".

2) Oyun modu
- Tam ekran bir oyun açıkken (oyun listesinden ya da tam ekran ön plan uygulamasından anla) seçilen uygulamaların bildirimleri PC'de gösterilmesin, sadece tablete gitsin. Bunun Windows'ta nasıl yapılabileceğini araştır (Odak Yardımı / Rahatsız Etmeyin otomatik kuralı, bildirim kaldırma). Güvenilir bir yol yoksa bunu açıkça söyle; en azından oyun sırasında Rahatsız Etmeyin'i açıp oyun kapanınca eski hâline döndürme seçeneği olsun.

3) Widget (tablet)
- Son bildirimlerin listesi (en yenisi üstte): uygulama ikonu, başlık, kısa metin, "x dk önce". Kaydırılabilir. Okunmamışlar soluk olmayan, okunanlar soluk.
- Yeni bildirim gelince widget kısa bir parlama yapsın; başka sayfadaysak ekranın üstünde 4 saniyelik temalı bir şerit (toast) çıksın (ayardan kapatılabilsin).
- Bildirime dokununca PC'de ilgili uygulama öne gelsin; sola kaydırınca listeden kalsın. "Tümünü Temizle" düğmesi.
- Boyutlar: 2×2 ve üstü liste; 1×1 sadece okunmamış sayısı rozeti.

4) Ayar sayfası
- Ayarlar'da "Bildirimler" bölümü: izin durumu, izin listesi + gizlilik seçimi, oyun modu, toast aç/kapat, sessiz saatler.
- Editör WTYPES'a "Bildirimler" (grup: Bilgisayar).

Kısıtlar: Tablette en fazla 50 bildirim tutulsun; bildirim geçmişi diske yazılmasın. İkonlar uygulama seslerindeki gibi bir kez gönderilip önbelleğe alınsın.

Bitince: VERSION'ı artır, CHANGELOG'a İngilizce not yaz, derle, hataları düzelt ve bana neyi nasıl deneyeceğimi Türkçe anlat.
```

## 10. Ajan Kontrol Paneli

Claude Code oturumlarının durumu, izin isteklerini tabletten onaylama, bitti bildirimi ve kota tek panelde.

```text
Revive Deck'e "Ajan Kontrol Paneli" özelliğini ekle. Önce şunları araştır ve bana bulguları + kısa bir plan sun, onaylayınca başla:
- Claude Code'un hooks sistemi (PreToolUse, PermissionRequest/Notification, Stop, SessionStart, SessionEnd vb. güncel olaylar; settings.json'daki yapılandırma; bir hook'un izin kararını nasıl döndürdüğü). Güncel resmi belgelere bak, hafızadan yazma.
- Mevcut AiUsage.cs'teki Claude/Codex kota okuma kodu.

Amaç: Kod derlenirken masadan kalkabilmek; ajan izin isteyince ya da iş bitince tablet haber versin, izin tabletten verilebilsin.

1) Köprü (agent)
- Revive Deck'in yerel portunda (sadece 127.0.0.1) küçük bir uç nokta aç: hook'lar buraya JSON göndersin. Rastgele bir yerel anahtarla korunsun.
- Ayar sayfasında "Claude Code'a Bağla" düğmesi: kullanıcının ~/.claude/settings.json dosyasına gerekli hook'ları ekler (önce yedek al, var olan hook'ları bozma, eklenecek değişikliği önce göster ve onay iste). "Bağlantıyı Kaldır" ile geri alınsın.
- Hook betikleri PowerShell ya da küçük bir yardımcı exe olabilir; en basit ve sağlam olanı seç.

2) Oturumlar
- Her oturum: proje klasörü adı, durum (Çalışıyor / İzin Bekliyor / Bitti / Hata), başlangıçtan beri geçen süre, son araç adı (Bash, Edit...). Prompt ve kod içeriği tablete GÖNDERİLMESİN; sadece bu üst bilgiler.

3) İzin istekleri
- Bir izin isteği gelince tablette temalı bir kart: oturum adı, araç adı ve komutun kısa özeti (örn. "Bash: npm test"; komut metninin gösterilmesi ayarla kapatılabilsin), [İzin Ver] [Reddet] düğmeleri.
- Riskli işlemler (silme, git push, rm, format, kayıt defteri, sistem klasörleri gibi bir liste) için iki adımlı onay: önce "Eminim" sonra "İzin Ver".
- Tablet yanıt vermezse karar Claude Code'un kendi ekranına kalsın (zaman aşımı, varsayılan 60 sn); Revive Deck hiçbir zaman kendiliğinden izin vermesin.

4) Bitti bildirimi
- Oturum bitince (Stop olayı) kart yeşil olsun ve tablet titreşsin; Masa Başında Olma özelliği varsa hoş geldin özetine eklensin.

5) Widget (tablet)
- Üstte mevcut Claude kota halkaları (AiUsage), altında oturum listesi, bekleyen izin varsa en üstte büyük onay kartı. Boyutlar: 2×2 ve üstü.
- Editör WTYPES'a "Ajan Paneli" (grup: Yapay Zekâ).

Kısıtlar: Güvenlik en önde: uç nokta sadece yerelden, anahtarla; tabletten gelen karar eşleşmiş cihazdan geldiği doğrulanmadan uygulanmasın. Bu bölüm için yazdığın hook'ları ve settings.json değişikliğini bana göstermeden uygulama.

Bitince: VERSION'ı artır, CHANGELOG'a İngilizce not yaz, derle, hataları düzelt ve bana neyi nasıl deneyeceğimi Türkçe anlat.
```

## 11. Bağlantı Düğmesi ve Yeniden Bağlanma Göstergesi

Sağ üstte fiş-priz ikonlu bağlantıyı kesme düğmesi; bağlantı kendiliğinden koparsa dolan bir halka ile yeniden deneme geri sayımı.

```text
Revive Deck tabletine bağlantı düğmesi ve yeniden bağlanma göstergesi ekle. Önce MainActivity.java'daki üst çubuğu (sağ üstteki bilgisayar adı), DeckClient.java'daki bağlantı durumlarını ve bağlantı kopunca ana bağlantı ekranına dönüş mantığını incele ve bana kısa bir plan sun, onaylayınca başla.

Amaç: Kullanıcı başka bir bilgisayara bağlanmak isterse bağlantıyı tek dokunuşla kesebilsin; bağlantı kendiliğinden koparsa ne olacağını görsün.

1) Bağlantı düğmesi
- Sağ üstte bilgisayar adının yanına küçük bir ikon düğme koy. İkonu kendin çiz (Canvas): bağlıyken fiş prize takılı (ikisi birleşik, tema renginde ya da yeşil küçük bir vurguyla), bağlantı koptuğunda fiş prizden ayrık (soluk ya da kırmızı).
- Dokununca temalı bir onay penceresi: "Bağlantı kesilsin mi? [Vazgeç] [Bağlantıyı Kes]". Onaylanınca fiş prizden ayrılıyormuş gibi kısa bir animasyon (300-400 ms), WebSocket'i kapat, otomatik yeniden bağlanmayı durdur ve ana bağlantı ekranına (bilgisayar seçimi/eşleştirme) dön.
- Bağlantı ekranında daha önce eşleşmiş bilgisayarlar listelensin; birine dokununca ona bağlan. Eşleşme bilgileri silinmesin (sadece bağlantı kesilir).
- Düğme her menü yerleşiminde (sol, sağ, üst, alt, gizli) ulaşılabilir olsun; dikey kullanımda da.

2) Yeniden bağlanma göstergesi
- Bağlantı kendiliğinden koptuğunda (şu an yaklaşık 30-35 sn sonra ana ekrana dönülüyor; kodda gerçek süreyi bul) panel kaybolmasın, üstüne yarı saydam temalı bir örtü gelsin:
  - Ortada fiş-priz ikonu (ayrık), etrafında süre boyunca yumuşakça dolan bir halka, halkanın içinde kalan saniye.
  - Altında "Bağlantı koptu · Yeniden deneniyor" ve deneme sayısı.
  - İki düğme: [Şimdi Dene] ve [Bağlantı Ekranına Dön].
- Yeniden bağlanırsa örtü yumuşakça kaybolsun, fiş prize takılıyormuş gibi kısa bir animasyon olsun; süre dolarsa ana bağlantı ekranına geç.
- Halka animasyonu saniyede 30 kareyi geçmesin; sadece örtü görünürken çizilsin. Android 4.4'te akıcı olsun.

Tasarım: Tema renkleriyle uyumlu, simetrik, açık ve koyu modda okunabilir. Başlıklar Title Case.

Bitince: VERSION'ı artır, CHANGELOG'a İngilizce not yaz, derle, hataları düzelt ve bana neyi nasıl deneyeceğimi Türkçe anlat.
```

## 12. Çalışma Modu

Mod açıkken PC'de öne gelen uygulamaya (Photoshop, Word, VS Code …) göre tablette o uygulamanın kısayol paneli açılır; çarpıyla kapatılabilir.

```text
Revive Deck'e "Çalışma Modu" ekle. Önce Shortcuts.cs (kısayol çalıştırma, "keys" türü ve KeyPresser), Running.cs ve tablet tarafındaki kısayol çizimini (Ui.Tile) incele ve bana kısa bir plan sun, onaylayınca başla.

Amaç: Tasarım, ofis ya da kod çalışırken tablet o an kullanılan programın kısayol paneline dönüşsün (Stream Deck'in uygulamaya göre profil değiştirmesi gibi).

1) Kısayol paketleri (araştır ve hazırla)
- Çok kullanılan programların en sık kullanılan 12-16 kısayolunu araştır; her birini resmi belgeyle karşılaştır, emin olmadığını koyma. Windows kısayollarını kullan.
  - Tasarım: Photoshop, Illustrator, Premiere Pro, After Effects, Lightroom Classic, Figma (masaüstü), Blender, GIMP, Affinity Photo/Designer.
  - Ofis: Word, Excel, PowerPoint, Outlook, OneNote, Adobe Acrobat (PDF), Foxit PDF.
  - Kod: VS Code, Visual Studio, JetBrains IDE'leri (IntelliJ, PyCharm, Rider), Windows Terminal.
  - Diğer: Chrome/Edge, Dosya Gezgini, DaVinci Resolve.
- Her paket: uygulamanın süreç adları (photoshop.exe vb.), kısayol listesi (ad, tuş kombinasyonu, ikon adı, isteye bağlı grup). Paketleri exe'ye gömülü bir JSON dosyasında tut (shortcut-packs.json); boyutu birkaç yüz KB'ı geçmesin.
- İkonlar mevcut Material ikon setinden seçilsin (web'de icons.json.gz'de olduğunu kontrol et).

2) Çalışma mantığı (agent)
- Ön plandaki pencerenin sürecini izle (GetForegroundWindow; Uygulama Kullanım Raporu özelliği varsa aynı izleyiciyi paylaş, ikinci bir zamanlayıcı açma). Sadece ön plan uygulaması değişince tablete {t:"workmode", app, pack} gönder.
- Tabletten gelen kısayol komutu, hedef uygulama HÂLÂ ön plandaysa gönderilsin; değilse önce o pencereyi öne getir, olmuyorsa gönderme ve tablete "Photoshop önde değil" uyarısı dön. Böylece tuşlar yanlış programa gitmesin.
- Revive Deck'in kendi ayar sayfası ya da tarayıcı öne gelince paneli değiştirme (tarayıcı paketini kullanıcı açarsa hariç).

3) Tablet
- Çalışma Modu açıkken eşleşen bir uygulama öne gelince, mevcut sayfanın üzerine kayarak gelen bir kısayol paneli açılsın: üstte uygulama ikonu + adı + kapatma çarpısı, altında kısayol düğmeleri (mevcut kısayol düğmesi tasarımıyla aynı görünümde, simetrik ızgara). Basınca düğme kısa bir parlama yapsın.
- Çarpı: paneli bu uygulama oturumu boyunca kapatır. Uzun basış: "Bu uygulama için bir daha gösterme" seçeneği.
- Uygulama önden çekilince panel 2-3 sn sonra (ani değil) kapansın; sık pencere değişiminde titremesin.
- Üst çubukta küçük bir "Çalışma Modu" anahtarı (açık/kapalı), ikonla.

4) Ayar sayfası
- Ayarlar'da "Çalışma Modu" bölümü: modu aç/kapat, paket listesi (aç/kapat), her paketin kısayollarını görme, sıralama, çıkarma ve kendi kısayolunu ekleme (tuş kaydı alıcısıyla). Listede olmayan bir program için yeni paket oluşturma (süreç adını çalışan programlardan seçerek).
- Kullanıcı değişiklikleri config'te saklansın; gömülü paketler güncellenince kullanıcının eklemeleri korunsun.

Kısıtlar: Ön plan izleme hafif olsun (saniyede tek çağrı ya da SetWinEventHook ile olay bazlı). Yönetici olarak çalışan programlara tuş gönderilemeyebilir; bu durumu tespit edip kullanıcıya açıkça söyle.

Bitince: VERSION'ı artır, CHANGELOG'a İngilizce not yaz, derle, hataları düzelt ve bana neyi nasıl deneyeceğimi Türkçe anlat.
```

## 13. Dijital Saat Boyutları

Flip ve LCD dışındaki dijital saat yüzleri kutucuğa göre küçük kalıyor; rakamlar kutuyu orantılı doldurmalı.

```text
Revive Deck tabletindeki dijital saat yüzlerinin boyutlarını düzelt. Önce Faces.java'daki Digital sınıfını ve fit() kullanımını incele ve bana kısa bir plan sun, onaylayınca başla.

Sorun: Flip ve LCD dışındaki yüzler (Sade, StandBy, Üst Üste, Gösterge/dash, Neon, İkili/duo, Kapsül/pill) içinde bulundukları widget'a göre çok küçük. Yanına başka bir widget gelince orantısız ve biçimsiz duruyor.

Yapılacaklar
- Her yüzün rakamları kutunun kullanılabilir yüksekliğinin yaklaşık %55-70'ini, genişliğinin %85-90'ını doldursun (hangisi önce sınıra gelirse). Tarih/alt satır rakam boyutuyla orantılı olsun ve kalan boşluğa yerleşsin.
- Üst ve alt boşluklar eşit olsun: rakam + tarih bloğu dikeyde tam ortalansın (fontun ascent/descent değerleriyle gerçek görünen yüksekliğe göre ortala, metin taban çizgisine göre değil).
- Kapsül yüzünde kapsül kutuyu orantılı doldursun; İkili yüzünde geniş kutularda sol taraftaki tarih ve rakamlar dengeli bölüşsün.
- Aynı sayfadaki farklı boyutlu widget'larla görünüm dengeli olsun: 2×1, 3×1, 4×1, 2×2, 4×2 ve dikey kullanımda 5 sütunluk ızgarada 5×1 ve 5×2 boyutlarının hepsinde kontrol et.
- Flip ve LCD yüzlerine dokunma; onların oranları doğru.

Doğrulama: Her yüzü yukarıdaki boyutlarda bilgisayarda çizip (ya da tablette deneyip) ekran görüntülerini karşılaştır; önce/sonra farkını bana anlat.

Bitince: VERSION'ı artır, CHANGELOG'a İngilizce not yaz, derle, hataları düzelt ve bana neyi nasıl deneyeceğimi Türkçe anlat.
```
