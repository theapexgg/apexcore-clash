package gg.theapex.core.managers;

import gg.theapex.core.ApexCore;
import gg.theapex.core.boss.BossEvent;
import gg.theapex.core.boss.BossTier;
import gg.theapex.core.util.WeekendRewardBoost;
import gg.theapex.core.utils.ApexTheme;
import gg.theapex.core.utils.BroadcastUtil;
import gg.theapex.core.utils.ChatUtil;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.command.CommandSender;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.scheduler.BukkitTask;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

/**
 * BossManager — owns scheduling, per-tier config, and the lifecycle of the active BossEvent.
 *
 * Config layout (all three tiers share the same key structure):
 *   boss.tiers.tier1.*
 *   boss.tiers.tier2.*
 *   boss.tiers.tier3.*
 *
 * Each tier block contains: schedule, spawn.*, health, zone-radius, timeout-seconds,
 * min-contribution, announce-warning-seconds, and rewards.*
 */
public class BossManager {

    private static final String CFG_ROOT = "boss.tiers.";

    public static final String PREFIX = ChatUtil.color("&6&lAPEX &8| &6&lBoss");

    private final ApexCore plugin;
    private BossEvent   activeEvent = null;
    private BossTier    activeTier  = null;
    private BukkitTask  scheduleTask;

    // Per-tier cached config data
    private final Map<BossTier, Double>       tierHealth       = new EnumMap<BossTier, Double>(BossTier.class);
    private final Map<BossTier, Double>       tierZoneRadius   = new EnumMap<BossTier, Double>(BossTier.class);
    private final Map<BossTier, Integer>      tierTimeout      = new EnumMap<BossTier, Integer>(BossTier.class);
    private final Map<BossTier, Double>       tierMinContrib   = new EnumMap<BossTier, Double>(BossTier.class);
    private final Map<BossTier, Integer>      tierWarnSeconds  = new EnumMap<BossTier, Integer>(BossTier.class);
    private final Map<BossTier, List<String>> tierSchedules    = new EnumMap<BossTier, List<String>>(BossTier.class);
    private final Map<BossTier, Location>     tierSpawns       = new EnumMap<BossTier, Location>(BossTier.class);

    // KoTH cooldown for T3 (minutes)
    private int kothCooldownMinutes = 30;

    public BossManager(ApexCore plugin) {
        this.plugin = plugin;
        reload();
        startScheduler();
    }

    // ── Config reload ──────────────────────────────────────────────────────────

    public void reload() {
        plugin.reloadConfig();

        for (BossTier tier : BossTier.values()) {
            String base = CFG_ROOT + tier.configKey + ".";
            tierHealth.put(tier,      plugin.getConfig().getDouble(base + "health",          tier.baseHealth));
            tierZoneRadius.put(tier,  plugin.getConfig().getDouble(base + "zone-radius",     40.0));
            tierTimeout.put(tier,     plugin.getConfig().getInt(   base + "timeout-seconds", 1200));
            tierMinContrib.put(tier,  plugin.getConfig().getDouble(base + "min-contribution",50.0));
            tierWarnSeconds.put(tier, plugin.getConfig().getInt(   base + "announce-warning-seconds", 0));
            List<String> sched = plugin.getConfig().getStringList(base + "schedule");
            tierSchedules.put(tier, sched);
            tierSpawns.put(tier, loadLocation(base + "spawn"));
        }

        kothCooldownMinutes = plugin.getConfig().getInt(
                CFG_ROOT + BossTier.TIER_3.configKey + ".koth-cooldown-minutes", 30);
    }

    // ── Scheduler ─────────────────────────────────────────────────────────────

    private void startScheduler() {
        if (scheduleTask != null) { scheduleTask.cancel(); scheduleTask = null; }

        boolean anyScheduled = false;
        for (BossTier tier : BossTier.values()) {
            if (!tierSchedules.get(tier).isEmpty()) { anyScheduled = true; break; }
        }
        if (!anyScheduled) return;

        scheduleTask = new BukkitRunnable() {
            private String lastMinute = "";
            @Override public void run() {
                java.time.LocalTime now = java.time.LocalTime.now();
                String hhmm = String.format("%02d:%02d", now.getHour(), now.getMinute());
                if (hhmm.equals(lastMinute)) return;
                lastMinute = hhmm;

                for (BossTier tier : BossTier.values()) {
                    List<String> sched = tierSchedules.get(tier);
                    if (sched.contains(hhmm)) {
                        handleScheduledTrigger(tier, hhmm);
                    }
                    // Pre-announce for T2/T3 (configurable warn window)
                    int warnSecs = tierWarnSeconds.get(tier);
                    if (warnSecs > 0) {
                        java.time.LocalTime warnTime = now.plusSeconds(warnSecs);
                        String warnHhmm = String.format("%02d:%02d", warnTime.getHour(), warnTime.getMinute());
                        if (sched.contains(warnHhmm)) {
                            broadcastPreAnnounce(tier, warnSecs / 60);
                        }
                    }
                }
            }
        }.runTaskTimer(plugin, 20L, 20L);
    }

