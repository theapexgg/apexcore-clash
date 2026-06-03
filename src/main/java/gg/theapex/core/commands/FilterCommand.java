package gg.theapex.core.commands;

import gg.theapex.core.ApexCore;
import gg.theapex.core.managers.FilterManager;
import gg.theapex.core.utils.ChatUtil;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

public class FilterCommand implements CommandExecutor {

    private final ApexCore plugin;

    public FilterCommand(ApexCore plugin) {
        this.plugin = plugin;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!(sender instanceof Player)) {
            sender.sendMessage(ChatUtil.color("&cOnly players can use this command."));
            return true;
        }

        Player player = (Player) sender;
        FilterManager filter = plugin.getFilterManager();

        if (args.length == 0) {
            plugin.getFilterGUI().open(player);
            return true;
        }

        switch (args[0].toLowerCase()) {
            case "gui":
                plugin.getFilterGUI().open(player);
                break;

            case "toggle":
                filter.toggleFilter(player);
                break;

            case "list":
                filter.listFilter(player);
                break;

            case "add":
                if (args.length < 2) {
                    handleAddUsage(player);
                } else if (args[1].equalsIgnoreCase("hand")) {
                    filter.addKeyFromHand(player, player.getItemInHand());
                } else {
                    filter.addKey(player, args[1]);
                }
                break;

            case "remove":
                if (args.length < 2) {
                    player.sendMessage(ChatUtil.color("&cUsage: &f/itemfilter remove <ITEM>"));
                } else {
                    filter.removeKey(player, args[1]);
                }
                break;

            case "clear":
                filter.clearAll(player);
                break;

            case "guide":
                sendGuide(player);
                break;

            default:
                player.sendMessage(ChatUtil.color("&c/itemfilter [gui|toggle|list|add|remove|clear|guide]"));
        }
        return true;
    }

    private void handleAddUsage(Player player) {
        player.sendMessage(ChatUtil.color("&cUsage: &f/itemfilter add <ITEM|hand>"));
        player.sendMessage(ChatUtil.color("&7• &f/itemfilter add hand &7- Adds held item (with data if applicable)"));
        player.sendMessage(ChatUtil.color("&7• &f/itemfilter add DIRT &7- Adds by material key"));
        player.sendMessage(ChatUtil.color("&7• &e/itemfilter guide &7- Full tutorial"));
    }

    private void sendGuide(Player player) {
        player.sendMessage(ChatUtil.color("&8▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬"));
        player.sendMessage(ChatUtil.color("      &6&lSMART KITPVP ITEM FILTER"));
        player.sendMessage(ChatUtil.color("&8▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬"));
        player.sendMessage("");
        player.sendMessage(ChatUtil.color("&7Filter victim loot (plain armor, steak, pearls, keys)."));
        player.sendMessage(ChatUtil.color("&7Your enchanted kit gear & special pots always bypass."));
        player.sendMessage("");
        player.sendMessage(ChatUtil.color("&7▸ &f/itemfilter &7- &eOpen filter GUI"));
        player.sendMessage(ChatUtil.color("&7▸ &f/itemfilter toggle &7- &eEnable/disable"));
        player.sendMessage(ChatUtil.color("&7▸ &f/itemfilter list &7- &eView filtered items"));
        player.sendMessage("");
        player.sendMessage(ChatUtil.color("&a  ADD / REMOVE"));
        player.sendMessage(ChatUtil.color("&7▸ &f/itemfilter add hand"));
        player.sendMessage(ChatUtil.color("&7▸ &f/itemfilter add GOLDEN_APPLE:1 &7(notch apple)"));
        player.sendMessage(ChatUtil.color("&7▸ &f/itemfilter remove DIRT"));
        player.sendMessage(ChatUtil.color("&7▸ &f/itemfilter clear &7- Remove all filters"));
        player.sendMessage("");
        player.sendMessage(ChatUtil.color("&8▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬"));
    }
}
