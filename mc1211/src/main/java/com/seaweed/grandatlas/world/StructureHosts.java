package com.seaweed.grandatlas.world;

import com.seaweed.grandatlas.GrandAtlas;
import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderSet;
import net.minecraft.core.Registry;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.levelgen.structure.Structure;

/**
 * Other mods' structures in Grand Atlas's own biomes (2026-12-10). A structure names the biomes it
 * spawns in, and none of them name ours, so a Silverwood took 25 of the 313 overworld structures in
 * the World of Wonder pack where a vanilla forest takes 68, our caves took none of IDAS's underground
 * camps, and IDAS's Fisherman's Lodge (minecraft:river only) never spawned at all, our rivers being
 * grandatlas:river.
 *
 * <p>So each of our biomes "plays as" a vanilla one, for structures only: a structure that may
 * spawn in the stand-in may spawn in ours too. Only a structure's own biome list is widened; biome
 * tags are left alone, so other mods' trees, ores and mobs, which they add by tag, stay out of the
 * biomes we dress ourselves. The Aurora Vault, the Hollow and the Worldroot's hall play as lush
 * caves and the sky isles' gardens as meadow (the user, 2026-12-10), the guarded parts of the wonders
 * still kept clear of any piece ({@link com.seaweed.grandatlas.mixin.StructureMixin}). Titan's Grave,
 * the Hanging Peaks, the volcanoes, the Volcanic Wastes, crater lakes and the Spotted Lake play as
 * nothing and get no structures added.
 *
 * <p>Worked out once per server, before its levels are made (their structure state reads each
 * structure's biomes when it is built); {@link com.seaweed.grandatlas.mixin.StructureMixin} hands the
 * widened list out from {@code Structure.biomes()}. Our biomes appear only in Grand Atlas worlds, so
 * other worlds are untouched.
 */
public final class StructureHosts {
    private StructureHosts() {}

    /** Our biome -> the vanilla biomes it stands in for. */
    static final Map<String, List<String>> PLAYS_AS = Map.ofEntries(
            Map.entry("silverwood", List.of("forest")),
            Map.entry("cloud_forest", List.of("forest")),
            Map.entry("glimmer_vale", List.of("meadow", "flower_forest")),
            Map.entry("red_desert", List.of("desert", "badlands")),
            Map.entry("salt_flat", List.of("desert")),
            Map.entry("rainbow_mountains", List.of("badlands")),
            Map.entry("misty_peaks", List.of("stony_peaks")),
            Map.entry("tepui_summit", List.of("meadow")),
            Map.entry("salt_marsh", List.of("swamp")),
            Map.entry("pebble_beach", List.of("stony_shore")),
            Map.entry("river", List.of("river")),
            Map.entry("glimmer_river", List.of("river")),
            Map.entry("root_caves", List.of("lush_caves")),
            Map.entry("glowworm_grotto", List.of("lush_caves")),
            Map.entry("fungal_forest", List.of("lush_caves")),
            Map.entry("ice_caves", List.of("dripstone_caves")),
            Map.entry("sandstone_caves", List.of("dripstone_caves")),
            Map.entry("crystal_caves", List.of("dripstone_caves")),
            Map.entry("magma_chambers", List.of("dripstone_caves")),
            Map.entry("abyssal_shores", List.of("dripstone_caves")),
            // Wonders opened to structures (the user, 2026-12-10); their guarded parts stay clear (StructureMixin).
            Map.entry("aurora_vault", List.of("lush_caves")),
            Map.entry("the_hollow", List.of("lush_caves")),
            Map.entry("worldroot_hall", List.of("lush_caves")),
            Map.entry("sky_garden", List.of("meadow")));

    private static volatile Map<Structure, HolderSet<Biome>> widened = Map.of();

    /** The structure's biome list with our stand-ins added, or null where nothing is added. */
    public static HolderSet<Biome> widened(Structure s) {
        Map<Structure, HolderSet<Biome>> m = widened;
        return m.isEmpty() ? null : m.get(s);
    }

    /** Widens every structure's biome list for this server's registries. */
    public static void apply(RegistryAccess registries) {
        widened = Map.of(); // read the structures' own lists, not last server's
        Registry<Biome> biomes = registries.registryOrThrow(Registries.BIOME);
        Registry<Structure> structures = registries.registryOrThrow(Registries.STRUCTURE);
        // vanilla stand-in -> our biomes playing it
        Map<Holder<Biome>, List<Holder<Biome>>> standIns = new IdentityHashMap<>();
        PLAYS_AS.forEach((ours, vanilla) -> {
            Optional<Holder.Reference<Biome>> o = biomes.getHolder(ResourceKey.create(Registries.BIOME,
                    ResourceLocation.fromNamespaceAndPath(GrandAtlas.MOD_ID, ours)));
            if (o.isEmpty()) return;
            for (String v : vanilla) {
                biomes.getHolder(ResourceKey.create(Registries.BIOME, ResourceLocation.withDefaultNamespace(v)))
                        .ifPresent(h -> standIns.computeIfAbsent(h, k -> new ArrayList<>()).add(o.get()));
            }
        });
        Map<Structure, HolderSet<Biome>> out = new IdentityHashMap<>();
        for (Structure s : structures) {
            HolderSet<Biome> own = s.biomes();
            Set<Holder<Biome>> add = new LinkedHashSet<>();
            for (Map.Entry<Holder<Biome>, List<Holder<Biome>>> e : standIns.entrySet()) {
                if (!own.contains(e.getKey())) continue;
                for (Holder<Biome> ours : e.getValue()) if (!own.contains(ours)) add.add(ours);
            }
            if (add.isEmpty()) continue;
            List<Holder<Biome>> all = new ArrayList<>(own.size() + add.size());
            own.forEach(all::add);
            all.addAll(add);
            out.put(s, HolderSet.direct(all));
        }
        widened = out;
        GrandAtlas.LOG.info("Grand Atlas: {} structures may also spawn in our biomes", out.size());
    }
}
