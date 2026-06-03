package gg.theapex.core.gui;

import gg.theapex.core.ApexCore;
import gg.theapex.core.managers.FilterCatalog;
import gg.theapex.core.managers.FilterManager;
import gg.theapex.core.utils.ChatUtil;
import gg.theapex.core.utils.ItemBuilder;
import gg.theapex.core.utils.ItemFilterUtil;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.util.ArrayList;
import java.util.List;

/**
 * Smart KitPvP Item Filter — paginated Apex-styled GUI with category tabs and presets.
 */
public class FilterGUI implements Listener {

    public static String inventoryTitle() {
        return ChatUtil.color("&8&l✦ &6&lItem Filter &8&l✦");
    }

    private static final String DIVIDER = "&8▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬";

    private static final int SLOT_HEADER = 4;
    private static final int[] TAB_SLOTS = {11, 12, 13, 14, 15};
    private static final int[] ITEM_SLOTS = {
            19, 20, 21, 22, 23, 24, 25,
            28, 29, 30, 31, 32, 33, 34,
            37, 38, 39, 40, 41, 42, 43
    };
    private static final int ITEMS_PER_PAGE = ITEM_SLOTS.length;

    private static final int SLOT_PREV = 45;
    private static final int SLOT_PRESET_START = 46;
    private static final int SLOT_TOGGLE = 49;
    private static final int SLOT_NEXT = 53;

    private final ApexCore plugin;

    public FilterGUI(ApexCore plugin) {
        this.plugin = plugin;
    }

    public void open(Player player) {
        open(player, defaultCategory(), 0);
    }

    public void open(Player player, String categoryId, int page) {
        FilterCatalog catalog = plugin.getFilterManager().getCatalog();
        List<String> order = catalog.getCategoryOrder();
        if (order.isEmpty()) {
            player.sendMessage(ChatUtil.color("&cItem filter catalog is not loaded."));
            return;
        }
        if (categoryId == null || catalog.getCategory(categoryId) == null) {
            categoryId = order.get(0);
        }

        FilterHolder holder = new FilterHolder(categoryId, page);
        Inventory inv = Bukkit.createInventory(holder, 54, inventoryTitle());
        holder.bind(inv);
        render(player, inv, holder);
        player.openInventory(inv);
        player.playSound(player.getLocation(), Sound.CHEST_OPEN, 0.6f, 1.1f);
    }

    private String defaultCategory() {
        List<String> order = plugin.getFilterManager().getCatalog().getCategoryOrder();
        return order.isEmpty() ? "combat" : order.get(0);
    }

    private void render(Player player, Inventory inv, FilterHolder holder) {
        fillBorder(inv);
        fillInnerDark(inv);

        FilterManager fm = plugin.getFilterManager();
        FilterCatalog catalog = fm.getCatalog();
        boolean enabled = fm.isFilterEnabled(player);
        int filteredCount = fm.getFilteredKeys(player).size();

        inv.setItem(SLOT_HEADER, buildHeader(enabled, filteredCount));
        renderTabs(inv, catalog, holder.getCategoryId());
        renderGrid(player, inv, catalog, holder);
        renderBottomBar(player, inv, fm, catalog, holder);
    }

    private void renderTabs(Inventory inv, FilterCatalog catalog, String activeId) {
        List<String> order = catalog.getCategoryOrder();
        for (int i = 0; i < TAB_SLOTS.length; i++) {
            if (i >= order.size()) {
                inv.setItem(TAB_SLOTS[i], glass((short) 15));
                continue;
            }
            String catId = order.get(i);
            FilterCatalog.Category cat = catalog.getCategory(catId);
            boolean active = catId.equals(activeId);
            inv.setItem(TAB_SLOTS[i], buildTab(cat, active));
        }
    }

