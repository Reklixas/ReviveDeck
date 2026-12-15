# Revive Deck kurulum rehberi

Kurulum birkaç dakika sürer ve kod bilgisi gerektirmez. Bilgisayar Windows 10 ya da 11, tablet Android 4.1 ya da
daha yeni olmalı; ikisi aynı Wi-Fi ağında olmalı.

## 1. Bilgisayar uygulaması

1. [Releases](https://github.com/Reklixas/ReviveDeck/releases/latest) sayfasından `ReviveDeck-v….exe` dosyasını indir ve çalıştır. Kurulum gerekmez.
2. Saatin yanında Revive Deck simgesi çıkar ve tarayıcıda ayar sayfası (`http://localhost:47800`) açılır.
3. Windows güvenlik duvarı izin isterse **İzin ver** de. Bu izin olmadan tablet bilgisayarı göremez.
4. Uygulama Windows ile birlikte başlar; istersen ayar sayfasından kapatabilirsin.

## 2. Tablet uygulaması

1. Aynı sayfadan `ReviveDeck-v….apk` dosyasını indir ve tablete kopyala (USB kablo, e-posta ya da bulut).
2. Tablette **Ayarlar → Güvenlik → Bilinmeyen kaynaklar** seçeneğini aç.
3. Dosya yöneticisinden APK'ya dokunup yükle.

## 3. Eşleştirme

1. Bilgisayardaki ayar sayfasında **+ Tablet eşleştir**'e bas. 6 haneli bir kod çıkar (5 dakika geçerli).
2. Tablette Revive Deck'i aç. Bilgisayarın adı listede kendiliğinden görünür; seç, kodu yaz, **Eşleştir**'e bas.
   Liste boşsa ayar sayfasında kodun altında yazan adresi (ör. `192.168.1.20`) tablette elle gir.
3. Bundan sonra tablet bilgisayarı her açılışta kendisi bulur.

## Güncellemeler

Yeni sürüm çıktığında bilgisayarda bildirim ve ayar sayfasının üstünde **Güncelle** düğmesi görünür. Tek tıkla
bilgisayar uygulaması güncellenir; ardından tablet de "Güncelleme var" diye sorar ve yeni sürümü kablosuz olarak
bilgisayardan alır.

## Kullanım ipuçları

- **Tablet ekranını düzenlemek:** ayar sayfası → *Tablet ekranı*. Widget'ları sürükleyip bırak, kenarından ya da
  köşesinden boyutlandır, sağdaki listeden yeni widget ekle. Değişiklikler tablete anında gider.
- **Widget ayarları:** önizlemede bir widget'a tıkla; ayarları ve görünümü (arka plan, yazı rengi, köşeler) açılır.
- **Görünüm:** *Ayarlar → Görünüm* bölümünden 40 tema stili, kart stili, koyu/açık tema, duvar kağıdı ve yazı tipi.
- **Kısayollar:** *+ Kısayol ekle* ile program, web adresi (`steam://` dahil), tuş kombinasyonu ya da metin.
- **Bilgi kartları:** hava durumu için şehir yaz; Claude limitleri, Claude Code'a giriş yapılmış bir bilgisayarda
  kendiliğinden çalışır; OBS için *Araçlar → WebSocket Sunucu Ayarları*'ndan sunucuyu açıp parolayı yapıştır;
  Discord için ayar sayfasındaki adımları izle.
- **Ana ekran:** tablette Home tuşuna basıp Revive Deck'i seç ve *Her zaman* de; tablet açılınca doğrudan panel gelir.
- **Gecikme:** tabletin köşesindeki ms değeri, tabletle bilgisayar arasındaki gidiş-dönüş süresidir. 5–30 ms çok iyidir.

## Sorun giderme

| Belirti | Çözüm |
|---|---|
| Tablet bilgisayarı bulamıyor | Aynı Wi-Fi ağında olun. Tepsi simgesine sağ tıkla → *Güvenlik duvarı izni ver*. Modemde misafir ağı / AP isolation kapalı olmalı. |
| "Bilgisayara ulaşılamıyor" | Yukarıdaki adımlar; ayrıca adresi elle girmeyi dene. |
| Kısayol bir oyunda çalışmıyor | Oyun yönetici olarak çalışıyorsa Windows tuş gönderilmesine izin vermez; Revive Deck'i de yönetici olarak çalıştır. |
| Başka bir sorun | Tepsi simgesi → *Kayıt dosyasını aç*. Dosyayı bir [issue](https://github.com/Reklixas/ReviveDeck/issues) ile paylaş. |
