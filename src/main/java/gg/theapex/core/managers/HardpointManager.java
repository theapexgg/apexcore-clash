package gg.theapex.core.managers;

import gg.theapex.core.ApexCore;
import gg.theapex.core.hardpoint.HardpointEvent;
import org.bukkit.Bukkit;
import org.bukkit.command.CommandSender;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.scheduler.BukkitTask;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * HardpointManager — owns scheduling, zone pool management, and the lifecycle of a single active Hardpoint event.
 *
 * Config path: hardpoint.*
 *
 * Scheduled spawn times are defined in config as:
 *   hardpoint.schedule:
 *     - "10:00"
 *     - "13:00"
 *     - "16:00"
 *     - "19:00"
 *     - "22:00"
 * Times are in server-local HH:mm (24-hour).
 *
 * Zone pool defined as:
 *   hardpoint.zones:
 *     - "hp_market_1"
 *     - "hp_roof_2"
 *     - "hp_alley_3"
 *     etc.
 */
public class HardpointManager {

    private static final String CFG = "hardpoint.";
    /** Inline broadcasts — matches KoTH / Outpost (&6 gold, &8 chevron). */
    public static final String PREFIX = "&6&l✦ HARDPOINT &8» &r";

    private final ApexCore plugin;
    private HardpointEvent activeEvent = null;
    private BukkitTask scheduleTask;

    // Config-driven settings (cached on load)
    private List<String> zonePool = new ArrayList<String>();
    private List<String> scheduledTimes = new ArrayList<String>();
    private int eventDuration;
    private int zoneDuration;
    private int pointsPerSecond;
    private int maxPointsPerZone;
    private int warningSeconds;

    public HardpointManager(ApexCore plugin) {
        this.plugin = plugin;
        reload();
        startScheduler();
    }

    // ── Config reload ─────────────────────────────────────────────────────────

    public void reload() {
        plugin.reloadConfig();
        zonePool        = plugin.getConfig().getStringList(CFG + "zones");
        scheduledTimes  = plugin.getConfig().getStringList(CFG + "schedule");
        eventDuration   = plugin.getConfig().getInt(CFG + "event-duration-seconds", 300);
        zoneDuration    = plugin.getConfig().getInt(CFG + "zone-duration-seconds", 45);
        pointsPerSecond = plugin.getConfig().getInt(CFG + "points-per-second", 1);
        maxPointsPerZone= plugin.getConfig().getInt(CFG + "max-points-per-zone", 60);
        warningSeconds  = plugin.getConfig().getInt(CFG + "warning-seconds", 180);
    }

    // ── Scheduler ─────────────────────────────────────────────────────────────

    private void startScheduler() {
        if (scheduleTask != null) { scheduleTask.cancel(); scheduleTask = null; }
        if (scheduledTimes.isEmpty()) return;

        scheduleTask = new BukkitRunnable() {
            private String lastMinute = "";
            @Override public void run() {
                java.time.LocalTime now = java.time.LocalTime.now();
                String hhmm = String.format("%02d:%02d", now.getHour(), now.getMinute());
                if (!hhmm.equals(lastMinute) && scheduledTimes.contains(hhmm)) {
                    lastMinute = hhmm;
                    if (activeEvent == null || !activeEvent.isActive()) {
                        int warnMin = Math.max(1, warningSeconds / 60);
                        broadcast(PREFIX + "&7Clan &6Hardpoint &7starts in &e" + warnMin + " minute"
                                + (warnMin == 1 ? "" : "s") + "&7!");
                        broadcast("&8» &7Top &63 &7clans earn &6Clan Points&7, balance, keys & MobCoins:");
                        broadcast("&8▸ &6#1 &7" + formatTierRewardSummary("first"));
                        broadcast("&8▸ &e#2 &7" + formatTierRewardSummary("second"));
                        broadcast("&8▸ &f#3 &7" + formatTierRewardSummary("third"));
                        broadcast("&8▸ &eSolo MVP &7" + formatTierRewardSummary("mvp"));
                        Bukkit.getScheduler().runTaskLater(plugin, new Runnable() {
                            @Override public void run() { startEvent(Bukkit.getConsoleSender()); }
                        }, 20L * warningSeconds);
                    }
                }
            }
        }.runTaskTimer(plugin, 20L, 20L);
    }

    // ── Public API ────────────────────────────────────────────────────────────

    /**
     * Immediately start a Hardpoint event.
     */
    public void startEvent(CommandSender caller) {
        if (activeEvent != null && activeEvent.isActive()) {
            caller.sendMessage(color(PREFIX + "&cA Hardpoint is already live."));
            return;
        }
        if (zonePool.isEmpty()) {
            caller.sendMessage(color(PREFIX + "&cNo zones in &fconfig.yml &8→ &7hardpoint.zones&c."));
            return;
        }
        activeEvent = new HardpointEvent(plugin, this);
        activeEvent.start();
        caller.sendMessage(color(PREFIX + "&7Event &aarmed &7by &e" + caller.getName() + "&7."));
    }

    /**
     * Force-stop the active Hardpoint event.
     */
    public void stopEvent(CommandSender caller, String reason) {
        if (activeEvent == null || !activeEvent.isActive()) {
            caller.sendMessage(color(PREFIX + "&cNo active Hardpoint."));
            return;
        }
        activeEvent.forceEnd(reason);
        caller.sendMessage(color(PREFIX + "&7Stopped &8— &f" + reason));
    }

