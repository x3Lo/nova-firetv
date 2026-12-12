package app.nova.firetv;

import android.content.Context;
import android.content.Intent;
import android.content.pm.ActivityInfo;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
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
                e.tint = tintFrom(icon);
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

    /** Raccourcis Réglages. Les écrans protégés par Amazon s'ouvrent via root (su). */
    static List<AppEntry> settings() {
        String p = "com.amazon.tv.settings.v2";
        Object[][] items = {
                {"Réseau", p + "/.tv.network.NetworkActivity", false, 0xFF2B4C7E},
                {"Affichage et sons", p + "/.tv.display_sounds.DisplayAndSoundsActivity", true, 0xFF4B3A78},
                {"Applications", p + "/.tv.applications.ApplicationsActivity", false, 0xFF27605B},
                {"Télécommandes", p + "/.tv.controllers_bluetooth_devices.ControllersAndBluetoothActivity", false, 0xFF6A4A2A},
                {"Préférences", p + "/.tv.preferences.PreferencesActivity", true, 0xFF5E2F48},
                {"Mon Fire TV", p + "/.tv.device.DeviceActivity", false, 0xFF39414F},
        };
        List<AppEntry> out = new ArrayList<>();
        for (Object[] it : items) {
            AppEntry e = new AppEntry();
            e.label = (String) it[0];
            e.pkg = "settings:" + it[1];
            String comp = (String) it[1];
            if ((Boolean) it[2]) {
                e.rootComponent = comp;
            } else {
                String[] parts = comp.split("/");
                String cls = parts[1].startsWith(".") ? parts[0] + parts[1] : parts[1];
                e.intent = new Intent().setClassName(parts[0], cls).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            }
            e.tint = (Integer) it[3];
            out.add(e);
        }
        return out;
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

    /** Couleur dominante (moyenne) de l'icône, assombrie : fond des tuiles sans bannière. */
    private static int tintFrom(Drawable d) {
        if (d == null) return 0xFF2A3040;
        try {
            Bitmap bm = Bitmap.createBitmap(8, 8, Bitmap.Config.ARGB_8888);
            Canvas cv = new Canvas(bm);
            d.setBounds(0, 0, 8, 8);
            d.draw(cv);
            long r = 0, g = 0, b = 0, n = 0;
            for (int y = 0; y < 8; y++) for (int x = 0; x < 8; x++) {
                int px = bm.getPixel(x, y);
                if (Color.alpha(px) < 128) continue;
                r += Color.red(px); g += Color.green(px); b += Color.blue(px); n++;
            }
            bm.recycle();
            if (n == 0) return 0xFF2A3040;
            float[] hsv = new float[3];
            Color.RGBToHSV((int) (r / n), (int) (g / n), (int) (b / n), hsv);
            hsv[1] = Math.min(hsv[1], 0.55f);
            hsv[2] = 0.32f; // sombre et doux, style Apple
            return Color.HSVToColor(hsv);
        } catch (Throwable t) {
            return 0xFF2A3040;
        }
    }
}
