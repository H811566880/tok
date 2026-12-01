package io.github.meiyongai.toki.model.streak;

import java.util.Collections;
import java.util.EnumSet;
import java.util.Set;

/** Serialized, memory-only intent recognizer. Never sends or claims anything. */
public final class StreakButtonGesture {
    public enum Event { DOWN, MOVE, UP, POINTER_DOWN, POINTER_UP, CANCEL }
    public enum Action { CLICK, DRAG_START, DRAG, SNAP, CANCEL }
    public static final class Result {
        public final Set<Action> actions;
        public final double x, y;
        private Result(double x, double y, Action... actions) {
            EnumSet<Action> set = EnumSet.noneOf(Action.class);
            Collections.addAll(set, actions);
            this.actions = Collections.unmodifiableSet(set);
            this.x = x;
            this.y = y;
        }
        public boolean has(Action action) { return actions.contains(action); }
    }
    private enum State { IDLE, PRESSED, DRAGGING, BLOCKED }
    private final long longPressMillis;
    private final double slopSquared;
    private State state = State.IDLE;
    private boolean initialized, enabled, timeoutObserved;
    private long pageGeneration, accountGeneration, lastTime = -1, downTime;
    private int pointer = -1;
    private double downX = Double.NaN, downY = Double.NaN;

    public StreakButtonGesture(long longPressMillis, double touchSlop) {
        if (longPressMillis <= 0 || !finite(touchSlop) || touchSlop < 0
                || !finite(touchSlop * touchSlop)) {
            throw new IllegalArgumentException("Invalid gesture thresholds");
        }
        this.longPressMillis = longPressMillis;
        this.slopSquared = touchSlop * touchSlop;
    }
    private static boolean finite(double n) {
        return !Double.isNaN(n) && !Double.isInfinite(n);
    }

    /** Generations must increase across transitions, including A-B-A. */
    public Result setContext(long page, long account, boolean active) {
        if (page < 0 || account < 0 || (initialized
                && (page < pageGeneration || account < accountGeneration))) {
            enabled = false;
            return cancel(false);
        }
        boolean changed = !initialized || page != pageGeneration
                || account != accountGeneration || active != enabled;
        initialized = true;
        pageGeneration = page;
        accountGeneration = account;
        enabled = active;
        if (changed) {
            boolean hadGesture = state != State.IDLE;
            clear(State.IDLE);
            if (hadGesture || !active) return result(Action.CANCEL);
        }
        return result();
    }
    private static Result result(Action... actions) {
        return new Result(Double.NaN, Double.NaN, actions);
    }
    private void clear(State next) {
        state = next;
        pointer = -1;
        downTime = 0;
        timeoutObserved = false;
        downX = downY = Double.NaN;
    }
    private Result cancel(boolean terminal) {
        clear(terminal ? State.IDLE : State.BLOCKED);
        return result(Action.CANCEL);
    }

    /** Control-plane cancellation; never advances the raw-input time watermark. */
    public Result cancel() { return cancel(true); }

    /** Scheduled at the press deadline. This is provisional until raw samples confirm it.
     * A delayed pre-deadline UP is still a click; pre-deadline slop still cancels.
     * controlTime is uptime, not a new input sample, and cannot advance lastTime.
     */
    public Result onTimeout(long controlTime) {
        if (!enabled || state != State.PRESSED || timeoutObserved
                || controlTime < downTime || controlTime - downTime < longPressMillis)
            return result();
        timeoutObserved = true;
        return result(Action.DRAG_START);
    }

    /** eventTime is nonnegative monotonic milliseconds, never wall time.
     * Pointer IDs are nonnegative; only the initial pointer owns a sequence.
     * Notify context transitions even if no touch events are arriving.
     * An UP first observing long press returns only SNAP.
     */
    public Result onEvent(Event event, long eventTime, int pointerId,
            long page, long account, double x, double y) {
        boolean terminal = event == Event.UP || event == Event.CANCEL;
        if (eventTime < 0 || eventTime < lastTime) return cancel(terminal);
        lastTime = eventTime;
        if (!initialized || !enabled || page != pageGeneration
                || account != accountGeneration) {
            return cancel(terminal);
        }
        if (event == null || pointerId < 0 || !finite(x) || !finite(y)) {
            return cancel(terminal);
        }
        if (event == Event.CANCEL) return cancel(true);
        if (event == Event.POINTER_DOWN || event == Event.POINTER_UP) {
            return cancel(false);
        }
        if (state == State.BLOCKED) {
            if (event == Event.UP) clear(State.IDLE);
            return result();
        }
        if (event == Event.DOWN) {
            if (state != State.IDLE) return cancel(false);
            state = State.PRESSED;
            pointer = pointerId;
            downTime = eventTime;
            downX = x;
            downY = y;
            return result();
        }
        if (state == State.IDLE) return cancel(terminal);
        if (pointerId != pointer) return cancel(terminal);
        if (state == State.DRAGGING) {
            if (event == Event.UP) {
                clear(State.IDLE);
                return new Result(x, y, Action.SNAP);
            }
            return new Result(x, y, Action.DRAG);
        }
        // Only a real post-deadline sample can make a timeout irreversible.
        // Earlier queued samples must still pass the original tap/slop rules.
        if (timeoutObserved && eventTime - downTime >= longPressMillis) {
            if (event == Event.UP) {
                clear(State.IDLE);
                return new Result(x, y, Action.SNAP);
            }
            state = State.DRAGGING;
            return new Result(x, y, Action.DRAG);
        }
        double dx = x - downX, dy = y - downY;
        double distanceSquared = dx * dx + dy * dy;
        if (!finite(distanceSquared) || distanceSquared > slopSquared) {
            return cancel(terminal);
        }
        if (eventTime - downTime >= longPressMillis) {
            if (event == Event.UP) {
                clear(State.IDLE);
                return new Result(x, y, Action.SNAP);
            }
            state = State.DRAGGING;
            return new Result(x, y, Action.DRAG_START);
        }
        if (event == Event.UP) {
            clear(State.IDLE);
            return new Result(x, y, Action.CLICK);
        }
        return result();
    }
}
