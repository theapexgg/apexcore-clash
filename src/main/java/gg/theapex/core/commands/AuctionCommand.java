package gg.theapex.core.commands;

import gg.theapex.core.ApexCore;
import gg.theapex.core.gui.AuctionGUI;
import gg.theapex.core.managers.AuctionManager;
import org.bukkit.ChatColor;
import org.bukkit.Material;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;

import java.util.List;

public class AuctionCommand implements CommandExecutor {

    private final ApexCore plugin;

    public AuctionCommand(ApexCore plugin) {
        this.plugin = plugin;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command cmd, String label, String[] args) {
        if (!(sender instanceof Player)) {
            sender.sendMessage(ChatColor.RED + "Players only.");
            return true;
        }

        Player p = (Player) sender;

        // Default: Open Main GUI
        if (args.length == 0) {
            AuctionGUI.open(p, 1);
            return true;
        }

        String sub = args[0].toLowerCase();

        switch (sub) {
            case "sell":
                handleSell(p, args);
                break;
            case "bin":
            case "collect":
            case "expired":
                openCollectionBin(p);
                break;
            default:
                sendHelp(p);
                break;
        }
        return true;
    }

    private void handleSell(Player p, String[] args) {
        if (args.length < 2) {
            p.sendMessage(ChatColor.RED + "Usage: /ah sell <price>");
            return;
        }

        double price;
        try {
            price = Double.parseDouble(args[1]);
        } catch (NumberFormatException e) {
            p.sendMessage(ChatColor.RED + "Invalid price format.");
            return;
        }

        // --- SECURITY: CRITICAL FIX ---
        // Block NaN, Infinity, and Negative numbers
        if (Double.isNaN(price) || Double.isInfinite(price)) {
            p.sendMessage(ChatColor.RED + "Invalid price value.");
            return;
        }

        if (price < 10) {
            p.sendMessage(ChatColor.RED + "Minimum price is $10.");
            return;
        }

        if (price > AuctionManager.MAX_PRICE) {
            p.sendMessage(ChatColor.RED + "Maximum listing price is $" + AuctionManager.formatCurrency(AuctionManager.MAX_PRICE) + ".");
            return;
        }

        ItemStack hand = p.getItemInHand();
        if (hand == null || hand.getType() == Material.AIR) {
            p.sendMessage(ChatColor.RED + "You must hold an item to sell.");
            return;
        }

        // List it
        plugin.getAuctionManager().listItem(p, hand, price);
    }

    private void openCollectionBin(Player p) {
        List<ItemStack> items = plugin.getAuctionManager().getCollectionItems(p.getUniqueId());

        if (items.isEmpty()) {
            p.sendMessage(ChatColor.YELLOW + "Your collection bin is empty.");
            return;
        }

        Inventory inv = plugin.getServer().createInventory(null, 54, "Collection Bin");
        for (ItemStack item : items) {
            if (inv.firstEmpty() != -1) inv.addItem(item);
        }

        p.openInventory(inv);
    }

    private void sendHelp(Player p) {
        p.sendMessage(ChatColor.GOLD + "" + ChatColor.BOLD + "Auction House Help:");
        p.sendMessage(ChatColor.YELLOW + "/ah" + ChatColor.GRAY + " - Open Market");
        p.sendMessage(ChatColor.YELLOW + "/ah sell <price>" + ChatColor.GRAY + " - Sell Item");
        p.sendMessage(ChatColor.YELLOW + "/ah bin" + ChatColor.GRAY + " - Collect Items");
    }
}
