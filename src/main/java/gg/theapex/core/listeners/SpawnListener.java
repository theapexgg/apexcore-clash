package gg.theapex.core.listeners;

import gg.theapex.core.ApexCore;
import org.bukkit.Location;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.AsyncPlayerPreLoginEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.spigotmc.event.player.PlayerSpawnLocationEvent;

public class SpawnListener implements Listener {

    private final ApexCore plugin;

    public SpawnListener(ApexCore plugin) {
        this.plugin = plugin;
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onAsyncLogin(AsyncPlayerPreLoginEvent e) {
        if (e.getLoginResult() == AsyncPlayerPreLoginEvent.Result.ALLOWED) {
            try {
                // FIXED: Now passing both arguments to match PlayerDataManager
                plugin.getPlayerDataManager().loadProfile(e.getUniqueId(), e.getName());
            } catch (Exception ex) {
                plugin.getLogger().severe("Async Profile Load failed for " + e.getName());
            }
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onSpawnLoc(PlayerSpawnLocationEvent e) {
        Player p = e.getPlayer();
        if (!plugin.getPlayerDataManager().hasPlayedBefore(p.getUniqueId())) {
            Location spawn = plugin.getEventManager().getLocation("lobby", "main", "spawn");
            if (spawn != null) e.setSpawnLocation(spawn);
        }
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent e) {
        Player p = e.getPlayer();
        if (!plugin.getPlayerDataManager().hasPlayedBefore(p.getUniqueId())) {
            Location spawn = plugin.getEventManager().getLocation("lobby", "main", "spawn");
            if (spawn != null) p.teleport(spawn);
        }
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        plugin.getPlayerDataManager().unloadData(e.getPlayer().getUniqueId());
    }
}