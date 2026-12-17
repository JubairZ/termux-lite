package org.liteshell.terminal;

import android.content.Context;
import android.view.MotionEvent;
import android.widget.FrameLayout;

/** Root layout that recognizes a left-edge swipe to open the session drawer. */
final class EdgeSwipeLayout extends FrameLayout {
    interface Listener {
        boolean canEdgeSwipe();
        void onEdgeSwipe();
    }

    private final Listener listener;
    private final int edgeWidth;
    private final int touchSlop;
    private float startX;
    private float startY;
    private boolean tracking;
    private boolean consumed;
    private boolean swiped;

    EdgeSwipeLayout(Context context, Listener listener) {
        super(context);
        this.listener = listener;
        edgeWidth = Math.round(24 * context.getResources().getDisplayMetrics().density);
        touchSlop = Math.max(8, Math.round(8 * context.getResources().getDisplayMetrics().density));
    }

    @Override public boolean onInterceptTouchEvent(MotionEvent ev) {
        int action = ev.getActionMasked();
        if (action == MotionEvent.ACTION_DOWN) {
            tracking = listener.canEdgeSwipe() && ev.getX() <= edgeWidth;
            consumed = false;
            swiped = false;
            startX = ev.getX();
            startY = ev.getY();
            return false;
        }
        if (action == MotionEvent.ACTION_MOVE && tracking) {
            float dx = ev.getX() - startX;
            float dy = ev.getY() - startY;
            if (dx > touchSlop && dx > Math.abs(dy)) {
                tracking = false;
                swiped = true;
                consumed = true;
                listener.onEdgeSwipe();
                return true;
            }
            if (Math.abs(dy) > touchSlop && Math.abs(dy) > dx) {
                tracking = false;
            }
            return false;
        }
        if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
            tracking = false;
        }
        return false;
    }

    @Override public boolean onTouchEvent(MotionEvent ev) {
        int action = ev.getActionMasked();
        if (swiped) {
            if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
                consumed = false;
                swiped = false;
            }
            return true;
        }
        return super.onTouchEvent(ev);
    }
}
