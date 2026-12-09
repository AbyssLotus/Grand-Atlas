import java.io.*;
import java.util.*;
import java.util.zip.*;
/** Minimal NBT: compounds are LinkedHashMap<String,Object>, lists are Tag lists. */
public class Nbt {
  public static final class ListTag extends ArrayList<Object> { public byte type; public ListTag(byte t) { type = t; } }
  public static final class Named { public String name; public Map<String,Object> root; }
  public static Map<String,Object> read(DataInput in) throws IOException {
    byte t = in.readByte(); if (t != 10) throw new IOException("root not compound: " + t); in.readUTF(); return (Map<String,Object>) payload(in, (byte) 10);
  }
  static Object payload(DataInput in, byte t) throws IOException {
    switch (t) {
      case 1: return in.readByte(); case 2: return in.readShort(); case 3: return in.readInt(); case 4: return in.readLong();
      case 5: return in.readFloat(); case 6: return in.readDouble();
      case 7: { byte[] b = new byte[in.readInt()]; in.readFully(b); return b; }
      case 8: return in.readUTF();
      case 9: { byte et = in.readByte(); int n = in.readInt(); ListTag l = new ListTag(et); for (int i = 0; i < n; i++) l.add(payload(in, et)); return l; }
      case 10: { Map<String,Object> m = new LinkedHashMap<>(); while (true) { byte ct = in.readByte(); if (ct == 0) break; String k = in.readUTF(); m.put(k, payload(in, ct)); } return m; }
      case 11: { int[] a = new int[in.readInt()]; for (int i = 0; i < a.length; i++) a[i] = in.readInt(); return a; }
      case 12: { long[] a = new long[in.readInt()]; for (int i = 0; i < a.length; i++) a[i] = in.readLong(); return a; }
    }
    throw new IOException("bad tag " + t);
  }
  static byte typeOf(Object o) {
    if (o instanceof Byte) return 1; if (o instanceof Short) return 2; if (o instanceof Integer) return 3; if (o instanceof Long) return 4;
    if (o instanceof Float) return 5; if (o instanceof Double) return 6; if (o instanceof byte[]) return 7; if (o instanceof String) return 8;
    if (o instanceof ListTag) return 9; if (o instanceof Map) return 10; if (o instanceof int[]) return 11; if (o instanceof long[]) return 12;
    throw new IllegalArgumentException(String.valueOf(o));
  }
  static void write(DataOutput out, Object o) throws IOException {
    switch (typeOf(o)) {
      case 1: out.writeByte((Byte) o); break; case 2: out.writeShort((Short) o); break; case 3: out.writeInt((Integer) o); break;
      case 4: out.writeLong((Long) o); break; case 5: out.writeFloat((Float) o); break; case 6: out.writeDouble((Double) o); break;
      case 7: { byte[] b = (byte[]) o; out.writeInt(b.length); out.write(b); break; }
      case 8: out.writeUTF((String) o); break;
      case 9: { ListTag l = (ListTag) o; byte et = l.isEmpty() ? l.type : typeOf(l.get(0)); out.writeByte(et); out.writeInt(l.size()); for (Object e : l) write(out, e); break; }
      case 10: { for (Map.Entry<String,Object> e : ((Map<String,Object>) o).entrySet()) { out.writeByte(typeOf(e.getValue())); out.writeUTF(e.getKey()); write(out, e.getValue()); } out.writeByte(0); break; }
      case 11: { int[] a = (int[]) o; out.writeInt(a.length); for (int v : a) out.writeInt(v); break; }
      case 12: { long[] a = (long[]) o; out.writeInt(a.length); for (long v : a) out.writeLong(v); break; }
    }
  }
  public static void writeGz(File f, Map<String,Object> root) throws IOException {
    try (DataOutputStream out = new DataOutputStream(new BufferedOutputStream(new GZIPOutputStream(new FileOutputStream(f))))) { out.writeByte(10); out.writeUTF(""); write(out, root); }
  }
  public static Map<String,Object> readGz(File f) throws IOException {
    try (DataInputStream in = new DataInputStream(new BufferedInputStream(new GZIPInputStream(new FileInputStream(f))))) { return read(in); }
  }
  /** Every chunk in a region file. */
  public static List<Map<String,Object>> region(File f) throws IOException {
    List<Map<String,Object>> out = new ArrayList<>();
    try (RandomAccessFile raf = new RandomAccessFile(f, "r")) {
      if (raf.length() < 8192) return out;
      int[] loc = new int[1024]; for (int i = 0; i < 1024; i++) loc[i] = raf.readInt();
      for (int i = 0; i < 1024; i++) {
        if (loc[i] == 0) continue; long off = (long) (loc[i] >>> 8) * 4096; raf.seek(off);
        int len = raf.readInt(); byte comp = raf.readByte(); byte[] data = new byte[len - 1]; raf.readFully(data);
        InputStream is = new ByteArrayInputStream(data);
        is = comp == 1 ? new GZIPInputStream(is) : comp == 2 ? new InflaterInputStream(is) : comp == 4 ? null : is;
        if (is == null) { System.err.println("lz4 chunk skipped in " + f); continue; }
        out.add(read(new DataInputStream(new BufferedInputStream(is))));
      }
    }
    return out;
  }
}
