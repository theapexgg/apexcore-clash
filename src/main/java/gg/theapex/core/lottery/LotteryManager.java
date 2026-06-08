package gg.theapex.core.lottery;

import gg.theapex.core.ApexCore;
import gg.theapex.core.utils.ApexTheme;
import gg.theapex.core.utils.ChatUtil;
import org.bukkit.Bukkit;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.scheduler.BukkitRunnable;

import java.text.DecimalFormat;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ThreadLocalRandom;

public class LotteryManager {

    private final ApexCore plugin;

    private final Map<UUID, Integer> ticketsByPlayer = new ConcurrentHashMap<>();
    private final Map<UUID, String> playerNameCache  = new ConcurrentHashMap<>();
    private final Map<UUID, Long>   buyCooldowns     = new ConcurrentHashMap<>();

    private double pot;
    private long drawAtMillis;
    private BukkitRunnable task;
    private final DecimalFormat df = new DecimalFormat("#,###.##");

    private String lastWinnerName   = "None";
    private double lastWinnerAmount = 0.0;

    // -----------------------------------------------------------------------
    // INIT
    // -----------------------------------------------------------------------

    public LotteryManager(ApexCore plugin) {
        this.plugin = plugin;
        this.pot    = plugin.getConfig().getDouble("lottery.starting-pot", 1750);
        scheduleNextDraw();
        startTask();
    }

    private void scheduleNextDraw() {
        long minutes  = plugin.getConfig().getLong("lottery.interval-minutes", 144);
        drawAtMillis  = System.currentTimeMillis() + (minutes * 60 * 1000L);
    }

    // -----------------------------------------------------------------------
    // TASK
    // -----------------------------------------------------------------------

    private void startTask() {
        if (task != null) task.cancel();

        task = new BukkitRunnable() {
            @Override
            public void run() {
                if (!plugin.getConfig().getBoolean("lottery.enabled", true)) { cancel(); return; }

                long timeLeft   = drawAtMillis - System.currentTimeMillis();
                if (timeLeft <= 0) { drawWinner(); return; }

                long secondsLeft = timeLeft / 1000L;

                if (secondsLeft == 900 || secondsLeft == 600 || secondsLeft == 300 || secondsLeft == 60) {
                    announcePotStatus(secondsLeft);
                } else if (secondsLeft == 30 || secondsLeft == 10) {
                    if (secondsLeft <= 5) playSoundGlobally(Sound.CLICK, 1f, 1f);
                    announceCountdown(secondsLeft);
                }
            }
        };
        task.runTaskTimer(plugin, 0L, 20L);
    }

    // -----------------------------------------------------------------------
    // ANNOUNCEMENTS
    // -----------------------------------------------------------------------

    /**
     * Full pot-status announcement (15m / 10m / 5m / 1m marks).
     * Blank lines separate blocks; no strikethrough borders.
     */
    private void announcePotStatus(long secondsLeft) {
        String timeStr;
        if (secondsLeft >= 60) {
            long minutesLeft = secondsLeft / 60;
            timeStr = minutesLeft + " minute" + (minutesLeft == 1 ? "" : "s");
        } else {
            timeStr = secondsLeft + "s";
        }
        int totalTickets = getTotalTickets();

        ApexTheme.announce(
                "&6&lLottery &8— &eDraw Soon",
                "&7Draw in &f" + timeStr + " &8» &7Pot &a$" + df.format(pot),
                "&7Entries &8» &f" + totalTickets + " &7ticket" + (totalTickets == 1 ? "" : "s")
                        + "  &8·  &eRun /lottery to buy"
        );
    }

    /**
     * Compact countdown (30s and 10s–1s). Blank lines only — no border rails.
     */
    private void announceCountdown(long secondsLeft) {
        int totalTickets = getTotalTickets();

        ApexTheme.announce(
                "&6&lLottery &8— &c" + secondsLeft + "s remaining",
                "&7Pot &a$" + df.format(pot) + " &8» &f" + totalTickets + " &7entries"
        );
    }

    /**
     * Winner announcement. Blank lines separate blocks; no strikethrough borders.
     */
    private void announceWinner(String winnerName, double prize, int winnerTickets, int totalTickets) {
        double chancePercent = (double) winnerTickets / totalTickets * 100.0;

        ApexTheme.announce(
                "&6&lLottery &8— &aWinner",
                "&f" + winnerName + " &7won &a$" + df.format(prize),
                "&7Odds &f" + String.format("%.1f", chancePercent) + "% &8· &f" + winnerTickets
                        + "&7/&f" + totalTickets + " &7tickets"
        );
    }

    /**
     * No entries — pot rolls over. Blank lines only — no border rails.
     */
    private void announceRollover() {
        ApexTheme.announce(
                "&6&lLottery &8— &cNo Entries",
                "&7Pot rolls over to &a$" + df.format(pot)
        );
    }

    // -----------------------------------------------------------------------
    // BUY TICKETS
    // -----------------------------------------------------------------------

