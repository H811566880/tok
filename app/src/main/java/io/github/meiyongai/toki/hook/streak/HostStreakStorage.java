package io.github.meiyongai.toki.hook.streak;

import android.content.Context;
import android.system.Os;
import android.system.OsConstants;
import android.util.AtomicFile;
import io.github.meiyongai.toki.model.streak.DailyClaimStore;
import java.io.*;
import java.nio.channels.*;
import java.nio.file.*;
import java.security.MessageDigest;
import java.util.Arrays;

/** Unwired host-private adapters. No configuration, transport, hooks or callbacks.
 * Call off the UI thread. Generation must increase for EVERY account transition,
 * including A-B-A; restore the same generation only for the same logical session.
 * Failed/corrupt/incomplete storage is unavailable, never an empty selection.
 */
public final class HostStreakStorage {
 public enum Status { READY, STALE, UNAVAILABLE }
 interface DirectorySync { void force(File directory) throws Exception; }
 private final File root;
 private final DirectorySync sync;
 private volatile boolean failed;
 private HostStreakStorage(File root, DirectorySync sync) { this.root=root; this.sync=sync; }
 /** Null means unavailable. Supply the HOST context, not a module/remote context. */
 public static HostStreakStorage open(Context host) {
  return open(host, directory -> {
   java.io.FileDescriptor fd=Os.open(directory.getPath(),OsConstants.O_RDONLY|OsConstants.O_NOFOLLOW,0);
   try {
    if (!OsConstants.S_ISDIR(Os.fstat(fd).st_mode)) throw new IOException("Not a directory");
    Os.fsync(fd);
   } finally { Os.close(fd); }
  });
 }
 static HostStreakStorage open(Context host, DirectorySync sync) {
  try {
   if (host==null || sync==null) return null;
   String pkg=host.getPackageName();
   if (!"com.zhiliaoapp.musically".equals(pkg) && !"com.ss.android.ugc.trill".equals(pkg)) return null;
   if (host.isDeviceProtectedStorage()) return null;
   File parent=host.getNoBackupFilesDir();
   if (parent==null || !safeDirectory(parent)) return null;
   File root=new File(parent,"toki-streak-v1");
   if (!root.exists() && !root.mkdir()) return null;
   if (!safeDirectory(root)) return null;
   File claims=new File(root,"claims");
   if (!claims.exists() && !claims.mkdir()) return null;
   if (!safeDirectory(claims)) return null;
   sync.force(claims); sync.force(root); sync.force(parent);
   return new HostStreakStorage(root,sync);
  } catch (Exception failure) { return null; }
 }
 private static boolean safeDirectory(File dir) {
  return Files.isDirectory(dir.toPath(),LinkOption.NOFOLLOW_LINKS) && !Files.isSymbolicLink(dir.toPath());
 }
 /** Existing ledger, not a replacement; account epoch never enters quota keys. */
 public DailyClaimStore dailyClaims() {
  return new DailyClaimStore(new File(root,"claims"));
 }
 public static final class Snapshot {
  public final Status status;
  public final long generation;
  public final StreakFloatingButton.Position position;
  public final String stickerId,payload;
  private Snapshot(Status status,State s) {
   this.status=status; generation=s==null?-1:s.generation;
   position=s==null?null:s.position; stickerId=s==null?null:s.stickerId; payload=s==null?null:s.payload;
  }
 }
 private static final class State {
  long generation=-1; String account="",stickerId,payload;
  StreakFloatingButton.Position position;
 }
 private interface Operation<T> { T apply() throws Exception; }
 private synchronized <T> T locked(Operation<T> operation,T unavailable) {
  if (failed) return unavailable;
  try {
   if (!safeDirectory(root)) throw new IOException();
   for (String name:new String[]{"state","state.bak","state.new","state.seen","state.pending","state.lock"})
    if (Files.isSymbolicLink(new File(root,name).toPath())) throw new IOException();
   try (FileChannel ch=FileChannel.open(new File(root,"state.lock").toPath(),
      StandardOpenOption.CREATE,StandardOpenOption.WRITE,LinkOption.NOFOLLOW_LINKS)) {
    try (FileLock lock=ch.tryLock()) {
     if (lock==null) return unavailable;
     return operation.apply();
    }
   }
  } catch (Exception failure) { failed=true; return unavailable; }
 }
 private static String digest(String account) throws Exception {
  byte[] hash=MessageDigest.getInstance("SHA-256").digest(account.getBytes(java.nio.charset.StandardCharsets.UTF_8));
  StringBuilder out=new StringBuilder();
  for (byte b:hash) out.append(String.format(java.util.Locale.ROOT,"%02x",b&255));
  return out.toString();
 }
 private static boolean text(String value,int max) { return value!=null && !value.trim().isEmpty() && value.length()<=max; }
 private static final int MAGIC=0x544b5301;
 private State read() throws Exception {
  if (new File(root,"state.pending").exists()) throw new IOException();
  File base=new File(root,"state"),seen=new File(root,"state.seen");
  if (!base.exists() && !new File(root,"state.bak").exists()) {
   if (seen.exists() || new File(root,"state.new").exists()) throw new IOException();
   return new State();
  }
  if (!seen.isFile()) throw new IOException();
  if (base.length()>65536 || new File(root,"state.bak").length()>65536) throw new IOException();
  byte[] bytes=new AtomicFile(base).readFully();
  if (bytes.length<32 || bytes.length>65536) throw new IOException();
  byte[] body=Arrays.copyOf(bytes,bytes.length-32);
  if (!MessageDigest.isEqual(MessageDigest.getInstance("SHA-256").digest(body),
      Arrays.copyOfRange(bytes,body.length,bytes.length))) throw new IOException();
  State s=new State();
  try (DataInputStream in=new DataInputStream(new ByteArrayInputStream(body))) {
   if (in.readInt()!=MAGIC) throw new IOException();
   s.generation=in.readLong(); s.account=in.readUTF();
   if (s.generation<0 || !s.account.matches("[0-9a-f]{64}")) throw new IOException();
   if (in.readBoolean()) s.position=new StreakFloatingButton.Position(in.readFloat(),in.readFloat());
   if (in.readBoolean()) { s.stickerId=in.readUTF(); s.payload=in.readUTF();
    if (!text(s.stickerId,1024) || !text(s.payload,8192)) throw new IOException(); }
   if (in.available()!=0) throw new IOException();
  }
  return s;
 }
 private void write(State s) throws Exception {
  ByteArrayOutputStream buffer=new ByteArrayOutputStream();
  try (DataOutputStream out=new DataOutputStream(buffer)) {
   out.writeInt(MAGIC); out.writeLong(s.generation); out.writeUTF(s.account);
   out.writeBoolean(s.position!=null);
   if (s.position!=null) { out.writeFloat(s.position.x); out.writeFloat(s.position.y); }
   out.writeBoolean(s.stickerId!=null);
   if (s.stickerId!=null) { out.writeUTF(s.stickerId); out.writeUTF(s.payload); }
  }
  File seen=new File(root,"state.seen");
  if (!seen.exists()) {
   if (!seen.createNewFile()) throw new IOException();
   try (FileOutputStream out=new FileOutputStream(seen)) { out.getFD().sync(); }
   sync.force(root);
  }
  File pending=new File(root,"state.pending");
  if (!pending.createNewFile()) throw new IOException();
  try (FileOutputStream marker=new FileOutputStream(pending)) { marker.getFD().sync(); }
  sync.force(root);
  AtomicFile file=new AtomicFile(new File(root,"state"));
  FileOutputStream out=null;
  try {
   out=file.startWrite(); byte[] body=buffer.toByteArray(); out.write(body);
   byte[] checksum=MessageDigest.getInstance("SHA-256").digest(body);
   out.write(checksum);
   out.getFD().sync(); file.finishWrite(out); out=null; sync.force(root);
   byte[] expected=Arrays.copyOf(body,body.length+checksum.length);
   System.arraycopy(checksum,0,expected,body.length,checksum.length);
   if (!Arrays.equals(expected,file.readFully())) throw new IOException();
   if (!pending.delete()) throw new IOException();
   sync.force(root);
  } finally { if (out!=null) file.failWrite(out); }
 }
 private static Snapshot unavailable() { return new Snapshot(Status.UNAVAILABLE,null); }
 /** New generation atomically drops the previous account selection AND position. */
 public Snapshot bind(String account,long generation) {
  if (!text(account,4096) || generation<0) return unavailable();
  return locked(() -> {
   State s=read(); String hash=digest(account);
   if (generation<s.generation || (generation==s.generation && !hash.equals(s.account)))
    return new Snapshot(Status.STALE,null);
   if (generation>s.generation) {
    s=new State(); s.account=hash; s.generation=generation; write(s);
   }
   return new Snapshot(Status.READY,s);
  },unavailable());
 }
 public Snapshot snapshot(String account,long generation) {
  if (!text(account,4096) || generation<0) return unavailable();
  return locked(() -> {
   State s=read();
   return matches(s,account,generation)?new Snapshot(Status.READY,s):new Snapshot(Status.STALE,null);
  },unavailable());
 }
 private boolean matches(State s,String account,long generation) throws Exception {
  return s.generation==generation && s.account.equals(digest(account));
 }
 /** Selection only. This method cannot claim or send a message. */
 public Status selectSticker(String account,long generation,String stickerId,String payload) {
  if (!text(account,4096) || generation<0 || !text(stickerId,1024) || !text(payload,8192))
   return Status.UNAVAILABLE;
  return locked(() -> {
   State s=read(); if (!matches(s,account,generation)) return Status.STALE;
   s.stickerId=stickerId; s.payload=payload; write(s); return Status.READY;
  },Status.UNAVAILABLE);
 }
 public Status clearSticker(String account,long generation) {
  if (!text(account,4096) || generation<0) return Status.UNAVAILABLE;
  return locked(() -> {
   State s=read(); if (!matches(s,account,generation)) return Status.STALE;
   s.stickerId=null; s.payload=null; write(s); return Status.READY;
  },Status.UNAVAILABLE);
 }
 public Status savePosition(String account,long generation,StreakFloatingButton.Position position) {
  if (!text(account,4096) || generation<0 || position==null) return Status.UNAVAILABLE;
  return locked(() -> {
   State s=read(); if (!matches(s,account,generation)) return Status.STALE;
   s.position=position; write(s); return Status.READY;
  },Status.UNAVAILABLE);
 }
 /** Captured epoch is checked under the file lock on EVERY load/save. */
 public StreakFloatingButton.PositionStore positionStore(final String account,final long generation) {
  return new StreakFloatingButton.PositionStore() {
   public StreakFloatingButton.Position load() {
    Snapshot s=snapshot(account,generation);
    if (s.status!=Status.READY) throw new IllegalStateException("Streak storage unavailable");
    return s.position;
   }
   public void save(StreakFloatingButton.Position p) {
    if (savePosition(account,generation,p)!=Status.READY)
     throw new IllegalStateException("Streak storage unavailable");
   }
  };
 }
}
