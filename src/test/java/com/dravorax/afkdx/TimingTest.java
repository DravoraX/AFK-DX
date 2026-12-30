package com.dravorax.afkdx;

import static com.dravorax.afkdx.Settings.*;
import static com.dravorax.afkdx.Timer.SECOND;

import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.api.Test;

import java.util.*;

class TimingTest {
    @Test
    void actualFiveMinuteStay() {
        Timer timer = new Timer(0, 300);
        assertEquals(300, timer.remaining(0));
        assertEquals(300, timer.remaining(SECOND - 1));
        assertEquals(299, timer.remaining(SECOND));
        assertEquals(.5, timer.progress(150 * SECOND));
        assertEquals(1, timer.remaining(300 * SECOND - 1));
        assertEquals(0, timer.remaining(300 * SECOND));
    }

    @Test
    void lagDoesNotBankCycles() {
        Timer timer = new Timer(0, 5);
        assertEquals(0, timer.remaining(500 * SECOND));
        assertEquals(1, timer.progress(500 * SECOND));
        timer.restart(500 * SECOND);
        assertEquals(5, timer.remaining(500 * SECOND));
    }

    @Test
    void zeroDelayIsReadyImmediately() {
        Timer instant = new Timer(-100, 0);
        assertEquals(0, instant.remaining(-100));
        assertEquals(1, instant.progress(-100));
    }

    @Test
    void timeIsReadable() {
        assertEquals("00:03", Ui.time(3));
        assertEquals("05:00", Ui.time(300));
        assertEquals("1:00:00", Ui.time(3600));
        assertEquals("24:01:01", Ui.time(86461));
    }

    @Test
    void cornersAreInclusiveAndOrderIndependent() {
        Point a = new Point("w", 3, -20, -7), b = new Point("w", -3, 0, 9);
        var box = Box.between(a, b);
        assertEquals(box, Box.between(b, a));
        assertTrue(box.contains(3, -20, -7));
        assertTrue(box.contains(-3, 0, 9));
        assertFalse(box.contains(4, 0, 9));
        assertFalse(box.contains(0, -21, 0));
        assertFalse(box.contains(0, 0, 10));
        assertThrows(
                IllegalArgumentException.class, () -> Box.between(a, new Point("nether", 0, 0, 0)));
    }

    @Test
    void rankIsResolvedAtEachGrant() {
        var fallback = new Tier("member", "Member", "", 0, Map.of(), List.of("base"), "");
        var vip = new Tier("vip", "VIP", "x.vip", 10, Map.of(), List.of("vip"), "");
        var mvp = new Tier("mvp", "MVP", "x.mvp", 20, Map.of(), List.of("mvp"), "Top rank bonus");
        assertEquals("Top rank bonus", mvp.summary());
        var profile = new Profile("main", "Main", List.of(mvp, vip, fallback));
        var nodes = new HashSet<String>();
        assertSame(fallback, profile.select(nodes::contains));
        nodes.add("x.vip");
        assertSame(vip, profile.select(nodes::contains));
        nodes.add("x.mvp");
        assertSame(mvp, profile.select(nodes::contains));
        nodes.remove("x.mvp");
        assertSame(vip, profile.select(nodes::contains));
    }
}
