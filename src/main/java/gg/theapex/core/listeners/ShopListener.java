package gg.theapex.core.listeners;

import gg.theapex.core.ApexCore;
import gg.theapex.core.managers.ShopManager;
import org.bukkit.ChatColor;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.inventory.ItemStack;

public class ShopListener implements Listener {

    private final ApexCore plugin;

    public ShopListener(ApexCore plugin) {
        this.plugin = plugin;
    }

    @EventHandler
    public void onShopClick(InventoryClickEvent e) {
        String title = e.getView().getTitle();

        // 1. IS THIS A SHOP GUI?
        if (!title.equals(ShopManager.TITLE_PAGE_1) && !title.equals(ShopManager.TITLE_PAGE_2)) {
            return;
        }

        // 2. STOP STEALING
        e.setCancelled(true);

        if (!(e.getWhoClicked() instanceof Player)) return;
        Player p = (Player) e.getWhoClicked();

        if (e.getClickedInventory() == null || !e.getClickedInventory().equals(e.getView().getTopInventory())) {
            return;
        }

        int slot = e.getSlot();
        ItemStack clicked = e.getCurrentItem();

        if (clicked == null || clicked.getType() == Material.AIR || clicked.getType() == Material.STAINED_GLASS_PANE) {
            return;
        }

        // 3. NAVIGATION
        if (title.equals(ShopManager.TITLE_PAGE_1) && slot == 53 && clicked.getType() == Material.ARROW) {
            p.playSound(p.getLocation(), Sound.CLICK, 1f, 1f);
            plugin.getShopManager().openShop(p, 2);
            return;
        }

        if (title.equals(ShopManager.TITLE_PAGE_2) && slot == 45 && clicked.getType() == Material.ARROW) {
            p.playSound(p.getLocation(), Sound.CLICK, 1f, 1f);
            plugin.getShopManager().openShop(p, 1);
            return;
        }

        // 4. PURCHASE LOGIC
        int page = title.equals(ShopManager.TITLE_PAGE_1) ? 1 : 2;
        ShopManager.ShopItem shopItem = plugin.getShopManager().getItem(page, slot);

        if (shopItem == null) return;

        double basePrice = shopItem.getPrice();

        // --- RANK DISCOUNT LOGIC ---
        double finalPrice = plugin.getShopManager().getDiscountedPrice(p, basePrice);
        // ---------------------------

        double balance = plugin.getEconomyManager().getBalance(p);

        if (balance < finalPrice) {
            p.sendMessage(ChatColor.RED + "Insufficient funds! You need $" + (int)finalPrice);
            p.playSound(p.getLocation(), Sound.VILLAGER_NO, 1f, 1f);
            return;
        }

        if (p.getInventory().firstEmpty() == -1) {
            p.sendMessage(ChatColor.RED + "Inventory full!");
            p.playSound(p.getLocation(), Sound.VILLAGER_NO, 1f, 1f);
            return;
        }

        // Transaction
        plugin.getEconomyManager().withdraw(p, finalPrice);

        // Deliver Item
        ItemStack display = shopItem.getRealItem();

        if (display.getType() == Material.BOOK && display.hasItemMeta() &&
                display.getItemMeta().getDisplayName().contains("Mystery")) {

            String name = display.getItemMeta().getDisplayName();
            String tier = name.contains("Legendary") ? "Legendary" : (name.contains("Rare") ? "Rare" : "Common");
            p.getInventory().addItem(plugin.getShopManager().resolveMysteryBook(tier));
            p.sendMessage(ChatColor.LIGHT_PURPLE + "You purchased a " + tier + " Mystery Book!");

        } else {
            p.getInventory().addItem(shopItem.getRealItem());

            p.sendMessage(ChatColor.GREEN + "Purchased item for $" + (int) finalPrice);
        }

        p.playSound(p.getLocation(), Sound.ORB_PICKUP, 1f, 1.5f);
    }
}
