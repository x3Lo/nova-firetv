package app.nova.firetv;

import android.graphics.Outline;
import android.view.View;
import android.view.ViewOutlineProvider;

/** Coins arrondis + ombre portée (rendu matériel, très peu coûteux). */
final class RoundOutline extends ViewOutlineProvider {
    private final float radius;

    RoundOutline(float radius) { this.radius = radius; }

    @Override
    public void getOutline(View v, Outline o) {
        o.setRoundRect(0, 0, v.getWidth(), v.getHeight(), radius);
    }
}
