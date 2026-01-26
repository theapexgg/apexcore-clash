package gg.theapex.core.tasks;

import com.sk89q.worldguard.bukkit.WorldGuardPlugin;
import com.sk89q.worldguard.protection.ApplicableRegionSet;
import com.sk89q.worldguard.protection.managers.RegionManager;
import com.sk89q.worldguard.protection.regions.ProtectedRegion;
import gg.theapex.core.ApexCore;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.entity.Player;
import org.bukkit.scheduler.BukkitRunnable;

public class RegionPortalTask extends BukkitRunnable {

    private final ApexCore plugin;

    // Configurable Region Names (Case-insensitive match)
    private static final String REGION_ENTER_END = "portal_to_end";
    private static final String REGION_LEAVE_END = "portal_to_spawn";

    public RegionPortalTask(ApexCore plugin) {
        this.plugin = plugin;
    }

    @Override
    public void run() {
        for (Player p : Bukkit.getOnlinePlayers()) {
            checkPortal(p);
        }
    }

    private void checkPortal(Player p) {
        Location loc = p.getLocation();
        WorldGuardPlugin wg = (WorldGuardPlugin) Bukkit.getPluginManager().getPlugin("WorldGuard");

        // Safety check
        if (wg == null) return;
        RegionManager rm = wg.getRegionManager(loc.getWorld());
        if (rm == null) return;

        // Get regions at player's location
        ApplicableRegionSet set = rm.getApplicableRegions(loc);

        for (ProtectedRegion region : set) {
            String id = region.getId().toLowerCase();

            // 1. Enter End Portal
            if (id.contains(REGION_ENTER_END)) {
                World endWorld = getEndWorld();
                if (endWorld != null) {
                    // Exact coords: -1074 45 -1064
                    Location dest = new Location(endWorld, -1074.5, 45, -1064.5, 0f, 0f);
                    p.teleport(dest);
                    p.sendMessage("§eTeleported to Silverfish Arena");
                } else {
                    // One-time console warning if world is missing
                    if (p.isOp()) p.sendMessage("§cError: End world not found!");
                }
                return; // Stop checking after teleport
            }

            // 2. Leave End Portal - instead of tp to spawn; should tp to: -1029 13 2383
            if (id.contains(REGION_LEAVE_END)) {
                Location spawn = plugin.getSpawnManager().getSpawnLocation();
                if (spawn != null) {
                    p.teleport(spawn);
                    p.sendMessage("§aTeleported to Spawn");
                }
                return;
            }
        }
    }

    // Helper to find the End world regardless of name (DIM1, world_the_end, etc)
    private World getEndWorld() {
        World w = Bukkit.getWorld("world_the_end");
        if (w != null) return w;
        for (World world : Bukkit.getWorlds()) {
            if (world.getEnvironment() == World.Environment.THE_END) return world;
        }
        return null;
    }
}
