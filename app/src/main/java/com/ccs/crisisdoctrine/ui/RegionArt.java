package com.ccs.crisisdoctrine.ui;

import com.ccs.crisisdoctrine.R;
import com.ccs.crisisdoctrine.model.Terrain;

import java.util.HashMap;
import java.util.Map;

/**
 * Maps region ids to their pixel-art landscape thumbnails
 * ({@code drawable-nodpi/region_*.png}, procedurally generated 32x20 scenes).
 */
public final class RegionArt {

    private static final Map<String, Integer> ID_TO_ART = new HashMap<>();

    static {
        ID_TO_ART.put("verhava", R.drawable.region_verhava);
        ID_TO_ART.put("azar_highlands", R.drawable.region_azar_highlands);
        ID_TO_ART.put("kestrel_coast", R.drawable.region_kestrel_coast);
        ID_TO_ART.put("north_reaches", R.drawable.region_north_reaches);
        ID_TO_ART.put("port_meridian", R.drawable.region_port_meridian);
        ID_TO_ART.put("dust_basin", R.drawable.region_dust_basin);
    }

    private RegionArt() {
        // Static utility class.
    }

    /**
     * Art for a region, by terrain when its hand-authored scene is unknown.
     *
     * <p>The six shipped scenes are keyed by region id, which works only for the hand-authored
     * scenario. A generated world has ids nothing recognises, so every one of its regions used to
     * fall back to the same scroll icon — a map where every province looks identical. Terrain gives
     * a generated region a scene that at least matches its ground.</p>
     *
     * <p>The mapping reuses existing scenes rather than adding art: the generator for those is in
     * tools/, so new terrain art is a content task that can happen independently of this.</p>
     */
    public static int resolveByTerrain(String regionId, Terrain terrain) {
        Integer authored = ID_TO_ART.get(regionId);
        if (authored != null) {
            return authored;
        }
        switch (terrain) {
            case MOUNTAINS:
            case HILLS:
                return R.drawable.region_azar_highlands;
            case COAST:
                return R.drawable.region_kestrel_coast;
            case URBAN:
                return R.drawable.region_verhava;
            case DESERT:
            case MARSH:
                return R.drawable.region_dust_basin;
            case FOREST:
                return R.drawable.region_north_reaches;
            case PLAINS:
            default:
                return R.drawable.region_port_meridian;
        }
    }

    public static int resolve(String regionId) {
        Integer art = ID_TO_ART.get(regionId);
        return art != null ? art : R.drawable.px_scroll;
    }
}
