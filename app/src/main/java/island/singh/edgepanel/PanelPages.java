package island.singh.edgepanel;

import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.drawable.Drawable;
import android.hardware.Sensor;
import android.hardware.SensorEvent;
import android.hardware.SensorEventListener;
import android.hardware.SensorManager;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.provider.AlarmClock;
import android.provider.ContactsContract;
import android.provider.Settings;
import android.text.InputType;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewParent;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.List;

public final class PanelPages {
    public interface Host {
        void launch(String pkg, boolean adjacent);
        void start(Intent intent);
        void globalAction(int action);
        void openSettings();
        void requestContacts();
        void closePanel();
        void reloadPage();
        boolean allApps();
        void setAllApps(boolean on);
        void beginDrag(Drawable icon, float rawX, float rawY);
        void moveDrag(float rawX, float rawY);
        void endDrag(float rawX, float rawY, String pkg);
        List<ResolveInfo> launchers();
    }

    private PanelPages() {}

    public static View build(Context ctx, String id, Host host) {
        if (host.allApps() && PanelStore.APPS.equals(id)) return allApps(ctx, host);
        switch (id) {
            case PanelStore.PEOPLE: return people(ctx, host);
            case PanelStore.TASKS: return tasks(ctx, host);
            case PanelStore.TOOLS: return tools(ctx);
            case PanelStore.CLIPBOARD: return clipboard(ctx, host);
            case PanelStore.REMINDER: return reminder(ctx);
            case PanelStore.MEDS: return meds(ctx, host);
            default: return apps(ctx, host);
        }
    }

    private static View apps(Context ctx, Host host) {
        LinearLayout wrap = column(ctx);
        LinearLayout icons = new LinearLayout(ctx);
        icons.setOrientation(LinearLayout.VERTICAL);
        icons.setPadding(0, Ui.dp(ctx, 8), 0, Ui.dp(ctx, 8));
        PackageManager pm = ctx.getPackageManager();
        List<String> pins = new java.util.ArrayList<>(PanelStore.pins(ctx));
        if (PanelStore.alphaOrder(ctx)) {
            pins.sort(java.util.Comparator.comparing(pkg -> appLabel(ctx, pm, pkg), String.CASE_INSENSITIVE_ORDER));
        }
        int shown = 0;
        for (String pkg : pins) {
            ImageView icon = appIcon(ctx, host, pkg);
            if (icon == null) continue;
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(Ui.dp(ctx, 48), Ui.dp(ctx, 48));
            lp.gravity = Gravity.CENTER_HORIZONTAL;
            lp.topMargin = Ui.dp(ctx, 8);
            lp.bottomMargin = Ui.dp(ctx, 4);
            icons.addView(icon, lp);
            shown++;
        }
        if (shown == 0) icons.addView(muted(ctx, "Pin apps in the app."));
        wrap.addView(icons);
        return wrap;
    }

    private static String appLabel(Context ctx, PackageManager pm, String pkg) {
        try {
            return pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString();
        } catch (PackageManager.NameNotFoundException e) {
            return pkg;
        }
    }

