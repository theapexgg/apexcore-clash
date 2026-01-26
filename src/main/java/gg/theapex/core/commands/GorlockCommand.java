package gg.theapex.core.commands;

import gg.theapex.core.ApexCore;
import org.bukkit.ChatColor;
import org.bukkit.Location;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

public class GorlockCommand implements CommandExecutor {
    private final ApexCore plugin;

    public GorlockCommand(ApexCore plugin) {
        this.plugin = plugin;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!(sender instanceof Player)) {
            sender.sendMessage("§cOnly players.");
            return true;
        }

        Player p = (Player) sender;

        // Status Logic
        if (plugin.getDtbManager().isActive()) {
            p.sendMessage(ChatColor.translateAlternateColorCodes('&',
                    "&c&lBOSS &8» &7Gorlock is &aACTIVE &7He is fighting under spawn"));
            p.sendMessage(ChatColor.translateAlternateColorCodes('&', "&cFight him to claim rewards!"));
        } else {
            p.sendMessage(ChatColor.translateAlternateColorCodes('&', "&c&lBOSS &8» &7No active boss event."));
            // You can add your "Next Event" countdown code here if you have the list of times
        }

        return true;
    }
}
