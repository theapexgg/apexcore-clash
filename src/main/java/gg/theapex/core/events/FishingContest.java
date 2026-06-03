package gg.theapex.core.events;

import gg.theapex.core.ApexCore;
import gg.theapex.core.managers.EventManager;
import gg.theapex.core.utils.ApexTheme;
import gg.theapex.core.utils.BroadcastUtil;
import gg.theapex.core.utils.ChatUtil;
import gg.theapex.core.utils.TitleUtils;
import org.bukkit.Bukkit;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.scheduler.BukkitTask;

import java.text.DecimalFormat;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Collectors;

public class FishingContest {

    // ── Constants ─────────────────────────────────────────────────────────────
    private static final String TAG   = "&a&lFISHING &8»";
    private static final DecimalFormat MONEY = new DecimalFormat("#,##0");

    /** Announce remaining time at these second marks. */
    private static final int[] ANNOUNCE_AT = {300, 180, 60, 30, 10};

    /** Economy rewards per placement (index 0 = 1st place) — loaded from config. */
    private static final double[] DEFAULT_REWARDS = {750.0, 400.0, 200.0, 100.0, 50.0};

    /** Title timing (ticks). */
    private static final int TITLE_FADE_IN  = 5;
    private static final int TITLE_STAY     = 50;
    private static final int TITLE_FADE_OUT = 10;

    // ── State ─────────────────────────────────────────────────────────────────
    private final ApexCore plugin;
    private final int maxTime;
    private final double[] rewards;
    private int timer;
    private BukkitTask task;
    private boolean active = false;

    /** Tracks UUID of the current leader to avoid re-announcing the same player. */
    private UUID leaderUUID  = null;
    private int  leaderScore = 0;

    /**
     * ConcurrentHashMap — addFish() can be called from the main thread
     * (PlayerFishEvent) and the heartbeat timer reads from it, so we want
     * thread-safe access without manual synchronisation.
     */
    private final Map<UUID, PlayerScore> leaderboard = new ConcurrentHashMap<>();

    // ─────────────────────────────────────────────────────────────────────────

    public FishingContest(ApexCore plugin, int maxTime) {
        this.plugin  = plugin;
        this.maxTime = maxTime;
        this.timer   = maxTime;
        this.rewards = loadPlacementRewards(plugin, "events.fishingcontest.placement-rewards");
    }

    private static double[] loadPlacementRewards(ApexCore plugin, String path) {
        List<Double> configured = plugin.getConfig().getDoubleList(path);
        if (configured == null || configured.isEmpty()) {
            return DEFAULT_REWARDS.clone();
        }
        double[] loaded = new double[configured.size()];
        for (int i = 0; i < configured.size(); i++) {
            loaded[i] = configured.get(i);
        }
        return loaded;
    }

    // ── Lifecycle ─────────────────────────────────────────────────────────────

    public void start() {
        if (active) return;
        active      = true;
        timer       = maxTime;
        leaderUUID  = null;
        leaderScore = 0;
        leaderboard.clear();

        broadcastStart();
        playGlobalSound(Sound.NOTE_PLING, 1.0f, 1.5f);

        if (task != null) task.cancel();
        task = new BukkitRunnable() {
            @Override public void run() {
                if (!active) { cancel(); return; }
                tick();
            }
        }.runTaskTimer(plugin, 20L, 20L);
    }

    public void stop() {
        if (!active) return;
        active = false;
        if (task != null) { task.cancel(); task = null; }

        if (!leaderboard.isEmpty()) {
            List<PlayerScore> top = getTop(5);
            announceResults(top);
            rewardTop(top);
        } else {
            ApexTheme.line(TAG + " &7No fish were caught this time.");
        }
        leaderboard.clear();
    }

    /** Called once per second by the BukkitRunnable task. */
    void tick() {
        if (!active) return;
        timer--;

        for (int mark : ANNOUNCE_AT) {
            if (timer == mark) {
                ApexTheme.line(TAG + " &7Ending in &f" + formatTime(timer) + "&7.");
                if (timer <= 30) playGlobalSound(Sound.CLICK, 1.0f, timer <= 10 ? 2.0f : 1.5f);
                break;
            }
        }

        if (timer <= 0) stop();
    }

    // ── Fish Submission ───────────────────────────────────────────────────────

    /**
     * Called by FishingManager.handleCatch() every time a player lands a fish.
     * Thread-safe — ConcurrentHashMap.computeIfAbsent is atomic.
     */
    public void addFish(Player player) {
        if (!active) return;

        UUID uuid = player.getUniqueId();
        PlayerScore score = leaderboard.computeIfAbsent(uuid,
                k -> new PlayerScore(uuid, player.getName(), 0));
        score.addScore(1);

        player.sendMessage(ChatUtil.color("  &8» &a+1 fish &7(" + score.getScore() + " total)"));

        // Only broadcast a leader change when the player actually takes the lead.
        if (score.getScore() > leaderScore) {
            leaderScore = score.getScore();
            if (!uuid.equals(leaderUUID)) {
                leaderUUID = uuid;
                ApexTheme.line(TAG + " &e" + player.getName() + " &7leads &8— &a" + leaderScore + " fish");
                playGlobalSound(Sound.NOTE_PLING, 1.0f, 1.8f);
            }
        }
    }

