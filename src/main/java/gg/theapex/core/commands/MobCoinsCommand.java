package gg.theapex.core.commands;

import gg.theapex.core.ApexCore;
import org.bukkit.ChatColor;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

public class MobCoinsCommand implements CommandExecutor {

    private final ApexCore plugin;

    public MobCoinsCommand(ApexCore plugin) {
        this.plugin = plugin;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!(sender instanceof Player)) {
            sender.sendMessage(ChatColor.RED + "Only players can use this command.");
            return true;
        }

        Player player = (Player) sender;

        if (args.length == 0) {
            int balance = plugin.getMobCoinManager().getBalance(player.getUniqueId());
            player.sendMessage(ChatColor.translateAlternateColorCodes('&', 
                    "&6&lAPEX &8» &7Balance: &6" + balance + " &eMobCoins"));
            return true;
        }

        if (args[0].equalsIgnoreCase("shop")) {
            plugin.getMobCoinManager().openShop(player);
            return true;
        }

        if (!player.hasPermission("apex.admin")) {
            player.sendMessage(ChatColor.translateAlternateColorCodes('&', 
                    "&6&lAPEX &8» &cUsage: &f/mobcoins [shop]"));
            return true;
        }

        if (args.length >= 2 && args[0].equalsIgnoreCase("globalbooster")) {
            int seconds = parsePositiveInt(args[1]);
            if (seconds <= 0) {
                player.sendMessage(ChatColor.translateAlternateColorCodes('&', 
                        "&6&lAPEX &8» &cUsage: &f/mobcoins globalbooster <seconds>"));
                return true;
            }
            plugin.getMobCoinManager().activateGlobalBooster(seconds);
            player.sendMessage(ChatColor.translateAlternateColorCodes('&', 
                    "&6&lAPEX &8» &aActivated global MobCoins booster."));
            return true;
        }

        if (args.length >= 3 && args[0].equalsIgnoreCase("personalbooster")) {
            Player target = plugin.getServer().getPlayer(args[1]);
            if (target == null || !target.isOnline()) {
                player.sendMessage(ChatColor.translateAlternateColorCodes('&', 
                        "&6&lAPEX &8» &cPlayer not found."));
                return true;
            }
            int seconds = parsePositiveInt(args[2]);
            if (seconds <= 0) {
                player.sendMessage(ChatColor.translateAlternateColorCodes('&', 
                        "&6&lAPEX &8» &cUsage: &f/mobcoins personalbooster <player> <seconds>"));
                return true;
            }
            plugin.getMobCoinManager().activatePersonalBooster(target, seconds);
            player.sendMessage(ChatColor.translateAlternateColorCodes('&', 
                    "&6&lAPEX &8» &aActivated personal booster for &f" + target.getName() + "&a."));
            return true;
        }

        if (args.length >= 3 && args[0].equalsIgnoreCase("give")) {
            Player target = plugin.getServer().getPlayer(args[1]);
            if (target == null || !target.isOnline()) {
                player.sendMessage(ChatColor.translateAlternateColorCodes('&', 
                        "&6&lAPEX &8» &cPlayer not found."));
                return true;
            }
            int amount = parsePositiveInt(args[2]);
            if (amount <= 0) {
                player.sendMessage(ChatColor.translateAlternateColorCodes('&', 
                        "&6&lAPEX &8» &cUsage: &f/mobcoins give <player> <amount>"));
                return true;
            }
            plugin.getPlayerDataManager().addMobCoins(target.getUniqueId(), amount);
            player.sendMessage(ChatColor.translateAlternateColorCodes('&', 
                    "&6&lAPEX &8» &aGave &6" + amount + " &eMobCoins &ato &f" + target.getName() + "&a."));
            target.sendMessage(ChatColor.translateAlternateColorCodes('&', 
                    "&6&lAPEX &8» &7You received &6" + amount + " &eMobCoins&7!"));
            return true;
        }

        player.sendMessage(ChatColor.translateAlternateColorCodes('&', 
                "&6&lAPEX &8» &cUsage: &f/mobcoins [shop|give|globalbooster|personalbooster]"));
        return true;
    }

    private int parsePositiveInt(String input) {
        try {
            int n = Integer.parseInt(input);
            return n > 0 ? n : -1;
        } catch (NumberFormatException ignored) {
            return -1;
        }
    }
}
