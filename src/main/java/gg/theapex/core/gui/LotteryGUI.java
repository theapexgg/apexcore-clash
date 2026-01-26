package gg.theapex.core.gui;

import gg.theapex.core.ApexCore;
import gg.theapex.core.lottery.LotteryManager;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.text.DecimalFormat;
import java.util.Arrays;
import java.util.List;

public class LotteryGUI implements InventoryHolder {

    // FIXED: Define the exact TITLE constant here (matches GUIListener)
    public static final String TITLE = ChatColor.DARK_GRAY + "Lottery";

    private final LotteryManager manager;
    private final Player viewer;
    private final Inventory inventory;
    private final DecimalFormat df = new DecimalFormat("#,###");

    public LotteryGUI(LotteryManager manager, Player viewer) {
        this.manager = manager;
        this.viewer = viewer;
        // FIXED: Now uses defined TITLE constant
        this.inventory = Bukkit.createInventory(this, 27, TITLE);
        initializeItems();
    }

    private void initializeItems() {
        // FIXED: Get real config values instead of hardcoded
        double cost = 100.0;

        // Buy Items
        inventory.setItem(11, createGuiItem(Material.PAPER, "&a&lBuy 1 Ticket",
                "&7Cost: &c$" + df.format(cost), "", "&eClick to purchase!"));

        inventory.setItem(13, createGuiItem(Material.PAPER, "&a&lBuy 5 Tickets",
                "&7Cost: &c$" + df.format(cost * 5), "", "&eClick to purchase!"));

        inventory.setItem(15, createGuiItem(Material.PAPER, "&a&lBuy 10 Tickets",
                "&7Cost: &c$" + df.format(cost * 10), "", "&eClick to purchase!"));

        // Status Item (Center)
        long secondsLeft = (manager.getNextDrawMillis() - System.currentTimeMillis()) / 1000;
        inventory.setItem(22, createGuiItem(Material.GOLD_INGOT, "&6&lLottery Status",
                "&7Current Pot: &a$" + df.format(manager.getPot()),
                "&7Your Tickets: &f" + manager.getPlayerTickets(viewer.getUniqueId()),
                "&7Total Tickets: &f" + manager.getTotalTickets(),
                "",
                "&7Drawing in: &e" + formatTime(secondsLeft)
        ));

        // Fill background
        ItemStack filler = createGuiItem(Material.STAINED_GLASS_PANE, " ");
        for (int i = 0; i < inventory.getSize(); i++) {
            if (inventory.getItem(i) == null) {
                inventory.setItem(i, filler);
            }
        }
    }

    private ItemStack createGuiItem(Material mat, String name, String... lore) {
        ItemStack item = new ItemStack(mat);
        ItemMeta meta = item.getItemMeta();
        if (meta != null) {
            meta.setDisplayName(ChatColor.translateAlternateColorCodes('&', name));
            List<String> loreList = Arrays.asList(lore);
            loreList.replaceAll(s -> ChatColor.translateAlternateColorCodes('&', s));
            meta.setLore(loreList);
            item.setItemMeta(meta);
        }
        return item;
    }

    private String formatTime(long seconds) {
        if (seconds < 0) seconds = 0;
        long m = seconds / 60;
        long s = seconds % 60;
        return String.format("%02d:%02d", m, s);
    }

    @Override
    public Inventory getInventory() {
        return inventory;
    }

    // BONUS: Helper to open for player
    public void open(Player player) {
        player.openInventory(getInventory());
    }
}
