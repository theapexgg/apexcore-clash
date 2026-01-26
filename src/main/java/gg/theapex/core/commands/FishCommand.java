package gg.theapex.core.commands;

import gg.theapex.core.ApexCore;
import org.bukkit.ChatColor;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

public class FishCommand implements CommandExecutor {

    private final ApexCore plugin;

    public FishCommand(ApexCore plugin) {
        this.plugin = plugin;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command cmd, String label, String[] args) {
        if (!(sender instanceof Player)) return true;
        Player p = (Player) sender;

        if (args.length > 0 && args[0].equalsIgnoreCase("spawn")) {
            if (!p.hasPermission("apex.admin")) {
                p.sendMessage(ChatColor.RED + "No Permission.");
                return true;
            }
            plugin.getFishingManager().spawnMerchant(p.getLocation());
            p.sendMessage(ChatColor.GREEN + "Merchant Spawned.");
            return true;
        }

        p.sendMessage(ChatColor.RED + "Go to the Warzone to sell fish.");
        return true;
    }
}
