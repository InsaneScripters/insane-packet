package dev.insanepacket.client;

import java.util.Queue;
import java.util.concurrent.ConcurrentLinkedQueue;
import net.minecraft.network.protocol.Packet;

/**
 * Receives every outgoing packet from the Connection mixin (cheap, any thread)
 * and holds it until the client tick drains the queue on the main thread.
 */
public final class PacketTap {

    public record Entry(Packet<?> packet, long tick, long timeMs) {
    }

    private static final Queue<Entry> QUEUE = new ConcurrentLinkedQueue<>();
    private static volatile boolean enabled = false;
    private static volatile long tick = 0;

    private PacketTap() {
    }

    public static void setEnabled(boolean value) {
        enabled = value;
        if (!value) QUEUE.clear();
    }

    public static void setTick(long value) {
        tick = value;
    }

    public static void onSend(Packet<?> packet) {
        if (!enabled || packet == null) return;
        if (QUEUE.size() > 50000) QUEUE.poll();
        QUEUE.add(new Entry(packet, tick, System.currentTimeMillis()));
    }

    public static Entry poll() {
        return QUEUE.poll();
    }

    public static void clear() {
        QUEUE.clear();
    }
}
