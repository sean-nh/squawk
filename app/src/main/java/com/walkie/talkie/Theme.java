package com.walkie.talkie;

/** Field-radio palette. */
final class Theme {
    static final int BACKGROUND = 0xFF0E1110;
    static final int PANEL = 0xFF1A201E;
    static final int EDGE = 0xFF2E3A36;
    static final int TEXT = 0xFFF2EFE6;
    static final int MUTED = 0xFF8D9A94;
    static final int AMBER = 0xFFFFB000;
    static final int GREEN = 0xFF3DDC84;
    static final int RED = 0xFFFF4D3D;
    static final int OFF = 0xFF56625D;

    static int alpha(int color, int alpha) {
        return (color & 0x00FFFFFF) | (alpha << 24);
    }
}
