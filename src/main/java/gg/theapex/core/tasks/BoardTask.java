package gg.theapex.core.tasks;

import gg.theapex.core.ApexCore;
import gg.theapex.core.data.Clan;
import gg.theapex.core.data.Outpost;
import gg.theapex.core.data.PlayerData;
import gg.theapex.core.events.GameEvent;
import gg.theapex.core.events.KothEvent;
import gg.theapex.core.events.OITCEvent;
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
import java.util.concurrent.ConcurrentHashMap;

public class BoardTask extends BukkitRunnable {

    private final ApexCore plugin;

    private final DecimalFormat moneyFormat = new DecimalFormat("#,##0.00");
    private static final ThreadLocal<DecimalFormat> SHORT_FORMAT = ThreadLocal.withInitial(() -> {
        DecimalFormat df = new DecimalFormat("#,##0.0");
        df.setRoundingMode(RoundingMode.DOWN);
        return df;
    });
    private final DecimalFormat kdrFormat = new DecimalFormat("0.00");
    private final SimpleDateFormat dateFormat = new SimpleDateFormat("MMM dd");

    private final String[] colors = {
            "§0", "§1", "§2", "§3", "§4", "§5", "§6", "§7", "§8", "§9", "§a", "§b", "§c", "§d", "§e", "§f"
    };

    // Cached per-tick snapshots to guarantee thread safety and stop tick-time spikes
    private volatile List<Clan> topClansSnapshot;
    private volatile Map<String, Integer> clanRankMap = new ConcurrentHashMap<>();
    private volatile KothEvent currentEventSnapshot;

    public BoardTask(ApexCore plugin) {
        this.plugin = plugin;
        moneyFormat.setRoundingMode(RoundingMode.DOWN);
        kdrFormat.setRoundingMode(RoundingMode.DOWN);
        this.topClansSnapshot = new ArrayList<>();
        this.clanRankMap = new ConcurrentHashMap<>();
    }

    @Override
    public void run() {
        // Build thread-safe snapshots precisely once per tick
        List<Clan> allTop = plugin.getClanManager().getTopClans();
        topClansSnapshot = allTop != null ? allTop.subList(0, Math.min(10, allTop.size())) : new ArrayList<>();
        clanRankMap = buildRankMap(topClansSnapshot);
        currentEventSnapshot = plugin.getKothManager().getActiveKoth();

        for (Player player : Bukkit.getOnlinePlayers()) {
            try {
                updateBoard(player);
            } catch (Exception e) {
                plugin.getLogger().warning("Error updating scoreboard for " + player.getName() + ": " + e.getMessage());
            }
        }
    }

