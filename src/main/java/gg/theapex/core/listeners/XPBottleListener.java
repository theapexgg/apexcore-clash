package gg.theapex.core.listeners;

import gg.theapex.core.ApexCore;
import gg.theapex.core.utils.XPBottleUtil;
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

    private final ApexCore plugin;

    public XPBottleListener(ApexCore plugin) {
        this.plugin = plugin;
    }

    @EventHandler
    public void onXPNoteUse(PlayerInteractEvent event) {
        if (event.getAction() != Action.RIGHT_CLICK_AIR &&
                event.getAction() != Action.RIGHT_CLICK_BLOCK) {
            return;
        }

        Player player = event.getPlayer();
        ItemStack item = player.getItemInHand(); // Use player hand directly, not event item

        if (item == null || item.getType() != Material.EXP_BOTTLE || !item.hasItemMeta()) {
            return;
        }

        // Strict validation prevents anvil exploits
        if (!XPBottleUtil.isValidXPNote(item)) {
            return;
        }

        int xpAmount = XPBottleUtil.getXPAmount(item);

        // Bounds check prevents economy abuse
        if (xpAmount <= 0 || xpAmount > 10000) { // Reasonable max for withdrawxp
            player.sendMessage(ChatColor.RED + "Invalid XP Bottle.");
            return;
        }

        event.setCancelled(true);
        consumeItem(player, item);

        // Apply XP
        player.giveExp(xpAmount);

        // Effects
        player.sendMessage(ChatColor.GREEN + "§l✓ " + ChatColor.GREEN + "Redeemed " +
                ChatColor.YELLOW + String.format("%,d", xpAmount) + ChatColor.GREEN + " XP!");
        player.playSound(player.getLocation(), Sound.LEVEL_UP, 1f, 1.2f);
    }

    private void consumeItem(Player player, ItemStack item) {
        if (item.getAmount() > 1) {
            item.setAmount(item.getAmount() - 1);
        } else {
            player.setItemInHand(null);
        }
        player.updateInventory(); // Critical: Prevents 1.8 ghost items
    }
}
