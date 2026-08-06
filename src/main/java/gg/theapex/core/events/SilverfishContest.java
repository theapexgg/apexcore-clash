package gg.theapex.core.events;

import gg.theapex.core.ApexCore;
import gg.theapex.core.data.Clan;
import gg.theapex.core.managers.ClanManager;
import gg.theapex.core.managers.EventManager;
import gg.theapex.core.util.WeekendRewardBoost;
import gg.theapex.core.utils.ChatUtil;
import gg.theapex.core.utils.TitleUtils;
import org.bukkit.Bukkit;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.scheduler.BukkitTask;

import java.text.DecimalFormat;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Collectors;

public class SilverfishContest {

    private static final String PREFIX = ChatUtil.color("&7&lSILVERFISH CONTEST &8» &f");
    private static final String SEPARATOR = ChatUtil.color("&8&m━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━");
    private static final DecimalFormat MONEY = new DecimalFormat("#,##0");

    private static final int[] ANNOUNCE_AT = {300, 180, 60, 30, 10};
    private static final double[] DEFAULT_REWARDS = {750.0, 400.0, 200.0, 100.0, 50.0};
    private static final double[] DEFAULT_CLAN_POINT_REWARDS = {600.0, 350.0, 250.0, 175.0, 125.0};

    private static final int TITLE_FADE_IN = 5;
    private static final int TITLE_STAY = 50;
    private static final int TITLE_FADE_OUT = 10;

    private final ApexCore plugin;
    private final int maxTime;
    private final double[] rewards;
    private final double[] clanPointRewards;
    private int timer;
    private BukkitTask task;
    private boolean active = false;

    private UUID leaderUUID = null;
    private int leaderScore = 0;

    private final Map<UUID, PlayerScore> leaderboard = new ConcurrentHashMap<>();

    public SilverfishContest(ApexCore plugin, int maxTime) {
        this.plugin = plugin;
        this.maxTime = maxTime;
        this.timer = maxTime;
        this.rewards = loadPlacementRewards(plugin, "events.silverfishcontest.placement-rewards");
        this.clanPointRewards = loadPlacementRewards(plugin, "events.silverfishcontest.placement-clan-points",
                DEFAULT_CLAN_POINT_REWARDS);
    }

    private static double[] loadPlacementRewards(ApexCore plugin, String path) {
        return loadPlacementRewards(plugin, path, DEFAULT_REWARDS);
    }

    private static double[] loadPlacementRewards(ApexCore plugin, String path, double[] defaults) {
        List<Double> configured = plugin.getConfig().getDoubleList(path);
        if (configured == null || configured.isEmpty()) {
            return defaults.clone();
        }
        double[] loaded = new double[configured.size()];
        for (int i = 0; i < configured.size(); i++) {
            loaded[i] = configured.get(i);
        }
        return loaded;
    }

    public void start() {
        if (active) return;
        active = true;
        timer = maxTime;
        leaderUUID = null;
        leaderScore = 0;
        leaderboard.clear();

        broadcastStart();
        playGlobalSound(Sound.NOTE_PLING, 1.0f, 1.5f);

        if (task != null) task.cancel();
        task = new BukkitRunnable() {
            @Override
            public void run() {
                if (!active) {
                    cancel();
                    return;
                }
                tick();
            }
        }.runTaskTimer(plugin, 20L, 20L);
    }

    public void stop() {
        if (!active) return;
        active = false;
        if (task != null) {
            task.cancel();
            task = null;
        }

        if (!leaderboard.isEmpty()) {
            List<PlayerScore> top = getTop(5);
            announceResults(top);
            rewardTop(top);
        } else {
            broadcast(PREFIX + ChatUtil.color("&cContest ended with no kills."));
        }
        leaderboard.clear();
    }

    void tick() {
        if (!active) return;
        timer--;

        for (int mark : ANNOUNCE_AT) {
            if (timer == mark) {
                broadcast(PREFIX + ChatUtil.color("&fEnding in &a" + formatTime(timer) + "&f!"));
                if (timer <= 30) playGlobalSound(Sound.CLICK, 1.0f, timer <= 10 ? 2.0f : 1.5f);
                break;
            }
        }

        if (timer <= 0) stop();
    }

