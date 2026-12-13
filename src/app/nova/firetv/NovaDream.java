package app.nova.firetv;

import android.graphics.Color;
import android.graphics.Typeface;
import android.os.Handler;
import android.os.SystemClock;
import android.service.dreams.DreamService;
import android.util.TypedValue;
import android.view.Gravity;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;
import java.util.Random;

/**
 * Économiseur d'écran Nova : fond noir, horloge et date discrètes. Le bloc change de place
 * chaque minute (en fondu) pour ne pas marquer l'écran. Aucune image, quasiment rien à calculer.
 */
public class NovaDream extends DreamService {
    private final Handler h = new Handler();
    private final Random rnd = new Random();
    private FrameLayout root;
    private LinearLayout block;
    private TextView time, date;
    private float alpha, target;
    private long last;
    private boolean moving;

    private final Runnable tick = this::tick;
    private final Runnable fade = this::fade;

    @Override
    public void onAttachedToWindow() {
        super.onAttachedToWindow();
        setInteractive(false);   // n'importe quelle touche réveille
        setFullscreen(true);
        setScreenBright(false);  // luminosité réduite

        float dp = getResources().getDisplayMetrics().density;
        root = new FrameLayout(this);
        root.setBackgroundColor(Color.BLACK);
        block = new LinearLayout(this);
        block.setOrientation(LinearLayout.VERTICAL);
        block.setGravity(Gravity.CENTER_HORIZONTAL);
        time = new TextView(this);
        time.setTextColor(0x8CFFFFFF);
        time.setTextSize(TypedValue.COMPLEX_UNIT_SP, 64);
        time.setTypeface(Typeface.create("sans-serif-thin", Typeface.NORMAL));
        time.setIncludeFontPadding(false);
        date = new TextView(this);
        date.setTextColor(0x59FFFFFF);
        date.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16);
        date.setTypeface(Typeface.create("sans-serif-light", Typeface.NORMAL));
        date.setPadding(0, (int) (8 * dp), 0, 0);
        block.addView(time);
        block.addView(date);
        block.setAlpha(0f);
        root.addView(block, new FrameLayout.LayoutParams(-2, -2));
        setContentView(root);
    }

    @Override
    public void onDreamingStarted() {
        super.onDreamingStarted();
        h.post(tick);
    }

    @Override
    public void onDreamingStopped() {
        super.onDreamingStopped();
        h.removeCallbacks(tick);
        root.removeCallbacks(fade);
    }

    /** Chaque minute : fondu sortant, nouvelle heure et nouvelle place, fondu entrant. */
    private void tick() {
        if (root.getWidth() == 0) { h.postDelayed(tick, 100); return; } // écran pas encore mesuré
        if (block.getAlpha() > 0f) {
            moving = true;
            animateTo(0f);
        } else {
            place();
            animateTo(1f);
        }
        long now = System.currentTimeMillis();
        h.postDelayed(tick, 60_000 - (now % 60_000) + 50);
    }

    private void place() {
        Date now = new Date();
        time.setText(new SimpleDateFormat("HH:mm", Locale.FRANCE).format(now));
        String d = new SimpleDateFormat("EEEE d MMMM", Locale.FRANCE).format(now);
        date.setText(d.substring(0, 1).toUpperCase(Locale.FRANCE) + d.substring(1));
        block.measure(0, 0);
        int w = Math.max(1, root.getWidth() - block.getMeasuredWidth());
        int hh = Math.max(1, root.getHeight() - block.getMeasuredHeight());
        // garde une marge de 8 % sur les bords
        block.setTranslationX(w * (0.08f + 0.84f * rnd.nextFloat()));
        block.setTranslationY(hh * (0.08f + 0.84f * rnd.nextFloat()));
    }

    private void animateTo(float t) {
        target = t;
        alpha = block.getAlpha();
        last = SystemClock.uptimeMillis();
        root.removeCallbacks(fade);
        root.postOnAnimation(fade);
    }

    /** Fondu image par image (indépendant des réglages d'animation du système). */
    private void fade() {
        long now = SystemClock.uptimeMillis();
        float dt = Math.min(Math.max(1, now - last), 32);
        last = now;
        alpha += (target - alpha) * (1f - (float) Math.exp(-dt / 220f));
        if (Math.abs(target - alpha) < 0.01f) alpha = target;
        block.setAlpha(alpha);
        if (alpha != target) {
            root.postOnAnimation(fade);
        } else if (moving && target == 0f) {
            moving = false;
            place();
            animateTo(1f);
        }
    }
}