    private Map<String, Integer> buildRankMap(List<Clan> topClans) {
        Map<String, Integer> ranks = new ConcurrentHashMap<>(topClans.size());
        for (int i = 0; i < topClans.size(); i++) {
            ranks.put(topClans.get(i).getId(), i + 1);
        }
        return ranks;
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

        PlayerData data = plugin.getPlayerDataManager().getData(player.getUniqueId());
        double balance = plugin.getEconomyManager().getBalance(player);
        int streak = (data != null) ? data.getCurrentStreak() : 0;
        int kills = (data != null) ? data.getKills() : 0;
        int deaths = (data != null) ? data.getDeaths() : 0;
        int assists = (data != null) ? data.getAssists() : 0;
        double kdr = (deaths > 0) ? (double) kills / (double) deaths : kills;

        String dateStr = dateFormat.format(new Date());

        List<String> lines = new ArrayList<>();

        lines.add(center("&7Season 2 &8|&7 " + dateStr));
        lines.add("&1 ");

        lines.add("&6&l" + player.getName());
        lines.add("&f &e┃ &7Kills: &e" + kills);
        lines.add("&f &e┃ &7Deaths: &e" + deaths);
        lines.add("&f &e┃ &7KDR: &e" + kdrFormat.format(kdr));
        lines.add("&f &e┃ &7Killstreak: &e" + streak);
        lines.add("&f &e┃ &7Assists: &e" + assists);
        lines.add("&f &e┃ &7Balance: &e$" + formatMoneyShort(balance));
        lines.add("&2 ");

        Outpost cappingOutpost = plugin.getOutpostManager().getPlayerCappingOutpost(player);

        // ── Hardpoint event (highest priority) ────────────────────────────────
        boolean specialEventShown = false;
        if (plugin.getHardpointManager() != null && plugin.getHardpointManager().isActive()) {
            String[] hpLines = plugin.getHardpointManager().getScoreboardLines();
            if (hpLines != null) {
                for (String hpLine : hpLines) lines.add(hpLine);
                specialEventShown = true;
            }
        }

        // ── Boss event (second priority) ──────────────────────────────────────
        if (!specialEventShown && plugin.getBossManager() != null && plugin.getBossManager().isActive()) {
            String bossLine = plugin.getBossManager().getScoreboardLine();
            if (bossLine != null) {
                String[] bossParts = bossLine.split("\\|", 2);
                String tierName = plugin.getBossManager().getActiveTierName();
                lines.add(tierName != null ? tierName : "&6&lBoss");
                lines.add("&8| &7Health: " + bossParts[0]);
                if (bossParts.length > 1) {
                    lines.add("&8| " + bossParts[1]);
                }
                specialEventShown = true;
            }
        }

        // ── OITC mini-game leaderboard (shown while player is in the event) ──────
        if (!specialEventShown && plugin.getEventManager() != null
                && plugin.getEventManager().getCurrentEvent() instanceof OITCEvent
                && plugin.getEventManager().isPlayerInEvent(player)) {
            OITCEvent oitc = (OITCEvent) plugin.getEventManager().getCurrentEvent();
            addOitcScoreboardLeaderboard(lines, player, oitc);
            specialEventShown = true;
        }

        // KoTH / Conquest sidebar (hides clan block below to keep the board short)
        boolean kothSidebar = false;
        if (!specialEventShown && currentEventSnapshot != null && currentEventSnapshot.getState() == GameEvent.GameState.RUNNING) {
            addKothScoreboardLeaderboard(lines, currentEventSnapshot);
            kothSidebar = true;

        } else if (!specialEventShown) {
            String[] kotlLines = plugin.getKingOfTheLadderManager().getSidebarLines(player);
            if (kotlLines != null) {
                for (String kotlLine : kotlLines) {
                    lines.add(kotlLine);
                }
                specialEventShown = true;
            }
        }

        if (!specialEventShown && cappingOutpost != null) {

            lines.add("&6&l" + cappingOutpost.getDisplayName());
            String bar = getProgressBar(cappingOutpost.getPercentage(), 100);
            lines.add("&f &e┃ &7Capturing");
            lines.add("&f &e┃ &8[" + bar + "&8]");

        } else if (!specialEventShown && !kothSidebar) {
            Clan clan = plugin.getClanManager().getClanByPlayer(player);
            if (clan != null) {
                String clanColor = clan.getNametagColorCode() != null ? "&" + clan.getNametagColorCode() : "&6";
                lines.add(clanColor + "&l" + clan.getName());
                Integer rank = clanRankMap.get(clan.getId());
                lines.add("&f &e┃ &7Ranking: &e#" + (rank != null ? rank : "?"));
                lines.add("&f &e┃ &7Points: &e" + formatMoneyShort(clan.getPoints()));
            } else {
                lines.add("&6No Team");
                lines.add("&f &e┃ &7Type &f/clan");
                lines.add("&f &e┃ &7to create one!");
            }
        }

        lines.add("&3 ");
        String voteStatus = plugin.getVoteManager().getPartyVotes() + "&7/&e50";
        lines.add(center("&r&7VoteParty &e" + voteStatus));
        lines.add("&4 ");

        applyFlickerFree(board, obj, lines);
    }

    private void applyFlickerFree(Scoreboard board, Objective obj, List<String> lines) {
        Set<String> activeEntries = new HashSet<>();

        for (int i = 0; i < 15; i++) {
            int score = lines.size() - i;
            String entry = colors[i] + "§r";

            if (i < lines.size()) {
                activeEntries.add(entry);
                String coloredLine = cc(lines.get(i));
                Team team = board.getTeam("line_" + i);
                if (team == null) {
                    team = board.registerNewTeam("line_" + i);
                }

                if (!team.hasEntry(entry)) {
                    team.addEntry(entry);
                }

                String prefix;
                String suffix = "";

                if (coloredLine.length() <= 16) {
                    prefix = coloredLine;
                } else {
                    int splitIndex = 16;
                    if (coloredLine.charAt(15) == '§') {
                        splitIndex = 15;
                    }
                    prefix = coloredLine.substring(0, splitIndex);
                    String lastColors = ChatColor.getLastColors(prefix);
                    suffix = (lastColors.isEmpty() ? "§f" : lastColors) + coloredLine.substring(splitIndex);

                    if (suffix.length() > 16) {
                        suffix = suffix.substring(0, 16);
                    }
                }

                team.setPrefix(prefix);
                team.setSuffix(suffix);
                obj.getScore(entry).setScore(score);
            } else {
                // Instantly clear scores that fall outside the active line count
                board.resetScores(entry);
            }
        }

        // Active memory leak prevention: Purge dynamically spawned teams that are no longer used
        for (Team team : board.getTeams()) {
            if (!team.getName().startsWith("line_")) continue;
            boolean inUse = false;
            for (String e : team.getEntries()) {
                if (activeEntries.contains(e)) {
                    inUse = true;
                    break;
                }
            }
            if (!inUse) {
                for (String e : team.getEntries()) {
                    board.resetScores(e);
                }
                team.unregister();
            }
        }
    }

