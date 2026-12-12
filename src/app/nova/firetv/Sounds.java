package app.nova.firetv;

import android.content.Context;
import android.media.AudioAttributes;
import android.media.SoundPool;
import android.os.SystemClock;

/**
 * Sons de navigation de Nova, préchargés en mémoire (SoundPool) : pas de latence,
 * pas de son système Fire OS. Générés par tools/sounds.py.
 */
final class Sounds {
    private final SoundPool pool;
    private final int focus, select, back;
    private long lastFocus;
    boolean enabled;

    Sounds(Context c, boolean enabled) {
        this.enabled = enabled;
        AudioAttributes a = new AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_ASSISTANCE_SONIFICATION)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                .build();
        pool = new SoundPool.Builder().setMaxStreams(3).setAudioAttributes(a).build();
        focus = pool.load(c, R.raw.snd_focus, 1);
        select = pool.load(c, R.raw.snd_select, 1);
        back = pool.load(c, R.raw.snd_back, 1);
    }

    /** Déplacement du focus. Limité quand une touche est maintenue, pour ne pas crépiter. */
    void focus() {
        long now = SystemClock.uptimeMillis();
        if (now - lastFocus < 40) return;
        lastFocus = now;
        play(focus, 1f);
    }

    void select() { play(select, 1f); }

    void back() { play(back, 1f); }

    private void play(int id, float vol) {
        if (enabled) pool.play(id, vol, vol, 1, 0, 1f);
    }

    void release() { pool.release(); }
}
