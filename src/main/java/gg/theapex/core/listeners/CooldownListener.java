package gg.theapex.core.listeners;

import gg.theapex.core.ApexCore;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerItemConsumeEvent;
import org.bukkit.inventory.ItemStack;

import java.text.DecimalFormat;

public class CooldownListener implements Listener {

    private final ApexCore plugin;
    private final DecimalFormat df = new DecimalFormat("0.0");

    public CooldownListener(ApexCore plugin) {
        this.plugin = plugin;
    }

    // --- ENDERPEARL HANDLER ---
    @EventHandler
    public void onPearl(PlayerInteractEvent e) {
        if (e.getAction() != Action.RIGHT_CLICK_AIR && e.getAction() != Action.RIGHT_CLICK_BLOCK) return;

        ItemStack item = e.getItem();
        if (item == null || item.getType() != Material.ENDER_PEARL) return;

        Player p = e.getPlayer();

        if (plugin.getCooldownManager().isPearlOnCooldown(p)) {
            e.setCancelled(true);
            p.updateInventory(); // Fix client-side ghost item
            double timeLeft = plugin.getCooldownManager().getPearlCooldown(p);
            p.sendMessage("§c§lCOOLDOWN §8» §7You cannot pearl for another §c" + df.format(timeLeft) + "s§7.");
        } else {
            // Apply cooldown (Event isn't cancelled, so pearl throws)
            plugin.getCooldownManager().applyPearlCooldown(p);
        }
    }

    // --- APPLE HANDLER ---
    @EventHandler
    public void onEat(PlayerItemConsumeEvent e) {
        ItemStack item = e.getItem();
        if (item == null || item.getType() != Material.GOLDEN_APPLE) return;

        // Check if it's a "Crapple" (Data 0) vs "Gapple" (Data 1)
        // Crapple = 3.5s Cooldown
        // Gapple (Enchanted) = No Cooldown

        if (item.getDurability() == 1) {
            return; // Enchanted Golden Apple (God Apple) -> No Cooldown
        }

        Player p = e.getPlayer();

        // Check Logic
        if (plugin.getCooldownManager().isAppleOnCooldown(p)) {
            e.setCancelled(true);
            double timeLeft = plugin.getCooldownManager().getAppleCooldown(p);
            p.sendMessage("§c§lCOOLDOWN §8» §7You cannot eat for another §c" + df.format(timeLeft) + "s§7.");
        } else {
            // Apply Logic
            plugin.getCooldownManager().applyAppleCooldown(p);
        }
    }
}
