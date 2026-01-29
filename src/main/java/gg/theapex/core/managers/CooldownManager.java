package gg.theapex.core.managers;

import gg.theapex.core.ApexCore;
import org.bukkit.entity.Player;
import org.bukkit.scheduler.BukkitRunnable;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

public class CooldownManager {

    private final ApexCore plugin;

    // Existing cooldowns
    private final Map<UUID, Long> pearlCooldowns = new HashMap<>();
    private final Map<UUID, Long> appleCooldowns = new HashMap<>();

    // Message throttling (Anti-Spam)
    private final Map<UUID, Long> appleMsgCooldowns = new HashMap<>();

    // Generic cooldowns
    private final Map<UUID, Map<String, Long>> genericCooldowns = new HashMap<>();

    public CooldownManager(ApexCore plugin) {
        this.plugin = plugin;
    }

    // =============================================================================
    // EXISTING PEARL/APPLE
    // =============================================================================

    public boolean isPearlOnCooldown(Player p) {
        if (!pearlCooldowns.containsKey(p.getUniqueId())) return false;
        return pearlCooldowns.get(p.getUniqueId()) > System.currentTimeMillis();
    }

    public double getPearlCooldown(Player p) {
        if (!isPearlOnCooldown(p)) return 0;
        return (pearlCooldowns.get(p.getUniqueId()) - System.currentTimeMillis()) / 1000.0;
    }

    public void applyPearlCooldown(Player p) {
        pearlCooldowns.put(p.getUniqueId(), System.currentTimeMillis() + 14900);

        new BukkitRunnable() {
            @Override
            public void run() {
                if (p.isOnline()) {
                    p.sendMessage("§e§lCOOLDOWN §8» §7You can pearl again.");
                }
                pearlCooldowns.remove(p.getUniqueId());
            }
        }.runTaskLater(plugin, 14 * 20L);
    }

    public boolean isAppleOnCooldown(Player p) {
        if (!appleCooldowns.containsKey(p.getUniqueId())) return false;
        return appleCooldowns.get(p.getUniqueId()) > System.currentTimeMillis();
    }

    /**
     * Checks if we should send the "You cannot eat" message.
     * Prevents chat spam by limiting this message to once every 1.5 seconds.
     */
    public boolean shouldSendAppleMessage(Player p) {
        long now = System.currentTimeMillis();
        long lastMsg = appleMsgCooldowns.getOrDefault(p.getUniqueId(), 0L);

        // If 1.5 seconds haven't passed since the last error message, suppress this one
        if (now - lastMsg < 1500) {
            return false;
        }

        appleMsgCooldowns.put(p.getUniqueId(), now);
        return true;
    }

    public double getAppleCooldown(Player p) {
        if (!isAppleOnCooldown(p)) return 0;
        return (appleCooldowns.get(p.getUniqueId()) - System.currentTimeMillis()) / 1000.0;
    }

    public void applyAppleCooldown(Player p) {
        appleCooldowns.put(p.getUniqueId(), System.currentTimeMillis() + 4000);

        new BukkitRunnable() {
            @Override
            public void run() {
                if (p.isOnline()) {
                    p.sendMessage("§e§lCOOLDOWN §8» §7You can eat golden apples again.");
                }
                appleCooldowns.remove(p.getUniqueId());
            }
        }.runTaskLater(plugin, (long) (3.5 * 20L));
    }

    // =============================================================================
    // GENERIC COOLDOWNS
    // =============================================================================

    public void applyCooldown(Player player, String identifier, int cooldownSeconds) {
        UUID uuid = player.getUniqueId();
        long expiryTime = System.currentTimeMillis() + (cooldownSeconds * 1000L);

        genericCooldowns.computeIfAbsent(uuid, k -> new HashMap<>());
        genericCooldowns.get(uuid).put(identifier, expiryTime);

        new BukkitRunnable() {
            @Override
            public void run() {
                Map<String, Long> playerCooldowns = genericCooldowns.get(uuid);
                if (playerCooldowns != null) {
                    playerCooldowns.remove(identifier);
                    if (playerCooldowns.isEmpty()) {
                        genericCooldowns.remove(uuid);
                    }
                }
            }
        }.runTaskLater(plugin, (long) (cooldownSeconds * 20L));
    }

    public boolean hasCooldown(Player player, String identifier) {
        UUID uuid = player.getUniqueId();
        Map<String, Long> playerCooldowns = genericCooldowns.get(uuid);
        if (playerCooldowns == null) return false;

        Long expiry = playerCooldowns.get(identifier);
        if (expiry == null) return false;

        boolean onCooldown = expiry > System.currentTimeMillis();
        if (!onCooldown) {
            playerCooldowns.remove(identifier);
            if (playerCooldowns.isEmpty()) {
                genericCooldowns.remove(uuid);
            }
        }
        return onCooldown;
    }

    public long getCooldownRemaining(Player player, String identifier) {
        UUID uuid = player.getUniqueId();
        Map<String, Long> playerCooldowns = genericCooldowns.get(uuid);
        if (playerCooldowns == null) return 0;

        Long expiry = playerCooldowns.get(identifier);
        if (expiry == null) return 0;

        long remaining = (expiry - System.currentTimeMillis()) / 1000L;
        return Math.max(0, remaining);
    }

    public void clearCooldown(Player player, String identifier) {
        UUID uuid = player.getUniqueId();
        Map<String, Long> playerCooldowns = genericCooldowns.get(uuid);
        if (playerCooldowns != null) {
            playerCooldowns.remove(identifier);
            if (playerCooldowns.isEmpty()) {
                genericCooldowns.remove(uuid);
            }
        }
    }

    public void cleanupPlayer(UUID uuid) {
        pearlCooldowns.remove(uuid);
        appleCooldowns.remove(uuid);
        appleMsgCooldowns.remove(uuid); // Cleanup msg throttle
        genericCooldowns.remove(uuid);
    }
}