    private void renderGrid(Player player, Inventory inv, FilterCatalog catalog, FilterHolder holder) {
        FilterCatalog.Category cat = catalog.getCategory(holder.getCategoryId());
        if (cat == null) return;

        List<String> items = cat.getItems();
        int page = holder.getPage();
        int start = page * ITEMS_PER_PAGE;

        FilterManager fm = plugin.getFilterManager();
        for (int i = 0; i < ITEM_SLOTS.length; i++) {
            int index = start + i;
            if (index < items.size()) {
                String key = items.get(index);
                inv.setItem(ITEM_SLOTS[i], buildFilterItem(key, fm.isKeyFiltered(player, key)));
            } else {
                inv.setItem(ITEM_SLOTS[i], glass((short) 15));
            }
        }
    }

    private void renderBottomBar(Player player, Inventory inv, FilterManager fm,
                                 FilterCatalog catalog, FilterHolder holder) {
        FilterCatalog.Category cat = catalog.getCategory(holder.getCategoryId());
        int totalPages = cat == null ? 1 : Math.max(1, (int) Math.ceil(cat.getItems().size() / (double) ITEMS_PER_PAGE));
        int page = holder.getPage();

        inv.setItem(SLOT_PREV, page > 0
                ? navItem(Material.ARROW, "&e&lPrevious Page", "&7Page &f" + page + "&7/&f" + totalPages)
                : glass((short) 15));

        List<FilterCatalog.Preset> presets = catalog.getPresets();
        int presetUi = 0;
        for (FilterCatalog.Preset preset : presets) {
            if (preset.isClear()) continue;
            if (presetUi >= 3) break;
            inv.setItem(SLOT_PRESET_START + presetUi, buildPreset(preset));
            presetUi++;
        }
        for (int i = presetUi; i < 3; i++) {
            inv.setItem(SLOT_PRESET_START + i, glass((short) 15));
        }

        inv.setItem(SLOT_TOGGLE, buildToggle(fm.isFilterEnabled(player)));

        for (FilterCatalog.Preset preset : presets) {
            if (preset.isClear()) {
                inv.setItem(50, buildPreset(preset));
                break;
            }
        }

        inv.setItem(SLOT_NEXT, page < totalPages - 1
                ? navItem(Material.ARROW, "&e&lNext Page", "&7Page &f" + (page + 2) + "&7/&f" + totalPages)
                : glass((short) 15));
    }

