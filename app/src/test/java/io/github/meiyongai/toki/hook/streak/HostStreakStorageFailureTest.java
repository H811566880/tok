package io.github.meiyongai.toki.hook.streak;

import android.content.Context;
import android.content.ContextWrapper;
import java.io.*;
import java.nio.channels.*;
import java.nio.file.*;
import org.junit.*;
import org.junit.rules.TemporaryFolder;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import static org.junit.Assert.*;
import static io.github.meiyongai.toki.hook.streak.HostStreakStorage.Status.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk={28,35})
public final class HostStreakStorageFailureTest {
 @Rule public TemporaryFolder temp=new TemporaryFolder();
 private File parent,root;
 private Context host;
 private HostStreakStorage store;
 @Before public void setup() throws Exception {
  parent=temp.newFolder("private"); root=new File(parent,"toki-streak-v1");
  host=new ContextWrapper(RuntimeEnvironment.getApplication()) {
   @Override public String getPackageName() { return "com.zhiliaoapp.musically"; }
   @Override public File getNoBackupFilesDir() { return parent; }
   @Override public boolean isDeviceProtectedStorage() { return false; }
  };
  store=open(); assertNotNull(store); assertEquals(READY,store.bind("a",1).status);
  assertEquals(READY,store.selectSticker("a",1,"s","p"));
 }
 private HostStreakStorage open() { return HostStreakStorage.open(host,directory -> {}); }
 @Test public void corruptStateNeverBecomesEmptyReady() throws Exception {
  Files.write(new File(root,"state").toPath(),new byte[]{1,2,3});
  assertEquals(UNAVAILABLE,store.snapshot("a",1).status);
  assertEquals(UNAVAILABLE,open().bind("b",2).status);
 }
 @Test public void missingPreviouslyWrittenStateIsUnavailable() {
  assertTrue(new File(root,"state").delete());
  assertEquals(UNAVAILABLE,open().bind("a",2).status);
 }
 @Test public void pendingWriteAfterCrashNeverRevivesOldSelection() throws Exception {
  assertTrue(new File(root,"state.pending").createNewFile());
  assertEquals(UNAVAILABLE,open().snapshot("a",1).status);
  assertEquals(UNAVAILABLE,open().bind("b",2).status);
 }
 @Test public void heldSingleFileLockRejectsReadAndMutation() throws Exception {
  try (FileChannel channel=FileChannel.open(new File(root,"state.lock").toPath(),
     StandardOpenOption.WRITE); FileLock lock=channel.lock()) {
   assertEquals(UNAVAILABLE,open().snapshot("a",1).status);
   assertEquals(UNAVAILABLE,open().selectSticker("a",1,"new","new"));
  }
  assertEquals("s",open().snapshot("a",1).stickerId);
 }
 @Test public void syncFailureIsUnavailableAndPersistsPoisonAcrossReopen() {
  int[] calls={0};
  HostStreakStorage broken=HostStreakStorage.open(host,directory -> {
   if (++calls[0]>3) throw new IOException("injected");
  });
  assertNotNull(broken);
  assertEquals(UNAVAILABLE,broken.selectSticker("a",1,"new","new"));
  assertEquals(UNAVAILABLE,broken.snapshot("a",1).status);
  assertEquals(UNAVAILABLE,open().snapshot("a",1).status);
 }
 @Test public void stateDirectoryFailsClosed() throws Exception {
  assertTrue(new File(root,"state").delete()); assertTrue(new File(root,"state").mkdir());
  assertEquals(UNAVAILABLE,open().snapshot("a",1).status);
 }
 @Test public void symlinkStateFailsClosedWithoutChangingTarget() throws Exception {
  File target=temp.newFile("outside"); Files.write(target.toPath(),new byte[]{9});
  assertTrue(new File(root,"state").delete());
  Files.createSymbolicLink(new File(root,"state").toPath(),target.toPath());
  assertEquals(UNAVAILABLE,open().snapshot("a",1).status);
  assertArrayEquals(new byte[]{9},Files.readAllBytes(target.toPath()));
 }
 @Test public void moduleContextAndDeviceProtectedStorageAreRejected() {
  Context module=new ContextWrapper(host) {
   @Override public String getPackageName() { return "io.github.meiyongai.toki"; }
  };
  assertNull(HostStreakStorage.open(module,directory -> {}));
  Context device=new ContextWrapper(host) {
   @Override public boolean isDeviceProtectedStorage() { return true; }
  };
  assertNull(HostStreakStorage.open(device,directory -> {}));
 }
 @Test public void productionFactoryUsesAndroidDirectorySync() {
  HostStreakStorage nativeStore=HostStreakStorage.open(host);
  assertNotNull(nativeStore);
  assertEquals(READY,nativeStore.snapshot("a",1).status);
 }
 @Test public void factoryCreatesAndForcesDedicatedLedgerDirectory() {
  assertTrue(new File(root,"claims").isDirectory());
  int[] forces={0};
  assertNotNull(HostStreakStorage.open(host,directory -> { assertTrue(directory.isDirectory()); forces[0]++; }));
  assertEquals(3,forces[0]);
 }
}
