package gg.theapex.core.commands;

import gg.theapex.core.ApexCore;
import gg.theapex.core.gui.StatsGUI;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

public class StatsCommand implements CommandExecutor {

    private final ApexCore plugin;

    public StatsCommand(ApexCore plugin) {
        this.plugin = plugin;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command cmd, String label, String[] args) {
        // Handle /stats top
        if (args.length > 0 && args[0].equalsIgnoreCase("top")) {
            if (!(sender instanceof Player)) {
                sender.sendMessage(ChatColor.RED + "Only players can view GUI leaderboards.");
                return true;
            }
            plugin.getLeaderboardGUI().openMainMenu((Player) sender);
            return true;
        }

        // Handle /stats [player]
        if (!(sender instanceof Player)) {
            sender.sendMessage(ChatColor.RED + "Console must specify a player.");
            return true;
        }

        Player viewer = (Player) sender;
        Player target;

        if (args.length == 0) {
            target = viewer;
        } else {
            target = Bukkit.getPlayer(args[0]);
            if (target == null) {
                viewer.sendMessage(ChatColor.RED + "Player not found or offline.");
                return true;
            }
        }

        new StatsGUI(plugin).open(viewer, target);
        return true;
    }
}
