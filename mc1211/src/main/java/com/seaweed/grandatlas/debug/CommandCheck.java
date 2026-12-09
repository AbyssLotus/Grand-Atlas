package com.seaweed.grandatlas.debug;

import com.mojang.brigadier.ParseResults;
import com.mojang.brigadier.suggestion.Suggestion;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.commands.CommandSource;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec2;
import net.minecraft.world.phys.Vec3;

/**
 * The commandCheck dev run: runs every {@code /grandatlas} command, every locate kind its suggestions offer
 * included, from the overworld's spawn, and reports what each said and how long it took. Writes
 * {@code run-commands/grandatlas/command_check.txt}, then stops. Commands that build in the world or need a
 * player ({@code watertest}, {@code domus}, {@code show}, {@code survey}, {@code mobcheck}) are listed, not run.
 */
public final class CommandCheck {
    private CommandCheck() {}

    private static final class Capture implements CommandSource {
        final List<String> lines = new ArrayList<>();
        boolean failed;

        @Override public void sendSystemMessage(Component c) {
            lines.add(c.getString());
        }
        @Override public boolean acceptsSuccess() { return true; }
        @Override public boolean acceptsFailure() { return true; }
        @Override public boolean shouldInformAdmins() { return false; }
    }

    public static void run(MinecraftServer server) {
        StringBuilder out = new StringBuilder();
        ServerLevel level = server.overworld();
        Vec3 at = Vec3.atBottomCenterOf(level.getSharedSpawnPos());
        var dispatcher = server.getCommands().getDispatcher();
        int ok = 0, empty = 0, failed = 0;
        List<String> commands = new ArrayList<>(List.of("grandatlas where", "grandatlas seed"));
        for (String prefix : List.of("grandatlas locate ")) {
            ParseResults<CommandSourceStack> parse = dispatcher.parse(prefix, source(server, level, at, new Capture()));
            List<String> ids = new ArrayList<>();
            try {
                for (Suggestion s : dispatcher.getCompletionSuggestions(parse).get().getList()) ids.add(s.getText());
            } catch (Exception e) {
                out.append("FAIL suggestions for '").append(prefix).append("': ").append(e).append('\n');
                failed++;
            }
            out.append(String.format("%d suggestions for '%s'%n", ids.size(), prefix.trim()));
            if (ids.isEmpty()) {
                out.append("FAIL no suggestions for '").append(prefix.trim()).append("'\n");
                failed++;
            }
            for (String id : ids) commands.add(prefix + id);
        }
        for (String c : commands) {
            Capture cap = new Capture();
            long t0 = System.nanoTime();
            int result;
            String error = null;
            try {
                result = dispatcher.execute(c, source(server, level, at, cap));
            } catch (Exception e) {
                result = 0;
                error = e.toString();
            }
            double secs = (System.nanoTime() - t0) / 1e9;
            String said = String.join(" / ", cap.lines);
            String verdict = error != null ? "FAIL" : said.isEmpty() ? "EMPTY" : result > 0 ? "ok" : "none";
            if (error != null) failed++;
            else if (said.isEmpty()) empty++;
            else ok++;
            out.append(String.format("%-5s %5.1f s  /%s%n        %s%n", verdict, secs, c, error != null ? error : said));
        }
        out.append(String.format("%nNot run (they build in the world or need a player): watertest, domus, show <layer>, survey caves, mobcheck%n"));
        out.append(String.format("%d commands answered, %d silent, %d failed%n", ok, empty, failed));
        try {
            Path dir = server.getServerDirectory().resolve("grandatlas");
            Files.createDirectories(dir);
            Files.writeString(dir.resolve("command_check.txt"), out.toString());
        } catch (Exception e) {
            org.slf4j.LoggerFactory.getLogger("grandatlas").error("commandCheck: couldn't write the report", e);
        }
        org.slf4j.LoggerFactory.getLogger("grandatlas").info("commandCheck:\n{}", out);
    }

    private static CommandSourceStack source(MinecraftServer server, ServerLevel level, Vec3 at, Capture cap) {
        return new CommandSourceStack(cap, at, Vec2.ZERO, level, 4, "CommandCheck", Component.literal("CommandCheck"), server, null);
    }
}
