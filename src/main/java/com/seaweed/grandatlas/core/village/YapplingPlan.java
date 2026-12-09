package com.seaweed.grandatlas.core.village;

import com.seaweed.grandatlas.core.AtlasCore;
import com.seaweed.grandatlas.core.BiomeKind;
import com.seaweed.grandatlas.core.ColumnSample;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Random;
import java.util.Set;
import java.util.SplittableRandom;
import java.util.WeakHashMap;
import java.util.concurrent.ConcurrentHashMap;

/**
 * A Yappling village: the user's walled town round the giant bell (structures-src, 2026-12-08).
 *
 * <p>The town is made of wards, each a walled rectangle on a lattice of wall units (a post and four wall
 * pieces). The bell ward holds the giant bell on its plaza with a ring road round it; one to three
 * smaller wards lean on its sides, so a town comes out L-, T- or cross-shaped. Wards share their walls,
 * with a gate in each shared wall; the outer wall has a main gate on the bell's door side and sometimes
 * a second. Roads run from every gate to the road network, bending on the way, and each side ward has a
 * street of its own. Houses stand along the roads, set back a block or three, their doors to the road;
 * the hospital, the smith and the tower go to different wards where there are enough.
 *
 * <p>The land inside the walls is levelled to one height (the natural ground's median, a block either
 * way of roughness kept) and blends into the country round over {@link #BLEND} blocks; the core does it
 * ({@link #level}), so everything is planned on the natural ground ({@link AtlasCore#sampleNatural}).
 *
 * <p>Only in jungles, savannas and deserts, mostly jungles: a site in a savanna or desert is kept one
 * time in three. The ground must suit a town (no river, lake, sea, cliff or meso site in it, no more
 * than {@link #RISE} blocks from flat), or there is no village there.
 *
 * <p>Everything is decided from the core and the world seed alone, so the structure, the levelled
 * ground, the trees that keep out and an offline check all find the same village. Where the game tries
 * one is vanilla's random spread over {@link #SPACING}-chunk cells (the structure set in
 * data/grandatlas/worldgen/structure_set/yappling_village.json must use the same numbers).
 */
public final class YapplingPlan {
    /** The structure set's grid (chunks), gap and salt. */
    public static final int SPACING = 26, SEPARATION = 10, SALT = 1208_2026;

    /** Directions, quarter turns clockwise from north: north (-z), east (+x), south (+z), west (-x). */
    public static final int NORTH = 0, EAST = 1, SOUTH = 2, WEST = 3;

    /** How far the levelled ground blends into the country round the walls. */
    public static final int BLEND = 24;

    /**
     * A building or wall piece: its template (data/grandatlas/structure/yappling/), its size unturned, the
     * template layer that takes the ground's top block (-1: none, the piece stands on the ground, as the
     * walls, posts, gate and tower do, which have no floor of their own), and which way its front faces unturned.
     */
    public enum Kind {
        GIANT_BELL("giant_bell", 42, 44, 92, 2, EAST),
        HOME("home", 9, 6, 10, 0, SOUTH),
        MAPPER("mapper", 9, 6, 10, 0, SOUTH),
        SHOP("shop", 12, 6, 10, 0, SOUTH),
        FARM("farm", 9, 6, 17, 0, SOUTH),
        HOSPITAL("hospital", 22, 8, 19, 1, SOUTH),
        SMITH("smith", 17, 18, 15, 5, EAST),
        TOWER("tower", 13, 35, 13, -1, SOUTH),
        WALL1("wall1", 5, 9, 4, -1, EAST),
        WALL2("wall2", 5, 9, 4, -1, EAST),
        WALL3("wall3", 5, 9, 4, -1, EAST),
        WALL4("wall4", 5, 9, 4, -1, EAST),
        CONJ1("conj1", 3, 9, 3, -1, EAST),
        CONJ2("conj2", 3, 9, 3, -1, EAST),
        GATE("gate", 5, 9, 12, -1, EAST);

        public final String template;
        public final int sizeX, sizeY, sizeZ, ground, front;

        Kind(String template, int sizeX, int sizeY, int sizeZ, int ground, int front) {
            this.template = template;
            this.sizeX = sizeX;
            this.sizeY = sizeY;
            this.sizeZ = sizeZ;
            this.ground = ground;
            this.front = front;
        }

        public boolean wall() {
            return ordinal() >= WALL1.ordinal();
        }

        public boolean post() {
            return this == CONJ1 || this == CONJ2;
        }
    }

    /**
     * One piece in the world: turned {@code rotation} quarter turns clockwise, its turned footprint from
     * (x0, z0) to (x1, z1) exclusive, its ground layer at {@code groundY}. For a wall post, {@code open}
     * has bit d set for each world direction d no wall or gate joins it from (its top is trimmed there).
     */
    public record Placement(Kind kind, int rotation, int x0, int z0, int x1, int z1, int groundY, int open) {
        /** The world y of the template's bottom layer. */
        public int baseY() {
            return groundY - kind.ground;
        }
    }

