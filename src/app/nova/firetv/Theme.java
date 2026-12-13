package app.nova.firetv;

/** Palette tvOS (mode sombre) : noir, gris système Apple, blanc et gris secondaires. */
final class Theme {
    private Theme() { }

    static final int BG_TOP = 0xFF1C1C1E;        // systemGray6 (sombre)
    static final int BG_BOTTOM = 0xFF000000;

    /** Fonds au choix (Réglages › Écran d'accueil › Couleur du fond) : nom, haut, bas. */
    static final String[] BG_NAMES = {"Graphite", "Bleu nuit", "Aurore", "Prune", "Ambre"};
    static final int[][] BG_COLORS = {
            {0xFF1C1C1E, 0xFF000000},
            {0xFF16264A, 0xFF02050C},
            {0xFF0F3A36, 0xFF020A09},
            {0xFF331A40, 0xFF08040B},
            {0xFF3D2A12, 0xFF0A0703},
    };
    static final int TILE_TOP = 0xFF3A3A3C;      // systemGray4
    static final int TILE_BOTTOM = 0xFF2C2C2E;   // systemGray5
    static final int LABEL = 0xFFFFFFFF;
    static final int LABEL_SECONDARY = 0x99EBEBF5; // secondaryLabel
    static final int YELLOW = 0xFFFFD60A;          // systemYellow
    static final int RED = 0xFFFF453A;             // systemRed
    static final int OVERLAY_CARD = 0xF22C2C2E;
}
