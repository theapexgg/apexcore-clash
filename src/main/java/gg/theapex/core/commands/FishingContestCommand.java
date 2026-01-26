package gg.theapex.core.commands;

import gg.theapex.core.ApexCore;
import gg.theapex.core.events.FishingContest;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.OfflinePlayer;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

import java.util.List;
import java.util.Map;
import java.util.UUID;

public class FishingContestCommand implements CommandExecutor {

    private final ApexCore plugin;

    public FishingContestCommand(ApexCore plugin) {
        this.plugin = plugin;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!(sender instanceof Player)) {
            sender.sendMessage(ChatColor.RED + "Player only.");
            return true;
        }

        Player player = (Player) sender;
        FishingContest contest = plugin.getFishingContest();

        sendSeparator(player);
        player.sendMessage(center("&a&lFISHING CONTEST"));
        player.sendMessage("");

        if (contest != null && contest.isActive()) {
            // Status & Time
            player.sendMessage(formatInfo("Status", "&a&lACTIVE"));
            player.sendMessage(formatInfo("Time Left", "&f" + getTimeLeft(contest)));
            player.sendMessage(formatInfo("Your Fish", "&a" + contest.getPlayerFishCount(player)));
            player.sendMessage("");

            // --- LIVE LEADERBOARD ---
            player.sendMessage(center("&e&lTOP 5 FISHERMEN"));
            List<Map.Entry<UUID, Integer>> top = contest.getTop(5); // You need to add getTop(int) to FishingContest class

            if (top.isEmpty()) {
                player.sendMessage(center("&7No fish caught yet!"));
            } else {
                for (int i = 0; i < top.size(); i++) {
                    UUID uuid = top.get(i).getKey();
                    int count = top.get(i).getValue();
                    String name = Bukkit.getOfflinePlayer(uuid).getName();
                    if (name == null) name = "Unknown";

                    String prefix = (i == 0) ? "&a&l#1" : (i == 1) ? "&e&l#2" : (i == 2) ? "&6&l#3" : "&7#" + (i + 1);
                    player.sendMessage(center(prefix + " &f" + name + " &8- &a" + count));
                }
            }
            player.sendMessage("");
            player.sendMessage(center("&7Head to the lake and start fishing!"));
        } else {
            player.sendMessage(formatInfo("Status", "&c&lINACTIVE"));
            player.sendMessage(formatInfo("Next Event", "&fRandom / Scheduled"));
            player.sendMessage(formatInfo("Rewards", "&a$1000 &8/ &a$500 &8/ &a$250"));
            player.sendMessage("");
            player.sendMessage(center("&7Prepare your rod, event starts soon."));
        }

        sendSeparator(player);
        return true;
    }

    private String formatInfo(String key, String value) {
        return ChatColor.translateAlternateColorCodes('&', " &a&l* &f" + key + " &8» " + value);
    }

    private String getTimeLeft(FishingContest contest) {
        int timeLeft = contest.getTimer();
        if (timeLeft <= 0) return "Ending...";
        int minutes = timeLeft / 60;
        int seconds = timeLeft % 60;
        return String.format("%02d:%02d", minutes, seconds);
    }

    private void sendSeparator(Player p) {
        p.sendMessage(ChatColor.DARK_GRAY + "" + ChatColor.STRIKETHROUGH + "---------------------------------------------");
    }

    private String center(String message) {
        message = ChatColor.translateAlternateColorCodes('&', message);
        int maxWidth = 64;
        int stringLength = ChatColor.stripColor(message).length();
        int spaces = (maxWidth - stringLength) / 2;
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < spaces; i++) sb.append(" ");
        sb.append(message);
        return sb.toString();
    }
}