    private static View allApps(Context ctx, Host host) {
        LinearLayout wrap = column(ctx);
        wrap.setPadding(Ui.dp(ctx, 8), Ui.dp(ctx, 8), Ui.dp(ctx, 8), Ui.dp(ctx, 8));
        LinearLayout top = new LinearLayout(ctx);
        top.setOrientation(LinearLayout.HORIZONTAL);
        top.setGravity(Gravity.CENTER_VERTICAL);
        TextView back = label(ctx, "Back", 14, Color.WHITE);
        back.setPadding(Ui.dp(ctx, 8), Ui.dp(ctx, 8), Ui.dp(ctx, 12), Ui.dp(ctx, 8));
        back.setOnClickListener(v -> {
            host.setAllApps(false);
            host.reloadPage();
        });
        top.addView(back);
        EditText filter = new EditText(ctx);
        filter.setHint("Search");
        filter.setHintTextColor(Ui.MUTED);
        filter.setTextColor(Color.WHITE);
        filter.setSingleLine(true);
        filter.setBackgroundColor(0x00000000);
        filter.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        top.addView(filter, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        wrap.addView(top);

        ScrollView sv = new ScrollView(ctx);
        sv.setVerticalScrollBarEnabled(false);
        LinearLayout grid = new LinearLayout(ctx);
        grid.setOrientation(LinearLayout.VERTICAL);
        sv.addView(grid);
        wrap.addView(sv, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));

        Runnable refill = () -> {
            grid.removeAllViews();
            String q = filter.getText() == null ? "" : filter.getText().toString().trim().toLowerCase();
            LinearLayout row = null;
            int col = 0;
            PackageManager pm = ctx.getPackageManager();
            for (ResolveInfo info : host.launchers()) {
                String name = info.loadLabel(pm).toString();
                if (!q.isEmpty() && !name.toLowerCase().contains(q)) continue;
                if (row == null || col == 4) {
                    row = new LinearLayout(ctx);
                    row.setOrientation(LinearLayout.HORIZONTAL);
                    grid.addView(row);
                    col = 0;
                }
                String pkg = info.activityInfo.packageName;
                LinearLayout cell = new LinearLayout(ctx);
                cell.setOrientation(LinearLayout.VERTICAL);
                cell.setGravity(Gravity.CENTER_HORIZONTAL);
                cell.setPadding(Ui.dp(ctx, 4), Ui.dp(ctx, 6), Ui.dp(ctx, 4), Ui.dp(ctx, 6));
                ImageView icon = appIcon(ctx, host, pkg);
                if (icon == null) continue;
                cell.addView(icon, new LinearLayout.LayoutParams(Ui.dp(ctx, 44), Ui.dp(ctx, 44)));
                TextView cap = label(ctx, name, 10, 0xFFDDDDDD);
                cap.setMaxLines(1);
                cap.setGravity(Gravity.CENTER);
                cell.addView(cap);
                row.addView(cell, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
                col++;
            }
        };
        filter.addTextChangedListener(new android.text.TextWatcher() {
            public void beforeTextChanged(CharSequence s, int a, int b, int c) {}
            public void onTextChanged(CharSequence s, int a, int b, int c) { refill.run(); }
            public void afterTextChanged(android.text.Editable s) {}
        });
        refill.run();
        return wrap;
    }

    private static ImageView appIcon(Context ctx, Host host, String pkg) {
        ImageView icon = new ImageView(ctx);
        try {
            icon.setImageDrawable(ctx.getPackageManager().getApplicationIcon(pkg));
        } catch (PackageManager.NameNotFoundException e) {
            return null;
        }
        final boolean[] drag = {false};
        final float[] down = new float[2];
        final Runnable[] hold = new Runnable[1];
        Handler h = new Handler(Looper.getMainLooper());
        icon.setOnTouchListener((v, e) -> {
            switch (e.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    down[0] = e.getRawX();
                    down[1] = e.getRawY();
                    drag[0] = false;
                    final float rx = e.getRawX();
                    final float ry = e.getRawY();
                    hold[0] = () -> {
                        drag[0] = true;
                        ViewParent p = v.getParent();
                        while (p != null) {
                            p.requestDisallowInterceptTouchEvent(true);
                            p = p.getParent();
                        }
                        Drawable d = icon.getDrawable();
                        if (d != null) host.beginDrag(d, rx, ry);
                    };
                    h.postDelayed(hold[0], 320);
                    return true;
                case MotionEvent.ACTION_MOVE:
                    if (drag[0]) host.moveDrag(e.getRawX(), e.getRawY());
                    return true;
                case MotionEvent.ACTION_UP:
                    h.removeCallbacks(hold[0]);
                    if (drag[0]) host.endDrag(e.getRawX(), e.getRawY(), pkg);
                    else host.launch(pkg, false);
                    return true;
                case MotionEvent.ACTION_CANCEL:
                    h.removeCallbacks(hold[0]);
                    if (drag[0]) host.endDrag(e.getRawX(), e.getRawY(), null);
                    return true;
                default:
                    return false;
            }
        });
        return icon;
    }

    private static View people(Context ctx, Host host) {
        LinearLayout wrap = column(ctx);
        if (ctx.checkSelfPermission(android.Manifest.permission.READ_CONTACTS)
                != PackageManager.PERMISSION_GRANTED) {
            wrap.setGravity(Gravity.CENTER);
            wrap.addView(muted(ctx, "People needs contacts."));
            TextView allow = label(ctx, "Allow", 15, Color.WHITE);
            allow.setPadding(Ui.dp(ctx, 16), Ui.dp(ctx, 10), Ui.dp(ctx, 16), Ui.dp(ctx, 10));
            allow.setBackground(Ui.chip(true));
            allow.setOnClickListener(v -> host.requestContacts());
            wrap.addView(allow);
            return wrap;
        }
        ScrollView sv = new ScrollView(ctx);
        sv.setVerticalScrollBarEnabled(false);
        LinearLayout col = new LinearLayout(ctx);
        col.setOrientation(LinearLayout.VERTICAL);
        int n = 0;
        try (android.database.Cursor cur = ctx.getContentResolver().query(
                ContactsContract.Contacts.CONTENT_URI,
                new String[]{
                        ContactsContract.Contacts._ID,
                        ContactsContract.Contacts.DISPLAY_NAME,
                        ContactsContract.Contacts.PHOTO_THUMBNAIL_URI
                },
                ContactsContract.Contacts.STARRED + "=1",
                null,
                ContactsContract.Contacts.DISPLAY_NAME + " ASC")) {
            if (cur != null) {
                int idCol = cur.getColumnIndex(ContactsContract.Contacts._ID);
                int nameCol = cur.getColumnIndex(ContactsContract.Contacts.DISPLAY_NAME);
                int photoCol = cur.getColumnIndex(ContactsContract.Contacts.PHOTO_THUMBNAIL_URI);
                while (cur.moveToNext() && n < 40) {
                    String id = cur.getString(idCol);
                    String name = cur.getString(nameCol);
                    String photo = photoCol >= 0 ? cur.getString(photoCol) : null;
                    col.addView(personRow(ctx, host, id, name, photo));
                    n++;
                }
            }
        } catch (SecurityException e) {
            col.addView(muted(ctx, "Contacts blocked."));
        }
        if (n == 0) col.addView(muted(ctx, "No starred people."));
        sv.addView(col);
        wrap.addView(sv, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));
        return wrap;
    }