    public void addKill(Player player) {
        if (!active) return;

        UUID uuid = player.getUniqueId();
        PlayerScore score = leaderboard.computeIfAbsent(uuid,
                k -> new PlayerScore(uuid, player.getName(), 0));
        score.addScore(1);

        player.sendMessage(PREFIX + ChatUtil.color(
                "&a+1 Kill &8(&7Total: &a" + score.getScore() + " &7kills&8)"));

        if (score.getScore() > leaderScore) {
            leaderScore = score.getScore();
            if (!uuid.equals(leaderUUID)) {
                leaderUUID = uuid;
                broadcast(PREFIX + ChatUtil.color(
                        "&e" + player.getName() + " &ftook the lead with &a"
                                + leaderScore + " &fkills!"));
                playGlobalSound(Sound.NOTE_PLING, 1.0f, 1.8f);
            }
        }
    }

    public boolean isActive() {
        return active;
    }

    public int getTimer() {
        return timer;
    }

    public int getPlayerKillCount(Player p) {
        PlayerScore s = leaderboard.get(p.getUniqueId());
        return s != null ? s.getScore() : 0;
    }

    public List<PlayerScore> getTop(int limit) {
        return leaderboard.values().stream()
                .sorted(Comparator.comparingInt(PlayerScore::getScore).reversed())
                .limit(limit)
                .collect(Collectors.toList());
    }

    private void broadcastStart() {
        broadcast(SEPARATOR);
        broadcast(ChatUtil.color("           &7&lSILVERFISH CONTEST STARTED"));
        broadcast(SEPARATOR);
        broadcast(PREFIX + ChatUtil.color("&fSlay silvermites to compete!"));
        broadcast(PREFIX + ChatUtil.color("&fTime limit: &a" + formatTime(maxTime)));
        broadcast(PREFIX + ChatUtil.color("&fHead to the &7silvermite pit &fto participate."));
        broadcast(SEPARATOR);

        for (Player p : Bukkit.getOnlinePlayers()) {
            TitleUtils.sendTitle(p,
                    "&7&lSILVERFISH CONTEST",
                    "&fKill the most silvermites to win prizes!",
                    TITLE_FADE_IN, TITLE_STAY, TITLE_FADE_OUT);
        }
    }

    private void announceResults(List<PlayerScore> top) {
        broadcast(SEPARATOR);
        broadcast(ChatUtil.color("           &7&lSILVERFISH CONTEST &8» &f&lRESULTS"));
        broadcast(SEPARATOR);

        String[] rankFormats = {"&6&l#1", "&e&l#2", "&7&l#3", "&8#4", "&8#5"};
        for (int i = 0; i < top.size(); i++) {
            PlayerScore s = top.get(i);
            String rank = rankFormats[Math.min(i, rankFormats.length - 1)];
            StringBuilder reward = new StringBuilder();
            if (i < rewards.length) {
                reward.append(ChatUtil.color(" &8(&a+$" + MONEY.format(scaledReward(i)) + "&8)"));
            }
            if (i < clanPointRewards.length && scaledClanPointReward(i) > 0) {
                reward.append(ChatUtil.color(" &6+" + ClanManager.formatClanPoints(scaledClanPointReward(i)) + " CP"));
            }
            broadcast(ChatUtil.color(
                    "  " + rank + " &f" + s.getName()
                            + " &8- &a" + s.getScore() + " kills" + reward));
        }
        broadcast(SEPARATOR);
    }

