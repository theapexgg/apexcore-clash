package gg.theapex.core.managers;

import gg.theapex.core.ApexCore;
import gg.theapex.core.data.RPSGame;
import gg.theapex.core.gui.RPSGameGUI;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Iterator;
import java.util.List;
import java.util.UUID;

public class RPSManager {

    private final ApexCore plugin;
    // Games waiting in the menu
    private final List<RPSGame> activeGames = Collections.synchronizedList(new ArrayList<>());
    // Games currently being played (GUI open)
    private final List<RPSGameGUI> runningGames = Collections.synchronizedList(new ArrayList<>());

    public RPSManager(ApexCore plugin) {
        this.plugin = plugin;
    }

    /* -------------------------------------------------------------------------
       SHUTDOWN LOGIC (CRITICAL FOR DATA SAFETY)
       ------------------------------------------------------------------------- */
    public void shutdown() {
        // 1. Refund all waiting games
        synchronized (activeGames) {
            Iterator<RPSGame> it = activeGames.iterator();
            while (it.hasNext()) {
                RPSGame game = it.next();
                plugin.getEconomyManager().deposit(Bukkit.getOfflinePlayer(game.getCreator()), game.getAmount());
                it.remove();
            }
        }

        // 2. Force refund all active games
        synchronized (runningGames) {
            // Copy list to avoid ConcurrentModificationException during iteration
            List<RPSGameGUI> gamesToRefund = new ArrayList<>(runningGames);
            for (RPSGameGUI gui : gamesToRefund) {
                gui.forceRefund();
            }
            runningGames.clear();
        }
    }

    /* -------------------------------------------------------------------------
       GAME MANAGEMENT
       ------------------------------------------------------------------------- */

    public List<RPSGame> getActiveGames() {
        return activeGames;
    }

    public void registerRunningGame(RPSGameGUI gui) {
        runningGames.add(gui);
    }

    public void unregisterRunningGame(RPSGameGUI gui) {
        runningGames.remove(gui);
    }

    public void createGame(Player player, double amount) {
        // Prevent duplicate games
        synchronized (activeGames) {
            for (RPSGame g : activeGames) {
                if (g.getCreator().equals(player.getUniqueId())) {
                    player.sendMessage(ChatColor.RED + "You already have an active RPS game! Type /rps cancel.");
                    return;
                }
            }
        }

        if (!plugin.getEconomyManager().has(player, amount)) {
            player.sendMessage(ChatColor.RED + "Insufficient funds.");
            return;
        }

        plugin.getEconomyManager().withdraw(player, amount);
        activeGames.add(new RPSGame(player, amount));
        player.sendMessage(ChatColor.GREEN + "Created RPS Game for $" + String.format("%,.0f", amount));

        // Hype Broadcast
        if (amount >= 5000) {
            Bukkit.broadcastMessage(ChatColor.translateAlternateColorCodes('&',
                    "&b&lRPS &8» &b" + player.getName() + " &7started a high-stakes game of &b$" + String.format("%,.0f", amount) + "&7!"));
        }
    }

    public void joinGame(Player challenger, RPSGame game) {
        boolean removed;
        // Atomic remove to prevent double-joining
        synchronized (activeGames) {
            removed = activeGames.remove(game);
        }

        if (!removed) {
            challenger.sendMessage(ChatColor.RED + "Game no longer exists (someone else took it or it was cancelled).");
            return;
        }

        if (game.getCreator().equals(challenger.getUniqueId())) {
            cancelGame(challenger); // Self-join acts as cancel
            return;
        }

        if (!plugin.getEconomyManager().has(challenger, game.getAmount())) {
            challenger.sendMessage(ChatColor.RED + "Insufficient funds.");
            // Add game back to list since join failed
            activeGames.add(game);
            return;
        }

        // Take money
        plugin.getEconomyManager().withdraw(challenger, game.getAmount());

        // Launch Game Logic
        RPSGameGUI gui = new RPSGameGUI(plugin, game, challenger);
        gui.startGame();
    }

    public void cancelGame(Player player) {
        RPSGame target = null;
        synchronized (activeGames) {
            Iterator<RPSGame> it = activeGames.iterator();
            while (it.hasNext()) {
                RPSGame g = it.next();
                if (g.getCreator().equals(player.getUniqueId())) {
                    target = g;
                    it.remove();
                    break;
                }
            }
        }

        if (target != null) {
            plugin.getEconomyManager().deposit(player, target.getAmount());
            player.sendMessage(ChatColor.GREEN + "RPS Cancelled. Money refunded.");
        } else {
            player.sendMessage(ChatColor.RED + "No active game found.");
        }
    }
}
