package com.qwermz33.drumstudio;

/** One independent detector per instrument. Works on sampled dB levels, not audio. */
final class HitDetector {
    private static final long MIN_GAP_MS = 75;
    private static final float HYSTERESIS = 5f;
    private boolean initialized;
    private boolean armed;
    private float prev = -90, trough = -90;
    private long lastHit = Long.MIN_VALUE / 2;
    void reset() {
        initialized = false; armed = false;
        prev = trough = -90; lastHit = Long.MIN_VALUE / 2;
    }
    boolean accept(float db, float threshold, long nowMs) {
        if (!Float.isFinite(db)) return false;
        if (!initialized) {
            initialized = true; prev = trough = db; armed = db < threshold;
            return false; // no phantom hit on connecting to an already loud channel
        }
        if (db <= threshold - HYSTERESIS) armed = true;
        trough = Math.min(trough, db);
        boolean rising = db - prev >= 3;
        boolean fresh = armed && db >= threshold && rising;
        boolean reattack = !armed && db >= threshold && db - trough >= 8 && rising;
        boolean hit = (fresh || reattack) && nowMs - lastHit >= MIN_GAP_MS;
        if (hit) { armed = false; lastHit = nowMs; trough = db; }
        else if (db > prev && !armed) trough = db; // require a new dip before reattack
        prev = db;
        return hit;
    }
}
