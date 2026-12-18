package dev.reenchanted;

/** Relógio em ticks do servidor. Só avança durante uma partida ativa. */
final class Countdown {
    private int duration;
    private int remaining;
    private boolean paused;

    Countdown(int seconds) {
        reset(seconds);
    }

    void reset(int seconds) {
        duration = seconds * 20;
        remaining = duration;
    }

    boolean tick(boolean active) {
        if (paused || !active) return false;
        if (--remaining > 0) return false;
        remaining = duration;
        return true;
    }

    boolean paused() { return paused; }
    void pause(boolean value) { paused = value; }
    int seconds() { return (remaining + 19) / 20; }
    float fraction() { return (float) remaining / duration; }

    String display() {
        return "%02d:%02d".formatted(seconds() / 60, seconds() % 60);
    }
}
