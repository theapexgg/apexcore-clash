package gg.theapex.core.managers;

import gg.theapex.core.ApexCore;
import gg.theapex.core.utils.ChatUtil;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.EventPriority;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.scheduler.BukkitTask;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ThreadLocalRandom;

public class MobCoinManager implements Listener {

    // ─── Constants ────────────────────────────────────────────────────────────
    private static final String TITLE        = ChatUtil.color("&6&lAPEX &8» &eMobShop");
    private static final String TAB_ESSENTIALS = "essentials";
    private static final String TAB_ENCHANTS   = "enchants";
    private static final String TAB_ROTATING   = "rotating";

    private static final long ROTATION_MS   = 24L * 60L * 60L * 1000L; // 24 hours
    private static final int  ROTATING_SHOW = 10; // items shown per rotation

    // Slots for items in the 3-row content area (cols 1-7 of rows 2-4)
    private static final int[] ITEM_SLOTS = {
        19, 20, 21, 22, 23, 24, 25,
        28, 29, 30, 31, 32, 33, 34,
        37, 38, 39, 40, 41, 42, 43
    };

    // ─── State ────────────────────────────────────────────────────────────────
    private final ApexCore plugin;

    private final List<ShopEntry> essentialEntries = new ArrayList<>();
    private final List<ShopEntry> enchantEntries   = new ArrayList<>();
    private final List<ShopEntry> rotatingPool     = new ArrayList<>();
    private final List<ShopEntry> activeRotating   = new ArrayList<>();

    private final Map<UUID, String> openTab              = new ConcurrentHashMap<>();
    private final Map<UUID, Long>   personalBoosterExpiry = new ConcurrentHashMap<>();
    private volatile long globalBoosterExpiry = 0L;

    private volatile long nextRotateAt = 0L;
    private BukkitTask rotateTask;

    // ─── Constructor ──────────────────────────────────────────────────────────
    public MobCoinManager(ApexCore plugin) {
        this.plugin = plugin;
        seedShopEntries();
        rotateStock();
        startRotateTask();
        plugin.getServer().getPluginManager().registerEvents(this, plugin);
    }

    // ─── Economy helpers ──────────────────────────────────────────────────────
    public int getBalance(UUID uuid) {
        return plugin.getPlayerDataManager().getMobCoins(uuid);
    }

    public void addMobCoins(Player player, int baseAmount) {
        if (baseAmount <= 0) return;
        double payout = baseAmount * getCurrentMultiplier(player);
        int finalAmount = Math.max(1, (int) Math.round(payout));
        plugin.getPlayerDataManager().addMobCoins(player.getUniqueId(), finalAmount);
    }

    public boolean spend(UUID uuid, int amount) {
        if (amount <= 0) return false;
        return plugin.getPlayerDataManager().removeMobCoins(uuid, amount);
    }

    public void activatePersonalBooster(Player player, int seconds) {
        if (seconds <= 0) return;
        personalBoosterExpiry.put(player.getUniqueId(),
                System.currentTimeMillis() + (seconds * 1000L));
        player.sendMessage(ChatUtil.color(
                "&6&lAPEX &8» &aPersonal MobCoin booster activated! &7(&ex2.0 &7for &e" + seconds + "s&7)"));
    }

    public void activateGlobalBooster(int seconds) {
        if (seconds <= 0) return;
        globalBoosterExpiry = System.currentTimeMillis() + (seconds * 1000L);
        Bukkit.broadcastMessage(ChatUtil.color(
                "&6&lAPEX &8» &e⚡ &aGlobal MobCoin booster activated! &7(&ex1.5 &7for &e" + seconds + "s&7)"));
    }

    // ─── Open ─────────────────────────────────────────────────────────────────
    public void openShop(Player player) {
        openTab.put(player.getUniqueId(), TAB_ESSENTIALS);
        player.openInventory(buildInventory(player, TAB_ESSENTIALS));
    }