    /** A strip of road, (x0, z0) to (x1, z1) exclusive. */
    public record Road(int x0, int z0, int x1, int z1) {
        public boolean contains(int x, int z) {
            return x >= x0 && x < x1 && z >= z0 && z < z1;
        }
    }

    /**
     * A whole village: its centre, the box round all of it (exclusive), the land's level (the ground's top
     * block), the wards' outer boxes ({x0, z0, x1, z1}, walls included), its pieces (bell first) and roads.
     */
    public record Plan(int cx, int cz, int minX, int minZ, int maxX, int maxZ, int rotation, BiomeKind biome, int level,
                       List<int[]> wards, List<Placement> pieces, List<Road> roads) {
        /** Within {@code margin} blocks of the village's walled box. */
        public boolean near(int x, int z, int margin) {
            return x >= minX - margin && x < maxX + margin && z >= minZ - margin && z < maxZ + margin;
        }

        /** Within {@code margin} blocks of one of the wards (inside the walls, or near them). */
        public boolean inside(int x, int z, int margin) {
            for (int[] w : wards) {
                if (x >= w[0] - margin && x < w[2] + margin && z >= w[1] - margin && z < w[3] + margin) return true;
            }
            return false;
        }

        /** How far (x, z) is outside the wards; 0 within them. */
        public double distance(double x, double z) {
            double best = Double.MAX_VALUE;
            for (int[] w : wards) {
                double dx = Math.max(0, Math.max(w[0] - x, x - w[2])), dz = Math.max(0, Math.max(w[1] - z, z - w[3]));
                best = Math.min(best, Math.hypot(dx, dz));
                if (best == 0) return 0;
            }
            return best;
        }
    }

    // ---- the layout, in the bell's frame: the bell long along z, its door (and the main gate) to the east (+x)

    /** The bell's half extents. */
    private static final int BELL_HX = 21, BELL_HZ = 46;
    /** The ring road's width. */
    private static final int ROAD = 3;
    /** A wall unit: a post's three cells and four wall pieces of four. */
    private static final int UNIT = 19;
    /** Most the natural ground may vary over the wards (it is levelled). */
    private static final int RISE = 16;
    /** How far past its chunk a structure's pieces may reach (vanilla looks 8 chunks round), less a margin. */
    private static final int REACH = 8 * 16 - 6;

    private YapplingPlan() {}

    /** Why sites were turned down, for checks (counts per reason). */
    public static final Map<String, java.util.concurrent.atomic.LongAdder> REJECTED = new ConcurrentHashMap<>();

    private static Plan no(String why) {
        REJECTED.computeIfAbsent(why, k -> new java.util.concurrent.atomic.LongAdder()).increment();
        return null;
    }

    private static final Map<AtlasCore, Map<Long, Optional<Plan>>> CACHE = Collections.synchronizedMap(new WeakHashMap<>());

    /** The village the game would try at this chunk (it must be the cell's chosen chunk), or null. Cached per core. */
    public static Plan at(AtlasCore core, long seed, int chunkX, int chunkZ) {
        Map<Long, Optional<Plan>> m = CACHE.computeIfAbsent(core, k -> new ConcurrentHashMap<>());
        long key = (long) chunkX << 32 ^ (chunkZ & 0xFFFFFFFFL);
        Optional<Plan> p = m.get(key);
        if (p == null) {
            p = Optional.ofNullable(build(core, seed, chunkX, chunkZ));
            Optional<Plan> was = m.putIfAbsent(key, p);
            if (was != null) p = was;
        }
        return p.orElse(null);
    }

    /** The chunk vanilla's random spread picks in the cell holding chunk (chunkX, chunkZ) (linear spread). */
    public static int[] cellChunk(long seed, int chunkX, int chunkZ) {
        int i = Math.floorDiv(chunkX, SPACING), j = Math.floorDiv(chunkZ, SPACING);
        Random r = new Random((long) i * 341873128712L + (long) j * 132897987541L + seed + SALT);
        int k = SPACING - SEPARATION;
        int dx = r.nextInt(k), dz = r.nextInt(k);
        return new int[] {i * SPACING + dx, j * SPACING + dz};
    }

