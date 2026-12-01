package io.github.meiyongai.toki.model.streak;
import org.junit.Test;
import static org.junit.Assert.*;
import java.io.*;import java.nio.file.*;import java.util.*;import java.util.concurrent.atomic.*;
public final class StreakBatchCoordinatorTest {
 static final String DAY="2026-12-01";
 DailyClaimStore store() throws Exception{return new DailyClaimStore(Files.createTempDirectory("batch-test").toFile());}
 StreakBatchCoordinator.Recipient r(String c){return new StreakBatchCoordinator.Recipient("a",c,"p"+c,true,true,true);}
 StreakBatchCoordinator.Result run(DailyClaimStore s,String sticker,List<StreakBatchCoordinator.Recipient> rs,StreakBatchCoordinator.Guard g,StreakBatchCoordinator.Transport t){return new StreakBatchCoordinator(s).run("a",1,DAY,sticker,rs,g,t);}
 List<StreakBatchCoordinator.Recipient> two(){return Arrays.asList(r("1"),r("2"));}
 @Test public void missingStickerDoesNotConsume() throws Exception{DailyClaimStore s=store();assertEquals(StreakBatchCoordinator.Status.NOT_READY,run(s,"",two(),(a,e,d)->true,q->{fail();return null;}).status);assertEquals(DailyClaimStore.Result.CLAIMED,s.tryClaim("a",DAY));}
 @Test public void noRecipientsDoesNotConsume() throws Exception{DailyClaimStore s=store();run(s,"s",Collections.emptyList(),(a,e,d)->true,q->{fail();return null;});assertEquals(DailyClaimStore.Result.CLAIMED,s.tryClaim("a",DAY));}
 @Test public void claimPrecedesTransport() throws Exception{DailyClaimStore s=store();run(s,"s",two(),(a,e,d)->true,q->{assertEquals(DailyClaimStore.Result.ALREADY_USED,s.tryClaim("a",DAY));return StreakBatchCoordinator.Outcome.ACKNOWLEDGED;});}
 @Test public void failureAndUnknownStopWithoutRetry() throws Exception{for(StreakBatchCoordinator.Outcome o:Arrays.asList(StreakBatchCoordinator.Outcome.FAILED,StreakBatchCoordinator.Outcome.UNKNOWN)){DailyClaimStore s=store();AtomicInteger n=new AtomicInteger();StreakBatchCoordinator.Transport t=q->{n.incrementAndGet();return o;};assertEquals(1,run(s,"s",two(),(a,e,d)->true,t).attempted);assertEquals(StreakBatchCoordinator.Status.USED,run(s,"s",two(),(a,e,d)->true,t).status);assertEquals(1,n.get());}}
 @Test public void exceptionIsUnknownAndConsumes() throws Exception{DailyClaimStore s=store();assertEquals(1,run(s,"s",two(),(a,e,d)->true,q->{throw new IOException();}).attempted);assertEquals(DailyClaimStore.Result.ALREADY_USED,s.tryClaim("a",DAY));}
 @Test public void invalidatedPageStopsRemaining() throws Exception{DailyClaimStore s=store();AtomicBoolean visible=new AtomicBoolean(true);StreakBatchCoordinator.Result x=run(s,"s",two(),(a,e,d)->visible.get(),q->{visible.set(false);return StreakBatchCoordinator.Outcome.ACKNOWLEDGED;});assertEquals(1,x.attempted);assertEquals(StreakBatchCoordinator.Status.CANCELLED,x.status);}
 @Test public void switchedEpochStopsRemaining() throws Exception{AtomicLong epoch=new AtomicLong(1);StreakBatchCoordinator.Result x=run(store(),"s",two(),(a,e,d)->epoch.get()==e,q->{epoch.incrementAndGet();return StreakBatchCoordinator.Outcome.ACKNOWLEDGED;});assertEquals(1,x.attempted);assertEquals(StreakBatchCoordinator.Status.CANCELLED,x.status);}
 @Test public void duplicateConversationSentOnce() throws Exception{AtomicInteger n=new AtomicInteger();run(store(),"s",Arrays.asList(r("1"),r("1")),(a,e,d)->true,q->{n.incrementAndGet();return StreakBatchCoordinator.Outcome.ACKNOWLEDGED;});assertEquals(1,n.get());}
 @Test public void conflictingPeerFailsClosed() throws Exception{DailyClaimStore s=store();run(s,"s",Arrays.asList(r("1"),new StreakBatchCoordinator.Recipient("a","1","other",true,true,true)),(a,e,d)->true,q->{fail();return null;});assertEquals(DailyClaimStore.Result.CLAIMED,s.tryClaim("a",DAY));}
 @Test public void unavailablePersistenceNeverSends() throws Exception{DailyClaimStore s=new DailyClaimStore(Files.createTempFile("bad-store","tmp").toFile());assertEquals(StreakBatchCoordinator.Status.UNAVAILABLE,run(s,"s",two(),(a,e,d)->true,q->{fail();return null;}).status);}
 @Test public void groupsStrangersOtherAccountsAndInactiveExcluded() throws Exception{DailyClaimStore s=store();List<StreakBatchCoordinator.Recipient> rs=Arrays.asList(new StreakBatchCoordinator.Recipient("a","1","p1",false,true,true),new StreakBatchCoordinator.Recipient("a","2","p2",true,false,true),new StreakBatchCoordinator.Recipient("b","3","p3",true,true,true),new StreakBatchCoordinator.Recipient("a","4","p4",true,true,false));run(s,"s",rs,(a,e,d)->true,q->{fail();return null;});assertEquals(DailyClaimStore.Result.CLAIMED,s.tryClaim("a",DAY));}
 @Test public void switchedAccountStopsRemaining() throws Exception{AtomicReference<String> current=new AtomicReference<>("a");assertEquals(StreakBatchCoordinator.Status.CANCELLED,run(store(),"s",two(),(a,e,d)->a.equals(current.get()),q->{current.set("b");return StreakBatchCoordinator.Outcome.ACKNOWLEDGED;}).status);}
 @Test public void selfRecipientExcluded() throws Exception{DailyClaimStore s=store();run(s,"s",Arrays.asList(new StreakBatchCoordinator.Recipient("a","self","a",true,true,true)),(a,e,d)->true,q->{fail();return null;});assertEquals(DailyClaimStore.Result.CLAIMED,s.tryClaim("a",DAY));}
 @Test public void dateBoundaryStopsRemaining() throws Exception{AtomicReference<String> day=new AtomicReference<>(DAY);assertEquals(StreakBatchCoordinator.Status.CANCELLED,run(store(),"s",two(),(a,e,d)->d.equals(day.get()),q->{day.set("2026-12-02");return StreakBatchCoordinator.Outcome.ACKNOWLEDGED;}).status);}
 @Test public void continueModeVisitsEveryPeerOnceWithoutForgingAcknowledgements() throws Exception {
  for(StreakBatchCoordinator.Outcome o:Arrays.asList(StreakBatchCoordinator.Outcome.FAILED,StreakBatchCoordinator.Outcome.UNKNOWN)){
   DailyClaimStore s=store();List<String> peers=new ArrayList<>();StreakBatchCoordinator coordinator=new StreakBatchCoordinator(s,true);
   StreakBatchCoordinator.Transport transport=q->{assertTrue(s.hasClaim("a",DAY));assertFalse(peers.contains(q.peer));peers.add(q.peer);return o;};
   StreakBatchCoordinator.Result first=coordinator.run("a",1,DAY,"s",two(),(a,e,d)->true,transport);
   assertEquals(2,first.attempted);assertEquals(0,first.acknowledged);assertEquals(2,peers.size());
   assertEquals(StreakBatchCoordinator.Status.USED,coordinator.run("a",1,DAY,"s",two(),(a,e,d)->true,transport).status);assertEquals(2,peers.size());
  }
 }
 @Test public void continueModeStillFencesBeforeTheNextPeer() throws Exception {
  AtomicBoolean current=new AtomicBoolean(true);AtomicInteger n=new AtomicInteger();
  StreakBatchCoordinator.Result result=new StreakBatchCoordinator(store(),true).run("a",1,DAY,"s",two(),(a,e,d)->current.get(),q->{n.incrementAndGet();current.set(false);return StreakBatchCoordinator.Outcome.UNKNOWN;});
  assertEquals(StreakBatchCoordinator.Status.CANCELLED,result.status);assertEquals(1,n.get());assertEquals(0,result.acknowledged);
 }
 @Test public void continueModeExceptionDoesNotRetryOrSkipUnattemptedPeer() throws Exception {
  AtomicInteger n=new AtomicInteger();StreakBatchCoordinator.Result result=new StreakBatchCoordinator(store(),true).run("a",1,DAY,"s",two(),(a,e,d)->true,q->{if(n.incrementAndGet()==1)throw new IOException();return StreakBatchCoordinator.Outcome.ACKNOWLEDGED;});
  assertEquals(2,n.get());assertEquals(2,result.attempted);assertEquals(1,result.acknowledged);
 }
}
