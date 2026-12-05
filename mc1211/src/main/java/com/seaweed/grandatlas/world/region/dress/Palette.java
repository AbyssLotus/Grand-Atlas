package com.seaweed.grandatlas.world.region.dress;

import net.minecraft.core.Holder;
import net.minecraft.tags.BiomeTags;
import net.minecraft.world.level.biome.Biome;

/**
 * The local materials a region is dressed with, chosen once from the biome at its centre (approved
 * variants: spruce in taiga, acacia and hide shelters in savanna, a snow-dusted camp in the cold).
 * Palette words in piece data: {@code $log}, {@code $wood}, {@code $stripped_log}, {@code $planks},
 * {@code $slab}, {@code $fence}, {@code $leaves}, {@code $sapling}, {@code $canvas}; and the desert's stone,
 * red in badlands: {@code $sandstone}, {@code $cut_sandstone}, {@code $chiseled_sandstone},
 * {@code $sandstone_stairs}, {@code $sandstone_slab}, {@code $sandstone_wall}, {@code $sand}.
 */
public record Palette(String wood, String canvas, boolean cold, boolean dry, boolean red) {

    public static Palette of(Holder<Biome> biome) {
        String id = biome.unwrapKey().map(k -> k.location().getPath()).orElse("");
        String wood = "oak";
        if (biome.is(BiomeTags.IS_TAIGA) || id.contains("taiga") || id.contains("snowy") || id.contains("grove")) wood = "spruce";
        if (biome.is(BiomeTags.IS_SAVANNA) || id.contains("savanna")) wood = "acacia";
        if (biome.is(BiomeTags.IS_JUNGLE) || id.contains("jungle")) wood = "jungle";
        if (id.contains("birch")) wood = "birch";
        if (id.contains("dark_forest")) wood = "dark_oak";
        if (id.contains("cherry")) wood = "cherry";
        if (id.contains("mangrove")) wood = "mangrove";
        boolean cold = biome.value().getBaseTemperature() < 0.15f;
        boolean dry = biome.is(BiomeTags.IS_SAVANNA) || biome.is(BiomeTags.IS_BADLANDS) || id.contains("desert");
        String canvas = dry ? "minecraft:brown_wool" : "minecraft:white_wool";
        boolean red = biome.is(BiomeTags.IS_BADLANDS) || id.contains("badlands") || id.contains("red_desert");
        return new Palette(wood, canvas, cold, dry, red);
    }

    /** Swaps a palette word for its block id; anything else as it is. */
    public String resolve(String text) {
        if (!text.startsWith("$")) return text;
        int bracket = text.indexOf('[');
        String word = bracket < 0 ? text : text.substring(0, bracket), props = bracket < 0 ? "" : text.substring(bracket);
        String id = switch (word) {
            case "$log" -> "minecraft:" + wood + "_log";
            case "$wood" -> "minecraft:" + wood + "_wood";
            case "$stripped_log" -> "minecraft:stripped_" + wood + "_log";
            case "$planks" -> "minecraft:" + wood + "_planks";
            case "$slab" -> "minecraft:" + wood + "_slab";
            case "$fence" -> "minecraft:" + wood + "_fence";
            case "$leaves" -> "minecraft:" + wood + "_leaves";
            case "$sapling" -> wood.equals("mangrove") ? "minecraft:mangrove_propagule" : "minecraft:" + wood + "_sapling";
            case "$canvas" -> canvas;
            case "$sandstone" -> red ? "minecraft:red_sandstone" : "minecraft:sandstone";
            case "$cut_sandstone" -> red ? "minecraft:cut_red_sandstone" : "minecraft:cut_sandstone";
            case "$chiseled_sandstone" -> red ? "minecraft:chiseled_red_sandstone" : "minecraft:chiseled_sandstone";
            case "$sandstone_stairs" -> red ? "minecraft:red_sandstone_stairs" : "minecraft:sandstone_stairs";
            case "$sandstone_slab" -> red ? "minecraft:red_sandstone_slab" : "minecraft:sandstone_slab";
            case "$sandstone_wall" -> red ? "minecraft:red_sandstone_wall" : "minecraft:sandstone_wall";
            case "$sand" -> red ? "minecraft:red_sand" : "minecraft:sand";
            default -> "minecraft:air";
        };
        return id + props;
    }
}