    private static View personRow(Context ctx, Host host, String id, String name, String photo) {
        LinearLayout row = new LinearLayout(ctx);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(Ui.dp(ctx, 10), Ui.dp(ctx, 8), Ui.dp(ctx, 10), Ui.dp(ctx, 8));
        ImageView pic = new ImageView(ctx);
        int s = Ui.dp(ctx, 36);
        if (photo != null) pic.setImageURI(Uri.parse(photo));
        else {
            pic.setBackground(Ui.chip(true));
            pic.setImageDrawable(null);
        }
        row.addView(pic, new LinearLayout.LayoutParams(s, s));
        TextView tv = label(ctx, name == null ? "Contact" : name, 14, Color.WHITE);
        tv.setPadding(Ui.dp(ctx, 10), 0, 0, 0);
        row.addView(tv);
        row.setOnClickListener(v -> {
            Uri uri = Uri.withAppendedPath(ContactsContract.Contacts.CONTENT_URI, id);
            Intent view = new Intent(Intent.ACTION_VIEW, uri);
            view.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            host.start(view);
        });
        return row;
    }

    private static View tasks(Context ctx, Host host) {
        ScrollView sv = new ScrollView(ctx);
        sv.setVerticalScrollBarEnabled(false);
        LinearLayout col = new LinearLayout(ctx);
        col.setOrientation(LinearLayout.VERTICAL);
        col.addView(task(ctx, "Home", () -> host.globalAction(android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_HOME)));
        col.addView(task(ctx, "Recents", () -> host.globalAction(android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_RECENTS)));
        col.addView(task(ctx, "Back", () -> host.globalAction(android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_BACK)));
        if (android.os.Build.VERSION.SDK_INT >= 28) {
            col.addView(task(ctx, "Screenshot", () -> host.globalAction(android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_TAKE_SCREENSHOT)));
            col.addView(task(ctx, "Lock screen", () -> host.globalAction(android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_LOCK_SCREEN)));
        }
        if (android.os.Build.VERSION.SDK_INT >= 31) {
            col.addView(task(ctx, "Notifications", () -> host.globalAction(android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_NOTIFICATIONS)));
            col.addView(task(ctx, "Quick settings", () -> host.globalAction(android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_QUICK_SETTINGS)));
        }
        col.addView(task(ctx, "Power", () -> host.globalAction(android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_POWER_DIALOG)));
        col.addView(task(ctx, "Settings", () -> {
            Intent i = new Intent(Settings.ACTION_SETTINGS);
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            host.start(i);
        }));
        col.addView(task(ctx, "Alarms", () -> {
            Intent i = new Intent(AlarmClock.ACTION_SHOW_ALARMS);
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            host.start(i);
        }));
        sv.addView(col);
        return sv;
    }

