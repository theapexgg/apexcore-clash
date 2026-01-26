package gg.theapex.core.listeners;

import gg.theapex.core.ApexCore;
import gg.theapex.core.duels.Duel;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.Location;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.player.PlayerCommandPreprocessEvent;
import org.bukkit.event.player.PlayerQuitEvent;

import java.util.Arrays;
import java.util.List;

public class DuelListener implements Listener {

    private final ApexCore plugin;

    // Commands allowed during a duel
    private static final List<String> ALLOWED_COMMANDS = Arrays.asList(
            "/msg", "/tell", "/r", "/reply", "/w", "/report"
    );

    public DuelListener(ApexCore plugin) {
        this.plugin = plugin;
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onCommand(PlayerCommandPreprocessEvent e) {
        Player player = e.getPlayer();

        if (!plugin.getDuelManager().isInDuel(player)) {
            return;
        }

        String message = e.getMessage().toLowerCase();
        String command = message.split(" ")[0];

        // Allow whitelisted commands
        for (String allowed : ALLOWED_COMMANDS) {
            if (command.startsWith(allowed)) {
                return;
            }
        }

        // Block everything else
        e.setCancelled(true);
        player.sendMessage(ChatColor.RED + "✖ Commands are disabled during duels!");
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onDeath(PlayerDeathEvent e) {
        Player victim = e.getEntity();

        Duel duel = plugin.getDuelManager().getDuel(victim);
        if (duel == null || !duel.isActive()) return;

        // 1. Handle Drops & Messages
        e.getDrops().clear();
        e.setDroppedExp(0);
        e.setDeathMessage(null);

        // 2. Logic
        Player winner = duel.getOpponent(victim);
        plugin.getDuelManager().endDuel(duel, winner);

        // 3. Immediate Respawn
        // We run this 1 tick later to allow Spigot to process the death event fully
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            if (victim.isOnline()) {
                victim.spigot().respawn();
            }
        }, 2L);
    }

    @EventHandler(priority = EventPriority.LOWEST) // Run early to ensure we catch data before unload
    public void onQuit(PlayerQuitEvent e) {
        Player player = e.getPlayer();

        Duel duel = plugin.getDuelManager().getDuel(player);
        if (duel == null || !duel.isActive()) return;

        // Player quit = Automatic Forfeit
        Player winner = duel.getOpponent(player);

        // 1. Announce win
        if (winner != null && winner.isOnline()) {
            winner.sendMessage(ChatColor.GREEN + "✔ " + player.getName() + " disconnected. You win!");
        }

        // 2. End Duel cleanly
        plugin.getDuelManager().endDuel(duel, winner);

        // 3. CRITICAL FIX: Override the "Last Location" persistence
        // The default quit logic might try to save their location (Arena).
        // We forcefully overwrite it to Spawn so they login at spawn, not the arena.
        Location spawn = plugin.getSpawnManager().getSpawnLocation();
        if (spawn != null) {
            // Assuming access to your persistence manager here
            plugin.getPlayerDataManager().setLastLocation(player.getUniqueId(), spawn);
            player.teleport(spawn); // Try to teleport the entity object itself before it vanishes
        }
    }
}
