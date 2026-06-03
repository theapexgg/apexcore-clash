package gg.theapex.core.managers;

import com.mongodb.client.MongoCollection;
import com.mongodb.client.MongoCursor;
import com.mongodb.client.model.Sorts;
import gg.theapex.core.ApexCore;
import gg.theapex.core.gui.MobShopAdminGUI;
import gg.theapex.core.mobshop.MobShopEntry;
import gg.theapex.core.pets.PetManager;
import gg.theapex.core.pets.PetType;
import gg.theapex.core.sets.SetBonus;
import gg.theapex.core.utils.ChatUtil;
import gg.theapex.core.utils.StackableItemUtil;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bson.Document;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.Material;
import org.bukkit.OfflinePlayer;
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

import java.io.File;
import java.io.IOException;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ThreadLocalRandom;
import java.util.logging.Level;

public class MobCoinManager implements Listener {

    // ─── Constants ────────────────────────────────────────────────────────────
    private static final String TITLE        = ChatUtil.color("&6&lAPEX &8» &eMobShop");
    public static final String TAB_ARMOR   = "armor";
    public static final String TAB_WEAPONS = "weapons";
    public static final String TAB_UTIL    = "util";
    public static final String TAB_KEYS    = "keys";

    private static final int ROTATING_SPECIAL_SHOW = 0;

    // Slots for items in the 3-row content area (cols 1-7 of rows 2-4)
    private static final int[] ITEM_SLOTS = {
        19, 20, 21, 22, 23, 24, 25,
        28, 29, 30, 31, 32, 33, 34,
        37, 38, 39, 40, 41, 42, 43
    };

    // ─── State ────────────────────────────────────────────────────────────────
    private final ApexCore plugin;

    private final List<MobShopEntry> essentialEntries = new ArrayList<>();
    private final List<MobShopEntry> enchantEntries   = new ArrayList<>();
    private final List<MobShopEntry> rotatingPool           = new ArrayList<>();
    private final List<MobShopEntry> activeRotating         = new ArrayList<>();
    private final List<MobShopEntry> specialSetRotatingPool = new ArrayList<>();
    private final List<MobShopEntry> activeSpecialSetRotating = new ArrayList<>();
    private final List<MobShopEntry> keyEntries           = new ArrayList<>();

    private final File shopFile;
    private volatile long rotationMs = 24L * 60L * 60L * 1000L;
    private volatile int rotatingShow = 10;

    private final Map<UUID, String> openTab              = new ConcurrentHashMap<>();
    private final Map<UUID, Long>   personalBoosterExpiry = new ConcurrentHashMap<>();
    private volatile long globalBoosterExpiry = 0L;

    private volatile long nextRotateAt = 0L;
    private BukkitTask rotateTask;

    private final List<MobCoinEntry> topMobCoins = new ArrayList<>();
    private long mobCoinsTopLastUpdate = 0L;
    private static final long MOB_COINS_TOP_INTERVAL_MS = 120_000L;

