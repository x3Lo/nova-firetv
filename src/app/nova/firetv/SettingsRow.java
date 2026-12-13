package app.nova.firetv;

import android.content.Context;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.SystemClock;
import android.util.TypedValue;
import android.view.Gravity;
import android.widget.LinearLayout;
import android.widget.TextView;

/** Ligne de réglage : transparente, puis blanche et légèrement agrandie au focus (tvOS). */
final class SettingsRow extends LinearLayout implements Runnable {
    private final TextView label, value;
    private final GradientDrawable bg;
    private float p, target;
    private long t0;

    private final float dp;

    SettingsRow(Context c, SettingsScreen.Row r, SettingsScreen owner) {
        super(c);
        dp = c.getResources().getDisplayMetrics().density;
        setOrientation(HORIZONTAL);
        setGravity(Gravity.CENTER_VERTICAL);
        setFocusable(true);
        setClickable(r.action != null);
        setSoundEffectsEnabled(false);
        setPadding(px(22), 0, px(22), 0);
        bg = new GradientDrawable();
        bg.setCornerRadius(px(12));
        bg.setColor(0x00FFFFFF);
        setBackground(bg);
        setOutlineProvider(new RoundOutline(px(12)));

        label = new TextView(c);
        label.setText(r.label);
        label.setTextSize(TypedValue.COMPLEX_UNIT_SP, 18);
        label.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        label.setSingleLine(true);
        addView(label, new LinearLayout.LayoutParams(0, -2, 1f));
        String v = r.value != null ? r.value : "";
        if (r.chevron) v = v.isEmpty() ? "›" : v + "  ›";
        value = new TextView(c);
        value.setText(v);
        value.setTextSize(TypedValue.COMPLEX_UNIT_SP, 17);
        addView(value);
        apply();

        setOnClickListener(x -> { if (r.action != null) r.action.run(); });
        setOnFocusChangeListener((x, has) -> {
            target = has ? 1f : 0f;
            if (has) owner.show(r);
            t0 = SystemClock.uptimeMillis();
            removeCallbacks(this);
            postOnAnimation(this);
        });
    }

    @Override
    public void run() {
        long now = SystemClock.uptimeMillis();
        float k = 1f - (float) Math.exp(-Math.min(Math.max(1, now - t0), 24) / 55f);
        t0 = now;
        p += (target - p) * k;
        if (Math.abs(target - p) < 0.004f) p = target;
        apply();
        if (p != target) postOnAnimation(this);
    }

    private int px(float v) { return Math.round(v * dp); }

    private void apply() {
        bg.setColor(((int) (p * 255) << 24) | 0xFFFFFF);
        label.setTextColor(SettingsScreen.lerp(0xFFFFFFFF, 0xFF000000, p));
        value.setTextColor(SettingsScreen.lerp(0x99EBEBF5, 0x99000000, p));
        float s = 1f + 0.035f * p;
        setScaleX(s);
        setScaleY(s);
        setTranslationZ(px(10) * p);
    }
}
