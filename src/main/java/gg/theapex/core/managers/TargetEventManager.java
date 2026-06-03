package gg.theapex.core.managers;

import com.sk89q.worldguard.bukkit.WGBukkit;
import com.sk89q.worldguard.protection.ApplicableRegionSet;
import com.sk89q.worldguard.protection.managers.RegionManager;
import com.sk89q.worldguard.protection.regions.ProtectedRegion;
import gg.theapex.core.ApexCore;
import gg.theapex.core.data.Clan;
import gg.theapex.core.data.PlayerData;
import gg.theapex.core.hooks.NametagHook;
import gg.theapex.core.utils.ApexTheme;
import gg.theapex.core.utils.ChatUtil;
import gg.theapex.core.utils.TitleUtils;
import me.neznamy.tab.api.TabAPI;
import me.neznamy.tab.api.TabPlayer;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.scheduler.BukkitTask;

import java.text.DecimalFormat;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

public class TargetEventManager implements Listener {

    private final ApexCore plugin;
    private final Random random = new Random();

    // Event State
    private UUID currentTarget;
    private int currentBounty;
    private int currentClanPoints;
    private int timeRemainingSeconds;
    private BukkitTask eventTimer;
    private long lastEventEndTime = 0;

    // Configuration
    private static final String WARZONE_REGION_NAME = "arena";
    private static final Set<String> PROTECTED_REGIONS = new HashSet<>(Arrays.asList(
            "spawn", "safezone", "lobby", "shop", "koth", "warp"
    ));
    private static final int EVENT_DURATION_SECONDS = 300; // 5 minutes
    private static final int MIN_PLAYERS = 3; // Minimum players required
    private static final long MIN_COOLDOWN_MS = 1_800_000L; // 30 mins
    private static final long RETRY_DELAY_TICKS = 200L; // 10 seconds retry

    // Caching
    private static final long CACHE_EXPIRE_MS = 2000L;
    private final Map<UUID, Boolean> regionCache = new ConcurrentHashMap<>();
    private final Map<UUID, Long> regionCacheTime = new ConcurrentHashMap<>();
    private final DecimalFormat moneyFormat = new DecimalFormat("#,##0");

    // Personal profile-level tiers (25 / 50 / 75 breakpoints)
    // Tier 1 (<25):  $400-600   + 200-220 clan points
    // Tier 2 (25+):  $750-900   + 220-250
    // Tier 3 (50+):  $1000-1250 + 250-275
    // Tier 4 (75+):  $1250-1500 + 275-300
    private static final int TARGET_TIER_1_MIN = 400;
    private static final int TARGET_TIER_1_MAX = 600;
    private static final int TARGET_TIER_2_MIN = 750;
    private static final int TARGET_TIER_2_MAX = 900;
    private static final int TARGET_TIER_3_MIN = 1000;
    private static final int TARGET_TIER_3_MAX = 1250;
    private static final int TARGET_TIER_4_MIN = 1250;
    private static final int TARGET_TIER_4_MAX = 1500;
    private static final int CLAN_PTS_TIER_1_MIN = 200;
    private static final int CLAN_PTS_TIER_1_MAX = 220;
    private static final int CLAN_PTS_TIER_2_MIN = 220;
    private static final int CLAN_PTS_TIER_2_MAX = 250;
    private static final int CLAN_PTS_TIER_3_MIN = 250;
    private static final int CLAN_PTS_TIER_3_MAX = 275;
    private static final int CLAN_PTS_TIER_4_MIN = 275;
    private static final int CLAN_PTS_TIER_4_MAX = 300;

    public TargetEventManager(ApexCore plugin) {
        this.plugin = plugin;
        plugin.getServer().getPluginManager().registerEvents(this, plugin);
        startScheduler();
    }

    private void startScheduler() {
        new BukkitRunnable() {
            @Override
            public void run() {
                if (!plugin.isEnabled()) {
                    cancel();
                    return;
                }
                if (isActive()) return;

                // Strict Cooldown Check
                if (System.currentTimeMillis() - lastEventEndTime < MIN_COOLDOWN_MS) return;

                attemptStart(false);
            }
        }.runTaskTimer(plugin, 1200L, 1200L); // Check every 60s
    }

