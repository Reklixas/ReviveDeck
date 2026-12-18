package app.revivedeck;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.RadialGradient;
import android.graphics.Shader;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.SystemClock;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;

/** Colours, sizes and the custom views of the deck. Everything is drawn in code: fast on old GPUs, same look everywhere. */
final class Ui {
    private Ui() {}

    // the theme's colours (koyu / açık), set by theme() before the screen is built
    static int BG = 0xFF0B0E13;
    static int PANEL = 0xFF131821;
    static int PANEL2 = 0xFF1A212C;
    static int LINE = 0xFF252E3B;
    static int TEXT = 0xFFE8EDF3;
    static int MUTED = 0xFF8592A3;
    static boolean light;
    /** Tiles answer a touch with a short vibration. */
    static boolean haptics = true;
    /** Cards' opacity (0–255): below 255 the wallpaper shows through. */
    static int cardAlpha = 255;
    /** The font from the PC (Google Fonts), or the tablet's own. */
    static Typeface regular = Typeface.DEFAULT, bold = Typeface.DEFAULT_BOLD;

    /**
     * A styled look (Ayarlar → Görünüm → Tema stili): its colours, background glows, glass and stat colours.
     * Aurora: deep navy and blue light. Nature: forest green with sunlight. Fire: embers and flame orange.
     * Onyx: true OLED black (pixels off), solid black cards with big rounded corners.
     * Summer: a turquoise sea under the sun. Winter: ice blue and snow. Love: rose and crimson. Purple: violet and
     * magenta. Ocean: the deep sea, cyan and turquoise.
     */
    static final class Skin {
        final String name;
        final int[] dark, light;   // BG, PANEL, PANEL2, LINE, TEXT, MUTED
        final int[] back;          // background gradient, top to bottom
        final int glow1, glow2;    // the two lights in the background
        final float g1x, g1y, g2x, g2y;
        final int[] side;          // sidebar gradient
        final int glass, glassEdge; // glass card tint (RGB) and edge
        int tabFrom, tabTo;        // the open page (Onyx: taken from the accent colour)
        final int[] stats;         // CPU, GPU, RAM, network

        Skin(String name, int[] dark, int[] light, int[] back, int glow1, float g1x, float g1y, int glow2, float g2x, float g2y,
             int[] side, int glass, int glassEdge, int tabFrom, int tabTo, int[] stats) {
            this.name = name; this.dark = dark; this.light = light; this.back = back;
            this.glow1 = glow1; this.g1x = g1x; this.g1y = g1y; this.glow2 = glow2; this.g2x = g2x; this.g2y = g2y;
            this.side = side; this.glass = glass; this.glassEdge = glassEdge; this.tabFrom = tabFrom; this.tabTo = tabTo; this.stats = stats;
        }
    }

    static final Skin AURORA = new Skin("aurora",
            new int[] {0xFF070D24, 0x26507FE0, 0x335A86F0, 0x4D7FA6FF, 0xFFEEF3FF, 0xFF9DB0D8},
            new int[] {0xFFE9EFFB, 0xFFFFFFFF, 0xFFE2EAF9, 0xFFCAD6EE, 0xFF0F1A33, 0xFF5A6A8C},
            new int[] {0xFF0B1A44, 0xFF070D24, 0xFF050817}, 0x553B82F6, 0.15f, 0f, 0x40A855F7, 0.95f, 0.1f,
            new int[] {0xE60D183A, 0xF0070C20}, 0x6E9CFF, 0x4D8FB4FF, 0xFF3B82F6, 0xFF6366F1,
            new int[] {0xFF3B82F6, 0xFF14B8A6, 0xFFA855F7, 0xFFF59E0B});
    static final Skin NATURE = new Skin("nature",
            new int[] {0xFF07160F, 0x2640B37A, 0x3352C08A, 0x4D7FD6A6, 0xFFEFFAF3, 0xFF9CC2AD},
            new int[] {0xFFEEF6EE, 0xFFFFFFFF, 0xFFE1EFE2, 0xFFC8DEC9, 0xFF10261A, 0xFF56705F},
            new int[] {0xFF0F2C1D, 0xFF08170F, 0xFF050D09}, 0x5534D399, 0.1f, 0f, 0x40FACC15, 0.9f, 0.05f,
            new int[] {0xE60F2A1C, 0xF0081510}, 0x6EE7B7, 0x4D86EFAC, 0xFF22C55E, 0xFF84CC16,
            new int[] {0xFF22C55E, 0xFF14B8A6, 0xFFEAB308, 0xFF84CC16});
    static final Skin FIRE = new Skin("fire",
            new int[] {0xFF140806, 0x26FF7A45, 0x33FF8A50, 0x4DFFA270, 0xFFFFF4EC, 0xFFD9A894},
            new int[] {0xFFFFF3EC, 0xFFFFFFFF, 0xFFFDE4D6, 0xFFF3CDB8, 0xFF2A1208, 0xFF8A5A45},
            new int[] {0xFF2A0E06, 0xFF150705, 0xFF0B0403}, 0x55F97316, 0.5f, 1f, 0x40EF4444, 0.95f, 0f,
            new int[] {0xE62A0E07, 0xF0120604}, 0xFF9A5C, 0x4DFFB38A, 0xFFF97316, 0xFFEF4444,
            new int[] {0xFFF97316, 0xFFEF4444, 0xFFFACC15, 0xFFFB7185});

    static final Skin ONYX = new Skin("onyx",
            new int[] {0xFF000000, 0xFF0B0B0C, 0xFF1C1C1E, 0xFF1A1A1C, 0xFFFFFFFF, 0xFF8E8E93},
            new int[] {0xFFF2F2F7, 0xFFFFFFFF, 0xFFE5E5EA, 0xFFD1D1D6, 0xFF000000, 0xFF6C6C70},
            new int[] {0xFF000000, 0xFF000000, 0xFF000000}, 0, 0.5f, 0f, 0, 0.5f, 0f,
            new int[] {0xFF000000, 0xFF000000}, 0xFFFFFF, 0x1FFFFFFF, 0xFF2C2C2E, 0xFF1C1C1E,
            new int[] {0xFF30D158, 0xFFFF9F0A, 0xFF0A84FF, 0xFFBF5AF2});

    static final Skin SUMMER = new Skin("summer",
            new int[] {0xFF061A1C, 0x262DD4BF, 0x3338D9C4, 0x4D5EEAD4, 0xFFFFF8EC, 0xFFB5D3C9},
            new int[] {0xFFFFF7E8, 0xFFFFFFFF, 0xFFFDEFD3, 0xFFF4DDB3, 0xFF2A1A08, 0xFF7A6345},
            new int[] {0xFF0B3236, 0xFF071E21, 0xFF041214}, 0x55FBBF24, 0.85f, 0f, 0x40FB7185, 0.1f, 1f,
            new int[] {0xE60A2C2F, 0xF0061A1C}, 0x5EEAD4, 0x4D99F6E4, 0xFFF59E0B, 0xFFF97316,
            new int[] {0xFFF59E0B, 0xFF2DD4BF, 0xFFFB7185, 0xFFFDE047});
    static final Skin WINTER = new Skin("winter",
            new int[] {0xFF0A1220, 0x26A5C8F0, 0x33B4D4F7, 0x4DCDE4FF, 0xFFF4F9FF, 0xFFA9BCD6},
            new int[] {0xFFF1F6FC, 0xFFFFFFFF, 0xFFE4EEF9, 0xFFCFDDEE, 0xFF0E1A2B, 0xFF5B6E88},
            new int[] {0xFF16263F, 0xFF0B1424, 0xFF060B15}, 0x557DD3FC, 0.5f, 0f, 0x30FFFFFF, 0.1f, 0.1f,
            new int[] {0xE6122038, 0xF00A1220}, 0xBAE6FD, 0x4DE0F2FE, 0xFF38BDF8, 0xFF818CF8,
            new int[] {0xFF7DD3FC, 0xFFA5B4FC, 0xFF67E8F9, 0xFFE0E7FF});
    static final Skin LOVE = new Skin("love",
            new int[] {0xFF1A0610, 0x26FB7185, 0x33FC8BA0, 0x4DFDA4AF, 0xFFFFF1F4, 0xFFE3A9B8},
            new int[] {0xFFFFF1F4, 0xFFFFFFFF, 0xFFFDE2E8, 0xFFF7C6D1, 0xFF2B0A14, 0xFF8A4B5C},
            new int[] {0xFF3A0C1C, 0xFF1D0711, 0xFF100409}, 0x55F43F5E, 0.15f, 0f, 0x40EC4899, 0.9f, 1f,
            new int[] {0xE6300A18, 0xF018050D}, 0xFDA4AF, 0x4DFECDD3, 0xFFF43F5E, 0xFFEC4899,
            new int[] {0xFFFB7185, 0xFFEC4899, 0xFFFDA4AF, 0xFFC084FC});
    static final Skin PURPLE = new Skin("purple",
            new int[] {0xFF0E0820, 0x26A78BFA, 0x33B49BFB, 0x4DC4B5FD, 0xFFF5F2FF, 0xFFB8ACDB},
            new int[] {0xFFF4F1FD, 0xFFFFFFFF, 0xFFEAE4FB, 0xFFD8CEF5, 0xFF1A1033, 0xFF675B8A},
            new int[] {0xFF221446, 0xFF120A28, 0xFF090515}, 0x558B5CF6, 0.2f, 0f, 0x40D946EF, 0.95f, 0.9f,
            new int[] {0xE61A1038, 0xF00E0820}, 0xC4B5FD, 0x4DDDD6FE, 0xFF8B5CF6, 0xFFD946EF,
            new int[] {0xFFA78BFA, 0xFFE879F9, 0xFF818CF8, 0xFFF0ABFC});
    static final Skin OCEAN = new Skin("ocean",
            new int[] {0xFF021420, 0x2622D3EE, 0x3338DAF0, 0x4D67E8F9, 0xFFEFFCFF, 0xFF9CC4D2},
            new int[] {0xFFEAF8FC, 0xFFFFFFFF, 0xFFDAF1F8, 0xFFBFE3EE, 0xFF052230, 0xFF4D7180},
            new int[] {0xFF04304A, 0xFF02182A, 0xFF010C16}, 0x5506B6D4, 0.5f, 1f, 0x400EA5E9, 0.9f, 0f,
            new int[] {0xE6052638, 0xF0021420}, 0x67E8F9, 0x4DA5F3FC, 0xFF0EA5E9, 0xFF06B6D4,
            new int[] {0xFF22D3EE, 0xFF0EA5E9, 0xFF2DD4BF, 0xFF818CF8});

