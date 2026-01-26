package gg.theapex.core.events;

import gg.theapex.core.ApexCore;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.OfflinePlayer;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.scheduler.BukkitTask;

import java.text.DecimalFormat;
import java.util.*;
import java.util.stream.Collectors;

public class FishingContest extends GameEvent {

    private final ApexCore plugin;
    private final int maxTime;
    private int timer;
    private BukkitTask task;

    // Data
    private UUID leaderUUID = null;
    private int leaderScore = 0;
    private final Map<UUID, Integer> leaderboard = new HashMap<>();

    // Formatting
    private final String PREFIX = ChatColor.translateAlternateColorCodes('&', "&a&lFISHING CONTEST &8» &f");
    private final DecimalFormat moneyFormat = new DecimalFormat("#,##0");

    public FishingContest(ApexCore plugin, int maxTime) {
        super("FishingContest");
        this.plugin = plugin;
        this.maxTime = maxTime;
        this.timer = maxTime;
    }

    @Override
    public void start() {
        if (active) return;
        this.active = true;
        this.timer = maxTime;
        this.leaderUUID = null;
        this.leaderScore = 0;
        leaderboard.clear();

        // MMC / Archon Style Start Announcement
        broadcastSeparator();
        broadcastCentered("&a&lFISHING CONTEST START");
        broadcast("");
        broadcastCentered("&fCatch the most fish to win prizes!");
        broadcastCentered("&fTime Limit: &a" + formatTime(maxTime));
        broadcast("");
        broadcastSeparator();

        playSound(Sound.NOTE_PLING, 1.0f, 1.0f); // Attention grabber

        this.task = new BukkitRunnable() {
            @Override
            public void run() {
                if (!active) { cancel(); return; }
                tick();
            }
        }.runTaskTimer(plugin, 20L, 20L);
    }

    @Override
    public void stop() {
        if (!active) return;
        this.active = false;
        if (this.task != null) { this.task.cancel(); this.task = null; }

        if (!leaderboard.isEmpty()) {
            List<Map.Entry<UUID, Integer>> top3 = getTop3();
            announceTop3(top3);
            rewardTop3(top3);
        } else {
            Bukkit.broadcastMessage(PREFIX + ChatColor.RED + "Contest ended. No fish were caught.");
        }

        leaderboard.clear();
    }

    @Override
    public void tick() {
        if (!active) return;

        timer--;

        // Clean, Prefixed Interval Messages
        if (timer == 300 || timer == 180 || timer == 60 || timer == 30 || timer == 10) {
            Bukkit.broadcastMessage(PREFIX + "Ending in " + formatTime(timer) + ".");
            if (timer <= 10) playSound(Sound.CLICK, 1.0f, 2.0f); // Ticking sound at end
        }

        if (timer <= 0) {
            stop();
        }
    }

    public void addFish(Player player) {
        if (!isActive()) return;

        UUID uuid = player.getUniqueId();
        int count = leaderboard.getOrDefault(uuid, 0) + 1;
        leaderboard.put(uuid, count);

        // Leader Feedback - Global Hype
        if (count > leaderScore) {
            leaderScore = count;
            if (!uuid.equals(leaderUUID)) {
                leaderUUID = uuid;
                Bukkit.broadcastMessage(PREFIX + "&a" + player.getName() + " &ftook the lead with &a" + count + " &ffish!");
            }
        }

        // Action Bar is better than Chat Spam for personal progress (Archon Style)
        // If you don't have an ActionBar util, fallback to message:
        // player.sendMessage(ChatColor.GREEN + "+1 Fish " + ChatColor.GRAY + "(" + count + ")");

        // Assuming typical 1.8 NMS/ProtocolLib usage or your Utils:
        // TitleUtils.sendActionBar(player, "&a+1 Fish &8(&7Total: " + count + "&8)");
        player.sendMessage(ChatColor.translateAlternateColorCodes('&', "&a+1 Fish &8(&7Total: " + count + "&8)"));
        player.playSound(player.getLocation(), Sound.ORB_PICKUP, 0.5f, 1.5f);
    }

    public int getTimer() { return timer; }
    public int getPlayerFishCount(Player player) { return leaderboard.getOrDefault(player.getUniqueId(), 0); }

