package dev.insanepacket.client;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import dev.insanepacket.core.ChunkSerializer;
import dev.insanepacket.core.ChunkSnapshot;
import dev.insanepacket.core.IndexStore;
import dev.insanepacket.core.ItemFormatter;
import dev.insanepacket.core.PacketFilter;
import dev.insanepacket.core.SessionWriter;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket;
import net.minecraft.network.protocol.game.ServerboundPlayerActionPacket;
import net.minecraft.network.protocol.game.ServerboundSetCarriedItemPacket;
import net.minecraft.network.protocol.game.ServerboundSwingPacket;
import net.minecraft.network.protocol.game.ServerboundUseItemOnPacket;
import net.minecraft.network.protocol.game.ServerboundUseItemPacket;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Recording lifecycle:
 *   start  -> meta line, dump every already-loaded chunk, begin tick/packet capture
 *   tick   -> one "tick" record (movement/input/state), drain outgoing packets, poll mined blocks
 *   stop   -> footer line, close file, update index.json
 */
public final class Recorder {

    private static final Logger LOGGER = LoggerFactory.getLogger("InsanePacket");
    private static final DateTimeFormatter ID_TS = DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss");
    private static final DateTimeFormatter ISO_TS = DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ss.SSSXXX")
            .withZone(ZoneId.systemDefault());