    // ---- generated from one palette table (gen_themes.py): 30 more styles
    static final Skin SUNSET = new Skin("sunset",
            new int[] {0xFF1A0B12, 0x26FCB880, 0x33FCB880, 0x4DFDC89E, 0xFFFFF4EE, 0xFFE2B2A8},
            new int[] {0xFFFFF7F1, 0xFFFFFFFF, 0xFFFFF2E8, 0xFFFEE5D0, 0xFF2D1A0B, 0xFF8F7C6C},
            new int[] {0xFF3A1E18, 0xFF1A0B12, 0xFF0E060A}, 0x55FB923C, 0.15f, 0f, 0x40F472B6, 0.9f, 1f,
            new int[] {0xE62A1415, 0xF01A0B12}, 0xFDBE8A, 0x4DFED9BB, 0xFFB0662A, 0xFFAB507F,
            new int[] {0xFFFB923C, 0xFFF472B6, 0xFFFACC15, 0xFFC084FC});
    static final Skin FOREST = new Skin("forest",
            new int[] {0xFF06140C, 0x2689EAAC, 0x3389EAAC, 0x4DA4EEC0, 0xFFECFDF3, 0xFF9FC4AD},
            new int[] {0xFFF2FDF6, 0xFFFFFFFF, 0xFFE9FBF0, 0xFFD4F7E1, 0xFF0D2817, 0xFF6F8A78},
            new int[] {0xFF10301C, 0xFF06140C, 0xFF030B07}, 0x554ADE80, 0.85f, 0f, 0x4065A30D, 0.1f, 1f,
            new int[] {0xE60B2214, 0xF006140C}, 0x92EBB3, 0x4DC0F3D3, 0xFF349B5A, 0xFF65A30D,
            new int[] {0xFF4ADE80, 0xFFA3E635, 0xFF2DD4BF, 0xFFFACC15});
    static final Skin DESERT = new Skin("desert",
            new int[] {0xFF1A1208, 0x26F1C389, 0x33F1C389, 0x4DF4D0A4, 0xFFFFF7EA, 0xFFD4B996},
            new int[] {0xFFFDF8F2, 0xFFFFFFFF, 0xFFFCF4E9, 0xFFFAE9D4, 0xFF2A1D0D, 0xFF8C7F6F},
            new int[] {0xFF372611, 0xFF1A1208, 0xFF0E0A04}, 0x55E9A24A, 0.5f, 0f, 0x40B45309, 0.95f, 0.9f,
            new int[] {0xE6281C0D, 0xF01A1208}, 0xF2C792, 0x4DF7DEC0, 0xFFA37134, 0xFFB45309,
            new int[] {0xFFE9A24A, 0xFFC2622D, 0xFFF2CC8F, 0xFFD97706});
    static final Skin GLACIER = new Skin("glacier",
            new int[] {0xFF071624, 0x26AAE2FD, 0x33AAE2FD, 0x4DBEE9FE, 0xFFF0F9FF, 0xFFA8C6DC},
            new int[] {0xFFF6FCFF, 0xFFFFFFFF, 0xFFEFFAFF, 0xFFE0F4FE, 0xFF16262D, 0xFF788890},
            new int[] {0xFF183042, 0xFF071624, 0xFF040C14}, 0x557DD3FC, 0.1f, 0.1f, 0x40BAE6FD, 0.9f, 0.05f,
            new int[] {0xE60F2333, 0xF0071624}, 0xB1E5FD, 0x4DD2F0FE, 0xFF5894B0, 0xFF82A1B1,
            new int[] {0xFF7DD3FC, 0xFFBAE6FD, 0xFF38BDF8, 0xFFE0F2FE});
    static final Skin VOLCANO = new Skin("volcano",
            new int[] {0xFF120505, 0x26F58585, 0x33F58585, 0x4DF7A2A2, 0xFFFFF1EE, 0xFFD6A39B},
            new int[] {0xFFFEF2F2, 0xFFFFFFFF, 0xFFFDE9E9, 0xFFFBD2D2, 0xFF2B0C0C, 0xFF8E6D6D},
            new int[] {0xFF310E0E, 0xFF120505, 0xFF0A0303}, 0x55EF4444, 0.5f, 1f, 0x40F97316, 0.9f, 0f,
            new int[] {0xE6210909, 0xF0120505}, 0xF58F8F, 0x4DF9BEBE, 0xFFEF4444, 0xFFF97316,
            new int[] {0xFFEF4444, 0xFFF97316, 0xFFFBBF24, 0xFFFB7185});
    static final Skin TROPICAL = new Skin("tropical",
            new int[] {0xFF04170F, 0x267BE2BD, 0x337BE2BD, 0x4D9AE9CC, 0xFFECFFF6, 0xFFA3CBB8},
            new int[] {0xFFF1FCF8, 0xFFFFFFFF, 0xFFE7FAF3, 0xFFCEF4E7, 0xFF09261C, 0xFF6B887D},
            new int[] {0xFF0B3122, 0xFF04170F, 0xFF020D08}, 0x5534D399, 0.15f, 0f, 0x40FDE047, 0.9f, 1f,
            new int[] {0xE6072419, 0xF004170F}, 0x85E5C2, 0x4DB8F0DB, 0xFF34D399, 0xFFB19D32,
            new int[] {0xFF34D399, 0xFFFDE047, 0xFFFB7185, 0xFF22D3EE});
    static final Skin THUNDER = new Skin("thunder",
            new int[] {0xFF070B1C, 0x2698C4FC, 0x3398C4FC, 0x4DB0D2FC, 0xFFEEF4FF, 0xFFA2ACD0},
            new int[] {0xFFF4F9FF, 0xFFFFFFFF, 0xFFECF4FE, 0xFFD9E9FE, 0xFF111E2D, 0xFF73808F},
            new int[] {0xFF13213B, 0xFF070B1C, 0xFF04060F}, 0x5560A5FA, 0.85f, 0f, 0x40FACC15, 0.1f, 1f,
            new int[] {0xE60D162C, 0xF0070B1C}, 0xA0C9FC, 0x4DC7E0FD, 0xFF60A5FA, 0xFFAF8F0F,
            new int[] {0xFF60A5FA, 0xFFA78BFA, 0xFFFACC15, 0xFF22D3EE});
    static final Skin MOONLIGHT = new Skin("moonlight",
            new int[] {0xFF080C1C, 0x26DDE4EC, 0x33DDE4EC, 0x4DE5EAF0, 0xFFF1F5FF, 0xFF9AA4C2},
            new int[] {0xFFFBFCFD, 0xFFFFFFFF, 0xFFF9FAFB, 0xFFF3F5F8, 0xFF252628, 0xFF87898B},
            new int[] {0xFF232838, 0xFF080C1C, 0xFF04070F}, 0x55CBD5E1, 0.5f, 0f, 0x406366F1, 0.95f, 0.9f,
            new int[] {0xE6161A2A, 0xF0080C1C}, 0xE0E6ED, 0x4DEDF0F4, 0xFF8E959E, 0xFF6366F1,
            new int[] {0xFFCBD5E1, 0xFF818CF8, 0xFF93C5FD, 0xFFE2E8F0});
    static final Skin SAKURA = new Skin("sakura",
            new int[] {0xFF1C0D15, 0x26FBC6E3, 0x33FBC6E3, 0x4DFCD4EA, 0xFFFFF4F9, 0xFFE0B6C8},
            new int[] {0xFFFFF9FC, 0xFFFFFFFF, 0xFFFEF5FA, 0xFFFEEAF5, 0xFF2D1E26, 0xFF8F8089},
            new int[] {0xFF3B2330, 0xFF1C0D15, 0xFF0F070C}, 0x55F9A8D4, 0.1f, 0.1f, 0x40FBCFE8, 0.9f, 0.05f,
            new int[] {0xE62B1822, 0xF01C0D15}, 0xFBCBE5, 0x4DFDE1F0, 0xFFAE7694, 0xFFB091A2,
            new int[] {0xFFF9A8D4, 0xFFF472B6, 0xFFFDA4AF, 0xFFC4B5FD});
    static final Skin AUTUMN = new Skin("autumn",
            new int[] {0xFF170C05, 0x26F8C060, 0x33F8C060, 0x4DFACE85, 0xFFFFF6EA, 0xFFD6B48E},
            new int[] {0xFFFEF8EE, 0xFFFFFFFF, 0xFFFEF3E2, 0xFFFDE8C4, 0xFF2C1C02, 0xFF8F7E63},
            new int[] {0xFF362006, 0xFF170C05, 0xFF0D0703}, 0x55F59E0B, 0.5f, 1f, 0x40B45309, 0.9f, 0f,
            new int[] {0xE6271605, 0xF0170C05}, 0xF9C56D, 0x4DFCDDAA, 0xFFAC6F08, 0xFFB45309,
            new int[] {0xFFF59E0B, 0xFFEA580C, 0xFFFACC15, 0xFFDC2626});
    static final Skin CYBERPUNK = new Skin("cyberpunk",
            new int[] {0xFF0D0518, 0x26FF78E1, 0x33FF78E1, 0x4DFF97E8, 0xFFFDF2FF, 0xFFC7A3D6},
            new int[] {0xFFFFF0FC, 0xFFFFFFFF, 0xFFFFE6F9, 0xFFFFCDF4, 0xFF2E0826, 0xFF906A88},
            new int[] {0xFF2F0B32, 0xFF0D0518, 0xFF07030D}, 0x55FF2FD1, 0.15f, 0f, 0x4022D3EE, 0.9f, 1f,
            new int[] {0xE61E0825, 0xF00D0518}, 0xFF82E3, 0x4DFFB6EF, 0xFFFF2FD1, 0xFF1894A7,
            new int[] {0xFFFF2FD1, 0xFF22D3EE, 0xFFFACC15, 0xFFA855F7});
    static final Skin MATRIX = new Skin("matrix",
            new int[] {0xFF020A04, 0x266FFF9E, 0x336FFF9E, 0x4D90FFB4, 0xFFEAFFEF, 0xFF86B896},
            new int[] {0xFFF0FFF5, 0xFFFFFFFF, 0xFFE4FFED, 0xFFCAFFDB, 0xFF062E13, 0xFF679075},
            new int[] {0xFF062C12, 0xFF020A04, 0xFF010602}, 0x5522FF6A, 0.85f, 0f, 0x4016A34A, 0.1f, 1f,
            new int[] {0xE6041B0B, 0xF0020A04}, 0x7AFFA6, 0x4DB2FFCB, 0xFF18B24A, 0xFF16A34A,
            new int[] {0xFF22FF6A, 0xFF4ADE80, 0xFFA3E635, 0xFF10B981});
    static final Skin HOLOGRAM = new Skin("hologram",
            new int[] {0xFF0B0A1C, 0x26C6B4FC, 0x33C6B4FC, 0x4DD3C5FC, 0xFFF5F3FF, 0xFFB3AED6},
            new int[] {0xFFF9F7FF, 0xFFFFFFFF, 0xFFF4F1FE, 0xFFEAE3FE, 0xFF1E192D, 0xFF807B8F},
            new int[] {0xFF211C3B, 0xFF0B0A1C, 0xFF06060F}, 0x55A78BFA, 0.5f, 0f, 0x4022D3EE, 0.95f, 0.9f,
            new int[] {0xE616132C, 0xF00B0A1C}, 0xCAB9FC, 0x4DE0D6FD, 0xFF7561AF, 0xFF1894A7,
            new int[] {0xFFA78BFA, 0xFF22D3EE, 0xFFF0ABFC, 0xFF5EEAD4});
    static final Skin QUANTUM = new Skin("quantum",
            new int[] {0xFF090820, 0x26ADB4FA, 0x33ADB4FA, 0x4DC0C6FC, 0xFFF1F0FF, 0xFFABA8D6},
            new int[] {0xFFF6F7FF, 0xFFFFFFFF, 0xFFF0F1FE, 0xFFE1E3FD, 0xFF17192D, 0xFF797B8F},
            new int[] {0xFF1A1A3E, 0xFF090820, 0xFF050412}, 0x55818CF8, 0.1f, 0.1f, 0x40A855F7, 0.9f, 0.05f,
            new int[] {0xE611112F, 0xF0090820}, 0xB3BAFB, 0x4DD3D7FD, 0xFF818CF8, 0xFFA855F7,
            new int[] {0xFF818CF8, 0xFFA855F7, 0xFF38BDF8, 0xFFC084FC});
    static final Skin CIRCUIT = new Skin("circuit",
            new int[] {0xFF030D07, 0x2664D2AD, 0x3364D2AD, 0x4D88DCC0, 0xFFEAFFF5, 0xFF8FBFA6},
            new int[] {0xFFEEFAF6, 0xFFFFFFFF, 0xFFE2F7F0, 0xFFC6EEE1, 0xFF032117, 0xFF648479},
            new int[] {0xFF052518, 0xFF030D07, 0xFF020704}, 0x5510B981, 0.5f, 1f, 0x4084CC16, 0.9f, 0f,
            new int[] {0xE6041910, 0xF0030D07}, 0x70D5B3, 0x4DABE6D3, 0xFF10B981, 0xFF5C8F0F,
            new int[] {0xFF10B981, 0xFF84CC16, 0xFFFBBF24, 0xFF22D3EE});
    static final Skin NEON = new Skin("neon",
            new int[] {0xFF0A0614, 0x26F88296, 0x33F88296, 0x4DFA9FAE, 0xFFFFF2F5, 0xFFC9A9BB},
            new int[] {0xFFFEF2F4, 0xFFFFFFFF, 0xFFFEE8EC, 0xFFFCD1D8, 0xFF2C0B11, 0xFF8E6D72},
            new int[] {0xFF2B0E1E, 0xFF0A0614, 0xFF06030B}, 0x55F43F5E, 0.15f, 0f, 0x4022D3EE, 0.9f, 1f,
            new int[] {0xE61A0A19, 0xF00A0614}, 0xF88C9E, 0x4DFBBCC7, 0xFFF43F5E, 0xFF1894A7,
            new int[] {0xFFF43F5E, 0xFF22D3EE, 0xFFA3E635, 0xFFFACC15});
    static final Skin STEALTH = new Skin("stealth",
            new int[] {0xFF08090B, 0x26B9C3D1, 0x33B9C3D1, 0x4DCAD1DC, 0xFFE7EAEF, 0xFF8B93A0},
            new int[] {0xFFF8F9FA, 0xFFFFFFFF, 0xFFF2F4F6, 0xFFE5E9EE, 0xFF1B1D21, 0xFF7C7F83},
            new int[] {0xFF1C1F23, 0xFF08090B, 0xFF040506}, 0x5594A3B8, 0.85f, 0f, 0x40475569, 0.1f, 1f,
            new int[] {0xE6121417, 0xF008090B}, 0xBFC8D4, 0x4DDADFE6, 0xFF687281, 0xFF475569,
            new int[] {0xFF94A3B8, 0xFF64748B, 0xFFCBD5E1, 0xFFA8A29E});
    static final Skin DIGITAL = new Skin("digital",
            new int[] {0xFF06070F, 0x26F58585, 0x33F58585, 0x4DF7A2A2, 0xFFF4F6FF, 0xFFA4AAC4},
            new int[] {0xFFFEF2F2, 0xFFFFFFFF, 0xFFFDE9E9, 0xFFFBD2D2, 0xFF2B0C0C, 0xFF8E6D6D},
            new int[] {0xFF271016, 0xFF06070F, 0xFF030408}, 0x55EF4444, 0.5f, 0f, 0x403B82F6, 0.95f, 0.9f,
            new int[] {0xE6160B13, 0xF006070F}, 0xF58F8F, 0x4DF9BEBE, 0xFFEF4444, 0xFF3B82F6,
            new int[] {0xFFEF4444, 0xFF22C55E, 0xFF3B82F6, 0xFFEAB308});
    static final Skin GALAXY = new Skin("galaxy",
            new int[] {0xFF0B0720, 0x26B495F9, 0x33B495F9, 0x4DC5AEFA, 0xFFF3F0FF, 0xFFADA7D4},
            new int[] {0xFFF7F4FE, 0xFFFFFFFF, 0xFFF1EBFE, 0xFFE3D8FD, 0xFF19112C, 0xFF7B728F},
            new int[] {0xFF1D133E, 0xFF0B0720, 0xFF060412}, 0x558B5CF6, 0.1f, 0.1f, 0x4060A5FA, 0.9f, 0.05f,
            new int[] {0xE6140D2F, 0xF00B0720}, 0xB99DFA, 0x4DD6C6FC, 0xFF8B5CF6, 0xFF60A5FA,
            new int[] {0xFF8B5CF6, 0xFF60A5FA, 0xFFF0ABFC, 0xFF38BDF8});
    static final Skin NEBULA = new Skin("nebula",
            new int[] {0xFF170820, 0x26F388BD, 0x33F388BD, 0x4DF6A4CC, 0xFFFFF0F9, 0xFFD3A9C8},
            new int[] {0xFFFEF2F8, 0xFFFFFFFF, 0xFFFDE9F3, 0xFFFAD3E7, 0xFF2A0D1C, 0xFF8D6F7D},
            new int[] {0xFF351131, 0xFF170820, 0xFF0D0412}, 0x55EC4899, 0.5f, 1f, 0x40A855F7, 0.9f, 0f,
            new int[] {0xE6260C28, 0xF0170820}, 0xF491C2, 0x4DF8BFDB, 0xFFEC4899, 0xFFA855F7,
            new int[] {0xFFEC4899, 0xFFA855F7, 0xFFF9A8D4, 0xFF818CF8});
    static final Skin ECLIPSE = new Skin("eclipse",
            new int[] {0xFF070605, 0x26FCD571, 0x33FCD571, 0x4DFDDF92, 0xFFFFFBEB, 0xFFC9B98F},
            new int[] {0xFFFFFBF0, 0xFFFFFFFF, 0xFFFFF7E5, 0xFFFEF0CA, 0xFF2D2206, 0xFF8F8468},
            new int[] {0xFF292009, 0xFF070605, 0xFF040303}, 0x55FBBF24, 0.15f, 0f, 0x40F59E0B, 0.9f, 1f,
            new int[] {0xE6181307, 0xF0070605}, 0xFDD97C, 0x4DFEE9B2, 0xFFB08619, 0xFFAC6F08,
            new int[] {0xFFFBBF24, 0xFFFDE68A, 0xFFD97706, 0xFFFB923C});
    static final Skin COSMOS = new Skin("cosmos",
            new int[] {0xFF050A1E, 0x2680AEF9, 0x3380AEF9, 0x4D9DC0FA, 0xFFEEF3FF, 0xFF9BABD0},
            new int[] {0xFFF1F6FE, 0xFFFFFFFF, 0xFFE7F0FE, 0xFFD0E1FD, 0xFF0B172C, 0xFF6C798F},
            new int[] {0xFF0D1B3C, 0xFF050A1E, 0xFF030610}, 0x553B82F6, 0.85f, 0f, 0x401E40AF, 0.1f, 1f,
            new int[] {0xE609122D, 0xF0050A1E}, 0x89B4FA, 0x4DBAD3FC, 0xFF3B82F6, 0xFF1E40AF,
            new int[] {0xFF3B82F6, 0xFF6366F1, 0xFF22D3EE, 0xFFA5B4FC});
    static final Skin CRYSTAL = new Skin("crystal",
            new int[] {0xFF04161A, 0x2676E3D5, 0x3376E3D5, 0x4D96EADF, 0xFFEFFEFB, 0xFF9CCAC4},
            new int[] {0xFFF0FCFB, 0xFFFFFFFF, 0xFFE6FAF7, 0xFFCDF5F0, 0xFF082622, 0xFF6A8984},
            new int[] {0xFF0A3131, 0xFF04161A, 0xFF020C0E}, 0x552DD4BF, 0.5f, 0f, 0x40A5F3FC, 0.95f, 0.9f,
            new int[] {0xE6072326, 0xF004161A}, 0x81E5D9, 0x4DB6F0E9, 0xFF209486, 0xFF74AAB0,
            new int[] {0xFF2DD4BF, 0xFFA5F3FC, 0xFF67E8F9, 0xFF99F6E4});
    static final Skin MYSTIC = new Skin("mystic",
            new int[] {0xFF10061C, 0x26C690FA, 0x33C690FA, 0x4DD4AAFB, 0xFFF8F2FF, 0xFFBBA6CF},
            new int[] {0xFFF9F3FE, 0xFFFFFFFF, 0xFFF5EBFE, 0xFFEAD6FD, 0xFF1E0F2C, 0xFF80718F},
            new int[] {0xFF25113B, 0xFF10061C, 0xFF09030F}, 0x55A855F7, 0.1f, 0.1f, 0x40EAB308, 0.9f, 0.05f,
            new int[] {0xE61B0C2B, 0xF010061C}, 0xCB99FA, 0x4DE1C4FC, 0xFFA855F7, 0xFFA47D06,
            new int[] {0xFFA855F7, 0xFFEAB308, 0xFFC084FC, 0xFFFDE047});
    static final Skin PHOENIX = new Skin("phoenix",
            new int[] {0xFF160704, 0x26FCB880, 0x33FCB880, 0x4DFDC89E, 0xFFFFF5EC, 0xFFDDB39A},
            new int[] {0xFFFFF7F1, 0xFFFFFFFF, 0xFFFFF2E8, 0xFFFEE5D0, 0xFF2D1A0B, 0xFF8F7C6C},
            new int[] {0xFF361A0C, 0xFF160704, 0xFF0C0402}, 0x55FB923C, 0.5f, 1f, 0x40FDE047, 0.9f, 0f,
            new int[] {0xE6261108, 0xF0160704}, 0xFDBE8A, 0x4DFED9BB, 0xFFB0662A, 0xFFB19D32,
            new int[] {0xFFFB923C, 0xFFEF4444, 0xFFFDE047, 0xFFF97316});
    static final Skin DRAGON = new Skin("dragon",
            new int[] {0xFF04140E, 0x2664D2AD, 0x3364D2AD, 0x4D88DCC0, 0xFFECFFF7, 0xFFA0C6B6},
            new int[] {0xFFEEFAF6, 0xFFFFFFFF, 0xFFE2F7F0, 0xFFC6EEE1, 0xFF032117, 0xFF648479},
            new int[] {0xFF062B1E, 0xFF04140E, 0xFF020B08}, 0x5510B981, 0.15f, 0f, 0x40DC2626, 0.9f, 1f,
            new int[] {0xE6052016, 0xF004140E}, 0x70D5B3, 0x4DABE6D3, 0xFF10B981, 0xFFDC2626,
            new int[] {0xFF10B981, 0xFFDC2626, 0xFF34D399, 0xFFF59E0B});
    static final Skin TITANIUM = new Skin("titanium",
            new int[] {0xFF0C0E11, 0x26C6CED7, 0x33C6CED7, 0x4DD4D9E0, 0xFFEEF1F5, 0xFF949EAB},
            new int[] {0xFFF9FAFB, 0xFFFFFFFF, 0xFFF5F6F8, 0xFFEAEDF0, 0xFF1E2023, 0xFF808285},
            new int[] {0xFF22252A, 0xFF0C0E11, 0xFF070809}, 0x55A8B3C1, 0.85f, 0f, 0x406B7A8F, 0.1f, 1f,
            new int[] {0xE6171A1D, 0xF00C0E11}, 0xCBD1DA, 0x4DE1E4E9, 0xFF767D87, 0xFF6B7A8F,
            new int[] {0xFFA8B3C1, 0xFFCBD5E1, 0xFF7C8BA0, 0xFFE2E8F0});
    static final Skin OBSIDIAN = new Skin("obsidian",
            new int[] {0xFF050507, 0x26B4B6C3, 0x33B4B6C3, 0x4DC5C7D1, 0xFFE9EAF0, 0xFF8A8D9C},
            new int[] {0xFFF7F7F9, 0xFFFFFFFF, 0xFFF1F2F4, 0xFFE3E4E9, 0xFF191A1D, 0xFF7B7C7F},
            new int[] {0xFF18181D, 0xFF050507, 0xFF030304}, 0x558B8FA3, 0.5f, 0f, 0x404C4F63, 0.95f, 0.9f,
            new int[] {0xE60E0F12, 0xF0050507}, 0xB9BCC8, 0x4DD6D8DF, 0xFF8B8FA3, 0xFF4C4F63,
            new int[] {0xFF8B8FA3, 0xFFA5A9BF, 0xFF6B6F86, 0xFFC7CAD8});
    static final Skin ROYAL = new Skin("royal",
            new int[] {0xFF14050A, 0x26E3C38B, 0x33E3C38B, 0x4DEAD0A6, 0xFFFFF6EA, 0xFFD2B49A},
            new int[] {0xFFFCF8F2, 0xFFFFFFFF, 0xFFFAF4EA, 0xFFF5E9D4, 0xFF261D0E, 0xFF897F6F},
            new int[] {0xFF2F1B13, 0xFF14050A, 0xFF0B0306}, 0x55D4A24C, 0.1f, 0.1f, 0x409F1239, 0.9f, 0.05f,
            new int[] {0xE621100F, 0xF014050A}, 0xE5C794, 0x4DF0DEC0, 0xFF947135, 0xFF9F1239,
            new int[] {0xFFD4A24C, 0xFFBE123C, 0xFFF3D38B, 0xFFE11D48});
    static final Skin MONOCHROME = new Skin("monochrome",
            new int[] {0xFF0A0A0A, 0x26EEEEEE, 0x33EEEEEE, 0x4DF2F2F2, 0xFFF5F5F5, 0xFF9A9A9A},
            new int[] {0xFFFDFDFD, 0xFFFFFFFF, 0xFFFCFCFC, 0xFFF9F9F9, 0xFF292929, 0xFF8C8C8C},
            new int[] {0xFF292929, 0xFF0A0A0A, 0xFF060606}, 0x55E5E5E5, 0.5f, 1f, 0x40737373, 0.9f, 0f,
            new int[] {0xE6191919, 0xF00A0A0A}, 0xEFEFEF, 0x4DF6F6F6, 0xFFA0A0A0, 0xFF737373,
            new int[] {0xFFE5E5E5, 0xFFA3A3A3, 0xFFD4D4D4, 0xFF8A8A8A});

