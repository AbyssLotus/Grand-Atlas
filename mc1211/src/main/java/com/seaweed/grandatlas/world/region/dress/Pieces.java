package com.seaweed.grandatlas.world.region.dress;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.seaweed.grandatlas.GrandAtlas;
import java.util.ArrayList;
import java.util.List;
import java.util.SplittableRandom;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.VineBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.levelgen.feature.ConfiguredFeature;

/**
 * The pieces region types are dressed with (docs/REGIONS.md, D2): each a {@code "type"} in a region
 * type's {@code dressing} list, with its own fields. Objects (fire_ring, log_seats, tent, props,
 * stumps, log_pile, fallen_log, fairy_ring, ribcage, ruin, boulders, feature) are built whole by the
 * chunk holding their anchor; spreads (ground, plants, drifts) go column by column.
 */
public final class Pieces {
    private Pieces() {}

    /** One piece of a region type's dressing. {@code index} is its place in the list (it salts the piece's random). */
    public interface Piece {
        void place(DressCtx c, int index);
    }

    /** Reads a piece from its JSON; null (and a warning) for an unknown type. */
    public static Piece parse(String region, JsonElement e) {
        if (!e.isJsonObject()) return null;
        JsonObject o = e.getAsJsonObject();
        String type = str(o, "type", "");
        try {
            return switch (type) {
                case "fire_ring" -> new FireRing(o);
                case "log_seats" -> new LogSeats(o);
                case "tent" -> new Tent(o);
                case "props" -> new Props(o);
                case "stumps" -> new Stumps(o);
                case "log_pile" -> new LogPile(o);
                case "ground" -> new Ground(o);
                case "plants" -> new Plants(o);
                case "drifts" -> new Drifts(o);
                case "fallen_log" -> new FallenLog(o);
                case "fairy_ring" -> new FairyRing(o);
                case "ribcage" -> new Ribcage(o);
                case "ruin" -> new Ruin(o);
                case "boulders" -> new Boulders(o);
                case "feature" -> new Feature(o);
                // T1 theme places (docs/THEMES.md)
                case "ice_spikes" -> new ThemePieces.IceSpikes(o);
                case "pond" -> new ThemePieces.Pond(o);
                case "igloo" -> new ThemePieces.Igloo(o);
                case "palms" -> new ThemePieces.Palms(o);
                case "sand_ruin" -> new ThemePieces.SandRuin(o);
                case "awnings" -> new ThemePieces.Awnings(o);
                case "grotto" -> new ThemePieces.Grotto(o);
                case "bamboo" -> new ThemePieces.Bamboo(o);
                case "shrine" -> new ThemePieces.Shrine(o);
                default -> {
                    GrandAtlas.LOG.warn("Grand Atlas region {}: unknown dressing piece type '{}'", region, type);
                    yield null;
                }
            };
        } catch (RuntimeException ex) {
            GrandAtlas.LOG.warn("Grand Atlas region {}: bad dressing piece {} ({})", region, type, ex.toString());
            return null;
        }
    }

    // ---------- json helpers

    static String str(JsonObject o, String k, String d) {
        return o.has(k) ? o.get(k).getAsString() : d;
    }

    static double num(JsonObject o, String k, double d) {
        return o.has(k) ? o.get(k).getAsDouble() : d;
    }

    /** A number or [min, max] as {min, max}. */
    static double[] range(JsonObject o, String k, double lo, double hi) {
        if (!o.has(k)) return new double[] {lo, hi};
        JsonElement e = o.get(k);
        if (e.isJsonArray()) {
            JsonArray a = e.getAsJsonArray();
            return new double[] {a.get(0).getAsDouble(), a.get(a.size() - 1).getAsDouble()};
        }
        return new double[] {e.getAsDouble(), e.getAsDouble()};
    }

    static List<String> strs(JsonObject o, String k, List<String> d) {
        if (!o.has(k)) return d;
        List<String> out = new ArrayList<>();
        JsonElement e = o.get(k);
        if (e.isJsonArray()) for (JsonElement x : e.getAsJsonArray()) out.add(x.getAsString());
        else out.add(e.getAsString());
        return out;
    }

    static int roll(SplittableRandom r, double[] range) {
        int lo = (int) Math.round(range[0]), hi = (int) Math.round(range[1]);
        return hi > lo ? lo + r.nextInt(hi - lo + 1) : lo;
    }

    static double rollD(SplittableRandom r, double[] range) {
        return range[0] + (range[1] - range[0]) * r.nextDouble();
    }

