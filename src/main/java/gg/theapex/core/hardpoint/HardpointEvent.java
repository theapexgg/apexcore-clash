package gg.theapex.core.hardpoint;

import com.sk89q.worldguard.bukkit.WGBukkit;
import com.sk89q.worldguard.bukkit.WorldGuardPlugin;
import com.sk89q.worldguard.protection.managers.RegionManager;
import com.sk89q.worldguard.protection.regions.ProtectedRegion;
import com.sk89q.worldguard.protection.ApplicableRegionSet;
import gg.theapex.core.ApexCore;
import gg.theapex.core.data.Clan;
import gg.theapex.core.managers.HardpointManager;
import gg.theapex.core.utils.ChatUtil;
import gg.theapex.core.utils.TitleUtils;
import org.bukkit.*;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.HandlerList;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.scheduler.BukkitTask;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

/**
 * HardpointEvent — a single active Hardpoint event instance.
 *
 * Rotates through zones from the configured pool, tracks Clan scoring,
 * handles contested state, displays bossbar + scoreboard, and rewards winners.
 */
public class HardpointEvent implements Listener {

    private static final String PREFIX = HardpointManager.PREFIX;

    // ── State ─────────────────────────────────────────────────────────────────
    private final ApexCore  plugin;
    private final HardpointManager manager;

    private boolean active = false;
    private boolean ended  = false;

    // Zone rotation
    private List<String> zoneRotation;
    private int currentZoneIndex = 0;
    private String activeZoneName = null;
    private ProtectedRegion activeRegion = null;

    // Timers
    private int eventTimeRemaining;   // seconds remaining for entire event
    private int zoneTimeRemaining;    // seconds remaining for current zone

    // Scoring — clanId → totalPoints
    private final Map<String, Integer> clanScores = new ConcurrentHashMap<String, Integer>();
    // Solo scoring — UUID → totalPoints
    private final Map<UUID, Integer> soloScores = new ConcurrentHashMap<UUID, Integer>();
    // Current zone's points earned (resets per zone rotation)
    private int currentZonePointsAwarded = 0;

    // Clan holding state
    private String controllingClanId = null;  // null = no one, or contested
    private boolean contested = false;

    private BukkitTask mainTask;
    private BukkitTask timeoutTask;

    public HardpointEvent(ApexCore plugin, HardpointManager manager) {
        this.plugin  = plugin;
        this.manager = manager;
    }

    // ── Lifecycle ─────────────────────────────────────────────────────────────

    public void start() {
        active = true;
        ended  = false;

        eventTimeRemaining = manager.getEventDuration();
        zoneTimeRemaining  = manager.getZoneDuration();

        // Build zone rotation (shuffle to avoid predictability)
        zoneRotation = new ArrayList<String>(manager.getZonePool());
        Collections.shuffle(zoneRotation);

        // Register events
        Bukkit.getPluginManager().registerEvents(this, plugin);

        // ── Server announcement ───────────────────────────────────────────────
        broadcastStart();

        // Activate first zone
        rotateZone();

        // ── Main tick task (every second for timers + scoring) ────────────────
        mainTask = new BukkitRunnable() {
            @Override public void run() {
                if (!active) { cancel(); return; }
                tick();
            }
        }.runTaskTimer(plugin, 20L, 20L);

        // ── Hard timeout (fallback safety) ────────────────────────────────────
        timeoutTask = Bukkit.getScheduler().runTaskLater(plugin, new Runnable() {
            @Override public void run() {
                if (active) forceEnd("Event duration exceeded.");
            }
        }, 20L * (manager.getEventDuration() + 30));
    }