    // ---- the 40 styles of 0.9.15 (gen_themes2.py)
    static final Skin METRO = new Skin("metro",
            new int[] {0xFF0B0D12, 0x26F8D059, 0x33F8D059, 0x4DFADB80, 0xFFF4F5F7, 0xFF9AA1AD},
            new int[] {0xFFFEFAED, 0xFFFFFFFF, 0xFFFEF6E0, 0xFFFDEEC2, 0xFF2C2100, 0xFF8F8361},
            new int[] {0xFF2C250F, 0xFF0B0D12, 0xFF06070A}, 0x55F5B700, 0.15f, 0f, 0x40E63946, 0.9f, 1f,
            new int[] {0xE61B1911, 0xF00B0D12}, 0xF9D466, 0x4DFCE6A6, 0xFFAC8000, 0xFFE63946,
            new int[] {0xFFF5B700, 0xFFE63946, 0xFF2A9DF4, 0xFF2EC27E});
    static final Skin TOKYO = new Skin("tokyo",
            new int[] {0xFF0D0714, 0x26FF81A1, 0x33FF81A1, 0x4DFF9EB6, 0xFFFFF0F4, 0xFFC2A7BD},
            new int[] {0xFFFFF1F5, 0xFFFFFFFF, 0xFFFFE8EE, 0xFFFFD0DC, 0xFF2E0B14, 0xFF906C75},
            new int[] {0xFF2F0F21, 0xFF0D0714, 0xFF07040B}, 0x55FF3D6E, 0.85f, 0f, 0x408B5CF6, 0.1f, 1f,
            new int[] {0xE61E0B1A, 0xF00D0714}, 0xFF8BA8, 0x4DFFBBCC, 0xFFFF3D6E, 0xFF8B5CF6,
            new int[] {0xFFFF3D6E, 0xFF8B5CF6, 0xFF22D3EE, 0xFFFBBF24});
    static final Skin MANHATTAN = new Skin("manhattan",
            new int[] {0xFF070B16, 0x26F0CC8A, 0x33F0CC8A, 0x4DF4D8A5, 0xFFF6F2EA, 0xFFA8ACB8},
            new int[] {0xFFFDF9F2, 0xFFFFFFFF, 0xFFFCF6E9, 0xFFF9ECD4, 0xFF2A200E, 0xFF8C826F},
            new int[] {0xFF26221D, 0xFF070B16, 0xFF04060C}, 0x55E8B04B, 0.5f, 0f, 0x403B5B92, 0.95f, 0.9f,
            new int[] {0xE617171A, 0xF0070B16}, 0xF1D093, 0x4DF7E3C0, 0xFFA27B34, 0xFF3B5B92,
            new int[] {0xFFE8B04B, 0xFF5B84C4, 0xFFF3D08A, 0xFF9FB4D8});
    static final Skin BAUHAUS = new Skin("bauhaus",
            new int[] {0xFF101010, 0x26EE7E7C, 0x33EE7E7C, 0x4DF29C9A, 0xFFF7F5EF, 0xFFA9A6A0},
            new int[] {0xFFFDF1F1, 0xFFFFFFFF, 0xFFFCE7E7, 0xFFF9CFCF, 0xFF290A0A, 0xFF8C6B6B},
            new int[] {0xFF2E1615, 0xFF101010, 0xFF090909}, 0x55E53935, 0.1f, 0.1f, 0x401E63C8, 0.9f, 0.05f,
            new int[] {0xE61F1313, 0xF0101010}, 0xEF8886, 0x4DF6BAB8, 0xFFE53935, 0xFF1E63C8,
            new int[] {0xFFE53935, 0xFF1E63C8, 0xFFFDD835, 0xFFF5F5F5});
    static final Skin ARTDECO = new Skin("artdeco",
            new int[] {0xFF06120F, 0x26E3CB7D, 0x33E3CB7D, 0x4DEAD79B, 0xFFFBF6E6, 0xFFB8AE8C},
            new int[] {0xFFFCF9F1, 0xFFFFFFFF, 0xFFFAF5E7, 0xFFF5ECCF, 0xFF26200A, 0xFF89816B},
            new int[] {0xFF232815, 0xFF06120F, 0xFF030A08}, 0x55D4AF37, 0.5f, 1f, 0x400F766E, 0.9f, 0f,
            new int[] {0xE6141D12, 0xF006120F}, 0xE5CF87, 0x4DF0E3B9, 0xFF947A26, 0xFF0F766E,
            new int[] {0xFFD4AF37, 0xFF14B8A6, 0xFFF0D77A, 0xFF059669});
    static final Skin CONCRETE = new Skin("concrete",
            new int[] {0xFF121315, 0x26BFC3CB, 0x33BFC3CB, 0x4DCED1D7, 0xFFEEF0F2, 0xFF8F949B},
            new int[] {0xFFF8F9F9, 0xFFFFFFFF, 0xFFF3F4F5, 0xFFE7E9EC, 0xFF1C1D20, 0xFF7E7F81},
            new int[] {0xFF25272B, 0xFF121315, 0xFF0A0A0C}, 0x559CA3AF, 0.15f, 0f, 0x40F97316, 0.9f, 1f,
            new int[] {0xE61C1D20, 0xF0121315}, 0xC4C8CF, 0x4DDCDFE3, 0xFF6D727A, 0xFFF97316,
            new int[] {0xFF9CA3AF, 0xFFF97316, 0xFFD1D5DB, 0xFF6B7280});
    static final Skin VENICE = new Skin("venice",
            new int[] {0xFF07141A, 0x2675CEC5, 0x3375CEC5, 0x4D95D9D2, 0xFFF2FBF8, 0xFF9FBCB8},
            new int[] {0xFFF0FAF9, 0xFFFFFFFF, 0xFFE6F6F4, 0xFFCCEDEA, 0xFF08201E, 0xFF698280},
            new int[] {0xFF0C2A2E, 0xFF07141A, 0xFF040B0E}, 0x552BB3A6, 0.85f, 0f, 0x40D9774A, 0.1f, 1f,
            new int[] {0xE60A1F24, 0xF007141A}, 0x80D1CA, 0x4DB5E4E0, 0xFF2BB3A6, 0xFFD9774A,
            new int[] {0xFF2BB3A6, 0xFFD9774A, 0xFFF2C879, 0xFF7CC4D8});
    static final Skin ALPINE = new Skin("alpine",
            new int[] {0xFF061218, 0x26B6D9EF, 0x33B6D9EF, 0x4DC6E2F2, 0xFFF1F8FC, 0xFFA0B8C4},
            new int[] {0xFFF7FBFD, 0xFFFFFFFF, 0xFFF1F8FC, 0xFFE4F1F9, 0xFF1A2329, 0xFF7C858C},
            new int[] {0xFF192B35, 0xFF061218, 0xFF030A0D}, 0x558EC5E6, 0.5f, 0f, 0x402F8F63, 0.95f, 0.9f,
            new int[] {0xE6101F26, 0xF0061218}, 0xBBDCF0, 0x4DD7EBF6, 0xFF638AA1, 0xFF2F8F63,
            new int[] {0xFF8EC5E6, 0xFF2F8F63, 0xFFE8F4FB, 0xFF5AA7D6});
    static final Skin VHS = new Skin("vhs",
            new int[] {0xFF0C0A14, 0x26FF8DC3, 0x33FF8DC3, 0x4DFFA7D1, 0xFFFBF3FF, 0xFFB9AEC9},
            new int[] {0xFFFFF3F9, 0xFFFFFFFF, 0xFFFFEAF4, 0xFFFFD5E9, 0xFF2E0E1D, 0xFF90707F},
            new int[] {0xFF2E1428, 0xFF0C0A14, 0xFF07060B}, 0x55FF4FA3, 0.1f, 0.1f, 0x4028E0E8, 0.9f, 0.05f,
            new int[] {0xE61D0F1E, 0xF00C0A14}, 0xFF95C8, 0x4DFFC1DF, 0xFFFF4FA3, 0xFF1C9DA2,
            new int[] {0xFFFF4FA3, 0xFF28E0E8, 0xFFFFF176, 0xFF8C7CFF});
    static final Skin ARCADE = new Skin("arcade",
            new int[] {0xFF0A0B1F, 0x26FFE359, 0x33FFE359, 0x4DFFEA80, 0xFFFFFBE6, 0xFFAEB1D3},
            new int[] {0xFFFFFCED, 0xFFFFFFFF, 0xFFFFFAE0, 0xFFFFF5C2, 0xFF2E2600, 0xFF908961},
            new int[] {0xFF2C271B, 0xFF0A0B1F, 0xFF060611}, 0x55FFD400, 0.5f, 1f, 0x403D5AFE, 0.9f, 0f,
            new int[] {0xE61B191D, 0xF00A0B1F}, 0xFFE566, 0x4DFFF0A6, 0xFFB29400, 0xFF3D5AFE,
            new int[] {0xFFFFD400, 0xFF3D5AFE, 0xFFFF1744, 0xFF00E676});
    static final Skin POLAROID = new Skin("polaroid",
            new int[] {0xFF15130F, 0x26F8C393, 0x33F8C393, 0x4DFAD0AC, 0xFFFBF6EC, 0xFFBDB4A4},
            new int[] {0xFFFEF8F3, 0xFFFFFFFF, 0xFFFEF4EB, 0xFFFCE9D7, 0xFF2C1D10, 0xFF8E7F72},
            new int[] {0xFF342719, 0xFF15130F, 0xFF0C0A08}, 0x55F4A259, 0.15f, 0f, 0x405B8E7D, 0.9f, 1f,
            new int[] {0xE6251D14, 0xF015130F}, 0xF8C79B, 0x4DFBDEC5, 0xFFAB713E, 0xFF5B8E7D,
            new int[] {0xFFF4A259, 0xFF5B8E7D, 0xFFE15554, 0xFF3D9AD1});
    static final Skin CASSETTE = new Skin("cassette",
            new int[] {0xFF14100C, 0x26FFB381, 0x33FFB381, 0x4DFFC49E, 0xFFFFF4E8, 0xFFC4AD96},
            new int[] {0xFFFFF7F1, 0xFFFFFFFF, 0xFFFFF1E8, 0xFFFFE3D0, 0xFF2E190B, 0xFF907A6C},
            new int[] {0xFF352113, 0xFF14100C, 0xFF0B0907}, 0x55FF8A3D, 0.85f, 0f, 0x40A86B3C, 0.1f, 1f,
            new int[] {0xE624190F, 0xF014100C}, 0xFFB98B, 0x4DFFD6BB, 0xFFB2612B, 0xFFA86B3C,
            new int[] {0xFFFF8A3D, 0xFFE0B25C, 0xFFC25E2A, 0xFFF6D7A7});
    static final Skin SYNTHWAVE = new Skin("synthwave",
            new int[] {0xFF120724, 0x26FF95DE, 0x33FF95DE, 0x4DFFAEE6, 0xFFFFF0FB, 0xFFC4A6D4},
            new int[] {0xFFFFF4FC, 0xFFFFFFFF, 0xFFFFEBF9, 0xFFFFD8F3, 0xFF2E1125, 0xFF907287},
            new int[] {0xFF33133C, 0xFF120724, 0xFF0A0414}, 0x55FF5CCD, 0.5f, 0f, 0x407B5CFF, 0.95f, 0.9f,
            new int[] {0xE6230D30, 0xF0120724}, 0xFF9DE1, 0x4DFFC6EE, 0xFFFF5CCD, 0xFF7B5CFF,
            new int[] {0xFFFF5CCD, 0xFF7B5CFF, 0xFFFFB84D, 0xFF21D4FD});
    static final Skin VINTAGE = new Skin("vintage",
            new int[] {0xFF16110B, 0x26DBBE94, 0x33DBBE94, 0x4DE4CDAC, 0xFFF8EFDF, 0xFFB9A88C},
            new int[] {0xFFFBF8F3, 0xFFFFFFFF, 0xFFF8F3EB, 0xFFF2E7D7, 0xFF241C10, 0xFF867D72},
            new int[] {0xFF2F2416, 0xFF16110B, 0xFF0C0906}, 0x55C89B5A, 0.1f, 0.1f, 0x407A8B5C, 0.9f, 0.05f,
            new int[] {0xE6221B11, 0xF016110B}, 0xDEC39C, 0x4DECDCC5, 0xFF8C6C3F, 0xFF7A8B5C,
            new int[] {0xFFC89B5A, 0xFF7A8B5C, 0xFFD9B77E, 0xFFA3593B});
    static final Skin PIXEL = new Skin("pixel",
            new int[] {0xFF0C0F14, 0x2695EF95, 0x3395EF95, 0x4DAEF2AE, 0xFFF1FFF1, 0xFFA3B5A3},
            new int[] {0xFFF4FDF4, 0xFFFFFFFF, 0xFFEBFCEB, 0xFFD8F9D8, 0xFF112911, 0xFF728C72},
            new int[] {0xFF172D1E, 0xFF0C0F14, 0xFF07080B}, 0x555CE65C, 0.5f, 1f, 0x409D6BFF, 0.9f, 0f,
            new int[] {0xE6121E19, 0xF00C0F14}, 0x9DF09D, 0x4DC6F6C6, 0xFF40A140, 0xFF9D6BFF,
            new int[] {0xFF5CE65C, 0xFF9D6BFF, 0xFFFFCC33, 0xFFFF6B6B});
    static final Skin DISCO = new Skin("disco",
            new int[] {0xFF120A18, 0x26F5C8FD, 0x33F5C8FD, 0x4DF8D5FE, 0xFFFFF3FE, 0xFFC3B1C8},
            new int[] {0xFFFEF9FF, 0xFFFFFFFF, 0xFFFDF5FF, 0xFFFBEBFE, 0xFF2B1F2D, 0xFF8E8190},
            new int[] {0xFF312138, 0xFF120A18, 0xFF0A060D}, 0x55F0ABFC, 0.15f, 0f, 0x40C0C7D4, 0.9f, 1f,
            new int[] {0xE6221528, 0xF0120A18}, 0xF6CDFD, 0x4DFAE2FE, 0xFFA878B0, 0xFF868B94,
            new int[] {0xFFF0ABFC, 0xFFC0C7D4, 0xFFFDE047, 0xFF67E8F9});
    static final Skin CARBON = new Skin("carbon",
            new int[] {0xFF0A0A0C, 0x26FF8078, 0x33FF8078, 0x4DFF9D98, 0xFFEFF0F2, 0xFF8E929B},
            new int[] {0xFFFFF1F1, 0xFFFFFFFF, 0xFFFFE7E6, 0xFFFFD0CD, 0xFF2E0B09, 0xFF906C6A},
            new int[] {0xFF2C1111, 0xFF0A0A0C, 0xFF060607}, 0x55FF3B30, 0.85f, 0f, 0x405A5F6B, 0.1f, 1f,
            new int[] {0xE61B0D0F, 0xF00A0A0C}, 0xFF8983, 0x4DFFBAB7, 0xFFFF3B30, 0xFF5A5F6B,
            new int[] {0xFFFF3B30, 0xFF8E939E, 0xFFFF7A59, 0xFFC7CBD3});
    static final Skin COPPER = new Skin("copper",
            new int[] {0xFF140C08, 0x26E6A989, 0x33E6A989, 0x4DECBDA4, 0xFFFFF1E8, 0xFFC7A594},
            new int[] {0xFFFCF6F2, 0xFFFFFFFF, 0xFFFAEFE9, 0xFFF6DFD4, 0xFF27160D, 0xFF89786F},
            new int[] {0xFF301C11, 0xFF140C08, 0xFF0B0704}, 0x55D97B4A, 0.5f, 0f, 0x408A4B2E, 0.95f, 0.9f,
            new int[] {0xE622140D, 0xF0140C08}, 0xE8B092, 0x4DF2D1C0, 0xFFD97B4A, 0xFF8A4B2E,
            new int[] {0xFFD97B4A, 0xFFE8A87C, 0xFFB35A33, 0xFFF2C6A0});
    static final Skin CHROME = new Skin("chrome",
            new int[] {0xFF0D0F13, 0x26E4E9EF, 0x33E4E9EF, 0x4DEAEEF3, 0xFFF4F6F9, 0xFF9AA2AE},
            new int[] {0xFFFCFDFD, 0xFFFFFFFF, 0xFFFAFBFC, 0xFFF5F7F9, 0xFF27282A, 0xFF898A8C},
            new int[] {0xFF292C31, 0xFF0D0F13, 0xFF07080A}, 0x55D6DDE7, 0.1f, 0.1f, 0x407B8697, 0.9f, 0.05f,
            new int[] {0xE61B1D22, 0xF00D0F13}, 0xE6EBF1, 0x4DF1F3F7, 0xFF969BA2, 0xFF7B8697,
            new int[] {0xFFD6DDE7, 0xFF9AA6B6, 0xFFEEF2F7, 0xFF6F7C8F});
    static final Skin MARBLE = new Skin("marble",
            new int[] {0xFF121214, 0x26F1EDE7, 0x33F1EDE7, 0x4DF4F2EC, 0xFFF7F5F0, 0xFFA9A59E},
            new int[] {0xFFFDFDFC, 0xFFFFFFFF, 0xFFFCFCFB, 0xFFFAF9F6, 0xFF2A2927, 0xFF8C8B89},
            new int[] {0xFF302F30, 0xFF121214, 0xFF0A0A0B}, 0x55E9E4DA, 0.5f, 1f, 0x40C5A46D, 0.9f, 0f,
            new int[] {0xE6212122, 0xF0121214}, 0xF2EFE9, 0x4DF7F6F2, 0xFFA3A099, 0xFF8A734C,
            new int[] {0xFFE9E4DA, 0xFFC5A46D, 0xFFB9B4AB, 0xFF8F8A82});
    static final Skin VELVET = new Skin("velvet",
            new int[] {0xFF16060C, 0x26D76994, 0x33D76994, 0x4DE08CAD, 0xFFFFEEF5, 0xFFC9A2B4},
            new int[] {0xFFFBEFF4, 0xFFFFFFFF, 0xFFF8E3EB, 0xFFF0C8D8, 0xFF230410, 0xFF856572},
            new int[] {0xFF2E0917, 0xFF16060C, 0xFF0C0307}, 0x55C2185B, 0.15f, 0f, 0x407B1FA2, 0.9f, 1f,
            new int[] {0xE6220712, 0xF016060C}, 0xDA749D, 0x4DEAAEC6, 0xFFC2185B, 0xFF7B1FA2,
            new int[] {0xFFC2185B, 0xFFAB47BC, 0xFFF48FB1, 0xFF880E4F});
    static final Skin CERAMIC = new Skin("ceramic",
            new int[] {0xFF0A1220, 0x267FA9E4, 0x337FA9E4, 0x4D9CBDEA, 0xFFF3F6FB, 0xFFA5B0C2},
            new int[] {0xFFF1F6FC, 0xFFFFFFFF, 0xFFE7EFFA, 0xFFD0DFF5, 0xFF0A1626, 0xFF6B7889},
            new int[] {0xFF112139, 0xFF0A1220, 0xFF060A12}, 0x553A7BD5, 0.85f, 0f, 0x40E9DCC3, 0.1f, 1f,
            new int[] {0xE60D192D, 0xF00A1220}, 0x89B0E6, 0x4DBAD1F0, 0xFF3A7BD5, 0xFFA39A88,
            new int[] {0xFF3A7BD5, 0xFF62B0E8, 0xFFE9DCC3, 0xFF1F4E9A});
    static final Skin AMBER = new Skin("amber",
            new int[] {0xFF140D03, 0x26FFCE59, 0x33FFCE59, 0x4DFFD980, 0xFFFFF8E6, 0xFFCDB48C},
            new int[] {0xFFFFFAED, 0xFFFFFFFF, 0xFFFFF6E0, 0xFFFFEDC2, 0xFF2E2000, 0xFF908261},
            new int[] {0xFF352403, 0xFF140D03, 0xFF0B0702}, 0x55FFB300, 0.5f, 0f, 0x40FF7043, 0.95f, 0.9f,
            new int[] {0xE6241903, 0xF0140D03}, 0xFFD166, 0x4DFFE4A6, 0xFFB27D00, 0xFFFF7043,
            new int[] {0xFFFFB300, 0xFFFF7043, 0xFFFFD54F, 0xFFE65100});
    static final Skin PEARL = new Skin("pearl",
            new int[] {0xFF111218, 0x26F0EBF5, 0x33F0EBF5, 0x4DF4F0F8, 0xFFF8F6FB, 0xFFA8A6B4},
            new int[] {0xFFFDFDFE, 0xFFFFFFFF, 0xFFFCFBFD, 0xFFF9F8FB, 0xFF2A282B, 0xFF8C8A8E},
            new int[] {0xFF2F2F36, 0xFF111218, 0xFF090A0D}, 0x55E8E0F0, 0.1f, 0.1f, 0x40A7C7E7, 0.9f, 0.05f,
            new int[] {0xE6202027, 0xF0111218}, 0xF1ECF6, 0x4DF7F4FA, 0xFFA29DA8, 0xFF758BA2,
            new int[] {0xFFE8E0F0, 0xFFA7C7E7, 0xFFF6C6D8, 0xFFC8E6D4});
    static final Skin VINYL = new Skin("vinyl",
            new int[] {0xFF0B0B0C, 0x26EE7E7C, 0x33EE7E7C, 0x4DF29C9A, 0xFFF5F5F5, 0xFF9B9B9B},
            new int[] {0xFFFDF1F1, 0xFFFFFFFF, 0xFFFCE7E7, 0xFFF9CFCF, 0xFF290A0A, 0xFF8C6B6B},
            new int[] {0xFF2A1112, 0xFF0B0B0C, 0xFF060607}, 0x55E53935, 0.5f, 1f, 0x40FFCA28, 0.9f, 0f,
            new int[] {0xE61A0E0F, 0xF00B0B0C}, 0xEF8886, 0x4DF6BAB8, 0xFFE53935, 0xFFB28D1C,
            new int[] {0xFFE53935, 0xFFFFCA28, 0xFFBDBDBD, 0xFFFF7043});
    static final Skin JAZZ = new Skin("jazz",
            new int[] {0xFF0A0D1A, 0x26E6C484, 0x33E6C484, 0x4DECD2A0, 0xFFF8F3E6, 0xFFA7A9B9},
            new int[] {0xFFFCF9F2, 0xFFFFFFFF, 0xFFFAF4E8, 0xFFF6E9D1, 0xFF271E0C, 0xFF897F6D},
            new int[] {0xFF27221F, 0xFF0A0D1A, 0xFF06070E}, 0x55D9A441, 0.15f, 0f, 0x403F5BA9, 0.9f, 1f,
            new int[] {0xE618181D, 0xF00A0D1A}, 0xE8C88D, 0x4DF2DFBC, 0xFF98732E, 0xFF3F5BA9,
            new int[] {0xFFD9A441, 0xFF6F8FE0, 0xFFF2CF86, 0xFFA65E2E});
    static final Skin BLUES = new Skin("blues",
            new int[] {0xFF050B1A, 0x2681ABFF, 0x3381ABFF, 0x4D9EBEFF, 0xFFEEF4FF, 0xFF98A7C8},
            new int[] {0xFFF1F6FF, 0xFFFFFFFF, 0xFFE8F0FF, 0xFFD0E0FF, 0xFF0B172E, 0xFF6C7890},
            new int[] {0xFF0D1B3A, 0xFF050B1A, 0xFF03060E}, 0x553D7EFF, 0.85f, 0f, 0x401E3A8A, 0.1f, 1f,
            new int[] {0xE609132A, 0xF0050B1A}, 0x8BB2FF, 0x4DBBD2FF, 0xFF3D7EFF, 0xFF1E3A8A,
            new int[] {0xFF3D7EFF, 0xFF60A5FA, 0xFF1D4ED8, 0xFF93C5FD});
    static final Skin OPERA = new Skin("opera",
            new int[] {0xFF160406, 0x26D7656D, 0x33D7656D, 0x4DE0888F, 0xFFFFF1EC, 0xFFCDA39A},
            new int[] {0xFFFBEEEF, 0xFFFFFFFF, 0xFFF8E3E4, 0xFFF0C6C9, 0xFF230306, 0xFF856466},
            new int[] {0xFF2E060A, 0xFF160406, 0xFF0C0203}, 0x55C1121F, 0.5f, 0f, 0x40E0B45C, 0.95f, 0.9f,
            new int[] {0xE6220508, 0xF0160406}, 0xDA7179, 0x4DE9ACB1, 0xFFC1121F, 0xFF9D7E40,
            new int[] {0xFFC1121F, 0xFFE0B45C, 0xFFF28482, 0xFF9D0208});
    static final Skin ELECTRIC = new Skin("electric",
            new int[] {0xFF070A14, 0x2659EEFF, 0x3359EEFF, 0x4D80F2FF, 0xFFEFFDFF, 0xFF9FB3C2},
            new int[] {0xFFEDFDFF, 0xFFFFFFFF, 0xFFE0FCFF, 0xFFC2F9FF, 0xFF00292E, 0xFF618C90},
            new int[] {0xFF062935, 0xFF070A14, 0xFF04060B}, 0x5500E5FF, 0.1f, 0.1f, 0x40FFEA00, 0.9f, 0.05f,
            new int[] {0xE6071924, 0xF0070A14}, 0x66EFFF, 0x4DA6F6FF, 0xFF00A0B2, 0xFFB2A400,
            new int[] {0xFF00E5FF, 0xFFFFEA00, 0xFF2979FF, 0xFF76FF03});
    static final Skin RHYTHM = new Skin("rhythm",
            new int[] {0xFF0B0912, 0x26AA8BFF, 0x33AA8BFF, 0x4DBEA6FF, 0xFFF5F1FF, 0xFFAAA4C2},
            new int[] {0xFFF6F3FF, 0xFFFFFFFF, 0xFFEFEAFF, 0xFFE0D4FF, 0xFF160E2E, 0xFF786F90},
            new int[] {0xFF1B1333, 0xFF0B0912, 0xFF06050A}, 0x557C4DFF, 0.5f, 1f, 0x4000E676, 0.9f, 0f,
            new int[] {0xE6130E23, 0xF00B0912}, 0xB094FF, 0x4DD1C1FF, 0xFF7C4DFF, 0xFF00E676,
            new int[] {0xFF7C4DFF, 0xFF00E676, 0xFFFF4081, 0xFFFFC400});
    static final Skin SAMURAI = new Skin("samurai",
            new int[] {0xFF0E0607, 0x26E47373, 0x33E47373, 0x4DEA9494, 0xFFFBF1EA, 0xFFBFA6A0},
            new int[] {0xFFFCF0F0, 0xFFFFFFFF, 0xFFFAE5E5, 0xFFF5CBCB, 0xFF270707, 0xFF896868},
            new int[] {0xFF2A0B0C, 0xFF0E0607, 0xFF080304}, 0x55D62828, 0.15f, 0f, 0x40F1E3C6, 0.9f, 1f,
            new int[] {0xE61C0809, 0xF00E0607}, 0xE67E7E, 0x4DF1B4B4, 0xFFD62828, 0xFFA99F8B,
            new int[] {0xFFD62828, 0xFFF1E3C6, 0xFF8D0801, 0xFFC9A86A});
    static final Skin STEAMPUNK = new Skin("steampunk",
            new int[] {0xFF120D08, 0x26DBB87F, 0x33DBB87F, 0x4DE4C89C, 0xFFF8EEDD, 0xFFBBA68B},
            new int[] {0xFFFBF7F1, 0xFFFFFFFF, 0xFFF8F2E7, 0xFFF2E5D0, 0xFF241A0A, 0xFF867C6B},
            new int[] {0xFF2B1F0F, 0xFF120D08, 0xFF0A0704}, 0x55C8913A, 0.85f, 0f, 0x407A4A24, 0.1f, 1f,
            new int[] {0xE61F160C, 0xF0120D08}, 0xDEBD89, 0x4DECD8BA, 0xFFC8913A, 0xFF7A4A24,
            new int[] {0xFFC8913A, 0xFFA0623A, 0xFFE3C07A, 0xFF5E7A6A});
    static final Skin NOIR = new Skin("noir",
            new int[] {0xFF08080A, 0x26EFEFEF, 0x33EFEFEF, 0x4DF2F2F2, 0xFFF2F2F2, 0xFF929292},
            new int[] {0xFFFDFDFD, 0xFFFFFFFF, 0xFFFCFCFC, 0xFFF9F9F9, 0xFF292929, 0xFF8C8C8C},
            new int[] {0xFF272729, 0xFF08080A, 0xFF040406}, 0x55E6E6E6, 0.5f, 0f, 0x40B00020, 0.95f, 0.9f,
            new int[] {0xE6181819, 0xF008080A}, 0xF0F0F0, 0x4DF6F6F6, 0xFFA1A1A1, 0xFFB00020,
            new int[] {0xFFE6E6E6, 0xFFB00020, 0xFF9E9E9E, 0xFF5F5F5F});
    static final Skin CASINO = new Skin("casino",
            new int[] {0xFF03140C, 0x266CD290, 0x336CD290, 0x4D8EDCAA, 0xFFEFFBF3, 0xFF9FBFAC},
            new int[] {0xFFEFFAF3, 0xFFFFFFFF, 0xFFE4F7EA, 0xFFC9EED6, 0xFF05210F, 0xFF668470},
            new int[] {0xFF072B16, 0xFF03140C, 0xFF020B07}, 0x551DB954, 0.1f, 0.1f, 0x40F5C542, 0.9f, 0.05f,
            new int[] {0xE6052011, 0xF003140C}, 0x77D598, 0x4DB0E6C3, 0xFF1DB954, 0xFFAC8A2E,
            new int[] {0xFF1DB954, 0xFFF5C542, 0xFFE53935, 0xFFF5F5F5});
    static final Skin LUNAR = new Skin("lunar",
            new int[] {0xFF0A0C11, 0x26DCE1E8, 0x33DCE1E8, 0x4DE4E8EE, 0xFFF2F4F7, 0xFF98A0AD},
            new int[] {0xFFFBFCFD, 0xFFFFFFFF, 0xFFF9F9FB, 0xFFF2F4F7, 0xFF242628, 0xFF86888A},
            new int[] {0xFF25282D, 0xFF0A0C11, 0xFF060709}, 0x55C9D1DC, 0.5f, 1f, 0x405E7FA8, 0.9f, 0f,
            new int[] {0xE6171A1F, 0xF00A0C11}, 0xDFE3EA, 0x4DECEFF3, 0xFF8D929A, 0xFF5E7FA8,
            new int[] {0xFFC9D1DC, 0xFF8FA9C9, 0xFFE6EBF1, 0xFF5E7FA8});
    static final Skin SAFARI = new Skin("safari",
            new int[] {0xFF13110A, 0x26E6C27F, 0x33E6C27F, 0x4DECD09C, 0xFFFBF5E6, 0xFFBBAD8D},
            new int[] {0xFFFCF8F1, 0xFFFFFFFF, 0xFFFAF4E7, 0xFFF6E8D0, 0xFF271D0A, 0xFF897F6B},
            new int[] {0xFF2F2511, 0xFF13110A, 0xFF0A0906}, 0x55D8A13A, 0.15f, 0f, 0x406B8E23, 0.9f, 1f,
            new int[] {0xE6211B0D, 0xF013110A}, 0xE8C789, 0x4DF1DEBA, 0xFF977129, 0xFF6B8E23,
            new int[] {0xFFD8A13A, 0xFF6B8E23, 0xFFC0582C, 0xFFE9CF8C});
    static final Skin ROYALTY = new Skin("royalty",
            new int[] {0xFF100820, 0x26AB82F7, 0x33AB82F7, 0x4DBE9FF8, 0xFFF7F1FF, 0xFFB4A6CF},
            new int[] {0xFFF6F2FE, 0xFFFFFFFF, 0xFFF0E8FD, 0xFFE0D1FC, 0xFF170B2C, 0xFF786D8E},
            new int[] {0xFF1F103D, 0xFF100820, 0xFF090412}, 0x557E3FF2, 0.85f, 0f, 0x40E2B34C, 0.1f, 1f,
            new int[] {0xE6180C2F, 0xF0100820}, 0xB28CF7, 0x4DD2BCFA, 0xFF7E3FF2, 0xFF9E7D35,
            new int[] {0xFF7E3FF2, 0xFFE2B34C, 0xFFB794F6, 0xFFF5D98B});
    static final Skin ALCHEMY = new Skin("alchemy",
            new int[] {0xFF071210, 0x2677D9C5, 0x3377D9C5, 0x4D96E2D2, 0xFFEEFCF8, 0xFF9DBFB7},
            new int[] {0xFFF0FBF9, 0xFFFFFFFF, 0xFFE6F8F4, 0xFFCDF1EA, 0xFF08231E, 0xFF6A8580},
            new int[] {0xFF0C2B25, 0xFF071210, 0xFF040A09}, 0x552EC4A6, 0.5f, 0f, 0x40D4A017, 0.95f, 0.9f,
            new int[] {0xE60A1E1A, 0xF0071210}, 0x82DCCA, 0x4DB6EAE0, 0xFF2EC4A6, 0xFF947010,
            new int[] {0xFF2EC4A6, 0xFFD4A017, 0xFF7EE0C8, 0xFF9B59B6});
    static final Skin COBALT = new Skin("cobalt",
            new int[] {0xFF040A1F, 0x266D96FF, 0x336D96FF, 0x4D8FAEFF, 0xFFEEF3FF, 0xFF97A6CB},
            new int[] {0xFFEFF4FF, 0xFFFFFFFF, 0xFFE4ECFF, 0xFFC9D8FF, 0xFF06112E, 0xFF667290},
            new int[] {0xFF08163E, 0xFF040A1F, 0xFF020611}, 0x551F5EFF, 0.1f, 0.1f, 0x4000B8FF, 0.9f, 0.05f,
            new int[] {0xE606102F, 0xF0040A1F}, 0x799EFF, 0x4DB1C7FF, 0xFF1F5EFF, 0xFF00B8FF,
            new int[] {0xFF1F5EFF, 0xFF00B8FF, 0xFF7AA2FF, 0xFF4DD0E1});
    static final Skin MIRAGE = new Skin("mirage",
            new int[] {0xFF16100F, 0x26F5C5C1, 0x33F5C5C1, 0x4DF8D2D0, 0xFFFFF4F2, 0xFFC9B2AD},
            new int[] {0xFFFEF9F8, 0xFFFFFFFF, 0xFFFDF4F4, 0xFFFBEAE8, 0xFF2B1E1D, 0xFF8E807F},
            new int[] {0xFF352523, 0xFF16100F, 0xFF0C0908}, 0x55F0A6A0, 0.5f, 1f, 0x404FD1C5, 0.9f, 0f,
            new int[] {0xE6251A19, 0xF016100F}, 0xF6CAC6, 0x4DFAE0DE, 0xFFA87470, 0xFF37928A,
            new int[] {0xFFF0A6A0, 0xFF4FD1C5, 0xFFF6D49B, 0xFFB794F4});

