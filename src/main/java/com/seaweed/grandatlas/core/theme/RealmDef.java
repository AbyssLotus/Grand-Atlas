package com.seaweed.grandatlas.core.theme;

import java.util.List;

/**
 * A storybook realm as the terrain core sees it (docs/THEMES.md, T2): a whole land with parts it always
 * has, laid out on a floor plan. Built by the game side from {@code data/<ns>/grandatlas/realm/<path>.json}.
 *
 * <p>Unlike a T1 theme a realm brings its own climate rather than settling where the world already leans
 * its way: what it needs is room, a stretch of land with every required part's spot on land. A realm is
 * placed whole or not at all.
 *
 * @param id            the realm's id ({@code ns:path})
 * @param flagship      a flagship realm (a share of all realms, {@link RealmSpec#flagshipShare})
 * @param minSize       smallest diameter, blocks
 * @param maxSize       largest
 * @param weight        how often it is picked among realms of its kind
 * @param rotate        whether the whole floor plan may turn (false keeps every part's compass place)
 * @param steerT        the temperature its open ground draws toward (NaN: leave it)
 * @param steerW        the humidity its open ground draws toward
 * @param strength      how far its open ground draws them at its heart
 * @param places        a T1 theme id whose small places its open ground gets, or "" for none
 * @param regionDensity small regions cover this many times the usual share of its land
 * @param parts         its parts, in floor-plan order (fixed ones are placed first whatever the order)
 * @param terrain       what shapes the realm's whole ground (a mountain ring round it), or "" for nothing
 */
public record RealmDef(String id, boolean flagship, double minSize, double maxSize, double weight, boolean rotate,
                       double steerT, double steerW, double strength, String places, double regionDensity, List<Part> parts,
                       String terrain) {

    public RealmDef {
        if (maxSize < minSize) maxSize = minSize;
        strength = Math.max(0, Math.min(1, strength));
        places = places == null ? "" : places;
        parts = List.copyOf(parts);
        terrain = terrain == null ? "" : terrain;
    }

    /**
     * One part of a realm's floor plan.
     *
     * @param id       the part's id within the realm
     * @param angle    compass bearing from the realm's centre, degrees clockwise from north; NaN: anywhere
     * @param dist     distance from the centre, as a share of the realm's radius
     * @param size     the part's radius, as a share of the realm's radius
     * @param wander   0: keeps its place; up to 1: may move about 25° round and 15% in or out
     * @param count    how many of it (several small refuges, say); copies always wander
     * @param required whether the realm needs it (a realm whose required part can't land is not placed)
     * @param steerT   the temperature it draws toward (NaN: leave it)
     * @param steerW   the humidity it draws toward
     * @param strength how far it draws them at its heart
     * @param places   a T1 theme id whose small places it gets (igloos in the snow), or ""
     * @param terrain  what shapes its ground (docs/THEMES.md), or "" for nothing
     * @param landmark the landmark sited on it (T2 phase 3), or null for none
     */
    public record Part(String id, double angle, double dist, double size, double wander, int count, boolean required,
                       double steerT, double steerW, double strength, String places, String terrain, Landmark landmark) {
        public Part {
            wander = Math.max(0, Math.min(1, wander));
            count = Math.max(1, count);
            strength = Math.max(0, Math.min(1, strength));
            places = places == null ? "" : places;
            terrain = terrain == null ? "" : terrain;
        }

        public Part(String id, double angle, double dist, double size, double wander, int count, boolean required,
                    double steerT, double steerW, double strength, String places, String terrain) {
            this(id, angle, dist, size, wander, count, required, steerT, steerW, strength, places, terrain, null);
        }

        public Part withLandmark(Landmark l) {
            return new Part(id, angle, dist, size, wander, count, required, steerT, steerW, strength, places, terrain, l);
        }

        public boolean fixed() {
            return wander <= 0 && count == 1 && !Double.isNaN(angle);
        }
    }

    /**
     * Where a part's landmark stands (docs/THEMES.md, T2 phase 3): the site is chosen from the ground, a pad
     * levelled for it, and (with {@code sight}) a view lane kept open to the realm's hub landmark.
     *
     * @param id     what will stand there (castle, temple, forge...), for the builds that come later
     * @param radius the pad's radius, blocks
     * @param siting how the spot is chosen: {@code heart} (the part's centre), {@code high} (its proudest high
     *               ground), {@code low} (calm, flat ground near its middle), {@code front} (flat ground on the
     *               side facing the hub)
     * @param sight  joins the realm's sightlines (a hub sees it and it sees the hub)
     * @param hub    the landmark the others look to (one per realm; with none, the one nearest the centre)
     */
    public record Landmark(String id, double radius, String siting, boolean sight, boolean hub) {
        public Landmark {
            radius = Math.max(4, Math.min(160, radius));
            siting = siting == null || siting.isEmpty() ? "high" : siting;
        }
    }

    /** The realm as a theme, for the small places on its open ground (region density, theme-weighted types). */
    public ThemeDef asTheme() {
        return new ThemeDef(id, minSize, maxSize, 1, 1, -1, 1, -1, 1, steerT, steerW, strength, weight, regionDensity);
    }
}
