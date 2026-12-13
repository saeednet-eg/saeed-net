package com.saeed.monabbeh;

import android.app.Activity;
import android.content.Intent;
import android.view.MotionEvent;
import android.view.VelocityTracker;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewGroup;
import android.widget.FrameLayout;

/**
 * Horizontal swipe between the four sections. The page follows the finger while
 * the drag is horizontal; a vertical drag is left alone so the lists inside
 * scroll normally. Sections are laid out right to left like the tab bar, so
 * dragging the content to the right brings in the section on its left.
 */
public class Swipe extends FrameLayout {
    private static final Class<?>[] TARGETS = {
            MainActivity.class, PrayerActivity.class, AdhkarActivity.class, SettingsActivity.class,
            ProfileActivity.class, AssistantActivity.class, AdminActivity.class};

    /** True while a section swipe is in flight, so the pages skip layout work. */
    public static volatile boolean DRAGGING = false;

    private static final String[] KEYS = {"", Admin.SEC_PRAYER, Admin.SEC_ADHKAR, "",
            Admin.SEC_PROFILE, "", ""};

    private final Activity act;
    private final int index;
    private final View page;
    private float downX, downY;
    private int slop;
    private int minFling;
    private VelocityTracker vt;

    public Swipe(Activity a, int index, View page) {
        super(a);
        this.act = a;
        this.index = index;
        this.page = page;
        setBackgroundColor(Ui.BG);
        addView(page, new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        ViewConfiguration vc = ViewConfiguration.get(a);
        slop = vc.getScaledTouchSlop();
        minFling = vc.getScaledMinimumFlingVelocity() * 3;
    }

    /** true = next section, false = previous section */
    public static void transition(Activity a, boolean next) {
        if (next) a.overridePendingTransition(R.anim.slide_in_next, R.anim.slide_out_next);
        else a.overridePendingTransition(R.anim.slide_in_prev, R.anim.slide_out_prev);
    }

    /** The next section in that direction that the admin section did not hide. */
    private int target(int dir) {
        int to = index + dir;
        while (to >= 0 && to < TARGETS.length) {
            if (KEYS[to].length() == 0 || !Admin.hidden(act, KEYS[to])) return to;
            to += dir;
        }
        return -1;
    }

    private boolean has(int dir) {
        return target(dir) >= 0;
    }

    private void go(int dir) {
        int to = target(dir);
        if (to < 0) return;
        Intent i = new Intent(act, TARGETS[to]);
        act.startActivity(i);
        act.finish();
        transition(act, dir > 0);
    }

    private void snapBack() {
        page.animate().translationX(0).setDuration(160).withEndAction(new Runnable() {
            @Override
            public void run() {
                // Drop the hardware layer once the page is back at rest.
                page.setLayerType(View.LAYER_TYPE_NONE, null);
            }
        }).start();
    }

    /** A hardware layer while the whole page slides: no repaint per frame. */
    private void beginDrag() {
        if (DRAGGING) return;
        DRAGGING = true;
        page.setLayerType(View.LAYER_TYPE_HARDWARE, null);
    }

    /**
     * The list inside the page asks for the gesture as soon as it scrolls, which
     * used to make a sideways drag arrive late and jump. A horizontal drag still
     * belongs to the section switch, so the request is ignored.
     */
    @Override
    public void requestDisallowInterceptTouchEvent(boolean disallow) {
        if (vt == null) super.requestDisallowInterceptTouchEvent(disallow);
    }

    @Override
    public boolean onInterceptTouchEvent(MotionEvent e) {
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                DRAGGING = false;
                downX = e.getX();
                downY = e.getY();
                if (vt != null) vt.recycle();
                vt = VelocityTracker.obtain();
                vt.addMovement(e);
                return false;
            case MotionEvent.ACTION_MOVE: {
                float dx = e.getX() - downX;
                float dy = e.getY() - downY;
                if (Math.abs(dx) > slop && Math.abs(dx) > Math.abs(dy) * 1.5f) {
                    beginDrag();
                    page.setTranslationX(dx);
                    return true;
                }
                return false;
            }
            default:
                if (vt != null) {
                    vt.recycle();
                    vt = null;
                }
                return false;
        }
    }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        if (vt == null) return false;
        vt.addMovement(e);
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_MOVE:
                beginDrag();
                page.setTranslationX(e.getX() - downX);
                return true;
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL: {
                float dx = e.getX() - downX;
                vt.computeCurrentVelocity(1000);
                float vx = vt.getXVelocity();
                int w = getWidth() <= 0 ? 1 : getWidth();
                int dir = 0;
                if (dx > w * 0.22f || vx > minFling) dir = 1;
                else if (dx < -w * 0.22f || vx < -minFling) dir = -1;
                DRAGGING = false;
                if (dir != 0 && has(dir)) go(dir);
                else snapBack();
                vt.recycle();
                vt = null;
                return true;
            }
        }
        return true;
    }
}
