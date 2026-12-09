package com.seaweed.grandatlas.world.village;

import com.mojang.serialization.MapCodec;
import com.seaweed.grandatlas.GrandAtlas;
import com.seaweed.grandatlas.core.AtlasCore;
import com.seaweed.grandatlas.core.village.YapplingPlan;
import com.seaweed.grandatlas.world.CoreHandle;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.levelgen.structure.StructureType;
import net.minecraft.world.level.levelgen.structure.pieces.StructurePieceType;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructurePlaceSettings;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureProcessor;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureProcessorType;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

/**
 * The Yappling villages (core/village/YapplingPlan): the user's walled town round the giant bell, in
 * jungles, savannas and deserts. A real structure ({@code grandatlas:yappling_village}), so
 * {@code /locate structure grandatlas:yappling_village} finds one; trees, giant mushrooms, the pack
 * trees and rocks and the country detail keep out of its walls ({@link #keepsClear}).
 */
public final class YapplingVillages {
    private YapplingVillages() {}

    public static final DeferredRegister<StructureType<?>> STRUCTURE_TYPES = DeferredRegister.create(Registries.STRUCTURE_TYPE, GrandAtlas.MOD_ID);
    public static final DeferredRegister<StructurePieceType> PIECE_TYPES = DeferredRegister.create(Registries.STRUCTURE_PIECE, GrandAtlas.MOD_ID);
    public static final DeferredRegister<StructureProcessorType<?>> PROCESSOR_TYPES = DeferredRegister.create(Registries.STRUCTURE_PROCESSOR, GrandAtlas.MOD_ID);

    public static final DeferredHolder<StructureType<?>, StructureType<YapplingVillage>> VILLAGE =
            STRUCTURE_TYPES.register("yappling_village", () -> () -> YapplingVillage.CODEC);
    public static final DeferredHolder<StructurePieceType, StructurePieceType> PIECE =
            PIECE_TYPES.register("yappling_piece", () -> YapplingPiece::new);
    public static final DeferredHolder<StructurePieceType, StructurePieceType> ROAD =
            PIECE_TYPES.register("yappling_road", () -> YapplingRoad::new);
    public static final DeferredHolder<StructureProcessorType<?>, StructureProcessorType<AttachEntities>> ATTACH =
            PROCESSOR_TYPES.register("attach_entities", () -> () -> AttachEntities.CODEC);

    public static final DeferredHolder<StructureProcessorType<?>, StructureProcessorType<Loot>> LOOT =
            PROCESSOR_TYPES.register("yappling_loot", () -> () -> Loot.CODEC);

    public static void register(IEventBus modBus) {
        STRUCTURE_TYPES.register(modBus);
        PIECE_TYPES.register(modBus);
        PROCESSOR_TYPES.register(modBus);
    }

    /** Within {@code margin} blocks of a Yappling village's walls: nothing grows or is strewn there. */
    public static boolean keepsClear(WorldGenLevel level, int x, int z, int margin) {
        AtlasCore core = CoreHandle.coreOf(level.getLevel());
        if (core == null || !core.villagesOn()) return false;
        YapplingPlan.Plan p = YapplingPlan.near(core, core.villageSeed(), x, z, margin);
        return p != null && p.inside(x, z, margin);
    }

    /**
     * Sets the block a block-attached entity (a cushion, an item frame) hangs on to where it is placed. 1.21.1
     * reads it from TileX/Y/Z, which a template can't know in advance (26.x's files kept it as block_pos,
     * and the converter left it out), and logs an error for every such entity without it.
     */
    public static final class AttachEntities extends StructureProcessor {
        public static final AttachEntities INSTANCE = new AttachEntities();
        public static final MapCodec<AttachEntities> CODEC = MapCodec.unit(INSTANCE);

        @Override
        public StructureTemplate.StructureEntityInfo processEntity(LevelReader world, BlockPos seedPos, StructureTemplate.StructureEntityInfo raw,
                                                                    StructureTemplate.StructureEntityInfo info, StructurePlaceSettings settings, StructureTemplate template) {
            CompoundTag nbt = info.nbt.copy();
            nbt.putInt("TileX", info.blockPos.getX());
            nbt.putInt("TileY", info.blockPos.getY());
            nbt.putInt("TileZ", info.blockPos.getZ());
            return new StructureTemplate.StructureEntityInfo(info.pos, info.blockPos, nbt);
        }

