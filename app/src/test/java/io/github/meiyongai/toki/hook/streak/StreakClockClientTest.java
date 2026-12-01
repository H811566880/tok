package io.github.meiyongai.toki.hook.streak;

import android.app.Application;
import android.os.Bundle;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import java.time.Instant;
import java.util.TimeZone;
import static org.junit.Assert.*;

/** Contract/failure tests; no claim of real Android process or UID impersonation. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = {28, 35}, application = Application.class)
public class StreakClockClientTest {
    static final String A = "00000000-0000-0000-0000-000000000001";
    static final String B = "00000000-0000-0000-0000-000000000002";
    static class Harness implements StreakClockClient.Fence, StreakClockClient.Remote {
        long mono = 10000, delay = 10;
        int boot = 7, calls; boolean missing, broken;
        String session = A, zone = "Asia/Shanghai";
        long epoch = Instant.parse("2026-12-01T12:00:00Z").toEpochMilli();
        Bundle mutation;
        public long elapsed() { return mono; }
        public int boot() { return boot; }
        public Bundle pull() throws Exception {
            calls++; mono += delay;
            if (broken) throw new android.os.DeadObjectException();
            if (missing) return null;
            if (mutation != null) return new Bundle(mutation);
            Bundle b = new Bundle(); b.putInt("version", 1); b.putInt("boot", boot);
            b.putString("session", session); b.putString("zone", zone);
            b.putString("day", Instant.ofEpochMilli(epoch).atZone(java.time.ZoneId.of(zone))
                    .toLocalDate().toString());
            b.putLong("epoch", epoch); b.putLong("elapsed", mono);
            b.putLong("start", mono); b.putLong("end", mono);
            return b;
        }
        StreakClockClient client() { return new StreakClockClient(this, this); }
    }
    private StreakClockClient.DeviceDay warm(StreakClockClient c) {
        assertNull(c.read()); StreakClockClient.DeviceDay d = c.read(); assertNotNull(d); return d;
    }
    @Test public void coldStartIsClosedThenEveryReadPulls() {
        Harness h = new Harness(); StreakClockClient c = h.client();
        warm(c); assertNotNull(c.read()); assertEquals(3, h.calls);
    }
    @Test public void missingNeverReturnsCachedDay() {
        Harness h = new Harness(); StreakClockClient c = h.client(); warm(c);
        h.missing = true; assertNull(c.read()); assertNull(c.read());
        h.missing = false; assertNull(c.read()); assertNotNull(c.read());
    }
    @Test public void binderDeathAndSessionRestartNeedNewBaseline() {
        Harness h = new Harness(); StreakClockClient c = h.client(); warm(c);
        h.broken = true; assertNull(c.read()); h.broken = false; h.session = B;
        assertNull(c.read()); assertNotNull(c.read());
    }
    @Test public void lateSnapshotClosesAndRequiresRevalidation() {
        Harness h = new Harness(); StreakClockClient c = h.client(); warm(c);
        h.delay = 1001; assertNull(c.read()); h.delay = 10;
        assertNull(c.read()); assertNotNull(c.read());
    }
    @Test public void wallClockRollbackClosesOnceWithoutFallback() {
        Harness h = new Harness(); StreakClockClient c = h.client(); warm(c);
        h.epoch -= 86400000; assertNull(c.read());
        assertEquals("2026-11-30", c.read().day.toString());
    }
    @Test public void bootChangeAndMonotonicResetClose() {
        Harness h = new Harness(); StreakClockClient c = h.client(); warm(c);
        h.boot++; assertNull(c.read()); assertNotNull(c.read());
        h.mono = 100; assertNull(c.read()); assertNotNull(c.read());
    }
    @Test public void midnightBoundaryAndLaterDayRequireFreshReads() {
        Harness h = new Harness(); StreakClockClient c = h.client(); warm(c);
        h.zone = "UTC"; h.epoch = Instant.parse("2026-12-01T23:59:59.600Z").toEpochMilli();
        StreakClockClient.DeviceDay d = c.read(); assertNotNull(d);
        assertFalse(d.fresh(h.mono + 500, h.boot));
        h.epoch += 1000; assertEquals("2026-12-02", c.read().day.toString());
    }
    @Test public void explicitRemoteZoneSurvivesFakeHostDefault() {
        // Serialized remote fixture + client parser; NOT real cross-process IPC validation.
        Harness h = new Harness(); StreakClockClient c = h.client(); warm(c);
        TimeZone saved = TimeZone.getDefault();
        try {
            TimeZone.setDefault(TimeZone.getTimeZone("Pacific/Honolulu"));
            assertEquals("Asia/Shanghai", c.read().zone.getId());
            h.zone = "Pacific/Kiritimati";
            assertEquals("2026-12-02", c.read().day.toString());
        } finally { TimeZone.setDefault(saved); }
    }
    @Test public void malformedMismatchedAndPreRequestSnapshotClose() throws Exception {
        Harness h = new Harness(); StreakClockClient c = h.client(); warm(c);
        Bundle b = h.pull(); b.putString("day", "1900-01-01"); h.mutation = b;
        assertNull(c.read()); b.remove("day"); assertNull(c.read());
        h.mutation = null; b = h.pull(); b.putString("epoch", "not-long");
        h.mutation = b; assertNull(c.read());
        h.mutation = null; b = h.pull(); h.mutation = b;
        h.mono += 1; assertNull(c.read());
    }
    @Test public void retainedSnapshotExpiresAndBootCannotMatchByAccident() {
        Harness h = new Harness(); StreakClockClient.DeviceDay d = warm(h.client());
        assertTrue(d.fresh(h.mono, h.boot)); assertFalse(d.fresh(h.mono + 1001, h.boot));
        assertFalse(d.fresh(h.mono, h.boot + 1)); assertFalse(d.fresh(h.mono - 1, h.boot));
    }
    @Test public void unknownBootNeverAuthorizes() {
        Harness h = new Harness(); h.boot = -1; StreakClockClient c = h.client();
        assertNull(c.read()); assertNull(c.read());
    }
    @Test public void providerAuthoritySquattingOrUidMismatchCloses() {
        android.content.pm.ProviderInfo p = new android.content.pm.ProviderInfo();
        p.packageName = StreakClockProvider.MODULE; p.authority = StreakClockProvider.AUTHORITY;
        p.processName = StreakClockProvider.MODULE + ":streak_clock";
        p.applicationInfo = new android.content.pm.ApplicationInfo(); p.applicationInfo.uid = 24010;
        assertTrue(StreakClockClient.trustedProvider(p, 24010));
        assertFalse(StreakClockClient.trustedProvider(p, 24011));
        p.packageName = "example.impostor"; assertFalse(StreakClockClient.trustedProvider(p, 24010));
        assertFalse(StreakClockClient.trustedProvider(null, 24010));
    }
}

