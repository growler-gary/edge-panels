package island.singh.edgepanel;

import android.content.ComponentName;
import android.content.Intent;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.PowerManager;
import android.provider.Settings;
import android.text.InputType;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.widget.CompoundButton;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.Switch;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

public class MainActivity extends android.app.Activity {
    private EditText tickerField;
    private TextView status;
    private TextView gate;
    private TextView error;
    private TextView awake;
    private TextView turnOn;
    private LinearLayout panelsBox;
    private LinearLayout appsBox;
    private boolean appsOpen;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        getWindow().setStatusBarColor(Ui.BG);
        getWindow().setNavigationBarColor(Ui.BG);

        ScrollView scroll = new ScrollView(this);
        scroll.setBackgroundColor(Ui.BG);
        scroll.setFitsSystemWindows(true);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        int pad = Ui.dp(this, 20);
        root.setPadding(pad, pad, pad, Ui.dp(this, 32));
        scroll.addView(root);

        root.addView(text("Edge panels", 26, 0xFFFFFFFF));
        root.addView(gap(6));
        root.addView(text("Same handle, same swipe. This one is ours.", 14, Ui.MUTED));
        root.addView(gap(16));

        status = text("", 16, 0xFFFFFFFF);
        root.addView(status);
        gate = text("If the switch is blocked: App info, three dots, Allow restricted settings, then turn it on here.", 13, Ui.MUTED);
        root.addView(gap(8));
        root.addView(gate);
        error = text("", 13, 0xFFE24B4B);
        root.addView(gap(6));
        root.addView(error);

        turnOn = button("Turn the panel on");
        turnOn.setOnClickListener(v -> openAccess());
        root.addView(gap(14));
        root.addView(turnOn);

        awake = button("Keep it awake");
        awake.setOnClickListener(v -> askAwake());
        root.addView(gap(8));
        root.addView(awake);

        TextView meds = button("Medications");
        meds.setOnClickListener(v -> startActivity(new Intent(this, MedsActivity.class)));
        root.addView(gap(8));
        root.addView(meds);
        root.addView(gap(6));
        root.addView(text("Dose reminders, and a Meds page on the panel.", 13, Ui.MUTED));

        root.addView(gap(22));
        root.addView(text("PANELS", 12, Ui.MUTED));
        panelsBox = new LinearLayout(this);
        panelsBox.setOrientation(LinearLayout.VERTICAL);
        root.addView(panelsBox);

        root.addView(gap(18));
        root.addView(text("HANDLE", 12, Ui.MUTED));
        root.addView(sideRow());
        root.addView(slider("Width", 8, 32, PanelStore.widthDp(this), v -> {
            PanelStore.setWidth(this, v);
            EdgePanelService.reload(this);
        }));
        root.addView(slider("Height", 72, 240, PanelStore.heightDp(this), v -> {
            PanelStore.setHeight(this, v);
            EdgePanelService.reload(this);
        }));
        root.addView(slider("Transparency", 12, 100, Math.round(PanelStore.alpha(this) * 100f), v -> {
            PanelStore.setAlpha(this, v / 100f);
            EdgePanelService.reload(this);
        }));
        root.addView(gap(8));
        root.addView(colorRow());
        Switch lock = new Switch(this);
        lock.setText("Lock handle position");
        lock.setTextColor(0xFFFFFFFF);
        lock.setChecked(PanelStore.locked(this));
        lock.setOnCheckedChangeListener((b, on) -> {
            PanelStore.setLocked(this, on);
            EdgePanelService.reload(this);
        });
        root.addView(gap(8));
        root.addView(lock);

        Switch alpha = new Switch(this);
        alpha.setText("Alphabetical");
        alpha.setTextColor(0xFFFFFFFF);
        alpha.setChecked(PanelStore.alphaOrder(this));
        alpha.setOnCheckedChangeListener((b, on) -> {
            PanelStore.setAlphaOrder(this, on);
            EdgePanelService.reload(this);
            if (appsOpen) fillApps();
        });
        root.addView(gap(8));
        root.addView(alpha);

