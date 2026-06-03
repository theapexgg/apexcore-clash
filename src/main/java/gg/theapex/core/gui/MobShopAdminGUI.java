package gg.theapex.core.gui;

import gg.theapex.core.ApexCore;
import gg.theapex.core.crates.Crate;
import gg.theapex.core.managers.MobCoinManager;
import gg.theapex.core.mobshop.MobShopEntry;
import gg.theapex.core.utils.ApexTheme;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Interactive MobShop admin console (handler-routed, same pattern as {@link CrateAdminGUI}).
 */
public final class MobShopAdminGUI implements Listener {

    public static final String MAIN_TITLE = color("&8\u00BB &6&lMOB SHOP ADMIN &8\u00AB");
    public static final String TAB_PREFIX = color("&8\u00BB &e&lMOB SHOP &8\u00AB &f");

    private static final int[] CENTER_SLOTS = {
            10, 11, 12, 13, 14, 15, 16,
            19, 20, 21, 22, 23, 24, 25,
            28, 29, 30, 31, 32, 33, 34,
            37, 38, 39, 40, 41, 42, 43
    };

    private final ApexCore plugin;

    public MobShopAdminGUI(ApexCore plugin) {
        this.plugin = plugin;
    }

    public static class MainHolder implements InventoryHolder {
        @Override public Inventory getInventory() { return null; }
    }

    public static class TabHolder implements InventoryHolder {
        private final String tab;
        private final int page;
        private final Map<Integer, Integer> slotToIndex;

        public TabHolder(String tab, int page, Map<Integer, Integer> slotToIndex) {
            this.tab = tab;
            this.page = page;
            this.slotToIndex = slotToIndex;
        }

        public String getTab() { return tab; }
        public int getPage() { return page; }
        public Integer getEntryIndex(int slot) { return slotToIndex.get(slot); }

        @Override public Inventory getInventory() { return null; }
    }

    public static void openMain(Player player) {
        ApexCore core = ApexCore.getInstance();
        MobCoinManager shop = core.getMobCoinManager();
        if (shop == null) {
            player.sendMessage(ApexTheme.prefix("&cMobShop is not loaded."));
            return;
        }

        Inventory inv = Bukkit.createInventory(new MainHolder(), 54, MAIN_TITLE);
        fillFrame(inv);

        inv.setItem(4, simpleItem(Material.GOLD_NUGGET, "&6&lMobShop Control",
                "&7Total listings: &f" + shop.countAllEntries(),
                "&7Util pool: &f" + shop.getRotatingPoolSize() + " &8(&f" + shop.getActiveRotatingCount() + " active&8)",
                "&7Next util rotation: &e" + formatDuration(Math.max(0L, shop.getNextRotateAt() - System.currentTimeMillis())),
                "",
                "&7Pick a category below."));

        inv.setItem(20, categoryItem(Material.DIAMOND_HELMET, "&b&lArmor", MobCoinManager.TAB_ARMOR, shop));
        inv.setItem(21, categoryItem(Material.DIAMOND_SWORD, "&c&lWeapons", MobCoinManager.TAB_WEAPONS, shop));
        inv.setItem(22, categoryItem(Material.BLAZE_POWDER, "&e&lUtil Pool", MobCoinManager.TAB_UTIL, shop));
        inv.setItem(23, categoryItem(Material.TRIPWIRE_HOOK, "&d&lKeys", MobCoinManager.TAB_KEYS, shop));

        inv.setItem(31, simpleItem(Material.ENDER_CHEST, "&a&lPreview Player Shop",
                "&7Opens the live MobShop GUI",
                "&7exactly as players see it.",
                "",
                "&eClick to preview!"));

        long rotateHours = Math.max(1L, shop.getRotationMs() / (60L * 60L * 1000L));
        inv.setItem(13, simpleItem(Material.WATCH, "&6&lRotation Timer",
                "&7Hours between util rotations: &f" + rotateHours,
                "",
                "&eLeft-click: &a+1 hour",
                "&eRight-click: &c-1 hour",
                "&eShift-left: &a+6 hours",
                "&eShift-right: &c-6 hours"));

        inv.setItem(14, simpleItem(Material.HOPPER, "&6&lActive Util Slots",
                "&7Items shown per rotation: &f" + shop.getRotatingShow(),
                "",
                "&eLeft-click: &a+1",
                "&eRight-click: &c-1",
                "&eShift-left: &a+3",
                "&eShift-right: &c-3"));

        inv.setItem(40, simpleItem(Material.NETHER_STAR, "&d&lForce Util Rotation",
                "&7Immediately reshuffles which util",
                "&7pool items are on sale.",
                "",
                "&eClick to rotate now!"));

        inv.setItem(45, simpleItem(Material.REDSTONE, "&c&lReload mobshop.yml",
                "&7Re-read config from disk.",
                "&7Overwrites in-memory edits if",
                "&7the file changed externally."));
        inv.setItem(49, simpleItem(Material.BOOK, "&6&lEditor Help",
                "&7Armor / Weapons / Keys: fixed listings.",
                "&7Util Pool: rotates daily (configurable).",
                "",
                "&7In category editor:",
                "&f• &7Click inventory item → add listing",
                "&f• &7Left/Right: ±100 MobCoins",
                "&f• &7Shift ±: ±1000 MobCoins",
                "&f• &7Middle (util): toggle random P5U5",
                "&f• &7Drop (Q): remove listing"));

        player.openInventory(inv);
        player.playSound(player.getLocation(), Sound.CHEST_OPEN, 0.6f, 1.2f);
    }

