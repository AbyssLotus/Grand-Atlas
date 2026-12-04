package com.seaweed.grandatlas.world.region;

import com.mojang.brigadier.arguments.StringArgumentType;
import com.seaweed.grandatlas.GrandAtlas;
import com.seaweed.grandatlas.api.GrandAtlasRegions;
import com.seaweed.grandatlas.api.RegionInfo;
import com.seaweed.grandatlas.api.RegionSocket;
import com.seaweed.grandatlas.core.AtlasCore;
import com.seaweed.grandatlas.core.preview.RegionPng;
import com.seaweed.grandatlas.world.CoreHandle;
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
 * {@code /grandatlas region here | list | map | locate <type>} (REG-35, REG-36): the region chain where
 * you stand, a summary of the level's map, a top-down PNG of it in the world folder
 * ({@code grandatlas/regions_<dimension>.png}), and the nearest region of a type.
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

    private static boolean noRegions(CommandSourceStack source, ServerLevel level) {
        if (GrandAtlasRegions.hasRegions(level)) return false;
        say(source, "No regions in " + level.dimension().location() + " (regions come with a floor config's \"regions\" block).");
        return true;
    }

    private static int here(CommandSourceStack source) {
        ServerLevel level = source.getLevel();
        if (noRegions(source, level)) return 0;
        BlockPos p = BlockPos.containing(source.getPosition());
        List<RegionInfo> chain = GrandAtlasRegions.chainAt(level, p.getX(), p.getY(), p.getZ());
        if (chain.isEmpty()) {
            say(source, "Not in any region at " + p.getX() + " " + p.getZ() + ".");
            return 0;
        }
        say(source, "Regions at " + p.getX() + " " + p.getZ() + ", innermost first:");
        for (RegionInfo r : chain) {
            say(source, String.format("  #%d %s (depth %d, %.0f x %.0f, centre %.0f %.0f%s)", r.index(), r.type(), r.depth(), r.length(), r.width(),
                    r.centerX(), r.centerZ(), r.closestFit() ? ", closest fit" : ""));
            for (RegionSocket s : GrandAtlasRegions.socketsOf(level, r.index())) {
                say(source, String.format("     socket %s (%s) at %d %d %d", s.name(), s.on(), s.pos().getX(), s.pos().getY(), s.pos().getZ()));
            }
        }
        return chain.size();
    }

    private static int list(CommandSourceStack source) {
        ServerLevel level = source.getLevel();
        if (noRegions(source, level)) return 0;
        Map<String, Integer> counts = new TreeMap<>();
        for (RegionInfo r : GrandAtlasRegions.all(level)) counts.merge(r.type().toString(), 1, Integer::sum);
        say(source, GrandAtlasRegions.all(level).size() + " regions, " + GrandAtlasRegions.sockets(level).size() + " sockets in " + level.dimension().location() + ":");
        counts.forEach((type, n) -> say(source, "  " + n + " x " + type));
        for (String note : Regions.of(level).map().notes()) say(source, "  note: " + note);
        return counts.size();
    }

    private static int map(CommandSourceStack source) {
        ServerLevel level = source.getLevel();
        if (noRegions(source, level)) return 0;
        AtlasCore core = CoreHandle.coreOf(level);
        String dim = level.dimension().location().toString().replace(':', '_').replace('/', '_');
        File out = level.getServer().getWorldPath(LevelResource.ROOT).resolve("grandatlas").resolve("regions_" + dim + ".png").toFile();
        try {
            int scale = RegionPng.write(core, Regions.of(level).map(), out);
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
        if (noRegions(source, level)) return 0;
        ResourceLocation type = ResourceLocation.tryParse(typeText.trim());
        if (type == null) {
            say(source, "Not a region type id: " + typeText);
            return 0;
        }
        BlockPos from = BlockPos.containing(source.getPosition());
        return GrandAtlasRegions.nearest(level, type, from).map(r -> {
            say(source, String.format("Nearest %s: #%d at %.0f %.0f, %.0f blocks away.", type, r.index(), r.centerX(), r.centerZ(),
                    Math.hypot(r.centerX() - from.getX(), r.centerZ() - from.getZ())));
            return 1;
        }).orElseGet(() -> {
            say(source, "No " + type + " in " + level.dimension().location() + ".");
            return 0;
        });
    }
}
