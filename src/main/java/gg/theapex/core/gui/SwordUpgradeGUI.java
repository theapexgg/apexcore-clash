package gg.theapex.core.gui;

import de.tr7zw.changeme.nbtapi.NBTItem;
import gg.theapex.core.ApexCore;
import gg.theapex.core.utils.ChatUtil;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.util.*;

/**
 * Sword Upgrade Forge — upgrades a Berserker Blade (+5%) to Berserker Blade (+10%).
 *
 * Layout (27 slots, 3 rows):
 *   Row 0: decorative frame
 *   Row 1: [slot 9]border [slot 10]filler [slot 11]INPUT [slot 12]arrow [slot 13]PREVIEW
 *           [slot 14]filler [slot 15]CONFIRM [slot 16]filler [slot 17]border
 *   Row 2: decorative frame with [slot 22]CANCEL in centre
 */
public class SwordUpgradeGUI implements Listener {

    public static final String TITLE = ChatUtil.color("&8[&6&lSWORD UPGRADE&8]");

    public static final class SwordUpgradeHolder implements InventoryHolder {
        private final UUID playerUuid;
        private ItemStack inputItem = null;

        public SwordUpgradeHolder(UUID playerUuid) { this.playerUuid = playerUuid; }

        @Override public Inventory getInventory() { return null; }
        public UUID getPlayerUuid() { return playerUuid; }
        public ItemStack getInputItem() { return inputItem; }
        public void setInputItem(ItemStack item) { this.inputItem = item; }
    }

    private static final int SLOT_INPUT   = 11;
    private static final int SLOT_ARROW   = 12;
    private static final int SLOT_PREVIEW = 13;
    private static final int SLOT_CONFIRM = 15;
    private static final int SLOT_CANCEL  = 22;

    private final ApexCore plugin;
    private double upgradeCost;

    public SwordUpgradeGUI(ApexCore plugin) {
        this.plugin = plugin;
        this.upgradeCost = plugin.getConfig().getDouble("sword-upgrades.costs.plus5-to-plus10", 250_000.0);
        Bukkit.getPluginManager().registerEvents(this, plugin);
    }

    public void open(Player player) {
        SwordUpgradeHolder holder = new SwordUpgradeHolder(player.getUniqueId());
        Inventory inv = Bukkit.createInventory(holder, 27, TITLE);
        drawFrame(inv);
        drawInputArea(inv, null);
        player.openInventory(inv);
        player.playSound(player.getLocation(), Sound.CHEST_OPEN, 0.7f, 1.2f);
    }

    private void drawFrame(Inventory inv) {
        ItemStack gray  = pane((short) 7, "&8");
        ItemStack light = pane((short) 15, "&8");
        int[] borderSlots = {0, 1, 2, 3, 4, 5, 6, 7, 8, 18, 19, 20, 21, 22, 23, 24, 25, 26};
        for (int s : borderSlots) inv.setItem(s, gray);
        for (int s : new int[]{9, 10, 14, 16, 17}) inv.setItem(s, light);
    }

    private void drawInputArea(Inventory inv, ItemStack inputItem) {
        boolean hasInput   = inputItem != null && inputItem.getType() != Material.AIR;
        boolean canUpgrade = hasInput && isUpgradeable(inputItem);

        // Arrow divider
        inv.setItem(SLOT_ARROW, pane((short) 5, "&a→"));

        // Preview slot
        if (canUpgrade) {
            ItemStack preview = plugin.getItemManager().createDamageSword(10);
            ItemMeta m = preview.getItemMeta();
            List<String> l = new ArrayList<>(m.getLore() == null ? new ArrayList<>() : m.getLore());
            l.add("");
            l.add(ChatUtil.color("&7Upgrade cost: &6$" + String.format("%,.0f", upgradeCost)));
            m.setLore(l);
            preview.setItemMeta(m);
            inv.setItem(SLOT_PREVIEW, preview);
        } else if (hasInput) {
            inv.setItem(SLOT_PREVIEW, pane((short) 14, "&cInvalid item",
                    "&7Only a Berserker Blade (+5%)",
                    "&7can be upgraded here."));
        } else {
            inv.setItem(SLOT_PREVIEW, pane((short) 8, "&7Place your sword",
                    "&7Put a &6Berserker Blade (+5%)",
                    "&7in the left slot to preview",
                    "&7the upgrade."));
        }

        // Confirm button
        if (canUpgrade) {
            inv.setItem(SLOT_CONFIRM, pane((short) 5, "&a&lCONFIRM UPGRADE",
                    "&7Berserker Blade &8(+5%) &8→ &6(+10%)",
                    "&7Cost: &6$" + String.format("%,.0f", upgradeCost),
                    "",
                    "&eClick to upgrade!"));
        } else {
            inv.setItem(SLOT_CONFIRM, pane((short) 8, "&7&lUPGRADE",
                    "&8Place an eligible sword first."));
        }

        // Cancel / close button
        inv.setItem(SLOT_CANCEL, pane((short) 14, "&c&lCANCEL", "&7Returns your item and closes."));
    }

