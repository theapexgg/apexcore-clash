package gg.theapex.core.commands;

import gg.theapex.core.ApexCore;
import gg.theapex.core.managers.StarMerchantManager;
import org.bukkit.ChatColor;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

public class StarMerchantCommand implements CommandExecutor {

    private final ApexCore plugin;

    public StarMerchantCommand(ApexCore plugin) {
        this.plugin = plugin;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command cmd, String label, String[] args) {
        if (!(sender instanceof Player)) {
            sender.sendMessage(ChatColor.RED + "Only players can use this command.");
            return true;
        }

        Player p = (Player) sender;
        StarMerchantManager manager = plugin.getStarMerchantManager();

        // Admin Management: Spawn/Set Location
        if (args.length > 0 && args[0].equalsIgnoreCase("spawn")) {
            if (!p.hasPermission("apex.admin")) {
                p.sendMessage(ChatColor.RED + "No Permission.");
                return true;
            }

            manager.setMerchantLocation(p.getLocation());
            p.sendMessage(ChatColor.GREEN + "Star Merchant spawned and location saved!");
            return true;
        }

        // Admin Management: Remove
        if (args.length > 0 && args[0].equalsIgnoreCase("remove")) {
            if (!p.hasPermission("apex.admin")) {
                p.sendMessage(ChatColor.RED + "No Permission.");
                return true;
            }

            manager.despawnMerchant();
            plugin.getConfig().set("locations.star-merchant", null);
            plugin.saveConfig();
            p.sendMessage(ChatColor.RED + "Star Merchant removed and config cleared.");
            return true;
        }

        // Default: Help / Info
        p.sendMessage(ChatColor.translateAlternateColorCodes('&', "&e&lStar Merchant"));
        p.sendMessage(ChatColor.GRAY + "Visit the Star Merchant to sell your Nether Stars.");
        p.sendMessage(ChatColor.GRAY + "Stars are worth " + ChatColor.GREEN + "$45" + ChatColor.GRAY + " each.");

        if (p.hasPermission("apex.admin")) {
            p.sendMessage(ChatColor.DARK_GRAY + "--------------------------------");
            p.sendMessage(ChatColor.RED + "Admin: /starmerchant spawn " + ChatColor.GRAY + "(Sets loc & saves)");
            p.sendMessage(ChatColor.RED + "Admin: /starmerchant remove " + ChatColor.GRAY + "(Deletes & clears config)");
        }

        return true;
    }
}
