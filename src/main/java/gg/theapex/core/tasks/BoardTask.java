package gg.theapex.core.tasks;

import gg.theapex.core.ApexCore;
import gg.theapex.core.classes.Clan;
import gg.theapex.core.data.Outpost;
import gg.theapex.core.data.PlayerData;
import gg.theapex.core.events.GameEvent;
import gg.theapex.core.events.KothEvent;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.entity.Player;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.scoreboard.DisplaySlot;
import org.bukkit.scoreboard.Objective;
import org.bukkit.scoreboard.Scoreboard;
import org.bukkit.scoreboard.Team;

import java.math.RoundingMode;
import java.text.DecimalFormat;
import java.text.SimpleDateFormat;
import java.util.*;

public class BoardTask extends BukkitRunnable {

    private final ApexCore plugin;

    // Formats
    private final DecimalFormat moneyFormat = new DecimalFormat("#,##0.00");
    private static final DecimalFormat shortFormatOneDecimal = new DecimalFormat("#,##0.0");
    private final DecimalFormat kdrFormat = new DecimalFormat("0.00");
    private final SimpleDateFormat dateFormat = new SimpleDateFormat("MMM dd");

    // Colors for flicker-free entries (0-15)
    private final String[] colors = {
            "§0", "§1", "§2", "§3", "§4", "§5", "§6", "§7", "§8", "§9", "§a", "§b", "§c", "§d", "§e", "§f"
    };

    public BoardTask(ApexCore plugin) {
        this.plugin = plugin;
        moneyFormat.setRoundingMode(RoundingMode.DOWN);
        shortFormatOneDecimal.setRoundingMode(RoundingMode.DOWN);
        kdrFormat.setRoundingMode(RoundingMode.DOWN);
    }

    @Override
    public void run() {
        for (Player player : Bukkit.getOnlinePlayers()) {
            try {
                updateBoard(player);
            } catch (Exception e) {
                e.printStackTrace();
            }
        }
    }

    private void updateBoard(Player player) {
        Scoreboard board = player.getScoreboard();

        if (board == null || board.equals(Bukkit.getScoreboardManager().getMainScoreboard())) {
            board = Bukkit.getScoreboardManager().getNewScoreboard();
            player.setScoreboard(board);
        }

        Objective obj = board.getObjective("ApexBoard");
        if (obj == null) {
            obj = board.registerNewObjective("ApexBoard", "dummy");
            obj.setDisplaySlot(DisplaySlot.SIDEBAR);
            obj.setDisplayName(cc("&6&lAPEX"));
        }

        // --- DATA FETCH ---
        PlayerData data = plugin.getPlayerDataManager().getData(player.getUniqueId());
        double balance = plugin.getEconomyManager().getBalance(player);
        int streak = (data != null) ? data.getCurrentStreak() : 0;
        int kills = (data != null) ? data.getKills() : 0;
        int deaths = (data != null) ? data.getDeaths() : 0;
        double kdr = (deaths > 0) ? (double) kills / (double) deaths : kills;

        String dateStr = dateFormat.format(new Date());

        // --- BUILD LINES ---
        List<String> lines = new ArrayList<>();

        // 1. Header/Date
        lines.add(center("&7Season 1 &8|&7 " + dateStr));
        lines.add("&1 "); // Spacer

        // 2. Player Stats
        lines.add("&6&l" + player.getName());
        lines.add("&f &e| &7Balance: &e$" + formatMoneyShort(balance));
        lines.add("&f &e| &7Killstreak: &e" + streak);
        lines.add("&f &e| &7KDR: &e" + kdrFormat.format(kdr));
        lines.add("&2 "); // Spacer

        // 3. Dynamic Center (Event or Clan)
        GameEvent currentEvent = plugin.getEventManager().getCurrentEvent();
        Outpost cappingOutpost = plugin.getOutpostManager().getPlayerCappingOutpost(player);

        if (currentEvent instanceof KothEvent) {
            KothEvent koth = (KothEvent) currentEvent;
            int currentTimer = koth.getTimer();
            int maxTime = koth.getMaxTime();
            if (maxTime <= 0) maxTime = 300;
            // int timeHeld = maxTime - currentTimer;

            // Format time as MM:SS
            String timeStr = String.format("%02d:%02d", currentTimer / 60, currentTimer % 60);

            lines.add("&6&l" + koth.getName() + ":");
            String capper = (koth.getCapper() != null) ? koth.getCapper().getName() : "None";
            lines.add("&f &e| &7Capper: &e" + capper);
            lines.add("&f &e| &7Time: &e" + timeStr);
            // lines.add("&f &e| &8[" + getProgressBar(timeHeld, maxTime) + "&8]");

        } else if (cappingOutpost != null) {
            lines.add("&6&l" + cappingOutpost.getDisplayName() + ":");

            int p = cappingOutpost.getPercentage();
            String bar = getProgressBar(p, 100);

            lines.add("&f &e| &7Capturing");
            lines.add("&f &e| &8[" + bar + "&8]");

        } else {
            // Default: Clan Stats
            Clan clan = plugin.getClanManager().getClanByPlayer(player);
            if (clan != null) {
                lines.add("&6&l" + clan.getName());
                lines.add("&f &e| &7Ranking: &e#" + getClanRank(clan));
                lines.add("&f &e| &7Points: &e" + formatMoneyShort(getClanPoints(clan)));
            } else {
                lines.add("&6&lNo Team:");
                lines.add("&f &e| &7Type &f/clan");
                lines.add("&f &e| &7to create one!");
            }
        }

        // --- FIXED FOOTER ---
        lines.add("&3 "); // spacer

        // Voteparty needs to be centered manually based on estimated length
        String voteStatus = plugin.getVoteManager().getPartyVotes() + "&7/&e50";
        lines.add(center("&r  &7VoteParty &e" + voteStatus));
        lines.add("&4 "); // Bottom margin

        // --- CHANGED ONLY THIS LINE TO USE FLICKER-FREE LOGIC ---
        applyFlickerFree(board, obj, lines);
    }