    @EventHandler
    public void onFilterClick(InventoryClickEvent event) {
        if (!(event.getWhoClicked() instanceof Player)) return;
        if (event.getInventory() == null || !inventoryTitle().equals(event.getInventory().getTitle())) return;
        if (!(event.getInventory().getHolder() instanceof FilterHolder)) return;

        event.setCancelled(true);
        Player player = (Player) event.getWhoClicked();
        int slot = event.getRawSlot();
        if (slot < 0 || slot >= 54) return;

        FilterHolder holder = (FilterHolder) event.getInventory().getHolder();
        FilterManager fm = plugin.getFilterManager();
        FilterCatalog catalog = fm.getCatalog();

        if (slot == SLOT_TOGGLE) {
            fm.toggleFilter(player);
            player.playSound(player.getLocation(), Sound.CLICK, 0.5f, 1.2f);
            refreshOpen(player, event.getInventory(), holder);
            return;
        }

        for (int i = 0; i < TAB_SLOTS.length; i++) {
            if (slot == TAB_SLOTS[i]) {
                List<String> order = catalog.getCategoryOrder();
                if (i < order.size()) {
                    holder.setCategoryId(order.get(i));
                    holder.setPage(0);
                    player.playSound(player.getLocation(), Sound.CLICK, 0.5f, 1.0f);
                    refreshOpen(player, event.getInventory(), holder);
                }
                return;
            }
        }

        if (slot == SLOT_PREV && holder.getPage() > 0) {
            holder.setPage(holder.getPage() - 1);
            player.playSound(player.getLocation(), Sound.CLICK, 0.5f, 0.9f);
            refreshOpen(player, event.getInventory(), holder);
            return;
        }

        FilterCatalog.Category cat = catalog.getCategory(holder.getCategoryId());
        if (cat != null) {
            int totalPages = Math.max(1, (int) Math.ceil(cat.getItems().size() / (double) ITEMS_PER_PAGE));
            if (slot == SLOT_NEXT && holder.getPage() < totalPages - 1) {
                holder.setPage(holder.getPage() + 1);
                player.playSound(player.getLocation(), Sound.CLICK, 0.5f, 1.1f);
                refreshOpen(player, event.getInventory(), holder);
                return;
            }
        }

        List<FilterCatalog.Preset> presets = catalog.getPresets();
        int presetUi = 0;
        for (FilterCatalog.Preset preset : presets) {
            if (preset.isClear()) continue;
            if (presetUi >= 3) break;
            if (slot == SLOT_PRESET_START + presetUi) {
                fm.applyPreset(player, preset.getId());
                player.playSound(player.getLocation(), Sound.LEVEL_UP, 0.5f, 1.4f);
                refreshOpen(player, event.getInventory(), holder);
                return;
            }
            presetUi++;
        }
        for (FilterCatalog.Preset preset : presets) {
            if (preset.isClear() && slot == 50) {
                fm.applyPreset(player, preset.getId());
                player.playSound(player.getLocation(), Sound.LEVEL_UP, 0.5f, 0.8f);
                refreshOpen(player, event.getInventory(), holder);
                return;
            }
        }

        for (int i = 0; i < ITEM_SLOTS.length; i++) {
            if (slot != ITEM_SLOTS[i]) continue;
            if (cat == null) return;

            int index = holder.getPage() * ITEMS_PER_PAGE + i;
            if (index >= cat.getItems().size()) return;

            String key = cat.getItems().get(index);
            fm.toggleKey(player, key);
            player.playSound(player.getLocation(), Sound.CLICK, 0.5f,
                    fm.isKeyFiltered(player, key) ? 1.2f : 0.8f);

            Inventory inv = event.getInventory();
            inv.setItem(slot, buildFilterItem(key, fm.isKeyFiltered(player, key)));
            inv.setItem(SLOT_HEADER, buildHeader(fm.isFilterEnabled(player), fm.getFilteredKeys(player).size()));
            inv.setItem(SLOT_TOGGLE, buildToggle(fm.isFilterEnabled(player)));
            return;
        }
    }

    @EventHandler
    public void onClose(InventoryCloseEvent event) {
        if (!(event.getPlayer() instanceof Player)) return;
        if (event.getInventory() == null || !inventoryTitle().equals(event.getInventory().getTitle())) return;
        if (!(event.getInventory().getHolder() instanceof FilterHolder)) return;
        plugin.getFilterManager().flushSave((Player) event.getPlayer());
    }

    private void refreshOpen(Player player, Inventory inv, FilterHolder holder) {
        render(player, inv, holder);
    }

    // ── Item builders ────────────────────────────────────────────────────────

    private ItemStack buildHeader(boolean enabled, int filteredCount) {
        List<String> lore = new ArrayList<>();
        lore.add("");
        lore.add(ChatUtil.color(DIVIDER));
        lore.add(ChatUtil.color(enabled ? "&7Status: &a&lENABLED" : "&7Status: &c&lDISABLED"));
        lore.add(ChatUtil.color("&7Filtered items: &f" + filteredCount));
        lore.add("");
        lore.add(ChatUtil.color("&7Smart bypass protects:"));
        lore.add(ChatUtil.color("&8• &7Enchanted diamond / iron kit gear"));
        lore.add(ChatUtil.color("&8• &7Special kit & shop potions"));
        lore.add(ChatUtil.color("&8• &7Named crate keys you want to keep"));
        lore.add(ChatUtil.color(DIVIDER));

        return new ItemBuilder(Material.NETHER_STAR)
                .setName("&6&lSmart KitPvP Filter")
                .setLore(lore)
                .addGlow()
                .build();
    }

    private ItemStack buildTab(FilterCatalog.Category cat, boolean active) {
        String prefix = active ? "&6&l" : "&7";
        ItemBuilder builder = new ItemBuilder(cat.getIcon())
                .setName(prefix + cat.getDisplay())
                .setLore(
                        "",
                        active ? "&aCurrently viewing" : "&7Click to view",
                        "&7Items: &f" + cat.getItems().size()
                );
        if (active) builder.addGlow();
        return builder.build();
    }

