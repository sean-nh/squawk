package com.walkie.talkie;

/** Field-radio palette. The accent and its tinted surfaces change with the chosen skin. */
final class Theme {
    static final String[] NAMES = {"Amber", "Ice", "Violet"};
    private static final int[] ACCENTS = {0xFFFFB000, 0xFF35D6F5, 0xFFB794FF};
    private static final int[] BACKGROUNDS = {0xFF0E1110, 0xFF0B1015, 0xFF100E16};
    private static final int[] PANELS = {0xFF1A201E, 0xFF141D25, 0xFF1C1927};
    private static final int[] EDGES = {0xFF2E3A36, 0xFF263744, 0xFF342E48};

    static final int TEXT = 0xFFF2EFE6;
    static final int MUTED = 0xFF93A09C;
    static final int GREEN = 0xFF3DDC84;
    static final int RED = 0xFFFF4D3D;
    static final int OFF = 0xFF59646A;

    static int ACCENT = ACCENTS[0];
    static int BACKGROUND = BACKGROUNDS[0];
    static int PANEL = PANELS[0];
    static int EDGE = EDGES[0];

    static void use(int skin) {
        int i = skin >= 0 && skin < NAMES.length ? skin : 0;
        ACCENT = ACCENTS[i];
        BACKGROUND = BACKGROUNDS[i];
        PANEL = PANELS[i];
        EDGE = EDGES[i];
    }

    static int accentOf(int skin) {
        return ACCENTS[skin];
    }

    static int alpha(int color, int alpha) {
        return (color & 0x00FFFFFF) | (alpha << 24);
    }

    /** Blends two opaque colours; amount 0 gives the first, 1 the second. */
    static int mix(int a, int b, float amount) {
        int r = Math.round(((a >> 16) & 0xff) * (1 - amount) + ((b >> 16) & 0xff) * amount);
        int g = Math.round(((a >> 8) & 0xff) * (1 - amount) + ((b >> 8) & 0xff) * amount);
        int bl = Math.round((a & 0xff) * (1 - amount) + (b & 0xff) * amount);
        return 0xFF000000 | (r << 16) | (g << 8) | bl;
    }
}
