package pl.grafikpracy;

import android.app.AlertDialog;
import android.content.res.ColorStateList;
import android.graphics.drawable.StateListDrawable;
import android.view.Gravity;
import android.view.View;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.Switch;
import android.widget.TextView;

import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

final class WeekPlanner {
    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("EEE, dd.MM",
            Locale.forLanguageTag("pl-PL"));

    private final MainActivity activity;
    private final Ui ui;
    private final LocalDate monday;
    private final CheckBox[] days = new CheckBox[7];
    private final ShiftHours[] workOverrides = new ShiftHours[7];
    private final ShiftHours[] dutyOverrides = new ShiftHours[7];
    private ShiftHours.Controls template;
    private LinearLayout previews;
    private LinearLayout alarmSection;
    private TextView summary;
    private TextView error;
    private TextView workButton;
    private TextView dutyButton;
    private Switch alarm;
    private EditText lead;
    private boolean duty;
    private ShiftHours workHours = ShiftHours.DEFAULT;
    private ShiftHours dutyHours = new ShiftHours(java.time.LocalTime.of(20, 0), 720);

    WeekPlanner(MainActivity activity, Ui ui, LocalDate monday) {
        this.activity = activity;
        this.ui = ui;
        this.monday = monday;
    }

    void show(String weekRange) {
        LinearLayout form = ui.column();
        form.setPadding(ui.dp(17), ui.dp(9), ui.dp(17), ui.dp(14));
        form.setFocusableInTouchMode(true);
        form.addView(ui.text(weekRange, 13, Ui.SECONDARY, true));
        form.addView(ui.heading("Tydzień " + MainActivity.weekNumber(monday), 30, Ui.INK));
        ui.space(form, 10);
        form.addView(ui.heading("Wybierz dni", 16, Ui.INK));
        addDays(form);
        LinearLayout presets = ui.row();
        addPreset(presets, "Pon.–pt.", 5);
        ui.gap(presets, 5);
        addPreset(presets, "Cały tydzień", 7);
        ui.gap(presets, 5);
        addPreset(presets, "Wyczyść", 0);
        form.addView(presets);

        ui.space(form, 10);
        ui.divider(form, 0);
        ui.space(form, 8);
        LinearLayout kind = ui.row();
        workButton = ui.button("Praca", true, () -> setDuty(false));
        workButton.setSelected(true);
        dutyButton = ui.button("Dyżur", false, () -> setDuty(true));
        kind.addView(workButton, ui.weight());
        ui.gap(kind, 6);
        kind.addView(dutyButton, ui.weight());
        form.addView(kind);
        ui.space(form, 6);
        template = new ShiftHours.Controls(activity, ui, form, ShiftHours.DEFAULT, this::refresh);
        alarmSection = ui.column();
        alarm = ui.toggle("Ustaw budziki", true);
        alarmSection.addView(alarm);
        lead = activity.minutesField(Store.defaultLead(activity));
        lead.setContentDescription("Ile minut przed każdą zmianą?");
        TextView leadLabel = ui.text("Ile minut przed każdą zmianą?", 13, Ui.SECONDARY, true);
        alarmSection.addView(leadLabel);
        ui.space(alarmSection, 4);
        alarmSection.addView(lead);
        alarm.setOnCheckedChangeListener((view, checked) -> {
            leadLabel.setVisibility(checked ? View.VISIBLE : View.GONE);
            lead.setVisibility(checked ? View.VISIBLE : View.GONE);
        });
        form.addView(alarmSection);

        ui.space(form, 12);
        ui.divider(form, 0);
        ui.space(form, 8);
        summary = ui.heading("", 18, Ui.INK);
        summary.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        form.addView(summary);
        previews = ui.column();
        form.addView(previews);
        error = ui.text("", 14, Ui.LEAVE, true);
        error.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        form.addView(error);
        refresh();

        AlertDialog dialog = ui.sheet().setTitle("Zaplanuj tydzień")
                .setView(activity.dialogScroll(form)).setNegativeButton("Anuluj", null)
                .setPositiveButton("Zapisz tydzień", null).create();
        dialog.show();
        form.requestFocus();
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(button -> save(dialog));
    }

    private void addPreset(LinearLayout row, String label, int count) {
        TextView button = ui.button(label, false, () -> select(count));
        button.setTextSize(13);
        button.setPadding(ui.dp(3), ui.dp(5), ui.dp(3), ui.dp(5));
        row.addView(button, ui.weight());
    }

    private void addDays(LinearLayout form) {
        LinearLayout row = ui.row();
        String[] labels = {"Pn", "Wt", "Śr", "Cz", "Pt", "So", "Nd"};
        for (int index = 0; index < labels.length; index++) {
            if (index > 0) {
                ui.gap(row, 2);
            }
            LocalDate date = monday.plusDays(index);
            CheckBox day = new CheckBox(activity);
            day.setText(labels[index]);
            day.setGravity(Gravity.CENTER);
            day.setTextSize(13);
            day.setMinHeight(ui.dp(48));
            day.setPadding(0, 0, 0, 0);
            day.setButtonDrawable((android.graphics.drawable.Drawable) null);
            int[][] states = {new int[]{android.R.attr.state_checked}, new int[0]};
            StateListDrawable shape = new StateListDrawable();
            shape.addState(states[0], ui.shape(Ui.INK, 26, 0));
            shape.addState(states[1], ui.shape(0, 26, Ui.BORDER));
            day.setBackground(shape);
            day.setTextColor(new ColorStateList(states, new int[]{Ui.WHITE, Ui.INK}));
            day.setContentDescription(date.format(DATE));
            day.setChecked(index < 5);
            day.setOnClickListener(view -> refresh());
            days[index] = day;
            row.addView(day, ui.weight());
        }
        form.addView(row);
    }

