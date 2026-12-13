package app.nova.firetv;

import android.content.Context;
import android.content.SharedPreferences;

/**
 * Garde-fou : Nova est le seul écran d'accueil (ceux d'Amazon sont désactivés). S'il plantait
 * en boucle, le Fire TV n'aurait plus d'accueil utilisable. On compte donc les plantages ; à partir
 * de 2 en 10 minutes, Nova démarre en « mode secours » et DEMANDE s'il faut réactiver l'accueil
 * Amazon (rien n'est fait sans confirmation).
 */
final class CrashGuard {
    private CrashGuard() { }

    private static final String FILE = "nova_crash";
    private static final long WINDOW = 10 * 60_000L;
    private static final int LIMIT = 2;
    private static boolean installed;

    /** Enregistre chaque plantage (écriture immédiate, avant que le processus ne s'arrête). */
    static synchronized void install(Context c) {
        if (installed) return;
        installed = true;
        final SharedPreferences sp = c.getApplicationContext().getSharedPreferences(FILE, Context.MODE_PRIVATE);
        final Thread.UncaughtExceptionHandler prev = Thread.getDefaultUncaughtExceptionHandler();
        Thread.setDefaultUncaughtExceptionHandler((t, e) -> {
            try {
                long now = System.currentTimeMillis();
                long first = sp.getLong("first", 0);
                int n = sp.getInt("n", 0);
                if (now - first > WINDOW) { first = now; n = 0; }
                sp.edit().putLong("first", first).putInt("n", n + 1).commit();
            } catch (Throwable ignored) { }
            if (prev != null) prev.uncaughtException(t, e);
        });
    }

    /** Vrai si Nova a planté au moins 2 fois ces 10 dernières minutes. */
    static boolean tripped(Context c) {
        SharedPreferences sp = c.getSharedPreferences(FILE, Context.MODE_PRIVATE);
        return sp.getInt("n", 0) >= LIMIT && System.currentTimeMillis() - sp.getLong("first", 0) < WINDOW;
    }

    /** Nova tourne normalement depuis un moment : on remet le compteur à zéro. */
    static void reset(Context c) {
        c.getSharedPreferences(FILE, Context.MODE_PRIVATE).edit().clear().apply();
    }
}
