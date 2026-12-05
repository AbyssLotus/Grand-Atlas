package com.seaweed.grandatlas.core.preview;

import com.seaweed.grandatlas.core.AtlasCore;
import com.seaweed.grandatlas.core.ColumnSample;
import com.seaweed.grandatlas.core.Floor;
import com.seaweed.grandatlas.core.region.Region;
import com.seaweed.grandatlas.core.region.RegionMap;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.File;
import java.io.IOException;
import java.util.stream.IntStream;
import javax.imageio.ImageIO;

/**
 * A top-down picture of a region map (REG-35): the land shaded by height, water blue, past the rim
 * dark; each region filled and outlined in its type's colour (deeper ones drawn over their parents),
 * labelled with its type, and each socket a white dot. For the self-check probe and
 * {@code /grandatlas region map}.
 */
public final class RegionPng {
    private RegionPng() {}

    /** Draws the map over the core's land and writes it as a PNG. Returns the image's scale (blocks a pixel). */
    public static int write(AtlasCore core, RegionMap map, File out) throws IOException {
        Floor floor = core.floor();
        double r = floor.bounded() ? floor.radius() * 1.08 : 1024;
        double cx = floor.bounded() ? floor.centerX() : 0, cz = floor.bounded() ? floor.centerZ() : 0;
        return writeArea(core, java.util.List.of(map), cx, cz, r, out);
    }

