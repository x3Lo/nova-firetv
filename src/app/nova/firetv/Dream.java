package app.nova.firetv;

import android.app.Activity;
import android.provider.Settings;

/**
 * Choix de l'économiseur d'écran (réglages système « screensaver_* »). La lecture est libre ;
 * l'écriture est réservée au système, donc elle passe par root (su), comme les réglages protégés.
 */
final class Dream {
    private Dream() { }

    static final String NOVA = "app.nova.firetv/.NovaDream";
    static final String AMAZON = "com.amazon.ftv.screensaver/.app.services.ScreensaverService";
    static final String NONE = "";

    interface Done {
        void done(boolean ok);
    }

    /** NOVA, AMAZON ou NONE selon le réglage actuel. */
    static String current(Activity a) {
        if (Settings.Secure.getInt(a.getContentResolver(), "screensaver_enabled", 1) == 0) return NONE;
        String c = Settings.Secure.getString(a.getContentResolver(), "screensaver_components");
        return c != null && c.contains("NovaDream") ? NOVA : AMAZON;
    }

    static void set(Activity a, String which, Done done) {
        String cmd = which.equals(NONE)
                ? "settings put secure screensaver_enabled 0"
                : "settings put secure screensaver_enabled 1 && settings put secure screensaver_components " + which;
        new Thread(() -> {
            boolean ok;
            try {
                ok = Runtime.getRuntime().exec(new String[]{"su", "-c", cmd}).waitFor() == 0;
            } catch (Exception e) {
                ok = false;
            }
            final boolean r = ok;
            a.runOnUiThread(() -> done.done(r));
        }, "nova-dream").start();
    }
}
