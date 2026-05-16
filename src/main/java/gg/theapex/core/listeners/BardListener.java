package gg.theapex.core.listeners;

import gg.theapex.core.ApexCore;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryType;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.ItemStack;

public class BardListener implements Listener {

    private final ApexCore plugin;

    public BardListener(ApexCore plugin) {
        this.plugin = plugin;
    }

    /**
     * PERFORMANCE FIX: Invalidate Bard cache when armor changes
     */
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onInventoryClick(InventoryClickEvent e) {
        if (!(e.getWhoClicked() instanceof Player)) return;
        Player p = (Player) e.getWhoClicked();

        // Check if armor slot was modified
        if (e.getSlotType() == InventoryType.SlotType.ARMOR || isArmorSlot(e.getSlot())) {
            plugin.getBardManager().invalidateCache(p.getUniqueId());
        }
    }

    @EventHandler
    public void onPlayerQuit(PlayerQuitEvent e) {
        // Cleanup cache on quit
        plugin.getBardManager().invalidateCache(e.getPlayer().getUniqueId());
    }

    /**
     * Check if slot is an armor slot in player inventory (5-8)
     */
    private boolean isArmorSlot(int slot) {
        return slot >= 5 && slot <= 8;
    }

    @EventHandler
    public void onInteract(PlayerInteractEvent e) {
        if (e.getAction() != Action.RIGHT_CLICK_AIR && e.getAction() != Action.RIGHT_CLICK_BLOCK) return;

        ItemStack item = e.getItem();
        if (item == null) return;

        Material type = item.getType();

        if (type == Material.SUGAR || type == Material.BLAZE_POWDER ||
                type == Material.RABBIT_FOOT || type == Material.FEATHER ||
                type == Material.MAGMA_CREAM || type == Material.IRON_INGOT) {

            // Attempt to use Bard Item
            // The boolean return now handles all logic including region checks
            if (plugin.getBardManager().useBardItem(e.getPlayer(), item)) {
                e.setCancelled(true); // Prevent normal item use (if any)
            }
        }
    }
}
