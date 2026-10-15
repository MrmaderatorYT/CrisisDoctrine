package com.ccs.crisisdoctrine.ui;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.util.AttributeSet;
import android.view.MotionEvent;
import android.view.ScaleGestureDetector;
import android.view.ViewConfiguration;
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

    private static final float MIN_ZOOM = 1f;
    private static final float MAX_ZOOM = 4f;

    /** Two taps inside this window are a double tap, not two region selections. */
    private static final long DOUBLE_TAP_MS = 280L;

    /**
     * Node radius at the smallest and largest population on the map, in dp.
     *
     * <p>Every node used to be one size, so a capital of two million and a hamlet drew identically
     * and the map had no hierarchy — the eye had nothing to anchor on and every world looked like
     * the same scatter of dots.</p>
     */
    private static final float NODE_RADIUS_MIN_DP = 13f;
    private static final float NODE_RADIUS_MAX_DP = 24f;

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
    private int convoyEscortColour;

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

    /** Population range on this map, so node size is relative to the world being shown. */
    private double minPopulation;
    private double maxPopulation;

    private String selectedRegionId;
    private OnRegionTapped listener;

    private float nodeRadius;
    private float density;
    private float maxNodeRadiusPx;
    private float badgeRadiusPx;

    /** Scale that fits the whole world into the view. The floor for user zoom. */
    private float fitScale = 1f;
    private float scale = 1f;
    private float offsetX;
    private float offsetY;

    /**
     * User zoom on top of {@link #fitScale}.
     *
     * <p>Kept separate from the fit so a rotation or a resize recomputes the fit without throwing
     * away how far the player had zoomed in.</p>
     */
    private float userZoom = 1f;

    /** Pan in view pixels, applied after the fit transform and clamped to the content. */
    private float panX;
    private float panY;

    private ScaleGestureDetector scaleDetector;
    private float touchSlop;
    private float lastTouchX;
    private float lastTouchY;
    private boolean dragging;
    private long lastTapTime;

    public RegionMapView(@NonNull Context context) {
        this(context, null);
    }

    public RegionMapView(@NonNull Context context, @Nullable AttributeSet attrs) {
        super(context, attrs);
        init(context);
    }

    private void init(Context context) {
        density = getResources().getDisplayMetrics().density;
        maxNodeRadiusPx = NODE_RADIUS_MAX_DP * density;
        badgeRadiusPx = 4f * density;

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
        convoyEscortColour = ContextCompat.getColor(context, R.color.pal_sky);

        touchSlop = ViewConfiguration.get(context).getScaledTouchSlop();
        scaleDetector = new ScaleGestureDetector(context,
                new ScaleGestureDetector.SimpleOnScaleGestureListener() {
                    @Override
                    public boolean onScale(ScaleGestureDetector detector) {
                        // Zoom about the pinch centre rather than the view centre, so the region
                        // under the fingers stays under the fingers.
                        applyZoom(detector.getScaleFactor(),
                                detector.getFocusX(), detector.getFocusY());
                        return true;
                    }
                });
        setClickable(true);
    }

    /**
     * Multiplies the zoom about a focus point, then re-clamps the pan.
     *
     * <p>Anchoring on the focus is what makes a pinch feel attached to the map: keeping the world
     * coordinate under the focus fixed means the two fingers hold the same ground throughout.</p>
     */
    private void applyZoom(float factor, float focusX, float focusY) {
        float previous = userZoom;
        userZoom = clamp(userZoom * factor, MIN_ZOOM, MAX_ZOOM);
        if (userZoom == previous) {
            return;
        }
        float ratio = userZoom / previous;
        // Keep the focus point stationary: pan has to absorb the growth around it.
        panX = focusX - (focusX - panX) * ratio;
        panY = focusY - (focusY - panY) * ratio;
        recomputeTransform(getWidth(), getHeight());
        invalidate();
    }

    /** Resets to the fitted view. Bound to a double tap, the conventional escape from a zoom. */
    public void resetView() {
        userZoom = 1f;
        panX = 0f;
        panY = 0f;
        recomputeTransform(getWidth(), getHeight());
        invalidate();
    }

    private static float clamp(float value, float min, float max) {
        return value < min ? min : value > max ? max : value;
    }

    public void setOnRegionTapped(OnRegionTapped listener) {
        this.listener = listener;
    }

    public void setRegions(List<Region> regions) {
        List<Region> next = regions == null ? Collections.<Region>emptyList() : regions;
        boolean topologyChanged = topologyChanged(next);
        this.regions = next;
        if (topologyChanged) {
            byId.clear();
        }
        for (Region region : this.regions) {
            // With stable topology this replaces the value in the existing HashMap node instead
            // of allocating a fresh node for every region after every order and day.
            byId.put(region.getId(), region);
        }
        if (topologyChanged) {
            labels = new String[this.regions.size()];
            minPopulation = Double.MAX_VALUE;
            maxPopulation = 0.0;
            for (int i = 0; i < this.regions.size(); i++) {
                Region region = this.regions.get(i);
                labels[i] = ellipsize(RegionNames.resolve(getContext(), region.getNameKey()));
                minPopulation = Math.min(minPopulation, region.getPopulation());
                maxPopulation = Math.max(maxPopulation, region.getPopulation());
            }
            if (this.regions.isEmpty()) {
                minPopulation = 0.0;
            }
            recomputeTransform(getWidth(), getHeight());
        }
        invalidate();
    }

    private boolean topologyChanged(List<Region> next) {
        if (regions.size() != next.size()) {
            return true;
        }
        for (int i = 0; i < next.size(); i++) {
            Region before = regions.get(i);
            Region after = next.get(i);
            if (!before.getId().equals(after.getId())
                    || !before.getNameKey().equals(after.getNameKey())
                    || before.getMapX() != after.getMapX()
                    || before.getMapY() != after.getMapY()
                    || Double.compare(before.getPopulation(), after.getPopulation()) != 0) {
                return true;
            }
        }
        return false;
    }

    public void setSelectedRegionId(String regionId) {
        if (regionId == null ? selectedRegionId != null : !regionId.equals(selectedRegionId)) {
            selectedRegionId = regionId;
            bringSelectionIntoView();
            invalidate();
        }
    }

    /**
     * Pans so the selected region is on screen.
     *
     * <p>Selection can come from the card strip as well as from the map, and a zoomed-in map would
     * otherwise highlight a node the player cannot see — the map silently disagreeing with the rest
     * of the screen about what is selected.</p>
     *
     * <p>Only moves when the node is actually outside the view. Re-centring on every selection would
     * throw away a pan the player set deliberately.</p>
     */
    private void bringSelectionIntoView() {
        if (selectedRegionId == null || userZoom <= 1f || getWidth() == 0) {
            return;
        }
        Region region = byId.get(selectedRegionId);
        if (region == null) {
            return;
        }
        float margin = maxNodeRadius() * 1.5f;
        float x = screenX(region);
        float y = screenY(region);
        if (x < margin) {
            panX += margin - x;
        } else if (x > getWidth() - margin) {
            panX -= x - (getWidth() - margin);
        }
        if (y < margin) {
            panY += margin - y;
        } else if (y > getHeight() - margin) {
            panY -= y - (getHeight() - margin);
        }
        recomputeTransform(getWidth(), getHeight());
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
        float usable = Math.min(width, height) - 2 * maxNodeRadius() - 8f;
        fitScale = Math.max(0.01f, usable / WORLD_SPAN);
        scale = fitScale * userZoom;
        float centredX = (width - WORLD_SPAN * scale) / 2f;
        float centredY = (height - WORLD_SPAN * scale) / 2f;
        clampPan(width, height);
        offsetX = centredX + panX;
        offsetY = centredY + panY;
    }

    /**
     * Stops the map being dragged off its own screen.
     *
     * <p>The slack is how much bigger the zoomed content is than the view. At the fitted scale there
     * is none, so panning is simply disallowed rather than being a gesture that visibly does
     * nothing.</p>
     */
    private void clampPan(int width, int height) {
        float slackX = Math.max(0f, (WORLD_SPAN * scale - width) / 2f + maxNodeRadius());
        float slackY = Math.max(0f, (WORLD_SPAN * scale - height) / 2f + maxNodeRadius());
        panX = clamp(panX, -slackX, slackX);
        panY = clamp(panY, -slackY, slackY);
    }

    private float maxNodeRadius() {
        return maxNodeRadiusPx;
    }

    /**
     * Node radius from population, relative to the largest region on this map.
     *
     * <p>Relative rather than absolute: a generated twelve-region republic and the authored
     * six-region one have different population scales, and an absolute mapping would make one of
     * them all-small or all-large.</p>
     */
    private float radiusFor(Region region) {
        if (maxPopulation <= minPopulation) {
            return (NODE_RADIUS_MIN_DP + NODE_RADIUS_MAX_DP) / 2f * density;
        }
        double t = (region.getPopulation() - minPopulation) / (maxPopulation - minPopulation);
        float dp = (float) (NODE_RADIUS_MIN_DP + (NODE_RADIUS_MAX_DP - NODE_RADIUS_MIN_DP) * t);
        return dp * density;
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
        // Population decides the size, zoom scales it: a zoomed map should read as closer, not as
        // the same dots further apart.
        float nodeRadius = radiusFor(region) * userZoom;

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

        drawBadges(canvas, region, x, y, nodeRadius);

        if (index < labels.length && labels[index] != null) {
            canvas.drawText(labels[index], x, y + nodeRadius + labelPaint.getTextSize() + 6f,
                    labelPaint);
        }
    }

    private void drawBadges(Canvas canvas, Region region, float x, float y, float nodeRadius) {
        float badge = badgeRadiusPx;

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
        if (region.hasConvoyEscort()) {
            badgePaint.setColor(convoyEscortColour);
            canvas.drawRect(x + nodeRadius * 0.7f - badge, y + nodeRadius * 0.7f - badge,
                    x + nodeRadius * 0.7f + badge, y + nodeRadius * 0.7f + badge, badgePaint);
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

    /**
     * Pinch to zoom, drag to pan, tap to select, double tap to fit.
     *
     * <p>The drag only begins after the touch slop, so a slightly imprecise tap still selects a
     * region instead of nudging the map — the failure that makes a pannable view feel like it has
     * no tap target at all. A gesture that became a drag never fires a selection on release.</p>
     */
    @Override
    public boolean onTouchEvent(MotionEvent event) {
        scaleDetector.onTouchEvent(event);
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                if (getParent() != null) getParent().requestDisallowInterceptTouchEvent(true);
                lastTouchX = event.getX();
                lastTouchY = event.getY();
                dragging = false;
                return true;
            case MotionEvent.ACTION_MOVE: {
                if (event.getPointerCount() > 1 || scaleDetector.isInProgress()) {
                    return true; // The pinch owns the gesture; panning as well would fight it.
                }
                float dx = event.getX() - lastTouchX;
                float dy = event.getY() - lastTouchY;
                if (!dragging && dx * dx + dy * dy > touchSlop * touchSlop) {
                    dragging = true;
                }
                if (dragging) {
                    panX += dx;
                    panY += dy;
                    lastTouchX = event.getX();
                    lastTouchY = event.getY();
                    recomputeTransform(getWidth(), getHeight());
                    invalidate();
                }
                return true;
            }
            case MotionEvent.ACTION_UP: {
                if (getParent() != null) getParent().requestDisallowInterceptTouchEvent(false);
                if (dragging || scaleDetector.isInProgress()) {
                    dragging = false;
                    return true;
                }
                long now = event.getEventTime();
                long sinceLastTap = now - lastTapTime;
                // Lower bound as well as upper: a negative delta is not a fast second tap, and
                // treating it as one turns the next selection into an unwanted zoom reset.
                if (sinceLastTap >= 0 && sinceLastTap < DOUBLE_TAP_MS) {
                    lastTapTime = 0L;
                    resetView();
                    return true;
                }
                lastTapTime = now;
                Region hit = regionAt(event.getX(), event.getY());
                if (hit != null && listener != null) {
                    performClick();
                    listener.onRegionTapped(hit.getId());
                }
                return true;
            }
            case MotionEvent.ACTION_CANCEL:
                dragging = false;
                if (getParent() != null) getParent().requestDisallowInterceptTouchEvent(false);
                return true;
            default:
                return super.onTouchEvent(event);
        }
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
    /**
     * Nearest node under a touch, using that node's own radius.
     *
     * <p>Had to change with variable sizes: a single tolerance meant the smallest nodes were either
     * hard to hit or the largest ones swallowed taps meant for a neighbour.</p>
     */
    private Region regionAt(float x, float y) {
        Region best = null;
        float bestDistance = Float.MAX_VALUE;
        for (Region region : regions) {
            float tolerance = radiusFor(region) * userZoom * 1.6f;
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