    public static void openTabEditor(Player player, String tab) {
        openTabEditor(player, tab, 1);
    }

    public static void openTabEditor(Player player, String tab, int page) {
        MobCoinManager shop = ApexCore.getInstance().getMobCoinManager();
        if (shop == null) return;

        List<MobShopEntry> entries = shop.getTabEntries(tab);
        int perPage = CENTER_SLOTS.length;
        int totalPages = Math.max(1, (int) Math.ceil(entries.size() / (double) perPage));
        if (page < 1) page = 1;
        if (page > totalPages) page = totalPages;
        int start = (page - 1) * perPage;
        int end = Math.min(start + perPage, entries.size());

        Map<Integer, Integer> slotMap = new HashMap<Integer, Integer>();
        Inventory inv = Bukkit.createInventory(new TabHolder(tab, page, slotMap), 54,
                TAB_PREFIX + shop.getTabDisplayName(tab) + color(" &7p") + page);

        fillFrame(inv);

        for (int i = start; i < end; i++) {
            int slot = CENTER_SLOTS[i - start];
            slotMap.put(slot, i);
            inv.setItem(slot, entries.get(i).asAdminDisplayItem(i, tab));
        }

        inv.setItem(4, simpleItem(Material.BOOK, "&b&l" + shop.getTabDisplayName(tab) + " Editor",
                "&7Listings: &f" + entries.size(),
                "&7Page: &f" + page + "/" + totalPages,
                "",
                "&7Click any item in your inventory",
                "&7below to add it as a new listing.",
                MobCoinManager.TAB_UTIL.equals(tab)
                        ? "&7Middle-click a listing: toggle random P5U5."
                        : ""));

        if (page > 1) {
            inv.setItem(48, simpleItem(Material.ARROW, "&e\u00AB Previous", "&7Page " + (page - 1)));
        }
        if (page < totalPages) {
            inv.setItem(50, simpleItem(Material.ARROW, "&e\u00BB Next", "&7Page " + (page + 1)));
        }

        inv.setItem(45, simpleItem(Material.ARROW, "&c\u00AB Back", "&7Return to MobShop admin home"));
        inv.setItem(49, simpleItem(Material.EMERALD, "&a&lSaved",
                "&7Changes auto-save to mobshop.yml",
                "&7when you edit prices or listings."));

        player.openInventory(inv);
        player.playSound(player.getLocation(), Sound.CHEST_OPEN, 0.5f, 1.1f);
    }

    @EventHandler
    public void onInventoryDrag(InventoryDragEvent event) {
        Inventory top = event.getView().getTopInventory();
        if (top == null) return;
        InventoryHolder holder = top.getHolder();
        if (!(holder instanceof MainHolder || holder instanceof TabHolder)) return;
        int topSize = top.getSize();
        for (int raw : event.getRawSlots()) {
            if (raw < topSize) {
                event.setCancelled(true);
                return;
            }
        }
    }

