package gg.theapex.core.gui;

import gg.theapex.core.ApexCore;
import gg.theapex.core.data.Punishment;
import gg.theapex.core.managers.PunishmentManager;
import gg.theapex.core.utils.ChatUtil;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.text.SimpleDateFormat;
import java.util.*;

public class ActivePunishmentsGUI implements Listener {

    private final ApexCore plugin;
    private final PunishmentManager manager;
    private final SimpleDateFormat sdf = new SimpleDateFormat("dd/MM/yy HH:mm");

    private final Map<UUID, Punishment.Type> filterCache = new HashMap<>();
    private final Map<UUID, Integer> pageCache = new HashMap<>();

    public ActivePunishmentsGUI(ApexCore plugin) {
        this.plugin  = plugin;
        this.manager = plugin.getPunishmentManager();
        plugin.getServer().getPluginManager().registerEvents(this, plugin);
    }

    public void open(Player staff, Punishment.Type filter, int page) {
        List<Punishment> active = manager.getAllActive(filter);
        int itemsPerPage = 28;
        int totalPages = Math.max(1, (int) Math.ceil((double) active.size() / itemsPerPage));
        int validPage = Math.max(1, Math.min(page, totalPages));

        filterCache.put(staff.getUniqueId(), filter);
        pageCache.put(staff.getUniqueId(), validPage);

        String filterLabel = filter == null ? "ALL" : filter.name();
        Inventory inv = Bukkit.createInventory(null, 54,
                ChatUtil.color("&8Active: &f" + filterLabel + " &7(p" + validPage + "/" + totalPages + ")"));

        fillBorder(inv);

        int start = (validPage - 1) * itemsPerPage;
        int end = Math.min(start + itemsPerPage, active.size());

        int[] slots = {
                10, 11, 12, 13, 14, 15, 16,
                19, 20, 21, 22, 23, 24, 25,
                28, 29, 30, 31, 32, 33, 34,
                37, 38, 39, 40, 41, 42, 43
        };

        int slotIdx = 0;
        for (int i = start; i < end; i++) {
            if (slotIdx >= slots.length) break;
            inv.setItem(slots[slotIdx++], createActiveItem(active.get(i)));
        }

        if (validPage > 1) {
            inv.setItem(45, item(Material.ARROW, (short) 0, "&e&l<- Previous", null));
        }
        inv.setItem(49, item(Material.BARRIER, (short) 0, "&c&lClose", null));
        if (validPage < totalPages) {
            inv.setItem(53, item(Material.ARROW, (short) 0, "&e&lNext ->", null));
        }

        staff.openInventory(inv);
        staff.playSound(staff.getLocation(), Sound.CHEST_OPEN, 1f, 1f);
    }

    private ItemStack createActiveItem(Punishment p) {
        short clay = (short) 5;
        if (p.getType() == Punishment.Type.BAN) clay = 14;
        else if (p.getType() == Punishment.Type.MUTE) clay = 4;
        else if (p.getType() == Punishment.Type.BLACKLIST) clay = 15;

        ItemStack item = new ItemStack(Material.STAINED_CLAY, 1, clay);
        ItemMeta meta = item.getItemMeta();
        meta.setDisplayName(ChatColor.GOLD + p.getTargetName() + ChatColor.GRAY + " — "
                + ChatColor.YELLOW + p.getType().name());

        List<String> lore = new ArrayList<>();
        lore.add(ChatColor.GRAY + "Reason: " + ChatColor.WHITE + p.getReason());
        lore.add(ChatColor.GRAY + "Staff: " + ChatColor.WHITE + p.getIssuer());
        lore.add(ChatColor.GRAY + "Since: " + ChatColor.WHITE + sdf.format(new Date(p.getCreated())));
        if (!p.isPermanent()) {
            lore.add(ChatColor.GRAY + "Expires: " + ChatColor.WHITE
                    + manager.formatDuration(p.getExpiry() - System.currentTimeMillis()));
        } else {
            lore.add(ChatColor.GRAY + "Duration: " + ChatColor.WHITE + "Permanent");
        }
        meta.setLore(lore);
        item.setItemMeta(meta);
        return item;
    }

    @EventHandler
    public void onClick(InventoryClickEvent e) {
        String title = e.getInventory().getTitle();
        if (title == null || !title.contains("Active:")) return;

        e.setCancelled(true);
        if (!(e.getWhoClicked() instanceof Player)) return;
        Player staff = (Player) e.getWhoClicked();
        if (e.getCurrentItem() == null) return;

        Punishment.Type filter = filterCache.get(staff.getUniqueId());
        int page = pageCache.getOrDefault(staff.getUniqueId(), 1);
        int slot = e.getRawSlot();

        if (slot == 49) {
            staff.closeInventory();
        } else if (slot == 45 && e.getCurrentItem().getType() == Material.ARROW) {
            open(staff, filter, page - 1);
        } else if (slot == 53 && e.getCurrentItem().getType() == Material.ARROW) {
            open(staff, filter, page + 1);
        }
    }

    private void fillBorder(Inventory inv) {
        ItemStack glass = item(Material.STAINED_GLASS_PANE, (short) 15, " ", null);
        for (int i = 0; i < 9; i++) inv.setItem(i, glass);
        for (int i = 45; i < 54; i++) inv.setItem(i, glass);
        for (int i = 0; i < 54; i += 9) inv.setItem(i, glass);
        for (int i = 8; i < 54; i += 9) inv.setItem(i, glass);
    }

    private ItemStack item(Material mat, short data, String name, String lore) {
        ItemStack item = new ItemStack(mat, 1, data);
        ItemMeta meta = item.getItemMeta();
        meta.setDisplayName(ChatUtil.color(name));
        if (lore != null) meta.setLore(Collections.singletonList(ChatUtil.color(lore)));
        item.setItemMeta(meta);
        return item;
    }
}
