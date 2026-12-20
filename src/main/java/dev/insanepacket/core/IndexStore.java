package dev.insanepacket.core;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** Small external index listing every recorded session. */
public final class IndexStore {

    private static final Logger LOGGER = LoggerFactory.getLogger("InsanePacket");
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

    private final Path file;
    private final JsonArray sessions = new JsonArray();

    public IndexStore(Path file) {
        this.file = file;
    }

    public synchronized void load() {
        while (sessions.size() > 0) sessions.remove(0);
        if (!Files.exists(file)) return;
        try {
            String text = Files.readString(file, StandardCharsets.UTF_8);
            JsonElement el = JsonParser.parseString(text);
            if (el.isJsonObject() && el.getAsJsonObject().has("sessions")) {
                for (JsonElement e : el.getAsJsonObject().getAsJsonArray("sessions")) sessions.add(e);
            }
        } catch (Exception e) {
            LOGGER.warn("InsanePacket: could not read index.json", e);
        }
    }

    public synchronized void add(com.google.gson.JsonObject session) {
        sessions.add(session);
        save();
    }

    private void save() {
        try {
            com.google.gson.JsonObject root = new com.google.gson.JsonObject();
            root.addProperty("format", "insanepacket-index/v1");
            root.add("sessions", sessions);
            Path tmp = file.resolveSibling(file.getFileName() + ".tmp");
            Files.writeString(tmp, GSON.toJson(root), StandardCharsets.UTF_8);
            Files.move(tmp, file, StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException e) {
            LOGGER.warn("InsanePacket: could not write index.json", e);
        }
    }
}