    private static View task(Context ctx, String name, Runnable action) {
        TextView tv = label(ctx, name, 15, Color.WHITE);
        tv.setPadding(Ui.dp(ctx, 16), Ui.dp(ctx, 12), Ui.dp(ctx, 16), Ui.dp(ctx, 12));
        tv.setOnClickListener(v -> action.run());
        return tv;
    }

    private static View tools(Context ctx) {
        LinearLayout wrap = column(ctx);
        wrap.setGravity(Gravity.CENTER_HORIZONTAL);
        wrap.setPadding(0, Ui.dp(ctx, 16), 0, Ui.dp(ctx, 8));
        TextView title = label(ctx, "Compass", 13, Ui.MUTED);
        title.setGravity(Gravity.CENTER);
        wrap.addView(title);
        CompassView compass = new CompassView(ctx);
        wrap.addView(compass, new LinearLayout.LayoutParams(Ui.dp(ctx, 150), Ui.dp(ctx, 150)));
        return wrap;
    }

    private static View clipboard(Context ctx, Host host) {
        ScrollView sv = new ScrollView(ctx);
        sv.setVerticalScrollBarEnabled(false);
        LinearLayout col = new LinearLayout(ctx);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(Ui.dp(ctx, 12), Ui.dp(ctx, 12), Ui.dp(ctx, 12), Ui.dp(ctx, 12));
        try {
            android.content.ClipboardManager cm = (android.content.ClipboardManager)
                    ctx.getSystemService(Context.CLIPBOARD_SERVICE);
            android.content.ClipData data = cm == null ? null : cm.getPrimaryClip();
            if (data == null || data.getItemCount() == 0) {
                col.addView(muted(ctx, "Nothing on the clipboard."));
            } else {
                int count = Math.min(data.getItemCount(), 8);
                for (int i = 0; i < count; i++) {
                    final int index = i;
                    CharSequence text = data.getItemAt(i).coerceToText(ctx);
                    String shown = text == null || text.length() == 0 ? "(empty clip)" : text.toString();
                    LinearLayout row = new LinearLayout(ctx);
                    row.setOrientation(LinearLayout.HORIZONTAL);
                    row.setGravity(Gravity.CENTER_VERTICAL);
                    TextView tv = label(ctx, shown, 14, Color.WHITE);
                    tv.setPadding(0, Ui.dp(ctx, 8), Ui.dp(ctx, 8), Ui.dp(ctx, 8));
                    LinearLayout.LayoutParams textLp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
                    row.addView(tv, textLp);
                    TextView clear = label(ctx, "Clear", 13, Ui.ACCENT);
                    clear.setPadding(Ui.dp(ctx, 8), Ui.dp(ctx, 8), 0, Ui.dp(ctx, 8));
                    clear.setOnClickListener(v -> {
                        clearClip(ctx, index);
                        host.reloadPage();
                    });
                    row.addView(clear);
                    col.addView(row);
                }
                View all = task(ctx, "Clear all", () -> {
                    clearClip(ctx, -1);
                    host.reloadPage();
                });
                all.setPadding(0, Ui.dp(ctx, 12), 0, Ui.dp(ctx, 8));
                col.addView(all);
            }
        } catch (SecurityException e) {
            col.addView(muted(ctx, "The system is holding the clipboard."));
        }
        sv.addView(col);
        return sv;
    }

    private static void clearClip(Context ctx, int index) {
        android.content.ClipboardManager cm = (android.content.ClipboardManager)
                ctx.getSystemService(Context.CLIPBOARD_SERVICE);
        if (cm == null) return;
        android.content.ClipData data = null;
        try {
            data = cm.getPrimaryClip();
        } catch (SecurityException e) {
            return;
        }
        if (index < 0 || data == null || data.getItemCount() <= 1) {
            if (android.os.Build.VERSION.SDK_INT >= 28) cm.clearPrimaryClip();
            else cm.setPrimaryClip(android.content.ClipData.newPlainText("", ""));
            return;
        }
        android.content.ClipData next = null;
        for (int i = 0; i < data.getItemCount(); i++) {
            if (i == index) continue;
            android.content.ClipData.Item item = data.getItemAt(i);
            if (next == null) next = new android.content.ClipData(data.getDescription(), item);
            else next.addItem(item);
        }
        if (next == null) {
            if (android.os.Build.VERSION.SDK_INT >= 28) cm.clearPrimaryClip();
            else cm.setPrimaryClip(android.content.ClipData.newPlainText("", ""));
        } else {
            cm.setPrimaryClip(next);
        }
    }

