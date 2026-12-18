package dev.reenchanted;

final class DoubleTap {
    private final long[] last = new long[4];
    private int held;

    int sample(int mask, long now) {
        int pressed = mask & ~held;
        held = mask;
        for (int i = 0; i < 4; i++) {
            if ((pressed & (1 << i)) == 0) continue;
            if (last[i] != 0 && now - last[i] <= 300) {
                java.util.Arrays.fill(last, 0);
                return i;
            }
            last[i] = now;
        }
        return -1;
    }
}
