package com.seaweed.grandatlas.core.theme;

import java.util.List;

/**
 * The themes a world uses (docs/THEMES.md) and how they are laid out: one may settle in each
 * {@code cell}-block square of the world, with {@code chance}, wherever one of them suits the climate there.
 * A plain value: equal specs lay out the same themes. {@link #NONE}: no themes, the world as it always was.
 */
public record ThemeSpec(List<ThemeDef> themes, double cell, double chance) {
    public static final ThemeSpec NONE = new ThemeSpec(List.of(), 5000, 0);
    public static final double DEFAULT_CELL = 5000;
    public static final double DEFAULT_CHANCE = 0.85;

    public ThemeSpec {
        themes = List.copyOf(themes);
        cell = Math.max(1024, cell);
        chance = Math.max(0, Math.min(1, chance));
    }

    public boolean isEmpty() {
        return themes.isEmpty() || chance <= 0;
    }
}
