package app.revivedeck;

import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.text.Layout;
import android.text.StaticLayout;
import android.text.TextPaint;
import android.view.MotionEvent;
import android.view.View;

import org.json.JSONObject;

import java.util.Random;

/**
 * A quote on a sheet of old paper: big quotation marks, the words in an italic serif, the author under them.
 * The user's quotes (as many as they like, each with its author) are written in the widget's settings; with several,
 * the next one comes every hour or on a tap. Left empty, a well-known saying is picked at random the same way.
 */
final class QuoteWidget extends Widgets.Widget {
    private static final String[][] SAYINGS = {
        {"Hayatta en hakiki mürşit ilimdir.", "Mustafa Kemal Atatürk"},
        {"Yurtta sulh, cihanda sulh.", "Mustafa Kemal Atatürk"},
        {"Egemenlik kayıtsız şartsız milletindir.", "Mustafa Kemal Atatürk"},
        {"Sanatsız kalan bir milletin hayat damarlarından biri kopmuş olur.", "Mustafa Kemal Atatürk"},
        {"Ne olursan ol, yine gel.", "Mevlânâ"},
        {"Dün geçti, yarın gelmedi; bugün yaşanacak gündür.", "Mevlânâ"},
        {"Bir ben vardır bende, benden içeru.", "Yunus Emre"},
        {"Sevelim, sevilelim; bu dünya kimseye kalmaz.", "Yunus Emre"},
        {"Yaratılanı severiz, Yaratan'dan ötürü.", "Yunus Emre"},
        {"İlim ilim bilmektir, ilim kendin bilmektir.", "Yunus Emre"},
        {"Söz ola kese savaşı, söz ola kestire başı.", "Yunus Emre"},
        {"Bilmediğini bilmek, bilginin başlangıcıdır.", "Sokrates"},
        {"Hiçbir şey bilmediğimi biliyorum.", "Sokrates"},
        {"Zaman, en akıllı danışmandır.", "Perikles"},
        {"Yavaş gitmen önemli değil, yeter ki durma.", "Konfüçyüs"},
        {"Hayatımızın kalitesi düşüncelerimizin kalitesine bağlıdır.", "Marcus Aurelius"},
        {"Şansın, hazırlık fırsatla buluştuğunda doğduğunu söylerler.", "Seneca"},
        {"Hiçbir rüzgâr, nereye gideceğini bilmeyen gemiye yardım etmez.", "Seneca"},
        {"Değişmeyen tek şey değişimin kendisidir.", "Herakleitos"},
        {"Bin millik yolculuk tek bir adımla başlar.", "Lao Tzu"},
        {"Doğa acele etmez, yine de her şey tamamlanır.", "Lao Tzu"},
        {"Başkalarını bilen bilgedir, kendini bilen aydınlanmıştır.", "Lao Tzu"},
        {"Hayal gücü bilgiden daha önemlidir.", "Albert Einstein"},
        {"Hayat bisiklete binmek gibidir; dengede kalmak için hareket etmelisin.", "Albert Einstein"},
        {"Düşünüyorum, öyleyse varım.", "René Descartes"},
        {"Sabır acıdır, ama meyvesi tatlıdır.", "Jean-Jacques Rousseau"},
        {"Kendini bil.", "Delfi Tapınağı"},
        {"Bilgi güçtür.", "Francis Bacon"},
        {"Okumak insanı tamamlar.", "Francis Bacon"},
        {"Yaşam kısa, sanat uzun.", "Hipokrat"},
        {"Eğitimin kökleri acı, meyvesi tatlıdır.", "Aristoteles"},
        {"Bildiğimiz şey bir damla, bilmediğimiz bir okyanus.", "Isaac Newton"},
        {"Başarı, her gün tekrarlanan küçük çabaların toplamıdır.", "Robert Collier"},
        {"Basitlik, inceliğin en üst noktasıdır.", "Leonardo da Vinci"},
        {"Öğrenmek zihni asla yormaz.", "Leonardo da Vinci"},
        {"Ya bir yol bulacağız ya da bir yol yapacağız.", "Hannibal"},
        {"Geldim, gördüm, yendim.", "Julius Caesar"},
        {"Hayat geriye bakılarak anlaşılır ama ileriye bakılarak yaşanır.", "Søren Kierkegaard"},
        {"Cesaret korkunun yokluğu değil, korkuya direnmektir.", "Mark Twain"},
        {"Yine de dönüyor.", "Galileo Galilei"},
        {"Bana bir dayanak noktası verin, dünyayı yerinden oynatayım.", "Arşimet"},
        {"Öğrenmeyi bırakan yaşlanır.", "Henry Ford"},
        {"Kalite asla tesadüf değildir.", "John Ruskin"},
        {"Az, çoktur.", "Ludwig Mies van der Rohe"},
        {"Biçim işlevi izler.", "Louis Sullivan"},
        {"Ağaç yaşken eğilir.", "Atasözü"},
        {"Akıl akıldan üstündür.", "Atasözü"},
        {"Akıllı düşman akılsız dosttan iyidir.", "Atasözü"},
        {"Aç ayı oynamaz.", "Atasözü"},
        {"Ak akçe kara gün içindir.", "Atasözü"},
        {"Alet işler, el övünür.", "Atasözü"},
        {"Anlayana sivrisinek saz, anlamayana davul zurna az.", "Atasözü"},
        {"Armut piş, ağzıma düş.", "Atasözü"},
        {"At ölür meydan kalır, yiğit ölür şanı kalır.", "Atasözü"},
        {"Ateş olmayan yerden duman çıkmaz.", "Atasözü"},
        {"Ayağını yorganına göre uzat.", "Atasözü"},
        {"Az olsun, öz olsun.", "Atasözü"},
        {"Bakarsan bağ olur, bakmazsan dağ olur.", "Atasözü"},
        {"Balık baştan kokar.", "Atasözü"},
        {"Besle kargayı, oysun gözünü.", "Atasözü"},
        {"Bilmemek ayıp değil, sormamak ayıp.", "Atasözü"},
        {"Bin bilsen de bir bilene danış.", "Atasözü"},
        {"Bir elin nesi var, iki elin sesi var.", "Atasözü"},
        {"Bir fincan kahvenin kırk yıl hatırı vardır.", "Atasözü"},
        {"Bugünün işini yarına bırakma.", "Atasözü"},
        {"Bülbülü altın kafese koymuşlar, ah vatanım demiş.", "Atasözü"},
        {"Çalışan demir pas tutmaz.", "Atasözü"},
        {"Çivi çiviyi söker.", "Atasözü"},
        {"Davulun sesi uzaktan hoş gelir.", "Atasözü"},
        {"Demir tavında dövülür.", "Atasözü"},
        {"Dost acı söyler.", "Atasözü"},
        {"Dost kara günde belli olur.", "Atasözü"},
        {"Dut yemiş bülbül gibi.", "Atasözü"},
        {"El elden üstündür.", "Atasözü"},
        {"Emek olmadan yemek olmaz.", "Atasözü"},
        {"Eski dost düşman olmaz.", "Atasözü"},
        {"Gülü seven dikenine katlanır.", "Atasözü"},
        {"Güneş balçıkla sıvanmaz.", "Atasözü"},
        {"Hatasız kul olmaz.", "Atasözü"},
        {"Her işte bir hayır vardır.", "Atasözü"},
        {"Her yokuşun bir inişi vardır.", "Atasözü"},
        {"Her kuşun eti yenmez.", "Atasözü"},
        {"İki gönül bir olunca samanlık seyran olur.", "Atasözü"},
        {"İnsan yedisinde neyse yetmişinde de odur.", "Atasözü"},
        {"İşleyen demir ışıldar.", "Atasözü"},
        {"Kaz gelecek yerden tavuk esirgenmez.", "Atasözü"},
        {"Keskin sirke küpüne zarar.", "Atasözü"},
        {"Komşu komşunun külüne muhtaçtır.", "Atasözü"},
        {"Lafla peynir gemisi yürümez.", "Atasözü"},
        {"Mart kapıdan baktırır, kazma kürek yaktırır.", "Atasözü"},
        {"Meyve veren ağacı taşlarlar.", "Atasözü"},
        {"Nerede birlik, orada dirlik.", "Atasözü"},
        {"Öfkeyle kalkan zararla oturur.", "Atasözü"},
        {"Olmaz olmaz deme, olmaz olmaz.", "Atasözü"},
        {"Rüzgâr eken fırtına biçer.", "Atasözü"},
        {"Sakla samanı, gelir zamanı.", "Atasözü"},
        {"Sağlık varlıktan iyidir.", "Atasözü"},
        {"Su akar, yolunu bulur.", "Atasözü"},
        {"Söz gümüşse sükût altındır.", "Atasözü"},
        {"Tatlı dil yılanı deliğinden çıkarır.", "Atasözü"},
        {"Üzüm üzüme baka baka kararır.", "Atasözü"},
        {"Vakit nakittir.", "Atasözü"},
        {"Yalancının mumu yatsıya kadar yanar.", "Atasözü"},
        {"Yuvayı dişi kuş yapar.", "Atasözü"},
        {"Zahmetsiz rahmet olmaz.", "Atasözü"},
        {"Zaman her şeyin ilacıdır.", "Atasözü"},
        {"Gönül ne kahve ister ne kahvehane, gönül sohbet ister kahve bahane.", "Atasözü"},
        {"Güvenme varlığa, düşersin darlığa.", "Atasözü"},
        {"Kervan yolda düzülür.", "Atasözü"},
        {"Komşu iti komşuya ürümez.", "Atasözü"},
        {"Kul sıkışmayınca Hızır yetişmez.", "Atasözü"},
        {"Ne ekersen onu biçersin.", "Atasözü"},
        {"Okumuş bin yaşar.", "Atasözü"},
        {"Sora sora Bağdat bulunur.", "Atasözü"},
        {"Taşıma su ile değirmen dönmez.", "Atasözü"},
        {"Yarım hekim candan, yarım hoca dinden eder.", "Atasözü"},
        {"Yağmur yağarken küpleri doldur.", "Atasözü"},
        {"Çok bilen çok yanılır.", "Atasözü"},
        {"Gün doğmadan neler doğar.", "Atasözü"},
        {"Her gecenin bir sabahı vardır.", "Atasözü"},
        {"Aşağı tükürsen sakal, yukarı tükürsen bıyık.", "Atasözü"},
        {"Kızım sana söylüyorum, gelinim sen anla.", "Atasözü"},
        {"Atılan ok geri dönmez.", "Atasözü"},
        {"Bir lisan bir insan, iki lisan iki insan.", "Atasözü"},
        {"Ağlarsa anam ağlar, gerisi yalan ağlar.", "Atasözü"},
    };

