package com.seaweed.grandatlas.world;

import com.seaweed.grandatlas.GrandAtlas;
import com.seaweed.grandatlas.api.FloorTheme;
import com.seaweed.grandatlas.core.BiomeKind;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import javax.annotation.Nullable;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderSet;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.BiomeTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.level.biome.Biome;

/**
 * A floor's biome theme (docs/FLOOR_API.md): the biomes allowed, and for every other biome Grand Atlas
 * would place, the allowed one it becomes. That is the theme's {@code replace} choice if it gives one,
 * else the allowed biome nearest in climate (temperature and rainfall), with water kept to water,
 * shores to shores, land to land and caves to caves wherever the list allows.
 *
 * <p>Worked out once, when the dimension is built ({@link #bind}, from {@code world/Floors}), against
 * the server's biome registry, whose tags are bound by then; every lookup after that is a table read.
 * Before it is bound every biome passes as it is.
 */
final class FloorBiomes {
    /** Grand Atlas's own cave biomes, which {@code keep_underground} leaves alone. */
    private static final Set<BiomeKind> CAVES = EnumSet.of(BiomeKind.LUSH_CAVES, BiomeKind.DRIPSTONE_CAVES, BiomeKind.DEEP_DARK,
            BiomeKind.SULFUR_CAVES, BiomeKind.ROOT_CAVES, BiomeKind.ICE_CAVES, BiomeKind.SANDSTONE_CAVES, BiomeKind.FUNGAL_FOREST,
            BiomeKind.CRYSTAL_CAVES, BiomeKind.MAGMA_CHAMBERS, BiomeKind.ABYSSAL_SHORES, BiomeKind.GLOWWORM_GROTTO,
            BiomeKind.THE_HOLLOW, BiomeKind.TITANS_GRAVE, BiomeKind.AURORA_VAULT, BiomeKind.WORLDROOT_HALL, BiomeKind.HANGING_PEAKS);

    private final FloorTheme theme;
    private final EnumMap<BiomeKind, Holder<Biome>> raw;
    private volatile @Nullable Bound bound;

    private record Bound(Set<Holder<Biome>> allowed, Set<Holder<Biome>> caves, Map<Holder<Biome>, Holder<Biome>> replace,
                         EnumMap<BiomeKind, Holder<Biome>> byKind, Map<Holder<Biome>, Holder<Biome>> memo) {}

    FloorBiomes(FloorTheme theme, EnumMap<BiomeKind, Holder<Biome>> raw) {
        this.theme = theme;
        this.raw = raw;
    }

    /** Works the theme out against the server's biomes. */
    void bind(Registry<Biome> registry, Iterable<Holder<Biome>> modded) {
        Set<Holder<Biome>> allowed = new LinkedHashSet<>();
        for (String entry : theme.biomes()) {
            if (entry.startsWith("#")) {
                TagKey<Biome> tag = TagKey.create(Registries.BIOME, ResourceLocation.parse(entry.substring(1)));
                java.util.Optional<HolderSet.Named<Biome>> set = registry.getTag(tag);
                if (set.isEmpty()) GrandAtlas.LOG.warn("Grand Atlas floor theme: no biome tag {}", entry);
                set.ifPresent(s -> s.forEach(allowed::add));
            } else {
                java.util.Optional<Holder.Reference<Biome>> h = registry.getHolder(ResourceKey.create(Registries.BIOME, ResourceLocation.parse(entry)));
                if (h.isEmpty()) GrandAtlas.LOG.warn("Grand Atlas floor theme: no biome {}", entry);
                h.ifPresent(allowed::add);
            }
        }
        if (allowed.isEmpty()) {
            GrandAtlas.LOG.warn("Grand Atlas floor theme: none of its biomes exist ({}); every biome is allowed", theme.biomes());
            bound = null;
            return;
        }
        Map<Holder<Biome>, Holder<Biome>> replace = new java.util.HashMap<>();
        for (Map.Entry<String, String> e : theme.replace().entrySet()) {
            var from = registry.getHolder(ResourceKey.create(Registries.BIOME, ResourceLocation.parse(e.getKey())));
            var to = registry.getHolder(ResourceKey.create(Registries.BIOME, ResourceLocation.parse(e.getValue())));
            if (from.isPresent() && to.isPresent()) replace.put(from.get(), to.get());
            else GrandAtlas.LOG.warn("Grand Atlas floor theme: replace {} -> {} names a biome that doesn't exist", e.getKey(), e.getValue());
        }
        Set<Holder<Biome>> caves = new java.util.HashSet<>();
        for (BiomeKind k : CAVES) caves.add(raw.get(k));
        Bound b = new Bound(allowed, caves, replace, new EnumMap<>(BiomeKind.class), new ConcurrentHashMap<>());
        for (Map.Entry<BiomeKind, Holder<Biome>> e : raw.entrySet()) b.byKind.put(e.getKey(), map(b, e.getValue()));
        for (Holder<Biome> h : modded) map(b, h);
        bound = b;
        List<String> into = new ArrayList<>();
        for (Holder<Biome> h : new LinkedHashSet<>(b.byKind.values())) into.add(h.unwrapKey().map(k -> k.location().toString()).orElse("?"));
        GrandAtlas.LOG.info("Grand Atlas floor theme: {} biomes allowed; Grand Atlas's biomes map into {}", allowed.size(), into);
    }

    /** The biome a kind becomes. */
    Holder<Biome> byKind(BiomeKind kind) {
        Bound b = bound;
        return b == null ? raw.get(kind) : b.byKind.get(kind);
    }

    /** The biome a biome becomes (itself if allowed). */
    Holder<Biome> map(Holder<Biome> h) {
        Bound b = bound;
        return b == null ? h : map(b, h);
    }

    private Holder<Biome> map(Bound b, Holder<Biome> h) {
        if (b.allowed.contains(h)) return h;
        if (theme.keepUnderground() && b.caves.contains(h)) return h;
        Holder<Biome> done = b.memo.get(h);
        if (done != null) return done;
        Holder<Biome> to = b.replace.get(h);
        if (to == null) to = nearest(b, h);
        b.memo.put(h, to);
        return to;
    }

    private static Holder<Biome> nearest(Bound b, Holder<Biome> h) {
        int kind = category(b, h);
        Biome.ClimateSettings c = h.value().getModifiedClimateSettings();
        Holder<Biome> best = null;
        double bestScore = Double.MAX_VALUE;
        for (Holder<Biome> a : b.allowed) {
            Biome.ClimateSettings ac = a.value().getModifiedClimateSettings();
            double score = Math.abs(ac.temperature() - c.temperature()) + Math.abs(ac.downfall() - c.downfall())
                    + (category(b, a) == kind ? 0 : 10);
            if (score < bestScore) {
                bestScore = score;
                best = a;
            }
        }
        return best;
    }

    /** 0 land, 1 sea, 2 river, 3 shore, 4 cave. */
    private static int category(Bound b, Holder<Biome> h) {
        if (b.caves.contains(h)) return 4;
        if (h.is(BiomeTags.IS_OCEAN) || h.is(BiomeTags.IS_DEEP_OCEAN)) return 1;
        if (h.is(BiomeTags.IS_RIVER)) return 2;
        if (h.is(BiomeTags.IS_BEACH)) return 3;
        return 0;
    }
}
