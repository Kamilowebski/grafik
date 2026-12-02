package pl.grafikpracy;

import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.time.LocalDate;
import java.time.YearMonth;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Consumer;

final class MonthCalendar {
    private static final Locale PL = Locale.forLanguageTag("pl-PL");
    private static final DateTimeFormatter MONTH = DateTimeFormatter.ofPattern("LLLL", PL);
    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("EEEE, d MMMM", PL);
    private static final DateTimeFormatter HOUR = DateTimeFormatter.ofPattern("HH");
    private final MainActivity activity;
    private final Ui ui;
    private final Consumer<LocalDate> openWeek;
    private YearMonth month;
    private LocalDate selected;
    private TextView title;
    private TextView year;
    private LinearLayout grid;
    private LinearLayout detail;
    private LinearLayout summary;

    MonthCalendar(MainActivity activity, Ui ui, LocalDate initial, Consumer<LocalDate> openWeek) {
        this.activity = activity;
        this.ui = ui;
        month = YearMonth.from(initial);
        selected = initial;
        this.openWeek = openWeek;
    }

    void show() {
        LinearLayout body = ui.column();
        body.setPadding(ui.dp(14), ui.dp(3), ui.dp(14), ui.dp(14));
        LinearLayout nav = ui.row();
        nav.addView(ui.button("‹ Tydzień", false, activity::closeMonthPage));
        nav.addView(new View(activity), ui.weight());
        nav.addView(ui.arrow("Poprzedni miesiąc", true, false, () -> move(-1)), size(44, 48));
        nav.addView(ui.button("Dziś", true, () -> {
            selected = LocalDate.now();
            month = YearMonth.from(selected);
            refresh();
        }));
        nav.addView(ui.arrow("Następny miesiąc", false, false, () -> move(1)), size(44, 48));
        body.addView(nav);
        ui.space(body, 8);

        year = ui.text("", 13, Ui.SECONDARY, true);
        body.addView(year);
        title = ui.heading("", 34, Ui.INK);
        body.addView(title);
        ui.space(body, 8);
        LinearLayout headings = ui.row();
        for (String label : new String[]{"Tydz.", "Pn", "Wt", "Śr", "Cz", "Pt", "So", "Nd"}) {
            TextView cell = ui.text(label, 11, Ui.SECONDARY, true);
            cell.setGravity(Gravity.CENTER);
            headings.addView(cell, ui.weight());
        }
        body.addView(headings);
        ui.space(body, 5);
        ui.divider(body, 0);
        grid = ui.column();
        body.addView(grid);
        ui.space(body, 9);
        body.addView(ui.text("Praca · Zmiana nocna · D – dyżur · Wolne", 12, Ui.SECONDARY, false));
        ui.space(body, 16);
        detail = ui.column();
        body.addView(detail);
        ui.space(body, 14);
        ui.divider(body, 0);
        ui.space(body, 12);
        summary = ui.column();
        body.addView(summary);
        ui.space(body, 8);
        body.addView(ui.button("Udostępnij miesiąc", false, () -> activity.shareSchedule(month.atDay(1), true)));

        SwipeScrollView page = new SwipeScrollView(activity, this::move);
        page.setVerticalScrollBarEnabled(false);
        page.addView(body, new ScrollView.LayoutParams(-1, -2));
        refresh();
        activity.showMonthPage(page);
    }

    private LinearLayout.LayoutParams size(int width, int height) {
        return new LinearLayout.LayoutParams(ui.dp(width), ui.dp(height));
    }

    private void move(int direction) {
        month = month.plusMonths(direction);
        selected = month.atDay(Math.min(selected.getDayOfMonth(), month.lengthOfMonth()));
        refresh();
        ui.enter(grid, direction * 10, 0);
    }

    private void refresh() {
        LocalDate first = month.atDay(1);
        LocalDate today = LocalDate.now();
        String label = first.format(MONTH);
        title.setText(label.substring(0, 1).toUpperCase(PL) + label.substring(1));
        year.setText(Integer.toString(month.getYear()));
        List<Shift> shifts = Store.shifts(activity);
        Map<LocalDate, DayPlan> plans = Store.days(activity);
        grid.removeAllViews();
        LocalDate start = MainActivity.monday(first);
        int weekCount = (first.getDayOfWeek().getValue() + month.lengthOfMonth() + 5) / 7;
        int free = 0;
        for (int week = 0; week < weekCount; week++) {
            LocalDate monday = start.plusWeeks(week);
            LinearLayout row = ui.row();
            if (monday.equals(MainActivity.monday(selected))) {
                row.setBackground(ui.shape(0xFFEEEDE7, 9, 0));
            }
            TextView number = ui.text(String.valueOf(MainActivity.weekNumber(monday)), 11, Ui.SECONDARY, true);
            number.setContentDescription("Tydzień " + number.getText());
            number.setGravity(Gravity.CENTER);
            row.addView(number, ui.weight());
            for (int offset = 0; offset < 7; offset++) {
                LocalDate date = monday.plusDays(offset);
                if (YearMonth.from(date).equals(month)) {
                    DayAgenda agenda = new DayAgenda(date, shifts, plans);
                    if (agenda.freeAllDay()) {
                        free++;
                    }
                    row.addView(dayCell(date, today, agenda), new LinearLayout.LayoutParams(0, -2, 1));
                } else {
                    TextView outside = ui.text(Integer.toString(date.getDayOfMonth()), 12, Ui.SECONDARY, false);
                    outside.setGravity(Gravity.CENTER);
                    outside.setAlpha(0.55f);
                    outside.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
                    row.addView(outside, ui.weight());
                }
            }
            grid.addView(row);
            ui.divider(grid, 0);
        }
        showDay(new DayAgenda(selected, shifts, plans), today);
        ScheduleTotals totals = ScheduleTotals.forPeriod(shifts, plans, first, first.plusMonths(1));
        summary.removeAllViews();
        summary.addView(ui.heading("Miesiąc w liczbach", 19, Ui.INK));
        ui.space(summary, 4);
        summary.addView(ui.text(ShiftHours.durationLabel(totals.minutes) + " pracy", 25, Ui.INK, true));
        summary.addView(ui.text(MainActivity.shiftCount(totals.shifts) + " · " + totals.dutyNights
                + " dyż. · " + free + " całe dni wolne", 13, Ui.SECONDARY, false));
        summary.addView(ui.button("Godziny i urlop", false,
                () -> new ScheduleOverview(activity, ui, selected).showMonth()));
    }