    /** A village whose box reaches within {@code margin} of (x, z), or null. */
    public static Plan near(AtlasCore core, long seed, int x, int z, int margin) {
        int reach = REACH + 16 + margin;
        int c0x = Math.floorDiv(x - reach, 16), c1x = Math.floorDiv(x + reach, 16);
        int c0z = Math.floorDiv(z - reach, 16), c1z = Math.floorDiv(z + reach, 16);
        for (int i = Math.floorDiv(c0x, SPACING); i <= Math.floorDiv(c1x, SPACING); i++) {
            for (int j = Math.floorDiv(c0z, SPACING); j <= Math.floorDiv(c1z, SPACING); j++) {
                int[] c = cellChunk(seed, i * SPACING, j * SPACING);
                if (c[0] < c0x || c[0] > c1x || c[1] < c0z || c[1] > c1z) continue;
                Plan p = at(core, seed, c[0], c[1]);
                if (p != null && p.near(x, z, margin)) return p;
            }
        }
        return null;
    }

    /**
     * The column with a village's levelling applied (the core calls this on every column it hands out):
     * inside the wards the land is the village's level, a block either way of the natural roughness kept;
     * over {@link #BLEND} blocks round them it eases back to the natural ground. Rivers and lakes in the
     * blend are left alone; inside, a stray pond the site check missed is filled.
     */
    public static ColumnSample level(AtlasCore core, long seed, ColumnSample c, double x, double z) {
        Plan p = near(core, seed, (int) Math.floor(x), (int) Math.floor(z), BLEND);
        if (p == null) return c;
        double d = p.distance(x, z);
        if (d >= BLEND) return c;
        if (d > 0 && !Double.isNaN(c.water()) && c.water() > c.height()) return c;
        double t = 1 - d / BLEND, k = d <= 0 ? 1 : t * t * (3 - 2 * t);
        double flat = p.level() + 0.5;
        double target = flat + Math.max(-1, Math.min(1, (c.height() - flat) * 0.2));
        double nh = c.height() + (target - c.height()) * k;
        double nu = k >= 1 ? nh : Math.max(nh, c.uncut() + (target - c.uncut()) * k);
        return c.levelled(nh, nu, c.roughness() * (1 - k), c.rock() * (1 - k), k > 0.2, d <= 0);
    }

    private static boolean jungle(BiomeKind b) {
        return b == BiomeKind.JUNGLE || b == BiomeKind.SPARSE_JUNGLE || b == BiomeKind.BAMBOO_JUNGLE;
    }

    private static boolean dry(BiomeKind b) {
        return b == BiomeKind.SAVANNA || b == BiomeKind.SAVANNA_PLATEAU || b == BiomeKind.WINDSWEPT_SAVANNA
                || b == BiomeKind.DESERT || b == BiomeKind.RED_DESERT;
    }

    /** The plan, or null where no village goes. */
    static Plan build(AtlasCore core, long seed, int chunkX, int chunkZ) {
        SplittableRandom rnd = new SplittableRandom(seed ^ ((long) chunkX * 0x9E3779B97F4A7C15L + chunkZ * 0xC2B2AE3D27D4EB4FL) ^ 0x7A99L);
        int cx = chunkX * 16 + 8, cz = chunkZ * 16 + 8;
        BiomeKind biome = core.sampleNatural(cx, cz).biome();
        if (!jungle(biome) && !(dry(biome) && rnd.nextInt(3) == 0)) return null; // (not counted: most of the world)
        Ground g = new Ground(core);
        // The middle tried, then places round it (the pieces must stay within reach of the chunk).
        int[][] tries = {{0, 0}, {1, 0}, {-1, 0}, {0, 1}, {0, -1}, {1, 1}, {-1, -1}, {1, -1}, {-1, 1}};
        for (int[] t : tries) {
            Plan p = layout(g, chunkX, chunkZ, cx + t[0] * NUDGE, cz + t[1] * NUDGE, biome, rnd.split());
            if (p != null) return p;
        }
        return null;
    }

    /** How far the middle may move from the chosen chunk to find better ground. */
    private static final int NUDGE = 16;

    /** The natural ground, sampled once per column while planning. */
    private static final class Ground {
        final AtlasCore core;
        final Map<Long, ColumnSample> seen = new HashMap<>();

        Ground(AtlasCore core) {
            this.core = core;
        }

        ColumnSample at(int x, int z) {
            return seen.computeIfAbsent((long) x << 32 ^ (z & 0xFFFFFFFFL), k -> core.sampleNatural(x, z));
        }
    }

    /** A rectangle of the lattice (posts at its corners), {i0, j0, i1, j1}, in units. */
    private record Ward(int i0, int j0, int i1, int j1, boolean bell) {
        boolean cell(int i, int j) {
            return i >= i0 && i < i1 && j >= j0 && j < j1;
        }
    }

    /** One of the lattice's wall edges: along x from post (i, j) to (i + 1, j), or along z from (i, j) to (i, j + 1). */
    private record Edge(boolean alongX, int i, int j) {}

