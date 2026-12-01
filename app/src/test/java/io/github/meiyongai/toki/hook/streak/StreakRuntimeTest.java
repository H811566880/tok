package io.github.meiyongai.toki.hook.streak;
import android.app.*;
import android.content.*;
import android.os.*;
import android.provider.Settings;
import android.view.*;
import android.widget.FrameLayout;
import io.github.meiyongai.toki.model.streak.*;
import java.io.*;
import java.time.*;
import java.util.*;
import java.util.concurrent.*;
import org.junit.*;
import org.junit.rules.TemporaryFolder;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.*;
import org.robolectric.android.controller.ActivityController;
import static org.junit.Assert.*;
@RunWith(RobolectricTestRunner.class)
@Config(sdk={28,35},application=Application.class,qualifiers="w360dp-h640dp-mdpi")
@LooperMode(LooperMode.Mode.PAUSED)
public class StreakRuntimeTest {
 @Rule public TemporaryFolder temp=new TemporaryFolder();
 ActivityController<Activity> activity; FrameLayout root; Context host;File parent;StreakRuntime runtime;
 StreakRuntime.Session a=new StreakRuntime.Session("a",10,"verified-login-a");
 StreakRuntime.Session current=a; HostStreakStorage disk;String previous;
 int pulls,sends,cancels;boolean missing,noSender,badSticker,ownerMismatch;boolean throwRecipients;
 boolean continueRemaining;
 List<StreakBatchCoordinator.Recipient> recipients=new ArrayList<>();
 StreakBatchCoordinator.Outcome outcome=StreakBatchCoordinator.Outcome.ACKNOWLEDGED;
 CountDownLatch entered,release;boolean blockAtSubmit;
 StreakRuntime.Submission retained;
 private void bg(){assertNotSame(Looper.getMainLooper(),Looper.myLooper());}
 final StreakRuntime.HostPorts ports=new StreakRuntime.HostPorts(){
  public boolean continueRemainingRecipients(){bg();return continueRemaining;}
  public boolean isCurrent(StreakRuntime.Session s){bg();return current!=null&&s.account.equals(current.account)&&s.epoch==current.epoch&&s.loginSession.equals(current.loginSession);}
  public List<StreakBatchCoordinator.Recipient> eligibleRecipients(StreakRuntime.Session s){bg();if(throwRecipients)throw new IllegalStateException("fixture host unavailable");return new ArrayList<>(recipients);}
  public boolean verifiedSticker(StreakRuntime.Session s,String id,String payload){bg();return !badSticker;}
  public StreakRuntime.BoundSender sender(StreakRuntime.Session s){bg();if(noSender)return null;return new StreakRuntime.BoundSender(){
   public StreakRuntime.Session owner(){bg();return ownerMismatch?new StreakRuntime.Session("other",3,"other"):s;}
   public StreakBatchCoordinator.Outcome submitIfCurrent(StreakBatchCoordinator.Request r,String p,StreakRuntime.Submission permit)throws Exception{bg();retained=permit;
    if(blockAtSubmit){entered.countDown();assertTrue(release.await(5,TimeUnit.SECONDS));}
    if(!isCurrent(s)||!permit.acquire())return StreakBatchCoordinator.Outcome.UNKNOWN;
    assertFalse(permit.acquire());assertEquals(s.account,r.account);assertEquals(s.epoch,r.epoch);assertEquals("payload",p);
    assertTrue(disk.dailyClaims().hasClaim(s.account,r.day));sends++;return outcome;
   }
   public void cancelUnsubmitted(){bg();cancels++;}
  };}
 };
 @Before public void setup()throws Exception{
  previous=System.getProperty("robolectric.areWindowsMarkedVisible");System.setProperty("robolectric.areWindowsMarkedVisible","true");
  activity=Robolectric.buildActivity(Activity.class).setup().visible();
  parent=temp.newFolder("host-no-backup");host=new ContextWrapper(activity.get()){
   public String getPackageName(){return "com.zhiliaoapp.musically";}
   public File getNoBackupFilesDir(){return parent;}
   public boolean isDeviceProtectedStorage(){return false;}
  };Settings.Global.putInt(host.getContentResolver(),Settings.Global.BOOT_COUNT,7);
  root=new FrameLayout(activity.get()){@Override public boolean dispatchTouchEvent(MotionEvent e){if(runtime!=null)runtime.beforeRootDispatch(this,e);return super.dispatchTouchEvent(e);}};
  activity.get().setContentView(root);recipients.add(recipient("c1","friend1"));runtime=make();runtime.changeAccount(a);runtime.attach(root);runtime.activate();drain();
 }
 private StreakBatchCoordinator.Recipient recipient(String c,String p){return new StreakBatchCoordinator.Recipient("a",c,p,true,true,true);}
 private StreakRuntime make(){return new StreakRuntime(host,ports,new StreakRuntime.Factory(){
  public HostStreakStorage storage(Context c){bg();disk=HostStreakStorage.open(c,d->{bg();});return disk;}
  public StreakClockClient clock(Context c){bg();return new StreakClockClient(()->pull(),new StreakClockClient.Fence(){public long elapsed(){bg();return SystemClock.elapsedRealtime();}public int boot(){bg();return 7;}});}
 });}
 private Bundle pull(){bg();pulls++;if(missing)return null;long m=SystemClock.elapsedRealtime();Bundle b=new Bundle();b.putInt("version",1);b.putInt("boot",7);b.putString("session","00000000-0000-0000-0000-000000000001");b.putString("zone","UTC");b.putString("day","2026-12-01");b.putLong("epoch",Instant.parse("2026-12-01T12:00:00Z").toEpochMilli());b.putLong("elapsed",m);b.putLong("start",m);b.putLong("end",m);return b;}
 private void drain()throws Exception{runtime.awaitWorker();Shadows.shadowOf(Looper.getMainLooper()).idle();layout();}
 private void layout(){root.measure(View.MeasureSpec.makeMeasureSpec(360,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(640,View.MeasureSpec.EXACTLY));root.layout(0,0,360,640);}
 private StreakFloatingButton button(){for(int i=0;i<root.getChildCount();i++)if(root.getChildAt(i) instanceof StreakFloatingButton)return (StreakFloatingButton)root.getChildAt(i);return null;}
 private void ready()throws Exception{runtime.presetSelection("sticker","payload");drain();assertEquals(StreakRuntime.State.READY,runtime.state());assertNotNull(button());}
 private void tap(){assertNotNull(button());long t=SystemClock.uptimeMillis();float x=button().getX()+24,y=button().getY()+24;for(int a:new int[]{MotionEvent.ACTION_DOWN,MotionEvent.ACTION_UP}){MotionEvent e=MotionEvent.obtain(t,t,a,x,y,0);root.dispatchTouchEvent(e);e.recycle();}}
 @After public void teardown()throws Exception{if(release!=null)release.countDown();if(runtime!=null){runtime.close();runtime.awaitTermination();}activity.pause().stop().destroy();if(previous==null)System.clearProperty("robolectric.areWindowsMarkedVisible");else System.setProperty("robolectric.areWindowsMarkedVisible",previous);}
 @Test public void coldClockIsNotReadyAndSelectionNeverClaims()throws Exception{assertEquals(StreakRuntime.State.NOT_READY,runtime.state());assertEquals(1,pulls);assertFalse(disk.dailyClaims().hasClaim("a","2026-12-01"));ready();assertEquals(0,sends);assertFalse(disk.dailyClaims().hasClaim("a","2026-12-01"));}
 @Test public void realGestureClaimsBeforeSendAndLaterTapIsSilent()throws Exception{ready();tap();drain();assertEquals(1,sends);assertTrue(button().isUsed());assertEquals(StreakRuntime.State.USED,runtime.state());int n=pulls;tap();drain();assertEquals(1,sends);assertEquals(n,pulls);}
 @Test public void unknownStopsBatchButGrayCheckMeansUsedNotSuccess()throws Exception{ready();recipients.add(recipient("c2","friend2"));outcome=StreakBatchCoordinator.Outcome.UNKNOWN;tap();drain();assertEquals(1,sends);assertTrue(button().isUsed());tap();drain();assertEquals(1,sends);}
 @Test public void failedStopsWithoutLyingAboutAllRecipients()throws Exception{ready();recipients.add(recipient("c2","friend2"));outcome=StreakBatchCoordinator.Outcome.FAILED;tap();drain();assertEquals(1,sends);assertEquals(StreakRuntime.State.USED,runtime.state());}
 @Test public void allAcknowledgedVisitsEachEligibleRecipient()throws Exception{ready();recipients.add(recipient("c2","friend2"));recipients.add(new StreakBatchCoordinator.Recipient("a","group","g",false,true,true));tap();drain();assertEquals(2,sends);assertTrue(button().isUsed());}
 @Test public void zeroTargetsAfterReadyDoesNotClaim()throws Exception{ready();recipients.clear();tap();drain();assertEquals(0,sends);assertFalse(disk.dailyClaims().hasClaim("a","2026-12-01"));assertEquals(StreakRuntime.State.NOT_READY,runtime.state());}
 @Test public void missingStickerAndUnknownSenderDoNotClaim()throws Exception{noSender=true;runtime.refresh();drain();assertEquals(StreakRuntime.State.NOT_READY,runtime.state());assertFalse(disk.dailyClaims().hasClaim("a","2026-12-01"));noSender=false;runtime.refresh();drain();assertEquals(StreakRuntime.State.NOT_READY,runtime.state());}
 @Test public void changedOwnerIsRejectedBeforeClaim()throws Exception{ownerMismatch=true;runtime.presetSelection("sticker","payload");drain();assertEquals(StreakRuntime.State.NOT_READY,runtime.state());assertFalse(disk.dailyClaims().hasClaim("a","2026-12-01"));assertTrue(cancels>0);}
 @Test public void missingLiveDateNeverFallsBackToHostNow()throws Exception{ready();missing=true;tap();drain();assertEquals(0,sends);assertFalse(disk.dailyClaims().hasClaim("a","2026-12-01"));assertEquals(StreakRuntime.State.NOT_READY,runtime.state());}
 @Test public void accountAbaAdvancesPersistentGenerationEvenWithoutUiDrain()throws Exception{ready();assertEquals(HostStreakStorage.Status.READY,disk.snapshot("a",1).status);
  current=new StreakRuntime.Session("b",11,"login-b");runtime.changeAccount(current);current=new StreakRuntime.Session("a",12,"login-a-again");runtime.changeAccount(current);drain();
  assertEquals(HostStreakStorage.Status.STALE,disk.snapshot("a",1).status);assertEquals(HostStreakStorage.Status.READY,disk.snapshot("a",3).status);assertNull(disk.snapshot("a",3).stickerId);assertEquals(0,sends);}
 @Test public void processRestartRestoresSameGenerationSelectionAndQuota()throws Exception{ready();tap();drain();runtime.close();runtime.awaitTermination();runtime=make();runtime.changeAccount(a);runtime.attach(root);runtime.activate();drain();runtime.refresh();drain();assertEquals(HostStreakStorage.Status.READY,disk.snapshot("a",1).status);assertEquals("sticker",disk.snapshot("a",1).stickerId);assertEquals(StreakRuntime.State.USED,runtime.state());tap();drain();assertEquals(1,sends);}
 @Test public void pageExitBeforeCommitPermitDropsLateUiAndSubmission()throws Exception{ready();entered=new CountDownLatch(1);release=new CountDownLatch(1);blockAtSubmit=true;tap();assertTrue(entered.await(5,TimeUnit.SECONDS));runtime.deactivate();assertNull(button());release.countDown();drain();assertEquals(0,sends);assertEquals(StreakRuntime.State.NOT_READY,runtime.state());assertTrue(disk.dailyClaims().hasClaim("a","2026-12-01"));assertFalse(retained.acquire());}
 @Test public void accountSwitchBeforePermitNeverCrossSubmits()throws Exception{ready();entered=new CountDownLatch(1);release=new CountDownLatch(1);blockAtSubmit=true;tap();assertTrue(entered.await(5,TimeUnit.SECONDS));current=new StreakRuntime.Session("b",11,"login-b");runtime.changeAccount(current);release.countDown();drain();assertEquals(0,sends);assertFalse(retained.acquire());assertFalse(button().isUsed());}
 @Test public void dragUpdatesMemoryAndOnlyWorkerPersistsPosition()throws Exception{ready();StreakFloatingButton b=button();long t=SystemClock.uptimeMillis();MotionEvent down=MotionEvent.obtain(t,t,MotionEvent.ACTION_DOWN,b.getX()+24,b.getY()+24,0);root.dispatchTouchEvent(down);down.recycle();Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(ViewConfiguration.getLongPressTimeout()+1));long end=SystemClock.uptimeMillis();for(int action:new int[]{MotionEvent.ACTION_MOVE,MotionEvent.ACTION_UP}){MotionEvent e=MotionEvent.obtain(t,end,action,30,610,0);root.dispatchTouchEvent(e);e.recycle();}drain();HostStreakStorage.Snapshot s=disk.snapshot("a",1);assertNotNull(s.position);assertEquals(0,s.position.x,0);assertEquals(0,sends);assertFalse(disk.dailyClaims().hasClaim("a","2026-12-01"));}
 @Test public void rootObserverPreservesSiblingTouchAndSplitConfiguration()throws Exception{ready();assertTrue(root.isMotionEventSplittingEnabled());int[] n={0};View sibling=new View(activity.get());sibling.setOnClickListener(v->n[0]++);root.addView(sibling,0,new FrameLayout.LayoutParams(100,100));layout();long t=SystemClock.uptimeMillis();for(int a:new int[]{MotionEvent.ACTION_DOWN,MotionEvent.ACTION_UP}){MotionEvent e=MotionEvent.obtain(t,t,a,20,20,0);root.dispatchTouchEvent(e);assertEquals(a,e.getActionMasked());e.recycle();}Shadows.shadowOf(Looper.getMainLooper()).idle();assertEquals(1,n[0]);assertTrue(root.isMotionEventSplittingEnabled());assertEquals(0,sends);}
 @Test public void dateDisappearsAtBlockedCommitPermitPreventsSubmission()throws Exception{ready();entered=new CountDownLatch(1);release=new CountDownLatch(1);blockAtSubmit=true;tap();assertTrue(entered.await(5,TimeUnit.SECONDS));missing=true;release.countDown();drain();assertEquals(0,sends);assertTrue(button().isUsed());assertFalse(retained.acquire());}
 @Test public void lifecycleEntryOffMainFailsBeforeTouchingStorage()throws Exception{ExecutorService e=Executors.newSingleThreadExecutor();try{assertTrue(e.submit(()->{try{runtime.activate();return false;}catch(IllegalStateException expected){return true;}}).get());}finally{e.shutdownNow();}}
 @Test public void corruptGenerationNeverReopensAsFreshSession()throws Exception{ready();runtime.close();runtime.awaitTermination();try(FileOutputStream o=new FileOutputStream(new File(parent,"toki-streak-v1/runtime-generation"))){o.write(new byte[]{1,2,3});}runtime=make();runtime.changeAccount(a);runtime.attach(root);runtime.activate();drain();assertEquals(StreakRuntime.State.UNAVAILABLE,runtime.state());assertEquals(0,sends);}
 @Test public void persistedGenerationBitFlipCannotAuthorizeRestoredSession()throws Exception{ready();runtime.close();runtime.awaitTermination();File f=new File(parent,"toki-streak-v1/runtime-generation");try(RandomAccessFile o=new RandomAccessFile(f,"rw")){o.seek(11);int b=o.read();o.seek(11);o.write(b^1);}runtime=make();runtime.changeAccount(a);runtime.attach(root);runtime.activate();drain();assertEquals(StreakRuntime.State.UNAVAILABLE,runtime.state());assertEquals(0,sends);}
 @Test public void productionFactoryWithoutVerifiedPortsCannotSend()throws Exception{StreakRuntime locked=StreakRuntime.create(host,null);try{locked.changeAccount(a);locked.attach(root);locked.activate();assertEquals(StreakRuntime.State.NOT_READY,locked.state());}finally{locked.close();locked.awaitTermination();}assertEquals(0,sends);}
 @Test public void optedInUnknownVisitsRemainingPeersOnceAndKeepsUsedNotSuccess()throws Exception{continueRemaining=true;ready();recipients.add(recipient("c2","friend2"));outcome=StreakBatchCoordinator.Outcome.UNKNOWN;tap();drain();assertEquals(2,sends);assertTrue(button().isUsed());assertEquals(StreakRuntime.State.USED,runtime.state());tap();drain();assertEquals(2,sends);}
 @Test public void optedInFailureNeverRetriesButVisitsEveryEligiblePeer()throws Exception{continueRemaining=true;ready();recipients.add(recipient("c2","friend2"));outcome=StreakBatchCoordinator.Outcome.FAILED;tap();drain();assertEquals(2,sends);assertEquals(StreakRuntime.State.USED,runtime.state());tap();drain();assertEquals(2,sends);}
 @Test public void acceptedRuntimeDiagnosticsExposeNoSelectionAndReadyWithoutSending()throws Exception{
  List<StreakRuntime.Readiness> phases=new ArrayList<>();
  runtime.setStateListener((state,reason)->{assertSame(Looper.getMainLooper(),Looper.myLooper());phases.add(reason);});
  assertEquals(StreakRuntime.Readiness.CLOCK_UNAVAILABLE,runtime.readiness());
  assertEquals(1,pulls);assertEquals(0,sends);assertFalse(disk.dailyClaims().hasClaim("a","2026-12-01"));
  runtime.refresh();drain();assertEquals(2,pulls);
  assertEquals(StreakRuntime.Readiness.NO_SELECTION,runtime.readiness());
  ready();assertEquals(StreakRuntime.Readiness.READY,runtime.readiness());
  assertTrue(phases.contains(StreakRuntime.Readiness.LOADING));assertEquals(StreakRuntime.Readiness.READY,phases.get(phases.size()-1));
  assertEquals(0,sends);assertFalse(disk.dailyClaims().hasClaim("a","2026-12-01"));
 }
 @Test public void clockReconnectRequiresFreshBaselineBeforeNoSelectionDiagnostic()throws Exception{
  assertEquals(StreakRuntime.State.NOT_READY,runtime.state());assertEquals(StreakRuntime.Readiness.CLOCK_UNAVAILABLE,runtime.readiness());
  runtime.refresh();drain();assertEquals(StreakRuntime.Readiness.NO_SELECTION,runtime.readiness());
  missing=true;runtime.refresh();drain();assertEquals(StreakRuntime.Readiness.CLOCK_UNAVAILABLE,runtime.readiness());
  missing=false;runtime.refresh();drain();assertEquals(StreakRuntime.Readiness.CLOCK_UNAVAILABLE,runtime.readiness());
  runtime.refresh();drain();assertEquals(StreakRuntime.Readiness.NO_SELECTION,runtime.readiness());
  assertEquals(5,pulls);assertEquals(0,sends);assertFalse(disk.dailyClaims().hasClaim("a","2026-12-01"));
 }
 @Test public void runtimeDiagnosticsDistinguishMissingTargetStickerAndClockWithoutClaims()throws Exception{
  ready();recipients.clear();runtime.refresh();drain();assertEquals(StreakRuntime.Readiness.NO_RECIPIENTS,runtime.readiness());
  recipients.add(recipient("c1","friend1"));badSticker=true;runtime.refresh();drain();assertEquals(StreakRuntime.Readiness.STICKER_UNAVAILABLE,runtime.readiness());
  badSticker=false;missing=true;runtime.refresh();drain();assertEquals(StreakRuntime.Readiness.CLOCK_UNAVAILABLE,runtime.readiness());
  assertEquals(0,sends);assertFalse(disk.dailyClaims().hasClaim("a","2026-12-01"));
 }
 @Test public void pageExitSynchronouslyRevokesReadyDiagnosticAndLatePublishCannotRestoreIt()throws Exception{
  ready();List<StreakRuntime.Readiness> phases=new ArrayList<>();runtime.setStateListener((state,reason)->phases.add(reason));
  runtime.refresh();runtime.awaitWorker();runtime.deactivate();int accepted=phases.size();
  assertEquals(StreakRuntime.Readiness.INACTIVE,runtime.readiness());drain();assertEquals(accepted,phases.size());
  assertEquals(StreakRuntime.Readiness.INACTIVE,runtime.readiness());assertNull(button());assertEquals(0,sends);
 }
 @Test public void usedDiagnosticDoesNotClaimAllRecipientSuccess()throws Exception{
  ready();outcome=StreakBatchCoordinator.Outcome.UNKNOWN;tap();drain();
  assertEquals(StreakRuntime.Readiness.USED,runtime.readiness());assertEquals(1,sends);assertTrue(button().isUsed());
 }
 @Test public void runtimeDiagnosticsDistinguishHostAndStorageFailureWithoutSending()throws Exception{
  ready();noSender=true;runtime.refresh();drain();
  assertEquals(StreakRuntime.Readiness.HOST_UNAVAILABLE,runtime.readiness());
  assertEquals(0,sends);assertFalse(disk.dailyClaims().hasClaim("a","2026-12-01"));
  noSender=false;runtime.close();runtime.awaitTermination();
  try(FileOutputStream o=new FileOutputStream(new File(parent,"toki-streak-v1/runtime-generation"))){o.write(new byte[]{1,2,3});}
  runtime=make();runtime.changeAccount(a);runtime.attach(root);runtime.activate();drain();
  assertEquals(StreakRuntime.Readiness.STORAGE_UNAVAILABLE,runtime.readiness());assertEquals(0,sends);
 }
 @Test public void hostRecipientReadFailureIsNotMisreportedAsBrokenStorage()throws Exception{
  ready();throwRecipients=true;runtime.refresh();drain();
  assertEquals(StreakRuntime.State.UNAVAILABLE,runtime.state());
  assertEquals(StreakRuntime.Readiness.HOST_UNAVAILABLE,runtime.readiness());
  assertEquals(HostStreakStorage.Status.READY,disk.snapshot("a",1).status);
  assertEquals(0,sends);assertFalse(disk.dailyClaims().hasClaim("a","2026-12-01"));
 }

