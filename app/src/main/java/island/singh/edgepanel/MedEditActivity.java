package island.singh.edgepanel;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.TimePickerDialog;
import android.graphics.Bitmap;
import android.os.Bundle;
import android.text.InputType;
import android.util.TypedValue;
import android.view.View;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.io.File;
import java.util.ArrayList;
import java.util.List;

public class MedEditActivity extends Activity {
    public static final String EXTRA_ID = "id";
    public static final String EXTRA_NAME = "name";
    public static final String EXTRA_STRENGTH = "strength";
    public static final String EXTRA_DIRECTIONS = "directions";
    public static final String EXTRA_COUNT = "count";
    public static final String EXTRA_REFILLS = "refills";
    public static final String EXTRA_PER = "per";
    public static final String EXTRA_PHOTO = "photo";
    public static final String EXTRA_RAW = "raw";
    public static final String EXTRA_ERROR = "read_error";
    public static final String EXTRA_LOOKUP = "lookup";

    private String medId;
    private int perDose = 1;
    private File photo;
    private EditText name;
    private EditText strength;
    private EditText directions;
    private EditText count;
    private EditText refills;
    private EditText notes;
    private TextView status;
    private LinearLayout timesBox;
    private LinearLayout warnBox;
    private final List<Integer> minutes = new ArrayList<>();
    private final List<String> reasons = new ArrayList<>();
    private final List<String> warnings = new ArrayList<>();
    private boolean timesEdited;
    private boolean asNeeded;
    private boolean looking;
    private LabelFacts facts = new LabelFacts();
    private boolean mineral;
    private boolean binds;
    private boolean hasLabel;
    private boolean supplement;
    private String rxcui = "";
    private String normalized = "";
    private String blurb = "";
    private String interaction = "";
    private String source = "";
    private long createdAt;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        getWindow().setStatusBarColor(Ui.BG);
        getWindow().setNavigationBarColor(Ui.BG);
        medId = getIntent().getStringExtra(EXTRA_ID);
        MedStore.Med existing = medId == null ? null : MedStore.find(this, medId);

        ScrollView scroll = new ScrollView(this);
        scroll.setBackgroundColor(Ui.BG);
        scroll.setFitsSystemWindows(true);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        int pad = Ui.dp(this, 20);
        root.setPadding(pad, pad, pad, Ui.dp(this, 32));
        scroll.addView(root);

        boolean fromPhoto = getIntent().hasExtra(EXTRA_PHOTO);
        root.addView(text(existing != null ? "Edit medication" : (fromPhoto ? "Check this medication" : "Add medication"), 26, 0xFFFFFFFF));
        root.addView(gap(6));
        root.addView(text(MedCopy.PHOTO_STAYS, 13, Ui.MUTED));

