package app.nova.firetv;

import android.content.Context;
import android.content.Intent;
import android.content.pm.ActivityInfo;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.Drawable;

import java.text.Collator;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** Liste des applis lançables + raccourcis vers les écrans de Réglages du Fire TV. */
final class Apps {
    private Apps() { }

    static List<AppEntry> load(Context c) {
        PackageManager pm = c.getPackageManager();
        Map<String, AppEntry> map = new LinkedHashMap<>();
        String[] cats = {Intent.CATEGORY_LEANBACK_LAUNCHER, Intent.CATEGORY_LAUNCHER};
        for (String cat : cats) {
            Intent q = new Intent(Intent.ACTION_MAIN).addCategory(cat);
            for (ResolveInfo ri : pm.queryIntentActivities(q, 0)) {
                ActivityInfo ai = ri.activityInfo;
                if (map.containsKey(ai.packageName)) continue;
                AppEntry e = new AppEntry();
                e.pkg = ai.packageName;
                e.label = String.valueOf(ri.loadLabel(pm)).trim();
                e.intent = new Intent(Intent.ACTION_MAIN).addCategory(cat)
                        .setClassName(ai.packageName, ai.name)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED);
                Drawable b = ai.loadBanner(pm);
                if (b == null) b = ai.applicationInfo.loadBanner(pm);
                Drawable icon = ri.loadIcon(pm);
                // Images réduites à la taille réelle des tuiles : quelques centaines de Ko au lieu de dizaines de Mo
                e.banner = b == null ? null : shrink(c, b, 400, 225);
                e.icon = icon == null ? null : shrink(c, icon, 96, 96);
                map.put(e.pkg, e);
            }
        }
        List<AppEntry> list = new ArrayList<>(map.values());
        final Collator col = Collator.getInstance(Locale.FRANCE);
        col.setStrength(Collator.PRIMARY);
        Collections.sort(list, (a, b) -> col.compare(a.label, b.label));
        return list;
    }

    // Écrans de Réglages du Fire TV (paquet com.amazon.tv.settings.v2)
    static final String SET_NETWORK = ".tv.network.NetworkActivity";
    static final String SET_DISPLAY = ".tv.display_sounds.DisplayAndSoundsActivity";   // protégé : root
    static final String SET_APPS = ".tv.applications.ApplicationsActivity";
    static final String SET_REMOTES = ".tv.controllers_bluetooth_devices.ControllersAndBluetoothActivity";
    static final String SET_PREFS = ".tv.preferences.PreferencesActivity";              // protégé : root
    static final String SET_DEVICE = ".tv.device.DeviceActivity";

    /** Raccourci vers un écran de Réglages du Fire TV ; les écrans protégés par Amazon s'ouvrent via root. */
    static AppEntry setting(String cls, String label) {
        String p = "com.amazon.tv.settings.v2";
        AppEntry e = new AppEntry();
        e.pkg = "settings:" + cls;
        e.label = label;
        if (cls.equals(SET_DISPLAY) || cls.equals(SET_PREFS)) {
            e.rootComponent = p + "/" + cls;
        } else {
            e.intent = new Intent().setClassName(p, p + cls).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        }
        return e;
    }

    /**
     * Empreinte rapide des applis installées (paquet + date de mise à jour), sans charger
     * aucune image : permet de ne tout recharger que si quelque chose a changé.
     */
    static String signature(Context c) {
        PackageManager pm = c.getPackageManager();
        java.util.TreeSet<String> pkgs = new java.util.TreeSet<>();
        for (String cat : new String[]{Intent.CATEGORY_LEANBACK_LAUNCHER, Intent.CATEGORY_LAUNCHER}) {
            for (ResolveInfo ri : pm.queryIntentActivities(new Intent(Intent.ACTION_MAIN).addCategory(cat), 0)) {
                pkgs.add(ri.activityInfo.packageName);
            }
        }
        StringBuilder sb = new StringBuilder();
        for (String p : pkgs) {
            sb.append(p).append(':');
            try { sb.append(pm.getPackageInfo(p, 0).lastUpdateTime); } catch (Exception ignored) { }
            sb.append(';');
        }
        return sb.toString();
    }

    /** Tuile unique « Réglages » en bas de l'accueil : ouvre le panneau des réglages. */
    static AppEntry settingsTile() {
        AppEntry e = new AppEntry();
        e.label = "Réglages";
        e.pkg = "nova:settings";
        e.action = "nova:settings";
        e.glyph = R.drawable.ic_settings;
        e.captionAlways = true;
        return e;
    }

    /** Redessine l'image dans un bitmap de w x h pixels (en gardant les proportions de la cible). */
    private static Drawable shrink(Context c, Drawable d, int w, int h) {
        try {
            Bitmap bm = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
            Canvas cv = new Canvas(bm);
            int iw = d.getIntrinsicWidth(), ih = d.getIntrinsicHeight();
            if (iw > 0 && ih > 0) {
                // remplissage type CENTER_CROP
                float sc = Math.max(w / (float) iw, h / (float) ih);
                int dw = Math.round(iw * sc), dh = Math.round(ih * sc);
                int l = (w - dw) / 2, t = (h - dh) / 2;
                d.setBounds(l, t, l + dw, t + dh);
            } else {
                d.setBounds(0, 0, w, h);
            }
            d.draw(cv);
            return new BitmapDrawable(c.getResources(), bm);
        } catch (Throwable t) {
            return d;
        }
    }

}