    private void rewardTop(List<PlayerScore> top) {
        for (int i = 0; i < top.size() && i < rewards.length; i++) {
            PlayerScore s = top.get(i);
            double cashReward = scaledReward(i);
            double clanPointsApplied = awardPlacementClanPoints(s, scaledClanPointReward(i));
            int placement = i + 1;

            plugin.getEconomyManager().deposit(Bukkit.getOfflinePlayer(s.getUuid()), cashReward);
            if (plugin.getStatsManager() != null) {
                plugin.getStatsManager().addStat(s.getUuid(), "silverfish_contest_wins", placement == 1 ? 1 : 0);
            }

            Player online = Bukkit.getPlayer(s.getUuid());
            if (online != null && online.isOnline()) {
                online.playSound(online.getLocation(), Sound.LEVEL_UP, 1f, 1.0f);
                StringBuilder personal = new StringBuilder(PREFIX + ChatUtil.color(
                        "You placed &a#" + placement + " &fand won &a$" + MONEY.format(cashReward) + "&f!"));
                if (clanPointsApplied > 0) {
                    personal.append(ChatUtil.color(" &6+"
                            + ClanManager.formatClanPoints(clanPointsApplied) + " Team Points &7(to your team)"));
                }
                personal.append(ChatUtil.color(" &8(Cash deposited to balance)"));
                online.sendMessage(personal.toString());

                if (placement == 1) {
                    TitleUtils.sendTitle(online,
                            "&6&l⭐ WINNER!",
                            "&fYou won the Silverfish Contest!",
                            TITLE_FADE_IN, TITLE_STAY * 2, TITLE_FADE_OUT);
                    playGlobalSound(Sound.LEVEL_UP, 1.0f, 1.2f);
                    EventManager.MinigameWinReward winReward = plugin.getEventManager().giveToken(online, 1);
                    String[] extraParts = {"&a$" + MONEY.format(cashReward)};
                    if (clanPointsApplied > 0) {
                        extraParts = new String[]{
                                "&a$" + MONEY.format(cashReward),
                                "&6" + ClanManager.formatClanPoints(clanPointsApplied) + " Contest Team Points"
                        };
                    }
                    plugin.getEventManager().announceMinigameWinner(
                            "&7&lSILVERFISH CONTEST &8— &6&l" + online.getName() + " &e&lWINS!",
                            "&7Slayed the most silvermites in the time limit.",
                            1, winReward,
                            extraParts);
                    online.sendMessage(ChatUtil.color(plugin.getEventManager().formatWinRewardLine(1, winReward)));
                }
            }
        }
    }

    private double awardPlacementClanPoints(PlayerScore score, double amount) {
        if (amount <= 0 || plugin.getClanManager() == null || score == null) return 0;

        Player online = Bukkit.getPlayer(score.getUuid());
        if (online != null && online.isOnline()) {
            return plugin.getClanManager().awardClanPoints(online, amount, true, false, "silverfish-contest");
        }

        Clan clan = plugin.getClanManager().getClanByPlayer(score.getUuid());
        if (clan == null) return 0;
        return plugin.getClanManager().modifyCompetitivePoints(clan, amount, true,
                "silverfish-contest", score.getName(), "Silverfish Contest placement");
    }

    private double scaledClanPointReward(int index) {
        if (index < 0 || index >= clanPointRewards.length) return 0;
        return WeekendRewardBoost.scaleDouble(plugin, WeekendRewardBoost.EVENT_CFG, clanPointRewards[index]);
    }

    private double scaledReward(int index) {
        if (index < 0 || index >= rewards.length) return 0;
        return WeekendRewardBoost.scaleDouble(plugin, WeekendRewardBoost.EVENT_CFG, rewards[index]);
    }

    private void broadcast(String msg) {
        Bukkit.broadcastMessage(msg);
    }

    private void playGlobalSound(Sound sound, float volume, float pitch) {
        for (Player p : Bukkit.getOnlinePlayers()) {
            p.playSound(p.getLocation(), sound, volume, pitch);
        }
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

    public static class PlayerScore {
        private final UUID uuid;
        private final String name;
        private volatile int score;

        public PlayerScore(UUID uuid, String name, int score) {
            this.uuid = uuid;
            this.name = name;
            this.score = score;
        }

        public UUID getUuid() {
            return uuid;
        }

        public String getName() {
            return name;
        }

        public int getScore() {
            return score;
        }

        public synchronized void addScore(int amount) {
            this.score += amount;
        }
    }
}
