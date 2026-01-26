package gg.theapex.core.listeners;

import gg.theapex.core.ApexCore;
import gg.theapex.core.auction.AuctionItem;
import gg.theapex.core.gui.AuctionGUI;
import gg.theapex.core.managers.AuctionManager;
import org.bukkit.ChatColor;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.inventory.ItemStack;

import java.util.List;

public class AuctionListener implements Listener {

    private final ApexCore plugin;

    public AuctionListener(ApexCore plugin) {
        this.plugin = plugin;
    }

    @EventHandler
    public void onMenuClick(InventoryClickEvent e) {
        if (!(e.getWhoClicked() instanceof Player)) return;

        String rawTitle = e.getView().getTitle();
        if (rawTitle == null) return;
        String cleanTitle = ChatColor.stripColor(rawTitle);

        if (!cleanTitle.startsWith("Auctions - Page")) return;

        e.setCancelled(true);
        Player p = (Player) e.getWhoClicked();
        ItemStack current = e.getCurrentItem();

        if (current == null || current.getType() == Material.AIR) return;

        int page = 1;
        try {
            page = Integer.parseInt(cleanTitle.split("Page ")[1].trim());
        } catch (Exception ignored) {}

        // --- Navigation ---
        if (current.getType() == Material.PAPER) {
            if (current.hasItemMeta()) {
                String name = current.getItemMeta().getDisplayName();
                if (name.contains("Next")) {
                    playSound(p, Sound.CLICK);
                    AuctionGUI.open(p, page + 1);
                } else if (name.contains("Previous")) {
                    playSound(p, Sound.CLICK);
                    AuctionGUI.open(p, page - 1);
                }
            }
            return;
        }

        // --- Collection Bin ---
        if (current.getType() == Material.CHEST && current.hasItemMeta() &&
                current.getItemMeta().getDisplayName().contains("Collection Bin")) {
            playSound(p, Sound.CHEST_OPEN);
            p.closeInventory();
            p.performCommand("ah bin");
            return;
        }

        // --- Buying / Cancelling ---
        // Optimization: Don't create new objects in loop
        List<AuctionItem> allItems = plugin.getAuctionManager().getActiveAuctions();
        AuctionItem target = null;

        for (AuctionItem auction : allItems) {
            if (matches(auction, current)) {
                target = auction;
                break;
            }
        }

        if (target != null) {
            if (target.getSeller().equals(p.getUniqueId())) {
                plugin.getAuctionManager().cancelAuction(p, target);
                playSound(p, Sound.NOTE_PLING);
                p.closeInventory();
                AuctionGUI.open(p, page); // Refresh
            } else {
                plugin.getAuctionManager().buyItem(p, target);
                p.closeInventory();
            }
        }
    }

    @EventHandler
    public void onBinClick(InventoryClickEvent e) {
        if (!(e.getWhoClicked() instanceof Player)) return;
        if (!e.getView().getTitle().equals("Collection Bin")) return;

        e.setCancelled(true);
        ItemStack clicked = e.getCurrentItem();
        if (clicked == null || clicked.getType() == Material.AIR) return;

        Player p = (Player) e.getWhoClicked();

        boolean success = plugin.getAuctionManager().claimItem(p, clicked);
        if (success) {
            playSound(p, Sound.NOTE_PLING);
            p.closeInventory();
            if (!plugin.getAuctionManager().getCollectionItems(p.getUniqueId()).isEmpty()) {
                p.performCommand("ah bin");
            }
        } else {
            playSound(p, Sound.VILLAGER_NO);
            p.closeInventory();
        }
    }

    // Optimization: Use the static formatter from Manager
    private boolean matches(AuctionItem auction, ItemStack clicked) {
        if (auction.getItem().getType() != clicked.getType()) return false;
        if (!clicked.hasItemMeta() || !clicked.getItemMeta().hasLore()) return false;

        List<String> lore = clicked.getItemMeta().getLore();
        boolean sellerMatch = false;
        boolean priceMatch = false;

        // Fast format without new DecimalFormat creation
        String targetPrice = AuctionManager.formatCurrency(auction.getPrice());

        for (String line : lore) {
            String cleanLine = ChatColor.stripColor(line);
            if (!sellerMatch && cleanLine.contains("Seller: " + auction.getSellerName())) sellerMatch = true;
            if (!priceMatch && cleanLine.contains("Price: $" + targetPrice)) priceMatch = true;
            if (sellerMatch && priceMatch) return true;
        }
        return false;
    }

    private void playSound(Player p, Sound sound) {
        p.playSound(p.getLocation(), sound, 1f, 1f);
    }
}