    /**
     * Liquid Glass (Glassmorphism 2.0), dark: frosted see-through cards over a deep night with cyan and magenta light,
     * an iridescent edge and a bright top rim (see {@link LiquidGlass}).
     */
    static final Skin LIQUID = new Skin("liquid",
            new int[] {0xFF0B0B1A, 0x26B8C4FF, 0x33B8C4FF, 0x4DC9D2FF, 0xFFF4F6FF, 0xFFA9B0CC},
            new int[] {0xFFEDE8F7, 0xFFFFFFFF, 0xFFF3EFFB, 0xFFDCD3EE, 0xFF1C1830, 0xFF6E6886},
            new int[] {0xFF1A1440, 0xFF0B0B1A, 0xFF07060F}, 0x5522D3EE, 0.1f, 0.05f, 0x50D946EF, 0.95f, 0.95f,
            new int[] {0xE6120F2A, 0xF00B0B1A}, 0xC8D0FF, 0x4DE0E6FF, 0xFF22D3EE, 0xFFA855F7,
            new int[] {0xFF22D3EE, 0xFFA855F7, 0xFFF472B6, 0xFF60A5FA});
    /** Liquid Glass, light: milky glass on a pastel blue, lavender and pink wash. Always light. */
    static final Skin LIQUIDLIGHT = new Skin("liquidlight",
            new int[] {0xFFEDE8F7, 0xFFFFFFFF, 0xFFF3EFFB, 0xFFDCD3EE, 0xFF1C1830, 0xFF6E6886},
            new int[] {0xFFEDE8F7, 0xFFFFFFFF, 0xFFF3EFFB, 0xFFDCD3EE, 0xFF1C1830, 0xFF6E6886},
            new int[] {0xFFCDE3F7, 0xFFE9DDF8, 0xFFF9DDE6}, 0x77FFB4C8, 0.95f, 0.1f, 0x6690C8FF, 0.05f, 0.95f,
            new int[] {0xB3FFFFFF, 0x99F5F0FF}, 0xFFFFFF, 0x99FFFFFF, 0xFF8B7CF6, 0xFFF472B6,
            new int[] {0xFF7C6CF2, 0xFFEC4899, 0xFF0EA5E9, 0xFFF59E0B});

    /** One of the two Liquid Glass styles. */
    static boolean liquid() { return skin == LIQUID || skin == LIQUIDLIGHT; }

