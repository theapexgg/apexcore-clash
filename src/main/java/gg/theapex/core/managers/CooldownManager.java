package gg.theapex.core.managers;

import gg.theapex.core.ApexCore;
import org.bukkit.entity.Player;
import org.bukkit.scheduler.BukkitRunnable;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

public class CooldownManager {

    private final ApexCore plugin;

    private final Map<UUID, Long> pearlCooldowns = new HashMap<>();
    private final Map<UUID, Long> godAppleCooldowns = new HashMap<>();

    private final Map<UUID, Map<String, Long>> genericCooldowns = new HashMap<>();

    public CooldownManager(ApexCore plugin) {
        this.plugin = plugin;
    }

    public boolean isPearlOnCooldown(Player p) {
        if (!pearlCooldowns.containsKey(p.getUniqueId())) return false;
        return pearlCooldowns.get(p.getUniqueId()) > System.currentTimeMillis();
    }

    public double getPearlCooldown(Player p) {
        if (!isPearlOnCooldown(p)) return 0;
        return (pearlCooldowns.get(p.getUniqueId()) - System.currentTimeMillis()) / 1000.0;
    }

    public void applyPearlCooldown(Player p) {
        pearlCooldowns.put(p.getUniqueId(), System.currentTimeMillis() + 15000);  // ↑ 15s exact

        new BukkitRunnable() {
            @Override
            public void run() {
                if (p.isOnline()) {
                    p.sendMessage("§e§lCOOLDOWN §8» §eYou can pearl again");
                }
                pearlCooldowns.remove(p.getUniqueId());
            }
        }.runTaskLater(plugin, 15 * 20L);  // ↑ 15s exact
    }

    public boolean isGodAppleCooldownBypassed(Player p) {
        if (p == null) return false;
        if (p.hasPermission("apex.staff") || p.hasPermission("apex.admin")) return true;
        if (plugin.getDuelManager() != null && plugin.getDuelManager().isInDuel(p)) return true;
        return plugin.getTournamentManager() != null && plugin.getTournamentManager().isFighting(p);
    }

    public void clearGodAppleCooldown(Player p) {
        if (p != null) godAppleCooldowns.remove(p.getUniqueId());
    }

    public boolean isGodAppleOnCooldown(Player p) {
        if (isGodAppleCooldownBypassed(p)) return false;
        Long expiry = godAppleCooldowns.get(p.getUniqueId());
        if (expiry == null) return false;
        if (expiry <= System.currentTimeMillis()) {
            godAppleCooldowns.remove(p.getUniqueId());
            return false;
        }
        return true;
    }

    public double getGodAppleCooldown(Player p) {
        if (!isGodAppleOnCooldown(p)) return 0;
        return (godAppleCooldowns.get(p.getUniqueId()) - System.currentTimeMillis()) / 1000.0;
    }

    public void applyGodAppleCooldown(Player p) {
        if (isGodAppleCooldownBypassed(p)) return;
        int seconds = Math.max(0, plugin.getConfig().getInt("combat.god-apple-cooldown-seconds", 105));
        godAppleCooldowns.put(p.getUniqueId(), System.currentTimeMillis() + (seconds * 1000L));
    }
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
        godAppleCooldowns.remove(uuid);
        genericCooldowns.remove(uuid);
    }
}
