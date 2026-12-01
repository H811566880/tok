package io.github.meiyongai.toki.model.streak;

import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import java.io.File;
import java.io.IOException;
import java.nio.channels.FileChannel;
import java.nio.channels.FileLock;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import static org.junit.Assert.*;
import static io.github.meiyongai.toki.model.streak.DailyClaimStore.Result.*;

public class DailyClaimStoreTest {
    @Rule public TemporaryFolder temporary = new TemporaryFolder();
    private static final String ACCOUNT = "account-a";
    private static final String DAY = "2026-12-01";

    private File freshDirectory() {
        File directory = new File(temporary.getRoot(), "ledger");
        if (!directory.mkdir()) throw new AssertionError("could not create temp ledger directory");
        return directory;
    }
    private DailyClaimStore store(File directory) { return new DailyClaimStore(directory); }
    private Path marker(File directory) {
        return directory.toPath().resolve(DailyClaimStore.markerName(ACCOUNT, DAY));
    }

    @Test public void firstClaimAndRepeat() throws Exception {
        File directory = freshDirectory();
        DailyClaimStore ledger = store(directory);
        assertFalse(ledger.hasClaim(ACCOUNT, DAY));
        assertEquals(CLAIMED, ledger.tryClaim(ACCOUNT, DAY));
        assertEquals(ALREADY_USED, ledger.tryClaim(ACCOUNT, DAY));
        assertTrue(ledger.hasClaim(ACCOUNT, DAY));
        assertEquals("TOKI_DAILY_CLAIM_V1\n",
                new String(Files.readAllBytes(marker(directory)), StandardCharsets.US_ASCII));
    }

    @Test public void reopenedStoreKeepsClaim() {
        File directory = freshDirectory();
        assertEquals(CLAIMED, store(directory).tryClaim(ACCOUNT, DAY));
        assertEquals(ALREADY_USED, store(directory).tryClaim(ACCOUNT, DAY));
    }

    @Test public void accountsHaveIndependentQuotas() {
        DailyClaimStore ledger = store(freshDirectory());
        assertEquals(CLAIMED, ledger.tryClaim(ACCOUNT, DAY));
        assertEquals(CLAIMED, ledger.tryClaim("account-b", DAY));
        assertEquals(ALREADY_USED, ledger.tryClaim(ACCOUNT, DAY));
    }
    @Test public void forwardAndBackwardDaysNeverResetClaims() {
        DailyClaimStore ledger = store(freshDirectory());
        assertEquals(CLAIMED, ledger.tryClaim(ACCOUNT, "2026-12-01"));
        assertEquals(CLAIMED, ledger.tryClaim(ACCOUNT, "2026-12-02"));
        assertEquals(CLAIMED, ledger.tryClaim(ACCOUNT, "2026-11-30"));
        assertEquals(ALREADY_USED, ledger.tryClaim(ACCOUNT, "2026-12-01"));
        assertEquals(ALREADY_USED, ledger.tryClaim(ACCOUNT, "2026-11-30"));
    }

    @Test public void emptyMarkerIsSpentAndPreserved() throws Exception {
        File directory = temporary.newFolder("ledger");
        Files.createFile(marker(directory));
        assertEquals(ALREADY_USED, store(directory).tryClaim(ACCOUNT, DAY));
        assertEquals(0L, Files.size(marker(directory)));
    }
    @Test public void corruptMarkerIsSpentAndPreserved() throws Exception {
        File directory = temporary.newFolder("ledger");
        byte[] corrupt = {1, 2, 3};
        Files.write(marker(directory), corrupt);
        assertEquals(ALREADY_USED, store(directory).tryClaim(ACCOUNT, DAY));
        assertArrayEquals(corrupt, Files.readAllBytes(marker(directory)));
    }

