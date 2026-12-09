package com.seaweed.grandatlas.core.theme;

import java.util.List;

/**
 * The realms a world uses (docs/THEMES.md, T2) and how they are laid out: one may settle in each
 * {@code cell}-block square, with {@code chance}; {@code flagshipShare} of them are flagships when the
 * world has any. A plain value: equal specs lay out the same realms. {@link #NONE}: no realms.
 */
public record RealmSpec(List<RealmDef> realms, double cell, double chance, double flagshipShare) {
    public static final double DEFAULT_CELL = 16000;
    public static final double DEFAULT_CHANCE = 0.85;
    public static final double DEFAULT_FLAGSHIP_SHARE = 0.22;
    public static final RealmSpec NONE = new RealmSpec(List.of(), DEFAULT_CELL, 0, DEFAULT_FLAGSHIP_SHARE);

    public RealmSpec {
        realms = List.copyOf(realms);
        // A square must hold a flagship's whole width between its neighbours' (RealmField places centres in its middle).
        double widest = realms.stream().mapToDouble(RealmDef::maxSize).max().orElse(0);
        cell = Math.max(Math.max(4096, cell), widest * 1.7);
        chance = Math.max(0, Math.min(1, chance));
        flagshipShare = Math.max(0, Math.min(1, flagshipShare));
    }

    public boolean isEmpty() {
        return realms.isEmpty() || chance <= 0;
    }
}