    // ── Leaderboard Queries ───────────────────────────────────────────────────

    public boolean isActive()               { return active; }
    public int  getTimer()                  { return timer; }
    public int  getPlayerFishCount(Player p){ PlayerScore s = leaderboard.get(p.getUniqueId()); return s != null ? s.getScore() : 0; }

    public List<PlayerScore> getTop(int limit) {
        return leaderboard.values().stream()
                .sorted(Comparator.comparingInt(PlayerScore::getScore).reversed())
                .limit(limit)
                .collect(Collectors.toList());
    }

    // ── Broadcast Helpers ─────────────────────────────────────────────────────

    private void broadcastStart() {
        BroadcastUtil.frame(
                "&a&l✦ Fishing Contest ✦",
                "&7Catch the most fish before time runs out.",
                "&7Time limit &8» &a" + formatTime(maxTime) + "  &8│  &7Location: &fFishing Pond",
                "&7Top 5 finish prizes &8+ &6Event Key &7for 1st place."
        );

        for (Player p : Bukkit.getOnlinePlayers()) {
            TitleUtils.sendTitle(p,
                    "&a&lFISHING CONTEST",
                    "&7Head to the fishing pond!",
                    TITLE_FADE_IN, TITLE_STAY, TITLE_FADE_OUT);
        }
    }

    private void announceResults(List<PlayerScore> top) {
        String[] rankFormats = {"&6&l#1", "&e&l#2", "&7&l#3", "&8#4", "&8#5"};
        List<String> body = new ArrayList<>();
        for (int i = 0; i < top.size(); i++) {
            PlayerScore s = top.get(i);
            String rank  = rankFormats[Math.min(i, rankFormats.length - 1)];
            String reward = (i < rewards.length)
                    ? " &8(&a+$" + MONEY.format(rewards[i]) + "&8)"
                    : "";
            body.add(rank + " &f" + s.getName() + " &8» &a" + s.getScore() + " fish" + reward);
        }
        BroadcastUtil.frame("&a&l✦ FISHING CONTEST RESULTS ✦", body.toArray(new String[0]));
    }

    private void rewardTop(List<PlayerScore> top) {
        for (int i = 0; i < top.size() && i < rewards.length; i++) {
            PlayerScore s   = top.get(i);
            double cashReward = rewards[i];
            int placement   = i + 1;

            plugin.getEconomyManager().deposit(
                    Bukkit.getOfflinePlayer(s.getUuid()), cashReward);
            plugin.getStatsManager().addStat(s.getUuid(), "fishing_wins", placement == 1 ? 1 : 0);

            Player online = Bukkit.getPlayer(s.getUuid());
            if (online != null && online.isOnline()) {
                online.playSound(online.getLocation(), Sound.LEVEL_UP, 1f, 1.0f);
                online.sendMessage(ChatUtil.color(
                        "  &8» &7You placed &a#" + placement + " &7and earned &a$"
                        + MONEY.format(cashReward) + " &8(added to balance)"));

                if (placement == 1) {
                    TitleUtils.sendTitle(online,
                            "&a&l✦ WINNER ✦",
                            "&7Fishing Contest champion!",
                            TITLE_FADE_IN, TITLE_STAY * 2, TITLE_FADE_OUT);
                    playGlobalSound(Sound.LEVEL_UP, 1.0f, 1.2f);
                    EventManager.MinigameWinReward winReward = plugin.getEventManager().giveToken(online, 1);
                    plugin.getEventManager().announceMinigameWinner(
                            "&a&l✦ FISHING CONTEST &8— &6&l" + online.getName() + " &a&lWINS! ✦",
                            "&7Caught the most fish in the time limit.",
                            1, winReward,
                            "&a$" + MONEY.format(cashReward));
                    online.sendMessage(ChatUtil.color(plugin.getEventManager().formatWinRewardLine(1, winReward)));
                }
            }
        }
    }

    // ── Utility ───────────────────────────────────────────────────────────────

    private void playGlobalSound(Sound sound, float volume, float pitch) {
        for (Player p : Bukkit.getOnlinePlayers())
            p.playSound(p.getLocation(), sound, volume, pitch);
    }

    public static String formatTime(int seconds) {
        if (seconds >= 3600) {
            int h = seconds / 3600;
            int m = (seconds % 3600) / 60;
            int s = seconds % 60;
            return h + "h " + m + "m " + s + "s";
        }
        if (seconds >= 60) return (seconds / 60) + "m " + (seconds % 60) + "s";
        return seconds + "s";
    }

    // ── PlayerScore ───────────────────────────────────────────────────────────

    public static class PlayerScore {
        private final UUID   uuid;
        private final String name;
        private volatile int score;   // volatile — read by heartbeat, written by fish handler

        public PlayerScore(UUID uuid, String name, int score) {
            this.uuid  = uuid;
            this.name  = name;
            this.score = score;
        }

        public UUID   getUuid()  { return uuid; }
        public String getName()  { return name; }
        public int    getScore() { return score; }

        /** Atomic increment via synchronized — shared by potential multi-catch extras. */
        public synchronized void addScore(int amount) { this.score += amount; }
    }
}
