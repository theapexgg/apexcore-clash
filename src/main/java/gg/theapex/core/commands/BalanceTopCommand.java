package gg.theapex.core.commands;

import gg.theapex.core.ApexCore;
import gg.theapex.core.managers.BalanceTopManager;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

public class BalanceTopCommand implements CommandExecutor {
    private final ApexCore plugin;
    private final BalanceTopManager balanceTop;

    public BalanceTopCommand(ApexCore plugin, BalanceTopManager balanceTop) {
        this.plugin = plugin;
        this.balanceTop = balanceTop;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        // Ideally, updateTop() should be async to prevent lag on main thread,
        // but keeping existing logic here as requested.
        balanceTop.updateTop();

        if (sender instanceof Player) {
            Player player = (Player) sender;
            sendPlayerGUI(player);
        } else {
            sendConsoleTop(sender);
        }
        return true;
    }

    private void sendPlayerGUI(Player player) {
        // Send a clean vertical spacer first
        player.sendMessage(" ");
        sendHeader(player);
        sendTop10(player);
        sendPlayerRank(player);
        player.sendMessage(" ");
    }

    private void sendHeader(Player player) {
        // Centered header with weighted strikethroughs
        // Format: -------- APEX LEGENDS --------
        player.sendMessage("§8§m-----------§r §6§lTOP BALANCES §r§8§m-----------");
    }

    private void sendTop10(Player player) {
        for (int i = 0; i < 10; i++) {
            if (i < balanceTop.topPlayers.size()) {
                // Note: Ensure balanceTop.getTopLine() returns a string formatted
                // to match this theme (e.g., "§6#1 §8» §eName §8- §f$Balance")
                String line = balanceTop.getTopLine(i + 1);
                player.sendMessage(line);
            } else {
                // Empty slot styling
                player.sendMessage(" §7#" + (i + 1) + " §8» §7§oVacant");
            }
        }
    }

    private void sendPlayerRank(Player player) {
        // Calculate data
        String rank = balanceTop.getPlayerPosition(player.getUniqueId());
        double balance = balanceTop.getPlayerBalance(player.getUniqueId());

        // Footer separator
        player.sendMessage("§8§m------------------------------------");

        // Personal stats section
        // Format: Your Rank: #5 ( $1,000 )
        player.sendMessage(" §eYour Rank: §6" + rank);
    }

    private void sendConsoleTop(CommandSender sender) {
        sender.sendMessage("[Apex] Top 10 Balance List:");
        for (int i = 0; i < 10 && i < balanceTop.topPlayers.size(); i++) {
            String line = balanceTop.getTopLine(i + 1);
            // Robust color stripping
            String plain = line.replaceAll("(?i)§[0-9a-fk-or]", "");
            sender.sendMessage(plain);
        }
    }
}