    private ItemStack buildFilterItem(String key, boolean filtered) {
        ItemStack icon = ItemFilterUtil.iconForKey(key);
        ItemMeta meta = icon.getItemMeta();
        if (meta == null) return icon;

        String label = ItemFilterUtil.displayLabel(key);
        meta.setDisplayName(ChatUtil.color(filtered ? "&c&l" + label : "&f&l" + label));

        List<String> lore = new ArrayList<>();
        lore.add("");
        lore.add(ChatUtil.color(DIVIDER));
        if (filtered) {
            lore.add(ChatUtil.color("&c✗ &7Filtered — won't pick up"));
            lore.add(ChatUtil.color("&7Plain stacks only; god gear bypasses."));
            lore.add(ChatUtil.color("&7Click to &aunfilter&7."));
            meta.addEnchant(Enchantment.DURABILITY, 1, true);
        } else {
            lore.add(ChatUtil.color("&a✔ &7Pickable"));
            lore.add(ChatUtil.color("&7Click to &cfilter&7."));
        }
        lore.add(ChatUtil.color(DIVIDER));
        meta.setLore(lore);
        icon.setItemMeta(meta);
        return icon;
    }

    private ItemStack buildToggle(boolean enabled) {
        return new ItemBuilder(Material.INK_SACK, 1, enabled ? (short) 10 : (short) 8)
                .setName(enabled ? "&a&lFILTER &8— &aEnabled" : "&c&lFILTER &8— &cDisabled")
                .setLore(
                        "",
                        DIVIDER,
                        enabled ? "&7Pickup filter is &aactive&7." : "&7Pickup filter is &cinactive&7.",
                        "",
                        "&eClick to toggle."
                )
                .setGlowing(enabled)
                .build();
    }

    private ItemStack buildPreset(FilterCatalog.Preset preset) {
        Material icon = preset.isClear() ? Material.BARRIER : Material.CHEST;
        return new ItemBuilder(icon)
                .setName(preset.getName())
                .setLore(
                        "",
                        ChatUtil.color(DIVIDER),
                        preset.getDescription(),
                        "",
                        preset.isClear() ? "&cClick to clear all." : "&eClick to apply preset."
                )
                .build();
    }

    private ItemStack navItem(Material mat, String name, String hint) {
        return new ItemBuilder(mat).setName(name).setLore("", hint, "", "&eClick").build();
    }

    // ── Frame ────────────────────────────────────────────────────────────────

    private void fillBorder(Inventory inv) {
        ItemStack gold = glass((short) 1);
        ItemStack dark = glass((short) 15);
        for (int i = 0; i < 9; i++) inv.setItem(i, gold);
        for (int i = 45; i < 54; i++) inv.setItem(i, gold);
        for (int row = 1; row <= 4; row++) {
            inv.setItem(row * 9, dark);
            inv.setItem(row * 9 + 8, dark);
        }
    }

    private void fillInnerDark(Inventory inv) {
        ItemStack dark = glass((short) 15);
        for (int slot : new int[]{9, 10, 16, 17, 18, 26, 27, 35, 36, 44}) {
            inv.setItem(slot, dark);
        }
    }

    private ItemStack glass(short data) {
        return new ItemBuilder(Material.STAINED_GLASS_PANE, 1, data).setName(" ").build();
    }

    // ── Holder ───────────────────────────────────────────────────────────────

    public static final class FilterHolder implements InventoryHolder {
        private Inventory inventory;
        private String categoryId;
        private int page;

        FilterHolder(String categoryId, int page) {
            this.categoryId = categoryId;
            this.page = Math.max(0, page);
        }

        void bind(Inventory inventory) {
            this.inventory = inventory;
        }

        public String getCategoryId() { return categoryId; }
        public void setCategoryId(String categoryId) { this.categoryId = categoryId; }
        public int getPage() { return page; }
        public void setPage(int page) { this.page = Math.max(0, page); }

        @Override
        public Inventory getInventory() { return inventory; }
    }
}
