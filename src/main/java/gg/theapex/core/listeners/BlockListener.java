package gg.theapex.core.listeners;

import gg.theapex.core.ApexCore;
import gg.theapex.core.crates.Crate;
import gg.theapex.core.gui.CrateOpenGUI;
import gg.theapex.core.gui.CratePreviewGUI;
import org.bukkit.ChatColor;
import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.ItemStack;

public class BlockListener implements Listener {
    private final ApexCore plugin;

    public BlockListener(ApexCore plugin) {
        this.plugin = plugin;
    }

    @EventHandler
    public void onBlockInteract(PlayerInteractEvent event) {
        if (!event.hasBlock() || event.getClickedBlock() == null) return;

        Player p = event.getPlayer();
        Block block = event.getClickedBlock();
        Action action = event.getAction();

        // 1. Check if the block is a crate
        Crate crate = plugin.getCrateManager().getCrateAt(block.getLocation());
        if (crate == null) return;

        event.setCancelled(true);

        // 2. Left Click = Preview
        if (action == Action.LEFT_CLICK_BLOCK) {
            CratePreviewGUI.open(p, crate);
            return;
        }

        // 3. Right Click = Open
        if (action == Action.RIGHT_CLICK_BLOCK) {

            // FIX: Get the item actually in the hand
            ItemStack itemInHand = p.getItemInHand();

            // Check if hand is empty or not the correct key
            if (!plugin.getCrateManager().isKey(itemInHand, crate)) {
                p.sendMessage(ChatColor.RED + "You must hold a " + crate.getDisplayName() + " Key to open this!");
                return;
            }

            // Open with the item in hand
            CrateOpenGUI.open(p, crate, itemInHand);
        }
    }
}
