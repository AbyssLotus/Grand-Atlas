package com.seaweed.grandatlas.world;

import com.mojang.serialization.MapCodec;
import com.seaweed.grandatlas.GrandAtlas;
import com.seaweed.grandatlas.GrandAtlasConfig;
import net.neoforged.neoforge.common.conditions.ICondition;
import net.neoforged.neoforge.registries.DeferredRegister;
import net.neoforged.neoforge.registries.NeoForgeRegistries;

/**
 * {@code grandatlas:overworld_enabled}: the condition on Grand Atlas's own
 * {@code data/minecraft/dimension/overworld.json}, true unless {@code overworld.enabled} is off in
 * config/grandatlas-common.toml. Turned off, Grand Atlas ships no overworld at all, so a mod or
 * datapack that brings its own (Floorbound's Floor 1) is the only one there is, whatever the load
 * order (docs/FLOOR_API.md).
 */
public final class OverworldCondition implements ICondition {
    public static final OverworldCondition INSTANCE = new OverworldCondition();
    public static final MapCodec<OverworldCondition> CODEC = MapCodec.unit(INSTANCE);

    public static final DeferredRegister<MapCodec<? extends ICondition>> CONDITIONS =
            DeferredRegister.create(NeoForgeRegistries.Keys.CONDITION_CODECS, GrandAtlas.MOD_ID);

    static {
        CONDITIONS.register("overworld_enabled", () -> CODEC);
    }

    private OverworldCondition() {}

    @Override
    public boolean test(IContext context) {
        boolean on = GrandAtlasConfig.overworldEnabled();
        if (!on) GrandAtlas.LOG.info("Grand Atlas: overworld.enabled is off; leaving the overworld to another mod or datapack");
        return on;
    }

    @Override
    public MapCodec<? extends ICondition> codec() {
        return CODEC;
    }

    @Override
    public String toString() {
        return "grandatlas:overworld_enabled";
    }
}