    public void buyTickets(Player p, int requested) {
        UUID uuid = p.getUniqueId();

        long now = System.currentTimeMillis();
        if (buyCooldowns.getOrDefault(uuid, 0L) > now) return;
        buyCooldowns.put(uuid, now + 500L);

        int maxTickets     = getMaxTicketsPerPlayer();
        int currentTickets = getTicketsBought(uuid);
        int remaining      = maxTickets - currentTickets;

        if (remaining <= 0) {
            p.sendMessage(ChatUtil.color("&6&lLottery &8» &cTicket cap reached &8(&f" + maxTickets + "&8)."));
            p.playSound(p.getLocation(), Sound.VILLAGER_NO, 1f, 1f);
            return;
        }

        int toBuy       = Math.min(requested, remaining);
        double priceEach = getTicketPrice();
        double totalCost = priceEach * toBuy;

        if (!plugin.getEconomyManager().has(p, totalCost)) {
            p.sendMessage(ChatUtil.color("&6&lLottery &8» &cInsufficient funds. &7Need &a$" + df.format(totalCost)
                    + " &7for &f" + toBuy + " &7ticket" + (toBuy == 1 ? "" : "s") + "&7."));
            p.playSound(p.getLocation(), Sound.VILLAGER_NO, 1f, 1f);
            return;
        }

        plugin.getEconomyManager().withdraw(p, totalCost);
        playerNameCache.put(uuid, p.getName());
        ticketsByPlayer.merge(uuid, toBuy, Integer::sum);
        pot += totalCost;

        // Compact personal confirmation — no broadcast spam on buy
        p.sendMessage(ChatUtil.color("&6&lLottery &8» &aPurchased &f" + toBuy + " &7ticket"
                + (toBuy == 1 ? "" : "s") + " for &a$" + df.format(totalCost) + "&7."));
        p.sendMessage(ChatUtil.color("&8» &7Your tickets &f" + getTicketsBought(uuid) + "&7/&f" + maxTickets
                + " &8· &7Pot &a$" + df.format(pot)));
        p.playSound(p.getLocation(), Sound.NOTE_PLING, 1f, 1.5f);
    }

    // -----------------------------------------------------------------------
    // DRAW
    // -----------------------------------------------------------------------

    public void drawWinner() {
        int totalTickets = getTotalTickets();

        if (totalTickets <= 0) {
            announceRollover();
            scheduleNextDraw();
            startTask();
            return;
        }

        int  winningTicket = ThreadLocalRandom.current().nextInt(totalTickets) + 1;
        UUID winnerUUID    = null;
        int  cumulative    = 0;

        for (Map.Entry<UUID, Integer> entry : ticketsByPlayer.entrySet()) {
            cumulative += entry.getValue();
            if (cumulative >= winningTicket) {
                winnerUUID = entry.getKey();
                break;
            }
        }

        if (winnerUUID != null) {
            String winnerName    = playerNameCache.getOrDefault(winnerUUID, "Unknown");
            int    winnerTickets = ticketsByPlayer.get(winnerUUID);

            lastWinnerName   = winnerName;
            lastWinnerAmount = pot;

            plugin.getEconomyManager().deposit(Bukkit.getOfflinePlayer(winnerUUID), pot, true);
            announceWinner(winnerName, pot, winnerTickets, totalTickets);
            playSoundGlobally(Sound.LEVEL_UP, 1f, 0.8f);
        } else {
            // Safety fallback — should never hit
            announceRollover();
        }

        ticketsByPlayer.clear();
        playerNameCache.clear();
        pot = plugin.getConfig().getDouble("lottery.starting-pot", 1750);
        scheduleNextDraw();
        startTask();
    }

    // -----------------------------------------------------------------------
    // HELPERS
    // -----------------------------------------------------------------------

    private void broadcast(String message) {
        Bukkit.broadcastMessage(message);
    }

    private void playSoundGlobally(Sound sound, float volume, float pitch) {
        for (Player p : Bukkit.getOnlinePlayers()) p.playSound(p.getLocation(), sound, volume, pitch);
    }

    // -----------------------------------------------------------------------
    // PUBLIC API
    // -----------------------------------------------------------------------

    public int    getMaxTicketsPerPlayer() { return plugin.getConfig().getInt("lottery.max-tickets-per-player", 50); }
    public double getTicketPrice()         { return plugin.getConfig().getDouble("lottery.ticket-price", 500.0); }
    public int    getTicketsBought(UUID u) { return ticketsByPlayer.getOrDefault(u, 0); }
    public double getPot()                 { return pot; }
    public int    getTotalTickets()        { return ticketsByPlayer.values().stream().mapToInt(Integer::intValue).sum(); }
    public long   getNextDrawMillis()      { return drawAtMillis; }
    public String getLastWinnerName()      { return lastWinnerName; }
    public double getLastWinnerAmount()    { return lastWinnerAmount; }
    public void   shutdown()               { if (task != null) task.cancel(); }

    /** Clears ticket state and pot after a map season reset (no economy refunds). */
    public void resetForMapSeason() {
        ticketsByPlayer.clear();
        playerNameCache.clear();
        buyCooldowns.clear();
        pot = plugin.getConfig().getDouble("lottery.starting-pot", 1750);
        lastWinnerName = "None";
        lastWinnerAmount = 0.0;
        scheduleNextDraw();
    }
}