    @EventHandler
    public void onInventoryClick(InventoryClickEvent event) {
        if (!(event.getWhoClicked() instanceof Player)) return;

        Inventory top = event.getView().getTopInventory();
        if (top == null) return;
        InventoryHolder holder = top.getHolder();
        if (!(holder instanceof MainHolder || holder instanceof TabHolder)) return;

        Player player = (Player) event.getWhoClicked();
        MobCoinManager shop = plugin.getMobCoinManager();
        if (shop == null) return;

        boolean inTop = event.getClickedInventory() != null && event.getClickedInventory().equals(top);

        if (!inTop) {
            if (holder instanceof TabHolder) {
                event.setCancelled(true);
                ItemStack clicked = event.getCurrentItem();
                if (clicked == null || clicked.getType() == Material.AIR) return;
                MobShopEntry entry = resolveEntryFromItem(clicked);
                if (entry == null) {
                    player.sendMessage(ApexTheme.prefix("&cCould not add that item."));
                    return;
                }
                shop.addTabEntry(((TabHolder) holder).getTab(), entry);
                player.sendMessage(ApexTheme.prefix("&aAdded &f" + entry.getName()
                        + " &7to &f" + shop.getTabDisplayName(((TabHolder) holder).getTab()) + "&7."));
                player.playSound(player.getLocation(), Sound.ORB_PICKUP, 1f, 1.6f);
                openTabEditor(player, ((TabHolder) holder).getTab(), ((TabHolder) holder).getPage());
            } else {
                event.setCancelled(true);
            }
            return;
        }

        event.setCancelled(true);
        int slot = event.getSlot();

        if (holder instanceof MainHolder) {
            handleMainClick(player, event, shop, slot);
        } else {
            handleTabClick(player, event, shop, (TabHolder) holder, slot);
        }
    }

    private void handleMainClick(Player player, InventoryClickEvent event, MobCoinManager shop, int slot) {
        switch (slot) {
            case 20:
                openTabEditor(player, MobCoinManager.TAB_ARMOR);
                return;
            case 21:
                openTabEditor(player, MobCoinManager.TAB_WEAPONS);
                return;
            case 22:
                openTabEditor(player, MobCoinManager.TAB_UTIL);
                return;
            case 23:
                openTabEditor(player, MobCoinManager.TAB_KEYS);
                return;
            case 31:
                player.closeInventory();
                shop.openShop(player);
                return;
            case 13:
                adjustRotationHours(shop, event.getClick());
                openMain(player);
                player.sendMessage(ApexTheme.prefix("&7Util rotation interval updated."));
                return;
            case 14:
                adjustRotatingShow(shop, event.getClick());
                openMain(player);
                player.sendMessage(ApexTheme.prefix("&7Active util slot count updated."));
                return;
            case 40:
                shop.forceRotateUtilStock();
                player.sendMessage(ApexTheme.prefix("&aUtil stock rotated."));
                player.playSound(player.getLocation(), Sound.LEVEL_UP, 0.7f, 1.4f);
                openMain(player);
                return;
            case 45:
                shop.reloadShopFromFile();
                shop.forceRotateUtilStock();
                player.sendMessage(ApexTheme.prefix("&aReloaded mobshop.yml."));
                player.playSound(player.getLocation(), Sound.LEVEL_UP, 0.6f, 1.2f);
                openMain(player);
                return;
            default:
                break;
        }
    }

    private void handleTabClick(Player player, InventoryClickEvent event, MobCoinManager shop,
                                TabHolder holder, int slot) {
        String tab = holder.getTab();
        int page = holder.getPage();

        if (slot == 45) {
            openMain(player);
            return;
        }
        if (slot == 48 && page > 1) {
            openTabEditor(player, tab, page - 1);
            return;
        }
        if (slot == 50) {
            openTabEditor(player, tab, page + 1);
            return;
        }

        Integer index = holder.getEntryIndex(slot);
        if (index == null) return;

        ClickType type = event.getClick();
        if (type == ClickType.DROP || type == ClickType.CONTROL_DROP) {
            shop.removeTabEntry(tab, index);
            player.sendMessage(ApexTheme.prefix("&cRemoved listing #" + (index + 1) + "."));
            openTabEditor(player, tab, page);
            return;
        }
        if (type == ClickType.MIDDLE && MobCoinManager.TAB_UTIL.equals(tab)) {
            shop.toggleTabEntryRandomP5u5(tab, index);
            MobShopEntry entry = shop.getTabEntry(tab, index);
            boolean on = entry != null && entry.isRandomP5u5();
            player.sendMessage(ApexTheme.prefix("&7Random P5U5 pricing: " + (on ? "&aON" : "&cOFF")));
            openTabEditor(player, tab, page);
            return;
        }
        if (type == ClickType.SHIFT_LEFT) {
            shop.adjustTabEntryCost(tab, index, 1000);
        } else if (type == ClickType.SHIFT_RIGHT) {
            shop.adjustTabEntryCost(tab, index, -1000);
        } else if (type == ClickType.LEFT) {
            shop.adjustTabEntryCost(tab, index, 100);
        } else if (type == ClickType.RIGHT) {
            shop.adjustTabEntryCost(tab, index, -100);
        } else {
            return;
        }

        MobShopEntry entry = shop.getTabEntry(tab, index);
        if (entry != null) {
            player.sendMessage(ApexTheme.prefix("&7Price for &f" + entry.getName() + "&7: &6" + entry.getCost() + " MC"));
        }
        player.playSound(player.getLocation(), Sound.CLICK, 0.5f, 1.3f);
        openTabEditor(player, tab, page);
    }

