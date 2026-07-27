package com.ccs.crisisdoctrine.engine;

import com.ccs.crisisdoctrine.model.Region;
import com.ccs.crisisdoctrine.model.Terrain;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Builds a republic from a seed.
 *
 * <p>{@code WorldFactory} hand-authors six regions of Veridia, which is a fine opening scenario and
 * the entire supply of worlds. This generates them instead: positions, a connected adjacency graph,
 * coherent terrain, population, and starting metrics derived from geography.</p>
 *
 * <h2>Two invariants the engine relies on</h2>
 *
 * <p><b>Adjacency is symmetric.</b> Insurgency spreads along it and the spread pass reads both
 * directions; a one-way edge would leak presence in a way no formula accounts for.</p>
 *
 * <p><b>The graph is connected.</b> An isolated region can never be infected and never infect,
 * so it would sit at whatever metrics it started with for the entire campaign — a dead zone the
 * player cannot affect and the simulation cannot reach. Connectivity is forced explicitly rather
 * than hoped for, because random nearest-neighbour linking produces islands regularly.</p>
 *
 * <h2>Determinism</h2>
 *
 * <p>Same seed, same world, always. This is what lets the save file store geometry and still be
 * cross-checkable, and what makes a reported bug reproducible from its seed alone.</p>
 */
public final class WorldGenerator {

    /** Abstract coordinate space; the map view scales it to the screen. */
    private static final int MAP_SPAN = 1000;
    private static final int MARGIN = 90;

    /** Minimum separation between regions, so no two land on top of each other on the map. */
    private static final int MIN_SEPARATION = 190;

    /** Each region links to its nearest few neighbours before connectivity is forced. */
    private static final int NEAREST_LINKS = 2;

    /**
     * Region count. Below about six the insurgency has nowhere to spread and the campaign is
     * trivial; much above twelve and the card strip needs scrolling past what a player will track,
     * while the per-day journal volume stops being readable.
     */
    public static final int MIN_REGIONS = 6;
    public static final int MAX_REGIONS = 12;

    private WorldGenerator() {
        // Static factory.
    }

    public static List<Region> generate(long seed, int regionCount) {
        int count = Math.max(MIN_REGIONS, Math.min(MAX_REGIONS, regionCount));
        Rng rng = new Rng(seed);

        int[][] points = scatterPoints(rng, count);
        List<List<Integer>> edges = buildConnectedGraph(points, count);
        Terrain[] terrains = assignTerrain(rng, points, count);
        String[] names = NameForge.regionNames(rng, count);

        // The capital is the most central region: distance from it is what makes the periphery
        // poorer and less stable, which is the shape a crisis needs.
        int capital = mostCentral(points, count);
        if (terrains[capital] != Terrain.COAST) {
            terrains[capital] = Terrain.URBAN;
        }

        List<Region> regions = new ArrayList<>(count);
        Map<Integer, String> idByIndex = new LinkedHashMap<>();
        for (int i = 0; i < count; i++) {
            idByIndex.put(i, "gen_" + i + "_" + names[i].toLowerCase());
        }

        for (int i = 0; i < count; i++) {
            List<String> adjacent = new ArrayList<>(edges.get(i).size());
            for (int neighbour : edges.get(i)) {
                adjacent.add(idByIndex.get(neighbour));
            }

            Terrain terrain = terrains[i];
            double distance = distanceTo(points, i, capital) / (double) MAP_SPAN;
            double population = population(rng, terrain, i == capital);

            String nameKey = names[i];
            if (i == capital) {
                nameKey = "region_desc_capital:" + names[i];
            } else if (population > 300.0) {
                nameKey = "region_desc_province:" + names[i];
            } else {
                nameKey = "region_desc_territory:" + names[i];
            }

            Region region = new Region(idByIndex.get(i), nameKey, adjacent, terrain,
                    points[i][0], points[i][1], population);
            // Supply originates at the capital. Without a hub the whole country would read as
            // unsupplied and every garrison would sit at a quarter strength from day one.
            region.setSupplyHub(i == capital);
            applyStartingMetrics(rng, region, terrain, distance, i == capital, count);
            regions.add(region);
        }
        return regions;
    }

    // ------------------------------------------------------------------
    // Geometry
    // ------------------------------------------------------------------

    /** Rejection sampling: keep drawing until a point is far enough from every accepted one. */
    private static int[][] scatterPoints(Rng rng, int count) {
        int[][] points = new int[count][2];
        int span = MAP_SPAN - 2 * MARGIN;
        int placed = 0;
        int separation = MIN_SEPARATION;
        int attempts = 0;

        while (placed < count) {
            int x = MARGIN + rng.nextInt(span);
            int y = MARGIN + rng.nextInt(span);
            boolean clear = true;
            for (int i = 0; i < placed; i++) {
                int dx = points[i][0] - x;
                int dy = points[i][1] - y;
                if (dx * dx + dy * dy < separation * separation) {
                    clear = false;
                    break;
                }
            }
            if (clear) {
                points[placed][0] = x;
                points[placed][1] = y;
                placed++;
                attempts = 0;
            } else if (++attempts > 200) {
                // Relax rather than loop forever: a high region count in a fixed span genuinely
                // cannot satisfy the original spacing, and a hang is worse than a tighter map.
                separation = Math.max(60, (int) (separation * 0.85));
                attempts = 0;
            }
        }
        return points;
    }

