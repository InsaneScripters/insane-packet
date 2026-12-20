package dev.insanepacket.client;

import net.fabricmc.api.ClientModInitializer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** InsanePacket client entrypoint. */
public final class InsanePacketClient implements ClientModInitializer {

    public static final Logger LOGGER = LoggerFactory.getLogger("InsanePacket");

    @Override
    public void onInitializeClient() {
        LOGGER.info("InsanePacket initialized");
    }
}