    @Test public void directoryPathThatIsFileFailsClosed() throws Exception {
        File file = temporary.newFile("not-a-directory");
        assertEquals(UNAVAILABLE, store(file).tryClaim(ACCOUNT, DAY));
        assertEquals(0L, file.length());
        assertTrue(file.isFile());
    }
    @Test public void invalidArgumentsDoNotCreateContent() {
        File directory = new File(temporary.getRoot(), "invalid-inputs");
        DailyClaimStore ledger = store(directory);
        String[][] inputs = {{null, DAY}, {"", DAY}, {"  ", DAY},
                {ACCOUNT, null}, {ACCOUNT, "2026-02-30"}, {ACCOUNT, "2026-1-01"},
                {ACCOUNT, "../2026-12-01"}, {ACCOUNT, "2026-12-01Z"}};
        for (String[] input : inputs) {
            assertEquals(INVALID, ledger.tryClaim(input[0], input[1]));
            assertFalse(ledger.hasClaim(input[0], input[1]));
        }
        assertFalse(directory.exists());
    }

    @Test public void nullDirectoryFailsClosed() {
        assertEquals(UNAVAILABLE, store(null).tryClaim(ACCOUNT, DAY));
    }
    @Test public void directorySyncFailureLeavesSpentMarker() throws Exception {
        File directory = temporary.newFolder("ledger");
        DailyClaimStore failing = new DailyClaimStore(directory, new DailyClaimStore.DirectorySync() {
            @Override public void force(Path ignored) throws IOException { throw new IOException("injected"); }
        });
        assertEquals(UNAVAILABLE, failing.tryClaim(ACCOUNT, DAY));
        assertTrue(Files.exists(marker(directory)));
        assertEquals(ALREADY_USED, store(directory).tryClaim(ACCOUNT, DAY));
    }

    @Test public void occupiedFileLockFailsClosed() throws Exception {
        File directory = temporary.newFolder("ledger");
        Path lockPath = directory.toPath().resolve(DailyClaimStore.LOCK_FILE);
        try (FileChannel channel = FileChannel.open(lockPath, StandardOpenOption.CREATE,
                StandardOpenOption.WRITE); FileLock ignored = channel.lock()) {
            assertEquals(UNAVAILABLE, store(directory).tryClaim(ACCOUNT, DAY));
            assertFalse(Files.exists(marker(directory)));
        }
    }
    @Test public void missingDirectoryFailsClosedAndIsNotCreated() {
        File missing = new File(temporary.getRoot(), "must-already-exist");
        assertFalse(missing.exists());
        assertEquals(UNAVAILABLE, store(missing).tryClaim(ACCOUNT, DAY));
        assertFalse(missing.exists());
    }

