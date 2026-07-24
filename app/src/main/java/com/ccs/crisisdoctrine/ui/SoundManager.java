package com.ccs.crisisdoctrine.ui;

import android.content.Context;
import android.media.AudioAttributes;
import android.media.SoundPool;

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

    private final SoundPool soundPool;
    private final int blipId;
    private final int dayId;
    private final int alertId;
    private final int goodId;
    private final int badId;
    private final int victoryId;
    private final int defeatId;

    private boolean enabled = true;

    public SoundManager(Context context) {
        AudioAttributes attributes = new AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_GAME)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                .build();
        soundPool = new SoundPool.Builder()
                .setMaxStreams(2)
                .setAudioAttributes(attributes)
                .build();
        blipId = soundPool.load(context, R.raw.sfx_blip, 1);
        dayId = soundPool.load(context, R.raw.sfx_day, 1);
        alertId = soundPool.load(context, R.raw.sfx_alert, 1);
        goodId = soundPool.load(context, R.raw.sfx_good, 1);
        badId = soundPool.load(context, R.raw.sfx_bad, 1);
        victoryId = soundPool.load(context, R.raw.sfx_victory, 1);
        defeatId = soundPool.load(context, R.raw.sfx_defeat, 1);
    }

    public void setEnabled(boolean enabled) {
        this.enabled = enabled;
    }

    public void play(Sfx sfx) {
        if (!enabled) {
            return;
        }
        soundPool.play(soundIdFor(sfx), VOLUME, VOLUME, 1, 0, 1f);
    }

    private int soundIdFor(Sfx sfx) {
        switch (sfx) {
            case DAY:
                return dayId;
            case ALERT:
                return alertId;
            case GOOD:
                return goodId;
            case BAD:
                return badId;
            case VICTORY:
                return victoryId;
            case DEFEAT:
                return defeatId;
            case BLIP:
            default:
                return blipId;
        }
    }

    public void release() {
        soundPool.release();
    }
}
