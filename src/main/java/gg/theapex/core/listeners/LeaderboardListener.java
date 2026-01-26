package gg.theapex.core.listeners;

import gg.theapex.core.ApexCore;
import org.bukkit.ChatColor;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;

public class LeaderboardListener implements Listener {

    private final ApexCore plugin;

    public LeaderboardListener(ApexCore plugin) {
        this.plugin = plugin;
    }

    @EventHandler
    public void onClick(InventoryClickEvent e) {
        String title = e.getView().getTitle();

        // Check if it's a leaderboard GUI
        if (!title.contains("Leaderboard") && !title.contains("Top 10")) return;

        e.setCancelled(true);

        if (e.getCurrentItem() == null || e.getCurrentItem().getType() == Material.AIR) return;
        if (!(e.getWhoClicked() instanceof Player)) return;

        Player p = (Player) e.getWhoClicked();
        Material clicked = e.getCurrentItem().getType();

        // Main Menu Navigation
        if (title.contains("Leaderboards")) {
            if (clicked == Material.DIAMOND_SWORD) {
                plugin.getLeaderboardGUI().openLeaderboard(p, "kills");
            } else if (clicked == Material.GOLDEN_APPLE) {
                plugin.getLeaderboardGUI().openLeaderboard(p, "kdr");
            } else if (clicked == Material.BLAZE_POWDER) {
                plugin.getLeaderboardGUI().openLeaderboard(p, "streak");
            } else if (clicked == Material.BOW) {
                plugin.getLeaderboardGUI().openLeaderboard(p, "target");
            }
        }

        // Back Button in Sub-Menus
        else if (clicked == Material.ARROW) {
            plugin.getLeaderboardGUI().openMainMenu(p);
        }
    }
}
