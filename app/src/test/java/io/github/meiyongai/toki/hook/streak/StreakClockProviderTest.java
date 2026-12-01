package io.github.meiyongai.toki.hook.streak;

import android.app.Application;
import android.content.ContentValues;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Bundle;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.Shadows;
import java.time.ZoneId;
import java.time.Instant;
import java.util.ArrayList;
import java.util.TimeZone;
import static org.junit.Assert.*;

/** SDK tests of the split policy/sampler only. Robolectric is NOT cross-process Binder. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = {28, 35}, application = Application.class)
public class StreakClockProviderTest {
    private PackageManager pm() { return RuntimeEnvironment.getApplication().getPackageManager(); }
    private void install(String name, int uid, String shared) {
        PackageInfo p = new PackageInfo(); p.packageName = name; p.sharedUserId = shared;
        p.applicationInfo = new ApplicationInfo(); p.applicationInfo.packageName = name;
        p.applicationInfo.uid = uid;
        Shadows.shadowOf(pm()).installPackage(p);
    }
    private void denied(Runnable r) {
        try { r.run(); fail("must reject"); }
        catch (SecurityException | IllegalArgumentException | UnsupportedOperationException expected) { }
    }
    static class Clock implements StreakClockProvider.Clock {
        long millis = Instant.parse("2026-12-01T12:00:00Z").toEpochMilli();
        long mono = 5000; int boot = 7;
        ZoneId zone = ZoneId.of("Asia/Shanghai");
        public long elapsed() { return mono++; }
        public long epoch() { return millis; }
        public int boot() { return boot; }
        public ZoneId zone() { return zone; }
    }
    private Bundle sample(Clock c) { return StreakClockProvider.capture(c, "00000000-0000-0000-0000-000000000001"); }
    @Test public void allowsOnlyTwoInstalledHostUids() {
        install(StreakClockProvider.GLOBAL, 24001, null);
        install(StreakClockProvider.TRILL, 24002, null);
        StreakClockProvider.authorize(pm(), 24001);
        StreakClockProvider.authorize(pm(), 24002);
    }
    @Test public void nonHostAndUnknownUidCannotSample() {
        install("example.attacker", 24003, null);
        denied(() -> StreakClockProvider.serve(pm(), 24003, StreakClockProvider.METHOD,
                null, null, () -> { fail("must not sample"); return null; }));
        denied(() -> StreakClockProvider.authorize(pm(), 29999));
    }
    @Test public void sharedUidIsNotPackageAuthentication() {
        install(StreakClockProvider.GLOBAL, 24004, "example.shared");
        denied(() -> StreakClockProvider.authorize(pm(), 24004));
    }
    @Test public void suppliedUidOrZoneCannotSpoofCaller() {
        install("example.attacker", 24005, null);
        Bundle spoof = new Bundle(); spoof.putString("package", StreakClockProvider.GLOBAL);
        spoof.putInt("uid", 24001); spoof.putString("zone", "Pacific/Kiritimati");
        denied(() -> StreakClockProvider.serve(pm(), 24005, StreakClockProvider.METHOD,
                null, spoof, () -> sample(new Clock())));
    }
    @Test public void noCommandsArgsOrExtrasEvenForHost() {
        install(StreakClockProvider.GLOBAL, 24006, null);
        for (String method : new String[]{"set", "exec", "refresh", "query", ""})
            denied(() -> StreakClockProvider.serve(pm(), 24006, method, null, null, () -> null));
        denied(() -> StreakClockProvider.serve(pm(), 24006, StreakClockProvider.METHOD,
                "2026-12-02", null, () -> null));
        denied(() -> StreakClockProvider.serve(pm(), 24006, StreakClockProvider.METHOD,
                null, new Bundle(), () -> null));
    }
    @Test public void allTableWriteAndFileSurfacesReject() {
        StreakClockProvider p = new StreakClockProvider();
        Uri u = Uri.parse("content://" + StreakClockProvider.AUTHORITY);
        denied(() -> p.query(u, null, null, null, null));
        assertNull(p.getType(u)); assertNull(p.getTypeAnonymous(u)); denied(() -> p.insert(u, new ContentValues()));
        denied(() -> p.update(u, new ContentValues(), null, null));
        denied(() -> p.delete(u, null, null));
        denied(() -> p.bulkInsert(u, new ContentValues[0]));
        denied(() -> p.applyBatch(new ArrayList<>()));
        try { p.openFile(u, "rw"); fail(); }
        catch (UnsupportedOperationException | java.io.FileNotFoundException expected) { }
    }
    @Test public void midnightAndZoneChangeAreComputedFromLiveSamples() {
        Clock c = new Clock(); c.zone = ZoneId.of("UTC");
        c.millis = Instant.parse("2026-12-01T23:59:59Z").toEpochMilli();
        assertEquals("2026-12-01", sample(c).getString("day"));
        c.millis += 1000;
        assertEquals("2026-12-02", sample(c).getString("day"));
        c.zone = ZoneId.of("America/Los_Angeles");
        assertEquals("2026-12-01", sample(c).getString("day"));
    }
    @Test public void rollbackDuringSamplingRejects() {
        Clock c = new Clock() {
            int reads;
            @Override public long epoch() { return millis - reads++ * 1000; }
        };
        try { sample(c); fail(); } catch (IllegalStateException expected) { }
    }
    @Test public void timezoneMutationDuringSamplingRejects() {
        Clock c = new Clock() {
            int reads;
            @Override public ZoneId zone() {
                return ZoneId.of(reads++ == 0 ? "UTC" : "Asia/Shanghai");
            }
        };
        try { sample(c); fail(); } catch (IllegalStateException expected) { }
    }
    @Test public void unavailableBootAndSlowSamplingReject() {
        Clock c = new Clock(); c.boot = -1;
        try { sample(c); fail(); } catch (IllegalStateException expected) { }
        Clock slow = new Clock() { @Override public long elapsed() { return mono += 300; } };
        try { sample(slow); fail(); } catch (IllegalStateException expected) { }
    }
    @Test public void samplerUsesExplicitSystemDependencyNotJvmDefault() {
        // This is dependency separation, NOT a pretend cross-process/system-default test.
        TimeZone original = TimeZone.getDefault();
        try {
            TimeZone.setDefault(TimeZone.getTimeZone("Pacific/Honolulu"));
            Clock remote = new Clock();
            Bundle b = sample(remote);
            assertEquals("Asia/Shanghai", b.getString("zone"));
            assertEquals("2026-12-01", b.getString("day"));
        } finally { TimeZone.setDefault(original); }
    }
}
