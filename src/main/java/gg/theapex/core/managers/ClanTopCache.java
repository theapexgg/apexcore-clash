package gg.theapex.core.managers;

import gg.theapex.core.ApexCore;
import gg.theapex.core.data.Clan;
import org.bukkit.Bukkit;
import org.bukkit.OfflinePlayer;
import org.bukkit.scheduler.BukkitRunnable;

import java.util.*;
import java.util.stream.Collectors;

public class ClanTopCache extends BukkitRunnable {
    private final ApexCore plugin;
    private static List<CachedClan> topClans = new ArrayList<>();

    public ClanTopCache(ApexCore plugin) {
        this.plugin = plugin;
    }

    @Override
    public void run() {
        if (plugin.getClanManager() == null) return;

        // 1. Sort asynchronously (prevents TPS freezing)
        List<Clan> sorted = plugin.getClanManager().getAllClans().stream()
                .sorted(Comparator.comparingDouble(Clan::getPoints).reversed())
                .limit(10) // Expanded to Top 10 for better retention
                .collect(Collectors.toList());

        List<CachedClan> newCache = new ArrayList<>();

        // 2. Resolve offline players async to avoid Mojang API main-thread blocks
        for (Clan clan : sorted) {
            String leaderName = "Unknown";
            if (clan.getLeader() != null) {
                OfflinePlayer op = Bukkit.getOfflinePlayer(clan.getLeader());
                if (op.hasPlayedBefore() || op.isOnline()) leaderName = op.getName();
            }
            newCache.add(new CachedClan(clan, leaderName));
        }

        // 3. Thread-safe swap
        topClans = newCache;

        // Keep podium NPCs synced with latest ranking.
        if (plugin.getClanTopNPCManager() != null) {
            plugin.getClanTopNPCManager().scheduleRefresh();
        }
    }

    /** Clears the static podium snapshot after a deliberate clan DB wipe. */
    public static void clearStaticTop() {
        topClans = new ArrayList<>();
    }

    public static List<CachedClan> getTopClans() {
        return topClans;
    }

    public static class CachedClan {
        public final Clan clan;
        public final String leaderName;

        public CachedClan(Clan clan, String leaderName) {
            this.clan = clan;
            this.leaderName = leaderName;
        }
    }
}
