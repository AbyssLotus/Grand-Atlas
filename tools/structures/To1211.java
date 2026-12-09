import java.io.*;
import java.nio.file.*;
import java.util.*;
import java.util.zip.*;

/**
 * Converts the user's structure files from the 26.x format (DataVersion 5023) to 1.21.1's (3955), for
 * mc1211/src/main/resources/data/grandatlas/structure/.
 *
 * <ul>
 *   <li>Palette entries {@code {id, properties}} become {@code {Name, Properties}}. Every block must exist in
 *       1.21.1 or in Vanilla Backport (a required dependency, which registers its blocks under
 *       {@code minecraft:}); each property is checked against the block's blockstate file in those jars.</li>
 *   <li>Sign text: 26.x stores text as NBT, 1.21.1 as JSON strings.</li>
 *   <li>Entities: dropped items are left out, doubles (the same entity saved twice) once; UUIDs go. Armour
 *       stands' {@code equipment} becomes {@code ArmorItems}/{@code HandItems}, {@code fall_distance} becomes
 *       {@code FallDistance}; {@code block_pos} goes (the mod sets the block an entity hangs on as it places it).</li>
 *   <li>Optional {@code maxY}: blocks above it are left out and the size cut down (the giant bell's empty top).</li>
 * </ul>
 *
 * Usage: java To1211.java &lt;mc 1.21.1 client jar&gt; &lt;Vanilla Backport jar&gt; &lt;in.nbt&gt; &lt;out.nbt&gt; [maxY]
 * (compile with Nbt.java beside it).
 */
public class To1211 {
    public static void main(String[] a) throws Exception {
        Map<String, Set<String>> states = new HashMap<>(); // block -> "prop=value" seen in its blockstate file (and "prop" alone)
        for (String jar : new String[] {a[0], a[1]}) readStates(new File(jar), states);
        Map<String, Object> r = Nbt.readGz(new File(a[2]));
        int maxY = a.length > 4 ? Integer.parseInt(a[4]) : Integer.MAX_VALUE;
        List<String> problems = new ArrayList<>();

        Nbt.ListTag pal = (Nbt.ListTag) r.get("palette");
        Nbt.ListTag out = new Nbt.ListTag((byte) 10);
        for (Object o : pal) {
            Map<String, Object> p = (Map<String, Object>) o;
            String id = (String) (p.containsKey("id") ? p.get("id") : p.get("Name"));
            Map<String, Object> props = (Map<String, Object>) (p.containsKey("properties") ? p.get("properties") : p.get("Properties"));
            String name = id.replace("minecraft:", "");
            Set<String> known = states.get(name);
            if (known == null) problems.add("unknown block " + id);
            else if (props != null) {
                for (Map.Entry<String, Object> e : props.entrySet()) {
                    // only properties the blockstate file mentions can be checked (waterlogged, powered... never appear)
                    if (known.contains(e.getKey()) && !known.contains(e.getKey() + "=" + e.getValue())
                            && !"false".equals(e.getValue()) && !"none".equals(e.getValue())) { // multipart files only name the sides that show
                        problems.add(id + " " + e.getKey() + "=" + e.getValue() + " not in its blockstate file");
                    }
                }
            }
            Map<String, Object> np = new LinkedHashMap<>();
            np.put("Name", id);
            if (props != null && !props.isEmpty()) np.put("Properties", props);
            out.add(np);
        }
        r.put("palette", out);

        Nbt.ListTag blocks = (Nbt.ListTag) r.get("blocks"), kept = new Nbt.ListTag((byte) 10);
        int topY = 0;
        for (Object o : blocks) {
            Map<String, Object> b = (Map<String, Object>) o;
            int y = (Integer) ((Nbt.ListTag) b.get("pos")).get(1);
            if (y > maxY) continue;
            topY = Math.max(topY, y);
            Map<String, Object> nbt = (Map<String, Object>) b.get("nbt");
            if (nbt != null && "minecraft:sign".equals(nbt.get("id")) || nbt != null && "minecraft:hanging_sign".equals(nbt.get("id"))) {
                for (String side : new String[] {"front_text", "back_text"}) {
                    Map<String, Object> t = (Map<String, Object>) nbt.get(side);
                    if (t == null) continue;
                    Nbt.ListTag msgs = (Nbt.ListTag) t.get("messages"), j = new Nbt.ListTag((byte) 8);
                    for (Object m : msgs) j.add(json(m));
                    t.put("messages", j);
                }
            }
            kept.add(b);
        }
        r.put("blocks", kept);
        if (maxY != Integer.MAX_VALUE) ((Nbt.ListTag) r.get("size")).set(1, Math.min((Integer) ((Nbt.ListTag) r.get("size")).get(1), topY + 1));

        Nbt.ListTag ents = (Nbt.ListTag) r.get("entities"), ek = new Nbt.ListTag((byte) 10);
        Set<String> seen = new HashSet<>();
        int dropped = 0;
        for (Object o : ents) {
            Map<String, Object> e = (Map<String, Object>) o;
            Map<String, Object> nbt = (Map<String, Object>) e.get("nbt");
            String id = (String) nbt.get("id");
            if ("minecraft:item".equals(id) || ((Nbt.ListTag) e.get("pos")).get(1) instanceof Double d && d > maxY) { dropped++; continue; }
            if (!seen.add(id + e.get("pos").toString())) { dropped++; continue; }
            nbt.remove("UUID");
            nbt.remove("block_pos");
            nbt.remove("Brain");
            nbt.remove("attributes");
            nbt.remove("neoforge:spawn_type");
            nbt.remove("current_impulse_context_reset_grace_time");
            if (nbt.remove("fall_distance") instanceof Double fd) nbt.put("FallDistance", (float) (double) fd);
            if (nbt.remove("equipment") instanceof Map<?, ?> eq) {
                Nbt.ListTag armor = new Nbt.ListTag((byte) 10), hands = new Nbt.ListTag((byte) 10);
                for (String s : new String[] {"feet", "legs", "chest", "head"}) armor.add(item(eq.get(s)));
                for (String s : new String[] {"mainhand", "offhand"}) hands.add(item(eq.get(s)));
                nbt.put("ArmorItems", armor);
                nbt.put("HandItems", hands);
            }
            ek.add(e);
        }
        r.put("entities", ek);
        r.put("DataVersion", 3955);
        Nbt.writeGz(new File(a[3]), r);
        System.out.println(new File(a[3]).getName() + ": size " + r.get("size") + ", " + out.size() + " states, " + kept.size() + " blocks, "
                + ek.size() + " entities (" + dropped + " left out)");
        for (String p : problems) System.out.println("  PROBLEM " + p);
        if (!problems.isEmpty()) System.exit(1);
    }