    private void handleScheduledTrigger(final BossTier tier, final String label) {
        if (activeEvent != null && activeEvent.isAlive()) return;
        spawnBoss(Bukkit.getConsoleSender(), tier, label);
    }

    private void broadcastPreAnnounce(BossTier tier, int minutesOut) {
        String mins = minutesOut == 1 ? "1 minute" : minutesOut + " minutes";
        ApexTheme.announce(
                tier.colorTag + "&l" + tier.plainName + " &8| &7Incoming",
                "&8| &7Spawns in &c" + mins + "&7 in the Warzone.",
                "&8| &7Stack damage for ranked rewards."
        );
    }

    // ── Public API ─────────────────────────────────────────────────────────────

    /**
     * Spawn a boss of the given tier immediately.
     */
    public void spawnBoss(CommandSender caller, BossTier tier, String label) {
        if (activeEvent != null && activeEvent.isAlive()) {
            caller.sendMessage(dynamicPrefix(tier) + ChatUtil.color(
                    " &8| &cAn encounter is already active (" + activeTier.plainName + ")."));
            return;
        }
        Location spawn = tierSpawns.get(tier);
        if (spawn == null) {
            caller.sendMessage(dynamicPrefix(tier) + ChatUtil.color(
                    " &8| &cNo spawn set for " + tier.plainName + ". Use &e/boss setlocation " + tier.configKey));
            return;
        }

        // T3 KoTH guard
        if (tier == BossTier.TIER_3 && isKothTooRecent()) {
            caller.sendMessage(dynamicPrefix(tier) + ChatUtil.color(
                    " &8| &cCannot spawn while a KoTH event is active."));
            return;
        }

        activeTier  = tier;
        activeEvent = new BossEvent(plugin, this, tier, spawn.clone(), label);
        activeEvent.start();
        caller.sendMessage(dynamicPrefix(tier) + ChatUtil.color(
                " &8| &7Encounter started. Tier: &e" + tier.plainName + " &8| &7Label: &f" + label));
    }

    /**
     * Force-stop the active boss.
     */
    public void stopBoss(CommandSender caller, String reason) {
        if (activeEvent == null || !activeEvent.isAlive()) {
            caller.sendMessage(PREFIX + ChatUtil.color(" &8| &cNo active encounter."));
            return;
        }
        activeEvent.forceEnd(reason);
        caller.sendMessage(PREFIX + ChatUtil.color(" &8| &7Stopped: &e" + reason));
    }

    /**
     * Called by BossEvent when an encounter ends (death or timeout).
     */
    public void onEventEnd() {
        activeEvent = null;
        activeTier  = null;
    }

    public void shutdown() {
        if (scheduleTask != null) { scheduleTask.cancel(); scheduleTask = null; }
        if (activeEvent != null && activeEvent.isAlive()) {
            try { activeEvent.forceEnd("Server shutdown"); } catch (Exception ignored) {}
        }
        activeEvent = null;
        activeTier  = null;
    }

    // ── Admin — spawn location ─────────────────────────────────────────────────

    public void setSpawnLocation(Location loc, BossTier tier, CommandSender sender) {
        String base = CFG_ROOT + tier.configKey + ".spawn.";
        plugin.getConfig().set(base + "world", loc.getWorld().getName());
        plugin.getConfig().set(base + "x",     loc.getX());
        plugin.getConfig().set(base + "y",     loc.getY());
        plugin.getConfig().set(base + "z",     loc.getZ());
        plugin.getConfig().set(base + "yaw",   (double) loc.getYaw());
        plugin.getConfig().set(base + "pitch", (double) loc.getPitch());
        plugin.saveConfig();
        tierSpawns.put(tier, loc.clone());
        sender.sendMessage(dynamicPrefix(tier) + ChatUtil.color(
                " &aSpawn saved for " + tier.plainName + " &8| &7"
                + String.format("%.1f, %.1f, %.1f", loc.getX(), loc.getY(), loc.getZ())));
    }

    // ── Status ─────────────────────────────────────────────────────────────────

    /** True while a boss is alive and the location lies within its configured zone radius. */
    public boolean isInsideActiveBossZone(Location loc) {
        if (loc == null || !isActive() || activeTier == null) return false;
        Location spawn = tierSpawns.get(activeTier);
        if (spawn == null || spawn.getWorld() == null) return false;
        if (!spawn.getWorld().equals(loc.getWorld())) return false;
        double radius = tierZoneRadius.containsKey(activeTier) ? tierZoneRadius.get(activeTier) : 40.0;
        return spawn.distanceSquared(loc) <= radius * radius;
    }

