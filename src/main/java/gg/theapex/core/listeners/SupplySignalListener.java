package gg.theapex.core.listeners;

import com.sk89q.worldguard.bukkit.WGBukkit;
import com.sk89q.worldguard.protection.ApplicableRegionSet;
import com.sk89q.worldguard.protection.managers.RegionManager;
import com.sk89q.worldguard.protection.regions.ProtectedRegion;
import gg.theapex.core.ApexCore;
import gg.theapex.core.utils.ChatUtil;
import org.bukkit.ChatColor;
import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.ItemStack;

public class SupplySignalListener implements Listener {

    private final ApexCore plugin;

    public SupplySignalListener(ApexCore plugin) {
        this.plugin = plugin;
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onFlareInteract(PlayerInteractEvent event) {
        // 1. Validation: Right-clicking a block with an item
        if (event.getAction() != Action.RIGHT_CLICK_BLOCK) return;
        if (!event.hasItem()) return;

        ItemStack item = event.getItem();

        // 2. Check if item is a Flare
        if (plugin.getSupplySignalManager().isFlare(item)) {

            // 3. Cancel event to bypass build protections
            event.setCancelled(true);

            Player player = event.getPlayer();
            Block clickedBlock = event.getClickedBlock();
            BlockFace face = event.getBlockFace();
            Block targetBlock = clickedBlock.getRelative(face);

            // 4. NEW: Check if inside Spawn Region
            if (isInSpawnRegion(player)) {
                player.sendMessage(ChatUtil.color("&6&lAPEX &8» &cSupply signals cannot be used in spawn."));
                return;
            }

            // 5. Validation: Must be air
            if (targetBlock.getType() != Material.AIR) {
                player.sendMessage(ChatUtil.color("&6&lAPEX &8» &cPlace on open ground."));
                return;
            }

            // 6. Trigger Logic
            boolean success = plugin.getSupplySignalManager().startSignal(targetBlock.getLocation(), player);

            if (success) {
                if (item.getAmount() > 1) {
                    item.setAmount(item.getAmount() - 1);
                } else {
                    player.setItemInHand(null);
                }
                player.updateInventory();
            } else {
                player.sendMessage(ChatUtil.color("&6&lAPEX &8» &cCannot place a supply signal here."));
            }
        }
    }

    // WorldGuard Helper
    private boolean isInSpawnRegion(Player p) {
        RegionManager manager = WGBukkit.getRegionManager(p.getWorld());
        if (manager == null) return false;

        ApplicableRegionSet set = manager.getApplicableRegions(p.getLocation());
        for (ProtectedRegion region : set) {
            if (region.getId().equalsIgnoreCase("spawn")) {
                return true;
            }
        }
        return false;
    }
}