    /**
     * Draws the regions of several maps (an endless world's areas) over the square of half-width
     * {@code r} round (cx, cz), with the areas' edges as faint lines. Returns the scale (blocks a pixel).
     */
    public static int writeArea(AtlasCore core, java.util.List<RegionMap> maps, double cx, double cz, double r, File out) throws IOException {
        Floor floor = core.floor();
        java.util.List<Region> regs = new java.util.ArrayList<>();
        java.util.List<RegionMap.Socket> socks = new java.util.ArrayList<>();
        for (RegionMap m : maps) {
            regs.addAll(m.regions());
            socks.addAll(m.sockets());
        }
        int scale = Math.max(1, (int) Math.ceil(2 * r / 1000));
        int size = (int) Math.ceil(2 * r / scale);
        double x0 = cx - r, z0 = cz - r;
        BufferedImage img = new BufferedImage(size, size, BufferedImage.TYPE_INT_RGB);
        // The land: heights first, then shaded over the floor's own range, lit from the north-west.
        double[] h = new double[size * size];
        boolean[] water = new boolean[size * size];
        IntStream.range(0, size).parallel().forEach(row -> {
            for (int col = 0; col < size; col++) {
                int x = (int) Math.floor(x0 + col * scale), z = (int) Math.floor(z0 + row * scale);
                int k = row * size + col;
                if (floor.outside(x, z)) {
                    h[k] = Double.NaN;
                    continue;
                }
                ColumnSample c = core.column(x, z);
                h[k] = c.height();
                water[k] = !Double.isNaN(c.water()) && c.water() > c.height() + 0.3 || c.isOcean();
            }
        });
        double[] sorted = java.util.Arrays.stream(h).filter(v -> !Double.isNaN(v)).sorted().toArray();
        double hLo = sorted.length == 0 ? 60 : sorted[(int) (sorted.length * 0.02)], hHi = sorted.length == 0 ? 300 : sorted[(int) (sorted.length * 0.98)];
        for (int row = 0; row < size; row++) {
            for (int col = 0; col < size; col++) {
                int k = row * size + col;
                int rgb;
                if (Double.isNaN(h[k])) rgb = 0x16181D;
                else if (water[k]) rgb = 0x3C78C8;
                else {
                    double t = Math.max(0, Math.min(1, (h[k] - hLo) / Math.max(1, hHi - hLo)));
                    double nw = row > 0 && col > 0 && !Double.isNaN(h[k - size - 1]) ? h[k] - h[k - size - 1] : 0;
                    double light = Math.max(-1, Math.min(1, nw / (2.0 * scale)));
                    int g = (int) Math.max(40, Math.min(240, 90 + 120 * t + 45 * light));
                    rgb = (g - 8) << 16 | g << 8 | Math.max(0, g - 22);
                }
                img.setRGB(col, row, rgb);
            }
        }
        Graphics2D g = img.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setFont(new Font(Font.SANS_SERIF, Font.BOLD, 11));
        if (!floor.bounded()) {
            // An endless world's areas: faint lines on their edges.
            int a = com.seaweed.grandatlas.core.region.RegionWorld.AREA;
            g.setColor(new Color(255, 255, 255, 70));
            for (double gx = Math.ceil(x0 / a) * a; gx <= x0 + size * scale; gx += a) g.drawLine((int) ((gx - x0) / scale), 0, (int) ((gx - x0) / scale), size);
            for (double gz = Math.ceil(z0 / a) * a; gz <= z0 + size * scale; gz += a) g.drawLine(0, (int) ((gz - z0) / scale), size, (int) ((gz - z0) / scale));
        }
        // A colour per type, evenly spaced round the wheel in id order; counts for the legend and labels.
        java.util.TreeMap<String, Integer> counts = new java.util.TreeMap<>();
        for (Region reg : regs) counts.merge(reg.def().id(), 1, Integer::sum);
        java.util.Map<String, Color> colours = new java.util.HashMap<>();
        int ti = 0;
        for (String id : counts.keySet()) colours.put(id, Color.getHSBColor((0.08f + ti++ * 0.618034f) % 1f, 0.85f, 1f));
        for (int depth = 0; depth <= 8; depth++) {
            for (Region reg : regs) {
                if (reg.depth() != depth) continue;
                Color base = colours.get(reg.def().id());
                int[] xs = new int[48], ys = new int[48];
                double c = Math.cos(reg.angle()), s = Math.sin(reg.angle());
                for (int k = 0; k < 48; k++) {
                    double t = k * 2 * Math.PI / 48;
                    // Walk out along the ray to the wobbled edge (inside() is 1 there).
                    double lo = 0, hi = 1.3;
                    for (int it = 0; it < 18; it++) {
                        double m = (lo + hi) / 2;
                        double lu = Math.cos(t) * reg.a() * m, lv = Math.sin(t) * reg.b() * m;
                        if (reg.inside(reg.x() + lu * c - lv * s, reg.z() + lu * s + lv * c) <= 1) lo = m;
                        else hi = m;
                    }
                    double lu = Math.cos(t) * reg.a() * lo, lv = Math.sin(t) * reg.b() * lo;
                    xs[k] = (int) Math.round((reg.x() + lu * c - lv * s - x0) / scale);
                    ys[k] = (int) Math.round((reg.z() + lu * s + lv * c - z0) / scale);
                }
                g.setColor(new Color(base.getRed(), base.getGreen(), base.getBlue(), reg.def().reserve() ? 40 : 90));
                g.fillPolygon(xs, ys, 48);
                g.setColor(base);
                g.setStroke(reg.closest() ? new BasicStroke(2, BasicStroke.CAP_BUTT, BasicStroke.JOIN_MITER, 1, new float[] {5, 4}, 0) : new BasicStroke(2));
                g.drawPolygon(xs, ys, 48);
            }
        }
        for (Region reg : regs) {
            if (counts.get(reg.def().id()) > 3) continue; // the common fill types go by the legend only
            String label = reg.def().id().substring(reg.def().id().indexOf(':') + 1);
            int px = (int) ((reg.x() - x0) / scale), py = (int) ((reg.z() - z0) / scale);
            g.setColor(Color.BLACK);
            g.drawString(label, px - g.getFontMetrics().stringWidth(label) / 2 + 1, py + 1);
            g.setColor(Color.WHITE);
            g.drawString(label, px - g.getFontMetrics().stringWidth(label) / 2, py);
        }
        for (RegionMap.Socket so : socks) {
            int px = (int) ((so.x() - x0) / scale), py = (int) ((so.z() - z0) / scale);
            g.setColor(Color.BLACK);
            g.fillOval(px - 4, py - 4, 8, 8);
            g.setColor(Color.WHITE);
            g.fillOval(px - 3, py - 3, 6, 6);
        }
        g.setColor(Color.WHITE);
        g.drawString(String.format("%d regions, %d sockets; %d blocks a pixel; dashed: closest fit", regs.size(), socks.size(), scale), 8, 16);
        int ly = 34;
        for (java.util.Map.Entry<String, Integer> e : counts.entrySet()) {
            g.setColor(colours.get(e.getKey()));
            g.fillRect(8, ly - 9, 10, 10);
            g.setColor(Color.WHITE);
            g.drawString(e.getKey() + "  x" + e.getValue(), 24, ly);
            ly += 15;
        }
        g.dispose();
        File dir = out.getAbsoluteFile().getParentFile();
        if (dir != null) dir.mkdirs();
        ImageIO.write(img, "png", out);
        return scale;
    }

    /** A steady, saturated colour per type id. */
    static Color colour(String id) {
        long h = com.seaweed.grandatlas.core.noise.GradientNoise.mix(id.hashCode() * 0x9E3779B97F4A7C15L);
        float hue = (h >>> 40) / (float) (1 << 24);
        return Color.getHSBColor(hue, 0.8f, 1f);
    }
}
