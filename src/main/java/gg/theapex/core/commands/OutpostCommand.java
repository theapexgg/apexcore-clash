package gg.theapex.core.commands;

import gg.theapex.core.ApexCore;
import gg.theapex.core.data.Outpost;
import gg.theapex.core.gui.OutpostGUI;
import gg.theapex.core.managers.OutpostManager;
import org.bukkit.ChatColor;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

public class OutpostCommand implements CommandExecutor {

    private final ApexCore plugin;

    public OutpostCommand(ApexCore plugin) {
        this.plugin = plugin;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!(sender instanceof Player)) return true;
        Player p = (Player) sender;

        // 1. No Args -> Open GUI
        if (args.length == 0) {
            new OutpostGUI(plugin).open(p);  // FIXED: plugin passed
            return true;
        }

        // 2. CHECK TIMER (Donors & Admin)
        if (args[0].equalsIgnoreCase("time")) {
            if (p.hasPermission("apex.rank.serpent") || p.hasPermission("apex.rank.apex") || p.hasPermission("apex.admin")) {
                String timeLeft = plugin.getOutpostManager().getTimeUntilDrop();
                p.sendMessage(OutpostManager.PREFIX + "Next Arsenal Drop in " + ChatColor.YELLOW + timeLeft);
            } else {
                p.sendMessage(ChatColor.RED + "You must be Serpent or APEX rank to check the timer!");
            }
            return true;
        }

        // --- ADMIN CHECKS START HERE ---
        if (!p.hasPermission("apex.admin")) {
            p.sendMessage(ChatColor.RED + "No permission.");
            return true;
        }

        // 3. TRIGGER SUPPLY DROP (Manual Call)
        if (args[0].equalsIgnoreCase("trigger")) {
            p.sendMessage(OutpostManager.PREFIX + ChatColor.YELLOW + "Attempting to trigger Arsenal Supply Drop...");

            boolean success = plugin.getOutpostManager().triggerSupplyDrop();

            if (success) {
                p.sendMessage(OutpostManager.PREFIX + ChatColor.GREEN + "Success! Supply drop delivered.");
            } else {
                p.sendMessage(OutpostManager.PREFIX + ChatColor.RED + "Failed. Is 'The Arsenal' controlled?");
            }
            return true;
        }

        // 4. SET OUTPOST LOCATION
        String id;
        String regionName;

        if (args[0].equalsIgnoreCase("set")) {
            if (args.length < 3) {
                p.sendMessage(ChatColor.RED + "Usage: /outpost set <mint|forge|arsenal|shrine> <regionName>");
                return true;
            }
            id = args[1].toLowerCase();
            regionName = args[2];
        } else {
            if (args.length < 2) {
                p.sendMessage(ChatColor.RED + "Usage: /outpost <mint|forge|arsenal|shrine> <regionName>");
                return true;
            }
            id = args[0].toLowerCase();
            regionName = args[1];
        }

        Outpost op = plugin.getOutpostManager().getOutpost(id);
        if (op == null) {
            p.sendMessage(ChatColor.RED + "Outpost not found. Valid: mint, forge, arsenal, shrine.");
            return true;
        }

        plugin.getOutpostManager().setOutpostRegion(id, regionName, p.getLocation());
        p.sendMessage(OutpostManager.PREFIX + ChatColor.GREEN + "Linked " + op.getDisplayName() + ChatColor.GREEN + " to region '" + regionName + "'!");
        return true;
    }
}