    // ─── Events ───────────────────────────────────────────────────────────────
    @EventHandler
    public void onShopClick(InventoryClickEvent event) {
        if (!(event.getWhoClicked() instanceof Player)) return;
        if (event.getInventory() == null || !TITLE.equals(event.getInventory().getTitle())) return;

        event.setCancelled(true);
        Player player = (Player) event.getWhoClicked();
        int slot = event.getRawSlot();
        if (slot < 0 || slot >= event.getInventory().getSize()) return;

        // Tab: Essentials (slot 12)
        if (slot == 12) {
            openTab.put(player.getUniqueId(), TAB_ESSENTIALS);
            player.openInventory(buildInventory(player, TAB_ESSENTIALS));
            player.playSound(player.getLocation(), Sound.CLICK, 0.5f, 1.2f);
            return;
        }
        // Tab: Enchants (slot 13)
        if (slot == 13) {
            openTab.put(player.getUniqueId(), TAB_ENCHANTS);
            player.openInventory(buildInventory(player, TAB_ENCHANTS));
            player.playSound(player.getLocation(), Sound.CLICK, 0.5f, 1.2f);
            return;
        }
        // Tab: Rotating (slot 14)
        if (slot == 14) {
            openTab.put(player.getUniqueId(), TAB_ROTATING);
            player.openInventory(buildInventory(player, TAB_ROTATING));
            player.playSound(player.getLocation(), Sound.CLICK, 0.5f, 1.2f);
            return;
        }
        // Close (slot 49)
        if (slot == 49) {
            player.closeInventory();
            return;
        }

        // Item purchase
        String tab = openTab.getOrDefault(player.getUniqueId(), TAB_ESSENTIALS);
        List<ShopEntry> source;
        if (TAB_ENCHANTS.equals(tab)) {
            source = enchantEntries;
        } else if (TAB_ROTATING.equals(tab)) {
            source = activeRotating;
        } else {
            source = essentialEntries;
        }

        int entryIndex = slotToEntry(slot);
        if (entryIndex < 0 || entryIndex >= source.size()) return;

        ShopEntry entry = source.get(entryIndex);
        if (!spend(player.getUniqueId(), entry.cost)) {
            player.sendMessage(ChatUtil.color(
                    "&6&lAPEX &8» &cInsufficient MobCoins! &7Cost: &6" + entry.cost));
            player.playSound(player.getLocation(), Sound.VILLAGER_NO, 1f, 1f);
            return;
        }

        player.getInventory().addItem(entry.reward.clone());
        player.sendMessage(ChatUtil.color(
                "&6&lAPEX &8» &7Purchased &e" + entry.name + " &7for &6" + entry.cost + " &7MobCoins!"));
        player.playSound(player.getLocation(), Sound.LEVEL_UP, 1f, 1.3f);
        player.openInventory(buildInventory(player, tab));
    }