    private final Sheet sheet;
    /** The user's own quotes: {words, author}; none = the built-in sayings. */
    private final String[][] own;
    private int pick, ownPick;
    private long pickedAt;

    QuoteWidget(Widgets.Host h, JSONObject s) {
        super(h, s);
        own = ownQuotes(opt("quotes"), opt("text"), opt("author"));
        // the hour picks the quote, so a rebuilt page shows the same one
        ownPick = own.length == 0 ? 0 : (int) ((System.currentTimeMillis() / 3600_000L) % own.length);
        setBackgroundDrawable(null);
        setPadding(0, 0, 0, 0);
        pick = nextFromBag();
        pickedAt = System.currentTimeMillis();
        sheet = new Sheet();
        addView(sheet, fill());
    }

    @Override void tick() {
        // a new saying every hour, unless the user wrote a single one
        if (own.length != 1 && System.currentTimeMillis() - pickedAt > 3600_000L) next();
    }

    /** "quotes" is a JSON list of [words, author]; older settings had one quote in "text" and "author". */
    private static String[][] ownQuotes(String json, String text, String author) {
        java.util.List<String[]> list = new java.util.ArrayList<>();
        try {
            org.json.JSONArray a = new org.json.JSONArray(json.length() > 0 ? json : "[]");
            for (int i = 0; i < a.length(); i++) {
                org.json.JSONArray q = a.optJSONArray(i);
                String words = q == null ? "" : q.optString(0, "").trim();
                if (words.length() > 0) list.add(new String[] {words, q.optString(1, "").trim()});
            }
        } catch (org.json.JSONException ignored) { }
        if (list.isEmpty() && text.trim().length() > 0) list.add(new String[] {text.trim(), author.trim()});
        return list.toArray(new String[0][]);
    }