        root.addView(gap(18));
        root.addView(text("STOCK PRICE", 12, Ui.MUTED));
        root.addView(gap(6));
        root.addView(text("SPCX, SpaceX on Nasdaq, is used until you type a different symbol. The status bar price is on unless you turn it off. It makes no sound, and it stays up after a restart or if you swipe the app away.", 13, Ui.MUTED));
        Switch quoteOn = new Switch(this);
        quoteOn.setText("Show the price in the status bar");
        quoteOn.setTextColor(0xFFFFFFFF);
        quoteOn.setChecked(QuoteStore.enabled(this));
        quoteOn.setOnCheckedChangeListener((b, on) -> {
            QuoteStore.setEnabled(this, on);
            QuoteService.sync(this);
        });
        root.addView(gap(8));
        root.addView(quoteOn);
        root.addView(gap(8));
        root.addView(text("Symbol", 13, Ui.MUTED));
        tickerField = new EditText(this);
        tickerField.setSingleLine(true);
        tickerField.setText(QuoteStore.ticker(this));
        tickerField.setHint("SPCX");
        tickerField.setHintTextColor(Ui.MUTED);
        tickerField.setTextColor(0xFFFFFFFF);
        tickerField.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_CHARACTERS);
        tickerField.setImeOptions(EditorInfo.IME_ACTION_DONE);
        tickerField.setBackground(Ui.chip(false));
        int fieldPad = Ui.dp(this, 12);
        tickerField.setPadding(fieldPad, Ui.dp(this, 8), fieldPad, Ui.dp(this, 8));
        tickerField.setOnEditorActionListener((v, action, event) -> {
            if (action == EditorInfo.IME_ACTION_DONE) commitTicker();
            return false;
        });
        tickerField.setOnFocusChangeListener((v, hasFocus) -> {
            if (!hasFocus) commitTicker();
        });
        root.addView(gap(4));
        root.addView(tickerField);

        root.addView(gap(18));
        TextView edit = button("Edit apps");
        edit.setOnClickListener(v -> {
            appsOpen = !appsOpen;
            fillApps();
        });
        root.addView(edit);
        appsBox = new LinearLayout(this);
        appsBox.setOrientation(LinearLayout.VERTICAL);
        root.addView(appsBox);

        setContentView(scroll);

        if (Build.VERSION.SDK_INT >= 33
                && checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS)
                != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{android.Manifest.permission.POST_NOTIFICATIONS}, 2);
        }
        if (getIntent().getBooleanExtra("ask_contacts", false)) {
            getIntent().removeExtra("ask_contacts");
            if (checkSelfPermission(android.Manifest.permission.READ_CONTACTS)
                    != PackageManager.PERMISSION_GRANTED) {
                requestPermissions(new String[]{android.Manifest.permission.READ_CONTACTS}, 4);
            }
        }
        fillPanels();
        MedNotify.ensure(this);
        deleteSharedPreferences("grok_auth");
        QuoteService.sync(this);
    }

    @Override
    protected void onPause() {
        commitTicker();
        super.onPause();
    }

    private void commitTicker() {
        if (tickerField == null) return;
        String shown = tickerField.getText() == null ? "" : tickerField.getText().toString();
        String next = Quote.normalize(shown);
        if (!next.equals(shown)) {
            tickerField.setText(next);
            tickerField.setSelection(next.length());
        }
        if (next.equals(QuoteStore.ticker(this))) return;
        QuoteStore.setTicker(this, next);
        QuoteService.sync(this);
        EdgePanelService.reload(this);
    }

    @Override
    protected void onResume() {
        super.onResume();
        boolean on = PanelStore.serviceEnabled(this);
        status.setText(on ? "The handle is on." : "The handle is off.");
        turnOn.setText(on ? "Accessibility settings" : "Turn the panel on");
        gate.setVisibility(on ? View.GONE : View.VISIBLE);
        String err = PanelStore.error(this);
        error.setText(err == null ? "" : err);
        error.setVisibility(err == null || err.isEmpty() ? View.GONE : View.VISIBLE);
        if (QuoteStore.enabled(this) && !QuoteService.isUp()) QuoteService.sync(this);
        PowerManager pm = (PowerManager) getSystemService(POWER_SERVICE);
        boolean ignored = pm != null && pm.isIgnoringBatteryOptimizations(getPackageName());
        awake.setText(ignored ? "Already set to stay awake" : "Keep it awake");
    }

    private void fillPanels() {
        panelsBox.removeAllViews();
        List<String> order = new ArrayList<>(PanelStore.order(this));
        for (int i = 0; i < order.size(); i++) {
            final int index = i;
            String id = order.get(i);
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(0, Ui.dp(this, 8), 0, Ui.dp(this, 8));
            TextView name = text(PanelStore.label(id), 16, 0xFFFFFFFF);
            row.addView(name, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
            TextView up = text("↑", 18, Ui.MUTED);
            up.setPadding(Ui.dp(this, 8), 0, Ui.dp(this, 8), 0);
            up.setOnClickListener(v -> movePanel(index, -1));
            TextView down = text("↓", 18, Ui.MUTED);
            down.setPadding(Ui.dp(this, 8), 0, Ui.dp(this, 8), 0);
            down.setOnClickListener(v -> movePanel(index, 1));
            row.addView(up);
            row.addView(down);
            Switch sw = new Switch(this);
            sw.setChecked(PanelStore.panelOn(this, id));
            sw.setOnCheckedChangeListener((CompoundButton b, boolean on) -> {
                PanelStore.setPanel(this, id, on);
                EdgePanelService.reload(this);
            });
            row.addView(sw);
            panelsBox.addView(row);
        }
    }

    private void movePanel(int index, int dir) {
        List<String> order = new ArrayList<>(PanelStore.order(this));
        int j = index + dir;
        if (j < 0 || j >= order.size()) return;
        Collections.swap(order, index, j);
        PanelStore.setOrder(this, order);
        EdgePanelService.reload(this);
        fillPanels();
    }

    private void fillApps() {
        appsBox.removeAllViews();
        if (!appsOpen) return;
        List<String> pins = new ArrayList<>(PanelStore.pins(this));
        for (int i = 0; i < pins.size(); i++) {
            final int index = i;
            String pkg = pins.get(i);
            LinearLayout row = appRow(labelOf(pkg), true);
            TextView up = text("↑", 16, Ui.MUTED);
            up.setOnClickListener(v -> movePin(index, -1));
            TextView down = text("↓", 16, Ui.MUTED);
            down.setOnClickListener(v -> movePin(index, 1));
            TextView remove = text("×", 18, Ui.MUTED);
            remove.setOnClickListener(v -> {
                List<String> now = new ArrayList<>(PanelStore.pins(this));
                if (index >= 0 && index < now.size()) now.remove(index);
                PanelStore.setPins(this, now);
                EdgePanelService.reload(this);
                fillApps();
            });
            row.addView(up);
            row.addView(down);
            row.addView(remove);
            appsBox.addView(row);
        }
        appsBox.addView(gap(8));
        appsBox.addView(text("Add", 13, Ui.MUTED));
        Intent main = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER);
        List<ResolveInfo> all = getPackageManager().queryIntentActivities(main, 0);
        all.sort((a, b) -> a.loadLabel(getPackageManager()).toString()
                .compareToIgnoreCase(b.loadLabel(getPackageManager()).toString()));
        for (ResolveInfo info : all) {
            String pkg = info.activityInfo.packageName;
            if (pins.contains(pkg)) continue;
            String name = info.loadLabel(getPackageManager()).toString();
            LinearLayout row = appRow(name, false);
            row.setOnClickListener(v -> {
                List<String> now = new ArrayList<>(PanelStore.pins(this));
                if (!now.contains(pkg)) now.add(pkg);
                PanelStore.setPins(this, now);
                EdgePanelService.reload(this);
                fillApps();
            });
            appsBox.addView(row);
        }
    }

    private void movePin(int index, int dir) {
        List<String> pins = new ArrayList<>(PanelStore.pins(this));
        int j = index + dir;
        if (j < 0 || j >= pins.size()) return;
        Collections.swap(pins, index, j);
        PanelStore.setPins(this, pins);
        EdgePanelService.reload(this);
        fillApps();
    }

    private String labelOf(String pkg) {
        try {
            ApplicationInfo info = getPackageManager().getApplicationInfo(pkg, 0);
            return getPackageManager().getApplicationLabel(info).toString();
        } catch (PackageManager.NameNotFoundException e) {
            return pkg;
        }
    }

    private LinearLayout appRow(String name, boolean pinned) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(0, Ui.dp(this, 8), 0, Ui.dp(this, 8));
        row.addView(text(name, 15, pinned ? 0xFFFFFFFF : 0xFFDDDDDD),
                new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        return row;
    }

    private View sideRow() {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        TextView left = chip("Left", !PanelStore.rightSide(this));
        TextView right = chip("Right", PanelStore.rightSide(this));
        left.setOnClickListener(v -> {
            PanelStore.setRight(this, false);
            left.setBackground(Ui.chip(true));
            right.setBackground(Ui.chip(false));
            EdgePanelService.reload(this);
        });
        right.setOnClickListener(v -> {
            PanelStore.setRight(this, true);
            right.setBackground(Ui.chip(true));
            left.setBackground(Ui.chip(false));
            EdgePanelService.reload(this);
        });
        row.addView(left);
        row.addView(right);
        return row;
    }

    private View colorRow() {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        int[] colors = {0xFFFFFFFF, 0xFFBDBDBD, 0xFF111111, 0xFF4C9FFF, 0xFF3DDC84, 0xFFFF9F43};
        int current = PanelStore.color(this);
        for (int color : colors) {
            View dot = new View(this);
            GradientHold(dot, color, color == current);
            dot.setOnClickListener(v -> {
                PanelStore.setColor(this, color);
                EdgePanelService.reload(this);
                for (int i = 0; i < row.getChildCount(); i++) {
                    View child = row.getChildAt(i);
                    Object tag = child.getTag();
                    boolean on = tag instanceof Integer && ((Integer) tag) == color;
                    GradientHold(child, tag instanceof Integer ? (Integer) tag : color, on);
                }
            });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(Ui.dp(this, 28), Ui.dp(this, 28));
            lp.rightMargin = Ui.dp(this, 10);
            row.addView(dot, lp);
        }
        return row;
    }

    private void GradientHold(View dot, int color, boolean on) {
        android.graphics.drawable.GradientDrawable d = new android.graphics.drawable.GradientDrawable();
        d.setShape(android.graphics.drawable.GradientDrawable.OVAL);
        d.setColor(color);
        d.setStroke(Ui.dp(this, on ? 2 : 0), 0xFFFFFFFF);
        dot.setBackground(d);
        dot.setTag(color);
    }

    private View slider(String name, int min, int max, int value, IntConsumer onStop) {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(0, Ui.dp(this, 8), 0, 0);
        TextView label = text(name + "  " + value, 14, 0xFFFFFFFF);
        box.addView(label);
        SeekBar bar = new SeekBar(this);
        bar.setMax(max - min);
        bar.setProgress(Math.max(0, Math.min(max - min, value - min)));
        bar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                label.setText(name + "  " + (min + progress));
            }

            @Override
            public void onStartTrackingTouch(SeekBar seekBar) {}

            @Override
            public void onStopTrackingTouch(SeekBar seekBar) {
                onStop.accept(min + seekBar.getProgress());
            }
        });
        box.addView(bar);
        return box;
    }

    private void openAccess() {
        ComponentName cn = new ComponentName(this, EdgePanelService.class);
        Intent details = new Intent("android.settings.ACCESSIBILITY_DETAILS_SETTINGS");
        details.putExtra(Intent.EXTRA_COMPONENT_NAME, cn.flattenToString());
        try {
            startActivity(details);
            return;
        } catch (Exception ignored) {
        }
        Intent again = new Intent("android.settings.ACCESSIBILITY_DETAILS_SETTINGS");
        again.putExtra(Intent.EXTRA_COMPONENT_NAME, cn);
        try {
            startActivity(again);
        } catch (Exception e) {
            startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS));
        }
    }

    private void askAwake() {
        Intent i = new Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS);
        i.setData(Uri.parse("package:" + getPackageName()));
        try {
            startActivity(i);
        } catch (Exception e) {
            try {
                startActivity(new Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS));
            } catch (Exception ignored) {
            }
        }
    }

    private TextView text(String value, int sp, int color) {
        TextView tv = new TextView(this);
        tv.setText(value);
        tv.setTextColor(color);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
        return tv;
    }

    private TextView button(String value) {
        TextView tv = text(value, 15, 0xFFFFFFFF);
        tv.setBackground(Ui.chip(true));
        int h = Ui.dp(this, 14);
        int v = Ui.dp(this, 10);
        tv.setPadding(h, v, h, v);
        return tv;
    }

    private TextView chip(String value, boolean on) {
        TextView tv = text(value, 14, 0xFFFFFFFF);
        tv.setBackground(Ui.chip(on));
        int p = Ui.dp(this, 12);
        tv.setPadding(p, Ui.dp(this, 8), p, Ui.dp(this, 8));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.rightMargin = Ui.dp(this, 8);
        tv.setLayoutParams(lp);
        return tv;
    }

    private View gap(int dp) {
        View v = new View(this);
        v.setLayoutParams(new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, Ui.dp(this, dp)));
        return v;
    }

    private interface IntConsumer {
        void accept(int value);
    }
}