    private static View reminder(Context ctx) {
        LinearLayout wrap = column(ctx);
        wrap.setPadding(Ui.dp(ctx, 10), Ui.dp(ctx, 8), Ui.dp(ctx, 10), Ui.dp(ctx, 8));
        ScrollView sv = new ScrollView(ctx);
        LinearLayout list = new LinearLayout(ctx);
        list.setOrientation(LinearLayout.VERTICAL);
        sv.addView(list);
        wrap.addView(sv, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));
        EditText input = new EditText(ctx);
        input.setHint("Add a reminder");
        input.setHintTextColor(Ui.MUTED);
        input.setTextColor(Color.WHITE);
        input.setSingleLine(true);
        input.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        input.setBackgroundColor(0x00000000);
        Runnable[] refill = new Runnable[1];
        refill[0] = () -> {
            list.removeAllViews();
            List<String> items = PanelStore.reminders(ctx);
            if (items.isEmpty()) list.addView(muted(ctx, "No reminders."));
            for (int i = 0; i < items.size(); i++) {
                final int index = i;
                LinearLayout row = new LinearLayout(ctx);
                row.setOrientation(LinearLayout.HORIZONTAL);
                row.setGravity(Gravity.CENTER_VERTICAL);
                TextView tv = label(ctx, items.get(i), 14, Color.WHITE);
                row.addView(tv, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
                TextView x = label(ctx, "×", 18, Ui.MUTED);
                x.setPadding(Ui.dp(ctx, 8), Ui.dp(ctx, 4), Ui.dp(ctx, 4), Ui.dp(ctx, 4));
                x.setOnClickListener(v -> {
                    List<String> now = new ArrayList<>(PanelStore.reminders(ctx));
                    if (index >= 0 && index < now.size()) now.remove(index);
                    PanelStore.setReminders(ctx, now);
                    refill[0].run();
                });
                row.addView(x);
                list.addView(row);
            }
        };
        TextView add = label(ctx, "Add", 14, Color.WHITE);
        add.setPadding(Ui.dp(ctx, 8), Ui.dp(ctx, 8), Ui.dp(ctx, 4), Ui.dp(ctx, 8));
        add.setOnClickListener(v -> {
            String text = input.getText() == null ? "" : input.getText().toString().trim();
            if (text.isEmpty()) return;
            List<String> now = new ArrayList<>(PanelStore.reminders(ctx));
            now.add(0, text);
            PanelStore.setReminders(ctx, now);
            input.setText("");
            refill[0].run();
        });
        LinearLayout entry = new LinearLayout(ctx);
        entry.setOrientation(LinearLayout.HORIZONTAL);
        entry.setGravity(Gravity.CENTER_VERTICAL);
        entry.addView(input, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        entry.addView(add);
        wrap.addView(entry);
        refill[0].run();
        return wrap;
    }

    private static View meds(Context ctx, Host host) {
        LinearLayout wrap = column(ctx);
        wrap.setPadding(Ui.dp(ctx, 12), Ui.dp(ctx, 10), Ui.dp(ctx, 10), Ui.dp(ctx, 8));
        List<MedStore.Med> meds = MedStore.meds(ctx);
        if (meds.isEmpty()) {
            wrap.setGravity(Gravity.CENTER);
            wrap.addView(muted(ctx, "No medications yet. Add them in the app."));
            return wrap;
        }
        int nowMin = MedTime.nowMinute();
        String day = MedTime.today();
        long now = System.currentTimeMillis();
        String focusId = null;
        int focusMinute = -1;
        boolean focusOverdue = false;
        boolean sawSkip = false;
        for (MedStore.Med med : meds) {
            if (med.asNeeded || med.minutes == null) continue;
            for (int minute : med.minutes) {
                if (MedStore.isTaken(ctx, med.id, day, minute)) continue;
                if (MedStore.isSkipped(ctx, med.id, day, minute)) {
                    sawSkip = true;
                    continue;
                }
                boolean overdue = minute <= nowMin - 15;
                if (focusId == null || (overdue && !focusOverdue) || (overdue == focusOverdue && minute < focusMinute)) {
                    focusId = med.id;
                    focusMinute = minute;
                    focusOverdue = overdue;
                }
            }
        }
        TextView head = label(ctx, "Meds", 16, Color.WHITE);
        head.setPadding(0, 0, 0, Ui.dp(ctx, 2));
        wrap.addView(head);
        String nextLine = sawSkip ? "All done today" : "All taken today";
        if (focusId != null) {
            String focusName = "Medication";
            for (MedStore.Med med : meds) {
                if (med.id.equals(focusId)) focusName = med.name;
            }
            nextLine = (focusOverdue ? "Overdue" : "Next") + "  " + MedTime.clock(focusMinute) + "  " + focusName;
        } else if (onlyAsNeeded(meds)) {
            nextLine = "Nothing scheduled today";
        }
        TextView next = label(ctx, nextLine, 13, focusOverdue ? 0xFFE24B4B : Ui.ACCENT);
        next.setPadding(0, 0, 0, Ui.dp(ctx, 6));
        wrap.addView(next);

        ScrollView sv = new ScrollView(ctx);
        sv.setVerticalScrollBarEnabled(false);
        LinearLayout list = new LinearLayout(ctx);
        list.setOrientation(LinearLayout.VERTICAL);
        java.util.List<int[]> order = new java.util.ArrayList<>();
        for (int i = 0; i < meds.size(); i++) {
            MedStore.Med med = meds.get(i);
            if (med.asNeeded || med.minutes == null || med.minutes.length == 0) continue;
            for (int minute : med.minutes) order.add(new int[] {i, minute});
        }
        order.sort((a, b) -> a[1] - b[1]);
        for (int[] slot : order) {
            list.addView(doseRow(ctx, host, meds.get(slot[0]), slot[1], false, day, nowMin, now,
                    meds.get(slot[0]).id.equals(focusId) && slot[1] == focusMinute));
        }
        for (MedStore.Med med : meds) {
            if (med.asNeeded) list.addView(doseRow(ctx, host, med, -1, true, day, nowMin, now, false));
        }
        sv.addView(list);
        wrap.addView(sv, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));
        TextView edit = label(ctx, "Add or edit", 13, Ui.ACCENT);
        edit.setPadding(0, Ui.dp(ctx, 8), 0, Ui.dp(ctx, 2));
        edit.setOnClickListener(v -> host.start(new Intent(ctx, MedsActivity.class)));
        wrap.addView(edit);
        TextView note = label(ctx, MedCopy.NOT_ADVICE_SHORT, 11, Ui.MUTED);
        note.setPadding(0, Ui.dp(ctx, 2), 0, 0);
        wrap.addView(note);
        return wrap;
    }

