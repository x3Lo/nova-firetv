package app.nova.firetv;

import android.app.Activity;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.ColorMatrix;
import android.graphics.ColorMatrixColorFilter;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.StateListDrawable;
import android.graphics.drawable.TransitionDrawable;
import android.os.Bundle;
import android.os.Handler;
import android.os.HandlerThread;
import android.util.Log;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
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

/** Écran d'accueil Nova, façon tvOS. */
public class HomeActivity extends Activity {
    private static final String TAG = "Nova";
    private static final int COLS = 5;

    private final Handler h = new Handler();
    private float dp;
    private Prefs prefs;
    private FrameLayout root;
    private ImageView hero;
    private Drawable heroCurrent, heroNeutral;
    private final Map<String, Drawable> heroCache = new HashMap<>();
    private AppEntry heroPending;
    private ScrollView scroll;
    private LinearLayout content, statsRow;
    private TextView greeting, date, clock;
    private TextView sTemp, sCpu, sRam, sStorage, sWifi, sUptime;
    private FrameLayout overlay;
    private List<AppEntry> apps = new ArrayList<>();
    private String appsSignature = "";
    private String focusPkg;
    private Tile firstTile;

    private final Stats stats = new Stats();
    private HandlerThread statsThread;
    private Handler statsHandler;

    private final Runnable tick = this::updateClock;
    private final Runnable heroApply = this::applyHero;
    private final Runnable statsTick = this::statsTick;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        dp = getResources().getDisplayMetrics().density;
        prefs = new Prefs(this);

        root = new FrameLayout(this);
        root.setBackgroundColor(Theme.BG_BOTTOM);