    private static Plan layout(Ground g, int chunkX, int chunkZ, int cx, int cz, BiomeKind biome, SplittableRandom rnd) {
        int rot = rnd.nextInt(4);
        Frame f = new Frame(cx, cz, rot);
        int cxu = 5 + rnd.nextInt(2), czu = 7 + rnd.nextInt(2);
        Lattice lat = new Lattice(-(UNIT * cxu + 3) / 2, -(UNIT * czu + 3) / 2);
        int[] reach = {chunkX * 16 - REACH, chunkZ * 16 - REACH, chunkX * 16 + 16 + REACH, chunkZ * 16 + 16 + REACH};

        List<Ward> wards = new ArrayList<>();
        wards.add(new Ward(0, 0, cxu, czu, true));
        if (!fits(f, lat, wards.get(0), reach)) return no("out of reach");
        // The side wards: one to three, on different sides of the bell ward.
        int n = rnd.nextInt(20) < 7 ? 1 : rnd.nextInt(13) < 9 ? 2 : 3;
        List<Integer> sides = new ArrayList<>(List.of(NORTH, EAST, SOUTH, WEST));
        Collections.shuffle(sides, new Random(rnd.nextLong()));
        for (int s = 0; s < sides.size() && wards.size() <= n; s++) {
            int side = sides.get(s);
            int len = side == NORTH || side == SOUTH ? cxu : czu;
            int w = 2 + rnd.nextInt(len - 1), a = rnd.nextInt(len - w + 1);
            for (int d = 3; d >= 2; d--) {
                Ward ward = switch (side) {
                    case NORTH -> new Ward(a, -d, a + w, 0, false);
                    case SOUTH -> new Ward(a, czu, a + w, czu + d, false);
                    case WEST -> new Ward(-d, a, 0, a + w, false);
                    default -> new Ward(cxu, a, cxu + d, a + w, false);
                };
                if (fits(f, lat, ward, reach)) {
                    wards.add(ward);
                    break;
                }
            }
        }

        // The ground: every 8 blocks over the wards.
        List<Integer> ys = new ArrayList<>();
        int fit = 0;
        for (Ward w : wards) {
            for (int lz = lat.z(w.j0) - 4; lz <= lat.z(w.j1) + 6; lz += 8) {
                for (int lx = lat.x(w.i0) - 4; lx <= lat.x(w.i1) + 6; lx += 8) {
                    ColumnSample c = g.at(f.x(lx, lz), f.z(lx, lz));
                    if (c.isOcean()) return no("sea");
                    if (!Double.isNaN(c.water()) && c.water() > c.height()) return no("river or lake");
                    if (c.wall() != null) return no("plateau wall");
                    if (c.site() != null) return no("meso site");
                    if (c.macroZone() != null && (c.macroZone().name().equals("FACE") || c.macroZone().name().equals("CANYON"))) return no("cliff");
                    ys.add(c.surfaceY());
                    if (jungle(c.biome()) || dry(c.biome())) fit++;
                }
            }
        }
        if (fit * 10 < ys.size() * 7) return no("other biomes"); // mostly in its own country
        // No water close round the walls either: the levelled land would stand in a bank over it.
        for (Ward w : wards) {
            for (int lz = lat.z(w.j0) - 18; lz <= lat.z(w.j1) + 20; lz += 6) {
                for (int lx = lat.x(w.i0) - 18; lx <= lat.x(w.i1) + 20; lx += 6) {
                    if (lz > lat.z(w.j0) - 4 && lz < lat.z(w.j1) + 6 && lx > lat.x(w.i0) - 4 && lx < lat.x(w.i1) + 6) continue;
                    ColumnSample c = g.at(f.x(lx, lz), f.z(lx, lz));
                    if (c.isOcean() || !Double.isNaN(c.water()) && c.water() > c.height()) return no("water by the walls");
                }
            }
        }
        Collections.sort(ys);
        if (ys.get(ys.size() - 1) - ys.get(0) > RISE) return no("steep");
        int level = ys.get(ys.size() / 2);

        // The walls: every ward's edges, each once; an edge two wards share is a wall between them.
        Map<Edge, Integer> edges = new HashMap<>();
        for (Ward w : wards) {
            for (int i = w.i0; i < w.i1; i++) {
                edges.merge(new Edge(true, i, w.j0), 1, Integer::sum);
                edges.merge(new Edge(true, i, w.j1), 1, Integer::sum);
            }
            for (int j = w.j0; j < w.j1; j++) {
                edges.merge(new Edge(false, w.i0, j), 1, Integer::sum);
                edges.merge(new Edge(false, w.i1, j), 1, Integer::sum);
            }
        }
        List<Edge> edgeList = new ArrayList<>(edges.keySet());
        edgeList.sort((a, b) -> a.alongX != b.alongX ? Boolean.compare(a.alongX, b.alongX) : a.i != b.i ? Integer.compare(a.i, b.i) : Integer.compare(a.j, b.j));

        // The gates: the main one in the outer wall on the bell's door side, nearest the door; perhaps a
        // second elsewhere on the outer wall; one in each wall a side ward shares with the bell ward.
        Map<Edge, Integer> gates = new HashMap<>(); // edge -> the first of its four slots the gate takes (0 or 1)
        int doorZ = -BELL_HZ + 41;
        Edge main = null;
        for (Edge e : edgeList) {
            if (e.alongX || edges.get(e) != 1 || outward(wards, e) != EAST) continue;
            if (main == null || Math.abs(lat.z(e.j) + 11 - doorZ) < Math.abs(lat.z(main.j) + 11 - doorZ)) main = e;
        }
        gates.put(main, rnd.nextInt(2));
        if (rnd.nextInt(10) < 6) {
            List<Edge> outer = new ArrayList<>();
            for (Edge e : edgeList) {
                if (edges.get(e) == 1 && outward(wards, e) != EAST) outer.add(e);
            }
            if (!outer.isEmpty()) gates.put(outer.get(rnd.nextInt(outer.size())), rnd.nextInt(2));
        }
        Ward bellWard = wards.get(0);
        for (int k = 1; k < wards.size(); k++) {
            List<Edge> shared = new ArrayList<>();
            for (Edge e : edgeList) {
                if (edges.get(e) == 2 && touches(wards.get(k), e) && touches(bellWard, e)) shared.add(e);
            }
            if (!shared.isEmpty()) gates.put(shared.get(rnd.nextInt(shared.size())), rnd.nextInt(2));
        }

        // Roads: the ring round the bell, then from each gate into the town (the shared walls' first).
        List<int[]> roads = new ArrayList<>();
        int ox = BELL_HX + ROAD, oz = BELL_HZ + ROAD;
        roads.add(new int[] {-ox, -oz, ox, -BELL_HZ});
        roads.add(new int[] {-ox, BELL_HZ, ox, oz});
        roads.add(new int[] {-ox, -BELL_HZ, -BELL_HX, BELL_HZ});
        roads.add(new int[] {BELL_HX, -BELL_HZ, ox, BELL_HZ});
        int[] plaza = {-ox - 1, -oz - 1, ox + 1, oz + 1};
        Set<Ward> streets = new HashSet<>();
        List<Edge> gateOrder = new ArrayList<>(gates.keySet());
        gateOrder.sort((a, b) -> Integer.compare(edges.get(b), edges.get(a)) != 0 ? Integer.compare(edges.get(b), edges.get(a))
                : a.alongX != b.alongX ? Boolean.compare(a.alongX, b.alongX) : a.i != b.i ? Integer.compare(a.i, b.i) : Integer.compare(a.j, b.j));
        for (Edge e : gateOrder) {
            int width = e == main ? 4 : 3;
            int line = (e.alongX ? lat.z(e.j) : lat.x(e.i)) + 1; // the wall's middle cell across
            int c = (e.alongX ? lat.x(e.i) : lat.z(e.j)) + 3 + 4 * gates.get(e) + 6; // the opening's middle, along
            for (int sgn = -1; sgn <= 1; sgn += 2) {
                // the cell just past the gate on this side, and the ward there (null outside)
                int px = e.alongX ? c : line + sgn * 3, pz = e.alongX ? line + sgn * 3 : c;
                Ward w = wardAt(wards, lat, px, pz);
                int nx = e.alongX ? 0 : sgn, nz = e.alongX ? sgn : 0;
                if (w == null) {
                    roads.add(strip(px, pz, px + nx * 8, pz + nz * 8, width));
                } else if (!w.bell && streets.add(w)) {
                    // the side ward's own street: in from the gate, then across the ward
                    int depth = (e.alongX ? lat.z(w.j1) - lat.z(w.j0) : lat.x(w.i1) - lat.x(w.i0)) - 10;
                    int in = depth * (35 + rnd.nextInt(30)) / 100;
                    int qx = px + nx * in, qz = pz + nz * in;
                    roads.add(strip(px, pz, qx, qz, width));
                    int a0 = (e.alongX ? lat.x(w.i0) : lat.z(w.j0)) + 7, a1 = (e.alongX ? lat.x(w.i1) : lat.z(w.j1)) - 4;
                    roads.add(e.alongX ? strip(a0, qz, a1, qz, 3) : strip(qx, a0, qx, a1, 3));
                } else {
                    connect(roads, px, pz, nx, nz, width, rnd, e.alongX);
                }
            }
        }

        // The houses, along the roads: the hospital, the smith and the tower each in a ward of their own
        // where there are enough, then homes, shops, map makers and farms till nothing more fits.
        List<Placement> pieces = new ArrayList<>();
        List<int[]> taken = new ArrayList<>(); // local footprints, for the gaps between houses
        pieces.add(f.place(Kind.GIANT_BELL, 0, -BELL_HX, -BELL_HZ, level));
        List<Ward> order = new ArrayList<>(wards);
        Collections.shuffle(order, new Random(rnd.nextLong()));
        Kind[] special = {Kind.HOSPITAL, Kind.SMITH, Kind.TOWER};
        for (int s = 0; s < special.length; s++) {
            Ward w = order.get(s % order.size());
            if (!house(f, lat, wards, roads, plaza, pieces, taken, special[s], w, level, rnd)) house(f, lat, wards, roads, plaza, pieces, taken, special[s], null, level, rnd);
        }
        Kind[] homes = {Kind.HOME, Kind.HOME, Kind.HOME, Kind.MAPPER, Kind.MAPPER, Kind.SHOP, Kind.SHOP, Kind.FARM, Kind.FARM};
        for (int misses = 0, built = 0; misses < 12 && built < 60; ) {
            if (house(f, lat, wards, roads, plaza, pieces, taken, homes[rnd.nextInt(homes.length)], null, level, rnd)) built++;
            else misses++;
        }

        // The wall: posts at every lattice point a wall reaches, four pieces (or the gate and one) per edge.
        Kind[] walls = {Kind.WALL1, Kind.WALL2, Kind.WALL3, Kind.WALL4};
        Set<Long> posts = new HashSet<>();
        for (Edge e : edgeList) {
            posts.add(point(e.i, e.j));
            posts.add(e.alongX ? point(e.i + 1, e.j) : point(e.i, e.j + 1));
        }
        List<Long> postList = new ArrayList<>(posts);
        Collections.sort(postList);
        for (long pt : postList) {
            int i = (int) (pt >> 32), j = (int) pt;
            int open = 0;
            if (!edges.containsKey(new Edge(false, i, j - 1))) open |= 1 << ((NORTH + rot) & 3);
            if (!edges.containsKey(new Edge(true, i, j))) open |= 1 << ((EAST + rot) & 3);
            if (!edges.containsKey(new Edge(false, i, j))) open |= 1 << ((SOUTH + rot) & 3);
            if (!edges.containsKey(new Edge(true, i - 1, j))) open |= 1 << ((WEST + rot) & 3);
            Kind post = rnd.nextBoolean() ? Kind.CONJ1 : Kind.CONJ2;
            Placement p = f.place(post, 0, lat.x(i), lat.z(j), level);
            pieces.add(new Placement(p.kind(), p.rotation(), p.x0(), p.z0(), p.x1(), p.z1(), level, open));
        }
        for (Edge e : edgeList) {
            int line = (e.alongX ? lat.z(e.j) : lat.x(e.i)) + 1;
            int s = (e.alongX ? lat.x(e.i) : lat.z(e.j)) + 3;
            Integer gate = gates.get(e);
            for (int k = 0; k < 4; k++) {
                int along = s + k * 4;
                if (gate != null && k >= gate && k < gate + 3) {
                    if (k == gate) pieces.add(e.alongX ? f.place(Kind.GATE, rnd.nextBoolean() ? 1 : 3, along, line - 2, level)
                            : f.place(Kind.GATE, rnd.nextBoolean() ? 0 : 2, line - 2, along, level));
                    continue;
                }
                Kind kind = walls[rnd.nextInt(4)];
                pieces.add(e.alongX ? f.place(kind, rnd.nextBoolean() ? 1 : 3, along, line - 2, level)
                        : f.place(kind, rnd.nextBoolean() ? 0 : 2, line - 2, along, level));
            }
        }

        // In the world.
        List<int[]> wardBoxes = new ArrayList<>();
        int minX = Integer.MAX_VALUE, minZ = Integer.MAX_VALUE, maxX = Integer.MIN_VALUE, maxZ = Integer.MIN_VALUE;
        for (Ward w : wards) {
            int[] b = f.rect(lat.x(w.i0) - 1, lat.z(w.j0) - 1, lat.x(w.i1) + 4, lat.z(w.j1) + 4);
            wardBoxes.add(b);
            minX = Math.min(minX, b[0]);
            minZ = Math.min(minZ, b[1]);
            maxX = Math.max(maxX, b[2]);
            maxZ = Math.max(maxZ, b[3]);
        }
        List<Road> out = new ArrayList<>();
        for (int[] rl : roads) {
            int[] w = f.rect(rl[0], rl[1], rl[2], rl[3]);
            out.add(new Road(w[0], w[1], w[2], w[3]));
            minX = Math.min(minX, w[0]);
            minZ = Math.min(minZ, w[1]);
            maxX = Math.max(maxX, w[2]);
            maxZ = Math.max(maxZ, w[3]);
        }
        if (minX < reach[0] || minZ < reach[1] || maxX > reach[2] || maxZ > reach[3]) return no("out of reach");
        return new Plan(cx, cz, minX, minZ, maxX, maxZ, rot, biome, level, List.copyOf(wardBoxes), List.copyOf(pieces), List.copyOf(out));
    }

