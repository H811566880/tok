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
import org.robolectric.annotation.Implementation;
import org.robolectric.annotation.Implements;
import org.robolectric.annotation.RealObject;
import org.robolectric.shadows.ShadowMotionEvent;
import org.robolectric.util.ReflectionHelpers;
import org.robolectric.util.ReflectionHelpers.ClassParameter;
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
        button.setUsed(true); begin(); end();
        assertEquals(0,intents); assertEquals(0,store.saves);
        assertFalse(button.performClick());
        assertEquals("Used today",button.getContentDescription().toString());
        button.setUsed(false); begin(); end(); assertEquals(1,intents);
    }
    @Test public void grayDragSavesAndRestoresWithoutShortcutIntent88508() {
        button.setContext(2,2,false);
        begin(); hold(); event(MotionEvent.ACTION_MOVE,30,610);
        assertEquals(0,store.saves); event(MotionEvent.ACTION_UP,30,610);
        assertEquals(0,intents); assertEquals(1,store.saves); assertFalse(button.isUsed());
        assertEquals(0,store.position.x,0); assertEquals(8,button.getX(),.01);
        float y=button.getY(); button.detach();
        button=StreakFloatingButton.attach(root,store,(p,a)->intents++);
        button.setContext(3,2,false); layout(360,640);
        assertEquals(8,button.getX(),.01); assertEquals(y,button.getY(),.01);
        begin(); end(); assertFalse(button.performClick()); assertEquals(0,intents);
        assertEquals(1,store.saves);
    }
    @Test public void usedDragSavesAndRestoresWithoutShortcutIntent88508() {
        button.setUsed(true);
        begin(); hold(); event(MotionEvent.ACTION_MOVE,30,610);
        assertEquals(0,store.saves); event(MotionEvent.ACTION_UP,30,610);
        assertEquals(0,intents); assertEquals(1,store.saves); assertTrue(button.isUsed());
        assertEquals(0,store.position.x,0); float y=button.getY(); button.detach();
        button=StreakFloatingButton.attach(root,store,(p,a)->intents++);
        button.setUsed(true); button.setContext(2,1,false); layout(360,640);
        assertEquals(8,button.getX(),.01); assertEquals(y,button.getY(),.01);
        begin(); end(); assertFalse(button.performClick()); assertEquals(0,intents);
        assertEquals(1,store.saves); assertEquals("Used today",button.getContentDescription().toString());
    }
    @Test public void grayAndUsedTapsNeverAuthorizeIntentOrPersistence88508() {
        button.setContext(2,2,false); begin(); end();
        assertFalse(button.performClick()); assertEquals(0,intents); assertEquals(0,store.saves);
        button.setContext(3,2,true); button.setUsed(true); begin(); end();
        assertFalse(button.performClick()); assertEquals(0,intents); assertEquals(0,store.saves);
        button.setUsed(false); begin(); end(); assertEquals(1,intents); assertEquals(0,store.saves);
    }
    @Test public void readinessAndUsedTransitionsCancelInFlightDrag88508() {
        begin(); hold(); event(MotionEvent.ACTION_MOVE,30,610);
        button.setContext(2,1,false); end(); assertEquals(0,intents); assertEquals(0,store.saves);
        begin(); hold(); event(MotionEvent.ACTION_MOVE,30,610);
        button.setUsed(true); end(); assertEquals(0,intents); assertEquals(0,store.saves);
        begin(); hold(); event(MotionEvent.ACTION_MOVE,30,610); event(MotionEvent.ACTION_UP,30,610);
        assertEquals(1,store.saves); assertEquals(0,intents);
    }
    @Test public void grayAndUsedVisibilityAndPendingInputFencesStillCancelDrag88508() {
        for (boolean used:new boolean[]{false,true}) {
            button.setUsed(used); button.setContext(used?3:2,2,false);
            begin(); hold(); event(MotionEvent.ACTION_MOVE,30,610);
            root.setVisibility(View.INVISIBLE); root.setVisibility(View.VISIBLE); end();
            begin(); hold(); event(MotionEvent.ACTION_MOVE,30,610);
            root.dispatchWindowVisibilityChanged(View.INVISIBLE);
            root.dispatchWindowVisibilityChanged(View.VISIBLE); end();
            begin(); hold(); event(MotionEvent.ACTION_MOVE,30,610);
            button.cancelPendingInputEvents(); end();
            assertEquals(0,intents); assertEquals(0,store.saves);
        }
    }
    @Test public void grayAndUsedDetachedChildrenCannotMoveOrSave88508() {
        for (boolean used:new boolean[]{false,true}) {
            button.setUsed(used); button.setContext(2,2,false);
            begin(); hold(); event(MotionEvent.ACTION_MOVE,30,610);
            button.detach(); float x=button.getX(),y=button.getY();
            button.setContext(3,2,false);
            long now=SystemClock.uptimeMillis();
            for (int action:new int[]{MotionEvent.ACTION_DOWN,MotionEvent.ACTION_MOVE,MotionEvent.ACTION_UP}) {
                MotionEvent e=MotionEvent.obtain(now,now+ViewConfiguration.getLongPressTimeout()+1,
                        action,24,24,0);
                try { button.dispatchTouchEvent(e); } finally { e.recycle(); }
            }
            hold(); assertEquals(x,button.getX(),0); assertEquals(y,button.getY(),0);
            assertEquals(0,store.saves); assertEquals(0,intents); assertFalse(button.performClick());
            button=StreakFloatingButton.attach(root,store,(p,a)->intents++); layout(360,640);
        }
    }
    @Test public void grayAndUsedQueuedOldContextGroupsCannotDragOrSave88508() {
        for (boolean used:new boolean[]{false,true}) {
            button.setUsed(used); button.setContext(used?5:2,used?3:2,false);
            down=SystemClock.uptimeMillis(); long old=down;
            Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(ViewConfiguration.getLongPressTimeout()+5));
            button.setContext(used?6:3,used?3:2,false);
            float x=button.getX()+24,y=button.getY()+24;
            sample(MotionEvent.ACTION_DOWN,old,x,y);
            sample(MotionEvent.ACTION_MOVE,old+ViewConfiguration.getLongPressTimeout(),30,610);
            sample(MotionEvent.ACTION_UP,old+ViewConfiguration.getLongPressTimeout()+1,30,610);
            assertEquals(0,intents); assertEquals(0,store.saves);
        }
        begin(); hold(); event(MotionEvent.ACTION_MOVE,30,610); event(MotionEvent.ACTION_UP,30,610);
        assertEquals(0,intents); assertEquals(1,store.saves);
    }
    @Test public void regressedContextCannotDragOrSaveEvenWhileGray88508() {
        button.setContext(3,3,false); button.setContext(2,2,false);
        begin(); hold(); event(MotionEvent.ACTION_MOVE,30,610); event(MotionEvent.ACTION_UP,30,610);
        assertEquals(0,intents); assertEquals(0,store.saves);
        button.setContext(4,3,false); begin(); hold(); event(MotionEvent.ACTION_MOVE,30,610);
        event(MotionEvent.ACTION_UP,30,610); assertEquals(0,intents); assertEquals(1,store.saves);
    }
    @Config(shadows=MillisecondSplitMotionEvent.class)
    @Test public void grayAndUsedSplitRootMultitouchCancelsDragWithoutStealingSibling88508() {
        button.setContext(2,2,false); splitSiblingCancels(true,0);
    }
    @Config(shadows=MillisecondSplitMotionEvent.class)
    @Test public void usedSplitRootMultitouchCancelsDragWithoutStealingSibling88508() {
        button.setUsed(true); splitSiblingCancels(true,0);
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
    @Config(shadows=MillisecondSplitMotionEvent.class)
    @Test public void rootPreSplitObserverCancelsTapButSiblingGetsSecondPointer() {
        splitSiblingCancels(false);
    }
    @Config(shadows=MillisecondSplitMotionEvent.class)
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
    /** Robolectric 4.17/API35 only: ShadowMotionEvent.split delegates to
     * NativeInput.nativeSplit, which feeds nanoseconds to millisecond obtain.
     * Preserve the AOSP sample-copy contract for this millisecond fixture;
     * never rewrite production time, skip dispatch, or change root splitting.
     * SDK28 retains its original framework split implementation.
     */
    @Implements(MotionEvent.class)
    public static class MillisecondSplitMotionEvent extends ShadowMotionEvent {
        @RealObject private MotionEvent sourceEvent;
        static int splitCalls;
        @Implementation(minSdk=35, maxSdk=35, methodName="split")
        protected MotionEvent splitWithRawSampleTimes(int idBits) {
            splitCalls++;
            int available=0;
            for (int i=0;i<sourceEvent.getPointerCount();i++)
                available |= 1 << sourceEvent.getPointerId(i);
            if (idBits==0 || (available & idBits)!=idBits)
                throw new IllegalArgumentException("idBits must be a non-empty subset");
            int count=Integer.bitCount(idBits), action=sourceEvent.getAction();
            int masked=sourceEvent.getActionMasked(), changed=-1, next=0;
            int[] indices=new int[count];
            MotionEvent.PointerProperties[] properties=new MotionEvent.PointerProperties[count];
            MotionEvent.PointerCoords[] coords=new MotionEvent.PointerCoords[count];
            for (int i=0;i<sourceEvent.getPointerCount();i++) {
                if ((idBits & (1 << sourceEvent.getPointerId(i)))==0) continue;
                if (i==sourceEvent.getActionIndex()) changed=next;
                indices[next]=i;
                properties[next]=new MotionEvent.PointerProperties();
                sourceEvent.getPointerProperties(i,properties[next]);
                coords[next++]=new MotionEvent.PointerCoords();
            }
            if (masked==MotionEvent.ACTION_POINTER_DOWN || masked==MotionEvent.ACTION_POINTER_UP) {
                if (changed<0) action=MotionEvent.ACTION_MOVE;
                else if (count>1) action=masked | (changed << MotionEvent.ACTION_POINTER_INDEX_SHIFT);
                else action=masked==MotionEvent.ACTION_POINTER_DOWN ? MotionEvent.ACTION_DOWN
                        : (sourceEvent.getFlags() & MotionEvent.FLAG_CANCELED)!=0
                                ? MotionEvent.ACTION_CANCEL : MotionEvent.ACTION_UP;
            }
            MotionEvent result=null;
            int history=sourceEvent.getHistorySize();
            for (int h=0;h<=history;h++) {
                for (int i=0;i<count;i++) {
                    if (h<history) sourceEvent.getHistoricalPointerCoords(indices[i],h,coords[i]);
                    else sourceEvent.getPointerCoords(indices[i],coords[i]);
                }
                long time=h<history ? sourceEvent.getHistoricalEventTime(h) : sourceEvent.getEventTime();
                if (result==null) {
                    result=MotionEvent.obtain(sourceEvent.getDownTime(),time,action,count,properties,
                            coords,sourceEvent.getMetaState(),sourceEvent.getButtonState(),
                            sourceEvent.getXPrecision(),sourceEvent.getYPrecision(),sourceEvent.getDeviceId(),
                            sourceEvent.getEdgeFlags(),sourceEvent.getSource(),sourceEvent.getFlags());
                } else result.addBatch(time,coords,sourceEvent.getMetaState());
            }
            return result;
        }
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
    private MotionEvent splitForContract(MotionEvent event,int idBits) {
        return ReflectionHelpers.callInstanceMethod(event,"split",ClassParameter.from(int.class,idBits));
    }
    private void assertSplitSampleContract() {
        MotionEvent.PointerProperties[] pp={new MotionEvent.PointerProperties(),new MotionEvent.PointerProperties()};
        pp[0].id=0; pp[1].id=9;
        pp[0].toolType=MotionEvent.TOOL_TYPE_FINGER; pp[1].toolType=MotionEvent.TOOL_TYPE_STYLUS;
        MotionEvent.PointerCoords[] pc={new MotionEvent.PointerCoords(),new MotionEvent.PointerCoords()};
        pc[0].x=13; pc[0].y=17; pc[0].pressure=.4f;
        pc[1].x=41; pc[1].y=53; pc[1].pressure=.7f;
        for (int action:new int[]{MotionEvent.ACTION_POINTER_DOWN,MotionEvent.ACTION_POINTER_UP,MotionEvent.ACTION_MOVE}) {
            int encoded=action==MotionEvent.ACTION_MOVE ? action : action | (1<<MotionEvent.ACTION_POINTER_INDEX_SHIFT);
            MotionEvent original=MotionEvent.obtain(37,41,encoded,2,pp,pc,0,0,1,1,0,0,0,0);
            try {
                if (action==MotionEvent.ACTION_MOVE) {
                    pc[0].x=19; pc[1].x=47;
                    original.addBatch(43,pc,0);
                    pc[0].x=23; pc[1].x=61;
                    original.addBatch(47,pc,0);
                }
                for (int bits:new int[]{1,1<<9,1|(1<<9)}) {
                    MotionEvent split=splitForContract(original,bits);
                    try {
                        int expected=bits==(1|(1<<9)) ? encoded : bits==1 || action==MotionEvent.ACTION_MOVE
                                ? MotionEvent.ACTION_MOVE : action==MotionEvent.ACTION_POINTER_DOWN
                                        ? MotionEvent.ACTION_DOWN : MotionEvent.ACTION_UP;
                        assertEquals(expected,split.getAction());
                        assertEquals(original.getDownTime(),split.getDownTime());
                        assertEquals(original.getEventTime(),split.getEventTime());
                        assertEquals(original.getHistorySize(),split.getHistorySize());
                        assertEquals(Integer.bitCount(bits),split.getPointerCount());
                        for (int i=0;i<split.getPointerCount();i++) {
                            int id=bits==1 ? 0 : bits==(1<<9) ? 9 : i==0 ? 0 : 9;
                            assertEquals(id,split.getPointerId(i));
                            int old=original.findPointerIndex(id);
                            assertEquals(original.getToolType(old),split.getToolType(i));
                            assertEquals(original.getX(old),split.getX(i),0);
                            assertEquals(original.getY(old),split.getY(i),0);
                            assertEquals(original.getPressure(old),split.getPressure(i),0);
                            for (int h=0;h<original.getHistorySize();h++) {
                                assertEquals(original.getHistoricalEventTime(h),split.getHistoricalEventTime(h));
                                assertEquals(original.getHistoricalX(old,h),split.getHistoricalX(i,h),0);
                                assertEquals(original.getHistoricalY(old,h),split.getHistoricalY(i,h),0);
                            }
                        }
                    } finally { split.recycle(); }
                    assertEquals(encoded,original.getAction());
                    assertEquals(2,original.getPointerCount());
                    assertEquals(0,original.getPointerId(0)); assertEquals(9,original.getPointerId(1));
                    assertEquals(37,original.getDownTime());
                    assertEquals(action==MotionEvent.ACTION_MOVE ? 47 : 41,original.getEventTime());
                    assertEquals(action==MotionEvent.ACTION_MOVE ? 2 : 0,original.getHistorySize());
                    assertEquals(pc[0].x,original.getX(0),0);
                    assertEquals(pc[1].x,original.getX(1),0);
                    assertEquals(17,original.getY(0),0); assertEquals(53,original.getY(1),0);
                    if (action==MotionEvent.ACTION_MOVE) {
                        assertEquals(41,original.getHistoricalEventTime(0));
                        assertEquals(43,original.getHistoricalEventTime(1));
                        assertEquals(13,original.getHistoricalX(0,0),0);
                        assertEquals(47,original.getHistoricalX(1,1),0);
                    }
                }
            } finally { original.recycle(); }
        }
    }
    private void splitSiblingCancels(boolean drag) { splitSiblingCancels(drag,1); }
    private void splitSiblingCancels(boolean drag,int expectedFreshIntents) {
        assertSplitSampleContract();
        int splitsBefore=MillisecondSplitMotionEvent.splitCalls;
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
        assertEquals(android.os.Build.VERSION.SDK_INT==35,
                MillisecondSplitMotionEvent.splitCalls>splitsBefore);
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
                +" events="+observed.trace,expectedFreshIntents,intents);
        assertEquals(0,store.saves);
        down=SystemClock.uptimeMillis();
        event(MotionEvent.ACTION_DOWN,40,50); event(MotionEvent.ACTION_UP,40,50);
        Shadows.shadowOf(Looper.getMainLooper()).idle();
        assertEquals(2,taps[0]); assertEquals(2,sibling.downs); assertEquals(2,sibling.ups);
        assertEquals(expectedFreshIntents,intents); assertEquals(0,store.saves);
    }
    private void drawPng(File file) throws Exception {
        Bitmap bitmap=Bitmap.createBitmap(button.getWidth(),button.getHeight(),Bitmap.Config.ARGB_8888);
        button.draw(new Canvas(bitmap));
        try (FileOutputStream out=new FileOutputStream(file)) {
            assertTrue(bitmap.compress(Bitmap.CompressFormat.PNG,100,out));
        } finally { bitmap.recycle(); }
        assertTrue(file.length()>0);
    }
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    @Test public void unavailableHandIsGrayButNeverLooksUsedOrSends88494() throws Exception {
        button.setContext(2,2,false);
        Bitmap waiting=Bitmap.createBitmap(48,48,Bitmap.Config.ARGB_8888);
        try {
            button.draw(new Canvas(waiting));
            assertEquals(android.graphics.Color.rgb(130,130,130),waiting.getPixel(18,14));
            assertEquals(android.graphics.Color.WHITE,waiting.getPixel(24,12));
            assertFalse(button.isUsed()); assertFalse(button.performClick());
            begin(); end(); assertEquals(0,intents); assertEquals(0,store.saves);
            File directory=new File("build/reports/tests/streak-button");
            assertTrue(directory.isDirectory() || directory.mkdirs());
            try (FileOutputStream out=new FileOutputStream(new File(directory,"waiting.png"))) {
                assertTrue(waiting.compress(Bitmap.CompressFormat.PNG,100,out));
            }
        } finally { waiting.recycle(); }
    }
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    @Test public void realDrawHasUprightHandNotPlusAndPreservesUsedCheck() throws Exception {
        assertEquals(48,button.getWidth()); assertEquals(48,button.getHeight());
        Bitmap ready=Bitmap.createBitmap(48,48,Bitmap.Config.ARGB_8888);
        Bitmap used=Bitmap.createBitmap(48,48,Bitmap.Config.ARGB_8888);
        Bitmap previousUsed=Bitmap.createBitmap(48,48,Bitmap.Config.ARGB_8888);
        try {
            button.draw(new Canvas(ready));
            int white=android.graphics.Color.WHITE;
            int orange=android.graphics.Color.rgb(242,113,47);
            // Narrow raised index above the old plus; orange on both sides.
            assertEquals(white,ready.getPixel(24,12));
            assertEquals(white,ready.getPixel(24,17));
            assertEquals(orange,ready.getPixel(18,14));
            assertEquals(orange,ready.getPixel(30,14));
            // Distinct thumb, broad lower palm, folded fingers, and wrist.
            assertEquals(white,ready.getPixel(14,26));
            assertEquals(orange,ready.getPixel(18,22));
            assertEquals(white,ready.getPixel(24,33));
            assertEquals(white,ready.getPixel(32,29));
            assertEquals(white,ready.getPixel(26,37));
            assertEquals(orange,ready.getPixel(16,36));
            assertEquals(orange,ready.getPixel(36,38));
            assertEquals(0,ready.getPixel(0,0));
            assertEquals(0,ready.getPixel(24,0));
            File directory=new File("build/reports/tests/streak-button");
            assertTrue(directory.isDirectory() || directory.mkdirs());
            File hand=new File(directory,"hand.png");
            try (FileOutputStream out=new FileOutputStream(hand)) {
                assertTrue(ready.compress(Bitmap.CompressFormat.PNG,100,out));
            }
            assertTrue(hand.length()>0);
            button.setUsed(true); button.draw(new Canvas(used));
            // Independent reference of the pre-change used circle/check drawing.
            Canvas reference=new Canvas(previousUsed);
            android.graphics.Paint oldPaint=new android.graphics.Paint(
                    android.graphics.Paint.ANTI_ALIAS_FLAG);
            oldPaint.setColor(android.graphics.Color.rgb(130,130,130));
            reference.drawCircle(24,24,22,oldPaint);
            oldPaint.setColor(white); oldPaint.setTextAlign(android.graphics.Paint.Align.CENTER);
            oldPaint.setTextSize(20*button.getResources().getDisplayMetrics().scaledDensity);
            android.graphics.Paint.FontMetrics metrics=oldPaint.getFontMetrics();
            reference.drawText("✓",24,24-(metrics.ascent+metrics.descent)/2,oldPaint);
            assertTrue("used circle and check must remain pixel-identical",used.sameAs(previousUsed));
            assertEquals(android.graphics.Color.rgb(130,130,130),used.getPixel(24,12));
            assertEquals(0,used.getPixel(0,0));
            int checkInk=0;
            for (int y=14;y<35;y++) for (int x=12;x<37;x++)
                if (used.getPixel(x,y)==white) checkInk++;
            assertTrue("used check must contain visible white ink",checkInk>8);
            assertEquals(0,intents); assertEquals(0,store.saves);
        } finally { ready.recycle(); used.recycle(); previousUsed.recycle(); }
    }
}
