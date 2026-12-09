package com.seaweed.grandatlas.core.theme;

import java.util.List;

/**
 * The themes a world uses (docs/THEMES.md) and how they are laid out: one may settle in each
 * {@code cell}-block square of the world, with {@code chance}, wherever one of them suits the climate there.
 * Realms (T2) come with their own layout ({@link RealmSpec}). A plain value: equal specs lay out the same themes. {@link #NONE}: no themes, the world as it always was.
 */
public record ThemeSpec(List<ThemeDef> themes, double cell, double chance, RealmSpec realms) {
    public static final ThemeSpec NONE = new ThemeSpec(List.of(), 5000, 0);
    public static final double DEFAULT_CELL = 5000;
    public static final double DEFAULT_CHANCE = 0.85;

    public ThemeSpec(List<ThemeDef> themes, double cell, double chance) {
        this(themes, cell, chance, RealmSpec.NONE);
    }

    public ThemeSpec {
        themes = List.copyOf(themes);
        realms = realms == null ? RealmSpec.NONE : realms;
        cell = Math.max(1024, cell);
        chance = Math.max(0, Math.min(1, chance));
    }

    /** Neither themes nor realms: the world as it always was. */
    public boolean isEmpty() {
        return noThemes() && realms.isEmpty();
    }

    /** No T1 themes (there may still be realms). */
    public boolean noThemes() {
        return themes.isEmpty() || chance <= 0;
    }

    public ThemeSpec withRealms(RealmSpec r) {
        return new ThemeSpec(themes, cell, chance, r);
    }
}