    /**
     * Nearest-neighbour links, made symmetric, then union-find until the graph is one component.
     *
     * <p>The second half is not optional. Linking each node to its two nearest neighbours reliably
     * produces two or three separate clusters, and an unreachable region breaks the whole
     * insurgency model.</p>
     */
    private static List<List<Integer>> buildConnectedGraph(int[][] points, int count) {
        List<List<Integer>> edges = new ArrayList<>(count);
        for (int i = 0; i < count; i++) {
            edges.add(new ArrayList<Integer>());
        }

        for (int i = 0; i < count; i++) {
            Integer[] order = byDistanceFrom(points, i, count);
            for (int k = 0; k < NEAREST_LINKS && k < order.length; k++) {
                link(edges, i, order[k]);
            }
        }

        int[] parent = new int[count];
        for (int i = 0; i < count; i++) {
            parent[i] = i;
        }
        for (int i = 0; i < count; i++) {
            for (int neighbour : edges.get(i)) {
                union(parent, i, neighbour);
            }
        }

        // Join components by their shortest connecting edge until only one remains.
        while (true) {
            int bestA = -1;
            int bestB = -1;
            long bestDistance = Long.MAX_VALUE;
            for (int a = 0; a < count; a++) {
                for (int b = a + 1; b < count; b++) {
                    if (find(parent, a) == find(parent, b)) {
                        continue;
                    }
                    long d = squaredDistance(points, a, b);
                    if (d < bestDistance) {
                        bestDistance = d;
                        bestA = a;
                        bestB = b;
                    }
                }
            }
            if (bestA < 0) {
                break;
            }
            link(edges, bestA, bestB);
            union(parent, bestA, bestB);
        }
        return edges;
    }

    private static void link(List<List<Integer>> edges, int a, int b) {
        if (a == b) {
            return;
        }
        // Both directions, always: the spread pass reads adjacency from both endpoints.
        if (!edges.get(a).contains(b)) {
            edges.get(a).add(b);
        }
        if (!edges.get(b).contains(a)) {
            edges.get(b).add(a);
        }
    }

    private static int find(int[] parent, int node) {
        while (parent[node] != node) {
            parent[node] = parent[parent[node]];
            node = parent[node];
        }
        return node;
    }

    private static void union(int[] parent, int a, int b) {
        int rootA = find(parent, a);
        int rootB = find(parent, b);
        if (rootA != rootB) {
            parent[rootB] = rootA;
        }
    }

    private static Integer[] byDistanceFrom(int[][] points, int from, int count) {
        List<Integer> others = new ArrayList<>(count - 1);
        for (int i = 0; i < count; i++) {
            if (i != from) {
                others.add(i);
            }
        }
        Integer[] array = others.toArray(new Integer[0]);
        // Insertion sort: n is at most 12, and this avoids a comparator capturing arrays.
        for (int i = 1; i < array.length; i++) {
            Integer current = array[i];
            long currentDistance = squaredDistance(points, from, current);
            int j = i - 1;
            while (j >= 0 && squaredDistance(points, from, array[j]) > currentDistance) {
                array[j + 1] = array[j];
                j--;
            }
            array[j + 1] = current;
        }
        return array;
    }

    private static long squaredDistance(int[][] points, int a, int b) {
        long dx = points[a][0] - points[b][0];
        long dy = points[a][1] - points[b][1];
        return dx * dx + dy * dy;
    }

    private static double distanceTo(int[][] points, int a, int b) {
        return Math.sqrt(squaredDistance(points, a, b));
    }

    private static int mostCentral(int[][] points, int count) {
        int best = 0;
        double bestTotal = Double.MAX_VALUE;
        for (int i = 0; i < count; i++) {
            double total = 0.0;
            for (int j = 0; j < count; j++) {
                total += distanceTo(points, i, j);
            }
            if (total < bestTotal) {
                bestTotal = total;
                best = i;
            }
        }
        return best;
    }

    // ------------------------------------------------------------------
    // Terrain and metrics
    // ------------------------------------------------------------------

