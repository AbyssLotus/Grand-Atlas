package com.seaweed.grandatlas.core.preview;

import com.seaweed.grandatlas.core.AtlasCore;
import com.seaweed.grandatlas.core.BiomeKind;
import com.seaweed.grandatlas.core.ColumnSample;
import com.seaweed.grandatlas.core.FloorSpec;
import com.seaweed.grandatlas.core.theme.TestThemes;
import com.seaweed.grandatlas.core.theme.ThemeField;
import com.seaweed.grandatlas.core.world.WorldField;
import java.awt.image.BufferedImage;
import java.io.File;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.Map;
import java.util.TreeMap;
import java.util.concurrent.atomic.AtomicLong;
import java.util.stream.IntStream;

/**
 * The T1 themes (docs/THEMES.md) in an ordinary world: how much land they cover, what biomes end up in
 * each against the world at large, and a PNG of the biomes with the themes' rims drawn over them.
 *
 * <pre>gradlew themeProbe -Pargs="[seed=N] [half=20000] [png]"</pre>
 */
public final class ThemeProbe {
    private ThemeProbe() {}

    public static void main(String[] args) throws Exception {
        long seed = -2953816398943392853L;
        int halfArg = 20000;
        String png = null;
        String at = null;
        for (String a : args) {
            if (a.startsWith("at=")) at = a.substring(3);
            else if (a.startsWith("seed=")) seed = Long.parseLong(a.substring(5));
            else if (a.startsWith("half=")) halfArg = Integer.parseInt(a.substring(5));
            else png = a;
        }
        final int half = halfArg;
        if (at != null) { // at=x,z: the theme there, and the nearest theme of each kind
            String[] xz = at.split(",");
            double ax = Double.parseDouble(xz[0]), az = Double.parseDouble(xz[1]);
            ThemeField f = new AtlasCore(seed, FloorSpec.NONE.withThemes(TestThemes.spec())).world().themes();
            ThemeField.Hit h = f.at(ax, az);
            System.out.println(h == null ? "no theme at " + at : h.theme().def().id() + " pull " + h.weight() + " centre " + (int) h.theme().x() + " " + (int) h.theme().z());
            for (int r = 0; r <= 3; r++) for (int j = -r; j <= r; j++) for (int i = -r; i <= r; i++) {
                if (Math.max(Math.abs(i), Math.abs(j)) != r) continue;
                ThemeField.Theme t = f.cell((int) Math.floor(ax / 5000) + i, (int) Math.floor(az / 5000) + j);
                if (t != null) System.out.printf("  %s centre %.0f %.0f (%.0f blocks)%n", t.def().id(), t.x(), t.z(), Math.hypot(t.x() - ax, t.z() - az));
            }
            return;
        }
        AtlasCore plain = new AtlasCore(seed);
        AtlasCore themed = new AtlasCore(seed, FloorSpec.NONE.withThemes(TestThemes.spec()));
        WorldField wf = themed.world();
        ThemeField tf = wf.themes();
        // Coverage on a 64-block grid (the world layer only: cheap).
        int step = 64, n = 2 * half / step;
        long land = 0, inside = 0, core = 0;
        Map<String, long[]> per = new TreeMap<>();
        for (int j = 0; j < n; j++) for (int i = 0; i < n; i++) {
            double x = -half + i * step, z = -half + j * step;
            if (wf.at(x, z).isOcean()) continue;
            land++;
            ThemeField.Hit h = tf.at(x, z);
            if (h == null) continue;
            if (h.weight() > 0) inside++;
            if (h.weight() >= 0.5) core++;
            per.computeIfAbsent(h.theme().def().id(), k -> new long[1])[0]++;
        }
        System.out.printf("seed %d, %d km square: land themed %.1f%% (pull >= 0.5: %.1f%%)%n", seed, 2 * half / 1000, 100.0 * inside / land, 100.0 * core / land);
        for (var e : per.entrySet()) System.out.printf("  %s %.1f%% of land%n", e.getKey(), 100.0 * e.getValue()[0] / land);
        // Themes laid out: count and sizes.
        double cell = tf.spec().cell();
        Map<String, double[]> sizes = new TreeMap<>();
        for (int j = (int) Math.floor(-half / cell); j <= half / cell; j++) for (int i = (int) Math.floor(-half / cell); i <= half / cell; i++) {
            ThemeField.Theme t = tf.cell(i, j);
            if (t == null) continue;
            double[] s = sizes.computeIfAbsent(t.def().id(), k -> new double[3]);
            s[0]++;
            s[1] += 2 * t.a();
            s[2] += 2 * t.b();
        }
        for (var e : sizes.entrySet()) System.out.printf("  %s: %d themes, on average %.1f x %.1f km%n", e.getKey(), (int) e.getValue()[0],
                e.getValue()[1] / e.getValue()[0] / 1000, e.getValue()[2] / e.getValue()[0] / 1000);
        // Biomes in each theme's heart (pull >= 0.7) against the land outside themes, on a 192-block grid.
        int bs = 192, bn = 2 * half / bs;
        Map<String, Map<BiomeKind, AtomicLong>> by = new HashMap<>();
        Map<String, AtomicLong> tot = new HashMap<>();
        long t0 = System.nanoTime();
        IntStream.range(0, bn * bn).parallel().forEach(k -> {
            double x = -half + (k % bn) * bs, z = -half + (k / bn) * bs;
            ThemeField.Hit h = tf.at(x, z);
            String key = h != null && h.weight() >= 0.7 ? h.theme().def().id() : h == null ? "(no theme)" : null;
            if (key == null) return;
            ColumnSample c = themed.column((int) x, (int) z);
            if (c.isOcean()) return;
            synchronized (by) {
                by.computeIfAbsent(key, q -> new EnumMap<>(BiomeKind.class)).computeIfAbsent(c.biome(), q -> new AtomicLong()).incrementAndGet();
                tot.computeIfAbsent(key, q -> new AtomicLong()).incrementAndGet();
            }
        });
        for (String key : new TreeMap<>(by).keySet()) {
            long all = tot.get(key).get();
            StringBuilder b = new StringBuilder();
            by.get(key).entrySet().stream().sorted((p, q) -> Long.compare(q.getValue().get(), p.getValue().get())).limit(9)
                    .forEach(e -> b.append(String.format(" %s %.0f%%,", e.getKey().name().toLowerCase(), 100.0 * e.getValue().get() / all)));
            System.out.printf("  %s (%d land samples):%s%n", key, all, b);
        }
        System.out.printf("  (biome pass %.1f s)%n", (System.nanoTime() - t0) / 1e9);
        // Same seed with no themes: the land outside every theme must not have changed.
        int diff = 0, checked = 0;
        for (int k = 0; k < 4000; k++) {
            double x = -half + ((k * 7919L) % (2L * half)), z = -half + ((k * 104729L) % (2L * half));
            if (tf.at(x, z) != null && tf.at(x, z).weight() > 0) continue;
            checked++;
            if (Double.compare(plain.world().at(x, z).temperature(), wf.at(x, z).temperature()) != 0) diff++;
        }
        System.out.printf("  outside themes: %d of %d sampled points differ from the unthemed world%n", diff, checked);
        if (png != null) {

            int sc = Math.max(16, 2 * half / 1600);
            int w = 2 * half / sc;
            BufferedImage img = new BufferedImage(w, w, BufferedImage.TYPE_INT_RGB);
            IntStream.range(0, w).parallel().forEach(j -> {
                for (int i = 0; i < w; i++) {
                    double x = -half + i * sc, z = -half + j * sc;
                    WorldField.Point p = wf.at(x, z);
                    int rgb;
                    if (p.isOcean()) rgb = p.temperature() < -0.45 ? 0x8fb4d8 : p.temperature() > 0.4 ? 0x2f8fbf : 0x2e5f9e;
                    else rgb = colour(Biome.of(p.temperature(), p.humidity()));
                    ThemeField.Hit h = tf.at(x, z);
                    if (h != null && h.weight() > 0 && h.weight() < 0.06) rgb = 0x000000;
                    else if (h != null && Math.abs(h.weight() - 0.999) < 0.0005) rgb = 0x202020;
                    img.setRGB(i, j, rgb);
                }
            });
            javax.imageio.ImageIO.write(img, "png", new File(png));
            System.out.println("  wrote " + png + " (" + sc + " blocks a pixel; black: theme rims)");
        }
    }

    /** The lowland climate table's rough cover, for the PNG. */
    enum Biome { SNOW, TAIGA, FOREST, PLAINS, SWAMP, SAVANNA, DESERT, JUNGLE;
        static Biome of(double t, double w) {
            if (t < -0.5) return SNOW;
            if (t < -0.15) return TAIGA;
            if (t < 0.4) return w < -0.58 ? PLAINS : w > 0.3 ? SWAMP : FOREST;
            if (w < 0) return DESERT;
            return w < 0.22 ? SAVANNA : JUNGLE;
        }
    }

    static int colour(Biome b) {
        return switch (b) {
            case SNOW -> 0xf2f5f8; case TAIGA -> 0x4f7d63; case FOREST -> 0x4f8a3a; case PLAINS -> 0x9bc06a; case SWAMP -> 0x4c6b48;
            case SAVANNA -> 0xbfae5a; case DESERT -> 0xe3cf8f; case JUNGLE -> 0x2c9a2c;
        };
    }
}
