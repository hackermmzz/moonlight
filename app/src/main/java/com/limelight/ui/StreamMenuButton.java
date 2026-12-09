package com.limelight.ui;

import android.content.Context;
import android.graphics.Rect;
import android.os.Build;
import android.os.Bundle;
import android.os.Parcelable;
import android.util.AttributeSet;
import android.view.DisplayCutout;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewGroup;
import android.view.WindowInsets;
import android.widget.ImageButton;
import android.widget.PopupMenu;

import com.limelight.R;

import java.util.function.BooleanSupplier;

public class StreamMenuButton extends ImageButton {
    private final int touchSlop;
    // The bounds describe where the top-left corner of the button can go.
    private final Rect dragBounds = new Rect();
    private final int[] parentLocation = new int[2];
    private final OnLayoutChangeListener parentLayoutListener =
            (view, left, top, right, bottom, oldLeft, oldTop, oldRight, oldBottom) -> updateDragBounds();

    private ViewGroup layoutParent;
    private PopupMenu popup;
    private BooleanSupplier showingPerformance;
    private Runnable togglePerformance;
    private Runnable openSettings;

    private boolean dockedRight = true;
    private float dockHeight = 0.5f;
    private int pointerId = MotionEvent.INVALID_POINTER_ID;
    private boolean dragging;
    private float startTouchX;
    private float startTouchY;
    private float startViewX;
    private float startViewY;

    public StreamMenuButton(Context context, AttributeSet attrs) {
        super(context, attrs);
        touchSlop = ViewConfiguration.get(context).getScaledTouchSlop();
    }

    public void setMenuActions(BooleanSupplier showingPerformance, Runnable togglePerformance,
                               Runnable openSettings) {
        this.showingPerformance = showingPerformance;
        this.togglePerformance = togglePerformance;
        this.openSettings = openSettings;
    }

    @Override
    public boolean performClick() {
        super.performClick();
        if (!isShown() || showingPerformance == null || popup != null) {
            return false;
        }

        popup = new PopupMenu(getContext(), this);
        popup.setOnDismissListener(menu -> popup = null);
        popup.getMenu().add(R.string.stream_menu_performance)
                .setCheckable(true)
                .setChecked(showingPerformance.getAsBoolean())
                .setOnMenuItemClickListener(item -> {
                    togglePerformance.run();
                    return true;
                });
        popup.getMenu().add(R.string.stream_menu_settings)
                .setOnMenuItemClickListener(item -> {
                    openSettings.run();
                    return true;
                });
        popup.show();
        return true;
    }

