package gg.theapex.core.commands;

import gg.theapex.core.ApexCore;
import gg.theapex.core.classes.Clan;
import gg.theapex.core.data.PlayerData;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

import java.text.DecimalFormat;

public class StatsCommand implements CommandExecutor {

    private final ApexCore plugin;
    private final DecimalFormat df = new DecimalFormat("0.00");
    private final DecimalFormat moneyDf = new DecimalFormat("#,###.00");

    public StatsCommand(ApexCore plugin) {
        this.plugin = plugin;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command cmd, String label, String[] args) {

        // Handle /stats top
        if (args.length > 0 && args[0].equalsIgnoreCase("top")) {
            if (!(sender instanceof Player)) {
                sender.sendMessage(ChatColor.RED + "Only players can view GUI leaderboards.");
                return true;
            }
            plugin.getLeaderboardGUI().openMainMenu((Player) sender);
            return true;
        }

        // Handle /stats [player]
        PlayerData data = null;
        String targetName = "Unknown";
        Player targetPlayerObj = null;

        if (args.length == 0) {
            if (!(sender instanceof Player)) {
                sender.sendMessage(ChatColor.RED + "Console must specify a player.");
                return true;
            }
            Player p = (Player) sender;
            data = plugin.getPlayerDataManager().getData(p);
            targetName = p.getName();
            targetPlayerObj = p;
        } else {
            Player target = Bukkit.getPlayer(args[0]);
            if (target != null) {
                data = plugin.getPlayerDataManager().getData(target);
                targetName = target.getName();
                targetPlayerObj = target;
            } else {
                sender.sendMessage(ChatColor.RED + "Player not found or offline.");
                return true;
            }
        }

        if (data == null) {
            sender.sendMessage(ChatColor.RED + "Could not load data for " + targetName);
            return true;
        }

        // --- PREPARE DATA ---

        // 1. Combat
        int kills = data.getKills();
        int deaths = data.getDeaths();
        double kdr = (deaths == 0) ? kills : (double) kills / deaths;

        // 2. Progression
        int level = data.getLevel();
        String progressBar = data.getProgressBar();
        String progressPercent = data.getProgressPercent();

        // 3. Social (Clan & Bal)
        double balance = plugin.getEconomyManager().getBalance(targetPlayerObj);
        String clanName = "None";
        Clan clan = plugin.getClanManager().getClanByPlayer(targetPlayerObj);
        if (clan != null) {
            clanName = clan.getName();
        }

        // --- RENDER (PREMIUM - NO EMOJIS) ---

        String border = "&8&m-------------------------------";

        sender.sendMessage(color(border));
        sender.sendMessage(color("           &6&lSTATISTICS  &8-  &e" + targetName));
        sender.sendMessage("");

        // APEX PROGRESSION
        sender.sendMessage(color("  &6&lPROGRESSION &7(Lvl " + level + ")"));
        sender.sendMessage(color("  " + progressBar + " &e" + progressPercent));
        sender.sendMessage("");

        // COMBAT SECTION (Clean Table Layout)
        sender.sendMessage(color("  &6&lCOMBAT"));
        sender.sendMessage(color("   &7Kills: &f" + kills + "        &7Killstreak: &e" + data.getCurrentStreak()));
        sender.sendMessage(color("   &7KDR: &e" + df.format(kdr) + "        &7Deaths: &f" + deaths));
        sender.sendMessage("");

        // DUELS SECTION (Conditional)
        if (data.getDuelWins() > 0 || data.getDuelLosses() > 0) {
            sender.sendMessage(color("  &6&lDUELS"));
            sender.sendMessage(color("   &7Wins: &a" + data.getDuelWins() + "           &7Losses: &c" + data.getDuelLosses()));
            sender.sendMessage(color("   &7Winrate: &e" + df.format(data.getDuelWinRate()) + "%"));
            sender.sendMessage("");
        }

        // TARGET EVENT SECTION (Conditional)
        if (data.getTargetKills() > 0 || data.getTargetSurvivals() > 0) {
            sender.sendMessage(color("  &6&lEVENTS"));
            sender.sendMessage(color("   &7Target Kills: &c" + data.getTargetKills()));
            sender.sendMessage(color("   &7Target Wins: &a" + data.getTargetSurvivals()));
            sender.sendMessage("");
        }

        // ECONOMY & SOCIAL
        sender.sendMessage(color("  &6&lPROFILE"));
        sender.sendMessage(color("   &7Clan: &f" + clanName));
        sender.sendMessage(color("   &7Maps won: &f 0"));
        sender.sendMessage(color("   &7Balance: &a$" + moneyDf.format(balance)));

        sender.sendMessage("");
        sender.sendMessage(color(border));

        return true;
    }

    // Helper
    private String color(String s) {
        return ChatColor.translateAlternateColorCodes('&', s);
    }
}