    // ─────────────────────────────────────────────────────────────────────────
    // CLICK
    // ─────────────────────────────────────────────────────────────────────────

    @EventHandler(priority = EventPriority.HIGH)
    public void onClick(InventoryClickEvent e) {
        Inventory top = e.getView().getTopInventory();
        if (top == null || !(top.getHolder() instanceof SwordUpgradeHolder)) return;

        SwordUpgradeHolder holder = (SwordUpgradeHolder) top.getHolder();
        Player player = (Player) e.getWhoClicked();
        int raw  = e.getRawSlot();
        int topSize = top.getSize();
        boolean isTopClick    = raw < topSize;
        boolean isBottomClick = raw >= topSize;

        if (isBottomClick) {
            // Allow shift-click from bottom only if input is empty
            if (e.isShiftClick()) {
                ItemStack clicked = e.getCurrentItem();
                if (clicked == null || clicked.getType() == Material.AIR) return;
                if (top.getItem(SLOT_INPUT) == null || top.getItem(SLOT_INPUT).getType() == Material.AIR) {
                    e.setCancelled(true);
                    top.setItem(SLOT_INPUT, clicked.clone());
                    holder.setInputItem(clicked.clone());
                    e.setCurrentItem(null);
                    refreshGui(player, top, holder);
                } else {
                    e.setCancelled(true);
                }
            }
            return;
        }

        e.setCancelled(true);

        if (e.getSlot() == SLOT_INPUT) {
            // Place or take item from input slot
            ItemStack cursor = e.getCursor();
            ItemStack current = top.getItem(SLOT_INPUT);
            boolean currentEmpty = current == null || current.getType() == Material.AIR;
            boolean cursorEmpty  = cursor == null || cursor.getType() == Material.AIR;

            if (!cursorEmpty && currentEmpty) {
                top.setItem(SLOT_INPUT, cursor.clone());
                holder.setInputItem(cursor.clone());
                e.getView().setCursor(null);
                refreshGui(player, top, holder);
            } else if (cursorEmpty && !currentEmpty) {
                e.getView().setCursor(current.clone());
                top.setItem(SLOT_INPUT, null);
                holder.setInputItem(null);
                refreshGui(player, top, holder);
            }
            return;
        }

        if (e.getSlot() == SLOT_CONFIRM) {
            handleConfirm(player, top, holder);
            return;
        }

        if (e.getSlot() == SLOT_CANCEL) {
            player.closeInventory();
        }
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onDrag(InventoryDragEvent e) {
        Inventory top = e.getView().getTopInventory();
        if (top == null || !(top.getHolder() instanceof SwordUpgradeHolder)) return;
        int topSize = top.getSize();
        boolean touchesTop = e.getRawSlots().stream().anyMatch(s -> s < topSize);
        if (touchesTop) {
            e.setCancelled(true);
            // If drag only into input slot from cursor, handle it manually
            if (e.getRawSlots().size() == 1 && e.getRawSlots().contains(SLOT_INPUT)) {
                SwordUpgradeHolder holder = (SwordUpgradeHolder) top.getHolder();
                Player player = (Player) e.getWhoClicked();
                ItemStack dragItem = e.getOldCursor();
                if (dragItem != null && dragItem.getType() != Material.AIR) {
                    ItemStack existing = top.getItem(SLOT_INPUT);
                    if (existing == null || existing.getType() == Material.AIR) {
                        top.setItem(SLOT_INPUT, dragItem.clone());
                        holder.setInputItem(dragItem.clone());
                        e.getView().setCursor(null);
                        Bukkit.getScheduler().runTask(plugin, () -> refreshGui(player, top, holder));
                    }
                }
            }
        }
    }

    @EventHandler
    public void onClose(InventoryCloseEvent e) {
        Inventory inv = e.getInventory();
        if (inv == null || !(inv.getHolder() instanceof SwordUpgradeHolder)) return;
        SwordUpgradeHolder holder = (SwordUpgradeHolder) inv.getHolder();
        Player player = (Player) e.getPlayer();
        returnInputItem(player, inv, holder);
    }

    // ─────────────────────────────────────────────────────────────────────────
    // CONFIRM
    // ─────────────────────────────────────────────────────────────────────────

    private void handleConfirm(Player player, Inventory inv, SwordUpgradeHolder holder) {
        ItemStack input = inv.getItem(SLOT_INPUT);
        if (input == null || input.getType() == Material.AIR) {
            player.sendMessage(ChatUtil.color("&cPlace your Berserker Blade (+5%) in the input slot first."));
            return;
        }
        if (!isUpgradeable(input)) {
            returnInputItem(player, inv, holder);
            player.sendMessage(ChatUtil.color("&cThat sword cannot be upgraded here."));
            return;
        }

        // Refresh cost from config (in case of hot reload)
        upgradeCost = plugin.getConfig().getDouble("sword-upgrades.costs.plus5-to-plus10", 250_000.0);

        if (plugin.getEconomy() == null || !plugin.getEconomy().has(player, upgradeCost)) {
            player.sendMessage(ChatUtil.color("&cYou need &6$" + String.format("%,.0f", upgradeCost)
                    + " &cto upgrade your sword."));
            player.playSound(player.getLocation(), Sound.VILLAGER_NO, 1f, 1f);
            return;
        }

        plugin.getEconomy().withdrawPlayer(player, upgradeCost);
        ItemStack upgraded = plugin.getItemManager().createDamageSword(10);

        inv.setItem(SLOT_INPUT, upgraded);
        holder.setInputItem(upgraded);

        player.playSound(player.getLocation(), Sound.ANVIL_USE, 1f, 1.3f);
        player.sendMessage(ChatUtil.color("&6&lFORGE &8» &aBerserker Blade upgraded to &6(+10%)&a!"));
        player.sendMessage(ChatUtil.color("&7Cost: &6$" + String.format("%,.0f", upgradeCost)));

        refreshGui(player, inv, holder);
    }

    // ─────────────────────────────────────────────────────────────────────────
    // HELPERS
    // ─────────────────────────────────────────────────────────────────────────

    private void refreshGui(Player player, Inventory inv, SwordUpgradeHolder holder) {
        ItemStack inputItem = inv.getItem(SLOT_INPUT);
        if (inputItem != null && inputItem.getType() == Material.AIR) inputItem = null;
        holder.setInputItem(inputItem);
        drawInputArea(inv, inputItem);
        player.updateInventory();
    }

    private void returnInputItem(Player player, Inventory inv, SwordUpgradeHolder holder) {
        ItemStack input = inv.getItem(SLOT_INPUT);
        if (input == null || input.getType() == Material.AIR) return;
        inv.setItem(SLOT_INPUT, null);
        holder.setInputItem(null);
        Map<Integer, ItemStack> leftOver = player.getInventory().addItem(input);
        leftOver.values().forEach(stack -> player.getWorld().dropItemNaturally(player.getLocation(), stack));
    }

    /** Returns true if the item is a Berserker Blade with apex_pvp_damage_bonus == 5 (upgradeable to 10). */
    private boolean isUpgradeable(ItemStack item) {
        if (item == null || item.getType() != Material.DIAMOND_SWORD) return false;
        try {
            NBTItem nbt = new NBTItem(item);
            Integer bonus = nbt.getInteger("apex_pvp_damage_bonus");
            return bonus != null && bonus == 5;
        } catch (Exception ignored) {
            return false;
        }
    }

    private static ItemStack pane(short data, String name, String... lore) {
        ItemStack item = new ItemStack(Material.STAINED_GLASS_PANE, 1, data);
        ItemMeta meta = item.getItemMeta();
        if (meta != null) {
            meta.setDisplayName(ChatUtil.color(name));
            if (lore.length > 0) {
                List<String> l = new ArrayList<>();
                for (String s : lore) l.add(ChatUtil.color(s));
                meta.setLore(l);
            }
            item.setItemMeta(meta);
        }
        return item;
    }
}
