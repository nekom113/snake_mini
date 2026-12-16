package com.alice.snake;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Shader;
import android.os.Bundle;
import android.view.MotionEvent;
import android.view.View;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityManager;
import android.view.accessibility.AccessibilityNodeInfo;
import android.view.accessibility.AccessibilityNodeProvider;
import android.widget.Button;

/**
 * Крестовина из четырёх одинаковых секторов. Форма как у круглой крестовины,
 * цвета — зелёные, в тон змейке.
 */
public class DpadView extends View {

    public interface Listener {
        void onDirection(int direction);
    }

    private static final int[] DIRS = {
            SnakeView.DIR_UP, SnakeView.DIR_RIGHT, SnakeView.DIR_DOWN, SnakeView.DIR_LEFT
    };
    private static final float[] CENTERS = {270f, 0f, 90f, 180f};
    private static final String[] LABELS = {"Вверх", "Вправо", "Вниз", "Влево"};
    private static final float SWEEP = 84f;

    private static final int LIGHT = Color.rgb(165, 214, 167);
    private static final int MID = Color.rgb(76, 175, 80);
    private static final int BASE = Color.rgb(46, 125, 50);
    private static final int PRESSED_LIGHT = Color.rgb(220, 237, 200);
    private static final int PRESSED_MID = Color.rgb(139, 195, 74);

    private final Path[] paths = new Path[4];
    private final Rect[] bounds = new Rect[4];
    private final Paint fillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint edgePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint chevronPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF oval = new RectF();

    private Listener listener;
    private float cx, cy, outer, inner, corner, chevron;
    private int pressed = -1;
    private int lastFired = -1;
    private int hovered = -1;
    private Provider provider;

    public DpadView(Context context) {
        super(context);
        for (int i = 0; i < 4; i++) {
            paths[i] = new Path();
            bounds[i] = new Rect();
        }
        fillPaint.setStyle(Paint.Style.FILL);
        edgePaint.setStyle(Paint.Style.STROKE);
        edgePaint.setColor(Color.rgb(27, 94, 32));
        chevronPaint.setStyle(Paint.Style.STROKE);
        chevronPaint.setStrokeCap(Paint.Cap.ROUND);
        chevronPaint.setStrokeJoin(Paint.Join.ROUND);
        chevronPaint.setColor(Color.WHITE);
        setClickable(true);
        setFocusable(true);
        setContentDescription("Крестовина");
    }

    public void setOnDirectionListener(Listener listener) {
        this.listener = listener;
    }

