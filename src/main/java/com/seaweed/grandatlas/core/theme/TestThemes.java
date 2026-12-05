package com.seaweed.grandatlas.core.theme;

import java.util.List;

/** Grand Atlas's own T1 themes as the core sees them, for the probes and self-check (the game reads data/grandatlas/grandatlas/theme/). Keep in step with tools/gen_data.py. */
public final class TestThemes {
    private TestThemes() {}

    public static final ThemeDef FROST = new ThemeDef("grandatlas:frostlands", 3000, 6000, 0.55, 0.9, -1, -0.1, -1, 1, -0.72, Double.NaN, 0.9, 1, 1.5);
    public static final ThemeDef SAND = new ThemeDef("grandatlas:sand_sea", 3000, 6000, 0.5, 0.85, 0.1, 1, -1, 0.15, 0.75, -0.6, 0.85, 1, 1.3);
    public static final ThemeDef TROPICS = new ThemeDef("grandatlas:emerald_tropics", 3000, 6000, 0.55, 0.9, 0.1, 1, -0.05, 1, 0.72, 0.62, 0.85, 1, 1.4);

    public static ThemeSpec spec() {
        return new ThemeSpec(List.of(FROST, SAND, TROPICS), ThemeSpec.DEFAULT_CELL, ThemeSpec.DEFAULT_CHANCE);
    }
}