    private static void adjustRotationHours(MobCoinManager shop, ClickType click) {
        long hours = Math.max(1L, shop.getRotationMs() / (60L * 60L * 1000L));
        if (click == ClickType.LEFT) hours++;
        else if (click == ClickType.RIGHT) hours = Math.max(1L, hours - 1);
        else if (click == ClickType.SHIFT_LEFT) hours += 6;
        else if (click == ClickType.SHIFT_RIGHT) hours = Math.max(1L, hours - 6);
        else return;
        shop.setRotationHours(hours);
    }

    private static void adjustRotatingShow(MobCoinManager shop, ClickType click) {
        int show = shop.getRotatingShow();
        if (click == ClickType.LEFT) show++;
        else if (click == ClickType.RIGHT) show = Math.max(1, show - 1);
        else if (click == ClickType.SHIFT_LEFT) show += 3;
        else if (click == ClickType.SHIFT_RIGHT) show = Math.max(1, show - 3);
        else return;
        shop.setRotatingShow(show);
    }

    private MobShopEntry resolveEntryFromItem(ItemStack item) {
        if (plugin.getCrateManager() != null) {
            for (Crate crate : plugin.getCrateManager().getCrates()) {
                ItemStack key = crate.getKeyItem();
                if (key == null || key.getType() == Material.AIR) continue;
                if (itemsMatchKey(item, key)) {
                    ItemStack display = key.clone();
                    display.setAmount(1);
                    return new MobShopEntry(
                            ChatColor.stripColor(color(crate.getDisplayName())) + " Key",
                            5000,
                            "1x crate key",
                            display,
                            crate.getId(),
                            1);
                }
            }
        }
        return MobShopEntry.fromHeldItem(item, 1000);
    }

    private static boolean itemsMatchKey(ItemStack held, ItemStack key) {
        if (held.getType() != key.getType()) return false;
        if (!held.hasItemMeta() || !key.hasItemMeta()) return held.getType() == Material.TRIPWIRE_HOOK;
        String a = held.getItemMeta().getDisplayName();
        String b = key.getItemMeta().getDisplayName();
        return a != null && a.equals(b);
    }

    private static ItemStack categoryItem(Material mat, String title, String tab, MobCoinManager shop) {
        int count = shop.getTabEntries(tab).size();
        return simpleItem(mat, title,
                "&7Listings: &f" + count,
                "",
                "&eClick to edit!");
    }

    private static ItemStack simpleItem(Material mat, String displayName, String... lore) {
        ItemStack it = new ItemStack(mat);
        ItemMeta meta = it.getItemMeta();
        if (meta == null) return it;
        meta.setDisplayName(color(displayName));
        if (lore != null && lore.length > 0) {
            List<String> lines = new ArrayList<String>();
            for (String l : lore) lines.add(color(l));
            meta.setLore(lines);
        }
        it.setItemMeta(meta);
        return it;
    }

    private static void fillFrame(Inventory inv) {
        ItemStack gold  = glassPane((short) 1);
        ItemStack black = glassPane((short) 15);
        ItemStack gray  = glassPane((short) 7);
        int size = inv.getSize();
        for (int i = 0; i < size; i++) {
            boolean top = i < 9;
            boolean bot = i >= size - 9;
            boolean side = i % 9 == 0 || i % 9 == 8;
            boolean corner = i == 0 || i == 8 || i == size - 9 || i == size - 1;
            if (corner) inv.setItem(i, gold);
            else if (top || bot) inv.setItem(i, black);
            else if (side) inv.setItem(i, gray);
        }
    }

    private static ItemStack glassPane(short data) {
        ItemStack it = new ItemStack(Material.STAINED_GLASS_PANE, 1, data);
        ItemMeta m = it.getItemMeta();
        if (m != null) {
            m.setDisplayName(" ");
            it.setItemMeta(m);
        }
        return it;
    }

    private static String formatDuration(long ms) {
        long totalSec = Math.max(0, ms / 1000L);
        long hours = totalSec / 3600L;
        long minutes = (totalSec % 3600L) / 60L;
        if (hours > 0) return hours + "h " + String.format("%02dm", minutes);
        if (minutes > 0) return minutes + "m";
        return totalSec + "s";
    }

    private static String color(String s) {
        return s == null ? "" : ChatColor.translateAlternateColorCodes('&', s);
    }
}
