package gg.theapex.core.managers;

import gg.theapex.core.ApexCore;
import gg.theapex.core.data.RPSGame;
import gg.theapex.core.gui.RPSGameGUI; // We will create this next
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.Sound;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.List;

public class RPSManager {

    private final ApexCore plugin;
    private final List<RPSGame> activeGames = new ArrayList<>();

    public RPSManager(ApexCore plugin) {
        this.plugin = plugin;
    }

    public List<RPSGame> getActiveGames() { return activeGames; }

    public void createGame(Player player, double amount) {
        // Prevent Spam
        for (RPSGame g : activeGames) {
            if (g.getCreator().equals(player.getUniqueId())) {
                player.sendMessage(ChatColor.RED + "You already have an active RPS game! /rps cancel");
                return;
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
        if (!activeGames.contains(game)) {
            challenger.sendMessage(ChatColor.RED + "Game no longer exists.");
            return;
        }
        if (game.getCreator().equals(challenger.getUniqueId())) {
            cancelGame(challenger);
            return;
        }
        if (!plugin.getEconomyManager().has(challenger, game.getAmount())) {
            challenger.sendMessage(ChatColor.RED + "Insufficient funds.");
            return;
        }

        plugin.getEconomyManager().withdraw(challenger, game.getAmount());
        activeGames.remove(game);

        // Start the Game Logic
        new RPSGameGUI(plugin, game, challenger).startGame();
    }

    public void cancelGame(Player player) {
        RPSGame target = null;
        for (RPSGame g : activeGames) {
            if (g.getCreator().equals(player.getUniqueId())) {
                target = g;
                break;
            }
        }
        if (target != null) {
            activeGames.remove(target);
            plugin.getEconomyManager().deposit(player, target.getAmount());
            player.sendMessage(ChatColor.GREEN + "RPS Cancelled. Money refunded.");
        } else {
            player.sendMessage(ChatColor.RED + "No active game found.");
        }
    }
}
