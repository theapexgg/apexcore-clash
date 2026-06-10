package gg.theapex.core.listeners;

import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerTeleportEvent;

/**
 * Mitigates vanilla ender-pearl upward-scan behavior near {@link Material#BARRIER}
 * boundaries and clips into solid blocks at the landing spot.
 */
public class PearlSafetyListener implements Listener {

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onPearlTeleport(PlayerTeleportEvent event) {
        if (event.getCause() != PlayerTeleportEvent.TeleportCause.ENDER_PEARL) return;

        Location dest = event.getTo();
        if (dest == null || dest.getWorld() == null) return;

        if (hasBarrierNearby(dest)) {
            event.setCancelled(true);
            return;
        }

        World world = dest.getWorld();
        Block feet = world.getBlockAt(dest);
        Block head = world.getBlockAt(dest.getBlockX(), dest.getBlockY() + 1, dest.getBlockZ());

        if (feet.getType().isSolid() || head.getType().isSolid()) {
            Location safe = findSafeBelow(dest);
            if (safe != null) {
                event.setTo(safe);
            } else {
                event.setCancelled(true);
            }
        }
    }

    private boolean hasBarrierNearby(Location loc) {
        World world = loc.getWorld();
        int baseX = loc.getBlockX();
        int baseY = loc.getBlockY();
        int baseZ = loc.getBlockZ();

        for (int dx = -1; dx <= 1; dx++) {
            for (int dy = -1; dy <= 1; dy++) {
                for (int dz = -1; dz <= 1; dz++) {
                    if (world.getBlockAt(baseX + dx, baseY + dy, baseZ + dz).getType() == Material.BARRIER) {
                        return true;
                    }
                }
            }
        }
        return false;
    }

    private Location findSafeBelow(Location loc) {
        World world = loc.getWorld();
        for (int i = 1; i <= 3; i++) {
            Location candidate = loc.clone().subtract(0, i, 0);
            Block feet = world.getBlockAt(candidate);
            Block head = world.getBlockAt(candidate.getBlockX(), candidate.getBlockY() + 1, candidate.getBlockZ());
            Block floor = world.getBlockAt(candidate.getBlockX(), candidate.getBlockY() - 1, candidate.getBlockZ());
            if (!feet.getType().isSolid() && !head.getType().isSolid() && floor.getType().isSolid()) {
                return candidate;
            }
        }
        return null;
    }
}
