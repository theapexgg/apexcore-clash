package gg.theapex.core.listeners;

import gg.theapex.core.ApexCore;
import gg.theapex.core.utils.ChatUtil;
import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.player.PlayerInteractEvent;

public class SupplyChestListener implements Listener {

    private final ApexCore plugin;

    public SupplyChestListener(ApexCore plugin) {
        this.plugin = plugin;
    }

    @EventHandler(priority = org.bukkit.event.EventPriority.HIGHEST)
    public void onChestOpen(PlayerInteractEvent event) {
        if (event.getAction() != Action.RIGHT_CLICK_BLOCK) return;

        Block block = event.getClickedBlock();
        if (block == null || block.getType() != Material.CHEST) return;

        // Check if this is a locked supply chest
        if (plugin.getSupplySignalManager().isChestLocked(block.getLocation(), event.getPlayer())) {
            event.setCancelled(true);
            String owner = plugin.getSupplySignalManager().getOwnerName(block.getLocation());
            event.getPlayer().sendMessage(ChatUtil.color("&6&lAPEX &8» &cLocked &7— &f" + owner + " &7has first claim."));
            return;
        }
    }
}