    private static boolean onlyAsNeeded(List<MedStore.Med> meds) {
        for (MedStore.Med med : meds) {
            if (!med.asNeeded && med.minutes != null && med.minutes.length > 0) return false;
        }
        return true;
    }

    private static View doseRow(Context ctx, Host host, MedStore.Med med, int minute, boolean extra,
                                String day, int nowMin, long now, boolean focus) {
        boolean taken = !extra && MedStore.isTaken(ctx, med.id, day, minute);
        boolean skipped = !extra && !taken && MedStore.isSkipped(ctx, med.id, day, minute);
        boolean settled = taken || skipped;
        int extras = extra ? MedStore.extraCount(ctx, med.id, day) : 0;
        long snooze = !extra ? MedStore.snoozedUntil(ctx, med.id, day, minute) : 0;
        int color = settled ? Ui.MUTED : (minute >= 0 && minute <= nowMin - 15 ? 0xFFE24B4B : (focus ? Ui.ACCENT : Color.WHITE));
        LinearLayout row = new LinearLayout(ctx);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setBaselineAligned(false);
        row.setTag("dose");
        row.setPadding(0, Ui.dp(ctx, 8), 0, Ui.dp(ctx, 8));
        String when = extra ? "As needed" : MedTime.clock(minute);
        String action = settled ? "Undo" : (extra && extras > 0 ? "Again" : "Take");
        LinearLayout textCol = new LinearLayout(ctx);
        textCol.setOrientation(LinearLayout.VERTICAL);
        textCol.setGravity(Gravity.CENTER_VERTICAL);
        textCol.addView(label(ctx, when, 14, color));
        TextView name = label(ctx, med.name, 15, settled ? Ui.MUTED : Color.WHITE);
        name.setMaxLines(2);
        name.setEllipsize(TextUtils.TruncateAt.END);
        textCol.addView(name);
        String detail;
        if (taken) detail = "Taken";
        else if (skipped) detail = "Skipped";
        else if (extra) detail = extras > 0 ? "Taken " + extras + (extras == 1 ? " time today" : " times today") : "Tap when you take it";
        else if (snooze > now) {
            Calendar c = Calendar.getInstance();
            c.setTimeInMillis(snooze);
            detail = "Snoozed until " + MedTime.clock(c.get(Calendar.HOUR_OF_DAY) * 60 + c.get(Calendar.MINUTE));
        } else if (minute <= nowMin - 15) detail = "Overdue";
        else if (minute <= nowMin) detail = "Due now";
        else detail = med.strength == null ? "" : med.strength;
        if (!taken && med.count != null) {
            detail = detail.isEmpty() ? med.count + " left" : detail + " · " + med.count + " left";
        }
        if (!detail.isEmpty()) textCol.addView(label(ctx, detail, 12, Ui.MUTED));
        LinearLayout.LayoutParams textLp = new LinearLayout.LayoutParams(
                0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        textLp.gravity = Gravity.CENTER_VERTICAL;
        row.addView(textCol, textLp);

        LinearLayout actions = new LinearLayout(ctx);
        actions.setOrientation(LinearLayout.HORIZONTAL);
        actions.setGravity(Gravity.CENTER_VERTICAL);
        actions.setBaselineAligned(false);
        if (!extra && !settled) {
            TextView skip = Ui.doseButton(ctx, "Skip", Ui.MUTED, 13);
            skip.setOnClickListener(v -> skipDose(ctx, host, med, minute));
            actions.addView(skip);
        }
        TextView take = Ui.doseButton(ctx, action, Ui.ACCENT, 13);
        take.setOnClickListener(v -> markDose(ctx, host, med, minute, extra, false));
        if (actions.getChildCount() > 0) {
            LinearLayout.LayoutParams gap = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            gap.leftMargin = Ui.dp(ctx, 6);
            actions.addView(take, gap);
        } else {
            actions.addView(take);
        }
        LinearLayout.LayoutParams actLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        actLp.gravity = Gravity.CENTER_VERTICAL;
        actLp.leftMargin = Ui.dp(ctx, 8);
        row.addView(actions, actLp);
        row.setLayoutParams(new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));
        textCol.setOnTouchListener(new View.OnTouchListener() {
            float x;
            float y;
            boolean horiz;

            @Override
            public boolean onTouch(View v, MotionEvent e) {
                switch (e.getActionMasked()) {
                    case MotionEvent.ACTION_DOWN:
                        x = e.getRawX();
                        y = e.getRawY();
                        horiz = false;
                        return true;
                    case MotionEvent.ACTION_MOVE:
                        float dx = e.getRawX() - x;
                        float dy = e.getRawY() - y;
                        if (!horiz && Math.abs(dx) > Ui.dp(ctx, 18) && Math.abs(dx) > Math.abs(dy)) {
                            horiz = true;
                            ViewParent parent = row.getParent();
                            if (parent != null) parent.requestDisallowInterceptTouchEvent(true);
                        }
                        if (horiz) row.setTranslationX(dx);
                        return true;
                    case MotionEvent.ACTION_UP:
                        float ux = e.getRawX() - x;
                        float uy = e.getRawY() - y;
                        boolean swiped = horiz && Math.abs(ux) > Ui.dp(ctx, 48);
                        boolean tap = !horiz && Math.hypot(ux, uy) < Ui.dp(ctx, 16);
                        row.animate().translationX(0f).setDuration(160).start();
                        if (swiped || tap) row.post(() -> markDose(ctx, host, med, minute, extra, swiped));
                        return true;
                    case MotionEvent.ACTION_CANCEL:
                        row.animate().translationX(0f).setDuration(160).start();
                        return true;
                    default:
                        return false;
                }
            }
        });
        return row;
    }

