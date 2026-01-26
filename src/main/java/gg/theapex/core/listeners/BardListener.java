package gg.theapex.core.listeners;

import gg.theapex.core.ApexCore;
import org.bukkit.Material;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.ItemStack;

public class BardListener implements Listener {

    private final ApexCore plugin;

    public BardListener(ApexCore plugin) {
        this.plugin = plugin;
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
