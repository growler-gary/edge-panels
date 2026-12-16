package island.singh.edgepanel;

import android.app.Activity;
import android.app.TimePickerDialog;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.Calendar;
import java.util.List;

public class MedsActivity extends Activity {
    private LinearLayout banner;
    private LinearLayout list;
    private LinearLayout history;
    private TextView wake;
    private TextView breakfast;
    private TextView lunch;
    private TextView dinner;
    private TextView bed;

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

        root.addView(text("Medications", 26, 0xFFFFFFFF));
        root.addView(gap(6));
        root.addView(text("Photograph a label or type it in. Reminders and the Meds panel use what you save here.", 14, Ui.MUTED));
        root.addView(gap(8));
        root.addView(text(MedCopy.NOT_ADVICE, 13, Ui.MUTED));

        banner = new LinearLayout(this);
        banner.setOrientation(LinearLayout.VERTICAL);
        root.addView(gap(12));
        root.addView(banner);

        TextView photo = button("Take a photo of a label");
        photo.setOnClickListener(v -> startActivity(new Intent(this, MedCameraActivity.class)));
        root.addView(gap(14));
        root.addView(photo);
        TextView choose = button("Choose a saved picture");
        choose.setOnClickListener(v -> {
            Intent pick = new Intent(Intent.ACTION_GET_CONTENT);
            pick.setType("image/*");
            startActivityForResult(Intent.createChooser(pick, "Label photo"), 5);
        });
        root.addView(gap(8));
        root.addView(choose);
        TextView add = button("Add without a photo");
        add.setOnClickListener(v -> startActivity(new Intent(this, MedEditActivity.class)));
        root.addView(gap(8));
        root.addView(add);

        root.addView(gap(22));
        root.addView(text("YOUR DAY", 12, Ui.MUTED));
        root.addView(gap(4));
        root.addView(text("Suggestions use these times. Tap one to change it.", 13, Ui.MUTED));
        wake = timeRow(root, "Wake");
        breakfast = timeRow(root, "Breakfast");
        lunch = timeRow(root, "Lunch");
        dinner = timeRow(root, "Dinner");
        bed = timeRow(root, "Bed");

        root.addView(gap(22));
        root.addView(text("YOUR MEDICATIONS", 12, Ui.MUTED));
        list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        root.addView(list);

