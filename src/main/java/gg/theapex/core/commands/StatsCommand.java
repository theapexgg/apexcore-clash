package gg.theapex.core.commands;

import gg.theapex.core.ApexCore;
import gg.theapex.core.gui.StatsGUI;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.OfflinePlayer;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

import java.util.UUID;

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
        OfflinePlayer target;

        if (args.length == 0) {
            target = viewer;
        } else {
            Player online = Bukkit.getPlayerExact(args[0]);
            if (online != null) {
                target = online;
            } else {
                UUID uuid = plugin.getPlayerDataManager().resolveStoredUuidByName(args[0]);
                if (uuid == null) {
                    viewer.sendMessage(ChatColor.RED + "No player data found for " + args[0] + ".");
                    return true;
                }
                target = Bukkit.getOfflinePlayer(uuid);
            }
        }

        new StatsGUI(plugin).open(viewer, target);
        return true;
    }
}
