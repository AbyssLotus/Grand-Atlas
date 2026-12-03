package com.seaweed.grandatlas.client;

import com.seaweed.grandatlas.GrandAtlas;
import com.seaweed.grandatlas.api.FloorPad;
import com.seaweed.grandatlas.api.GrandAtlasFloors;
import com.seaweed.grandatlas.debug.FloorCheck;
import java.util.List;
import java.util.Locale;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;

/**
 * The dev "floorLook" run (system property grandatlas.floorLook, docs/FLOOR_API.md): joins the test
 * world, goes to the floor API's test dimension ({@code grandatlas:test_floor}, a disc of radius 2000)
 * and screenshots it from fixed viewpoints: the rim and underside from out in the air, the rim from the
 * ground, and the pad at the middle. Screenshots land in run/screenshots as floor_*.png, then it quits.
 * Heights marked {@code G} are over the ground there (from {@link GrandAtlasFloors#surfaceHeight}).
 */
public final class FloorLook {
    private FloorLook() {}

    /** name, x, y, z, yaw, pitch, y over the ground? (yaw: 0 south, 90 west, 180 north, -90 east). */
    private static final Object[][] VIEWS = {
            {"rim_from_air", 2150.5, 130.0, 60.5, 100f, 15f, false},
            {"underside", 2130.5, -40.0, 40.5, 95f, -12f, false},
            {"underside_deep", 2160.5, -200.0, 0.5, 90f, -30f, false},
            {"rim_wide", 2230.5, 260.0, 260.5, 125f, 35f, false},
            {"rim_on_ground", 1880.5, 6.0, 40.5, -90f, 12f, true},
            {"pad", 0.5, 45.0, -95.5, 0f, 28f, true},
            {"pad_level", 70.5, 4.0, 70.5, 135f, 6f, true}};
    private static int t;

    public static void tick() {
        Minecraft mc = Minecraft.getInstance();
        // A world with a mod's datapack dimension opens with a "proceed / load" prompt; press it.
        if (mc.level == null && mc.screen != null) {
            for (net.minecraft.client.gui.components.events.GuiEventListener c : mc.screen.children()) {
                if (c instanceof net.minecraft.client.gui.components.Button b) {
                    String m = b.getMessage().getString().toLowerCase(Locale.ROOT);
                    if (m.equals("proceed") || m.equals("load") || m.equals("yes") || m.contains("i know what")) {
                        GrandAtlas.LOG.info("[floor look] pressing \"{}\" on {}", b.getMessage().getString(), mc.screen.getClass().getSimpleName());
                        b.onPress();
                        return;
                    }
                }
            }
        }
        if (mc.level == null || mc.player == null || mc.getSingleplayerServer() == null) return;
        t++;
        if (t == 60) {
            server(null, "op");
            server(null, "gamemode spectator @s");
            server(null, "effect give @s night_vision infinite 0 true");
            server(null, "time set noon");
            server(null, "gamerule doDaylightCycle false");
            server(null, "weather clear");
        }
        int first = 100, every = 700;
        if (t < first) return;
        int k = (t - first) / every, phase = (t - first) % every;
        if (k >= VIEWS.length) {
            if (phase == 20) mc.stop();
            return;
        }
        Object[] v = VIEWS[k];
        if (phase == 0) server(v, null);
        if (phase == every - 20) {
            Screenshot.grab(mc.gameDirectory, "floor_" + v[0] + ".png", mc.getMainRenderTarget(),
                    msg -> GrandAtlas.LOG.info("[floor look] {}", msg.getString()));
        }
    }

    /** Runs a command as the player on the server, or with a view, teleports to it. */
    private static void server(Object[] view, String command) {
        Minecraft mc = Minecraft.getInstance();
        MinecraftServer server = mc.getSingleplayerServer();
        java.util.UUID id = mc.player.getUUID();
        server.execute(() -> {
            ServerPlayer p = server.getPlayerList().getPlayer(id);
            if (p == null) return;
            if ("op".equals(command)) {
                server.getPlayerList().op(p.getGameProfile());
                return;
            }
            String c = command;
            if (view != null) {
                ServerLevel floor = server.getLevel(FloorCheck.TEST_FLOOR);
                double x = (Double) view[1], y = (Double) view[2], z = (Double) view[3];
                if ((Boolean) view[6] && floor != null) {
                    y += GrandAtlasFloors.surfaceHeight(floor, (int) Math.floor(x), (int) Math.floor(z)).orElse(64) + 1;
                }
                if (view[0].equals("pad") && floor != null) {
                    List<FloorPad> pads = GrandAtlasFloors.pads(floor);
                    if (!pads.isEmpty()) GrandAtlas.LOG.info("[floor look] pad level {}", pads.get(0).y());
                }
                c = String.format(Locale.ROOT, "execute in grandatlas:test_floor run tp @s %.1f %.1f %.1f %.0f %.0f",
                        x, y, z, (Float) view[4], (Float) view[5]);
            }
            GrandAtlas.LOG.info("[floor look] /{}", c);
            server.getCommands().performPrefixedCommand(p.createCommandSourceStack().withPermission(4), c);
        });
    }
}
