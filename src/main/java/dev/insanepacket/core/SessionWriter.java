package dev.insanepacket.core;

import com.google.gson.Gson;
import com.google.gson.JsonObject;
import java.io.BufferedWriter;
import java.io.IOException;
import java.io.OutputStream;
import java.io.OutputStreamWriter;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.zip.GZIPOutputStream;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * One recording session file: gzipped JSON Lines (one record per line).
 * A single worker thread owns the writer; callers only enqueue objects.
 */
public final class SessionWriter {

    private static final Logger LOGGER = LoggerFactory.getLogger("InsanePacket");
    private static final Gson GSON = new Gson();
    private static final JsonObject POISON = new JsonObject();

    private final Path partPath;
    private final Path finalPath;
    private final BlockingQueue<JsonObject> queue = new LinkedBlockingQueue<>();
    private final ExecutorService worker;
    private volatile long lines = 0;
    private volatile boolean failed = false;

    public SessionWriter(Path dir, String name) throws IOException {
        Files.createDirectories(dir);
        this.partPath = dir.resolve(name + ".jsonl.gz.part");
        this.finalPath = dir.resolve(name + ".jsonl.gz");
        this.worker = Executors.newSingleThreadExecutor(r -> {
            Thread t = new Thread(r, "insanepacket-writer");
            t.setDaemon(true);
            return t;
        });
        this.worker.submit(this::run);
    }

    public Path finalPath() {
        return finalPath;
    }

    public long lines() {
        return lines;
    }

    public boolean failed() {
        return failed;
    }

    public void write(JsonObject record) {
        if (record != null) queue.add(record);
    }

    private void run() {
        try (OutputStream fos = Files.newOutputStream(partPath);
             GZIPOutputStream gz = new GZIPOutputStream(fos, 1 << 16);
             BufferedWriter w = new BufferedWriter(new OutputStreamWriter(gz, StandardCharsets.UTF_8), 1 << 16)) {
            while (true) {
                JsonObject o = queue.take();
                if (o == POISON) break;
                w.write(GSON.toJson(o));
                w.write('\n');
                if (++lines % 64 == 0) w.flush();
            }
            w.flush();
        } catch (InterruptedException ie) {
            Thread.currentThread().interrupt();
            failed = true;
        } catch (Exception e) {
            failed = true;
            LOGGER.warn("InsanePacket: session write failed", e);
        }
    }

    /** Flushes remaining records, closes the file and renames .part -> final. */
    public Future<?> closeAsync() {
        queue.add(POISON);
        Future<?> f = worker.submit(() -> {
            try {
                Files.move(partPath, finalPath, StandardCopyOption.REPLACE_EXISTING);
            } catch (Exception e) {
                LOGGER.warn("InsanePacket: could not finalize session file", e);
            }
        });
        worker.shutdown();
        return f;
    }

    public void closeAndWait(long timeoutMs) {
        Future<?> f = closeAsync();
        try {
            f.get(timeoutMs, TimeUnit.MILLISECONDS);
            worker.awaitTermination(2, TimeUnit.SECONDS);
        } catch (Exception ignored) {
            // file may still be finalized in the background
        }
    }
}
