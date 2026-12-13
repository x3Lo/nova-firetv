package app.nova.firetv;

import android.content.Context;
import android.content.SharedPreferences;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** Favoris (ordonnés) et applis masquées, stockés localement. */
final class Prefs {
    private static final String FILE = "nova";

    /** Favoris par défaut (ceux qui ne sont pas installés sont ignorés). */
    private static final String[] DEFAULT_FAVORITES = {
            "com.netflix.ninja", "com.amazon.firetv.youtube", "com.amazon.firebat",
            "com.canal.android.canal", "fr.tf1.mytf1", "fr.m6.m6replay.firetv",
            "tv.twitch.android.viewer", "com.spotify.tv.android",
    };

    /** Masqués par défaut : le launcher, l'accueil Amazon, les doublons de réglages, Kids, le lecteur Prime (FireTV Player), les outils système. */
    private static final String[] DEFAULT_HIDDEN = {
            "app.nova.firetv", "com.amazon.tv.launcher", "com.amazon.firehomestarter",
            "com.amazon.tv.settings.v2", "com.android.settings", "com.amazon.tahoe",
            "com.amazon.tv.livetv", "com.amazon.ftv.screensaver",
            "com.amazon.avod", "com.amazon.ftv.profilepicker", "com.amazon.ssm", "com.amazon.hedwig",
            "com.android.providers.downloads.ui", "com.imdb.livingroom.firetv",
    };

    private final SharedPreferences sp;

    Prefs(Context c) {
        sp = c.getSharedPreferences(FILE, Context.MODE_PRIVATE);
        if (!sp.getBoolean("init", false)) {
            sp.edit()
                    .putString("fav", join(Arrays.asList(DEFAULT_FAVORITES)))
                    .putString("hidden", join(Arrays.asList(DEFAULT_HIDDEN)))
                    .putBoolean("init", true)
                    .putInt("wxMode", 2) // nouvelle installation : météo désactivée tant qu'on ne la choisit pas
                    .putString("hiddenDefaults", join(Arrays.asList(DEFAULT_HIDDEN)))
                    .apply();
        } else {
            applyNewHiddenDefaults();
        }
    }

    /**
     * Si une nouvelle version de Nova ajoute des applis à masquer par défaut, on les masque aussi
     * ici, mais seulement celles-là : une appli que tu as réaffichée toi-même le reste.
     */
    private void applyNewHiddenDefaults() {
        Set<String> applied = new HashSet<>(split(sp.getString("hiddenDefaults", "")));
        Set<String> h = hidden();
        boolean changed = false;
        for (String p : DEFAULT_HIDDEN) {
            if (applied.add(p)) { h.add(p); changed = true; }
        }
        if (changed) {
            sp.edit().putString("hidden", join(new ArrayList<>(h)))
                    .putString("hiddenDefaults", join(new ArrayList<>(applied))).apply();
        }
    }

    List<String> favorites() { return split(sp.getString("fav", "")); }

    Set<String> hidden() { return new HashSet<>(split(sp.getString("hidden", ""))); }

    boolean isFavorite(String pkg) { return favorites().contains(pkg); }

    void toggleFavorite(String pkg) {
        List<String> f = favorites();
        if (!f.remove(pkg)) f.add(pkg);
        sp.edit().putString("fav", join(f)).apply();
    }

    /**
     * Déplace un favori d'une case (-1 = gauche, +1 = droite) parmi les favoris réellement
     * affichés : on saute ceux qui ne sont pas installés ou sont masqués.
     */
    void moveFavorite(String pkg, int dir, Set<String> visible) {
        List<String> f = favorites();
        int i = f.indexOf(pkg), j = i + dir;
        while (j >= 0 && j < f.size() && !visible.contains(f.get(j))) j += dir;
        if (i < 0 || j < 0 || j >= f.size()) return;
        f.set(i, f.get(j));
        f.set(j, pkg);
        sp.edit().putString("fav", join(f)).apply();
    }

