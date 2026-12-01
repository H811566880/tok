package io.github.meiyongai.toki.hook.streak;

import android.app.Application;
import android.content.ContentProvider;
import android.content.ContentProviderOperation;
import android.content.ContentProviderResult;
import android.content.ContentValues;
import android.content.Context;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.net.Uri;
import android.os.Binder;
import android.os.Bundle;
import android.os.ParcelFileDescriptor;
import android.os.SystemClock;
import android.provider.Settings;
import java.io.FileNotFoundException;
import java.time.Instant;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.TimeZone;
import java.util.UUID;

/** Read-only IPC. Must run in the module process, never in a hooked host. */
public final class StreakClockProvider extends ContentProvider {
    public static final String MODULE = "io.github.meiyongai.toki";
    public static final String AUTHORITY = MODULE + ".streak.clock";
    public static final String METHOD = "device_day_v1";
    // Audited against TokiModule at eccbf4b; no caller supplied package names.
    static final String GLOBAL = "com.zhiliaoapp.musically";
    static final String TRILL = "com.ss.android.ugc.trill";
    static final long MAX_SAMPLE_MS = 250;
    private final String session = UUID.randomUUID().toString();
    private boolean ready;
    interface Clock {
        long elapsed();
        long epoch();
        int boot();
        ZoneId zone();
    }
    interface Source { Bundle sample(); }
    @Override public boolean onCreate() {
        Context c = getContext();
        ready = c != null && MODULE.equals(c.getPackageName())
                && (MODULE + ":streak_clock").equals(Application.getProcessName());
        return ready;
    }
    static boolean host(String p) { return GLOBAL.equals(p) || TRILL.equals(p); }
    static void authorize(PackageManager pm, int uid) {
        try {
            String[] names = pm.getPackagesForUid(uid);
            if (names == null || names.length != 1 || !host(names[0]))
                throw new SecurityException("Clock caller denied");
            PackageInfo p = pm.getPackageInfo(names[0], 0);
            if (p.applicationInfo == null || p.applicationInfo.uid != uid
                    || p.sharedUserId != null)
                throw new SecurityException("Clock caller denied");
        } catch (PackageManager.NameNotFoundException e) {
            throw new SecurityException("Clock caller denied");
        }
    }
    static Bundle serve(PackageManager pm, int uid, String method,
                        String arg, Bundle extras, Source source) {
        authorize(pm, uid);
        if (!METHOD.equals(method) || arg != null || extras != null)
            throw new IllegalArgumentException("Only argument-free device_day_v1 is supported");
        return source.sample();
    }
    @Override public Bundle call(String method, String arg, Bundle extras) {
        final int uid = Binder.getCallingUid(); // Capture before clearing identity.
        if (!ready) throw new SecurityException("Clock process unavailable");
        // getCallingPackage is framework-checked against the actual Binder UID.
        if (!host(getCallingPackage())) throw new SecurityException("Clock caller denied");
        final long identity = Binder.clearCallingIdentity();
        try {
            return serve(getContext().getPackageManager(), uid, method, arg, extras,
                    () -> capture(new Clock() {
                        public long elapsed() { return SystemClock.elapsedRealtime(); }
                        public long epoch() { return System.currentTimeMillis(); }
                        public int boot() { return Settings.Global.getInt(
                                getContext().getContentResolver(), Settings.Global.BOOT_COUNT, -1); }
                        public ZoneId zone() {
                            // Public cache reset: Android RuntimeInit supplies the real system zone.
                            // Never execute this in the host. Reset on EVERY read, including cold start.
                            TimeZone.setDefault(null);
                            return ZoneId.systemDefault();
                        }
                    }, session));
        } finally { Binder.restoreCallingIdentity(identity); }
    }
    static synchronized Bundle capture(Clock c, String session) {
        long start = c.elapsed();
        int boot = c.boot();
        ZoneId zone = c.zone();
        long epoch = c.epoch();
        long elapsed = c.elapsed();
        ZoneId after = c.zone();
        long epochAfter = c.epoch();
        int bootAfter = c.boot();
        long end = c.elapsed();
        if (start < 0 || elapsed < start || end < elapsed || end - start > MAX_SAMPLE_MS
                || boot < 0 || boot != bootAfter || !zone.equals(after) || epoch <= 0
                || epochAfter < epoch || epochAfter - epoch > end - start + MAX_SAMPLE_MS)
            throw new IllegalStateException("Clock changed during sampling");
        Bundle b = new Bundle();
        b.putInt("version", 1);
        b.putString("day", Instant.ofEpochMilli(epoch).atZone(zone).toLocalDate().toString());
        b.putString("zone", zone.getId());
        b.putLong("epoch", epoch);
        b.putLong("elapsed", elapsed);
        b.putLong("start", start);
        b.putLong("end", end);
        b.putInt("boot", boot);
        b.putString("session", session);
        return b;
    }
    private static UnsupportedOperationException readOnly() {
        return new UnsupportedOperationException("Clock supports only device_day_v1");
    }
    @Override public Cursor query(Uri u, String[] p, String s, String[] a, String o) {
        final int uid = Binder.getCallingUid();
        if (!ready || !host(getCallingPackage())) throw new SecurityException("Clock caller denied");
        long identity = Binder.clearCallingIdentity();
        try { authorize(getContext().getPackageManager(), uid); throw readOnly(); }
        finally { Binder.restoreCallingIdentity(identity); }
    }
    @Override public String getType(Uri u) { return null; }
    @Override public String getTypeAnonymous(Uri u) { return null; }
    @Override public Uri insert(Uri u, ContentValues v) { throw readOnly(); }
    @Override public int update(Uri u, ContentValues v, String s, String[] a) { throw readOnly(); }
    @Override public int delete(Uri u, String s, String[] a) { throw readOnly(); }
    @Override public int bulkInsert(Uri u, ContentValues[] v) { throw readOnly(); }
    @Override public ContentProviderResult[] applyBatch(ArrayList<ContentProviderOperation> ops) {
        throw readOnly();
    }
    @Override public ParcelFileDescriptor openFile(Uri u, String mode) throws FileNotFoundException {
        throw readOnly();
    }
}