    private final Path dir;
    private final IndexStore index;
    private final ExecutorService serializeWorker = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "insanepacket-serializer");
        t.setDaemon(true);
        return t;
    });

    private volatile boolean recording = false;
    private volatile long tickIndex = 0;
    private volatile long sessionStarted = 0;
    private volatile String sessionId;
    private volatile String serverName = "unknown";
    private volatile String dimension = "unknown";
    private volatile String statusMessage = "Idle";

    private SessionWriter writer;
    private final Set<String> chunkKeys = new HashSet<>();
    private final Map<BlockPos, BreakInfo> breaking = new HashMap<>();

    private double lastX, lastY, lastZ;
    private float lastYaw, lastPitch;
    private boolean haveLast = false;

    private long packets = 0;
    private long packetSeq = 0;
    private long chunks = 0;
    private long blocksRecorded = 0;
    private long events = 0;
    private long startX, startY, startZ;

    private static final class BreakInfo {
        final String blockId;
        final long startTick;

        BreakInfo(String blockId, long startTick) {
            this.blockId = blockId;
            this.startTick = startTick;
        }
    }

    public Recorder(Path dir) {
        this.dir = dir;
        this.index = new IndexStore(dir.resolve("index.json"));
        this.index.load();
    }

    public boolean isRecording() {
        return recording;
    }

    public String statusMessage() {
        return statusMessage;
    }

    public long tickIndex() {
        return tickIndex;
    }

    public long packets() {
        return packets;
    }

    public long chunks() {
        return chunks;
    }

    public long blocksRecorded() {
        return blocksRecorded;
    }

    public long events() {
        return events;
    }

    public String currentSessionId() {
        return sessionId;
    }

    public long sessionMillis() {
        return recording ? System.currentTimeMillis() - sessionStarted : 0;
    }

    // ------------------------------------------------------------------ start

    public synchronized void start(Minecraft mc) {
        if (recording) return;
        LocalPlayer player = mc.player;
        ClientLevel level = mc.level;
        if (player == null || level == null) {
            statusMessage = "Join a world first.";
            return;
        }
        serverName = serverName(mc);
        dimension = level.dimension().identifier().toString();
        String id = sanitize(serverName) + "_" + ID_TS.format(java.time.LocalDateTime.now());
        try {
            writer = new SessionWriter(dir, id);
        } catch (Exception e) {
            LOGGER.warn("InsanePacket: could not open session file", e);
            statusMessage = "Could not open session file.";
            return;
        }
        sessionId = id;
        sessionStarted = System.currentTimeMillis();
        tickIndex = 0;
        packets = 0;
        packetSeq = 0;
        chunks = 0;
        blocksRecorded = 0;
        events = 0;
        chunkKeys.clear();
        breaking.clear();
        haveLast = false;
        startX = (long) Math.floor(player.getX());
        startY = (long) Math.floor(player.getY());
        startZ = (long) Math.floor(player.getZ());

        writeMeta(mc, player, level);
        recording = true;
        PacketTap.clear();
        PacketTap.setTick(0);
        PacketTap.setEnabled(true);
        PacketReceiveTap.clear();
        PacketReceiveTap.setTick(0);
        PacketReceiveTap.setEnabled(true);
        statusMessage = "Recording " + id;
        LOGGER.info("InsanePacket: started {}", id);

        dumpLoadedChunks(mc, player, level);
    }

    private void writeMeta(Minecraft mc, LocalPlayer player, ClientLevel level) {
        JsonObject o = new JsonObject();
        o.addProperty("t", "meta");
        o.addProperty("format", "insanepacket/session/v1");
        o.addProperty("modVersion", "1.0.0");
        o.addProperty("minecraftVersion", net.fabricmc.loader.api.FabricLoader.getInstance()
                .getModContainer("minecraft")
                .map(c -> c.getMetadata().getVersion().getFriendlyString())
                .orElse("?"));
        o.addProperty("server", serverName);
        o.addProperty("dimension", dimension);
        o.addProperty("startedAt", ISO_TS.format(Instant.ofEpochMilli(sessionStarted)));
        o.addProperty("player", player.getName().getString());
        JsonObject pos = new JsonObject();
        pos.addProperty("x", player.getX());
        pos.addProperty("y", player.getY());
        pos.addProperty("z", player.getZ());
        pos.addProperty("yaw", player.getYRot());
        pos.addProperty("pitch", player.getXRot());
        o.add("playerPos", pos);
        JsonObject opts = new JsonObject();
        opts.addProperty("renderDistance", renderDistance(mc));
        opts.addProperty("tickRecord", "every tick");
        opts.addProperty("packets", "all outgoing (client -> server)");
        o.add("options", opts);
        o.addProperty("note", "tick records carry player state; 'chunk' records are full block data of loaded chunks at start and of chunks that load later.");
        writer.write(o);
    }

    private void dumpLoadedChunks(Minecraft mc, LocalPlayer player, ClientLevel level) {
        int radius = renderDistance(mc);
        int pcx = player.chunkPosition().x;
        int pcz = player.chunkPosition().z;
        int dumped = 0;
        for (int dx = -radius; dx <= radius; dx++) {
            for (int dz = -radius; dz <= radius; dz++) {
                int cx = pcx + dx;
                int cz = pcz + dz;
                LevelChunk chunk;
                try {
                    if (!level.getChunkSource().hasChunk(cx, cz)) continue;
                    chunk = (LevelChunk) level.getChunkSource().getChunk(cx, cz, ChunkStatus.FULL, false);
                } catch (Throwable t) {
                    continue;
                }
                if (chunk == null || chunk.isEmpty()) continue;
                captureChunk(level, chunk);
                dumped++;
            }
        }
        statusMessage = "Recording " + sessionId + " (" + dumped + " chunks dumped)";
        LOGGER.info("InsanePacket: initial chunk dump queued: {}", dumped);
    }

    private static int renderDistance(Minecraft mc) {
        try {
            Integer rd = mc.options.renderDistance().get();
            if (rd != null) return Math.max(4, Math.min(rd, 16));
        } catch (Throwable ignored) {
        }
        return 10;
    }

    // -------------------------------------------------------------- chunk load

    public void onChunkLoad(ClientLevel level, LevelChunk chunk) {
        if (!recording || level == null || chunk == null || chunk.isEmpty()) return;
        captureChunk(level, chunk);
    }

    private void captureChunk(ClientLevel level, LevelChunk chunk) {
        String dim = level.dimension().identifier().toString();
        int cx;
        int cz;
        try {
            cx = chunk.getPos().x;
            cz = chunk.getPos().z;
        } catch (Throwable t) {
            return;
        }
        String key = dim + "|" + cx + "|" + cz;
        synchronized (chunkKeys) {
            if (!chunkKeys.add(key)) return;
        }
        List<ChunkSnapshot.Section> sections = new ArrayList<>();
        try {
            LevelChunkSection[] arr = chunk.getSections();
            int minY = level.getMinY();
            for (int i = 0; i < arr.length; i++) {
                LevelChunkSection sec = arr[i];
                if (sec == null || sec.hasOnlyAir()) continue;
                sections.add(new ChunkSnapshot.Section(i, minY + i * 16, sec.getStates().copy()));
            }
        } catch (Throwable t) {
            LOGGER.warn("InsanePacket: section copy failed", t);
            return;
        }
        List<BlockEntity> bes;
        try {
            bes = new ArrayList<>(chunk.getBlockEntities().values());
        } catch (Throwable t) {
            bes = List.of();
        }
        ChunkSnapshot snap = new ChunkSnapshot(dim, cx, cz, sections, bes);
        serializeWorker.submit(() -> {
            try {
                JsonObject o = ChunkSerializer.serialize(snap);
                SessionWriter w = writer;
                if (w != null) {
                    w.write(o);
                    chunks++;
                    blocksRecorded += o.get("nonAir").getAsLong();
                }
            } catch (Throwable t) {
                LOGGER.warn("InsanePacket: chunk serialize failed", t);
            }
        });
    }

    // ------------------------------------------------------------------- tick

    public void tick(Minecraft mc) {
        if (!recording) {
            return;
        }
        if (mc.player == null || mc.level == null) {
            stop(mc, "disconnected");
            return;
        }
        tickIndex++;
        PacketTap.setTick(tickIndex);
        PacketReceiveTap.setTick(tickIndex);
        drainPackets(mc);
        recordTick(mc);
        pollBreaking(mc);
    }

    private void recordTick(Minecraft mc) {
        LocalPlayer p = mc.player;
        JsonObject o = new JsonObject();
        o.addProperty("t", "tick");
        o.addProperty("i", tickIndex);
        o.addProperty("ms", System.currentTimeMillis() - sessionStarted);

        double x = p.getX(), y = p.getY(), z = p.getZ();
        float yaw = p.getYRot(), pitch = p.getXRot();
        o.addProperty("x", round(x, 3));
        o.addProperty("y", round(y, 3));
        o.addProperty("z", round(z, 3));
        if (haveLast) {
            o.addProperty("dx", round(x - lastX, 4));
            o.addProperty("dy", round(y - lastY, 4));
            o.addProperty("dz", round(z - lastZ, 4));
            o.addProperty("dyaw", round(yaw - lastYaw, 2));
            o.addProperty("dpitch", round(pitch - lastPitch, 2));
        }
        lastX = x;
        lastY = y;
        lastZ = z;
        lastYaw = yaw;
        lastPitch = pitch;
        haveLast = true;

        o.addProperty("yaw", round(yaw, 2));
        o.addProperty("pitch", round(pitch, 2));
        o.addProperty("onGround", p.onGround());
        o.addProperty("sprint", p.isSprinting());
        o.addProperty("sneak", p.isShiftKeyDown());
        o.addProperty("swim", p.isSwimming());
        o.addProperty("water", p.isInWater());
        o.addProperty("lava", p.isInLava());
        o.addProperty("hp", round(p.getHealth(), 1));
        o.addProperty("food", p.getFoodData().getFoodLevel());
        try {
            o.addProperty("fly", p.getAbilities().flying);
        } catch (Throwable ignored) {
        }

        Vec3 v = p.getDeltaMovement();
        o.addProperty("vx", round(v.x, 4));
        o.addProperty("vy", round(v.y, 4));
        o.addProperty("vz", round(v.z, 4));

        JsonObject in = new JsonObject();
        try {
            in.addProperty("fwd", mc.options.keyUp.isDown());
            in.addProperty("back", mc.options.keyDown.isDown());
            in.addProperty("left", mc.options.keyLeft.isDown());
            in.addProperty("right", mc.options.keyRight.isDown());
            in.addProperty("jump", mc.options.keyJump.isDown());
            in.addProperty("sneak", mc.options.keyShift.isDown());
            in.addProperty("sprint", mc.options.keySprint.isDown());
        } catch (Throwable ignored) {
        }
        o.add("in", in);

        try {
            ItemStack held = p.getInventory().getSelectedItem();
            o.addProperty("slot", p.getInventory().getSelectedSlot());
            o.addProperty("item", held.isEmpty() ? "minecraft:air" : held.getItem().toString());
            if (!held.isEmpty()) o.addProperty("count", held.getCount());
        } catch (Throwable ignored) {
        }

        try {
            o.addProperty("dig", mc.gameMode != null && mc.gameMode.isDestroying());
        } catch (Throwable ignored) {
        }

        if (!dimension.equals(mc.level.dimension().identifier().toString())) {
            dimension = mc.level.dimension().identifier().toString();
            JsonObject e = event("dimension_change");
            e.addProperty("dimension", dimension);
            emit(e);
        }

        write(o);
    }

    private void pollBreaking(Minecraft mc) {
        if (breaking.isEmpty()) return;
        Iterator<Map.Entry<BlockPos, BreakInfo>> it = breaking.entrySet().iterator();
        while (it.hasNext()) {
            Map.Entry<BlockPos, BreakInfo> en = it.next();
            BlockPos pos = en.getKey();
            BreakInfo info = en.getValue();
            if (!mc.level.isLoaded(pos)) {
                if (tickIndex - info.startTick > 400) it.remove();
                continue;
            }
            BlockState st = mc.level.getBlockState(pos);
            String now = ChunkSerializer.stateId(st);
            if (!now.equals(info.blockId)) {
                JsonObject e = event("block_removed");
                e.addProperty("x", pos.getX());
                e.addProperty("y", pos.getY());
                e.addProperty("z", pos.getZ());
                e.addProperty("was", info.blockId);
                e.addProperty("now", now);
                e.addProperty("startedTick", info.startTick);
                emit(e);
                it.remove();
            } else if (tickIndex - info.startTick > 400) {
                it.remove();
            }
        }
    }

    // ---------------------------------------------------------------- packets

    private void drainPackets(Minecraft mc) {
        PacketTap.Entry entry;
        int guard = 0;
        while ((entry = PacketTap.poll()) != null && guard++ < 5000) {
            handlePacket(mc, entry, "c2s");
        }
        // incoming server→client packets, same pipeline
        PacketReceiveTap.Entry rin;
        int rguard = 0;
        while ((rin = PacketReceiveTap.poll()) != null && rguard++ < 8000) {
            handlePacket(mc, new PacketTap.Entry(rin.packet(), rin.tick(), rin.timeMs()), "s2c");
        }
    }

    private void handlePacket(Minecraft mc, PacketTap.Entry entry, String direction) {
        Packet<?> packet = entry.packet();
        String cls = packet.getClass().getSimpleName();
        // mute/regex filter — keep analysis files clean
        if (!PacketFilter.accept(packet, packet.getClass().getName(), -1)) return;
        JsonObject o = new JsonObject();
        o.addProperty("t", direction);
        o.addProperty("seq", ++packetSeq);
        o.addProperty("tick", entry.tick());
        o.addProperty("ms", entry.timeMs() - sessionStarted);
        o.addProperty("name", cls);
        JsonObject f = new JsonObject();

        if (packet instanceof ServerboundMovePlayerPacket mp) {
            f.addProperty("x", round(mp.getX(0.0), 3));
            f.addProperty("y", round(mp.getY(0.0), 3));
            f.addProperty("z", round(mp.getZ(0.0), 3));
            f.addProperty("yaw", round(mp.getYRot(0f), 2));
            f.addProperty("pitch", round(mp.getXRot(0f), 2));
            f.addProperty("onGround", mp.isOnGround());
        } else if (packet instanceof ServerboundPlayerActionPacket pa) {
            ServerboundPlayerActionPacket.Action action = pa.getAction();
            BlockPos pos = pa.getPos();
            f.addProperty("action", action.name());
            f.addProperty("x", pos.getX());
            f.addProperty("y", pos.getY());
            f.addProperty("z", pos.getZ());
            f.addProperty("dir", pa.getDirection().getName());
            f.addProperty("seq", pa.getSequence());
            if (action == ServerboundPlayerActionPacket.Action.START_DESTROY_BLOCK) {
                BlockState st = mc.level.getBlockState(pos);
                String id = ChunkSerializer.stateId(st);
                breaking.put(pos.immutable(), new BreakInfo(id, tickIndex));
                JsonObject e = event("break_start");
                e.addProperty("x", pos.getX());
                e.addProperty("y", pos.getY());
                e.addProperty("z", pos.getZ());
                e.addProperty("block", id);
                JsonObject props = ChunkSerializer.propsJson(st);
                if (props.size() > 0) e.add("props", props);
                emit(e);
            } else if (action == ServerboundPlayerActionPacket.Action.ABORT_DESTROY_BLOCK) {
                breaking.remove(pos);
                JsonObject e = event("break_abort");
                e.addProperty("x", pos.getX());
                e.addProperty("y", pos.getY());
                e.addProperty("z", pos.getZ());
                emit(e);
            } else if (action == ServerboundPlayerActionPacket.Action.STOP_DESTROY_BLOCK) {
                JsonObject e = event("break_stop");
                e.addProperty("x", pos.getX());
                e.addProperty("y", pos.getY());
                e.addProperty("z", pos.getZ());
                emit(e);
            }
        } else if (packet instanceof ServerboundUseItemOnPacket pu) {
            BlockHitResult hit = pu.getHitResult();
            BlockPos pos = hit.getBlockPos();
            Direction dir = hit.getDirection();
            BlockState st = mc.level.getBlockState(pos);
            f.addProperty("x", pos.getX());
            f.addProperty("y", pos.getY());
            f.addProperty("z", pos.getZ());
            f.addProperty("face", dir.getName());
            f.addProperty("target", ChunkSerializer.stateId(st));
            f.addProperty("hand", pu.getHand().name());
            f.addProperty("seq", pu.getSequence());
            JsonObject e = event("use_block");
            e.addProperty("x", pos.getX());
            e.addProperty("y", pos.getY());
            e.addProperty("z", pos.getZ());
            e.addProperty("face", dir.getName());
            e.addProperty("target", ChunkSerializer.stateId(st));
            try {
                ItemStack held = mc.player.getInventory().getSelectedItem();
                e.addProperty("item", held.isEmpty() ? "minecraft:air" : held.getItem().toString());
            } catch (Throwable ignored) {
            }
            emit(e);
        } else if (packet instanceof ServerboundUseItemPacket ui) {
            f.addProperty("hand", ui.getHand().name());
            f.addProperty("seq", ui.getSequence());
            JsonObject e = event("use_item");
            e.addProperty("hand", ui.getHand().name());
            emit(e);
        } else if (packet instanceof ServerboundSwingPacket sw) {
            f.addProperty("hand", sw.getHand().name());
        } else if (packet instanceof ServerboundSetCarriedItemPacket sc) {
            f.addProperty("slot", sc.getSlot());
            JsonObject e = event("slot_change");
            e.addProperty("slot", sc.getSlot());
            emit(e);
        }

        // ---- deep S2C handlers: inventory/equipment/entity snapshots ----
        if ("s2c".equals(direction)) {
            deepS2C(mc, packet, f);
        }

        o.add("fields", f);
        write(o);
        packets++;
    }

    /** Deep NBT/component extraction for interesting S2C packets (best-effort). */
    private void deepS2C(Minecraft mc, Packet<?> packet, JsonObject f) {
        try {
            if (packet instanceof net.minecraft.network.protocol.game.ClientboundContainerSetContentPacket cc) {
                JsonArray items = new JsonArray();
                for (ItemStack st : cc.items()) {
                    items.add(ItemFormatter.describe(st));
                }
                f.add("items", items);
            } else if (packet instanceof net.minecraft.network.protocol.game.ClientboundContainerSetSlotPacket cs) {
                f.add("item", ItemFormatter.describe(cs.getItem()));
            } else if (packet instanceof net.minecraft.network.protocol.game.ClientboundSetEquipmentPacket eq) {
                JsonArray eqa = new JsonArray();
                for (var pair : eq.getSlots()) {
                    JsonObject one = new JsonObject();
                    one.addProperty("slot", pair.getFirst().toString());
                    one.add("item", ItemFormatter.describe(pair.getSecond()));
                    eqa.add(one);
                }
                f.add("equipment", eqa);
            } else if (packet instanceof net.minecraft.network.protocol.game.ClientboundUpdateAttributesPacket ua) {
                JsonArray attrs = new JsonArray();
                for (var inst : ua.getValues()) {
                    JsonObject a = new JsonObject();
                    try {
                        a.addProperty("id", inst.attribute().toString());
                        a.addProperty("base", round(inst.base(), 3));
                    } catch (Throwable ignored) {
                    }
                    attrs.add(a);
                }
                f.add("attributes", attrs);
            } else if (packet instanceof net.minecraft.network.protocol.game.ClientboundPlayerPositionPacket pl) {
                var pos = pl.change().position();
                f.addProperty("x", round(pos.x, 3));
                f.addProperty("y", round(pos.y, 3));
                f.addProperty("z", round(pos.z, 3));
                f.addProperty("yaw", round(pl.change().yRot(), 2));
                f.addProperty("pitch", round(pl.change().xRot(), 2));
                JsonObject e = event("teleport");
                e.addProperty("x", round(pos.x, 3));
                e.addProperty("y", round(pos.y, 3));
                e.addProperty("z", round(pos.z, 3));
                emit(e);
            }
        } catch (Throwable ignored) {
            // deep extraction must never break recording
        }
    }

    // ------------------------------------------------------------------- stop

    public synchronized void stop(Minecraft mc, String reason) {
        if (!recording) return;
        recording = false;
        PacketTap.setEnabled(false);
        PacketReceiveTap.setEnabled(false);
        long ended = System.currentTimeMillis();

        JsonObject footer = new JsonObject();
        footer.addProperty("t", "footer");
        footer.addProperty("endedAt", ISO_TS.format(Instant.ofEpochMilli(ended)));
        footer.addProperty("reason", reason);
        footer.addProperty("durationMs", ended - sessionStarted);
        footer.addProperty("ticks", tickIndex);
        footer.addProperty("packets", packets);
        footer.addProperty("chunks", chunks);
        footer.addProperty("blocks", blocksRecorded);
        footer.addProperty("events", events);
        footer.addProperty("playerPos", startX + "," + startY + "," + startZ);
        write(footer);

        SessionWriter w = writer;
        writer = null;
        if (w != null) {
            w.closeAndWait(5000);
            JsonObject summary = new JsonObject();
            summary.addProperty("id", sessionId);
            summary.addProperty("file", w.finalPath().getFileName().toString());
            summary.addProperty("server", serverName);
            summary.addProperty("dimension", dimension);
            summary.addProperty("startedAt", ISO_TS.format(Instant.ofEpochMilli(sessionStarted)));
            summary.addProperty("endedAt", ISO_TS.format(Instant.ofEpochMilli(ended)));
            summary.addProperty("durationMs", ended - sessionStarted);
            summary.addProperty("ticks", tickIndex);
            summary.addProperty("packets", packets);
            summary.addProperty("chunks", chunks);
            summary.addProperty("blocks", blocksRecorded);
            summary.addProperty("events", events);
            summary.addProperty("startPos", startX + "," + startY + "," + startZ);
            index.add(summary);
        }
        statusMessage = "Saved " + (sessionId == null ? "session" : sessionId);
        LOGGER.info("InsanePacket: stopped ({}): ticks={} packets={} chunks={}", reason, tickIndex, packets, chunks);
    }

    public void onDisconnect(Minecraft mc) {
        if (recording) stop(mc, "disconnect");
    }

    // ------------------------------------------------------------------ utils

    private void write(JsonObject o) {
        SessionWriter w = writer;
        if (w != null) w.write(o);
    }

    private JsonObject event(String kind) {
        JsonObject e = new JsonObject();
        e.addProperty("t", "event");
        e.addProperty("kind", kind);
        e.addProperty("tick", tickIndex);
        e.addProperty("ms", System.currentTimeMillis() - sessionStarted);
        return e;
    }

    private void emit(JsonObject event) {
        events++;
        SessionWriter w = writer;
        if (w != null) w.write(event);
    }

    private static double round(double value, int digits) {
        double f = Math.pow(10, digits);
        return Math.round(value * f) / f;
    }

    private static String sanitize(String s) {
        String out = s == null ? "unknown" : s.toLowerCase().replaceAll("[^a-z0-9._-]+", "-");
        return out.isEmpty() ? "unknown" : out;
    }

    private static String serverName(Minecraft mc) {
        try {
            ServerData sd = mc.getCurrentServer();
            if (sd != null && sd.ip != null && !sd.ip.isEmpty()) return sd.ip;
        } catch (Throwable ignored) {
        }
        return "singleplayer";
    }

    public void recoverPartials() {
        try {
            if (!Files.exists(dir)) Files.createDirectories(dir);
        } catch (Exception ignored) {
        }
    }
}
