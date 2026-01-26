package gg.theapex.core.commands;

import gg.theapex.core.ApexCore;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

public class GiveItemCommand implements CommandExecutor {

    private final ApexCore plugin;

    public GiveItemCommand(ApexCore plugin) {
        this.plugin = plugin;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!sender.hasPermission("apex.admin")) {
            sender.sendMessage(ChatColor.RED + "No permission.");
            return true;
        }

        if (args.length < 1) {
            sender.sendMessage(ChatColor.RED + "Usage: /giveitem <type> [player]");
            sender.sendMessage(ChatColor.GRAY + "Types: apexpass, book_common, book_legendary, book_rare, combatweb, flare, kittokenbard, kittokenbardplus, koth, rarecombatweb, redeemapex, redeemserpent, redeemvanguard, rename, stattrak, supplysignal, token");
            return true;
        }

        String type = args[0].toLowerCase();
        Player target = (sender instanceof Player) ? (Player) sender : null;

        if (args.length > 1) {
            target = Bukkit.getPlayer(args[1]);
            if (target == null) {
                sender.sendMessage(ChatColor.RED + "Player not found.");
                return true;
            }
        }

        if (target == null) {
            sender.sendMessage(ChatColor.RED + "Console must specify a player.");
            return true;
        }

        ItemStack item = null;
        switch (type) {
            case "flare":
            case "koth":
                item = plugin.getItemManager().getKothFlare();
                break;
            case "stattrak":
                item = plugin.getItemManager().getStatTrak();
                break;
            case "kittokenbard":
                item = plugin.getItemManager().getClassUnlocker("bard");
                break;
            case "kittokenbardplus":
                item = plugin.getItemManager().getClassUnlocker("bard+");
                break;
            case "apexpass":
            case "pass":
                item = plugin.getItemManager().createApexPass();
                break;

            case "rename":
            case "token":
                item = plugin.getItemManager().getRenameToken();
                break;
            case "redeemvanguard":
                item = plugin.getItemManager().createRankNametag("Vanguard");
                break;
            case "redeemserpent":
                item = plugin.getItemManager().createRankNametag("Serpent");
                break;
            case "redeemapex":
                item = plugin.getItemManager().createRankNametag("APEX");
                break;
            case "book_common":
                item = plugin.getItemManager().getMysteryBook("Common");
                break;
            case "book_rare":
                item = plugin.getItemManager().getMysteryBook("Rare");
                break;
            case "book_legendary":
                item = plugin.getItemManager().getMysteryBook("Legendary");
                break;
            case "combatweb":
                item = plugin.getItemManager().getCombatWeb(8);
                break;
            case "rarecombatweb":
                item = plugin.getItemManager().getRareCombatWeb(4);
                break;
            case "supplysignal":
                item = plugin.getItemManager().getSupplySignal();
                break;
            default:
                sender.sendMessage(ChatColor.RED + "Invalid item type.");
                return true;
        }

        if (item != null) {
            target.getInventory().addItem(item);
            target.sendMessage(ChatColor.GREEN + "Received special item: " + type); // remove for prod
            sender.sendMessage(ChatColor.GREEN + "Gave " + type + " to " + target.getName());
        }

        return true;
    }
}