    /**
     * Replaces old applyLines with flicker-free Team implementation.
     * PRESERVES all your formatting, just changes HOW it is sent to the client.
     */
    private void applyFlickerFree(Scoreboard board, Objective obj, List<String> lines) {
        int score = lines.size();

        for (int i = 0; i < lines.size(); i++) {
            if (i >= 15) break; // Safety Limit

            String rawLine = lines.get(i);
            String coloredLine = cc(rawLine);
            String entry = colors[i] + "§r";

            Team team = board.getTeam("line_" + i);
            if (team == null) {
                team = board.registerNewTeam("line_" + i);
                team.addEntry(entry);
                obj.getScore(entry).setScore(score);
            }
            // Ensure score is always correct
            obj.getScore(entry).setScore(score);

            // Split Logic (16 char limit support)
            String prefix;
            String suffix = "";

            if (coloredLine.length() <= 16) {
                prefix = coloredLine;
            } else {
                // Careful split avoiding broken color codes
                prefix = coloredLine.substring(0, 16);
                String lastColors = ChatColor.getLastColors(prefix);

                if (prefix.endsWith("§") || prefix.endsWith("&")) {
                    prefix = prefix.substring(0, prefix.length() - 1);
                    suffix = coloredLine.substring(15);
                } else {
                    suffix = lastColors + coloredLine.substring(16);
                }

                if (suffix.length() > 16) suffix = suffix.substring(0, 16);
            }

            if (!team.getPrefix().equals(prefix)) team.setPrefix(prefix);
            if (!team.getSuffix().equals(suffix)) team.setSuffix(suffix);

            score--;
        }

        // Cleanup excess lines
        for (int i = lines.size(); i < 16; i++) {
            String entry = colors[i] + "§r";
            board.resetScores(entry);
            Team t = board.getTeam("line_" + i);
            if (t != null) t.unregister();
        }
    }

    // --- HELPERS (EXACTLY AS YOU HAD THEM) ---

    private int getClanPoints(Clan clan) {
        return (int) clan.getPoints();
    }

    private int getClanRank(Clan clan) {
        if (clan == null) return 0;
        // Ensure leaderboard is fresh (ClanManager handles cooldown internally)
        plugin.getClanManager().getTopClans();  // Triggers update if needed
        List<Clan> topClans = plugin.getClanManager().getTopClans();
        for (int i = 0; i < topClans.size(); i++) {
            if (topClans.get(i).getId().equals(clan.getId())) {
                return i + 1;  // 1-based rank
            }
        }
        return 0;  // Unranked
    }

    private String formatMoneyShort(double value) {
        double abs = Math.abs(value);
        if (abs >= 1_000_000_000D) return shortFormatOneDecimal.format(value / 1_000_000_000D) + "b";
        if (abs >= 1_000_000D) return shortFormatOneDecimal.format(value / 1_000_000D) + "m";
        if (abs >= 1_000D) return shortFormatOneDecimal.format(value / 1_000D) + "k";
        return moneyFormat.format(value);
    }


    /**
     * Centers text for a scoreboard.
     * Tuned to 27 for perfect balance.
     */
    private String center(String text) {
        int maxWidth = 26; // Adjusted from 24 -> 27
        int length = ChatColor.stripColor(text).length();
        if (length >= maxWidth) return text;

        int spaces = (maxWidth - length) / 2;
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < spaces; i++) sb.append(" ");
        sb.append(text);
        return sb.toString();
    }

    private String cc(String text) {
        return ChatColor.translateAlternateColorCodes('&', text);
    }

    private String getProgressBar(int current, int max) {
        int totalBars = 15;
        if (max <= 0) max = 1;
        double percentage = (double) current / (double) max;
        percentage = Math.max(0.0, Math.min(1.0, percentage));

        int filledBars = (int) (percentage * totalBars);
        int emptyBars = totalBars - filledBars;
        String symbol = ":";
        return "&a" + repeat(symbol, filledBars) + "&7" + repeat(symbol, emptyBars);
    }

    private String repeat(String s, int count) {
        if (count <= 0) return "";
        StringBuilder sb = new StringBuilder(count * s.length());
        for (int i = 0; i < count; i++) sb.append(s);
        return sb.toString();
    }
}
