package io.github.meiyongai.toki.hook.streak;
import android.content.Context;
import android.os.*;
import android.view.MotionEvent;
import android.widget.FrameLayout;
import android.util.AtomicFile;
import io.github.meiyongai.toki.model.streak.*;
import java.io.*;
import java.nio.channels.*;
import java.nio.file.*;
import java.security.MessageDigest;
import java.util.*;
import java.util.concurrent.*;
/** Assembly only: a verified host lifecycle and owner-bound sender are still required.
 * UNKNOWN/FAILED retain the core stop-on-first-non-ACK policy, never forged ACKs.
 * All public entry points are main-thread; all ports, IPC and disk use one worker. */
public final class StreakRuntime {
 public enum State { NOT_READY, LOADING, READY, USED, UNAVAILABLE, CLOSED }
 public enum Readiness { HOST_UNAVAILABLE, LOADING, NO_SELECTION, STICKER_UNAVAILABLE, NO_RECIPIENTS, CLOCK_UNAVAILABLE, STORAGE_UNAVAILABLE, READY, USED, INACTIVE, CLOSED }
 public interface StateListener { void changed(State state,Readiness readiness); }
 public static final class Session {
  public final String account,loginSession; public final long epoch;
  public Session(String a,long e,String l){if(!text(a)||!text(l)||e<0)throw new IllegalArgumentException();account=a;epoch=e;loginSession=l;}
 }
 public interface HostPorts {
  boolean isCurrent(Session expected);
  /** Opt in to visit each distinct recipient once after FAILED/UNKNOWN. Never retry. */
  default boolean continueRemainingRecipients(){return false;}
  List<StreakBatchCoordinator.Recipient> eligibleRecipients(Session expected) throws Exception;
  boolean verifiedSticker(Session expected,String id,String payload) throws Exception;
  BoundSender sender(Session expected) throws Exception;
 }
 public interface BoundSender {
  Session owner();
  /** Atomically verify owner and acquire permit at the real commit boundary.
   * A denied permit must not enqueue/submit. Never retry this module request. */
  StreakBatchCoordinator.Outcome submitIfCurrent(StreakBatchCoordinator.Request request,String payload,Submission permit) throws Exception;
  void cancelUnsubmitted();
 }
 /** Must be acquired once, synchronously on the runtime worker, inside the
  * sender atomic owner-check/commit boundary; never retained for later work. */
 public interface Submission { boolean acquire(); }
 interface Factory { HostStreakStorage storage(Context c); StreakClockClient clock(Context c); }
 private final Context host; private final HostPorts ports; private final Factory factory;
 private final Handler main=new Handler(Looper.getMainLooper());
 private final ExecutorService worker=Executors.newSingleThreadExecutor(r->{Thread t=new Thread(r,"toki-streak-runtime");t.setDaemon(true);return t;});
 private final Object submissionFence=new Object();
 private volatile Token current; private volatile boolean closed;
 private long serial; private FrameLayout root; private StreakFloatingButton button;
 private State state=State.NOT_READY; private Readiness readiness=Readiness.HOST_UNAVAILABLE; private StateListener stateListener; private boolean active; private Session session;
 private HostStreakStorage storage; private StreakClockClient clock; private Generation generations;
 private BoundSender owned; private boolean busy; private boolean buttonVisible=true;
 private static final class Token {
  final long page; final Session session; volatile long generation=-1;
  volatile StreakFloatingButton.Position position; volatile boolean used;
  Token(long p,Session s){page=p;session=s;}
 }
 private final class CommitPermit implements Submission {
  final Token token;final String day;final Thread thread=Thread.currentThread();volatile boolean expired;boolean acquired;
  CommitPermit(Token t,String d){token=t;day=d;}
  public boolean acquire(){if(expired||acquired||Thread.currentThread()!=thread||!valid(token))return false;StreakClockClient.DeviceDay d=clock.read();if(d==null||!day.equals(d.day.toString())||!d.isFresh(host))return false;synchronized(submissionFence){if(expired||acquired||!live(token))return false;acquired=true;return true;}}
 }
 private static boolean text(String s){return s!=null&&!s.trim().isEmpty();}
 private static boolean same(Session a,Session b){return a!=null&&b!=null&&a.epoch==b.epoch&&a.account.equals(b.account)&&a.loginSession.equals(b.loginSession);}
 private static void mainThread(){if(Looper.myLooper()!=Looper.getMainLooper())throw new IllegalStateException("Main thread required");}
 private static void background(){if(Looper.myLooper()==Looper.getMainLooper())throw new IllegalStateException("Worker required");}
 private boolean live(Token t){return !closed&&t!=null&&current==t;}
 public static StreakRuntime create(Context host,HostPorts ports){return new StreakRuntime(host,ports,new Factory(){
  public HostStreakStorage storage(Context c){return HostStreakStorage.open(c);}
  public StreakClockClient clock(Context c){return new StreakClockClient(c);}
 });}
 StreakRuntime(Context h,HostPorts p,Factory f){mainThread();host=Objects.requireNonNull(h);ports=p;factory=Objects.requireNonNull(f);}
 public State state(){mainThread();return state;}
 public Readiness readiness(){mainThread();return readiness;}
 /** Observes only the accepted main-thread runtime state; never performs I/O or sends. */
 public void setStateListener(StateListener listener){mainThread();stateListener=listener;if(listener!=null)listener.changed(state,readiness);}
 private void report(State next,Readiness reason){mainThread();state=next;readiness=reason;StateListener listener=stateListener;if(listener!=null)listener.changed(next,reason);}
 private boolean valid(Token t){background();try{return live(t)&&ports!=null&&ports.isCurrent(t.session);}catch(RuntimeException e){return false;}}
 private void enqueue(Runnable r){try{worker.execute(()->{background();try{r.run();}finally{Token t=current;if(closed||t==null)cancelOwned();}});}catch(RejectedExecutionException ignored){}}
 private void remove(){if(button!=null){button.detach();button=null;}}
 private Token invalidate(){synchronized(submissionFence){current=null;}remove();busy=false;report(closed?State.CLOSED:State.NOT_READY,closed?Readiness.CLOSED:Readiness.INACTIVE);return null;}
 public void attach(FrameLayout r){mainThread();if(closed)return;if(r==null)throw new IllegalArgumentException();if(root==r&&current!=null&&button!=null&&button.isAttachedToWindow())return;invalidate();root=r;if(active)refresh();}
 public void activate(){mainThread();if(closed)return;active=true;refresh();}
 public void deactivate(){mainThread();if(closed)return;active=false;invalidate();enqueue(this::cancelOwned);}
 public void changeAccount(Session s){mainThread();if(closed)return;invalidate();session=s;enqueue(()->{cancelOwned();try{if(initialize())generations.bind(s==null?new Session("$logout$",0,UUID.randomUUID().toString()):s);}catch(Exception ignored){}});if(active)refresh();}
 /** Presentation only: hiding removes old gesture state; it never submits or changes a preset/claim. */
 public void setButtonVisible(boolean visible){mainThread();if(closed||buttonVisible==visible)return;buttonVisible=visible;if(!visible)remove();else{Token t=current;if(live(t)&&!busy)render(t,state);}}
 public void beforeRootDispatch(FrameLayout r,MotionEvent e){mainThread();if(!closed&&r==root&&button!=null)button.observeRootTouchEvent(e);}
 public void close(){mainThread();if(closed)return;closed=true;invalidate();stateListener=null;root=null;session=null;enqueue(this::cancelOwned);worker.shutdown();}
 private void cancelOwned(){background();BoundSender s=owned;owned=null;if(s!=null)try{s.cancelUnsubmitted();}catch(RuntimeException ignored){}}
 public void refresh(){mainThread();if(closed)return;invalidate();if(!active||root==null||session==null||ports==null)return;
  Token t=new Token(++serial,session);current=t;report(State.LOADING,Readiness.LOADING);enqueue(()->load(t));
 }
 private void publish(Token t,State s){publish(t,s,s==State.READY?Readiness.READY:s==State.USED?Readiness.USED:s==State.UNAVAILABLE?Readiness.STORAGE_UNAVAILABLE:Readiness.HOST_UNAVAILABLE);}
 private void publish(Token t,State s,Readiness reason){main.post(()->{if(!live(t))return;busy=false;render(t,s);report(s,reason);});}
 private void render(Token t,State rendering){mainThread();if(!live(t)||root==null||!buttonVisible)return;
  if(button==null)button=StreakFloatingButton.attach(root,new StreakFloatingButton.PositionStore(){
   public StreakFloatingButton.Position load(){mainThread();return t.position;}
   public void save(StreakFloatingButton.Position p){mainThread();if(!live(t))return;t.position=p;enqueue(()->{if(valid(t)&&storage!=null&&storage.savePosition(t.session.account,t.generation,p)!=HostStreakStorage.Status.READY)publish(t,State.UNAVAILABLE);});}
  },(p,a)->intent(t,p,a));
  button.setUsed(t.used);button.setContext(t.page,t.generation,rendering==State.READY);
 }
 private boolean initialize() throws Exception {if(storage==null)storage=factory.storage(host);if(storage==null)return false;if(clock==null)clock=factory.clock(host);if(generations==null)generations=new Generation(host);return clock!=null;}
 private void load(Token t){Readiness failureReason=Readiness.STORAGE_UNAVAILABLE;try{
  if(!valid(t)){publish(t,State.NOT_READY);return;}cancelOwned();if(!initialize()){publish(t,State.UNAVAILABLE);return;}
  t.generation=generations.bind(t.session);if(t.generation<0){publish(t,State.UNAVAILABLE);return;}
  if(!valid(t)){publish(t,State.NOT_READY);return;}HostStreakStorage.Snapshot s=storage.bind(t.session.account,t.generation);
  if(s.status!=HostStreakStorage.Status.READY){publish(t,State.UNAVAILABLE);return;}
  t.position=s.position;StreakClockClient.DeviceDay d=clock.read();
  if(!valid(t)){publish(t,State.NOT_READY);return;}if(d==null||!d.isFresh(host)){publish(t,State.NOT_READY,Readiness.CLOCK_UNAVAILABLE);return;}
  t.used=storage.dailyClaims().hasClaim(t.session.account,d.day.toString());
  if(t.used){publish(t,State.USED);return;}
  failureReason=Readiness.HOST_UNAVAILABLE;BoundSender sender=ports.sender(t.session);
  if(sender==null||!same(t.session,sender.owner())){if(sender!=null)sender.cancelUnsubmitted();publish(t,State.NOT_READY);return;}
  owned=sender;
  if(!text(s.stickerId)||!text(s.payload)){publish(t,State.NOT_READY,Readiness.NO_SELECTION);return;}
   failureReason=Readiness.STICKER_UNAVAILABLE;if(!ports.verifiedSticker(t.session,s.stickerId,s.payload)){publish(t,State.NOT_READY,Readiness.STICKER_UNAVAILABLE);return;}
   failureReason=Readiness.HOST_UNAVAILABLE;if(!hasCandidate(t,ports.eligibleRecipients(t.session))){publish(t,State.NOT_READY,Readiness.NO_RECIPIENTS);return;}
  if(valid(t))publish(t,State.READY);
 }catch(Exception failure){publish(t,State.UNAVAILABLE,failureReason);}}
 private boolean hasCandidate(Token t,List<StreakBatchCoordinator.Recipient> rs){if(rs==null)return false;for(StreakBatchCoordinator.Recipient r:rs)if(r!=null&&t.session.account.equals(r.account)&&!t.session.account.equals(r.peer)&&text(r.peer)&&text(r.conversation)&&r.oneToOne&&r.friend&&r.active)return true;return false;}
 public void presetSelection(String id,String payload){mainThread();Token t=current;if(!live(t)||!text(id)||!text(payload))return;
  report(State.LOADING,Readiness.LOADING);if(button!=null)button.setContext(t.page,t.generation,false);enqueue(()->{try{if(!valid(t)||storage==null||t.generation<0)return;
   if(!ports.verifiedSticker(t.session,id,payload)){publish(t,State.NOT_READY,Readiness.STICKER_UNAVAILABLE);return;}
   if(!valid(t)){publish(t,State.NOT_READY);return;}if(storage.selectSticker(t.session.account,t.generation,id,payload)!=HostStreakStorage.Status.READY){publish(t,State.UNAVAILABLE);return;}load(t);
  }catch(Exception e){publish(t,State.UNAVAILABLE);}});
 }
 public void clearSelection(){mainThread();Token t=current;if(!live(t))return;report(State.LOADING,Readiness.LOADING);if(button!=null)button.setContext(t.page,t.generation,false);enqueue(()->{if(valid(t)&&storage!=null){if(storage.clearSticker(t.session.account,t.generation)!=HostStreakStorage.Status.READY)publish(t,State.UNAVAILABLE);else load(t);}});}
 private void intent(Token t,long page,long generation){mainThread();if(!live(t)||!buttonVisible||button==null||page!=t.page||generation!=t.generation||busy||state!=State.READY||t.used)return;
  busy=true;report(State.LOADING,Readiness.LOADING);button.setContext(t.page,t.generation,false);enqueue(()->runBatch(t));
 }
 private void runBatch(Token t){try{
  if(!valid(t)){publish(t,State.NOT_READY);return;}HostStreakStorage.Snapshot s=storage.snapshot(t.session.account,t.generation);
  if(s.status!=HostStreakStorage.Status.READY){publish(t,State.UNAVAILABLE);return;}
  if(!text(s.stickerId)||!text(s.payload)){publish(t,State.NOT_READY,Readiness.NO_SELECTION);return;}
   if(!ports.verifiedSticker(t.session,s.stickerId,s.payload)){publish(t,State.NOT_READY,Readiness.STICKER_UNAVAILABLE);return;}
  final BoundSender sender=owned;if(sender==null||!same(t.session,sender.owner())){publish(t,State.NOT_READY);return;}
  List<StreakBatchCoordinator.Recipient> candidates=ports.eligibleRecipients(t.session);
  if(!hasCandidate(t,candidates)){publish(t,State.NOT_READY,Readiness.NO_RECIPIENTS);return;}
  StreakClockClient.DeviceDay d=clock.read();if(!valid(t)){publish(t,State.NOT_READY);return;}
  if(d==null||!d.isFresh(host)){publish(t,State.NOT_READY,Readiness.CLOCK_UNAVAILABLE);return;}
  final String day=d.day.toString();
  StreakBatchCoordinator.Guard guard=(a,e,key)->{if(!valid(t)||e!=t.session.epoch||!a.equals(t.session.account)||!day.equals(key))return false;StreakClockClient.DeviceDay fresh=clock.read();return valid(t)&&fresh!=null&&day.equals(fresh.day.toString())&&fresh.isFresh(host);};
  StreakBatchCoordinator.Result result=new StreakBatchCoordinator(storage.dailyClaims(),ports.continueRemainingRecipients()).run(t.session.account,t.session.epoch,day,s.stickerId,candidates,guard,request->{
   if(!valid(t)||!same(t.session,sender.owner()))return StreakBatchCoordinator.Outcome.UNKNOWN;
   StreakClockClient.DeviceDay last=clock.read();if(!valid(t)||last==null||!day.equals(last.day.toString())||!last.isFresh(host))return StreakBatchCoordinator.Outcome.UNKNOWN;
   CommitPermit permit=new CommitPermit(t,day);try{StreakBatchCoordinator.Outcome outcome=sender.submitIfCurrent(request,s.payload,permit);return !permit.acquired||outcome==null?StreakBatchCoordinator.Outcome.UNKNOWN:outcome;}finally{permit.expired=true;}
  });
  t.used=storage.dailyClaims().hasClaim(t.session.account,day);
  publish(t,t.used?State.USED:result.status==StreakBatchCoordinator.Status.UNAVAILABLE?State.UNAVAILABLE:State.NOT_READY);
 }catch(Exception failure){publish(t,State.UNAVAILABLE);}}
 // Test synchronization only; does not pump the Android main looper.
 void awaitWorker() throws Exception {worker.submit(()->{}).get(10,TimeUnit.SECONDS);}
 void awaitTermination() throws Exception {if(!worker.awaitTermination(10,TimeUnit.SECONDS))throw new IllegalStateException("Worker did not finish");}
 /** Dedicated persistent generation journal. No contacts, payloads or raw accounts.
  * Same verified logical session restores generation; every different session
  * advances it, even A-B-A. Existing-but-missing/corrupt/pending is fail-closed. */
 static final class Generation {
  final File root; Generation(Context c)throws IOException{String p=c.getPackageName();if(!"com.zhiliaoapp.musically".equals(p)&&!"com.ss.android.ugc.trill".equals(p))throw new IOException();if(c.isDeviceProtectedStorage())throw new IOException();root=new File(c.getNoBackupFilesDir(),"toki-streak-v1");}
  static String hash(Session s)throws Exception{MessageDigest d=MessageDigest.getInstance("SHA-256");for(String p:new String[]{s.account,s.loginSession,Long.toString(s.epoch)}){byte[] b=p.getBytes(java.nio.charset.StandardCharsets.UTF_8);d.update(java.nio.ByteBuffer.allocate(4).putInt(b.length).array());d.update(b);}return Base64.getEncoder().encodeToString(d.digest());}
  static void sync(File d)throws IOException{try(FileChannel c=FileChannel.open(d.toPath(),StandardOpenOption.READ,LinkOption.NOFOLLOW_LINKS)){c.force(true);}}
  long bind(Session s)throws Exception{
   if(!Files.isDirectory(root.toPath(),LinkOption.NOFOLLOW_LINKS)||Files.isSymbolicLink(root.toPath()))throw new IOException();
   for(String n:new String[]{"runtime-generation","runtime-generation.bak","runtime-generation.new","runtime-generation.lock","runtime-generation.seen","runtime-generation.pending"})if(Files.isSymbolicLink(new File(root,n).toPath()))throw new IOException();
   try(FileChannel c=FileChannel.open(new File(root,"runtime-generation.lock").toPath(),StandardOpenOption.CREATE,StandardOpenOption.WRITE,LinkOption.NOFOLLOW_LINKS);FileLock lock=c.tryLock()){
    if(lock==null)throw new IOException();
    File base=new File(root,"runtime-generation"),seen=new File(root,"runtime-generation.seen"),pending=new File(root,"runtime-generation.pending");
    if(pending.exists())throw new IOException();AtomicFile file=new AtomicFile(base);String key=hash(s);long g=0;
    if(base.exists()||new File(root,"runtime-generation.bak").exists()){
     if(!seen.isFile()||base.length()>256)throw new IOException();byte[] bytes=file.readFully();
     if(bytes.length>256)throw new IOException();
     if(bytes.length<32)throw new IOException();byte[] body=Arrays.copyOf(bytes,bytes.length-32);if(!MessageDigest.isEqual(MessageDigest.getInstance("SHA-256").digest(body),Arrays.copyOfRange(bytes,body.length,bytes.length)))throw new IOException();
     try(DataInputStream in=new DataInputStream(new ByteArrayInputStream(body))){if(in.readInt()!=0x54524701)throw new IOException();g=in.readLong();String old=in.readUTF();if(g<1||!old.matches("[A-Za-z0-9+/]{43}=")||in.available()!=0)throw new IOException();if(old.equals(key))return g;}
    }else if(seen.exists()||new File(root,"runtime-generation.new").exists())throw new IOException();
    if(g==Long.MAX_VALUE)throw new IOException();g++;
    if(!seen.exists()){if(!seen.createNewFile())throw new IOException();try(FileOutputStream o=new FileOutputStream(seen)){o.getFD().sync();}sync(root);}
    if(!pending.createNewFile())throw new IOException();try(FileOutputStream o=new FileOutputStream(pending)){o.getFD().sync();}sync(root);
    ByteArrayOutputStream b=new ByteArrayOutputStream();try(DataOutputStream out=new DataOutputStream(b)){out.writeInt(0x54524701);out.writeLong(g);out.writeUTF(key);}
    byte[] body=b.toByteArray(),sum=MessageDigest.getInstance("SHA-256").digest(body);byte[] bytes=Arrays.copyOf(body,body.length+sum.length);System.arraycopy(sum,0,bytes,body.length,sum.length);
    FileOutputStream out=null;try{out=file.startWrite();out.write(bytes);out.getFD().sync();file.finishWrite(out);out=null;sync(root);if(!Arrays.equals(bytes,file.readFully()))throw new IOException();if(!pending.delete())throw new IOException();sync(root);}finally{if(out!=null)file.failWrite(out);}
    return g;
   }
  }
 }
}
