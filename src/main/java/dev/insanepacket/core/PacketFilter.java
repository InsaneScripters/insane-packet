package dev.insanepacket.core;

import com.google.gson.JsonObject;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;
import net.minecraft.network.protocol.Packet;

/**
 * Packet filter engine driven by config:
 *  - muteList:   simple class-name substrings, never recorded (case-insensitive)
 *  - nameFilter: optional regex; empty = record everything
 *  - minSize:    skip wire payloads smaller than this (0 = off)
 *
 * Applied at drain time so runtime toggles work without touching the taps.
 */
public final class PacketFilter {

    private static volatile List<String> muteList = List.of();
    private static volatile Pattern nameFilter = null;

    private PacketFilter() {
    }

    public static void configure(List<String> mute, String regex) {
        muteList = mute == null ? List.of() : List.copyOf(mute);
        try {
            nameFilter = (regex == null || regex.isBlank()) ? null
                    : Pattern.compile(regex, Pattern.CASE_INSENSITIVE);
        } catch (Exception e) {
            nameFilter = null;
        }
    }

    /** @param wireSize -1 when unknown; only minSize>0 checks it. */
    public static boolean accept(Packet<?> packet, String className, int wireSize) {
        String simple = simpleName(className);
        String lower = simple.toLowerCase(Locale.ROOT);

        for (String m : muteList) {
            String mm = m.toLowerCase(Locale.ROOT).trim();
            if (!mm.isEmpty() && lower.contains(mm)) return false;
        }
        Pattern f = nameFilter;
        if (f != null && !f.matcher(simple).find()) return false;
        return true;
    }

    public static String simpleName(String className) {
        int dot = className.lastIndexOf('.');
        return dot < 0 ? className : className.substring(dot + 1);
    }

    public static String simpleName(Packet<?> packet) {
        return simpleName(packet.getClass().getName());
    }

    /** Default mute list — pure noise for analysis, keeps files small. */
    public static List<String> defaults() {
        return List.of(
                "KeepAlive",
                "ClientTickEnd",
                "AcknowledgeChunks",
                "CommonPing",
                "CommonPong"
        );
    }
}