    @Override
    public boolean onTouchEvent(MotionEvent event) {
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                if (!isEnabled()) {
                    return false;
                }
                pointerId = event.getPointerId(0);
                startTouchX = event.getRawX();
                startTouchY = event.getRawY();
                startViewX = getX();
                startViewY = getY();
                setPressed(true);
                return true;
            case MotionEvent.ACTION_MOVE:
                if (pointerId == event.getPointerId(0)) {
                    float dx = event.getRawX() - startTouchX;
                    float dy = event.getRawY() - startTouchY;
                    if (dragging || Math.abs(dx) > touchSlop || Math.abs(dy) > touchSlop) {
                        dragging = true;
                        setPressed(false);
                        setX(Math.max(dragBounds.left, Math.min(dragBounds.right, startViewX + dx)));
                        setY(Math.max(dragBounds.top, Math.min(dragBounds.bottom, startViewY + dy)));
                    }
                }
                return true;
            case MotionEvent.ACTION_POINTER_UP:
                if (pointerId == event.getPointerId(event.getActionIndex())) {
                    finishTouch(false);
                }
                return true;
            case MotionEvent.ACTION_UP:
                finishTouch(true);
                return true;
            case MotionEvent.ACTION_CANCEL:
                finishTouch(false);
                return true;
            default:
                return true;
        }
    }

    private void finishTouch(boolean allowClick) {
        boolean click = allowClick && pointerId != MotionEvent.INVALID_POINTER_ID && !dragging;
        if (dragging) {
            dockedRight = getX() >= dragBounds.exactCenterX();
            if (dragBounds.height() > 0) {
                dockHeight = (getY() - dragBounds.top) / dragBounds.height();
            }
            dragging = false;
            placeAtDock();
        }
        pointerId = MotionEvent.INVALID_POINTER_ID;
        setPressed(false);
        if (click) {
            performClick();
        }
    }

    private void updateDragBounds() {
        if (layoutParent == null || getWidth() == 0 || getHeight() == 0) {
            return;
        }

        int left = layoutParent.getPaddingLeft();
        int top = layoutParent.getPaddingTop();
        int right = layoutParent.getWidth() - layoutParent.getPaddingRight() - getWidth();
        int bottom = layoutParent.getHeight() - layoutParent.getPaddingBottom() - getHeight();

        // Game can draw behind a notch. Keep the touch target inside the usable part of the window.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            WindowInsets insets = getRootWindowInsets();
            DisplayCutout cutout = insets == null ? null : insets.getDisplayCutout();
            if (cutout != null) {
                layoutParent.getLocationInWindow(parentLocation);
                left = Math.max(left, cutout.getSafeInsetLeft() - parentLocation[0]);
                top = Math.max(top, cutout.getSafeInsetTop() - parentLocation[1]);
                right = Math.min(right, getRootView().getWidth() - cutout.getSafeInsetRight()
                        - parentLocation[0] - getWidth());
                bottom = Math.min(bottom, getRootView().getHeight() - cutout.getSafeInsetBottom()
                        - parentLocation[1] - getHeight());
            }
        }

        dragBounds.set(left, top, Math.max(left, right), Math.max(top, bottom));
        if (!dragging) {
            placeAtDock();
        }
    }

    private void placeAtDock() {
        setX(dockedRight ? dragBounds.right : dragBounds.left);
        setY(dragBounds.top + dockHeight * dragBounds.height());
    }

    @Override
    protected void onLayout(boolean changed, int left, int top, int right, int bottom) {
        super.onLayout(changed, left, top, right, bottom);
        updateDragBounds();
    }

    @Override
    public WindowInsets onApplyWindowInsets(WindowInsets insets) {
        updateDragBounds();
        return super.onApplyWindowInsets(insets);
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        layoutParent = (ViewGroup) getParent();
        layoutParent.addOnLayoutChangeListener(parentLayoutListener);
        updateDragBounds();
    }

    @Override
    protected void onDetachedFromWindow() {
        finishTouch(false);
        dismissPopup();
        layoutParent.removeOnLayoutChangeListener(parentLayoutListener);
        layoutParent = null;
        super.onDetachedFromWindow();
    }

    @Override
    protected void onVisibilityChanged(View changedView, int visibility) {
        super.onVisibilityChanged(changedView, visibility);
        if (visibility != VISIBLE) {
            if (layoutParent != null && pointerId != MotionEvent.INVALID_POINTER_ID) {
                finishTouch(false);
            }
            dismissPopup();
        }
    }

    private void dismissPopup() {
        if (popup != null) {
            popup.dismiss();
        }
    }

    @Override
    protected Parcelable onSaveInstanceState() {
        Bundle state = new Bundle();
        state.putParcelable("viewState", super.onSaveInstanceState());
        state.putBoolean("right", dockedRight);
        state.putFloat("height", dockHeight);
        return state;
    }

    @Override
    protected void onRestoreInstanceState(Parcelable state) {
        if (state instanceof Bundle) {
            Bundle savedState = (Bundle) state;
            dockedRight = savedState.getBoolean("right", true);
            dockHeight = savedState.getFloat("height", 0.5f);
            state = savedState.getParcelable("viewState");
        }
        super.onRestoreInstanceState(state);
        updateDragBounds();
    }
}
