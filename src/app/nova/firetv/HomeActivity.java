package app.nova.firetv;

import android.app.Activity;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.LayerDrawable;
import android.graphics.drawable.StateListDrawable;
import android.os.Bundle;
import android.os.Handler;
import android.util.Log;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/** Écran d'accueil Nova. */
public class HomeActivity extends Activity {
    private static final String TAG = "Nova";
    private static final int COLS = 6;

    private final Handler h = new Handler();
    private float dp;
    private Prefs prefs;
    private FrameLayout root;
    private ScrollView scroll;
    private LinearLayout content;
    private TextView greeting, date, clock;
    private FrameLayout overlay;
    private List<AppEntry> apps = new ArrayList<>();
    private String appsSignature = "";
    private String focusPkg;
    private Tile firstTile;

    private final Runnable tick = this::updateClock;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        dp = getResources().getDisplayMetrics().density;
        prefs = new Prefs(this);

        root = new FrameLayout(this);
        root.setBackground(wallpaper());
        scroll = new ScrollView(this);
        scroll.setVerticalScrollBarEnabled(false);
        scroll.setFillViewport(true);
        scroll.setClipChildren(false);
        content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setClipChildren(false);
        content.setClipToPadding(false);
        content.setPadding(px(64), px(40), px(64), px(56));
        scroll.addView(content, new ScrollView.LayoutParams(-1, -2));
        root.addView(scroll, new FrameLayout.LayoutParams(-1, -1));
        setContentView(root);

