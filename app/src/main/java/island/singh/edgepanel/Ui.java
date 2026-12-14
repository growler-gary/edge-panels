package island.singh.edgepanel;

import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.drawable.GradientDrawable;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.widget.TextView;

public final class Ui {
    public static final int BG = 0xFF101012;
    public static final int CARD = 0xFF1C1C1E;
    public static final int PANEL = 0xF21C1C1E;
    public static final int MUTED = 0xFFA0A0A6;
    public static final int ACCENT = 0xFF4C9FFF;
    public static final String CHANNEL = "edge";

    private Ui() {}

    public static int dp(Context c, float d) {
        return Math.round(d * c.getResources().getDisplayMetrics().density);
    }

    public static GradientDrawable panelBg() {
        GradientDrawable d = new GradientDrawable();
        d.setColor(PANEL);
        d.setCornerRadius(48f);
        return d;
    }

    public static GradientDrawable chip(boolean on) {
        GradientDrawable d = new GradientDrawable();
        d.setCornerRadius(40f);
        d.setColor(on ? ACCENT : 0xFF2A2A2E);
        return d;
    }

    /** Rounded outline used for Take and Skip so they read as buttons. */
    public static GradientDrawable outline(Context c, int strokeColor) {
        GradientDrawable d = new GradientDrawable();
        d.setCornerRadius(dp(c, 16));
        d.setColor(0x00000000);
        d.setStroke(dp(c, 1.5f), strokeColor);
        return d;
    }

    public static TextView doseButton(Context c, String text, int color, int sp) {
        TextView tv = new TextView(c);
        tv.setText(text);
        tv.setTextColor(color);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
        tv.setGravity(Gravity.CENTER);
        tv.setIncludeFontPadding(false);
        tv.setBackground(outline(c, color));
        int h = dp(c, 10);
        int v = dp(c, 6);
        tv.setPadding(h, v, h, v);
        tv.setMinWidth(dp(c, 48));
        tv.setMinHeight(dp(c, 32));
        return tv;
    }

    public static void ensureChannel(Context c) {
        NotificationManager nm = (NotificationManager) c.getSystemService(Context.NOTIFICATION_SERVICE);
        if (nm == null) return;
        NotificationChannel ch = new NotificationChannel(CHANNEL, "Edge panel", NotificationManager.IMPORTANCE_MIN);
        ch.setShowBadge(false);
        ch.setSound(null, null);
        nm.createNotificationChannel(ch);
    }

    public static class HandleView extends View {
        public boolean right = true;
        public int fill = Color.WHITE;
        public int pillPx;

        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint stroke = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path path = new Path();
        private final RectF box = new RectF();

        public HandleView(Context c) {
            super(c);
            stroke.setStyle(Paint.Style.STROKE);
        }

        @Override
        protected void onDraw(Canvas canvas) {
            float w = getWidth();
            float h = getHeight();
            if (w <= 0 || h <= 0) return;
            float pill = pillPx > 0 ? Math.min(pillPx, w) : w;
            float left = right ? w - pill : 0;
            float rightEdge = right ? w : pill;
            float rad = pill;
            float[] radii = right
                    ? new float[]{rad, rad, 0, 0, 0, 0, rad, rad}
                    : new float[]{0, 0, rad, rad, rad, rad, 0, 0};
            box.set(left + 1, 1, rightEdge - 1, h - 1);
            path.reset();
            path.addRoundRect(box, radii, Path.Direction.CW);
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(fill);
            canvas.drawPath(path, paint);
            stroke.setStrokeWidth(dp(getContext(), 1));
            stroke.setColor(0x66000000);
            canvas.drawPath(path, stroke);
            excludeBackGesture();
        }

        @Override
        protected void onLayout(boolean changed, int left, int top, int right, int bottom) {
            super.onLayout(changed, left, top, right, bottom);
            excludeBackGesture();
        }

        private void excludeBackGesture() {
            if (android.os.Build.VERSION.SDK_INT < 29 || getWidth() <= 0 || getHeight() <= 0) return;
            int cap = dp(getContext(), 200);
            int top = 0;
            int bottom = getHeight();
            if (getHeight() > cap) {
                top = (getHeight() - cap) / 2;
                bottom = top + cap;
            }
            setSystemGestureExclusionRects(java.util.Collections.singletonList(
                    new android.graphics.Rect(0, top, getWidth(), bottom)));
        }
    }

    public static class GearView extends View {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);

        public GearView(Context c) {
            super(c);
            paint.setColor(Color.WHITE);
        }

        @Override
        protected void onDraw(Canvas canvas) {
            float cx = getWidth() / 2f;
            float cy = getHeight() / 2f;
            float r = Math.min(cx, cy) * 0.28f;
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(r * 0.7f);
            canvas.drawCircle(cx, cy, r, paint);
            paint.setStyle(Paint.Style.FILL);
            for (int i = 0; i < 8; i++) {
                double a = Math.toRadians(i * 45.0);
                canvas.drawCircle(
                        cx + (float) Math.cos(a) * r * 1.55f,
                        cy + (float) Math.sin(a) * r * 1.55f,
                        r * 0.32f,
                        paint);
            }
        }
    }

    public static class DotsView extends View {
        public int count = 1;
        public int index = 0;
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);

        public DotsView(Context c) {
            super(c);
        }

        @Override
        protected void onMeasure(int w, int h) {
            int dw = dp(getContext(), 12) * Math.max(count, 1);
            int dh = dp(getContext(), 10);
            setMeasuredDimension(dw, dh);
        }

        @Override
        protected void onDraw(Canvas canvas) {
            float cy = getHeight() / 2f;
            float r = dp(getContext(), 3);
            float step = dp(getContext(), 12);
            for (int i = 0; i < count; i++) {
                paint.setColor(i == index ? Color.WHITE : 0x66FFFFFF);
                canvas.drawCircle(step * i + step / 2f, cy, i == index ? r : r * 0.7f, paint);
            }
        }
    }
}
