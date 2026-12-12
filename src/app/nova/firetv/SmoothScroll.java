package app.nova.firetv;

import android.content.Context;
import android.graphics.Rect;
import android.widget.HorizontalScrollView;
import android.widget.ScrollView;

/**
 * Défilement doux quand le focus sort de l'écran. Par défaut, Android « saute » d'un coup
 * vers l'élément sélectionné : ici on renvoie 0 et on fait défiler en douceur à la place.
 */
final class SmoothScroll {
    private SmoothScroll() { }

    static final class Vertical extends ScrollView {
        Vertical(Context c) { super(c); }

        @Override
        protected int computeScrollDeltaToGetChildRectOnScreen(Rect r) {
            int d = super.computeScrollDeltaToGetChildRectOnScreen(r);
            if (d != 0 && isLaidOut()) { smoothScrollBy(0, d); return 0; }
            return d;
        }
    }

    static final class Horizontal extends HorizontalScrollView {
        Horizontal(Context c) { super(c); }

        @Override
        protected int computeScrollDeltaToGetChildRectOnScreen(Rect r) {
            int d = super.computeScrollDeltaToGetChildRectOnScreen(r);
            if (d != 0 && isLaidOut()) { smoothScrollBy(d, 0); return 0; }
            return d;
        }
    }
}
