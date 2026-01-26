package gg.theapex.core.managers;

import gg.theapex.core.ApexCore;
import gg.theapex.core.data.CoinflipGame;
import gg.theapex.core.gui.CoinflipGUI;
import gg.theapex.core.gui.CoinflipRollGUI;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;

public class CoinflipManager {

    private final ApexCore plugin;
    private final List<CoinflipGame> activeGames = new ArrayList<>();

    public CoinflipManager(ApexCore plugin) {
        this.plugin = plugin;
    }

    public List<CoinflipGame> getActiveGames() {
        return activeGames;
    }

    /**
     * CRITICAL: Call this in ApexCore.onDisable() to prevent money deletion!
     */
    public void disable() {
        if (activeGames.isEmpty()) return;

        plugin.getLogger().info("Refunding " + activeGames.size() + " active coinflips...");

        // Use Iterator to safely remove while looping
        Iterator<CoinflipGame> it = activeGames.iterator();
        while (it.hasNext()) {
            CoinflipGame game = it.next();
            plugin.getEconomyManager().deposit(Bukkit.getOfflinePlayer(game.getCreator()), game.getAmount());
            it.remove();
        }
    }

    public void createGame(Player player, double amount, boolean heads) {
        if (activeGames.stream().anyMatch(g -> g.getCreator().equals(player.getUniqueId()))) {
            player.sendMessage(ChatColor.RED + "You already have an active bet!");
            return;
        }

        if (!plugin.getEconomyManager().has(player, amount)) {
            player.sendMessage(ChatColor.RED + "Insufficient funds!");
            return;
        }

        plugin.getEconomyManager().withdraw(player, amount);
        CoinflipGame game = new CoinflipGame(player, amount, heads);
        activeGames.add(game);

        player.sendMessage(ChatColor.GREEN + "Coinflip created for $" + String.format("%,.0f", amount));

        // HIGH STAKES ANNOUNCEMENT (Creation)
        if (amount >= 10000) {
            Bukkit.broadcastMessage(ChatColor.translateAlternateColorCodes('&',
                    "&6&lHIGH ROLLER! &e" + player.getName() + " &7created a &a$" + String.format("%,.0f", amount) + " &7coinflip!"));
        }

        refreshAllGUIs();
    }

    public void joinGame(Player challenger, CoinflipGame game) {
        if (!activeGames.contains(game)) return;

        if (game.getCreator().equals(challenger.getUniqueId())) {
            cancelGame(game);
            return;
        }

        if (!plugin.getEconomyManager().has(challenger, game.getAmount())) {
            challenger.sendMessage(ChatColor.RED + "Insufficient funds!");
            return;
        }

        Player creator = Bukkit.getPlayer(game.getCreator());
        if (creator == null || !creator.isOnline()) {
            activeGames.remove(game);
            plugin.getEconomyManager().deposit(Bukkit.getOfflinePlayer(game.getCreator()), game.getAmount());
            challenger.sendMessage(ChatColor.RED + "Creator is offline. Game removed.");
            return;
        }

        // Execute Join
        plugin.getEconomyManager().withdraw(challenger, game.getAmount());

        // Start Intense Animation
        new CoinflipRollGUI(plugin, game, challenger).start();

        activeGames.remove(game);
        refreshAllGUIs();
    }

    public void cancelGame(CoinflipGame game) {
        if (!activeGames.contains(game)) return;

        activeGames.remove(game);
        plugin.getEconomyManager().deposit(Bukkit.getOfflinePlayer(game.getCreator()), game.getAmount());

        Player p = Bukkit.getPlayer(game.getCreator());
        if (p != null) {
            p.sendMessage(ChatColor.YELLOW + "Coinflip cancelled. Refunded $" + String.format("%,.0f", game.getAmount()));
        }

        refreshAllGUIs();
    }

    private void refreshAllGUIs() {
        for (Player p : Bukkit.getOnlinePlayers()) {
            if (p.getOpenInventory() != null && p.getOpenInventory().getTitle().equals(CoinflipGUI.TITLE)) {
                new CoinflipGUI(plugin).open(p);
            }
        }
    }
}
