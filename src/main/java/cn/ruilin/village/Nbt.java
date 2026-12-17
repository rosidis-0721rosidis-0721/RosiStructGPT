package cn.ruilin.village;

import java.io.*;
import java.util.*;
import java.util.zip.*;

/** Java structure NBT with type-preserving round trips, including empty lists. */
final class Nbt {
    static final class Seq extends ArrayList<Object> {
        final int type;

        Seq(int type) {
            this.type = type;
        }
    }

    static final class Tag extends LinkedHashMap<String, Object> {
        Tag tag(String key) {
            return (Tag) Objects.requireNonNull(get(key), key);
        }

        Seq list(String key) {
            return (Seq) Objects.requireNonNull(get(key), key);
        }

        String str(String key) {
            return (String) Objects.requireNonNull(get(key), key);
        }

        int num(String key) {
            return (Integer) Objects.requireNonNull(get(key), key);
        }
    }

    static Tag tag(Object... pairs) {
        Tag out = new Tag();
        for (int i = 0; i < pairs.length; i += 2) out.put((String) pairs[i], pairs[i + 1]);
        return out;
    }

    static void require(boolean ok, String message) {
        if (!ok) throw new IllegalArgumentException(message);
    }

    private static int count(DataInputStream in, int width) throws IOException {
        int n = in.readInt();
        require(n >= 0 && n <= 1_000_000 && n <= in.available() / width, "NBT 长度异常");
        return n;
    }

    private static Object read(DataInputStream in, int type, int d) throws IOException {
        require(d <= 64, "NBT 嵌套过深");
        return switch (type) {
            case 1 -> in.readByte();
            case 2 -> in.readShort();
            case 3 -> in.readInt();
            case 4 -> in.readLong();
            case 5 -> in.readFloat();
            case 6 -> in.readDouble();
            case 7 -> in.readNBytes(count(in, 1));
            case 8 -> in.readUTF();
            case 9 -> {
                int kind = in.readUnsignedByte(), size = count(in, 1);
                require(kind <= 12 && (kind != 0 || size == 0), "NBT 列表类型错误");
                Seq list = new Seq(kind);
                for (int i = 0; i < size; i++) list.add(read(in, kind, d + 1));
                yield list;
            }
            case 10 -> {
                Tag map = new Tag();
                int kind;
                while ((kind = in.readUnsignedByte()) != 0) {
                    String key = in.readUTF();
                    require(map.put(key, read(in, kind, d + 1)) == null, "NBT 键重复 " + key);
                }
                yield map;
            }
            case 11 -> {
                int[] a = new int[count(in, 4)];
                for (int i = 0; i < a.length; i++) a[i] = in.readInt();
                yield a;
            }
            case 12 -> {
                long[] a = new long[count(in, 8)];
                for (int i = 0; i < a.length; i++) a[i] = in.readLong();
                yield a;
            }
            default -> throw new IOException("非法 NBT 标签 " + type);
        };
    }

    static Tag decode(byte[] bytes) throws IOException {
        try (var gz = new GZIPInputStream(new ByteArrayInputStream(bytes))) {
            byte[] raw = gz.readNBytes(16 * 1024 * 1024 + 1);
            require(raw.length <= 16 * 1024 * 1024, "结构解压后超过 16 MiB");
            var in = new DataInputStream(new ByteArrayInputStream(raw));
            require(in.readUnsignedByte() == 10, "缺少 NBT 根复合标签");
            in.readUTF();
            Tag root = (Tag) read(in, 10, 0);
            require(in.read() == -1, "NBT 末尾多余数据");
            return root;
        }
    }

    static int kind(Object v) {
        return switch (v) {
            case Byte x -> 1;
            case Short x -> 2;
            case Integer x -> 3;
            case Long x -> 4;
            case Float x -> 5;
            case Double x -> 6;
            case byte[] x -> 7;
            case String x -> 8;
            case Seq x -> 9;
            case Tag x -> 10;
            case int[] x -> 11;
            case long[] x -> 12;
            default -> throw new IllegalArgumentException("NBT 类型错误");
        };
    }

    private static void write(DataOutputStream out, Object v) throws IOException {
        switch (v) {
            case Byte x -> out.writeByte(x);
            case Short x -> out.writeShort(x);
            case Integer x -> out.writeInt(x);
            case Long x -> out.writeLong(x);
            case Float x -> out.writeFloat(x);
            case Double x -> out.writeDouble(x);
            case byte[] a -> {
                out.writeInt(a.length);
                out.write(a);
            }
            case String x -> out.writeUTF(x);
            case Seq seq -> {
                out.writeByte(seq.type);
                out.writeInt(seq.size());
                for (Object x : seq) {
                    require(kind(x) == seq.type, "NBT 混合列表");
                    write(out, x);
                }
            }
            case Tag t -> {
                for (var e : t.entrySet()) {
                    out.writeByte(kind(e.getValue()));
                    out.writeUTF(e.getKey());
                    write(out, e.getValue());
                }
                out.writeByte(0);
            }
            case int[] a -> {
                out.writeInt(a.length);
                for (int x : a) out.writeInt(x);
            }
            case long[] a -> {
                out.writeInt(a.length);
                for (long x : a) out.writeLong(x);
            }
            default -> throw new IOException("不支持的 NBT 类型");
        }
    }

    static byte[] encode(Tag t) throws IOException {
        var bytes = new ByteArrayOutputStream();
        try (var out = new DataOutputStream(new GZIPOutputStream(bytes))) {
            out.writeByte(10);
            out.writeUTF("");
            write(out, t);
        }
        return bytes.toByteArray();
    }
}
