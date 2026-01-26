package gg.theapex.core.lottery;

import gg.theapex.core.ApexCore;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.entity.Player;
import org.bukkit.scheduler.BukkitRunnable;

import java.text.DecimalFormat;
import java.util.*;

public class LotteryManager {

    private final ApexCore plugin;
    private final Map<UUID, Integer> ticketsByPlayer;
    private double pot;
    private long drawAtMillis;
    private BukkitRunnable task;
    private final Random random;
    private final DecimalFormat df = new DecimalFormat("#,###.##");

    public LotteryManager(ApexCore plugin) {
        this.plugin = plugin;
        this.ticketsByPlayer = new HashMap<>();
        this.random = new Random();
        this.pot = plugin.getConfig().getDouble("lottery.starting-pot", 500);

        // Schedule next draw and start main task
        scheduleNextDraw();
        startTask();
    }

    private void scheduleNextDraw() {
        long minutes = plugin.getConfig().getLong("lottery.interval-minutes", 50);
        this.drawAtMillis = System.currentTimeMillis() + (minutes * 60 * 1000L);
    }

    private void startTask() {
        if (task != null) {
            task.cancel();
        }

        task = new BukkitRunnable() {
            @Override
            public void run() {
                if (!plugin.getConfig().getBoolean("lottery.enabled", true)) {
                    cancel();
                    return;
                }

                long timeLeft = drawAtMillis - System.currentTimeMillis();
                if (timeLeft <= 0) {
                    drawWinner();
                    return;
                }

                long secondsLeft = timeLeft / 1000L;

                // Pot broadcast every 7.5 minutes (450 seconds)
                long intervalSeconds = 450L;
                if ((drawAtMillis - timeLeft) / 1000L % intervalSeconds == 0 && timeLeft % 1000 < 50) {
                    broadcastPotStatus();
                }

                // Countdown broadcasts
                int countdownStart = plugin.getConfig().getInt("lottery.countdown-seconds", 30);
                if (secondsLeft <= countdownStart && timeLeft % 1000 < 50) {
                    if (secondsLeft == 30 || secondsLeft == 10 || secondsLeft <= 5) {
                        String msg = plugin.getConfig().getString("lottery.messages.draw-in", "&eDraw in %time%s!")
                                .replace("%time%", String.valueOf(secondsLeft));
                        broadcast(msg);
                    }
                }
            }
        };
        task.runTaskTimer(plugin, 0L, 20L); // Every second (20 ticks)
    }

    private void broadcastPotStatus() {
        double ticketPrice = getTicketPrice();
        String msg = plugin.getConfig().getString("lottery.messages.pot-status",
                        "&6&lLOTTERY &8» &eCURRENT POT IS &a$%pot% &7• &eBuy tickets &a/lottery")
                .replace("%pot%", df.format(pot))
                .replace("%ticket_price%", df.format(ticketPrice));
        Bukkit.broadcastMessage(ChatColor.translateAlternateColorCodes('&', msg));
    }

    // ==========================================
    //           CORE BUY LOGIC
    // ==========================================

    public void buyTickets(Player p, int requested) {
        if (requested <= 0) return;

        int maxTickets = getMaxTicketsPerPlayer();
        if (maxTickets <= 0) maxTickets = 50; // Fail-safe

        int currentTickets = getTicketsBought(p.getUniqueId());
        int remaining = maxTickets - currentTickets;

        if (remaining <= 0) {
            p.sendMessage(ChatColor.RED + "You reached the max of " + maxTickets + " tickets.");
            return;
        }

        int toBuy = Math.min(requested, remaining);
        double priceEach = getTicketPrice();
        double totalCost = priceEach * toBuy;

        if (!plugin.getEconomyManager().has(p, totalCost)) {
            p.sendMessage(ChatColor.RED + "Not enough money. Cost: $" + df.format(totalCost));
            return;
        }

        // Atomic transaction
        plugin.getEconomyManager().withdraw(p, totalCost);
        addTickets(p.getUniqueId(), toBuy);
        pot += totalCost;

        p.sendMessage(ChatColor.GREEN + "Bought " + toBuy + " ticket(s) for $" + df.format(totalCost) + ".");
        p.sendMessage(ChatColor.YELLOW + "Pot is now $" + df.format(pot) + "!");

        if (toBuy < requested) {
            p.sendMessage(ChatColor.YELLOW + "Hit limit! Bought " + toBuy + " more.");
        }
    }

    public void drawWinner() {
        int totalTickets = getTotalTickets();

        if (totalTickets <= 0) {
            String msg = plugin.getConfig().getString("lottery.messages.rollover", "&cNo winners! Pot rolls over to $%amount%")
                    .replace("%amount%", df.format(pot));
            broadcast(msg);
            scheduleNextDraw();
            startTask();
            return;
        }

        // Weighted random selection (1-based indexing)
        int winningTicket = random.nextInt(totalTickets) + 1;
        UUID winnerUUID = null;
        int cumulative = 0;

        for (Map.Entry<UUID, Integer> entry : ticketsByPlayer.entrySet()) {
            cumulative += entry.getValue();
            if (cumulative >= winningTicket) {
                winnerUUID = entry.getKey();
                break;
            }
        }

        if (winnerUUID != null) {
            Player winnerPlayer = Bukkit.getPlayer(winnerUUID);
            String winnerName = (winnerPlayer != null ? winnerPlayer : Bukkit.getOfflinePlayer(winnerUUID)).getName();

            int winnerTickets = ticketsByPlayer.get(winnerUUID);
            double chancePercent = (double) winnerTickets / totalTickets * 100.0;

            String msg = plugin.getConfig().getString("lottery.messages.winner",
                            "&6&lWINNER! &e%player% &6won &a$%amount% &7(%chance%%% chance)")
                    .replace("%player%", winnerName)
                    .replace("%amount%", df.format(pot))
                    .replace("%chance%", String.format("%.1f", chancePercent));

            broadcast(msg);
            plugin.getEconomyManager().deposit(Bukkit.getOfflinePlayer(winnerUUID), pot);
        }

        // Reset for next round
        ticketsByPlayer.clear();
        pot = plugin.getConfig().getDouble("lottery.starting-pot", 500);
        scheduleNextDraw();
        startTask();
    }

    private void broadcast(String msg) {
        String prefix = plugin.getConfig().getString("lottery.messages.prefix", "&6&lLOTTERY&8 &8» &r");
        Bukkit.broadcastMessage(ChatColor.translateAlternateColorCodes('&', prefix + msg));
    }

    // ==========================================
    //           GETTERS & HELPERS
    // ==========================================

    public int getMaxTicketsPerPlayer() {
        return plugin.getConfig().getInt("lottery.max-tickets-per-player", 50);
    }

    public int getTicketsBought(UUID uuid) {
        return ticketsByPlayer.getOrDefault(uuid, 0);
    }

    public double getTicketPrice() {
        return plugin.getConfig().getDouble("lottery.ticket-price", 100.0);
    }

    public void addTickets(UUID uuid, int amount) {
        ticketsByPlayer.merge(uuid, amount, Integer::sum);
    }

    public double getPot() {
        return pot;
    }

    public int getPlayerTickets(UUID uuid) {
        return getTicketsBought(uuid);
    }

    public int getTotalTickets() {
        return ticketsByPlayer.values().stream().mapToInt(Integer::intValue).sum();
    }

    public long getNextDrawMillis() {
        return drawAtMillis;
    }

    public void shutdown() {
        if (task != null) {
            task.cancel();
        }
    }
}
