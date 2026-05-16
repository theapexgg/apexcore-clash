package gg.theapex.core.commands;

import gg.theapex.core.ApexCore;
import gg.theapex.core.utils.LogUtil;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.OfflinePlayer;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

public class InventoryAdminCommand implements CommandExecutor {

    private final ApexCore plugin;

    public InventoryAdminCommand(ApexCore plugin) {
        this.plugin = plugin;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command cmd, String label, String[] args) {
        if (!(sender instanceof Player)) {
            sender.sendMessage(ChatColor.RED + "Players only.");
            return true;
        }
        Player p = (Player) sender;

        if (cmd.getName().equalsIgnoreCase("invsee")) {
            if (!p.hasPermission("apex.admin.invsee")) {
                p.sendMessage(ChatColor.RED + "No permission.");
                return true;
            }
            if (args.length < 1) {
                p.sendMessage(ChatColor.RED + "Usage: /invsee <player>");
                return true;
            }
            handleInvsee(p, args[0]);
            return true;
        }

        if (cmd.getName().equalsIgnoreCase("endersee")) {
            if (!p.hasPermission("apex.admin.endersee")) {
                p.sendMessage(ChatColor.RED + "No permission.");
                return true;
            }
            if (args.length < 1) {
                p.sendMessage(ChatColor.RED + "Usage: /endersee <player>");
                return true;
            }
            handleEndersee(p, args[0]);
            return true;
        }
        return false;
    }

    private void handleInvsee(Player admin, String targetName) {
        Player target = Bukkit.getPlayer(targetName);

        // ONLINE
        if (target != null) {
            admin.openInventory(target.getInventory());
            admin.sendMessage(ChatColor.GREEN + "Opened inventory of " + target.getName());
            LogUtil.logAdminAction(admin.getName(), "InvSee (Online)", target.getName());
            return;
        }

        // OFFLINE
        OfflinePlayer offline = Bukkit.getOfflinePlayer(targetName);
        if (!offline.hasPlayedBefore()) {
            admin.sendMessage(ChatColor.RED + "Player never joined.");
            return;
        }

        plugin.getAdminInventoryListener().openOfflineInventory(admin, offline.getUniqueId(), offline.getName());
        LogUtil.logAdminAction(admin.getName(), "InvSee (Offline)", offline.getName());
    }

    private void handleEndersee(Player admin, String targetName) {
        Player target = Bukkit.getPlayer(targetName);

        // ONLINE
        if (target != null) {
            int size = getEnderChestSize(target);
            plugin.getAdminInventoryListener().openOfflineEnderChest(admin, target.getUniqueId(), target.getName(), size);
            admin.sendMessage(ChatColor.GREEN + "Opened Ender Chest of " + target.getName() + " (" + size + " slots)");
            LogUtil.logAdminAction(admin.getName(), "EnderSee (Online)", target.getName());
            return;
        }

        // OFFLINE
        OfflinePlayer offline = Bukkit.getOfflinePlayer(targetName);
        if (!offline.hasPlayedBefore()) {
            admin.sendMessage(ChatColor.RED + "Player never joined.");
            return;
        }

        plugin.getAdminInventoryListener().openOfflineEnderChest(admin, offline.getUniqueId(), offline.getName(), 54);
        LogUtil.logAdminAction(admin.getName(), "EnderSee (Offline)", offline.getName());
    }

    private int getEnderChestSize(Player player) {
        if (player.hasPermission("apex.rank.apex")
                || player.hasPermission("apex.rank.serpent")
                || player.hasPermission("apex.rank.vanguard")
                || player.hasPermission("apex.rank.warrior")) {
            return 54;
        }
        return 27;
    }
}