    /** A log turned to lie along x or z (if it has an axis). */
    static BlockState axis(BlockState s, boolean alongX) {
        return s.hasProperty(BlockStateProperties.AXIS) ? s.setValue(BlockStateProperties.AXIS, alongX ? Direction.Axis.X : Direction.Axis.Z) : s;
    }

    static boolean soil(BlockState s) {
        return s.is(Blocks.GRASS_BLOCK) || s.is(Blocks.DIRT) || s.is(Blocks.PODZOL) || s.is(Blocks.COARSE_DIRT) || s.is(Blocks.MYCELIUM)
                || s.is(Blocks.ROOTED_DIRT) || s.is(Blocks.SAND) || s.is(Blocks.RED_SAND) || s.is(Blocks.GRAVEL) || s.is(Blocks.SNOW_BLOCK)
                || s.is(Blocks.MOSS_BLOCK) || s.is(Blocks.MUD);
    }

    // ---------- objects

    /** A campfire (usually out) in a ring of packed earth. */
    static final class FireRing implements Piece {
        final double radius, lit, offset;
        final String path;

        FireRing(JsonObject o) {
            radius = num(o, "radius", 3);
            lit = num(o, "lit_chance", 0.25);
            offset = num(o, "offset", 0);
            path = str(o, "path", "minecraft:dirt_path");
        }

        public void place(DressCtx c, int index) {
            int[] at = c.anchor(offset);
            int ax = at[0], az = at[1];
            if (!c.inChunk(ax, az) || !c.dry(ax, az)) return;
            SplittableRandom r = c.rng(index);
            BlockState p = c.block(path);
            int R = (int) Math.ceil(radius);
            for (int dx = -R; dx <= R; dx++) for (int dz = -R; dz <= R; dz++) {
                double d = Math.hypot(dx, dz);
                if (d > radius || d < 0.5 || r.nextDouble() < 0.18) continue;
                int x = ax + dx, z = az + dz, y = c.ground(x, z);
                if (c.get(x, y, z).is(Blocks.GRASS_BLOCK) || c.get(x, y, z).is(Blocks.DIRT) || c.get(x, y, z).is(Blocks.PODZOL)) {
                    c.set(x, y, z, p);
                    if (c.get(x, y + 1, z).canBeReplaced()) c.set(x, y + 1, z, Blocks.AIR.defaultBlockState());
                }
            }
            int y = c.ground(ax, az);
            c.set(ax, y + 1, az, Blocks.CAMPFIRE.defaultBlockState().setValue(BlockStateProperties.LIT, r.nextDouble() < lit));
        }
    }

    /** Logs laid as seats round the centre, each lying along the circle. */
    static final class LogSeats implements Piece {
        final double[] count;
        final double distance, offset;
        final int length;
        final String block;

        LogSeats(JsonObject o) {
            count = range(o, "count", 3, 4);
            distance = num(o, "distance", 3);
            length = (int) num(o, "length", 3);
            offset = num(o, "offset", 0);
            block = str(o, "block", "$log");
        }

        public void place(DressCtx c, int index) {
            int[] at = c.anchor(offset);
            int ax = at[0], az = at[1];
            if (!c.inChunk(ax, az)) return;
            SplittableRandom r = c.rng(index);
            int n = roll(r, count);
            double start = r.nextDouble() * Math.PI * 2;
            for (int i = 0; i < n; i++) {
                double a = start + i * Math.PI * 2 / n + (r.nextDouble() - 0.5) * 0.4;
                int cx = ax + (int) Math.round(Math.cos(a) * distance), cz = az + (int) Math.round(Math.sin(a) * distance);
                boolean alongX = Math.abs(Math.sin(a)) > Math.abs(Math.cos(a)); // tangent to the circle
                BlockState s = axis(c.block(block), alongX);
                for (int k = -(length / 2); k < length - length / 2; k++) {
                    int x = cx + (alongX ? k : 0), z = cz + (alongX ? 0 : k);
                    if (!c.dry(x, z)) continue;
                    int y = c.ground(x, z) + 1;
                    c.place(x, y, z, s);
                }
            }
        }
    }

    /** An A-frame shelter some way off the centre, open at the front. */
    static final class Tent implements Piece {
        final double[] distance;
        final int length;
        final String block;

        Tent(JsonObject o) {
            distance = range(o, "distance", 5, 7);
            length = (int) num(o, "length", 4);
            block = str(o, "block", "$canvas");
        }

