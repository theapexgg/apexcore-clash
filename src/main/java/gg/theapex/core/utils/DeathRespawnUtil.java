package gg.theapex.core.utils;

import gg.theapex.core.ApexCore;
import net.minecraft.server.v1_8_R3.EntityPlayer;
import net.minecraft.server.v1_8_R3.PacketPlayOutEntityStatus;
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
     * Safe to call from {@code PlayerDeathEvent} MONITOR.
     */
    public static void playDeathAnimation(Player player) {
        if (player == null || !player.isOnline()) return;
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
