package gg.theapex.core.commands;

import gg.theapex.core.ApexCore;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.Location;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.scheduler.BukkitTask;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

public class SpawnCommand implements CommandExecutor {
    private final ApexCore plugin;
    private final Map<UUID, BukkitTask> pendingTasks = new HashMap<>();
    private final Map<UUID, Long> startTimes = new HashMap<>();
    private final Map<UUID, Location> initialLocations = new HashMap<>();

    public SpawnCommand(ApexCore plugin) {
        this.plugin = plugin;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!(sender instanceof Player)) {
            sender.sendMessage(ChatColor.RED + "Only players can use this command!");
            return true;
        }

        Player player = (Player) sender;
        UUID playerId = player.getUniqueId();

        // CANCEL PENDING TELEPORT
        if (pendingTasks.containsKey(playerId)) {
            pendingTasks.remove(playerId).cancel();
            startTimes.remove(playerId);
            initialLocations.remove(playerId);
            player.sendMessage(ChatColor.RED + "§cTeleport to spawn cancelled!");
            return true;
        }

        // COOLDOWN CHECK (5s total)
        long remaining = plugin.getCooldownManager().getCooldownRemaining(player, "spawn");
        if (remaining > 0) {
            player.sendMessage(ChatColor.RED + "§c&lCOOLDOWN §8» §7Spawn command " + remaining + "s cooldown");
            return true;
        }

        // 5s COUNTDOWN WITH REPEATING BLOCK CHECK (like Parkour)
        final Location origin = player.getLocation().clone();
        final long startTime = System.currentTimeMillis();
        final UUID finalPlayerId = playerId;
        final Player finalPlayer = player;

        initialLocations.put(playerId, origin);
        startTimes.put(playerId, startTime);

        player.sendMessage(ChatColor.GREEN + "§7Teleporting to spawn in §65 §7seconds...");

        BukkitTask task = new BukkitRunnable() {
            @Override
            public void run() {
                // Check online
                if (!finalPlayer.isOnline()) {
                    cancel();
                    return;
                }

                // Exact BLOCK check (allows looking around)
                Location current = finalPlayer.getLocation();
                if (current.getBlockX() != origin.getBlockX() ||
                        current.getBlockY() != origin.getBlockY() ||
                        current.getBlockZ() != origin.getBlockZ()) {
                    cancel();
                    pendingTasks.remove(finalPlayerId);
                    startTimes.remove(finalPlayerId);
                    initialLocations.remove(finalPlayerId);
                    finalPlayer.sendMessage(ChatColor.RED + "§cTeleport cancelled! §7You moved too far.");
                    return;
                }

                // 5 seconds elapsed → teleport
                if (System.currentTimeMillis() - startTime >= 5000) {
                    cancel();
                    try {
                        plugin.getSpawnManager().teleportToSpawn(finalPlayer);
                        finalPlayer.sendMessage(ChatColor.GREEN + "§aTeleported to spawn!");
                    } catch (Exception e) {
                        finalPlayer.sendMessage(ChatColor.RED + "§cTeleport failed! Contact staff");
                        plugin.getLogger().warning("Spawn teleport failed for " + finalPlayer.getName() + ": " + e.getMessage());
                    } finally {
                        pendingTasks.remove(finalPlayerId);
                        startTimes.remove(finalPlayerId);
                        initialLocations.remove(finalPlayerId);
                    }
                }
            }
        }.runTaskTimer(plugin, 0L, 1L);  // Every tick check

        pendingTasks.put(playerId, task);
        plugin.getCooldownManager().applyCooldown(player, "spawn", 4);  // 4s cooldown

        return true;
    }
}
