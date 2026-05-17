package gg.theapex.core.commands;

import gg.theapex.core.ApexCore;
import gg.theapex.core.crates.Crate;
import gg.theapex.core.gui.CrateAdminGUI;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

public class CrateCommand implements CommandExecutor, TabCompleter {

    private final ApexCore plugin;

    public CrateCommand(ApexCore plugin) {
        this.plugin = plugin;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command cmd, String label, String[] args) {
        if (!sender.hasPermission("apex.admin")) {
            sender.sendMessage(ChatColor.RED + "You do not have permission to execute this command.");
            return true;
        }

        if (args.length == 0) {
            sendHelpMenu(sender);
            return true;
        }

        String subCmd = args[0].toLowerCase();

        if (subCmd.equals("reload")) {
            plugin.getCrateManager().reload();
            sender.sendMessage(ChatColor.translateAlternateColorCodes('&', "&b&lCRATES &8» &aCrates reloaded successfully."));
            return true;
        }

        if (subCmd.equals("admin")) {
            if (!(sender instanceof Player)) {
                sender.sendMessage(ChatColor.RED + "Players only.");
                return true;
            }
            CrateAdminGUI.openMainMenu((Player) sender);
            return true;
        }

        if (subCmd.equals("list")) {
            Map<Location, String> locs = plugin.getCrateManager().getCrateLocations();
            if (locs.isEmpty()) {
                sender.sendMessage(ChatColor.RED + "There are currently no crates placed in the world.");
                return true;
            }

            sender.sendMessage("");
            sender.sendMessage(ChatColor.translateAlternateColorCodes('&', "&b&lPLACED CRATES:"));
            for (Map.Entry<Location, String> entry : locs.entrySet()) {
                Location loc = entry.getKey();
                sender.sendMessage(ChatColor.translateAlternateColorCodes('&',
                        " &8» &a" + entry.getValue() + " &7at &f" + loc.getWorld().getName() + " &7(&f" + loc.getBlockX() + "&7, &f" + loc.getBlockY() + "&7, &f" + loc.getBlockZ() + "&7)"));
            }
            sender.sendMessage("");
            return true;
        }

        if (subCmd.equals("set")) {
            if (!(sender instanceof Player)) {
                sender.sendMessage(ChatColor.RED + "Players only.");
                return true;
            }
            Player p = (Player) sender;

            if (args.length < 2) {
                p.sendMessage(ChatColor.RED + "Usage: /crate set <type>");
                return true;
            }

            Block target = p.getTargetBlock((java.util.Set<Material>) null, 5);
            if (target == null || target.getType() == Material.AIR) {
                p.sendMessage(ChatColor.RED + "You must look at a block (e.g., Chest).");
                return true;
            }

            String id = args[1].toLowerCase();
            Crate crate = plugin.getCrateManager().getCrate(id);
            if (crate == null) {
                p.sendMessage(ChatColor.RED + "Crate '" + id + "' does not exist.");
                return true;
            }

            plugin.getCrateManager().addLocation(target.getLocation(), id);

            p.sendMessage("");
            p.sendMessage(ChatColor.translateAlternateColorCodes('&', "&b&lCRATE SETUP &8» &aRegistered block as a &f" + crate.getDisplayName() + "&a crate!"));
            p.sendMessage("");
            return true;
        }

        if (subCmd.equals("remove")) {
            if (!(sender instanceof Player)) {
                sender.sendMessage(ChatColor.RED + "Players only.");
                return true;
            }
            Player p = (Player) sender;
            Block target = p.getTargetBlock((java.util.Set<Material>) null, 5);

            if (target != null && plugin.getCrateManager().getCrateAt(target.getLocation()) != null) {
                plugin.getCrateManager().removeLocation(target.getLocation());
                p.sendMessage(ChatColor.translateAlternateColorCodes('&', "&b&lCRATE SETUP &8» &cSuccessfully removed the crate."));
            } else {
                p.sendMessage(ChatColor.RED + "Block is not a registered crate.");
            }
            return true;
        }

        if (subCmd.equals("key")) {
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
            if (plugin.getCrateManager().getCrate(crateId) == null) {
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
            sender.sendMessage(ChatColor.translateAlternateColorCodes('&', "&b&lCRATES &8» &aGave &f" + amount + " " + crateId + " &akeys to &f" + target.getName() + "&a."));
            return true;
        }

        sendHelpMenu(sender);
        return true;
    }

    private void sendHelpMenu(CommandSender sender) {
        sender.sendMessage("");
        sender.sendMessage(ChatColor.translateAlternateColorCodes('&', "&8&m----------------------------------------"));
        sender.sendMessage(ChatColor.translateAlternateColorCodes('&', " &b&lCRATE ADMIN &7- &fManage Server Crates"));
        sender.sendMessage(ChatColor.translateAlternateColorCodes('&', "&8&m----------------------------------------"));
        sender.sendMessage(ChatColor.translateAlternateColorCodes('&', " &b/crate reload &8- &7Reload crates.yml and respawn holograms"));
        sender.sendMessage(ChatColor.translateAlternateColorCodes('&', " &b/crate admin &8- &7Open the advanced Editor GUI"));
        sender.sendMessage(ChatColor.translateAlternateColorCodes('&', " &b/crate list &8- &7View all placed crate coordinates"));
        sender.sendMessage(ChatColor.translateAlternateColorCodes('&', " &b/crate set <type> &8- &7Set block you look at as crate"));
        sender.sendMessage(ChatColor.translateAlternateColorCodes('&', " &b/crate remove &8- &7Remove the crate block you look at"));
        sender.sendMessage(ChatColor.translateAlternateColorCodes('&', " &b/crate key <player> <type> <amount> &8- &7Give a key"));
        sender.sendMessage(ChatColor.translateAlternateColorCodes('&', "&8&m----------------------------------------"));
        sender.sendMessage("");
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command cmd, String label, String[] args) {
        List<String> completions = new ArrayList<>();
        if (!sender.hasPermission("apex.admin")) return completions;

        if (args.length == 1) {
            completions.addAll(Arrays.asList("reload", "admin", "list", "set", "remove", "key"));
        } else if (args.length == 2) {
            if (args[0].equalsIgnoreCase("set")) {
                completions.addAll(plugin.getCrateManager().getCrates().stream().map(Crate::getId).collect(Collectors.toList()));
            } else if (args[0].equalsIgnoreCase("key")) {
                for (Player p : Bukkit.getOnlinePlayers()) completions.add(p.getName());
            }
        } else if (args.length == 3) {
            if (args[0].equalsIgnoreCase("key")) {
                completions.addAll(plugin.getCrateManager().getCrates().stream().map(Crate::getId).collect(Collectors.toList()));
            }
        } else if (args.length == 4) {
            if (args[0].equalsIgnoreCase("key")) {
                completions.addAll(Arrays.asList("1", "5", "10", "64"));
            }
        }

        String lastArg = args[args.length - 1].toLowerCase();
        return completions.stream().filter(s -> s.toLowerCase().startsWith(lastArg)).collect(Collectors.toList());
    }
}