    /**
     * Attempts to start the event.
     * @param force If true, ignores cooldowns.
     */
    private void attemptStart(boolean force) {
        if (isActive()) return;

        if (!force && System.currentTimeMillis() - lastEventEndTime < MIN_COOLDOWN_MS) {
            return;
        }

        List<Player> eligible = getCachedWarzonePlayers();
        if (eligible.size() >= MIN_PLAYERS) {
            startEvent(eligible);
        }
    }

    public boolean isActive() {
        return currentTarget != null;
    }

    public UUID getCurrentTarget() {
        return currentTarget;
    }

    public boolean isTarget(Player p) {
        return p != null && isActive() && p.getUniqueId().equals(currentTarget);
    }

    public int getCurrentBounty() {
        return currentBounty;
    }

    public int getTimeRemainingSeconds() {
        return timeRemainingSeconds;
    }

    // Manual start command (bypasses cooldown)
    public void forceStart() {
        attemptStart(true);
    }

    // Manual stop
    public void stopEvent() {
        stopEventInternal(true, false);
    }

    private void startEvent(List<Player> eligiblePlayers) {
        if (isActive() || eligiblePlayers.isEmpty()) return;

        Player target = eligiblePlayers.get(random.nextInt(eligiblePlayers.size()));
        currentTarget = target.getUniqueId();
        int tier = getTargetTier(target.getUniqueId());
        currentBounty = rollBountyForTier(tier);
        currentClanPoints = rollClanPointsForTier(tier);
        timeRemainingSeconds = EVENT_DURATION_SECONDS;

        broadcastStartMessage(target);
        ChatUtil.msg(target, "&6&lTARGET &8| &cYou are marked! &7Stay in the &fwarzone &7for &f"
                + formatMMSS(timeRemainingSeconds) + "&7.");
        applyTargetVisuals(target);
        playTargetAlertSound();

        startEventTimer();
    }

    private void startEventTimer() {
        if (eventTimer != null) eventTimer.cancel();

        eventTimer = new BukkitRunnable() {
            int tickCounter = 0;

            @Override
            public void run() {
                if (!isActive()) {
                    cancel();
                    return;
                }

                Player target = Bukkit.getPlayer(currentTarget);

                // 1. Fail-Fast Checks
                if (target == null || !target.isOnline()) {
                    handleDisconnect();
                    cancel();
                    return;
                }

                // 2. Heavy Logic (Every 20 ticks = 1 second)
                if (tickCounter % 20 == 0) {
                    if (!isInWarzone(target)) {
                        cancelEventDueToSafezone(target);
                        cancel();
                        return;
                    }

                    timeRemainingSeconds--;
                    if (timeRemainingSeconds <= 0) {
                        handleSurvivalWin();
                        cancel();
                        return;
                    }

                    if (timeRemainingSeconds == 60) {
                        ChatUtil.msg(target, "&6&lTARGET &8| &c1 minute &7remaining — stay in the warzone!");
                        target.playSound(target.getLocation(), Sound.NOTE_PLING, 1f, 2f);
                        ApexTheme.line("&6&lTARGET &8| &c1 minute &7remaining");
                    }
                }

                // 3. Visuals (Every Tick)
                updateActionBars(target);
                tickCounter++;
            }
        }.runTaskTimer(plugin, 0L, 1L);
    }

    private void updateActionBars(Player target) {
        String timeStr = formatMMSS(timeRemainingSeconds);
        String bountyStr = moneyFormat.format(currentBounty);
        String markedBar = ApexTheme.barTargetMarked(timeStr, bountyStr);

        Location targetLoc = target.getLocation();
        String targetWorld = targetLoc.getWorld().getName();
        UUID targetUUID = target.getUniqueId();

        for (Player p : Bukkit.getOnlinePlayers()) {
            if (p.getUniqueId().equals(targetUUID)) {
                TitleUtils.sendActionBar(p, markedBar);
                continue;
            }

            if (p.getWorld().getName().equals(targetWorld)) {
                try {
                    int dist = (int) p.getLocation().distance(targetLoc);
                    p.setCompassTarget(targetLoc);
                    TitleUtils.sendActionBar(p, ApexTheme.barTargetTrack(target.getName(), dist, timeStr));
                } catch (Exception e) {
                    TitleUtils.sendActionBar(p, ApexTheme.barTargetRemote(target.getName(), timeStr));
                }
            } else {
                TitleUtils.sendActionBar(p, ApexTheme.barTargetRemote(target.getName(), timeStr));
            }
        }
    }