 @Test public void hiddenButtonKeepsPresetAndDailyQuotaWithoutSubmitting()throws Exception{
  ready();StreakFloatingButton old=button();View sibling=new View(activity.get());root.addView(sibling,0,new FrameLayout.LayoutParams(10,10));
  runtime.setButtonVisible(false);assertNull(button());assertNull(old.getParent());assertSame(root,sibling.getParent());
  runtime.refresh();drain();assertNull(button());assertEquals(StreakRuntime.State.READY,runtime.state());
  assertEquals("sticker",disk.snapshot("a",1).stickerId);assertEquals(0,sends);assertFalse(disk.dailyClaims().hasClaim("a","2026-12-01"));
  runtime.setButtonVisible(true);layout();assertNotNull(button());assertNotSame(old,button());assertEquals(0,sends);
  tap();drain();assertEquals(1,sends);assertTrue(button().isUsed());
 }
 @Test public void visibilityToggleCannotResumeDetachedOldTap()throws Exception{
  ready();StreakFloatingButton old=button();long t=SystemClock.uptimeMillis();
  MotionEvent down=MotionEvent.obtain(t,t,MotionEvent.ACTION_DOWN,24,24,0);old.dispatchTouchEvent(down);down.recycle();
  runtime.setButtonVisible(false);runtime.setButtonVisible(true);layout();
  MotionEvent up=MotionEvent.obtain(t,t+1,MotionEvent.ACTION_UP,24,24,0);old.dispatchTouchEvent(up);up.recycle();drain();
  assertNotSame(old,button());assertEquals(0,sends);assertFalse(disk.dailyClaims().hasClaim("a","2026-12-01"));
  runtime.setButtonVisible(false);runtime.deactivate();runtime.setButtonVisible(true);assertNull(button());
 }
 @Test public void buttonVisibilityAfterUseRetainsGrayCheckAndNeverResetsQuota()throws Exception{
  ready();tap();drain();assertEquals(1,sends);
  runtime.setButtonVisible(false);assertNull(button());runtime.refresh();drain();assertNull(button());
  assertEquals(StreakRuntime.State.USED,runtime.state());runtime.setButtonVisible(true);layout();
  assertTrue(button().isUsed());tap();drain();assertEquals(1,sends);assertTrue(disk.dailyClaims().hasClaim("a","2026-12-01"));
 }
}
