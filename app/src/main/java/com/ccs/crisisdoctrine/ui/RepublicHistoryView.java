package com.ccs.crisisdoctrine.ui;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.view.View;

import androidx.core.content.ContextCompat;

import com.ccs.crisisdoctrine.R;
import com.ccs.crisisdoctrine.model.RepublicState;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** Two independent scales: political percentages and treasury/debt amounts. */
public final class RepublicHistoryView extends View {
    private final List<RepublicState.HistoryPoint> points;
    private final boolean finances;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final int firstColor;
    private final int secondColor;
    private final int labelColor;

    public RepublicHistoryView(Context context, List<RepublicState.HistoryPoint> history,
                               boolean finances) {
        super(context);
        this.points = new ArrayList<>();
        for (RepublicState.HistoryPoint point : history) {
            this.points.add(new RepublicState.HistoryPoint(point));
        }
        this.finances = finances;
        firstColor = ContextCompat.getColor(context, R.color.metric_stability);
        secondColor = ContextCompat.getColor(context, R.color.pal_ember);
        android.util.TypedValue color = new android.util.TypedValue();
        context.getTheme().resolveAttribute(android.R.attr.textColorSecondary, color, true);
        labelColor = color.resourceId == 0 ? color.data
                : ContextCompat.getColor(context, color.resourceId);
        setMinimumHeight(dp(170));
        StringBuilder accessibility = new StringBuilder(context.getString(finances
                ? R.string.republic_chart_finance : R.string.republic_chart_politics));
        for (RepublicState.HistoryPoint p : points) {
            accessibility.append(". ").append(context.getString(R.string.republic_chart_sample,
                    p.day, Math.round(first(p)), Math.round(second(p))));
        }
        setContentDescription(accessibility);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_YES);
    }

    @Override protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        if (points.isEmpty()) return;
        float left = dp(42), right = getWidth() - dp(12);
        float top = dp(12), bottom = getHeight() - dp(30);
        double max = finances ? 1.0 : 100.0;
        double min = 0.0;
        if (finances) {
            for (RepublicState.HistoryPoint p : points) {
                max = Math.max(max, Math.max(first(p), second(p)));
                min = Math.min(min, Math.min(first(p), second(p)));
            }
        }
        paint.setTextSize(dp(11));
        paint.setStrokeWidth(dp(1));
        paint.setColor(labelColor);
        for (int i = 0; i <= 2; i++) {
            float y = top + (bottom - top) * i / 2f;
            paint.setAlpha(45);
            canvas.drawLine(left, y, right, y, paint);
            paint.setAlpha(255);
            paint.setStyle(Paint.Style.FILL);
            canvas.drawText(String.format(Locale.getDefault(), "%.0f",
                    max - (max - min) * i / 2.0), dp(2), y + dp(4), paint);
        }
        drawSeries(canvas, true, left, right, top, bottom, min, max);
        drawSeries(canvas, false, left, right, top, bottom, min, max);
        paint.setColor(labelColor);
        paint.setStyle(Paint.Style.FILL);
        canvas.drawText(getContext().getString(R.string.metric_day, points.get(0).day),
                left, getHeight() - dp(7), paint);
        String last = getContext().getString(R.string.metric_day, points.get(points.size() - 1).day);
        canvas.drawText(last, right - paint.measureText(last), getHeight() - dp(7), paint);
    }

    private void drawSeries(Canvas canvas, boolean first, float left, float right,
                            float top, float bottom, double min, double max) {
        Path path = new Path();
        long start = points.get(0).day;
        double days = Math.max(1L, points.get(points.size() - 1).day - start);
        for (int i = 0; i < points.size(); i++) {
            RepublicState.HistoryPoint p = points.get(i);
            float x = left + (right - left) * (float) ((p.day - start) / days);
            double value = first ? first(p) : second(p);
            float y = bottom - (bottom - top) * (float) ((value - min) / (max - min));
            if (i == 0) path.moveTo(x, y); else path.lineTo(x, y);
        }
        paint.setColor(first ? firstColor : secondColor);
        paint.setStrokeWidth(dp(2));
        paint.setStyle(Paint.Style.STROKE);
        canvas.drawPath(path, paint);
        if (points.size() == 1) {
            paint.setStyle(Paint.Style.FILL);
            double value = first ? first(points.get(0)) : second(points.get(0));
            canvas.drawCircle(left, bottom - (bottom - top)
                    * (float) ((value - min) / (max - min)), dp(3), paint);
        }
    }
    private double first(RepublicState.HistoryPoint p) { return finances ? p.treasury : p.stability; }
    private double second(RepublicState.HistoryPoint p) { return finances ? p.debt : p.authority; }
    private int dp(float value) { return Math.round(value * getResources().getDisplayMetrics().density); }
}
