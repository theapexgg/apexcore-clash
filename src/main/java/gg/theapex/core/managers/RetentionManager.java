package gg.theapex.core.managers;

import gg.theapex.core.ApexCore;
import gg.theapex.core.data.PlayerData;
import gg.theapex.core.utils.VanillaXpUtil;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.scheduler.BukkitRunnable;

import java.util.concurrent.TimeUnit;

public class RetentionManager {

    /** Millis without a claim before the daily streak resets (48h). */
    public static final long DAILY_STREAK_BREAK_MS = 172800000L;
    public static final long DAILY_CLAIM_COOLDOWN_MS = 86400000L;

    private final ApexCore plugin;
    private final java.util.Map<java.util.UUID, java.util.Set<Integer>> playtimeAnnounced = new java.util.concurrent.ConcurrentHashMap<>();
    private final java.util.Map<java.util.UUID, Boolean> dailyAnnounced = new java.util.concurrent.ConcurrentHashMap<>();

    // Configurable Rewards (Day 1-7) - Scaled up
    private final double[] DAILY_MONEY = {250, 500, 750, 1000, 1500, 2000, 3000};

    // Playtime Milestones (Seconds) -> Reward ($)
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

    /** Cash per milestone — ~4× previous curve; 14d path ≈ $41k (meaningful vs daily week ~$11k). */
    private final double[] PLAYTIME_MONEY = {
            500,        // 1h
            1000,       // 3h
            1750,       // 6h
            2500,       // 12h
            3000,       // 1d
            3500,       // 2d
            4000,       // 3d
            4500,       // 5d
            5000,       // 7d
            6500,       // 10d
            8500        // 14d
    };

    /** Optional crate keys per tier index (same length as milestones). null = money only. */
    private static final class PlaytimeKeyGrant {
        final String crateId;
        final int amount;
        PlaytimeKeyGrant(String crateId, int amount) {
            this.crateId = crateId;
            this.amount = amount;
        }
    }

    private final PlaytimeKeyGrant[] PLAYTIME_KEYS = {
            null,                           // 1h
            new PlaytimeKeyGrant("vote", 1), // 3h
            null,                           // 6h
            new PlaytimeKeyGrant("vote", 1), // 12h
            null,                           // 1d
            new PlaytimeKeyGrant("vote", 1), // 2d
            null,                           // 3d
            new PlaytimeKeyGrant("spring", 1), // 5d
            new PlaytimeKeyGrant("vote", 1), // 7d
            new PlaytimeKeyGrant("kill", 1), // 10d
            new PlaytimeKeyGrant("spring", 1)  // 14d (+ event below)
    };

