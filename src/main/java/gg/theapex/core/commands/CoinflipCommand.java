package gg.theapex.core.commands;

import gg.theapex.core.ApexCore;
import gg.theapex.core.gui.CoinflipGUI;
import gg.theapex.core.gui.CoinflipRollGUI;
import org.bukkit.ChatColor;
import org.bukkit.Sound;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

public class CoinflipCommand implements CommandExecutor {

    private final ApexCore plugin;

    public CoinflipCommand(ApexCore plugin) {
        this.plugin = plugin;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!(sender instanceof Player)) {
            sender.sendMessage(ChatColor.RED + "Only players can use this command!");
            return true;
        }

        Player player = (Player) sender;

        if (args.length == 0) {
            // OPEN GUI
            new CoinflipGUI(plugin).open(player);
            player.playSound(player.getLocation(), Sound.CHEST_OPEN, 1f, 1f);
            return true;
        }

        if (args.length != 2) {
            player.sendMessage(ChatColor.RED + "Usage: /cf <amount> <heads|tails>");
            return true;
        }

        // CREATE GAME
        try {
            double amount = Double.parseDouble(args[0]);
            if (amount < 100 || amount > 1000000) {
                player.sendMessage(ChatColor.RED + "Amount must be between $100 - $1,000,000!");
                return true;
            }

            boolean heads = args[1].equalsIgnoreCase("heads");
            if (!heads && !args[1].equalsIgnoreCase("tails")) {
                player.sendMessage(ChatColor.RED + "Side must be 'heads' or 'tails'!");
                return true;
            }

            plugin.getCoinflipManager().createGame(player, amount, heads);

        } catch (NumberFormatException e) {
            player.sendMessage(ChatColor.RED + "Invalid amount! Use numbers only.");
        }

        return true;
    }
}
