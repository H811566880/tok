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
public final class HostStreakStorageTest {
 @Rule public TemporaryFolder temp=new TemporaryFolder();
 private Context host;
 private HostStreakStorage store;
 @Before public void setup() throws Exception {
  File parent=temp.newFolder("no-backup");
  host=new ContextWrapper(RuntimeEnvironment.getApplication()) {
   @Override public String getPackageName() { return "com.zhiliaoapp.musically"; }
   @Override public File getNoBackupFilesDir() { return parent; }
   @Override public boolean isDeviceProtectedStorage() { return false; }
  };
  store=open(); assertNotNull(store);
 }
 private HostStreakStorage open() { return HostStreakStorage.open(host,directory -> {}); }
 @Test public void roundTripReferenceAndNormalizedPositionAcrossInstances() {
  assertEquals(READY,store.bind("a",10).status);
  store.positionStore("a",10).save(new StreakFloatingButton.Position(0,.25f));
  assertEquals(READY,store.selectSticker("a",10,"sticker-id","opaque-payload"));
  HostStreakStorage.Snapshot s=open().snapshot("a",10);
  assertEquals(READY,s.status); assertEquals("sticker-id",s.stickerId);
  assertEquals("opaque-payload",s.payload); assertEquals(0,s.position.x,0);
  assertEquals(.25f,s.position.y,0); assertEquals(10,s.generation);
 }
 @Test public void accountAtoBtoAClearsAndOldHandlesCannotWrite() {
  store.bind("a",1); store.selectSticker("a",1,"s","p");
  StreakFloatingButton.PositionStore old=store.positionStore("a",1);
  old.save(new StreakFloatingButton.Position(1,.5f));
  assertEquals(READY,open().bind("b",2).status);
  assertEquals(STALE,store.snapshot("a",1).status);
  assertEquals(STALE,store.selectSticker("a",1,"old","old"));
  try { old.save(new StreakFloatingButton.Position(0,0)); fail(); }
  catch (IllegalStateException expected) { assertFalse(expected.getMessage().contains("payload")); }
  HostStreakStorage.Snapshot back=store.bind("a",3);
  assertEquals(READY,back.status); assertNull(back.position); assertNull(back.stickerId);
  assertNull(back.payload); assertEquals(STALE,open().bind("a",1).status);
  assertEquals(STALE,open().bind("b",3).status);
 }
 @Test public void sameGenerationSameAccountRetainsSelection() {
  store.bind("a",7); store.selectSticker("a",7,"s","p");
  assertEquals("s",open().bind("a",7).stickerId);
  assertEquals(READY,store.clearSticker("a",7));
  assertNull(open().snapshot("a",7).stickerId);
 }
 @Test public void firstSelectionNeverTouchesDailyQuota() {
  store.bind("a",1); assertEquals(READY,store.selectSticker("a",1,"s","p"));
  File claims=new File(host.getNoBackupFilesDir(),"toki-streak-v1/claims");
  assertEquals(0,claims.list().length);
  assertFalse(store.dailyClaims().hasClaim("a","2026-12-01"));
 }
 @Test public void invalidArgumentsNeverReplaceGoodSnapshot() {
  store.bind("a",1); store.selectSticker("a",1,"s","p");
  assertEquals(UNAVAILABLE,store.selectSticker("a",1,"", "p"));
  assertEquals(UNAVAILABLE,store.selectSticker("a",1,"s",null));
  assertEquals(UNAVAILABLE,store.savePosition("a",1,null));
  assertEquals(UNAVAILABLE,store.bind("",2).status);
  assertEquals(UNAVAILABLE,store.bind("a",-1).status);
  assertEquals("s",store.snapshot("a",1).stickerId);
 }
 @Test public void wrappersRejectOldAccountReads() {
  store.bind("a",1); StreakFloatingButton.PositionStore old=store.positionStore("a",1);
  store.bind("b",2);
  try { old.load(); fail(); } catch (IllegalStateException expected) {}
 }
}