    /**
     * Main tick — runs every second.
     */
    private void tick() {
        eventTimeRemaining--;
        zoneTimeRemaining--;

        // Check if event time is up
        if (eventTimeRemaining <= 0) {
            endEvent();
            return;
        }

        // Check if zone should rotate
        if (zoneTimeRemaining <= 0) {
            rotateZone();
            return;
        }

        // ── Zone control logic ────────────────────────────────────────────────
        if (activeRegion == null) return;

        // Detect players in zone + their clans
        Map<String, List<Player>> clansInZone = new HashMap<String, List<Player>>();
        List<Player> soloPlayersInZone = new ArrayList<Player>();

        for (Player p : Bukkit.getOnlinePlayers()) {
            if (isPlayerInActiveZone(p)) {
                Clan clan = plugin.getClanManager().getClanByPlayer(p);
                if (clan != null) {
                    clansInZone.computeIfAbsent(clan.getId(), k -> new ArrayList<Player>()).add(p);
                } else {
                    soloPlayersInZone.add(p);
                }
            }
        }

        // ── Determine contested / controlling state ──────────────────────────
        if (clansInZone.isEmpty() && soloPlayersInZone.isEmpty()) {
            // Zone empty
            controllingClanId = null;
            contested = false;
        } else if (clansInZone.size() > 1 || (clansInZone.size() == 1 && !soloPlayersInZone.isEmpty())) {
            // Multiple clans, or clan + solo players → contested
            contested = true;
            controllingClanId = null;
        } else if (clansInZone.size() == 1 && soloPlayersInZone.isEmpty()) {
            // Single clan holding
            String clanId = clansInZone.keySet().iterator().next();
            contested = false;
            if (!clanId.equals(controllingClanId)) {
                // New clan captured
                controllingClanId = clanId;
                Clan clan = plugin.getClanManager().getClanById(clanId);
                if (clan != null) {
                    String zone = buildDisplayName(activeZoneName);
                    broadcast(cc(PREFIX + "&e" + clan.getName() + " &7secured &6" + zone
                            + " &8• &aUncontested"));
                }
            }
        } else if (clansInZone.isEmpty() && !soloPlayersInZone.isEmpty()) {
            // Only solo players → they score individually
            contested = false;
            controllingClanId = null;
        }

        // ── Award points ──────────────────────────────────────────────────────
        if (!contested) {
            // Check zone point cap
            if (currentZonePointsAwarded >= manager.getMaxPointsPerZone()) {
                // Cap reached, no more points for this zone
                return;
            }

            int pointsThisTick = manager.getPointsPerSecond();

            if (controllingClanId != null) {
                // Clan holding
                clanScores.merge(controllingClanId, pointsThisTick, Integer::sum);
                currentZonePointsAwarded += pointsThisTick;
            } else if (!soloPlayersInZone.isEmpty()) {
                // Solo players split points evenly
                int perPlayer = Math.max(1, pointsThisTick / soloPlayersInZone.size());
                for (Player p : soloPlayersInZone) {
                    soloScores.merge(p.getUniqueId(), perPlayer, Integer::sum);
                }
                currentZonePointsAwarded += pointsThisTick;
            }
        }
    }

    // ── Zone rotation ─────────────────────────────────────────────────────────

    private void rotateZone() {
        if (zoneRotation.isEmpty()) {
            forceEnd("No zones available.");
            return;
        }

        currentZoneIndex = (currentZoneIndex + 1) % zoneRotation.size();
        activeZoneName = zoneRotation.get(currentZoneIndex);
        currentZonePointsAwarded = 0;
        zoneTimeRemaining = manager.getZoneDuration();

        // Load WorldGuard region
        World world = Bukkit.getWorld("world"); // Change if needed
        if (world == null) {
            forceEnd("World not found.");
            return;
        }
        RegionManager rm = WGBukkit.getPlugin().getRegionManager(world);
        if (rm == null) {
            forceEnd("WorldGuard RegionManager not found.");
            return;
        }
        activeRegion = rm.getRegion(activeZoneName);
        if (activeRegion == null) {
            plugin.getLogger().warning("[Hardpoint] Region '" + activeZoneName + "' not found! Skipping.");
            rotateZone(); // Skip to next
            return;
        }

        // Reset control state
        controllingClanId = null;
        contested = false;

        String displayName = buildDisplayName(activeZoneName);
        broadcast(cc(PREFIX + "&7Objective &8» &6" + displayName
                + " &8• &7Rotates in &e" + formatTime(zoneTimeRemaining)));
        for (Player p : Bukkit.getOnlinePlayers()) {
            TitleUtils.sendTitle(p, cc("&6&l✦ HARDPOINT"), cc("&7Now active &8» &f" + displayName), 10, 45, 15);
            p.playSound(p.getLocation(), Sound.NOTE_PLING, 1f, 1.4f);
        }
    }

    // ── End conditions ────────────────────────────────────────────────────────

    private void endEvent() {
        if (ended) return;
        ended = true;
        active = false;
        cleanup();
        announceWinners();
        manager.onEventEnd();
    }

    public void forceEnd(String reason) {
        if (ended) return;
        ended = true;
        active = false;
        cleanup();
        broadcast(cc(PREFIX + "&cEvent force-ended &8— &7" + reason));
        manager.onEventEnd();
    }

    private void cleanup() {
        if (mainTask    != null) { mainTask.cancel(); mainTask = null; }
        if (timeoutTask != null) { timeoutTask.cancel(); timeoutTask = null; }

        // Clear action bars
        Bukkit.getScheduler().runTaskLater(plugin, new Runnable() {
            @Override public void run() {
                for (Player p : Bukkit.getOnlinePlayers()) TitleUtils.sendActionBar(p, "");
            }
        }, 5L);

        HandlerList.unregisterAll(this);
    }