        // Fond « Top Shelf » : couleurs floutées de l'appli sélectionnée, en fondu
        heroNeutral = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                new int[]{Theme.BG_TOP, Theme.BG_BOTTOM});
        heroCurrent = heroNeutral;
        hero = new ImageView(this);
        hero.setScaleType(ImageView.ScaleType.FIT_XY);
        hero.setImageDrawable(heroCurrent);
        root.addView(hero, new FrameLayout.LayoutParams(-1, -1));
        View shade = new View(this);
        shade.setBackground(new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                new int[]{0x99000000, 0x40000000, 0xB3000000, 0xF2000000}));
        root.addView(shade, new FrameLayout.LayoutParams(-1, -1));

        scroll = new ScrollView(this);
        scroll.setVerticalScrollBarEnabled(false);
        scroll.setFillViewport(true);
        scroll.setClipChildren(false);
        content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setClipChildren(false);
        content.setClipToPadding(false);
        content.setPadding(px(64), px(20), px(56), px(56));
        scroll.addView(content, new ScrollView.LayoutParams(-1, -2));
        root.addView(scroll, new FrameLayout.LayoutParams(-1, -1));
        setContentView(root);

        content.addView(header());
    }

    @Override
    protected void onResume() {
        super.onResume();
        updateClock();
        statsRow.setVisibility(prefs.showStats() ? View.VISIBLE : View.GONE);
        startStats();
        loadApps(); // reconstruit seulement si des applis ont été installées ou supprimées
    }

    @Override
    protected void onPause() {
        super.onPause();
        h.removeCallbacks(tick);
        stopStats();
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

    private void loadApps() {
        new Thread(() -> {
            List<AppEntry> list = Apps.load(this);
            StringBuilder sig = new StringBuilder();
            for (AppEntry a : list) sig.append(a.pkg).append(';');
            runOnUiThread(() -> {
                if (sig.toString().equals(appsSignature)) return;
                appsSignature = sig.toString();
                apps = list;
                heroCache.clear();
                build();
            });
        }, "nova-load").start();
    }

    private void startStats() {
        if (!prefs.showStats() || statsThread != null) return;
        statsThread = new HandlerThread("nova-stats");
        statsThread.start();
        statsHandler = new Handler(statsThread.getLooper());
        statsHandler.post(statsTick);
    }

    private void stopStats() {
        if (statsThread == null) return;
        statsHandler.removeCallbacks(statsTick);
        statsThread.quitSafely();
        statsThread = null;
        statsHandler = null;
    }

    /** Tourne sur le fil « nova-stats » : lecture /proc et /sys, puis affichage. */
    private void statsTick() {
        stats.refresh(this);
        runOnUiThread(this::showStats);
        Handler sh = statsHandler;
        if (sh != null) sh.postDelayed(statsTick, 3000);
    }

    private void showStats() {
        sTemp.setText(stats.temp);
        sTemp.setTextColor(stats.tempC >= 75 ? Theme.RED : stats.tempC >= 62 ? Theme.YELLOW : 0xE6FFFFFF);
        sCpu.setText(stats.cpu);
        sRam.setText(stats.ram);
        sStorage.setText(stats.storage);
        sWifi.setText(stats.wifi);
        sUptime.setText(stats.uptime);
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
                Tile t = tile(favs.get(i), 200, 112, row, i, true);
                if (firstTile == null) firstTile = t;
                if (favs.get(i).pkg.equals(focusPkg)) toFocus = t;
            }
            HorizontalScrollView hs = new HorizontalScrollView(this);
            hs.setHorizontalScrollBarEnabled(false);
            hs.setClipChildren(false);
            hs.setClipToPadding(false);
            hs.setPadding(px(4), px(18), px(4), px(34));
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

        // Une seule tuile « Réglages », en bas : Fire TV + Nova dans un panneau
        List<AppEntry> settingsRow = new ArrayList<>();
        settingsRow.add(Apps.settingsTile());
        toFocus = grid(settingsRow, toFocus);

        Tile f = toFocus != null ? toFocus : firstTile;
        if (f != null && overlay == null) f.post(f::requestFocus);
    }

    private Tile grid(List<AppEntry> list, Tile toFocus) {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setClipChildren(false);
        box.setClipToPadding(false);
        box.setPadding(px(4), px(16), px(4), px(12));
        LinearLayout row = null;
        for (int i = 0; i < list.size(); i++) {
            if (i % COLS == 0) {
                row = hRow();
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, -2);
                lp.bottomMargin = px(30);
                box.addView(row, lp);
            }
            Tile t = tile(list.get(i), 150, 84, row, i % COLS, false);
            if (firstTile == null) firstTile = t;
            if (list.get(i).pkg.equals(focusPkg)) toFocus = t;
        }
        content.addView(box, new LinearLayout.LayoutParams(-1, -2));
        return toFocus;
    }

    private Tile tile(AppEntry e, int w, int hDp, LinearLayout row, int index, boolean topRow) {
        Tile t = new Tile(this, e, w, hDp);
        t.setOnClickListener(v -> launch(e));
        t.setOnLongClickListener(v -> { showOptions(e); return true; });
        t.onFocus = () -> {
            if (topRow) scroll.smoothScrollTo(0, 0);
            requestHero(e);
        };
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, -2);
        if (index > 0) lp.leftMargin = px(topRow ? 28 : 20);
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
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);

        // Statistiques du Fire TV : petite ligne discrète, tout en haut à droite
        statsRow = new LinearLayout(this);
        statsRow.setOrientation(LinearLayout.HORIZONTAL);
        statsRow.setGravity(Gravity.END | Gravity.CENTER_VERTICAL);
        sTemp = pill(statsRow, R.drawable.ic_temp);
        sCpu = pill(statsRow, R.drawable.ic_speed);
        sRam = pill(statsRow, R.drawable.ic_memory);
        sStorage = pill(statsRow, R.drawable.ic_storage);
        sWifi = pill(statsRow, R.drawable.ic_wifi);
        sUptime = pill(statsRow, R.drawable.ic_time);
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(-1, -2);
        slp.bottomMargin = px(10);
        box.addView(statsRow, slp);

        LinearLayout top = new LinearLayout(this);
        top.setOrientation(LinearLayout.HORIZONTAL);
        top.setGravity(Gravity.BOTTOM);
        LinearLayout left = new LinearLayout(this);
        left.setOrientation(LinearLayout.VERTICAL);
        greeting = text("", 32, "sans-serif-medium", Theme.LABEL);
        date = text("", 15, "sans-serif", Theme.LABEL_SECONDARY);
        date.setPadding(0, px(6), 0, 0);
        left.addView(greeting);
        left.addView(date);
        top.addView(left, new LinearLayout.LayoutParams(0, -2, 1f));
        clock = text("", 44, "sans-serif-light", Theme.LABEL);
        top.addView(clock);
        box.addView(top);

        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.bottomMargin = px(20);
        box.setLayoutParams(lp);
        return box;
    }

    /** Petite pastille « verre liquide » : fond gris translucide, reflet en haut, liseré clair. */
    private TextView pill(LinearLayout parent, int icon) {
        LinearLayout p = new LinearLayout(this);
        p.setOrientation(LinearLayout.HORIZONTAL);
        p.setGravity(Gravity.CENTER_VERTICAL);
        p.setPadding(px(9), px(4), px(11), px(4));
        GradientDrawable glass = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                new int[]{0x38FFFFFF, 0x1AFFFFFF, 0x24FFFFFF});
        glass.setCornerRadius(px(14));
        glass.setStroke(Math.max(1, px(0.75f)), 0x40FFFFFF);
        p.setBackground(glass);
        p.setElevation(px(2));
        p.setOutlineProvider(new RoundOutline(px(14)));
        ImageView ic = new ImageView(this);
        Drawable d = getDrawable(icon).mutate();
        d.setTint(0xCCFFFFFF);
        ic.setImageDrawable(d);
        LinearLayout.LayoutParams ilp = new LinearLayout.LayoutParams(px(12), px(12));
        ilp.rightMargin = px(5);
        p.addView(ic, ilp);
        TextView t = text("—", 11, "sans-serif-medium", 0xE6FFFFFF);
        p.addView(t);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, -2);
        if (parent.getChildCount() > 0) lp.leftMargin = px(7);
        parent.addView(p, lp);
        return t;
    }

    private TextView sectionTitle(String s) {
        TextView t = text(s, 17, "sans-serif-medium", Theme.LABEL_SECONDARY);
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
        int hr = Calendar.getInstance().get(Calendar.HOUR_OF_DAY);
        greeting.setText(hr < 5 ? "Bonne nuit" : hr < 18 ? "Bonjour" : "Bonsoir");
        String d = new SimpleDateFormat("EEEE d MMMM", Locale.FRANCE).format(now);
        date.setText(d.substring(0, 1).toUpperCase(Locale.FRANCE) + d.substring(1));
        clock.setText(new SimpleDateFormat("HH:mm", Locale.FRANCE).format(now));
        h.removeCallbacks(tick);
        h.postDelayed(tick, 60_000 - (System.currentTimeMillis() % 60_000) + 50);
    }

    // ---------------------------------------------------------------- fond dynamique

    /** Change le fond après un court délai (évite de recalculer en parcourant vite les tuiles). */
    private void requestHero(AppEntry e) {
        heroPending = e;
        h.removeCallbacks(heroApply);
        h.postDelayed(heroApply, 140);
    }

    private void applyHero() {
        Drawable target = heroNeutral;
        AppEntry e = heroPending;
        if (prefs.dynamicBackground() && e != null && e.banner instanceof BitmapDrawable) {
            target = heroCache.get(e.pkg);
            if (target == null) {
                target = blurred(((BitmapDrawable) e.banner).getBitmap());
                heroCache.put(e.pkg, target);
            }
        }
        if (target == heroCurrent) return;
        TransitionDrawable td = new TransitionDrawable(new Drawable[]{heroCurrent, target});
        td.setCrossFadeEnabled(true);
        hero.setImageDrawable(td);
        td.startTransition(320);
        heroCurrent = target;
    }

    /**
     * « Flou » très bon marché : l'image est réduite à 4x3 pixels puis agrandie avec filtrage,
     * ce qui ne garde que ses couleurs. Assombrie et un peu plus saturée pour un rendu tvOS.
     */
    private Drawable blurred(Bitmap src) {
        Bitmap tiny = Bitmap.createScaledBitmap(src, 4, 3, true);
        Bitmap mid = Bitmap.createScaledBitmap(tiny, 16, 9, true);
        Bitmap soft = Bitmap.createScaledBitmap(mid, 160, 90, true);
        tiny.recycle();
        mid.recycle();
        Bitmap out = Bitmap.createBitmap(160, 90, Bitmap.Config.ARGB_8888);
        ColorMatrix cm = new ColorMatrix();
        cm.setSaturation(1.4f);
        ColorMatrix dim = new ColorMatrix();
        dim.setScale(0.42f, 0.42f, 0.42f, 1f);
        cm.postConcat(dim);
        Paint paint = new Paint(Paint.FILTER_BITMAP_FLAG);
        paint.setColorFilter(new ColorMatrixColorFilter(cm));
        new Canvas(out).drawBitmap(soft, 0, 0, paint);
        soft.recycle();
        BitmapDrawable bd = new BitmapDrawable(getResources(), out);
        bd.setFilterBitmap(true);
        return bd;
    }

    // ---------------------------------------------------------------- actions

    private void launch(AppEntry e) {
        try {
            if ("nova:settings".equals(e.action)) {
                showNovaSettings(0);
            } else if (e.rootComponent != null) {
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

    /** Menu ☰ d'une tuile. */
    private void showOptions(AppEntry e) {
        if (e.isShortcut()) { if ("nova:settings".equals(e.action)) showNovaSettings(0); return; }
        boolean fav = prefs.isFavorite(e.pkg);
        List<String> labels = new ArrayList<>();
        List<Runnable> actions = new ArrayList<>();
        labels.add(fav ? "Retirer des favoris" : "Ajouter aux favoris");
        actions.add(() -> { prefs.toggleFavorite(e.pkg); focusPkg = e.pkg; closeOverlay(); build(); });
        if (fav) {
            labels.add("Déplacer vers la gauche");
            actions.add(() -> { prefs.moveFavorite(e.pkg, -1); focusPkg = e.pkg; closeOverlay(); build(); });
            labels.add("Déplacer vers la droite");
            actions.add(() -> { prefs.moveFavorite(e.pkg, 1); focusPkg = e.pkg; closeOverlay(); build(); });
        }
        labels.add("Masquer cette appli");
        actions.add(() -> { prefs.hide(e.pkg); focusPkg = null; closeOverlay(); build(); });
        labels.add("Annuler");
        actions.add(this::closeOverlay);
        showSheet(e.label, null, labels, actions, 0);
    }

    /** Panneau « Réglages » : réglages du Fire TV puis réglages de Nova. */
    private void showNovaSettings(int focusIndex) {
        boolean st = prefs.showStats(), dyn = prefs.dynamicBackground();
        List<String> labels = new ArrayList<>();
        List<Runnable> actions = new ArrayList<>();
        labels.add("#Fire TV");
        actions.add(null);
        for (AppEntry e : Apps.settings()) {
            labels.add(e.label + "\t›");
            actions.add(() -> { closeOverlay(); launch(e); });
        }
        labels.add("#Écran d'accueil Nova");
        actions.add(null);
        labels.add("Statistiques en haut\t" + (st ? "Activé" : "Désactivé"));
        final int iStats = labels.size() - 1;
        actions.add(() -> {
            prefs.setShowStats(!st);
            statsRow.setVisibility(!st ? View.VISIBLE : View.GONE);
            if (!st) startStats(); else stopStats();
            showNovaSettings(iStats);
        });
        labels.add("Fond aux couleurs de l'appli\t" + (dyn ? "Activé" : "Désactivé"));
        final int iDyn = labels.size() - 1;
        actions.add(() -> {
            prefs.setDynamicBackground(!dyn);
            heroPending = null;
            applyHero();
            showNovaSettings(iDyn);
        });
        labels.add("Réafficher les applis masquées");
        actions.add(() -> { prefs.unhideAll(); closeOverlay(); build(); toast("Toutes les applis sont de nouveau visibles"); });
        showPanel("Réglages", labels, actions, focusIndex);
    }

    /** Panneau latéral façon tvOS, à droite, défilant. Un libellé « #… » est un titre de section. */
    private void showPanel(String titleText, List<String> labels, List<Runnable> actions, int focusIndex) {
        if (overlay != null) { root.removeView(overlay); overlay = null; }
        overlay = new FrameLayout(this);
        overlay.setBackground(new GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT,
                new int[]{0x33000000, 0xB3000000}));
        overlay.setClickable(true);

        LinearLayout panel = new LinearLayout(this);
        panel.setOrientation(LinearLayout.VERTICAL);
        GradientDrawable pbg = new GradientDrawable();
        pbg.setColor(Theme.OVERLAY_CARD);
        pbg.setCornerRadius(px(24));
        pbg.setStroke(Math.max(1, px(0.75f)), 0x26FFFFFF);
        panel.setBackground(pbg);
        panel.setElevation(px(24));
        panel.setOutlineProvider(new RoundOutline(px(24)));
        panel.setClipToOutline(true);
        TextView title = text(titleText, 24, "sans-serif-medium", Theme.LABEL);
        title.setPadding(px(30), px(26), px(30), px(8));
        panel.addView(title);

        ScrollView sv = new ScrollView(this);
        sv.setVerticalScrollBarEnabled(false);
        LinearLayout list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        list.setPadding(px(22), 0, px(22), px(22));
        View toFocus = null, first = null;
        for (int i = 0; i < labels.size(); i++) {
            String l = labels.get(i);
            if (l.startsWith("#")) {
                TextView h = text(l.substring(1).toUpperCase(Locale.FRANCE), 12, "sans-serif-medium", Theme.LABEL_SECONDARY);
                h.setLetterSpacing(0.06f);
                h.setPadding(px(10), px(18), 0, px(4));
                list.addView(h);
                continue;
            }
            View b = button(l, actions.get(i));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
            lp.topMargin = px(5);
            list.addView(b, lp);
            if (first == null) first = b;
            if (i == focusIndex) toFocus = b;
        }
        sv.addView(list);
        panel.addView(sv, new LinearLayout.LayoutParams(-1, 0, 1f));
        FrameLayout.LayoutParams plp = new FrameLayout.LayoutParams(px(440), -1, Gravity.END);
        plp.setMargins(0, px(24), px(24), px(24));
        overlay.addView(panel, plp);
        root.addView(overlay, new FrameLayout.LayoutParams(-1, -1));
        View f = toFocus != null ? toFocus : first;
        if (f != null) f.requestFocus();
    }

    /** Feuille modale centrée façon tvOS : une liste de boutons pleine largeur. */
    private void showSheet(String titleText, String subtitle, List<String> labels, List<Runnable> actions, int focusIndex) {
        if (overlay != null) { root.removeView(overlay); overlay = null; }
        overlay = new FrameLayout(this);
        overlay.setBackgroundColor(0xB3000000);
        overlay.setClickable(true);

        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(px(26), px(24), px(26), px(20));
        GradientDrawable cbg = new GradientDrawable();
        cbg.setColor(Theme.OVERLAY_CARD);
        cbg.setCornerRadius(px(20));
        card.setBackground(cbg);
        card.setElevation(px(24));
        TextView title = text(titleText, 22, "sans-serif-medium", Theme.LABEL);
        title.setPadding(px(6), 0, 0, subtitle == null ? px(16) : px(4));
        card.addView(title);
        if (subtitle != null) {
            TextView sub = text(subtitle, 13, "sans-serif", Theme.LABEL_SECONDARY);
            sub.setPadding(px(6), 0, 0, px(16));
            card.addView(sub);
        }

        List<View> buttons = new ArrayList<>();
        for (int i = 0; i < labels.size(); i++) {
            View b = button(labels.get(i), actions.get(i));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
            lp.topMargin = px(6);
            card.addView(b, lp);
            buttons.add(b);
        }
        overlay.addView(card, new FrameLayout.LayoutParams(px(480), -2, Gravity.CENTER));
        root.addView(overlay, new FrameLayout.LayoutParams(-1, -1));
        buttons.get(Math.min(focusIndex, buttons.size() - 1)).requestFocus();
    }

    /** Bouton de feuille. « Libellé\tÉtat » affiche l'état à droite, en gris. */
    private View button(String label, Runnable action) {
        String[] parts = label.split("\t");
        LinearLayout b = new LinearLayout(this);
        b.setOrientation(LinearLayout.HORIZONTAL);
        b.setGravity(Gravity.CENTER_VERTICAL);
        b.setFocusable(true);
        b.setClickable(true);
        b.setPadding(px(18), px(13), px(18), px(13));
        StateListDrawable sl = new StateListDrawable();
        sl.addState(new int[]{android.R.attr.state_focused}, rounded(0xFFFFFFFF));
        sl.addState(new int[]{}, rounded(0x14FFFFFF));
        b.setBackground(sl);
        ColorStateList main = new ColorStateList(new int[][]{{android.R.attr.state_focused}, {}},
                new int[]{0xFF000000, 0xF2FFFFFF});
        ColorStateList sec = new ColorStateList(new int[][]{{android.R.attr.state_focused}, {}},
                new int[]{0x99000000, Theme.LABEL_SECONDARY});
        TextView t = text(parts[0], 16, "sans-serif-medium", 0xFFFFFFFF);
        t.setTextColor(main);
        t.setDuplicateParentStateEnabled(true);
        b.addView(t, new LinearLayout.LayoutParams(0, -2, 1f));
        if (parts.length > 1) {
            TextView v = text(parts[1], 15, "sans-serif", 0xFFFFFFFF);
            v.setTextColor(sec);
            v.setDuplicateParentStateEnabled(true);
            b.addView(v);
        }
        b.setOnClickListener(v -> action.run());
        return b;
    }

    private GradientDrawable rounded(int color) {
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
        if (f == null) f = findTile(content, "nova:settings");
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
