package app.nova.firetv;

import android.content.Context;
import android.graphics.Rect;
import android.os.SystemClock;
import android.view.View;
import android.widget.HorizontalScrollView;
import android.widget.ScrollView;

/**
 * Défilement doux, piloté image par image, quand le focus sort de l'écran.
 * Android, lui, saute d'un coup (et son smoothScrollBy devient instantané si on le relance
 * moins de 250 ms après : c'est ce qui cassait l'animation en naviguant vite).
 * Ici chaque appui déplace une cible, et la vue glisse vers elle en continu.
 */
final class SmoothScroll {
    private SmoothScroll() { }

    /** Glissement exponentiel vers une cible ; même rendu quel que soit le rythme des appuis. */
    private static final class Glide implements Runnable {
        private final View v;
        private final boolean horizontal;
        private float pos, target;
        private boolean running;
        private long last;

        Glide(View v, boolean horizontal) { this.v = v; this.horizontal = horizontal; }

        private int current() { return horizontal ? v.getScrollX() : v.getScrollY(); }

        private int max() {
            View c = ((android.view.ViewGroup) v).getChildCount() > 0 ? ((android.view.ViewGroup) v).getChildAt(0) : null;
            if (c == null) return 0;
            int range = horizontal
                    ? c.getWidth() - (v.getWidth() - v.getPaddingLeft() - v.getPaddingRight())
                    : c.getHeight() - (v.getHeight() - v.getPaddingTop() - v.getPaddingBottom());
            return Math.max(0, range);
        }

        /** d est calculé par Android depuis la position affichée (pas depuis la cible). */
        void by(int d) { to(current() + d); }

        void to(float t) {
            target = Math.max(0, Math.min(max(), t));
            if (!running) {
                pos = current();
                running = true;
                last = SystemClock.uptimeMillis();
                v.postOnAnimation(this);
            }
        }

        @Override
        public void run() {
            long now = SystemClock.uptimeMillis();
            float dt = Math.min(Math.max(1, now - last), 24); // image en retard : on n'accélère pas d'un coup
            last = now;
            pos += (target - pos) * (1f - (float) Math.exp(-dt / 70f));
            if (Math.abs(target - pos) < 0.6f) pos = target;
            int p = Math.round(pos);
            if (horizontal) v.scrollTo(p, v.getScrollY()); else v.scrollTo(v.getScrollX(), p);
            if (pos != target) v.postOnAnimation(this); else running = false;
        }
    }

    static final class Vertical extends ScrollView {
        private final Glide glide = new Glide(this, false);

        Vertical(Context c) { super(c); }

        /** Remonter / descendre en douceur jusqu'à une position. */
        void glideTo(int y) { glide.to(y); }

        @Override
        protected int computeScrollDeltaToGetChildRectOnScreen(Rect r) {
            int d = super.computeScrollDeltaToGetChildRectOnScreen(r);
            if (d != 0 && isLaidOut()) { glide.by(d); return 0; }
            return d;
        }
    }

    static final class Horizontal extends HorizontalScrollView {
        private final Glide glide = new Glide(this, true);

        Horizontal(Context c) { super(c); }

        @Override
        protected int computeScrollDeltaToGetChildRectOnScreen(Rect r) {
            int d = super.computeScrollDeltaToGetChildRectOnScreen(r);
            if (d != 0 && isLaidOut()) { glide.by(d); return 0; }
            return d;
        }
    }
}