    // ─── Constructor ──────────────────────────────────────────────────────────
    public MobCoinManager(ApexCore plugin) {
        this.plugin = plugin;
        this.shopFile = new File(plugin.getDataFolder(), "mobshop.yml");
        reloadShopFromFile();
        if (essentialEntries.isEmpty() && enchantEntries.isEmpty()
                && rotatingPool.isEmpty() && keyEntries.isEmpty()) {
            seedShopEntries();
            saveShopToFile();
        }
        rotateStock();
        startRotateTask();
        plugin.getServer().getPluginManager().registerEvents(this, plugin);
        plugin.getServer().getPluginManager().registerEvents(new MobShopAdminGUI(plugin), plugin);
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

    /** Refreshes cached MobCoins leaderboard (async Mongo + live online balances). */
    public void updateMobCoinsTop() {
        if (!plugin.isEnabled()) return;
        if (System.currentTimeMillis() - mobCoinsTopLastUpdate < MOB_COINS_TOP_INTERVAL_MS) return;

        Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> {
            if (!plugin.isEnabled()) return;
            try {
                Map<UUID, MobCoinEntry> merged = new HashMap<>();

                if (plugin.getMongoManager() != null && plugin.getMongoManager().getPlayerCollection() != null) {
                    MongoCollection<Document> collection = plugin.getMongoManager().getPlayerCollection();
                    try (MongoCursor<Document> cursor = collection.find(new Document("mobCoins", new Document("$gt", 0)))
                            .sort(Sorts.descending("mobCoins"))
                            .limit(150)
                            .iterator()) {
                        while (cursor.hasNext()) {
                            Document doc = cursor.next();
                            try {
                                UUID uuid = UUID.fromString(doc.getString("_id"));
                                int coins = doc.getInteger("mobCoins", 0);
                                if (coins <= 0) continue;
                                String name = doc.getString("name");
                                if (name == null || name.isEmpty()) {
                                    OfflinePlayer offline = Bukkit.getOfflinePlayer(uuid);
                                    name = offline.getName() != null ? offline.getName() : "Unknown";
                                }
                                merged.put(uuid, new MobCoinEntry(uuid, name, coins));
                            } catch (Exception ignored) {
                            }
                        }
                    }
                }

                for (Player online : Bukkit.getOnlinePlayers()) {
                    UUID uuid = online.getUniqueId();
                    int live = getBalance(uuid);
                    if (live <= 0) continue;
                    merged.put(uuid, new MobCoinEntry(uuid, online.getName(), live));
                }

                List<MobCoinEntry> sorted = new ArrayList<>(merged.values());
                sorted.sort(Comparator.comparingInt((MobCoinEntry e) -> e.balance).reversed());

                Bukkit.getScheduler().runTask(plugin, () -> {
                    if (!plugin.isEnabled()) return;
                    synchronized (topMobCoins) {
                        topMobCoins.clear();
                        int limit = Math.min(100, sorted.size());
                        for (int i = 0; i < limit; i++) {
                            topMobCoins.add(sorted.get(i));
                        }
                    }
                    mobCoinsTopLastUpdate = System.currentTimeMillis();
                });
            } catch (Exception e) {
                plugin.getLogger().warning("[MobCoins] Baltop update failed: " + e.getMessage());
            }
        });
    }

    public int getMobCoinsTopListedCount() {
        synchronized (topMobCoins) {
            return topMobCoins.size();
        }
    }

    public String getMobCoinTopLine(int position) {
        synchronized (topMobCoins) {
            if (position < 1 || position - 1 >= topMobCoins.size()) {
                return " §7#" + position + " §8| §7§o-";
            }
            MobCoinEntry entry = topMobCoins.get(position - 1);
            String color = getMobCoinTopRankColor(position);
            String name = entry.name != null ? entry.name : "?";
            return String.format(" %s§l#%d §8| §e%s §8| %s",
                    color, position, name, formatMobCoins(entry.balance));
        }
    }

    public String getMobCoinTopRank(UUID uuid) {
        synchronized (topMobCoins) {
            for (int i = 0; i < topMobCoins.size(); i++) {
                if (topMobCoins.get(i).uuid.equals(uuid)) {
                    return "#" + (i + 1);
                }
            }
        }
        return "-";
    }

    public int getMobCoinTopBalance(UUID uuid) {
        return getBalance(uuid);
    }

    public String formatMobCoins(int balance) {
        if (balance >= 1_000_000) return String.format("§6%.1fM §eMC", balance / 1_000_000.0);
        if (balance >= 1_000) return String.format("§e%,dk §6MC", balance / 1_000);
        return "§6" + String.format("%,d", balance) + " §eMC";
    }

    private String getMobCoinTopRankColor(int position) {
        if (position == 1) return "§6";
        if (position == 2) return "§f";
        if (position == 3) return "§e";
        return "§7";
    }

    public void activatePersonalBooster(Player player, int seconds) {
        if (seconds <= 0) return;
        personalBoosterExpiry.put(player.getUniqueId(),
                System.currentTimeMillis() + (seconds * 1000L));
        player.sendMessage(ChatUtil.color(
                "&6&lAPEX &8» &aPersonal MobCoin booster activated! &7(&ex2.0 &7for &e" + seconds + "s&7)"));
    }

    /** Extends an active personal booster or starts a new one (used by consumable booster items). */
    public void extendPersonalBooster(Player player, int addSeconds) {
        if (addSeconds <= 0) return;
        UUID uuid = player.getUniqueId();
        long now = System.currentTimeMillis();
        long current = personalBoosterExpiry.getOrDefault(uuid, 0L);
        long base = current > now ? current : now;
        personalBoosterExpiry.put(uuid, base + (addSeconds * 1000L));
        player.sendMessage(ChatUtil.color(
                "&6&lAPEX &8» &aPersonal MobCoin booster activated! &7(&ex2.0 &7for &e" + addSeconds + "s&7)"));
    }

