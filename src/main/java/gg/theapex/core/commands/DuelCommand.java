package gg.theapex.core.commands;

import gg.theapex.core.ApexCore;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

public class DuelCommand implements CommandExecutor {

    private final ApexCore plugin;

    public DuelCommand(ApexCore plugin) {
        this.plugin = plugin;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!(sender instanceof Player)) {
            sender.sendMessage(ChatColor.RED + "Only players can duel.");
            return true;
        }

        Player player = (Player) sender;

        // ---------------------------------------------------------
        // DUELS DISABLED - TEMPORARY OVERRIDE
        // ---------------------------------------------------------
        player.sendMessage(ChatColor.RED + "Duels are currently disabled, while we add more arenas.");
        return true;
        // ---------------------------------------------------------

        /*
         * Original Logic (Unreachable until above block is removed)
         * Kept for future re-enabling.
         */

        /*
        // Check if already in duel
        if (plugin.getDuelManager().isInDuel(player)) {
            player.sendMessage(ChatColor.RED + "You are already in a duel!");
            return true;
        }

        // Help menu
        if (args.length == 0) {
            sendHelpMenu(player);
            return true;
        }

        String subCmd = args[0].toLowerCase();

        // Accept pending duel
        if (subCmd.equals("accept")) {
            if (plugin.getDuelManager().acceptDuel(player)) {
                player.sendMessage(ChatColor.GREEN + "✔ Duel accepted! Preparing arena...");
            } else {
                player.sendMessage(ChatColor.RED + "No pending duel requests!");
            }
            return true;
        }

        // Deny pending duel
        if (subCmd.equals("deny")) {
            if (plugin.getDuelManager().denyDuel(player)) {
                player.sendMessage(ChatColor.GREEN + "✔ Duel request denied.");
            } else {
                player.sendMessage(ChatColor.RED + "No pending duel requests!");
            }
            return true;
        }

        // Challenge a player
        Player target = Bukkit.getPlayer(args[0]);
        if (target == null || !target.isOnline()) {
            player.sendMessage(ChatColor.RED + "Player not found: " + args[0]);
            return true;
        }

        if (target.equals(player)) {
            player.sendMessage(ChatColor.RED + "You can't duel yourself!");
            return true;
        }

        if (plugin.getDuelManager().isInDuel(target)) {
            player.sendMessage(ChatColor.RED + target.getName() + " is already in a duel!");
            return true;
        }

        // Open kit selection GUI
        plugin.getDuelManager().openKitSelectionGUI(player, target);
        return true;
        */
    }

    private void sendHelpMenu(Player player) {
        String border = ChatColor.DARK_GRAY + "" + ChatColor.STRIKETHROUGH + "━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━";
        player.sendMessage("");
        player.sendMessage(ChatColor.GOLD + "" + ChatColor.BOLD + " DUELS");
        player.sendMessage(border);
        sendHelp(player, "/duel <player>", "Challenge a player");
        sendHelp(player, "/duel accept", "Accept pending request");
        sendHelp(player, "/duel deny", "Deny pending request");
        player.sendMessage(border);
        player.sendMessage("");
    }

    private void sendHelp(Player player, String cmd, String desc) {
        player.sendMessage(ChatColor.GOLD + " » " + ChatColor.YELLOW + cmd +
                ChatColor.GRAY + " - " + ChatColor.WHITE + desc);
    }
}