    /**
     * The sayings come from a shuffled deck kept on the tablet: every one is shown once before any comes back, and
     * the deck survives restarts, so the same few never keep returning.
     */
    private int nextFromBag() {
        android.content.SharedPreferences prefs = getContext().getSharedPreferences("quotes", android.content.Context.MODE_PRIVATE);
        String bag = prefs.getString("bag", "");
        int pos = prefs.getInt("pos", 0);
        String[] order = bag.length() > 0 ? bag.split(",") : new String[0];
        if (order.length != SAYINGS.length || pos >= order.length) {
            java.util.List<Integer> deck = new java.util.ArrayList<>();
            for (int i = 0; i < SAYINGS.length; i++) deck.add(i);
            java.util.Collections.shuffle(deck, new Random());
            StringBuilder b = new StringBuilder();
            for (int i = 0; i < deck.size(); i++) { if (i > 0) b.append(','); b.append(deck.get(i)); }
            order = b.toString().split(",");
            pos = 0;
            prefs.edit().putString("bag", b.toString()).apply();
        }
        int k;
        try { k = Integer.parseInt(order[pos]); } catch (NumberFormatException e) { k = 0; }
        prefs.edit().putInt("pos", pos + 1).apply();
        return Math.max(0, Math.min(SAYINGS.length - 1, k));
    }