    /** Extra keys on 14d claim (on top of {@link #PLAYTIME_KEYS}[10]). */
    private static final PlaytimeKeyGrant[] PLAYTIME_14D_EXTRA_KEYS = {
            new PlaytimeKeyGrant("event", 1),
            new PlaytimeKeyGrant("apex", 1)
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
                        if (data.getPlaytimeSeconds() > 0 && data.getPlaytimeSeconds() % 3600 == 0) {
                            int hourlyXp = plugin.getConfig().getInt("progression-xp.playtime-hour", 15);
                            plugin.getPlayerDataManager().addPassiveProgressionXp(p, hourlyXp);
                            int vanillaHourly = plugin.getConfig().getInt("vanilla-xp.playtime-hour", 8);
                            VanillaXpUtil.awardFlat(plugin, p, vanillaHourly);
                            p.sendMessage(ChatColor.translateAlternateColorCodes('&',
                                    "&e&l✦ &6&lPLAYTIME &8» &7Hourly bonus: &a+" + hourlyXp + " progression XP"));
                        }
                        // Push to Mongo periodically inside the data manager, but we track live here
                        checkPlaytimeNotification(p, data.getPlaytimeSeconds());
                        checkPlaytimeBroadcastReady(p, data);
                        checkDailyBroadcastReady(p, data);
                    }
                }
            }
        }.runTaskTimer(plugin, 1200L, 1200L); // Every 60 seconds
    }

    private void checkPlaytimeNotification(Player p, long seconds) {
        for (int i = 0; i < PLAYTIME_MILESTONES.length; i++) {
            if (seconds == PLAYTIME_MILESTONES[i]) {
                p.sendMessage(ChatColor.translateAlternateColorCodes('&',
                        "&e&l✦ &6&lPLAYTIME &8» &7Milestone &f" + formatTime(seconds) + " &7reached!"));
                p.sendMessage(ChatColor.translateAlternateColorCodes('&',
                        "&7Claim in &e/playtime &8» &7Rewards menu."));
                p.playSound(p.getLocation(), Sound.LEVEL_UP, 1f, 1f);
            }
        }
    }

    private void checkPlaytimeBroadcastReady(Player player, PlayerData data) {
        java.util.UUID uuid = player.getUniqueId();
        java.util.Set<Integer> announced = playtimeAnnounced.computeIfAbsent(
                uuid,
                k -> java.util.Collections.newSetFromMap(new java.util.concurrent.ConcurrentHashMap<Integer, Boolean>())
        );

        for (int i = 0; i < PLAYTIME_MILESTONES.length; i++) {
            String claimId = "pt_" + i;
            if (data.getPlaytimeSeconds() >= PLAYTIME_MILESTONES[i]
                    && !data.hasClaimedPlaytime(claimId)
                    && !announced.contains(i)) {
                announced.add(i);
                player.sendMessage(ChatColor.translateAlternateColorCodes('&',
                        "&e&l✦ &6&lREWARDS &8» &7You can claim a &eplaytime &7reward."));
                player.sendMessage(ChatColor.translateAlternateColorCodes('&',
                        "&7Milestone &f" + formatTime(PLAYTIME_MILESTONES[i]) + " &8» &e/playtime"));
                player.playSound(player.getLocation(), Sound.NOTE_PLING, 0.85f, 1.35f);
                break;
            }
        }
    }

    private void checkDailyBroadcastReady(Player player, PlayerData data) {
        long last = data.getLastDailyClaim();
        long now = System.currentTimeMillis();
        boolean canClaim = (last <= 0) || (now - last >= DAILY_CLAIM_COOLDOWN_MS);
        if (!canClaim) {
            dailyAnnounced.put(player.getUniqueId(), false);
            return;
        }

        if (!dailyAnnounced.getOrDefault(player.getUniqueId(), false)) {
            dailyAnnounced.put(player.getUniqueId(), true);
            player.sendMessage(ChatColor.translateAlternateColorCodes('&',
                    "&e&l✦ &6&lDAILY &8» &7Your daily reward is ready."));
            player.sendMessage(ChatColor.translateAlternateColorCodes('&',
                    "&7Use &e/daily &8» &7Rewards menu."));
            player.playSound(player.getLocation(), Sound.NOTE_PLING, 0.85f, 1.25f);
        }
    }

    public void claimPlaytimeReward(Player p, int tierIndex) {
        if (tierIndex < 0 || tierIndex >= PLAYTIME_MILESTONES.length) return;

        PlayerData data = plugin.getPlayerDataManager().getData(p);
        String id = "pt_" + tierIndex;

        if (data.getPlaytimeSeconds() < PLAYTIME_MILESTONES[tierIndex]) {
            p.sendMessage(ChatColor.RED + "You haven't played long enough for this reward!");
            p.playSound(p.getLocation(), Sound.VILLAGER_NO, 1f, 1f);
            return;
        }

        if (data.hasClaimedPlaytime(id)) {
            p.sendMessage(ChatColor.RED + "Already claimed!");
            p.playSound(p.getLocation(), Sound.VILLAGER_NO, 1f, 1f);
            return;
        }

        double money = PLAYTIME_MONEY[tierIndex];
        plugin.getEconomyManager().deposit(p, money, false);
        String keyExtras = grantPlaytimeKeys(p, tierIndex);
        data.addClaimedPlaytime(id);

        plugin.getPlayerDataManager().saveData(p.getUniqueId());

        p.sendMessage(ChatColor.translateAlternateColorCodes('&',
                "&a&l✓ &7Claimed &f" + formatTime(PLAYTIME_MILESTONES[tierIndex]) + " &7playtime &8» &a$"
                + (int) money + keyExtras));
        p.playSound(p.getLocation(), Sound.NOTE_PLING, 1f, 2f);

        Bukkit.broadcastMessage(ChatColor.translateAlternateColorCodes('&',
                "&e&l✦ &6&lREWARDS &8» &f" + p.getName() + " &7claimed &e" + formatTime(PLAYTIME_MILESTONES[tierIndex])
                        + " &7playtime &8» &a$" + (int) money + keyExtras));

        // Re-open GUI to update visuals
        plugin.getRetentionGUI().openPlaytimeGUI(p);
    }

    // --- DAILY LOGIC ---

    /**
     * True if the player went too long without claiming and the stored streak is invalid for the next reward.
     */
    public boolean isDailyStreakBroken(PlayerData data) {
        if (data == null) return false;
        long last = data.getLastDailyClaim();
        if (last <= 0) return false;
        return System.currentTimeMillis() - last > DAILY_STREAK_BREAK_MS;
    }

    /**
     * Syncs {@link PlayerData#getDailyStreak()} with calendar rules before opening the daily GUI or validating a click.
     * Without this, the menu still showed an old streak until the player claimed (which was the only place we reset).
     */
    public void ensureDailyStreakMatchesCalendar(Player p, PlayerData data) {
        if (data == null || p == null) return;
        boolean changed = false;
        if (isDailyStreakBroken(data) && data.getDailyStreak() != 0) {
            data.setDailyStreak(0);
            changed = true;
        }
        if (data.getDailyStreak() >= 7) {
            data.setDailyStreak(0);
            changed = true;
        }
        if (changed) {
            plugin.getPlayerDataManager().saveData(p.getUniqueId());
        }
    }

    public void tryClaimDaily(Player p) {
        PlayerData data = plugin.getPlayerDataManager().getData(p);
        long last = data.getLastDailyClaim();
        long now = System.currentTimeMillis();

        // Check if 24h passed (86400000 ms) - Strict check
        if (last > 0 && now - last < DAILY_CLAIM_COOLDOWN_MS) {
            long timeLeft = DAILY_CLAIM_COOLDOWN_MS - (now - last);
            p.sendMessage(ChatColor.RED + "Next reward available in: " + formatDuration(timeLeft));
            p.playSound(p.getLocation(), Sound.VILLAGER_NO, 1f, 1f);
            return;
        }

        int streakBeforeReset = data.getDailyStreak();
        boolean calendarBreak = last > 0 && now - last > DAILY_STREAK_BREAK_MS;
        ensureDailyStreakMatchesCalendar(p, data);
        if (calendarBreak && streakBeforeReset > 0) {
            p.sendMessage(ChatColor.translateAlternateColorCodes('&',
                    "&e&l! &7You missed a day! Your streak has been reset to &fDay 1&7."));
        }

        int currentDay = data.getDailyStreak(); // 0 to 6
        if (currentDay >= 7) {
            currentDay = 0; // Reset cycle after day 7
            data.setDailyStreak(0);
        }

        // Give Reward
        double money = DAILY_MONEY[currentDay];
        plugin.getEconomyManager().deposit(p, money, false);

        // Special Key Rewards via Console
        if (currentDay == 2) {
            Bukkit.dispatchCommand(Bukkit.getConsoleSender(), "crate key " + p.getName() + " Vote 2");
        }
        if (currentDay == 6) {
            Bukkit.dispatchCommand(Bukkit.getConsoleSender(), "crate key " + p.getName() + " Rare 1");
        }

        // Update Data
        data.setDailyStreak(currentDay + 1);
        data.setLastDailyClaim(now);
        dailyAnnounced.put(p.getUniqueId(), false);

        // CRITICAL FIX: Force Save State to MongoDB immediately
        plugin.getPlayerDataManager().saveData(p.getUniqueId());

        int claimedDay = currentDay + 1;
        p.sendMessage(ChatColor.translateAlternateColorCodes('&',
                "&a&l+ &6&lDAILY &8» &7Claimed &eDay " + claimedDay));
        p.sendMessage(ChatColor.translateAlternateColorCodes('&', "&a+$" + (int) money));
        p.playSound(p.getLocation(), Sound.LEVEL_UP, 1f, 1.5f);

        StringBuilder extras = new StringBuilder();
        if (currentDay == 2) extras.append(" &8» &b+2 Vote keys");
        if (currentDay == 6) extras.append(" &8» &d+1 Rare key");
        Bukkit.broadcastMessage(ChatColor.translateAlternateColorCodes('&',
                "&e&l✦ &6&lDAILY &8» &f" + p.getName() + " &7claimed &eDay " + claimedDay + " &8» &a$"
                + (int) money + extras));

        // Re-open GUI to update visuals immediately
        plugin.getRetentionGUI().openDailyGUI(p);
    }

    // Helpers
    public String formatTime(long seconds) {
        long d = seconds / 86400;
        long h = (seconds % 86400) / 3600;
        long m = (seconds % 3600) / 60;
        if (d > 0) return d + "d " + h + "h";
        return h > 0 ? h + "h " + m + "m" : m + "m";
    }

    public String formatDuration(long millis) {
        long hours = TimeUnit.MILLISECONDS.toHours(millis);
        long minutes = TimeUnit.MILLISECONDS.toMinutes(millis) % 60;
        long secs = TimeUnit.MILLISECONDS.toSeconds(millis) % 60;
        return String.format("%02dh %02dm %02ds", hours, minutes, secs);
    }

    private String grantPlaytimeKeys(Player p, int tierIndex) {
        if (p == null || tierIndex < 0 || tierIndex >= PLAYTIME_KEYS.length) return "";
        StringBuilder extras = new StringBuilder();
        PlaytimeKeyGrant grant = PLAYTIME_KEYS[tierIndex];
        if (grant != null) {
            extras.append(issuePlaytimeKey(p, grant));
        }
        if (tierIndex == PLAYTIME_KEYS.length - 1 && PLAYTIME_14D_EXTRA_KEYS != null) {
            for (PlaytimeKeyGrant extra : PLAYTIME_14D_EXTRA_KEYS) {
                if (extra != null) {
                    extras.append(issuePlaytimeKey(p, extra));
                }
            }
        }
        return extras.toString();
    }

    private String issuePlaytimeKey(Player p, PlaytimeKeyGrant grant) {
        if (grant == null || grant.crateId == null || grant.amount <= 0) return "";
        if (plugin.getCrateManager() == null || plugin.getCrateManager().getCrate(grant.crateId) == null) {
            plugin.getLogger().warning("[Playtime] Unknown crate id: " + grant.crateId);
            return "";
        }
        plugin.getCrateManager().giveKey(p, grant.crateId, grant.amount);
        String label = capitalizeCrate(grant.crateId);
        return " &8» &e+" + grant.amount + "x " + label + " Key" + (grant.amount > 1 ? "s" : "");
    }

    private static String capitalizeCrate(String id) {
        if (id == null || id.isEmpty()) return "";
        return id.substring(0, 1).toUpperCase() + id.substring(1).toLowerCase();
    }

    /** Colored lore lines for playtime milestone items in {@link gg.theapex.core.gui.RetentionGUI}. */
    public java.util.List<String> getPlaytimeRewardLoreLines(int tierIndex) {
        java.util.List<String> lines = new java.util.ArrayList<>();
        if (tierIndex < 0 || tierIndex >= PLAYTIME_MONEY.length) {
            return lines;
        }
        lines.add(ChatColor.GRAY + "Rewards:");
        lines.add(ChatColor.GREEN + "  • $" + (int) PLAYTIME_MONEY[tierIndex]);
        if (tierIndex < PLAYTIME_KEYS.length && PLAYTIME_KEYS[tierIndex] != null) {
            lines.add(formatKeyLoreLine(PLAYTIME_KEYS[tierIndex]));
        }
        if (tierIndex == PLAYTIME_MONEY.length - 1 && PLAYTIME_14D_EXTRA_KEYS != null) {
            for (PlaytimeKeyGrant extra : PLAYTIME_14D_EXTRA_KEYS) {
                if (extra != null) {
                    lines.add(formatKeyLoreLine(extra));
                }
            }
        }
        return lines;
    }

    private String formatKeyLoreLine(PlaytimeKeyGrant grant) {
        String color = keyDisplayColor(grant.crateId);
        String label = capitalizeCrate(grant.crateId);
        return ChatColor.translateAlternateColorCodes('&',
                "  " + color + "• &f" + grant.amount + "x " + color + label + " &7Key"
                        + (grant.amount > 1 ? "s" : ""));
    }

    private static String keyDisplayColor(String crateId) {
        if (crateId == null) return "&f";
        switch (crateId.toLowerCase(java.util.Locale.ROOT)) {
            case "vote":   return "&d";
            case "spring": return "&e";
            case "kill":   return "&c";
            case "event":  return "&6";
            case "apex":   return "&5";
            case "koth":   return "&a";
            default:       return "&f";
        }
    }

    public int[] getPlaytimeMilestones() { return PLAYTIME_MILESTONES; }
    public double[] getPlaytimeMoney() { return PLAYTIME_MONEY; }
}
