package gg.theapex.core.utils;

import de.tr7zw.changeme.nbtapi.NBTItem;
import gg.theapex.core.ApexCore;
import org.bukkit.ChatColor;
import org.bukkit.Material;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.util.Locale;
import java.util.Set;

/**
 * Smart KitPvP item filter — key resolution, match logic, and god-gear bypass.
 */
public final class ItemFilterUtil {

    private ItemFilterUtil() {}

    /** Normalize a filter key string (uppercase material, optional :data suffix). */
    public static String normalizeKey(String raw) {
        if (raw == null || raw.isEmpty()) return null;
        raw = raw.trim().toUpperCase(Locale.ROOT);
        int colon = raw.indexOf(':');
        if (colon < 0) return raw;
        String mat = raw.substring(0, colon);
        String dataPart = raw.substring(colon + 1);
        try {
            int data = Integer.parseInt(dataPart);
            return mat + ":" + data;
        } catch (NumberFormatException e) {
            return mat;
        }
    }

    /** Resolve the filter key for an item stack (material or material:data). */
    public static String resolveKey(ItemStack stack) {
        if (stack == null || stack.getType() == Material.AIR) return null;
        Material type = stack.getType();
        short data = stack.getDurability();
        if (usesDataKey(type) && data != 0) {
            return type.name() + ":" + data;
        }
        if (usesDataKey(type)) {
            return type.name() + ":0";
        }
        return type.name();
    }

    /** Resolve key from held item for /itemfilter add hand. */
    public static String resolveKeyFromHand(ItemStack stack) {
        return resolveKey(stack);
    }

    private static boolean usesDataKey(Material type) {
        return type == Material.GOLDEN_APPLE;
    }

    /** Whether a plain stack is blocked by the player's filter key set. */
    public static boolean matchesFilter(ItemStack stack, Set<String> filterKeys) {
        if (stack == null || filterKeys == null || filterKeys.isEmpty()) return false;
        Material type = stack.getType();
        if (type == Material.AIR) return false;

        String matName = type.name();
        short data = stack.getDurability();

        if (filterKeys.contains(matName)) return true;
        if (usesDataKey(type)) {
            if (filterKeys.contains(matName + ":" + data)) return true;
            if (data == 0 && filterKeys.contains(matName + ":0")) return true;
        }
        return false;
    }

    /**
     * Smart bypass — enchanted gear, Apex protected items, special potions, and named gear
     * are never blocked even when their material is filtered.
     */
    public static boolean isSmartBypass(ApexCore plugin, ItemStack stack) {
        if (stack == null || stack.getType() == Material.AIR) return false;

        ItemMeta meta = stack.getItemMeta();
        if (meta != null && meta.hasEnchants()) return true;

        if (plugin != null && plugin.getItemManager() != null
                && plugin.getItemManager().isRenameProtected(stack)) {
            return true;
        }

        if (isSpecialPotion(stack)) return true;

        if (hasProtectedDisplayName(stack)) return true;

        return false;
    }

    private static boolean isSpecialPotion(ItemStack stack) {
        if (stack.getType() != Material.POTION) return false;
        try {
            NBTItem nbt = new NBTItem(stack);
            if ("special_potion".equalsIgnoreCase(nbt.getString("apex_item_type"))) {
                return true;
            }
        } catch (Exception ignored) {
        }
        ItemMeta meta = stack.getItemMeta();
        if (meta != null && meta.hasLore()) {
            for (String line : meta.getLore()) {
                String stripped = ChatColor.stripColor(line);
                if (stripped != null && stripped.startsWith("SpecialPotion:")) return true;
            }
        }
        return false;
    }

    private static boolean hasProtectedDisplayName(ItemStack stack) {
        if (!stack.hasItemMeta()) return false;
        ItemMeta meta = stack.getItemMeta();
        if (!meta.hasDisplayName()) return false;

        if (StackableItemUtil.isStackableVanillaMaterial(stack.getType())) {
            if (!meta.hasEnchants()) {
                boolean hasLore = meta.hasLore() && meta.getLore() != null && !meta.getLore().isEmpty();
                if (!hasLore) return false;
            }
        }
        return true;
    }

    /** Build material gate set from filter keys for fast pre-check. */
    public static Material materialFromKey(String key) {
        if (key == null) return null;
        String matPart = key.contains(":") ? key.substring(0, key.indexOf(':')) : key;
        return Material.matchMaterial(matPart);
    }

    /** Human-readable label for a filter key (GUI / chat). */
    public static String displayLabel(String key) {
        if (key == null) return "?";
        switch (key) {
            case "GOLDEN_APPLE:0": return "Golden Apple";
            case "GOLDEN_APPLE:1": return "Notch Apple";
            case "COOKED_BEEF": return "Steak";
            case "ENDER_PEARL": return "Ender Pearl";
            case "EXP_BOTTLE": return "XP Bottle";
            case "FISHING_ROD": return "Fishing Rod";
            case "TRIPWIRE_HOOK": return "Crate Key";
            case "SKULL_ITEM": return "Player Head";
            case "POTION": return "Potion";
            case "WEB": return "Cobweb";
            default:
                break;
        }
        return key.replace('_', ' ').toLowerCase(Locale.ROOT);
    }

    /** Create an ItemStack icon for a filter key (GUI grid). */
    public static ItemStack iconForKey(String key) {
        Material mat = materialFromKey(key);
        if (mat == null) return new ItemStack(Material.BARRIER);
        short data = 0;
        if (key.contains(":")) {
            try {
                data = (short) Integer.parseInt(key.substring(key.indexOf(':') + 1));
            } catch (NumberFormatException ignored) {
            }
        }
        return new ItemStack(mat, 1, data);
    }

    /** Whether the stack would be blocked given filter state (full pipeline). */
    public static boolean shouldBlock(ApexCore plugin, ItemStack stack, boolean enabled, Set<String> keys,
                                        Set<Material> materialGate) {
        if (!enabled || stack == null || stack.getType() == Material.AIR) return false;
        if (materialGate != null && !materialGate.isEmpty() && !materialGate.contains(stack.getType())) {
            return false;
        }
        if (isSmartBypass(plugin, stack)) return false;
        return matchesFilter(stack, keys);
    }
}
