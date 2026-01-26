package gg.theapex.core.managers;

import gg.theapex.core.ApexCore;
import gg.theapex.core.data.PlayerData;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.scheduler.BukkitRunnable;

import java.util.concurrent.TimeUnit;

public class RetentionManager {

    private final ApexCore plugin;

    // Configurable Rewards (Day 1-7) - Scaled up
    private final double[] DAILY_MONEY = {250, 500, 750, 1000, 1500, 2000, 3000};

    // Playtime Milestones (Seconds) -> Reward ($)
    // Extended to 14 days with progressive rewards
    private final int[] PLAYTIME_MILESTONES = {
            3600,       // 1h
            10800,      // 3h
            21600,      // 6h
            43200,      // 12h
            86400,      // 1d
            172800,     // 2d
            259200,     // 3d
            432000,     // 5d
            604800,     // 7d
            864000,     // 10d
            1209600     // 14d
    };

    private final double[] PLAYTIME_MONEY = {
            150,        // 1h
            300,        // 3h
            500,        // 6h
            650,       // 12h
            700,       // 1d
            750,       // 2d
            800,       // 3d
            850,       // 5d
            900,      // 7d
            1500,      // 10d
            2000       // 14d
    };

    public RetentionManager(ApexCore plugin) {
        this.plugin = plugin;
        startPlaytimeTask();
    }

    // --- PLAYTIME LOGIC ---
    private void startPlaytimeTask() {
        new BukkitRunnable() {
            @Override
            public void run() {
                for (Player p : Bukkit.getOnlinePlayers()) {
                    PlayerData data = plugin.getPlayerDataManager().getData(p);
                    if (data != null) {
                        data.addPlaytime(60); // Add 1 minute
                        // Check for milestone notifications
                        checkPlaytimeNotification(p, data.getPlaytimeSeconds());
                    }
                }
            }
        }.runTaskTimer(plugin, 1200L, 1200L); // Every 60 seconds
    }

    private void checkPlaytimeNotification(Player p, long seconds) {
        for (int i = 0; i < PLAYTIME_MILESTONES.length; i++) {
            if (seconds == PLAYTIME_MILESTONES[i]) {
                p.sendMessage(ChatColor.GREEN + "🎉 You reached " + formatTime(seconds) + " playtime!");
                p.sendMessage(ChatColor.GRAY + "Type " + ChatColor.AQUA + "/playtime" + ChatColor.GRAY + " to claim your reward.");
                p.playSound(p.getLocation(), Sound.LEVEL_UP, 1f, 1f);
            }
        }
    }

    public void claimPlaytimeReward(Player p, int tierIndex) {
        if (tierIndex < 0 || tierIndex >= PLAYTIME_MILESTONES.length) return;

        PlayerData data = plugin.getPlayerDataManager().getData(p);
        String id = "pt_" + tierIndex;

        if (data.getPlaytimeSeconds() < PLAYTIME_MILESTONES[tierIndex]) {
            p.sendMessage(ChatColor.RED + "You haven't played long enough for this reward!");
            return;
        }

        if (data.hasClaimedPlaytime(id)) {
            p.sendMessage(ChatColor.RED + "Already claimed!");
            return;
        }

        // Give Reward
        double money = PLAYTIME_MONEY[tierIndex];
        plugin.getEconomyManager().deposit(p, money);
        data.addClaimedPlaytime(id);

        p.sendMessage(ChatColor.GREEN + "Claimed " + formatTime(PLAYTIME_MILESTONES[tierIndex]) + " reward: $" + (int)money);
        p.playSound(p.getLocation(), Sound.NOTE_PLING, 1f, 2f);
    }

    // --- DAILY LOGIC ---
    public void tryClaimDaily(Player p) {
        PlayerData data = plugin.getPlayerDataManager().getData(p);
        long last = data.getLastDailyClaim();
        long now = System.currentTimeMillis();

        // Check if 24h passed (86400000 ms)
        if (now - last < 86400000L) {
            long timeLeft = 86400000L - (now - last);
            p.sendMessage(ChatColor.RED + "Next reward in: " + formatDuration(timeLeft));
            return;
        }

        // Check if streak broken (> 48h since last claim)
        if (now - last > 172800000L && last != 0) {
            data.setDailyStreak(0);
            p.sendMessage(ChatColor.YELLOW + "⚠ Your streak was reset!");
        }

        int currentDay = data.getDailyStreak(); // 0 to 6
        if (currentDay >= 7) {
            currentDay = 0; // Reset cycle after day 7
            data.setDailyStreak(0);
        }

        // Give Reward
        double money = DAILY_MONEY[currentDay];
        plugin.getEconomyManager().deposit(p, money);

        // Special Key Rewards
        if (currentDay == 2) Bukkit.dispatchCommand(Bukkit.getConsoleSender(), "crate key " + p.getName() + " Vote 2");
        if (currentDay == 6) Bukkit.dispatchCommand(Bukkit.getConsoleSender(), "crate key " + p.getName() + " Rare 1");

        // Update Data
        data.setDailyStreak(currentDay + 1);
        data.setLastDailyClaim(now);

        p.sendMessage(ChatColor.GREEN + "" + ChatColor.BOLD + "DAILY REWARD! " + ChatColor.GRAY + "Claimed Day " + (currentDay + 1));
        p.sendMessage(ChatColor.GREEN + "+$" + (int)money);
        p.playSound(p.getLocation(), Sound.LEVEL_UP, 1f, 1.5f);
    }

    // Helpers
    public String formatTime(long seconds) {
        long d = seconds / 86400;
        long h = (seconds % 86400) / 3600;
        long m = (seconds % 3600) / 60;
        if (d > 0) return d + "d " + h + "h";
        return h > 0 ? h + "h " + m + "m" : m + "m";
    }

    private String formatDuration(long millis) {
        long hours = TimeUnit.MILLISECONDS.toHours(millis);
        long minutes = TimeUnit.MILLISECONDS.toMinutes(millis) % 60;
        return String.format("%02dh %02dm", hours, minutes);
    }

    public int[] getPlaytimeMilestones() { return PLAYTIME_MILESTONES; }
    public double[] getPlaytimeMoney() { return PLAYTIME_MONEY; }
}
