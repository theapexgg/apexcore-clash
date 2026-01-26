package gg.theapex.core.listeners;

import gg.theapex.core.ApexCore;
import gg.theapex.core.duels.DuelKit;
import org.bukkit.ChatColor;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.inventory.ItemStack;

public class DuelGUIListener implements Listener {

    private final ApexCore plugin;

    public DuelGUIListener(ApexCore plugin) {
        this.plugin = plugin;
    }

    @EventHandler
    public void onClick(InventoryClickEvent e) {
        if (!e.getView().getTitle().equals("Select Duel Kit")) return;

        e.setCancelled(true);

        if (!(e.getWhoClicked() instanceof Player)) return;
        Player p = (Player) e.getWhoClicked();

        ItemStack item = e.getCurrentItem();
        if (item == null || item.getType() == Material.AIR) return;

        if (!item.hasItemMeta() || !item.getItemMeta().hasDisplayName()) return;

        // Find kit by name
        String name = ChatColor.stripColor(item.getItemMeta().getDisplayName());

        DuelKit selected = null;
        for (DuelKit kit : DuelKit.values()) {
            if (kit.getDisplayName().equalsIgnoreCase(name)) {
                selected = kit;
                break;
            }
        }

        if (selected != null) {
            p.closeInventory();
            plugin.getDuelManager().sendRequest(p, selected);
        }
    }
}