    @EventHandler
    public void onClose(InventoryCloseEvent event) {
        if (event.getInventory() != null && TITLE.equals(event.getInventory().getTitle())) {
            openTab.remove(event.getPlayer().getUniqueId());
        }
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onShopDrag(InventoryDragEvent event) {
        if (event.getView() == null || !TITLE.equals(event.getView().getTitle())) return;
        int top = event.getView().getTopInventory().getSize();
        for (int raw : event.getRawSlots()) {
            if (raw < top) {
                event.setCancelled(true);
                return;
            }
        }
    }

    // ─── GUI builder  (StatsGUI-matching palette) ────────────────────────────
    private Inventory buildInventory(Player player, String tab) {
        Inventory inv = Bukkit.createInventory(null, 54, TITLE);

        // Palette mirrors StatsGUI: black inner, gray border rows, gold corner accents
        ItemStack dark   = pane((short) 15, " ");  // black — inner background
        ItemStack border = pane((short) 7,  " ");  // gray  — top/bottom rows
        ItemStack accent = pane((short) 4,  " ");  // yellow — corner accents
        ItemStack mid    = pane((short) 8,  " ");  // light gray — side columns

        // Top row (0-8)
        for (int i = 0; i < 9; i++) inv.setItem(i, (i == 0 || i == 8) ? accent : border);
        // Bottom row (45-53)
        for (int i = 45; i < 54; i++) inv.setItem(i, (i == 45 || i == 53) ? accent : border);
        // Left/right column (rows 1-4)
        for (int row = 1; row <= 4; row++) {
            inv.setItem(row * 9,     mid);
            inv.setItem(row * 9 + 8, mid);
        }
        // Inner background (rows 1-4, columns 1-7)
        for (int row = 1; row <= 4; row++) {
            for (int col = 1; col <= 7; col++) {
                inv.setItem(row * 9 + col, dark);
            }
        }

        // ── Row 1 info bar ──────────────────────────────────────────────────
        inv.setItem(10, balanceItem(player));

        boolean isEssentials = TAB_ESSENTIALS.equals(tab);
        boolean isEnchants   = TAB_ENCHANTS.equals(tab);
        boolean isRotating   = TAB_ROTATING.equals(tab);

        inv.setItem(12, tabItem(Material.DIAMOND, "&6Essentials",
                isEssentials, "&7Core items for combat & survival"));
        inv.setItem(13, tabItem(Material.ENCHANTED_BOOK, "&dCustom Enchants",
                isEnchants, "&7Purchase enchant books with MobCoins"));
        inv.setItem(14, tabItem(Material.WATCH, "&eRotating Stock",
                isRotating, "&7Limited items — refreshes every 24 hours",
                "&7Rotates in: &e" + formatDuration(Math.max(0L, nextRotateAt - System.currentTimeMillis()))));

        inv.setItem(16, boosterItem(player));

        // Close (slot 49 — center of footer row)
        inv.setItem(49, closeItem());

        // ── Content items ────────────────────────────────────────────────────
        List<ShopEntry> entries;
        if (TAB_ENCHANTS.equals(tab)) {
            entries = enchantEntries;
        } else if (TAB_ROTATING.equals(tab)) {
            entries = activeRotating;
        } else {
            entries = essentialEntries;
        }

        for (int i = 0; i < entries.size() && i < ITEM_SLOTS.length; i++) {
            inv.setItem(ITEM_SLOTS[i], entries.get(i).asDisplayItem());
        }

        return inv;
    }

    // ─── Item builders ────────────────────────────────────────────────────────
    private ItemStack pane(short colorData, String name) {
        ItemStack item = new ItemStack(Material.STAINED_GLASS_PANE, 1, colorData);
        ItemMeta meta = item.getItemMeta();
        meta.setDisplayName(ChatUtil.color(name));
        item.setItemMeta(meta);
        return item;
    }

    private ItemStack balanceItem(Player player) {
        ItemStack item = new ItemStack(Material.GOLD_NUGGET);
        ItemMeta meta = item.getItemMeta();
        meta.setDisplayName(ChatUtil.color("&6&lYour Balance"));
        List<String> lore = new ArrayList<>();
        lore.add(ChatUtil.color("&8&m─────────────────"));
        lore.add(ChatUtil.color("  &6" + getBalance(player.getUniqueId()) + " &eMobCoins"));
        double mult = getCurrentMultiplier(player);
        if (mult > 1.0) {
            lore.add(ChatUtil.color(""));
            lore.add(ChatUtil.color("  &a⚡ &fMultiplier: &e" + String.format("%.1fx", mult)));
        }
        lore.add(ChatUtil.color("&8&m─────────────────"));
        meta.setLore(lore);
        item.setItemMeta(meta);
        return item;
    }

    private ItemStack tabItem(Material mat, String label, boolean active, String... loreLine) {
        ItemStack item = new ItemStack(active ? Material.EMERALD : mat);
        ItemMeta meta = item.getItemMeta();
        meta.setDisplayName(active
                ? ChatUtil.color("&a&l▶ " + ChatColor.stripColor(ChatUtil.color(label)))
                : ChatUtil.color("&7" + ChatColor.stripColor(ChatUtil.color(label))));
        List<String> lore = new ArrayList<>();
        for (String l : loreLine) lore.add(ChatUtil.color(l));
        if (!active) lore.add(ChatUtil.color("&7Click to switch."));
        meta.setLore(lore);
        item.setItemMeta(meta);
        return item;
    }

    private ItemStack boosterItem(Player player) {
        long now = System.currentTimeMillis();
        boolean hasPersonal = personalBoosterExpiry.getOrDefault(player.getUniqueId(), 0L) > now;
        boolean hasGlobal   = globalBoosterExpiry > now;
        ItemStack item = new ItemStack(Material.BLAZE_POWDER);
        ItemMeta meta = item.getItemMeta();
        meta.setDisplayName(ChatUtil.color("&6&lActive Boosters"));
        List<String> lore = new ArrayList<>();
        lore.add(ChatUtil.color("&8&m─────────────────"));
        if (hasPersonal) {
            long sLeft = (personalBoosterExpiry.get(player.getUniqueId()) - now) / 1000L;
            lore.add(ChatUtil.color("  &a⚡ &fPersonal &ex2.0"));
            lore.add(ChatUtil.color("  &7Expires: &e" + formatDuration(sLeft * 1000L)));
        } else {
            lore.add(ChatUtil.color("  &8⚡ &7Personal: &cInactive"));
        }
        if (hasGlobal) {
            long sLeft = (globalBoosterExpiry - now) / 1000L;
            lore.add(ChatUtil.color("  &e⚡ &fGlobal &ex1.5"));
            lore.add(ChatUtil.color("  &7Expires: &e" + formatDuration(sLeft * 1000L)));
        } else {
            lore.add(ChatUtil.color("  &8⚡ &7Global: &cInactive"));
        }
        lore.add(ChatUtil.color("&8&m─────────────────"));
        meta.setLore(lore);
        item.setItemMeta(meta);
        return item;
    }

    private ItemStack closeItem() {
        ItemStack item = new ItemStack(Material.BARRIER);
        ItemMeta meta = item.getItemMeta();
        meta.setDisplayName(ChatUtil.color("&c&lClose"));
        item.setItemMeta(meta);
        return item;
    }

    // ─── Slot mapping ─────────────────────────────────────────────────────────
    private int slotToEntry(int slot) {
        for (int i = 0; i < ITEM_SLOTS.length; i++) {
            if (ITEM_SLOTS[i] == slot) return i;
        }
        return -1;
    }

    // ─── Multiplier ───────────────────────────────────────────────────────────
    private double getCurrentMultiplier(Player player) {
        double mult = 1.0;
        long now = System.currentTimeMillis();
        if (personalBoosterExpiry.getOrDefault(player.getUniqueId(), 0L) > now) mult *= 2.0;
        if (globalBoosterExpiry > now) mult *= 1.5;
        if (player.hasPermission("apex.mobcoins.multiplier.1_25")) mult *= 1.25;
        if (player.hasPermission("apex.mobcoins.multiplier.1_5"))  mult *= 1.5;
        if (player.hasPermission("apex.mobcoins.multiplier.2"))    mult *= 2.0;
        return mult;
    }

    // ─── Rotation ─────────────────────────────────────────────────────────────
    private void startRotateTask() {
        if (rotateTask != null) rotateTask.cancel();
        rotateTask = new BukkitRunnable() {
            @Override public void run() {
                if (System.currentTimeMillis() >= nextRotateAt) rotateStock();
            }
        }.runTaskTimer(plugin, 20L, 20L * 60L); // check every 1 min
    }

    private void rotateStock() {
        activeRotating.clear();
        List<ShopEntry> pool = new ArrayList<>(rotatingPool);
        Collections.shuffle(pool, ThreadLocalRandom.current() instanceof Random
                ? (Random) ThreadLocalRandom.current() : new Random());
        for (int i = 0; i < Math.min(ROTATING_SHOW, pool.size()); i++) {
            activeRotating.add(pool.get(i));
        }
        nextRotateAt = System.currentTimeMillis() + ROTATION_MS;
    }

    // ─── Stock seeding ────────────────────────────────────────────────────────
    private void seedShopEntries() {
        essentialEntries.clear();
        enchantEntries.clear();
        rotatingPool.clear();

        // ═══════════════════════════════════════════════════════════════════
        //  TAB 1: ESSENTIALS — Core combat & survival items
        // ═══════════════════════════════════════════════════════════════════
        essentialEntries.add(new ShopEntry("Golden Apple x4",
                40, "Reliable combat sustain", new ItemStack(Material.GOLDEN_APPLE, 4)));
        essentialEntries.add(new ShopEntry("Ender Pearl x4",
                55, "Mobility & escapes", new ItemStack(Material.ENDER_PEARL, 4)));
        essentialEntries.add(new ShopEntry("XP Bottle x16",
                35, "Profile XP boost", new ItemStack(Material.EXP_BOTTLE, 16)));
        essentialEntries.add(new ShopEntry("Combat Web x2",
                60, "Trap enemies mid-fight", plugin.getItemManager().getCombatWeb(2)));
        essentialEntries.add(new ShopEntry("Supply Signal",
                180, "Personal supply drop", plugin.getItemManager().getSupplySignal()));
        essentialEntries.add(new ShopEntry("Kill Key Voucher",
                150, "Redeems for 1 Kill Crate key", crateKeyVoucher("Kill Key Voucher")));
        essentialEntries.add(new ShopEntry("Cooked Beef x16",
                25, "Hunger recovery", new ItemStack(Material.COOKED_BEEF, 16)));
        essentialEntries.add(new ShopEntry("Nether Star x2",
                95, "High-value trade item", new ItemStack(Material.NETHER_STAR, 2)));

        // ═══════════════════════════════════════════════════════════════════
        //  TAB 2: CUSTOM ENCHANTS — Tinker books for gear upgrades
        // ═══════════════════════════════════════════════════════════════════
        enchantEntries.add(new ShopEntry("Common Enchant Book",
                80, "Random Common enchantment", plugin.getEnchantManager().getCustomBook(1)));
        enchantEntries.add(new ShopEntry("Rare Enchant Book",
                160, "Random Rare enchantment", plugin.getEnchantManager().getCustomBook(2)));
        enchantEntries.add(new ShopEntry("Legendary Enchant Book",
                320, "Random Legendary enchantment", plugin.getEnchantManager().getCustomBook(3)));
        enchantEntries.add(new ShopEntry("Mystery Book (Common)",
                100, "High-tier Common book", plugin.getItemManager().getMysteryBook("Common")));
        enchantEntries.add(new ShopEntry("Mystery Book (Rare)",
                200, "High-tier Rare book", plugin.getItemManager().getMysteryBook("Rare")));
        enchantEntries.add(new ShopEntry("Mystery Book (Legendary)",
                400, "High-tier Legendary book", plugin.getItemManager().getMysteryBook("Legendary")));

        // ═══════════════════════════════════════════════════════════════════
        //  TAB 3: ROTATING — Limited-time premium items (24h refresh)
        // ═══════════════════════════════════════════════════════════════════
        rotatingPool.add(new ShopEntry("Event Key Voucher",
                280, "Redeems for 1 Event Crate key", crateKeyVoucher("Event Key Voucher")));
        rotatingPool.add(new ShopEntry("Rare Combat Web x3",
                140, "3x3 web field trap", plugin.getItemManager().getRareCombatWeb(3)));
        rotatingPool.add(new ShopEntry("Apex Stim",
                190, "Regen IV + Str III + Resist III", plugin.getItemManager().createApexStim()));
        rotatingPool.add(new ShopEntry("Rage Serum",
                120, "Strength III burst (3-5s)", plugin.getItemManager().createRageSerum()));
        rotatingPool.add(new ShopEntry("Titan Stimulant x2",
                100, "Strength II burst (3-5s)", stack(plugin.getItemManager().createTitanStimulant(), 2)));
        rotatingPool.add(new ShopEntry("Bank Note $500",
                170, "Instant $500 cash", plugin.getItemManager().createBankNote(500)));
        rotatingPool.add(new ShopEntry("Bank Note $1,000",
                320, "Instant $1,000 cash", plugin.getItemManager().createBankNote(1000)));
        rotatingPool.add(new ShopEntry("Golden Apple x12",
                90, "Bulk combat sustain", new ItemStack(Material.GOLDEN_APPLE, 12)));
        rotatingPool.add(new ShopEntry("Ender Pearl x8",
                100, "Bulk mobility pearls", new ItemStack(Material.ENDER_PEARL, 8)));
        rotatingPool.add(new ShopEntry("Nether Star x5",
                220, "Bulk trade currency", new ItemStack(Material.NETHER_STAR, 5)));
        rotatingPool.add(new ShopEntry("XP Bottle x48",
                90, "Massive XP boost", new ItemStack(Material.EXP_BOTTLE, 48)));
        rotatingPool.add(new ShopEntry("Supply Signal x2",
                340, "Dual supply drop", stack(plugin.getItemManager().getSupplySignal(), 2)));
        rotatingPool.add(new ShopEntry("Rename Token",
                250, "Rename with color codes", plugin.getItemManager().getRenameToken()));
    }

    // ─── Private helpers ──────────────────────────────────────────────────────
    private ItemStack crateKeyVoucher(String displayName) {
        ItemStack voucher = new ItemStack(Material.TRIPWIRE_HOOK);
        ItemMeta meta = voucher.getItemMeta();
        meta.setDisplayName(ChatUtil.color("&6" + displayName));
        voucher.setItemMeta(meta);
        return voucher;
    }

    private ItemStack stack(ItemStack base, int amount) {
        ItemStack clone = base.clone();
        clone.setAmount(amount);
        return clone;
    }

    private String formatDuration(long ms) {
        long totalSec = Math.max(0, ms / 1000L);
        long hours   = totalSec / 3600L;
        long minutes = (totalSec % 3600L) / 60L;
        long seconds = totalSec % 60L;
        if (hours > 0) return String.format("%dh %02dm", hours, minutes);
        if (minutes > 0) return String.format("%dm %02ds", minutes, seconds);
        return seconds + "s";
    }

    // ─── ShopEntry ────────────────────────────────────────────────────────────
    private static class ShopEntry {
        private final String    name;
        private final int       cost;
        private final String    description;
        private final ItemStack reward;

        private ShopEntry(String name, int cost, String description, ItemStack reward) {
            this.name        = name;
            this.cost        = cost;
            this.description = description;
            this.reward      = reward;
        }

        private ItemStack asDisplayItem() {
            ItemStack display = reward.clone();
            ItemMeta meta = display.getItemMeta();
            if (meta == null) return display;

            String baseName = meta.hasDisplayName()
                    ? meta.getDisplayName()
                    : ChatColor.GOLD + "" + ChatColor.BOLD + name;
            meta.setDisplayName(baseName);

            List<String> lore = new ArrayList<>();
            lore.add(ChatUtil.color("&8&m─────────────────"));
            if (description != null && !description.isEmpty()) {
                lore.add(ChatUtil.color("  &7" + description));
                lore.add(ChatUtil.color(""));
            }
            lore.add(ChatUtil.color("  &7Price: &6" + cost + " &eMobCoins"));
            lore.add(ChatUtil.color("&8&m─────────────────"));
            lore.add(ChatUtil.color("  &a&l» &fClick to purchase"));

            meta.setLore(lore);
            display.setItemMeta(meta);
            return display;
        }
    }
}
