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
    private SmoothScroll.Vertical scroll;
    private LinearLayout content, statsRow;
    private TextView greeting, date, clock, wxText;
    private ImageView wxIcon;
    private LinearLayout wxRow;
    private long wxFetched;
    private volatile boolean wxLoading;
    private TextView sTemp, sCpu, sRam, sStorage, sWifi, sUptime;
    private Sounds sounds;
    private final List<Layer> layers = new ArrayList<>();
    private Layer folderLayer;
    private LinearLayout folderGrid;
    private List<AppEntry> folderApps = new ArrayList<>();

    /** Écran posé par-dessus l'accueil (dossier, réglages, menu) ; Retour le ferme. */
    static final class Layer {
        View view;
        View returnFocus;
        Runnable onBack;
    }
    private List<AppEntry> apps = new ArrayList<>();
    private final Set<String> visibleFavs = new java.util.HashSet<>();
    private volatile boolean loading;
    private boolean safe;
    private final Runnable stable = () -> CrashGuard.reset(this);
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
        CrashGuard.install(this);
        if (CrashGuard.tripped(this)) { safeMode(); return; } // avant tout le reste : doit marcher même si Nova est cassé
        prefs = new Prefs(this);
        sounds = new Sounds(this, prefs.sounds());

        root = new FrameLayout(this);

        // Fond « Top Shelf » : couleurs floutées de l'appli sélectionnée, en fondu
        heroNeutral = backdrop(null);
        heroCurrent = heroNeutral;
        hero = new ImageView(this);
        hero.setScaleType(ImageView.ScaleType.FIT_XY);
        hero.setImageDrawable(heroCurrent);
        root.addView(hero, new FrameLayout.LayoutParams(-1, -1));

        scroll = new SmoothScroll.Vertical(this);
        scroll.setVerticalScrollBarEnabled(false);
        scroll.setFillViewport(true);
        scroll.setClipChildren(false);
        content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setClipChildren(false);
        content.setClipToPadding(false);
        content.setPadding(px(64), px(20), px(64), px(56)); // même marge à gauche et à droite
        scroll.addView(content, new ScrollView.LayoutParams(-1, -2));
        root.addView(scroll, new FrameLayout.LayoutParams(-1, -1));
        setContentView(root);
        getWindow().setBackgroundDrawable(null); // le fond de Nova couvre tout : pas de peinture en double

        content.addView(header());
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (safe) return;
        h.removeCallbacks(stable);
        h.postDelayed(stable, 20_000); // 20 s sans plantage : tout va bien
        updateClock();
        statsRow.setVisibility(prefs.showStats() ? View.VISIBLE : View.GONE);
        startStats();
        loadApps(); // reconstruit seulement si des applis ont été installées ou supprimées
        showWeather();
        if (System.currentTimeMillis() - wxFetched > 30 * 60_000L) refreshWeather();
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        if (sounds != null) sounds.release();
    }

    @Override
    protected void onPause() {
        super.onPause();
        h.removeCallbacks(stable);
        if (safe) return;
        h.removeCallbacks(tick);
        stopStats();
    }

    /** Bouton HOME pressé alors qu'on est déjà sur l'accueil : retour en haut. */
    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        if (safe) return;
        while (!layers.isEmpty()) popLayer();
        scroll.glideTo(0);
        if (firstTile != null) firstTile.requestFocus();
    }

    @Override
    public void onBackPressed() {
        if (safe || layers.isEmpty()) return; // un écran d'accueil ne se ferme pas
        sounds.back();
        Layer top = layers.get(layers.size() - 1);
        if (top.onBack != null) top.onBack.run(); else popLayer();
    }

    /**
     * Navigation à la télécommande gérée par Nova : focus suivant + son doux de Nova
     * (au lieu du son système de Fire OS), sélection avec son, touche Menu.
     */
    @Override
    public boolean dispatchKeyEvent(KeyEvent e) {
        if (safe) return super.dispatchKeyEvent(e); // mode secours : navigation Android standard
        int code = e.getKeyCode();
        int dir = code == KeyEvent.KEYCODE_DPAD_UP ? View.FOCUS_UP
                : code == KeyEvent.KEYCODE_DPAD_DOWN ? View.FOCUS_DOWN
                : code == KeyEvent.KEYCODE_DPAD_LEFT ? View.FOCUS_LEFT
                : code == KeyEvent.KEYCODE_DPAD_RIGHT ? View.FOCUS_RIGHT : 0;
        View cur = getCurrentFocus();
        if (dir != 0 && cur == null) {
            if (e.getAction() == KeyEvent.ACTION_DOWN) {
                View f = fallbackFocus();
                if (f != null) f.requestFocus();
            }
            return true;
        }
        if (dir != 0) {
            if (e.getAction() == KeyEvent.ACTION_DOWN) {
                View next = cur.focusSearch(dir);
                if (next != null && next != cur && next.requestFocus(dir)) sounds.focus();
            }
            return true;
        }
        if ((code == KeyEvent.KEYCODE_DPAD_CENTER || code == KeyEvent.KEYCODE_ENTER)
                && e.getAction() == KeyEvent.ACTION_UP && cur != null && cur.isClickable()) {
            sounds.select();
        }
        if (code == KeyEvent.KEYCODE_MENU) {
            if (e.getAction() == KeyEvent.ACTION_UP && cur instanceof Tile
                    && !((Tile) cur).entry.isShortcut()
                    && (layers.isEmpty() || layers.get(layers.size() - 1) == folderLayer)) {
                sounds.select();
                showOptions(((Tile) cur).entry);
            }
            return true;
        }
        return super.dispatchKeyEvent(e);
    }

    // ---------------------------------------------------------------- mode secours

    /**
     * Nova a planté plusieurs fois de suite : écran minimal (aucune appli chargée) qui propose
     * de réactiver l'accueil Amazon. Rien n'est fait sans confirmation.
     */
    private void safeMode() {
        safe = true;
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setGravity(Gravity.CENTER);
        box.setBackgroundColor(0xFF1C1C1E);
        box.setPadding(px(120), 0, px(120), 0);
        TextView t = text("Nova a rencontré un problème", 28, "sans-serif-medium", Theme.LABEL);
        t.setGravity(Gravity.CENTER_HORIZONTAL);
        box.addView(t);
        TextView d = text("L'écran d'accueil a planté plusieurs fois de suite. Tu peux réactiver "
                + "l'accueil Amazon pour garder un Fire TV utilisable, ou réessayer Nova.", 17, "sans-serif", Theme.LABEL_SECONDARY);
        d.setGravity(Gravity.CENTER_HORIZONTAL);
        d.setLineSpacing(0, 1.2f);
        d.setPadding(0, px(14), 0, px(28));
        box.addView(d, new LinearLayout.LayoutParams(px(560), -2));
        View retry = button("Réessayer Nova", () -> { CrashGuard.reset(this); recreate(); });
        View amazon = button("Réactiver l'accueil Amazon", this::restoreAmazonHome);
        box.addView(retry, new LinearLayout.LayoutParams(px(420), -2));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(px(420), -2);
        lp.topMargin = px(10);
        box.addView(amazon, lp);
        setContentView(box);
        retry.requestFocus();
    }

    /** Réactive les deux écrans d'accueil Amazon (root), puis ouvre l'accueil Amazon. */
    private void restoreAmazonHome() {
        new Thread(() -> {
            boolean ok;
            try {
                ok = Runtime.getRuntime().exec(new String[]{"su", "-c",
                        "pm enable com.amazon.firehomestarter/.HomeStarterActivity && "
                                + "pm enable com.amazon.tv.launcher/.ui.HomeActivity_vNext"}).waitFor() == 0;
            } catch (Exception e) {
                ok = false;
            }
            final boolean r = ok;
            runOnUiThread(() -> {
                if (!r) { toast("Accès root refusé : autorise Nova dans Magisk"); return; }
                CrashGuard.reset(this);
                toast("Accueil Amazon réactivé. Au prochain appui sur HOME, choisis l'accueil Amazon.");
                try {
                    startActivity(new Intent().setClassName("com.amazon.tv.launcher",
                            "com.amazon.tv.launcher.ui.HomeActivity_vNext").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
                } catch (Exception ignored) { }
            });
        }, "nova-restore").start();
    }

    // ---------------------------------------------------------------- données

    /**
     * Au retour sur l'accueil : on compare d'abord une empreinte légère (paquets + dates de mise
     * à jour). Les bannières et icônes ne sont redessinées que si une appli a changé.
     */
    private void loadApps() {
        if (loading) return;
        loading = true;
        final String known = appsSignature;
        new Thread(() -> {
            try {
                String sig = Apps.signature(this);
                if (sig.equals(known)) { loading = false; return; }
                List<AppEntry> list = Apps.load(this);
                runOnUiThread(() -> {
                    try {
                        appsSignature = sig;
                        apps = list;
                        heroCache.clear();
                        build();
                    } finally {
                        loading = false; // libéré seulement une fois l'accueil reconstruit
                    }
                });
            } catch (RuntimeException ex) {
                loading = false;
                throw ex;
            }
        }, "nova-load").start();
    }

    private void startStats() {
        if (!prefs.showStats() || statsThread != null) return;
        stats.resetCpu();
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
        visibleFavs.clear();
        for (AppEntry a : favs) visibleFavs.add(a.pkg);
        if (!favs.isEmpty()) {
            content.addView(sectionTitle("Favoris"));
            LinearLayout row = hRow();
            for (int i = 0; i < favs.size(); i++) {
                Tile t = tile(favs.get(i), 200, 112, row, i, true);
                if (firstTile == null) firstTile = t;
                if (favs.get(i).pkg.equals(focusPkg)) toFocus = t;
            }
            HorizontalScrollView hs = new SmoothScroll.Horizontal(this);
            hs.setHorizontalScrollBarEnabled(false);
            hs.setClipChildren(false);
            hs.setClipToPadding(false);
            hs.setPadding(px(4), px(18), px(4), px(34));
            hs.addView(row);
            content.addView(hs, new LinearLayout.LayoutParams(-1, -2));
        }

        // Les autres applis vont dans le dossier « Applications »
        List<AppEntry> rest = new ArrayList<>();
        for (AppEntry a : apps) if (!hidden.contains(a.pkg) && !favs.contains(a)) rest.add(a);
        folderApps = rest;

        // Rangée du bas : dossier Applications + Réglages
        LinearLayout bottom = hRow();
        List<AppEntry> tiles = new ArrayList<>();
        if (!rest.isEmpty()) tiles.add(appsFolder(rest));
        tiles.add(Apps.settingsTile());
        for (int i = 0; i < tiles.size(); i++) {
            Tile t = tile(tiles.get(i), 150, 84, bottom, i, false);
            if (firstTile == null) firstTile = t;
            if (tiles.get(i).pkg.equals(focusPkg)) toFocus = t;
        }
        LinearLayout box = new LinearLayout(this);
        box.setClipChildren(false);
        box.setClipToPadding(false);
        box.setPadding(px(4), px(4), px(4), px(12));
        box.addView(bottom);
        content.addView(box, new LinearLayout.LayoutParams(-1, -2));

        if (folderLayer != null) fillFolder();
        Tile f = toFocus != null ? toFocus : firstTile;
        if (f != null && layers.isEmpty()) f.post(f::requestFocus);
    }

    private AppEntry appsFolder(List<AppEntry> rest) {
        AppEntry e = new AppEntry();
        e.pkg = "nova:apps";
        e.action = "nova:apps";
        e.label = "Applications";
        e.captionAlways = true;
        e.minis = new ArrayList<>();
        for (AppEntry a : rest) {
            if (a.icon != null) e.minis.add(a.icon);
            if (e.minis.size() == 6) break;
        }
        return e;
    }

    private Tile tile(AppEntry e, int w, int hDp, LinearLayout row, int index, boolean topRow) {
        Tile t = new Tile(this, e, w, hDp);
        t.setOnClickListener(v -> launch(e));
        t.setOnLongClickListener(v -> { showOptions(e); return true; });
        t.onFocus = () -> {
            if (topRow) scroll.glideTo(0);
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
        LinearLayout right = new LinearLayout(this);
        right.setOrientation(LinearLayout.VERTICAL);
        right.setGravity(Gravity.END);
        clock = text("", 32, "sans-serif-medium", Theme.LABEL); // même taille que « Bonjour » : lignes alignées
        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(-2, -2);
        clp.gravity = Gravity.END; // heure et météo alignées à droite, comme les pastilles
        right.addView(clock, clp);
        // Météo : petite ligne sous l'heure
        wxRow = new LinearLayout(this);
        wxRow.setOrientation(LinearLayout.HORIZONTAL);
        wxRow.setGravity(Gravity.CENTER_VERTICAL);
        wxIcon = new ImageView(this);
        LinearLayout.LayoutParams wil = new LinearLayout.LayoutParams(px(15), px(15));
        wil.rightMargin = px(7);
        wxRow.addView(wxIcon, wil);
        wxText = text("", 15, "sans-serif", Theme.LABEL_SECONDARY);
        wxRow.addView(wxText);
        wxRow.setVisibility(View.GONE);
        LinearLayout.LayoutParams wlp = new LinearLayout.LayoutParams(-2, -2);
        wlp.topMargin = px(6);
        wlp.gravity = Gravity.END;
        right.addView(wxRow, wlp);
        top.addView(right);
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
        String hello = hr < 5 ? "Bonne nuit" : hr < 18 ? "Bonjour" : "Bonsoir";
        String name = prefs.name();
        greeting.setText(name.isEmpty() ? hello : hello + " " + name);
        String d = new SimpleDateFormat("EEEE d MMMM", Locale.FRANCE).format(now);
        date.setText(d.substring(0, 1).toUpperCase(Locale.FRANCE) + d.substring(1));
        clock.setText(new SimpleDateFormat("HH:mm", Locale.FRANCE).format(now));
        if (System.currentTimeMillis() - wxFetched > 30 * 60_000L) refreshWeather();
        h.removeCallbacks(tick);
        h.postDelayed(tick, 60_000 - (System.currentTimeMillis() % 60_000) + 50);
    }

    // ---------------------------------------------------------------- fond dynamique

    /** Change le fond après un court délai (évite de recalculer en parcourant vite les tuiles). */
    private void requestHero(AppEntry e) {
        if (!layers.isEmpty()) return; // accueil caché : rien à calculer
        heroPending = e;
        h.removeCallbacks(heroApply);
        h.postDelayed(heroApply, 260);
    }

    private void applyHero() {
        AppEntry e = heroPending;
        if (prefs.dynamicBackground() && e != null && e.banner instanceof BitmapDrawable) {
            Drawable cached = heroCache.get(e.pkg);
            if (cached != null) { showHero(cached); return; }
            final Bitmap src = ((BitmapDrawable) e.banner).getBitmap();
            new Thread(() -> {
                Drawable d = backdrop(src); // calcul hors du fil d'affichage : pas d'à-coup
                runOnUiThread(() -> {
                    heroCache.put(e.pkg, d);
                    if (heroPending == e) showHero(d);
                });
            }, "nova-blur").start();
        } else {
            showHero(heroNeutral);
        }
    }

    private void showHero(Drawable target) {
        if (target == heroCurrent) return;
        TransitionDrawable td = new TransitionDrawable(new Drawable[]{heroCurrent, target});
        td.setCrossFadeEnabled(true);
        hero.setImageDrawable(td);
        td.startTransition(320);
        heroCurrent = target;
    }

    /**
     * Fond de l'accueil en une seule petite image (160 x 90, agrandie avec filtrage) :
     * couleurs floutées de l'appli (ou dégradé gris neutre) ET voile sombre déjà fusionnés.
     * Une seule couche plein écran à peindre au lieu de deux : c'est ce qui coûte le plus
     * cher au processeur graphique du Fire TV.
     */
    private Drawable backdrop(Bitmap src) {
        Bitmap out = Bitmap.createBitmap(160, 90, Bitmap.Config.ARGB_8888);
        Canvas cv = new Canvas(out);
        if (src != null) {
            // « flou » : réduite à 4 x 3 pixels puis agrandie, il ne reste que les couleurs
            Bitmap tiny = Bitmap.createScaledBitmap(src, 4, 3, true);
            Bitmap mid = Bitmap.createScaledBitmap(tiny, 16, 9, true);
            Bitmap soft = Bitmap.createScaledBitmap(mid, 160, 90, true);
            tiny.recycle();
            mid.recycle();
            ColorMatrix cm = new ColorMatrix();
            cm.setSaturation(1.4f);
            ColorMatrix dim = new ColorMatrix();
            dim.setScale(0.42f, 0.42f, 0.42f, 1f);
            cm.postConcat(dim);
            Paint paint = new Paint(Paint.FILTER_BITMAP_FLAG);
            paint.setColorFilter(new ColorMatrixColorFilter(cm));
            cv.drawBitmap(soft, 0, 0, paint);
            soft.recycle();
        } else {
            GradientDrawable g = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                    Theme.BG_COLORS[Math.min(Math.max(prefs.background(), 0), Theme.BG_COLORS.length - 1)]);
            g.setBounds(0, 0, 160, 90);
            g.draw(cv);
        }
        GradientDrawable shade = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                new int[]{0x99000000, 0x40000000, 0xB3000000, 0xF2000000});
        shade.setBounds(0, 0, 160, 90);
        shade.draw(cv);
        BitmapDrawable bd = new BitmapDrawable(getResources(), out);
        bd.setFilterBitmap(true);
        return bd;
    }

    // ---------------------------------------------------------------- écrans superposés

    private void pushLayer(View v, View focus, Runnable onBack) {
        Layer l = new Layer();
        l.view = v;
        l.returnFocus = getCurrentFocus();
        l.onBack = onBack;
        root.addView(v, new FrameLayout.LayoutParams(-1, -1));
        layers.add(l);
        if (focus != null) focus.requestFocus();
        updateFocusBlocking();
    }

    private void popLayer() {
        if (layers.isEmpty()) return;
        Layer l = layers.remove(layers.size() - 1);
        if (l == folderLayer) { folderLayer = null; folderGrid = null; }
        updateFocusBlocking();
        root.removeView(l.view);
        View f = l.returnFocus;
        if (f == null || !f.isAttachedToWindow() || !f.isShown()) f = fallbackFocus();
        if (f != null) f.requestFocus();
    }

    /** Seul l'écran du dessus peut recevoir le focus (rien ne « fuit » vers l'accueil derrière). */
    private void updateFocusBlocking() {
        int n = layers.size();
        scroll.setDescendantFocusability(n == 0 ? ViewGroup.FOCUS_AFTER_DESCENDANTS : ViewGroup.FOCUS_BLOCK_DESCENDANTS);
        for (int i = 0; i < n; i++) {
            ((ViewGroup) layers.get(i).view).setDescendantFocusability(
                    i == n - 1 ? ViewGroup.FOCUS_AFTER_DESCENDANTS : ViewGroup.FOCUS_BLOCK_DESCENDANTS);
        }
    }

    private View fallbackFocus() {
        View top = layers.isEmpty() ? content : layers.get(layers.size() - 1).view;
        if (focusPkg != null && top instanceof ViewGroup) {
            Tile t = findTile((ViewGroup) top, focusPkg);
            if (t != null) return t;
        }
        ArrayList<View> fs = new ArrayList<>();
        top.addFocusables(fs, View.FOCUS_DOWN);
        return fs.isEmpty() ? null : fs.get(0);
    }

    // ---------------------------------------------------------------- actions

    private void launch(AppEntry e) {
        try {
            if ("nova:settings".equals(e.action)) {
                openSettings();
            } else if ("nova:apps".equals(e.action)) {
                openFolder();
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

    /** Dossier « Applications » plein écran, façon tvOS : fond assombri, titre, grille. */
    private void openFolder() {
        FrameLayout v = new FrameLayout(this);
        v.setBackground(new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                new int[]{0xF71C1C1E, 0xFA0B0B0C}));
        v.setClickable(true);
        TextView title = text("Applications", 30, "sans-serif-medium", Theme.LABEL);
        title.setGravity(Gravity.CENTER_HORIZONTAL);
        FrameLayout.LayoutParams tlp = new FrameLayout.LayoutParams(-1, -2, Gravity.TOP);
        tlp.topMargin = px(40);
        v.addView(title, tlp);
        ScrollView sv = new SmoothScroll.Vertical(this);
        sv.setVerticalScrollBarEnabled(false);
        sv.setClipChildren(false);
        folderGrid = new LinearLayout(this);
        folderGrid.setOrientation(LinearLayout.VERTICAL);
        folderGrid.setClipChildren(false);
        folderGrid.setClipToPadding(false);
        // Grille alignée à gauche, centrée dans l'écran (5 x 150 dp + 4 x 20 dp)
        int side = Math.max(0, (int) ((getResources().getDisplayMetrics().widthPixels / dp - (COLS * 150 + (COLS - 1) * 20)) / 2));
        folderGrid.setPadding(px(side), px(24), px(side), px(40));
        sv.addView(folderGrid, new FrameLayout.LayoutParams(-1, -2));
        FrameLayout.LayoutParams slp = new FrameLayout.LayoutParams(-1, -1);
        slp.topMargin = px(96);
        v.addView(sv, slp);
        Layer l = new Layer();
        l.view = v;
        l.returnFocus = getCurrentFocus();
        folderLayer = l;
        Tile first = fillFolder();
        root.addView(v, new FrameLayout.LayoutParams(-1, -1));
        layers.add(l);
        if (first != null) first.requestFocus();
        updateFocusBlocking();
    }

    /** (Re)remplit la grille du dossier ; renvoie la tuile à sélectionner. */
    private Tile fillFolder() {
        if (folderGrid == null) return null;
        View cur = getCurrentFocus();
        String keep = cur instanceof Tile ? ((Tile) cur).entry.pkg : null;
        folderGrid.removeAllViews();
        Tile first = null, again = null;
        LinearLayout row = null;
        for (int i = 0; i < folderApps.size(); i++) {
            if (i % COLS == 0) {
                row = hRow();
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, -2);
                lp.bottomMargin = px(34);
                folderGrid.addView(row, lp);
            }
            Tile t = tile(folderApps.get(i), 150, 84, row, i % COLS, false);
            if (first == null) first = t;
            if (folderApps.get(i).pkg.equals(keep)) again = t;
        }
        Tile f = again != null ? again : first;
        if (cur != null && !cur.isAttachedToWindow() && f != null) f.requestFocus();
        return f;
    }

    /** Écran Réglages façon tvOS (Fire TV + Nova). */
    private void openSettings() {
        SettingsScreen s = new SettingsScreen(this);
        SettingsScreen.Page home = new SettingsScreen.Page("Réglages", () -> {
                List<SettingsScreen.Row> r = new ArrayList<>();
                r.add(link("Écran d'accueil", R.drawable.ic_nova,
                        "Statistiques, fond, sons de navigation et applis masquées.", () -> s.push(novaPage(s))));
                r.add(link("Économiseur d'écran", R.drawable.ic_time,
                        "Ce qui s'affiche quand le Fire TV reste inactif.", () -> s.push(dreamPage(s))));
                r.add(fireRow("Vidéo et audio", R.drawable.ic_display, "Résolution, fréquence, HDR, son et volume.", Apps.SET_DISPLAY));
                r.add(fireRow("Réseau", R.drawable.ic_wifi, "Wi-Fi et connexion Internet.", Apps.SET_NETWORK));
                r.add(fireRow("Télécommandes et appareils", R.drawable.ic_remote, "Télécommandes, manettes et appareils Bluetooth.", Apps.SET_REMOTES));
                r.add(fireRow("Applications", R.drawable.ic_apps, "Applis installées : stockage, données, désinstallation.", Apps.SET_APPS));
                r.add(fireRow("Préférences", R.drawable.ic_tune, "Langue, fuseau horaire, contrôle parental, notifications.", Apps.SET_PREFS));
                r.add(fireRow("Système", R.drawable.ic_info, "À propos, stockage et redémarrage du Fire TV.", Apps.SET_DEVICE));
                return r;
        });
        s.push(home);
        pushLayer(s, s.firstFocus(), () -> { if (!s.back()) popLayer(); });
    }

    private SettingsScreen.Page novaPage(SettingsScreen s) {
        return new SettingsScreen.Page("Écran d'accueil", () -> {
                List<SettingsScreen.Row> r = new ArrayList<>();
                boolean st = prefs.showStats(), dyn = prefs.dynamicBackground(), snd = prefs.sounds();
                SettingsScreen.Row who = new SettingsScreen.Row("Prénom", R.drawable.ic_nova,
                        "Le prénom affiché dans le bonjour de l'accueil. Laisse vide pour un simple « Bonjour ».");
                who.value = prefs.name().isEmpty() ? "Aucun" : prefs.name();
                who.action = () -> editText("Prénom", prefs.name(), "Ton prénom", v -> {
                    prefs.setName(v);
                    updateClock();
                    s.refresh();
                });
                r.add(who);
                SettingsScreen.Row wx = new SettingsScreen.Row("Météo", R.drawable.ic_w_partly,
                        "La météo du moment sous l'heure (Open-Meteo, gratuit) : selon ta position ou pour la ville de ton choix.");
                wx.value = wxSummary();
                wx.chevron = true;
                wx.action = () -> s.push(weatherPage(s));
                r.add(wx);
                SettingsScreen.Row bg = new SettingsScreen.Row("Couleur du fond", R.drawable.ic_display,
                        "La teinte du fond de l'accueil (quand il ne reprend pas les couleurs de l'appli sélectionnée).");
                bg.value = Theme.BG_NAMES[Math.min(prefs.background(), Theme.BG_NAMES.length - 1)];
                bg.chevron = true;
                bg.action = () -> s.push(backgroundPage(s));
                r.add(bg);
                r.add(toggle("Statistiques en haut", R.drawable.ic_speed,
                        "Température, processeur, mémoire, stockage, Wi-Fi et durée d'allumage, en haut à droite.", st, () -> {
                            prefs.setShowStats(!st);
                            statsRow.setVisibility(!st ? View.VISIBLE : View.GONE);
                            if (!st) startStats(); else stopStats();
                            s.refresh();
                        }));
                r.add(toggle("Fond aux couleurs de l'appli", R.drawable.ic_display,
                        "Le fond de l'accueil reprend en flou les couleurs de l'appli sélectionnée.", dyn, () -> {
                            prefs.setDynamicBackground(!dyn);
                            heroPending = null;
                            showHero(heroNeutral);
                            s.refresh();
                        }));
                r.add(toggle("Sons de navigation", R.drawable.ic_remote,
                        "Petit clic discret quand on se déplace et qu'on sélectionne.", snd, () -> {
                            prefs.setSounds(!snd);
                            sounds.enabled = !snd;
                            s.refresh();
                        }));
                r.add(link("Réafficher les applis masquées", R.drawable.ic_apps,
                        "Remet dans le dossier Applications les applis masquées avec le bouton Menu.", () -> {
                            List<String> l = new ArrayList<>();
                            List<Runnable> a = new ArrayList<>();
                            l.add("Réafficher");
                            a.add(() -> {
                                popLayer();
                                prefs.unhideAll();
                                build();
                                toast("Les applis masquées sont de nouveau visibles");
                            });
                            l.add("Annuler");
                            a.add(this::popLayer);
                            showSheet("Réafficher les applis masquées ?", l, a);
                        }));
                SettingsScreen.Row about = new SettingsScreen.Row("Version", R.drawable.ic_nova,
                        "Nova, écran d'accueil léger pour Fire TV.\ngithub.com/x3Lo/nova-firetv");
                about.value = "Nova " + versionName();
                r.add(about);
                return r;
        });
    }

    /** Économiseur d'écran : horloge Nova, photos Amazon ou aucun (réglage système, via root). */
    private SettingsScreen.Page dreamPage(SettingsScreen s) {
        return new SettingsScreen.Page("Économiseur d'écran", () -> {
                List<SettingsScreen.Row> r = new ArrayList<>();
                String cur = Dream.current(this);
                r.add(choice("Horloge Nova", R.drawable.ic_time,
                        "Écran noir avec l'heure et la date, discrètes. Elles changent de place chaque minute pour ne pas marquer l'écran.",
                        Dream.NOVA.equals(cur), () -> Dream.set(this, Dream.NOVA, ok -> afterDream(s, ok))));
                r.add(choice("Aucun", R.drawable.ic_display,
                        "Pas d'économiseur : le Fire TV se met en veille après " + screenOffMinutes() + " minutes sans activité.",
                        Dream.NONE.equals(cur), () -> Dream.set(this, Dream.NONE, ok -> afterDream(s, ok))));
                r.add(choice("Photos Amazon", R.drawable.ic_apps,
                        "L'économiseur d'origine du Fire TV, avec ses photos.",
                        Dream.AMAZON.equals(cur), () -> Dream.set(this, Dream.AMAZON, ok -> afterDream(s, ok))));
                return r;
        });
    }

    private void afterDream(SettingsScreen s, boolean ok) {
        if (!ok) toast("Accès root refusé : autorise Nova dans Magisk");
        s.refresh();
    }

    /** Délai avant économiseur (ou veille s'il n'y en a pas), réglé dans le système. */
    private int screenOffMinutes() {
        int ms = android.provider.Settings.System.getInt(getContentResolver(), "screen_off_timeout", 300_000);
        return Math.max(1, Math.round(ms / 60_000f));
    }

    private String versionName() {
        try {
            return getPackageManager().getPackageInfo(getPackageName(), 0).versionName;
        } catch (Exception e) {
            return "?";
        }
    }

    private SettingsScreen.Row choice(String label, int glyph, String desc, boolean on, Runnable action) {
        SettingsScreen.Row r = new SettingsScreen.Row(label, glyph, desc);
        r.value = on ? "✓" : "";
        r.action = action;
        return r;
    }

    private SettingsScreen.Row link(String label, int glyph, String desc, Runnable action) {
        SettingsScreen.Row r = new SettingsScreen.Row(label, glyph, desc);
        r.chevron = true;
        r.action = action;
        return r;
    }

    private SettingsScreen.Row fireRow(String label, int glyph, String desc, String screen) {
        return link(label, glyph, desc, () -> launch(Apps.setting(screen, label)));
    }

    private SettingsScreen.Row toggle(String label, int glyph, String desc, boolean on, Runnable action) {
        SettingsScreen.Row r = new SettingsScreen.Row(label, glyph, desc);
        r.value = on ? "Activé" : "Désactivé";
        r.action = action;
        return r;
    }

    /** Menu d'une appli (touche ☰ ou appui long). */
    private void showOptions(AppEntry e) {
        if (e.isShortcut()) return;
        boolean fav = prefs.isFavorite(e.pkg);
        List<String> labels = new ArrayList<>();
        List<Runnable> actions = new ArrayList<>();
        labels.add(fav ? "Retirer des favoris" : "Ajouter aux favoris");
        actions.add(() -> { prefs.toggleFavorite(e.pkg); focusPkg = e.pkg; popLayer(); build(); });
        if (fav) {
            labels.add("Déplacer vers la gauche");
            actions.add(() -> { prefs.moveFavorite(e.pkg, -1, visibleFavs); focusPkg = e.pkg; popLayer(); build(); });
            labels.add("Déplacer vers la droite");
            actions.add(() -> { prefs.moveFavorite(e.pkg, 1, visibleFavs); focusPkg = e.pkg; popLayer(); build(); });
        }
        labels.add("Masquer cette appli");
        actions.add(() -> { prefs.hide(e.pkg); focusPkg = null; popLayer(); build(); });
        labels.add("Annuler");
        actions.add(this::popLayer);
        showSheet(e.label, labels, actions);
    }

    private SettingsScreen.Page backgroundPage(SettingsScreen s) {
        return new SettingsScreen.Page("Couleur du fond", () -> {
            List<SettingsScreen.Row> r = new ArrayList<>();
            for (int i = 0; i < Theme.BG_NAMES.length; i++) {
                final int k = i;
                SettingsScreen.Row row = new SettingsScreen.Row(Theme.BG_NAMES[i], R.drawable.ic_display,
                        "Fond « " + Theme.BG_NAMES[i] + " » pour l'accueil. Le voile sombre reste le même : les tuiles restent lisibles.");
                row.value = prefs.background() == i ? "✓" : null;
                row.action = () -> {
                    prefs.setBackground(k);
                    heroNeutral = backdrop(null);
                    heroPending = null;
                    showHero(heroNeutral);
                    s.refresh();
                };
                r.add(row);
            }
            return r;
        });
    }

    private String wxSummary() {
        int m = prefs.weatherMode();
        if (m == 2) return "Désactivée";
        if (m == 1) return prefs.city().isEmpty() ? "Aucune ville" : prefs.city();
        return prefs.autoCity().isEmpty() ? "Automatique" : "Auto · " + prefs.autoCity();
    }

    private SettingsScreen.Page weatherPage(SettingsScreen s) {
        return new SettingsScreen.Page("Météo", () -> {
            List<SettingsScreen.Row> r = new ArrayList<>();
            int m = prefs.weatherMode();
            SettingsScreen.Row auto = new SettingsScreen.Row("Selon ma position", R.drawable.ic_wifi,
                    "Le Fire TV n'a pas de GPS : la ville est déduite de ta connexion internet (ip-api.com). "
                            + "Souvent juste, parfois la ville de ton opérateur."
                            + (prefs.autoCity().isEmpty() ? "" : " Position trouvée : " + prefs.autoCity() + "."));
            auto.value = m == 0 ? "✓" : null;
            auto.action = () -> {
                prefs.setWeatherMode(0);
                wxFetched = 0;
                prefs.setAuto("", 0, 0); // relocalise tout de suite
                showWeather();
                refreshWeather();
                s.refresh();
            };
            r.add(auto);
            SettingsScreen.Row city = new SettingsScreen.Row("Choisir une ville", R.drawable.ic_w_partly,
                    "La météo d'une ville précise, à taper avec le clavier du Fire TV.");
            city.value = m == 1 && !prefs.city().isEmpty() ? "✓ " + prefs.city() : null;
            city.action = () -> editText("Ville pour la météo", prefs.city(), "Ex. : Rennes", v -> setCity(v, s));
            r.add(city);
            SettingsScreen.Row off = new SettingsScreen.Row("Ne pas afficher", R.drawable.ic_w_cloud,
                    "Pas de météo sur l'accueil (aucune connexion à internet pour la météo).");
            off.value = m == 2 ? "✓" : null;
            off.action = () -> { prefs.setWeatherMode(2); showWeather(); s.refresh(); };
            r.add(off);
            return r;
        });
    }

    /** Nouvelle ville : recherche (hors du fil d'affichage), puis enregistrement et météo. */
    private void setCity(String city, SettingsScreen s) {
        if (city.isEmpty()) return;
        toast("Recherche de « " + city + " »…");
        new Thread(() -> {
            Weather.Place p;
            try { p = Weather.find(city); } catch (Exception e) { p = null; Log.w("Nova", "météo", e); }
            final Weather.Place place = p;
            runOnUiThread(() -> {
                if (place == null) { toast("Ville introuvable (ou pas de connexion)"); return; }
                prefs.setCity(place.name, place.lat, place.lon);
                prefs.setWeatherMode(1);
                wxFetched = 0;
                showWeather();
                refreshWeather();
                s.refresh();
            });
        }, "nova-geo").start();
    }

    private void refreshWeather() {
        int mode = prefs.weatherMode();
        if (mode == 2 || (mode == 1 && prefs.city().isEmpty()) || wxLoading) return;
        wxLoading = true;
        new Thread(() -> {
            try {
                double lat = prefs.lat(), lon = prefs.lon();
                if (mode == 0) {
                    // position déduite de la connexion, relue toutes les 6 h
                    if (prefs.autoCity().isEmpty() || System.currentTimeMillis() - prefs.autoTime() > 6 * 3600_000L) {
                        Weather.Place p = Weather.locate();
                        if (p == null) throw new Exception("position introuvable");
                        prefs.setAuto(p.name, p.lat, p.lon);
                    }
                    lat = prefs.autoLat();
                    lon = prefs.autoLon();
                }
                Weather.Now n = Weather.current(lat, lon);
                runOnUiThread(() -> {
                    wxFetched = System.currentTimeMillis();
                    prefs.setWeatherCache(n.temp + "|" + n.code + "|" + (n.day ? 1 : 0) + "|" + wxFetched);
                    showWeather();
                });
            } catch (Exception e) {
                Log.w("Nova", "météo", e);
                runOnUiThread(() -> wxFetched = System.currentTimeMillis() - 25 * 60_000L); // nouvel essai dans 5 min
            } finally {
                wxLoading = false;
            }
        }, "nova-weather").start();
    }

    /** Affiche la dernière météo connue (masquée si pas de ville ou si elle date de plus de 3 h). */
    private void showWeather() {
        try {
            showWeatherUnsafe();
        } catch (RuntimeException e) {
            // données enregistrées illisibles : on les oublie plutôt que de planter
            prefs.setWeatherCache("");
            wxRow.setVisibility(View.GONE);
        }
    }

    private void showWeatherUnsafe() {
        String[] c = prefs.weatherCache().split("\\|");
        int mode = prefs.weatherMode();
        String place = mode == 0 ? prefs.autoCity() : prefs.city();
        if (mode == 2 || place.isEmpty() || c.length < 4
                || System.currentTimeMillis() - Long.parseLong(c[3]) > 3 * 3600_000L) {
            wxRow.setVisibility(View.GONE);
            return;
        }
        int temp = Integer.parseInt(c[0]), code = Integer.parseInt(c[1]);
        boolean day = "1".equals(c[2]);
        if (wxFetched == 0) wxFetched = Long.parseLong(c[3]);
        Drawable d = getDrawable(Weather.icon(code, day)).mutate();
        d.setTint(Theme.LABEL_SECONDARY);
        wxIcon.setImageDrawable(d);
        wxText.setText(temp + "° · " + place); // ligne courte : l'icône dit déjà le temps qu'il fait
        wxRow.setVisibility(View.VISIBLE);
    }

    interface TextDone {
        void done(String value);
    }

    /** Feuille de saisie : champ texte (clavier du Fire TV) + Enregistrer / Annuler. */
    private void editText(String titleText, String value, String hint, TextDone done) {
        FrameLayout v = new FrameLayout(this);
        v.setBackgroundColor(0xB3000000);
        v.setClickable(true);
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(px(26), px(24), px(26), px(20));
        GradientDrawable cbg = new GradientDrawable();
        cbg.setColor(Theme.OVERLAY_CARD);
        cbg.setCornerRadius(px(20));
        cbg.setStroke(Math.max(1, px(0.75f)), 0x26FFFFFF);
        card.setBackground(cbg);
        card.setElevation(px(24));
        TextView title = text(titleText, 22, "sans-serif-medium", Theme.LABEL);
        title.setPadding(px(6), 0, 0, px(16));
        card.addView(title);

        android.widget.EditText field = new android.widget.EditText(this);
        field.setText(value);
        field.setSelection(field.getText().length());
        field.setSingleLine(true);
        field.setHint(hint);
        field.setTextColor(Theme.LABEL);
        field.setHintTextColor(Theme.LABEL_SECONDARY);
        field.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, 18);
        field.setPadding(px(18), px(12), px(18), px(12));
        field.setSoundEffectsEnabled(false);
        field.setInputType(android.text.InputType.TYPE_CLASS_TEXT | android.text.InputType.TYPE_TEXT_FLAG_CAP_WORDS);
        field.setFilters(new android.text.InputFilter[]{new android.text.InputFilter.LengthFilter(30)});
        field.setImeOptions(android.view.inputmethod.EditorInfo.IME_ACTION_DONE);
        StateListDrawable fbg = new StateListDrawable();
        GradientDrawable on = rounded(0x33FFFFFF);
        on.setStroke(px(2), 0xFFFFFFFF);
        fbg.addState(new int[]{android.R.attr.state_focused}, on);
        fbg.addState(new int[]{}, rounded(0x14FFFFFF));
        field.setBackground(fbg);
        card.addView(field, new LinearLayout.LayoutParams(-1, -2));

        Runnable save = () -> {
            ((android.view.inputmethod.InputMethodManager) getSystemService(INPUT_METHOD_SERVICE))
                    .hideSoftInputFromWindow(field.getWindowToken(), 0);
            popLayer();
            done.done(field.getText().toString().trim());
        };
        field.setOnEditorActionListener((tv, id, ev) -> { save.run(); return true; });
        View ok = button("Enregistrer", save);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.topMargin = px(14);
        card.addView(ok, lp);
        View cancel = button("Annuler", this::popLayer);
        LinearLayout.LayoutParams lp2 = new LinearLayout.LayoutParams(-1, -2);
        lp2.topMargin = px(6);
        card.addView(cancel, lp2);
        v.addView(card, new FrameLayout.LayoutParams(px(480), -2, Gravity.CENTER));
        pushLayer(v, field, null);
    }

    /** Feuille modale centrée : une liste de boutons pleine largeur. */
    private void showSheet(String titleText, List<String> labels, List<Runnable> actions) {
        FrameLayout v = new FrameLayout(this);
        v.setBackgroundColor(0xB3000000);
        v.setClickable(true);
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(px(26), px(24), px(26), px(20));
        GradientDrawable cbg = new GradientDrawable();
        cbg.setColor(Theme.OVERLAY_CARD);
        cbg.setCornerRadius(px(20));
        cbg.setStroke(Math.max(1, px(0.75f)), 0x26FFFFFF);
        card.setBackground(cbg);
        card.setElevation(px(24));
        TextView title = text(titleText, 22, "sans-serif-medium", Theme.LABEL);
        title.setPadding(px(6), 0, 0, px(16));
        card.addView(title);
        View first = null;
        for (int i = 0; i < labels.size(); i++) {
            View b = button(labels.get(i), actions.get(i));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
            lp.topMargin = px(6);
            card.addView(b, lp);
            if (first == null) first = b;
        }
        v.addView(card, new FrameLayout.LayoutParams(px(480), -2, Gravity.CENTER));
        pushLayer(v, first, null);
    }

    private View button(String label, Runnable action) {
        LinearLayout b = new LinearLayout(this);
        b.setOrientation(LinearLayout.HORIZONTAL);
        b.setGravity(Gravity.CENTER_VERTICAL);
        b.setFocusable(true);
        b.setClickable(true);
        b.setSoundEffectsEnabled(false);
        b.setPadding(px(18), px(13), px(18), px(13));
        StateListDrawable sl = new StateListDrawable();
        sl.addState(new int[]{android.R.attr.state_focused}, rounded(0xFFFFFFFF));
        sl.addState(new int[]{}, rounded(0x14FFFFFF));
        b.setBackground(sl);
        TextView t = text(label, 16, "sans-serif-medium", 0xFFFFFFFF);
        t.setTextColor(new ColorStateList(new int[][]{{android.R.attr.state_focused}, {}},
                new int[]{0xFF000000, 0xF2FFFFFF}));
        t.setDuplicateParentStateEnabled(true);
        b.addView(t, new LinearLayout.LayoutParams(0, -2, 1f));
        b.setOnClickListener(v -> action.run());
        return b;
    }

    private GradientDrawable rounded(int color) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(color);
        g.setCornerRadius(px(12));
        return g;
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