    public void activateGlobalBooster(int seconds) {
        if (seconds <= 0) return;
        globalBoosterExpiry = System.currentTimeMillis() + (seconds * 1000L);
        Bukkit.broadcastMessage(ChatUtil.color(
                "&6&lAPEX &8» &e⚡ &aGlobal MobCoin booster activated! &7(&ex1.5 &7for &e" + seconds + "s&7)"));
    }

    // ─── Open ─────────────────────────────────────────────────────────────────
    public void openShop(Player player) {
        openTab.put(player.getUniqueId(), TAB_ARMOR);
        player.openInventory(buildInventory(player, TAB_ARMOR));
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

        // Tab: Armor (slot 12)
        if (slot == 12) {
            openTab.put(player.getUniqueId(), TAB_ARMOR);
            player.openInventory(buildInventory(player, TAB_ARMOR));
            player.playSound(player.getLocation(), Sound.CLICK, 0.5f, 1.2f);
            return;
        }
        // Tab: Weapons (slot 13)
        if (slot == 13) {
            openTab.put(player.getUniqueId(), TAB_WEAPONS);
            player.openInventory(buildInventory(player, TAB_WEAPONS));
            player.playSound(player.getLocation(), Sound.CLICK, 0.5f, 1.2f);
            return;
        }
        // Tab: Utility (slot 14)
        if (slot == 14) {
            openTab.put(player.getUniqueId(), TAB_UTIL);
            player.openInventory(buildInventory(player, TAB_UTIL));
            player.playSound(player.getLocation(), Sound.CLICK, 0.5f, 1.2f);
            return;
        }
        // Tab: Keys (slot 15)
        if (slot == 15) {
            openTab.put(player.getUniqueId(), TAB_KEYS);
            player.openInventory(buildInventory(player, TAB_KEYS));
            player.playSound(player.getLocation(), Sound.CLICK, 0.5f, 1.2f);
            return;
        }

        // Item purchase
        String tab = openTab.getOrDefault(player.getUniqueId(), TAB_ARMOR);
        List<MobShopEntry> source;
        if (TAB_WEAPONS.equals(tab)) {
            source = enchantEntries;
        } else if (TAB_UTIL.equals(tab)) {
            source = getUtilTabEntries();
        } else if (TAB_KEYS.equals(tab)) {
            source = keyEntries;
        } else {
            source = essentialEntries;
        }

        int entryIndex = slotToEntry(slot);
        if (entryIndex < 0 || entryIndex >= source.size()) return;

        MobShopEntry entry = source.get(entryIndex);

        if (entry.isRandomP5u5()) {
            ItemStack rolled = plugin.getItemManager().createRandomP5U5Piece();
            int cost = costForP5u5Piece(rolled.getType());
            if (!spend(player.getUniqueId(), cost)) {
                player.sendMessage(ChatUtil.color(
                        "&6&lAPEX &8» &cInsufficient MobCoins! &7Cost: &6" + cost));
                player.playSound(player.getLocation(), Sound.VILLAGER_NO, 1f, 1f);
                return;
            }
            for (ItemStack leftover : player.getInventory().addItem(rolled).values()) {
                player.getWorld().dropItemNaturally(player.getLocation(), leftover);
            }
            player.sendMessage(ChatUtil.color(
                    "&6&lAPEX &8» &7Purchased &e" + entry.getName() + " &7for &6" + cost + " &7MobCoins!"));
            player.playSound(player.getLocation(), Sound.LEVEL_UP, 1f, 1.3f);
            player.openInventory(buildInventory(player, tab));
            return;
        }

        if (!spend(player.getUniqueId(), entry.getCost())) {
            player.sendMessage(ChatUtil.color(
                    "&6&lAPEX &8» &cInsufficient MobCoins! &7Cost: &6" + entry.getCost()));
            player.playSound(player.getLocation(), Sound.VILLAGER_NO, 1f, 1f);
            return;
        }

        giveShopReward(player, entry);
        player.sendMessage(ChatUtil.color(
                "&6&lAPEX &8» &7Purchased &e" + entry.getName() + " &7for &6" + entry.getCost() + " &7MobCoins!"));
        player.playSound(player.getLocation(), Sound.LEVEL_UP, 1f, 1.3f);
        player.openInventory(buildInventory(player, tab));
    }

