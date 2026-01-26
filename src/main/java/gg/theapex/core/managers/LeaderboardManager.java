package gg.theapex.core.managers;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import gg.theapex.core.ApexCore;
import gg.theapex.core.data.PlayerData;
import gg.theapex.core.utils.LocationAdapter;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.scheduler.BukkitRunnable;

import java.io.File;
import java.io.FileReader;
import java.io.Reader;
import java.util.*;
import java.util.stream.Collectors;

public class LeaderboardManager {

    private final ApexCore plugin;
    private final Gson gson;
    private final File dataFolder;

    // Cached Leaderboards (Top 10)
    private List<PlayerData> topKills = new ArrayList<>();
    private List<PlayerData> topKDR = new ArrayList<>();
    private List<PlayerData> topStreak = new ArrayList<>();
    private List<PlayerData> topTargetKills = new ArrayList<>();

    public LeaderboardManager(ApexCore plugin) {
        this.plugin = plugin;
        this.dataFolder = new File(plugin.getDataFolder(), "userdata");

        GsonBuilder gb = new GsonBuilder().setPrettyPrinting();
        gb.registerTypeAdapter(Location.class, LocationAdapter.INSTANCE);
        this.gson = gb.create();

        // Initial load (async)
        refreshLeaderboards();

        // Auto-refresh every 10 minutes (12000 ticks)
        startAutoRefresh();
    }

    // ========================
    // REFRESH LOGIC (Async)
    // ========================
    public void refreshLeaderboards() {
        new BukkitRunnable() {
            @Override
            public void run() {
                List<PlayerData> allPlayers = loadAllPlayers();

                // Sort and cache Top 10 for each category
                topKills = allPlayers.stream()
                        .sorted(Comparator.comparingInt(PlayerData::getKills).reversed())
                        .limit(10)
                        .collect(Collectors.toList());

                topKDR = allPlayers.stream()
                        .filter(p -> p.getDeaths() > 0)
                        .sorted(Comparator.comparingDouble(PlayerData::getKDR).reversed())
                        .limit(10)
                        .collect(Collectors.toList());

                topStreak = allPlayers.stream()
                        .sorted(Comparator.comparingInt(PlayerData::getBestStreak).reversed())
                        .limit(10)
                        .collect(Collectors.toList());

                topTargetKills = allPlayers.stream()
                        .sorted(Comparator.comparingInt(PlayerData::getTargetKills).reversed())
                        .limit(10)
                        .collect(Collectors.toList());

                plugin.getLogger().info("Leaderboards refreshed! Loaded " + allPlayers.size() + " players.");
            }
        }.runTaskAsynchronously(plugin);
    }

    // ========================
    // LOAD ALL PLAYER FILES
    // ========================
    private List<PlayerData> loadAllPlayers() {
        List<PlayerData> players = new ArrayList<>();

        if (!dataFolder.exists()) {
            plugin.getLogger().warning("Userdata folder not found!");
            return players;
        }

        File[] files = dataFolder.listFiles((dir, name) -> name.endsWith(".json"));

        if (files == null || files.length == 0) {
            plugin.getLogger().info("No player data files found.");
            return players;
        }

        for (File file : files) {
            try (Reader reader = new FileReader(file)) {
                PlayerData data = gson.fromJson(reader, PlayerData.class);

                if (data != null) {
                    // [PATCH] ASYNC NAME RESOLUTION
                    if (data.getName() == null || data.getName().equals("null")) {
                        try {
                            String uuidStr = file.getName().replace(".json", "");
                            UUID uuid = UUID.fromString(uuidStr);

                            if (data.getUuid() == null) {
                                data.setUuid(uuid); // This will now work
                            }

                            String offlineName = Bukkit.getOfflinePlayer(uuid).getName();
                            if (offlineName != null) {
                                data.setName(offlineName);
                            }
                        } catch (Exception ignored) {}
                    }

                    data.initCollections();
                    players.add(data);
                }
            } catch (Exception e) {
                plugin.getLogger().warning("Failed to load leaderboard data: " + file.getName());
            }
        }

        return players;
    }

    private void startAutoRefresh() {
        new BukkitRunnable() {
            @Override
            public void run() {
                refreshLeaderboards();
            }
        }.runTaskTimerAsynchronously(plugin, 12000L, 12000L); // Every 10 minutes
    }

    public List<PlayerData> getTopKills() { return new ArrayList<>(topKills); }
    public List<PlayerData> getTopKDR() { return new ArrayList<>(topKDR); }
    public List<PlayerData> getTopStreak() { return new ArrayList<>(topStreak); }
    public List<PlayerData> getTopTargetKills() { return new ArrayList<>(topTargetKills); }
}