    private static final Skin[] SKINS = {LIQUID, LIQUIDLIGHT, AURORA, NATURE, FIRE, ONYX, SUMMER, WINTER, LOVE, PURPLE, OCEAN,
            SUNSET, FOREST, DESERT, GLACIER, VOLCANO, TROPICAL, THUNDER, MOONLIGHT, SAKURA, AUTUMN, CYBERPUNK, MATRIX, HOLOGRAM, QUANTUM, CIRCUIT, NEON, STEALTH, DIGITAL, GALAXY, NEBULA, ECLIPSE, COSMOS, CRYSTAL, MYSTIC, PHOENIX, DRAGON, TITANIUM, OBSIDIAN, ROYAL, MONOCHROME,
            METRO, TOKYO, MANHATTAN, BAUHAUS, ARTDECO, CONCRETE, VENICE, ALPINE, VHS, ARCADE, POLAROID, CASSETTE, SYNTHWAVE, VINTAGE, PIXEL, DISCO, CARBON, COPPER, CHROME, MARBLE, VELVET, CERAMIC, AMBER, PEARL, VINYL, JAZZ, BLUES, OPERA, ELECTRIC, RHYTHM, SAMURAI, STEAMPUNK, NOIR, CASINO, LUNAR, SAFARI, ROYALTY, ALCHEMY, COBALT, MIRAGE};

    /** The accent the user picked: it is used only by Classic; every other style uses its own colours. */
    static int userAccent = 0xFF3DFFA8;

    /** The current styled look, or null for Classic. */
    static Skin skin;
    /** Any styled look (Aurora, Nature, Fire): glass cards, coloured background, the open page in a gradient. */
    static boolean aurora;

    static void style(String name) {
        skin = null;
        for (Skin k : SKINS) if (k.name.equals(name)) skin = k;
        aurora = skin != null;
        // the logo, icons, buttons and charts take the style's colour; the picked accent only in Classic
        accent = skin != null ? skin.stats[0] : userAccent;
    }
    /** "Düz" (flat) cards: no rounded corners anywhere, whatever a widget asks for (clocks, buttons, covers included). */
    static boolean flat() { return "flat".equals(cards); }

    /** A corner radius, or 0 with flat cards. */
    static float corner(float px) { return flat() ? 0 : px; }

    /**
     * Drawn in software: rounded clipping (clipPath) then works on every old tablet's GPU driver, so cards that paint
     * their own background (weather sky, sports pitch) get round corners like the others.
     */
    static void soft(android.view.View v) { v.setLayerType(android.view.View.LAYER_TYPE_SOFTWARE, null); }

    /** Widget cards: "rounded", "glass" or "flat" (square, touching, split by lines). */
    static String cards = "rounded";

    /**
     * Light mode: white cards on a page a shade darker (a touch of the text colour, so a style keeps its hue), and
     * lines dark enough to see, so every card and the menu edge stand out from the background.
     */
    private static void lightContrast() {
        BG = mix(BG | 0xFF000000, TEXT, 0.075f);
        LINE = mix(PANEL | 0xFF000000, TEXT, 0.17f);
    }

    /** Dark mode: card and menu edges a little closer to the card itself, so the lines separate without standing out. */
    private static int darkSoft(int line) { return mix(line | 0xFF000000, PANEL | 0xFF000000, 0.4f); }

    static void theme(boolean isLight) {
        light = isLight;
        if (skin != null) {
            // tinted glass instead of grey, so every widget takes the theme's colour
            int[] c = isLight ? skin.light : skin.dark;
            BG = c[0]; PANEL = c[1]; PANEL2 = c[2]; LINE = c[3]; TEXT = c[4]; MUTED = c[5];
            if (isLight) lightContrast(); else LINE = darkSoft(LINE);
            if (skin == ONYX && !isLight) {
                // Onyx has no greys: black, and every second surface, line and quiet text tinted with the accent
                PANEL2 = mix(0xFF000000, accent, 0.16f);
                LINE = mix(0xFF000000, accent, 0.20f);
                MUTED = mix(0xFFFFFFFF, accent, 0.42f);
                ONYX.tabFrom = mix(0xFF000000, accent, 0.42f);
                ONYX.tabTo = mix(0xFF000000, accent, 0.24f);
            }
            return;
        }
        if (isLight) {
            BG = 0xFFEEF1F6; PANEL = 0xFFFFFFFF; PANEL2 = 0xFFE6EAF1; LINE = 0xFFD3DAE4; TEXT = 0xFF141A23; MUTED = 0xFF5D6979;
            lightContrast();
        } else {
            BG = 0xFF0B0E13; PANEL = 0xFF131821; PANEL2 = 0xFF1A212C; LINE = 0xFF252E3B; TEXT = 0xFFE8EDF3; MUTED = 0xFF8592A3;
            LINE = darkSoft(LINE);
        }
    }
    /** The style's own colour: Aurora blue, Nature green, Fire orange; Classic and Onyx follow the accent. */
    static int hue() { return skin == null ? accent : skin.stats[0]; }

    /** Metric colours: CPU, GPU, RAM, network (each style has its own; Classic: accent, amber, sky, violet). */
    static int stat(int i) {
        if (skin != null) return skin.stats[i & 3];
        switch (i & 3) { case 0: return accent; case 1: return 0xFFFFB020; case 2: return 0xFF4FC3F7; default: return 0xFFB388FF; }
    }

    /** The empty part of a bar or ring: its own colour, faint (never a plain grey). */
    static int track(int color) { return alpha(color, light ? 0.16f : 0.20f); }

    /**
     * A grey from the classic look, turned into the same lightness of the style's own colour in any other style
     * (clock faces, overlays): styled looks have no greys.
     */
    static int grey(int c) {
        if (skin == null) return c;
        int a = c >>> 24, hue = hue();
        float l = lum(c), h = Math.max(0.05f, lum(hue));
        int tinted = l <= h ? mix(0xFF000000, hue, l / h) : mix(hue, 0xFFFFFFFF, (l - h) / Math.max(0.05f, 1 - h));
        int out = mix(c | 0xFF000000, tinted, 0.75f);
        return (a << 24) | (out & 0x00FFFFFF);
    }

    /** A colour dark enough to read on a white card: bright yellows and mints become their deep shade. */
    static int deep(int c) {
        float l = lum(c);
        return l <= 0.36f ? c | 0xFF000000 : mix(c | 0xFF000000, 0xFF000000, Math.min(0.7f, (l - 0.36f) / Math.max(0.01f, l)));
    }

    static float lum(int c) { return (((c >> 16) & 0xFF) + ((c >> 8) & 0xFF) + (c & 0xFF)) / 765f; }

    static final int DANGER = 0xFFFF5D6C;

    /**
     * The round trip to the PC on home Wi-Fi: green under 30 ms, yellow under 80, orange under 150, red above; darkened
     * in light mode so it stays readable on white.
     */
    static int rttColor(int ms) {
        int c = ms < 30 ? 0xFF3DD68C : ms < 80 ? 0xFFF5C518 : ms < 150 ? 0xFFFF8A3D : DANGER;
        return light ? deep(c) : c;
    }
    static final int WARN = 0xFFFFB020;
    static int accent = 0xFF3DFFA8;

    static float density = 1f;

    static int dp(float v) { return Math.round(v * density); }

    static GradientDrawable card() { return card(PANEL, 16, true); }