        root.addView(gap(22));
        root.addView(text("RECENT", 12, Ui.MUTED));
        root.addView(gap(4));
        root.addView(text("Taken, skipped, and missed doses from the last two weeks stay on this phone.", 13, Ui.MUTED));
        history = new LinearLayout(this);
        history.setOrientation(LinearLayout.VERTICAL);
        root.addView(history);
        setContentView(scroll);
        MedNotify.ensure(this);
    }

    @Override
    protected void onResume() {
        super.onResume();
        MedStore.cleanupInbox(this);
        fillBanner();
        fillDay();
        fillList();
        fillHistory();
        MedNotify.ensure(this);
        EdgePanelService.reload(this);
    }

    @Override
    protected void onActivityResult(int request, int result, Intent data) {
        super.onActivityResult(request, result, data);
        if (request != 5 || data == null || data.getData() == null) return;
        java.io.File file = LabelReader.copyUri(this, data.getData());
        if (file == null) return;
        Intent edit = new Intent(this, MedCameraActivity.class);
        edit.putExtra(MedCameraActivity.EXTRA_FILE, file.getAbsolutePath());
        startActivity(edit);
    }

    private void fillBanner() {
        banner.removeAllViews();
        boolean needNotif = Build.VERSION.SDK_INT >= 33
                && checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS)
                != PackageManager.PERMISSION_GRANTED;
        if (needNotif) {
            banner.addView(text("Notifications are off, so dose reminders cannot appear.", 14, 0xFFFFFFFF));
            TextView allow = button("Allow notifications");
            allow.setOnClickListener(v -> {
                if (Build.VERSION.SDK_INT >= 33) {
                    requestPermissions(new String[]{android.Manifest.permission.POST_NOTIFICATIONS}, 3);
                }
            });
            banner.addView(gap(8));
            banner.addView(allow);
            banner.addView(gap(8));
        }
        if (!MedNotify.exactAllowed(this)) {
            banner.addView(text("Android will only ring a reminder at the exact minute if you allow alarms for this app. Until then, a reminder can still arrive, but it may be a few minutes off.", 14, 0xFFFFFFFF));
            TextView alarms = button("Allow exact reminders");
            alarms.setOnClickListener(v -> {
                if (Build.VERSION.SDK_INT >= 31) {
                    Intent i = new Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM);
                    i.setData(Uri.parse("package:" + getPackageName()));
                    try {
                        startActivity(i);
                    } catch (Exception ignored) {
                    }
                }
            });
            banner.addView(gap(8));
            banner.addView(alarms);
        }
    }

    private void fillDay() {
        MedStore.DayPlan d = MedStore.day(this);
        wake.setText(MedTime.clock(d.wake));
        breakfast.setText(MedTime.clock(d.breakfast));
        lunch.setText(MedTime.clock(d.lunch));
        dinner.setText(MedTime.clock(d.dinner));
        bed.setText(MedTime.clock(d.bed));
        wake.setOnClickListener(v -> pick("Wake", d.wake, m -> saveDay(m, d.breakfast, d.lunch, d.dinner, d.bed)));
        breakfast.setOnClickListener(v -> pick("Breakfast", d.breakfast, m -> saveDay(d.wake, m, d.lunch, d.dinner, d.bed)));
        lunch.setOnClickListener(v -> pick("Lunch", d.lunch, m -> saveDay(d.wake, d.breakfast, m, d.dinner, d.bed)));
        dinner.setOnClickListener(v -> pick("Dinner", d.dinner, m -> saveDay(d.wake, d.breakfast, d.lunch, m, d.bed)));
        bed.setOnClickListener(v -> pick("Bed", d.bed, m -> saveDay(d.wake, d.breakfast, d.lunch, d.dinner, m)));
    }

    private void saveDay(int wakeM, int breakfastM, int lunchM, int dinnerM, int bedM) {
        MedStore.setDay(this, wakeM, breakfastM, lunchM, dinnerM, bedM);
        MedNotify.reschedule(this);
        fillDay();
    }

    private void pick(String title, int minute, java.util.function.IntConsumer save) {
        new TimePickerDialog(this, (view, h, m) -> save.accept(h * 60 + m), minute / 60, minute % 60, false).show();
    }

    private void fillList() {
        list.removeAllViews();
        List<MedStore.Med> meds = MedStore.meds(this);
        if (meds.isEmpty()) {
            list.addView(text("No medications yet.", 14, Ui.MUTED));
            return;
        }
        for (MedStore.Med med : meds) {
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setBaselineAligned(false);
            row.setPadding(0, Ui.dp(this, 10), 0, Ui.dp(this, 10));
            LinearLayout textCol = new LinearLayout(this);
            textCol.setOrientation(LinearLayout.VERTICAL);
            textCol.setGravity(Gravity.CENTER_VERTICAL);
            String title = med.name;
            if (med.strength != null && !med.strength.isEmpty()) title = title + "  " + med.strength;
            TextView titleView = text(title, 16, 0xFFFFFFFF);
            titleView.setMaxLines(3);
            titleView.setEllipsize(TextUtils.TruncateAt.END);
            textCol.addView(titleView);
            StringBuilder sub = new StringBuilder();
            int first = MedStore.earliestMinute(med);
            if (first >= 0) {
                sub.append(MedTime.clock(first));
                int more = med.minutes.length - 1;
                if (more > 0) sub.append(" + ").append(more).append(" more");
            } else if (med.asNeeded) sub.append("As needed");
            else sub.append("No reminder time");
            if (med.count != null) sub.append("  ·  ").append(med.count).append(" left");
            if (med.supplementLike && !med.hasDrugLabel) sub.append("  ·  supplement");
            textCol.addView(text(sub.toString(), 13, Ui.MUTED));
            textCol.setOnClickListener(v -> openEditor(med));
            LinearLayout.LayoutParams textLp = new LinearLayout.LayoutParams(
                    0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
            textLp.gravity = Gravity.CENTER_VERTICAL;
            row.addView(textCol, textLp);
            addDoseActions(row, med);
            list.addView(row, new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));
        }
    }

    private void openEditor(MedStore.Med med) {
        Intent i = new Intent(this, MedEditActivity.class);
        i.putExtra(MedEditActivity.EXTRA_ID, med.id);
        startActivity(i);
    }

    /** Earliest dose still open today: a due or overdue one first, otherwise the next later time. */
    private int openMinute(MedStore.Med med) {
        if (med.asNeeded || med.minutes == null || med.minutes.length == 0) return -1;
        String day = MedTime.today();
        int now = MedTime.nowMinute();
        int past = -1;
        int future = -1;
        for (int minute : med.minutes) {
            if (MedStore.isTaken(this, med.id, day, minute) || MedStore.isSkipped(this, med.id, day, minute)) continue;
            if (minute <= now) {
                if (past < 0 || minute < past) past = minute;
            } else if (future < 0 || minute < future) {
                future = minute;
            }
        }
        return past >= 0 ? past : future;
    }

    private void addDoseActions(LinearLayout row, MedStore.Med med) {
        LinearLayout actions = new LinearLayout(this);
        actions.setOrientation(LinearLayout.HORIZONTAL);
        actions.setGravity(Gravity.CENTER_VERTICAL);
        actions.setBaselineAligned(false);
        if (med.asNeeded) {
            TextView take = Ui.doseButton(this, "Take", Ui.ACCENT, 14);
            take.setOnClickListener(v -> takeExtra(med));
            actions.addView(take);
        } else {
            int minute = openMinute(med);
            if (minute < 0) return;
            TextView skip = Ui.doseButton(this, "Skip", Ui.MUTED, 14);
            skip.setOnClickListener(v -> {
                MedNotify.skip(this, med.id, minute, MedTime.today());
                fillList();
                fillHistory();
            });
            TextView take = Ui.doseButton(this, "Take", Ui.ACCENT, 14);
            take.setOnClickListener(v -> {
                MedNotify.taken(this, med.id, minute, MedTime.today());
                fillList();
                fillHistory();
            });
            actions.addView(skip);
            LinearLayout.LayoutParams gap = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            gap.leftMargin = Ui.dp(this, 6);
            gap.gravity = Gravity.CENTER_VERTICAL;
            actions.addView(take, gap);
        }
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.gravity = Gravity.CENTER_VERTICAL;
        lp.leftMargin = Ui.dp(this, 8);
        row.addView(actions, lp);
    }

    private void takeExtra(MedStore.Med med) {
        MedStore.markTaken(this, med.id, MedTime.today(), MedTime.nowMinute(), true);
        MedNotify.reschedule(this);
        EdgePanelService.reload(this);
        fillList();
        fillHistory();
    }

    private void fillHistory() {
        history.removeAllViews();
        List<MedStore.Med> meds = MedStore.meds(this);
        List<MedStore.Log> logs = MedStore.logs(this);
        Calendar cursor = Calendar.getInstance();
        int nowMin = MedTime.nowMinute();
        int shown = 0;
        for (int ago = 0; ago < 14 && shown < 40; ago++) {
            String day = MedTime.dayKey(cursor);
            String heading = ago == 0 ? "Today" : ago == 1 ? "Yesterday" : day;
            for (MedStore.Med med : meds) {
                if (med.asNeeded || med.minutes == null) continue;
                for (int minute : med.minutes) {
                    if (med.createdAt > 0) {
                        Calendar doseAt = (Calendar) cursor.clone();
                        doseAt.set(Calendar.HOUR_OF_DAY, minute / 60);
                        doseAt.set(Calendar.MINUTE, minute % 60);
                        doseAt.set(Calendar.SECOND, 0);
                        doseAt.set(Calendar.MILLISECOND, 0);
                        if (doseAt.getTimeInMillis() < med.createdAt) continue;
                    }
                    boolean taken = false;
                    boolean skipped = false;
                    for (MedStore.Log log : logs) {
                        if (!log.extra && med.id.equals(log.medId) && day.equals(log.day) && log.minute == minute) {
                            skipped = log.skipped;
                            taken = !log.skipped;
                            break;
                        }
                    }
                    if (!taken && !skipped && ago == 0 && (minute > nowMin || nowMin - minute < 90)) continue;
                    String state = taken ? "Taken" : skipped ? "Skipped" : "Missed";
                    int color = taken ? 0xFFFFFFFF : skipped ? Ui.MUTED : 0xFFE24B4B;
                    history.addView(text(heading + "  " + MedTime.clock(minute) + "  " + med.name
                            + "  —  " + state, 14, color));
                    shown++;
                }
            }
            for (MedStore.Log log : logs) {
                if (!log.extra || !day.equals(log.day)) continue;
                String name = "Medication";
                for (MedStore.Med med : meds) {
                    if (med.id.equals(log.medId)) name = med.name;
                }
                history.addView(text(heading + "  " + MedTime.clock(log.minute) + "  " + name + "  —  Taken", 14, 0xFFFFFFFF));
                shown++;
            }
            cursor.add(Calendar.DATE, -1);
        }
        if (shown == 0) history.addView(text("No doses yet.", 14, Ui.MUTED));
    }

    private TextView timeRow(LinearLayout root, String label) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(0, Ui.dp(this, 8), 0, Ui.dp(this, 8));
        row.addView(text(label, 16, 0xFFFFFFFF), new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        TextView value = text("", 16, Ui.ACCENT);
        row.addView(value);
        root.addView(row);
        return value;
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

    private View gap(int dp) {
        View v = new View(this);
        v.setLayoutParams(new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, Ui.dp(this, dp)));
        return v;
    }
}
