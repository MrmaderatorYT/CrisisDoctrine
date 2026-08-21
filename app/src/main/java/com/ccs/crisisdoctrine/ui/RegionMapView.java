package com.ccs.crisisdoctrine.ui;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.util.AttributeSet;
import android.view.MotionEvent;
import android.view.View;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;

import com.ccs.crisisdoctrine.R;
import com.ccs.crisisdoctrine.model.Region;
import com.ccs.crisisdoctrine.model.Terrain;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * The republic, drawn.
 *
 * <p>{@code Region} has carried coordinates and terrain since worlds became generated, and until
 * now nothing looked at them: a horizontal strip of cards was the only spatial UI, which shows what
 * each region <em>is</em> and nothing about where it sits or what it borders. The things the
 * simulation actually cares about — that insurgency spreads along edges, that supply walks the
 * graph, that a cut road strands everything behind it — were invisible.</p>
 *
 * <h2>Why a custom View and not a layout</h2>
 *
 * <p>The content is a graph: nodes at arbitrary positions plus the edges between them. Edges are
 * the whole point, and there is no way to draw a line between two children of a ViewGroup without
 * drawing it yourself anyway. Once the edges are on a Canvas, so should the nodes be.</p>
 *
 * <h2>What is drawn, and why each thing</h2>
 *
 * <ul>
 *   <li><b>Edges</b> — the spread and supply network. A cut road is dashed and red, because that is
 *       the state that quietly halves a garrison's effectiveness.</li>
 *   <li><b>Node fill</b> — insurgent presence, so the map answers "where is it bad" at a glance.</li>
 *   <li><b>Node ring</b> — stability, drawn as an arc, so a region can be visibly contested rather
 *       than simply lost.</li>
 *   <li><b>Badges</b> — a garrison and a supply hub, the two things the player placed there.</li>
 * </ul>
 *
 * <p>Terrain colours the node's base so the map reads as geography and not only as a threat
 * display.</p>
 */
public class RegionMapView extends View {

    /** Coordinate space the generator works in; see WorldGenerator.MAP_SPAN. */
    private static final float WORLD_SPAN = 1000f;

    public interface OnRegionTapped {
        void onRegionTapped(String regionId);
    }

    private final Paint edgePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint cutEdgePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint fillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint ringPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint threatPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint labelPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint badgePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint selectionPaint = new Paint(Paint.ANTI_ALIAS_FLAG);

    private final RectF arcBounds = new RectF();

    /**
     * Every colour the map draws with, resolved once.
     *
     * <p>onDraw was calling ContextCompat.getColor four times per node — terrain, the stability
     * band, and each badge — so a twelve-region map did around fifty resource lookups every time
     * it invalidated. A colour resource cannot change without a configuration change, and a
     * configuration change recreates the View, so once is exactly the right number of times.</p>
     */
    private final int[] terrainColours = new int[Terrain.values().length];
    private int stabilityHigh;
    private int stabilityMid;
    private int stabilityLow;
    private int garrisonColour;
    private int supplyHubColour;
    private int portClosedColour;

    private List<Region> regions = Collections.emptyList();
    private final Map<String, Region> byId = new HashMap<>();

    /**
     * Node labels, already resolved and already shortened, parallel to {@link #regions}.
     *
     * <p>Built when the regions are set rather than while drawing them. Each label was costing a
     * name resolution and a substring per node per draw, and for a generated world the resolution
     * is a transliteration — real work, repeated for a string that only changes when the world
     * does.</p>
     */
    private String[] labels = new String[0];

    private String selectedRegionId;
    private OnRegionTapped listener;

    private float nodeRadius;
    private float scale = 1f;
    private float offsetX;
    private float offsetY;

    public RegionMapView(@NonNull Context context) {
        this(context, null);
    }

    public RegionMapView(@NonNull Context context, @Nullable AttributeSet attrs) {
        super(context, attrs);
        init(context);
    }

