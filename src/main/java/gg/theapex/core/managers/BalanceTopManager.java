package gg.theapex.core.managers;

import gg.theapex.core.ApexCore;
import net.milkbowl.vault.economy.Economy;
import org.bukkit.Bukkit;
import org.bukkit.OfflinePlayer;
import org.bukkit.entity.Player;
import org.bukkit.scheduler.BukkitTask;

import java.util.*;

public class BalanceTopManager {
    private final ApexCore plugin;
    private final Economy economy;
    public final List<PlayerBalance> topPlayers = new ArrayList<>();
    private long lastUpdate = 0;
    private final long UPDATE_INTERVAL = 120000L; // 2min
    private BukkitTask updateTask;

    public BalanceTopManager(ApexCore plugin) {
        this.plugin = plugin;
        this.economy = plugin.getEconomy();
        loadTopPlayers();
        startUpdateTask();
    }

    /** Stop periodic updates (call from {@link ApexCore#onDisable()} before Mongo shutdown). */
    public void shutdown() {
        if (updateTask != null) {
            updateTask.cancel();
            updateTask = null;
        }
    }

    public void updateTop() {
        if (!plugin.isEnabled()) return;
        if (System.currentTimeMillis() - lastUpdate < UPDATE_INTERVAL) return;

        Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> {
            if (!plugin.isEnabled()) return;
            try {
                Set<UUID> processedUUIDs = new HashSet<>(); // ✅ UNIQUE UUIDs only
                List<PlayerBalance> allPlayers = new ArrayList<>();

                // 1. ONLINE PLAYERS (Priority - fresh data)
                for (Player player : Bukkit.getOnlinePlayers()) {
                    double balance = economy.getBalance(player);
                    UUID uuid = player.getUniqueId();
                    allPlayers.add(new PlayerBalance(uuid, player.getName(), balance));
                    processedUUIDs.add(uuid); // Mark as processed
                }

                // 2. OFFLINE PLAYERS (ONLY if not already processed)
                for (OfflinePlayer offline : Bukkit.getOfflinePlayers()) {
                    UUID uuid = offline.getUniqueId();
                    if (processedUUIDs.contains(uuid)) continue; // ✅ SKIP duplicates

                    if (offline.hasPlayedBefore()) {
                        double balance = economy.getBalance(offline);
                        allPlayers.add(new PlayerBalance(uuid, offline.getName(), balance));
                    }
                }

                // 3. Sort DESC by balance
                allPlayers.sort(Comparator.comparingDouble((PlayerBalance pb) -> pb.balance).reversed());

                // 4. Main thread update (top 100 only)
                Bukkit.getScheduler().runTask(plugin, () -> {
                    if (!plugin.isEnabled()) return;
                    synchronized (topPlayers) {
                        topPlayers.clear();
                        int limit = Math.min(100, allPlayers.size());
                        for (int i = 0; i < limit; i++) {
                            topPlayers.add(allPlayers.get(i));
                        }
                    }
                    lastUpdate = System.currentTimeMillis();
                    plugin.getLogger().info("BalanceTop updated: " + Math.min(100, allPlayers.size()) + "/100 unique players");
                });

            } catch (Exception e) {
                plugin.getLogger().warning("Async BalanceTop update failed: " + e.getMessage());
            }
        });
    }

    private void startUpdateTask() {
        updateTask = Bukkit.getScheduler().runTaskTimerAsynchronously(plugin, () -> {
            if (!plugin.isEnabled()) return;
            updateTop();
        }, 20L, UPDATE_INTERVAL / 50L);
    }

    // ===== PREMIUM FORMATTING =====
    /** 1-based rank on the cached leaderboard (up to 100). */
    public String getTopLine(int position) {
        synchronized (topPlayers) {
            if (position < 1 || position - 1 >= topPlayers.size()) {
                return " §7#" + position + " §8| §7§o-";
            }

            PlayerBalance pb = topPlayers.get(position - 1);
            String color = getPositionColor(position);
            String formattedBalance = formatBalance(pb.balance);
            String name = pb.name != null ? pb.name : "?";

            return String.format(" %s§l#%d §8| §e%s §8| %s",
                    color, position, name, formattedBalance);
        }
    }

    public int getListedCount() {
        synchronized (topPlayers) {
            return topPlayers.size();
        }
    }

    public String getPlayerPosition(UUID uuid) {
        synchronized (topPlayers) {
            for (int i = 0; i < topPlayers.size(); i++) {
                if (topPlayers.get(i).uuid.equals(uuid)) {
                    return "#" + (i + 1);
                }
            }
        }
        return "-";
    }

    public double getPlayerBalance(UUID uuid) {
        synchronized (topPlayers) {
            for (PlayerBalance pb : topPlayers) {
                if (pb.uuid.equals(uuid)) {
                    return pb.balance;
                }
            }
        }
        OfflinePlayer offline = Bukkit.getOfflinePlayer(uuid);
        return economy.getBalance(offline);
    }

    private String getPositionColor(int position) {
        if (position == 1) return "§6";  // Gold #1
        if (position == 2) return "§f";  // Gray #2
        if (position == 3) return "§e";  // Yellow #3
        return "§7"; // Blue rest
    }

    public String formatBalance(double balance) {
        if (balance >= 1_000_000_000) return String.format("§6$%.1fB", balance / 1_000_000_000);
        if (balance >= 1_000_000) return String.format("§6$%.1fM", balance / 1_000_000);
        if (balance >= 1_000) return String.format("§e$%.1fk", balance / 1_000);
        return "§f$" + String.format("%,.0f", balance);
    }

    private void loadTopPlayers() {
        updateTop();
    }

    public void clearCachedTop() {
        synchronized (topPlayers) {
            topPlayers.clear();
        }
        lastUpdate = 0L;
    }

    private static class PlayerBalance {
        final UUID uuid;
        String name;
        final double balance;

        PlayerBalance(UUID uuid, String name, double balance) {
            this.uuid = uuid;
            this.name = name;
            this.balance = balance;
        }

        @Override
        public boolean equals(Object o) {
            if (this == o) return true;
            if (!(o instanceof PlayerBalance)) return false;
            return uuid.equals(((PlayerBalance) o).uuid);
        }

        @Override
        public int hashCode() {
            return uuid.hashCode();
        }
    }
}
