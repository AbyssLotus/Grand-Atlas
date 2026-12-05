package com.seaweed.grandatlas.core.theme;

/**
 * A theme as the terrain core sees it (docs/THEMES.md): a large area, kilometres across, that the world
 * leans toward one character inside, such as the Frostlands or the Sand Sea. Built by the game side from
 * a datapack file ({@code data/<ns>/grandatlas/theme/<path>.json}).
 *
 * <p>Where: a theme only settles where the world's own climate already leans its way ({@code minT..maxT},
 * {@code minW..maxW} at its centre, before any theme), so it strengthens what is there instead of
 * dropping snow beside a desert. What it does: inside it the climate is drawn toward
 * ({@code steerT}, {@code steerW}) by up to {@code strength}, fading out toward its edge, so its biomes,
 * the landforms that follow climate (dune seas, rock deserts) and its sea all follow; and region types
 * weighted for it turn up more ({@code regionDensity} times the usual share of the land).
 *
 * @param id            the theme's id ({@code ns:path})
 * @param minSize       shortest length, blocks
 * @param maxSize       longest length, blocks
 * @param minAspect     narrowest width as a share of the length
 * @param maxAspect     widest
 * @param minT          lowest temperature at its centre (the world's own, -1..1)
 * @param maxT          highest
 * @param minW          lowest humidity at its centre
 * @param maxW          highest
 * @param steerT        the temperature it draws toward, NaN to leave temperature alone
 * @param steerW        the humidity it draws toward, NaN to leave humidity alone
 * @param strength      how far it draws them at its heart (0 none, 1 all the way)
 * @param weight        how often it is picked among the themes that fit a spot
 * @param regionDensity small regions cover this many times the usual share of its land
 */
public record ThemeDef(String id, double minSize, double maxSize, double minAspect, double maxAspect,
                       double minT, double maxT, double minW, double maxW,
                       double steerT, double steerW, double strength, double weight, double regionDensity) {

    public ThemeDef {
        if (maxSize < minSize) maxSize = minSize;
        if (maxAspect < minAspect) maxAspect = minAspect;
        strength = Math.max(0, Math.min(1, strength));
    }

    /** How well the world's own climate at a spot suits it: above 0 inside its band (more the deeper in), else 0. */
    public double fit(double t, double w) {
        double m = Math.min(Math.min(t - minT, maxT - t), Math.min(w - minW, maxW - w));
        return m <= 0 ? 0 : Math.min(1, m / 0.25) * weight;
    }
}
