package com.winlator.widget;

import android.content.Context;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.StateListDrawable;
import android.view.InputDevice;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;

import com.winlator.core.AppUtils;
import com.winlator.math.Mathf;
import com.winlator.math.XForm;
import com.winlator.renderer.GLRenderer;
import com.winlator.renderer.ViewTransformation;
import com.winlator.winhandler.MouseEventFlags;
import com.winlator.winhandler.WinHandler;
import com.winlator.xserver.Pointer;
import com.winlator.xserver.XServer;

public class TouchpadView extends View implements View.OnCapturedPointerListener {
    private static final byte MAX_FINGERS = 4;
    private static final short MAX_TWO_FINGERS_SCROLL_DISTANCE = 350;
    public static final byte MAX_TAP_TRAVEL_DISTANCE = 10;
    public static final short MAX_TAP_MILLISECONDS = 200;
    public static final float CURSOR_ACCELERATION = 1.5f;
    public static final byte CURSOR_ACCELERATION_THRESHOLD = 6;
    private final Finger[] fingers = new Finger[MAX_FINGERS];
    private byte numFingers = 0;
    private float sensitivity = 1.0f;
    private Finger mouseMoveFinger = null;
    private boolean pointerButtonLeftEnabled = true;
    private boolean pointerButtonRightEnabled = true;
    private boolean moveCursorToTouchpoint = false;
    private Finger fingerPointerButtonLeft;
    private Finger fingerPointerButtonRight;
    private float scrollAccumY = 0;
    private boolean scrolling = false;
    private final XServer xServer;
    private Runnable fourFingersTapCallback;
    private final float[] xform = XForm.getInstance();
    // Windroid gestures: long press = right click, pinch = zoom in/out.
    public static final short LONG_PRESS_MILLISECONDS = 600;
    private boolean longPressRightClick = false;
    private boolean pinchZoom = false;
    private boolean pinching = false;
    private float pinchBaseZoom = 1.0f;
    private Finger longPressFinger = null;
    private final Runnable longPressAction = this::onLongPress;
    // Windroid: three-finger tap (keyboard / tools), double tap and drag (drag with the left button held).
    private Runnable threeFingersTapCallback;
    private boolean doubleTapDrag = false;
    private long lastTapUpTime = 0;
    private float lastTapRawX, lastTapRawY;
    private Finger dragFinger = null;
    private boolean dragHolding = false;

    public TouchpadView(Context context, XServer xServer, boolean capturePointerOnExternalMouse) {
        super(context);
        this.xServer = xServer;
        setLayoutParams(new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        setBackground(createTransparentBackground());
        setClickable(true);
        setFocusable(true);
        setFocusableInTouchMode(capturePointerOnExternalMouse);
        updateXform(AppUtils.getScreenWidth(), AppUtils.getScreenHeight(), xServer.screenInfo.width, xServer.screenInfo.height);

        if (capturePointerOnExternalMouse) {
            setOnCapturedPointerListener(this);
            setOnClickListener(view -> {
                if (requestFocus()) requestPointerCapture();
            });
        }
    }

    private static StateListDrawable createTransparentBackground() {
        StateListDrawable stateListDrawable = new StateListDrawable();
        ColorDrawable focusedDrawable = new ColorDrawable(Color.TRANSPARENT);
        ColorDrawable defaultDrawable = new ColorDrawable(Color.TRANSPARENT);

        stateListDrawable.addState(new int[]{android.R.attr.state_focused}, focusedDrawable);
        stateListDrawable.addState(new int[0], defaultDrawable);
        return stateListDrawable;
    }

    @Override
    protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        super.onSizeChanged(w, h, oldw, oldh);
        updateXform(w, h, xServer.screenInfo.width, xServer.screenInfo.height);
    }

    private void updateXform(int outerWidth, int outerHeight, int innerWidth, int innerHeight) {
        ViewTransformation viewTransformation = new ViewTransformation();
        viewTransformation.update(outerWidth, outerHeight, innerWidth, innerHeight);

        float invAspect = 1.0f / viewTransformation.aspect;
        if (!xServer.getRenderer().isFullscreen()) {
            XForm.makeTranslation(xform, -viewTransformation.viewOffsetX, -viewTransformation.viewOffsetY);
            XForm.scale(xform, invAspect, invAspect);
        }
        else XForm.makeScale(xform, invAspect, invAspect);
    }

