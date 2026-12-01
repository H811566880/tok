package io.github.meiyongai.toki.model.streak;

import org.junit.Test;
import static org.junit.Assert.*;
import static io.github.meiyongai.toki.model.streak.StreakButtonGesture.Action.*;
import static io.github.meiyongai.toki.model.streak.StreakButtonGesture.Event.DOWN;
import static io.github.meiyongai.toki.model.streak.StreakButtonGesture.Event.MOVE;
import static io.github.meiyongai.toki.model.streak.StreakButtonGesture.Event.UP;
import static io.github.meiyongai.toki.model.streak.StreakButtonGesture.Event.POINTER_DOWN;
import static io.github.meiyongai.toki.model.streak.StreakButtonGesture.Event.POINTER_UP;

public final class StreakButtonGestureTest {
    private StreakButtonGesture core() {
        StreakButtonGesture g = new StreakButtonGesture(500, 5);
        g.setContext(1, 1, true);
        return g;
    }
    private StreakButtonGesture.Result e(StreakButtonGesture g,
            StreakButtonGesture.Event type, long time, double x, double y) {
        return g.onEvent(type, time, 7, 1, 1, x, y);
    }
    private void only(StreakButtonGesture.Result r, StreakButtonGesture.Action a) {
        assertEquals(1, r.actions.size());
        assertTrue(r.has(a));
    }
    @Test public void shortTapEmitsOnlyClick() {
        StreakButtonGesture g = core();
        assertTrue(e(g, DOWN, 100, 10, 20).actions.isEmpty());
        StreakButtonGesture.Result r = e(g, UP, 599, 10, 20);
        only(r, CLICK);
        assertEquals(10, r.x, 0);
        assertEquals(20, r.y, 0);
    }
    @Test public void exactLongPressOnReleaseStartsAndSnapsNeverClicks() {
        StreakButtonGesture g = core();
        e(g, DOWN, 100, 0, 0);
        StreakButtonGesture.Result r = e(g, UP, 600, 0, 0);
        only(r, SNAP);
        assertFalse(r.has(CLICK));
    }
    @Test public void slopBoundaryIsInclusive() {
        StreakButtonGesture g = core();
        e(g, DOWN, 0, 0, 0);
        assertTrue(e(g, MOVE, 10, 3, 4).actions.isEmpty());
        only(e(g, UP, 20, 3, 4), CLICK);
    }
    @Test public void justBeyondSlopBlocksTapAndNeverStartsDrag() {
        StreakButtonGesture g = core();
        e(g, DOWN, 0, 0, 0);
        only(e(g, MOVE, 10, 5.0001, 0), CANCEL);
        assertFalse(e(g, UP, 20, 5.0001, 0).has(CLICK));
    }
    @Test public void longPressMoveStartsDragAndReleaseSnaps() {
        StreakButtonGesture g = core();
        e(g, DOWN, 10, 1, 2);
        only(e(g, MOVE, 510, 2, 2), DRAG_START);
        StreakButtonGesture.Result r = e(g, UP, 520, 3, 2);
        only(r, SNAP);
        assertEquals(3, r.x, 0);
    }
    @Test public void longPressRequiresMoveWithinSlop() {
        StreakButtonGesture g = core();
        e(g, DOWN, 0, 0, 0);
        only(e(g, MOVE, 500, 5.1, 0), CANCEL);
        assertFalse(e(g, UP, 501, 5.1, 0).has(CLICK));
    }
    @Test public void secondPointerCancelsUntilOriginalUpDrainsSequence() {
        StreakButtonGesture g = core();
        e(g, DOWN, 0, 0, 0);
        only(g.onEvent(POINTER_DOWN, 10, 8, 1, 1, 0, 0), CANCEL);
        assertFalse(e(g, UP, 20, 0, 0).has(CLICK));
        e(g, DOWN, 30, 0, 0);
        only(e(g, UP, 40, 0, 0), CLICK);
    }
    @Test public void explicitCancelNeverClicksAndResets() {
        StreakButtonGesture g = core();
        e(g, DOWN, 0, 0, 0);
        only(g.onEvent(StreakButtonGesture.Event.CANCEL, 1, 7, 1, 1, 0, 0), CANCEL);
        e(g, DOWN, 2, 0, 0);
        only(e(g, UP, 3, 0, 0), CLICK);
    }
    @Test public void pageGenerationChangeCancelsAndAbaNeedsFreshGeneration() {
        StreakButtonGesture g = core();
        e(g, DOWN, 0, 0, 0);
        only(g.setContext(2, 1, true), CANCEL);
        assertFalse(g.onEvent(UP, 1, 7, 1, 1, 0, 0).has(CLICK));
        assertTrue(g.setContext(3, 1, true).actions.isEmpty());
        g.onEvent(DOWN, 2, 7, 3, 1, 0, 0);
        only(g.onEvent(UP, 3, 7, 3, 1, 0, 0), CLICK);
    }
    @Test public void accountGenerationChangeCancelsOldSequence() {
        StreakButtonGesture g = core();
        e(g, DOWN, 0, 0, 0);
        only(g.setContext(1, 2, true), CANCEL);
        assertFalse(g.onEvent(UP, 1, 7, 1, 1, 0, 0).has(CLICK));
        g.onEvent(DOWN, 2, 7, 1, 2, 0, 0);
        only(g.onEvent(UP, 3, 7, 1, 2, 0, 0), CLICK);
    }
    @Test public void backwardsTimeFailsClosedUntilTerminalUp() {
        StreakButtonGesture g = core();
        e(g, DOWN, 10, 0, 0);
        only(e(g, MOVE, 9, 0, 0), CANCEL);
        assertFalse(e(g, UP, 11, 0, 0).has(CLICK));
        e(g, DOWN, 12, 0, 0);
        only(e(g, UP, 13, 0, 0), CLICK);
    }
    @Test public void nanAndInfiniteCoordinatesFailClosed() {
        for (double bad : new double[] { Double.NaN, Double.POSITIVE_INFINITY,
                Double.NEGATIVE_INFINITY }) {
            StreakButtonGesture g = core();
            e(g, DOWN, 0, 0, 0);
            only(e(g, MOVE, 1, bad, 0), CANCEL);
            assertFalse(e(g, UP, 2, 0, 0).has(CLICK));
        }
    }
    @Test public void duplicateDownAndOrphanUpCannotClick() {
        StreakButtonGesture g = core();
        e(g, DOWN, 0, 0, 0);
        only(e(g, DOWN, 1, 0, 0), CANCEL);
        assertFalse(e(g, UP, 2, 0, 0).has(CLICK));
        assertFalse(e(g, UP, 3, 0, 0).has(CLICK));
    }
    @Test public void wrongPointerAndPointerUpCancelGesture() {
        StreakButtonGesture g = core();
        e(g, DOWN, 0, 0, 0);
        only(g.onEvent(UP, 1, 9, 1, 1, 0, 0), CANCEL);
        assertFalse(e(g, UP, 2, 0, 0).has(CLICK));
        e(g, DOWN, 3, 0, 0);
        only(g.onEvent(POINTER_UP, 4, 7, 1, 1, 0, 0), CANCEL);
        assertFalse(e(g, UP, 5, 0, 0).has(CLICK));
    }
    @Test public void inactiveAndStaleGenerationCannotClick() {
        StreakButtonGesture g = core();
        e(g, DOWN, 0, 0, 0);
        only(g.setContext(2, 1, false), CANCEL);
        assertFalse(g.onEvent(UP, 1, 7, 1, 1, 0, 0).has(CLICK));
        assertFalse(g.onEvent(DOWN, 2, 7, 1, 1, 0, 0).has(CLICK));
    }
    @Test public void timeoutDoesNotTurnQueuedPreDeadlineUpIntoSnap() {
        StreakButtonGesture g=core();
        e(g,DOWN,100,0,0);
        only(g.onTimeout(610),DRAG_START);
        assertTrue(g.onTimeout(620).actions.isEmpty());
        only(e(g,UP,599,0,0),CLICK);
    }
    @Test public void timeoutAllowsDelayedMonotonicMovesBeforeShortUp() {
        StreakButtonGesture g=core();
        e(g,DOWN,100,0,0); only(g.onTimeout(610),DRAG_START);
        assertTrue(e(g,MOVE,590,1,0).actions.isEmpty());
        assertTrue(e(g,MOVE,595,2,0).actions.isEmpty());
        only(e(g,UP,599,2,0),CLICK);
    }
    @Test public void timeoutCannotHidePreDeadlineSlopBreach() {
        StreakButtonGesture g=core();
        e(g,DOWN,100,0,0); only(g.onTimeout(610),DRAG_START);
        only(e(g,MOVE,599,6,0),CANCEL);
        assertFalse(e(g,UP,601,0,0).has(SNAP));
        e(g,DOWN,620,0,0); only(e(g,UP,621,0,0),CLICK);
    }
    @Test public void timeoutConfirmsDragOnlyAtRealSampleDeadline() {
        StreakButtonGesture g=core();
        e(g,DOWN,100,0,0); only(g.onTimeout(610),DRAG_START);
        only(e(g,MOVE,600,100,200),DRAG);
        only(e(g,UP,605,110,210),SNAP);
    }
    @Test public void timeoutThenExactDeadlineUpOnlySnaps() {
        StreakButtonGesture g=core();
        e(g,DOWN,100,0,0); only(g.onTimeout(610),DRAG_START);
        only(e(g,UP,600,0,0),SNAP);
    }
    @Test public void timeoutNeverWeakensRaw100Then99Rejection() {
        StreakButtonGesture g=core();
        e(g,DOWN,100,0,0); only(g.onTimeout(610),DRAG_START);
        only(e(g,MOVE,99,0,0),CANCEL);
        assertFalse(e(g,UP,599,0,0).has(CLICK));
        e(g,DOWN,620,0,0); only(e(g,UP,621,0,0),CLICK);
    }
    @Test public void controlCancelDoesNotAdvanceRealSampleWatermark() {
        StreakButtonGesture g=core();
        e(g,DOWN,100,0,0); only(g.cancel(),CANCEL);
        e(g,DOWN,101,0,0); only(e(g,UP,102,0,0),CLICK);
        assertTrue(g.onTimeout(1000).actions.isEmpty());
    }
    @Test public void earlyAndCancelledTimeoutCannotResurrectGesture() {
        StreakButtonGesture g=core();
        e(g,DOWN,100,0,0); assertTrue(g.onTimeout(599).actions.isEmpty());
        only(g.cancel(),CANCEL);
        assertTrue(g.onTimeout(700).actions.isEmpty());
        assertFalse(e(g,UP,701,0,0).has(SNAP));
    }
}
