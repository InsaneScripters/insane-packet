package dev.insanepacket.client;

import net.minecraft.network.protocol.Packet;

/**
 * Receives every incoming packet from the Connection receive mixin (cheap,
 * any thread) and holds it until the client tick drains the queue on the
 * main thread. Mirrors {@link PacketTap} for the server-to-client direction.
 */
public final class PacketReceiveTap {

    public record Entry(Packet<?> packet, long tick, long timeMs) {
    }

    private static final java.util.Queue<Entry> QUEUE = new java.util.concurrent.ConcurrentLinkedQueue<>();
    private static volatile boolean enabled = false;
    private static volatile long tick = 0;

    private PacketReceiveTap() {
    }

    public static void setEnabled(boolean value) {
        enabled = value;
        if (!value) QUEUE.clear();
    }

    public static void setTick(long value) {
        tick = value;
    }

    public static void onReceive(Packet<?> packet) {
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
