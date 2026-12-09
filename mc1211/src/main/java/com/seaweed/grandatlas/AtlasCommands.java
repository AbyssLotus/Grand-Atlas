package com.seaweed.grandatlas;

import com.mojang.brigadier.arguments.StringArgumentType;
import com.seaweed.grandatlas.core.AtlasCore;
import com.seaweed.grandatlas.core.ColumnSample;
import com.seaweed.grandatlas.core.landform.Landform;
import com.seaweed.grandatlas.core.macro.Macro;
import com.seaweed.grandatlas.core.micro.MesoKind;
import com.seaweed.grandatlas.core.micro.MesoSite;
import com.seaweed.grandatlas.core.macro.MacroSite;
import com.seaweed.grandatlas.core.province.Province;
import com.seaweed.grandatlas.world.CoreHandle;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import javax.annotation.Nullable;

/**
 * <ul>
 *   <li>{@code /grandatlas where}: the column's tag stack and what the core decided there</li>
 *   <li>{@code /grandatlas locate <landform|macro|site>}: the nearest province holding that landform, macro, or meso site</li>
 *   <li>{@code /grandatlas watertest}: test channels of sloped river water in front of you ({@link WaterTest})</li>
 *   <li>{@code /grandatlas seed}: the core seed, for {@code gradlew preview --seed} to render this world</li>
 * </ul>
 */
@EventBusSubscriber(modid = GrandAtlas.MOD_ID)
public final class AtlasCommands {
    private AtlasCommands() {}

    @SubscribeEvent
    static void register(RegisterCommandsEvent event) {
        event.getDispatcher().register(Commands.literal(GrandAtlas.MOD_ID)
                .requires(source -> source.hasPermission(2))
                .then(Commands.literal("where").executes(ctx -> where(ctx.getSource())))
                .then(Commands.literal("show")
                        .then(Commands.argument("layer", StringArgumentType.word())
                                .suggests((ctx, builder) -> SharedSuggestionProvider.suggest(java.util.stream.Stream.concat(
                                        java.util.Arrays.stream(com.seaweed.grandatlas.debug.AtlasDebug.LAYER_NAMES), java.util.stream.Stream.of("off")), builder))
                                .executes(ctx -> show(ctx.getSource(), StringArgumentType.getString(ctx, "layer")))))
                .then(Commands.literal("survey").then(Commands.literal("caves").executes(ctx -> survey(ctx.getSource()))))
                .then(Commands.literal("seed").executes(ctx -> seed(ctx.getSource())))
                .then(Commands.literal("domus").executes(ctx -> domus(ctx.getSource())))
                .then(Commands.literal("watertest").executes(ctx -> WaterTest.build(ctx.getSource())))
                .then(Commands.literal("locate")
                        .then(Commands.argument("landform", StringArgumentType.word())
                                .suggests((ctx, builder) -> {
                                    AtlasCore core = core(ctx.getSource());
                                    return core == null ? builder.buildFuture()
                                            : SharedSuggestionProvider.suggest(java.util.stream.Stream.of(
                                                    core.landforms().stream().map(Landform::id),
                                                    core.macros().kinds().stream().map(Macro::id),
                                                    java.util.stream.Stream.of("composite"),
                                                    com.seaweed.grandatlas.core.macro.MacroField.guestKinds().stream().map(k -> "composite_" + k),
                                                    java.util.Arrays.stream(MesoKind.values()).map(MesoKind::id),
                                                    com.seaweed.grandatlas.core.world.WorldField.ISLAND_SEAS.stream(),
                                                    java.util.stream.Stream.of("karst", "swallet", "worm_bore", "mega_cavern", "underground_sea", "rift", "great_rift", "the_hollow", "great_geode", "titans_grave", "aurora_vault", "aurora_well", "worldroot", "titan_skull", "sky_isles", "plateau_edge", "plateau_waterfall", "twin_peaks"),
                                                    com.seaweed.grandatlas.world.AtlasAssets.LOCATABLE.stream(),
                                                    com.seaweed.grandatlas.debug.CaveLocate.IDS.stream().sorted()).flatMap(s -> s), builder);
                                })
                                .executes(ctx -> locate(ctx.getSource(), StringArgumentType.getString(ctx, "landform"))))));
    }

