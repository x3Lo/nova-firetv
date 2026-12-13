package app.nova.firetv;

import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.os.SystemClock;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

/**
 * Tuile façon tvOS : carte arrondie gris Apple, ombre douce. Au focus : agrandissement,
 * ombre profonde, reflet diagonal et nom de l'appli dessous.
 * L'animation est pilotée image par image (postOnAnimation) : elle reste fluide même
 * quand les animations système sont réglées à 0.
 */
final class Tile extends LinearLayout implements Runnable {
    final AppEntry entry;
    Runnable onFocus;

    private final FrameLayout card;
    private final View sheen;
    private final TextView caption;
    private final boolean captionOnFocus, captionAlways;
    private final float dp;
    private final int cardH;
    private float p, target;
    private long last;

    Tile(Context c, AppEntry e, int wDp, int hDp) {
        super(c);
        entry = e;
        dp = c.getResources().getDisplayMetrics().density;
        int w = (int) (wDp * dp);
        cardH = (int) (hDp * dp);
        setOrientation(VERTICAL);
        setFocusable(true);
        setClipChildren(false);
        setClipToPadding(false);
        setSoundEffectsEnabled(false); // sons gérés par Nova
        captionAlways = e.captionAlways;

        card = new FrameLayout(c);
        float radius = 14 * dp;
        GradientDrawable bg = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                new int[]{Theme.TILE_TOP, Theme.TILE_BOTTOM});
        bg.setCornerRadius(radius);
        card.setBackground(bg);
        card.setOutlineProvider(new RoundOutline(radius));
        card.setClipToOutline(true);
        card.setElevation(2 * dp);

        if (e.banner != null) {
            ImageView iv = new ImageView(c);
            iv.setScaleType(ImageView.ScaleType.CENTER_CROP);
            iv.setImageDrawable(e.banner);
            card.addView(iv, new FrameLayout.LayoutParams(-1, -1));
            captionOnFocus = true;
        } else if (e.minis != null) {
            // Dossier : aperçu des icônes en grille 3 x 2, façon tvOS
            LinearLayout grid = new LinearLayout(c);
            grid.setOrientation(VERTICAL);
            grid.setGravity(Gravity.CENTER);
            int s = (int) (hDp * 0.27f * dp), gap = (int) (hDp * 0.07f * dp);
            int rows = Math.max(1, Math.min(2, (e.minis.size() + 2) / 3)); // pas de ligne vide
            for (int r = 0; r < rows; r++) {
                LinearLayout row = new LinearLayout(c);
                row.setOrientation(HORIZONTAL);
                for (int k = 0; k < 3; k++) {
                    int i = r * 3 + k;
                    View cell;
                    if (i < e.minis.size()) {
                        ImageView iv = new ImageView(c);
                        iv.setImageDrawable(e.minis.get(i));
                        iv.setOutlineProvider(new RoundOutline(s * 0.22f));
                        iv.setClipToOutline(true);
                        cell = iv;
                    } else {
                        cell = new View(c);
                    }
                    LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(s, s);
                    if (k > 0) lp.leftMargin = gap;
                    row.addView(cell, lp);
                }
                LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(-2, -2);
                if (r > 0) rlp.topMargin = gap;
                grid.addView(row, rlp);
            }
            card.addView(grid, new FrameLayout.LayoutParams(-1, -1));
            captionOnFocus = true;
        } else if (e.glyph != 0) {
            // Pictogramme centré (Réglages)
            ImageView g = new ImageView(c);
            Drawable d = c.getDrawable(e.glyph).mutate();
            d.setTint(0xE6FFFFFF);
            g.setImageDrawable(d);
            g.setScaleType(ImageView.ScaleType.FIT_XY);
            int s = (int) (hDp * 0.42f * dp);
            card.addView(g, new FrameLayout.LayoutParams(s, s, Gravity.CENTER));
            captionOnFocus = true;
        } else {
            // Appli sans bannière : son icône au centre, le nom apparaît dessous au focus
            ImageView ic = new ImageView(c);
            ic.setImageDrawable(e.icon);
            int s = (int) (hDp * 0.5f * dp);
            card.addView(ic, new FrameLayout.LayoutParams(s, s, Gravity.CENTER));
            captionOnFocus = true;
        }

        sheen = new View(c);
        sheen.setBackground(new GradientDrawable(GradientDrawable.Orientation.TL_BR,
                new int[]{0x33FFFFFF, 0x08FFFFFF, 0x00FFFFFF}));
        sheen.setAlpha(0f);
        card.addView(sheen, new FrameLayout.LayoutParams(-1, -1));
        addView(card, new LinearLayout.LayoutParams(w, cardH));

        caption = new TextView(c);
        caption.setText(e.label);
        caption.setTextColor(Color.WHITE);
        caption.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        caption.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        caption.setGravity(Gravity.CENTER_HORIZONTAL);
        caption.setSingleLine(true);
        caption.setEllipsize(TextUtils.TruncateAt.END);
        caption.setShadowLayer(6 * dp, 0, 1 * dp, 0x99000000);
        caption.setAlpha(e.captionAlways ? 0.6f : 0f);
        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(w, -2);
        clp.topMargin = (int) (12 * dp);
        addView(caption, clp);

        setOnFocusChangeListener((v, has) -> {
            target = has ? 1f : 0f;
            if (has && onFocus != null) onFocus.run();
            last = SystemClock.uptimeMillis();
            removeCallbacks(this);
            postOnAnimation(this);
        });
    }

    @Override
    public void run() {
        long now = SystemClock.uptimeMillis();
        float dt = Math.min(Math.max(1, now - last), 24); // image en retard : pas de saut
        last = now;
        float k = 1f - (float) Math.exp(-dt / 60f); // ~180 ms pour atteindre la cible
        p += (target - p) * k;
        if (Math.abs(target - p) < 0.003f) p = target;
        apply();
        if (p != target) postOnAnimation(this);
    }

    private void apply() {
        float s = 1f + 0.10f * p;
        card.setScaleX(s);
        card.setScaleY(s);
        card.setTranslationZ(22 * dp * p);
        sheen.setAlpha(p);
        caption.setTranslationY(cardH * 0.05f * p);
        caption.setAlpha(captionAlways ? 0.6f + 0.4f * p : captionOnFocus ? p : 0f);
    }
}
