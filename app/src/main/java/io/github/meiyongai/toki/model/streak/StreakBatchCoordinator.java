package io.github.meiyongai.toki.model.streak;
import java.util.*;
/** Unwired synchronous core. No real transport exists. ACK never proves streak renewal. */
public final class StreakBatchCoordinator {
 public enum Outcome { ACKNOWLEDGED, FAILED, UNKNOWN }
 public enum Status { NOT_READY, USED, UNAVAILABLE, CANCELLED, ATTEMPTED }
 public interface Guard { boolean current(String account,long epoch,String day); }
 /** Future adapter must atomically bind expected account/epoch and disable retries.
  * This unwired core only rechecks before calls; Guard/Transport must serialize
  * account transitions. A boolean guard alone cannot close a check-call race. */
 public interface Transport { Outcome send(Request request) throws Exception; }
 public static final class Recipient {
  public final String account,conversation,peer; public final boolean oneToOne,friend,active;
  public Recipient(String a,String c,String p,boolean o,boolean f,boolean s) {account=a;conversation=c;peer=p;oneToOne=o;friend=f;active=s;}
 }
 public static final class Request {
  public final String account,day,sticker,conversation,peer; public final long epoch;
  Request(String a,long e,String d,String s,Recipient r){account=a;epoch=e;day=d;sticker=s;conversation=r.conversation;peer=r.peer;}
 }
 public static final class Result {
  public final Status status; public final int attempted,acknowledged;
  Result(Status s,int n,int a){status=s;attempted=n;acknowledged=a;}
 }
 private final DailyClaimStore store;
 private final boolean continueRemaining;
 public StreakBatchCoordinator(DailyClaimStore s){this(s,false);}
 /** Continue only to distinct remaining recipients, never retry an attempted one. */
 public StreakBatchCoordinator(DailyClaimStore s,boolean continueRemaining){store=Objects.requireNonNull(s);this.continueRemaining=continueRemaining;}
 private static boolean text(String s){return s!=null&&!s.trim().isEmpty();}
 private static boolean valid(Guard g,String a,long e,String d){try{return g!=null&&g.current(a,e,d);}catch(RuntimeException ex){return false;}}
 private static List<Recipient> eligible(String a,List<Recipient> input) {
  Map<String,Recipient> conversations=new LinkedHashMap<>();Set<String> peers=new HashSet<>();
  if(input==null)return Collections.emptyList();
  for(Recipient r:input){
   if(r==null||!text(r.account)||!text(r.conversation)||!text(r.peer))continue;
   Recipient previous=conversations.get(r.conversation);
   if(previous!=null&&(!previous.peer.equals(r.peer)||!previous.account.equals(r.account)||previous.oneToOne!=r.oneToOne||previous.friend!=r.friend||previous.active!=r.active))return Collections.emptyList();
   conversations.put(r.conversation,r);
  }
  List<Recipient> out=new ArrayList<>();
  for(Recipient r:conversations.values())if(a.equals(r.account)&&!a.equals(r.peer)&&r.oneToOne&&r.friend&&r.active){if(!peers.add(r.peer))return Collections.emptyList();out.add(r);}
  return out;
 }
 public synchronized Result run(String account,long epoch,String day,String sticker,List<Recipient> input,Guard guard,Transport transport){
  if(!text(account)||!text(sticker)||transport==null||!valid(guard,account,epoch,day))return new Result(Status.NOT_READY,0,0);
  List<Recipient> selected=eligible(account,input);if(selected.isEmpty())return new Result(Status.NOT_READY,0,0);
  DailyClaimStore.Result claim=store.tryClaim(account,day);
  if(claim!=DailyClaimStore.Result.CLAIMED)return new Result(claim==DailyClaimStore.Result.ALREADY_USED?Status.USED:Status.UNAVAILABLE,0,0);
  int count=0,ack=0;
  for(Recipient r:selected){if(!valid(guard,account,epoch,day))return new Result(Status.CANCELLED,count,ack);
   count++;Outcome o;try{o=transport.send(new Request(account,epoch,day,sticker,r));}catch(Exception ex){o=Outcome.UNKNOWN;}
   if(o==Outcome.ACKNOWLEDGED)ack++;else if(!continueRemaining)break;
  }
  return new Result(Status.ATTEMPTED,count,ack);
 }
}