    /** Domus Mortus's level key (mortus/; docs/UNDERWORLD_DESIGN.md). */
    public static final net.minecraft.resources.ResourceKey<net.minecraft.world.level.Level> DOMUS = net.minecraft.resources.ResourceKey.create(
            net.minecraft.core.registries.Registries.DIMENSION, net.minecraft.resources.ResourceLocation.fromNamespaceAndPath(GrandAtlas.MOD_ID, "domus_mortus"));

    /** {@code /grandatlas domus}: an op's way into Domus Mortus (on the landing, by the Gate) and back to the Overworld's spawn. */
    private static int domus(CommandSourceStack source) throws com.mojang.brigadier.exceptions.CommandSyntaxException {
        net.minecraft.server.level.ServerPlayer player = source.getPlayerOrException();
        net.minecraft.server.MinecraftServer server = source.getServer();
        if (player.level().dimension() == DOMUS) {
            net.minecraft.server.level.ServerLevel ow = server.overworld();
            BlockPos sp = ow.getSharedSpawnPos();
            player.teleportTo(ow, sp.getX() + 0.5, ow.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING, sp.getX(), sp.getZ()) + 1, sp.getZ() + 0.5, 0, 0);
            source.sendSuccess(() -> Component.literal("Back among the living."), false);
            return 1;
        }
        net.minecraft.server.level.ServerLevel domus = server.getLevel(DOMUS);
        if (domus == null) {
            source.sendFailure(Component.literal("Domus Mortus isn't in this build (it comes in 1.2)."));
            return 0;
        }
        // inside the Gate, facing inland across Asphodel toward the Black Plateau
        // where the dead wake: on the ledge in the entrance cave's chamber, facing the passage out
        player.teleportTo(domus, com.seaweed.grandatlas.mortus.MortusMap.SPAWN_X + 0.5, com.seaweed.grandatlas.mortus.MortusMap.SPAWN_Y,
                com.seaweed.grandatlas.mortus.MortusMap.SPAWN_Z + 0.5, -90, 5);
        source.sendSuccess(() -> Component.literal("Domus Mortus. You wake in the entrance cave; follow the river east out through the Acheron swamp to the Styx. Hades' platform at -324 150 -476; Tartarus at 500 -150; Elysium at 250 -560; Lethe and Mnemosyne at -140 120; Cocytus runs across the south."), false);
        return 1;
    }

    private static @Nullable AtlasCore core(CommandSourceStack source) {
        return CoreHandle.coreOf(source.getLevel());
    }

    private static @Nullable AtlasCore coreOrFail(CommandSourceStack source) {
        AtlasCore core = core(source);
        if (core == null) {
            source.sendFailure(Component.literal("This dimension isn't generated by Grand Atlas."));
        }
        return core;
    }

    private static int where(CommandSourceStack source) {
        AtlasCore core = coreOrFail(source);
        if (core == null) return 0;
        BlockPos pos = BlockPos.containing(source.getPosition());
        java.util.List<com.seaweed.grandatlas.debug.DebugReport.Row> rows = com.seaweed.grandatlas.debug.DebugReport.rows(source.getLevel(), core, pos);
        source.sendSuccess(() -> com.seaweed.grandatlas.debug.DebugReport.chat(pos, rows), false);
        return 1;
    }

    /** {@code /grandatlas show <caves|water|provinces|off>}: toggles a debug layer drawn through the rock. */
    private static int show(CommandSourceStack source, String layer) throws com.mojang.brigadier.exceptions.CommandSyntaxException {
        if (coreOrFail(source) == null) return 0;
        if (!layer.equals("off") && !java.util.Arrays.asList(com.seaweed.grandatlas.debug.AtlasDebug.LAYER_NAMES).contains(layer)) {
            source.sendFailure(Component.literal("No layer '" + layer + "'. Layers: caves, water, provinces, off."));
            return 0;
        }
        int on = com.seaweed.grandatlas.debug.AtlasDebug.show(source.getPlayerOrException(), layer);
        String legend = (on & com.seaweed.grandatlas.debug.AtlasDebug.CAVES) != 0
                ? "\nCaves:tube orange, canyon red, crawl khaki, shaft yellow, bore purple, chamber green cross, rift pink; white post = entrance; blue ring = mega-cavern floor/roof." : "";
        legend += (on & com.seaweed.grandatlas.debug.AtlasDebug.WATER) != 0
                ? "\nWater:blue sheet = water table, cyan = river surface, blue ring = lake level, white post = waterfall." : "";
        String text = "Debug layers on: " + com.seaweed.grandatlas.debug.AtlasDebug.describe(on) + legend;
        source.sendSuccess(() -> Component.literal(text), false);
        return on;
    }

    /** {@code /grandatlas survey caves}: vanilla's cave volume against Grand Atlas's ({@link com.seaweed.grandatlas.debug.CaveSurvey}). */
    private static int survey(CommandSourceStack source) {
        net.minecraft.server.MinecraftServer server = source.getServer();
        boolean started = com.seaweed.grandatlas.debug.CaveSurvey.start(server,
                line -> server.execute(() -> source.sendSuccess(() -> Component.literal(line), false)), () -> {});
        if (!started) {
            source.sendFailure(Component.literal("A cave survey is already running."));
            return 0;
        }
        source.sendSuccess(() -> Component.literal("Cave survey started (a few minutes; results here and in grandatlas/cave_survey.txt)."), false);
        return 1;
    }

    private static int locate(CommandSourceStack source, String id) {
        AtlasCore core = coreOrFail(source);
        if (core == null) return 0;
        BlockPos pos = BlockPos.containing(source.getPosition());
        if (com.seaweed.grandatlas.debug.CaveLocate.IDS.contains(id)) {
            String found = com.seaweed.grandatlas.debug.CaveLocate.find(core, id, pos.getX(), pos.getZ());
            if (found == null) {
                source.sendFailure(Component.literal("No " + id.replace('_', ' ') + " found nearby."));
                return 0;
            }
            located(source, found);
            return 1;
        }
        if (com.seaweed.grandatlas.world.AtlasAssets.LOCATABLE.contains(id)) {
            int[] w = com.seaweed.grandatlas.world.AtlasAssets.nearest(core, id, pos.getX(), pos.getZ());
            if (w == null) {
                source.sendFailure(Component.literal("No " + id.replace('_', ' ') + " within ~8 km."));
                return 0;
            }
            int distance = (int) Math.hypot(w[0] - pos.getX(), w[2] - pos.getZ());
            located(source, String.format("Nearest %s: %d %d %d (%d blocks)", id.replace('_', ' '), w[0], w[1], w[2], distance));
            return distance;
        }
        if (id.equals("karst") || id.equals("swallet")) {
            com.seaweed.grandatlas.core.Karst.KarstSystem ks = id.equals("karst") ? core.karst().nearest(pos.getX(), pos.getZ(), 12)
                    : core.karst().nearestSink(pos.getX(), pos.getZ(), 20);
            if (ks == null) {
                source.sendFailure(Component.literal(id.equals("karst") ? "No karst system within ~10 km." : "No sinking stream within ~16 km."));
                return 0;
            }
            double tx = id.equals("swallet") ? ks.swallet[0] : ks.cx, tz = id.equals("swallet") ? ks.swallet[1] : ks.cz;
            int distance = (int) Math.hypot(tx - pos.getX(), tz - pos.getZ());
            String extra = ks.spring == null ? "dry, no spring" : String.format("spring at %.0f %.0f, cave river at y %.0f", ks.spring[0], ks.spring[1], ks.base);
            located(source, String.format("Nearest %s: %d %d (%d blocks; %s)", id.equals("karst") ? "karst system" : "swallet", (int) tx, (int) tz, distance, extra));
            return distance;
        }
        if (id.equals("plateau_edge")) {
            com.seaweed.grandatlas.core.PlateauFinder.Edge e = com.seaweed.grandatlas.core.PlateauFinder.edge(core, pos.getX(), pos.getZ());
            if (e == null) {
                source.sendFailure(Component.literal("No Great Plateau within ~100 km."));
                return 0;
            }
            int distance = (int) Math.hypot(e.x() - pos.getX(), e.z() - pos.getZ());
            located(source, String.format("Nearest plateau edge: %d %d %d (%d blocks), the cliff top, its foot about %d blocks below; the plateau's centre %d %d",
                    e.x(), e.y(), e.z(), distance, e.y() - e.foot(), (int) e.site().x(), (int) e.site().z()));
            return distance;
        }
        if (id.equals("plateau_waterfall")) {
            com.seaweed.grandatlas.core.PlateauFinder.Fall f = com.seaweed.grandatlas.core.PlateauFinder.waterfall(core, pos.getX(), pos.getZ(), 6);
            if (f == null) {
                source.sendFailure(Component.literal("No waterfall off a Great Plateau found on the nearest six plateaus."));
                return 0;
            }
            int distance = (int) Math.hypot(f.x() - pos.getX(), f.z() - pos.getZ());
            located(source, String.format("Nearest plateau waterfall: %d %d %d (%d blocks), the water at the brink, falling about %d blocks; the plateau's centre %d %d",
                    f.x(), f.y(), f.z(), distance, f.drop(), (int) f.site().x(), (int) f.site().z()));
            return distance;
        }
        if (id.equals("twin_peaks")) {
            double[] p = core.nearestTwinPeaks(pos.getX(), pos.getZ(), 8);
            if (p == null) {
                source.sendFailure(Component.literal("No twin peaks within ~25 km."));
                return 0;
            }
            int distance = (int) Math.hypot(p[0] - pos.getX(), p[1] - pos.getZ());
            int x = (int) p[0], z = (int) p[1];
            located(source, String.format("Nearest twin peaks: %d %d %d (%d blocks), on the path through the cleft at the mountain's middle",
                    x, (int) Math.ceil(core.column(x, z).height()) + 1, z, distance));
            return distance;
        }
        if (id.equals("sky_isles")) {
            com.seaweed.grandatlas.core.SkyIsles.Isle isle = core.skyIsles().nearest(pos.getX(), pos.getZ());
            if (isle == null) {
                source.sendFailure(Component.literal("No sky isles within ~30 km."));
                return 0;
            }
            int distance = (int) Math.hypot(isle.x() - pos.getX(), isle.z() - pos.getZ());
            located(source, String.format("Nearest sky isles: %d %d %d (%d blocks), the great isle about %.0f across",
                    (int) isle.x(), (int) Math.ceil(isle.top()) + 2, (int) isle.z(), distance, isle.r() * 2));
            return distance;
        }
        if (id.equals("titan_skull")) {
            double[] w = core.setPieces().nearestSkull(pos.getX(), pos.getZ());
            if (w == null) {
                source.sendFailure(Component.literal("None nearby."));
                return 0;
            }
            int distance = (int) Math.hypot(w[0] - pos.getX(), w[2] - pos.getZ());
            located(source, String.format("Nearest titan skull: %d %d %d (%d blocks)", (int) w[0], (int) w[1], (int) w[2], distance));
            return distance;
        }
        if (id.equals("aurora_well")) {
            double[] w = core.setPieces().nearestWell(pos.getX(), pos.getZ());
            if (w == null) {
                source.sendFailure(Component.literal("None nearby."));
                return 0;
            }
            int distance = (int) Math.hypot(w[0] - pos.getX(), w[2] - pos.getZ());
            located(source, String.format("Nearest aurora well: %d %d %d (%d blocks)", (int) w[0], (int) w[1], (int) w[2], distance));
            return distance;
        }
        if (id.equals("hanging_mountains")) {
            source.sendFailure(Component.literal("The Hanging Mountains were retired (2026-11-09); none are placed."));
            return 0;
        }
        if (id.equals("the_hollow") || id.equals("great_geode") || id.equals("titans_grave") || id.equals("aurora_vault")
                || id.equals("worldroot")) {
            int kind = switch (id) {
                case "the_hollow" -> com.seaweed.grandatlas.core.SetPieces.HOLLOW;
                case "great_geode" -> com.seaweed.grandatlas.core.SetPieces.GEODE;
                case "aurora_vault" -> com.seaweed.grandatlas.core.SetPieces.VAULT;
                case "worldroot" -> com.seaweed.grandatlas.core.SetPieces.ROOT;
                default -> com.seaweed.grandatlas.core.SetPieces.TITAN;
            };
            double[] m = core.setPieces().nearest(kind, pos.getX(), pos.getZ());
            if (m == null) {
                source.sendFailure(Component.literal("No " + id.replace('_', ' ') + " within ~30 km."));
                return 0;
            }
            int distance = (int) Math.hypot(m[0] - pos.getX(), m[2] - pos.getZ());
            located(source, String.format("Nearest %s: %d %d %d (%d blocks), about %.0f across",
                    id.replace('_', ' '), (int) m[0], (int) m[1], (int) m[2], distance, m[3]));
            return distance;
        }
        if (id.equals("underground_sea")) {
            double[] m = core.megaCaverns().nearestSea(pos.getX(), pos.getZ());
            if (m == null) {
                source.sendFailure(Component.literal("No underground sea within ~10 km."));
                return 0;
            }
            int distance = (int) Math.hypot(m[0] - pos.getX(), m[1] - pos.getZ());
            located(source, String.format("Nearest underground sea: middle %d %d, water at y %d (%d blocks), about %.0f across",
                    (int) m[0], (int) m[1], (int) m[3], distance, m[2]));
            return distance;
        }
        if (id.equals("mega_cavern")) {
            double[] m = core.megaCaverns().nearest(pos.getX(), pos.getZ());
            if (m == null) {
                source.sendFailure(Component.literal("No mega-cavern within ~5 km."));
                return 0;
            }
            int distance = (int) Math.hypot(m[0] - pos.getX(), m[1] - pos.getZ());
            located(source, String.format("Nearest mega-cavern: middle %d %d %d (%d blocks), about %.0f across",
                    (int) m[0], (int) m[3], (int) m[1], distance, m[2]));
            return distance;
        }
        if (id.equals("rift") || id.equals("great_rift")) {
            double[] r = core.passages().nearestRift(pos.getX(), pos.getZ(), id.equals("great_rift"));
            if (r == null) {
                source.sendFailure(Component.literal("No " + id + " nearby."));
                return 0;
            }
            int distance = (int) Math.hypot(r[0] - pos.getX(), r[1] - pos.getZ());
            int ground = core.column((int) r[0], (int) r[1]).surfaceY();
            located(source, String.format("Nearest %s: middle at %d %d %d (%d blocks)%s",
                    r[3] > 0 ? "great rift" : "rift", (int) r[0], (int) Math.min(r[2], ground) , (int) r[1], distance,
                    r[2] < ground - 20 ? ", buried there (its top at y " + (int) r[2] + "; it may open to the sky further along)" : ", open to the sky"));
            return distance;
        }
        if (id.equals("worm_bore")) {
            double[] bore = core.passages().nearestBore(pos.getX(), pos.getZ());
            if (bore == null) {
                source.sendFailure(Component.literal("No worm bore within ~8 km."));
                return 0;
            }
            int distance = (int) Math.hypot(bore[0] - pos.getX(), bore[1] - pos.getZ());
            located(source, String.format("Nearest worm bore: starts at %d %d %d (%d blocks), %s",
                    (int) bore[0], (int) bore[3], (int) bore[1], distance, bore[2] > 0 ? "opening in the ground" : "underground"));
            return distance;
        }
        if (com.seaweed.grandatlas.core.world.WorldField.ISLAND_SEAS.contains(id)) {
            double[] sea = core.world().nearestIslandSea(id, pos.getX(), pos.getZ());
            if (sea == null) {
                source.sendFailure(Component.literal("No " + id + " within ~150 km."));
                return 0;
            }
            int distance = (int) Math.hypot(sea[0] - pos.getX(), sea[1] - pos.getZ());
            located(source, String.format("Nearest %s: centre %d %d (%d blocks), about %.0f km across",
                    id, (int) sea[0], (int) sea[1], distance, sea[2] * 2 / 1000));
            return distance;
        }
        if (id.equals("composite") || id.startsWith("composite_")) {
            // A macro carrying a guest macro on its ground (a Sky Pillar on a Great Plateau); "composite_<kind>" asks for that guest.
            Macro guest = id.equals("composite") ? null : core.macro(id.substring("composite_".length()));
            if (!id.equals("composite") && guest == null) {
                source.sendFailure(Component.literal("No macro kind " + id.substring("composite_".length()) + "."));
                return 0;
            }
            MacroSite host = core.findComposite(guest, pos.getX(), pos.getZ());
            if (host == null) {
                source.sendFailure(Component.literal("No " + id + " within ~100 km."));
                return 0;
            }
            MacroSite g = host.guest();
            int distance = (int) Math.hypot(g.x() - pos.getX(), g.z() - pos.getZ());
            located(source, String.format("Nearest %s: a %s on a %s, the %s at %d %d (%d blocks); the %s's centre %d %d",
                    id, g.kind().id(), host.kind().id(), g.kind().id(), (int) g.x(), (int) g.z(), distance,
                    host.kind().id(), (int) host.x(), (int) host.z()));
            return distance;
        }
        Macro macro = core.macro(id);
        if (macro != null) {
            MacroSite site = core.findMacro(macro, pos.getX(), pos.getZ());
            if (site == null) {
                source.sendFailure(Component.literal("No " + id + " within ~100 km."));
                return 0;
            }
            int distance = (int) Math.hypot(site.x() - pos.getX(), site.z() - pos.getZ());
            located(source, String.format(
                    "Nearest %s: centre %d %d (%d blocks), about %.1f km across",
                    id, (int) site.x(), (int) site.z(), distance, site.radius() * 2 / 1000));
            return distance;
        }
        for (MesoKind kind : MesoKind.values()) {
            if (!kind.id().equals(id)) continue;
            MesoSite site = core.features().find(kind, pos.getX(), pos.getZ(), 40);
            if (site == null) {
                source.sendFailure(Component.literal("No " + id + " within ~30 km."));
                return 0;
            }
            int distance = (int) Math.hypot(site.x() - pos.getX(), site.z() - pos.getZ());
            String parts = site.micros().stream().filter(m -> m.present()).map(m -> m.kind.id())
                    .collect(java.util.stream.Collectors.groupingBy(s -> s, java.util.TreeMap::new, java.util.stream.Collectors.counting()))
                    .toString();
            located(source, String.format("Nearest %s: centre %d %d (%d blocks), %d blocks across, %s",
                    id, (int) site.x(), (int) site.z(), distance, (int) (site.radius() * 2), parts));
            return distance;
        }
        Landform target = core.landform(id);
        if (target == null) {
            source.sendFailure(Component.literal("No landform, macro or site '" + id + "'."));
            return 0;
        }
        Province p = core.mosaic().find(target, pos.getX(), pos.getZ(), 48);
        if (p == null) {
            source.sendFailure(Component.literal("No " + id + " within ~75 km."));
            return 0;
        }
        int x = (int) p.x(), z = (int) p.z();
        int distance = (int) Math.hypot(x - pos.getX(), z - pos.getZ());
        located(source, String.format(
                "Nearest %s province centre: %d %d (%d blocks; centres are in warped space, so within ~450 blocks)",
                id, x, z, distance));
        return distance;
    }

    private static int seed(CommandSourceStack source) {
        AtlasCore core = coreOrFail(source);
        if (core == null) return 0;
        long seed = core.seed();
        source.sendSuccess(() -> Component.literal("Grand Atlas core seed: " + seed
                + "  (gradlew preview -Pargs=\"--seed " + seed + "\")"), false);
        return 1;
    }

    /**
     * A locate reply whose first coordinates ("x y z", or "x z" with the height left as ~) are
     * clickable, as in vanilla's /locate: green, bracketed, and a click puts a /tp in the chat box.
     */
    private static void located(CommandSourceStack source, String text) {
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("(-?\\d+) (-?\\d+)(?: (-?\\d+))?(?![\\d.])").matcher(text);
        if (!m.find()) {
            source.sendSuccess(() -> Component.literal(text), false);
            return;
        }
        String x = m.group(1), y = m.group(3) != null ? m.group(2) : "~", z = m.group(3) != null ? m.group(3) : m.group(2);
        net.minecraft.network.chat.MutableComponent coords = net.minecraft.network.chat.ComponentUtils.wrapInSquareBrackets(
                Component.translatable("chat.coordinates", x, y, z)).withStyle(s -> s.withColor(net.minecraft.ChatFormatting.GREEN)
                .withClickEvent(new net.minecraft.network.chat.ClickEvent(net.minecraft.network.chat.ClickEvent.Action.SUGGEST_COMMAND, "/tp @s " + x + " " + y + " " + z))
                .withHoverEvent(new net.minecraft.network.chat.HoverEvent(net.minecraft.network.chat.HoverEvent.Action.SHOW_TEXT, Component.translatable("chat.coordinates.tooltip"))));
        net.minecraft.network.chat.MutableComponent out = Component.literal(text.substring(0, m.start())).append(coords)
                .append(Component.literal(text.substring(m.end())));
        source.sendSuccess(() -> out, false);
    }

}