        public void place(DressCtx c, int index) {
            SplittableRandom r = c.rng(index);
            double a = r.nextDouble() * Math.PI * 2, d = rollD(r, distance);
            int ax = (int) Math.floor(c.region.x() + Math.cos(a) * d), az = (int) Math.floor(c.region.z() + Math.sin(a) * d);
            if (!c.inChunk(ax, az) || !c.dry(ax, az)) return;
            boolean alongX = r.nextBoolean();
            BlockState s = c.block(block);
            int y = c.ground(ax, az);
            for (int k = 0; k < length; k++) {
                int px = ax + (alongX ? k : 0), pz = az + (alongX ? 0 : k);
                int sx = alongX ? 0 : 1, sz = alongX ? 1 : 0;
                c.place(px - sx, y + 1, pz - sz, s);
                c.place(px + sx, y + 1, pz + sz, s);
                c.place(px, y + 2, pz, s);
                if (k == length - 1) c.place(px, y + 1, pz, s); // the closed back
                c.support(px - sx, y + 1, pz - sz, Blocks.DIRT.defaultBlockState(), 2);
                c.support(px + sx, y + 1, pz + sz, Blocks.DIRT.defaultBlockState(), 2);
            }
        }
    }

    /** A few single blocks round the centre: a barrel, a hay bale, a log on end. */
    static final class Props implements Piece {
        final List<String> blocks;
        final double[] count, distance;

        Props(JsonObject o) {
            blocks = strs(o, "blocks", List.of("minecraft:barrel"));
            count = range(o, "count", 2, 3);
            distance = range(o, "distance", 3, 6);
        }

        public void place(DressCtx c, int index) {
            SplittableRandom r = c.rng(index);
            int n = roll(r, count);
            for (int i = 0; i < n; i++) {
                double a = r.nextDouble() * Math.PI * 2, d = rollD(r, distance);
                String b = blocks.get(r.nextInt(blocks.size()));
                int x = (int) Math.floor(c.region.x() + Math.cos(a) * d), z = (int) Math.floor(c.region.z() + Math.sin(a) * d);
                if (!c.inChunk(x, z) || !c.dry(x, z)) continue;
                c.place(x, c.ground(x, z) + 1, z, c.block(b));
            }
        }
    }

    /** Stumps of the local wood, one or two high, some with a slab on top. */
    static final class Stumps implements Piece {
        final double[] count, height;
        final double within;
        final String block;

        Stumps(JsonObject o) {
            count = range(o, "count", 4, 7);
            height = range(o, "height", 1, 2);
            within = num(o, "within", 0.8);
            block = str(o, "block", "$log");
        }

        public void place(DressCtx c, int index) {
            SplittableRandom r = c.rng(index);
            int n = roll(r, count);
            for (int i = 0; i < n; i++) {
                int[] p = c.scatter(r, within);
                int h = roll(r, height);
                boolean slab = r.nextDouble() < 0.2;
                if (!c.inChunk(p[0], p[1]) || !c.dry(p[0], p[1])) continue;
                int y = c.ground(p[0], p[1]);
                for (int k = 1; k <= h; k++) c.place(p[0], y + k, p[1], c.block(block));
                if (slab) c.place(p[0], y + h + 1, p[1], c.block("$slab"));
            }
        }
    }

    /** Logs stacked in a pile, lying the same way. */
    static final class LogPile implements Piece {
        final int length, width, height;
        final double within;
        final String block;

        LogPile(JsonObject o) {
            length = (int) num(o, "length", 4);
            width = (int) num(o, "width", 3);
            height = (int) num(o, "height", 2);
            within = num(o, "within", 0.6);
            block = str(o, "block", "$log");
        }

        public void place(DressCtx c, int index) {
            SplittableRandom r = c.rng(index);
            int[] p = c.scatter(r, within);
            if (!c.inChunk(p[0], p[1]) || !c.dry(p[0], p[1])) return;
            boolean alongX = r.nextBoolean();
            BlockState s = axis(c.block(block), alongX);
            int y = c.ground(p[0], p[1]);
            for (int w = 0; w < width; w++) {
                int top = height - (w == 0 || w == width - 1 ? 1 : 0);
                for (int l = 0; l < length; l++) {
                    int x = p[0] + (alongX ? l : w), z = p[1] + (alongX ? w : l);
                    for (int h = 1; h <= top; h++) c.place(x, y + h, z, s);
                    c.support(x, y + 1, z, Blocks.DIRT.defaultBlockState(), 2);
                }
            }
        }
    }

