package pl.grafikpracy;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;

final class DayAgenda {
    final DayPlan plan;
    final List<Shift> shifts = new ArrayList<>();
    final List<Shift> carryovers = new ArrayList<>();
    final ShiftHours dutyCarryover;

    DayAgenda(LocalDate date, List<Shift> all, Map<LocalDate, DayPlan> plans) {
        plan = plans.getOrDefault(date, DayPlan.EMPTY);
        LocalDate previous = date.minusDays(1);
        DayPlan before = plans.getOrDefault(previous, DayPlan.EMPTY);
        ShiftHours duty = before.dutyHours;
        dutyCarryover = duty != null && duty.nextDay() && !duty.end().equals(LocalTime.MIDNIGHT) ? duty : null;
        for (Shift shift : all) {
            if (shift.deleted) {
                continue;
            }
            if (shift.date.equals(date)) {
                shifts.add(shift);
            } else if (shift.date.equals(previous) && !before.isAbsent() && shift.endNextDay
                    && !shift.end.equals(LocalTime.MIDNIGHT)) {
                carryovers.add(shift);
            }
        }
        shifts.sort(Comparator.comparing(shift -> shift.start));
    }

    boolean free() {
        return !plan.nightDuty && (plan.isAbsent() || shifts.isEmpty());
    }

    boolean freeAllDay() {
        return free() && carryovers.isEmpty() && dutyCarryover == null;
    }

    LocalTime previousEnd() {
        LocalTime end = dutyCarryover == null ? LocalTime.MIDNIGHT : dutyCarryover.end();
        for (Shift shift : carryovers) {
            if (shift.end.isAfter(end)) {
                end = shift.end;
            }
        }
        return end;
    }

    void drawOn(DayTimeline timeline) {
        for (Shift previous : carryovers) {
            timeline.add(0, DayTimeline.minute(previous.end), Ui.NIGHT);
        }
        if (!plan.isAbsent()) {
            for (Shift shift : shifts) {
                timeline.add(DayTimeline.minute(shift.start),
                        shift.endNextDay ? 1440 : DayTimeline.minute(shift.end),
                        shift.endNextDay ? Ui.NIGHT : Ui.ACCENT);
            }
        }
        if (dutyCarryover != null) {
            timeline.add(0, DayTimeline.minute(dutyCarryover.end()), Ui.DUTY);
        }
        if (plan.dutyHours != null) {
            timeline.add(DayTimeline.minute(plan.dutyHours.start),
                    plan.dutyHours.nextDay() ? 1440 : DayTimeline.minute(plan.dutyHours.end()), Ui.DUTY);
        }
    }

    static String workLabel(Shift shift) {
        return shift.endNextDay ? "Zmiana nocna" : "Praca";
    }

    static String range(Shift shift) {
        return shift.start.format(ShiftHours.TIME) + " – " + shift.end.format(ShiftHours.TIME)
                + (shift.endNextDay ? " +1" : "");
    }
}
