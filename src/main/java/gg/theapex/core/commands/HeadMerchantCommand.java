package gg.theapex.core.commands;

import gg.theapex.core.ApexCore;
import gg.theapex.core.managers.HeadMerchantManager;
import org.bukkit.ChatColor;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

public class HeadMerchantCommand implements CommandExecutor {

    private final ApexCore plugin;
    // We access the manager directly from the plugin instance to ensure we get the singleton

    public HeadMerchantCommand(ApexCore plugin) {
        this.plugin = plugin;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command cmd, String label, String[] args) {
        if (!(sender instanceof Player)) {
            sender.sendMessage(ChatColor.RED + "Only players can use this command.");
            return true;
        }

        Player p = (Player) sender;
        HeadMerchantManager manager = plugin.getHeadMerchantManager();

        // Admin Management: Spawn/Set Location
        if (args.length > 0 && args[0].equalsIgnoreCase("spawn")) {
            if (!p.hasPermission("apex.admin")) {
                p.sendMessage(ChatColor.RED + "No Permission.");
                return true;
            }

            // CRITICAL CHANGE: Use setMerchantLocation to save to config immediately
            manager.setMerchantLocation(p.getLocation());
            p.sendMessage(ChatColor.GREEN + "Head Merchant location set and spawned!");
            p.sendMessage(ChatColor.GRAY + "This location has been saved to config.yml.");
            return true;
        }

        // Admin Management: Remove
        if (args.length > 0 && args[0].equalsIgnoreCase("remove")) {
            if (!p.hasPermission("apex.admin")) {
                p.sendMessage(ChatColor.RED + "No Permission.");
                return true;
            }

            manager.despawnMerchant();
            // Optional: Clear from config so it doesn't respawn on restart
            plugin.getConfig().set("locations.head-merchant", null);
            plugin.saveConfig();

            p.sendMessage(ChatColor.RED + "Head Merchant removed and config cleared.");
            return true;
        }

        // Default: Help / Info
        p.sendMessage(ChatColor.translateAlternateColorCodes('&', "&6&lHead Merchant"));
        p.sendMessage(ChatColor.GRAY + "Visit the merchant at spawn to sell player heads.");
        p.sendMessage(ChatColor.GRAY + "Heads are worth " + ChatColor.GREEN + "$50" + ChatColor.GRAY + " each.");

        if (p.hasPermission("apex.admin")) {
            p.sendMessage(ChatColor.DARK_GRAY + "--------------------------------");
            p.sendMessage(ChatColor.RED + "Admin: /headmerchant spawn " + ChatColor.GRAY + "(Sets loc & saves)");
            p.sendMessage(ChatColor.RED + "Admin: /headmerchant remove " + ChatColor.GRAY + "(Deletes & clears config)");
        }

        return true;
    }
}
