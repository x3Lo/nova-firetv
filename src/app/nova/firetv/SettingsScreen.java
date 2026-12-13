package app.nova.firetv;

import android.content.Context;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.os.SystemClock;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;

/**
 * Écran Réglages façon tvOS : titre centré en haut, grande icône et description de la ligne
 * sélectionnée à gauche, liste à droite. Les sous-menus s'empilent ; Retour remonte d'un niveau.
 */
final class SettingsScreen extends FrameLayout implements Runnable {

    static final class Row {
        final String label;
        final int glyph;
        final String desc;
        String value;       // valeur affichée à droite (ex. « Activé »), peut être null
        boolean chevron;    // ouvre un sous-menu ou un écran
        Runnable action;

        Row(String label, int glyph, String desc) { this.label = label; this.glyph = glyph; this.desc = desc; }
    }

    /** Construit les lignes d'une page (rappelé à chaque rafraîchissement). */
    interface Rows {
        List<Row> get();
    }

    static final class Page {
        final String title;
        final Rows rows;

        Page(String title, Rows rows) { this.title = title; this.rows = rows; }
    }

    private final float dp;
    private final Sounds sounds;
    private final TextView title, desc;
    private final ImageView icon;
    private final LinearLayout list;
    private final List<Page> pages = new ArrayList<>();
    private final List<Integer> focusStack = new ArrayList<>();
    private Row shown;
    private float fade = 1f;
    private long last;
    private final Runnable fadeIn = this::run;

    SettingsScreen(Context c, Sounds sounds) {
        super(c);
        this.sounds = sounds;
        dp = c.getResources().getDisplayMetrics().density;
        setBackground(new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                new int[]{0xFF2C2C2E, 0xFF1C1C1E, 0xFF111113}));
        setClickable(true);

        title = new TextView(c);
        title.setTextColor(Theme.LABEL);
        title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 26);
        title.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        title.setGravity(Gravity.CENTER_HORIZONTAL);
        FrameLayout.LayoutParams tlp = new FrameLayout.LayoutParams(-1, -2, Gravity.TOP);
        tlp.topMargin = px(40);
        addView(title, tlp);

        LinearLayout body = new LinearLayout(c);
        body.setOrientation(LinearLayout.HORIZONTAL);
        FrameLayout.LayoutParams blp = new FrameLayout.LayoutParams(-1, -1);
        blp.topMargin = px(104);
        blp.bottomMargin = px(36);
        addView(body, blp);

        // Gauche : grande icône « app » grise + description
        LinearLayout left = new LinearLayout(c);
        left.setOrientation(LinearLayout.VERTICAL);
        left.setGravity(Gravity.CENTER);
        FrameLayout plate = new FrameLayout(c);
        GradientDrawable pb = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                new int[]{0xFF8E8E93, 0xFF48484A});
        pb.setCornerRadius(px(44));
        plate.setBackground(pb);
        plate.setElevation(px(12));
        plate.setOutlineProvider(new RoundOutline(px(44)));
        icon = new ImageView(c);
        icon.setScaleType(ImageView.ScaleType.FIT_XY); // vectoriel net, sans agrandissement d'image
        plate.addView(icon, new FrameLayout.LayoutParams(px(104), px(104), Gravity.CENTER));
        left.addView(plate, new LinearLayout.LayoutParams(px(190), px(190)));
        desc = new TextView(c);
        desc.setTextColor(Theme.LABEL_SECONDARY);
        desc.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        desc.setGravity(Gravity.CENTER_HORIZONTAL);
        desc.setLineSpacing(0, 1.15f);
        LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(px(320), -2);
        dlp.topMargin = px(26);
        left.addView(desc, dlp);
        body.addView(left, new LinearLayout.LayoutParams(0, -1, 1f));

        // Droite : la liste, défilante
        SmoothScroll.Vertical sv = new SmoothScroll.Vertical(c);
        sv.setVerticalScrollBarEnabled(false);
        sv.setClipChildren(false);
        sv.setClipToPadding(false);
        list = new LinearLayout(c);
        list.setOrientation(LinearLayout.VERTICAL);
        list.setClipChildren(false);
        list.setClipToPadding(false);
        list.setPadding(px(12), px(8), px(12), px(8));
        sv.addView(list, new FrameLayout.LayoutParams(-1, -2));
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(0, -1, 1.15f);
        slp.rightMargin = px(64);
        body.addView(sv, slp);
    }

    void push(Page p) {
        if (!pages.isEmpty()) focusStack.add(focusedIndex());
        pages.add(p);
        render(0);
    }

    /** Retour : remonte d'un niveau. Renvoie false s'il n'y a plus rien à fermer ici. */
    boolean back() {
        if (pages.size() <= 1) return false;
        pages.remove(pages.size() - 1);
        int f = focusStack.remove(focusStack.size() - 1);
        render(f);
        return true;
    }

    /** Redessine la page courante (après un changement de réglage), en gardant le focus. */
    void refresh() { render(focusedIndex()); }

    private int focusedIndex() {
        for (int i = 0; i < list.getChildCount(); i++) if (list.getChildAt(i).hasFocus()) return i;
        return 0;
    }

    private void render(int focus) {
        Page p = pages.get(pages.size() - 1);
        title.setText(p.title);
        list.removeAllViews();
        List<Row> rows = p.rows.get();
        for (Row r : rows) {
            SettingsRow v = new SettingsRow(getContext(), r, this);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, px(54));
            lp.topMargin = px(4);
            list.addView(v, lp);
        }
        View f = list.getChildAt(Math.min(focus, list.getChildCount() - 1));
        if (f != null) f.requestFocus();
    }

    View firstFocus() { return list.getChildCount() > 0 ? list.getChildAt(0) : null; }

    /** Icône et description de gauche, avec un fondu doux à chaque changement de ligne. */
    void show(Row r) {
        boolean same = shown != null && shown.label.equals(r.label);
        shown = r;
        if (same) { desc.setText(r.desc); return; } // simple rafraîchissement : pas de fondu
        Drawable d = getContext().getDrawable(r.glyph).mutate();
        d.setTint(0xFFFFFFFF);
        icon.setImageDrawable(d);
        desc.setText(r.desc);
        fade = 0f;
        last = SystemClock.uptimeMillis();
        removeCallbacks(fadeIn);
        postOnAnimation(fadeIn);
    }

    @Override
    public void run() {
        long now = SystemClock.uptimeMillis();
        float k = 1f - (float) Math.exp(-Math.min(Math.max(1, now - last), 24) / 70f);
        last = now;
        fade += (1f - fade) * k;
        if (fade > 0.995f) fade = 1f;
        icon.setAlpha(fade);
        desc.setAlpha(fade);
        icon.setTranslationY((1f - fade) * px(6));
        if (fade < 1f) postOnAnimation(fadeIn);
    }

    private int px(float v) { return Math.round(v * dp); }

    static int lerp(int a, int b, float t) {
        int r = 0;
        for (int sh = 0; sh <= 24; sh += 8) {
            int ca = (a >>> sh) & 0xFF, cb = (b >>> sh) & 0xFF;
            r |= (Math.round(ca + (cb - ca) * t) & 0xFF) << sh;
        }
        return r;
    }
}
