package gg.theapex.core.commands;

import gg.theapex.core.ApexCore;
import gg.theapex.core.crates.Crate;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

public class CrateCommand implements CommandExecutor {

    private final ApexCore plugin;

    public CrateCommand(ApexCore plugin) {
        this.plugin = plugin;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command cmd, String label, String[] args) {
        if (!sender.hasPermission("apex.admin")) {
            sender.sendMessage(ChatColor.RED + "No permission.");
            return true;
        }

        if (args.length == 0) {
            sender.sendMessage(ChatColor.RED + "Usage: /crate <key|set|remove>");
            return true;
        }

        // --- SUBCOMMAND: KEY ---
        if (args[0].equalsIgnoreCase("key")) {
            // Usage: /crate key <player> <type> <amount>
            if (args.length < 4) {
                sender.sendMessage(ChatColor.RED + "Usage: /crate key <player> <type> <amount>");
                return true;
            }

            Player target = Bukkit.getPlayer(args[1]);
            if (target == null) {
                sender.sendMessage(ChatColor.RED + "Player not found.");
                return true;
            }

            String crateId = args[2].toLowerCase();
            Crate crate = plugin.getCrateManager().getCrate(crateId);

            if (crate == null) {
                sender.sendMessage(ChatColor.RED + "Crate '" + crateId + "' does not exist.");
                return true;
            }

            int amount;
            try {
                amount = Integer.parseInt(args[3]);
            } catch (NumberFormatException e) {
                sender.sendMessage(ChatColor.RED + "Invalid amount.");
                return true;
            }

            plugin.getCrateManager().giveKey(target, crateId, amount);
            sender.sendMessage(ChatColor.GREEN + "Gave " + amount + " " + crate.getDisplayName() + " Key(s) to " + target.getName());
            return true;
        }

        // --- SUBCOMMAND: SET ---
        if (args[0].equalsIgnoreCase("set")) {
            if (args.length < 2) {
                sender.sendMessage(ChatColor.RED + "Usage: /crate set <type>");
                return true;
            }

            if (!(sender instanceof Player)) {
                sender.sendMessage(ChatColor.RED + "Players only.");
                return true;
            }
            Player p = (Player) sender;

            Block target = p.getTargetBlock((java.util.Set<Material>) null, 5);
            if (target == null || target.getType() == Material.AIR) {
                p.sendMessage(ChatColor.RED + "You must look at a block (Ender Chest).");
                return true;
            }

            String id = args[1].toLowerCase();
            if (plugin.getCrateManager().getCrate(id) == null) {
                p.sendMessage(ChatColor.RED + "Crate '" + id + "' does not exist.");
                return true;
            }

            plugin.getCrateManager().addLocation(target.getLocation(), id);
            p.sendMessage(ChatColor.GREEN + "Registered this block as a " + id + " Crate!");
            return true;
        }

        // --- SUBCOMMAND: REMOVE ---
        if (args[0].equalsIgnoreCase("remove")) {
            if (!(sender instanceof Player)) {
                sender.sendMessage(ChatColor.RED + "Players only.");
                return true;
            }
            Player p = (Player) sender;
            Block target = p.getTargetBlock((java.util.Set<Material>) null, 5);

            if (target != null && plugin.getCrateManager().getCrateAt(target.getLocation()) != null) {
                plugin.getCrateManager().removeLocation(target.getLocation());
                p.sendMessage(ChatColor.GREEN + "Removed crate from this block.");
            } else {
                p.sendMessage(ChatColor.RED + "This block is not a registered crate.");
            }
            return true;
        }

        return true;
    }
}