        @Override
        protected StructureProcessorType<?> getType() {
            return ATTACH.get();
        }
    }

    /**
     * Fresh loot for a build's containers (the user, 2026-12-09: the builds' own items were placed as built).
     * Chests and barrels that held items roll {@code grandatlas:chests/yappling/<build>_<chest|barrel>} when
     * first opened, seeded by where they stand; shelves (which can't hold a loot table) are filled from
     * {@code <build>_shelf} as they are placed, up to three items. Empty shelves and other containers (the
     * hospital's brewing stands) stay as built, and so do containers that already name a table.
     */
    public static final class Loot extends StructureProcessor {
        public static final MapCodec<Loot> CODEC = com.mojang.serialization.Codec.STRING.fieldOf("template").xmap(Loot::new, l -> l.template);

        private final String template;

        public Loot(String template) {
            this.template = template;
        }

        @Override
        public StructureTemplate.StructureBlockInfo processBlock(LevelReader level, BlockPos offset, BlockPos pivot, StructureTemplate.StructureBlockInfo raw,
                                                                 StructureTemplate.StructureBlockInfo info, StructurePlaceSettings settings) {
            CompoundTag nbt = info.nbt();
            if (nbt == null || !nbt.contains("Items", 9)) return info;
            String block = net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(info.state().getBlock()).getPath();
            String kind = block.equals("chest") || block.equals("barrel") ? block : block.endsWith("_shelf") ? "shelf" : null;
            if (kind == null) return info;
            long seed = info.pos().asLong() * 0x9E3779B97F4A7C15L;
            if (level instanceof net.minecraft.world.level.ServerLevelAccessor sla) seed ^= sla.getLevel().getSeed();
            net.minecraft.resources.ResourceLocation table = net.minecraft.resources.ResourceLocation.fromNamespaceAndPath(GrandAtlas.MOD_ID, "chests/yappling/" + template + "_" + kind);
            CompoundTag out = nbt.copy();
            if (!kind.equals("shelf")) {
                out.remove("Items");
                out.putString("LootTable", table.toString());
                out.putLong("LootTableSeed", seed);
                return new StructureTemplate.StructureBlockInfo(info.pos(), info.state(), out);
            }
            if (nbt.getList("Items", 10).isEmpty() || !(level instanceof net.minecraft.world.level.ServerLevelAccessor sla)) return info;
            net.minecraft.server.level.ServerLevel server = sla.getLevel();
            net.minecraft.world.level.storage.loot.LootTable loot = server.getServer().reloadableRegistries()
                    .getLootTable(net.minecraft.resources.ResourceKey.create(Registries.LOOT_TABLE, table));
            net.minecraft.world.level.storage.loot.LootParams params = new net.minecraft.world.level.storage.loot.LootParams.Builder(server)
                    .withParameter(net.minecraft.world.level.storage.loot.parameters.LootContextParams.ORIGIN, net.minecraft.world.phys.Vec3.atCenterOf(info.pos()))
                    .create(net.minecraft.world.level.storage.loot.parameters.LootContextParamSets.CHEST);
            java.util.List<net.minecraft.world.item.ItemStack> items = loot.getRandomItems(params, seed);
            java.util.List<Integer> slots = new java.util.ArrayList<>(java.util.List.of(0, 1, 2));
            java.util.Collections.shuffle(slots, new java.util.Random(seed));
            net.minecraft.nbt.ListTag list = new net.minecraft.nbt.ListTag();
            for (int i = 0; i < Math.min(3, items.size()); i++) {
                if (items.get(i).isEmpty()) continue;
                CompoundTag it = (CompoundTag) items.get(i).save(server.registryAccess());
                it.putByte("Slot", (byte) (int) slots.get(i));
                list.add(it);
            }
            out.put("Items", list);
            return new StructureTemplate.StructureBlockInfo(info.pos(), info.state(), out);
        }

        @Override
        protected StructureProcessorType<?> getType() {
            return LOOT.get();
        }
    }
}
