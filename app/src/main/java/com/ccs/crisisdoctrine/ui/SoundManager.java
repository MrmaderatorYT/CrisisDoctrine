package com.ccs.crisisdoctrine.ui;

import android.content.Context;
import android.media.AudioAttributes;
import android.media.SoundPool;

import java.util.EnumMap;
import java.util.Map;

import com.ccs.crisisdoctrine.R;

/**
 * Chiptune feedback layer. All effects are tiny square-wave WAVs generated at build
 * time into {@code res/raw}; SoundPool keeps them pre-decoded so playback is
 * fire-and-forget. Sounds are always redundant with the journal text — muting loses
 * no information, which also keeps the game fully accessible.
 */
public class SoundManager {

    public enum Sfx { BLIP, DAY, ALERT, GOOD, BAD, VICTORY, DEFEAT }

    private static final float VOLUME = 0.5f;

    private final Context context;

    /**
     * Built on the first sound, not in the constructor.
     *
     * <p>Constructing this used to open a SoundPool and call {@code load()} seven times from
     * {@code Activity.onCreate}, on the main thread, before the first frame — for seven clips the
     * start screen never plays. The start screen has no sound at all, and a player with sound
     * switched off never needs any of it.</p>
     */
    private SoundPool soundPool;
    private final Map<Sfx, Integer> loaded = new EnumMap<>(Sfx.class);

    private boolean enabled = true;

    public SoundManager(Context context) {
        // Application context: this outlives no Activity, but holding one would leak it, and the
        // only use is resource loading.
        this.context = context.getApplicationContext();
    }

    public void setEnabled(boolean enabled) {
        this.enabled = enabled;
    }

    public void play(Sfx sfx) {
        if (!enabled) {
            return;
        }
        SoundPool pool = pool();
        Integer id = loaded.get(sfx);
        if (id == null) {
            // Per clip rather than all seven: most campaigns never reach a victory or a defeat
            // cue, and loading them costs the same whether they are played or not.
            id = pool.load(context, resourceFor(sfx), 1);
            loaded.put(sfx, id);
        }
        pool.play(id, VOLUME, VOLUME, 1, 0, 1f);
    }

    private SoundPool pool() {
        if (soundPool == null) {
            AudioAttributes attributes = new AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_GAME)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                    .build();
            soundPool = new SoundPool.Builder()
                    .setMaxStreams(2)
                    .setAudioAttributes(attributes)
                    .build();
        }
        return soundPool;
    }

    private static int resourceFor(Sfx sfx) {
        switch (sfx) {
            case DAY:
                return R.raw.sfx_day;
            case ALERT:
                return R.raw.sfx_alert;
            case GOOD:
                return R.raw.sfx_good;
            case BAD:
                return R.raw.sfx_bad;
            case VICTORY:
                return R.raw.sfx_victory;
            case DEFEAT:
                return R.raw.sfx_defeat;
            case BLIP:
            default:
                return R.raw.sfx_blip;
        }
    }

    public void release() {
        if (soundPool != null) {
            soundPool.release();
            soundPool = null;
            loaded.clear();
        }
    }
}