    private static void markDose(Context ctx, Host host, MedStore.Med med, int minute, boolean extra, boolean swiped) {
        String day = MedTime.today();
        if (extra) {
            int n = MedStore.extraCount(ctx, med.id, day);
            if (swiped && n > 0) MedStore.undoTaken(ctx, med.id, day, minute, true);
            else MedStore.markTaken(ctx, med.id, day, MedTime.nowMinute(), true);
        } else if (MedStore.isTaken(ctx, med.id, day, minute) || MedStore.isSkipped(ctx, med.id, day, minute)) {
            MedStore.undoTaken(ctx, med.id, day, minute, false);
        } else {
            MedStore.markTaken(ctx, med.id, day, minute, false);
            MedNotify.cancelNotif(ctx, med.id, minute);
        }
        MedNotify.reschedule(ctx);
        host.reloadPage();
    }

    private static void skipDose(Context ctx, Host host, MedStore.Med med, int minute) {
        String day = MedTime.today();
        if (MedStore.isTaken(ctx, med.id, day, minute) || MedStore.isSkipped(ctx, med.id, day, minute)) return;
        MedStore.markSkipped(ctx, med.id, day, minute);
        MedNotify.cancelNotif(ctx, med.id, minute);
        MedNotify.reschedule(ctx);
        host.reloadPage();
    }