    /** The lattice's posts: post (i, j) takes local cells x(i)..x(i) + 2, z(j)..z(j) + 2. */
    private record Lattice(int x0, int z0) {
        int x(int i) {
            return x0 + UNIT * i;
        }

        int z(int j) {
            return z0 + UNIT * j;
        }
    }

    private static long point(int i, int j) {
        return (long) i << 32 | (j & 0xFFFFFFFFL);
    }

    /** Whether a ward's outer box (and the road out of its gates) stays within the structure's reach. */
    private static boolean fits(Frame f, Lattice lat, Ward w, int[] reach) {
        int[] b = f.rect(lat.x(w.i0) - 10, lat.z(w.j0) - 10, lat.x(w.i1) + 13, lat.z(w.j1) + 13);
        return b[0] >= reach[0] && b[1] >= reach[1] && b[2] <= reach[2] && b[3] <= reach[3];
    }

    /** Which way an outer wall edge faces out of the town. */
    private static int outward(List<Ward> wards, Edge e) {
        boolean a = false, b = false; // the cell before the edge (north or west of it) and after
        for (Ward w : wards) {
            if (e.alongX) {
                a |= w.cell(e.i, e.j - 1);
                b |= w.cell(e.i, e.j);
            } else {
                a |= w.cell(e.i - 1, e.j);
                b |= w.cell(e.i, e.j);
            }
        }
        if (e.alongX) return a && !b ? SOUTH : NORTH;
        return a && !b ? EAST : WEST;
    }

