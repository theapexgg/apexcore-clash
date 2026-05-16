package gg.theapex.core.utils;

import org.bukkit.ChatColor;
import org.bukkit.Material;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.util.ArrayList;
import java.util.List;

public class XPBottleUtil {

    private static final String VALID_DISPLAY = ChatColor.AQUA + "" + ChatColor.BOLD + "XP Bottle (%d XP)";
    private static final String WITHDRAW_LORE = ChatColor.GRAY + "Crafted via /withdrawxp";

    public static ItemStack createXPNote(int xpAmount, String playerName) {
        if (xpAmount <= 0 || xpAmount > 10000) return null; // Sanity bounds

        ItemStack bottle = new ItemStack(Material.EXP_BOTTLE, 1);
        ItemMeta meta = bottle.getItemMeta();

        // Consistent with ItemManager + exact XP display
        meta.setDisplayName(String.format(VALID_DISPLAY, xpAmount));

        List<String> lore = new ArrayList<>();
        lore.add(ChatColor.GRAY + "Right-click to convert to Experience.");
        lore.add(ChatColor.YELLOW + "Contains " + xpAmount + " Experience Levels.");
        lore.add("");
        lore.add(WITHDRAW_LORE); // Immutable marker line
        meta.setLore(lore);

        bottle.setItemMeta(meta);
        return bottle;
    }

    public static boolean isValidXPNote(ItemStack item) {
        if (item == null || item.getType() != Material.EXP_BOTTLE || !item.hasItemMeta()) return false;

        ItemMeta meta = item.getItemMeta();
        if (!meta.hasDisplayName() || !meta.hasLore() || meta.getLore().size() < 4) return false;

        // Exact display name + XP parsing prevents anvil forgery
        String display = meta.getDisplayName();
        if (!display.startsWith(ChatColor.AQUA.toString() + ChatColor.BOLD.toString()) ||
                !ChatColor.stripColor(display).startsWith("XP Bottle (")) {
            return false;
        }

        // Immutable withdrawxp marker prevents duplication
        List<String> lore = meta.getLore();
        return lore.get(lore.size() - 1).equals(WITHDRAW_LORE);
    }

    public static int getXPAmount(ItemStack item) {
        if (!isValidXPNote(item)) return 0;

        try {
            String display = ChatColor.stripColor(item.getItemMeta().getDisplayName());
            int start = display.indexOf("(") + 1;
            int end = display.indexOf(" XP)");

            if (start > 0 && end > start) {
                int amount = Integer.parseInt(display.substring(start, end).trim());
                return Math.max(0, Math.min(amount, 10000)); // Hard bounds
            }
        } catch (Exception ignored) {}

        return 0;
    }
}
