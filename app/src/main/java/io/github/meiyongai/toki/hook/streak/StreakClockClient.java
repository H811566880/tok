package io.github.meiyongai.toki.hook.streak;

import android.content.ContentProviderClient;
import android.content.Context;
import android.net.Uri;
import android.os.Bundle;
import android.os.SystemClock;
import android.provider.Settings;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Arrays;
import java.util.HashSet;
import android.content.pm.PackageManager;
import android.content.pm.ProviderInfo;

/** Unwired host adapter. Off-main-thread IPC; null is closed/unavailable, never a default day. */
public final class StreakClockClient {
    static final long MAX_ROUND_TRIP_MS = 1000;
    static final long MAX_AGE_MS = 1000;
    private static final HashSet<String> KEYS = new HashSet<>(Arrays.asList(
            "version", "day", "zone", "epoch", "elapsed", "start", "end", "boot", "session"));
    interface Remote { Bundle pull() throws Exception; }
    interface Fence { long elapsed(); int boot(); }
    private final Remote remote;
    private final Fence fence;
    // Only continuity metadata; never cache a DeviceDay or persist it.
    private String session;
    private int boot = -1;
    private long lastEpoch = -1, lastElapsed = -1;
    static boolean trustedProvider(ProviderInfo p, int uid) {
        return p != null && uid >= 0 && StreakClockProvider.MODULE.equals(p.packageName)
                && StreakClockProvider.AUTHORITY.equals(p.authority) && p.applicationInfo != null
                && p.applicationInfo.uid == uid
                && (StreakClockProvider.MODULE + ":streak_clock").equals(p.processName);
    }
    public StreakClockClient(Context host) {
        Context c = host.getApplicationContext();
        if (!StreakClockProvider.host(c.getPackageName())) throw new SecurityException("Not a host");
        remote = () -> {
            // Explicit authority only; provider/package UID mismatch or filtered visibility closes.
            PackageManager pm = c.getPackageManager();
            ProviderInfo info = pm.resolveContentProvider(StreakClockProvider.AUTHORITY, 0);
            int moduleUid = pm.getApplicationInfo(StreakClockProvider.MODULE, 0).uid;
            if (!trustedProvider(info, moduleUid)) return null;
            try (ContentProviderClient p = c.getContentResolver().acquireUnstableContentProviderClient(
                    Uri.parse("content://" + StreakClockProvider.AUTHORITY))) {
                return p == null ? null : p.call(StreakClockProvider.METHOD, null, null);
            }
        };
        fence = new Fence() {
            public long elapsed() { return SystemClock.elapsedRealtime(); }
            public int boot() { return Settings.Global.getInt(c.getContentResolver(),
                    Settings.Global.BOOT_COUNT, -1); }
        };
    }
    StreakClockClient(Remote r, Fence f) { remote = r; fence = f; }
    public static final class DeviceDay {
        public final LocalDate day;
        public final ZoneId zone;
        public final long epochMillis, elapsedMillis;
        public final int bootCount;
        private DeviceDay(LocalDate d, ZoneId z, long e, long m, int b) {
            day = d; zone = z; epochMillis = e; elapsedMillis = m; bootCount = b;
        }
        /** Recheck immediately before use. Re-pull, never reuse, for a later operation. */
        public boolean isFresh(Context host) {
            try { return fresh(SystemClock.elapsedRealtime(), Settings.Global.getInt(
                    host.getContentResolver(), Settings.Global.BOOT_COUNT, -1)); }
            catch (RuntimeException ex) { return false; }
        }
        boolean fresh(long now, int boot) {
            if (boot < 0 || boot != bootCount || now < elapsedMillis
                    || now - elapsedMillis > MAX_AGE_MS) return false;
            return day.equals(Instant.ofEpochMilli(epochMillis - StreakClockProvider.MAX_SAMPLE_MS)
                    .atZone(zone).toLocalDate())
                    && day.equals(Instant.ofEpochMilli(epochMillis + now - elapsedMillis
                            + StreakClockProvider.MAX_SAMPLE_MS).atZone(zone).toLocalDate());
        }
    }
    /** One live IPC per invocation, including after death/reconnect. No automatic retry. */
    public synchronized DeviceDay read() {
        try {
            long before = fence.elapsed();
            int bootBefore = fence.boot();
            Bundle b = remote.pull();
            int bootAfter = fence.boot();
            long after = fence.elapsed();
            if (b == null || !KEYS.equals(b.keySet()) || !(b.get("version") instanceof Integer)
                    || b.getInt("version") != 1 || bootBefore < 0 || bootBefore != bootAfter
                    || before < 0 || after < before || after - before > MAX_ROUND_TRIP_MS)
                return unavailable();
            for (String k : Arrays.asList("epoch", "elapsed", "start", "end"))
                if (!(b.get(k) instanceof Long)) return unavailable();
            for (String k : Arrays.asList("day", "zone", "session"))
                if (!(b.get(k) instanceof String)) return unavailable();
            if (!(b.get("boot") instanceof Integer)) return unavailable();
            long epoch = b.getLong("epoch"), elapsed = b.getLong("elapsed");
            long start = b.getLong("start"), end = b.getLong("end");
            String nextSession = b.getString("session");
            int nextBoot = b.getInt("boot");
            if (nextBoot != bootBefore || epoch <= 0 || start < before || elapsed < start
                    || end < elapsed || end > after || end - start > StreakClockProvider.MAX_SAMPLE_MS
                    || nextSession == null || nextSession.length() != 36) return unavailable();
            ZoneId zone = ZoneId.of(b.getString("zone")); // Explicit remote ID, never host default.
            LocalDate day = LocalDate.parse(b.getString("day"));
            if (!day.toString().equals(b.getString("day"))
                    || !day.equals(Instant.ofEpochMilli(epoch).atZone(zone).toLocalDate())) return unavailable();
            DeviceDay result = new DeviceDay(day, zone, epoch, elapsed, nextBoot);
            if (!result.fresh(after, nextBoot)) return unavailable();
            boolean discontinuity = session == null || boot != nextBoot
                    || !session.equals(nextSession) || elapsed < lastElapsed || epoch < lastEpoch;
            session = nextSession; boot = nextBoot; lastEpoch = epoch; lastElapsed = elapsed;
            // Cold start/reconnect/rollback establishes a baseline but does not authorize a day.
            return discontinuity ? null : result;
        } catch (Exception ex) { return unavailable(); }
    }
    private DeviceDay unavailable() { session = null; boot = -1; lastEpoch = lastElapsed = -1; return null; }
}
