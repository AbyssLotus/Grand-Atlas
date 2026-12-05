package com.seaweed.grandatlas.world.region;

import com.mojang.brigadier.arguments.StringArgumentType;
import com.seaweed.grandatlas.GrandAtlas;
import com.seaweed.grandatlas.api.GrandAtlasRegions;
import com.seaweed.grandatlas.api.RegionInfo;
import com.seaweed.grandatlas.api.RegionSocket;
import com.seaweed.grandatlas.core.preview.RegionPng;
import com.seaweed.grandatlas.core.region.RegionMap;
import com.seaweed.grandatlas.core.region.RegionWorld;
import java.io.File;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.storage.LevelResource;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.RegisterCommandsEvent;

/**
 * {@code /grandatlas region here | list | map | locate <type>} (docs/REGIONS.md): the region chain where you
 * stand, a summary of the regions round you (a floor's whole map), a top-down PNG in the world folder
 * ({@code grandatlas/regions_<dimension>.png}: a floor, or the 4x4 areas round you in an endless world),
 * and the nearest region of a type.
 */
final class RegionCommands {
    private RegionCommands() {}

    static void register() {
        NeoForge.EVENT_BUS.addListener(RegisterCommandsEvent.class, e -> e.getDispatcher().register(Commands.literal("grandatlas")
                .then(Commands.literal("region").requires(s -> s.hasPermission(2))
                        .then(Commands.literal("here").executes(ctx -> here(ctx.getSource())))
                        .then(Commands.literal("list").executes(ctx -> list(ctx.getSource())))
                        .then(Commands.literal("map").executes(ctx -> map(ctx.getSource())))
                        .then(Commands.literal("locate").then(Commands.argument("type", StringArgumentType.greedyString())
                                .executes(ctx -> locate(ctx.getSource(), StringArgumentType.getString(ctx, "type"))))))));
    }

    private static void say(CommandSourceStack source, String line) {
        source.sendSuccess(() -> Component.literal(line), false);
    }

    private static Regions.Built built(CommandSourceStack source, ServerLevel level) {
        Regions.Built b = Regions.of(level);
        if (b == null) say(source, "No regions in " + level.dimension().location() + " (they come with a \"regions\" block in its dimension file or floor config, and [regions] enabled).");
        return b;
    }

    private static int here(CommandSourceStack source) {
        ServerLevel level = source.getLevel();
        if (built(source, level) == null) return 0;
        BlockPos p = BlockPos.containing(source.getPosition());
        List<RegionInfo> chain = GrandAtlasRegions.chainAt(level, p.getX(), p.getY(), p.getZ());
        if (chain.isEmpty()) {
            say(source, "Not in any region at " + p.getX() + " " + p.getZ() + ".");
            return 0;
        }
        say(source, "Regions at " + p.getX() + " " + p.getZ() + ", innermost first:");
        for (RegionInfo r : chain) {
            say(source, String.format("  %s (id %d, depth %d, %.0f x %.0f, centre %.0f %.0f%s)", r.type(), r.id(), r.depth(), r.length(), r.width(),
                    r.centerX(), r.centerZ(), r.closestFit() ? ", closest fit" : ""));
            for (RegionSocket s : GrandAtlasRegions.socketsOf(level, r.id())) {
                say(source, String.format("     socket %s (%s) at %d %d %d", s.name(), s.on(), s.pos().getX(), s.pos().getY(), s.pos().getZ()));
            }
        }
        return chain.size();
    }

    private static int list(CommandSourceStack source) {
        ServerLevel level = source.getLevel();
        Regions.Built b = built(source, level);
        if (b == null) return 0;
        BlockPos p = BlockPos.containing(source.getPosition());
        List<RegionMap> maps = b.world().bounded() ? List.of(b.world().whole()) : b.world().maps(p.getX(), p.getZ(), RegionWorld.AREA);
        Map<String, Integer> counts = new TreeMap<>();
        int n = 0, sockets = 0;
        for (RegionMap m : maps) {
            n += m.regions().size();
            sockets += m.sockets().size();
            for (var r : m.regions()) counts.merge(r.def().id(), 1, Integer::sum);
        }
        say(source, n + " regions, " + sockets + " sockets " + (b.world().bounded() ? "on this floor:" : "in the " + maps.size() + " areas round you (" + RegionWorld.AREA + " blocks each):"));
        counts.forEach((type, k) -> say(source, "  " + k + " x " + type));
        for (RegionMap m : maps) for (String note : m.notes()) say(source, "  note" + (b.world().bounded() ? "" : " (area " + m.areaI() + " " + m.areaJ() + ")") + ": " + note);
        return counts.size();
    }

    private static int map(CommandSourceStack source) {
        ServerLevel level = source.getLevel();
        Regions.Built b = built(source, level);
        if (b == null) return 0;
        String dim = level.dimension().location().toString().replace(':', '_').replace('/', '_');
        File out = level.getServer().getWorldPath(LevelResource.ROOT).resolve("grandatlas").resolve("regions_" + dim + ".png").toFile();
        try {
            int scale;
            if (b.world().bounded()) {
                scale = RegionPng.write(b.core(), b.world().whole(), out);
            } else {
                BlockPos p = BlockPos.containing(source.getPosition());
                double r = 2 * RegionWorld.AREA;
                scale = RegionPng.writeArea(b.core(), b.world().maps(p.getX(), p.getZ(), r), p.getX(), p.getZ(), r, out);
            }
            say(source, "Region map written to " + out.getAbsolutePath() + " (" + scale + " blocks a pixel).");
            return 1;
        } catch (java.io.IOException ex) {
            GrandAtlas.LOG.error("Grand Atlas: could not write the region map", ex);
            say(source, "Could not write the region map: " + ex.getMessage());
            return 0;
        }
    }

    private static int locate(CommandSourceStack source, String typeText) {
        ServerLevel level = source.getLevel();
        if (built(source, level) == null) return 0;
        ResourceLocation type = ResourceLocation.tryParse(typeText.trim());
        if (type == null) {
            say(source, "Not a region type id: " + typeText);
            return 0;
        }
        BlockPos from = BlockPos.containing(source.getPosition());
        return GrandAtlasRegions.nearest(level, type, from).map(r -> {
            say(source, String.format("Nearest %s: id %d at %.0f %.0f, %.0f blocks away.", type, r.id(), r.centerX(), r.centerZ(),
                    Math.hypot(r.centerX() - from.getX(), r.centerZ() - from.getZ())));
            return 1;
        }).orElseGet(() -> {
            say(source, "No " + type + " within " + GrandAtlasRegions.NEAREST_RADIUS + " blocks.");
            return 0;
        });
    }
}