    private List<Map.Entry<UUID, Integer>> getTop3() {
        return leaderboard.entrySet().stream()
                .sorted(Map.Entry.comparingByValue(Comparator.reverseOrder()))
                .limit(3)
                .collect(Collectors.toList());
    }

    public List<Map.Entry<UUID, Integer>> getTop(int limit) {
        return leaderboard.entrySet().stream()
                .sorted(Map.Entry.comparingByValue(Comparator.reverseOrder()))
                .limit(limit)
                .collect(Collectors.toList());
    }


    private void announceTop3(List<Map.Entry<UUID, Integer>> top3) {
        broadcastSeparator();
        broadcastCentered("&a&lFISHING CONTEST ENDED");
        broadcast("");

        if (top3.isEmpty()) {
            broadcastCentered("&cNo participants.");
        } else {
            // Gold/Silver/Bronze Formatting
            for (int i = 0; i < top3.size(); i++) {
                UUID uuid = top3.get(i).getKey();
                int fish = top3.get(i).getValue();
                String name = getPlayerName(uuid);

                String rankPrefix = (i == 0) ? "&6&l#1" : (i == 1) ? "&e&l#2" : "&7&l#3";
                broadcastCentered(rankPrefix + " &f" + name + " &7- &a" + fish + " fish");
            }
        }

        broadcast("");
        broadcastSeparator();
    }

    private void rewardTop3(List<Map.Entry<UUID, Integer>> top3) {
        // Updated Rewards: Higher stakes for competitive feel
        double[] rewards = {5000.0, 2500.0, 1000.0};

        for (int i = 0; i < top3.size(); i++) {
            if (i >= rewards.length) break;

            UUID uuid = top3.get(i).getKey();
            double reward = rewards[i];

            OfflinePlayer op = Bukkit.getOfflinePlayer(uuid);
            plugin.getEconomyManager().deposit(op, reward);

            Player player = op.getPlayer();
            if (player != null) {
                player.playSound(player.getLocation(), Sound.LEVEL_UP, 1f, 1.0f);
                player.sendMessage(PREFIX + "You placed &a#" + (i + 1) + " &fand won &a$" + moneyFormat.format(reward) + "&f!");
            }
        }
    }

    // --- Utils ---

    private String getPlayerName(UUID uuid) {
        OfflinePlayer op = Bukkit.getOfflinePlayer(uuid);
        return (op.getName() != null) ? op.getName() : "Unknown";
    }

    private String formatTime(int seconds) {
        if (seconds >= 60) return (seconds / 60) + "m " + (seconds % 60) + "s";
        return seconds + "s";
    }

    private void playSound(Sound sound, float volume, float pitch) {
        for (Player p : Bukkit.getOnlinePlayers()) {
            p.playSound(p.getLocation(), sound, volume, pitch);
        }
    }

    private void broadcastSeparator() {
        Bukkit.broadcastMessage(ChatColor.GRAY + ChatColor.STRIKETHROUGH.toString() + "---------------------------------------------");
    }

    private void broadcast(String msg) {
        Bukkit.broadcastMessage(ChatColor.translateAlternateColorCodes('&', msg));
    }

    private void broadcastCentered(String message) {
        Bukkit.broadcastMessage(centerText(message));
    }

    // Precise centering method for 1.8 clients
    private String centerText(String text) {
        text = ChatColor.translateAlternateColorCodes('&', text);
        int CENTER_PX = 154;
        int messagePxSize = 0;
        boolean previousCode = false;
        boolean isBold = false;

        for (char c : text.toCharArray()) {
            if (c == '§') { previousCode = true; continue; }
            if (previousCode) {
                previousCode = false;
                if (c == 'l' || c == 'L') { isBold = true; continue; }
                else isBold = false;
            } else {
                int charWidth = (c == ' ') ? 4 : (c == 'I' || c == 'i' || c == 'k' || c == 'l' || c == 't' || c == '!' || c == '|') ? 2 : (c == '@' || c == '~') ? 7 : 6;
                if (isBold) charWidth += 1;
                messagePxSize += charWidth;
            }
        }

        int halvedMessageSize = messagePxSize / 2;
        int toCompensate = CENTER_PX - halvedMessageSize;
        int spaceLength = 4;
        int compensated = 0;
        StringBuilder sb = new StringBuilder();
        while (compensated < toCompensate) {
            sb.append(" ");
            compensated += spaceLength;
        }
        return sb.toString() + text;
    }
}
