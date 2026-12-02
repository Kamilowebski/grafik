package pl.grafikpracy;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.app.NotificationManager;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;
import android.text.InputType;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.WindowInsets;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.time.temporal.TemporalAdjusters;
import java.time.temporal.WeekFields;
import java.util.List;
import java.util.Map;
import java.util.Collections;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Consumer;
import java.util.function.BiFunction;

public final class MainActivity extends Activity {
    private static final Locale PL = Locale.forLanguageTag("pl-PL");
    private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("EEEE", PL);
    private static final DateTimeFormatter DAY_MONTH = DateTimeFormatter.ofPattern("d MMMM", PL);
    private static final DateTimeFormatter DAY_NUMBER = DateTimeFormatter.ofPattern("dd.MM", PL);
    private static final DateTimeFormatter FULL_DATE = DateTimeFormatter.ofPattern("EEEE, d MMMM yyyy", PL);
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("HH:mm", PL);
    private static final int CALENDAR_PERMISSION = 1;
    private static final ExecutorService DISK = Executors.newSingleThreadExecutor();

    private Ui ui;
    private LocalDate week;
    private FrameLayout host;
    private LinearLayout root;
    private SideMenu sideMenu;
    private Runnable removeMenuBackCallback;
    private WeekPager pager;
    private View monthPage;
    private Runnable removeMonthBackCallback;
    private TextView calendarStatus;
    private TextView calendarButton;
    private TextView calendarRetry;
    private final Runnable onRingingChanged = () -> render(true);