    private static boolean touches(Ward w, Edge e) {
        if (e.alongX) return (e.j == w.j0 || e.j == w.j1) && e.i >= w.i0 && e.i < w.i1;
        return (e.i == w.i0 || e.i == w.i1) && e.j >= w.j0 && e.j < w.j1;
    }

    /** The ward whose walls enclose local cell (x, z), or null. */
    private static Ward wardAt(List<Ward> wards, Lattice lat, int x, int z) {
        for (Ward w : wards) {
            if (x > lat.x(w.i0) + 1 && x < lat.x(w.i1) + 1 && z > lat.z(w.j0) + 1 && z < lat.z(w.j1) + 1) return w;
        }
        return null;
    }

    /** A straight strip of road {@code width} wide along the line from (ax, az) to (bx, bz) (one of them equal), ends included. */
    private static int[] strip(int ax, int az, int bx, int bz, int width) {
        int lo = -(width / 2), hi = lo + width;
        if (az == bz) return new int[] {Math.min(ax, bx), az + lo, Math.max(ax, bx) + 1, az + hi};
        return new int[] {ax + lo, Math.min(az, bz), ax + hi, Math.max(az, bz) + 1};
    }

    /**
     * A road from just inside a gate at (px, pz), heading in along (nx, nz), to the nearest road there is:
     * straight if it lies ahead, else in a dog-leg, bending at a random point on the way.
     */
    private static void connect(List<int[]> roads, int px, int pz, int nx, int nz, int width, SplittableRandom rnd, boolean alongX) {
        int bx = 0, bz = 0;
        long best = Long.MAX_VALUE;
        for (int[] r : roads) {
            int qx = Math.max(r[0], Math.min(r[2] - 1, px)), qz = Math.max(r[1], Math.min(r[3] - 1, pz));
            // only roads ahead of the gate, not back through the wall
            if ((qx - px) * nx + (qz - pz) * nz < 0) continue;
            long d = (long) Math.abs(qx - px) + Math.abs(qz - pz);
            if (d < best) {
                best = d;
                bx = qx;
                bz = qz;
            }
        }
        if (best == Long.MAX_VALUE || best == 0) return;
        int ahead = (bx - px) * nx + (bz - pz) * nz; // how far in along the gate's way
        int side = alongX ? bx - px : bz - pz; // how far across
        if (Math.abs(side) <= 1) {
            roads.add(strip(px, pz, px + nx * ahead, pz + nz * ahead, width));
            return;
        }
        int bend = ahead < 8 ? ahead : 4 + rnd.nextInt(Math.max(1, ahead - 7));
        int mx = px + nx * bend, mz = pz + nz * bend;
        roads.add(strip(px, pz, mx, mz, width));
        if (alongX) {
            roads.add(strip(mx, mz, mx + side, mz, width));
            if (ahead > bend) roads.add(strip(mx + side, mz, mx + side, bz, width));
        } else {
            roads.add(strip(mx, mz, mx, mz + side, width));
            if (ahead > bend) roads.add(strip(mx, mz + side, bx, mz + side, width));
        }
    }

