package gg.theapex.core.commands;

import gg.theapex.core.ApexCore;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

public class ShopCommand implements CommandExecutor {

    private final ApexCore plugin;

    public ShopCommand(ApexCore plugin) {
        this.plugin = plugin;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!(sender instanceof Player)) return true;

        Player p = (Player) sender;

        // Always open the real paged shop.
        plugin.getShopManager().openShop(p, 1);

        return true;
    }
}