    private static LinearLayout column(Context ctx) {
        LinearLayout col = new LinearLayout(ctx);
        col.setOrientation(LinearLayout.VERTICAL);
        return col;
    }

    private static TextView label(Context ctx, String text, int sp, int color) {
        TextView tv = new TextView(ctx);
        tv.setText(text);
        tv.setTextColor(color);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
        return tv;
    }

    private static TextView muted(Context ctx, String text) {
        TextView tv = label(ctx, text, 13, Ui.MUTED);
        tv.setPadding(Ui.dp(ctx, 12), Ui.dp(ctx, 16), Ui.dp(ctx, 12), Ui.dp(ctx, 8));
        tv.setGravity(Gravity.CENTER);
        return tv;
    }

    private static View glyphButton(Context ctx, View glyph, Runnable action) {
        int s = Ui.dp(ctx, 36);
        glyph.setOnClickListener(v -> action.run());
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(s, s);
        glyph.setLayoutParams(lp);
        return glyph;
    }

    public static class GridGlyph extends View {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);

        public GridGlyph(Context c) {
            super(c);
            paint.setColor(Color.WHITE);
        }

        @Override
        protected void onDraw(Canvas canvas) {
            float g = getWidth() * 0.12f;
            float s = (getWidth() - g * 3f) / 2f;
            for (int row = 0; row < 2; row++) {
                for (int col = 0; col < 2; col++) {
                    float l = g + col * (s + g);
                    float t = g + row * (s + g);
                    canvas.drawRoundRect(l, t, l + s, t + s, 4, 4, paint);
                }
            }
        }
    }

    public static class CompassView extends View implements SensorEventListener {
        private final SensorManager sensors;
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private float azimuth;

        public CompassView(Context c) {
            super(c);
            sensors = (SensorManager) c.getSystemService(Context.SENSOR_SERVICE);
            paint.setTextAlign(Paint.Align.CENTER);
        }

        @Override
        protected void onAttachedToWindow() {
            super.onAttachedToWindow();
            if (sensors == null) return;
            Sensor s = sensors.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR);
            if (s != null) sensors.registerListener(this, s, SensorManager.SENSOR_DELAY_UI);
        }

        @Override
        protected void onDetachedFromWindow() {
            if (sensors != null) sensors.unregisterListener(this);
            super.onDetachedFromWindow();
        }

        @Override
        public void onSensorChanged(SensorEvent event) {
            float[] rot = new float[9];
            float[] ori = new float[3];
            SensorManager.getRotationMatrixFromVector(rot, event.values);
            SensorManager.getOrientation(rot, ori);
            azimuth = (float) Math.toDegrees(ori[0]);
            invalidate();
        }

        @Override
        public void onAccuracyChanged(Sensor sensor, int accuracy) {}

        @Override
        protected void onDraw(Canvas canvas) {
            float cx = getWidth() / 2f;
            float cy = getHeight() / 2f;
            float r = Math.min(cx, cy) - Ui.dp(getContext(), 8);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(Ui.dp(getContext(), 2));
            paint.setColor(0x66FFFFFF);
            canvas.drawCircle(cx, cy, r, paint);
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(Color.WHITE);
            paint.setTextSize(Ui.dp(getContext(), 14));
            canvas.drawText("N", cx, cy - r + Ui.dp(getContext(), 16), paint);
            canvas.save();
            canvas.rotate(-azimuth, cx, cy);
            paint.setColor(0xFFE24B4B);
            paint.setStrokeWidth(Ui.dp(getContext(), 3));
            paint.setStrokeCap(Paint.Cap.ROUND);
            canvas.drawLine(cx, cy, cx, cy - r + Ui.dp(getContext(), 22), paint);
            paint.setStyle(Paint.Style.FILL);
            canvas.drawCircle(cx, cy, Ui.dp(getContext(), 4), paint);
            canvas.restore();
        }
    }
}