    private void init(Context context) {
        float density = getResources().getDisplayMetrics().density;

        edgePaint.setStyle(Paint.Style.STROKE);
        edgePaint.setStrokeWidth(1.5f * density);
        edgePaint.setColor(ContextCompat.getColor(context, R.color.outline_strong));

        cutEdgePaint.setStyle(Paint.Style.STROKE);
        cutEdgePaint.setStrokeWidth(2f * density);
        cutEdgePaint.setColor(ContextCompat.getColor(context, R.color.log_negative));
        cutEdgePaint.setPathEffect(new android.graphics.DashPathEffect(
                new float[] {6f * density, 5f * density}, 0f));

        fillPaint.setStyle(Paint.Style.FILL);

        ringPaint.setStyle(Paint.Style.STROKE);
        ringPaint.setStrokeWidth(3f * density);
        ringPaint.setStrokeCap(Paint.Cap.ROUND);

        threatPaint.setStyle(Paint.Style.FILL);
        threatPaint.setColor(ContextCompat.getColor(context, R.color.metric_insurgency));

        labelPaint.setColor(ContextCompat.getColor(context, R.color.text_primary));
        labelPaint.setTextSize(11f * getResources().getDisplayMetrics().scaledDensity);
        labelPaint.setTextAlign(Paint.Align.CENTER);
        labelPaint.setFakeBoldText(true);

        badgePaint.setStyle(Paint.Style.FILL);

        selectionPaint.setStyle(Paint.Style.STROKE);
        selectionPaint.setStrokeWidth(2.5f * density);
        selectionPaint.setColor(ContextCompat.getColor(context, R.color.pal_gold));

        nodeRadius = 17f * density;

        for (Terrain terrain : Terrain.values()) {
            terrainColours[terrain.ordinal()] =
                    ContextCompat.getColor(context, terrainColourRes(terrain));
        }
        stabilityHigh = ContextCompat.getColor(context, R.color.metric_stability);
        stabilityMid = ContextCompat.getColor(context, R.color.pal_ember);
        stabilityLow = ContextCompat.getColor(context, R.color.log_negative);
        garrisonColour = ContextCompat.getColor(context, R.color.pal_steel);
        supplyHubColour = ContextCompat.getColor(context, R.color.pal_gold);
        portClosedColour = ContextCompat.getColor(context, R.color.log_negative);

        setClickable(true);
    }

    public void setOnRegionTapped(OnRegionTapped listener) {
        this.listener = listener;
    }

    public void setRegions(List<Region> regions) {
        this.regions = regions == null ? Collections.<Region>emptyList() : regions;
        byId.clear();
        labels = new String[this.regions.size()];
        for (int i = 0; i < this.regions.size(); i++) {
            Region region = this.regions.get(i);
            byId.put(region.getId(), region);
            labels[i] = ellipsize(RegionNames.resolve(getContext(), region.getNameKey()));
        }
        invalidate();
    }

    public void setSelectedRegionId(String regionId) {
        if (regionId == null ? selectedRegionId != null : !regionId.equals(selectedRegionId)) {
            selectedRegionId = regionId;
            invalidate();
        }
    }

    @Override
    protected void onSizeChanged(int width, int height, int oldWidth, int oldHeight) {
        super.onSizeChanged(width, height, oldWidth, oldHeight);
        recomputeTransform(width, height);
    }

    /**
     * Fits the 0..1000 world square into the view, preserving aspect.
     *
     * <p>Uniform scale on both axes matters: stretching would make distances lie, and distance is
     * the thing supply range is measured in.</p>
     */
    private void recomputeTransform(int width, int height) {
        float usable = Math.min(width, height) - 2 * nodeRadius - 8f;
        scale = Math.max(0.01f, usable / WORLD_SPAN);
        offsetX = (width - WORLD_SPAN * scale) / 2f;
        offsetY = (height - WORLD_SPAN * scale) / 2f;
    }

    private float screenX(Region region) {
        return offsetX + region.getMapX() * scale;
    }

    private float screenY(Region region) {
        return offsetY + region.getMapY() * scale;
    }

    @Override
    protected void onDraw(@NonNull Canvas canvas) {
        super.onDraw(canvas);
        if (regions.isEmpty()) {
            return;
        }

        drawEdges(canvas);
        for (int i = 0; i < regions.size(); i++) {
            drawNode(canvas, regions.get(i), i);
        }
    }

    /** Each edge once, not twice: adjacency is symmetric, so only draw a->b when a.id < b.id. */
    private void drawEdges(Canvas canvas) {
        for (Region region : regions) {
            for (String neighbourId : region.getAdjacentRegionIds()) {
                if (region.getId().compareTo(neighbourId) >= 0) {
                    continue;
                }
                Region neighbour = byId.get(neighbourId);
                if (neighbour == null) {
                    continue;
                }
                boolean cut = !region.isRouteOpen(neighbourId)
                        || !neighbour.isRouteOpen(region.getId());
                canvas.drawLine(screenX(region), screenY(region),
                        screenX(neighbour), screenY(neighbour),
                        cut ? cutEdgePaint : edgePaint);
            }
        }
    }