    void hide(String pkg) {
        Set<String> h = hidden();
        h.add(pkg);
        List<String> f = favorites();
        f.remove(pkg);
        sp.edit().putString("hidden", join(new ArrayList<>(h))).putString("fav", join(f)).apply();
    }

    /** Réaffiche les applis masquées à la main : on revient à la liste masquée par défaut. */
    void unhideAll() {
        sp.edit().putString("hidden", join(Arrays.asList(DEFAULT_HIDDEN))).apply();
    }

    boolean showStats() { return sp.getBoolean("stats", true); }

    void setShowStats(boolean v) { sp.edit().putBoolean("stats", v).apply(); }

    boolean dynamicBackground() { return sp.getBoolean("dynbg", true); }

    void setDynamicBackground(boolean v) { sp.edit().putBoolean("dynbg", v).apply(); }

    /** Météo : 0 = automatique (selon la connexion), 1 = ville choisie, 2 = désactivée. */
    int weatherMode() { return sp.getInt("wxMode", 0); }

    void setWeatherMode(int m) { sp.edit().putInt("wxMode", m).remove("wx").apply(); }

    /** Position automatique trouvée (ville, coordonnées) et quand. */
    String autoCity() { return sp.getString("autoCity", ""); }

    double autoLat() { return Double.longBitsToDouble(sp.getLong("autoLat", 0)); }

    double autoLon() { return Double.longBitsToDouble(sp.getLong("autoLon", 0)); }

    long autoTime() { return sp.getLong("autoTime", 0); }

    void setAuto(String name, double lat, double lon) {
        SharedPreferences.Editor e = sp.edit();
        if (!name.equals(autoCity())) e.remove("wx"); // autre ville : l'ancienne météo ne vaut plus
        e.putString("autoCity", name).putLong("autoLat", Double.doubleToLongBits(lat))
                .putLong("autoLon", Double.doubleToLongBits(lon)).putLong("autoTime", System.currentTimeMillis()).apply();
    }

    /** Ville de la météo (vide : météo désactivée) et ses coordonnées. */
    String city() { return sp.getString("city", ""); }

    double lat() { return Double.longBitsToDouble(sp.getLong("lat", 0)); }

    double lon() { return Double.longBitsToDouble(sp.getLong("lon", 0)); }

    void setCity(String name, double lat, double lon) {
        sp.edit().putString("city", name).putLong("lat", Double.doubleToLongBits(lat))
                .putLong("lon", Double.doubleToLongBits(lon)).remove("wx").apply();
    }

    /** Dernière météo connue : « temp|code|jour(1/0)|heure en ms », pour l'afficher dès le démarrage. */
    String weatherCache() { return sp.getString("wx", ""); }

    void setWeatherCache(String v) { sp.edit().putString("wx", v).apply(); }

    /** Couleur du fond (quand il ne reprend pas les couleurs de l'appli). */
    int background() { return sp.getInt("bg", 0); }

    void setBackground(int i) { sp.edit().putInt("bg", i).apply(); }

    /** Prénom affiché dans le bonjour de l'accueil (vide : « Bonjour » seul). */
    String name() { return sp.getString("name", "Edern"); }

    void setName(String v) { sp.edit().putString("name", v == null ? "" : v.trim()).apply(); }

    boolean sounds() { return sp.getBoolean("sounds", true); }

    void setSounds(boolean v) { sp.edit().putBoolean("sounds", v).apply(); }

    private static List<String> split(String s) {
        List<String> out = new ArrayList<>();
        for (String p : s.split(",")) if (!p.trim().isEmpty()) out.add(p.trim());
        return out;
    }

    private static String join(List<String> l) {
        StringBuilder b = new StringBuilder();
        for (String s : l) { if (b.length() > 0) b.append(','); b.append(s); }
        return b.toString();
    }
}
