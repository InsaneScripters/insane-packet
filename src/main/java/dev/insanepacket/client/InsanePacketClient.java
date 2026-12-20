package dev.insanepacket.client;

import com.mojang.blaze3d.platform.InputConstants;
import dev.insanepacket.core.Config;
import dev.insanepacket.core.PacketFilter;
import java.nio.file.Files;
import java.nio.file.Path;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientChunkEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.Identifier;
import org.lwjgl.glfw.GLFW;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * InsanePacket client entrypoint. Auto-record can be toggled from the title
 * screen before joining; press I in-game to toggle auto-record and recording.
 * Safety: observation only — packets are recorded, never modified.
 */
public final class InsanePacketClient implements ClientModInitializer {

    public static final Logger LOGGER = LoggerFactory.getLogger("InsanePacket");
    public static Recorder RECORDER;

    private static KeyMapping openKey;
    private static boolean acknowledgedJoin = false;

    @Override
    public void onInitializeClient() {
        Path dir = FabricLoader.getInstance().getGameDir().resolve("insane-packet");
        try {
            Files.createDirectories(dir);
        } catch (Exception ignored) {
        }
        RECORDER = new Recorder(dir);
        Config.load();

        PacketFilter.configure(PacketFilter.defaults(), "");

        KeyMapping.Category category = KeyMapping.Category.register(
                Identifier.fromNamespaceAndPath("insanepacket", "main"));
        openKey = KeyBindingHelper.registerKeyBinding(new KeyMapping(
                "key.insanepacket.open", InputConstants.Type.KEYSYM,
                GLFW.GLFW_KEY_I, category));

        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            while (openKey.consumeClick()) {
                if (client.screen == null) {
                    boolean inGame = client.level != null && client.player != null;
                    client.setScreen(new InsanePacketScreen(RECORDER, inGame));
                }
            }
            RECORDER.tick(client);
        });

        ClientPlayConnectionEvents.JOIN.register((handler, sender, client) -> {
            if (acknowledgedJoin) return;
            acknowledgedJoin = true;
            if (!Config.isAutoRecord()) return;
            // one tick later so player/level are fully wired
            client.execute(() -> {
                if (!RECORDER.isRecording()) {
                    RECORDER.start(client);
                    LOGGER.info("InsanePacket: session auto-started on server join");
                }
            });
        });

        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> {
            acknowledgedJoin = false;
            RECORDER.onDisconnect(client);
        });

        ClientChunkEvents.CHUNK_LOAD.register((level, chunk) -> RECORDER.onChunkLoad(level, chunk));

        HudElementRegistry.addLast(Identifier.fromNamespaceAndPath("insanepacket", "hud"),
                new RecorderHud(RECORDER));
        LOGGER.info("InsanePacket initialized (sessions: {})", dir);
    }
}
