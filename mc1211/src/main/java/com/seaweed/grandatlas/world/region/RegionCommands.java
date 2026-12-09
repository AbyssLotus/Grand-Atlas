package com.seaweed.grandatlas.world.region;

import com.mojang.brigadier.arguments.StringArgumentType;
import com.seaweed.grandatlas.GrandAtlas;
import com.seaweed.grandatlas.api.GrandAtlasRegions;
import com.seaweed.grandatlas.api.RegionInfo;
import com.seaweed.grandatlas.api.RegionSocket;
import com.seaweed.grandatlas.core.preview.RegionPng;
import com.seaweed.grandatlas.core.region.RegionMap;
import com.seaweed.grandatlas.core.region.RegionWorld;
import com.seaweed.grandatlas.core.theme.ThemeField;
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
 * and the nearest region of a type; {@code /grandatlas theme here | list | locate <theme>} and
 * {@code /grandatlas realm here | list | locate <realm>} (docs/THEMES.md).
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
                                .suggests((ctx, b) -> net.minecraft.commands.SharedSuggestionProvider.suggestResource(
                                        ctx.getSource().registryAccess().registryOrThrow(RegionType.REGISTRY).keySet(), b))
                                .executes(ctx -> locate(ctx.getSource(), StringArgumentType.getString(ctx, "type"))))))
                .then(Commands.literal("theme").requires(s -> s.hasPermission(2))
                        .then(Commands.literal("here").executes(ctx -> themeHere(ctx.getSource())))
                        .then(Commands.literal("list").executes(ctx -> themeList(ctx.getSource())))
                        .then(Commands.literal("locate").then(Commands.argument("theme", StringArgumentType.greedyString())
                                .suggests((ctx, b) -> net.minecraft.commands.SharedSuggestionProvider.suggestResource(
                                        ctx.getSource().registryAccess().registryOrThrow(ThemeType.REGISTRY).keySet(), b))
                                .executes(ctx -> themeLocate(ctx.getSource(), StringArgumentType.getString(ctx, "theme"))))))
                .then(Commands.literal("realm").requires(s -> s.hasPermission(2))
                        .then(Commands.literal("here").executes(ctx -> realmHere(ctx.getSource())))
                        .then(Commands.literal("list").executes(ctx -> realmList(ctx.getSource())))
                        .then(Commands.literal("sites").executes(ctx -> realmSites(ctx.getSource())))
                        .then(Commands.literal("locate").then(Commands.argument("realm", StringArgumentType.greedyString())
                                .suggests((ctx, b) -> net.minecraft.commands.SharedSuggestionProvider.suggestResource(
                                        ctx.getSource().registryAccess().registryOrThrow(RealmType.REGISTRY).keySet(), b))
                                .executes(ctx -> realmLocate(ctx.getSource(), StringArgumentType.getString(ctx, "realm"))))))));
    }

    // ---------- themes (docs/THEMES.md)

    private static ThemeField themes(CommandSourceStack source) {
        var core = com.seaweed.grandatlas.world.CoreHandle.coreOf(source.getLevel());
        ThemeField t = core == null ? null : core.world().themes();
        if (t == null) say(source, "No themes in " + source.getLevel().dimension().location() + " (they come with a \"themes\" list in its regions block, and [regions] enabled; existing worlds keep what they were made with).");
        return t;
    }

    private static String describe(ThemeField.Theme t, double fromX, double fromZ) {
        return String.format("%s centred %.0f %.0f, %.1f x %.1f km, %.0f blocks away", t.def().id(), t.x(), t.z(), 2 * t.a() / 1000, 2 * t.b() / 1000,
                Math.hypot(t.x() - fromX, t.z() - fromZ));
    }

    private static int themeHere(CommandSourceStack source) {
        ThemeField tf = themes(source);
        if (tf == null) return 0;
        BlockPos p = BlockPos.containing(source.getPosition());
        ThemeField.Hit h = tf.at(p.getX(), p.getZ());
        if (h == null) {
            say(source, "Not in any theme at " + p.getX() + " " + p.getZ() + ".");
            return 0;
        }
        say(source, String.format("In %s (pull %.0f%%): %s.", h.theme().def().id(), 100 * h.weight(), describe(h.theme(), p.getX(), p.getZ())));
        return 1;
    }

    private static int themeList(CommandSourceStack source) {
        ThemeField tf = themes(source);
        if (tf == null) return 0;
        BlockPos p = BlockPos.containing(source.getPosition());
        double cell = tf.spec().cell();
        int ci = (int) Math.floor(p.getX() / cell), cj = (int) Math.floor(p.getZ() / cell), n = 0;
        say(source, "Themes within about " + (int) (3 * cell / 1000) + " km:");
        for (int j = cj - 3; j <= cj + 3; j++) for (int i = ci - 3; i <= ci + 3; i++) {
            ThemeField.Theme t = tf.cell(i, j);
            if (t == null) continue;
            say(source, "  " + describe(t, p.getX(), p.getZ()));
            n++;
        }
        if (n == 0) say(source, "  none");
        return n;
    }

    private static int themeLocate(CommandSourceStack source, String text) {
        ThemeField tf = themes(source);
        if (tf == null) return 0;
        String id = text.trim();
        BlockPos p = BlockPos.containing(source.getPosition());
        double cell = tf.spec().cell();
        int ci = (int) Math.floor(p.getX() / cell), cj = (int) Math.floor(p.getZ() / cell);
        ThemeField.Theme best = null;
        double bestD = Double.MAX_VALUE;
        for (int ring = 0; ring <= 12; ring++) {
            for (int j = cj - ring; j <= cj + ring; j++) for (int i = ci - ring; i <= ci + ring; i++) {
                if (Math.max(Math.abs(i - ci), Math.abs(j - cj)) != ring) continue;
                ThemeField.Theme t = tf.cell(i, j);
                if (t == null || !t.def().id().equals(id)) continue;
                double d = Math.hypot(t.x() - p.getX(), t.z() - p.getZ());
                if (d < bestD) {
                    bestD = d;
                    best = t;
                }
            }
            if (best != null && bestD <= ring * cell) break;
        }
        if (best == null) {
            say(source, "No " + id + " within " + (int) (12 * cell / 1000) + " km.");
            return 0;
        }
        say(source, "Nearest " + describe(best, p.getX(), p.getZ()) + ".");
        return 1;
    }

    // ---------- realms (docs/THEMES.md, T2)

    private static com.seaweed.grandatlas.core.theme.RealmField realms(CommandSourceStack source) {
        ThemeField t = themes(source);
        if (t == null) return null;
        var r = t.realms();
        if (r == null || r.isEmpty()) say(source, "No realms in " + source.getLevel().dimension().location() + " (they come with a \"realms\" block in its regions block's themes).");
        return r == null || r.isEmpty() ? null : r;
    }

    private static String describe(com.seaweed.grandatlas.core.theme.RealmField.Realm r, double fromX, double fromZ) {
        StringBuilder b = new StringBuilder(String.format("%s%s centred %.0f %.0f, %.1f km across, %.0f blocks away", r.def().id(),
                r.def().flagship() ? " (flagship)" : "", r.x(), r.z(), 2 * r.radius() / 1000, Math.hypot(r.x() - fromX, r.z() - fromZ)));
        return b.toString();
    }

    private static int realmHere(CommandSourceStack source) {
        var rf = realms(source);
        if (rf == null) return 0;
        BlockPos p = BlockPos.containing(source.getPosition());
        var r = rf.near(p.getX(), p.getZ(), 0);
        if (r == null || r.edge(p.getX(), p.getZ()) >= 1.2) {
            say(source, "Not in any realm at " + p.getX() + " " + p.getZ() + ".");
            return 0;
        }
        say(source, String.format("In %s (pull %.0f%%).", describe(r, p.getX(), p.getZ()), 100 * r.weight(p.getX(), p.getZ())));
        for (var part : r.parts()) {
            String name = part.def().id() + (part.def().count() > 1 ? " " + (part.copy() + 1) : "");
            say(source, String.format("  %s%s at %.0f ~ %.0f, %.0f across, %.0f blocks away%s", name,
                    part.def().terrain().isEmpty() ? "" : " (" + part.def().terrain() + ")", part.x(), part.z(), 2 * part.r(),
                    Math.hypot(part.x() - p.getX(), part.z() - p.getZ()), part.edge(p.getX(), p.getZ()) < 1 ? "  <- here" : ""));
        }
        return 1;
    }

    /** The landmark sites of the realm here or nearest, and its view lanes (T2 phase 3). */
    private static int realmSites(CommandSourceStack source) {
        var rf = realms(source);
        if (rf == null) return 0;
        var core = com.seaweed.grandatlas.world.CoreHandle.coreOf(source.getLevel());
        BlockPos p = BlockPos.containing(source.getPosition());
        var r = rf.near(p.getX(), p.getZ(), 4000);
        if (r == null || core == null || core.realmSites() == null) {
            say(source, "No realm within 4 km of " + p.getX() + " " + p.getZ() + ".");
            return 0;
        }
        say(source, "Landmark sites in " + describe(r, p.getX(), p.getZ()) + " (left empty for now):");
        String[] dirs = {"east", "south-east", "south", "south-west", "west", "north-west", "north", "north-east"};
        for (var s : core.realmSites().sites(r)) {
            String face = dirs[Math.floorMod((int) Math.round(s.facing() / (Math.PI / 4)), 8)];
            say(source, String.format("  %s (%s%s) at %d %d %d, pad %d across, facing %s, %.0f blocks away%s", s.landmark(), s.part(),
                    s.copy() > 0 ? " " + (s.copy() + 1) : "", (int) Math.floor(s.x()), s.y(), (int) Math.floor(s.z()), (int) (2 * s.radius()), face,
                    Math.hypot(s.x() - p.getX(), s.z() - p.getZ()), s.hub() ? "  (hub)" : ""));
        }
        for (var l : core.realmSites().lanes(r)) {
            say(source, String.format("  view %s <-> %s: %s", l.a().landmark(), l.b().landmark(),
                    !l.open() ? "blocked by a mountain, left whole" : l.shave() > 0 ? String.format("open, hills shaved up to %.0f", l.shave()) : "open"));
        }
        return 1;
    }

    private static int realmList(CommandSourceStack source) {
        var rf = realms(source);
        if (rf == null) return 0;
        BlockPos p = BlockPos.containing(source.getPosition());
        double cell = rf.spec().cell();
        int ci = (int) Math.floor(p.getX() / cell), cj = (int) Math.floor(p.getZ() / cell), n = 0;
        say(source, "Realms within about " + (int) (2 * cell / 1000) + " km:");
        for (int j = cj - 2; j <= cj + 2; j++) for (int i = ci - 2; i <= ci + 2; i++) {
            var r = rf.cell(i, j);
            if (r == null) continue;
            say(source, "  " + describe(r, p.getX(), p.getZ()));
            n++;
        }
        if (n == 0) say(source, "  none");
        return n;
    }

    private static int realmLocate(CommandSourceStack source, String text) {
        var rf = realms(source);
        if (rf == null) return 0;
        String id = text.trim();
        if (!id.contains(":")) id = "grandatlas:" + id;
        BlockPos p = BlockPos.containing(source.getPosition());
        double cell = rf.spec().cell();
        int ci = (int) Math.floor(p.getX() / cell), cj = (int) Math.floor(p.getZ() / cell);
        com.seaweed.grandatlas.core.theme.RealmField.Realm best = null;
        double bestD = Double.MAX_VALUE;
        for (int ring = 0; ring <= 10; ring++) {
            for (int j = cj - ring; j <= cj + ring; j++) for (int i = ci - ring; i <= ci + ring; i++) {
                if (Math.max(Math.abs(i - ci), Math.abs(j - cj)) != ring) continue;
                var r = rf.cell(i, j);
                if (r == null || !r.def().id().equals(id)) continue;
                double d = Math.hypot(r.x() - p.getX(), r.z() - p.getZ());
                if (d < bestD) {
                    bestD = d;
                    best = r;
                }
            }
            if (best != null && bestD <= ring * cell) break;
        }
        if (best == null) {
            say(source, "No " + id + " within " + (int) (10 * cell / 1000) + " km.");
            return 0;
        }
        say(source, "Nearest " + describe(best, p.getX(), p.getZ()) + ".");
        return 1;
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
        String typeId = typeText.trim();
        ResourceLocation type = ResourceLocation.tryParse(typeId.contains(":") ? typeId : GrandAtlas.MOD_ID + ":" + typeId);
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