    @Test public void separateInstancesRaceHasOneWinner() throws Exception {
        File directory = temporary.newFolder("ledger");
        final DailyClaimStore left = store(directory);
        final DailyClaimStore right = store(directory);
        final CountDownLatch start = new CountDownLatch(1);
        ExecutorService pool = Executors.newFixedThreadPool(2);
        try {
            Future<DailyClaimStore.Result> a = pool.submit(() -> {
                start.await(); return left.tryClaim(ACCOUNT, DAY);
            });
            Future<DailyClaimStore.Result> b = pool.submit(() -> {
                start.await(); return right.tryClaim(ACCOUNT, DAY);
            });
            start.countDown();
            DailyClaimStore.Result first = a.get(10, TimeUnit.SECONDS);
            DailyClaimStore.Result second = b.get(10, TimeUnit.SECONDS);
            assertTrue((first == CLAIMED && (second == ALREADY_USED || second == UNAVAILABLE))
                    || (second == CLAIMED && (first == ALREADY_USED || first == UNAVAILABLE)));
            assertEquals(ALREADY_USED, store(directory).tryClaim(ACCOUNT, DAY));
        } finally {
            pool.shutdownNow();
        }
    }
 @Test public void thirtyTwoInstancesOnlyOneClaim() throws Exception {
 File dir=temporary.newFolder("race32");ExecutorService pool=Executors.newFixedThreadPool(32);CountDownLatch start=new CountDownLatch(1);List<Future<DailyClaimStore.Result>> fs=new ArrayList<>();
 try {for(int i=0;i<32;i++)fs.add(pool.submit(()->{start.await();return store(dir).tryClaim(ACCOUNT,DAY);}));start.countDown();int winners=0;
 for(Future<DailyClaimStore.Result> f:fs){DailyClaimStore.Result r=f.get(15,TimeUnit.SECONDS);if(r==CLAIMED)winners++;else assertTrue(r==ALREADY_USED||r==UNAVAILABLE);}
 assertEquals(1,winners);assertEquals(ALREADY_USED,store(dir).tryClaim(ACCOUNT,DAY));}finally{pool.shutdownNow();}
 }
 public static final class ProcessProbe {
 public static void main(String[] args) throws Exception {
  File dir=new File(args[0]);File gate=new File(args[1]);long deadline=System.nanoTime()+TimeUnit.SECONDS.toNanos(8);
  while(!gate.exists()){if(System.nanoTime()>deadline)throw new AssertionError("barrier timeout");Thread.sleep(5);}
  System.out.println(new DailyClaimStore(dir).tryClaim(ACCOUNT,DAY).name());
 }
 }
 private Process probe(File dir,File gate) throws Exception {return probe(dir,gate,System.getProperty("java.class.path"));}
 private Process probe(File dir,File gate,String inherited) throws Exception {
 java.util.LinkedHashSet<String> paths=new java.util.LinkedHashSet<>();if(inherited!=null&&!inherited.isEmpty())paths.add(inherited);
 for(Class<?> c:new Class<?>[]{ProcessProbe.class,DailyClaimStore.class}){java.security.CodeSource source=c.getProtectionDomain().getCodeSource();if(source==null)throw new AssertionError("missing probe code source");paths.add(new File(source.getLocation().toURI()).toString());}
 String cp=String.join(File.pathSeparator,paths);
  return new ProcessBuilder(new File(System.getProperty("java.home"),"bin/java").toString(),"-cp",cp,ProcessProbe.class.getName(),dir.toString(),gate.toString()).redirectErrorStream(true).start();
 }
 @Test public void separateJavaProcessesRaceAndRestartRemainSpent() throws Exception {
 File dir=temporary.newFolder("process-ledger");File gate=new File(temporary.getRoot(),"gate");Process a=probe(dir,gate),b=probe(dir,gate);
 try {assertTrue(gate.createNewFile());assertTrue(a.waitFor(15,TimeUnit.SECONDS));assertTrue(b.waitFor(15,TimeUnit.SECONDS));assertEquals(0,a.exitValue());assertEquals(0,b.exitValue());
 String left=readProbe(a),right=readProbe(b);assertEquals(1,(left.equals("CLAIMED")?1:0)+(right.equals("CLAIMED")?1:0));
 assertTrue(left.equals("CLAIMED")||left.equals("ALREADY_USED")||left.equals("UNAVAILABLE"));assertTrue(right.equals("CLAIMED")||right.equals("ALREADY_USED")||right.equals("UNAVAILABLE"));
 Process reopened=probe(dir,gate);try{assertTrue(reopened.waitFor(15,TimeUnit.SECONDS));assertEquals(0,reopened.exitValue());assertEquals("ALREADY_USED",readProbe(reopened));}finally{reopened.destroyForcibly();}
 }finally{a.destroyForcibly();b.destroyForcibly();}
 }
 @Test public void processProbeFindsClassesWithoutInheritedTestClasspath() throws Exception {
 File dir=temporary.newFolder("isolated-cp");File gate=temporary.newFile("isolated-gate");Process p=probe(dir,gate,"");
 try{assertTrue(p.waitFor(15,TimeUnit.SECONDS));assertEquals(0,p.exitValue());assertEquals("CLAIMED",readProbe(p));assertEquals(ALREADY_USED,store(dir).tryClaim(ACCOUNT,DAY));}finally{p.destroyForcibly();}
 }
 private String readProbe(Process p) throws Exception {java.io.ByteArrayOutputStream out=new java.io.ByteArrayOutputStream();byte[] buf=new byte[512];int n;while((n=p.getInputStream().read(buf))!=-1)out.write(buf,0,n);return new String(out.toByteArray(),StandardCharsets.UTF_8).trim();}
}