    /** An item stack, or an empty compound for none. */
    private static Map<String, Object> item(Object o) {
        return o instanceof Map<?, ?> m ? new LinkedHashMap<>((Map<String, Object>) m) : new LinkedHashMap<>();
    }

    /** A 26.x text component (a string or a compound) as 1.21.1's JSON string. */
    private static String json(Object m) {
        if (m instanceof String s) return s.startsWith("{") || s.startsWith("\"") || s.startsWith("[") ? s : quote(s);
        if (m instanceof Map<?, ?> c && c.get("text") instanceof String t && c.size() == 1) return "{\"text\":" + quote(t) + "}";
        throw new IllegalStateException("sign text not handled: " + m);
    }

    private static String quote(String s) {
        return "\"" + s.replace("\\", "\\\\").replace("\"", "\\\"") + "\"";
    }

    private static void readStates(File jar, Map<String, Set<String>> states) throws IOException {
        try (ZipFile z = new ZipFile(jar)) {
            for (Enumeration<? extends ZipEntry> en = z.entries(); en.hasMoreElements(); ) {
                ZipEntry e = en.nextElement();
                String n = e.getName();
                if (!n.startsWith("assets/minecraft/blockstates/") || !n.endsWith(".json")) continue;
                String block = n.substring(n.lastIndexOf('/') + 1, n.length() - 5);
                String text = new String(z.getInputStream(e).readAllBytes(), "UTF-8");
                Set<String> s = states.computeIfAbsent(block, k -> new HashSet<>());
                // variant keys "a=b,c=d" and multipart "when": {"a": "b|c"}
                java.util.regex.Matcher v = java.util.regex.Pattern.compile("\"([a-z_0-9]+=[^\"]*)\"\\s*:").matcher(text);
                while (v.find()) for (String kv : v.group(1).split(",")) add(s, kv);
                java.util.regex.Matcher w = java.util.regex.Pattern.compile("\"([a-z_]+)\"\\s*:\\s*\"([a-z_0-9|]+)\"").matcher(text);
                while (w.find()) {
                    if (w.group(1).equals("model") || w.group(1).equals("parent")) continue;
                    for (String val : w.group(2).split("\\|")) add(s, w.group(1) + "=" + val);
                }
            }
        }
    }

    private static void add(Set<String> s, String kv) {
        int i = kv.indexOf('=');
        if (i <= 0) return;
        s.add(kv.substring(0, i));
        s.add(kv);
    }
}
