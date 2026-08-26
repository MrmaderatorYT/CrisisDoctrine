package com.ccs.crisisdoctrine.ui;

import android.content.Context;
import android.media.AudioAttributes;
import android.media.SoundPool;
import android.os.Process;

import java.util.EnumSet;
import java.util.EnumMap;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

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

    private final Object lock = new Object();
    private SoundPool soundPool;
    private final Map<Sfx, Integer> sampleIds = new EnumMap<>(Sfx.class);
    private final Set<Sfx> ready = EnumSet.noneOf(Sfx.class);
    private final Set<Sfx> pending = EnumSet.noneOf(Sfx.class);
    private final ExecutorService loader = Executors.newSingleThreadExecutor(runnable -> {
        Thread thread = new Thread(() -> {
            Process.setThreadPriority(Process.THREAD_PRIORITY_BACKGROUND);
            runnable.run();
        }, "crisis-audio");
        thread.setDaemon(true);
        return thread;
    });

    private boolean enabled = true;
    private boolean released;

    public SoundManager(Context context) {
        // Application context: this outlives no Activity, but holding one would leak it, and the
        // only use is resource loading.
        this.context = context.getApplicationContext();
        // Opening AudioFlinger and decoding the first clip can take several frames on 32-bit
        // devices. Warm all seven tiny clips away from the UI thread instead of making the first
        // order, day, warning and ending each pay that cost.
        loader.execute(this::initialize);
    }

    public void setEnabled(boolean enabled) {
        synchronized (lock) {
            this.enabled = enabled;
            if (!enabled) {
                pending.clear();
            }
        }
    }

    public void play(Sfx sfx) {
        SoundPool pool;
        Integer sampleId;
        synchronized (lock) {
            if (!enabled || released) {
                return;
            }
            pool = soundPool;
            sampleId = sampleIds.get(sfx);
            if (pool == null || sampleId == null || !ready.contains(sfx)) {
                pending.add(sfx);
                return;
            }
        }
        pool.play(sampleId, VOLUME, VOLUME, 1, 0, 1f);
    }

    private void initialize() {
        AudioAttributes attributes = new AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_GAME)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                .build();
        SoundPool pool = new SoundPool.Builder()
                .setMaxStreams(2)
                .setAudioAttributes(attributes)
                .build();
        pool.setOnLoadCompleteListener(this::onLoadComplete);

        synchronized (lock) {
            if (released) {
                pool.release();
                return;
            }
            soundPool = pool;
            for (Sfx sfx : Sfx.values()) {
                sampleIds.put(sfx, pool.load(context, resourceFor(sfx), 1));
            }
        }
    }

    private void onLoadComplete(SoundPool pool, int sampleId, int status) {
        Sfx loadedSfx = null;
        boolean shouldPlay = false;
        synchronized (lock) {
            if (released || status != 0) {
                return;
            }
            for (Map.Entry<Sfx, Integer> entry : sampleIds.entrySet()) {
                if (entry.getValue() == sampleId) {
                    loadedSfx = entry.getKey();
                    break;
                }
            }
            if (loadedSfx != null) {
                ready.add(loadedSfx);
                shouldPlay = enabled && pending.remove(loadedSfx);
            }
        }
        if (shouldPlay) {
            pool.play(sampleId, VOLUME, VOLUME, 1, 0, 1f);
        }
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
        SoundPool pool;
        synchronized (lock) {
            released = true;
            pool = soundPool;
            soundPool = null;
            sampleIds.clear();
            ready.clear();
            pending.clear();
        }
        loader.shutdownNow();
        if (pool != null) {
            pool.release();
        }
    }
}
