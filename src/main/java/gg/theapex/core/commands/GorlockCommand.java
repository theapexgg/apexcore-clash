package gg.theapex.core.commands;

import gg.theapex.core.ApexCore;
import org.bukkit.ChatColor;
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

        // Public status for the scheduled Juggernaut encounter.
        if (plugin.getBossManager().isActive()) {
            p.sendMessage(ChatColor.translateAlternateColorCodes('&',
                    "&6&lAPEX &8» &4&lThe Juggernaut &8» &aACTIVE"));
            p.sendMessage(ChatColor.translateAlternateColorCodes('&', 
                    "&8» &7Enter the &cWarzone &7and deal damage for rewards."));
        } else {
            p.sendMessage(ChatColor.translateAlternateColorCodes('&', 
                    "&6&lAPEX &8» &4&lThe Juggernaut &8» &7Inactive"));
            p.sendMessage(ChatColor.translateAlternateColorCodes('&', 
                    "&8» &7Scheduled windows: &e14:00 &7and &e20:00 &7daily."));
        }

        return true;
    }
}
