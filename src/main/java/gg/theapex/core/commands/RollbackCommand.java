package gg.theapex.core.commands;

import gg.theapex.core.ApexCore;
import gg.theapex.core.gui.RollbackGUI;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.OfflinePlayer;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

public class RollbackCommand implements CommandExecutor {

    private final ApexCore plugin;
    private final RollbackGUI gui;

    public RollbackCommand(ApexCore plugin, RollbackGUI gui) {
        this.plugin = plugin;
        this.gui = gui;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command cmd, String label, String[] args) {
        if (!(sender instanceof Player)) return true;
        Player p = (Player) sender;

        if (!p.hasPermission("apex.admin.rollback")) {
            p.sendMessage(ChatColor.RED + "No permission.");
            return true;
        }

        if (args.length == 0) {
            gui.openSettings(p);
            return true;
        }

        // Support OfflinePlayer lookup for viewing backups
        OfflinePlayer target = Bukkit.getOfflinePlayer(args[0]);
        if (target == null || (!target.hasPlayedBefore() && !target.isOnline())) {
            p.sendMessage(ChatColor.RED + "Player not found or never joined.");
            return true;
        }

        gui.openPlayerBackups(p, target, 1);
        return true;
    }
}