    /** A huge trunk lying along the region, hollow at its heart, mossy on top, its root plate torn up at one end. */
    static final class FallenLog implements Piece {
        final double[] length;
        final String block;
        final boolean moss, roots, stump;

        FallenLog(JsonObject o) {
            length = range(o, "length", 18, 26);
            block = str(o, "block", "$log");
            moss = !o.has("moss") || o.get("moss").getAsBoolean();
            roots = !o.has("roots") || o.get("roots").getAsBoolean();
            stump = !o.has("stump") || o.get("stump").getAsBoolean();
        }

        public void place(DressCtx c, int index) {
            int ax = (int) Math.floor(c.region.x()), az = (int) Math.floor(c.region.z());
            if (!c.inChunk(ax, az) || !c.dry(ax, az)) return;
            SplittableRandom r = c.rng(index);
            int len = Math.min(28, roll(r, length)), half = len / 2;
            boolean alongX = Math.abs(Math.cos(c.region.angle())) >= Math.abs(Math.sin(c.region.angle()));
            BlockState log = axis(c.block(block), alongX);
            int y0 = c.ground(ax, az) + 2;
            for (int k = -half; k <= half; k++) {
                for (int a = -1; a <= 1; a++) for (int b = -1; b <= 1; b++) {
                    if (a == 0 && b == 0 && Math.abs(k) < half - 2) continue; // the hollow heart
                    if (Math.abs(a) == 1 && Math.abs(b) == 1 && r.nextDouble() < 0.35) continue; // rounder
                    int x = ax + (alongX ? k : a), z = az + (alongX ? a : k);
                    c.set(x, y0 + b, z, log);
                }
                int x = ax + (alongX ? k : 0), z = az + (alongX ? 0 : k);
                if (moss && r.nextDouble() < 0.7) c.place(x, y0 + 2, z, r.nextDouble() < 0.35 ? Blocks.MOSS_BLOCK.defaultBlockState() : Blocks.MOSS_CARPET.defaultBlockState());
                for (int a = -1; a <= 1; a++) c.support(ax + (alongX ? k : a), y0 - 1, az + (alongX ? a : k), Blocks.DIRT.defaultBlockState(), 3);
            }
            if (roots) {
                int ex = ax + (alongX ? half + 1 : 0), ez = az + (alongX ? 0 : half + 1);
                for (int a = -3; a <= 3; a++) for (int b = -3; b <= 3; b++) {
                    if (Math.hypot(a, b) > 3.3) continue;
                    c.set(ex + (alongX ? 0 : a), y0 + b, ez + (alongX ? a : 0), r.nextDouble() < 0.4 ? Blocks.ROOTED_DIRT.defaultBlockState() : Blocks.DIRT.defaultBlockState());
                }
            }
            if (stump) {
                int sx = ax - (alongX ? half + 3 : 0), sz = az - (alongX ? 0 : half + 3);
                int y = c.ground(sx, sz);
                BlockState up = c.block(block);
                for (int a = -1; a <= 1; a++) for (int b = -1; b <= 1; b++) for (int h = 1; h <= 2; h++) {
                    if (h == 2 && r.nextDouble() < 0.5) continue;
                    c.place(sx + a, y + h, sz + b, up);
                }
            }
        }
    }

    /** A ring of mushrooms on dark soil, a few flowers inside, and maybe one huge mushroom beside it. */
    static final class FairyRing implements Piece {
        final double[] radius;
        final List<String> mushrooms, inner;
        final String huge;

        FairyRing(JsonObject o) {
            radius = range(o, "radius", 4, 6);
            mushrooms = strs(o, "mushrooms", List.of("minecraft:red_mushroom", "minecraft:brown_mushroom"));
            inner = strs(o, "inner", List.of("minecraft:mycelium", "minecraft:podzol"));
            huge = str(o, "huge", "minecraft:huge_brown_mushroom");
        }

