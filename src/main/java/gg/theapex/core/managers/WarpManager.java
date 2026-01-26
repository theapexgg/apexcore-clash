package gg.theapex.core.managers;

import gg.theapex.core.ApexCore;
import org.bukkit.ChatColor;
import org.bukkit.Location;
import org.bukkit.Sound;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.scheduler.BukkitTask;

import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public class WarpManager {

    private final ApexCore plugin;
    private final Map<String, Location> warps = new HashMap<>();

    // --- Teleport State Maps ---
    private final Map<UUID, BukkitTask> pendingTeleports = new ConcurrentHashMap<>();
    private final Map<UUID, Location> startLocations = new ConcurrentHashMap<>();

    public WarpManager(ApexCore plugin) {
        this.plugin = plugin;
        loadWarps();
    }

    /**
     * Centralized teleport logic with warmup, movement check, and permission bypass.
     */
    public void teleportWithWarmup(Player player, Location target, String warpName) {
        UUID uuid = player.getUniqueId();

        if (pendingTeleports.containsKey(uuid)) {
            player.sendMessage(ChatColor.RED + "Teleport is already in progress!");
            return;
        }

        // 1. Instant Teleport (Bypass)
        if (player.hasPermission("apex.warp.bypass")) {
            player.teleport(target);
            player.sendMessage(ChatColor.GREEN + "Teleported to " + ChatColor.YELLOW + warpName.toUpperCase());
            player.playSound(player.getLocation(), Sound.ENDERMAN_TELEPORT, 1f, 1f);
            return;
        }

        // 2. Start Warmup
        Location startLoc = player.getLocation();
        startLocations.put(uuid, startLoc);

        player.sendMessage(ChatColor.GREEN + "Teleporting to " + ChatColor.YELLOW + warpName.toUpperCase() + ChatColor.GREEN + " in 5 seconds...");
        player.sendMessage(ChatColor.GRAY + "Don't move!");

        BukkitTask task = new BukkitRunnable() {
            int seconds = 5;

            @Override
            public void run() {
                // Safety Check: Player Offline
                if (!player.isOnline()) {
                    cancelTeleport(uuid);
                    return;
                }

                // Movement Check
                Location current = player.getLocation();
                Location initial = startLocations.get(uuid);

                if (initial == null ||
                        current.getBlockX() != initial.getBlockX() ||
                        current.getBlockY() != initial.getBlockY() ||
                        current.getBlockZ() != initial.getBlockZ()) {

                    player.sendMessage(ChatColor.RED + "Teleport cancelled! You moved.");
                    cancelTeleport(uuid);
                    return;
                }

                // Countdown finished
                if (seconds <= 0) {
                    player.teleport(target);
                    player.playSound(player.getLocation(), Sound.ENDERMAN_TELEPORT, 1f, 1.2f);
                    player.sendMessage(ChatColor.GOLD + "Warped to " + ChatColor.YELLOW + warpName.toUpperCase());
                    cancelTeleport(uuid);
                } else {
                    seconds--;
                }
            }
        }.runTaskTimer(plugin, 0L, 20L); // 20 ticks = 1 second

        pendingTeleports.put(uuid, task);
    }

    public void cancelTeleport(UUID uuid) {
        BukkitTask task = pendingTeleports.remove(uuid);
        if (task != null) task.cancel();
        startLocations.remove(uuid);
    }

    // --- Storage & Config Logic ---

    public void loadWarps() {
        warps.clear();
        FileConfiguration config = plugin.getWarpsConfig();
        if (!config.contains("warps")) return;

        ConfigurationSection warpsSection = config.getConfigurationSection("warps");
        for (String warpName : warpsSection.getKeys(false)) {
            ConfigurationSection warp = warpsSection.getConfigurationSection(warpName);
            if (plugin.getServer().getWorld(warp.getString("world")) == null) {
                plugin.getLogger().warning("Skipping warp '" + warpName + "' - World not loaded.");
                continue;
            }

            Location loc = new Location(
                    plugin.getServer().getWorld(warp.getString("world")),
                    warp.getDouble("x"),
                    warp.getDouble("y"),
                    warp.getDouble("z"),
                    (float) warp.getDouble("yaw"),
                    (float) warp.getDouble("pitch")
            );
            warps.put(warpName.toLowerCase(), loc);
        }
    }

    public void saveWarp(String name, Location loc) {
        name = name.toLowerCase();
        FileConfiguration config = plugin.getWarpsConfig();
        config.set("warps." + name + ".world", loc.getWorld().getName());
        config.set("warps." + name + ".x", loc.getX());
        config.set("warps." + name + ".y", loc.getY());
        config.set("warps." + name + ".z", loc.getZ());
        config.set("warps." + name + ".yaw", loc.getYaw());
        config.set("warps." + name + ".pitch", loc.getPitch());
        plugin.saveWarpsConfig();
        warps.put(name, loc.clone());
    }

    public void deleteWarp(String name) {
        name = name.toLowerCase();
        warps.remove(name);
        FileConfiguration config = plugin.getWarpsConfig();
        config.set("warps." + name, null);
        plugin.saveWarpsConfig();
    }

    public Location getWarp(String name) {
        return warps.get(name.toLowerCase());
    }

    public Set<String> getWarpNames() {
        return warps.keySet();
    }

    public boolean hasWarp(String name) {
        return warps.containsKey(name.toLowerCase());
    }
}
