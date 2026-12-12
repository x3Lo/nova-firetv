package app.nova.firetv;

import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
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
 * Tuile façon Apple TV : coins arrondis, ombre, et au focus un agrandissement doux,
 * un reflet et le nom qui apparaît dessous.
 * L'animation est pilotée image par image (postOnAnimation) : elle reste fluide
 * même quand les animations système sont réglées à 0.
 */
final class Tile extends LinearLayout implements Runnable {
    final AppEntry entry;
    Runnable onFocus;

    private final FrameLayout card;
    private final View sheen;
    private final TextView caption;
    private final boolean captionOnFocus;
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

        card = new FrameLayout(c);
        float radius = 12 * dp;
        GradientDrawable bg = new GradientDrawable(GradientDrawable.Orientation.TL_BR,
                new int[]{lighten(e.tint, 0.18f), e.tint});
        bg.setCornerRadius(radius);
        card.setBackground(bg);
        card.setOutlineProvider(new RoundOutline(radius));
        card.setClipToOutline(true);
        card.setElevation(3 * dp);

        if (e.banner != null) {
            ImageView iv = new ImageView(c);
            iv.setScaleType(ImageView.ScaleType.CENTER_CROP);
            iv.setImageDrawable(e.banner);
            card.addView(iv, new FrameLayout.LayoutParams(-1, -1));
            captionOnFocus = true;
        } else {
            LinearLayout inner = new LinearLayout(c);
            inner.setOrientation(VERTICAL);
            inner.setGravity(Gravity.CENTER);
            int pad = (int) ((hDp >= 100 ? 10 : 6) * dp);
            inner.setPadding(pad, pad, pad, pad);
            if (e.icon != null && e.intent != null && e.rootComponent == null && !e.pkg.startsWith("settings:")) {
                ImageView ic = new ImageView(c);
                ic.setImageDrawable(e.icon);
                int s = (int) (Math.min(hDp * 0.34f, 48) * dp);
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(s, s);
                lp.bottomMargin = (int) (4 * dp);
                inner.addView(ic, lp);
            }
            TextView t = new TextView(c);
            t.setText(e.label);
            t.setTextColor(0xF2FFFFFF);
            t.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
            t.setTextSize(TypedValue.COMPLEX_UNIT_SP, hDp >= 100 ? 17 : 14);
            t.setIncludeFontPadding(false);
            t.setGravity(Gravity.CENTER);
            t.setMaxLines(2);
            t.setEllipsize(TextUtils.TruncateAt.END);
            inner.addView(t);
            card.addView(inner, new FrameLayout.LayoutParams(-1, -1));
            captionOnFocus = false;
        }

        sheen = new View(c);
        sheen.setBackground(new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                new int[]{0x40FFFFFF, 0x0AFFFFFF, 0x00FFFFFF}));
        sheen.setAlpha(0f);
        card.addView(sheen, new FrameLayout.LayoutParams(-1, -1));
        addView(card, new LinearLayout.LayoutParams(w, cardH));

        caption = new TextView(c);
        caption.setText(e.label);
        caption.setTextColor(Color.WHITE);
        caption.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        caption.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        caption.setGravity(Gravity.CENTER_HORIZONTAL);
        caption.setSingleLine(true);
        caption.setEllipsize(TextUtils.TruncateAt.END);
        caption.setAlpha(0f);
        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(w, -2);
        clp.topMargin = (int) (10 * dp);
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
        float dt = Math.max(1, now - last);
        last = now;
        float k = 1f - (float) Math.exp(-dt / 55f); // ~170 ms pour atteindre la cible
        p += (target - p) * k;
        if (Math.abs(target - p) < 0.003f) p = target;
        apply();
        if (p != target) postOnAnimation(this);
    }

    private void apply() {
        float s = 1f + 0.09f * p;
        card.setScaleX(s);
        card.setScaleY(s);
        card.setTranslationZ(16 * dp * p);
        sheen.setAlpha(p);
        caption.setTranslationY(cardH * 0.045f * p);
        caption.setAlpha(captionOnFocus ? p : 0f);
    }

    private static int lighten(int color, float f) {
        int r = Color.red(color), g = Color.green(color), b = Color.blue(color);
        return Color.argb(255, (int) (r + (255 - r) * f), (int) (g + (255 - g) * f), (int) (b + (255 - b) * f));
    }
}
