package app.nova.firetv;

import android.content.Intent;
import android.graphics.drawable.Drawable;

/** Une appli lançable (ou un raccourci Réglages). */
final class AppEntry {
    String pkg;          // nom du paquet (ou identifiant "settings:..." pour un réglage)
    String label;
    Intent intent;       // null pour un réglage lancé via root
    String rootComponent; // composant à lancer via "su -c am start -n" (réglages protégés)
    Drawable banner;     // bannière 16:9 officielle de l'appli (peut être null)
    Drawable icon;
    int tint;            // couleur de fond quand il n'y a pas de bannière
}