    private class Finger {
        private int x;
        private int y;
        private final int startX;
        private final int startY;
        private int lastX;
        private int lastY;
        private final long touchTime;
        private float rawX, rawY;
        private final float rawStartX, rawStartY;
        private boolean longPressed = false;
        private boolean secondTap = false;
        // The zoom in effect when the finger landed: the screen point under the finger is mapped
        // through it, so touching works the same when zoomed in.
        private final float zoom, offsetX, offsetY;

        public Finger(float x, float y) {
            GLRenderer renderer = xServer.getRenderer();
            zoom = renderer != null ? renderer.lastZoom : 1.0f;
            offsetX = renderer != null ? renderer.lastOffsetX : 0;
            offsetY = renderer != null ? renderer.lastOffsetY : 0;
            float[] transformedPoint = toScreen(x, y);
            this.x = this.startX = this.lastX = (int)transformedPoint[0];
            this.y = this.startY = this.lastY = (int)transformedPoint[1];
            rawX = rawStartX = x;
            rawY = rawStartY = y;
            touchTime = System.currentTimeMillis();
        }

        private float[] toScreen(float x, float y) {
            float[] p = XForm.transformPoint(xform, x, y);
            if (zoom != 1.0f) {
                p[0] = (p[0] + offsetX) / zoom;
                p[1] = (p[1] + offsetY) / zoom;
            }
            return p;
        }

        public void update(float x, float y) {
            lastX = this.x;
            lastY = this.y;
            float[] transformedPoint = toScreen(x, y);
            this.x = (int)transformedPoint[0];
            this.y = (int)transformedPoint[1];
            rawX = x;
            rawY = y;
        }

        private int deltaX() {
            float dx = (x - lastX) * sensitivity;
            if (Math.abs(dx) > CURSOR_ACCELERATION_THRESHOLD) {
                dx *= CURSOR_ACCELERATION;
            }
            return Mathf.roundPoint(dx);
        }

        private int deltaY() {
            float dy = (y - lastY) * sensitivity;
            if (Math.abs(dy) > CURSOR_ACCELERATION_THRESHOLD) {
                dy *= CURSOR_ACCELERATION;
            }
            return Mathf.roundPoint(dy);
        }

        private boolean isTap() {
            return (System.currentTimeMillis() - touchTime) < MAX_TAP_MILLISECONDS && travelDistance() < MAX_TAP_TRAVEL_DISTANCE;
        }

        private float travelDistance() {
            return (float)Math.hypot(x - startX, y - startY);
        }
    }