    private void setDuty(boolean useDuty) {
        if (duty == useDuty) {
            return;
        }
        if (duty) {
            dutyHours = template.value();
        } else {
            workHours = template.value();
        }
        duty = useDuty;
        ui.action(workButton, duty ? Ui.TINT : Ui.INK, 24, 0, () -> setDuty(false));
        ui.action(dutyButton, duty ? Ui.DUTY_TINT : Ui.TINT, 24, 0, () -> setDuty(true));
        workButton.setTextColor(duty ? Ui.ACCENT : Ui.WHITE);
        dutyButton.setTextColor(duty ? Ui.DUTY : Ui.ACCENT);
        workButton.setSelected(!duty);
        dutyButton.setSelected(duty);
        alarmSection.setVisibility(duty ? View.GONE : View.VISIBLE);
        template.update(duty ? dutyHours : workHours);
    }

    private void customize(int index) {
        LinearLayout content = ui.column();
        content.setPadding(ui.dp(16), ui.dp(10), ui.dp(16), ui.dp(8));
        ShiftHours.Controls controls = new ShiftHours.Controls(activity, ui, content, hours(index), () -> {});
        ui.dialog().setTitle(monday.plusDays(index).format(DATE))
                .setView(content).setNegativeButton("Anuluj", null)
                .setNeutralButton("Wspólne godziny", (dialog, which) -> {
                    overrides()[index] = null;
                    refresh();
                })
                .setPositiveButton("Ustaw", (dialog, which) -> {
                    overrides()[index] = controls.value();
                    days[index].setChecked(true);
                    refresh();
                }).show();
    }

    private void select(int count) {
        for (int day = 0; day < days.length; day++) {
            days[day].setChecked(day < count);
        }
        refresh();
    }

    private ShiftHours[] overrides() {
        return duty ? dutyOverrides : workOverrides;
    }

    private ShiftHours hours(int index) {
        ShiftHours specific = overrides()[index];
        return specific == null ? template.value() : specific;
    }

    private void refresh() {
        previews.removeAllViews();
        int total = 0;
        for (int index = 0; index < days.length; index++) {
            LocalDate date = monday.plusDays(index);
            ShiftHours hours = hours(index);
            boolean selected = days[index].isChecked();
            if (selected) {
                total += hours.minutes;
            }
            LinearLayout row = ui.row();
            row.setMinimumHeight(ui.dp(48));
            row.addView(ui.text(date.format(DATE), 12, Ui.INK, true),
                    new LinearLayout.LayoutParams(ui.dp(72), -2));
            DayTimeline timeline = new DayTimeline(activity, !selected);
            ShiftHours previous = index > 0 && days[index - 1].isChecked() ? hours(index - 1) : null;
            boolean carry = previous != null && previous.nextDay()
                    && DayTimeline.minute(previous.end()) != 0;
            if (carry) {
                timeline.add(0, DayTimeline.minute(previous.end()), duty ? Ui.DUTY : Ui.NIGHT);
            }
            if (selected) {
                timeline.add(DayTimeline.minute(hours.start),
                        hours.nextDay() ? 1440 : DayTimeline.minute(hours.end()),
                        duty ? Ui.DUTY : Ui.ACCENT);
            }
            row.addView(timeline, new LinearLayout.LayoutParams(0, ui.dp(15), 1));
            ui.gap(row, 7);
            String text = selected ? hours.range() : carry
                    ? "Do " + previous.end().format(ShiftHours.TIME) : "Pominięto";
            row.addView(ui.text(text, 12, Ui.SECONDARY, false));
            row.setContentDescription(date.format(DATE) + ", " + text + ", ustaw godziny");
            final int day = index;
            ui.action(row, 0, 9, 0, () -> customize(day));
            previews.addView(row);
            ui.divider(previews, 0);
        }
        summary.setText("Podgląd · " + ShiftHours.durationLabel(total) + (duty ? " dyżurów" : " pracy"));
        error.setVisibility(View.GONE);
    }

    private void save(AlertDialog dialog) {
        Set<LocalDate> selected = new LinkedHashSet<>();
        for (int index = 0; index < days.length; index++) {
            if (days[index].isChecked()) {
                selected.add(monday.plusDays(index));
            }
        }
        if (selected.isEmpty()) {
            showError("Wybierz co najmniej jeden dzień.");
            return;
        }
        if (duty) {
            Map<LocalDate, ShiftHours> duties = new java.util.LinkedHashMap<>();
            for (LocalDate date : selected) {
                duties.put(date, hours(date.getDayOfWeek().getValue() - 1));
            }
            activity.saveDuties(duties);
            dialog.dismiss();
            return;
        }
        Integer alarmLead = alarm.isChecked() ? activity.readMinutes(lead) : Integer.valueOf(-1);
        if (alarmLead == null) {
            return;
        }
        List<Shift> shifts = new ArrayList<>();
        ZoneId zone = ZoneId.systemDefault();
        for (LocalDate date : selected) {
            Shift shift = hours(date.getDayOfWeek().getValue() - 1).toShift(date, zone, alarmLead, null);
            if (!shift.hasValidTimes()) {
                showError("Sprawdź godziny zmiany " + date.format(DATE) + " w dniu zmiany czasu.");
                return;
            }
            shifts.add(shift);
        }
        activity.saveWeek(monday, shifts, false);
        dialog.dismiss();
    }

    private void showError(String message) {
        error.setText(message);
        error.setVisibility(View.VISIBLE);
        error.post(() -> error.requestRectangleOnScreen(
                new android.graphics.Rect(0, 0, error.getWidth(), error.getHeight())));
    }
}