    // ==================== WORLDGUARD CHECK ====================

    private boolean isInWarzone(Player player) {
        UUID uuid = player.getUniqueId();
        long now = System.currentTimeMillis();

        if (regionCache.containsKey(uuid) && (now - regionCacheTime.getOrDefault(uuid, 0L) < CACHE_EXPIRE_MS)) {
            return regionCache.get(uuid);
        }

        boolean result = computeIsInWarzone(player.getLocation());
        regionCache.put(uuid, result);
        regionCacheTime.put(uuid, now);
        return result;
    }

    private boolean computeIsInWarzone(Location loc) {
        if (loc == null || loc.getWorld() == null) return false;

        try {
            RegionManager rm = WGBukkit.getRegionManager(loc.getWorld());
            if (rm == null) return true; // Fallback: assume warzone if WG missing

            ApplicableRegionSet set = rm.getApplicableRegions(loc);
            boolean isSafe = false;
            boolean isWarzone = false;

            for (ProtectedRegion r : set) {
                String id = r.getId().toLowerCase();
                if (PROTECTED_REGIONS.contains(id)) {
                    isSafe = true;
                    break;
                }
                if (id.equals(WARZONE_REGION_NAME)) isWarzone = true;
            }

            return !isSafe && isWarzone;
        } catch (Exception e) {
            return true; // Fallback
        }
    }

    private List<Player> getCachedWarzonePlayers() {
        List<Player> eligible = new ArrayList<>();
        for (Player p : Bukkit.getOnlinePlayers()) {
            if (isInWarzone(p)) eligible.add(p);
        }
        return eligible;
    }

    // ==================== EVENT HANDLERS ====================

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onMove(PlayerMoveEvent e) {
        if (!isActive()) return;

        // Optimize: Ignore same-block moves
        if (e.getFrom().getBlockX() == e.getTo().getBlockX() &&
                e.getFrom().getBlockZ() == e.getTo().getBlockZ() &&
                e.getFrom().getBlockY() == e.getTo().getBlockY()) {
            return;
        }

        Player p = e.getPlayer();
        if (isTarget(p)) {
            // Force cache update for target (real-time accuracy)
            boolean inWarzone = computeIsInWarzone(e.getTo());
            regionCache.put(p.getUniqueId(), inWarzone);
            regionCacheTime.put(p.getUniqueId(), System.currentTimeMillis());
        }
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        if (!isActive()) return;
        if (isTarget(event.getPlayer())) {
            handleDisconnect();
        }
    }

    // ==================== EVENT ENDING LOGIC ====================

    private void handleSurvivalWin() {
        if (!isActive()) return;

        Player target = Bukkit.getPlayer(currentTarget);
        if (target != null && target.isOnline()) {
            grantTargetRewards(target);
            PlayerData pd = plugin.getPlayerDataManager().getData(target);
            if (pd != null) pd.addTargetSurvival();
            plugin.getPlayerDataManager().addTargetProgress(target.getUniqueId(), 1);
            plugin.getPlayerDataManager().saveData(target.getUniqueId());

            ApexTheme.announce(
                    "&4&lWarzone Target",
                    "&6" + target.getName() + " &7survived the hunt.",
                    "&7Reward &8» " + formatRewardSummary());
            TitleUtils.sendTitle(target, ChatUtil.color("&a&lSurvived"),
                    ChatUtil.color("&7" + formatRewardSummary()), 10, 60, 10);
            target.playSound(target.getLocation(), Sound.LEVEL_UP, 1f, 1f);
        }

        stopEventInternal(true, false); // Normal end
    }

