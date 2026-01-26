package gg.theapex.core.util;

import org.bukkit.Material;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.util.ArrayList;
import java.util.List;

public class XPBottleUtil {

    private static final String VALID_LORE_1 = "§7Redeemable XP";
    private static final String VALID_LORE_2 = "§7Claim %d of XP";

    public static ItemStack createXPNote(int xpAmount, String playerName) {
        ItemStack bottle = new ItemStack(Material.EXP_BOTTLE, 1);
        ItemMeta meta = bottle.getItemMeta();
        meta.setDisplayName("§6§lXP Bottle");

        List<String> lore = new ArrayList<>();
        lore.add(VALID_LORE_1);
        lore.add(String.format(VALID_LORE_2, xpAmount));  // Exact match line
        lore.add("");
        lore.add("§7§oRight-click to redeem");
        meta.setLore(lore);
        bottle.setItemMeta(meta);
        return bottle;
    }

    public static boolean isValidXPNote(ItemStack item) {
        if (item == null || item.getType() != Material.EXP_BOTTLE) return false;

        ItemMeta meta = item.getItemMeta();
        if (meta == null || !meta.hasLore() || meta.getLore().size() < 2) return false;

        List<String> lore = meta.getLore();
        return lore.get(0).equals(VALID_LORE_1) &&
                lore.get(1).startsWith("§7Claim ");  // Exact format check
    }

    public static int getXPAmount(ItemStack item) {
        if (!isValidXPNote(item)) return 0;

        ItemMeta meta = item.getItemMeta();
        List<String> lore = meta.getLore();

        try {
            String claimLine = lore.get(1);  // "§7Claim 20000 of XP"
            String numberPart = claimLine.replace("§7Claim ", "").replace(" of XP", "");
            return Integer.parseInt(numberPart);
        } catch (Exception e) {
            return 0;
        }
    }
}
