package pl.grafikpracy;

import org.json.JSONException;
import org.json.JSONObject;

import java.time.LocalTime;
import java.time.format.DateTimeParseException;

final class DayPlan {
    enum Status {
        NORMAL("Bez oznaczenia"),
        FREE("Dzień wolny"),
        VACATION("Urlop"),
        SICK("L4"),
        HOLIDAY("Wolne ustawowe");

        final String label;

        Status(String label) {
            this.label = label;
        }
    }

    static final DayPlan EMPTY = new DayPlan(Status.NORMAL, false);
    final Status status;
    final boolean nightDuty;
    final ShiftHours dutyHours;

    DayPlan(Status status, boolean nightDuty) {
        this(status, nightDuty, null);
    }

    private DayPlan(Status status, boolean nightDuty, ShiftHours dutyHours) {
        this.status = status;
        this.nightDuty = nightDuty;
        this.dutyHours = nightDuty ? dutyHours : null;
    }

    DayPlan withStatus(Status status) {
        return new DayPlan(status, nightDuty, dutyHours);
    }

    DayPlan withDuty(boolean active) {
        return new DayPlan(status, active, dutyHours);
    }

    DayPlan withDutyHours(ShiftHours hours) {
        return new DayPlan(status, true, hours);
    }

    boolean isAbsent() {
        return status != Status.NORMAL;
    }

    boolean isEmpty() {
        return !isAbsent() && !nightDuty;
    }

    static DayPlan fromJson(JSONObject json) throws JSONException {
        Status status = Status.valueOf(json.getString("status"));
        boolean duty = json.optBoolean("nightDuty");
        int length = json.optInt("dutyMinutes");
        if (duty && length > 0 && length <= 1440) {
            try {
                return new DayPlan(status, true, new ShiftHours(LocalTime.parse(json.optString("dutyStart")), length));
            } catch (DateTimeParseException ignored) {
                // Older or incomplete entries retain their duty marking.
            }
        }
        return new DayPlan(status, duty);
    }

    JSONObject toJson() throws JSONException {
        JSONObject json = new JSONObject().put("status", status.name()).put("nightDuty", nightDuty);
        if (dutyHours != null) {
            json.put("dutyStart", dutyHours.start.toString()).put("dutyMinutes", dutyHours.minutes);
        }
        return json;
    }
}
