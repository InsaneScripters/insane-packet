package dev.insanepacket.core;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.nio.file.Files;
import java.nio.file.Path;
import net.fabricmc.loader.api.FabricLoader;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** Small JSON configuration stored in config/insanepacket.json. */
public final class Config {

    private static final Logger LOGGER = LoggerFactory.getLogger("InsanePacket");
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static final Path FILE = FabricLoader.getInstance().getConfigDir().resolve("insanepacket.json");

    private static boolean autoRecord = false;

    private Config() {
    }

    public static synchronized void load() {
        try {
            if (!Files.exists(FILE)) {
                return;
            }
            JsonObject o = JsonParser.parseString(Files.readString(FILE)).getAsJsonObject();
            if (o.has("autoRecord")) {
                autoRecord = o.get("autoRecord").getAsBoolean();
            }
        } catch (Throwable t) {
            LOGGER.warn("InsanePacket: could not read config", t);
        }
    }

    public static boolean isAutoRecord() {
        return autoRecord;
    }

    public static synchronized void setAutoRecord(boolean value) {
        autoRecord = value;
        save();
    }

    private static void save() {
        try {
            Path parent = FILE.getParent();
            if (parent != null) {
                Files.createDirectories(parent);
            }
            JsonObject o = new JsonObject();
            o.addProperty("autoRecord", autoRecord);
            Files.writeString(FILE, GSON.toJson(o) + "\n");
        } catch (Throwable t) {
            LOGGER.warn("InsanePacket: could not save config", t);
        }
    }
}
