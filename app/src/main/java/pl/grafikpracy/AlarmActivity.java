package pl.grafikpracy;

import android.app.Activity;
import android.content.Intent;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.WindowManager;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.TextClock;
import android.widget.Toast;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.Locale;

public final class AlarmActivity extends Activity {
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable check = new Runnable() {
        @Override
        public void run() {
            if (AlarmService.ringing) {
                handler.postDelayed(this, 500);
            } else {
                finish();
            }
        }
    };

    @Override
    public void onCreate(Bundle state) {
        super.onCreate(state);
        if (Build.VERSION.SDK_INT >= 27) {
            setShowWhenLocked(true);
            setTurnScreenOn(true);
        } else {
            getWindow().addFlags(WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED
                    | WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON);
        }
        display(getIntent());
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        display(intent);
    }

    private void display(Intent intent) {
        Ui ui = new Ui(this);
        ScrollView page = new ScrollView(this);
        page.setFillViewport(true);
        page.setBackground(ui.weekBackground());
        LinearLayout content = ui.column();
        content.setGravity(Gravity.CENTER);
        content.setPadding(ui.dp(28), ui.dp(42), ui.dp(28), ui.dp(42));

        ImageView icon = new ImageView(this);
        icon.setImageResource(R.drawable.drawer_alarm);
        icon.setColorFilter(Ui.WHITE);
        icon.setBackground(ui.shape(0x28FFFFFF, 40, 0));
        icon.setPadding(ui.dp(17), ui.dp(17), ui.dp(17), ui.dp(17));
        content.addView(icon, new LinearLayout.LayoutParams(ui.dp(66), ui.dp(66)));
        ui.space(content, 16);
        TextView heading = ui.heading("Budzik przed zmianą", 17, Ui.LAVENDER);
        heading.setGravity(Gravity.CENTER);
        content.addView(heading);
        ui.space(content, 9);
        TextClock clock = new TextClock(this);
        clock.setFormat12Hour("HH:mm");
        clock.setFormat24Hour("HH:mm");
        clock.setTextSize(69);
        clock.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
        clock.setTextColor(Ui.WHITE);
        clock.setGravity(Gravity.CENTER);
        content.addView(clock);
        TextView today = ui.text(LocalDate.now().format(DateTimeFormatter.ofPattern("EEEE, d MMMM",
                Locale.forLanguageTag("pl-PL"))), 16, Ui.LAVENDER, false);
        today.setGravity(Gravity.CENTER);
        content.addView(today);

        String start = intent.getStringExtra("start");
        String range = intent.getStringExtra("range");
        if (start != null && !start.isEmpty()) {
            ui.space(content, 33);
            TextView caption = ui.text(intent.getBooleanExtra("night", false)
                    ? "Zmiana nocna" : "Początek zmiany", 14, Ui.LAVENDER, true);
            caption.setGravity(Gravity.CENTER);
            content.addView(caption);
            TextView time = ui.heading(range == null ? start : range, 30, Ui.WHITE);
            time.setGravity(Gravity.CENTER);
            content.addView(time);
            long remaining = (intent.getLongExtra("startsAt", 0) - System.currentTimeMillis() + 59_999) / 60_000;
            if (remaining > 0) {
                TextView countdown = ui.text("Start za " + ShiftHours.durationLabel(remaining),
                        14, Ui.LAVENDER, false);
                countdown.setGravity(Gravity.CENTER);
                content.addView(countdown);
            }
        }
        ui.space(content, 26);
        TextView dismiss = ui.button("Wyłącz budzik", false, this::silence);
        dismiss.setTextColor(Ui.INK);
        dismiss.setMinHeight(ui.dp(54));
        content.addView(dismiss, new LinearLayout.LayoutParams(-1, -2));
        String id = intent.getStringExtra("shift");
        if (id != null && intent.getLongExtra("startsAt", 0) - System.currentTimeMillis() > 10 * 60_000L) {
            ui.space(content, 8);
            TextView snooze = ui.button("Drzemka 10 min", false, () -> snooze(id));
            snooze.setTextColor(Ui.WHITE);
            ui.action(snooze, 0x26FFFFFF, 24, 0, () -> snooze(id));
            content.addView(snooze, new LinearLayout.LayoutParams(-1, -2));
        }
        page.addView(content);
        setContentView(page);
    }

    private void snooze(String id) {
        if (Alarms.snooze(this, id)) {
            silence();
        } else {
            Toast.makeText(this, "Nie udało się ustawić drzemki.", Toast.LENGTH_SHORT).show();
        }
    }

    private void silence() {
        stopService(new Intent(this, AlarmService.class));
        finish();
    }

    @Override
    protected void onStart() {
        super.onStart();
        handler.post(check);
    }

    @Override
    protected void onStop() {
        handler.removeCallbacks(check);
        super.onStop();
    }
}