    @Override
    public void onCreate(Bundle state) {
        super.onCreate(state);
        ui = new Ui(this);
        NotificationChannels.register(this);
        week = state == null ? weekFromIntent(getIntent(), monday(LocalDate.now()))
                : LocalDate.parse(state.getString("week"));
        host = new FrameLayout(this);
        host.setBackgroundColor(Ui.BACKGROUND);
        root = ui.column();
        host.addView(root, new FrameLayout.LayoutParams(-1, -1));
        host.setOnApplyWindowInsetsListener((view, insets) -> {
            if (Build.VERSION.SDK_INT >= 30) {
                android.graphics.Insets bars = insets.getInsets(WindowInsets.Type.systemBars()
                        | WindowInsets.Type.displayCutout());
                view.setPadding(bars.left, bars.top, bars.right, bars.bottom);
                return WindowInsets.CONSUMED;
            }
            view.setPadding(insets.getSystemWindowInsetLeft(), insets.getSystemWindowInsetTop(),
                    insets.getSystemWindowInsetRight(), insets.getSystemWindowInsetBottom());
            return insets.consumeSystemWindowInsets();
        });
        if (Build.VERSION.SDK_INT < 35) {
            getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                    | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
                    | View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR | View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR);
        }
        setContentView(host);
        host.requestApplyInsets();
    }

    @Override
    protected void onStart() {
        super.onStart();
        AlarmService.onRingingChanged = onRingingChanged;
    }

    @Override
    protected void onStop() {
        if (AlarmService.onRingingChanged == onRingingChanged) {
            AlarmService.onRingingChanged = null;
        }
        super.onStop();
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (monthPage == null) {
            render(true);
        }
        Alarms.restore(this);
        DISK.execute(() -> {
            Reminders.restore(getApplicationContext());
            GoogleCalendar.sync(getApplicationContext(), false);
        });
    }

    @Override
    protected void onSaveInstanceState(Bundle state) {
        state.putString("week", week.toString());
        super.onSaveInstanceState(state);
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        if (Reminders.OPEN_WEEK.equals(intent.getAction())) {
            week = weekFromIntent(intent, week);
            render(false);
        }
    }

    private static LocalDate weekFromIntent(Intent intent, LocalDate fallback) {
        String date = intent.getStringExtra("date");
        if (!Reminders.OPEN_WEEK.equals(intent.getAction()) || date == null) {
            return fallback;
        }
        try {
            LocalDate opened = LocalDate.parse(date);
            return opened.getYear() >= 1 && opened.getYear() <= 9999 ? monday(opened) : fallback;
        } catch (java.time.format.DateTimeParseException exception) {
            return fallback;
        }
    }

    static LocalDate monday(LocalDate date) {
        return date.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
    }

    static int weekNumber(LocalDate date) {
        return date.get(WeekFields.ISO.weekOfWeekBasedYear());
    }

    static String weekLabel(LocalDate date) {
        return "Tydzień " + weekNumber(date) + " · " + date.get(WeekFields.ISO.weekBasedYear());
    }

    private void render(boolean preserveScroll) {
        int previousScroll = preserveScroll && pager != null ? currentPage().getScrollY() : 0;
        closeMonthPage();
        if (sideMenu != null && AlarmService.ringing) {
            sideMenu.dismiss();
        }
        root.removeAllViews();
        LocalDate today = LocalDate.now();

        LinearLayout header = ui.row();
        header.setPadding(ui.dp(14), ui.dp(3), ui.dp(16), ui.dp(6));
        ImageView menu = new ImageView(this);
        menu.setImageResource(R.drawable.drawer_menu);
        menu.setContentDescription("Otwórz menu");
        menu.setPadding(ui.dp(11), ui.dp(11), ui.dp(11), ui.dp(11));
        ui.action(menu, 0, 24, 0, this::showWeekMenu);
        header.addView(menu, new LinearLayout.LayoutParams(ui.dp(48), ui.dp(48)));
        ui.gap(header, 10);
        TextView title = ui.heading("Grafik pracy", 25, Ui.INK);
        title.setSingleLine(true);
        title.setEllipsize(TextUtils.TruncateAt.END);
        header.addView(title, ui.weight());
        TextView todayShortcut = ui.button("Dziś", false, () -> changeWeek(monday(LocalDate.now())));
        todayShortcut.setContentDescription("Wróć do bieżącego tygodnia");
        todayShortcut.setMinWidth(ui.dp(52));
        todayShortcut.setPadding(ui.dp(9), 0, ui.dp(9), 0);
        header.addView(todayShortcut, new LinearLayout.LayoutParams(-2, ui.dp(48)));
        ui.gap(header, 5);
        TextView add = icon("+", "Dodaj zmianę", true,
                () -> edit(monday(today).equals(week) ? today : week, null));
        header.addView(add, new LinearLayout.LayoutParams(ui.dp(48), ui.dp(48)));
        root.addView(header);

        if (AlarmService.ringing) {
            TextView stop = ui.button("Wyłącz budzik", true,
                    () -> stopService(new Intent(this, AlarmService.class)));
            LinearLayout.LayoutParams position = new LinearLayout.LayoutParams(-1, -2);
            position.setMargins(ui.dp(12), 0, ui.dp(12), ui.dp(6));
            root.addView(stop, position);
        }

        List<Shift> shifts = Store.shifts(this);
        Map<LocalDate, DayPlan> plans = Store.days(this);
        pager = new WeekPager(this, week, start -> buildWeekPage(start, today, shifts, plans),
                selected -> week = selected);
        root.addView(pager, new LinearLayout.LayoutParams(-1, 0, 1));
        if (previousScroll > 0) {
            WeekPage current = currentPage();
            current.post(() -> current.scrollTo(0, previousScroll));
        }
    }

    private WeekPage buildWeekPage(LocalDate start, LocalDate today, List<Shift> shifts,
            Map<LocalDate, DayPlan> plans) {
        WeekPage scroll = new WeekPage();
        List<Shift> visible = shifts.stream().filter(shift -> !shift.deleted
                && !shift.date.isBefore(start.minusDays(1)) && shift.date.isBefore(start.plusWeeks(1)))
                .collect(java.util.stream.Collectors.toList());
        LinearLayout page = ui.column();
        page.setPadding(ui.dp(16), ui.dp(2), ui.dp(16), ui.dp(8));
        scroll.addView(page, new ScrollView.LayoutParams(-1, -2));
        page.addView(weekCard(start, visible, plans));
        LinearLayout scale = ui.row();
        scale.addView(new View(this), new LinearLayout.LayoutParams(ui.dp(56), 1));
        String[] times = {"0", "6", "12", "18", "24"};
        for (int index = 0; index < times.length; index++) {
            TextView hour = ui.text(times[index], 11, Ui.SECONDARY, false);
            hour.setGravity(index == 0 ? Gravity.START : index == 4 ? Gravity.END : Gravity.CENTER);
            scale.addView(hour, new LinearLayout.LayoutParams(0, -2, index == 0 || index == 4 ? 1 : 2));
        }
        page.addView(scale);
        ui.space(page, 4);
        for (int day = 0; day < 7; day++) {
            LocalDate date = start.plusDays(day);
            if (day > 0) {
                ui.divider(scroll.days, 0);
            }
            scroll.days.addView(dayCard(date, today, new DayAgenda(date, visible, plans)),
                    new LinearLayout.LayoutParams(-1, -2, 1));
        }
        page.addView(scroll.days, new LinearLayout.LayoutParams(-1, -2, 1));
        return scroll;
    }

    private void showWeekMenu() {
        if (sideMenu != null) {
            return;
        }
        Map<LocalDate, DayPlan> plans = Store.days(this);
        String upcoming = Store.shifts(this).stream().filter(shift -> !shift.deleted
                        && shift.startsAt().toInstant().isAfter(java.time.Instant.now())
                        && !plans.getOrDefault(shift.date, DayPlan.EMPTY).isAbsent())
                .min(java.util.Comparator.comparing(Shift::startsAt))
                .map(shift -> shift.date.format(DAY_NUMBER) + " · " + shift.start.format(TIME))
                .orElse("");
        SideMenu menu = new SideMenu(this, ui, weekLabel(week), upcoming, () -> {
            sideMenu = null;
            root.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_AUTO);
            if (removeMenuBackCallback != null) {
                removeMenuBackCallback.run();
                removeMenuBackCallback = null;
            }
        });
        menu.add(R.drawable.drawer_month, "Widok miesiąca",
                () -> showMonth(overviewDate()));
        menu.add(R.drawable.drawer_hours, "Godziny i urlop",
                () -> new ScheduleOverview(this, ui, overviewDate()).show());
        menu.divider();
        menu.add(R.drawable.drawer_plan, "Zaplanuj tydzień",
                () -> new WeekPlanner(this, ui, week).show(weekRange(week) + " · " + weekLabel(week)));
        menu.add(R.drawable.drawer_mark, "Oznaczenia tygodnia", this::weekActions);
        menu.add(R.drawable.drawer_copy, "Kopiuj poprzedni tydzień", this::copyWeek);
        menu.add(R.drawable.drawer_share, "Udostępnij tydzień", () -> shareSchedule(week, false));
        menu.divider();
        if (!Alarms.allowed(this)) {
            menu.add(R.drawable.drawer_alarm, "Włącz dokładne budziki", this::exactPermission);
        }
        menu.add(R.drawable.ic_notification, "Powiadomienia", this::notificationCategories);
        menu.add(R.drawable.drawer_settings, "Ustawienia", this::settings);
        sideMenu = menu;
        root.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
        menu.show(host);
        if (Build.VERSION.SDK_INT >= 33) {
            removeMenuBackCallback = registerOverlayBack(menu::dismiss);
        }
    }

    private TextView icon(String symbol, String description, boolean primary, Runnable action) {
        TextView icon = ui.text(symbol, 23, primary ? Ui.WHITE : Ui.ACCENT, true);
        icon.setGravity(Gravity.CENTER);
        icon.setContentDescription(description);
        ui.action(icon, primary ? Ui.INK : Ui.TINT, 24, 0, action);
        return icon;
    }

    private WeekPage currentPage() {
        return (WeekPage) pager.currentPage();
    }

    private final class WeekPage extends ScrollView {
        final LinearLayout days = ui.column();

        WeekPage() {
            super(MainActivity.this);
            setFillViewport(true);
            setVerticalScrollBarEnabled(false);
            setBackgroundColor(Ui.BACKGROUND);
        }
    }

    private LinearLayout weekCard(LocalDate start, List<Shift> shifts, Map<LocalDate, DayPlan> plans) {
        LinearLayout card = ui.column();
        ui.space(card, 2);
        LinearLayout navigation = ui.row();
        LinearLayout labels = ui.column();
        labels.addView(ui.text(weekRange(start) + " · " + start.get(WeekFields.ISO.weekBasedYear()),
                13, Ui.SECONDARY, true));
        labels.addView(ui.heading("Tydzień " + weekNumber(start), 32, Ui.INK));
        navigation.addView(labels, ui.weight());
        View previous = ui.arrow("Poprzedni tydzień", true, false, () -> changeWeek(start.minusWeeks(1)));
        navigation.addView(previous, new LinearLayout.LayoutParams(ui.dp(44), ui.dp(48)));
        View next = ui.arrow("Następny tydzień", false, false, () -> changeWeek(start.plusWeeks(1)));
        navigation.addView(next, new LinearLayout.LayoutParams(ui.dp(44), ui.dp(48)));
        card.addView(navigation);
        ui.space(card, 5);

        ScheduleTotals totals = ScheduleTotals.forPeriod(shifts, plans, start, start.plusWeeks(1));
        int free = 0;
        for (int day = 0; day < 7; day++) {
            if (new DayAgenda(start.plusDays(day), shifts, plans).freeAllDay()) {
                free++;
            }
        }
        LinearLayout tools = ui.row();
        LinearLayout counts = ui.column();
        counts.addView(ui.text(ShiftHours.durationLabel(totals.minutes) + " pracy", 14, Ui.ACCENT, true));
        String statuses = totals.dutyNights + " dyż. · " + free + " całe dni wolne";
        counts.addView(ui.text(statuses, 12, Ui.SECONDARY, false));
        tools.addView(counts, ui.weight());
        tools.addView(ui.button("Miesiąc", false, () -> showMonth(
                monday(LocalDate.now()).equals(start) ? LocalDate.now() : start)));
        card.addView(tools);
        ui.space(card, 5);
        return card;
    }

    private void showMonth(LocalDate date) {
        new MonthCalendar(this, ui, date, this::openDay).show();
    }

    private String weekRange(LocalDate start) {
        LocalDate end = start.plusDays(6);
        if (start.getMonth() == end.getMonth()) {
            return start.getDayOfMonth() + "–" + end.format(DAY_MONTH);
        }
        return start.format(DAY_NUMBER) + "–" + end.format(DAY_NUMBER);
    }

    static String shiftCount(int count) {
        int last = count % 10;
        int lastTwo = count % 100;
        if (count == 1) {
            return "1 zmiana";
        }
        if (last >= 2 && last <= 4 && (lastTwo < 12 || lastTwo > 14)) {
            return count + " zmiany";
        }
        return count + " zmian";
    }

    private void changeWeek(LocalDate newWeek) {
        pager.show(newWeek, () -> currentPage().smoothScrollTo(0, 0));
    }

    private LinearLayout dayCard(LocalDate date, LocalDate today, DayAgenda agenda) {
        LinearLayout card = ui.column();
        card.setGravity(Gravity.CENTER_VERTICAL);
        boolean isToday = date.equals(today);
        ui.action(card, isToday ? 0xFFEDEDE8 : 0, 14, 0, () -> dayActions(date));
        card.setContentDescription("Opcje dnia, " + date.format(FULL_DATE)
                + (agenda.plan.isAbsent() ? ", " + agenda.plan.status.label : "")
                + (agenda.plan.nightDuty ? ", dyżur nocny" : ""));
        card.setPadding(0, ui.dp(7), 0, ui.dp(7));
        LinearLayout row = ui.row();
        row.setGravity(Gravity.TOP);
        LinearLayout dateLabel = ui.column();
        dateLabel.setGravity(Gravity.CENTER_HORIZONTAL);
        String day = date.format(DAY).substring(0, 3).toUpperCase(PL);
        dateLabel.addView(ui.text(day, 11, Ui.SECONDARY, true));
        TextView number = ui.text(String.valueOf(date.getDayOfMonth()), 21,
                isToday ? Ui.WHITE : Ui.INK, true);
        number.setGravity(Gravity.CENTER);
        if (isToday) {
            number.setBackground(ui.shape(Ui.INK, 24, 0));
        }
        dateLabel.addView(number, new LinearLayout.LayoutParams(ui.dp(32), ui.dp(32)));
        if (isToday) {
            dateLabel.addView(ui.text("Dziś", 10, Ui.INK, true));
        }
        dateLabel.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
        row.addView(dateLabel, new LinearLayout.LayoutParams(ui.dp(49), -2));
        ui.gap(row, 7);
        LinearLayout entries = ui.column();
        for (Shift shift : agenda.shifts) {
            entries.addView(shiftButton(date, shift, agenda.plan.isAbsent()));
        }
        if (agenda.plan.nightDuty) {
            entries.addView(ui.text("Dyżur nocny", 12, Ui.DUTY, true));
            if (agenda.plan.dutyHours != null) {
                entries.addView(ui.text(agenda.plan.dutyHours.range(), 19, Ui.INK, true));
            }
        }
        if (agenda.plan.isAbsent() || agenda.free()) {
            String label = agenda.plan.isAbsent() ? agenda.plan.status.label
                    : agenda.freeAllDay() ? "Cały dzień wolny" : "Dzień wolny";
            entries.addView(ui.text(label, 18, Ui.FREE, true));
        }
        DayTimeline timeline = new DayTimeline(this, agenda.free());
        agenda.drawOn(timeline);
        if (isToday) {
            timeline.mark(LocalTime.now());
        }
        entries.addView(timeline, new LinearLayout.LayoutParams(-1, ui.dp(12)));
        if (!agenda.previousEnd().equals(LocalTime.MIDNIGHT)) {
            String text = (agenda.free() ? "Wolne od " : "Z poprzedniego dnia do ")
                    + agenda.previousEnd().format(TIME);
            entries.addView(ui.text(text, 12, Ui.SECONDARY, false));
        }
        row.addView(entries, ui.weight());
        card.addView(row);
        return card;
    }

    LinearLayout shiftButton(LocalDate date, Shift shift, boolean paused) {
        LinearLayout button = ui.column();
        button.setMinimumHeight(ui.dp(48));
        String hours = DayAgenda.range(shift);
        button.addView(ui.text(DayAgenda.workLabel(shift), 12, Ui.ACCENT, true));
        LinearLayout heading = ui.row();
        heading.addView(ui.text(hours, 21, paused ? Ui.SECONDARY : Ui.INK, true), ui.weight());
        heading.addView(ui.text(ShiftHours.durationLabel(shift.nominalMinutes()), 12, Ui.SECONDARY, true));
        button.addView(heading);
        java.time.ZonedDateTime alarmTime = shift.startsAt().minusMinutes(shift.lead);
        String alarm = shift.lead < 0 ? "Bez budzika" : "Budzik " + alarmTime.format(TIME);
        if (shift.lead >= 0 && !alarmTime.toLocalDate().equals(date)) {
            alarm += " · " + alarmTime.format(DAY_NUMBER);
        }
        if (paused) {
            alarm = "Wstrzymana zmiana";
        }
        button.addView(ui.text(alarm, 12, Ui.SECONDARY, false));
        if (!shift.note.isEmpty()) {
            TextView note = ui.text(shift.note, 12, Ui.SECONDARY, false);
            note.setMaxLines(2);
            note.setEllipsize(TextUtils.TruncateAt.END);
            button.addView(note);
        }
        button.setContentDescription("Edytuj zmianę, " + date.format(FULL_DATE) + ", " + hours + ", " + alarm
                + (shift.note.isEmpty() ? "" : ", " + shift.note));
        ui.action(button, 0, 12, 0, () -> edit(date, shift));
        return button;
    }

    void showMonthPage(View view) {
        for (int index = 0; index < root.getChildCount(); index++) {
            root.getChildAt(index).setVisibility(View.GONE);
        }
        monthPage = view;
        root.addView(view, new LinearLayout.LayoutParams(-1, 0, 1));
        if (Build.VERSION.SDK_INT >= 33) {
            removeMonthBackCallback = registerOverlayBack(this::closeMonthPage);
        }
    }

    void closeMonthPage() {
        if (monthPage == null) {
            return;
        }
        root.removeView(monthPage);
        monthPage = null;
        for (int index = 0; index < root.getChildCount(); index++) {
            root.getChildAt(index).setVisibility(View.VISIBLE);
        }
        if (removeMonthBackCallback != null) {
            removeMonthBackCallback.run();
            removeMonthBackCallback = null;
        }
    }

    @android.annotation.TargetApi(33)
    private Runnable registerOverlayBack(Runnable close) {
        android.window.OnBackInvokedDispatcher dispatcher = getOnBackInvokedDispatcher();
        android.window.OnBackInvokedCallback callback = close::run;
        dispatcher.registerOnBackInvokedCallback(android.window.OnBackInvokedDispatcher.PRIORITY_DEFAULT, callback);
        return () -> dispatcher.unregisterOnBackInvokedCallback(callback);
    }

    @Override
    public void onBackPressed() {
        if (sideMenu != null) {
            sideMenu.dismiss();
        } else if (monthPage != null) {
            closeMonthPage();
        } else {
            super.onBackPressed();
        }
    }

    private LocalDate overviewDate() {
        LocalDate today = LocalDate.now();
        return monday(today).equals(week) ? today : week;
    }

    void openDay(LocalDate date) {
        pager.show(monday(date), () -> {
            WeekPage current = currentPage();
            View row = current.days.getChildAt((date.getDayOfWeek().getValue() - 1) * 2);
            current.post(() -> current.smoothScrollTo(0, current.days.getTop() + row.getTop()));
        });
    }

    void shareSchedule(LocalDate date, boolean monthly) {
        boolean[] detailedAbsences = {false};
        ui.sheet().setTitle(monthly ? "Udostępnij miesiąc" : "Udostępnij tydzień")
                .setMultiChoiceItems(new String[]{"Pokaż rodzaje dni wolnych (np. urlop i L4)"},
                        detailedAbsences, (dialog, which, checked) -> detailedAbsences[0] = checked)
                .setNegativeButton("Anuluj", null).setPositiveButton("Udostępnij PDF", (dialog, which) ->
                        DISK.execute(() -> {
                            try {
                                Uri pdf = ScheduleShare.create(getApplicationContext(), date, monthly,
                                        detailedAbsences[0]);
                                runOnUiThread(() -> openShareChooser(pdf));
                            } catch (java.io.IOException | RuntimeException exception) {
                                android.util.Log.e("GrafikPracy", "Nie udało się utworzyć PDF", exception);
                                runOnUiThread(() -> toast("Nie udało się przygotować PDF."));
                            }
                        })).show();
    }

    private void openShareChooser(Uri pdf) {
        if (isFinishing() || isDestroyed()) {
            return;
        }
        Intent send = new Intent(Intent.ACTION_SEND).setType("application/pdf")
                .putExtra(Intent.EXTRA_STREAM, pdf)
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        send.setClipData(android.content.ClipData.newRawUri("Grafik pracy", pdf));
        startActivity(Intent.createChooser(send, "Udostępnij grafik"));
    }

    void dayActions(LocalDate date) {
        DayPlan plan = Store.days(this).getOrDefault(date, DayPlan.EMPTY);
        ui.sheet().setTitle(date.format(FULL_DATE))
                .setItems(new String[]{"Dodaj zmianę", "Oznacz dzień",
                        plan.nightDuty ? "Usuń dyżur nocny" : "Dodaj oznaczenie dyżuru",
                        "Ustaw godziny dyżuru"}, (dialog, which) -> {
                    if (which == 0) {
                        edit(date, null);
                    } else if (which == 1) {
                        chooseStatus(status -> applyStatus(Collections.singleton(date), status));
                    } else if (which == 3) {
                        editDutyHours(date, plan);
                    } else {
                        updateDays(Collections.singleton(date),
                                (day, previous) -> previous.withDuty(!plan.nightDuty));
                    }
                }).show();
    }

    private void editDutyHours(LocalDate date, DayPlan plan) {
        LinearLayout fields = ui.column();
        fields.setPadding(ui.dp(20), ui.dp(10), ui.dp(20), ui.dp(14));
        ShiftHours initial = plan.dutyHours == null ? new ShiftHours(LocalTime.of(20, 0), 720) : plan.dutyHours;
        ShiftHours.Controls hours = new ShiftHours.Controls(this, ui, fields, initial, () -> {});
        ui.sheet().setTitle("Godziny dyżuru").setView(dialogScroll(fields))
                .setNegativeButton("Anuluj", null)
                .setPositiveButton("Zapisz", (dialog, which) -> saveDuties(Collections.singletonMap(date, hours.value())))
                .show();
    }

    void saveDuties(Map<LocalDate, ShiftHours> duties) {
        updateDays(duties.keySet(), (date, previous) -> previous.withDutyHours(duties.get(date)));
    }

    private void weekActions() {
        LocalDate selectedWeek = week;
        Set<LocalDate> dates = new HashSet<>();
        for (int day = 0; day < 7; day++) {
            dates.add(selectedWeek.plusDays(day));
        }
        ui.sheet().setTitle("Oznaczenia tygodnia")
                .setItems(new String[]{"Dyżur nocny na cały tydzień", "Usuń dyżury z tygodnia",
                        "Oznacz dni wolne w tygodniu"}, (dialog, which) -> {
                    if (which == 2) {
                        chooseStatus(status -> selectDays(selectedWeek, status));
                    } else {
                        updateDays(dates, (date, previous) -> previous.withDuty(which == 0));
                    }
                }).show();
    }

    private void chooseStatus(Consumer<DayPlan.Status> selected) {
        DayPlan.Status[] statuses = DayPlan.Status.values();
        String[] labels = new String[statuses.length];
        for (int i = 0; i < statuses.length; i++) {
            labels[i] = statuses[i].label;
        }
        ui.sheet().setTitle("Oznaczenie dnia")
                .setItems(labels, (dialog, which) -> selected.accept(statuses[which]))
                .setNegativeButton("Anuluj", null).show();
    }

    private void selectDays(LocalDate start, DayPlan.Status status) {
        Set<LocalDate> selected = new HashSet<>();
        String[] labels = new String[7];
        for (int day = 0; day < labels.length; day++) {
            labels[day] = start.plusDays(day).format(FULL_DATE);
        }
        AlertDialog picker = ui.sheet().setTitle(status.label)
                .setMultiChoiceItems(labels, null, (dialog, which, checked) -> {
                    LocalDate date = start.plusDays(which);
                    if (checked) {
                        selected.add(date);
                    } else {
                        selected.remove(date);
                    }
                }).setNegativeButton("Anuluj", null).setPositiveButton("Zapisz", null).create();
        picker.show();
        picker.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(button -> {
            if (selected.isEmpty()) {
                toast("Wybierz co najmniej jeden dzień.");
                return;
            }
            picker.dismiss();
            applyStatus(selected, status);
        });
    }

    private void applyStatus(Set<LocalDate> dates, DayPlan.Status status) {
        Runnable save = () -> updateDays(dates, (date, previous) -> previous.withStatus(status));
        Map<LocalDate, DayPlan> days = Store.days(this);
        boolean hasActiveShifts = status != DayPlan.Status.NORMAL && Store.shifts(this).stream().anyMatch(shift ->
                !shift.deleted && dates.contains(shift.date)
                        && !days.getOrDefault(shift.date, DayPlan.EMPTY).isAbsent());
        if (hasActiveShifts) {
            ui.dialog().setTitle("Oznaczyć jako „" + status.label + "”?")
                    .setMessage("Zmiany rozpoczynające się w tych dniach zostaną wstrzymane wraz z budzikami, przypomnieniami i powiązanymi wydarzeniami „Praca”.")
                    .setNegativeButton("Anuluj", null)
                    .setPositiveButton("Oznacz", (dialog, which) -> save.run()).show();
        } else {
            save.run();
        }
    }

    private void updateDays(Set<LocalDate> dates, BiFunction<LocalDate, DayPlan, DayPlan> editDay) {
        write(() -> {
            Map<LocalDate, DayPlan> days = Store.days(this);
            List<Shift> shifts = Store.shifts(this);
            Set<LocalDate> changedAvailability = new HashSet<>();
            for (LocalDate date : dates) {
                DayPlan previous = days.getOrDefault(date, DayPlan.EMPTY);
                DayPlan updated = editDay.apply(date, previous);
                if (updated.isEmpty()) {
                    days.remove(date);
                } else {
                    days.put(date, updated);
                }
                if (previous.isAbsent() != updated.isAbsent()) {
                    changedAvailability.add(date);
                }
            }
            List<Shift> affected = new ArrayList<>();
            for (Shift shift : shifts) {
                if (!shift.deleted && changedAvailability.contains(shift.date)) {
                    shift.pending = true;
                    affected.add(shift);
                }
            }
            Store.save(this, shifts, days);
            for (Shift shift : affected) {
                if (days.getOrDefault(shift.date, DayPlan.EMPTY).isAbsent()) {
                    Alarms.cancel(this, shift.id);
                    Reminders.cancel(this, shift.id);
                } else {
                    Alarms.schedule(this, shift);
                    Reminders.schedule(this, shift);
                }
            }
        }, () -> render(true));
    }

    void edit(LocalDate date, Shift original) {
        new ShiftEditor(this, ui, date, original).show();
    }

    void saveShift(Shift replacement) {
        write(() -> {
            List<Shift> shifts = Store.shifts(this);
            Shift previous = shifts.stream().filter(shift -> shift.id.equals(replacement.id))
                    .findFirst().orElse(null);
            if (previous != null) {
                shifts.remove(previous);
            }
            replacement.pending = true;
            shifts.add(replacement);
            Store.save(this, shifts);
            Alarms.cancel(this, replacement.id);
            Reminders.cancel(this, replacement.id);
            if (!Store.isAbsent(this, replacement.date)) {
                Alarms.schedule(this, replacement);
                Reminders.schedule(this, replacement);
            }
        }, () -> {
            week = monday(replacement.date);
            render(true);
            ui.enter(currentPage().days, 0, 8);
            if (Store.isAbsent(this, replacement.date)) {
                toast("Zapisano zmianę jako wstrzymaną.");
                return;
            }
            long now = System.currentTimeMillis();
            if (replacement.lead >= 0 && replacement.alarmAt() <= now
                    && replacement.startsAt().toInstant().toEpochMilli() > now) {
                toast("Zapisano zmianę. Pora budzika już minęła.");
            }
            if (replacement.lead >= 0 && replacement.alarmAt() > now) {
                if (!Alarms.allowed(this)) {
                    toast("Zapisano zmianę. Włącz dokładne budziki w menu bocznym.");
                } else if (needsNotificationPermission()
                        && !Store.prefs(this).getBoolean("asked_notifications", false)) {
                    showNotificationsPermission();
                }
            }
        });
    }

    private void copyWeek() {
        LocalDate destination = week;
        List<Shift> candidates = new ArrayList<>();
        Map<LocalDate, DayPlan> days = Store.days(this);
        for (Shift source : Store.shifts(this)) {
            if (source.deleted || days.getOrDefault(source.date, DayPlan.EMPTY).isAbsent()
                    || source.date.isBefore(destination.minusWeeks(1))
                    || !source.date.isBefore(destination)) {
                continue;
            }
            Shift copy = source.copyTo(source.date.plusWeeks(1), UUID.randomUUID().toString());
            if (copy.hasValidTimes()) {
                candidates.add(copy);
            }
        }
        if (candidates.isEmpty()) {
            toast("Brak zmian do skopiowania z poprzedniego tygodnia.");
            return;
        }
        ui.dialog().setTitle("Kopiuj poprzedni tydzień")
                .setMessage("Skopiować godziny i ustawienia budzików do pustych dni w tym tygodniu?")
                .setNegativeButton("Anuluj", null)
                .setPositiveButton("Kopiuj", (dialog, which) -> saveWeek(destination, candidates, true))
                .show();
    }

    void saveWeek(LocalDate destination, List<Shift> candidates, boolean emptyDaysOnly) {
        List<Shift> added = new ArrayList<>();
        write(() -> {
            List<Shift> existing = Store.shifts(this);
            Map<LocalDate, DayPlan> days = Store.days(this);
            Set<LocalDate> occupied = new HashSet<>();
            for (Shift shift : existing) {
                if (!shift.deleted) {
                    occupied.add(shift.date);
                }
            }
            for (Shift candidate : candidates) {
                if (days.getOrDefault(candidate.date, DayPlan.EMPTY).isAbsent()
                        || (emptyDaysOnly && occupied.contains(candidate.date))) {
                    continue;
                }
                boolean duplicate = existing.stream().anyMatch(shift -> !shift.deleted
                        && shift.date.equals(candidate.date) && shift.start.equals(candidate.start)
                        && shift.end.equals(candidate.end) && shift.endNextDay == candidate.endNextDay);
                if (duplicate) {
                    continue;
                }
                candidate.pending = true;
                existing.add(candidate);
                added.add(candidate);
            }
            if (!added.isEmpty()) {
                Store.save(this, existing);
                for (Shift shift : added) {
                    Alarms.schedule(this, shift);
                    Reminders.schedule(this, shift);
                }
            }
        }, () -> {
            if (added.isEmpty()) {
                toast("Nie dodano zmian. Wybrane wpisy lub dni są już zajęte.");
                return;
            }
            week = destination;
            render(false);
            ui.enter(currentPage().days, 0, 12);
            boolean futureAlarm = added.stream().anyMatch(shift -> shift.lead >= 0
                    && shift.alarmAt() > System.currentTimeMillis());
            String result = "Dodano " + shiftCount(added.size()) + ".";
            if (added.size() < candidates.size()) {
                result += " Pominięto " + (candidates.size() - added.size()) + ".";
            }
            if (futureAlarm && !Alarms.allowed(this)) {
                result += " Włącz dokładne budziki w menu bocznym.";
            }
            toast(result);
            if (futureAlarm && Alarms.allowed(this) && needsNotificationPermission()
                    && !Store.prefs(this).getBoolean("asked_notifications", false)) {
                showNotificationsPermission();
            }
        });
    }

    void deleteShift(Shift original) {
        write(() -> {
            List<Shift> shifts = Store.shifts(this);
            for (Shift shift : shifts) {
                if (shift.id.equals(original.id)) {
                    shift.deleted = true;
                    shift.pending = true;
                    break;
                }
            }
            if (Store.calendarId(this) < 0) {
                shifts.removeIf(shift -> shift.deleted);
            }
            Store.save(this, shifts);
            Alarms.cancel(this, original.id);
            Reminders.cancel(this, original.id);
        }, () -> render(true));
    }

    private void write(Runnable change, Runnable onSuccess) {
        DISK.execute(() -> {
            try {
                change.run();
            } catch (RuntimeException exception) {
                android.util.Log.e("GrafikPracy", "Błąd zapisu", exception);
                runOnUiThread(() -> toast("Nie udało się zapisać zmian."));
                return;
            }
            runOnUiThread(() -> {
                if (!isFinishing() && !isDestroyed()) {
                    onSuccess.run();
                }
            });
            GoogleCalendar.sync(getApplicationContext(), false);
        });
    }

    private void settings() {
        EditText lead = minutesField(Store.defaultLead(this));
        LinearLayout fields = ui.column();
        fields.setPadding(ui.dp(24), ui.dp(12), ui.dp(24), ui.dp(16));
        fields.setFocusableInTouchMode(true);
        fields.addView(ui.heading("Budzik", 20, Ui.INK));
        ui.space(fields, 4);
        fields.addView(ui.text("Domyślne wyprzedzenie (w minutach)", 14, Ui.SECONDARY, false));
        ui.space(fields, 6);
        lead.setContentDescription("Domyślne wyprzedzenie budzika w minutach");
        fields.addView(lead);
        ui.space(fields, 14);
        ui.divider(fields, 0);
        ui.space(fields, 10);

        fields.addView(ui.heading("Powiadomienia", 20, Ui.INK));
        Switch reminders = ui.toggle("Przypomnienia o zmianach", Reminders.enabled(this));
        fields.addView(reminders);
        LinearLayout reminderTime = ui.column();
        reminderTime.addView(ui.text("Ile minut przed zmianą?", 14, Ui.SECONDARY, true));
        EditText reminderLead = minutesField(Reminders.lead(this));
        ui.space(reminderTime, 6);
        reminderLead.setContentDescription("Wyprzedzenie powiadomienia w minutach");
        reminderTime.addView(reminderLead);
        reminderTime.setVisibility(reminders.isChecked() ? View.VISIBLE : View.GONE);
        reminders.setOnCheckedChangeListener((view, checked) ->
                reminderTime.setVisibility(checked ? View.VISIBLE : View.GONE));
        fields.addView(reminderTime);
        ui.space(fields, 6);
        fields.addView(ui.button("Kategorie powiadomień", false, this::notificationCategories));
        ui.space(fields, 12);

        AlertDialog dialog = ui.sheet().setTitle("Ustawienia")
                .setView(dialogScroll(fields)).setNegativeButton("Zamknij", null)
                .setPositiveButton("Zapisz", null).create();
        ui.divider(fields, 0);
        ui.space(fields, 14);
        fields.addView(ui.heading("Dane i kalendarz", 20, Ui.INK));
        ui.space(fields, 5);
        calendarStatus = ui.text("", 14, Ui.SECONDARY, false);
        fields.addView(calendarStatus);
        ui.space(fields, 7);
        calendarButton = ui.button("", false, this::connectCalendar);
        fields.addView(calendarButton);
        ui.space(fields, 6);
        calendarRetry = ui.button("Ponów zapis w kalendarzu", false, () -> DISK.execute(() -> {
            boolean saved = GoogleCalendar.sync(getApplicationContext(), true);
            runOnUiThread(() -> toast(saved ? "Zaktualizowano wydarzenia w kalendarzu telefonu."
                    : "Nie udało się zapisać wszystkich zmian. Sprawdź ustawienia kalendarza."));
        }));
        fields.addView(calendarRetry);
        updateCalendarSettings();

        if (!Alarms.allowed(this)) {
            ui.space(fields, 10);
            fields.addView(ui.button("Włącz dokładne budziki", false, this::exactPermission));
        }
        if (!Reminders.canNotify(this)) {
            ui.space(fields, 8);
            fields.addView(ui.button("Włącz powiadomienia w Androidzie", false, this::requestNotificationAccess));
        }
        if (Build.VERSION.SDK_INT >= 34
                && !getSystemService(NotificationManager.class).canUseFullScreenIntent()) {
            ui.space(fields, 8);
            fields.addView(ui.button("Włącz ekran budzika na blokadzie", false, () ->
                    startActivity(new Intent(Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT, appUri()))));
        }

        ui.space(fields, 14);
        fields.addView(ui.button("O aplikacji", false, this::about));

        dialog.show();
        fields.requestFocus();
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(ignored -> {
            Integer minutes = readMinutes(lead);
            if (minutes == null) {
                return;
            }
            boolean enabled = reminders.isChecked();
            Integer reminderMinutes = enabled ? readMinutes(reminderLead) : Integer.valueOf(Reminders.lead(this));
            if (reminderMinutes == null) {
                return;
            }
            boolean changed = Reminders.enabled(this) != enabled || Reminders.lead(this) != reminderMinutes;
            Store.prefs(this).edit().putInt("alarm_lead", minutes).putBoolean("reminders_enabled", enabled)
                    .putInt("reminders_lead", reminderMinutes).apply();
            if (changed) {
                DISK.execute(() -> Reminders.reconfigure(getApplicationContext()));
            }
            dialog.dismiss();
            if (enabled && !Reminders.canNotify(this)) {
                requestNotificationAccess();
            }
        });
    }

    private void about() {
        String version;
        try {
            android.content.pm.PackageInfo info = getPackageManager().getPackageInfo(getPackageName(), 0);
            long build = Build.VERSION.SDK_INT >= 28 ? info.getLongVersionCode() : info.versionCode;
            version = "Wersja " + info.versionName + " (kompilacja " + build + ")";
        } catch (PackageManager.NameNotFoundException exception) {
            version = "Numer wersji niedostępny";
        }
        LinearLayout content = ui.column();
        content.setPadding(ui.dp(24), ui.dp(14), ui.dp(24), ui.dp(16));
        LinearLayout identity = ui.row();
        identity.setBackground(ui.shape(Ui.TINT, 20, 0));
        identity.setPadding(ui.dp(10), ui.dp(10), ui.dp(12), ui.dp(10));
        ImageView logo = new ImageView(this);
        logo.setImageResource(R.drawable.ic_grafik);
        identity.addView(logo, new LinearLayout.LayoutParams(ui.dp(42), ui.dp(42)));
        ui.gap(identity, 10);
        identity.addView(ui.text(version, 15, Ui.ACCENT, true), ui.weight());
        content.addView(identity);
        ui.space(content, 14);
        content.addView(ui.text("Zaplanuj zmiany, dyżury i dni wolne. Sprawdź godziny pracy i dostępną pulę urlopu.\n\nGrafik jest zapisany na telefonie. Zmiany możesz też synchronizować z Kalendarzem Google.",
                15, Ui.SECONDARY, false));
        ui.dialog().setTitle("Grafik pracy").setView(dialogScroll(content))
                .setPositiveButton("Zamknij", null).show();
    }

    private void updateCalendarSettings() {
        if (calendarStatus == null) {
            return;
        }
        boolean connected = Store.calendarId(this) >= 0;
        calendarStatus.setText(connected ? Store.prefs(this).getString("calendar_name", "Kalendarz Google")
                : "Wybierz kalendarz, aby zapisywać w nim zmiany.");
        calendarButton.setText(connected ? "Zmień kalendarz" : "Połącz kalendarz Google");
        calendarRetry.setVisibility(connected && GoogleCalendar.permitted(this) ? View.VISIBLE : View.GONE);
    }

    EditText minutesField(int minutes) {
        EditText field = new EditText(this);
        field.setInputType(InputType.TYPE_CLASS_NUMBER);
        field.setSelectAllOnFocus(true);
        field.setSingleLine();
        field.setText(String.valueOf(minutes));
        ui.field(field);
        return field;
    }

    Integer readMinutes(EditText field) {
        try {
            int value = Integer.parseInt(field.getText().toString().trim());
            if (value >= 0 && value <= 1440) {
                return value;
            }
        } catch (NumberFormatException ignored) {
        }
        field.setError("Wpisz od 0 do 1440 minut");
        field.requestFocus();
        return null;
    }

    ScrollView dialogScroll(LinearLayout fields) {
        ScrollView container = new ScrollView(this);
        container.setVerticalScrollBarEnabled(false);
        container.addView(fields);
        return container;
    }

    private void connectCalendar() {
        if (!GoogleCalendar.permitted(this)) {
            if (Store.prefs(this).getBoolean("asked_calendar", false)
                    && !shouldShowRequestPermissionRationale(Manifest.permission.WRITE_CALENDAR)
                    && !shouldShowRequestPermissionRationale(Manifest.permission.READ_CALENDAR)) {
                startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, appUri()));
            } else {
                Store.prefs(this).edit().putBoolean("asked_calendar", true).apply();
                requestPermissions(GoogleCalendar.PERMISSIONS, CALENDAR_PERMISSION);
            }
            return;
        }
        chooseCalendar();
    }

    private void chooseCalendar() {
        DISK.execute(() -> {
            try {
                List<GoogleCalendar.Choice> choices = GoogleCalendar.choices(getApplicationContext());
                runOnUiThread(() -> {
                    if (isFinishing() || isDestroyed()) {
                        return;
                    }
                    if (choices.isEmpty()) {
                        ui.dialog().setTitle("Brak dostępnego kalendarza Google")
                                .setMessage("Dodaj konto Google w ustawieniach telefonu i włącz synchronizację Kalendarza.")
                                .setPositiveButton("OK", null).show();
                        return;
                    }
                    String[] names = choices.stream().map(choice -> choice.label).toArray(String[]::new);
                    ui.dialog().setTitle("Wybierz kalendarz Google")
                            .setItems(names, (dialog, index) -> setCalendar(choices.get(index)))
                            .setNegativeButton("Anuluj", null).show();
                });
            } catch (RuntimeException exception) {
                runOnUiThread(() -> toast("Nie udało się odczytać kalendarzy telefonu."));
            }
        });
    }

    private void setCalendar(GoogleCalendar.Choice choice) {
        long current = Store.calendarId(this);
        String question = current >= 0 && current != choice.id
                ? "Zmiany zapisane przez aplikację zostaną przeniesione do tego kalendarza."
                : "Twoje zapisane zmiany pojawią się w tym kalendarzu.";
        ui.dialog().setTitle(choice.label).setMessage(question)
                .setNegativeButton("Anuluj", null).setPositiveButton("Połącz", (dialog, ignored) ->
                        DISK.execute(() -> {
                            if (!Store.prefs(this).edit().putLong("calendar_id", choice.id)
                                    .putString("calendar_name", choice.label).putBoolean("calendar_refresh", true).commit()) {
                                runOnUiThread(() -> toast("Nie udało się zapisać wyboru kalendarza."));
                                return;
                            }
                            boolean saved = GoogleCalendar.sync(getApplicationContext(), true);
                            runOnUiThread(() -> {
                                if (!isFinishing() && !isDestroyed()) {
                                    updateCalendarSettings();
                                    toast(saved ? "Wybrano kalendarz Google."
                                            : "Wybrano kalendarz. Część zmian czeka na zapis.");
                                }
                            });
                        })).show();
    }

    private boolean needsNotificationPermission() {
        return Build.VERSION.SDK_INT >= 33
                && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED;
    }

    private void notificationCategories() {
        NotificationManager manager = getSystemService(NotificationManager.class);
        NotificationChannels.register(this);
        LinearLayout content = ui.column();
        content.setPadding(ui.dp(18), ui.dp(8), ui.dp(18), ui.dp(12));
        AlertDialog categories = ui.sheet().setTitle("Kategorie powiadomień")
                .setView(dialogScroll(content)).setPositiveButton("Zamknij", null).create();
        LinearLayout example = ui.column();
        example.setBackground(ui.shape(Ui.TINT, 14, 0));
        example.setPadding(ui.dp(13), ui.dp(11), ui.dp(13), ui.dp(11));
        example.addView(ui.text("Podgląd przypomnienia", 12, Ui.SECONDARY, true));
        example.addView(ui.text("Jutro · 07:00 – 15:00", 17, Ui.INK, true));
        example.addView(ui.text("Nadchodząca zmiana", 13, Ui.SECONDARY, false));
        content.addView(example);
        ui.space(content, 12);
        content.addView(ui.heading("Kanały Androida", 16, Ui.INK));
        addNotificationCategory(content, categories, manager, NotificationChannels.ALARM,
                "Budzik przed pracą", "Pełny ekran i opcja wyłączenia budzika.");
        ui.divider(content, 10);
        addNotificationCategory(content, categories, manager, NotificationChannels.REMINDER,
                "Przypomnienia o zmianach", "Godziny zmiany i opcja Za 15 min.");
        ui.space(content, 8);
        content.addView(ui.button("Ustawienia systemowe", false, () -> {
            categories.dismiss();
            openSystemNotificationSettings(null);
        }));
        categories.show();
    }

    private void addNotificationCategory(LinearLayout content, AlertDialog categories,
            NotificationManager manager, String id, String title, String detail) {
        android.app.NotificationChannel channel = manager.getNotificationChannel(id);
        boolean enabled = manager.areNotificationsEnabled() && channel != null
                && channel.getImportance() != NotificationManager.IMPORTANCE_NONE;
        LinearLayout card = ui.column();
        card.setPadding(ui.dp(12), ui.dp(9), ui.dp(12), ui.dp(9));
        card.addView(ui.text(title, 16, Ui.INK, true));
        card.addView(ui.text(detail, 13, Ui.SECONDARY, false));
        String status = enabled ? "Włączone w Androidzie" : "Wyłączone w Androidzie";
        TextView statusLabel = ui.text(status, 13, Ui.ACCENT, true);
        statusLabel.setPadding(0, ui.dp(4), 0, 0);
        card.addView(statusLabel);
        card.setContentDescription(title + ", " + detail + " " + status + ", otwórz ustawienia kanału");
        ui.action(card, 0, 16, 0, () -> {
            categories.dismiss();
            openSystemNotificationSettings(id);
        });
        content.addView(card);
    }

    private void requestNotificationAccess() {
        if (needsNotificationPermission() && (!Store.prefs(this).getBoolean("asked_notifications", false)
                || shouldShowRequestPermissionRationale(Manifest.permission.POST_NOTIFICATIONS))) {
            showNotificationsPermission();
            return;
        }
        NotificationManager manager = getSystemService(NotificationManager.class);
        openSystemNotificationSettings(manager.areNotificationsEnabled()
                ? NotificationChannels.REMINDER : null);
    }

    private void openSystemNotificationSettings(String channelId) {
        if (channelId != null) {
            Intent channel = new Intent(Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS)
                    .putExtra(Settings.EXTRA_APP_PACKAGE, getPackageName())
                    .putExtra(Settings.EXTRA_CHANNEL_ID, channelId);
            if (openSettings(channel)) {
                return;
            }
        }
        Intent notifications = new Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                .putExtra(Settings.EXTRA_APP_PACKAGE, getPackageName());
        if (!openSettings(notifications)
                && !openSettings(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, appUri()))) {
            toast("Ustawienia powiadomień otworzysz w ustawieniach telefonu.");
        }
    }

    private boolean openSettings(Intent settings) {
        try {
            startActivity(settings);
            return true;
        } catch (ActivityNotFoundException exception) {
            return false;
        }
    }

    private void showNotificationsPermission() {
        if (Build.VERSION.SDK_INT >= 33) {
            Store.prefs(this).edit().putBoolean("asked_notifications", true).apply();
            requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, 2);
        }
    }

    private void exactPermission() {
        if (Build.VERSION.SDK_INT >= 31 && !Alarms.allowed(this)) {
            startActivity(new Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, appUri()));
        }
    }

    private Uri appUri() {
        return Uri.parse("package:" + getPackageName());
    }

    private void toast(String text) {
        Toast.makeText(this, text, Toast.LENGTH_LONG).show();
    }

    @Override
    public void onRequestPermissionsResult(int request, String[] permissions, int[] result) {
        super.onRequestPermissionsResult(request, permissions, result);
        if (request == 2 && Reminders.canNotify(this)) {
            DISK.execute(() -> Reminders.restore(getApplicationContext()));
        }
        if (request == CALENDAR_PERMISSION && GoogleCalendar.permitted(this)) {
            chooseCalendar();
        }
    }
}
