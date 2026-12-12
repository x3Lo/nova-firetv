package app.nova.firetv;

import android.content.Intent;
import android.graphics.drawable.Drawable;

import java.util.List;

/** Une appli lançable, un raccourci Réglages Fire TV ou une action interne de Nova. */
final class AppEntry {
    String pkg;           // nom du paquet, ou identifiant "settings:..." / "nova:..."
    String label;
    Intent intent;        // lancement normal (null pour un réglage root ou une action interne)
    String rootComponent; // composant lancé via "su -c am start -n" (réglages protégés par Amazon)
    String action;        // action interne de Nova (ex. "nova:settings")
    Drawable banner;      // bannière 16:9 officielle de l'appli, réduite (peut être null)
    Drawable icon;        // icône de l'appli, réduite (peut être null)
    int glyph;            // icône vectorielle (réglages, dossier), 0 si aucune
    String desc;          // description (écran Réglages)
    List<Drawable> minis; // aperçu des icônes d'un dossier
    boolean captionAlways; // nom toujours visible sous la tuile (dossiers)

    boolean isShortcut() { return pkg.startsWith("settings:") || pkg.startsWith("nova:"); }
}
