package dev.insanepacket.core;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import java.util.Map;
import net.minecraft.core.component.DataComponentHolder;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.ItemEnchantments;

/**
 * Deep NBT/Component formatter for ItemStacks — Fabric Packet Logger's
 * strongest feature, reimplemented for the insanepacket projects.
 * Everything wrapped in try/catch: recording must never crash the game.
 */
public final class ItemFormatter {

    private ItemFormatter() {
    }

    /** Full item description: id, count, components (enchants etc). */
    public static JsonObject describe(ItemStack stack) {
        JsonObject o = new JsonObject();
        if (stack == null || stack.isEmpty()) {
            o.addProperty("id", "minecraft:air");
            return o;
        }
        try {
            o.addProperty("id", stack.getItem().toString());
            o.addProperty("count", stack.getCount());
            JsonObject comps = components(stack);
            if (comps.size() > 0) o.add("components", comps);
        } catch (Throwable t) {
            o.addProperty("error", t.getClass().getSimpleName());
        }
        return o;
    }

    /** Data components → JSON (enchantments, custom name, lore, damage...). */
    public static JsonObject components(DataComponentHolder holder) {
        JsonObject comps = new JsonObject();
        try {
            // enchantments — the most interesting one
            ItemEnchantments ench = holder.getComponents().get(DataComponents.ENCHANTMENTS);
            if (ench != null && !ench.isEmpty()) {
                JsonObject levels = new JsonObject();
                ench.entrySet().forEach(e -> {
                    try {
                        levels.addProperty(e.getKey().toString(), e.getIntValue());
                    } catch (Throwable ignored) {
                    }
                });
                JsonObject eo = new JsonObject();
                eo.add("levels", levels);
                comps.add("minecraft:enchantments", eo);
            }
        } catch (Throwable ignored) {
        }
        try {
            Integer dmg = holder.getComponents().get(DataComponents.DAMAGE);
            if (dmg != null) comps.addProperty("minecraft:damage", dmg);
        } catch (Throwable ignored) {
        }
        try {
            var name = holder.getComponents().get(DataComponents.CUSTOM_NAME);
            if (name != null) comps.addProperty("minecraft:custom_name", name.getString());
        } catch (Throwable ignored) {
        }
        return comps;
    }

    /** Entity metadata dump: id, uuid-ish, pos, health if living. */
    public static JsonObject describeEntity(net.minecraft.world.entity.Entity e) {
        JsonObject o = new JsonObject();
        if (e == null) return o;
        try {
            o.addProperty("id", net.minecraft.world.entity.EntityType.getKey(e.getType()).toString());
            o.addProperty("x", round(e.getX(), 3));
            o.addProperty("y", round(e.getY(), 3));
            o.addProperty("z", round(e.getZ(), 3));
        } catch (Throwable ignored) {
        }
        try {
            if (e instanceof net.minecraft.world.entity.LivingEntity le) {
                o.addProperty("health", round(le.getHealth(), 1));
            }
        } catch (Throwable ignored) {
        }
        return o;
    }

    /** Convert any PacketType registry key-ish object to "minecraft:xyz". */
    public static String idOf(Object registryKeyHolder) {
        try {
            return String.valueOf(registryKeyHolder);
        } catch (Throwable t) {
            return "unknown";
        }
    }

    /** Safe string of any component map for deep logs. */
    public static JsonElement componentsJson(Map<?, ?> map) {
        JsonObject o = new JsonObject();
        if (map == null) return o;
        for (Map.Entry<?, ?> en : map.entrySet()) {
            try {
                o.add(String.valueOf(en.getKey()),
                        com.google.gson.JsonParser.parseString(String.valueOf(en.getValue())));
            } catch (Throwable t) {
                o.addProperty(String.valueOf(en.getKey()), String.valueOf(en.getValue()));
            }
        }
        return o;
    }

    private static double round(double v, int digits) {
        double f = Math.pow(10, digits);
        return Math.round(v * f) / f;
    }
}
