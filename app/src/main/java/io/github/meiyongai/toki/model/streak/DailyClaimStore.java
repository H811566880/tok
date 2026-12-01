package io.github.meiyongai.toki.model.streak;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.channels.FileChannel;
import java.nio.channels.FileLock;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;

/** Persistent, fail-closed daily quota; not a message sender. */
public final class DailyClaimStore {
    public enum Result { CLAIMED, ALREADY_USED, UNAVAILABLE, INVALID }
    static final String LOCK_FILE = ".daily-claim.lock";
    private static final byte[] MAGIC = "TOKI_DAILY_CLAIM_V1\n".getBytes(StandardCharsets.US_ASCII);
    interface DirectorySync { void force(Path directory) throws IOException; }
    private final File directory;
    private final DirectorySync directorySync;

    /** Caller supplies an already-existing dedicated private directory; never share it with untrusted writers.
     * The caller must persistently establish this directory before constructing the store.
     */
    public DailyClaimStore(File directory) {
        this(directory, new DirectorySync() {
            @Override public void force(Path path) throws IOException {
                try (FileChannel channel = FileChannel.open(path, StandardOpenOption.READ)) {
                    channel.force(true);
                }
            }
        });
    }
    DailyClaimStore(File directory, DirectorySync directorySync) {
        this.directory = directory;
        this.directorySync = directorySync;
    }

    /** Day comes from the trusted adapter, never from the default time zone.
     * Epoch/session identifiers MUST NOT be appended to the account quota key.
     * Restart persistence is distinct from power-loss durability: only successful
     * marker sync AND directory force allow CLAIMED. Failures never remove markers.
     */
    public Result tryClaim(String account, String isoDay) {
        if (!valid(account, isoDay)) return Result.INVALID;
        if (directory == null || directorySync == null) return Result.UNAVAILABLE;
        try {
            Path root = directory.toPath();
            if (!Files.isDirectory(root, LinkOption.NOFOLLOW_LINKS)
                    || Files.isSymbolicLink(root)) return Result.UNAVAILABLE;
            Path lockPath = root.resolve(LOCK_FILE);
            try (FileChannel channel = FileChannel.open(lockPath,
                    StandardOpenOption.CREATE, StandardOpenOption.WRITE, LinkOption.NOFOLLOW_LINKS)) {
                FileLock lock = channel.tryLock();
                if (lock == null) return Result.UNAVAILABLE;
                try (FileLock held = lock) {
                    File marker = root.resolve(markerName(account, isoDay)).toFile();
                    if (!marker.createNewFile()) return Result.ALREADY_USED;
                    // Even an empty/partial marker is spent; never roll it back.
                    try (FileOutputStream output = new FileOutputStream(marker)) {
                        output.write(MAGIC);
                        output.getFD().sync();
                    }
                    directorySync.force(root);
                    return Result.CLAIMED;
                }
            }
        } catch (IOException | RuntimeException failure) {
            // Includes overlapping JVM locks and unsupported directory fsync.
            return Result.UNAVAILABLE;
        }
    }

    private static boolean valid(String account, String isoDay) {
        if (account == null || account.trim().isEmpty() || isoDay == null || isoDay.length() != 10) {
            return false;
        }
        try {
            return LocalDate.parse(isoDay).toString().equals(isoDay);
        } catch (DateTimeParseException invalid) {
            return false;
        }
    }
    /** Diagnostic only: never use this observation as permission to send. */
    public boolean hasClaim(String account, String isoDay) {
        if (!valid(account, isoDay) || directory == null) return false;
        try {
            return Files.exists(directory.toPath().resolve(markerName(account, isoDay)),
                    LinkOption.NOFOLLOW_LINKS);
        } catch (RuntimeException failure) {
            return true; // Inspection failures cannot authorize another claim.
        }
    }

    static String markerName(String account, String isoDay) {
        try {
            byte[] hash = MessageDigest.getInstance("SHA-256")
                    .digest(account.getBytes(StandardCharsets.UTF_8));
            StringBuilder name = new StringBuilder(82);
            final char[] hex = "0123456789abcdef".toCharArray();
            for (byte value : hash) {
                name.append(hex[(value & 255) >>> 4]).append(hex[value & 15]);
            }
            return name.append("-").append(isoDay).append(".claim").toString();
        } catch (NoSuchAlgorithmException impossible) {
            throw new IllegalStateException("SHA-256 unavailable");
        }
    }
}
