package gg.theapex.core.gui;

import gg.theapex.core.ApexCore;
import gg.theapex.core.managers.ShopManager;
import gg.theapex.core.utils.ChatUtil;
import gg.theapex.core.utils.StackableItemUtil;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.logging.Level;

/**
 * Player-facing dollar shop GUI (page 1 main shop + page 2 black market).
 */
public final class ShopGUI implements Listener {

    /** Top-row chrome — keeps item grid slots 10-16 free for listings. */
    private static final int SLOT_BALANCE = 2;
    private static final int SLOT_TAB_MAIN = 3;
    private static final int SLOT_TAB_BM = 5;
    private static final int SLOT_DISCOUNT = 6;
    private static final int SLOT_ROTATION = 7;

    private final ApexCore plugin;

    public ShopGUI(ApexCore plugin) {
        this.plugin = plugin;
    }

    public static class ShopHolder implements InventoryHolder {
        private final int page;

        public ShopHolder(int page) {
            this.page = page;
        }

        public int getPage() {
            return page;
        }

        @Override
        public Inventory getInventory() {
            return null;
        }
    }

    public static void open(ApexCore plugin, Player player, int page) {
        if (page < 1 || page > 2) page = 1;
        ShopManager shop = plugin.getShopManager();
        if (shop == null) return;

        shop.maybeRotateBlackMarket(player, page);
        player.openInventory(buildInventory(plugin, player, page));
        player.playSound(player.getLocation(), Sound.CHEST_OPEN, 0.6f, 1.2f);
    }

    private static Inventory buildInventory(ApexCore plugin, Player player, int page) {
        ShopManager shop = plugin.getShopManager();
        String title = page == 1 ? ShopManager.TITLE_PAGE_1 : ShopManager.TITLE_PAGE_2;
        Inventory inv = Bukkit.createInventory(new ShopHolder(page), 54, title);

        fillFrame(inv);

        int discountPercent = shop.getDiscountPercent(player);

        inv.setItem(SLOT_BALANCE, balanceItem(plugin, player));
        inv.setItem(SLOT_TAB_MAIN, tabItem(Material.CHEST, "&aMain Shop", page == 1,
                "&7Consumables, gear, and essentials"));
        inv.setItem(SLOT_TAB_BM, tabItem(Material.NETHER_STAR, "&4Black Market", page == 2,
                "&7Rotating enchants and rare items",
                shop.isPageTwoBuiltinBlackMarket()
                        ? "&7Rotates in: &e" + formatDuration(
                        Math.max(0L, shop.getNextRotationTime() - System.currentTimeMillis()))
                        : "&7Static YAML listings"));

        if (discountPercent > 0) {
            inv.setItem(SLOT_DISCOUNT, discountItem(discountPercent));
        }

        if (page == 2 && shop.isPageTwoBuiltinBlackMarket()) {
            inv.setItem(SLOT_ROTATION, rotationItem(shop));
        }

        Map<Integer, ShopManager.ShopItem> items = shop.getPageItems(page);
        for (Map.Entry<Integer, ShopManager.ShopItem> entry : items.entrySet()) {
            int slot = entry.getKey();
            if (!shop.isShopItemSlot(slot) || isChromeSlot(slot, page, discountPercent, shop)) continue;
            int currentStock = shop.getStock(page, slot);
            inv.setItem(slot, entry.getValue().getDisplayStack(discountPercent, currentStock));
        }

        return inv;
    }

