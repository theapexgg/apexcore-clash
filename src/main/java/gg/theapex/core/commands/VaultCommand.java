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
            sender.sendMessage(ChatColor.RED + "Only players can use this command!");
            return true;
        }

        Player player = (Player) sender;

        // /pv <number>
        if (args.length <= 1) {
            int max = vaultManager.getMaxVaults(player);
            int vaultId = 1;
            if (args.length == 1) {
                try {
                    vaultId = Integer.parseInt(args[0]);
                } catch (NumberFormatException e) {
                    player.sendMessage(ChatColor.RED + "Invalid vault number.");
                    return true;
                }
            }

            if (vaultId < 1 || vaultId > 6) {
                player.sendMessage(ChatColor.RED + "Invalid vault ID. 1-6.");
                return true;
            }

            if (vaultId > max) {
                player.sendMessage(ChatColor.RED + "Upgrade rank for more vaults!");
                return true;
            }

            vaultManager.openVault(player, vaultId);
            return true;
        }

        // /pv <number> <player> (ADMIN)
        if (args.length == 2) {
            if (!player.hasPermission("apex.admin.vault")) {
                player.sendMessage(ChatColor.RED + "No permission.");
                return true;
            }

            int vaultId;
            try {
                vaultId = Integer.parseInt(args[0]);
            } catch (NumberFormatException e) {
                player.sendMessage(ChatColor.RED + "Invalid vault number.");
                return true;
            }

            OfflinePlayer target = Bukkit.getOfflinePlayer(args[1]);
            if (!target.hasPlayedBefore() && !target.isOnline()) {
                player.sendMessage(ChatColor.RED + "Player not found.");
                return true;
            }

            vaultManager.openOtherVault(player, target, vaultId);
            return true;
        }
        return true;
    }
}
