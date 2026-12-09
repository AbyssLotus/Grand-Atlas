package com.seaweed.grandatlas.core.theme;

import java.util.List;

/**
 * Grand Atlas's own T2 realms as the core sees them, for the probes and self-check (the game reads
 * data/grandatlas/grandatlas/realm/). Keep in step with tools/gen_data.py. Floor plans follow the T2 review
 * (2026-12-07): bearings are compass degrees clockwise from north, distances and sizes shares of the radius.
 */
public final class TestRealms {
    private TestRealms() {}

    private static final double N = Double.NaN;

    private static RealmDef.Part part(String id, double angle, double dist, double size, double wander,
                                      double t, double w, double k, String places, String terrain) {
        return new RealmDef.Part(id, angle, dist, size, wander, 1, true, t, w, k, places, terrain);
    }

    /** The kingdom realm: a castle at the heart, the plateau south, a different land every way. */
    public static final RealmDef CROWN = new RealmDef("grandatlas:crownlands", true, 8000, 10000, 1, false,
            0.2, 0.05, 0.85, "", 1.3, List.of(
            part("castle", 0, 0.08, 0.09, 0, N, N, 0, "", "shape:crown_hill"),
            part("plateau", 180, 0.5, 0.27, 0, 0.15, 0.1, 0.5, "", "macro:great_plateau"),
            part("forest", 0, 0.5, 0.2, 0, 0.15, 0.5, 0.8, "", ""),
            part("volcano", 45, 0.68, 0.25, 1, 0.95, -0.85, 0.95, "", "landform:volcanic_wastes"),
            part("snow", 315, 0.68, 0.28, 1, -0.85, N, 0.95, "grandatlas:frostlands", "landform:megarange"),
            part("desert", 230, 0.66, 0.28, 1, 0.85, -0.75, 0.95, "grandatlas:sand_sea", "landform:dune_sea"),
            part("water", 90, 0.7, 0.2, 1, 0.25, 0.5, 0.7, "", "landform:misty_peaks"),
            part("valley", 100, 0.35, 0.1, 1, 0.2, 0.2, 0.5, "", "shape:hidden_valley"),
            part("peaks", 130, 0.45, 0.12, 1, N, N, 0, "", "shape:twin_peaks"),
            part("lake", 165, 0.85, 0.18, 1, 0.3, 0.3, 0.5, "", "shape:lake"),
            part("tropics", 135, 0.78, 0.22, 1, 0.8, 0.7, 0.9, "grandatlas:emerald_tropics", "")), "");

    /** The dark land: a mountain ring, one pass, a spire at the heart. */
    public static final RealmDef ASH = new RealmDef("grandatlas:ashen_reach", false, 3000, 6000, 1, true,
            0.9, -0.9, 0.95, "", 1.0, List.of(
            part("spire", 0, 0, 0.1, 0, N, N, 0, "", "shape:spire_knoll"),
            part("fire", 45, 0.45, 0.22, 1, N, N, 0, "", "landform:volcanic_wastes"),
            part("gate", 180, 0.92, 0.1, 0.3, N, N, 0, "", "shape:pass"),
            part("marsh", 180, 1.12, 0.15, 0.3, 0.1, 0.6, 0.7, "", "shape:marsh")), "shape:ring");

    /** The deep desert: dunes, a buried city, a salt pan, refuges cut into the cliffs. */
    public static final RealmDef GLASS = new RealmDef("grandatlas:glass_waste", false, 3000, 6000, 1, true,
            0.95, -0.95, 0.95, "grandatlas:sand_sea", 1.2, List.of(
            part("city", 0, 0.15, 0.17, 0, N, N, 0, "", ""),
            part("salt", 120, 0.55, 0.22, 1, N, N, 0, "", "landform:playa"),
            new RealmDef.Part("refuge", N, 0.6, 0.08, 1, 3, true, N, N, 0, "", "shape:mesa")), "landform:dune_sea");

    /** The fey wood: a stone circle on a mound, mushrooms all round, a glowing pool, barrows. */
    public static final RealmDef FEY = new RealmDef("grandatlas:fey_hollow", false, 3000, 4500, 0.6, true,
            0.25, 0.55, 0.8, "", 1.3, List.of(
            part("court", 0, 0, 0.12, 0, N, N, 0, "", "shape:mound"),
            part("pool", 120, 0.5, 0.14, 1, N, N, 0, "", "shape:lake"),
            part("barrows", 300, 0.5, 0.2, 1, N, N, 0, "", "shape:mounds")), "");

    public static RealmSpec spec() {
        return new RealmSpec(List.of(CROWN, ASH, GLASS, FEY), RealmSpec.DEFAULT_CELL, RealmSpec.DEFAULT_CHANCE, RealmSpec.DEFAULT_FLAGSHIP_SHARE);
    }

    /** The T1 themes with the realms. */
    public static ThemeSpec withThemes() {
        return TestThemes.spec().withRealms(spec());
    }
}
