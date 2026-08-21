package com.ccs.crisisdoctrine.ui;

import android.content.Context;
import android.content.res.TypedArray;
import android.graphics.Canvas;
import android.graphics.DashPathEffect;
import android.graphics.Paint;
import android.graphics.RectF;
import android.util.AttributeSet;
import android.view.View;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;

import com.ccs.crisisdoctrine.R;

/**
 * One symbol from the map, drawn at legend size.
 *
 * <p>The map is a Canvas graph: a node's fill is terrain, a red wedge inside it is insurgent
 * presence, the ring around it is stability, small dots are a garrison and a supply hub, and a
 * dashed red edge is a cut road. None of that is guessable, and a player who cannot read the wedge
 * is looking at decoration rather than at the state of their country.</p>
 *
 * <h2>Why a View and not an icon</h2>
 *
 * <p>A legend drawn from exported images drifts the first time the map's colours or proportions
 * change, and a legend that disagrees with the map is worse than none. This draws with the same
 * colour resources and the same primitives as {@link RegionMapView}, so the two can only diverge
 * if someone changes one of them on purpose.</p>
 *
 * <p>The proportions shown — a 45% wedge, a 70% ring — are illustrative rather than meaningful.
 * They exist so the shape reads as partial, which is the thing being explained.</p>
 */
public class MapGlyphView extends View {

    /** Keep in step with the {@code mapGlyph} attribute in {@code attrs.xml}. */
    private static final int GLYPH_PRESENCE = 0;
    private static final int GLYPH_STABILITY = 1;
    private static final int GLYPH_CUT_ROAD = 2;
    private static final int GLYPH_GARRISON = 3;
    private static final int GLYPH_SUPPLY_HUB = 4;
    private static final int GLYPH_TERRAIN = 5;

    /** Enough of the circle to read as "part of it", for both the wedge and the ring. */
    private static final float WEDGE_SWEEP = 360f * 0.45f;
    private static final float RING_SWEEP = 360f * 0.70f;

    private final Paint fillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint ringPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint linePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF bounds = new RectF();

    private int glyph = GLYPH_TERRAIN;

    public MapGlyphView(@NonNull Context context) {
        this(context, null);
    }

    public MapGlyphView(@NonNull Context context, @Nullable AttributeSet attrs) {
        super(context, attrs);
        float density = getResources().getDisplayMetrics().density;

        fillPaint.setStyle(Paint.Style.FILL);

        ringPaint.setStyle(Paint.Style.STROKE);
        ringPaint.setStrokeWidth(2.5f * density);
        ringPaint.setStrokeCap(Paint.Cap.ROUND);

        linePaint.setStyle(Paint.Style.STROKE);
        linePaint.setStrokeWidth(2f * density);
        linePaint.setColor(ContextCompat.getColor(context, R.color.log_negative));
        linePaint.setPathEffect(new DashPathEffect(
                new float[] {4f * density, 3.5f * density}, 0f));

        if (attrs != null) {
            TypedArray a = context.obtainStyledAttributes(attrs, R.styleable.MapGlyphView);
            glyph = a.getInt(R.styleable.MapGlyphView_mapGlyph, GLYPH_TERRAIN);
            a.recycle();
        }
        // The label beside it carries the meaning; announcing the swatch too would read it twice.
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
    }

    @Override
    protected void onDraw(@NonNull Canvas canvas) {
        super.onDraw(canvas);
        float cx = getWidth() / 2f;
        float cy = getHeight() / 2f;
        // Leave room for the stability ring, which on the map sits outside the node.
        float radius = Math.min(cx, cy) - 3f * getResources().getDisplayMetrics().density;
        if (radius <= 0f) {
            return;
        }

        if (glyph == GLYPH_CUT_ROAD) {
            canvas.drawLine(0f, cy, getWidth(), cy, linePaint);
            return;
        }

        fillPaint.setColor(colour(R.color.pal_moss));
        canvas.drawCircle(cx, cy, radius, fillPaint);

        switch (glyph) {
            case GLYPH_PRESENCE:
                fillPaint.setColor(colour(R.color.metric_insurgency));
                bounds.set(cx - radius, cy - radius, cx + radius, cy + radius);
                canvas.drawArc(bounds, -90f, WEDGE_SWEEP, true, fillPaint);
                break;
            case GLYPH_STABILITY:
                ringPaint.setColor(colour(R.color.metric_stability));
                float inset = radius + 2.5f;
                bounds.set(cx - inset, cy - inset, cx + inset, cy + inset);
                canvas.drawArc(bounds, -90f, RING_SWEEP, false, ringPaint);
                break;
            case GLYPH_GARRISON:
                dot(canvas, cx + radius * 0.7f, cy - radius * 0.7f, radius, R.color.pal_steel);
                break;
            case GLYPH_SUPPLY_HUB:
                square(canvas, cx - radius * 0.7f, cy - radius * 0.7f, radius, R.color.pal_gold);
                break;
            case GLYPH_TERRAIN:
            default:
                break;
        }
    }

    private void dot(Canvas canvas, float x, float y, float radius, int colourRes) {
        fillPaint.setColor(colour(colourRes));
        canvas.drawCircle(x, y, radius * 0.34f, fillPaint);
    }

    private void square(Canvas canvas, float x, float y, float radius, int colourRes) {
        fillPaint.setColor(colour(colourRes));
        float half = radius * 0.34f;
        canvas.drawRect(x - half, y - half, x + half, y + half, fillPaint);
    }

    private int colour(int res) {
        return ContextCompat.getColor(getContext(), res);
    }
}
