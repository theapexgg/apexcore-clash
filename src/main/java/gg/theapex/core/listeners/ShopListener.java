package gg.theapex.core.listeners;

import gg.theapex.core.ApexCore;
import gg.theapex.core.managers.ShopManager;
import gg.theapex.core.utils.ChatUtil;
import gg.theapex.core.utils.StackableItemUtil;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.inventory.ItemStack;

import java.util.List;
import java.util.logging.Level;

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

        // Check stock availability
        int currentStock = plugin.getShopManager().getStock(page, slot);
        if (currentStock == 0) {
            p.sendMessage(ChatUtil.channel("SHOP") + ChatUtil.color("&cThis item is sold out!"));
            p.playSound(p.getLocation(), Sound.VILLAGER_NO, 1f, 1f);
            return;
        }

        double basePrice = shopItem.getPrice();

        // --- RANK DISCOUNT LOGIC ---
        double finalPrice = plugin.getShopManager().getDiscountedPrice(p, basePrice);
        // ---------------------------

        double balance = plugin.getEconomyManager().getBalance(p);

        if (balance < finalPrice) {
            p.sendMessage(ChatUtil.channel("SHOP") + ChatUtil.color("&cInsufficient funds. You need &f$"
                    + (int) finalPrice + "&c."));
            p.playSound(p.getLocation(), Sound.VILLAGER_NO, 1f, 1f);
            return;
        }

        if (!shopItem.isConsoleDelivery() && p.getInventory().firstEmpty() == -1) {
            p.sendMessage(ChatUtil.channel("SHOP") + ChatUtil.color("&cInventory full."));
            p.playSound(p.getLocation(), Sound.VILLAGER_NO, 1f, 1f);
            return;
        }

        // Consume one unit of stock (thread-safe; re-checks inside)
        if (!plugin.getShopManager().tryConsumeStock(page, slot)) {
            p.sendMessage(ChatUtil.channel("SHOP") + ChatUtil.color("&cThis item just sold out!"));
            p.playSound(p.getLocation(), Sound.VILLAGER_NO, 1f, 1f);
            return;
        }

        // Transaction
        plugin.getEconomyManager().withdraw(p, finalPrice);

        if (shopItem.isConsoleDelivery()) {
            List<String> cmds = shopItem.getConsoleCommands();
            for (String cmd : cmds) {
                if (cmd == null || cmd.trim().isEmpty()) continue;
                String formatted = cmd.replace("%player%", p.getName()).trim();
                try {
                    Bukkit.dispatchCommand(Bukkit.getConsoleSender(), formatted);
                } catch (Throwable t) {
                    plugin.getLogger().log(Level.SEVERE, "[Shop] Console reward command failed: " + formatted, t);
                }
            }
            p.sendMessage(ChatUtil.channel("SHOP") + ChatUtil.color("&aPurchase complete &8(&f$"
                    + (int) finalPrice + "&8)&a."));
        } else if (shopItem.getMysteryTier() != null) {
            String tier = shopItem.getMysteryTier();
            p.getInventory().addItem(plugin.getShopManager().resolveMysteryBook(tier));
            p.sendMessage(ChatUtil.channel("SHOP") + ChatUtil.color("&d" + tier + " &7mystery book added."));
        } else {
            StackableItemUtil.giveToPlayer(p, shopItem.getRealItem());
            p.sendMessage(ChatUtil.channel("SHOP") + ChatUtil.color("&aPurchased for &f$"
                    + (int) finalPrice + "&a."));
        }

        p.playSound(p.getLocation(), Sound.ORB_PICKUP, 1f, 1.5f);
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onShopDrag(InventoryDragEvent e) {
        if (e.getView() == null) return;
        String title = e.getView().getTitle();
        if (!ShopManager.TITLE_PAGE_1.equals(title) && !ShopManager.TITLE_PAGE_2.equals(title)) return;

        int top = e.getView().getTopInventory().getSize();
        for (int raw : e.getRawSlots()) {
            if (raw < top) {
                e.setCancelled(true);
                return;
            }
        }
    }
}
