package gg.theapex.core.listeners;

import gg.theapex.core.ApexCore;
import gg.theapex.core.utils.AbsorptionUtil;
import gg.theapex.core.utils.StackableItemUtil;
import org.bukkit.Material;
import org.bukkit.entity.EnderPearl;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.entity.ProjectileLaunchEvent;
import org.bukkit.event.player.PlayerItemConsumeEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.scheduler.BukkitRunnable;

import java.text.DecimalFormat;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public class CooldownListener implements Listener {

    private static final long GOD_APPLE_MSG_COOLDOWN_MS = 1000L;

    private final ApexCore plugin;
    private final DecimalFormat df = new DecimalFormat("0.0");
    private final Map<UUID, Long> lastGodAppleMsgAt = new ConcurrentHashMap<>();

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

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onGodAppleInteract(PlayerInteractEvent e) {
        Action action = e.getAction();
        if (action != Action.RIGHT_CLICK_AIR && action != Action.RIGHT_CLICK_BLOCK) return;

        ItemStack item = e.getItem();
        if (!StackableItemUtil.isEnchantedGoldenApple(item)) return;

        Player player = e.getPlayer();
        if (!plugin.getCooldownManager().isGodAppleOnCooldown(player)) return;

        e.setCancelled(true);
        plugin.getServer().getScheduler().runTask(plugin, player::updateInventory);
        sendGodAppleCooldownMessage(player);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onGodAppleConsume(PlayerItemConsumeEvent e) {
        ItemStack item = e.getItem();
        if (!StackableItemUtil.isEnchantedGoldenApple(item)) return;

        // Interact handler blocks starts while on CD; apply CD only when vanilla consume succeeds.
        plugin.getCooldownManager().applyGodAppleCooldown(e.getPlayer());
    }

    /**
     * Regular gapples use vanilla Absorption I. Stale NMS absorption HP (e.g. from Rhino pet cleanup
     * edge cases) can inflate hearts above the normal 2-heart cap — clamp after vanilla applies.
     */
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onRegularGappleConsume(PlayerItemConsumeEvent e) {
        if (!StackableItemUtil.isRegularGoldenApple(e.getItem())) return;

        Player player = e.getPlayer();
        new BukkitRunnable() {
            private int runs = 0;

            @Override
            public void run() {
                runs++;
                if (!player.isOnline()) {
                    cancel();
                    return;
                }

                PotionEffect absorption = getActiveEffect(player, PotionEffectType.ABSORPTION);
                if (absorption == null) {
                    // Vanilla regular gapple absorption has ended.
                    cancel();
                    return;
                }

                if (absorption.getAmplifier() > 0) {
                    // Respect stronger sources (e.g. enchanted gapple).
                    cancel();
                    return;
                }

                if (AbsorptionUtil.getAbsorptionHearts(player) > AbsorptionUtil.REGULAR_GAPPLE_ABSORPTION_HP) {
                    AbsorptionUtil.setAbsorptionHearts(player, AbsorptionUtil.REGULAR_GAPPLE_ABSORPTION_HP);
                }

                // Keep clamping briefly in case another listener/task mutates absorption later in the tick stream.
                if (runs >= 40) {
                    cancel();
                }
            }
        }.runTaskTimer(plugin, 1L, 1L);
    }

    private void sendGodAppleCooldownMessage(Player player) {
        long now = System.currentTimeMillis();
        UUID id = player.getUniqueId();
        Long last = lastGodAppleMsgAt.get(id);
        if (last != null && now - last < GOD_APPLE_MSG_COOLDOWN_MS) return;
        lastGodAppleMsgAt.put(id, now);

        double timeLeft = plugin.getCooldownManager().getGodAppleCooldown(player);
        player.sendMessage("§c§lCOOLDOWN §8» §7You cannot eat another god apple for §c" + df.format(timeLeft) + "s§7.");
    }

    private PotionEffect getActiveEffect(Player player, PotionEffectType type) {
        for (PotionEffect effect : player.getActivePotionEffects()) {
            if (effect.getType().equals(type)) return effect;
        }
        return null;
    }

    // Normal golden apple: no cooldown enforced — vanilla behaviour remains intentional for KitPvP.
}