    public void handleTargetDeath(Player victim, Player killer) {
        if (victim == null || !isActive() || !victim.getUniqueId().equals(currentTarget)) return;

        if (killer != null && killer.isOnline()) {
            grantTargetRewards(killer);
            PlayerData kd = plugin.getPlayerDataManager().getData(killer);
            if (kd != null) kd.addTargetKill();
            plugin.getPlayerDataManager().addTargetProgress(killer.getUniqueId(), 1);
            plugin.getPlayerDataManager().saveData(killer.getUniqueId());

            ApexTheme.announce(
                    "&4&lWarzone Target",
                    "&6" + killer.getName() + " &7eliminated &c" + victim.getName() + "&7.",
                    "&7Reward &8» " + formatRewardSummary());
            ChatUtil.msg(killer, "&6&lTARGET &8| &aReward claimed &8— &7" + formatRewardSummary());
            TitleUtils.sendTitle(killer, ChatUtil.color("&a&lBounty claimed"),
                    ChatUtil.color("&7" + formatRewardSummary()), 10, 50, 10);
            killer.playSound(killer.getLocation(), Sound.LEVEL_UP, 1f, 1.2f);
        } else {
            ApexTheme.line("&6&lTARGET &8| &7The mark died &8— &7no killer, bounty lost.");
        }

        stopEventInternal(true, false); // Normal end
    }

    private void grantTargetRewards(Player player) {
        if (player == null || !player.isOnline()) return;
        if (currentBounty > 0) {
            plugin.getEconomyManager().deposit(player, currentBounty);
        }
        if (currentClanPoints > 0) {
            plugin.getClanManager().awardClanPoints(player, currentClanPoints, true, true, "target-event");
        }
    }

    private String formatRewardSummary() {
        return "&a$" + moneyFormat.format(currentBounty) + " &7+ &6" + currentClanPoints + " Clan Points";
    }

    private void handleDisconnect() {
        ApexTheme.line("&6&lTARGET &8| &cCancelled &8— &7mark disconnected");
        stopEventInternal(false, true); // Abnormal, retry
    }

    private void cancelEventDueToSafezone(Player target) {
        ApexTheme.line("&6&lTARGET &8| &cCancelled &8— &7" + target.getName() + " &7left the warzone");
        stopEventInternal(true, true); // Abnormal, retry
    }

    /**
     * @param clearBars Whether to clear actionbars
     * @param retryShortly If true, retries in 10s. If false, enforces 30min cooldown.
     */
    private void stopEventInternal(boolean clearBars, boolean retryShortly) {
        if (eventTimer != null) {
            eventTimer.cancel();
            eventTimer = null;
        }

        if (currentTarget != null) {
            Player p = Bukkit.getPlayer(currentTarget);
            resetTargetTab(p);
        }

        if (clearBars) {
            for (Player p : Bukkit.getOnlinePlayers()) TitleUtils.sendActionBar(p, "");
        }

        currentTarget = null;
        currentBounty = 0;
        currentClanPoints = 0;
        timeRemainingSeconds = 0;
        regionCache.clear();
        regionCacheTime.clear();

        if (retryShortly) {
            scheduleRetry();
        } else {
            lastEventEndTime = System.currentTimeMillis(); // Start 30min cooldown
        }
    }

    private void scheduleRetry() {
        new BukkitRunnable() {
            @Override
            public void run() {
                attemptStart(true); // Force = bypass cooldown
            }
        }.runTaskLater(plugin, RETRY_DELAY_TICKS);
    }

    // ==================== VISUALS ====================

    private void broadcastStartMessage(Player target) {
        ApexTheme.announce(
                "&4&lWarzone Target",
                "&7Mark &c" + target.getName() + " &8| &7Timer &f" + formatMMSS(timeRemainingSeconds),
                "&7Reward &8» " + formatRewardSummary(),
                "&7Survive in the warzone &8— &7kill the mark to claim the same payout");
    }

