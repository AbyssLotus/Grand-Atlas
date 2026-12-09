package com.seaweed.grandatlas.core.preview;

import com.seaweed.grandatlas.core.AtlasCore;
import com.seaweed.grandatlas.core.ColumnSample;
import com.seaweed.grandatlas.core.FloorSpec;
import com.seaweed.grandatlas.core.theme.RealmField;
import com.seaweed.grandatlas.core.theme.TestRealms;
import com.seaweed.grandatlas.core.theme.ThemeField;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.stream.IntStream;
import javax.imageio.ImageIO;

/**
 * The T2 realms (docs/THEMES.md) in an ordinary world, drawn by the real terrain core: how many there are,
 * which kinds, the flagship share, and for a few of them a hillshaded biome map of the whole realm with
 * every part's place and name, plus the same ground with realms off for comparison.
 *
 * <pre>gradlew realmProbe -Pargs="[seed=N] [half=60000] [maps=3] [kind=crownlands] [out=realm-maps]"</pre>
 */
public final class RealmProbe {
    private RealmProbe() {}

    public static void main(String[] args) throws Exception {
        long seed = -2953816398943392853L;
        int half = 60000, maps = 3;
        String kind = "crownlands", out = "realm-maps";
        boolean plain = true;
        for (String a : args) {
            if (a.startsWith("seed=")) seed = Long.parseLong(a.substring(5));
            else if (a.startsWith("half=")) half = Integer.parseInt(a.substring(5));
            else if (a.startsWith("maps=")) maps = Integer.parseInt(a.substring(5));
            else if (a.startsWith("kind=")) kind = a.substring(5);
            else if (a.startsWith("out=")) out = a.substring(4);
            else if (a.equals("noplain")) plain = false;
        }
        AtlasCore core = new AtlasCore(seed, FloorSpec.NONE.withThemes(TestRealms.withThemes()));
        ThemeField tf = core.world().themes();
        RealmField rf = tf.realms();
        double cell = rf.spec().cell();
        Map<String, int[]> count = new TreeMap<>();
        List<RealmField.Realm> found = new ArrayList<>();
        int squares = 0, flag = 0;
        for (int j = (int) Math.floor(-half / cell); j <= half / cell; j++) for (int i = (int) Math.floor(-half / cell); i <= half / cell; i++) {
            squares++;
            RealmField.Realm r = rf.cell(i, j);
            if (r == null) continue;
            count.computeIfAbsent(r.def().id(), k -> new int[1])[0]++;
            if (r.def().flagship()) flag++;
            found.add(r);
        }
        System.out.printf("seed %d, %d km square, %d realm squares of %.1f km: %d realms (one per %.0f km^2), %d flagships (%.0f%%)%n",
                seed, 2 * half / 1000, squares, cell / 1000, found.size(), squares * cell * cell / 1e6 / Math.max(1, found.size()),
                flag, 100.0 * flag / Math.max(1, found.size()));
        for (var e : count.entrySet()) System.out.printf("  %s: %d%n", e.getKey(), e.getValue()[0]);
        for (RealmField.Realm r : found) {
            StringBuilder b = new StringBuilder();
            for (RealmField.Placed p : r.parts()) b.append(String.format(" %s@%.0f,%.0f", p.def().id(), p.x(), p.z()));
            System.out.printf("  %s at %.0f %.0f, %.1f km:%s%n", r.def().id().replace("grandatlas:", ""), r.x(), r.z(), 2 * r.radius() / 1000, b);
        }
        // Coverage on a 256-block grid: realms vs land.
        long land = 0, inRealm = 0;
        for (int z = -half; z < half; z += 256) for (int x = -half; x < half; x += 256) {
            if (core.world().at(x, z).isOcean()) continue;
            land++;
            RealmField.Hit h = rf.at(x, z);
            if (h != null && h.weight() > 0) inRealm++;
        }
        System.out.printf("  land in a realm: %.1f%%%n", 100.0 * inRealm / Math.max(1, land));
        long[] band = new long[5];
        long all = 0;
        for (int z = -half; z < half; z += 512) for (int x = -half; x < half; x += 512) {
            double c = core.world().at(x, z).continentalness();
            all++;
            if (c >= -0.06) band[0]++;
            if (c >= 0.05) band[1]++;
            if (c >= 0.15) band[2]++;
            if (c >= 0.3) band[3]++;
        }
        System.out.printf("  continentalness >= -0.06 %.0f%%, >= 0.05 %.0f%%, >= 0.15 %.0f%%, >= 0.3 %.0f%%%n",
                100.0 * band[0] / all, 100.0 * band[1] / all, 100.0 * band[2] / all, 100.0 * band[3] / all);
        File dir = new File(out);
        dir.mkdirs();
        AtlasCore off = plain ? new AtlasCore(seed) : null;
        int n = 0;
        for (RealmField.Realm r : found) {
            if (n >= maps || !r.def().id().endsWith(kind)) continue;
            n++;
            String name = r.def().id().replace("grandatlas:", "") + "_" + (int) r.x() + "_" + (int) r.z();
            ImageIO.write(draw(core, r, true, false), "png", new File(dir, name + ".png"));
            ImageIO.write(draw(core, r, true, true), "png", new File(dir, name + "_relief.png"));
            if (off != null) ImageIO.write(draw(off, r, false, true), "png", new File(dir, name + "_without.png"));
            System.out.println("  wrote " + new File(dir, name + ".png").getPath());
        }
    }