    private static boolean overlaps(int[] a, int[] b, int gap) {
        return a[0] < b[2] + gap && b[0] < a[2] + gap && a[1] < b[3] + gap && b[1] < a[3] + gap;
    }

    /**
     * One house fronting a road, in ward {@code want} (any if null): up to 40 tries (400 for the big three), each a random road, side,
     * setback and place along it. Clear of the walls, the plaza, other roads and other houses.
     */
    private static boolean house(Frame f, Lattice lat, List<Ward> wards, List<int[]> roads, int[] plaza, List<Placement> pieces,
                                 List<int[]> taken, Kind k, Ward want, int level, SplittableRandom rnd) {
        int tries = k == Kind.HOSPITAL || k == Kind.SMITH || k == Kind.TOWER ? 400 : 40;
        for (int t = 0; t < tries; t++) {
            int[] r = roads.get(rnd.nextInt(roads.size()));
            boolean alongX = r[2] - r[0] >= r[3] - r[1];
            int len = alongX ? r[2] - r[0] : r[3] - r[1];
            if (len < 6) continue;
            boolean low = rnd.nextBoolean(); // the north (or west) side of the road
            int face = alongX ? (low ? SOUTH : NORTH) : (low ? EAST : WEST);
            int rot = Math.floorMod(face - k.front, 4);
            int w = alongX == (rot % 2 == 0) ? k.sizeX : k.sizeZ; // along the road
            int d = alongX == (rot % 2 == 0) ? k.sizeZ : k.sizeX; // back from it
            int back = 1 + rnd.nextInt(3);
            int along = (alongX ? r[0] : r[1]) - w / 3 + rnd.nextInt(Math.max(1, len - w / 3));
            int[] fp;
            if (alongX) fp = low ? new int[] {along, r[1] - back - d, along + w, r[1] - back} : new int[] {along, r[3] + back, along + w, r[3] + back + d};
            else fp = low ? new int[] {r[0] - back - d, along, r[0] - back, along + w} : new int[] {r[2] + back, along, r[2] + back + d, along + w};
            Ward in = null;
            for (Ward wd : wards) {
                if (fp[0] >= lat.x(wd.i0) + 5 && fp[2] <= lat.x(wd.i1) - 2 && fp[1] >= lat.z(wd.j0) + 5 && fp[3] <= lat.z(wd.j1) - 2) in = wd;
            }
            if (in == null || want != null && in != want) continue;
            if (overlaps(fp, plaza, 0)) continue;
            boolean clear = true;
            for (int[] o : roads) clear &= !overlaps(fp, o, o == r ? 0 : 1);
            for (int[] o : taken) clear &= !overlaps(fp, o, 2);
            if (!clear) continue;
            taken.add(fp);
            pieces.add(f.place(k, rot, fp[0], fp[1], level));
            return true;
        }
        return false;
    }

