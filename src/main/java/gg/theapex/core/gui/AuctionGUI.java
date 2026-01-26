package gg.theapex.core.gui;

import gg.theapex.core.ApexCore;
import gg.theapex.core.auction.AuctionItem;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.inventory.meta.SkullMeta;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

public class AuctionGUI {

    public static void open(Player p, int page) {
        ApexCore plugin = ApexCore.getInstance();
        List<AuctionItem> allItems = new ArrayList<>(plugin.getAuctionManager().getActiveAuctions());

        // Sort: Newest First (Reverse Order)
        Collections.reverse(allItems);

        // Pagination Logic
        int itemsPerPage = 45;
        int totalItems = allItems.size();
        int totalPages = (int) Math.ceil((double) totalItems / itemsPerPage);
        if (totalPages == 0) totalPages = 1;

        // Clamp page
        if (page < 1) page = 1;
        if (page > totalPages) page = totalPages;

        Inventory inv = Bukkit.createInventory(null, 54, ChatColor.translateAlternateColorCodes('&', "Auctions - Page " + page));
        // Fill Items
        int startIndex = (page - 1) * itemsPerPage;
        int endIndex = Math.min(startIndex + itemsPerPage, totalItems);

        for (int i = startIndex; i < endIndex; i++) {
            AuctionItem auction = allItems.get(i);
            inv.addItem(createDisplayItem(auction, p));
        }

        // --- Navigation Bar (Row 6) ---

        // Glass Fillers
        ItemStack glass = createItem(Material.STAINED_GLASS_PANE, 15, " ");
        for (int i = 45; i < 54; i++) inv.setItem(i, glass);

        // Previous Page
        if (page > 1) {
            inv.setItem(45, createItem(Material.PAPER, 0, "&e« Previous Page"));
        }

        // --- PROFILE STATS (SKULL) ---
        // Calculates how many active listings THIS player has
        long myListings = allItems.stream()
                .filter(a -> a.getSeller().equals(p.getUniqueId()))
                .count();

        inv.setItem(49, createProfileSkull(p, myListings, plugin));

        // Next Page
        if (page < totalPages) {
            inv.setItem(53, createItem(Material.PAPER, 0, "&eNext Page »"));
        }

        // Collection Bin Button
        inv.setItem(52, createItem(Material.CHEST, 0, "&6&lCollection Bin", "&7Click to view expired/cancelled items."));

        p.openInventory(inv);
    }

    private static ItemStack createDisplayItem(AuctionItem auction, Player viewer) {
        ItemStack item = auction.getItem().clone();
        ItemMeta meta = item.getItemMeta();

        List<String> lore = (meta.hasLore()) ? meta.getLore() : new ArrayList<>();
        lore.add("&8&m------------------");
        lore.add("&7Seller: &f" + auction.getSellerName());
        lore.add("&7Price: &a$" + formatNumber(auction.getPrice()));
        lore.add("&7Expires: &e" + formatTime(auction.getExpiresAt()));
        lore.add(" ");

        if (auction.getSeller().equals(viewer.getUniqueId())) {
            lore.add("&cClick to Cancel Listing");
        } else {
            lore.add("&eClick to Purchase");
        }
        lore.add("&8&m------------------");

        meta.setLore(colorList(lore));
        item.setItemMeta(meta);
        return item;
    }

    // --- NEW: SKULL CREATOR ---
    private static ItemStack createProfileSkull(Player p, long activeListings, ApexCore plugin) {
        ItemStack item = new ItemStack(Material.SKULL_ITEM, 1, (short) 3);
        SkullMeta meta = (SkullMeta) item.getItemMeta();
        meta.setOwner(p.getName());
        meta.setDisplayName(ChatColor.translateAlternateColorCodes('&', "&6&lYOUR PROFILE"));

        meta.setLore(colorList(Arrays.asList(
                "&8&m------------------",
                " &fPlayer &8» &6" + p.getName(),
                " &fBalance &8» &a$" + formatNumber(plugin.getEconomyManager().getBalance(p)),
                " &fActive Listings &8» &e" + activeListings,
                "&8&m------------------"
        )));

        item.setItemMeta(meta);
        return item;
    }

    private static String formatTime(long expiry) {
        long diff = expiry - System.currentTimeMillis();
        long hours = diff / (60 * 60 * 1000);
        return (hours > 0) ? hours + "h" : "< 1h";
    }

    private static ItemStack createItem(Material mat, int data, String name, String... lore) {
        ItemStack item = new ItemStack(mat, 1, (short) data);
        ItemMeta meta = item.getItemMeta();
        meta.setDisplayName(ChatColor.translateAlternateColorCodes('&', name));
        List<String> l = new ArrayList<>();
        for (String s : lore) l.add(ChatColor.translateAlternateColorCodes('&', s));
        meta.setLore(l);
        item.setItemMeta(meta);
        return item;
    }

    private static List<String> colorList(List<String> list) {
        List<String> ret = new ArrayList<>();
        for (String s : list) ret.add(ChatColor.translateAlternateColorCodes('&', s));
        return ret;
    }

    private static String formatNumber(double value) {
        if (value % 1 == 0) {
            return java.text.NumberFormat.getIntegerInstance().format((long) value);
        } else {
            java.text.DecimalFormat df = new java.text.DecimalFormat("#,##0.00");
            return df.format(value);
        }
    }
}
