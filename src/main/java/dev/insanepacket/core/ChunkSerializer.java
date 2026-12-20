package dev.insanepacket.core;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;
import java.util.ArrayList;
import java.util.Base64;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.Property;

/**
 * Serializes one chunk snapshot to a JSON record (runs on the serializer thread).
 *
 * Section encoding (lossless):
 *   palette[]  - encounter-order block states (id string, or {id,props})
 *   packed     - {bits, data} base64 LSB-first bit stream of 4096 palette indices
 *   blocks     - sparse [{lx,ly,lz,p}] when that is cheaper than packed
 * Missing sections are all-air.
 */
public final class ChunkSerializer {

    private ChunkSerializer() {
    }

    public static JsonObject serialize(ChunkSnapshot snap) {
        JsonObject o = new JsonObject();
        o.addProperty("t", "chunk");
        o.addProperty("dim", snap.dimension);
        o.addProperty("cx", snap.chunkX);
        o.addProperty("cz", snap.chunkZ);

        JsonArray sections = new JsonArray();
        long nonAir = 0;
        for (ChunkSnapshot.Section sec : snap.sections) {
            List<BlockState> palette = new ArrayList<>();
            IdentityHashMap<BlockState, Integer> indexOf = new IdentityHashMap<>();
            int[] indices = new int[4096];
            JsonArray sparse = new JsonArray();
            int pos = 0;
            long secNonAir = 0;
            for (int ly = 0; ly < 16; ly++) {
                for (int lz = 0; lz < 16; lz++) {
                    for (int lx = 0; lx < 16; lx++) {
                        BlockState st = sec.states.get(lx, ly, lz);
                        Integer idx = indexOf.get(st);
                        if (idx == null) {
                            idx = palette.size();
                            palette.add(st);
                            indexOf.put(st, idx);
                        }
                        indices[pos++] = idx;
                        if (!st.isAir()) {
                            secNonAir++;
                            JsonObject b = new JsonObject();
                            b.addProperty("lx", lx);
                            b.addProperty("ly", ly);
                            b.addProperty("lz", lz);
                            b.addProperty("p", idx);
                            sparse.add(b);
                        }
                    }
                }
            }
            nonAir += secNonAir;

            JsonObject so = new JsonObject();
            so.addProperty("sy", sec.sectionY);
            so.addProperty("baseY", sec.baseY);
            JsonArray pal = new JsonArray();
            for (BlockState st : palette) pal.add(paletteEntry(st));
            so.add("palette", pal);
            if (palette.size() > 1) {
                int bits = Math.max(1, 32 - Integer.numberOfLeadingZeros(palette.size() - 1));
                long sparseLen = secNonAir * 26L;
                long packedLen = ((4096L * bits + 7L) / 8L) * 4L / 3L + 40L;
                if (sparseLen <= packedLen) {
                    so.add("blocks", sparse);
                } else {
                    JsonObject pk = new JsonObject();
                    pk.addProperty("bits", bits);
                    pk.addProperty("data", Base64.getEncoder().encodeToString(packIndices(indices, bits)));
                    so.add("packed", pk);
                }
            }
            sections.add(so);
        }
        o.add("sections", sections);
        o.addProperty("nonAir", nonAir);

        if (snap.blockEntities != null && !snap.blockEntities.isEmpty()) {
            JsonArray bes = new JsonArray();
            for (BlockEntity be : snap.blockEntities) {
                JsonObject b = new JsonObject();
                b.addProperty("x", be.getBlockPos().getX());
                b.addProperty("y", be.getBlockPos().getY());
                b.addProperty("z", be.getBlockPos().getZ());
                Identifier key = BuiltInRegistries.BLOCK_ENTITY_TYPE.getKey(be.getType());
                b.addProperty("type", key == null ? "unknown" : key.toString());
                bes.add(b);
            }
            o.add("blockEntities", bes);
        }
        return o;
    }

    public static String stateId(BlockState state) {
        Identifier key = BuiltInRegistries.BLOCK.getKey(state.getBlock());
        return key == null ? "minecraft:air" : key.toString();
    }

    public static String blockId(Block block) {
        Identifier key = BuiltInRegistries.BLOCK.getKey(block);
        return key == null ? "minecraft:air" : key.toString();
    }

    public static JsonObject propsJson(BlockState state) {
        JsonObject props = new JsonObject();
        Map<String, String> sorted = new TreeMap<>();
        for (Property<?> prop : state.getProperties()) {
            Object value = state.getValue(prop);
            @SuppressWarnings({"unchecked", "rawtypes"})
            String valueName = ((Property) prop).getName((Comparable) value);
            sorted.put(prop.getName(), valueName);
        }
        for (Map.Entry<String, String> e : sorted.entrySet()) {
            props.addProperty(e.getKey(), e.getValue());
        }
        return props;
    }

    private static JsonElement paletteEntry(BlockState state) {
        String id = stateId(state);
        JsonObject props = propsJson(state);
        if (props.size() == 0) return new JsonPrimitive(id);
        JsonObject o = new JsonObject();
        o.addProperty("id", id);
        o.add("props", props);
        return o;
    }

    /** Continuous LSB-first packing of palette indices (matches the documented decoder). */
    private static byte[] packIndices(int[] indices, int bits) {
        byte[] out = new byte[(indices.length * bits + 7) / 8];
        int bitPos = 0;
        for (int v : indices) {
            for (int b = 0; b < bits; b++) {
                if (((v >>> b) & 1) != 0) {
                    out[bitPos >>> 3] |= (byte) (1 << (bitPos & 7));
                }
                bitPos++;
            }
        }
        return out;
    }
}