    /** The bell's frame turned {@code rot} quarter turns clockwise about the village's centre. */
    private record Frame(int cx, int cz, int rot) {
        /** World x of local cell (lx, lz). */
        int x(int lx, int lz) {
            return cx + switch (rot) { case 0 -> lx; case 1 -> -lz - 1; case 2 -> -lx - 1; default -> lz; };
        }

        int z(int lx, int lz) {
            return cz + switch (rot) { case 0 -> lz; case 1 -> lx; case 2 -> -lz - 1; default -> -lx - 1; };
        }

        /** A local box [lx0, lx1) x [lz0, lz1) in the world: {x0, z0, x1, z1}. */
        int[] rect(int lx0, int lz0, int lx1, int lz1) {
            int ax = x(lx0, lz0), az = z(lx0, lz0), bx = x(lx1 - 1, lz1 - 1), bz = z(lx1 - 1, lz1 - 1);
            return new int[] {Math.min(ax, bx), Math.min(az, bz), Math.max(ax, bx) + 1, Math.max(az, bz) + 1};
        }

        /** A piece whose turned footprint starts at local (lx0, lz0) (local turn {@code localRot}). */
        Placement place(Kind k, int localRot, int lx0, int lz0, int groundY) {
            boolean odd = localRot % 2 == 1;
            int w = odd ? k.sizeZ : k.sizeX, d = odd ? k.sizeX : k.sizeZ;
            int[] r = rect(lx0, lz0, lx0 + w, lz0 + d);
            return new Placement(k, (localRot + rot) % 4, r[0], r[1], r[2], r[3], groundY, 0);
        }
    }
}