    private void next() {
        if (own.length > 0) ownPick = (ownPick + 1) % own.length;
        else pick = nextFromBag();
        pickedAt = System.currentTimeMillis();
        sheet.invalidate();
    }

    private final class Sheet extends View {
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final TextPaint ink = new TextPaint(Paint.ANTI_ALIAS_FLAG);
        private final RectF r = new RectF();
        private final Typeface serif = Typeface.create(Typeface.SERIF, Typeface.ITALIC);
        private final Typeface serifBold = Typeface.create(Typeface.SERIF, Typeface.BOLD);

        Sheet() { super(QuoteWidget.this.getContext()); }

        @Override public boolean onTouchEvent(MotionEvent e) {
            if (own.length == 1) return false;
            if (e.getActionMasked() == MotionEvent.ACTION_UP) {
                next();
                if (Ui.haptics) performHapticFeedback(android.view.HapticFeedbackConstants.VIRTUAL_KEY);
            }
            return true;
        }

        @Override protected void onDraw(Canvas c) {
            float w = getWidth(), h = getHeight();
            if (w <= 0 || h <= 0) return;
            float rad = Ui.corner(Ui.dp(radius));
            r.set(0, 0, w, h);
            // the paper: warm cream, darker towards the edges, with fine fibres and specks
            p.setColor(0xFFFFFFFF);
            p.setShader(new LinearGradient(0, 0, w * 0.3f, h, 0xFFF6EBCF, 0xFFE6D0A1, Shader.TileMode.CLAMP));
            c.drawRoundRect(r, rad, rad, p);
            p.setColor(0xFFFFFFFF);
            p.setShader(new RadialGradient(w / 2, h / 2, Math.max(w, h) * 0.72f, 0x00000000, 0x55704A1E, Shader.TileMode.CLAMP));
            c.drawRoundRect(r, rad, rad, p);
            p.setShader(null);
            Random rnd = new Random(7);
            for (int i = 0; i < (int) (w * h / Ui.dp(140) / Ui.dp(6)); i++) {
                p.setColor(rnd.nextBoolean() ? 0x1A6B4A20 : 0x14FFFFFF);
                float x = rnd.nextFloat() * w, y = rnd.nextFloat() * h, len = Ui.dp(2 + rnd.nextInt(8));
                p.setStrokeWidth(Math.max(1, Ui.dp(0.6f)));
                c.drawLine(x, y, x + len, y + (rnd.nextFloat() - 0.5f) * Ui.dp(2), p);
            }
            for (int i = 0; i < 18; i++) {
                p.setColor(0x22704A1E);
                c.drawCircle(rnd.nextFloat() * w, rnd.nextFloat() * h, Ui.dp(0.6f + rnd.nextFloat() * 1.2f), p);
            }
            // a thin inner rule, as on a printed card
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(Math.max(1, Ui.dp(0.8f)));
            p.setColor(0x40704A1E);
            float m = Ui.dp(7);
            r.set(m, m, w - m, h - m);
            c.drawRoundRect(r, Math.max(0, rad - m), Math.max(0, rad - m), p);
            p.setStyle(Paint.Style.FILL);

            String[] q = own.length > 0 ? own[ownPick] : SAYINGS[pick];
            String words = q[0], who = q[1];

            // the big quotation marks
            float mark = Math.min(h * 0.42f, Ui.dp(64));
            ink.setTypeface(serifBold);
            ink.setTextSize(mark);
            ink.setColor(0x59704A1E);
            ink.setTextAlign(Paint.Align.LEFT);
            float pad = Math.max(Ui.dp(14), Math.min(w, h) * 0.09f);
            c.drawText("“", pad * 0.6f, pad * 0.5f + mark * 0.78f, ink);
            ink.setTextAlign(Paint.Align.RIGHT);
            c.drawText("”", w - pad * 0.6f, h - pad * 0.2f + ink.descent() * 0.2f - (who.length() > 0 ? 0 : 0), ink);
            ink.setTextAlign(Paint.Align.LEFT);

            // the author at the bottom right, the words fill what is left, as big as they fit
            float authorSize = Math.max(Ui.dp(10), Math.min(Ui.dp(15), h * 0.09f));
            float authorH = who.length() > 0 ? authorSize * 1.9f : 0;
            float boxW = w - pad * 2 - mark * 0.35f, boxH = h - pad * 2 - authorH;
            ink.setTypeface(serif);
            ink.setColor(0xFF3B2A17);
            float size = Math.min(Ui.dp(30), boxH * 0.42f);
            StaticLayout layout;
            while (true) {
                ink.setTextSize(size);
                layout = new StaticLayout(words, ink, (int) Math.max(1, boxW), Layout.Alignment.ALIGN_CENTER, 1.08f, 0, false);
                if (layout.getHeight() <= boxH || size <= Ui.dp(9)) break;
                size *= 0.92f;
            }
            c.save();
            c.translate((w - boxW) / 2, pad + Math.max(0, (boxH - layout.getHeight()) / 2));
            layout.draw(c);
            c.restore();

            if (who.length() > 0) {
                ink.setTypeface(serifBold);
                ink.setTextSize(authorSize);
                ink.setColor(0xFF6B4A22);
                ink.setTextAlign(Paint.Align.RIGHT);
                String line = "— " + who;
                float room = w - pad * 2 - mark * 0.5f;
                while (ink.measureText(line) > room && ink.getTextSize() > Ui.dp(8)) ink.setTextSize(ink.getTextSize() * 0.93f);
                c.drawText(Ui.fit(ink, line, w - pad * 2 - mark * 0.5f), w - pad - mark * 0.45f, h - pad - ink.descent(), ink);
                ink.setTextAlign(Paint.Align.LEFT);
            }
        }
    }
}