    // ── Rewards ───────────────────────────────────────────────────────────────

    private void announceWinners() {
        List<Map.Entry<String, Integer>> sortedClans = new ArrayList<Map.Entry<String, Integer>>(clanScores.entrySet());
        Collections.sort(sortedClans, new Comparator<Map.Entry<String, Integer>>() {
            @Override public int compare(Map.Entry<String, Integer> a, Map.Entry<String, Integer> b) {
                return Integer.compare(b.getValue(), a.getValue());
            }
        });

        Bukkit.broadcastMessage(cc(PREFIX + "&7Final results"));
        Bukkit.broadcastMessage(cc("&8» &7Top clans and solo MVP"));

        if (sortedClans.isEmpty()) {
            Bukkit.broadcastMessage(cc("&8» &7No clan scored this round."));
        } else {
            Bukkit.broadcastMessage(cc("&8» &6Top Clans"));
            int rank = 1;
            for (Map.Entry<String, Integer> entry : sortedClans) {
                if (rank > 3) break;
                Clan clan = plugin.getClanManager().getClanById(entry.getKey());
                String clanName = clan != null ? clan.getName() : entry.getKey();
                String medal = rank == 1 ? "&6&l#1" : rank == 2 ? "&e&l#2" : "&f&l#3";
                Bukkit.broadcastMessage(cc("  " + medal + " &8• &f" + clanName + " &8• &e" + entry.getValue() + " &7pts"));

                String tier = rank == 1 ? "first" : rank == 2 ? "second" : "third";
                if (clan != null) rewardClan(clan, tier);
                rank++;
            }
        }

        if (!soloScores.isEmpty()) {
            Map.Entry<UUID, Integer> mvp = null;
            for (Map.Entry<UUID, Integer> e : soloScores.entrySet()) {
                if (mvp == null || e.getValue() > mvp.getValue()) {
                    mvp = e;
                }
            }
            if (mvp != null) {
                Player mvpPlayer = Bukkit.getPlayer(mvp.getKey());
                String mvpName = mvpPlayer != null ? mvpPlayer.getName() : Bukkit.getOfflinePlayer(mvp.getKey()).getName();
                if (mvpName == null) mvpName = "Unknown";
                Bukkit.broadcastMessage(cc("&8» &eSolo MVP &8• &f" + mvpName + " &8• &e" + mvp.getValue() + " &7pts"));
                if (mvpPlayer != null && mvpPlayer.isOnline()) {
                    giveReward(mvpPlayer, "mvp");
                    TitleUtils.sendTitle(mvpPlayer, cc("&e&l✦ &6&lMVP"), cc("&7Top solo scorer this Hardpoint."), 10, 70, 15);
                }
            }
        }

        for (Player p : Bukkit.getOnlinePlayers()) {
            p.playSound(p.getLocation(), Sound.LEVEL_UP, 1f, 1.5f);
        }
    }

    private void rewardClan(Clan clan, String tier) {
        for (UUID uid : clan.getMembers().keySet()) {
            Player p = Bukkit.getPlayer(uid);
            if (p != null && p.isOnline()) {
                giveReward(p, tier);
            }
        }
    }

    private void giveReward(Player player, String tier) {
        double money = manager.getRewardMoney(tier);
        if (money > 0) {
            plugin.getEconomyManager().deposit(player, money);
        }

        String key   = manager.getRewardKey(tier);
        int keyCount = manager.getRewardKeyCount(tier);
        if (key != null && !key.isEmpty() && keyCount > 0) {
            plugin.getCrateManager().giveKey(player, key, keyCount);
        }

        int tokens = manager.getRewardTokens(tier);
        if (tokens > 0) {
            plugin.getPlayerDataManager().addMobCoins(player.getUniqueId(), tokens);
        }

        String tierLabel = tier.equals("first") ? "&6&l1st Place" 
                : tier.equals("second") ? "&7&l2nd Place" 
                : tier.equals("third") ? "&c&l3rd Place" 
                : tier.equals("mvp") ? "&e&lMVP" 
                : "&7Participant";
        player.sendMessage(cc(PREFIX + "&7Reward &8» " + tierLabel
                + (money > 0 ? cc(" &8» &a+$") + String.format("%,.0f", money) : "")
                + (keyCount > 0 ? cc(" &8» &e+") + keyCount + " " + key + " key(s)" : "")
                + (tokens > 0 ? cc(" &8» &6+") + tokens + " MobCoins" : "")));
    }

    // ── Player detection ──────────────────────────────────────────────────────