    @EventHandler
    public void onClose(InventoryCloseEvent event) {
        // Keep last selected tab between close/open so purchases always resolve from the visible category.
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

        boolean isArmor   = TAB_ARMOR.equals(tab);
        boolean isWeapons = TAB_WEAPONS.equals(tab);
        boolean isUtil    = TAB_UTIL.equals(tab);
        boolean isKeys    = TAB_KEYS.equals(tab);

        inv.setItem(12, tabItem(Material.DIAMOND_CHESTPLATE, "&6Armor",
                isArmor, "&7Protection gear and upgrades"));
        inv.setItem(13, tabItem(Material.DIAMOND_SWORD, "&cWeapons",
                isWeapons, "&7Swords, bows and combat enchants"));
        inv.setItem(14, tabItem(Material.BLAZE_POWDER, "&eUtil",
                isUtil, "&7Rotating utility stock",
                "&7Pool: &f" + rotatingPool.size() + " &8· &f" + activeRotating.size() + " &7active",
                "&7Rotates in: &e" + formatDuration(Math.max(0L, nextRotateAt - System.currentTimeMillis()))));
        inv.setItem(15, tabItem(Material.TRIPWIRE_HOOK, "&bKeys",
                isKeys, "&7Direct crate key purchases"));

        inv.setItem(16, boosterItem(player));
        inv.setItem(49, pane((short) 7, " "));

        // ── Content items ────────────────────────────────────────────────────
        List<MobShopEntry> entries;
        if (TAB_WEAPONS.equals(tab)) {
            entries = enchantEntries;
        } else if (TAB_UTIL.equals(tab)) {
            entries = getUtilTabEntries();
        } else if (TAB_KEYS.equals(tab)) {
            entries = keyEntries;
        } else {
            entries = essentialEntries;
        }

        for (int i = 0; i < entries.size() && i < ITEM_SLOTS.length; i++) {
            inv.setItem(ITEM_SLOTS[i], entries.get(i).asShopDisplayItem());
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

    private void refreshSpecialSetRotatingPool() {
        specialSetRotatingPool.clear();
    }

    private void rotateStock() {
        refreshSpecialSetRotatingPool();

        activeRotating.clear();
        List<MobShopEntry> pool = new ArrayList<>(rotatingPool);
        Collections.shuffle(pool, ThreadLocalRandom.current() instanceof Random
                ? (Random) ThreadLocalRandom.current() : new Random());
        for (int i = 0; i < Math.min(rotatingShow, pool.size()); i++) {
            activeRotating.add(pool.get(i));
        }

        activeSpecialSetRotating.clear();
        List<MobShopEntry> specialPool = new ArrayList<>(specialSetRotatingPool);
        Collections.shuffle(specialPool, ThreadLocalRandom.current() instanceof Random
                ? (Random) ThreadLocalRandom.current() : new Random());
        for (int i = 0; i < Math.min(ROTATING_SPECIAL_SHOW, specialPool.size()); i++) {
            activeSpecialSetRotating.add(specialPool.get(i));
        }

        nextRotateAt = System.currentTimeMillis() + rotationMs;
    }

    private List<MobShopEntry> getUtilTabEntries() {
        List<MobShopEntry> merged = new ArrayList<>(activeSpecialSetRotating.size() + activeRotating.size());
        merged.addAll(activeSpecialSetRotating);
        merged.addAll(activeRotating);
        return merged;
    }

    // ─── Stock seeding ────────────────────────────────────────────────────────
    private void seedShopEntries() {
        essentialEntries.clear();
        enchantEntries.clear();
        rotatingPool.clear();
        specialSetRotatingPool.clear();
        keyEntries.clear();

        ItemManager items = plugin.getItemManager();
        PetManager pets = plugin.getPetManager();

        // ═══════════════════════════════════════════════════════════════════
        //  TAB 1: ARMOR  (cheap starter + medium P4U3 + very expensive P5U5)
        // ═══════════════════════════════════════════════════════════════════
        essentialEntries.add(new MobShopEntry("Prot IV Helmet",
                180, "Starter armor piece", protectedArmor(Material.DIAMOND_HELMET, 4, 3)));
        essentialEntries.add(new MobShopEntry("Prot IV Chestplate",
                220, "Starter armor piece", protectedArmor(Material.DIAMOND_CHESTPLATE, 4, 3)));
        essentialEntries.add(new MobShopEntry("Prot IV Leggings",
                200, "Starter armor piece", protectedArmor(Material.DIAMOND_LEGGINGS, 4, 3)));
        essentialEntries.add(new MobShopEntry("Prot IV Boots",
                170, "Starter armor piece", protectedArmor(Material.DIAMOND_BOOTS, 4, 3)));

        essentialEntries.add(new MobShopEntry("Blackbeard Helm (P4U3)",
                5200, "+5% PvP damage set — helmet", items.createBlackbeardSetPieceP4U3(Material.DIAMOND_HELMET)));
        essentialEntries.add(new MobShopEntry("Blackbeard Chest (P4U3)",
                7200, "+5% PvP damage set — chestplate", items.createBlackbeardSetPieceP4U3(Material.DIAMOND_CHESTPLATE)));
        essentialEntries.add(new MobShopEntry("Blackbeard Legs (P4U3)",
                6500, "+5% PvP damage set — leggings", items.createBlackbeardSetPieceP4U3(Material.DIAMOND_LEGGINGS)));
        essentialEntries.add(new MobShopEntry("Blackbeard Boots (P4U3)",
                4800, "+5% PvP damage set — boots", items.createBlackbeardSetPieceP4U3(Material.DIAMOND_BOOTS)));

        essentialEntries.add(new MobShopEntry("P5U5 Helmet",
                20000, "Rare prot V / unbreaking V", items.createP5U5Armor(Material.DIAMOND_HELMET)));
        essentialEntries.add(new MobShopEntry("P5U5 Chestplate",
                17500, "Rare prot V / unbreaking V", items.createP5U5Armor(Material.DIAMOND_CHESTPLATE)));
        essentialEntries.add(new MobShopEntry("P5U5 Leggings",
                17500, "Rare prot V / unbreaking V", items.createP5U5Armor(Material.DIAMOND_LEGGINGS)));
        essentialEntries.add(new MobShopEntry("P5U5 Boots",
                20000, "Rare prot V / unbreaking V", items.createP5U5Armor(Material.DIAMOND_BOOTS)));

        // ═══════════════════════════════════════════════════════════════════
        //  TAB 2: WEAPONS  (medium bows + expensive blades/axes)
        // ═══════════════════════════════════════════════════════════════════
        enchantEntries.add(new MobShopEntry("Punch III Bow",
                15000, "Maximum punch knockback", items.createPunchIIIBow()));
        enchantEntries.add(new MobShopEntry("Power V Punch II Bow",
                2500, "Max power + knockback bow", powerBow()));
        enchantEntries.add(new MobShopEntry("Sharpness V Sword",
                2000, "Sharpness V + Unbreaking III", sharpSword()));
        enchantEntries.add(new MobShopEntry("Please Leave",
                15000, "Knockback III + Unbreaking III", items.createPleaseLeaveSword()));
        enchantEntries.add(new MobShopEntry("Common Enchant Book",
                2000, "Random Common enchantment", plugin.getEnchantManager().getCustomBook(1)));
        enchantEntries.add(new MobShopEntry("Rare Enchant Book",
                4000, "Random Rare enchantment", plugin.getEnchantManager().getCustomBook(2)));
        enchantEntries.add(new MobShopEntry("Legendary Enchant Book",
                6500, "Random Legendary enchantment", plugin.getEnchantManager().getCustomBook(3)));
        enchantEntries.add(new MobShopEntry("Mystery Book (Common)",
                2000, "High-tier Common book", items.getMysteryBook("Common")));
        enchantEntries.add(new MobShopEntry("Mystery Book (Rare)",
                4000, "High-tier Rare book", items.getMysteryBook("Rare")));
        enchantEntries.add(new MobShopEntry("Mystery Book (Legendary)",
                6500, "High-tier Legendary book", items.getMysteryBook("Legendary")));

        // ═══════════════════════════════════════════════════════════════════
        //  TAB 3: UTIL (rotating) — cheap pots, expensive pets & KoTH starter
        // ═══════════════════════════════════════════════════════════════════
        rotatingPool.add(new MobShopEntry("Instant Health II x8",
                150, "Splash heal potions", items.createInstantHealthSplash(1), 8));
        rotatingPool.add(new MobShopEntry("Instant Health II x16",
                220, "Bulk splash heals", items.createInstantHealthSplash(1), 16));
        rotatingPool.add(new MobShopEntry("KoTH Starter",
                19200, "Force-start a KoTH event", items.getKothFlare()));

        if (pets != null) {
            rotatingPool.add(new MobShopEntry("Pet Lion (Lv1)",
                    16800, "40 uses — Strength burst pet", pets.createPetItem(PetType.LION, 1)));
            rotatingPool.add(new MobShopEntry("Pet Rhino (Lv1)",
                    16800, "40 uses — Absorption pet", pets.createPetItem(PetType.RHINO, 1)));
            rotatingPool.add(new MobShopEntry("Pet Cheetah (Lv1)",
                    15500, "40 uses — Speed burst pet", pets.createPetItem(PetType.CHEETAH, 1)));
            rotatingPool.add(new MobShopEntry("Pet Cage (Lv1)",
                    18200, "40 uses — Trap cage pet", pets.createPetItem(PetType.CAGE, 1)));
        }

        rotatingPool.add(new MobShopEntry("Random P5U5 Armor",
                0, "Helm/Boots 15k · Chest/Legs 12.5k",
                items.createP5U5Armor(Material.DIAMOND_CHESTPLATE), true));
        rotatingPool.add(new MobShopEntry("Rare Combat Web x3",
                4200, "3x3 web field trap", items.getRareCombatWeb(3)));
        rotatingPool.add(new MobShopEntry("Titan Stimulant x2",
                5200, "Strength II burst (3-5s)", stack(items.createTitanStimulant(), 2)));
        rotatingPool.add(new MobShopEntry("Instant Health II x2",
                3600, "Splash heals for team fights", stack(items.createInstantHealthSplash(1), 2)));
        rotatingPool.add(new MobShopEntry("Jump Boost II Splash",
                6800, "Mobility splash potion", items.createJumpBoostSplash(1)));
        rotatingPool.add(new MobShopEntry("Ender Pearl x2",
                3800, "Mobility pearls", new ItemStack(Material.ENDER_PEARL, 2)));
        rotatingPool.add(new MobShopEntry("XP Bottle x48",
                2400, "Massive XP boost", new ItemStack(Material.EXP_BOTTLE, 48)));
        rotatingPool.add(new MobShopEntry("Supply Signal x2",
                11200, "Dual supply drop", stack(items.getSupplySignal(), 2)));
        rotatingPool.add(new MobShopEntry("Rename Token",
                5000, "Rename with color codes", items.getRenameToken()));

        refreshSpecialSetRotatingPool();

        // ═══════════════════════════════════════════════════════════════════
        //  TAB 4: KEYS  (expensive)
        // ═══════════════════════════════════════════════════════════════════
        keyEntries.add(new MobShopEntry("Kill Key",
                5000, "1x Kill crate key", crateKeyItem("kill", "Kill Key"), "kill", 1));
        keyEntries.add(new MobShopEntry("KoTH Key",
                12500, "1x KoTH crate key", crateKeyItem("koth", "KoTH Key"), "koth", 1));
        keyEntries.add(new MobShopEntry("Event Key",
                10000, "1x Event crate key", crateKeyItem("event", "Event Key"), "event", 1));
        keyEntries.add(new MobShopEntry("Spring Key",
                20000, "1x Spring crate key", crateKeyItem("spring", "Spring Key"), "spring", 1));
    }

    private ItemStack protectedArmor(Material material, int prot, int unb) {
        ItemStack item = new ItemStack(material);
        item.addUnsafeEnchantment(org.bukkit.enchantments.Enchantment.PROTECTION_ENVIRONMENTAL, prot);
        item.addUnsafeEnchantment(org.bukkit.enchantments.Enchantment.DURABILITY, unb);
        return item;
    }

    private ItemStack powerBow() {
        ItemStack item = new ItemStack(Material.BOW);
        item.addUnsafeEnchantment(org.bukkit.enchantments.Enchantment.ARROW_DAMAGE, 5);
        item.addUnsafeEnchantment(org.bukkit.enchantments.Enchantment.ARROW_KNOCKBACK, 2);
        item.addUnsafeEnchantment(org.bukkit.enchantments.Enchantment.DURABILITY, 3);
        return item;
    }

    private ItemStack sharpSword() {
        ItemStack item = new ItemStack(Material.DIAMOND_SWORD);
        item.addUnsafeEnchantment(org.bukkit.enchantments.Enchantment.DAMAGE_ALL, 5);
        item.addUnsafeEnchantment(org.bukkit.enchantments.Enchantment.DURABILITY, 3);
        return item;
    }

    private static int costForP5u5Piece(Material type) {
        if (type == Material.DIAMOND_HELMET || type == Material.DIAMOND_BOOTS) {
            return 15000;
        }
        return 12500;
    }

    // ─── Private helpers ──────────────────────────────────────────────────────
    private ItemStack crateKeyVoucher(String displayName) {
        ItemStack voucher = new ItemStack(Material.TRIPWIRE_HOOK);
        ItemMeta meta = voucher.getItemMeta();
        meta.setDisplayName(ChatUtil.color("&6" + displayName));
        voucher.setItemMeta(meta);
        return voucher;
    }

    private ItemStack crateKeyItem(String crateId, String fallbackName) {
        if (plugin.getCrateManager() != null) {
            gg.theapex.core.crates.Crate crate = plugin.getCrateManager().getCrate(crateId.toLowerCase(Locale.ROOT));
            if (crate != null && crate.getKeyItem() != null) {
                return crate.getKeyItem().clone();
            }
        }
        // Fallback keeps shop functional even if crate id is temporarily missing/misconfigured.
        return crateKeyVoucher(fallbackName);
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

    private static final class MobCoinEntry {
        final UUID uuid;
        final String name;
        final int balance;

        MobCoinEntry(UUID uuid, String name, int balance) {
            this.uuid = uuid;
            this.name = name;
            this.balance = balance;
        }
    }

    /** Gives shop loot; multi-count entries use one item per slot (no stacked bundles). */
    private void giveShopReward(Player player, MobShopEntry entry) {
        if (entry.isCrateKey() && plugin.getCrateManager() != null) {
            plugin.getCrateManager().giveKey(player, entry.getCrateKeyId(), entry.getCrateKeyAmount());
            return;
        }
        ItemStack reward = entry.getReward();
        if (entry.getGiveCount() <= 1) {
            StackableItemUtil.giveItem(player, reward);
            return;
        }

        ItemStack single = reward.clone();
        single.setAmount(1);
        for (int i = 0; i < entry.getGiveCount(); i++) {
            StackableItemUtil.giveItem(player, single.clone());
        }
    }

    // ─── Config load / save (mobshop.yml) ─────────────────────────────────────

    public synchronized void reloadShopFromFile() {
        essentialEntries.clear();
        enchantEntries.clear();
        rotatingPool.clear();
        keyEntries.clear();
        refreshSpecialSetRotatingPool();

        if (!shopFile.exists()) {
            return;
        }

        YamlConfiguration yaml = YamlConfiguration.loadConfiguration(shopFile);
        ConfigurationSection root = yaml.getConfigurationSection("mobshop");
        if (root == null) return;

        rotationMs = Math.max(1L, root.getLong("rotate-hours", 24L)) * 60L * 60L * 1000L;
        rotatingShow = Math.max(1, root.getInt("rotating-show", 10));

        loadEntryList(root.getConfigurationSection("armor"), essentialEntries);
        loadEntryList(root.getConfigurationSection("weapons"), enchantEntries);
        loadEntryList(root.getConfigurationSection("util-rotating"), rotatingPool);
        loadEntryList(root.getConfigurationSection("keys"), keyEntries);
    }

    public synchronized void saveShopToFile() {
        YamlConfiguration yaml = shopFile.exists()
                ? YamlConfiguration.loadConfiguration(shopFile)
                : new YamlConfiguration();

        ConfigurationSection root = yaml.getConfigurationSection("mobshop");
        if (root == null) {
            root = yaml.createSection("mobshop");
        }

        root.set("rotate-hours", Math.max(1L, rotationMs / (60L * 60L * 1000L)));
        root.set("rotating-show", rotatingShow);

        writeEntryList(root.createSection("armor"), essentialEntries);
        writeEntryList(root.createSection("weapons"), enchantEntries);
        writeEntryList(root.createSection("util-rotating"), rotatingPool);
        writeEntryList(root.createSection("keys"), keyEntries);

        try {
            yaml.save(shopFile);
        } catch (IOException e) {
            plugin.getLogger().log(Level.WARNING, "[MobShop] Failed to save mobshop.yml", e);
        }
    }

    private void loadEntryList(ConfigurationSection section, List<MobShopEntry> target) {
        if (section == null) return;
        for (String key : section.getKeys(false)) {
            MobShopEntry entry = MobShopEntry.fromSection(section.getConfigurationSection(key), plugin);
            if (entry != null) target.add(entry);
        }
    }

    private void writeEntryList(ConfigurationSection section, List<MobShopEntry> source) {
        for (String key : new ArrayList<>(section.getKeys(false))) {
            section.set(key, null);
        }
        int i = 0;
        for (MobShopEntry entry : source) {
            entry.writeToSection(section.createSection(String.valueOf(i++)));
        }
    }

    // ─── Admin API (MobShopAdminGUI) ──────────────────────────────────────────

    public List<MobShopEntry> getTabEntries(String tab) {
        List<MobShopEntry> list = getMutableTabList(tab);
        return list == null ? Collections.emptyList() : Collections.unmodifiableList(new ArrayList<>(list));
    }

    public List<MobShopEntry> getMutableTabList(String tab) {
        if (TAB_ARMOR.equals(tab)) return essentialEntries;
        if (TAB_WEAPONS.equals(tab)) return enchantEntries;
        if (TAB_UTIL.equals(tab)) return rotatingPool;
        if (TAB_KEYS.equals(tab)) return keyEntries;
        return null;
    }

    public String getTabDisplayName(String tab) {
        if (TAB_ARMOR.equals(tab)) return "Armor";
        if (TAB_WEAPONS.equals(tab)) return "Weapons";
        if (TAB_UTIL.equals(tab)) return "Util Pool";
        if (TAB_KEYS.equals(tab)) return "Keys";
        return tab;
    }

    public int getRotatingPoolSize() { return rotatingPool.size(); }
    public int getActiveRotatingCount() { return activeRotating.size(); }
    public long getRotationMs() { return rotationMs; }
    public int getRotatingShow() { return rotatingShow; }
    public long getNextRotateAt() { return nextRotateAt; }

    public void setRotationHours(long hours) {
        rotationMs = Math.max(1L, hours) * 60L * 60L * 1000L;
        saveShopToFile();
    }

    public void setRotatingShow(int count) {
        rotatingShow = Math.max(1, Math.min(21, count));
        saveShopToFile();
        rotateStock();
    }

    public void forceRotateUtilStock() {
        rotateStock();
    }

    public void addTabEntry(String tab, MobShopEntry entry) {
        List<MobShopEntry> list = getMutableTabList(tab);
        if (list == null || entry == null) return;
        list.add(entry);
        saveShopToFile();
        if (TAB_UTIL.equals(tab)) rotateStock();
    }

    public void removeTabEntry(String tab, int index) {
        List<MobShopEntry> list = getMutableTabList(tab);
        if (list == null || index < 0 || index >= list.size()) return;
        list.remove(index);
        saveShopToFile();
        if (TAB_UTIL.equals(tab)) rotateStock();
    }

    public MobShopEntry getTabEntry(String tab, int index) {
        List<MobShopEntry> list = getMutableTabList(tab);
        if (list == null || index < 0 || index >= list.size()) return null;
        return list.get(index);
    }

    public void adjustTabEntryCost(String tab, int index, int delta) {
        MobShopEntry entry = getTabEntry(tab, index);
        if (entry == null) return;
        entry.adjustCost(delta);
        saveShopToFile();
    }

    public void toggleTabEntryRandomP5u5(String tab, int index) {
        if (!TAB_UTIL.equals(tab)) return;
        MobShopEntry entry = getTabEntry(tab, index);
        if (entry == null) return;
        entry.setRandomP5u5(!entry.isRandomP5u5());
        saveShopToFile();
        rotateStock();
    }

    public int countAllEntries() {
        return essentialEntries.size() + enchantEntries.size()
                + rotatingPool.size() + keyEntries.size();
    }
}

