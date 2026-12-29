package com.dravorax.afkdx;

// Monotonic real time. No catch-up bursts if a server stalls.
final class Timer {
    static final long SECOND = 1_000_000_000L;
    private final long duration;
    private long start;

    Timer(long now, int seconds) {
        start = now;
        duration = seconds * SECOND;
    }

    int remaining(long now) {
        return (int) ((Math.max(0L, duration - (now - start)) + SECOND - 1) / SECOND);
    }

    double progress(long now) {
        return duration == 0 ? 1.0 : Math.clamp((double) (now - start) / duration, 0.0, 1.0);
    }

    void restart(long now) {
        start = now;
    }
}