        content.addView(header());
        // le chargement des applis se fait dans onResume
    }

    @Override
    protected void onResume() {
        super.onResume();
        updateClock();
        loadApps(false); // reconstruit seulement si des applis ont été installées ou supprimées
    }

    @Override
    protected void onPause() {
        super.onPause();
        h.removeCallbacks(tick);
    }

    /** Bouton HOME pressé alors qu'on est déjà sur l'accueil : retour en haut. */
    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        closeOverlay();
        scroll.smoothScrollTo(0, 0);
        if (firstTile != null) firstTile.requestFocus();
    }

    @Override
    public void onBackPressed() {
        if (overlay != null) closeOverlay(); // un écran d'accueil ne se ferme pas
    }

    @Override
    public boolean dispatchKeyEvent(KeyEvent e) {
        if (e.getKeyCode() == KeyEvent.KEYCODE_MENU && e.getAction() == KeyEvent.ACTION_UP && overlay == null) {
            View f = getCurrentFocus();
            if (f instanceof Tile) { showOptions(((Tile) f).entry); return true; }
        }
        return super.dispatchKeyEvent(e);
    }

    // ---------------------------------------------------------------- données

    private void loadApps(boolean force) {
        new Thread(() -> {
            List<AppEntry> list = Apps.load(this);
            StringBuilder sig = new StringBuilder();
            for (AppEntry a : list) sig.append(a.pkg).append(';');
            runOnUiThread(() -> {
                if (!force && sig.toString().equals(appsSignature)) return;
                appsSignature = sig.toString();
                apps = list;
                build();
            });
        }, "nova-load").start();
    }

    // ---------------------------------------------------------------- interface

    private void build() {
        View cur = getCurrentFocus();
        if (cur instanceof Tile) focusPkg = ((Tile) cur).entry.pkg;
        while (content.getChildCount() > 1) content.removeViewAt(1);
        firstTile = null;
        Tile toFocus = null;

        Set<String> hidden = prefs.hidden();
        Map<String, AppEntry> byPkg = new HashMap<>();
        for (AppEntry a : apps) byPkg.put(a.pkg, a);

        // Favoris : grandes tuiles, rangée défilante
        List<AppEntry> favs = new ArrayList<>();
        for (String p : prefs.favorites()) {
            AppEntry a = byPkg.get(p);
            if (a != null && !hidden.contains(p)) favs.add(a);
        }
        if (!favs.isEmpty()) {
            content.addView(sectionTitle("Favoris"));
            LinearLayout row = hRow();
            for (int i = 0; i < favs.size(); i++) {
                Tile t = tile(favs.get(i), 200, 112, row, i);
                t.onFocus = () -> scroll.smoothScrollTo(0, 0);
                if (firstTile == null) firstTile = t;
                if (favs.get(i).pkg.equals(focusPkg)) toFocus = t;
            }
            HorizontalScrollView hs = new HorizontalScrollView(this);
            hs.setHorizontalScrollBarEnabled(false);
            hs.setClipChildren(false);
            hs.setClipToPadding(false);
            hs.setPadding(px(4), px(18), px(4), px(30));
            hs.addView(row);
            content.addView(hs, new LinearLayout.LayoutParams(-1, -2));
        }

        // Toutes les applis (hors favoris et masquées) : grille
        List<AppEntry> rest = new ArrayList<>();
        for (AppEntry a : apps) if (!hidden.contains(a.pkg) && !favs.contains(a)) rest.add(a);
        if (!rest.isEmpty()) {
            content.addView(sectionTitle("Applications"));
            toFocus = grid(rest, toFocus);
        }

        // Réglages du Fire TV
        content.addView(sectionTitle("Réglages"));
        toFocus = grid(Apps.settings(), toFocus);

        Tile f = toFocus != null ? toFocus : firstTile;
        if (f != null && overlay == null) f.post(f::requestFocus);
    }

    private Tile grid(List<AppEntry> list, Tile toFocus) {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setClipChildren(false);
        box.setClipToPadding(false);
        box.setPadding(px(4), px(14), px(4), px(10));
        LinearLayout row = null;
        for (int i = 0; i < list.size(); i++) {
            if (i % COLS == 0) {
                row = hRow();
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, -2);
                lp.bottomMargin = px(14);
                box.addView(row, lp);
            }
            Tile t = tile(list.get(i), 124, 70, row, i % COLS);
            if (firstTile == null) firstTile = t;
            if (list.get(i).pkg.equals(focusPkg)) toFocus = t;
        }
        content.addView(box, new LinearLayout.LayoutParams(-1, -2));
        return toFocus;
    }

    private Tile tile(AppEntry e, int w, int hDp, LinearLayout row, int index) {
        Tile t = new Tile(this, e, w, hDp);
        t.setOnClickListener(v -> launch(e));
        t.setOnLongClickListener(v -> { showOptions(e); return true; });
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, -2);
        if (index > 0) lp.leftMargin = px(w >= 150 ? 26 : 20);
        row.addView(t, lp);
        return t;
    }

    private LinearLayout hRow() {
        LinearLayout r = new LinearLayout(this);
        r.setOrientation(LinearLayout.HORIZONTAL);
        r.setClipChildren(false);
        r.setClipToPadding(false);
        return r;
    }

    private View header() {
        LinearLayout hd = new LinearLayout(this);
        hd.setOrientation(LinearLayout.HORIZONTAL);
        hd.setGravity(Gravity.BOTTOM);
        LinearLayout left = new LinearLayout(this);
        left.setOrientation(LinearLayout.VERTICAL);
        greeting = text("", 34, "sans-serif-medium", 0xFFFFFFFF);
        date = text("", 15, "sans-serif", 0x99FFFFFF);
        date.setLetterSpacing(0.04f);
        left.addView(greeting);
        left.addView(date);
        hd.addView(left, new LinearLayout.LayoutParams(0, -2, 1f));
        clock = text("", 46, "sans-serif-light", 0xFFFFFFFF);
        hd.addView(clock);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.bottomMargin = px(22);
        hd.setLayoutParams(lp);
        return hd;
    }

    private TextView sectionTitle(String s) {
        TextView t = text(s, 18, "sans-serif-medium", 0xD9FFFFFF);
        t.setLetterSpacing(0.02f);
        t.setPadding(px(4), px(8), 0, 0);
        return t;
    }

    private TextView text(String s, int sp, String family, int color) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
        t.setTypeface(Typeface.create(family, Typeface.NORMAL));
        t.setTextColor(color);
        t.setIncludeFontPadding(false);
        return t;
    }

    private void updateClock() {
        Date now = new Date();
        Calendar cal = Calendar.getInstance();
        int hr = cal.get(Calendar.HOUR_OF_DAY);
        greeting.setText(hr < 5 ? "Bonne nuit" : hr < 18 ? "Bonjour" : "Bonsoir");
        String d = new SimpleDateFormat("EEEE d MMMM", Locale.FRANCE).format(now);
        date.setText(d.substring(0, 1).toUpperCase(Locale.FRANCE) + d.substring(1));
        clock.setText(new SimpleDateFormat("HH:mm", Locale.FRANCE).format(now));
        h.removeCallbacks(tick);
        h.postDelayed(tick, 60_000 - (System.currentTimeMillis() % 60_000) + 50);
    }

    /** Fond : nuit profonde avec deux halos colorés très doux (dessiné une seule fois). */
    private Drawable wallpaper() {
        GradientDrawable base = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                new int[]{0xFF0B0F1A, 0xFF07090F, 0xFF05060A});
        GradientDrawable glow1 = radial(0xFF1D3157, 0.12f, 0.0f, 900);
        glow1.setAlpha(150);
        GradientDrawable glow2 = radial(0xFF35204A, 0.95f, 1.0f, 800);
        glow2.setAlpha(110);
        return new LayerDrawable(new Drawable[]{base, glow1, glow2});
    }

    private GradientDrawable radial(int color, float cx, float cy, int radiusDp) {
        GradientDrawable g = new GradientDrawable();
        g.setGradientType(GradientDrawable.RADIAL_GRADIENT);
        g.setColors(new int[]{color, 0x00000000});
        g.setGradientCenter(cx, cy);
        g.setGradientRadius(px(radiusDp));
        return g;
    }

    // ---------------------------------------------------------------- actions

    private void launch(AppEntry e) {
        try {
            if (e.rootComponent != null) {
                final String comp = e.rootComponent;
                new Thread(() -> {
                    int code;
                    try {
                        Process pr = Runtime.getRuntime().exec(new String[]{"su", "-c", "am start -n " + comp});
                        code = pr.waitFor();
                    } catch (Exception ex) { code = -1; }
                    if (code != 0) runOnUiThread(() -> toast("Accès root refusé : autorise Nova dans Magisk"));
                }, "nova-su").start();
            } else {
                startActivity(e.intent);
            }
        } catch (Exception ex) {
            Log.w(TAG, "launch " + e.pkg, ex);
            toast("Impossible d'ouvrir " + e.label);
        }
    }

    private void showOptions(AppEntry e) {
        closeOverlay();
        boolean isSetting = e.pkg.startsWith("settings:");
        overlay = new FrameLayout(this);
        overlay.setBackgroundColor(0xB3000000);
        overlay.setClickable(true);

        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(px(28), px(24), px(28), px(20));
        GradientDrawable cbg = new GradientDrawable();
        cbg.setColor(0xF21A1F2B);
        cbg.setCornerRadius(px(18));
        card.setBackground(cbg);
        card.setElevation(px(24));
        TextView title = text(e.label, 22, "sans-serif-medium", 0xFFFFFFFF);
        title.setPadding(px(6), 0, 0, px(16));
        card.addView(title);

        List<View> buttons = new ArrayList<>();
        if (!isSetting) {
            boolean fav = prefs.isFavorite(e.pkg);
            buttons.add(button(fav ? "Retirer des favoris" : "Ajouter aux favoris", () -> { prefs.toggleFavorite(e.pkg); focusPkg = e.pkg; closeOverlay(); build(); }));
            if (fav) {
                buttons.add(button("Déplacer vers la gauche", () -> { prefs.moveFavorite(e.pkg, -1); focusPkg = e.pkg; closeOverlay(); build(); }));
                buttons.add(button("Déplacer vers la droite", () -> { prefs.moveFavorite(e.pkg, 1); focusPkg = e.pkg; closeOverlay(); build(); }));
            }
            buttons.add(button("Masquer cette appli", () -> { prefs.hide(e.pkg); focusPkg = null; closeOverlay(); build(); }));
        }
        buttons.add(button("Réafficher les applis masquées", () -> { prefs.unhideAll(); closeOverlay(); build(); }));
        buttons.add(button("Annuler", this::closeOverlay));
        for (View b : buttons) {
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
            lp.topMargin = px(6);
            card.addView(b, lp);
        }
        FrameLayout.LayoutParams clp = new FrameLayout.LayoutParams(px(460), -2, Gravity.CENTER);
        overlay.addView(card, clp);
        root.addView(overlay, new FrameLayout.LayoutParams(-1, -1));
        buttons.get(0).requestFocus();
    }

    private View button(String label, Runnable action) {
        TextView b = text(label, 16, "sans-serif-medium", 0xFFFFFFFF);
        b.setFocusable(true);
        b.setClickable(true);
        b.setPadding(px(18), px(12), px(18), px(12));
        StateListDrawable sl = new StateListDrawable();
        sl.addState(new int[]{android.R.attr.state_focused}, pill(0xFFFFFFFF));
        sl.addState(new int[]{}, pill(0x14FFFFFF));
        b.setBackground(sl);
        b.setTextColor(new ColorStateList(
                new int[][]{{android.R.attr.state_focused}, {}},
                new int[]{0xFF0B0F1A, 0xE6FFFFFF}));
        b.setOnClickListener(v -> action.run());
        return b;
    }

    private GradientDrawable pill(int color) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(color);
        g.setCornerRadius(px(12));
        return g;
    }

    private void closeOverlay() {
        if (overlay == null) return;
        root.removeView(overlay);
        overlay = null;
        View f = null;
        if (focusPkg != null) f = findTile(content, focusPkg);
        if (f == null) f = firstTile;
        if (f != null) f.requestFocus();
    }

    private Tile findTile(ViewGroup g, String pkg) {
        for (int i = 0; i < g.getChildCount(); i++) {
            View v = g.getChildAt(i);
            if (v instanceof Tile && ((Tile) v).entry.pkg.equals(pkg)) return (Tile) v;
            if (v instanceof ViewGroup) { Tile t = findTile((ViewGroup) v, pkg); if (t != null) return t; }
        }
        return null;
    }

    private void toast(String s) { Toast.makeText(this, s, Toast.LENGTH_LONG).show(); }

    private int px(float d) { return Math.round(d * dp); }
}
