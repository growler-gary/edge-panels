package island.singh.edgepanel;

import android.accessibilityservice.AccessibilityService;
import android.app.KeyguardManager;
import android.content.BroadcastReceiver;
import android.content.ComponentCallbacks;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.content.res.Configuration;
import android.graphics.PixelFormat;
import android.text.TextUtils;
import android.graphics.Rect;
import android.graphics.drawable.Drawable;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.util.DisplayMetrics;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;

public class EdgePanelService extends AccessibilityService implements PanelPages.Host {
    public static final String ACTION_RELOAD = "island.singh.edgepanel.RELOAD";

    private WindowManager wm;
    private Handler handler;
    private boolean dying;
    private boolean started;
    private Ui.HandleView handle;
    private WindowManager.LayoutParams handleLp;
    private FrameLayout root;
    private FrameLayout panel;
    private FrameLayout pageHost;
    private LinearLayout quoteCol;
    private TextView quoteSymbol;
    private TextView quotePrice;
    private TextView quoteChange;
    private TextView quotePercent;
    private TextView quoteExtra;
    private Thread quoteFetch;
    private Ui.DotsView dots;
    private ImageView ghost;
    private int pageIndex;
    private boolean allApps;
    private List<ResolveInfo> launcherCache;
    private float downX;
    private float downY;
    private int startY;
    private boolean dragging;

    private final Runnable tick = new Runnable() {
        @Override
        public void run() {
            if (!dying && !locked() && root == null && handle == null) attachHandle();
            if (!dying && root != null && isAppsPage()) ensureQuote();
            if (!dying && handler != null) handler.postDelayed(this, 15000);
        }
    };

