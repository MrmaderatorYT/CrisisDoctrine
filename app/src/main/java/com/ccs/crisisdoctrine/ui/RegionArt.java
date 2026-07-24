package com.ccs.crisisdoctrine.ui;

import com.ccs.crisisdoctrine.R;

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

    public static int resolve(String regionId) {
        Integer art = ID_TO_ART.get(regionId);
        return art != null ? art : R.drawable.px_scroll;
    }
}