        public void place(DressCtx c, int index) {
            int ax = (int) Math.floor(c.region.x()), az = (int) Math.floor(c.region.z());
            if (!c.inChunk(ax, az)) return;
            SplittableRandom r = c.rng(index);
            double R = rollD(r, radius);
            int n = (int) Math.round(R * 4.2);
            for (int i = 0; i < n; i++) {
                double a = i * Math.PI * 2 / n;
                int x = ax + (int) Math.round(Math.cos(a) * R), z = az + (int) Math.round(Math.sin(a) * R);
                if (!c.dry(x, z)) continue;
                int y = c.ground(x, z);
                if (!soil(c.get(x, y, z))) continue;
                c.set(x, y, z, Blocks.PODZOL.defaultBlockState()); // mushrooms keep on podzol in daylight
                c.place(x, y + 1, z, c.block(mushrooms.get(r.nextInt(mushrooms.size()))));
            }
            int Ri = (int) Math.floor(R - 1);
            for (int dx = -Ri; dx <= Ri; dx++) for (int dz = -Ri; dz <= Ri; dz++) {
                if (Math.hypot(dx, dz) > R - 1.2 || r.nextDouble() > 0.35) continue;
                int x = ax + dx, z = az + dz;
                if (!c.dry(x, z)) continue;
                int y = c.ground(x, z);
                if (c.get(x, y, z).is(Blocks.GRASS_BLOCK)) c.set(x, y, z, c.block(inner.get(r.nextInt(inner.size()))));
            }
            if (!huge.isEmpty()) {
                double a = r.nextDouble() * Math.PI * 2;
                int hx = ax + (int) Math.round(Math.cos(a) * (R + 4)), hz = az + (int) Math.round(Math.sin(a) * (R + 4));
                if (c.dry(hx, hz)) { // within R + 4 (at most 10) of the anchor: still in the chunks this one may write to
                    int y = c.ground(hx, hz);
                    c.set(hx, y, hz, Blocks.PODZOL.defaultBlockState());
                    Feature.placeConfigured(c, huge, hx, y + 1, hz, r.nextLong());
                }
            }
        }
    }

    /** The ribs of something enormous arching out of the ground, its spine sagging at the tail, its skull half buried. */
    static final class Ribcage implements Piece {
        final double[] length;
        final String block, sink;

        Ribcage(JsonObject o) {
            length = range(o, "length", 14, 18);
            block = str(o, "block", "minecraft:bone_block");
            sink = str(o, "sink", "minecraft:coarse_dirt");
        }

        public void place(DressCtx c, int index) {
            int ax = (int) Math.floor(c.region.x()), az = (int) Math.floor(c.region.z());
            if (!c.inChunk(ax, az) || !c.dry(ax, az)) return;
            SplittableRandom r = c.rng(index);
            int len = Math.min(24, roll(r, length)), half = len / 2;
            boolean alongX = Math.abs(Math.cos(c.region.angle())) >= Math.abs(Math.sin(c.region.angle()));
            BlockState bone = c.block(block), spineBone = axis(bone, alongX);
            int g = c.ground(ax, az), top = g + 6;
            for (int k = -half; k <= half - 3; k++) {
                int y = top - (k < -half + 4 ? (int) Math.round((-half + 4 - k) * 1.3) : 0);
                if (y <= g) continue;
                c.set(ax + (alongX ? k : 0), y, az + (alongX ? 0 : k), spineBone);
            }
            for (int k = -half + 5; k <= half - 4; k += 2) {
                int reach = k > half - 6 ? 4 : 5;
                for (int side = -1; side <= 1; side += 2) {
                    for (double t = 0; t <= 1.0001; t += 0.05) {
                        int w = side * (int) Math.round(reach * Math.sin(t * Math.PI * 0.62)), y = top - (int) Math.round((top - g + 1) * t * t);
                        c.set(ax + (alongX ? k : w), y, az + (alongX ? w : k), bone);
                    }
                }
            }
            int sx = ax + (alongX ? half - 1 : 0), sz = az + (alongX ? 0 : half - 1); // the skull, half sunk
            for (int a = -1; a <= 1; a++) for (int b = 0; b <= 2; b++) for (int d = -1; d <= 2; d++) {
                if (b == 2 && d == 2) continue;
                c.set(sx + (alongX ? d : a), g + b, sz + (alongX ? a : d), bone);
            }
            c.set(sx + (alongX ? 1 : -1), g + 1, sz + (alongX ? -1 : 1), Blocks.AIR.defaultBlockState()); // eye sockets
            c.set(sx + (alongX ? 1 : 1), g + 1, sz + (alongX ? 1 : 1), Blocks.AIR.defaultBlockState());
            BlockState sk = c.block(sink);
            for (int dx = -half; dx <= half; dx++) for (int dz = -5; dz <= 5; dz++) {
                if (r.nextDouble() > 0.25) continue;
                int x = ax + (alongX ? dx : dz), z = az + (alongX ? dz : dx), y = c.ground(x, z);
                if (soil(c.get(x, y, z))) c.set(x, y, z, sk);
            }
        }
    }

    /** The broken walls of a small roofless house: mossy, cracked, vine-hung, a doorway, leaf litter, a fallen pillar. */
    static final class Ruin implements Piece {
        final double[] size;
        final List<String> blocks;
        final boolean vines;
        final String floor;