    private void playTargetAlertSound() {
        for (Player p : Bukkit.getOnlinePlayers()) {
            p.playSound(p.getLocation(), Sound.NOTE_PLING, 1f, 0.5f);
        }
    }

    // ==================== UTILS ====================

    private String formatMMSS(int seconds) {
        if (seconds < 0) seconds = 0;
        int m = seconds / 60;
        int s = seconds % 60;
        return (m < 10 ? "0" : "") + m + ":" + (s < 10 ? "0" : "") + s;
    }

    private void resetTargetTab(Player target) {
        if (target == null) return;

        try {
            TabPlayer tabPlayer = TabAPI.getInstance().getPlayer(target.getUniqueId());
            if (tabPlayer != null) {
                if (TabAPI.getInstance().getNameTagManager() != null)
                    TabAPI.getInstance().getNameTagManager().setPrefix(tabPlayer, null);
                if (TabAPI.getInstance().getTabListFormatManager() != null)
                    TabAPI.getInstance().getTabListFormatManager().setPrefix(tabPlayer, null);
            }
        } catch (Throwable ignored) {}

        Clan clan = plugin.getClanManager().getClanByPlayer(target);
        NametagHook.update(target, clan);
    }

    private void applyTargetVisuals(Player target) {
        try {
            TabPlayer tabPlayer = TabAPI.getInstance().getPlayer(target.getUniqueId());
            if (tabPlayer != null) {
                String prefix = ChatUtil.color("&6&lTARGET &8| &6");
                if (TabAPI.getInstance().getNameTagManager() != null)
                    TabAPI.getInstance().getNameTagManager().setPrefix(tabPlayer, prefix);
                if (TabAPI.getInstance().getTabListFormatManager() != null)
                    TabAPI.getInstance().getTabListFormatManager().setPrefix(tabPlayer, prefix);
            }
        } catch (Throwable ignored) {}

        NametagHook.update(target, plugin.getClanManager().getClanByPlayer(target));
        TitleUtils.sendTitle(target, ChatUtil.color("&c&lTARGET"),
                ChatUtil.color("&7Survive &f" + formatMMSS(timeRemainingSeconds) + " &7in the warzone"), 10, 70, 20);
    }

    public String getCurrentTargetName() {
        if (currentTarget == null) return ChatUtil.color("&7None");
        Player p = Bukkit.getPlayer(currentTarget);
        return (p != null) ? p.getName() : ChatUtil.color("&cOffline");
    }

    /** Tier from the target's personal profile level (same breakpoints as profile XP scaling). */
    private int getTargetTier(UUID uuid) {
        PlayerData data = plugin.getPlayerDataManager().getData(uuid);
        int level = data != null ? data.getProfileLevel() : 1;
        if (level >= 75) return 4;
        if (level >= 50) return 3;
        if (level >= 25) return 2;
        return 1;
    }

    private int rollBountyForTier(int tier) {
        switch (tier) {
            case 2:
                return randomRange(TARGET_TIER_2_MIN, TARGET_TIER_2_MAX);
            case 3:
                return randomRange(TARGET_TIER_3_MIN, TARGET_TIER_3_MAX);
            case 4:
                return randomRange(TARGET_TIER_4_MIN, TARGET_TIER_4_MAX);
            default:
                return randomRange(TARGET_TIER_1_MIN, TARGET_TIER_1_MAX);
        }
    }

    private int rollClanPointsForTier(int tier) {
        switch (tier) {
            case 2:
                return randomRange(CLAN_PTS_TIER_2_MIN, CLAN_PTS_TIER_2_MAX);
            case 3:
                return randomRange(CLAN_PTS_TIER_3_MIN, CLAN_PTS_TIER_3_MAX);
            case 4:
                return randomRange(CLAN_PTS_TIER_4_MIN, CLAN_PTS_TIER_4_MAX);
            default:
                return randomRange(CLAN_PTS_TIER_1_MIN, CLAN_PTS_TIER_1_MAX);
        }
    }

    private int randomRange(int min, int max) {
        if (max <= min) return min;
        return min + random.nextInt((max - min) + 1);
    }
}