    @Override
    public boolean onTouchEvent(MotionEvent event) {
        int actionIndex = event.getActionIndex();
        int pointerId = event.getPointerId(actionIndex);
        int actionMasked = event.getActionMasked();
        if (pointerId >= MAX_FINGERS) return true;

        switch (actionMasked) {
            case MotionEvent.ACTION_DOWN:
            case MotionEvent.ACTION_POINTER_DOWN:
                if (event.isFromSource(InputDevice.SOURCE_MOUSE)) return true;
                scrollAccumY = 0;
                scrolling = false;
                fingers[pointerId] = new Finger(event.getX(actionIndex), event.getY(actionIndex));
                numFingers++;
                removeCallbacks(longPressAction);
                longPressFinger = null;
                if (numFingers == 1 && doubleTapDrag && com.windroid.engine.input.GestureLogic.isSecondTap(lastTapUpTime, lastTapRawX, lastTapRawY,
                        System.currentTimeMillis(), event.getX(actionIndex), event.getY(actionIndex), MAX_TAP_TRAVEL_DISTANCE * 3 * getResources().getDisplayMetrics().density)) {
                    // A second touch right after a tap: lifting quickly is a double click, moving drags.
                    fingers[pointerId].secondTap = true;
                    dragFinger = fingers[pointerId];
                }
                else if (numFingers == 1 && longPressRightClick) {
                    longPressFinger = fingers[pointerId];
                    postDelayed(longPressAction, LONG_PRESS_MILLISECONDS);
                }
                if (numFingers > 1 && dragFinger != null) endDrag();
                if (numFingers == 2) {
                    pinching = false;
                    GLRenderer renderer = xServer.getRenderer();
                    pinchBaseZoom = renderer != null ? renderer.getMagnifierZoom() : 1.0f;
                }
                // Windroid: in touch-point mode the cursor jumps to the finger as soon as it lands.
                if (moveCursorToTouchpoint && numFingers == 1 && isEnabled()) {
                    xServer.injectPointerMove(fingers[pointerId].x, fingers[pointerId].y);
                }
                break;
            case MotionEvent.ACTION_MOVE:
                if (event.isFromSource(InputDevice.SOURCE_MOUSE)) {
                    float[] transformedPoint = XForm.transformPoint(xform, event.getX(), event.getY());
                    if (isEnabled()) xServer.injectPointerMove((int)transformedPoint[0], (int)transformedPoint[1]);
                }
                else {
                    for (byte i = 0; i < MAX_FINGERS; i++) {
                        if (fingers[i] != null) {
                            int pointerIndex = event.findPointerIndex(i);
                            if (pointerIndex >= 0) {
                                fingers[i].update(event.getX(pointerIndex), event.getY(pointerIndex));
                                handleFingerMove(fingers[i]);
                            }
                            else {
                                handleFingerUp(fingers[i]);
                                fingers[i] = null;
                                numFingers--;
                            }
                        }
                    }
                }
                break;
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_POINTER_UP:
                if (fingers[pointerId] != null) {
                    fingers[pointerId].update(event.getX(actionIndex), event.getY(actionIndex));
                    handleFingerUp(fingers[pointerId]);
                    fingers[pointerId] = null;
                    numFingers--;
                }
                break;
            case MotionEvent.ACTION_CANCEL:
                for (byte i = 0; i < MAX_FINGERS; i++) fingers[i] = null;
                numFingers = 0;
                endDrag();
                removeCallbacks(longPressAction);
                longPressFinger = null;
                pinching = false;
                break;
        }

        return true;
    }

    private void endDrag() {
        if (dragHolding && xServer.pointer.isButtonPressed(Pointer.Button.BUTTON_LEFT)) xServer.injectPointerButtonRelease(Pointer.Button.BUTTON_LEFT);
        dragHolding = false;
        dragFinger = null;
    }

    private void handleFingerUp(Finger finger1) {
        if (finger1 == dragFinger) {
            boolean wasDragging = dragHolding;
            endDrag();
            if (wasDragging) { lastTapUpTime = 0; return; }
        }
        if (finger1 == longPressFinger) {
            removeCallbacks(longPressAction);
            longPressFinger = null;
        }
        if (pinching) {
            if (numFingers <= 1) pinching = false;
            releasePointerButtonLeft(finger1);
            return;
        }
        switch (numFingers) {
            case 1:
                if (finger1.isTap() && !finger1.longPressed) {
                    if (moveCursorToTouchpoint) xServer.injectPointerMove(finger1.x, finger1.y);
                    pressPointerButtonLeft(finger1);
                    // A double click ends the sequence; a single tap may start "double tap and drag".
                    if (finger1.secondTap) lastTapUpTime = 0;
                    else {
                        lastTapUpTime = System.currentTimeMillis();
                        lastTapRawX = finger1.rawX;
                        lastTapRawY = finger1.rawY;
                    }
                }
                break;
            case 3:
                if (threeFingersTapCallback != null && finger1.isTap()) {
                    for (byte i = 0; i < MAX_FINGERS; i++) {
                        if (fingers[i] != null && fingers[i] != finger1 && fingers[i].travelDistance() >= MAX_TAP_TRAVEL_DISTANCE) return;
                    }
                    threeFingersTapCallback.run();
                }
                break;
            case 2:
                Finger finger2 = findSecondFinger(finger1);
                if (finger2 != null && finger1.isTap()) pressPointerButtonRight(finger1);
                break;
            case 4:
                if (fourFingersTapCallback != null) {
                    for (byte i = 0; i < 4; i++) {
                        if (fingers[i] != null && !fingers[i].isTap()) return;
                    }
                    fourFingersTapCallback.run();
                }
                break;
        }

        releasePointerButtonLeft(finger1);
        releasePointerButtonRight(finger1);
    }