    private void drawNode(Canvas canvas, Region region, int index) {
        float x = screenX(region);
        float y = screenY(region);

        fillPaint.setColor(terrainColours[region.getTerrain().ordinal()]);
        canvas.drawCircle(x, y, nodeRadius, fillPaint);

        // Insurgent presence as a filled wedge from the top, so a region being lost is visible as
        // the node filling up rather than as a number to read.
        float presence = (float) (region.getInsurgentPresence() / 100.0);
        if (presence > 0.02f) {
            arcBounds.set(x - nodeRadius, y - nodeRadius, x + nodeRadius, y + nodeRadius);
            canvas.drawArc(arcBounds, -90f, 360f * presence, true, threatPaint);
        }

        // Stability as a ring around the outside.
        float stability = (float) (region.getStability() / 100.0);
        ringPaint.setColor(stability > 0.6 ? stabilityHigh
                : stability > 0.3 ? stabilityMid : stabilityLow);
        arcBounds.set(x - nodeRadius - 4f, y - nodeRadius - 4f,
                x + nodeRadius + 4f, y + nodeRadius + 4f);
        canvas.drawArc(arcBounds, -90f, 360f * Math.max(0.02f, stability), false, ringPaint);

        if (region.getId().equals(selectedRegionId)) {
            canvas.drawCircle(x, y, nodeRadius + 9f, selectionPaint);
        }

        drawBadges(canvas, region, x, y);

        if (index < labels.length && labels[index] != null) {
            canvas.drawText(labels[index], x, y + nodeRadius + labelPaint.getTextSize() + 6f,
                    labelPaint);
        }
    }

    private void drawBadges(Canvas canvas, Region region, float x, float y) {
        float badge = 4f * getResources().getDisplayMetrics().density;

        if (region.hasGarrison()) {
            badgePaint.setColor(garrisonColour);
            canvas.drawCircle(x + nodeRadius * 0.7f, y - nodeRadius * 0.7f, badge, badgePaint);
        }
        if (region.isSupplyHub()) {
            badgePaint.setColor(supplyHubColour);
            canvas.drawRect(x - nodeRadius * 0.7f - badge, y - nodeRadius * 0.7f - badge,
                    x - nodeRadius * 0.7f + badge, y - nodeRadius * 0.7f + badge, badgePaint);
        }
        if (region.isPortClosed()) {
            badgePaint.setColor(portClosedColour);
            canvas.drawCircle(x - nodeRadius * 0.7f, y + nodeRadius * 0.7f, badge, badgePaint);
        }
    }

    /** Long generated names would collide with their neighbours; the map is not the place to read. */
    private static String ellipsize(String name) {
        return name.length() <= 11 ? name : name.substring(0, 10) + "…";
    }

    /** Terrain to colour resource. Resolved once per View in the constructor, not per draw. */
    private static int terrainColourRes(Terrain terrain) {
        switch (terrain) {
            case MOUNTAINS:
                return R.color.pal_stone_light;
            case HILLS:
                return R.color.pal_khaki;
            case FOREST:
                return R.color.pal_olive;
            case URBAN:
                return R.color.pal_slate_light;
            case DESERT:
                return R.color.pal_sand;
            case MARSH:
                return R.color.pal_olive_dark;
            case COAST:
                return R.color.pal_steel_blue;
            case PLAINS:
            default:
                return R.color.pal_moss;
        }
    }

    @Override
    public boolean onTouchEvent(MotionEvent event) {
        if (event.getAction() != MotionEvent.ACTION_UP || listener == null) {
            return super.onTouchEvent(event);
        }
        Region hit = regionAt(event.getX(), event.getY());
        if (hit == null) {
            return super.onTouchEvent(event);
        }
        performClick();
        listener.onRegionTapped(hit.getId());
        return true;
    }

    @Override
    public boolean performClick() {
        return super.performClick();
    }

    /**
     * Nearest node within a generous radius.
     *
     * <p>Generous because a 17dp circle is below the comfortable touch target, and because a miss
     * on a map reads as the map being broken rather than as the finger being imprecise.</p>
     */
    private Region regionAt(float x, float y) {
        float tolerance = nodeRadius * 1.8f;
        Region best = null;
        float bestDistance = Float.MAX_VALUE;
        for (Region region : regions) {
            float dx = screenX(region) - x;
            float dy = screenY(region) - y;
            float distance = dx * dx + dy * dy;
            if (distance < tolerance * tolerance && distance < bestDistance) {
                bestDistance = distance;
                best = region;
            }
        }
        return best;
    }

    /** Regions currently drawn; used by the Activity to describe the map for accessibility. */
    public List<Region> getRegions() {
        return new ArrayList<>(regions);
    }
}
