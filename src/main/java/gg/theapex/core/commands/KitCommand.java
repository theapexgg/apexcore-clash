package gg.theapex.core.commands;

import gg.theapex.core.ApexCore;
import gg.theapex.core.managers.KitManager;
import org.bukkit.ChatColor;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

public class KitCommand implements CommandExecutor {

    private final ApexCore plugin;
    private final KitManager kitManager;

    public KitCommand(ApexCore plugin) {
        this.plugin = plugin;
        this.kitManager = plugin.getKitManager();
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!(sender instanceof Player)) {
            sender.sendMessage(ChatColor.RED + "Only players can use this command!");
            return true;
        }

        Player player = (Player) sender;

        // Check if player is in combat/death zone (optional PvP protection)
        if (!canAccessKits(player)) {
            player.sendMessage(ChatColor.RED + "You cannot access kits right now!");
            return true;
        }

        // Open Kit GUI
        try {
            kitManager.openKitGUI(player);
            player.sendMessage(ChatColor.GREEN + "Opened Kit Selection!");
        } catch (Exception e) {
            player.sendMessage(ChatColor.RED + "Failed to open kit menu!");
            plugin.getLogger().severe("Kit GUI error for " + player.getName() + ": " + e.getMessage());
            e.printStackTrace();
        }
        return true;
    }

    private boolean canAccessKits(Player player) {
        try {
            if (plugin.getCombatManager() != null && plugin.getCombatManager().isTagged(player)) {
                return false;
            }
        } catch (Exception e) {
            // CombatManager not loaded or error - allow access
        }
        // if (plugin.getWorldManager().isNotSpawn(player.getLocation())) return false;
        return true; // Always allow for now
    }
}