    /** A widget's card: its colour, corner radius, and a thin border unless the colour is custom. */
    static GradientDrawable card(int color, float radiusDp, boolean border) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(border && cardAlpha < 255 ? alpha(color, cardAlpha / 255f) : color);
        g.setCornerRadius(corner(dp(radiusDp)));
        if (border) g.setStroke(Math.max(1, dp(1)), LINE);
        return g;
    }

    /**
     * A widget's card in the chosen style: rounded (default), glass (see-through, light edge), or flat (square, the
     * cards touching, split by a line at their right and bottom). {@code custom} is the user's own colour or 0.
     */
    static android.graphics.drawable.Drawable widgetCard(int custom, float radiusDp) {
        boolean flat = "flat".equals(cards);
        boolean glass = "glass".equals(cards) || (aurora && !flat);
        if (flat) {
            int fill = custom != 0 ? custom : cardAlpha < 255 ? alpha(PANEL, cardAlpha / 255f) : PANEL;
            if (((fill >>> 24) & 0xFF) < 0xFF) {
                // see-through: a full thin frame (a line layer behind would show through)
                GradientDrawable g = new GradientDrawable();
                g.setColor(fill);
                g.setStroke(Math.max(1, dp(1)), LINE);
                return g;
            }
            GradientDrawable line = new GradientDrawable();
            line.setColor(LINE | 0xFF000000);
            GradientDrawable body = new GradientDrawable();
            body.setColor(fill);
            android.graphics.drawable.LayerDrawable l = new android.graphics.drawable.LayerDrawable(new android.graphics.drawable.Drawable[] {line, body});
            int px = Math.max(1, dp(1));
            l.setLayerInset(1, 0, 0, px, px);
            return l;
        }
        if (liquid() && custom == 0) return new LiquidGlass(dp(Math.max(radiusDp, 22)));
        if (skin == ONYX && custom == 0) {
            // Onyx: a solid black card, big round corners and a hairline edge
            GradientDrawable g = new GradientDrawable();
            g.setColor(cardAlpha < 255 ? alpha(PANEL, Math.max(cardAlpha, 200) / 255f) : PANEL);
            g.setCornerRadius(corner(dp(Math.max(radiusDp, 26))));
            g.setStroke(Math.max(1, dp(1)), LINE);
            return g;
        }
        if (glass && custom == 0) {
            GradientDrawable g;
            if (light) {
                g = new GradientDrawable(GradientDrawable.Orientation.TL_BR, new int[] {0xE6FFFFFF, 0xB3FFFFFF});
                g.setStroke(Math.max(1, dp(1)), LINE);
            } else {
                int base = skin != null ? skin.glass : 0xFFFFFF;
                int a = cardAlpha < 255 ? Math.round(cardAlpha / 255f * 0x40) : 0x30;
                g = new GradientDrawable(GradientDrawable.Orientation.TL_BR, new int[] {(a << 24) | base, ((a / 3) << 24) | base});
                g.setStroke(Math.max(1, dp(1)), skin != null ? skin.glassEdge : 0x30FFFFFF);
            }
            g.setCornerRadius(corner(dp(Math.max(radiusDp, 18))));
            return g;
        }
        return card(custom != 0 ? custom : PANEL, radiusDp, custom == 0);
    }

    /**
     * A Liquid Glass card (Glassmorphism 2.0), drawn cheaply enough for old tablets: no live blur, but a milky
     * see-through fill, a soft sheen from the top left, an iridescent edge (white, cyan, violet, pink) and a bright
     * rim along the top where the light falls. The shaders are made once per size, never per frame.
     */
    static final class LiquidGlass extends android.graphics.drawable.Drawable {
        private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG), sheen = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint edge = new Paint(Paint.ANTI_ALIAS_FLAG), rim = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF r = new RectF(), in = new RectF();
        private final float rad;

        LiquidGlass(float rad) {
            this.rad = rad;
            edge.setStyle(Paint.Style.STROKE);
            rim.setStyle(Paint.Style.STROKE);
            for (Paint p : new Paint[] {fill, sheen, edge, rim}) p.setColor(0xFFFFFFFF); // the shader's alpha counts in full
        }

        @Override protected void onBoundsChange(android.graphics.Rect b) {
            float sw = Math.max(1f, dp(1.2f));
            r.set(b);
            r.inset(sw / 2f, sw / 2f);
            in.set(r);
            in.inset(sw, sw);
            edge.setStrokeWidth(sw);
            rim.setStrokeWidth(sw);
            float w = Math.max(1, r.width()), h = Math.max(1, r.height());
            float k = cardAlpha < 255 ? Math.max(0.6f, cardAlpha / 255f) : 1f; // a wallpaper behind: a little clearer
            int t = glass(light ? 0.80f * k : 0.15f * k), e = glass(light ? 0.52f * k : 0.05f * k);
            fill.setShader(new LinearGradient(r.left, r.top, r.right, r.bottom, t, e, Shader.TileMode.CLAMP));
            sheen.setShader(new RadialGradient(r.left + w * 0.18f, r.top, Math.max(w, h) * 0.75f,
                    alpha(0xFFFFFF, light ? 0.55f : 0.14f), 0x00FFFFFF, Shader.TileMode.CLAMP));
            int[] iris = light
                    ? new int[] {alpha(0xFFFFFF, 1f), alpha(0xC4B5FD, 0.75f), alpha(0xF9A8D4, 0.70f), alpha(0x93C5FD, 0.75f), alpha(0xFFFFFF, 0.95f)}
                    : new int[] {alpha(0xFFFFFF, 0.55f), alpha(0x67E8F9, 0.40f), alpha(0xA78BFA, 0.30f), alpha(0xF472B6, 0.45f), alpha(0xFFFFFF, 0.30f)};
            edge.setShader(new LinearGradient(r.left, r.top, r.right, r.bottom, iris, null, Shader.TileMode.CLAMP));
            rim.setShader(new LinearGradient(0, in.top, 0, in.top + Math.min(h * 0.4f, dp(40)),
                    alpha(0xFFFFFF, light ? 0.95f : 0.45f), 0x00FFFFFF, Shader.TileMode.CLAMP));
        }

        /** The glass's own tint (the style's), at this alpha. */
        private static int glass(float a) { return alpha(skin != null ? skin.glass : 0xFFFFFF, Math.min(1f, a)); }

        @Override public void draw(Canvas c) {
            float cr = corner(rad);
            c.drawRoundRect(r, cr, cr, fill);
            c.drawRoundRect(r, cr, cr, sheen);
            float ci = Math.max(0, cr - edge.getStrokeWidth());
            c.drawRoundRect(in, ci, ci, rim);
            c.drawRoundRect(r, cr, cr, edge);
        }

        @Override public void setAlpha(int a) {}
        @Override public void setColorFilter(android.graphics.ColorFilter f) {}
        @Override public int getOpacity() { return android.graphics.PixelFormat.TRANSLUCENT; }
    }

    /** a → b by t (0…1), colour by colour channel. */
    static int mix(int a, int b, float t) {
        int ar = (a >> 16) & 0xFF, ag = (a >> 8) & 0xFF, ab = a & 0xFF;
        int br = (b >> 16) & 0xFF, bg = (b >> 8) & 0xFF, bb = b & 0xFF;
        return 0xFF000000 | (Math.round(ar + (br - ar) * t) << 16) | (Math.round(ag + (bg - ag) * t) << 8) | Math.round(ab + (bb - ab) * t);
    }

    /** A see-through style colour as it looks on the page: blended over BG by its own alpha (mix() drops alpha). */
    static int solid(int color) { return mix(BG | 0xFF000000, color | 0xFF000000, ((color >>> 24) & 0xFF) / 255f); }

    static int alpha(int color, float a) { return (Math.round(a * 255) << 24) | (color & 0x00FFFFFF); }

    static GradientDrawable round(int color, float radiusDp) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(color);
        g.setCornerRadius(corner(dp(radiusDp)));
        return g;
    }

    static int parseColor(String s, int fallback) {
        try { return Color.parseColor(s); } catch (Exception e) { return fallback; }
    }

    /** Text that does not fit is cut with an ellipsis. */
    static String fit(Paint p, String text, float width) {
        if (text == null) return "";
        if (p.measureText(text) <= width) return text;
        int n = p.breakText(text, true, Math.max(0, width - p.measureText("…")), null);
        return text.substring(0, Math.max(0, n)) + "…";
    }

    // ------------------------------------------------------------------ ring gauge

    static final class Gauge extends View {
        private final Paint track = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint arc = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint value = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint label = new Paint(Paint.ANTI_ALIAS_FLAG);
        /** Its own colour instead of the accent (Aurora's colourful stats); 0 = accent. */
        int tint;
        private final RectF oval = new RectF();
        private final String name;
        private float shown = -1, target = 0;
        private String sub = "";
        private boolean known = false;

        Gauge(Context c, String name) {
            super(c);
            this.name = name;
            track.setStyle(Paint.Style.STROKE);
            track.setStrokeCap(Paint.Cap.ROUND);
            arc.setStyle(Paint.Style.STROKE);
            arc.setStrokeCap(Paint.Cap.ROUND);
            value.setColor(TEXT);
            value.setTextAlign(Paint.Align.CENTER);
            value.setTypeface(Ui.bold);
            label.setColor(MUTED);
            label.setTextAlign(Paint.Align.CENTER);
            label.setTypeface(Ui.bold);
        }

        void set(double percent, String subText) {
            known = percent >= 0;
            target = (float) Math.max(0, Math.min(100, percent));
            if (shown < 0) shown = target;
            sub = subText == null ? "" : subText;
            invalidate();
        }

        @Override protected void onMeasure(int w, int h) {
            int width = MeasureSpec.getSize(w);
            // as tall as the cell allows (a gauge is round), but never taller than it is wide
            int height = MeasureSpec.getMode(h) == MeasureSpec.UNSPECIFIED ? Math.min(width, dp(130)) : Math.min(width, MeasureSpec.getSize(h));
            setMeasuredDimension(width, height);
        }

        @Override protected void onDraw(Canvas c) {
            float size = Math.min(getWidth(), getHeight());
            float stroke = size * 0.085f;
            float cx = getWidth() / 2f, cy = getHeight() / 2f, r = size / 2f - stroke;
            oval.set(cx - r, cy - r, cx + r, cy + r);
            track.setStrokeWidth(stroke);
            int base = tint != 0 ? tint : accent;
            if (light) base = deep(base);
            value.setColor(light ? deep(mix(TEXT, base, 0.25f)) : TEXT);
            label.setColor(light ? mix(MUTED, base, 0.35f) : MUTED);
            track.setColor(track(base));
            arc.setStrokeWidth(stroke);
            c.drawArc(oval, 135, 270, false, track);

            // ease towards the new value (about 250 ms), so the needle never jumps
            if (Math.abs(target - shown) > 0.3f) { shown += (target - shown) * 0.25f; postInvalidateDelayed(16); }
            else shown = target;

            arc.setColor(shown >= 90 ? DANGER : base);
            if (known) c.drawArc(oval, 135, 270 * shown / 100f, false, arc);

            value.setTextSize(size * 0.24f);
            c.drawText(known ? Math.round(shown) + "%" : "–", cx, cy + size * 0.07f, value);
            label.setTextSize(size * 0.11f);
            c.drawText(name, cx, cy - size * 0.17f, label);
            if (sub.length() > 0) {
                label.setTextSize(size * 0.095f);
                c.drawText(fit(label, sub, r * 1.6f), cx, cy + size * 0.27f, label);
            }
        }
    }

    // ------------------------------------------------------------------ a button that acts on touch-down

    interface Press { void onPress(Tile tile); }

    static final int SYM_NONE = 0, SYM_PREV = 1, SYM_PLAY = 2, SYM_PAUSE = 3, SYM_NEXT = 4, SYM_SPEAKER = 5, SYM_MUTED = 6;

    static final class Tile extends View {
        private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint text = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint glyph = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint border = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint shape = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF rect = new RectF();
        private final Rect src = new Rect();
        private final RectF dst = new RectF();
        private final Path path = new Path();

        String id;
        String label = "";
        String letter = "";
        /** A Material icon (see Icons) drawn when there is no picture. */
        String iconName;
        /** Icon left of the label on one line (tabs), instead of above it. */
        boolean inline;
        Bitmap icon;
        /** A game cover filling the whole tile (Games tab). */
        Bitmap cover;
        private android.graphics.BitmapShader coverShader;
        private Bitmap shaderFor;
        private final android.graphics.Matrix coverMatrix = new android.graphics.Matrix();
        private final Paint coverPaint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
        int color = PANEL2;
        /** Colour of the label and the icon. */
        int ink = TEXT;
        /** With a second colour the tile is a diagonal gradient (Aurora's open page). */
        int gradientTo;
        /** Inline mode: icon and label start at the left (Aurora's sidebar). */
        boolean alignLeft;
        int symbol = SYM_NONE;
        float radiusDp = 18;
        /** Icon size relative to the usual (media's next/previous: bigger glyphs on a plain background). */
        float iconScale = 1f;
        /** Shortcut style: a soft glossy gradient of its colour, a framed icon and a light edge. */
        boolean glossy;
        /** The shortcut's program is running on the PC: a small green dot glows in the top right corner. */
        boolean running;
        /** A switch in the tile: -1 none, 0 off, 1 on (label at the left, the switch at the right). */
        int toggle = -1;
        /** The switch's colour when on (0 = accent). */
        int toggleColor;
        private float knob = -1;

        /** Turns the tile into a switch row showing {@code on}, in {@code color} (0 = accent). */
        void setToggle(boolean on, int color) {
            toggle = on ? 1 : 0;
            toggleColor = color;
            invalidate();
        }
        /** > 0: the action needs the finger held this long (power, end app); a bar fills meanwhile. */
        int holdMs;
        private long holdStart;
        private final Runnable holdDone = new Runnable() {
            @Override public void run() {
                if (!pressed || press == null) return;
                holdStart = 0;
                if (haptics) performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
                press.onPress(Tile.this);
                invalidate();
            }
        };
        private boolean pressed;
        private long flashUntil;
        private int flashColor;
        private Press press;

        Tile(Context c) {
            super(c);
            text.setColor(TEXT);
            text.setTextAlign(Paint.Align.CENTER);
            text.setTypeface(Ui.bold);
            glyph.setColor(TEXT);
            glyph.setTextAlign(Paint.Align.CENTER);
            glyph.setTypeface(Ui.bold);
            border.setStyle(Paint.Style.STROKE);
            shape.setColor(TEXT);
            shape.setStyle(Paint.Style.FILL);
            setClickable(true);
            setHapticFeedbackEnabled(true);
        }

        void onPress(Press p) { press = p; }

        /**
         * A second action for a half-second hold (music: ±10 s on next / previous). With one, the normal press waits
         * for the release, so the two never both fire.
         */
        Press longPress;
        private boolean longFired;
        private final Runnable longRun = new Runnable() {
            @Override public void run() {
                longFired = true;
                if (haptics) performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
                if (longPress != null) longPress.onPress(Tile.this);
            }
        };

        void flash(boolean ok) {
            flashColor = ok ? accent : DANGER;
            flashUntil = SystemClock.uptimeMillis() + (ok ? 350 : 900);
            invalidate();
        }

        @Override public boolean onTouchEvent(MotionEvent e) {
            switch (e.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    pressed = true;
                    if (getParent() != null) getParent().requestDisallowInterceptTouchEvent(true);
                    invalidate();
                    if (haptics) performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);
                    if (holdMs > 0) {
                        holdStart = SystemClock.uptimeMillis();
                        postDelayed(holdDone, holdMs);
                    } else if (longPress != null) {
                        longFired = false;
                        postDelayed(longRun, 500);
                    } else if (press != null) {
                        press.onPress(this); // at once, not on release: this is where latency hides
                    }
                    return true;
                case MotionEvent.ACTION_UP:
                case MotionEvent.ACTION_CANCEL:
                    if (longPress != null) {
                        removeCallbacks(longRun);
                        if (!longFired && e.getActionMasked() == MotionEvent.ACTION_UP && press != null) press.onPress(this);
                        longFired = true;
                    }
                    pressed = false;
                    holdStart = 0;
                    removeCallbacks(holdDone);
                    invalidate();
                    return true;
                default:
                    return true;
            }
        }

        @Override protected void onDraw(Canvas c) {
            float w = getWidth(), h = getHeight();
            float inset = pressed ? Math.min(w, h) * 0.04f : 0;
            rect.set(inset, inset, w - inset, h - inset);
            float radius = dp(radiusDp);
            if (glossy) { drawAppIcon(c, w, h); return; }
            if (gradientTo != 0) {
                fill.setShader(new android.graphics.LinearGradient(0, 0, w, h, color, gradientTo, android.graphics.Shader.TileMode.CLAMP));
                fill.setColor(0xFFFFFFFF);
            } else fill.setColor(color);
            if (!glossy) c.drawRoundRect(rect, corner(radius), corner(radius), fill);
            fill.setShader(null);
            if (running && !glossy) {
                // the program is open: a small green dot with a soft, slowly breathing glow, well inside the corner
                float d = Math.max(dp(3.5f), Math.min(w, h) * 0.038f);
                float dx = soft.right - soft.width() * 0.215f, dy = soft.top + soft.height() * 0.215f;
                if (!glossy) { dx = rect.right - d * 4f; dy = rect.top + d * 4f; }
                float t = (SystemClock.uptimeMillis() % 2400) / 2400f;
                float glow = 0.35f + 0.25f * (float) Math.sin(t * Math.PI * 2);
                fill.setShader(new android.graphics.RadialGradient(dx, dy, d * 3f, alpha(0xFF34D399, glow), 0x0034D399, android.graphics.Shader.TileMode.CLAMP));
                c.drawCircle(dx, dy, d * 3f, fill);
                fill.setShader(null);
                fill.setColor(0xFF34D399);
                c.drawCircle(dx, dy, d, fill);
                fill.setColor(0xCCFFFFFF);
                c.drawCircle(dx - d * 0.3f, dy - d * 0.3f, d * 0.32f, fill);
                postInvalidateDelayed(120);
            }
            if (cover != null) {
                if (shaderFor != cover) {
                    coverShader = new android.graphics.BitmapShader(cover, android.graphics.Shader.TileMode.CLAMP, android.graphics.Shader.TileMode.CLAMP);
                    coverPaint.setShader(coverShader);
                    shaderFor = cover;
                }
                // centre-crop the cover into the tile, rounded corners included
                float scale = Math.max(rect.width() / cover.getWidth(), rect.height() / cover.getHeight());
                coverMatrix.setScale(scale, scale);
                coverMatrix.postTranslate(rect.left + (rect.width() - cover.getWidth() * scale) / 2, rect.top + (rect.height() - cover.getHeight() * scale) / 2);
                coverShader.setLocalMatrix(coverMatrix);
                c.drawRoundRect(rect, corner(radius), corner(radius), coverPaint);
            }
            if (pressed && !glossy) { fill.setColor(light ? 0x1A000000 : 0x22FFFFFF); c.drawRoundRect(rect, corner(radius), corner(radius), fill); }
            if (holdStart > 0) {
                // hold progress: a bar growing along the bottom
                float f = Math.min(1f, (SystemClock.uptimeMillis() - holdStart) / (float) holdMs);
                fill.setColor(DANGER);
                c.drawRect(rect.left + radius / 2, rect.bottom - dp(5), rect.left + radius / 2 + (rect.width() - radius) * f, rect.bottom - dp(2), fill);
                postInvalidateDelayed(16);
            }

            long now = SystemClock.uptimeMillis();
            if (now < flashUntil) {
                border.setColor(flashColor);
                border.setStrokeWidth(dp(3));
                float b = dp(1.5f);
                rect.inset(b, b);
                c.drawRoundRect(rect, corner(radius), corner(radius), border);
                postInvalidateDelayed(flashUntil - now);
            }

            float cx = w / 2f;
            text.setColor(ink);
            if (toggle >= 0) { drawToggle(c, w, h); return; }
            boolean hasLabel = cover == null && label != null && label.length() > 0;
            if (inline && hasLabel) {
                // [icon  label] centred on one line
                text.setTextSize(Math.min(dp(15), h * 0.38f));
                float iconSize = Icons.has(iconName) ? h * 0.5f : 0, gap = iconSize > 0 ? dp(8) : 0;
                String t = fit(text, label, w - dp(16) - iconSize - gap);
                float total = iconSize + gap + text.measureText(t), left = alignLeft ? dp(14) : (w - total) / 2;
                if (iconSize > 0) { glyph.setColor(ink); Icons.draw(c, iconName, left + iconSize / 2, h / 2f, iconSize, glyph); }
                text.setTextAlign(Paint.Align.LEFT);
                c.drawText(t, left + iconSize + gap, h / 2f - (text.descent() + text.ascent()) / 2f, text);
                text.setTextAlign(Paint.Align.CENTER);
                return;
            }
            // a soft button lays its icon and label out inside the raised part
            float lw = glossy ? soft.width() : w, lh = glossy ? soft.height() : h, oy = glossy ? soft.top : 0;
            float iconSize = Math.min(lw, lh) * (hasLabel ? 0.40f : 0.46f) * iconScale;
            float iconCy = oy + (hasLabel ? lh * 0.42f : lh / 2f);

            if (symbol != SYM_NONE) {
                drawSymbol(c, cx, iconCy, iconSize);
            } else if (icon != null) {
                src.set(0, 0, icon.getWidth(), icon.getHeight());
                dst.set(cx - iconSize / 2, iconCy - iconSize / 2, cx + iconSize / 2, iconCy + iconSize / 2);
                fill.setColor(0xFFFFFFFF);
                c.drawBitmap(icon, src, dst, fill);
            } else if (cover == null && Icons.has(iconName)) {
                glyph.setColor(glossy ? 0xFFFFFFFF : ink);
                if (glossy) glyph.setShader(iconGradient(cx, iconCy, iconSize));
                Icons.draw(c, iconName, cx, iconCy, iconSize * 0.9f, glyph);
                glyph.setShader(null);
            } else if (letter.length() > 0 && cover == null) {
                fill.setColor(light ? 0x10000000 : 0x14FFFFFF);
                dst.set(cx - iconSize / 2, iconCy - iconSize / 2, cx + iconSize / 2, iconCy + iconSize / 2);
                if (!glossy) c.drawRoundRect(dst, corner(iconSize * 0.25f), corner(iconSize * 0.25f), fill);
                glyph.setTextSize(iconSize * 0.55f);
                if (glossy) { glyph.setColor(0xFFFFFFFF); glyph.setShader(iconGradient(cx, iconCy, iconSize)); }
                c.drawText(letter, cx, iconCy + iconSize * 0.2f, glyph);
                glyph.setShader(null);
                glyph.setColor(ink);
            }

            if (hasLabel) {
                boolean visual = symbol != SYM_NONE || icon != null || letter.length() > 0 || Icons.has(iconName);
                text.setTextSize(visual ? Math.max(dp(10.5f), Math.min(dp(16), Math.min(lw, lh) * 0.11f)) : Math.min(dp(16), lh * 0.36f));
                // label only (OBS buttons, scenes, lists): centred
                float y = visual ? oy + lh * 0.80f : oy + lh / 2f - (text.descent() + text.ascent()) / 2f;
                c.drawText(fit(text, label, lw - dp(14)), cx, y, text);
            }
        }

        private final RectF soft = new RectF(), well = new RectF();

        /**
         * Shortcut buttons as cards: a panel in the style's tones, the icon in the middle and the label under it, a
         * line in the style's colour along the curved bottom edge, and a status dot in the top right corner: green
         * and breathing while the program (or folder, or whatever the shortcut opened) is open, otherwise a deep tone
         * of the style's colour. The corners follow the widget's Köşeler setting (radiusDp).
         */
        private void drawAppIcon(Canvas c, float w, float h) {
            int hue = hue();
            float inset = pressed ? Math.min(w, h) * 0.03f : 0;
            rect.set(inset, inset, w - inset, h - inset);
            float r = corner(Math.min(dp(radiusDp), Math.min(rect.width(), rect.height()) / 2f));
            float line = Math.max(dp(2), Math.min(w, h) * 0.028f);
            fill.setShader(null);
            int card = light ? mix(0xFFFFFFFF, hue, 0.05f) : mix(PANEL, hue, 0.08f);
            // a pale card (e.g. Venice dark, whose panel colour is a light tint): line and symbol a few tones deeper
            boolean pale = lum(card) > 0.55f;
            // the bottom line: the card in the style's colour, then the card itself a little shorter on top of it
            // (no clipPath: old tablets draw it without clipping)
            fill.setColor(pale ? mix(hue, 0xFF000000, 0.35f) : hue);
            c.drawRoundRect(rect, r, r, fill);
            dst.set(rect.left, rect.top, rect.right, rect.bottom - line);
            fill.setColor(pressed ? mix(card, light ? 0xFF000000 : 0xFFFFFFFF, 0.06f) : card);
            c.drawRoundRect(dst, r, r, fill);
            border.setShader(null);
            border.setStrokeWidth(Math.max(1, dp(1)));
            border.setColor(alpha(hue, light ? 0.20f : 0.14f));
            dst.inset(0.5f, 0.5f);
            c.drawRoundRect(dst, r, r, border);

            boolean hasLabel = label != null && label.length() > 0;
            float cx = rect.centerX();
            float s = Math.max(dp(18), Math.min(rect.width() * 0.48f, rect.height() * (hasLabel ? 0.42f : 0.56f)));
            float icy = rect.top + rect.height() * (hasLabel ? 0.41f : 0.5f);
            if (icon != null) {
                src.set(0, 0, icon.getWidth(), icon.getHeight());
                dst.set(cx - s / 2, icy - s / 2, cx + s / 2, icy + s / 2);
                fill.setColor(0xFFFFFFFF);
                c.drawBitmap(icon, src, dst, fill);
            } else {
                // a symbol or letter on a plate of its own colour (the style's colour unless the user picked one)
                dst.set(cx - s / 2, icy - s / 2, cx + s / 2, icy + s / 2);
                float pr = corner(s * 0.26f);
                fill.setColor(mix(card, color, light ? 0.16f : 0.22f));
                c.drawRoundRect(dst, pr, pr, fill);
                int ic = light || pale ? deep(color) : mix(color, 0xFFFFFFFF, 0.15f);
                float is = s * 0.6f * iconScale;
                glyph.setShader(null);
                glyph.setColor(ic);
                if (symbol != SYM_NONE) {
                    int keep = ink;
                    ink = ic;
                    drawSymbol(c, cx, icy, is);
                    ink = keep;
                } else if (Icons.has(iconName)) {
                    Icons.draw(c, iconName, cx, icy, is, glyph);
                } else if (letter.length() > 0) {
                    glyph.setTextSize(is * 0.95f);
                    c.drawText(letter, cx, icy + is * 0.34f, glyph);
                }
            }

            // status dot in the top right corner
            long now = SystemClock.uptimeMillis();
            float d = Math.max(dp(3), Math.min(w, h) * 0.034f);
            float dx = rect.right - Math.max(d * 3.2f, r * 0.55f), dy = rect.top + Math.max(d * 3.2f, r * 0.55f);
            if (running) {
                float t = (now % 2400) / 2400f;
                float breath = 0.5f + 0.5f * (float) Math.sin(t * Math.PI * 2);
                fill.setShader(new android.graphics.RadialGradient(dx, dy, d * 3.2f, alpha(0xFF34D399, 0.15f + 0.45f * breath), 0x0034D399, android.graphics.Shader.TileMode.CLAMP));
                c.drawCircle(dx, dy, d * 3.2f, fill);
                fill.setShader(null);
                fill.setColor(alpha(0xFF34D399, 0.75f + 0.25f * breath));
                c.drawCircle(dx, dy, d, fill);
                postInvalidateDelayed(80);
            } else {
                fill.setColor(light ? mix(hue, 0xFF000000, 0.25f) : mix(hue, 0xFF000000, 0.55f));
                c.drawCircle(dx, dy, d, fill);
            }

            if (now < flashUntil) {
                border.setColor(flashColor);
                border.setStrokeWidth(Math.max(1.5f, dp(2)));
                dst.set(rect);
                dst.inset(dp(1), dp(1));
                c.drawRoundRect(dst, r, r, border);
                postInvalidateDelayed(Math.max(16, flashUntil - now));
            }
            if (holdStart > 0) {
                float f = Math.min(1f, (now - holdStart) / (float) holdMs);
                fill.setColor(DANGER);
                c.drawRect(rect.left + r / 2, rect.bottom - line - dp(4), rect.left + r / 2 + (rect.width() - r) * f, rect.bottom - line - dp(1), fill);
                postInvalidateDelayed(16);
            }

            if (hasLabel) {
                text.setColor(alpha(ink, 0.88f));
                text.setTypeface(Ui.bold);
                text.setTextSize(Math.max(dp(9.5f), Math.min(dp(13), rect.height() * 0.095f)));
                float base = Math.min(rect.bottom - line - dp(6) - text.descent(), icy + s / 2 + dp(8) - text.ascent());
                c.drawText(fit(text, label, rect.width() - dp(10)), cx, base, text);
            }
        }

        /**
         * A compact glass button: a squircle softly tinted with the shortcut's colour (pale in light mode, deep in
         * dark mode), a faint border in the style's colour, and the icon in a gradient of the same colour. A running
         * program turns the border green and makes it breathe; only its brightness changes, never its size.
         */
        private void drawSoftButton(Canvas c, float w, float h) {
            float m = Math.max(dp(3), Math.min(w, h) * 0.04f);
            soft.set(m, m, w - m, h - m);
            float r = corner(Math.min(soft.width(), soft.height()) * 0.28f);
            int tint = color;
            int bg = light ? mix(0xFFFFFFFF, tint, pressed ? 0.20f : 0.12f) : mix(0xFF161D33, tint, pressed ? 0.22f : 0.12f);
            fill.setColor(0xFFFFFFFF);
            fill.setShader(new android.graphics.LinearGradient(soft.left, soft.top, soft.left, soft.bottom,
                    mix(bg, 0xFFFFFFFF, light ? 0.35f : 0.05f), bg, android.graphics.Shader.TileMode.CLAMP));
            c.drawRoundRect(soft, r, r, fill);
            fill.setShader(null);
            // the border: faint in the style's colour, or green and breathing while the program runs
            float bw = Math.max(1.5f, dp(1.6f));
            border.setShader(null);
            border.setStrokeWidth(bw);
            if (running) {
                float t = (SystemClock.uptimeMillis() % 2600) / 2600f;
                float breath = 0.5f + 0.5f * (float) Math.sin(t * Math.PI * 2);
                border.setColor(alpha(0xFF34D399, 0.45f + 0.55f * breath));
                postInvalidateDelayed(90);
            } else border.setColor(alpha(hue(), light ? 0.30f : 0.28f));
            dst.set(soft);
            dst.inset(bw / 2f, bw / 2f);
            c.drawRoundRect(dst, r, r, border);
            // the icon and label are laid out inside the button
            rect.set(soft);
        }

        /** The icon's colours on a glass button: its own colour, lighter at the top left and deeper at the bottom right. */
        private android.graphics.Shader iconGradient(float cx, float cy, float s) {
            int a = color;
            float[] hsv = new float[3];
            android.graphics.Color.colorToHSV(a, hsv);
            hsv[0] = (hsv[0] + 38) % 360;
            int b = android.graphics.Color.HSVToColor(hsv);
            return new android.graphics.LinearGradient(cx - s / 2, cy - s / 2, cx + s / 2, cy + s / 2,
                    mix(a, 0xFFFFFFFF, light ? 0.10f : 0.25f), mix(b, 0xFF000000, light ? 0.12f : 0f), android.graphics.Shader.TileMode.CLAMP);
        }

        /** [label ............ (switch)]: a pill track and a white knob that slides (like phone settings). */
        private void drawToggle(Canvas c, float w, float h) {
            float th = Math.min(dp(28), h * 0.46f), tw = th * 1.72f;
            float right = w - dp(12), left = right - tw, top = (h - th) / 2;
            float target = toggle == 1 ? 1f : 0f;
            if (knob < 0) knob = target;
            if (Math.abs(knob - target) > 0.02f) { knob += (target - knob) * 0.35f; postInvalidateDelayed(16); }
            else knob = target;
            int on = toggleColor != 0 ? toggleColor : accent;
            // the track: faint when off, the colour (a soft gradient) when on
            int offTrack = skin == null ? (light ? 0x26000000 : 0x2EFFFFFF) : track(hue());
            dst.set(left, top, right, top + th);
            fill.setShader(null);
            fill.setColor(offTrack);
            if (knob > 0.5f) {
                fill.setShader(new android.graphics.LinearGradient(left, 0, right, 0, mix(on, 0xFFFFFFFF, 0.18f), on, android.graphics.Shader.TileMode.CLAMP));
            }
            c.drawRoundRect(dst, corner(th / 2), corner(th / 2), fill);
            fill.setShader(null);
            float r = th / 2 - dp(3), kx = left + th / 2 + (tw - th) * knob, ky = top + th / 2;
            fill.setColor(0x33000000);
            c.drawCircle(kx, ky + dp(1.2f), r + dp(0.5f), fill);
            fill.setColor(0xFFFFFFFF);
            c.drawCircle(kx, ky, r, fill);
            // the label (and the icon, if any) at the left
            float x = dp(14);
            if (Icons.has(iconName)) {
                float s = Math.min(h * 0.44f, dp(24));
                glyph.setColor(ink);
                Icons.draw(c, iconName, x + s / 2, h / 2f, s, glyph);
                x += s + dp(10);
            }
            text.setTextSize(Math.min(dp(15), h * 0.32f));
            text.setTextAlign(Paint.Align.LEFT);
            c.drawText(fit(text, label, left - x - dp(8)), x, h / 2f - (text.descent() + text.ascent()) / 2f, text);
            text.setTextAlign(Paint.Align.CENTER);
        }

        private void drawSymbol(Canvas c, float cx, float cy, float s) {
            float u = s / 2;
            path.reset();
            switch (symbol) {
                case SYM_PLAY:
                    path.moveTo(cx - u * 0.55f, cy - u * 0.7f);
                    path.lineTo(cx + u * 0.75f, cy);
                    path.lineTo(cx - u * 0.55f, cy + u * 0.7f);
                    path.close();
                    break;
                case SYM_PAUSE:
                    path.addRect(cx - u * 0.6f, cy - u * 0.65f, cx - u * 0.18f, cy + u * 0.65f, Path.Direction.CW);
                    path.addRect(cx + u * 0.18f, cy - u * 0.65f, cx + u * 0.6f, cy + u * 0.65f, Path.Direction.CW);
                    break;
                case SYM_NEXT:
                case SYM_PREV:
                    float d = symbol == SYM_NEXT ? 1 : -1;
                    path.moveTo(cx - d * u * 0.6f, cy - u * 0.6f);
                    path.lineTo(cx + d * u * 0.35f, cy);
                    path.lineTo(cx - d * u * 0.6f, cy + u * 0.6f);
                    path.close();
                    float bx = cx + d * u * 0.42f;
                    path.addRect(Math.min(bx, bx + d * u * 0.22f), cy - u * 0.6f, Math.max(bx, bx + d * u * 0.22f), cy + u * 0.6f, Path.Direction.CW);
                    break;
                case SYM_SPEAKER:
                case SYM_MUTED:
                    path.moveTo(cx - u * 0.8f, cy - u * 0.28f);
                    path.lineTo(cx - u * 0.4f, cy - u * 0.28f);
                    path.lineTo(cx + u * 0.05f, cy - u * 0.7f);
                    path.lineTo(cx + u * 0.05f, cy + u * 0.7f);
                    path.lineTo(cx - u * 0.4f, cy + u * 0.28f);
                    path.lineTo(cx - u * 0.8f, cy + u * 0.28f);
                    path.close();
                    break;
            }
            shape.setStyle(Paint.Style.FILL);
            shape.setColor(TEXT);
            c.drawPath(path, shape);
            if (symbol == SYM_SPEAKER || symbol == SYM_MUTED) {
                shape.setStyle(Paint.Style.STROKE);
                shape.setStrokeWidth(u * 0.14f);
                shape.setStrokeCap(Paint.Cap.ROUND);
                if (symbol == SYM_MUTED) {
                    shape.setColor(DANGER);
                    c.drawLine(cx + u * 0.3f, cy - u * 0.3f, cx + u * 0.8f, cy + u * 0.3f, shape);
                    c.drawLine(cx + u * 0.8f, cy - u * 0.3f, cx + u * 0.3f, cy + u * 0.3f, shape);
                } else {
                    RectF a = new RectF(cx - u * 0.2f, cy - u * 0.55f, cx + u * 0.75f, cy + u * 0.55f);
                    c.drawArc(a, -45, 90, false, shape);
                }
            }
        }
    }

    // ------------------------------------------------------------------ square tiles in as many columns as fit

    static final class TileGrid extends ViewGroup {
        int minTileDp = 124;
        int gapDp = 12;
        /** Gap between rows; -1: the same as between columns. */
        int rowGapDp = -1;
        /** Tile height / width: 1 for shortcuts, 1.5 for game covers. */
        float aspect = 1f;

        TileGrid(Context c) { super(c); }

        private int rowGap() { return dp(rowGapDp < 0 ? gapDp : rowGapDp); }

        private int columns(int width) {
            int gap = dp(gapDp);
            return Math.max(2, (width + gap) / (dp(minTileDp) + gap));
        }

        @Override protected void onMeasure(int wSpec, int hSpec) {
            int width = MeasureSpec.getSize(wSpec);
            int cols = columns(width);
            int gap = dp(gapDp);
            int size = (width - gap * (cols - 1)) / cols;
            int height = Math.round(size * aspect);
            int rows = (getChildCount() + cols - 1) / cols;
            for (int i = 0; i < getChildCount(); i++)
                getChildAt(i).measure(MeasureSpec.makeMeasureSpec(size, MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(height, MeasureSpec.EXACTLY));
            setMeasuredDimension(width, rows == 0 ? 0 : rows * height + (rows - 1) * rowGap());
        }

        @Override protected void onLayout(boolean changed, int l, int t, int r, int b) {
            int width = r - l;
            int cols = columns(width);
            int gap = dp(gapDp);
            int size = (width - gap * (cols - 1)) / cols;
            int height = Math.round(size * aspect);
            for (int i = 0; i < getChildCount(); i++) {
                int col = i % cols, row = i / cols;
                int x = col * (size + gap), y = row * (height + rowGap());
                getChildAt(i).layout(x, y, x + size, y + height);
            }
        }
    }

    // ------------------------------------------------------------------ volume slider

    interface Change { void onChange(int value, boolean done); }

    static final class Slider extends View {
        private final Paint track = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint knob = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF r = new RectF();
        private int value;
        private boolean dragging;
        private Change change;
        private long lastSent;

        /** Its own colour (0 = accent). */
        int tint;

        Slider(Context c) {
            super(c);
            knob.setColor(0xFFFFFFFF);
        }

        void onChange(Change c) { change = c; }

        /** From the PC; ignored while the finger is on the slider. */
        void set(int v) {
            if (dragging) return;
            value = Math.max(0, Math.min(100, v));
            invalidate();
        }

        @Override protected void onMeasure(int w, int h) {
            setMeasuredDimension(MeasureSpec.getSize(w), dp(40));
        }

        @Override public boolean onTouchEvent(MotionEvent e) {
            float pad = dp(14);
            int v = Math.round(100 * (e.getX() - pad) / Math.max(1, getWidth() - 2 * pad));
            v = Math.max(0, Math.min(100, v));
            switch (e.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    dragging = true;
                    getParent().requestDisallowInterceptTouchEvent(true);
                    // fall through
                case MotionEvent.ACTION_MOVE:
                    value = v;
                    invalidate();
                    long now = SystemClock.uptimeMillis();
                    if (change != null && now - lastSent > 40) { lastSent = now; change.onChange(value, false); }
                    return true;
                case MotionEvent.ACTION_UP:
                case MotionEvent.ACTION_CANCEL:
                    value = v;
                    dragging = false;
                    if (change != null) change.onChange(value, true);
                    invalidate();
                    return true;
            }
            return true;
        }

        @Override protected void onDraw(Canvas c) {
            // a thin rounded track, the filled part in a soft gradient, a white knob with a shadow
            int col = tint != 0 ? tint : accent;
            float pad = dp(14), h = dp(6), cy = getHeight() / 2f;
            r.set(pad, cy - h / 2, getWidth() - pad, cy + h / 2);
            track.setColor(Ui.track(col));
            c.drawRoundRect(r, corner(h), corner(h), track);
            float x = pad + (getWidth() - 2 * pad) * value / 100f;
            fill.setShader(new android.graphics.LinearGradient(pad, 0, Math.max(pad + 1, x), 0, mix(col, 0xFF000000, 0.15f), col, android.graphics.Shader.TileMode.CLAMP));
            r.set(pad, cy - h / 2, x, cy + h / 2);
            c.drawRoundRect(r, corner(h), corner(h), fill);
            float k = dragging ? dp(13) : dp(11);
            if (dragging) { knob.setColor(alpha(col, 0.25f)); c.drawCircle(x, cy, k + dp(7), knob); }
            knob.setColor(0x40000000);
            c.drawCircle(x, cy + dp(1.5f), k, knob);
            knob.setColor(0xFFFFFFFF);
            c.drawCircle(x, cy, k, knob);
        }
    }

    // ------------------------------------------------------------------ thin progress bar (quota)

    static final class Bar extends View {
        private final Paint track = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF r = new RectF();
        private float value;

        /** Its own colour (0 = accent). */
        int tint;
        float heightDp = 10;
        private float shown = -1;

        Bar(Context c) { super(c); }

        void set(double percent) { value = (float) Math.max(0, Math.min(100, percent)); invalidate(); }

        @Override protected void onMeasure(int w, int h) { setMeasuredDimension(MeasureSpec.getSize(w), dp(heightDp)); }

        @Override protected void onDraw(Canvas c) {
            // a rounded track in the bar's own faint colour, the fill a gradient with a light sheen along its top
            float h = getHeight(), w = getWidth();
            if (shown < 0) shown = value;
            if (Math.abs(value - shown) > 0.3f) { shown += (value - shown) * 0.25f; postInvalidateDelayed(16); } else shown = value;
            int col = shown >= 90 ? DANGER : tint != 0 ? tint : accent;
            r.set(0, 0, w, h);
            track.setColor(Ui.track(col));
            c.drawRoundRect(r, corner(h / 2), corner(h / 2), track);
            if (shown <= 0) return;
            float x = Math.max(h, w * shown / 100f);
            fill.setShader(new android.graphics.LinearGradient(0, 0, x, 0, mix(col, 0xFF000000, 0.2f), mix(col, 0xFFFFFFFF, 0.15f), android.graphics.Shader.TileMode.CLAMP));
            r.set(0, 0, x, h);
            c.drawRoundRect(r, corner(h / 2), corner(h / 2), fill);
            fill.setShader(null);
            fill.setColor(0x30FFFFFF);
            r.set(h / 2, h * 0.18f, Math.max(h / 2, x - h / 2), h * 0.42f);
            c.drawRoundRect(r, corner(h * 0.12f), corner(h * 0.12f), fill);
            // a bright cap at the end
            fill.setColor(alpha(0xFFFFFFFF, 0.85f));
            c.drawCircle(x - h / 2, h / 2, h * 0.18f, fill);
        }
    }

    // ------------------------------------------------------------------ the app's logo

    /** Revive Deck's logo: a dark rounded square with a pulse line in the accent colour (as the PC's favicon). */
    static final class Logo extends View {
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path path = new Path();
        private final RectF r = new RectF();

        Logo(Context c) { super(c); }

        @Override protected void onDraw(Canvas c) { paint(c, 0, 0, Math.min(getWidth(), getHeight()), p, path, r); }

        /** The logo in a square of side {@code s} at x, y (also drawn by the About card). */
        static void paint(Canvas c, float x, float y, float s, Paint p, Path path, RectF r) {
            c.save();
            c.translate(x, y);
            float u = s / 40f;
            r.set(u * 2, u * 2, s - u * 2, s - u * 2);
            p.setStyle(Paint.Style.FILL);
            p.setColor(light ? mix(0xFF1A212C, accent, 0.08f) : mix(0xFF0B0E13, accent, 0.10f));
            c.drawRoundRect(r, u * 9, u * 9, p);
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(u * 1.4f);
            p.setColor(alpha(accent, 0.35f));
            c.drawRoundRect(r, u * 9, u * 9, p);
            // 8,22 14,22 17,14 21,28 24,19 27,22 32,22
            float[] pts = {8, 22, 14, 22, 17, 14, 21, 28, 24, 19, 27, 22, 32, 22};
            path.reset();
            path.moveTo(pts[0] * u, pts[1] * u);
            for (int i = 2; i < pts.length; i += 2) path.lineTo(pts[i] * u, pts[i + 1] * u);
            p.setStrokeCap(Paint.Cap.ROUND);
            p.setStrokeJoin(Paint.Join.ROUND);
            p.setStrokeWidth(u * 5.5f);
            p.setColor(alpha(accent, 0.25f));
            c.drawPath(path, p);
            p.setStrokeWidth(u * 3f);
            p.setColor(accent);
            c.drawPath(path, p);
            p.setStyle(Paint.Style.FILL);
            c.restore();
        }
    }

    // ------------------------------------------------------------------ a status badge (the page name toast)

    /** [icon  Name] in a rounded badge: the colour faint behind, a thin edge in it, the icon and name in it. */
    static final class Badge extends View {
        private final Paint bg = new Paint(Paint.ANTI_ALIAS_FLAG), edge = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint ink = new Paint(Paint.ANTI_ALIAS_FLAG), glyph = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF r = new RectF();
        private String text = "", icon;
        private int color = accent;

        Badge(Context c) {
            super(c);
            edge.setStyle(Paint.Style.STROKE);
            ink.setTypeface(Ui.bold);
        }

        void set(String text, String icon, int color) {
            this.text = text == null ? "" : text;
            this.icon = icon;
            this.color = color;
            requestLayout();
            invalidate();
        }

        @Override protected void onMeasure(int w, int h) {
            ink.setTypeface(Ui.bold);
            ink.setTextSize(dp(16));
            float iw = Icons.has(icon) ? dp(20) + dp(8) : 0;
            setMeasuredDimension(Math.round(dp(16) + iw + ink.measureText(text) + dp(18)), dp(42));
        }

        @Override protected void onDraw(Canvas c) {
            float w = getWidth(), h = getHeight(), b = dp(1.2f);
            r.set(b, b, w - b, h - b);
            bg.setColor(alpha(mix(light ? 0xFFFFFFFF : 0xFF000000, color, light ? 0.14f : 0.2f), 0.96f));
            c.drawRoundRect(r, corner(dp(13)), corner(dp(13)), bg);
            edge.setStrokeWidth(b);
            edge.setColor(alpha(color, 0.45f));
            c.drawRoundRect(r, corner(dp(13)), corner(dp(13)), edge);
            int fg = light ? mix(color, 0xFF000000, 0.3f) : mix(color, 0xFFFFFFFF, 0.2f);
            float x = dp(16);
            if (Icons.has(icon)) {
                glyph.setColor(fg);
                Icons.draw(c, icon, x + dp(10), h / 2, dp(20), glyph);
                x += dp(28);
            }
            ink.setColor(fg);
            ink.setTextSize(dp(16));
            c.drawText(text, x, h / 2 - (ink.descent() + ink.ascent()) / 2, ink);
        }
    }

    // ------------------------------------------------------------------ the tablet's own battery

    /** A small battery: outline, fill as full as the battery, a bolt while charging, and the percentage. */
    static final class Battery extends View {
        private final Paint line = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint txt = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF r = new RectF();
        private final Path bolt = new Path();
        int level = -1;
        boolean charging;

        Battery(Context c) {
            super(c);
            line.setStyle(Paint.Style.STROKE);
            txt.setColor(TEXT);
            txt.setTypeface(Ui.bold);
        }

        void set(int level, boolean charging) {
            if (level == this.level && charging == this.charging) return;
            this.level = level;
            this.charging = charging;
            requestLayout();
            invalidate();
        }

        private String label() { return level < 0 ? "" : level + "%"; }

        @Override protected void onMeasure(int w, int h) {
            txt.setTextSize(dp(13));
            setMeasuredDimension(level < 0 ? 0 : Math.round(dp(30) + txt.measureText(label())), dp(20));
        }

        @Override protected void onDraw(Canvas c) {
            if (level < 0) return;
            float h = getHeight(), bw = dp(22), bh = dp(11), top = (h - bh) / 2, sw = Math.max(1, dp(1.4f));
            int color = charging ? accent : level <= 15 ? DANGER : TEXT;
            line.setColor(MUTED);
            line.setStrokeWidth(sw);
            r.set(sw / 2, top, bw, top + bh);
            c.drawRoundRect(r, corner(dp(2.5f)), corner(dp(2.5f)), line);
            fill.setColor(MUTED);
            c.drawRect(bw + dp(1), top + bh * 0.3f, bw + dp(2.6f), top + bh * 0.7f, fill); // the nub
            fill.setColor(color);
            float inner = bw - sw * 2 - dp(1.5f);
            r.set(sw + dp(1), top + sw + dp(1), sw + dp(1) + inner * Math.max(0.06f, level / 100f), top + bh - sw - dp(1));
            c.drawRoundRect(r, corner(dp(1)), corner(dp(1)), fill);
            if (charging) {
                // a bolt over the battery, in the background colour so it reads on the fill
                float cx = bw / 2 + sw / 2, cy = h / 2, s = bh * 0.9f;
                bolt.reset();
                bolt.moveTo(cx + s * 0.10f, cy - s * 0.55f);
                bolt.lineTo(cx - s * 0.32f, cy + s * 0.08f);
                bolt.lineTo(cx - s * 0.02f, cy + s * 0.08f);
                bolt.lineTo(cx - s * 0.10f, cy + s * 0.55f);
                bolt.lineTo(cx + s * 0.32f, cy - s * 0.08f);
                bolt.lineTo(cx + s * 0.02f, cy - s * 0.08f);
                bolt.close();
                fill.setColor(BG);
                c.drawPath(bolt, fill);
            }
            txt.setTextSize(dp(13));
            txt.setColor(level <= 15 && !charging ? DANGER : TEXT);
            c.drawText(label(), bw + dp(7), h / 2 - (txt.descent() + txt.ascent()) / 2, txt);
        }
    }

    // ------------------------------------------------------------------ weather icon from a WMO code

    static final class WeatherIcon extends View {
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF o = new RectF();
        private int code = -1;
        private boolean day = true;

        WeatherIcon(Context c) { super(c); }

        void set(int code, boolean isDay) { this.code = code; this.day = isDay; invalidate(); }

        @Override protected void onDraw(Canvas c) {
            if (code < 0) return;
            float s = Math.min(getWidth(), getHeight()), cx = getWidth() / 2f, cy = getHeight() / 2f;
            boolean clear = code <= 1, partly = code == 2, cloudy = code >= 3;
            if (clear || partly) {
                float sx = partly ? cx - s * 0.14f : cx, sy = partly ? cy - s * 0.12f : cy, r = s * (partly ? 0.17f : 0.22f);
                if (day) {
                    p.setStyle(Paint.Style.FILL);
                    p.setColor(0xFFFFC53D);
                    c.drawCircle(sx, sy, r, p);
                    p.setStyle(Paint.Style.STROKE);
                    p.setStrokeWidth(s * 0.045f);
                    p.setStrokeCap(Paint.Cap.ROUND);
                    for (int i = 0; i < 8; i++) {
                        double a = Math.PI / 4 * i;
                        c.drawLine(sx + (float) Math.cos(a) * r * 1.35f, sy + (float) Math.sin(a) * r * 1.35f,
                                sx + (float) Math.cos(a) * r * 1.75f, sy + (float) Math.sin(a) * r * 1.75f, p);
                    }
                } else {
                    p.setStyle(Paint.Style.FILL);
                    p.setColor(0xFFE8EDF3);
                    c.drawCircle(sx, sy, r, p);
                    p.setColor(BG);
                    c.drawCircle(sx + r * 0.45f, sy - r * 0.3f, r * 0.85f, p);
                }
            }
            if (partly || cloudy) {
                float ccx = partly ? cx + s * 0.06f : cx, ccy = cy + (code >= 45 ? -s * 0.08f : s * 0.02f);
                p.setStyle(Paint.Style.FILL);
                p.setColor(code >= 61 && code != 71 && code < 95 || code >= 80 ? 0xFF9AA7B8 : 0xFFD5DCE6);
                if (code >= 95) p.setColor(0xFF7D8796);
                c.drawCircle(ccx - s * 0.14f, ccy + s * 0.02f, s * 0.13f, p);
                c.drawCircle(ccx + s * 0.02f, ccy - s * 0.06f, s * 0.18f, p);
                c.drawCircle(ccx + s * 0.19f, ccy + s * 0.04f, s * 0.12f, p);
                o.set(ccx - s * 0.27f, ccy + s * 0.02f, ccx + s * 0.31f, ccy + s * 0.15f);
                c.drawRoundRect(o, corner(s * 0.06f), corner(s * 0.06f), p);
                float by = ccy + s * 0.22f;
                p.setStrokeCap(Paint.Cap.ROUND);
                if (code >= 45 && code <= 48) {
                    p.setStyle(Paint.Style.STROKE);
                    p.setStrokeWidth(s * 0.04f);
                    p.setColor(0xFF9AA7B8);
                    c.drawLine(ccx - s * 0.25f, by, ccx + s * 0.25f, by, p);
                    c.drawLine(ccx - s * 0.18f, by + s * 0.09f, ccx + s * 0.3f, by + s * 0.09f, p);
                } else if ((code >= 71 && code <= 77) || code == 85 || code == 86) {
                    p.setStyle(Paint.Style.FILL);
                    p.setColor(0xFFFFFFFF);
                    for (int i = -1; i <= 1; i++) c.drawCircle(ccx + i * s * 0.14f, by + (i == 0 ? s * 0.07f : 0), s * 0.035f, p);
                } else if (code >= 95) {
                    p.setStyle(Paint.Style.FILL);
                    p.setColor(0xFFFFC53D);
                    android.graphics.Path z = new android.graphics.Path();
                    z.moveTo(ccx + s * 0.02f, by - s * 0.06f);
                    z.lineTo(ccx - s * 0.08f, by + s * 0.1f);
                    z.lineTo(ccx + s * 0.01f, by + s * 0.1f);
                    z.lineTo(ccx - s * 0.05f, by + s * 0.24f);
                    z.lineTo(ccx + s * 0.11f, by + s * 0.04f);
                    z.lineTo(ccx + s * 0.02f, by + s * 0.04f);
                    z.close();
                    c.drawPath(z, p);
                } else if (code >= 51) {
                    p.setStyle(Paint.Style.STROKE);
                    p.setStrokeWidth(s * 0.035f);
                    p.setColor(0xFF4FC3F7);
                    for (int i = -1; i <= 1; i++) {
                        float x = ccx + i * s * 0.13f;
                        c.drawLine(x + s * 0.03f, by - s * 0.02f, x - s * 0.02f, by + s * 0.1f, p);
                    }
                }
            }
        }
    }

    // ------------------------------------------------------------------ a page: widgets on a cols × rows grid

    static final class PageView extends ViewGroup {
        int cols = 8, rows = 5;
        int gapDp = 12;

        /** Where a widget sits, in cells. */
        static final class Cell extends ViewGroup.LayoutParams {
            final int x, y, w, h;
            Cell(int x, int y, int w, int h) {
                super(MATCH_PARENT, MATCH_PARENT);
                this.x = x; this.y = y; this.w = Math.max(1, w); this.h = Math.max(1, h);
            }
        }

        PageView(Context c) {
            super(c);
            slop = android.view.ViewConfiguration.get(c).getScaledTouchSlop();
        }

        // ---- swiping between pages: a sideways swipe anywhere a widget does not use the touch itself
        // (tiles, sliders and the touchpad keep it: they act on touch-down)
        interface Swipe { void onSwipe(int direction); }
        Swipe swipe;
        /** Holding an empty spot (menu hidden): turns the swipe lock on or off. */
        Runnable longPress;
        /** Two quick taps on an empty spot (menu hidden): opens the tablet menu. */
        Runnable doubleTap;
        /** Swipe lock: no page change by swiping, so sliders and the like get every drag. */
        boolean locked;
        private long lastTapAt;
        private float lastTapX, lastTapY;
        private final Runnable fireLong = new Runnable() {
            @Override public void run() { if (longPress != null && !swiping) { performHapticFeedback(HapticFeedbackConstants.LONG_PRESS); longPress.run(); } }
        };
        private final int slop;
        private float downX, downY;
        private long downAt;
        private boolean swiping;

        @Override public boolean onInterceptTouchEvent(MotionEvent e) {
            switch (e.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    downX = e.getX(); downY = e.getY(); downAt = e.getEventTime(); swiping = false;
                    return false;
                case MotionEvent.ACTION_MOVE:
                    if (locked) return false;
                    float dx = e.getX() - downX, dy = e.getY() - downY;
                    if (Math.abs(dx) > slop * 2 && Math.abs(dx) > Math.abs(dy) * 1.5f) { swiping = true; return true; }
                    return false;
                default:
                    return false;
            }
        }

        @Override public boolean onTouchEvent(MotionEvent e) {
            switch (e.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    downX = e.getX(); downY = e.getY(); downAt = e.getEventTime(); swiping = false;
                    if (longPress != null) postDelayed(fireLong, 700);
                    return swipe != null || longPress != null || doubleTap != null;
                case MotionEvent.ACTION_MOVE:
                    float mx = e.getX() - downX, my = e.getY() - downY;
                    if (Math.abs(mx) > slop || Math.abs(my) > slop) removeCallbacks(fireLong);
                    if (!locked && !swiping && Math.abs(mx) > slop * 2 && Math.abs(mx) > Math.abs(my) * 1.5f) swiping = true;
                    if (swiping) setTranslationX(mx * 0.35f); // the page follows the finger a little
                    return true;
                case MotionEvent.ACTION_UP:
                    removeCallbacks(fireLong);
                    float dx = e.getX() - downX, dy = e.getY() - downY;
                    long ms = Math.max(1, e.getEventTime() - downAt);
                    boolean far = Math.abs(dx) > getWidth() * 0.18f, fast = Math.abs(dx) / ms > 0.6f * density && Math.abs(dx) > dp(40);
                    if (swiping && swipe != null && (far || fast) && Math.abs(dx) > Math.abs(dy)) swipe.onSwipe(dx < 0 ? 1 : -1);
                    else animate().translationX(0).setDuration(150).start();
                    if (doubleTap != null && !swiping && ms < 300 && Math.abs(dx) < slop && Math.abs(dy) < slop) {
                        long now = e.getEventTime();
                        if (now - lastTapAt < 350 && Math.abs(e.getX() - lastTapX) < dp(40) && Math.abs(e.getY() - lastTapY) < dp(40)) { lastTapAt = 0; doubleTap.run(); }
                        else { lastTapAt = now; lastTapX = e.getX(); lastTapY = e.getY(); }
                    }
                    swiping = false;
                    return true;
                case MotionEvent.ACTION_CANCEL:
                    removeCallbacks(fireLong);
                    animate().translationX(0).setDuration(150).start();
                    swiping = false;
                    return true;
            }
            return true;
        }

        @Override protected boolean checkLayoutParams(ViewGroup.LayoutParams p) { return p instanceof Cell; }

        private float cellW(int width) { return (width - dp(gapDp) * (cols - 1f)) / cols; }
        private float cellH(int height) { return (height - dp(gapDp) * (rows - 1f)) / rows; }

        @Override protected void onMeasure(int wSpec, int hSpec) {
            int width = MeasureSpec.getSize(wSpec), height = MeasureSpec.getSize(hSpec);
            float cw = cellW(width), ch = cellH(height);
            int gap = dp(gapDp);
            for (int i = 0; i < getChildCount(); i++) {
                View v = getChildAt(i);
                Cell c = (Cell) v.getLayoutParams();
                int w = Math.round(cw * c.w + gap * (c.w - 1)), h = Math.round(ch * c.h + gap * (c.h - 1));
                v.measure(MeasureSpec.makeMeasureSpec(Math.max(0, w), MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(Math.max(0, h), MeasureSpec.EXACTLY));
            }
            setMeasuredDimension(width, height);
        }

        @Override protected void onLayout(boolean changed, int l, int t, int r, int b) {
            float cw = cellW(r - l), ch = cellH(b - t);
            int gap = dp(gapDp);
            for (int i = 0; i < getChildCount(); i++) {
                View v = getChildAt(i);
                Cell c = (Cell) v.getLayoutParams();
                int x = Math.round(c.x * (cw + gap)), y = Math.round(c.y * (ch + gap));
                v.layout(x, y, x + v.getMeasuredWidth(), y + v.getMeasuredHeight());
            }
        }
    }

    // ------------------------------------------------------------------ history line chart

    static final class Chart extends View {
        private final Paint line = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint area = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint grid = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path path = new Path();
        float[] values = new float[0];
        float max = 100;
        /** Its own colour (0 = accent). */
        int tint;

        Chart(Context c) { super(c); }

        void set(float[] v, float maxValue) { values = v; max = Math.max(1e-3f, maxValue); invalidate(); }

        @Override protected void onDraw(Canvas c) {
            history(c, 0, 0, getWidth(), getHeight(), values, max, tint != 0 ? tint : accent, line, area, grid, path);
        }
    }

    /**
     * A smooth history curve in {@code col}: faint guide lines, the area under the curve fading down, a soft glow
     * under the line, and a dot with a halo on the newest value.
     */
    static void history(Canvas c, float l, float t, float r, float b, float[] v, float max, int col, Paint line, Paint area, Paint grid, Path path) {
        float w = r - l, h = b - t;
        grid.setStyle(Paint.Style.STROKE);
        grid.setStrokeWidth(1);
        grid.setColor(alpha(col, light ? 0.14f : 0.12f));
        for (int i = 1; i < 4; i++) c.drawLine(l, t + h * i / 4f, r, t + h * i / 4f, grid);
        if (v.length < 2) return;
        float step = (w - dp(9)) / (v.length - 1);
        path.reset();
        float px = 0, py = 0;
        for (int i = 0; i < v.length; i++) {
            float x = l + i * step, y = b - h * Math.max(0f, Math.min(1f, v[i] / max)) * 0.92f;
            if (i == 0) path.moveTo(x, y);
            else { float mx = (px + x) / 2; path.cubicTo(mx, py, mx, y, x, y); }
            px = x; py = y;
        }
        line.setStyle(Paint.Style.STROKE);
        line.setStrokeJoin(Paint.Join.ROUND);
        line.setStrokeCap(Paint.Cap.ROUND);
        line.setStrokeWidth(dp(7));
        line.setColor(alpha(col, 0.16f));
        c.drawPath(path, line);
        line.setStrokeWidth(dp(2.5f));
        line.setColor(col);
        c.drawPath(path, line);
        float lastX = px, lastY = py;
        path.lineTo(lastX, b);
        path.lineTo(l, b);
        path.close();
        area.setStyle(Paint.Style.FILL);
        area.setShader(new android.graphics.LinearGradient(0, t, 0, b, alpha(col, light ? 0.30f : 0.42f), alpha(col, 0f), android.graphics.Shader.TileMode.CLAMP));
        c.drawPath(path, area);
        area.setShader(null);
        area.setColor(alpha(col, 0.25f));
        c.drawCircle(lastX, lastY, dp(8), area);
        area.setColor(col);
        c.drawCircle(lastX, lastY, dp(4), area);
        area.setColor(0xFFFFFFFF);
        c.drawCircle(lastX, lastY, dp(1.6f), area);
    }

    // ------------------------------------------------------------------ analog clock face

    static final class Analog extends View {
        boolean seconds = true;
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        java.util.TimeZone zone = java.util.TimeZone.getDefault();

        Analog(Context c) { super(c); p.setStrokeCap(Paint.Cap.ROUND); }

        @Override protected void onDraw(Canvas c) {
            float cx = getWidth() / 2f, cy = getHeight() / 2f, r = Math.min(cx, cy) - dp(4);
            p.setStyle(Paint.Style.FILL);
            p.setColor(PANEL2);
            c.drawCircle(cx, cy, r, p);
            p.setColor(MUTED);
            for (int i = 0; i < 12; i++) {
                double a = Math.PI * 2 * i / 12;
                float len = i % 3 == 0 ? r * 0.14f : r * 0.07f;
                p.setStrokeWidth(i % 3 == 0 ? dp(3) : dp(1.5f));
                c.drawLine(cx + (float) Math.sin(a) * (r - len - dp(4)), cy - (float) Math.cos(a) * (r - len - dp(4)),
                        cx + (float) Math.sin(a) * (r - dp(4)), cy - (float) Math.cos(a) * (r - dp(4)), p);
            }
            java.util.Calendar t = java.util.Calendar.getInstance(zone);
            float sec = t.get(java.util.Calendar.SECOND), min = t.get(java.util.Calendar.MINUTE) + sec / 60f;
            float hour = t.get(java.util.Calendar.HOUR) + min / 60f;
            hand(c, cx, cy, hour / 12f, r * 0.5f, dp(6), TEXT);
            hand(c, cx, cy, min / 60f, r * 0.75f, dp(4), TEXT);
            if (seconds) hand(c, cx, cy, sec / 60f, r * 0.82f, dp(1.5f), accent);
            p.setStyle(Paint.Style.FILL);
            p.setColor(accent);
            c.drawCircle(cx, cy, dp(4), p);
        }

        private void hand(Canvas c, float cx, float cy, float turn, float len, float width, int color) {
            double a = Math.PI * 2 * turn;
            p.setColor(color);
            p.setStrokeWidth(width);
            c.drawLine(cx, cy, cx + (float) Math.sin(a) * len, cy - (float) Math.cos(a) * len, p);
        }
    }

    // ------------------------------------------------------------------ moon drawn to its phase

    static final class Moon extends View {
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF o = new RectF();
        /** 0 = new, 0.5 = full, 1 = new again. */
        double phase;

        Moon(Context c) { super(c); }

        @Override protected void onDraw(Canvas c) {
            float cx = getWidth() / 2f, cy = getHeight() / 2f, r = Math.min(cx, cy) - dp(2);
            p.setStyle(Paint.Style.FILL);
            p.setColor(0xFF2A3442);
            c.drawCircle(cx, cy, r, p);
            // lit part: a half disc plus/minus an ellipse whose width follows the phase
            p.setColor(0xFFE8EDF3);
            boolean waxing = phase < 0.5;
            float k = (float) Math.cos(phase * 2 * Math.PI); // 1 new, -1 full
            Path lit = new Path();
            o.set(cx - r, cy - r, cx + r, cy + r);
            lit.addArc(o, waxing ? -90 : 90, 180);
            float ew = Math.abs(k) * r;
            o.set(cx - ew, cy - r, cx + ew, cy + r);
            Path ell = new Path();
            ell.addOval(o, Path.Direction.CW);
            c.save();
            c.drawPath(lit, p);
            if (k > 0) { p.setColor(0xFF2A3442); c.drawPath(ell, p); } // crescent: cut the ellipse out
            else { p.setColor(0xFFE8EDF3); c.drawPath(ell, p); }     // gibbous: add it
            c.restore();
        }
    }
}
