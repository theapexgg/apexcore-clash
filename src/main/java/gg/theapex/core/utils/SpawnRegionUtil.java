package gg.theapex.core.utils;

import com.sk89q.worldguard.bukkit.WGBukkit;
import com.sk89q.worldguard.protection.ApplicableRegionSet;
import com.sk89q.worldguard.protection.managers.RegionManager;
import com.sk89q.worldguard.protection.regions.ProtectedRegion;
import org.bukkit.entity.Player;

/**
 * Shared helper for checking whether a player is standing in the
 * WorldGuard "spawn" region. Mirrors the implementation in DonorFlightListener.
 */
public final class SpawnRegionUtil {

    private SpawnRegionUtil() {}

    public static boolean isInSpawn(Player player) {
        try {
            RegionManager rm = WGBukkit.getRegionManager(player.getWorld());
            if (rm == null) return false;
            ApplicableRegionSet set = rm.getApplicableRegions(player.getLocation());
            for (ProtectedRegion region : set) {
                if (region.getId().equalsIgnoreCase("spawn")) return true;
            }
        } catch (Exception ignored) {}
        return false;
    }
}
