package gg.theapex.core.listeners;

import gg.theapex.core.ApexCore;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerRespawnEvent;

public class RespawnListener implements Listener {

    private final ApexCore plugin;

    public RespawnListener(ApexCore plugin) {
        this.plugin = plugin;
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onRespawn(PlayerRespawnEvent event) {
        final Player player = event.getPlayer();

        // ✅ CRITICAL FIX: Skip logic if player is in a Duel
        // DuelManager handles its own respawns/spectating
        if (plugin.getDuelManager().isInDuel(player)) {
            return;
        }

        // ✅ CRITICAL FIX: Skip logic if player is in an active Event (TDM, etc.)
        // EventManager/ArenaEvent handles team respawns
        if (plugin.getEventManager().isPlayerInEvent(player)) {
            return;
        }

        // ✅ CRITICAL FIX: Skip logic if player is Combat Tagged
        // Prevents bypassing tag restrictions or glitches on death
        if (plugin.getCombatManager().isTagged(player)) {
            return;
        }

        // --- Standard Spawn Logic (Only for normal open-world deaths) ---

        // 1. Force Spawn Location
        Location spawn = plugin.getSpawnManager().getSpawnLocation();
        if (spawn != null) {
            event.setRespawnLocation(spawn);
        }

        // 2. Reset Status (Health, Food, Potions)
        player.setMaximumNoDamageTicks(20);
        player.setNoDamageTicks(20);
        player.setHealth(player.getMaxHealth());
        player.setFoodLevel(20);

        for (org.bukkit.potion.PotionEffect effect : player.getActivePotionEffects()) {
            player.removePotionEffect(effect.getType());
        }

        // 3. Equip Kit (Delayed slightly to ensure inventory is ready)
        // Only run this if we are SURE they are at spawn and not in a special mode
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            if (!player.isOnline()) return;

            // Re-check conditions to be absolutely safe
            if (!plugin.getDuelManager().isInDuel(player) &&
                    !plugin.getEventManager().isPlayerInEvent(player)) {
                plugin.getKitManager().equipPlayer(player);
            }
        }, 5L);
    }
}