    private boolean isPlayerInActiveZone(Player p) {
        if (activeRegion == null) return false;
        if (p.getGameMode() == GameMode.SPECTATOR || p.getGameMode() == GameMode.CREATIVE) return false;
        
        WorldGuardPlugin wg = WGBukkit.getPlugin();
        if (wg == null) return false;
        RegionManager rm = wg.getRegionManager(p.getWorld());
        if (rm == null) return false;
        
        ApplicableRegionSet set = rm.getApplicableRegions(p.getLocation());
        for (ProtectedRegion region : set) {
            if (region.getId().equalsIgnoreCase(activeZoneName)) return true;
        }
        return false;
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        // Player leaving is automatically removed from zone checks next tick
    }

    // ── Scoreboard integration ────────────────────────────────────────────────

    /**
     * Returns scoreboard display lines for BoardTask.
     * Format:
     *   Line 0: "HARDPOINT"
     *   Line 1: "Zone: Rooftop"
     *   Line 2: "Rotates: 0:38"
     *   Line 3: "Event: 3:42"
     *   Line 4: "#1 ClanName - 142pt"
     *   Line 5: "#2 ClanName - 98pt"
     *   Line 6: "#3 ClanName - 61pt"
     */
    public String[] getScoreboardLines() {
        List<String> lines = new ArrayList<String>();

        lines.add("&6&l✦ &e&lHARDPOINT");
        lines.add("&8▸ &7Zone &8» &f" + buildDisplayName(activeZoneName));
        lines.add("&8▸ &7Rotate &8» &e" + formatTime(zoneTimeRemaining));
        lines.add("&8▸ &7Event &8» &e" + formatTime(eventTimeRemaining));

        // Top 3 clans
        List<Map.Entry<String, Integer>> sorted = new ArrayList<Map.Entry<String, Integer>>(clanScores.entrySet());
        Collections.sort(sorted, new Comparator<Map.Entry<String, Integer>>() {
            @Override public int compare(Map.Entry<String, Integer> a, Map.Entry<String, Integer> b) {
                return Integer.compare(b.getValue(), a.getValue());
            }
        });

        int rank = 1;
        for (Map.Entry<String, Integer> entry : sorted) {
            if (rank > 3) break;
            Clan clan = plugin.getClanManager().getClanById(entry.getKey());
            String name = clan != null ? clan.getName() : entry.getKey();
            String rk = rank == 1 ? "&6#1" : rank == 2 ? "&7#2" : "&c#3";
            lines.add("&8 " + rk + " &f" + name + " &8— &e" + entry.getValue() + " pts");
            rank++;
        }

        return lines.toArray(new String[0]);
    }

    public boolean isActive() { return active && !ended; }

    // ── Helpers ───────────────────────────────────────────────────────────────

    private String formatTime(int seconds) {
        int min = seconds / 60;
        int sec = seconds % 60;
        return String.format("%d:%02d", min, sec);
    }

    /**
     * Human-readable zone label (same idea as {@code KothEvent} display names).
     * {@code hp_market_1} → {@code Market 1}
     */
    private static String buildDisplayName(String regionId) {
        if (regionId == null) return "Zone";
        String s = regionId.toLowerCase()
                .replaceAll("^hp_?", "")
                .replace('_', ' ')
                .trim();
        if (s.isEmpty()) return "Zone";
        StringBuilder sb = new StringBuilder();
        for (String word : s.split("\\s+")) {
            if (word.isEmpty()) continue;
            sb.append(Character.toUpperCase(word.charAt(0)));
            if (word.length() > 1) sb.append(word.substring(1).toLowerCase());
            sb.append(' ');
        }
        return sb.toString().trim();
    }

    private void broadcast(String msg) { Bukkit.broadcastMessage(cc(msg)); }
    private static String cc(String s) { return ChatUtil.color(s); }

    private void broadcastStart() {
        int evMin = Math.max(1, manager.getEventDuration() / 60);
        int znSec = manager.getZoneDuration();
        Bukkit.broadcastMessage(cc(PREFIX + "&7Warzone event started"));
        Bukkit.broadcastMessage(cc("&8» &7Control the active objective to earn points."));
        Bukkit.broadcastMessage(cc("&8» &cContested zones give no points."));
        Bukkit.broadcastMessage(cc("&8» &7Rewards: &6#1 &8• &e#2 &8• &f#3 &8• &eSolo MVP"));
        Bukkit.broadcastMessage(cc("&8» &7Length: &e" + evMin + "m &8| &7Zone: &e" + znSec + "s &8| &7Pts/s: &e"
                + manager.getPointsPerSecond()));

        for (Player p : Bukkit.getOnlinePlayers()) {
            TitleUtils.sendTitle(p, cc("&e&l✦ &6&lHARDPOINT"), cc("&7Capture rotating objectives."), 10, 55, 15);
            p.playSound(p.getLocation(), Sound.WITHER_SPAWN, 0.55f, 1.15f);
        }
    }
}
