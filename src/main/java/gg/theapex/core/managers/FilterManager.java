package gg.theapex.core.managers;

import gg.theapex.core.ApexCore;
import gg.theapex.core.data.PlayerData;
import org.bukkit.ChatColor;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import java.util.ArrayList;
import java.util.List;

public class FilterManager {

    private final ApexCore plugin;

    public FilterManager(ApexCore plugin) {
        this.plugin = plugin;
    }

    // --- COMMANDS ---
    public void toggleFilter(Player player) {
        PlayerData data = plugin.getPlayerDataManager().getData(player);
        if (data == null) return;

        data.setFilterEnabled(!data.isFilterEnabled());
        plugin.getPlayerDataManager().savePlayer(player.getUniqueId()); // ✅ FIXED

        String status = data.isFilterEnabled() ? "§a§lENABLED" : "§c§lDISABLED";
        player.sendMessage("§7Filter status: " + status);
    }

    public void listFilter(Player player) {
        PlayerData data = plugin.getPlayerDataManager().getData(player);
        if (data == null) return;

        player.sendMessage("§7Status: §f" + (data.isFilterEnabled() ? "§a§lON" : "§c§lOFF"));

        if (data.getJunkFilter().isEmpty()) {
            player.sendMessage("§e§l• §7No junk items filtered");
        } else {
            player.sendMessage("§e§lFiltered Items §8(" + data.getJunkFilter().size() + ")");
            for (String item : data.getJunkFilter()) {
                player.sendMessage("  §7▸ §f" + item);
            }
        }
        sendFooter(player);
    }

    public void addJunkItem(Player player, String materialName) {
        PlayerData data = plugin.getPlayerDataManager().getData(player);
        if (data == null) return;

        if (data.addJunkItem(materialName)) {
            plugin.getPlayerDataManager().savePlayer(player.getUniqueId()); // ✅ FIXED

            player.sendMessage("§c§lFILTER §8» §7Added to filter");
            player.sendMessage("§c§lFILTER §8» §7- §6" + materialName);
        } else {
            player.sendMessage("§c§lFILTER §8» §7Already in filter:");
            player.sendMessage("§c§lFILTER §8» §7- §6" + materialName);
        }
    }

    public void removeJunkItem(Player player, String materialName) {
        PlayerData data = plugin.getPlayerDataManager().getData(player);
        if (data == null) return;

        if (data.removeJunkItem(materialName)) {
            plugin.getPlayerDataManager().savePlayer(player.getUniqueId()); // ✅ FIXED

            player.sendMessage("§c§lFILTER §8» §7Removed from filter:");
            player.sendMessage("§c§lFILTER §8» §7- §6" + materialName);
        } else {
            player.sendMessage("§c§lFILTER §8» §7Not found in filter:");
            player.sendMessage("§c§lFILTER §8» §7- §6" + materialName);
        }
    }

    // --- PICKUP CHECK ---
    public boolean shouldBlockPickup(Player player, Material material) {
        PlayerData data = plugin.getPlayerDataManager().getData(player);
        return data != null && data.isJunkItem(material);
    }

    // --- PRETTY UI HELPERS (Java 8 Compatible) ---
    private String repeatChar(char ch, int count) {
        char[] chars = new char[count];
        java.util.Arrays.fill(chars, ch);
        return new String(chars);
    }

    private void sendFooter(Player player) {
        player.sendMessage("§7§o /filter add <item|hand> §8| §7/filter remove <item>");
    }

    // --- LEGACY SUPPORT (for GUI/command compatibility) ---
    public List<String> getFilteredItems(Player player) {
        PlayerData data = plugin.getPlayerDataManager().getData(player);
        return data != null ? data.getJunkFilter() : new ArrayList<String>();
    }

    public boolean isFilterEnabled(Player player) {
        PlayerData data = plugin.getPlayerDataManager().getData(player);
        return data != null && data.isFilterEnabled();
    }
}
