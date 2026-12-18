package dev.reenchanted;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class CountdownTest {
    @Test void classicRepeatsExactlyEvery6000Ticks() {
        var timer = new Countdown(300);
        for (int run = 0; run < 2; run++) {
            assertEquals("05:00", timer.display());
            for (int i = 1; i < 6000; i++) assertFalse(timer.tick(true));
            assertEquals("00:01", timer.display());
            assertTrue(timer.tick(true));
            assertEquals(1f, timer.fraction());
        }
    }

    @Test void emptyServerAndPausePreservePartialSeconds() {
        var timer = new Countdown(1);
        for (int i = 0; i < 19; i++) timer.tick(true);
        assertFalse(timer.tick(false));
        timer.pause(true);
        assertFalse(timer.tick(true));
        timer.pause(false);
        assertTrue(timer.tick(true));
    }

    @Test void changingIntervalDoesNotUnpause() {
        var timer = new Countdown(300);
        timer.pause(true);
        timer.reset(30);
        assertTrue(timer.paused());
        assertEquals("00:30", timer.display());
    }
}