    public boolean    isActive()        { return activeEvent != null && activeEvent.isAlive(); }
    public BossEvent  getActiveEvent()  { return activeEvent; }
    public BossTier   getActiveTier()   { return activeTier; }

    /**
     * Colored display name of the active tier, for scoreboard header.
     * Returns null when no boss is active.
     */
    public String getActiveTierName() {
        if (activeTier == null) return null;
        return activeTier.colorTag + "&l" + activeTier.plainName;
    }

    /**
     * Compact scoreboard line — null when no boss active.
     */
    public String getScoreboardLine() {
        if (activeEvent == null || !activeEvent.isAlive()) return null;
        return activeEvent.getScoreboardLine();
    }

    // ── Per-tier config getters (used by BossEvent) ────────────────────────────

    public double  getTierHealth(BossTier t)         { return tierHealth.getOrDefault(t,      t.baseHealth); }
    public double  getTierZoneRadius(BossTier t)     { return tierZoneRadius.getOrDefault(t,  40.0); }
    public int     getTierTimeout(BossTier t)        { return tierTimeout.getOrDefault(t,     1200); }
    public double  getTierMinContribution(BossTier t){ return tierMinContrib.getOrDefault(t,  50.0); }
    public Location getTierSpawn(BossTier t)         { return tierSpawns.get(t); }

    // ── Reward config getters ─────────────────────────────────────────────────

    private String rewardBase(BossTier t, String rankKey) {
        return CFG_ROOT + t.configKey + ".rewards." + rankKey + ".";
    }

    public double getTierRewardMoney(BossTier t, String rankKey) {
        return scaleEventReward(plugin.getConfig().getDouble(rewardBase(t, rankKey) + "money", 0));
    }

    public String getTierRewardKey(BossTier t, String rankKey) {
        return plugin.getConfig().getString(rewardBase(t, rankKey) + "key", "");
    }

    public int getTierRewardKeyCount(BossTier t, String rankKey) {
        return scaleEventReward(plugin.getConfig().getInt(rewardBase(t, rankKey) + "key-count", 0));
    }

    public String getTierRewardKey2(BossTier t, String rankKey) {
        return plugin.getConfig().getString(rewardBase(t, rankKey) + "key2", "");
    }

    public int getTierRewardKey2Count(BossTier t, String rankKey) {
        return scaleEventReward(plugin.getConfig().getInt(rewardBase(t, rankKey) + "key2-count", 0));
    }

    public double getDeathChestMoney() {
        return scaleEventReward(plugin.getConfig().getDouble(
                CFG_ROOT + BossTier.TIER_3.configKey + ".rewards.death-chest.money", 5000));
    }

    private int scaleEventReward(int base) {
        return WeekendRewardBoost.scaleInt(plugin, WeekendRewardBoost.EVENT_CFG, base);
    }

    private double scaleEventReward(double base) {
        return WeekendRewardBoost.scaleDouble(plugin, WeekendRewardBoost.EVENT_CFG, base);
    }

    public String getDeathChestKey() {
        return plugin.getConfig().getString(
                CFG_ROOT + BossTier.TIER_3.configKey + ".rewards.death-chest.key", "apex");
    }

    public int getDeathChestKeyCount() {
        return scaleEventReward(plugin.getConfig().getInt(
                CFG_ROOT + BossTier.TIER_3.configKey + ".rewards.death-chest.key-count", 1));
    }

    // ── Getters for command display ────────────────────────────────────────────

    public List<String> getTierSchedule(BossTier t)  { return tierSchedules.getOrDefault(t, new ArrayList<String>()); }
    public ApexCore     getPlugin()                  { return plugin; }

    // ── Helpers ────────────────────────────────────────────────────────────────

    private boolean isKothTooRecent() {
        if (plugin.getKothManager() == null) return false;
        // Active KoTH: block completely
        if (plugin.getKothManager().getActiveKoth() != null) return true;
        return false;
    }

    private String dynamicPrefix(BossTier tier) {
        return ChatUtil.color("&6&lAPEX &8| " + tier.colorTag + "&l" + tier.plainName);
    }

    private Location loadLocation(String path) {
        if (!plugin.getConfig().contains(path + ".world")) return null;
        String wName = plugin.getConfig().getString(path + ".world");
        World w = Bukkit.getWorld(wName);
        if (w == null) {
            plugin.getLogger().warning("[Boss] World '" + wName + "' not found for path: " + path);
            return null;
        }
        double x     = plugin.getConfig().getDouble(path + ".x");
        double y     = plugin.getConfig().getDouble(path + ".y");
        double z     = plugin.getConfig().getDouble(path + ".z");
        float  yaw   = (float) plugin.getConfig().getDouble(path + ".yaw",   0);
        float  pitch = (float) plugin.getConfig().getDouble(path + ".pitch", 0);
        return new Location(w, x, y, z, yaw, pitch);
    }
}
