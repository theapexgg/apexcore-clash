package gg.theapex.core.listeners;

import org.bukkit.ChatColor;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;

public class EnchantListListener implements Listener {

    @EventHandler
    public void onClick(InventoryClickEvent e) {
        // Strictly check the title we set in the command
        if (e.getView().getTitle().equals(ChatColor.DARK_GRAY + "Enchantment List")) {
            // Stop all interaction (Cant take, cant shift-click)
            e.setCancelled(true);
        }
    }
}