    private View dayCell(LocalDate date, LocalDate today, DayAgenda agenda) {
        LinearLayout cell = ui.column();
        cell.setGravity(Gravity.CENTER);
        cell.setMinimumHeight(ui.dp(52));
        cell.setPadding(ui.dp(1), ui.dp(4), ui.dp(1), ui.dp(4));
        TextView number = ui.text(String.valueOf(date.getDayOfMonth()), 14,
                date.equals(today) ? Ui.WHITE : Ui.INK, true);
        number.setGravity(Gravity.CENTER);
        if (date.equals(today)) {
            number.setBackground(ui.shape(Ui.INK, 16, 0));
        }
        cell.addView(number, size(26, 24));
        String badge = "Wolne";
        int fill = Ui.FREE_TINT;
        int ink = Ui.FREE;
        if (!agenda.plan.isAbsent() && !agenda.shifts.isEmpty()) {
            Shift first = agenda.shifts.get(0);
            badge = first.start.format(HOUR) + (agenda.shifts.size() > 1 ? "+" : "");
            fill = first.endNextDay ? Ui.NIGHT : Ui.ACCENT;
            ink = Ui.WHITE;
        } else if (agenda.plan.nightDuty) {
            badge = agenda.plan.dutyHours == null ? "D" : "D " + agenda.plan.dutyHours.start.format(HOUR);
            fill = Ui.DUTY_TINT;
            ink = Ui.DUTY;
        } else if (!agenda.freeAllDay()) {
            badge = "→" + agenda.previousEnd().format(HOUR);
            fill = Ui.TINT;
            ink = Ui.NIGHT;
        }
        TextView indicator = ui.text(badge, 10, ink, true);
        indicator.setGravity(Gravity.CENTER);
        indicator.setPadding(ui.dp(2), 0, ui.dp(2), 0);
        indicator.setBackground(ui.shape(fill, 6, 0));
        cell.addView(indicator, new LinearLayout.LayoutParams(-1, -2));
        String details = agenda.plan.isAbsent() ? agenda.plan.status.label : "";
        for (Shift shift : agenda.shifts) {
            details += ", " + DayAgenda.range(shift);
        }
        if (agenda.plan.nightDuty) {
            details += ", dyżur nocny";
        } else if (agenda.free()) {
            details += agenda.freeAllDay() ? ", wolne" : ", wolne od " + agenda.previousEnd().format(ShiftHours.TIME);
        }
        cell.setContentDescription(date.format(DATE) + details);
        ui.action(cell, date.equals(selected) ? 0xFFE0E4F0 : 0, 8, 0, () -> {
            selected = date;
            refresh();
        });
        cell.setSelected(date.equals(selected));
        return cell;
    }

    private void showDay(DayAgenda agenda, LocalDate today) {
        detail.removeAllViews();
        detail.addView(ui.text(selected.format(DATE) + (selected.equals(today) ? " · dziś" : ""),
                13, Ui.SECONDARY, true));
        ui.space(detail, 4);
        for (Shift shift : agenda.shifts) {
            detail.addView(activity.shiftButton(selected, shift, agenda.plan.isAbsent()));
        }
        if (agenda.plan.nightDuty) {
            detail.addView(ui.text(agenda.plan.dutyHours == null ? "Dyżur nocny"
                    : "Dyżur nocny · " + agenda.plan.dutyHours.range(), 17, Ui.DUTY, true));
        }
        if (agenda.plan.isAbsent() || agenda.free()) {
            detail.addView(ui.text(agenda.plan.isAbsent() ? agenda.plan.status.label
                    : agenda.freeAllDay() ? "Cały dzień wolny" : "Dzień wolny od "
                        + agenda.previousEnd().format(ShiftHours.TIME), 21, Ui.FREE, true));
        }
        DayTimeline timeline = new DayTimeline(activity, agenda.free());
        agenda.drawOn(timeline);
        detail.addView(timeline, new LinearLayout.LayoutParams(-1, ui.dp(17)));
        LinearLayout actions = ui.row();
        actions.addView(ui.button("Opcje dnia", true, () -> {
            activity.closeMonthPage();
            activity.dayActions(selected);
        }), ui.weight());
        ui.gap(actions, 8);
        actions.addView(ui.button("Otwórz tydzień", false, () -> {
            activity.closeMonthPage();
            openWeek.accept(selected);
        }), ui.weight());
        detail.addView(actions);
    }
}
