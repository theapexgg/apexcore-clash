package gg.theapex.core.listeners;

import gg.theapex.core.ApexCore;
import gg.theapex.core.util.XPBottleUtil;
import org.bukkit.ChatColor;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.ItemStack;

public class XPBottleListener implements Listener {

    public XPBottleListener(ApexCore plugin) {
        // plugin not needed
    }

    @EventHandler
    public void onXPNoteUse(PlayerInteractEvent event) {
        if (event.getAction() != Action.RIGHT_CLICK_AIR &&
                event.getAction() != Action.RIGHT_CLICK_BLOCK) {
            return;
        }

        ItemStack item = event.getItem();
        if (item == null || item.getType() != Material.EXP_BOTTLE) {
            return;
        }

        // Strict lore validation
        if (!XPBottleUtil.isValidXPNote(item)) {
            return; // Not our bottle
        }

        event.setCancelled(true);

        Player player = event.getPlayer();
        int xpAmount = XPBottleUtil.getXPAmount(item);

        // Give XP
        player.giveExp(xpAmount);

        // Remove item
        if (item.getAmount() > 1) {
            item.setAmount(item.getAmount() - 1);
        } else {
            player.setItemInHand(null);
        }

        // Effects
        player.sendMessage(ChatColor.GREEN + "§l✓ " + ChatColor.GREEN + "Redeemed " +
                ChatColor.YELLOW + String.format("%,d", xpAmount) + ChatColor.GREEN + " XP!");
    }
}