    private void handleFingerMove(Finger finger1) {
        if (!isEnabled()) return;
        boolean skipPointerMove = false;

        if (finger1 == dragFinger && numFingers == 1) {
            if (!dragHolding && finger1.travelDistance() >= MAX_TAP_TRAVEL_DISTANCE && pointerButtonLeftEnabled &&
                !xServer.pointer.isButtonPressed(Pointer.Button.BUTTON_LEFT)) {
                // Double tap and drag: the button goes down where the finger landed, then the pointer follows.
                if (moveCursorToTouchpoint) xServer.injectPointerMove(finger1.startX, finger1.startY);
                xServer.injectPointerButtonPress(Pointer.Button.BUTTON_LEFT);
                dragHolding = true;
                performHapticFeedback(android.view.HapticFeedbackConstants.VIRTUAL_KEY);
            }
        }

        if (longPressFinger != null && longPressFinger.travelDistance() >= MAX_TAP_TRAVEL_DISTANCE * 2) {
            removeCallbacks(longPressAction);
            longPressFinger = null;
        }
        if (pinching) {
            Finger other = findSecondFinger(finger1);
            if (other != null) updatePinch(finger1, other);
            return;
        }

        Finger finger2 = numFingers == 2 ? findSecondFinger(finger1) : null;
        if (finger2 != null && pinchZoom && !scrolling && !xServer.pointer.isButtonPressed(Pointer.Button.BUTTON_LEFT) && updatePinch(finger1, finger2)) {
            return;
        }
        if (finger2 != null) {
            final float resolutionScale = 1000.0f / Math.min(xServer.screenInfo.width, xServer.screenInfo.height);
            float currDistance = (float)Math.hypot(finger1.x - finger2.x, finger1.y - finger2.y) * resolutionScale;

            if (currDistance < MAX_TWO_FINGERS_SCROLL_DISTANCE) {
                scrollAccumY += ((finger1.y + finger2.y) * 0.5f) - (finger1.lastY + finger2.lastY) * 0.5f;

                if (scrollAccumY < -100) {
                    xServer.injectPointerButtonPress(Pointer.Button.BUTTON_SCROLL_DOWN);
                    xServer.injectPointerButtonRelease(Pointer.Button.BUTTON_SCROLL_DOWN);
                    scrollAccumY = 0;
                    scrolling = true;
                }
                else if (scrollAccumY > 100) {
                    xServer.injectPointerButtonPress(Pointer.Button.BUTTON_SCROLL_UP);
                    xServer.injectPointerButtonRelease(Pointer.Button.BUTTON_SCROLL_UP);
                    scrollAccumY = 0;
                    scrolling = true;
                }
                if (!pinchZoom || Math.abs(scrollAccumY) > 30) scrolling = true;
            }
            else if (currDistance >= MAX_TWO_FINGERS_SCROLL_DISTANCE && !xServer.pointer.isButtonPressed(Pointer.Button.BUTTON_LEFT) &&
                     finger2.travelDistance() < MAX_TAP_TRAVEL_DISTANCE) {
                pressPointerButtonLeft(finger1);
                skipPointerMove = true;
            }
        }

        if (!scrolling && numFingers <= 2 && !skipPointerMove) {
            if (moveCursorToTouchpoint && numFingers == 1) {
                xServer.injectPointerMove(finger1.x, finger1.y);
            }
            else {
                int dx = finger1.deltaX();
                int dy = finger1.deltaY();

                WinHandler winHandler = xServer.getWinHandler();
                if (xServer.isRelativeMouseMovement()) {
                    winHandler.mouseEvent(MouseEventFlags.MOVE, dx, dy, 0);
                }
                else xServer.injectPointerMoveDelta(dx, dy);
            }
        }
    }