        Ruin(JsonObject o) {
            size = range(o, "size", 7, 9);
            blocks = strs(o, "blocks", List.of("minecraft:stone_bricks", "minecraft:mossy_stone_bricks", "minecraft:cracked_stone_bricks"));
            vines = !o.has("vines") || o.get("vines").getAsBoolean();
            floor = str(o, "floor", "minecraft:moss_carpet");
        }

        public void place(DressCtx c, int index) {
            int ax = (int) Math.floor(c.region.x()), az = (int) Math.floor(c.region.z());
            if (!c.inChunk(ax, az) || !c.dry(ax, az)) return;
            SplittableRandom r = c.rng(index);
            int w = roll(r, size) / 2, d = Math.max(2, w - 1);
            int base = c.ground(ax, az);
            int door = r.nextInt(4);
            for (int dx = -w; dx <= w; dx++) for (int dz = -d; dz <= d; dz++) {
                int x = ax + dx, z = az + dz;
                boolean edge = Math.abs(dx) == w || Math.abs(dz) == d;
                if (!edge) {
                    if (r.nextDouble() < 0.55) c.place(x, c.ground(x, z) + 1, z, c.block(floor));
                    continue;
                }
                boolean isDoor = switch (door) {
                    case 0 -> dz == d && Math.abs(dx) <= 0;
                    case 1 -> dz == -d && Math.abs(dx) <= 0;
                    case 2 -> dx == w && Math.abs(dz) <= 0;
                    default -> dx == -w && Math.abs(dz) <= 0;
                };
                if (isDoor) continue;
                // Higher at one corner, crumbling away from it.
                double fall = (dx + w) / (2.0 * w);
                int h = Math.max(1, (int) Math.round(5 - r.nextDouble() * 2 - fall * 3));
                for (int k = 0; k <= h; k++) c.set(x, base + k, z, c.block(blocks.get(r.nextInt(blocks.size()))));
                c.support(x, base, z, Blocks.STONE.defaultBlockState(), 4);
                if (vines && h >= 3 && r.nextDouble() < 0.35) {
                    Direction out = Math.abs(dx) == w ? (dx > 0 ? Direction.EAST : Direction.WEST) : (dz > 0 ? Direction.SOUTH : Direction.NORTH);
                    for (int k = h; k >= 1; k--) {
                        int vx = x + out.getStepX(), vz = z + out.getStepZ();
                        if (!c.get(vx, base + k, vz).isAir()) break;
                        c.set(vx, base + k, vz, Blocks.VINE.defaultBlockState().setValue(VineBlock.getPropertyForFace(out.getOpposite()), true));
                    }
                }
            }
            // A fallen pillar outside the walls.
            boolean alongX = r.nextBoolean();
            int px = ax + (alongX ? -w - 3 : w + 2), pz = az + (alongX ? d + 2 : -d - 3);
            for (int k = 0; k < 3; k++) {
                int x = px + (alongX ? k : 0), z = pz + (alongX ? 0 : k);
                if (c.dry(x, z)) c.place(x, c.ground(x, z) + 1, z, c.block(blocks.get(0)));
            }
        }
    }

    /** Boulders of one to three blocks across, some with moss on top. */
    static final class Boulders implements Piece {
        final double[] count, size;
        final List<String> blocks;
        final double moss, within;

        Boulders(JsonObject o) {
            count = range(o, "count", 6, 12);
            size = range(o, "size", 1, 3);
            blocks = strs(o, "blocks", List.of("minecraft:stone", "minecraft:andesite", "minecraft:mossy_cobblestone", "minecraft:cobblestone"));
            moss = num(o, "moss", 0.5);
            within = num(o, "within", 0.9);
        }

        public void place(DressCtx c, int index) {
            SplittableRandom r = c.rng(index);
            int n = roll(r, count);
            for (int i = 0; i < n; i++) {
                int[] p = c.scatter(r, within);
                double rad = rollD(r, size) / 2 + 0.3;
                String b = blocks.get(r.nextInt(blocks.size()));
                boolean mossy = r.nextDouble() < moss;
                long shape = r.nextLong();
                if (!c.inChunk(p[0], p[1]) || !c.dry(p[0], p[1])) continue;
                SplittableRandom sr = new SplittableRandom(shape);
                int y0 = c.ground(p[0], p[1]), R = (int) Math.ceil(rad);
                for (int a = -R; a <= R; a++) for (int e = -R; e <= R; e++) for (int h = 0; h <= 2 * R; h++) {
                    double d = Math.sqrt(a * a + e * e + (h - rad * 0.6) * (h - rad * 0.6));
                    if (d > rad + (sr.nextDouble() - 0.5) * 0.6) continue;
                    c.set(p[0] + a, y0 + h, p[1] + e, c.block(b));
                }
                if (mossy) {
                    int top = y0 + (int) Math.round(rad * 1.6);
                    while (top > y0 && c.get(p[0], top, p[1]).isAir()) top--;
                    c.place(p[0], top + 1, p[1], Blocks.MOSS_CARPET.defaultBlockState());
                }
            }
        }
    }

