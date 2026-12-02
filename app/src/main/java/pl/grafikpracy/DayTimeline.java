package pl.grafikpracy;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.view.View;

import java.time.LocalTime;
import java.util.ArrayList;
import java.util.List;

final class DayTimeline extends View {
    private static final int MINUTES = 24 * 60;
    private static final class Span {
        final int from;
        final int to;
        final int color;

        Span(int from, int to, int color) {
            this.from = from;
            this.to = to;
            this.color = color;
        }
    }

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final List<Span> spans = new ArrayList<>();
    private final float density;
    private final int trackColor;
    private int marker = -1;

    DayTimeline(Context context, boolean free) {
        super(context);
        density = context.getResources().getDisplayMetrics().density;
        trackColor = free ? Ui.FREE_TINT : Ui.BORDER;
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
    }

    static int minute(LocalTime time) {
        return time.getHour() * 60 + time.getMinute();
    }

    void add(int from, int to, int color) {
        int start = Math.max(0, from);
        int end = Math.min(MINUTES, to);
        if (start < end) {
            spans.add(new Span(start, end, color));
        }
    }

    void mark(LocalTime time) {
        marker = minute(time);
    }

    @Override
    protected void onDraw(Canvas canvas) {
        float width = getWidth();
        float middle = getHeight() / 2f;
        float halfHeight = 2.5f * density;
        paint.setColor(trackColor);
        canvas.drawRoundRect(0, middle - halfHeight, width, middle + halfHeight,
                halfHeight, halfHeight, paint);
        for (Span span : spans) {
            float left = width * span.from / MINUTES;
            float right = width * span.to / MINUTES;
            paint.setColor(span.color);
            canvas.drawRoundRect(left, middle - halfHeight, right, middle + halfHeight,
                    halfHeight, halfHeight, paint);
        }
        if (marker >= 0) {
            float x = Math.max(density, Math.min(width - density, width * marker / MINUTES));
            paint.setColor(Ui.INK);
            canvas.drawRoundRect(x - density, middle - 5 * density, x + density,
                    middle + 5 * density, density, density, paint);
        }
    }
}