    private void onLongPress() {
        Finger f = longPressFinger;
        longPressFinger = null;
        if (f == null || numFingers != 1 || f.travelDistance() >= MAX_TAP_TRAVEL_DISTANCE * 2 || !isEnabled() || !pointerButtonRightEnabled) return;
        if (moveCursorToTouchpoint) xServer.injectPointerMove(f.x, f.y);
        performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS);
        xServer.injectPointerButtonPress(Pointer.Button.BUTTON_RIGHT);
        postDelayed(() -> xServer.injectPointerButtonRelease(Pointer.Button.BUTTON_RIGHT), 30);
        f.longPressed = true;
    }

    /** Two fingers moving apart or together zoom in/out (1x-3x). Returns true while pinching. */
    private boolean updatePinch(Finger a, Finger b) {
        float startDistance = (float)Math.hypot(a.rawStartX - b.rawStartX, a.rawStartY - b.rawStartY);
        float distance = (float)Math.hypot(a.rawX - b.rawX, a.rawY - b.rawY);
        if (startDistance < 1) return false;
        float ratio = distance / startDistance;
        if (!pinching) {
            float minMove = MAX_TAP_TRAVEL_DISTANCE * 3 * getResources().getDisplayMetrics().density;
            float movedA = (float)Math.hypot(a.rawX - a.rawStartX, a.rawY - a.rawStartY);
            float movedB = (float)Math.hypot(b.rawX - b.rawStartX, b.rawY - b.rawStartY);
            if (movedA < minMove || movedB < minMove || Math.abs(ratio - 1.0f) < 0.25f) return false;
            pinching = true;
        }
        GLRenderer renderer = xServer.getRenderer();
        if (renderer != null) {
            float zoom = Mathf.clamp(pinchBaseZoom * ratio, 1.0f, 3.0f);
            if (zoom < 1.08f) zoom = 1.0f;
            renderer.setMagnifierZoom(zoom);
        }
        return true;
    }

    public void setThreeFingersTapCallback(Runnable callback) {
        this.threeFingersTapCallback = callback;
    }

    public void setDoubleTapDrag(boolean enabled) {
        this.doubleTapDrag = enabled;
    }

    public float getSensitivity() {
        return sensitivity;
    }

    public void setLongPressRightClick(boolean enabled) {
        this.longPressRightClick = enabled;
    }

    public void setPinchZoom(boolean enabled) {
        this.pinchZoom = enabled;
    }

    public void mouseMove(float x, float y, int action) {
        switch (action) {
            case MotionEvent.ACTION_DOWN:
                mouseMoveFinger = new Finger(x, y);
                break;
            case MotionEvent.ACTION_MOVE:
                if (mouseMoveFinger != null) {
                    mouseMoveFinger.update(x, y);
                    handleFingerMove(mouseMoveFinger);
                }
                break;
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                mouseMoveFinger = null;
                break;
        }
    }

    private Finger findSecondFinger(Finger finger) {
        for (byte i = 0; i < MAX_FINGERS; i++) {
            if (fingers[i] != null && fingers[i] != finger) return fingers[i];
        }
        return null;
    }

    private void pressPointerButtonLeft(Finger finger) {
        if (isEnabled() && pointerButtonLeftEnabled && !xServer.pointer.isButtonPressed(Pointer.Button.BUTTON_LEFT)) {
            xServer.injectPointerButtonPress(Pointer.Button.BUTTON_LEFT);
            fingerPointerButtonLeft = finger;
        }
    }

    private void pressPointerButtonRight(Finger finger) {
        if (isEnabled() && pointerButtonRightEnabled && !xServer.pointer.isButtonPressed(Pointer.Button.BUTTON_RIGHT)) {
            xServer.injectPointerButtonPress(Pointer.Button.BUTTON_RIGHT);
            fingerPointerButtonRight = finger;
        }
    }

    private void releasePointerButtonLeft(final Finger finger) {
        if (isEnabled() && pointerButtonLeftEnabled && finger == fingerPointerButtonLeft && xServer.pointer.isButtonPressed(Pointer.Button.BUTTON_LEFT)) {
            postDelayed(() -> {
                xServer.injectPointerButtonRelease(Pointer.Button.BUTTON_LEFT);
                fingerPointerButtonLeft = null;
            }, 30);
        }
    }

    private void releasePointerButtonRight(final Finger finger) {
        if (isEnabled() && pointerButtonRightEnabled && finger == fingerPointerButtonRight && xServer.pointer.isButtonPressed(Pointer.Button.BUTTON_RIGHT)) {
            postDelayed(() -> {
                xServer.injectPointerButtonRelease(Pointer.Button.BUTTON_RIGHT);
                fingerPointerButtonRight = null;
            }, 30);
        }
    }

    public void setSensitivity(float sensitivity) {
        this.sensitivity = sensitivity;
    }

    public boolean isPointerButtonLeftEnabled() {
        return pointerButtonLeftEnabled;
    }

    public void setPointerButtonLeftEnabled(boolean pointerButtonLeftEnabled) {
        this.pointerButtonLeftEnabled = pointerButtonLeftEnabled;
    }

    public boolean isPointerButtonRightEnabled() {
        return pointerButtonRightEnabled;
    }

    public void setPointerButtonRightEnabled(boolean pointerButtonRightEnabled) {
        this.pointerButtonRightEnabled = pointerButtonRightEnabled;
    }

    public void setFourFingersTapCallback(Runnable fourFingersTapCallback) {
        this.fourFingersTapCallback = fourFingersTapCallback;
    }

    public boolean isMoveCursorToTouchpoint() {
        return moveCursorToTouchpoint;
    }

    public void setMoveCursorToTouchpoint(boolean moveCursorToTouchpoint) {
        this.moveCursorToTouchpoint = moveCursorToTouchpoint;
    }

    public boolean onExternalMouseEvent(MotionEvent event) {
        boolean handled = false;
        if (isEnabled() && event.isFromSource(InputDevice.SOURCE_MOUSE)) {
            int actionButton = event.getActionButton();
            switch (event.getAction()) {
                case MotionEvent.ACTION_BUTTON_PRESS:
                    if (actionButton == MotionEvent.BUTTON_PRIMARY) {
                        xServer.injectPointerButtonPress(Pointer.Button.BUTTON_LEFT);
                    }
                    else if (actionButton == MotionEvent.BUTTON_SECONDARY) {
                        xServer.injectPointerButtonPress(Pointer.Button.BUTTON_RIGHT);
                    }
                    handled = true;
                    break;
                case MotionEvent.ACTION_BUTTON_RELEASE:
                    if (actionButton == MotionEvent.BUTTON_PRIMARY) {
                        xServer.injectPointerButtonRelease(Pointer.Button.BUTTON_LEFT);
                    }
                    else if (actionButton == MotionEvent.BUTTON_SECONDARY) {
                        xServer.injectPointerButtonRelease(Pointer.Button.BUTTON_RIGHT);
                    }
                    handled = true;
                    break;
                case MotionEvent.ACTION_HOVER_MOVE:
                    float[] transformedPoint = XForm.transformPoint(xform, event.getX(), event.getY());
                    xServer.injectPointerMove((int)transformedPoint[0], (int)transformedPoint[1]);
                    handled = true;
                    break;
                case MotionEvent.ACTION_SCROLL:
                    float scrollY = event.getAxisValue(MotionEvent.AXIS_VSCROLL);
                    if (scrollY <= -1.0f) {
                        xServer.injectPointerButtonPress(Pointer.Button.BUTTON_SCROLL_DOWN);
                        xServer.injectPointerButtonRelease(Pointer.Button.BUTTON_SCROLL_DOWN);
                    }
                    else if (scrollY >= 1.0f) {
                        xServer.injectPointerButtonPress(Pointer.Button.BUTTON_SCROLL_UP);
                        xServer.injectPointerButtonRelease(Pointer.Button.BUTTON_SCROLL_UP);
                    }
                    handled = true;
                    break;
            }
        }
        return handled;
    }

    public float[] computeDeltaPoint(float lastX, float lastY, float x, float y) {
        final float[] result = {0, 0};

        XForm.transformPoint(xform, lastX, lastY, result);
        lastX = result[0];
        lastY = result[1];

        XForm.transformPoint(xform, x, y, result);
        x = result[0];
        y = result[1];

        result[0] = x - lastX;
        result[1] = y - lastY;
        return result;
    }

    @Override
    public boolean onCapturedPointer(View view, MotionEvent event) {
        if (event.getAction() == MotionEvent.ACTION_MOVE) {
            float dx = event.getX() * sensitivity;
            if (Math.abs(dx) > CURSOR_ACCELERATION_THRESHOLD) dx *= CURSOR_ACCELERATION;

            float dy = event.getY() * sensitivity;
            if (Math.abs(dy) > CURSOR_ACCELERATION_THRESHOLD) dy *= CURSOR_ACCELERATION;

            xServer.injectPointerMoveDelta(Mathf.roundPoint(dx), Mathf.roundPoint(dy));
            return true;
        }
        else {
            event.setSource(event.getSource() | InputDevice.SOURCE_MOUSE);
            return onExternalMouseEvent(event);
        }
    }
}