    @EventHandler
    public void onShopClick(InventoryClickEvent event) {
        if (!(event.getWhoClicked() instanceof Player)) return;
        if (!(event.getInventory().getHolder() instanceof ShopHolder)) return;

        event.setCancelled(true);
        Player player = (Player) event.getWhoClicked();
        ShopHolder holder = (ShopHolder) event.getInventory().getHolder();
        int page = holder.getPage();

        if (event.getClickedInventory() == null
                || !event.getClickedInventory().equals(event.getView().getTopInventory())) {
            return;
        }

        int slot = event.getSlot();
        ItemStack clicked = event.getCurrentItem();
        if (clicked == null || clicked.getType() == Material.AIR
                || clicked.getType() == Material.STAINED_GLASS_PANE) {
            return;
        }

        if (slot == SLOT_TAB_MAIN && page != 1) {
            player.playSound(player.getLocation(), Sound.CLICK, 0.5f, 1.2f);
            open(plugin, player, 1);
            return;
        }
        if (slot == SLOT_TAB_BM && page != 2) {
            player.playSound(player.getLocation(), Sound.CLICK, 0.5f, 1.2f);
            open(plugin, player, 2);
            return;
        }

        ShopManager shop = plugin.getShopManager();
        ShopManager.ShopItem shopItem = shop.getItem(page, slot);
        if (shopItem == null) return;

        int currentStock = shop.getStock(page, slot);
        if (currentStock == 0) {
            player.sendMessage(ChatUtil.channel("SHOP") + ChatUtil.color("&cThis item is sold out!"));
            player.playSound(player.getLocation(), Sound.VILLAGER_NO, 1f, 1f);
            return;
        }

        double finalPrice = shop.getDiscountedPrice(player, shopItem.getPrice());
        double balance = plugin.getEconomyManager().getBalance(player);

        if (balance < finalPrice) {
            player.sendMessage(ChatUtil.channel("SHOP") + ChatUtil.color("&cInsufficient funds. You need &f$"
                    + (int) finalPrice + "&c."));
            player.playSound(player.getLocation(), Sound.VILLAGER_NO, 1f, 1f);
            return;
        }

        if (!shopItem.isConsoleDelivery() && player.getInventory().firstEmpty() == -1) {
            player.sendMessage(ChatUtil.channel("SHOP") + ChatUtil.color("&cInventory full."));
            player.playSound(player.getLocation(), Sound.VILLAGER_NO, 1f, 1f);
            return;
        }

        if (!shop.tryConsumeStock(page, slot)) {
            player.sendMessage(ChatUtil.channel("SHOP") + ChatUtil.color("&cThis item just sold out!"));
            player.playSound(player.getLocation(), Sound.VILLAGER_NO, 1f, 1f);
            return;
        }

        plugin.getEconomyManager().withdraw(player, finalPrice);

        if (shopItem.isConsoleDelivery()) {
            List<String> cmds = shopItem.getConsoleCommands();
            for (String cmd : cmds) {
                if (cmd == null || cmd.trim().isEmpty()) continue;
                String formatted = cmd.replace("%player%", player.getName()).trim();
                try {
                    Bukkit.dispatchCommand(Bukkit.getConsoleSender(), formatted);
                } catch (Throwable t) {
                    plugin.getLogger().log(Level.SEVERE, "[Shop] Console reward command failed: " + formatted, t);
                }
            }
            player.sendMessage(ChatUtil.channel("SHOP") + ChatUtil.color("&aPurchase complete &8(&f$"
                    + (int) finalPrice + "&8)&a."));
        } else if (shopItem.getMysteryTier() != null) {
            StackableItemUtil.giveToPlayer(player, shop.resolveMysteryBook(shopItem.getMysteryTier()));
            player.sendMessage(ChatUtil.channel("SHOP") + ChatUtil.color("&d" + shopItem.getMysteryTier()
                    + " &7mystery book added."));
        } else {
            StackableItemUtil.giveToPlayer(player, shopItem.getRealItem());
            player.sendMessage(ChatUtil.channel("SHOP") + ChatUtil.color("&aPurchased for &f$"
                    + (int) finalPrice + "&a."));
        }

        player.playSound(player.getLocation(), Sound.ORB_PICKUP, 1f, 1.5f);
        open(plugin, player, page);
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onShopDrag(InventoryDragEvent event) {
        if (event.getView() == null) return;
        if (!(event.getView().getTopInventory().getHolder() instanceof ShopHolder)) return;

        int top = event.getView().getTopInventory().getSize();
        for (int raw : event.getRawSlots()) {
            if (raw < top) {
                event.setCancelled(true);
                return;
            }
        }
    }

    private static void fillFrame(Inventory inv) {
        ItemStack dark = pane((short) 15, " ");
        ItemStack border = pane((short) 7, " ");
        ItemStack accent = pane((short) 4, " ");
        ItemStack mid = pane((short) 8, " ");

        for (int i = 0; i < 9; i++) {
            inv.setItem(i, (i == 0 || i == 8) ? accent : border);
        }
        for (int i = 45; i < 54; i++) {
            inv.setItem(i, (i == 45 || i == 53) ? accent : border);
        }
        for (int row = 1; row <= 4; row++) {
            inv.setItem(row * 9, mid);
            inv.setItem(row * 9 + 8, mid);
        }
        for (int row = 1; row <= 4; row++) {
            for (int col = 1; col <= 7; col++) {
                inv.setItem(row * 9 + col, dark);
            }
        }
    }

    private static ItemStack pane(short colorData, String name) {
        ItemStack item = new ItemStack(Material.STAINED_GLASS_PANE, 1, colorData);
        ItemMeta meta = item.getItemMeta();
        meta.setDisplayName(ChatUtil.color(name));
        item.setItemMeta(meta);
        return item;
    }

    private static ItemStack balanceItem(ApexCore plugin, Player player) {
        ItemStack item = new ItemStack(Material.GOLD_NUGGET);
        ItemMeta meta = item.getItemMeta();
        meta.setDisplayName(ChatUtil.color("&6&lYour Balance"));
        List<String> lore = new ArrayList<>();
        lore.add(ChatUtil.color("&8&m─────────────────"));
        lore.add(ChatUtil.color("  &a$" + (int) plugin.getEconomyManager().getBalance(player)));
        lore.add(ChatUtil.color("&8&m─────────────────"));
        meta.setLore(lore);
        item.setItemMeta(meta);
        return item;
    }

    private static ItemStack tabItem(Material mat, String label, boolean active, String... loreLines) {
        ItemStack item = new ItemStack(active ? Material.EMERALD : mat);
        ItemMeta meta = item.getItemMeta();
        String stripped = ChatColor.stripColor(ChatUtil.color(label));
        meta.setDisplayName(active
                ? ChatUtil.color("&a&l▶ " + stripped)
                : ChatUtil.color("&7" + stripped));
        List<String> lore = new ArrayList<>();
        for (String line : loreLines) {
            lore.add(ChatUtil.color(line));
        }
        if (!active) {
            lore.add(ChatUtil.color("&7Click to switch."));
        }
        meta.setLore(lore);
        item.setItemMeta(meta);
        return item;
    }

    private static ItemStack discountItem(int percent) {
        ItemStack item = new ItemStack(Material.PAPER);
        ItemMeta meta = item.getItemMeta();
        meta.setDisplayName(ChatUtil.color("&e&lRank Discount"));
        List<String> lore = new ArrayList<>();
        lore.add(ChatUtil.color("&8&m─────────────────"));
        lore.add(ChatUtil.color("  &e" + percent + "% &7off all items"));
        lore.add(ChatUtil.color("  &8(Rank perk)"));
        lore.add(ChatUtil.color("&8&m─────────────────"));
        meta.setLore(lore);
        item.setItemMeta(meta);
        return item;
    }

    private static ItemStack rotationItem(ShopManager shop) {
        ItemStack item = new ItemStack(Material.WATCH);
        ItemMeta meta = item.getItemMeta();
        meta.setDisplayName(ChatUtil.color("&6&lNext Rotation"));
        List<String> lore = new ArrayList<>();
        lore.add(ChatUtil.color("&8&m─────────────────"));
        lore.add(ChatUtil.color("  &7New stock in &e" + formatDuration(
                Math.max(0L, shop.getNextRotationTime() - System.currentTimeMillis()))));
        lore.add(ChatUtil.color("  &7Interval: &f" + shop.getRotationHours() + "h"));
        lore.add(ChatUtil.color("&8&m─────────────────"));
        meta.setLore(lore);
        item.setItemMeta(meta);
        return item;
    }

    private static boolean isChromeSlot(int slot, int page, int discountPercent, ShopManager shop) {
        if (slot == SLOT_BALANCE || slot == SLOT_TAB_MAIN || slot == SLOT_TAB_BM) return true;
        if (slot == SLOT_DISCOUNT && discountPercent > 0) return true;
        return slot == SLOT_ROTATION && page == 2 && shop.isPageTwoBuiltinBlackMarket();
    }

    private static String formatDuration(long ms) {
        long totalSec = Math.max(0, ms / 1000L);
        long hours = totalSec / 3600L;
        long minutes = (totalSec % 3600L) / 60L;
        if (hours > 0) return hours + "h " + String.format("%02dm", minutes);
        if (minutes > 0) return minutes + "m";
        return totalSec + "s";
    }
}