    /** A configured feature (a tree, a huge mushroom) at the centre, scattered, or round a ring. */
    static final class Feature implements Piece {
        final String feature, at;
        final double[] count;
        final double within;

        Feature(JsonObject o) {
            feature = str(o, "feature", "minecraft:oak");
            at = str(o, "at", "scatter");
            count = range(o, "count", 1, 1);
            within = num(o, "within", 0.8);
        }

        public void place(DressCtx c, int index) {
            SplittableRandom r = c.rng(index);
            int n = roll(r, count);
            double start = r.nextDouble() * Math.PI * 2;
            for (int i = 0; i < n; i++) {
                int[] p = switch (at) {
                    case "center" -> new int[] {(int) Math.floor(c.region.x()), (int) Math.floor(c.region.z())};
                    case "ring" -> c.point(start + i * Math.PI * 2 / n, within);
                    default -> c.scatter(r, within);
                };
                long seed = r.nextLong();
                if (!c.inChunk(p[0], p[1]) || !c.dry(p[0], p[1])) continue;
                placeConfigured(c, feature, p[0], c.ground(p[0], p[1]) + 1, p[1], seed);
            }
        }

        static void placeConfigured(DressCtx c, String id, int x, int y, int z, long seed) {
            ConfiguredFeature<?, ?> f = c.level.registryAccess().registryOrThrow(Registries.CONFIGURED_FEATURE).get(ResourceLocation.parse(id));
            if (f == null) {
                GrandAtlas.LOG.warn("Grand Atlas region dressing: no configured feature {}", id);
                return;
            }
            Dressing.PLACING.set(Boolean.TRUE); // our own trees ignore the clearing rule
            try {
                f.place(c.level, c.generator, RandomSource.create(seed), new net.minecraft.core.BlockPos(x, y, z));
            } finally {
                Dressing.PLACING.remove();
            }
        }
    }

    // ---------- spreads

    /** Repaints patches of the ground's top block (smooth noise, so patches, not confetti). */
    static final class Ground implements Piece {
        final String block;
        final double scale, threshold, within;
        final List<String> on;

        Ground(JsonObject o) {
            block = str(o, "block", "minecraft:coarse_dirt");
            scale = num(o, "scale", 4);
            threshold = num(o, "threshold", 0.6);
            within = num(o, "within", 0.9);
            on = strs(o, "on", List.of("minecraft:grass_block", "minecraft:dirt", "minecraft:podzol", "minecraft:sand", "minecraft:coarse_dirt"));
        }

        public void place(DressCtx c, int index) {
            BlockState b = c.block(block);
            List<BlockState> ok = on.stream().map(c::block).toList();
            for (int dz = 0; dz < 16; dz++) for (int dx = 0; dx < 16; dx++) {
                int x = c.x0 + dx, z = c.z0 + dz;
                if (c.region.inside(x + 0.5, z + 0.5) > within) continue;
                if (noise(c.region.seed() ^ index, x, z, scale) < threshold) continue;
                int y = c.ground(x, z);
                BlockState here = c.get(x, y, z);
                if (ok.stream().anyMatch(s -> s.getBlock() == here.getBlock()) && c.dry(x, z)) c.set(x, y, z, b);
            }
        }
    }

    /** Plants scattered over the footprint (or a ring of it), by weight, where they can grow. */
    static final class Plants implements Piece {
        final List<String> blocks;
        final double[] weights;
        final double density, inner, outer;

        Plants(JsonObject o) {
            List<String> b = new ArrayList<>();
            List<Double> w = new ArrayList<>();
            for (JsonElement e : o.getAsJsonArray("blocks")) {
                if (e.isJsonObject()) {
                    b.add(e.getAsJsonObject().get("block").getAsString());
                    w.add(num(e.getAsJsonObject(), "weight", 1));
                } else {
                    b.add(e.getAsString());
                    w.add(1.0);
                }
            }
            blocks = b;
            weights = w.stream().mapToDouble(Double::doubleValue).toArray();
            density = num(o, "density", 0.1);
            double[] ring = range(o, "ring", 0, 1);
            inner = ring[0];
            outer = ring[1];
        }

