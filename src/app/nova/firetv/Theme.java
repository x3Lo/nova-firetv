package app.nova.firetv;

/** Palette tvOS (mode sombre) : noir, gris système Apple, blanc et gris secondaires. */
final class Theme {
    private Theme() { }

    static final int BG_TOP = 0xFF1C1C1E;        // systemGray6 (sombre)
    static final int BG_BOTTOM = 0xFF000000;
    static final int TILE_TOP = 0xFF3A3A3C;      // systemGray4
    static final int TILE_BOTTOM = 0xFF2C2C2E;   // systemGray5
    static final int LABEL = 0xFFFFFFFF;
    static final int LABEL_SECONDARY = 0x99EBEBF5; // secondaryLabel
    static final int LABEL_TERTIARY = 0x4DEBEBF5;  // tertiaryLabel
    static final int PILL_BG = 0x1FFFFFFF;
    static final int PILL_STROKE = 0x14FFFFFF;
    static final int PILL_ICON = 0xFFAEAEB2;       // systemGray2
    static final int YELLOW = 0xFFFFD60A;          // systemYellow
    static final int RED = 0xFFFF453A;             // systemRed
    static final int OVERLAY_CARD = 0xF22C2C2E;
}
