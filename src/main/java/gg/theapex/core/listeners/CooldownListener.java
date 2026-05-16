package gg.theapex.core.listeners;

import gg.theapex.core.ApexCore;
import org.bukkit.Material;
import org.bukkit.entity.EnderPearl;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.entity.ProjectileLaunchEvent;
import org.bukkit.inventory.ItemStack;

import java.text.DecimalFormat;

public class CooldownListener implements Listener {

    private final ApexCore plugin;
    private final DecimalFormat df = new DecimalFormat("0.0");

    public CooldownListener(ApexCore plugin) {
        this.plugin = plugin;
    }

    @EventHandler(priority = EventPriority.HIGHEST) // enforce even if other plugins run
    public void onPearlInteract(PlayerInteractEvent e) {
        Action a = e.getAction();
        if (a != Action.RIGHT_CLICK_AIR && a != Action.RIGHT_CLICK_BLOCK) return;

        ItemStack item = e.getItem();
        if (item == null || item.getType() != Material.ENDER_PEARL) return;

        Player p = e.getPlayer();

        if (plugin.getCooldownManager().isPearlOnCooldown(p)) {
            e.setCancelled(true);

            // 1.8 client desync prevention
            plugin.getServer().getScheduler().runTask(plugin, p::updateInventory);

            double timeLeft = plugin.getCooldownManager().getPearlCooldown(p);
            p.sendMessage("§c§lCOOLDOWN §8» §7You cannot pearl for another §c" + df.format(timeLeft) + "s§7.");
        }
        // else: DO NOT apply cooldown here (wait until pearl actually launches)
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onPearlLaunch(ProjectileLaunchEvent e) {
        if (!(e.getEntity() instanceof EnderPearl)) return;
        if (!(e.getEntity().getShooter() instanceof Player)) return;

        Player p = (Player) e.getEntity().getShooter();

        // If on cooldown somehow, hard-cancel launch.
        if (plugin.getCooldownManager().isPearlOnCooldown(p)) {
            e.setCancelled(true);
            plugin.getServer().getScheduler().runTask(plugin, p::updateInventory);
            return;
        }

        plugin.getCooldownManager().applyPearlCooldown(p);
    }

    // Normal golden apple: no cooldown enforced — vanilla behaviour is intentional for KitPvP.
    // Enchanted golden apple (durability == 1) is likewise unrestricted here.
}