    private final BroadcastReceiver lockWatch = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            applyLock();
        }
    };

    private final ComponentCallbacks callbacks = new ComponentCallbacks() {
        @Override
        public void onConfigurationChanged(Configuration newConfig) {
            if (root != null) layoutOpen();
            else placeHandle(true);
        }

        @Override
        public void onLowMemory() {}
    };

    public static void reload(Context c) {
        if (!PanelStore.serviceEnabled(c)) return;
        Intent i = new Intent(c, EdgePanelService.class);
        i.setAction(ACTION_RELOAD);
        try {
            c.startService(i);
        } catch (Exception ignored) {
        }
    }

    @Override
    protected void onServiceConnected() {
        super.onServiceConnected();
        dying = false;
        if (wm == null) wm = (WindowManager) getSystemService(WINDOW_SERVICE);
        if (handler == null) handler = new Handler(Looper.getMainLooper());
        stayUp();
        seedPins();
        applyLock();
        MedNotify.ensure(this);
        if (!started) {
            started = true;
            registerComponentCallbacks(callbacks);
            IntentFilter lockFilter = new IntentFilter();
            lockFilter.addAction(Intent.ACTION_SCREEN_OFF);
            lockFilter.addAction(Intent.ACTION_SCREEN_ON);
            lockFilter.addAction(Intent.ACTION_USER_PRESENT);
            if (Build.VERSION.SDK_INT >= 33) {
                registerReceiver(lockWatch, lockFilter, Context.RECEIVER_NOT_EXPORTED);
            } else {
                registerReceiver(lockWatch, lockFilter);
            }
            handler.postDelayed(tick, 15000);
        }
        QuoteStore.listen(onQuote);
        if (QuoteStore.enabled(this) && !QuoteService.isUp()) QuoteService.sync(this);
    }

    private final Runnable onQuote = () -> {
        if (handler != null) handler.post(this::paintQuote);
    };

    @Override
    public void onAccessibilityEvent(android.view.accessibility.AccessibilityEvent event) {
        if (event != null
                && event.getEventType() == android.view.accessibility.AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) {
            applyLock();
        }
    }

    @Override
    public void onInterrupt() {}

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        if (intent != null && ACTION_RELOAD.equals(intent.getAction())) {
            launcherCache = null;
            if (root != null) fillPage();
            else restyleHandle();
        }
        return START_STICKY;
    }

    @Override
    public void onDestroy() {
        dying = true;
        started = false;
        if (handler != null) handler.removeCallbacksAndMessages(null);
        try {
            unregisterReceiver(lockWatch);
        } catch (Exception ignored) {
        }
        try {
            unregisterComponentCallbacks(callbacks);
        } catch (Exception ignored) {
        }
        QuoteStore.unlisten(onQuote);
        removeHandle();
        if (root != null && wm != null) {
            try {
                wm.removeView(root);
            } catch (Exception ignored) {
            }
        }
        root = null;
        panel = null;
        pageHost = null;
        clearQuoteViews();
        dots = null;
        ghost = null;
        try {
            stopForeground(STOP_FOREGROUND_REMOVE);
        } catch (Exception ignored) {
        }
        super.onDestroy();
    }

    private boolean locked() {
        KeyguardManager kg = (KeyguardManager) getSystemService(KEYGUARD_SERVICE);
        return kg != null && kg.isKeyguardLocked();
    }

    private void applyLock() {
        if (dying) return;
        if (locked()) {
            if (root != null) hidePanel();
            removeHandle();
        } else if (root == null && handle == null) {
            attachHandle();
        }
    }

    private void stayUp() {
        try {
            stopForeground(STOP_FOREGROUND_REMOVE);
        } catch (Exception ignored) {
        }
        android.app.NotificationManager nm =
                (android.app.NotificationManager) getSystemService(NOTIFICATION_SERVICE);
        if (nm != null) nm.cancel(7);
    }

    private int quoteFoot() {
        return quoteFoot(QuoteStore.load(this));
    }

    private int quoteFoot(Quote q) {
        int lines = 2;
        if (q != null && q.price != null) {
            if (q.change != null) lines++;
            if (q.changePercent != null) lines++;
            if (!q.panelNote().isEmpty()) lines++;
        }
        return Ui.dp(this, 12 + lines * 18);
    }

    private View quoteBar() {
        LinearLayout wrap = new LinearLayout(this);
        wrap.setOrientation(LinearLayout.VERTICAL);
        View line = new View(this);
        line.setBackgroundColor(0x33FFFFFF);
        wrap.addView(line, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, Math.max(1, Ui.dp(this, 1))));
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setGravity(Gravity.CENTER_HORIZONTAL);
        int pad = Ui.dp(this, 4);
        col.setPadding(pad, Ui.dp(this, 4), pad, Ui.dp(this, 2));
        quoteSymbol = quoteLine(11, 0xFFFFFFFF);
        quotePrice = quoteLine(14, 0xFFFFFFFF);
        quoteChange = quoteLine(12, 0xFFFFFFFF);
        quotePercent = quoteLine(12, 0xFFFFFFFF);
        quoteExtra = quoteLine(11, 0xFFFFFFFF);
        col.addView(quoteSymbol);
        col.addView(quotePrice);
        col.addView(quoteChange);
        col.addView(quotePercent);
        col.addView(quoteExtra);
        wrap.addView(col, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));
        wrap.setOnClickListener(v -> openSettings());
        quoteCol = wrap;
        paintQuote();
        return wrap;
    }

    private TextView quoteLine(int sp, int color) {
        TextView tv = new TextView(this);
        tv.setTextColor(color);
        tv.setTextSize(sp);
        tv.setGravity(Gravity.CENTER_HORIZONTAL);
        tv.setMaxLines(1);
        tv.setEllipsize(TextUtils.TruncateAt.END);
        tv.setIncludeFontPadding(false);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        tv.setLayoutParams(lp);
        return tv;
    }

    private void applyQuote() {
        boolean apps = isAppsPage();
        if (quoteCol != null) quoteCol.setVisibility(apps ? View.VISIBLE : View.GONE);
        int foot = apps ? quoteFoot() : 0;
        if (quoteCol != null && quoteCol.getLayoutParams() != null && apps) {
            quoteCol.getLayoutParams().height = foot;
        }
        if (pageHost != null && pageHost.getLayoutParams() instanceof FrameLayout.LayoutParams) {
            FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams) pageHost.getLayoutParams();
            if (lp.bottomMargin != foot) {
                lp.bottomMargin = foot;
                pageHost.setLayoutParams(lp);
            }
        }
        if (apps) ensureQuote();
    }

    private void paintQuote() {
        if (dying || quoteSymbol == null) return;
        Quote q = QuoteStore.load(this);
        quoteSymbol.setText(q.symbolText());
        quotePrice.setText(q.panelPrice());
        bindQuoteLine(quoteChange, q.panelChangeAmount(), q.directionColor());
        bindQuoteLine(quotePercent, q.panelChangePercent(), q.directionColor());
        bindQuoteLine(quoteExtra, q.panelNote(), q.extendedPrice == null ? Ui.MUTED : 0xFFFFFFFF);
        int foot = isAppsPage() ? quoteFoot(q) : 0;
        int before = 0;
        if (pageHost != null && pageHost.getLayoutParams() instanceof FrameLayout.LayoutParams) {
            before = ((FrameLayout.LayoutParams) pageHost.getLayoutParams()).bottomMargin;
        }
        applyQuote();
        if (before != foot && root != null && panel != null) layoutOpen();
    }

    private void bindQuoteLine(TextView tv, String text, int color) {
        if (tv == null) return;
        boolean show = text != null && !text.isEmpty();
        tv.setVisibility(show ? View.VISIBLE : View.GONE);
        if (!show) return;
        tv.setText(text);
        tv.setTextColor(color);
    }

    private boolean staleQuote(Quote q) {
        if (q == null || q.fetchedAt <= 0) return true;
        return System.currentTimeMillis() - q.fetchedAt >= Quote.nextDelay(q);
    }

    private void ensureQuote() {
        if (QuoteStore.enabled(this) && !QuoteService.isUp()) QuoteService.sync(this);
        Quote q = QuoteStore.load(this);
        if (!staleQuote(q)) return;
        if (QuoteStore.enabled(this) && QuoteService.isUp()) return;
        if (quoteFetch != null && quoteFetch.isAlive()) return;
        final String symbol = QuoteStore.ticker(this);
        quoteFetch = new Thread(() -> {
            Quote got = Quote.fetch(symbol);
            if (!symbol.equals(QuoteStore.ticker(EdgePanelService.this))) return;
            QuoteStore.remember(EdgePanelService.this, got);
        }, "quote-panel");
        quoteFetch.start();
    }

    private void clearQuoteViews() {
        quoteCol = null;
        quoteSymbol = null;
        quotePrice = null;
        quoteChange = null;
        quotePercent = null;
        quoteExtra = null;
    }

    private void seedPins() {
        if (PanelStore.pinsReady(this)) return;
        String[] prefer = {
                "org.thoughtcrime.securesms",
                "com.brave.browser",
                "com.google.android.dialer",
                "com.android.dialer",
                "com.google.android.apps.messaging",
                "com.android.camera2",
                "com.zte.camera",
                "com.android.calculator2",
                "com.google.android.calculator",
                "com.android.deskclock",
                "com.google.android.deskclock"
        };
        LinkedHashSet<String> pins = new LinkedHashSet<>();
        PackageManager pm = getPackageManager();
        for (String p : prefer) {
            if (pm.getLaunchIntentForPackage(p) != null) pins.add(p);
        }
        for (ResolveInfo r : launchers()) {
            if (pins.size() >= 8) break;
            String pkg = r.activityInfo.packageName;
            if (!pkg.equals(getPackageName())) pins.add(pkg);
        }
        PanelStore.setPins(this, new ArrayList<>(pins));
    }

    private void attachHandle() {
        if (dying || wm == null || root != null || handle != null || locked()) return;
        handle = new Ui.HandleView(this);
        handle.right = PanelStore.rightSide(this);
        handle.fill = PanelStore.color(this);
        handle.setAlpha(PanelStore.alpha(this));
        int pill = Ui.dp(this, PanelStore.widthDp(this));
        handle.pillPx = pill;
        int w = Math.max(pill, gestureCoverPx());
        int h = Ui.dp(this, PanelStore.heightDp(this));
        handleLp = new WindowManager.LayoutParams(
                w, h,
                WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                        | WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL
                        | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
                        | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
                PixelFormat.TRANSLUCENT);
        handleLp.gravity = Gravity.TOP | (handle.right ? Gravity.END : Gravity.START);
        if (Build.VERSION.SDK_INT >= 28) {
            handleLp.layoutInDisplayCutoutMode =
                    WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES;
        }
        placeHandle(false);
        handle.setOnTouchListener(this::onHandleTouch);
        try {
            wm.addView(handle, handleLp);
            PanelStore.setError(this, "");
            handle.post(this::coverGestureInset);
        } catch (Exception e) {
            handle = null;
            PanelStore.setError(this, e.getClass().getSimpleName() + ": " + e.getMessage());
        }
    }

    private int gestureCoverPx() {
        int inset = 0;
        try {
            int id = getResources().getIdentifier("config_backGestureInset", "dimen", "android");
            if (id != 0) inset = getResources().getDimensionPixelSize(id);
        } catch (Exception ignored) {
        }
        if (inset <= 0) inset = Ui.dp(this, 40);
        return inset + Ui.dp(this, 8);
    }

    private void coverGestureInset() {
        if (handle == null || handleLp == null || wm == null || Build.VERSION.SDK_INT < 29) return;
        android.view.WindowInsets insets = handle.getRootWindowInsets();
        if (insets == null) return;
        android.graphics.Insets g = insets.getSystemGestureInsets();
        int need = (PanelStore.rightSide(this) ? g.right : g.left) + Ui.dp(this, 8);
        if (need <= handleLp.width) return;
        handleLp.width = need;
        try {
            wm.updateViewLayout(handle, handleLp);
        } catch (Exception ignored) {
        }
    }

    private void placeHandle(boolean update) {
        if (handleLp == null) return;
        Rect s = screen();
        int maxY = Math.max(0, s.height() - handleLp.height);
        int y = Math.round(PanelStore.yFrac(this) * s.height() - handleLp.height / 2f);
        handleLp.y = Math.max(0, Math.min(maxY, y));
        boolean right = PanelStore.rightSide(this);
        handleLp.gravity = Gravity.TOP | (right ? Gravity.END : Gravity.START);
        if (handle != null) {
            handle.right = right;
            handle.fill = PanelStore.color(this);
            handle.setAlpha(PanelStore.alpha(this));
            handle.invalidate();
        }
        if (update && handle != null && wm != null) {
            try {
                wm.updateViewLayout(handle, handleLp);
            } catch (Exception ignored) {
            }
        }
    }

    private boolean onHandleTouch(View v, MotionEvent e) {
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                downX = e.getRawX();
                downY = e.getRawY();
                startY = handleLp == null ? 0 : handleLp.y;
                dragging = false;
                return true;
            case MotionEvent.ACTION_MOVE:
                float dx = e.getRawX() - downX;
                float dy = e.getRawY() - downY;
                if (!PanelStore.locked(this)
                        && Math.abs(dy) > Ui.dp(this, 8)
                        && Math.abs(dy) > Math.abs(dx)
                        && handleLp != null) {
                    dragging = true;
                    Rect s = screen();
                    int maxY = Math.max(0, s.height() - handleLp.height);
                    handleLp.y = Math.max(0, Math.min(maxY, startY + Math.round(dy)));
                    try {
                        wm.updateViewLayout(handle, handleLp);
                    } catch (Exception ignored) {
                    }
                }
                return true;
            case MotionEvent.ACTION_UP:
                float ux = e.getRawX() - downX;
                if (dragging && handleLp != null) {
                    Rect s = screen();
                    PanelStore.setY(this, (handleLp.y + handleLp.height / 2f) / Math.max(1, s.height()));
                } else {
                    boolean open = PanelStore.rightSide(this)
                            ? ux < -Ui.dp(this, 24)
                            : ux > Ui.dp(this, 24);
                    if (open) showPanel();
                }
                return true;
            default:
                return false;
        }
    }

    private void restyleHandle() {
        if (handle == null) return;
        removeHandle();
        attachHandle();
    }

    private void bringHandleFront() {
        if (handle == null || handleLp == null || wm == null) return;
        try {
            wm.removeView(handle);
            wm.addView(handle, handleLp);
        } catch (Exception ignored) {
        }
    }

    private void removeHandle() {
        if (handle != null && wm != null) {
            try {
                wm.removeView(handle);
            } catch (Exception ignored) {
            }
        }
        handle = null;
    }

    private void showPanel() {
        if (dying || wm == null || root != null || locked()) return;
        pageIndex = 0;
        allApps = false;
        root = new FrameLayout(this);
        View scrim = new View(this);
        scrim.setOnClickListener(v -> slideAway());
        root.addView(scrim, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));
        panel = new SwipeFrame(this);
        panel.setBackground(Ui.panelBg());
        panel.setElevation(Ui.dp(this, 10));
        panel.setClipChildren(true);
        panel.setClipToOutline(false);
        pageHost = new FrameLayout(this);
        FrameLayout.LayoutParams hostLp = new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT);
        hostLp.bottomMargin = quoteFoot();
        panel.addView(pageHost, hostLp);
        panel.addView(quoteBar(), new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, quoteFoot(), Gravity.BOTTOM));
        root.addView(panel);
        dots = new Ui.DotsView(this);
        root.addView(dots);
        fillPage();
        try {
            boolean right = PanelStore.rightSide(this);
            float off = pageWidth();
            panel.setTranslationX(right ? off : -off);
            if (dots != null) dots.setTranslationX(panel.getTranslationX());
            wm.addView(root, openParams());
            bringHandleFront();
            root.setFocusable(true);
            root.setFocusableInTouchMode(true);
            root.requestFocus();
            PanelStore.setError(this, "");
            android.view.animation.DecelerateInterpolator ease = new android.view.animation.DecelerateInterpolator();
            panel.animate().translationX(0f).setDuration(260).setInterpolator(ease).start();
            if (dots != null) dots.animate().translationX(0f).setDuration(260).setInterpolator(ease).start();
        } catch (Exception e) {
            try {
                wm.removeView(root);
            } catch (Exception ignored) {
            }
            root = null;
            panel = null;
            pageHost = null;
            clearQuoteViews();
            dots = null;
            PanelStore.setError(this, e.getClass().getSimpleName() + ": " + e.getMessage());
            attachHandle();
        }
    }

    private WindowManager.LayoutParams openParams() {
        Rect s = screen();
        WindowManager.LayoutParams lp = new WindowManager.LayoutParams(
                s.width(),
                s.height(),
                WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
                        | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS
                        | WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED,
                PixelFormat.TRANSLUCENT);
        lp.gravity = Gravity.TOP | Gravity.START;
        lp.softInputMode = WindowManager.LayoutParams.SOFT_INPUT_ADJUST_PAN;
        if (Build.VERSION.SDK_INT >= 28) {
            lp.layoutInDisplayCutoutMode =
                    WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES;
        }
        return lp;
    }

    private void fillPage() {
        if (panel == null) return;
        List<String> pages = PanelStore.enabled(this);
        if (pages.isEmpty()) return;
        if (pageIndex >= pages.size()) pageIndex = 0;
        if (pageIndex < 0) pageIndex = 0;
        String id = pages.get(pageIndex);
        View content = PanelPages.build(this, id, this);
        if (pageHost == null) return;
        pageHost.removeAllViews();
        pageHost.addView(content, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));
        if (dots != null) {
            dots.count = pages.size();
            dots.index = pageIndex;
            dots.invalidate();
        }
        applyQuote();
        layoutOpen();
    }

    private void layoutOpen() {
        if (root == null || panel == null) return;
        Rect s = screen();
        boolean right = PanelStore.rightSide(this);
        int edge = Ui.dp(this, 8);
        int pw = allApps ? Ui.dp(this, 300) : pageWidth();
        int margin = Ui.dp(this, 24);
        int available = Math.max(Ui.dp(this, 120), s.height() - margin * 2);
        int ph = panelHeight(pw, available, s.height());
        int center = Math.round(PanelStore.yFrac(this) * s.height());
        int top = center - ph / 2;
        if (top < margin) top = margin;
        if (top + ph > s.height() - margin) top = Math.max(margin, s.height() - margin - ph);

        FrameLayout.LayoutParams plp = new FrameLayout.LayoutParams(pw, ph);
        plp.gravity = Gravity.TOP | (right ? Gravity.END : Gravity.START);
        plp.topMargin = top;
        if (right) plp.rightMargin = edge;
        else plp.leftMargin = edge;
        panel.setLayoutParams(plp);

        if (dots != null) {
            dots.measure(
                    View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED),
                    View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED));
            int dw = Math.max(dots.getMeasuredWidth(), Ui.dp(this, 12));
            FrameLayout.LayoutParams dlp = new FrameLayout.LayoutParams(dw, Math.max(dots.getMeasuredHeight(), Ui.dp(this, 10)));
            dlp.gravity = Gravity.TOP | (right ? Gravity.END : Gravity.START);
            dlp.topMargin = top + ph + Ui.dp(this, 6);
            int dotsInset = edge + Math.max(0, (pw - dw) / 2);
            if (right) dlp.rightMargin = dotsInset;
            else dlp.leftMargin = dotsInset;
            dots.setLayoutParams(dlp);
        }
        final int bandTop = top;
        final int bandHeight = ph;
        final boolean onRight = right;
        root.post(() -> excludePanelEdge(bandTop, bandHeight, onRight));
    }

    private void excludePanelEdge(int panelTop, int panelHeight, boolean right) {
        if (Build.VERSION.SDK_INT < 29 || root == null || root.getWidth() <= 0) return;
        int cap = Ui.dp(this, 200);
        int span = Math.min(cap, Math.max(panelHeight, Ui.dp(this, 48)));
        int center = panelTop + panelHeight / 2;
        int top = center - span / 2;
        int bottom = top + span;
        if (top < 0) {
            bottom -= top;
            top = 0;
        }
        if (bottom > root.getHeight()) {
            top -= bottom - root.getHeight();
            bottom = root.getHeight();
        }
        if (top < 0) top = 0;
        int inset = gestureCoverPx();
        Rect edge = right
                ? new Rect(root.getWidth() - inset, top, root.getWidth(), bottom)
                : new Rect(0, top, inset, bottom);
        root.setSystemGestureExclusionRects(java.util.Collections.singletonList(edge));
    }

    private int panelHeight(int pw, int available, int screenH) {
        if (allApps) return available;
        if (!isAppsPage() || pageHost == null || pageHost.getChildCount() == 0) {
            return Math.min((int) (screenH * 0.62f), available);
        }
        int foot = quoteFoot();
        int room = Math.max(Ui.dp(this, 80), available - foot);
        View shown = pageHost.getChildAt(0);
        View body = shown;
        if (shown instanceof ScrollView && ((ScrollView) shown).getChildCount() > 0) {
            body = ((ScrollView) shown).getChildAt(0);
        }
        body.measure(
                View.MeasureSpec.makeMeasureSpec(pw, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED));
        int want = body.getMeasuredHeight();
        if (want <= 0) return Math.min((int) (screenH * 0.62f), available);
        if (want <= room) {
            if (shown != body) {
                pageHost.removeView(shown);
                pageHost.addView(body, new FrameLayout.LayoutParams(
                        FrameLayout.LayoutParams.MATCH_PARENT,
                        FrameLayout.LayoutParams.WRAP_CONTENT));
            }
            return want + foot;
        }
        if (!(shown instanceof ScrollView)) {
            pageHost.removeView(shown);
            ScrollView sv = new ScrollView(this);
            sv.setVerticalScrollBarEnabled(false);
            sv.setOverScrollMode(View.OVER_SCROLL_NEVER);
            sv.addView(body, new FrameLayout.LayoutParams(
                    FrameLayout.LayoutParams.MATCH_PARENT,
                    FrameLayout.LayoutParams.WRAP_CONTENT));
            pageHost.addView(sv, new FrameLayout.LayoutParams(
                    FrameLayout.LayoutParams.MATCH_PARENT,
                    FrameLayout.LayoutParams.MATCH_PARENT));
        }
        return available;
    }

    private boolean isAppsPage() {
        List<String> pages = PanelStore.enabled(this);
        if (pageIndex < 0 || pageIndex >= pages.size()) return false;
        return PanelStore.APPS.equals(pages.get(pageIndex));
    }

    private int pageWidth() {
        List<String> pages = PanelStore.enabled(this);
        if (pages.isEmpty()) return Ui.dp(this, 84);
        String id = pages.get(Math.min(pageIndex, pages.size() - 1));
        return Ui.dp(this, PanelStore.pageWidthDp(id));
    }

    private void revealPanel() {
        if (panel == null) return;
        boolean right = PanelStore.rightSide(this);
        float from = panel.getWidth();
        if (from < 8f) from = Ui.dp(this, 160);
        panel.setTranslationX(right ? from : -from);
        panel.animate().translationX(0f).setDuration(260)
                .setInterpolator(new android.view.animation.DecelerateInterpolator())
                .start();
    }

    private void slideAway() {
        if (panel == null || root == null) {
            hidePanel();
            return;
        }
        if (paging) return;
        paging = true;
        float child = panel.getChildCount() > 0 ? panel.getChildAt(0).getTranslationX() : 0f;
        if (panel.getChildCount() > 0) panel.getChildAt(0).setTranslationX(0f);
        panel.setTranslationX(child);
        if (dots != null) dots.setTranslationX(child);
        boolean right = PanelStore.rightSide(this);
        float to = panel.getWidth();
        if (to < 8f) to = Ui.dp(this, 160);
        float dest = right ? to : -to;
        android.view.animation.DecelerateInterpolator ease = new android.view.animation.DecelerateInterpolator();
        panel.animate().translationX(dest).setDuration(260).setInterpolator(ease)
                .withEndAction(() -> {
                    paging = false;
                    if (panel != null) panel.setVisibility(View.INVISIBLE);
                    if (dots != null) dots.setVisibility(View.INVISIBLE);
                    hidePanel();
                }).start();
        if (dots != null) dots.animate().translationX(dest).setDuration(260).setInterpolator(ease).start();
    }

    private boolean paging;

    private void slideTo(int dir) {
        if (paging || panel == null) return;
        List<String> pages = PanelStore.enabled(this);
        if (pages.isEmpty()) return;
        if (dir < 0 && pageIndex <= 0) {
            slideAway();
            return;
        }
        int next = pageIndex + dir;
        if (next < 0 || next >= pages.size()) {
            snapBack();
            return;
        }
        if (pageHost == null) return;
        paging = true;
        View outgoing = pageHost != null && pageHost.getChildCount() > 0 ? pageHost.getChildAt(0) : null;
        int width = Math.max(panel.getWidth(), Ui.dp(this, 84));
        boolean right = PanelStore.rightSide(this);
        float outTo = right ? (dir > 0 ? -width : width) : (dir > 0 ? width : -width);
        float current = outgoing == null ? 0f : outgoing.getTranslationX();
        pageIndex = next;
        allApps = false;
        applyQuote();
        View incoming = PanelPages.build(this, pages.get(pageIndex), this);
        incoming.setTranslationX(current - outTo);
        pageHost.addView(incoming, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));
        if (dots != null) {
            dots.count = pages.size();
            dots.index = pageIndex;
            dots.invalidate();
        }
        android.view.animation.DecelerateInterpolator ease = new android.view.animation.DecelerateInterpolator();
        if (outgoing != null) {
            outgoing.animate().translationX(outTo).setDuration(260).setInterpolator(ease).start();
        }
        incoming.animate().translationX(0f).setDuration(260).setInterpolator(ease).withEndAction(() -> {
            if (outgoing != null && outgoing.getParent() == pageHost) pageHost.removeView(outgoing);
            incoming.setTranslationX(0f);
            paging = false;
            applyQuote();
        }).start();
        animatePanelWidth(pageWidth());
    }

    private void snapBack() {
        if (panel == null || pageHost == null || pageHost.getChildCount() == 0) return;
        pageHost.getChildAt(0).animate().translationX(0f).setDuration(180).start();
    }

    private void dragPage(float dx) {
        if (paging || pageHost == null || pageHost.getChildCount() == 0) return;
        float limit = Math.max(panel == null ? 0 : panel.getWidth(), Ui.dp(this, 84)) * 0.55f;
        float x = Math.max(-limit, Math.min(limit, dx));
        pageHost.getChildAt(0).setTranslationX(x);
    }

    private void endPageDrag(float dx) {
        if (paging) return;
        if (Math.abs(dx) < Ui.dp(this, 42)) {
            snapBack();
            return;
        }
        boolean right = PanelStore.rightSide(this);
        boolean inward = right ? dx < 0 : dx > 0;
        slideTo(inward ? 1 : -1);
    }

    private void animatePanelWidth(int targetPx) {
        if (panel == null || !(panel.getLayoutParams() instanceof FrameLayout.LayoutParams)) return;
        FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams) panel.getLayoutParams();
        int start = panel.getWidth() > 0 ? panel.getWidth() : lp.width;
        android.animation.ValueAnimator va = android.animation.ValueAnimator.ofInt(start, targetPx);
        va.setDuration(260);
        va.setInterpolator(new android.view.animation.DecelerateInterpolator());
        va.addUpdateListener(a -> {
            if (panel == null || !(panel.getLayoutParams() instanceof FrameLayout.LayoutParams)) return;
            FrameLayout.LayoutParams now = (FrameLayout.LayoutParams) panel.getLayoutParams();
            now.width = (int) a.getAnimatedValue();
            panel.setLayoutParams(now);
        });
        va.start();
    }

    private void turnPage(int dir) {
        slideTo(dir);
    }

    private void hidePanel() {
        if (root != null && wm != null) {
            try {
                wm.removeView(root);
            } catch (Exception ignored) {
            }
        }
        root = null;
        panel = null;
        pageHost = null;
        clearQuoteViews();
        dots = null;
        ghost = null;
        allApps = false;
        if (!dying) attachHandle();
    }

    private Rect screen() {
        if (Build.VERSION.SDK_INT >= 30 && wm != null) {
            return wm.getCurrentWindowMetrics().getBounds();
        }
        DisplayMetrics dm = new DisplayMetrics();
        if (wm != null) {
            wm.getDefaultDisplay().getRealMetrics(dm);
        } else {
            dm.setTo(getResources().getDisplayMetrics());
        }
        return new Rect(0, 0, dm.widthPixels, dm.heightPixels);
    }

    @Override
    public void launch(String pkg, boolean adjacent) {
        if (pkg == null) return;
        Intent i = getPackageManager().getLaunchIntentForPackage(pkg);
        if (i == null) return;
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        if (adjacent) {
            i.addFlags(Intent.FLAG_ACTIVITY_LAUNCH_ADJACENT | Intent.FLAG_ACTIVITY_MULTIPLE_TASK);
        }
        try {
            startActivity(i);
        } catch (Exception ignored) {
        }
        hidePanel();
    }

    @Override
    public void start(Intent intent) {
        if (intent == null) return;
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        try {
            startActivity(intent);
        } catch (Exception ignored) {
        }
        hidePanel();
    }

    @Override
    public void globalAction(int action) {
        hidePanel();
        if (action == GLOBAL_ACTION_TAKE_SCREENSHOT) {
            if (handler != null) handler.postDelayed(() -> performGlobalAction(action), 280);
            return;
        }
        performGlobalAction(action);
    }

    @Override
    public void openSettings() {
        Intent i = new Intent(this, MainActivity.class);
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        startActivity(i);
        hidePanel();
    }

    @Override
    public void requestContacts() {
        Intent i = new Intent(this, MainActivity.class);
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        i.putExtra("ask_contacts", true);
        startActivity(i);
        hidePanel();
    }

    @Override
    public void closePanel() {
        hidePanel();
    }

    @Override
    public void reloadPage() {
        fillPage();
    }

    @Override
    public boolean allApps() {
        return allApps;
    }

    @Override
    public void setAllApps(boolean on) {
        allApps = on;
    }

    @Override
    public void beginDrag(Drawable icon, float rawX, float rawY) {
        if (root == null || icon == null) return;
        if (ghost != null) root.removeView(ghost);
        ghost = new ImageView(this);
        ghost.setImageDrawable(icon);
        ghost.setElevation(Ui.dp(this, 24));
        int s = Ui.dp(this, 56);
        root.addView(ghost, new FrameLayout.LayoutParams(s, s));
        ghost.bringToFront();
        moveDrag(rawX, rawY);
    }

    @Override
    public void moveDrag(float rawX, float rawY) {
        if (ghost == null || root == null) return;
        int[] loc = new int[2];
        root.getLocationOnScreen(loc);
        int s = ghost.getLayoutParams().width;
        ghost.setX(rawX - loc[0] - s / 2f);
        ghost.setY(rawY - loc[1] - s / 2f);
        ghost.bringToFront();
    }

    @Override
    public void endDrag(float rawX, float rawY, String pkg) {
        boolean split = false;
        if (pkg != null && panel != null) {
            int[] loc = new int[2];
            panel.getLocationOnScreen(loc);
            boolean right = PanelStore.rightSide(this);
            split = right
                    ? rawX < loc[0] - Ui.dp(this, 20)
                    : rawX > loc[0] + panel.getWidth() + Ui.dp(this, 20);
        }
        if (ghost != null && root != null) root.removeView(ghost);
        ghost = null;
        if (split) launch(pkg, true);
    }

    @Override
    public List<ResolveInfo> launchers() {
        if (launcherCache == null) {
            Intent i = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER);
            launcherCache = getPackageManager().queryIntentActivities(i, 0);
            launcherCache.sort(Comparator.comparing(
                    r -> r.loadLabel(getPackageManager()).toString(), String.CASE_INSENSITIVE_ORDER));
        }
        return launcherCache;
    }

    private final class SwipeFrame extends FrameLayout {
        private float ix;
        private float iy;
        private boolean swiping;
        private boolean doseGesture;

        SwipeFrame(Context c) {
            super(c);
        }

        @Override
        public boolean onInterceptTouchEvent(MotionEvent e) {
            if (allApps) return false;
            if (e.getActionMasked() == MotionEvent.ACTION_DOWN) {
                ix = e.getX();
                iy = e.getY();
                swiping = false;
                doseGesture = doseAt(e.getRawX(), e.getRawY());
            }
            boolean onDose = doseGesture;
            if (e.getActionMasked() == MotionEvent.ACTION_UP || e.getActionMasked() == MotionEvent.ACTION_CANCEL) {
                doseGesture = false;
            }
            if (onDose) return false;
            if (e.getActionMasked() == MotionEvent.ACTION_MOVE) {
                float dx = e.getX() - ix;
                float dy = e.getY() - iy;
                if (Math.abs(dx) > Ui.dp(EdgePanelService.this, 28) && Math.abs(dx) > Math.abs(dy) * 1.2f) {
                    swiping = true;
                    return true;
                }
            }
            return false;
        }

        private boolean doseAt(float rawX, float rawY) {
            return doseMarked(panel, rawX, rawY);
        }

        private boolean doseMarked(View v, float rawX, float rawY) {
            if (v == null || v.getVisibility() != View.VISIBLE) return false;
            int[] loc = new int[2];
            v.getLocationOnScreen(loc);
            float x = rawX - loc[0];
            float y = rawY - loc[1];
            if (x < 0 || y < 0 || x >= v.getWidth() || y >= v.getHeight()) return false;
            if (v instanceof android.view.ViewGroup) {
                android.view.ViewGroup group = (android.view.ViewGroup) v;
                for (int i = group.getChildCount() - 1; i >= 0; i--) {
                    if (doseMarked(group.getChildAt(i), rawX, rawY)) return true;
                }
            }
            return "dose".equals(v.getTag());
        }

        @Override
        public boolean onTouchEvent(MotionEvent e) {
            float dx = e.getX() - ix;
            int action = e.getActionMasked();
            if (action == MotionEvent.ACTION_MOVE && swiping) {
                dragPage(dx);
                return true;
            }
            if ((action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) && swiping) {
                endPageDrag(action == MotionEvent.ACTION_CANCEL ? 0f : dx);
                swiping = false;
                return true;
            }
            return true;
        }
    }
}