        public void place(DressCtx c, int index) {
            double total = 0;
            for (double w : weights) total += w;
            for (int dz = 0; dz < 16; dz++) for (int dx = 0; dx < 16; dx++) {
                int x = c.x0 + dx, z = c.z0 + dz;
                double in = c.region.inside(x + 0.5, z + 0.5);
                if (in > outer || in < inner) continue;
                long h = com.seaweed.grandatlas.core.noise.GradientNoise.hash(c.region.seed() ^ (index * 0x51L), x, z);
                double u = (h >>> 11) * 0x1.0p-53;
                if (u >= density) continue;
                double pick = ((h >>> 3) & 0xFFFF) / 65536.0 * total;
                int k = 0;
                while (k < weights.length - 1 && pick >= weights[k]) pick -= weights[k++];
                if (!c.dry(x, z)) continue;
                int y = c.ground(x, z) + 1;
                BlockState s = c.block(blocks.get(k));
                if (s.hasProperty(BlockStateProperties.AGE_3)) s = s.setValue(BlockStateProperties.AGE_3, 3); // ripe berries
                if (!c.get(x, y, z).isAir() && !c.get(x, y, z).canBeReplaced()) continue;
                if (!s.canSurvive(c.level, new net.minecraft.core.BlockPos(x, y, z))) continue;
                if (s.hasProperty(BlockStateProperties.DOUBLE_BLOCK_HALF)) {
                    if (!c.get(x, y + 1, z).isAir()) continue;
                    c.set(x, y, z, s);
                    c.set(x, y + 1, z, s.setValue(BlockStateProperties.DOUBLE_BLOCK_HALF, net.minecraft.world.level.block.state.properties.DoubleBlockHalf.UPPER));
                } else {
                    c.set(x, y, z, s);
                }
            }
        }
    }

    /** Drifts of one flower each, the way meadows grow: each column takes the flower of the nearest drift. */
    static final class Drifts implements Piece {
        final List<String> flowers;
        final double[] count, radius;
        final double density;

        Drifts(JsonObject o) {
            flowers = strs(o, "flowers", List.of("minecraft:cornflower", "minecraft:oxeye_daisy", "minecraft:poppy", "minecraft:allium"));
            count = range(o, "count", 4, 5);
            radius = range(o, "radius", 5, 8);
            density = num(o, "density", 0.6);
        }

        public void place(DressCtx c, int index) {
            SplittableRandom r = c.rng(index);
            int n = roll(r, count);
            double[][] drift = new double[n][];
            for (int i = 0; i < n; i++) {
                int[] p = c.scatter(r, 0.65);
                drift[i] = new double[] {p[0], p[1], rollD(r, radius), r.nextInt(flowers.size())};
            }
            for (int dz = 0; dz < 16; dz++) for (int dx = 0; dx < 16; dx++) {
                int x = c.x0 + dx, z = c.z0 + dz;
                if (c.region.inside(x + 0.5, z + 0.5) > 1) continue;
                double best = Double.MAX_VALUE;
                int pick = -1;
                for (double[] d : drift) {
                    double e = Math.hypot(x - d[0], z - d[1]) / d[2] + noise(c.region.seed() ^ 0xD1F7L, x, z, 3) * 0.35;
                    if (e < best) {
                        best = e;
                        pick = (int) d[3];
                    }
                }
                long h = com.seaweed.grandatlas.core.noise.GradientNoise.hash(c.region.seed() ^ (index * 0x77L), x, z);
                double u = (h >>> 11) * 0x1.0p-53;
                if (pick < 0 || best > 1 || u > density * (1.15 - best)) continue;
                if (!c.dry(x, z)) continue;
                int y = c.ground(x, z) + 1;
                BlockState s = c.block(flowers.get(pick));
                if ((c.get(x, y, z).isAir() || c.get(x, y, z).canBeReplaced()) && s.canSurvive(c.level, new net.minecraft.core.BlockPos(x, y, z))) c.set(x, y, z, s);
            }
        }
    }

    /** Smooth value noise in 0..1. */
    static double noise(long seed, int x, int z, double scale) {
        return 0.5 + 0.5 * com.seaweed.grandatlas.core.noise.GradientNoise.noise2(seed, x / scale, z / scale);
    }
}
