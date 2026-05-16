package gg.theapex.core.commands;

import gg.theapex.core.ApexCore;
import gg.theapex.core.utils.ChatUtil;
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

        if (args.length > 0 && args[0].equalsIgnoreCase("reload")) {
            if (!p.hasPermission("apex.staff")) {
                p.sendMessage(ChatUtil.channel("SHOP") + ChatUtil.color("&cNo permission."));
                return true;
            }
            plugin.getShopManager().reloadShopFromFile();
            p.sendMessage(ChatUtil.channel("SHOP") + ChatUtil.color("&ashop.yml reloaded. Re-open the GUI to see changes."));
            return true;
        }

        plugin.getShopManager().openShop(p, 1);
        return true;
    }
}
