package gg.theapex.core.listeners;

import gg.theapex.core.ApexCore;
import gg.theapex.core.data.PlayerData;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.spigotmc.event.player.PlayerSpawnLocationEvent;

import java.util.UUID;

public class SpawnListener implements Listener {

    private final ApexCore plugin;

    public SpawnListener(ApexCore plugin) {
        this.plugin = plugin;
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onSpawnLoc(PlayerSpawnLocationEvent event) {
        Player player = event.getPlayer();
        UUID uuid = player.getUniqueId();

        // First join → Force spawn
        if (!plugin.getPlayerDataManager().hasPlayedBefore(uuid)) {
            Location spawn = plugin.getSpawnManager().getSpawnLocation();
            if (spawn != null) event.setSpawnLocation(spawn);
            return;
        }

        // Returning player: Try cache first (instant)
        Location cached = plugin.getCachedLastLocs().get(uuid);

        // FIX: Removed "end" from unsafe check so players can rejoin in the farm
        if (cached != null && cached.getWorld() != null && isSafeWorld(cached)) {
            event.setSpawnLocation(cached);
        } else {
            // No cache or unsafe → fallback spawn
            Location spawn = plugin.getSpawnManager().getSpawnLocation();
            if (spawn != null) event.setSpawnLocation(spawn);

            // Async Load: Check disk if cache missed
            Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> {
                plugin.getPlayerDataManager().loadPlayer(uuid);
                PlayerData data = plugin.getPlayerDataManager().getData(uuid);

                if (data != null && data.getLastLocation() != null) {
                    Location last = data.getLastLocation();

                    // Same fix here: Allow rejoining in the End
                    if (isSafeWorld(last)) {
                        plugin.cacheLastLoc(uuid, last);

                        // Teleport them back to where they were
                        Bukkit.getScheduler().runTask(plugin, () -> {
                            Player p = Bukkit.getPlayer(uuid);
                            if (p != null && !p.isDead()) {
                                p.teleport(last);
                            }
                        });
                    }
                }
                data.setHasPlayed(true);
            });
        }
    }

    // ✅ FIXED: Allowed "end" world so grinding spots are saved
    private boolean isSafeWorld(Location loc) {
        String worldName = loc.getWorld().getName().toLowerCase();
        // Only block Nether if you really want to. Allowed End.
        return !worldName.contains("nether");
    }

    // Removed isSafeHeight check to prevent issues with End islands (y=45 is low but valid)
}