    /**
     * Terrain from position rather than a flat roll, so the map reads as a place.
     *
     * <p>Edges of the map are coast; the interior tends rugged. Purely random terrain produces
     * confetti — a desert between two marshes — which makes the world feel arbitrary and gives the
     * player no spatial intuition to build on.</p>
     */
    private static Terrain[] assignTerrain(Rng rng, int[][] points, int count) {
        Terrain[] terrains = new Terrain[count];
        for (int i = 0; i < count; i++) {
            int x = points[i][0];
            int y = points[i][1];
            int edgeDistance = Math.min(Math.min(x, MAP_SPAN - x), Math.min(y, MAP_SPAN - y));

            if (edgeDistance < MARGIN + 40 && rng.nextInt(100) < 70) {
                terrains[i] = Terrain.COAST;
                continue;
            }
            // Interior: the further from the edge, the more rugged.
            double ruggedness = 1.0 - (edgeDistance / (double) (MAP_SPAN / 2));
            int roll = rng.nextInt(100);
            if (ruggedness > 0.6) {
                terrains[i] = roll < 45 ? Terrain.MOUNTAINS
                        : roll < 75 ? Terrain.HILLS : Terrain.FOREST;
            } else if (ruggedness > 0.3) {
                terrains[i] = roll < 35 ? Terrain.HILLS
                        : roll < 60 ? Terrain.FOREST
                        : roll < 80 ? Terrain.PLAINS : Terrain.MARSH;
            } else {
                terrains[i] = roll < 45 ? Terrain.PLAINS
                        : roll < 70 ? Terrain.FOREST : Terrain.DESERT;
            }
        }
        return terrains;
    }

    private static double population(Rng rng, Terrain terrain, boolean capital) {
        double base;
        switch (terrain) {
            case URBAN:
                base = 900.0;
                break;
            case COAST:
                base = 500.0;
                break;
            case PLAINS:
                base = 400.0;
                break;
            case HILLS:
            case FOREST:
                base = 250.0;
                break;
            case MOUNTAINS:
            case MARSH:
                base = 120.0;
                break;
            case DESERT:
            default:
                base = 150.0;
                break;
        }
        double jitter = 0.75 + rng.nextInt(50) / 100.0;
        return base * jitter * (capital ? 1.6 : 1.0);
    }

    /**
     * Starting metrics from geography.
     *
     * <p>The capital is stable and rich; the periphery is neither. That gradient is the whole
     * opening situation — a crisis the player inherits rather than a uniform board.</p>
     */
    private static void applyStartingMetrics(Rng rng, Region region, Terrain terrain,
                                             double distanceFromCapital, boolean capital, int totalRegions) {
        double remoteness = Math.min(1.0, distanceFromCapital * 1.6);

        double stability = capital ? 78.0 : 70.0 - remoteness * 30.0 + rng.nextInt(10);
        double infrastructure = capital ? 70.0 : 60.0 - remoteness * 35.0 + rng.nextInt(12);
        double corruption = capital ? 45.0 : 35.0 + remoteness * 25.0 + rng.nextInt(12);
        // A wide map has more far corners, and remoteness drives corruption, so a twelve-region
        // republic used to open with a periphery too rotten to govern before the first order.
        // Capping the starting value keeps the gradient without making size itself the enemy.
        if (totalRegions > 6) {
            corruption = Math.min(corruption, 50.0);
        }
        double support = capital ? 60.0 : 55.0 - remoteness * 20.0 + rng.nextInt(10);

        region.setStability(stability);
        region.setInfrastructure(infrastructure);
        region.setCorruption(corruption);
        region.setPopulationSupport(support);
        // 0.28, not 0.55. At the old rate a generated republic earned roughly twice what it
        // spent, so money was never a constraint: every order was affordable every day, the
        // treasury only grew, and the debt path could not be reached even deliberately. This puts
        // generated worlds on the same footing as the hand-authored scenario, which was already
        // tight (~700 income against ~555 expenses).
        //
        // Deliberately flat in the region count. A wide map already earns more simply by having
        // more ground, and scaling the rate on top of that made twelve regions richer than six
        // rather than merely bigger — the opposite of what the cut to 0.28 was for.
        region.setResourceOutput(region.getPopulation() * 0.28 * terrain.getIncomeFactor());
        region.setBudgetPerTick(60.0 + region.getPopulation() * 0.06);

        // Insurgency starts where the state is weakest: far, rugged, and poorly supported. The
        // capital is always clean, so the opening is a periphery problem.
        boolean seeded = !capital && remoteness > 0.45
                && terrain.getInsurgentDefenceBonus() >= 0.10;

        // Roughly the same absolute number of opening insurgencies whatever the map size. The
        // condition above is a per-region test, so a wide map seeded proportionally more enemies
        // against an advisor who still has one to three action points a day.
        if (seeded && totalRegions > 6) {
            double keepProbability = 6.0 / totalRegions;
            if (rng.nextInt(100) >= keepProbability * 100) {
                seeded = false;
            }
        }
        if (seeded) {
            double basePresence = totalRegions > 9 ? 15.0 : 25.0;
            double presence = basePresence + rng.nextInt(35);
            region.setInsurgentPresence(presence);
            region.setInsurgentCell(new com.ccs.crisisdoctrine.model.InsurgentCell(
                    20 + rng.nextInt(100), 20.0 + rng.nextInt(50)));
        }
    }

    /** Region counts offered at campaign setup. */
    public static List<Integer> offeredSizes() {
        return Arrays.asList(6, 9, 12);
    }
}
