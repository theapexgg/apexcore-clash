package gg.theapex.core.commands;

import gg.theapex.core.ApexCore;
import gg.theapex.core.gui.AuctionGUI;
import gg.theapex.core.managers.AuctionManager;
import gg.theapex.core.utils.ChatUtil;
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

        // Reject scientific-notation prices (e.g. "1e10") before parsing —
        // Double.parseDouble accepts them but they can bypass the MAX_PRICE cap
        // when the string looks small at first glance (e.g. "9e7" > MAX_PRICE).
        String rawPrice = args[1];
        if (rawPrice.toLowerCase().contains("e") || rawPrice.contains("E")) {
            p.sendMessage(ChatColor.RED + "Scientific notation is not allowed. Enter a plain number.");
            return;
        }

        double price;
        try {
            price = Double.parseDouble(rawPrice);
        } catch (NumberFormatException e) {
            p.sendMessage(ChatColor.RED + "Invalid price format.");
            return;
        }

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

        // Only remove the item from the seller's hand if the listing was
        // actually accepted — otherwise we'd dupe/destroy the item.
        boolean listed = plugin.getAuctionManager().createAuction(p, hand, price);
        if (!listed) {
            p.sendMessage(ChatColor.RED + "Your listing was rejected (invalid price or item).");
            return;
        }
        p.setItemInHand(new ItemStack(Material.AIR));
        double feePct = plugin.getConfig().getDouble("economy.auction-listing-fee-percent", 2.0);
        double fee = price * (feePct / 100.0);
        p.sendMessage(ChatColor.GREEN + "Item listed for $" + AuctionManager.formatCurrency(price));
        if (fee > 0) {
            p.sendMessage(ChatColor.GRAY + "Listing fee: $" + AuctionManager.formatCurrency(fee)
                    + ChatColor.DARK_GRAY + " (" + feePct + "%)");
        }
    }

    private void openCollectionBin(Player p) {
        // FIX: Method name updated to match AuctionManager
        List<ItemStack> items = plugin.getAuctionManager().getCollectionBin(p.getUniqueId());

        if (items.isEmpty()) {
            p.sendMessage(ChatColor.YELLOW + "Your collection bin is empty.");
            return;
        }

        Inventory inv = plugin.getServer().createInventory(null, 54, ChatUtil.color("&8Collection Bin"));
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