    /** A hillshaded biome map of a realm and its margin, from the real core, with its parts marked. */
    static BufferedImage draw(AtlasCore core, RealmField.Realm r, boolean marks, boolean relief) {
        int px = 1000;
        double span = r.radius() * 2.7, scale = span / px;
        double x0 = r.x() - span / 2, z0 = r.z() - span / 2;
        ColumnSample[][] cols = new ColumnSample[px][px];
        IntStream.range(0, px).parallel().forEach(row -> {
            for (int col = 0; col < px; col++) cols[row][col] = core.sample(x0 + col * scale, z0 + row * scale);
        });
        BufferedImage img = new BufferedImage(px, px, BufferedImage.TYPE_INT_RGB);
        for (int row = 0; row < px; row++) for (int col = 0; col < px; col++) {
            ColumnSample c = cols[row][col];
            int rgb;
            if (c.isOcean()) rgb = Preview.water(c.height());
            else if (!Double.isNaN(c.water()) && c.water() > c.height()) rgb = 0x3F7FC8;
            else rgb = Preview.shadeRgb(relief ? Preview.hypsometric(c.height()) : c.biome().previewColor(),
                    Preview.hillshade(cols, row, col, (int) Math.max(1, Math.round(scale))));
            img.setRGB(col, row, rgb);
        }
        Graphics2D g = img.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        // The realm's rim, dashed.
        g.setColor(new Color(255, 255, 255, 170));
        g.setStroke(new BasicStroke(2f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND, 1f, new float[] {8f, 8f}, 0f));
        int[] xs = new int[180], zs = new int[180];
        for (int k = 0; k < 180; k++) {
            double a = k * Math.PI * 2 / 180;
            double lo = 0.5, hi = 1.5;
            for (int it = 0; it < 24; it++) { // the rim along this ray: where edge() reaches 1
                double m = (lo + hi) / 2;
                if (r.edge(r.x() + Math.cos(a) * r.radius() * m, r.z() + Math.sin(a) * r.radius() * m) < 1) lo = m; else hi = m;
            }
            xs[k] = (int) ((r.x() + Math.cos(a) * r.radius() * lo - x0) / scale);
            zs[k] = (int) ((r.z() + Math.sin(a) * r.radius() * lo - z0) / scale);
        }
        g.drawPolygon(xs, zs, 180);
        if (marks) {
            g.setFont(new Font(Font.SANS_SERIF, Font.BOLD, 15));
            for (RealmField.Placed p : r.parts()) {
                int cx = (int) ((p.x() - x0) / scale), cz = (int) ((p.z() - z0) / scale), rr = (int) (p.r() / scale);
                boolean fixed = p.def().fixed();
                g.setStroke(fixed ? new BasicStroke(2f) : new BasicStroke(2f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND, 1f, new float[] {5f, 5f}, 0f));
                g.setColor(new Color(255, 255, 255, 150));
                g.drawOval(cx - rr, cz - rr, 2 * rr, 2 * rr);
                String label = p.def().id() + (p.def().count() > 1 ? " " + (p.copy() + 1) : "");
                int w = g.getFontMetrics().stringWidth(label);
                g.setColor(new Color(20, 22, 20, 200));
                g.fillRoundRect(cx - w / 2 - 6, cz - 11, w + 12, 22, 8, 8);
                g.setColor(fixed ? new Color(255, 210, 87) : Color.WHITE);
                g.drawString(label, cx - w / 2, cz + 5);
            }
        }
        g.setFont(new Font(Font.SANS_SERIF, Font.BOLD, 16));
        g.setColor(new Color(20, 22, 20, 200));
        g.fillRoundRect(10, 10, 520, 28, 8, 8);
        g.setColor(Color.WHITE);
        g.drawString(String.format("%s%s%s, %.1f km, centre %.0f %.0f, north up", r.def().id().replace("grandatlas:", ""),
                marks ? "" : " (realms off)", relief ? " relief" : "", 2 * r.radius() / 1000, r.x(), r.z()), 18, 30);
        g.dispose();
        return img;
    }
}