    @Override
    protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        int wMode = MeasureSpec.getMode(widthMeasureSpec);
        int hMode = MeasureSpec.getMode(heightMeasureSpec);
        int w = MeasureSpec.getSize(widthMeasureSpec);
        int h = MeasureSpec.getSize(heightMeasureSpec);
        int size;
        if (wMode == MeasureSpec.EXACTLY && hMode == MeasureSpec.EXACTLY) {
            size = Math.min(w, h);
        } else if (wMode == MeasureSpec.EXACTLY) {
            size = w;
        } else if (hMode == MeasureSpec.EXACTLY) {
            size = h;
        } else {
            size = Math.round(260f * getResources().getDisplayMetrics().density);
        }
        setMeasuredDimension(size, size);
    }

    @Override
    protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        rebuild(w, h);
    }

    private void rebuild(int w, int h) {
        float size = Math.min(w, h);
        cx = w / 2f;
        cy = h / 2f;
        outer = size * 0.46f;
        inner = size * 0.125f;
        corner = (outer - inner) * 0.15f;
        chevron = (outer - inner) * 0.20f;
        edgePaint.setStrokeWidth(Math.max(1f, size * 0.005f));
        chevronPaint.setStrokeWidth(Math.max(2f, (outer - inner) * 0.065f));
        RectF box = new RectF();
        for (int i = 0; i < 4; i++) {
            buildSector(paths[i], CENTERS[i]);
            paths[i].computeBounds(box, true);
            bounds[i].set(Math.round(box.left), Math.round(box.top),
                    Math.round(box.right), Math.round(box.bottom));
        }
    }

    private void buildSector(Path path, float center) {
        path.rewind();
        float start = center - SWEEP / 2f;
        float end = center + SWEEP / 2f;
        float dOut = (float) Math.toDegrees(Math.asin(corner / (outer - corner)));
        float dIn = (float) Math.toDegrees(Math.asin(corner / (inner + corner)));
        float[] a = new float[2];
        float[] b = new float[2];

        oval.set(cx - outer, cy - outer, cx + outer, cy + outer);
        path.arcTo(oval, start + dOut, (end - dOut) - (start + dOut));

        pointOnRing(a, outer, end - dOut);
        pointOnRay(b, outer - corner, end, dOut);
        addFillet(path, outer - corner, end - dOut, a, b);

        pointOnRay(a, inner + corner, end, dIn);
        pointOnRing(b, inner, end - dIn);
        addFillet(path, inner + corner, end - dIn, a, b);

        oval.set(cx - inner, cy - inner, cx + inner, cy + inner);
        path.arcTo(oval, end - dIn, (start + dIn) - (end - dIn));

        pointOnRing(a, inner, start + dIn);
        pointOnRay(b, inner + corner, start, dIn);
        addFillet(path, inner + corner, start + dIn, a, b);

        pointOnRay(a, outer - corner, start, dOut);
        pointOnRing(b, outer, start + dOut);
        addFillet(path, outer - corner, start + dOut, a, b);
        path.close();
    }

    private void pointOnRing(float[] out, float ring, float angleDeg) {
        double rad = Math.toRadians(angleDeg);
        out[0] = cx + ring * (float) Math.cos(rad);
        out[1] = cy + ring * (float) Math.sin(rad);
    }

    private void pointOnRay(float[] out, float filletRadius, float rayDeg, float deltaDeg) {
        float proj = filletRadius * (float) Math.cos(Math.toRadians(deltaDeg));
        double ray = Math.toRadians(rayDeg);
        out[0] = cx + proj * (float) Math.cos(ray);
        out[1] = cy + proj * (float) Math.sin(ray);
    }

    /** Скругление угла: дуга радиуса corner от точки a к точке b вокруг центра на filletRadius. */
    private void addFillet(Path path, float filletRadius, float filletAngle, float[] a, float[] b) {
        double rad = Math.toRadians(filletAngle);
        float fx = cx + filletRadius * (float) Math.cos(rad);
        float fy = cy + filletRadius * (float) Math.sin(rad);
        float startA = (float) Math.toDegrees(Math.atan2(a[1] - fy, a[0] - fx));
        float endA = (float) Math.toDegrees(Math.atan2(b[1] - fy, b[0] - fx));
        oval.set(fx - corner, fy - corner, fx + corner, fy + corner);
        path.arcTo(oval, startA, clockwise(startA, endA));
    }

    private static float clockwise(float from, float to) {
        return (to - from + 360f) % 360f;
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        if (outer <= 0f) return;
        for (int i = 0; i < 4; i++) {
            boolean down = DIRS[i] == pressed;
            double rad = Math.toRadians(CENTERS[i]);
            float gx = cx + outer * (float) Math.cos(rad);
            float gy = cy + outer * (float) Math.sin(rad);
            fillPaint.setShader(new RadialGradient(
                    gx, gy, Math.max(1f, outer - inner),
                    down ? new int[]{PRESSED_LIGHT, PRESSED_MID, MID}
                            : new int[]{LIGHT, MID, BASE},
                    new float[]{0f, 0.42f, 1f},
                    Shader.TileMode.CLAMP));
            canvas.drawPath(paths[i], fillPaint);
            canvas.drawPath(paths[i], edgePaint);
            drawChevron(canvas, CENTERS[i]);
        }
    }

    private void drawChevron(Canvas canvas, float centerDeg) {
        double rad = Math.toRadians(centerDeg);
        float fx = (float) Math.cos(rad);
        float fy = (float) Math.sin(rad);
        float px = -fy;
        float py = fx;
        float mid = (inner + outer) / 2f;
        float tipX = cx + mid * fx + fx * chevron * 0.05f;
        float tipY = cy + mid * fy + fy * chevron * 0.05f;
        float back = chevron * 1.15f;
        float wing = chevron * 0.9f;
        canvas.drawLine(tipX - fx * back + px * wing, tipY - fy * back + py * wing, tipX, tipY, chevronPaint);
        canvas.drawLine(tipX - fx * back - px * wing, tipY - fy * back - py * wing, tipX, tipY, chevronPaint);
    }

    private int directionAt(float x, float y) {
        float dx = x - cx;
        float dy = y - cy;
        float dist = (float) Math.hypot(dx, dy);
        float slop = (outer - inner) * 0.08f;
        if (dist < inner - slop || dist > outer + slop) return -1;
        double ang = Math.toDegrees(Math.atan2(dy, dx));
        if (ang < 0) ang += 360;
        if (ang >= 315 || ang < 45) return SnakeView.DIR_RIGHT;
        if (ang < 135) return SnakeView.DIR_DOWN;
        if (ang < 225) return SnakeView.DIR_LEFT;
        return SnakeView.DIR_UP;
    }

    @Override
    public boolean onTouchEvent(MotionEvent event) {
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
            case MotionEvent.ACTION_MOVE: {
                int dir = directionAt(event.getX(), event.getY());
                if (dir != pressed) {
                    pressed = dir;
                    invalidate();
                }
                if (dir >= 0 && dir != lastFired) {
                    lastFired = dir;
                    if (listener != null) listener.onDirection(dir);
                }
                return true;
            }
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                pressed = -1;
                lastFired = -1;
                invalidate();
                return true;
            default:
                return super.onTouchEvent(event);
        }
    }

    @Override
    public boolean dispatchHoverEvent(MotionEvent event) {
        if (provider != null && provider.onHover(event)) return true;
        return super.dispatchHoverEvent(event);
    }

    @Override
    public AccessibilityNodeProvider getAccessibilityNodeProvider() {
        if (provider == null) provider = new Provider();
        return provider;
    }

    private final class Provider extends AccessibilityNodeProvider {
        @Override
        public AccessibilityNodeInfo createAccessibilityNodeInfo(int virtualViewId) {
            if (virtualViewId == HOST_VIEW_ID) {
                AccessibilityNodeInfo host = AccessibilityNodeInfo.obtain(DpadView.this);
                onInitializeAccessibilityNodeInfo(host);
                for (int dir : DIRS) host.addChild(DpadView.this, dir);
                return host;
            }
            int index = indexOf(virtualViewId);
            if (index < 0) return null;
            AccessibilityNodeInfo info = AccessibilityNodeInfo.obtain(DpadView.this, virtualViewId);
            info.setSource(DpadView.this, virtualViewId);
            info.setParent(DpadView.this);
            info.setPackageName(getContext().getPackageName());
            info.setClassName(Button.class.getName());
            info.setContentDescription(LABELS[index]);
            info.setClickable(true);
            info.setFocusable(true);
            info.setEnabled(true);
            info.setBoundsInParent(bounds[index]);
            int[] loc = new int[2];
            getLocationOnScreen(loc);
            Rect screen = new Rect(bounds[index]);
            screen.offset(loc[0], loc[1]);
            info.setBoundsInScreen(screen);
            info.addAction(AccessibilityNodeInfo.ACTION_CLICK);
            return info;
        }

        @Override
        public boolean performAction(int virtualViewId, int action, Bundle arguments) {
            if (action == AccessibilityNodeInfo.ACTION_CLICK && indexOf(virtualViewId) >= 0) {
                if (listener != null) listener.onDirection(virtualViewId);
                return true;
            }
            return false;
        }

        boolean onHover(MotionEvent event) {
            int dir = directionAt(event.getX(), event.getY());
            int action = event.getActionMasked();
            if (action == MotionEvent.ACTION_HOVER_EXIT) dir = -1;
            if (dir == hovered && action != MotionEvent.ACTION_HOVER_EXIT) return dir >= 0;
            if (hovered >= 0) sendHover(hovered, AccessibilityEvent.TYPE_VIEW_HOVER_EXIT);
            hovered = dir;
            if (hovered >= 0) sendHover(hovered, AccessibilityEvent.TYPE_VIEW_HOVER_ENTER);
            return dir >= 0 || action == MotionEvent.ACTION_HOVER_EXIT;
        }

        private void sendHover(int virtualId, int eventType) {
            AccessibilityManager manager = (AccessibilityManager)
                    getContext().getSystemService(Context.ACCESSIBILITY_SERVICE);
            if (manager == null || !manager.isEnabled()) return;
            AccessibilityEvent event = AccessibilityEvent.obtain(eventType);
            event.setSource(DpadView.this, virtualId);
            event.setPackageName(getContext().getPackageName());
            event.setClassName(Button.class.getName());
            int index = indexOf(virtualId);
            if (index >= 0) event.setContentDescription(LABELS[index]);
            manager.sendAccessibilityEvent(event);
        }

        private int indexOf(int dir) {
            for (int i = 0; i < DIRS.length; i++) {
                if (DIRS[i] == dir) return i;
            }
            return -1;
        }
    }
}
