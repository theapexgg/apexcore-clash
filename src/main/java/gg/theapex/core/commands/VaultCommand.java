package gg.theapex.core.commands;

import gg.theapex.core.ApexCore;
import gg.theapex.core.managers.VaultManager;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.OfflinePlayer;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

public class VaultCommand implements CommandExecutor {
    private final ApexCore plugin;
    private final VaultManager vaultManager;

    public VaultCommand(ApexCore plugin) {
        this.plugin = plugin;
        this.vaultManager = plugin.getVaultManager();
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!(sender instanceof Player)) {
            sender.sendMessage(ChatColor.RED + "Console cannot open vaults.");
            return true;
        }

        Player player = (Player) sender;

        // Command: /pv -> OPEN THE VISUAL HUB GUI!
        if (args.length == 0) {
            // REQUIRES plugin.getVaultHubGUI() to be initialized in ApexCore.java
            plugin.getVaultHubGUI().openHub(player);
            return true;
        }

        // Command: /pv <id> -> Bypass GUI and open directly (Good for power users/macros)
        if (args.length == 1) {
            try {
                int vaultId = Integer.parseInt(args[0]);
                vaultManager.openVault(player, vaultId);
            } catch (NumberFormatException e) {
                player.sendMessage(ChatColor.RED + "Usage: /pv <1-6>");
            }
            return true;
        }

        // Command: /pv <id> <player> (ADMIN)
        if (args.length == 2) {
            if (!player.hasPermission("apex.admin.vault")) {
                player.sendMessage(ChatColor.RED + "You lack the permissions to view other vaults.");
                return true;
            }

            try {
                int vaultId = Integer.parseInt(args[0]);
                OfflinePlayer target = Bukkit.getOfflinePlayer(args[1]);
                vaultManager.openOtherVault(player, target, vaultId);
            } catch (NumberFormatException e) {
                player.sendMessage(ChatColor.RED + "Usage: /pv <1-6> <player>");
            }
            return true;
        }

        return true;
    }
}
