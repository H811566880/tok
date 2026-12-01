package io.github.meiyongai.toki.hook.streak;

import android.app.Activity;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.os.Looper;
import android.os.SystemClock;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.widget.FrameLayout;
import java.io.File;
import java.io.FileOutputStream;
import java.time.Duration;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.Shadows;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;
import org.robolectric.annotation.LooperMode;
import org.robolectric.RobolectricTestRunner;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk={28,35}, qualifiers="w360dp-h640dp-mdpi")
@LooperMode(LooperMode.Mode.PAUSED)
public final class StreakFloatingButtonTest {
    private ActivityController<Activity> controller;
    private FrameLayout root;
    private StreakFloatingButton button;
    private int intents;
    private long down;
    private static final String WINDOW_VISIBLE = "robolectric.areWindowsMarkedVisible";
    private String previousWindowVisibility;
    private final MemoryStore store=new MemoryStore();
    private static final class MemoryStore implements StreakFloatingButton.PositionStore {
        StreakFloatingButton.Position position;
        int saves;
        public StreakFloatingButton.Position load() { return position; }
        public void save(StreakFloatingButton.Position p) { position=p; saves++; }
    }
    @Before public void setup() {
        // Same official window-delivery seam used by the Story window tests.
        previousWindowVisibility=System.getProperty(WINDOW_VISIBLE);
        System.setProperty(WINDOW_VISIBLE,"true");
        controller=Robolectric.buildActivity(Activity.class).setup().visible();
        root=new ObservingRoot(controller.get());
        controller.get().setContentView(root,new android.view.ViewGroup.LayoutParams(360,640));
        button=StreakFloatingButton.attach(root,store,(p,a)->intents++);
        button.setContext(1,1,true);
        Shadows.shadowOf(Looper.getMainLooper()).idle();
        layout(360,640);
        assertTrue(button.isAttachedToWindow());
        assertTrue(button.isShown());
        assertEquals(View.VISIBLE,button.getWindowVisibility());
    }
    @After public void teardown() {
        try {
            if (button!=null) button.detach();
        } finally {
            try {
                if (controller!=null) controller.pause().stop().destroy();
            } finally {
                if (previousWindowVisibility==null) System.clearProperty(WINDOW_VISIBLE);
                else System.setProperty(WINDOW_VISIBLE,previousWindowVisibility);
            }
        }
    }
    private void layout(int width,int height) {
        root.measure(View.MeasureSpec.makeMeasureSpec(width,View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(height,View.MeasureSpec.EXACTLY));
        root.layout(0,0,width,height);
    }
    private void event(int action,float x,float y) {
        MotionEvent e=MotionEvent.obtain(down,SystemClock.uptimeMillis(),action,x,y,0);
        root.dispatchTouchEvent(e); e.recycle();
    }
    private void begin() {
        down=SystemClock.uptimeMillis();
        event(MotionEvent.ACTION_DOWN,button.getX()+24,button.getY()+24);
    }
    private void end() { event(MotionEvent.ACTION_UP,button.getX()+24,button.getY()+24); }
    private void hold() {
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(
                Duration.ofMillis(ViewConfiguration.getLongPressTimeout()+1));
    }
    @Test public void shortTapEmitsExactlyOneIntent() {
        begin(); end(); assertEquals(1,intents); assertEquals(0,store.saves);
        assertFalse(button.performClick()); assertEquals(1,intents);
    }
    @Test public void longPressReleaseNeverClicks() {
        begin(); hold(); end(); assertEquals(0,intents); assertEquals(1,store.saves);
    }
    @Test public void releaseFirstObservingLongPressOnlySnaps() {
        begin();
        MotionEvent up=MotionEvent.obtain(down,down+ViewConfiguration.getLongPressTimeout(),
                MotionEvent.ACTION_UP,button.getX()+24,button.getY()+24,0);
        root.dispatchTouchEvent(up); up.recycle();
        assertEquals(0,intents); assertEquals(1,store.saves);
    }
    @Test public void dragSavesOnlyAtSnapAndRestoresPosition() {
        begin(); hold();
        event(MotionEvent.ACTION_MOVE,30,610);
        assertEquals(0,store.saves);
        event(MotionEvent.ACTION_UP,30,610);
        assertEquals(0,intents); assertEquals(1,store.saves);
        assertEquals(0,store.position.x,0); assertEquals(8,button.getX(),.01);
        float y=button.getY(); button.detach();
        button=StreakFloatingButton.attach(root,store,(p,a)->intents++);
        button.setContext(2,1,true); layout(360,640);
        assertEquals(8,button.getX(),.01); assertEquals(y,button.getY(),.01);
    }
    @Test public void actionCancelNeverClicksOrPersists() {
        begin(); event(MotionEvent.ACTION_CANCEL,button.getX()+24,button.getY()+24);
        end(); hold(); assertEquals(0,intents); assertEquals(0,store.saves);
        begin(); end(); assertEquals(1,intents);
    }
    @Test public void secondPointerCancelsUntilNewDown() {
        begin();
        MotionEvent.PointerProperties p0=new MotionEvent.PointerProperties(); p0.id=0;
        MotionEvent.PointerProperties p1=new MotionEvent.PointerProperties(); p1.id=9;
        MotionEvent.PointerCoords c0=new MotionEvent.PointerCoords();
        c0.x=button.getX()+24; c0.y=button.getY()+24;
        MotionEvent.PointerCoords c1=new MotionEvent.PointerCoords(); c1.x=40;c1.y=50;
        MotionEvent e=MotionEvent.obtain(down,SystemClock.uptimeMillis(),
                MotionEvent.ACTION_POINTER_DOWN | (1<<MotionEvent.ACTION_POINTER_INDEX_SHIFT),2,
                new MotionEvent.PointerProperties[]{p0,p1},
                new MotionEvent.PointerCoords[]{c0,c1},0,0,1,1,0,0,0,0);
        root.dispatchTouchEvent(e); e.recycle(); end(); hold();
        assertEquals(0,intents); assertEquals(0,store.saves);
        begin(); end(); assertEquals(1,intents);
    }
    @Test public void usedIsSilentAndShowsUsedDescription() {
        button.setUsed(true); begin(); hold(); end();
        assertEquals(0,intents); assertEquals(0,store.saves);
        assertEquals("Used today",button.getContentDescription().toString());
        button.setUsed(false); begin(); end(); assertEquals(1,intents);
    }
    @Test public void pageSwitchDuringPressCancelsOldIntent() {
        begin(); button.setContext(2,1,true); end();
        assertEquals(0,intents); begin(); end(); assertEquals(1,intents);
        begin(); button.setContext(2,2,true); end(); assertEquals(1,intents);
    }
    @Test public void inactiveAndStaleContextsFailClosed() {
        button.setContext(2,2,false); begin(); end(); assertEquals(0,intents);
        button.setContext(1,1,true); begin(); end(); assertEquals(0,intents);
    }
    @Test public void duplicateAttachPreservesOtherChildrenAndLayout() {
        View sibling=new View(controller.get());
        FrameLayout.LayoutParams lp=new FrameLayout.LayoutParams(30,40);
        root.addView(sibling,0,lp); int count=root.getChildCount();
        assertSame(button,StreakFloatingButton.attach(root,store,(p,a)->fail("duplicate")));
        assertEquals(count,root.getChildCount()); assertSame(lp,sibling.getLayoutParams());
        assertSame(sibling,root.getChildAt(0));
    }
    @Test public void rootOutsideButtonStillReceivesTouches() {
        int[] taps={0}; root.setOnClickListener(v->taps[0]++);
        down=SystemClock.uptimeMillis(); event(MotionEvent.ACTION_DOWN,20,20);
        event(MotionEvent.ACTION_UP,20,20);
        Shadows.shadowOf(Looper.getMainLooper()).idle();
        assertEquals(1,taps[0]); assertEquals(0,intents);
    }
    @Test public void resizeRotationAndPaddingKeepButtonInsideRoot() {
        begin(); hold(); event(MotionEvent.ACTION_MOVE,900,900);
        event(MotionEvent.ACTION_UP,900,900); int saves=store.saves;
        root.setPadding(11,13,17,19); layout(640,360); layout(180,240);
        assertTrue(button.getX()>=11); assertTrue(button.getY()>=13);
        assertTrue(button.getX()+button.getWidth()<=163);
        assertTrue(button.getY()+button.getHeight()<=221);
        assertEquals(saves,store.saves);
    }
    @Test public void unattachedRootCannotEmitIntent() {
        FrameLayout isolated=new FrameLayout(controller.get());
        StreakFloatingButton detached=StreakFloatingButton.attach(isolated,store,(p,a)->intents++);
        detached.setContext(1,1,true);
        isolated.measure(View.MeasureSpec.makeMeasureSpec(360,View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(640,View.MeasureSpec.EXACTLY));
        isolated.layout(0,0,360,640);
        assertFalse(detached.isAttachedToWindow());
        detached.performClick(); detached.detach(); assertEquals(0,intents);
    }
    @Test public void detachClearsPendingLongPressAndCallback() {
        begin(); button.detach(); hold();
        assertNull(button.getParent());
        MotionEvent e=MotionEvent.obtain(down,SystemClock.uptimeMillis(),MotionEvent.ACTION_UP,24,24,0);
        button.dispatchTouchEvent(e); e.recycle();
        assertEquals(0,intents); assertEquals(0,store.saves);
    }
    @Test public void hiddenWindowWithAttachedShownButtonCannotEmitIntent() {
        ActivityController<Activity> hiddenController=Robolectric.buildActivity(Activity.class);
        StreakFloatingButton hiddenButton=null;
        MemoryStore hiddenStore=new MemoryStore();
        int[] hiddenIntents={0};
        String previous=System.getProperty(WINDOW_VISIBLE);
        try {
            System.setProperty(WINDOW_VISIBLE,"false");
            Activity hiddenActivity=hiddenController.setup().visible().get();
            FrameLayout hiddenRoot=new FrameLayout(hiddenActivity);
            hiddenActivity.setContentView(hiddenRoot);
            hiddenButton=StreakFloatingButton.attach(hiddenRoot,hiddenStore,
                    (p,a)->hiddenIntents[0]++);
            hiddenButton.setContext(1,1,true);
            hiddenRoot.measure(View.MeasureSpec.makeMeasureSpec(360,View.MeasureSpec.EXACTLY),
                    View.MeasureSpec.makeMeasureSpec(640,View.MeasureSpec.EXACTLY));
            hiddenRoot.layout(0,0,360,640);
            assertTrue(hiddenButton.isAttachedToWindow());
            assertTrue(hiddenButton.isShown());
            assertEquals(View.GONE,hiddenButton.getWindowVisibility());
            long time=SystemClock.uptimeMillis();
            float x=hiddenButton.getX()+24,y=hiddenButton.getY()+24;
            for (int action:new int[]{MotionEvent.ACTION_DOWN,MotionEvent.ACTION_UP}) {
                MotionEvent event=MotionEvent.obtain(time,time,action,x,y,0);
                try { assertTrue(hiddenRoot.dispatchTouchEvent(event)); }
                finally { event.recycle(); }
            }
            assertFalse(hiddenButton.performClick());
            assertEquals(0,hiddenIntents[0]);
            assertEquals(0,hiddenStore.saves);
        } finally {
            try {
                if (hiddenButton!=null) hiddenButton.detach();
                hiddenController.pause().stop().destroy();
            } finally {
                if (previous==null) System.clearProperty(WINDOW_VISIBLE);
                else System.setProperty(WINDOW_VISIBLE,previous);
            }
        }
    }
    @Test public void ancestorInvisibleRoundTripCancelsPendingTap() {
        begin();
        assertTrue(button.isPressed());
        root.setVisibility(View.INVISIBLE);
        assertFalse(button.isShown());
        root.setVisibility(View.VISIBLE);
        assertTrue(button.isShown());
        end();
        assertEquals(0,intents); assertEquals(0,store.saves);
        begin(); end(); assertEquals(1,intents); assertEquals(0,store.saves);
    }
    @Test public void ancestorHiddenDuringDragCannotPersistOldPosition() {
        begin(); hold(); event(MotionEvent.ACTION_MOVE,30,610);
        assertEquals(0,store.saves);
        root.setVisibility(View.INVISIBLE);
        assertFalse(button.isShown());
        root.setVisibility(View.VISIBLE);
        end(); hold();
        assertEquals(0,intents); assertEquals(0,store.saves);
        begin(); end(); assertEquals(1,intents); assertEquals(0,store.saves);
    }
    @Test public void ownVisibilityRoundTripCancelsPendingTap() {
        begin();
        button.setVisibility(View.INVISIBLE);
        assertFalse(button.isShown());
        button.setVisibility(View.VISIBLE);
        end();
        assertEquals(0,intents); assertEquals(0,store.saves);
        begin(); end(); assertEquals(1,intents); assertEquals(0,store.saves);
    }
    @Test public void windowVisibilityNotificationCancelsPendingTap() {
        begin();
        // Deliver the platform window-lifecycle notification through the tree.
        // This verifies cancellation, not WindowManager visibility integration.
        root.dispatchWindowVisibilityChanged(View.INVISIBLE);
        root.dispatchWindowVisibilityChanged(View.VISIBLE);
        end();
        assertEquals(0,intents); assertEquals(0,store.saves);
        begin(); end(); assertEquals(1,intents); assertEquals(0,store.saves);
    }
    @Test public void pendingInputCancellationCancelsPendingTap() {
        begin();
        button.cancelPendingInputEvents();
        end(); hold();
        assertEquals(0,intents); assertEquals(0,store.saves);
        begin(); end(); assertEquals(1,intents); assertEquals(0,store.saves);
    }
    @Test public void pendingInputCancellationDuringDragCannotPersist() {
        begin(); hold(); event(MotionEvent.ACTION_MOVE,30,610);
        button.cancelPendingInputEvents();
        end(); hold();
        assertEquals(0,intents); assertEquals(0,store.saves);
        begin(); end(); assertEquals(1,intents); assertEquals(0,store.saves);
    }
    @Test public void timerBeforeQueuedShortUpStillClicks() {
        begin(); float x=button.getX()+24,y=button.getY()+24;
        hold(); assertTrue(((ObservingRoot)root).dragClaims>0);
        sample(MotionEvent.ACTION_UP,down+ViewConfiguration.getLongPressTimeout()-1,x,y);
        assertEquals(1,intents); assertEquals(0,store.saves);
    }
    @Test public void timerBeforeQueuedMonotonicMovesAndShortUpStillClicks() {
        begin(); float x=button.getX()+24,y=button.getY()+24;
        hold(); long deadline=down+ViewConfiguration.getLongPressTimeout();
        assertTrue(((ObservingRoot)root).dragClaims>0);
        sample(MotionEvent.ACTION_MOVE,deadline-3,x+1,y);
        sample(MotionEvent.ACTION_MOVE,deadline-2,x+2,y);
        sample(MotionEvent.ACTION_UP,deadline-1,x+2,y);
        assertEquals(1,intents); assertEquals(0,store.saves);
    }
    @Test public void timerCannotConvertQueuedEarlySlopBreachIntoDrag() {
        begin(); float x=button.getX()+24,y=button.getY()+24;
        hold(); assertTrue(((ObservingRoot)root).dragClaims>0);
        sample(MotionEvent.ACTION_MOVE,down+ViewConfiguration.getLongPressTimeout()-1,
                x+ViewConfiguration.get(controller.get()).getScaledTouchSlop()+1,y);
        end(); hold(); assertEquals(0,intents); assertEquals(0,store.saves);
        begin(); end(); assertEquals(1,intents); assertEquals(0,store.saves);
    }
    @Test public void timerAllowsQueuedDeadlineMoveAndSnap() {
        begin(); hold(); assertTrue(((ObservingRoot)root).dragClaims>0);
        long deadline=down+ViewConfiguration.getLongPressTimeout();
        sample(MotionEvent.ACTION_MOVE,deadline,30,610);
        sample(MotionEvent.ACTION_UP,deadline+1,30,610);
        assertEquals(0,intents); assertEquals(1,store.saves);
        assertEquals(0,store.position.x,0); assertEquals(8,button.getX(),.01);
    }
    @Test public void timerBeforeQueuedExactDeadlineUpOnlySnaps() {
        begin(); float x=button.getX()+24,y=button.getY()+24; hold();
        sample(MotionEvent.ACTION_UP,down+ViewConfiguration.getLongPressTimeout(),x,y);
        assertEquals(0,intents); assertEquals(1,store.saves);
    }
    @Test public void batchedEarlySlopBreachCannotHideBehindLateMove() {
        begin(); float x=button.getX()+24,y=button.getY()+24; hold();
        long deadline=down+ViewConfiguration.getLongPressTimeout();
        MotionEvent e=MotionEvent.obtain(down,deadline-1,MotionEvent.ACTION_MOVE,
                x+ViewConfiguration.get(controller.get()).getScaledTouchSlop()+1,y,0);
        e.addBatch(deadline,x,y,1,1,0);
        assertEquals(1,e.getHistorySize());
        try { assertTrue(root.dispatchTouchEvent(e)); } finally { e.recycle(); }
        end(); assertEquals(0,intents); assertEquals(0,store.saves);
        begin(); end(); assertEquals(1,intents);
    }
    @Test public void rawBackwardsSampleStillCancelsWithoutClamping() {
        begin(); float x=button.getX()+24,y=button.getY()+24;
        sample(MotionEvent.ACTION_MOVE,down+100,x,y);
        sample(MotionEvent.ACTION_UP,down+99,x,y);
        assertEquals(0,intents); assertEquals(0,store.saves);
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(101));
        begin(); end(); assertEquals(1,intents);
    }
    @Test public void contextAbaRejectsWholeQueuedOldGroupThenAcceptsNewGroup() {
        down=SystemClock.uptimeMillis(); long old=down;
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(5));
        button.setContext(2,1,true); button.setContext(3,1,true); // A-B-A, fresh generations.
        float x=button.getX()+24,y=button.getY()+24;
        sample(MotionEvent.ACTION_DOWN,old,x,y); sample(MotionEvent.ACTION_UP,old+1,x,y);
        assertEquals(0,intents); assertEquals(0,store.saves);
        begin(); end(); assertEquals(1,intents); assertEquals(0,store.saves);
    }
    @Test public void layoutFenceRejectsWholeQueuedOldGroupThenAcceptsNewGroup() {
        down=SystemClock.uptimeMillis(); long old=down;
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(5));
        layout(361,640);
        float x=button.getX()+24,y=button.getY()+24;
        sample(MotionEvent.ACTION_DOWN,old,x,y); sample(MotionEvent.ACTION_UP,old+1,x,y);
        assertEquals(0,intents); assertEquals(0,store.saves);
        begin(); end(); assertEquals(1,intents); assertEquals(0,store.saves);
    }
    @Test public void rootPreSplitObserverCancelsTapButSiblingGetsSecondPointer() {
        splitSiblingCancels(false);
    }
    @Test public void rootPreSplitObserverCancelsDragButSiblingGetsSecondPointer() {
        splitSiblingCancels(true);
    }
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    @Test public void realDrawWritesReadyAndUsedPng() throws Exception {
        assertEquals(48,button.getWidth()); assertEquals(48,button.getHeight());
        File directory=new File("build/reports/tests/streak-button");
        assertTrue(directory.isDirectory() || directory.mkdirs());
        drawPng(new File(directory,"ready.png"));
        button.setUsed(true); drawPng(new File(directory,"used.png"));
    }
    // Test-only host seam: the real host is NOT hooked by this component.
    private static final class ObservingRoot extends FrameLayout {
        StreakFloatingButton observer;
        int dragClaims, observedMulti;
        final StringBuilder trace=new StringBuilder();
        ObservingRoot(android.content.Context context) { super(context); }
        @Override public boolean dispatchTouchEvent(MotionEvent event) {
            if (observer!=null) {
                if (event.getPointerCount()>1) observedMulti++;
                observer.observeRootTouchEvent(event);
            }
            boolean result=super.dispatchTouchEvent(event); // Keep genuine platform splitting.
            trace.append(event.getActionMasked()).append('@').append(event.getEventTime())
                    .append(':').append(event.getX()).append(',').append(event.getY())
                    .append(" result=").append(result).append(" root=").append(getWidth()).append('x').append(getHeight())
                    .append(" button=").append(observer==null?"none":observer.getX()+","+observer.getY())
                    .append(" state=").append(debugState(observer)).append(';');
            return result;
        }
        @Override public void requestDisallowInterceptTouchEvent(boolean disallow) {
            if (disallow) dragClaims++;
            super.requestDisallowInterceptTouchEvent(disallow);
        }
    }
    private static String debugState(StreakFloatingButton b) {
        if (b==null) return "none";
        try {
            StringBuilder out=new StringBuilder();
            for(String name:new String[]{"notBeforeUptime","rootMultiTouch","tracking","pointer","active","used"}) {
                java.lang.reflect.Field f=StreakFloatingButton.class.getDeclaredField(name);
                f.setAccessible(true); out.append(name).append('=').append(f.get(b)).append(',');
            }
            java.lang.reflect.Field f=StreakFloatingButton.class.getDeclaredField("gesture");
            f.setAccessible(true); Object g=f.get(b);
            for(String name:new String[]{"state","lastTime","downTime","pointer","enabled"}) {
                f=g.getClass().getDeclaredField(name);f.setAccessible(true);
                out.append(name).append('=').append(f.get(g)).append(',');
            }
            return out.toString();
        } catch(ReflectiveOperationException ex) { throw new AssertionError(ex); }
    }
    private static final class TouchSibling extends View {
        int downs, ups, cancels, firstPointer=-1;
        TouchSibling(android.content.Context context) { super(context); }
        @Override public boolean onTouchEvent(MotionEvent event) {
            if (event.getActionMasked()==MotionEvent.ACTION_DOWN) {
                downs++; firstPointer=event.getPointerId(0);
                assertEquals(1,event.getPointerCount());
            }
            if (event.getActionMasked()==MotionEvent.ACTION_UP) ups++;
            if (event.getActionMasked()==MotionEvent.ACTION_CANCEL) cancels++;
            return super.onTouchEvent(event);
        }
    }
    private void sample(int action,long time,float x,float y) {
        MotionEvent e=MotionEvent.obtain(down,time,action,x,y,0);
        try { assertTrue(root.dispatchTouchEvent(e)); } finally { e.recycle(); }
    }
    private void pointerSample(int action,float x,float y) {
        MotionEvent.PointerProperties p0=new MotionEvent.PointerProperties(); p0.id=0;
        MotionEvent.PointerProperties p1=new MotionEvent.PointerProperties(); p1.id=9;
        MotionEvent.PointerCoords c0=new MotionEvent.PointerCoords(); c0.x=x; c0.y=y;
        MotionEvent.PointerCoords c1=new MotionEvent.PointerCoords(); c1.x=40; c1.y=50;
        MotionEvent e=MotionEvent.obtain(down,SystemClock.uptimeMillis(),
                action | (1<<MotionEvent.ACTION_POINTER_INDEX_SHIFT),2,
                new MotionEvent.PointerProperties[]{p0,p1},
                new MotionEvent.PointerCoords[]{c0,c1},0,0,1,1,0,0,0,0);
        try { assertTrue(root.dispatchTouchEvent(e)); } finally { e.recycle(); }
    }
    private void splitSiblingCancels(boolean drag) {
        ObservingRoot observed=(ObservingRoot)root; observed.observer=button;
        assertTrue(root.isMotionEventSplittingEnabled());
        int[] taps={0};
        TouchSibling sibling=new TouchSibling(controller.get());
        sibling.setOnClickListener(v->taps[0]++);
        root.addView(sibling,0,new FrameLayout.LayoutParams(120,120));
        layout(360,640);
        begin();
        if (drag) { hold(); event(MotionEvent.ACTION_MOVE,30,610); }
        float x=button.getX()+24,y=button.getY()+24;
        pointerSample(MotionEvent.ACTION_POINTER_DOWN,x,y);
        assertEquals(1,sibling.downs); assertEquals(9,sibling.firstPointer);
        pointerSample(MotionEvent.ACTION_POINTER_UP,x,y);
        event(MotionEvent.ACTION_UP,x,y);
        Shadows.shadowOf(Looper.getMainLooper()).idle();
        assertEquals(1,sibling.ups); assertEquals(0,sibling.cancels);
        assertEquals(1,taps[0]); assertTrue(observed.observedMulti>=2);
        assertTrue(root.isMotionEventSplittingEnabled());
        assertEquals(0,intents); assertEquals(0,store.saves);
        begin(); end();
        assertEquals("fresh gesture root="+root.getWidth()+"x"+root.getHeight()
                +" button="+button.getX()+","+button.getY()+" size="+button.getWidth()+"x"+button.getHeight()
                +" attached="+button.isAttachedToWindow()+" shown="+button.isShown()
                +" window="+button.getWindowVisibility()+" used="+button.isUsed()
                +" events="+observed.trace,1,intents);
        assertEquals(0,store.saves);
        down=SystemClock.uptimeMillis();
        event(MotionEvent.ACTION_DOWN,40,50); event(MotionEvent.ACTION_UP,40,50);
        Shadows.shadowOf(Looper.getMainLooper()).idle();
        assertEquals(2,taps[0]); assertEquals(2,sibling.downs); assertEquals(2,sibling.ups);
        assertEquals(1,intents); assertEquals(0,store.saves);
    }
    private void drawPng(File file) throws Exception {
        Bitmap bitmap=Bitmap.createBitmap(button.getWidth(),button.getHeight(),Bitmap.Config.ARGB_8888);
        button.draw(new Canvas(bitmap));
        try (FileOutputStream out=new FileOutputStream(file)) {
            assertTrue(bitmap.compress(Bitmap.CompressFormat.PNG,100,out));
        } finally { bitmap.recycle(); }
        assertTrue(file.length()>0);
    }
}