    /**
     * Called by HardpointEvent when it naturally ends (timeout) to clear the reference.
     */
    public void onEventEnd() {
        activeEvent = null;
    }

    /**
     * Clean shutdown — cancel the scheduler task and kill the active event so
     * nothing leaks past a server stop/reload. Called from onDisable.
     */
    public void shutdown() {
        if (scheduleTask != null) {
            scheduleTask.cancel();
            scheduleTask = null;
        }
        if (activeEvent != null && activeEvent.isActive()) {
            try { activeEvent.forceEnd("Server shutdown"); } catch (Exception ignored) {}
        }
        activeEvent = null;
    }

    // ── Status ────────────────────────────────────────────────────────────────

    public boolean isActive()           { return activeEvent != null && activeEvent.isActive(); }
    public HardpointEvent getActiveEvent(){ return activeEvent; }

    /**
     * Scoreboard-safe multi-line data: current zone, timers, top 3 clans.
     * Returns null if not active.
     */
    public String[] getScoreboardLines() {
        if (activeEvent == null || !activeEvent.isActive()) return null;
        return activeEvent.getScoreboardLines();
    }

    // ── Config getters (used by HardpointEvent) ───────────────────────────────

    public List<String> getZonePool()       { return zonePool; }
    public List<String> getScheduledTimes() { return scheduledTimes; }
    public int getEventDuration()           { return eventDuration; }
    public int getZoneDuration()            { return zoneDuration; }
    public int getPointsPerSecond()         { return pointsPerSecond; }
    public int getMaxPointsPerZone()        { return maxPointsPerZone; }
    public ApexCore getPlugin()             { return plugin; }

    /**
     * Returns the config values for rewards per placement.
     */
    public double getRewardMoney(String tier)   { return plugin.getConfig().getDouble(CFG + "rewards." + tier + ".money", 0); }
    public String getRewardKey(String tier)      { return plugin.getConfig().getString(CFG + "rewards." + tier + ".key", null); }
    public int    getRewardKeyCount(String tier) { return plugin.getConfig().getInt(CFG + "rewards." + tier + ".key-count", 0); }
    public int    getRewardTokens(String tier)   { return plugin.getConfig().getInt(CFG + "rewards." + tier + ".tokens", 0); }
    public int    getRewardClanPoints(String tier) { return plugin.getConfig().getInt(CFG + "rewards." + tier + ".clan-points", 0); }

    /**
     * Colored one-line summary of configured rewards for a placement tier (reads config).
     */
    public String formatTierRewardSummary(String tier) {
        List<String> parts = new ArrayList<>();
        int clanPts = getRewardClanPoints(tier);
        if (clanPts > 0) {
            parts.add("&6" + clanPts + " Clan Points");
        }
        double money = getRewardMoney(tier);
        if (money > 0) {
            parts.add("&a$" + formatMoney(money));
        }
        String key = getRewardKey(tier);
        int keyCount = getRewardKeyCount(tier);
        if (key != null && !key.isEmpty() && keyCount > 0) {
            parts.add("&e" + formatKeyLabel(key, keyCount));
        }
        int tokens = getRewardTokens(tier);
        if (tokens > 0) {
            parts.add("&6" + tokens + " MobCoins");
        }
        if (parts.isEmpty()) {
            return "&7No configured rewards";
        }
        return String.join(" &8| ", parts);
    }

    public String formatPlacementTag(int rank) {
        if (rank == 1) return "&6&l#1";
        if (rank == 2) return "&e&l#2";
        if (rank == 3) return "&f&l#3";
        return "&7#" + rank;
    }

    public String tierKeyForRank(int rank) {
        if (rank == 1) return "first";
        if (rank == 2) return "second";
        if (rank == 3) return "third";
        return null;
    }

    public String getZoneDisplayName(String zoneId) {
        if (zoneId == null) return "Zone";
        String s = zoneId.toLowerCase(Locale.ROOT)
                .replaceAll("^hp_?", "")
                .replace('_', ' ')
                .trim();
        if (s.isEmpty()) return "Zone";
        StringBuilder sb = new StringBuilder();
        for (String word : s.split("\\s+")) {
            if (word.isEmpty()) continue;
            sb.append(Character.toUpperCase(word.charAt(0)));
            if (word.length() > 1) sb.append(word.substring(1).toLowerCase(Locale.ROOT));
            sb.append(' ');
        }
        return sb.toString().trim();
    }

    // ── Helpers ───────────────────────────────────────────────────────────────

    private void broadcast(String msg) { Bukkit.broadcastMessage(color(msg)); }
    private String color(String s) { return org.bukkit.ChatColor.translateAlternateColorCodes('&', s); }

    private static String formatMoney(double amount) {
        if (amount == Math.rint(amount)) {
            return String.format(Locale.US, "%,.0f", amount);
        }
        return String.format(Locale.US, "%,.2f", amount);
    }

    private static String formatKeyLabel(String keyId, int count) {
        String label = keyId.substring(0, 1).toUpperCase(Locale.ROOT) + keyId.substring(1).toLowerCase(Locale.ROOT);
        return count + "x " + label + (count == 1 ? " Key" : " Keys");
    }
}
