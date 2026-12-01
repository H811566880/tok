package io.github.meiyongai.toki.hook.streak;

import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.util.Log;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.widget.FrameLayout;
import io.github.meiyongai.toki.model.streak.StreakButtonGesture;

/** Local child only; never claims, sends or creates a window.
 * All APIs, storage and callbacks run on the main thread.
 * Page/account generations must increase across transitions, including A-B-A.
 */
public final class StreakFloatingButton extends View {
    public interface PositionStore {
        Position load();
        void save(Position position);
    }
    public interface OnIntentListener {
        void onShortcutIntent(long pageGeneration, long accountGeneration);
    }
    public static final class Position {
        public final float x, y;
        public Position(float x, float y) {
            if (!finite(x) || !finite(y) || x < 0 || x > 1 || y < 0 || y > 1)
                throw new IllegalArgumentException("Position must be normalized");
            this.x = x; this.y = y;
        }
    }
    private static boolean finite(float n) {
        return !Float.isNaN(n) && !Float.isInfinite(n);
    }
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final StreakButtonGesture gesture;
    private final int size, margin;
    private FrameLayout root;
    private PositionStore store;
    private OnIntentListener listener;
    private Position position = new Position(1, .5f);
    private long page, account, notBeforeUptime;
    private boolean rootMultiTouch;
    // Delivery/movement is independent of submit readiness (active) and daily use.
    private boolean movementEnabled;
    private boolean active, used, tracking, dragging;
    private int pointer = -1;
    private float downX, downY, originX, originY;
    private final OnLayoutChangeListener layoutListener = (v,l,t,r,b,ol,ot,or,ob) -> {
        cancelGesture();
        place();
    };
    private final Runnable longPress = this::onLongPress;
    private void onLongPress() {
        if (tracking && usable()) apply(gesture.onTimeout(SystemClock.uptimeMillis()));
    }
    private StreakFloatingButton(FrameLayout parent, PositionStore storage,
            OnIntentListener callback) {
        super(parent.getContext());
        requireMain();
        float density = getResources().getDisplayMetrics().density;
        size = Math.round(48 * density);
        margin = Math.round(8 * density);
        gesture = new StreakButtonGesture(ViewConfiguration.getLongPressTimeout(),
                ViewConfiguration.get(getContext()).getScaledTouchSlop());
        store = storage; listener = callback; root = parent;
        setClickable(true); setFocusable(false);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_YES);
        setContentDescription("Streak shortcut");
        try { if (store != null) { Position p = store.load(); if (p != null) position = p; } }
        catch (RuntimeException e) { report(e); }
    }
    /** Idempotent per root. Repeated attach keeps existing storage/listener.
     * A detached instance is terminal; attach again creates a fresh child.
     * Store/callback RuntimeExceptions are logged and isolated; no retry.
     */
    public static StreakFloatingButton attach(FrameLayout parent, PositionStore storage,
            OnIntentListener callback) {
        requireMain();
        if (parent == null) throw new IllegalArgumentException("root is required");
        for (int i = 0; i < parent.getChildCount(); i++) {
            if (parent.getChildAt(i) instanceof StreakFloatingButton) {
                StreakFloatingButton existing=(StreakFloatingButton) parent.getChildAt(i);
                if (existing.root==parent) return existing;
                parent.removeView(existing); // A terminal child left by window detach.
                break;
            }
        }
        StreakFloatingButton button = new StreakFloatingButton(parent, storage, callback);
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(button.size, button.size);
        lp.gravity = Gravity.TOP | Gravity.LEFT;
        parent.addView(button, lp);
        parent.addOnLayoutChangeListener(button.layoutListener);
        button.place();
        return button;
    }
    /** enabled gates shortcut intent only. A live, shown child can still be moved
     * while gray/used; context transitions still cancel all old input. */
    public void setContext(long pageGeneration, long accountGeneration, boolean enabled) {
        requireMain();
        cancelGesture();
        page = pageGeneration; account = accountGeneration; active = enabled;
        movementEnabled = root != null;
        apply(gesture.setContext(page, account, movementEnabled));
        invalidate();
    }
    public void setUsed(boolean value) {
        requireMain();
        if (used == value) return;
        cancelGesture(); used = value;
        apply(gesture.setContext(page, account, movementEnabled));
        setContentDescription(used ? "Used today" : "Streak shortcut");
        invalidate();
    }
    public boolean isUsed() { requireMain(); return used; }
    private static void requireMain() {
        if (Looper.myLooper() != Looper.getMainLooper())
            throw new IllegalStateException("StreakFloatingButton requires main thread");
    }
    private static void report(RuntimeException e) {
        Log.w("StreakFloatingButton", "Storage or intent callback failed", e);
    }
    private float lowX, highX, lowY, highY;
    private boolean clickAuthorized;
    private void place() {
        if (root == null || root.getWidth() <= 0 || root.getHeight() <= 0) return;
        int iw = Math.max(0, root.getWidth()-root.getPaddingLeft()-root.getPaddingRight());
        int ih = Math.max(0, root.getHeight()-root.getPaddingTop()-root.getPaddingBottom());
        int w = Math.min(size, iw), h = Math.min(size, ih);
        FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams) getLayoutParams();
        if (lp.width != w || lp.height != h) { lp.width=w; lp.height=h; setLayoutParams(lp); }
        float mx = Math.min(margin, (iw-w)/2f), my = Math.min(margin, (ih-h)/2f);
        lowX=root.getPaddingLeft()+mx; highX=root.getWidth()-root.getPaddingRight()-w-mx;
        lowY=root.getPaddingTop()+my; highY=root.getHeight()-root.getPaddingBottom()-h-my;
        setX(lowX+(highX-lowX)*position.x);
        setY(lowY+(highY-lowY)*position.y);
    }
    private float clamp(float v, float lo, float hi) { return Math.max(lo, Math.min(hi,v)); }
    private boolean usable() {
        return root != null && getParent() == root && isAttachedToWindow()
                && isShown() && getWindowVisibility() == VISIBLE && movementEnabled;
    }
    private void clearTouch() {
        handler.removeCallbacks(longPress);
        tracking=false; dragging=false; pointer=-1; setPressed(false);
        if (root != null) root.requestDisallowInterceptTouchEvent(false);
    }
    private void cancelGesture() {
        // Lifecycle/context/layout fence, independent of the raw sample watermark.
        // Do not admit a whole queued DOWN+UP sampled before this transition.
        notBeforeUptime = Math.max(notBeforeUptime, SystemClock.uptimeMillis());
        apply(gesture.cancel());
    }
    private void apply(StreakButtonGesture.Result result) {
        for (StreakButtonGesture.Action action : result.actions) {
            switch (action) {
                case DRAG_START:
                    dragging=true; setPressed(true);
                    if (root != null) root.requestDisallowInterceptTouchEvent(true);
                    break;
                case DRAG:
                    moveTo((float) result.x, (float) result.y);
                    break;
                case SNAP:
                    // A long press first discovered at UP emits SNAP without DRAG_START.
                    moveTo((float) result.x, (float) result.y);
                    setX(getX() <= (lowX+highX)/2 ? lowX : highX);
                    position=new Position(highX==lowX ? 0 : clamp((getX()-lowX)/(highX-lowX),0,1),
                            highY==lowY ? 0 : clamp((getY()-lowY)/(highY-lowY),0,1));
                    clearTouch();
                    try { if (store != null) store.save(position); }
                    catch (RuntimeException e) { report(e); }
                    break;
                case CLICK:
                    clearTouch();
                    clickAuthorized=true;
                    try { performClick(); } finally { clickAuthorized=false; }
                    break;
                case CANCEL:
                    clearTouch(); place();
                    break;
                default: throw new AssertionError(action);
            }
        }
    }
    private void moveTo(float x, float y) {
        if (root == null || !finite(x) || !finite(y)) return;
        setX(clamp(originX+x-downX, lowX, highX));
        setY(clamp(originY+y-downY, lowY, highY));
    }
    /** Only the gesture recognizer may authorize an intent; never a plain click. */
    @Override public boolean performClick() {
        requireMain();
        if (!clickAuthorized || !usable() || !active || used) return false;
        clickAuthorized=false; // Consume before external code can reenter performClick.
        try { if (listener != null) listener.onShortcutIntent(page, account); }
        catch (RuntimeException e) { report(e); }
        return true;
    }
    /** Host seam, NOT installed by attach: call for every original root MotionEvent
     * BEFORE the root's normal dispatchTouchEvent/splitting, then always dispatch normally.
     * Main-thread only; observes but never mutates/consumes the event, installs a listener,
     * disables splitting or claims sibling input. A global second pointer blocks this
     * button until the next global DOWN, including synthetic child DOWNs after splitting.
     */
    public void observeRootTouchEvent(MotionEvent event) {
        requireMain();
        if (root == null || event == null) return;
        int action = event.getActionMasked();
        if (action == MotionEvent.ACTION_DOWN) rootMultiTouch = false;
        if (event.getPointerCount() > 1 || action == MotionEvent.ACTION_POINTER_DOWN
                || action == MotionEvent.ACTION_POINTER_UP) {
            rootMultiTouch = true;
            apply(gesture.cancel());
        }
    }
    @Override public boolean onTouchEvent(MotionEvent event) {
        requireMain();
        int action=event.getActionMasked();
        if (!usable()) { cancelGesture(); return true; }
        long eventTime=event.getEventTime();
        if (rootMultiTouch) {
            apply(gesture.onEvent(StreakButtonGesture.Event.CANCEL,eventTime,
                    0,page,account,0,0)); return true;
        }
        if (eventTime < notBeforeUptime) { apply(gesture.cancel()); return true; }
        StreakButtonGesture.Event mapped;
        switch (action) {
            case MotionEvent.ACTION_DOWN: mapped=StreakButtonGesture.Event.DOWN; break;
            case MotionEvent.ACTION_MOVE: mapped=StreakButtonGesture.Event.MOVE; break;
            case MotionEvent.ACTION_UP: mapped=StreakButtonGesture.Event.UP; break;
            case MotionEvent.ACTION_POINTER_DOWN: mapped=StreakButtonGesture.Event.POINTER_DOWN; break;
            case MotionEvent.ACTION_POINTER_UP: mapped=StreakButtonGesture.Event.POINTER_UP; break;
            case MotionEvent.ACTION_CANCEL: mapped=StreakButtonGesture.Event.CANCEL; break;
            default: cancelGesture(); return true;
        }
        if (event.getPointerCount()!=1 || action==MotionEvent.ACTION_POINTER_DOWN
                || action==MotionEvent.ACTION_POINTER_UP) {
            apply(gesture.onEvent(action==MotionEvent.ACTION_POINTER_UP
                    ? StreakButtonGesture.Event.POINTER_UP : StreakButtonGesture.Event.POINTER_DOWN,
                    eventTime,0,page,account,0,0));
            clearTouch(); return true;
        }
        if (action==MotionEvent.ACTION_CANCEL) {
            apply(gesture.onEvent(mapped,eventTime,0,page,account,0,0)); return true;
        }
        int index=event.findPointerIndex(action==MotionEvent.ACTION_DOWN
                ? event.getPointerId(0) : pointer);
        if (index<0) {
            apply(gesture.onEvent(mapped,eventTime,-1,page,account,0,0)); return true;
        }
        // Local pointer coordinates plus child position: no getRawX pointer ambiguity.
        float offsetX=getX(), offsetY=getY();
        float x=event.getX(index)+offsetX, y=event.getY(index)+offsetY;
        if (action==MotionEvent.ACTION_DOWN) {
            pointer=event.getPointerId(index); tracking=true; dragging=false;
            downX=x; downY=y; originX=getX(); originY=getY(); setPressed(true);
            handler.removeCallbacks(longPress);
            handler.postAtTime(longPress, event.getEventTime()+ViewConfiguration.getLongPressTimeout());
        }
        // MOVE batches can contain a pre-deadline slop breach even if their latest
        // sample is late. Replay real history in order, with the dispatch-time transform.
        if (action==MotionEvent.ACTION_MOVE) {
            for (int h=0; h<event.getHistorySize(); h++) {
                long sampleTime=event.getHistoricalEventTime(h);
                if (sampleTime < notBeforeUptime) {
                    apply(gesture.onEvent(StreakButtonGesture.Event.CANCEL,eventTime,
                            0,page,account,0,0)); return true;
                }
                apply(gesture.onEvent(mapped,sampleTime,event.getPointerId(index),page,account,
                        event.getHistoricalX(index,h)+offsetX,event.getHistoricalY(index,h)+offsetY));
            }
        }
        apply(gesture.onEvent(mapped,eventTime,event.getPointerId(index),page,account,x,y));
        if (action==MotionEvent.ACTION_UP) clearTouch();
        return true;
    }
    @Override protected void onVisibilityChanged(View changedView, int visibility) {
        super.onVisibilityChanged(changedView, visibility);
        // Visibility callbacks can arrive from the View constructor before initialization.
        if (gesture != null && visibility != VISIBLE) cancelGesture();
    }
    @Override protected void onWindowVisibilityChanged(int visibility) {
        super.onWindowVisibilityChanged(visibility);
        if (gesture != null && visibility != VISIBLE) cancelGesture();
    }
    @Override public void onCancelPendingInputEvents() {
        super.onCancelPendingInputEvents();
        if (gesture != null) cancelGesture();
    }
    /** Removes only this child; terminal, create a new adapter after detach. */
    public void detach() {
        requireMain();
        FrameLayout parent=root;
        release();
        if (parent!=null && getParent()==parent) parent.removeView(this);
    }
    private void release() {
        cancelGesture(); active=false; movementEnabled=false;
        if (root!=null) root.removeOnLayoutChangeListener(layoutListener);
        root=null; store=null; listener=null;
    }
    @Override protected void onDetachedFromWindow() {
        release(); super.onDetachedFromWindow();
    }
    @Override protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        float cx=getWidth()/2f, cy=getHeight()/2f;
        paint.setColor(used || !active ? Color.rgb(130,130,130) : Color.rgb(242,113,47));
        canvas.drawCircle(cx,cy,Math.max(0,Math.min(cx,cy)-2),paint);
        if (!used) { drawReadyHand(canvas); return; }
        paint.setColor(Color.WHITE); paint.setTextAlign(Paint.Align.CENTER);
        paint.setTextSize(20*getResources().getDisplayMetrics().scaledDensity);
        Paint.FontMetrics metrics=paint.getFontMetrics();
        canvas.drawText(used ? "✓" : "+",cx,cy-(metrics.ascent+metrics.descent)/2,paint);
    }
    private void drawReadyHand(Canvas canvas) {
        float scale=Math.min(getWidth(),getHeight())/48f;
        int saved=canvas.save();
        canvas.translate(getWidth()/2f-24*scale,getHeight()/2f-24*scale);
        canvas.scale(scale,scale);
        // Upright index, folded fingers, palm and a separate thumb silhouette.
        Path hand=new Path();
        hand.moveTo(21,25); hand.lineTo(21,12);
        hand.cubicTo(21,8,27,8,27,12); hand.lineTo(27,21);
        hand.cubicTo(29,19,32,20,32,23);
        hand.cubicTo(34,21,37,23,37,26); hand.lineTo(37,29);
        hand.cubicTo(37,33,34,36,33,39); hand.lineTo(22,39);
        hand.cubicTo(21,36,19,34,17,32); hand.lineTo(12,27);
        hand.cubicTo(10,25,13,22,15,24); hand.lineTo(21,30);
        hand.close();
        paint.setColor(Color.WHITE);
        canvas.drawPath(hand,paint);
        canvas.restoreToCount(saved);
    }
}