    private String formatMoneyShort(double value) {
        DecimalFormat df = SHORT_FORMAT.get();
        double abs = Math.abs(value);
        if (abs >= 1_000_000_000D) return df.format(value / 1_000_000_000D) + "b";
        if (abs >= 1_000_000D) return df.format(value / 1_000_000D) + "m";
        if (abs >= 1_000D) return df.format(value / 1_000D) + "k";
        return moneyFormat.format(value);
    }

    private String center(String text) {
        int maxWidth = 26;
        int length = ChatColor.stripColor(cc(text)).length();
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
        int totalBars = 12;
        if (max <= 0) max = 1;
        double percentage = (double) current / (double) max;
        percentage = Math.max(0.0, Math.min(1.0, percentage));
        int filledBars = (int) (percentage * totalBars);
        int emptyBars = totalBars - filledBars;
        return "&a" + repeat(":", filledBars) + "&7" + repeat(":", emptyBars);
    }

    private String repeat(String s, int count) {
        if (count <= 0) return "";
        StringBuilder sb = new StringBuilder(count * s.length());
        for (int i = 0; i < count; i++) sb.append(s);
        return sb.toString();
    }

    /**
     * Active KoTH / Conquest sidebar: header + top 3 by cumulative hold time (mm:ss).
     */
    private void addKothScoreboardLeaderboard(List<String> lines, KothEvent koth) {
        final Map<String, Integer> held;
        final Map<String, String> names;
        final String title;
        if (koth.getType() == KothEvent.KothType.STANDARD) {
            title = "&6&lKoTH";
            held = koth.getKothTimeHeld();
            names = koth.getKothClanNames();
        } else {
            title = "&5&lCONQUEST";
            held = koth.getConquestTimeHeld();
            names = koth.getConquestClanNames();
        }
        lines.add(title);

        List<Map.Entry<String, Integer>> sorted = new ArrayList<>(held.entrySet());
        sorted.sort((a, b) -> Integer.compare(b.getValue(), a.getValue()));

        for (int i = 0; i < 3; i++) {
            if (i < sorted.size()) {
                Map.Entry<String, Integer> e = sorted.get(i);
                String nm = names.getOrDefault(e.getKey(), "???");
                lines.add("&e#" + (i + 1) + " &6" + nm + " &7(" + kothMmSs(e.getValue()) + ")");
            } else {
                lines.add("&7#" + (i + 1) + " &8--- &7(" + kothMmSs(0) + ")");
            }
        }
    }

    private static String kothMmSs(int totalSeconds) {
        int s = Math.max(0, totalSeconds);
        return String.format("%02d:%02d", s / 60, s % 60);
    }

    private void addOitcScoreboardLeaderboard(List<String> lines, Player viewer, OITCEvent oitc) {
        lines.add("&e&lOITC &8| &7First to &c" + oitc.getTargetKills());
        java.util.Map<java.util.UUID, Integer> snapshot = oitc.getKillSnapshot();
        java.util.List<java.util.Map.Entry<java.util.UUID, Integer>> sorted = new java.util.ArrayList<>(snapshot.entrySet());
        sorted.sort((a, b) -> Integer.compare(b.getValue(), a.getValue()));
        for (int i = 0; i < Math.min(3, sorted.size()); i++) {
            java.util.Map.Entry<java.util.UUID, Integer> e = sorted.get(i);
            Player p = Bukkit.getPlayer(e.getKey());
            String name = p != null ? p.getName() : "?";
            String prefix = e.getKey().equals(viewer.getUniqueId()) ? "&e" : "&7";
            lines.add("&8#" + (i + 1) + " " + prefix + name + " &8- &c" + e.getValue());
        }
        int myKills = snapshot.getOrDefault(viewer.getUniqueId(), 0);
        lines.add("&7Your kills: &e" + myKills + "&8/" + oitc.getTargetKills());
    }
}
