package pl.grafikpracy;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

public final class AlarmReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(Context context, Intent intent) {
        boolean ring = Alarms.RING.equals(intent.getAction());
        boolean ringAgain = Alarms.RING_AGAIN.equals(intent.getAction());
        boolean reminder = Reminders.ACTION.equals(intent.getAction());
        boolean snooze = Reminders.SNOOZE.equals(intent.getAction());
        if (!ring && !ringAgain && !reminder && !snooze) {
            Alarms.restore(context);
            Reminders.restore(context);
            return;
        }
        String id = intent.getStringExtra("shift");
        long trigger = intent.getLongExtra("trigger", -1);
        for (Shift shift : Store.shifts(context)) {
            if (!shift.id.equals(id) || shift.deleted) {
                continue;
            }
            if (Store.isAbsent(context, shift.date)) {
                return;
            }
            if (reminder) {
                Reminders.show(context, shift, trigger);
            } else if (snooze) {
                Reminders.snooze(context, shift, trigger);
            } else if (validAlarm(shift, intent, trigger, ringAgain)) {
                context.startForegroundService(new Intent(context, AlarmService.class)
                        .putExtra("shift", shift.id)
                        .putExtra("start", shift.start.format(ShiftHours.TIME))
                        .putExtra("range", DayAgenda.range(shift))
                        .putExtra("night", shift.endNextDay)
                        .putExtra("startsAt", shift.startsAt().toInstant().toEpochMilli()));
            }
            return;
        }
    }

    private boolean validAlarm(Shift shift, Intent intent, long trigger, boolean ringAgain) {
        if (shift.lead < 0) {
            return false;
        }
        long original = shift.alarmAt();
        if (!ringAgain) {
            return trigger == original;
        }
        long start = shift.startsAt().toInstant().toEpochMilli();
        return intent.getLongExtra("original", -1) == original && trigger > original
                && trigger < start && System.currentTimeMillis() < start;
    }
}
