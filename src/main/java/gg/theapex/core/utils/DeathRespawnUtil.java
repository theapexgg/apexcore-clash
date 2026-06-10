package gg.theapex.core.utils;

import gg.theapex.core.ApexCore;
import net.minecraft.server.v1_8_R3.EntityPlayer;
import net.minecraft.server.v1_8_R3.PacketPlayOutEntityStatus;
import org.bukkit.Bukkit;
import org.bukkit.craftbukkit.v1_8_R3.entity.CraftPlayer;
import org.bukkit.entity.Player;

/**
 * Death visuals and optional auto-respawn timing (OITC only).
 */
public final class DeathRespawnUtil {

    private static final String CONFIG_PATH = "death.forced-respawn-delay-ticks";
    /** OITC auto-respawn only — normal/duel deaths use vanilla respawn + death screen. */
    private static final int DEFAULT_OITC_AUTO_RESPAWN_TICKS = 40;

    private DeathRespawnUtil() {}

    /**
     * Re-broadcasts the vanilla death status packet so nearby clients play the fall pose.
     * Scheduled 1 tick after death so the server finishes entity death sync first (1.8.9).
     * Safe to call from {@code PlayerDeathEvent} MONITOR.
     */
    public static void playDeathAnimation(ApexCore plugin, Player player) {
        if (plugin == null || player == null) return;
        Bukkit.getScheduler().runTaskLater(plugin, () -> broadcastDeathAnimation(player), 1L);
    }

    private static void broadcastDeathAnimation(Player player) {
        if (player == null || !player.isOnline() || !player.isDead()) return;
        try {
            EntityPlayer handle = ((CraftPlayer) player).getHandle();
            PacketPlayOutEntityStatus packet = new PacketPlayOutEntityStatus(handle, (byte) 3);
            for (Player viewer : player.getWorld().getPlayers()) {
                if (viewer.getLocation().distanceSquared(player.getLocation()) > 64 * 64) continue;
                ((CraftPlayer) viewer).getHandle().playerConnection.sendPacket(packet);
            }
        } catch (Throwable ignored) {
            // NMS unavailable — vanilla death still applies when respawn is not forced.
        }
    }

    /** Delay before OITC {@code spigot().respawn()} (auto-respawn arenas only). */
    public static int getOitcAutoRespawnDelayTicks(ApexCore plugin) {
        int ticks = plugin.getConfig().getInt(CONFIG_PATH, DEFAULT_OITC_AUTO_RESPAWN_TICKS);
        if (ticks < 1) return 1;
        if (ticks > 200) return 200;
        return ticks;
    }
}