        if (existing != null && existing.photo != null && !existing.photo.isEmpty()) {
            photo = MedStore.photoFile(this, existing);
        } else if (fromPhoto) {
            File f = new File(getIntent().getStringExtra(EXTRA_PHOTO));
            if (MedStore.ownedPhoto(this, f)) photo = f;
        }
        if (photo != null) {
            Bitmap bmp = LabelReader.decode(photo);
            if (bmp != null) {
                ImageView pic = new ImageView(this);
                pic.setImageBitmap(bmp);
                pic.setAdjustViewBounds(true);
                root.addView(gap(12));
                root.addView(pic, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));
            }
        }

        String err = getIntent().getStringExtra(EXTRA_ERROR);
        String raw = getIntent().getStringExtra(EXTRA_RAW);
        if (err != null && !err.isEmpty()) {
            root.addView(gap(8));
            root.addView(text(err, 14, 0xFFFFB74D));
        }
        if (raw != null && !raw.isEmpty()) {
            root.addView(gap(8));
            TextView words = text(raw, 13, Ui.MUTED);
            words.setMaxLines(6);
            root.addView(text("Words from the photo", 12, Ui.MUTED));
            root.addView(words);
        }

        name = field("Name");
        strength = field("Strength, such as 200 mg");
        directions = field("Directions, such as take 1 tablet with food");
        directions.setSingleLine(false);
        directions.setMinLines(2);
        count = field("How many are in the bottle (optional)");
        count.setInputType(InputType.TYPE_CLASS_NUMBER);
        refills = field("Refills left (optional)");
        refills.setInputType(InputType.TYPE_CLASS_NUMBER);
        notes = field("Notes (optional)");

        if (existing != null) {
            name.setText(existing.name);
            strength.setText(existing.strength);
            directions.setText(existing.directions);
            if (existing.count != null) count.setText(String.valueOf(existing.count));
            if (existing.refills != null) refills.setText(String.valueOf(existing.refills));
            notes.setText(existing.notes);
            perDose = existing.perDose;
            asNeeded = existing.asNeeded;
            facts = existing.facts();
            mineral = existing.mineral;
            binds = existing.bindsMinerals;
            hasLabel = existing.hasDrugLabel;
            supplement = existing.supplementLike;
            rxcui = existing.rxcui;
            normalized = existing.normalizedName;
            blurb = existing.blurb;
            interaction = existing.interactionText;
            source = existing.source;
            createdAt = existing.createdAt;
            if (existing.minutes != null) {
                for (int i = 0; i < existing.minutes.length; i++) {
                    minutes.add(existing.minutes[i]);
                    String why = existing.reasons != null && i < existing.reasons.length ? existing.reasons[i] : "";
                    reasons.add(why);
                }
            }
            if (existing.warnings != null) {
                for (String w : existing.warnings) warnings.add(w);
            }
            timesEdited = true;
        } else {
            name.setText(getIntent().getStringExtra(EXTRA_NAME));
            strength.setText(getIntent().getStringExtra(EXTRA_STRENGTH));
            directions.setText(getIntent().getStringExtra(EXTRA_DIRECTIONS));
            if (getIntent().hasExtra(EXTRA_COUNT)) count.setText(String.valueOf(getIntent().getIntExtra(EXTRA_COUNT, 0)));
            if (getIntent().hasExtra(EXTRA_REFILLS)) refills.setText(String.valueOf(getIntent().getIntExtra(EXTRA_REFILLS, 0)));
            perDose = Math.max(1, getIntent().getIntExtra(EXTRA_PER, 1));
            facts = LabelFacts.fromText(directions.getText() == null ? "" : directions.getText().toString());
            mineral = MedRules.mineral(name.getText() == null ? "" : name.getText().toString());
            binds = MedRules.bindsMinerals(name.getText() == null ? "" : name.getText().toString());
        }

        root.addView(gap(14));
        root.addView(name);
        root.addView(gap(8));
        root.addView(strength);
        root.addView(gap(8));
        root.addView(directions);
        root.addView(gap(8));
        root.addView(count);
        root.addView(gap(8));
        root.addView(refills);
        root.addView(gap(8));
        root.addView(notes);

        status = text(blurb == null || blurb.isEmpty() ? " " : blurb, 14, 0xFFFFFFFF);
        root.addView(gap(12));
        root.addView(status);

        TextView lookup = button("Look up public info");
        lookup.setOnClickListener(v -> lookup());
        root.addView(gap(8));
        root.addView(lookup);
        TextView suggest = button("Suggest times");
        suggest.setOnClickListener(v -> {
            if (timesEdited && !minutes.isEmpty()) {
                new AlertDialog.Builder(this)
                        .setMessage("Replace your times with a new suggestion?")
                        .setPositiveButton("Replace", (d, w) -> applySuggest())
                        .setNegativeButton("Keep mine", null)
                        .show();
            } else applySuggest();
        });
        root.addView(gap(8));
        root.addView(suggest);

        root.addView(gap(18));
        root.addView(text("REMINDER TIMES", 12, Ui.MUTED));
        timesBox = new LinearLayout(this);
        timesBox.setOrientation(LinearLayout.VERTICAL);
        root.addView(timesBox);
        TextView addTime = button("Add a time");
        addTime.setOnClickListener(v -> pickTime(-1));
        root.addView(gap(8));
        root.addView(addTime);

        warnBox = new LinearLayout(this);
        warnBox.setOrientation(LinearLayout.VERTICAL);
        root.addView(gap(8));
        root.addView(warnBox);
        root.addView(gap(8));
        root.addView(text(MedCopy.NOT_ADVICE, 13, Ui.MUTED));

        TextView save = button("Save");
        save.setOnClickListener(v -> save());
        root.addView(gap(16));
        root.addView(save);
        if (existing != null) {
            TextView delete = button("Delete");
            delete.setOnClickListener(v -> new AlertDialog.Builder(this)
                    .setMessage("Delete " + existing.name + "? Reminders for it will stop.")
                    .setPositiveButton("Delete", (d, w) -> {
                        MedStore.delete(this, medId);
                        DrugLookup.refreshWarnings(this);
                        MedNotify.ensure(this);
                        EdgePanelService.reload(this);
                        finish();
                    })
                    .setNegativeButton("Cancel", null)
                    .show());
            root.addView(gap(8));
            root.addView(delete);
        }
        setContentView(scroll);
        if (existing == null) applySuggest();
        else showTimes();
        if (getIntent().getBooleanExtra(EXTRA_LOOKUP, false)) lookup();
    }

    private void lookup() {
        String typed = textOf(name);
        if (typed.isEmpty()) {
            status.setText("Add a name first.");
            return;
        }
        if (looking) return;
        looking = true;
        status.setText(MedCopy.LOOKUP_NOTE);
        DrugLookup.lookup(this, typed, info -> {
            looking = false;
            if (isFinishing()) return;
            applyInfo(info);
        });
    }

    private void applyInfo(DrugLookup.Info info) {
        if (info == null) return;
        normalized = info.normalizedName == null ? "" : info.normalizedName;
        rxcui = info.rxcui == null ? "" : info.rxcui;
        hasLabel = info.hasDrugLabel;
        supplement = info.supplementLike;
        source = info.source == null ? "" : info.source;
        interaction = info.interactionText == null ? "" : info.interactionText;
        blurb = info.blurb == null ? "" : info.blurb;
        mineral = info.mineral || MedRules.mineral(textOf(name)) || MedRules.mineral(normalized);
        binds = info.bindsMinerals || MedRules.bindsMinerals(textOf(name)) || MedRules.bindsMinerals(normalized);
        facts = LabelFacts.merge(info.facts, LabelFacts.fromText(textOf(directions)));
        if (textOf(directions).isEmpty() && info.suggestedDirections != null && !info.suggestedDirections.isEmpty()) {
            directions.setText(info.suggestedDirections);
            facts = LabelFacts.merge(facts, LabelFacts.fromText(info.suggestedDirections));
        }
        String line = blurb;
        if (!normalized.isEmpty() && !normalized.equalsIgnoreCase(textOf(name))) {
            line = "Matched the name to " + normalized + ". " + line;
        }
        status.setText(line);
        if (!timesEdited || minutes.isEmpty()) applySuggest();
        else {
            warnings.clear();
            warnings.addAll(pairNotes());
            showTimes();
        }
    }

    private void applySuggest() {
        MedStore.DayPlan day = MedStore.day(this);
        List<ScheduleAdvisor.Other> others = new ArrayList<>();
        for (MedStore.Med med : MedStore.meds(this)) {
            if (medId != null && medId.equals(med.id)) continue;
            others.add(new ScheduleAdvisor.Other(med.name, med.minutes, med.mineral, med.bindsMinerals));
        }
        LabelFacts merged = LabelFacts.merge(facts, LabelFacts.fromText(textOf(directions)));
        boolean min = mineral || MedRules.mineral(textOf(name)) || MedRules.mineral(normalized);
        boolean bin = binds || MedRules.bindsMinerals(textOf(name)) || MedRules.bindsMinerals(normalized);
        ScheduleAdvisor.Plan plan = ScheduleAdvisor.suggest(textOf(name), textOf(directions), merged, min, bin,
                new ScheduleAdvisor.Day(day.wake, day.breakfast, day.lunch, day.dinner, day.bed), others);
        asNeeded = plan.asNeeded;
        facts = plan.facts;
        minutes.clear();
        reasons.clear();
        for (ScheduleAdvisor.Dose dose : plan.doses) {
            minutes.add(dose.minute);
            reasons.add(dose.reason);
        }
        warnings.clear();
        warnings.addAll(plan.warnings);
        warnings.addAll(pairNotes());
        timesEdited = false;
        showTimes();
    }

    private List<String> pairNotes() {
        int[] mine = new int[minutes.size()];
        for (int i = 0; i < minutes.size(); i++) mine[i] = minutes.get(i);
        boolean min = mineral || MedRules.mineral(textOf(name));
        boolean bin = binds || MedRules.bindsMinerals(textOf(name));
        String self = normalized.isEmpty() ? textOf(name) : normalized;
        List<String> out = new ArrayList<>();
        for (MedStore.Med other : MedStore.meds(this)) {
            if (medId != null && medId.equals(other.id)) continue;
            String generic = other.normalizedName == null || other.normalizedName.isEmpty() ? other.name : other.normalizedName;
            out.addAll(MedRules.notes(self, interaction, min, bin, mine, other.name, generic,
                    other.mineral, other.bindsMinerals, other.minutes));
        }
        return out;
    }

    private void showTimes() {
        timesBox.removeAllViews();
        if (asNeeded && minutes.isEmpty()) {
            timesBox.addView(text("No daily reminder. The directions say as needed. You can still mark it in the panel when you take it, or add a time below.", 14, 0xFFFFFFFF));
        }
        for (int i = 0; i < minutes.size(); i++) {
            final int index = i;
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.VERTICAL);
            row.setPadding(0, Ui.dp(this, 8), 0, Ui.dp(this, 4));
            LinearLayout top = new LinearLayout(this);
            top.setOrientation(LinearLayout.HORIZONTAL);
            TextView when = text(MedTime.clock(minutes.get(i)), 18, Ui.ACCENT);
            when.setOnClickListener(v -> pickTime(index));
            top.addView(when, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
            TextView remove = text("Remove", 14, Ui.MUTED);
            remove.setOnClickListener(v -> {
                if (index >= 0 && index < minutes.size()) {
                    minutes.remove(index);
                    if (index < reasons.size()) reasons.remove(index);
                    timesEdited = true;
                    showTimes();
                }
            });
            top.addView(remove);
            row.addView(top);
            String why = index < reasons.size() ? reasons.get(index) : "";
            if (why != null && !why.isEmpty()) row.addView(text(why, 13, Ui.MUTED));
            timesBox.addView(row);
        }
        warnBox.removeAllViews();
        for (String w : warnings) {
            if (w == null || w.isEmpty()) continue;
            TextView tv = text(w, 14, 0xFFFFB74D);
            tv.setPadding(0, Ui.dp(this, 6), 0, 0);
            warnBox.addView(tv);
        }
    }

    private void pickTime(int index) {
        int current = index >= 0 && index < minutes.size() ? minutes.get(index) : 8 * 60;
        new TimePickerDialog(this, (view, h, m) -> {
            int minute = h * 60 + m;
            if (index >= 0 && index < minutes.size()) {
                minutes.set(index, minute);
                if (index < reasons.size()) reasons.set(index, "You picked this time.");
                else reasons.add("You picked this time.");
            } else {
                minutes.add(minute);
                reasons.add("You picked this time.");
                asNeeded = false;
            }
            timesEdited = true;
            warnings.clear();
            warnings.addAll(pairNotes());
            showTimes();
        }, current / 60, current % 60, false).show();
    }

    private void save() {
        String medName = textOf(name);
        if (medName.isEmpty()) {
            status.setText("Add a name.");
            return;
        }
        if (!timesEdited) applySuggest();
        MedStore.Med med = new MedStore.Med();
        if (medId != null) med.id = medId;
        med.createdAt = createdAt;
        med.name = medName;
        med.strength = textOf(strength);
        med.directions = textOf(directions);
        med.notes = textOf(notes);
        med.count = numberOrNull(count);
        med.refills = numberOrNull(refills);
        LabelParse.Draft dose = LabelParse.parse(med.directions);
        med.perDose = dose.perDose > 0 ? dose.perDose : perDose;
        med.asNeeded = asNeeded && minutes.isEmpty();
        med.minutes = new int[minutes.size()];
        med.reasons = new String[minutes.size()];
        for (int i = 0; i < minutes.size(); i++) {
            med.minutes[i] = minutes.get(i);
            med.reasons[i] = i < reasons.size() && reasons.get(i) != null ? reasons.get(i) : "";
        }
        med.applyFacts(LabelFacts.merge(facts, LabelFacts.fromText(med.directions)));
        med.mineral = mineral || MedRules.mineral(medName) || MedRules.mineral(normalized);
        med.bindsMinerals = binds || MedRules.bindsMinerals(medName) || MedRules.bindsMinerals(normalized);
        med.hasDrugLabel = hasLabel;
        med.supplementLike = supplement;
        med.rxcui = rxcui;
        med.normalizedName = normalized;
        med.blurb = blurb;
        med.interactionText = interaction;
        med.source = source;
        med.warnings = warnings.toArray(new String[0]);
        if (photo != null) med.photo = photo.getName();
        MedStore.save(this, med);
        if (photo != null) MedStore.attachPhoto(this, med, photo);
        DrugLookup.refreshWarnings(this);
        MedNotify.ensure(this);
        EdgePanelService.reload(this);
        finish();
    }

    private Integer numberOrNull(EditText field) {
        String t = textOf(field);
        if (t.isEmpty()) return null;
        try {
            return Integer.parseInt(t);
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private String textOf(EditText field) {
        return field.getText() == null ? "" : field.getText().toString().trim();
    }

    private EditText field(String hint) {
        EditText e = new EditText(this);
        e.setHint(hint);
        e.setHintTextColor(Ui.MUTED);
        e.setTextColor(0xFFFFFFFF);
        e.setSingleLine(true);
        android.graphics.drawable.GradientDrawable bg = new android.graphics.drawable.GradientDrawable();
        bg.setCornerRadius(Ui.dp(this, 12));
        bg.setColor(0xFF2A2A2E);
        e.setBackground(bg);
        int p = Ui.dp(this, 12);
        e.setPadding(p, p, p, p);
        return e;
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
