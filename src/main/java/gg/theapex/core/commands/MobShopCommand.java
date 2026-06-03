package gg.theapex.core.commands;

import gg.theapex.core.ApexCore;
import gg.theapex.core.gui.MobShopAdminGUI;
import gg.theapex.core.utils.ApexTheme;
import org.bukkit.ChatColor;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

public class MobShopCommand implements CommandExecutor {

    private final ApexCore plugin;

    public MobShopCommand(ApexCore plugin) {
        this.plugin = plugin;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (args.length > 0 && args[0].equalsIgnoreCase("admin")) {
            if (!(sender instanceof Player)) {
                sender.sendMessage(ChatColor.RED + "Only players can use the MobShop editor.");
                return true;
            }
            if (!sender.hasPermission("apex.admin")) {
                sender.sendMessage(ChatColor.RED + "No permission.");
                return true;
            }
            MobShopAdminGUI.openMain((Player) sender);
            return true;
        }

        if (!(sender instanceof Player)) {
            sender.sendMessage(ChatColor.RED + "Only players can use this command.");
            return true;
        }

        if (args.length > 0) {
            Player player = (Player) sender;
            player.sendMessage(ApexTheme.prefix("&7Usage: &f/" + label + " &8| &f/" + label + " admin"));
            return true;
        }

        plugin.getMobCoinManager().openShop((Player) sender);
        return true;
    }
}
