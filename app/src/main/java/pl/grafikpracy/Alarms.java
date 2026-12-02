package pl.grafikpracy;

import android.app.AlarmManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.Build;

import java.time.LocalDate;
import java.util.Map;

final class Alarms {
    static final String RING = "pl.grafikpracy.RING";
    static final String RING_AGAIN = "pl.grafikpracy.RING_AGAIN";

    private Alarms() {}

    static boolean allowed(Context context) {
        return Build.VERSION.SDK_INT < 31
                || context.getSystemService(AlarmManager.class).canScheduleExactAlarms();
    }

    static void restore(Context context) {
        if (!allowed(context)) {
            return;
        }
        Map<LocalDate, DayPlan> days = Store.days(context);
        for (Shift shift : Store.shifts(context)) {
            if (!shift.deleted && !days.getOrDefault(shift.date, DayPlan.EMPTY).isAbsent()) {
                schedule(context, shift);
            }
        }
    }

    static boolean schedule(Context context, Shift shift) {
        return scheduleAt(context, shift, shift.alarmAt(), false);
    }

    static boolean snooze(Context context, String id) {
        long trigger = System.currentTimeMillis() + 10 * 60_000L;
        for (Shift shift : Store.shifts(context)) {
            if (shift.id.equals(id) && !shift.deleted && !Store.isAbsent(context, shift.date)) {
                return trigger < shift.startsAt().toInstant().toEpochMilli()
                        && scheduleAt(context, shift, trigger, true);
            }
        }
        return false;
    }

    private static boolean scheduleAt(Context context, Shift shift, long trigger, boolean snooze) {
        if (shift.lead < 0 || trigger <= System.currentTimeMillis() || !allowed(context)) {
            return false;
        }
        PendingIntent ring = PendingIntent.getBroadcast(context, 0, ringIntent(context, shift.id, snooze)
                .putExtra("original", shift.alarmAt()).putExtra("trigger", trigger), PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        PendingIntent show = PendingIntent.getActivity(context, 0, new Intent(context, MainActivity.class),
                PendingIntent.FLAG_IMMUTABLE);
        try {
            context.getSystemService(AlarmManager.class)
                    .setAlarmClock(new AlarmManager.AlarmClockInfo(trigger, show), ring);
            return true;
        } catch (SecurityException exception) {
            return false;
        }
    }

    static void cancel(Context context, String id) {
        cancel(context, id, false);
        cancel(context, id, true);
    }

    private static void cancel(Context context, String id, boolean snooze) {
        PendingIntent ring = PendingIntent.getBroadcast(context, 0, ringIntent(context, id, snooze),
                PendingIntent.FLAG_NO_CREATE | PendingIntent.FLAG_IMMUTABLE);
        if (ring != null) {
            context.getSystemService(AlarmManager.class).cancel(ring);
            ring.cancel();
        }
    }

    private static Intent ringIntent(Context context, String id, boolean snooze) {
        return new Intent(context, AlarmReceiver.class).setAction(snooze ? RING_AGAIN : RING)
                .setData(Uri.parse("grafikpracy://alarm/" + id)).putExtra("shift", id);
    }
}
