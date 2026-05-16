package gg.theapex.core.commands;

import gg.theapex.core.ApexCore;
import gg.theapex.core.enums.ApexEnchant;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * /tinker — Player-facing CE shop: spend XP levels to receive random CE books.
 *
 * ┌──────────────────────────────────────────────────────────┐
 * │  Row 0  │  border  │  slot 4 = XP/title banner          │
 * │  Row 1  │  border  │  (empty filler)                    │
 * │  Row 2  │  [20] Common  [22] Rare  [24] Legendary       │
 * │  Row 3  │  border  │  slot 31 = how-to info panel       │
 * │  Row 4  │  border  │  slot 40 = browse all enchants     │
 * │  Row 5  │  border  │  slot 49 = close                   │
 * └──────────────────────────────────────────────────────────┘
 *
 * Click actions on tier buttons:
 *   LEFT-CLICK       → buy 1 book (cost × 1 XP)
 *   SHIFT+LEFT-CLICK → bulk buy 3 books (cost × 3 XP)
 *   RIGHT-CLICK      → browse that tier in EnchantListCommand
 *
 * Apply books: drag CE book onto gear in normal inventory
 *   (handled by EnchantListener — unchanged).
 *
 * Registration in plugin.yml:
 *   commands:
 *     tinker:
 *       description: Open the Tinker CE shop
 *       usage: /<command>
 *
 * Registration in ApexCore#onEnable():
 *   TinkerCommand tinker = new TinkerCommand(this);
 *   getCommand("tinker").setExecutor(tinker);
 *   getServer().getPluginManager().registerEvents(tinker, this);
 *
 * NOTE: ApexCore must expose getEnchantManager() and getEnchantListCommand().
 */
public class TinkerCommand implements CommandExecutor, Listener {

    private final ApexCore plugin;

    // XP costs
    private static final int COST_COMMON    = 10;
    private static final int COST_RARE      = 20;
    private static final int COST_LEGENDARY = 30;

    // GUI title — kept under 32 stripped chars (1.8 Bukkit limit)
    private static final String TITLE =
            ChatColor.DARK_GRAY + "" + ChatColor.BOLD + "✦ " + ChatColor.GOLD + ChatColor.BOLD + "Tinker" + ChatColor.DARK_GRAY + ChatColor.BOLD + " ✦";

    // Salvage XP rewards per tier×level
    private static final int SALVAGE_COMMON    = 5;
    private static final int SALVAGE_RARE      = 12;
    private static final int SALVAGE_LEGENDARY = 22;

    // Salvage GUI title (must be unique for detection)
    private static final String SALVAGE_TITLE =
            ChatColor.DARK_GRAY + "" + ChatColor.BOLD + "✦ " + ChatColor.GOLD + ChatColor.BOLD + "Tinker" + ChatColor.DARK_GRAY + ChatColor.BOLD + " — " + ChatColor.AQUA + ChatColor.BOLD + "Salvage" + ChatColor.DARK_GRAY + ChatColor.BOLD + " ✦";

    // Input slots in the Salvage menu (4 slots in a row, centre of the GUI)
    private static final int[] SALVAGE_INPUT_SLOTS = {20, 21, 22, 23, 24};
    private static final int SALVAGE_SLOT_CONFIRM = 40;
    private static final int SALVAGE_SLOT_BACK    = 36;
    private static final int SALVAGE_SLOT_CLOSE   = 44;

    // Slot layout
    private static final int SLOT_BANNER    = 4;
    private static final int SLOT_COMMON    = 20;
    private static final int SLOT_RARE      = 22;
    private static final int SLOT_LEGENDARY = 24;
    private static final int SLOT_INFO      = 31;
    private static final int SLOT_SALVAGE   = 37;
    private static final int SLOT_ENCHLIST  = 40;
    private static final int SLOT_CLOSE     = 49;

        // Track which players have this GUI open (guards ghost-click edge cases)
    private final Map<UUID, Boolean> openMenus = new HashMap<>();
    private final Map<UUID, Boolean> salvageMenus = new HashMap<>();
    private final Map<UUID, Long> clickCooldown = new ConcurrentHashMap<>();

    public TinkerCommand(ApexCore plugin) {
        this.plugin = plugin;
    }

    // =========================================================================
    // COMMAND ENTRY
    // =========================================================================

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!(sender instanceof Player)) return true;
        openTinkerMenu((Player) sender);
        return true;
    }

    // =========================================================================
    // OPEN MENU
    // =========================================================================

    public void openTinkerMenu(Player p) {
        Inventory inv = Bukkit.createInventory(null, 54, TITLE);

        // Border — dark gray pane
        ItemStack border = glass(7, " ");
        for (int i = 0;  i < 9;  i++) inv.setItem(i, border);
        for (int i = 45; i < 54; i++) inv.setItem(i, border);
        for (int i = 0;  i <= 45; i += 9) inv.setItem(i, border);
        for (int i = 8;  i <= 53; i += 9) inv.setItem(i, border);

        // Filler for empty content slots
        ItemStack filler = glass(15, " ");
        int[] fillerSlots = {10, 11, 12, 13, 14, 15, 16,
                19, 21, 23, 25,
                28, 29, 30, 32, 33, 34,
                38, 39, 41, 42, 43};
        for (int s : fillerSlots) inv.setItem(s, filler);

        // Slot 4 — XP / title banner
        inv.setItem(SLOT_BANNER, makeItem(Material.NETHER_STAR, 0,
                ChatColor.GOLD + "" + ChatColor.BOLD + "✦ Tinker",
                ChatColor.DARK_GRAY + "▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬",
                ChatColor.GRAY + "Spend XP Levels to roll",
                ChatColor.GRAY + "random Custom Enchant books.",
                "",
                ChatColor.YELLOW + "Your XP: " + ChatColor.WHITE + p.getLevel() + " levels",
                ChatColor.DARK_GRAY + "▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬"));

        // Tier buy buttons
        inv.setItem(SLOT_COMMON,    buildTierButton(1));
        inv.setItem(SLOT_RARE,      buildTierButton(2));
        inv.setItem(SLOT_LEGENDARY, buildTierButton(3));

        // Slot 31 — how-to info
        inv.setItem(SLOT_INFO, makeItem(Material.BOOK, 0,
                ChatColor.GOLD + "" + ChatColor.BOLD + "How To Use",
                ChatColor.DARK_GRAY + "▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬",
                ChatColor.YELLOW + "Step 1 " + ChatColor.GRAY + "— Click a tier to roll a book.",
                ChatColor.YELLOW + "Step 2 " + ChatColor.GRAY + "— Open your inventory.",
                ChatColor.YELLOW + "Step 3 " + ChatColor.GRAY + "— Drag the book onto gear.",
                "",
                ChatColor.GREEN + "L-Click   " + ChatColor.GRAY + "» Buy 1 book",
                ChatColor.AQUA  + "Shift+L   " + ChatColor.GRAY + "» Buy 3 books",
                ChatColor.YELLOW + "R-Click   " + ChatColor.GRAY + "» Browse that tier",
                ChatColor.DARK_GRAY + "▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬"));

        // Slot 37 — salvage shortcut
        inv.setItem(SLOT_SALVAGE, makeItem(Material.FURNACE, 0,
                ChatColor.AQUA + "" + ChatColor.BOLD + "Salvage Books",
                ChatColor.DARK_GRAY + "▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬",
                ChatColor.GRAY + "Recycle unwanted CE books",
                ChatColor.GRAY + "for XP levels.",
                "",
                ChatColor.GREEN + "Common   " + ChatColor.GRAY + "» " + ChatColor.WHITE + SALVAGE_COMMON + " XP",
                ChatColor.YELLOW + "Rare     " + ChatColor.GRAY + "» " + ChatColor.WHITE + SALVAGE_RARE + " XP",
                ChatColor.GOLD + "Legendary" + ChatColor.GRAY + "» " + ChatColor.WHITE + SALVAGE_LEGENDARY + " XP",
                "",
                ChatColor.YELLOW + "Click to open Salvage.",
                ChatColor.DARK_GRAY + "▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬"));

        // Slot 40 — browse all enchants shortcut
        inv.setItem(SLOT_ENCHLIST, makeItem(Material.ENCHANTED_BOOK, 0,
                ChatColor.AQUA + "" + ChatColor.BOLD + "Browse All Enchants",
                ChatColor.GRAY + "View every Custom Enchant,",
                ChatColor.GRAY + "its description, and how to apply it.",
                "",
                ChatColor.YELLOW + "Click to open the full list."));

        // Slot 49 — close
        inv.setItem(SLOT_CLOSE, makeItem(Material.ARROW, 0,
                ChatColor.RED + "← Close",
                ChatColor.DARK_GRAY + "Return to your inventory."));

        openMenus.put(p.getUniqueId(), Boolean.TRUE);
        p.openInventory(inv);
    }

    // =========================================================================
    // GUI CLICK HANDLER
    // =========================================================================

    @EventHandler(priority = EventPriority.HIGH)
    public void onTinkerClick(InventoryClickEvent e) {
        if (!(e.getWhoClicked() instanceof Player)) return;
        if (!isTinkerTitle(e.getInventory())) return;

        e.setCancelled(true); // Always cancel — nothing should be moveable

        // Ignore clicks in the player's own bottom inventory
        if (e.getRawSlot() >= e.getInventory().getSize()) return;

        Player p    = (Player) e.getWhoClicked();
        long now = System.currentTimeMillis();
        long last = clickCooldown.getOrDefault(p.getUniqueId(), 0L);
        if (now - last < 200L) return;
        clickCooldown.put(p.getUniqueId(), now);

        int    slot = e.getRawSlot();

        // ── Close ─────────────────────────────────────────────────────────
        if (slot == SLOT_CLOSE) {
            p.closeInventory();
            p.playSound(p.getLocation(), Sound.CLICK, 0.8f, 1f);
            return;
        }

        // ── Browse all enchants shortcut ──────────────────────────────────
        if (slot == SLOT_ENCHLIST) {
            p.closeInventory();
            plugin.getEnchantListCommand().openEnchantMenu(p, 1);
            return;
        }

        // ── Open Salvage menu ──────────────────────────────────────────────
        if (slot == SLOT_SALVAGE) {
            p.playSound(p.getLocation(), Sound.CLICK, 0.8f, 1.2f);
            openSalvageMenu(p);
            return;
        }

        // ── Tier button resolution ─────────────────────────────────────────
        int tier = 0;
        if      (slot == SLOT_COMMON)    tier = 1;
        else if (slot == SLOT_RARE)      tier = 2;
        else if (slot == SLOT_LEGENDARY) tier = 3;
        if (tier == 0) return; // Clicked filler / border / info panel

        // ── Right-click → browse that tier ────────────────────────────────
        if (e.getClick().isRightClick()) {
            p.closeInventory();
            plugin.getEnchantListCommand().openEnchantMenu(p, tier);
            return;
        }

        // ── Left-click or Shift+Left-click → purchase ──────────────────────
        boolean bulk  = e.getClick().isShiftClick();
        int     count = bulk ? 3 : 1;
        int     cost  = getTierCost(tier) * count;

        // XP check
        if (p.getLevel() < cost) {
            p.sendMessage(ChatColor.RED + "✘ You need "
                    + ChatColor.YELLOW + cost + " XP levels"
                    + ChatColor.RED + " to buy " + count + " book(s)."
                    + ChatColor.GRAY + " (You have " + p.getLevel() + " levels)");
            p.playSound(p.getLocation(), Sound.VILLAGER_NO, 1f, 1f);
            return;
        }

        // Inventory space check
        if (countFreeSlots(p) < count) {
            p.sendMessage(ChatColor.RED + "✘ You need at least " + count
                    + " free inventory slot(s)!");
            p.playSound(p.getLocation(), Sound.VILLAGER_NO, 1f, 1f);
            return;
        }

        // Deduct XP
        p.setLevel(p.getLevel() - cost);

        // Give books and collect names for feedback message
        ChatColor tierColor = getTierColor(tier);
        List<String> received = new ArrayList<>();

        for (int i = 0; i < count; i++) {
            ItemStack book = plugin.getEnchantManager().getCustomBook(tier);
            if (book == null) continue;
            if (p.getInventory().firstEmpty() == -1) {
                p.getWorld().dropItemNaturally(p.getLocation(), book);
            } else {
                p.getInventory().addItem(book);
            }
            if (book.hasItemMeta() && book.getItemMeta().hasDisplayName()) {
                received.add(ChatColor.stripColor(book.getItemMeta().getDisplayName()));
            }
        }

        // ── Feedback messages ──────────────────────────────────────────────
        if (count == 1) {
            p.sendMessage(ChatColor.GRAY + "You purchased a "
                    + tierColor + "" + ChatColor.BOLD + getTierName(tier)
                    + ChatColor.GRAY + " book for "
                    + ChatColor.YELLOW + cost + " XP levels" + ChatColor.GRAY + "!");
            if (!received.isEmpty()) {
                p.sendMessage(ChatColor.DARK_GRAY + "  → " + tierColor + received.get(0));
            }
        } else {
            p.sendMessage(ChatColor.GRAY + "Bulk purchased "
                    + ChatColor.YELLOW + count + "x "
                    + tierColor + getTierName(tier)
                    + ChatColor.GRAY + " books for "
                    + ChatColor.YELLOW + cost + " XP levels" + ChatColor.GRAY + "!");
            for (String name : received) {
                p.sendMessage(ChatColor.DARK_GRAY + "  → " + tierColor + name);
            }
        }

        p.playSound(p.getLocation(), Sound.LEVEL_UP, 1f, 1.8f);

        // Refresh the XP level display in the banner (slot 4) without closing the menu
        final int currentLevel = p.getLevel();
        Bukkit.getScheduler().runTask(plugin, () -> {
            Inventory top = p.getOpenInventory().getTopInventory();
            if (top == null || !isTinkerTitle(top)) return;
            ItemStack banner = top.getItem(SLOT_BANNER);
            if (banner == null || !banner.hasItemMeta()) return;
            ItemMeta meta = banner.getItemMeta();
            List<String> lore = new ArrayList<>();
            lore.add(ChatColor.DARK_GRAY + "▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬");
            lore.add(ChatColor.GRAY + "Spend XP Levels to roll");
            lore.add(ChatColor.GRAY + "random Custom Enchant books.");
            lore.add("");
            lore.add(ChatColor.YELLOW + "Your XP: " + ChatColor.WHITE + currentLevel + " levels");
            lore.add(ChatColor.DARK_GRAY + "▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬");
            meta.setLore(lore);
            banner.setItemMeta(meta);
            top.setItem(SLOT_BANNER, banner);
        });
    }

    @EventHandler
    public void onTinkerClose(InventoryCloseEvent e) {
        UUID uuid = e.getPlayer().getUniqueId();
        if (isTinkerTitle(e.getInventory())) {
            openMenus.remove(uuid);
            clickCooldown.remove(uuid);
        }
        if (isSalvageTitle(e.getInventory())) {
            salvageMenus.remove(uuid);
            // Return any books left in input slots
            Player p = (Player) e.getPlayer();
            Inventory inv = e.getInventory();
            for (int slot : SALVAGE_INPUT_SLOTS) {
                ItemStack item = inv.getItem(slot);
                if (item != null && item.getType() != Material.AIR) {
                    if (p.getInventory().firstEmpty() != -1) {
                        p.getInventory().addItem(item.clone());
                    } else {
                        p.getWorld().dropItemNaturally(p.getLocation(), item.clone());
                    }
                    inv.setItem(slot, null);
                }
            }
        }
    }

    // =========================================================================
    // SALVAGE MENU
    // =========================================================================

    public void openSalvageMenu(Player p) {
        Inventory inv = Bukkit.createInventory(null, 54, SALVAGE_TITLE);

        ItemStack border = glass(7, " ");
        for (int i = 0;  i < 9;  i++) inv.setItem(i, border);
        for (int i = 45; i < 54; i++) inv.setItem(i, border);
        for (int i = 0;  i <= 45; i += 9) inv.setItem(i, border);
        for (int i = 8;  i <= 53; i += 9) inv.setItem(i, border);

        ItemStack filler = glass(15, " ");
        int[] fixed = {10,11,12,13,14,15,16, 19,25, 28,29,30,31,32,33,34, 37,38,39,41,42,43};
        for (int s : fixed) inv.setItem(s, filler);

        // Banner
        inv.setItem(4, makeItem(Material.FURNACE, 0,
                ChatColor.AQUA + "" + ChatColor.BOLD + "Tinker — Salvage",
                ChatColor.DARK_GRAY + "▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬",
                ChatColor.GRAY + "Place up to 5 CE books below.",
                ChatColor.GRAY + "Click Confirm to receive XP.",
                "",
                ChatColor.GREEN + "Common   " + ChatColor.GRAY + "» " + ChatColor.WHITE + SALVAGE_COMMON + " XP/book",
                ChatColor.YELLOW + "Rare     " + ChatColor.GRAY + "» " + ChatColor.WHITE + SALVAGE_RARE + " XP/book",
                ChatColor.GOLD + "Legendary" + ChatColor.GRAY + "» " + ChatColor.WHITE + SALVAGE_LEGENDARY + " XP/book",
                ChatColor.DARK_GRAY + "▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬"));

        // Confirm button
        inv.setItem(SALVAGE_SLOT_CONFIRM, makeItem(Material.EMERALD, 0,
                ChatColor.GREEN + "" + ChatColor.BOLD + "Confirm Salvage",
                ChatColor.GRAY + "Click to salvage placed books.",
                ChatColor.GRAY + "Unrecognised or non-CE books",
                ChatColor.GRAY + "will be skipped."));

        // Back button
        inv.setItem(SALVAGE_SLOT_BACK, makeItem(Material.ARROW, 0,
                ChatColor.YELLOW + "← Back to Tinker",
                ChatColor.GRAY + "Return to the main Tinker menu."));

        // Close button
        inv.setItem(SALVAGE_SLOT_CLOSE, makeItem(Material.BARRIER, 0,
                ChatColor.RED + "✗ Close",
                ChatColor.GRAY + "Books in slots will be returned."));

        salvageMenus.put(p.getUniqueId(), Boolean.TRUE);
        p.openInventory(inv);
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onSalvageClick(InventoryClickEvent e) {
        if (!(e.getWhoClicked() instanceof Player)) return;
        if (!isSalvageTitle(e.getInventory())) return;

        Player p = (Player) e.getWhoClicked();
        int rawSlot = e.getRawSlot();
        int invSize = e.getInventory().getSize();

        // Allow clicking in the player's own bottom inventory (to transfer books in/out)
        if (rawSlot >= invSize) return;

        e.setCancelled(true);

        long now = System.currentTimeMillis();
        long last = clickCooldown.getOrDefault(p.getUniqueId(), 0L);
        if (now - last < 200L) return;
        clickCooldown.put(p.getUniqueId(), now);

        // Input slots: allow placing/taking CE books
        for (int inputSlot : SALVAGE_INPUT_SLOTS) {
            if (rawSlot == inputSlot) {
                e.setCancelled(false); // Allow item movement in input slots
                return;
            }
        }

        if (rawSlot == SALVAGE_SLOT_BACK) {
            p.playSound(p.getLocation(), Sound.CLICK, 0.8f, 1f);
            // Return books first (close handler does this)
            p.closeInventory();
            Bukkit.getScheduler().runTask(plugin, () -> openTinkerMenu(p));
            return;
        }

        if (rawSlot == SALVAGE_SLOT_CLOSE) {
            p.closeInventory();
            p.playSound(p.getLocation(), Sound.CLICK, 0.8f, 1f);
            return;
        }

        if (rawSlot == SALVAGE_SLOT_CONFIRM) {
            performSalvage(p, e.getInventory());
        }
    }

    private void performSalvage(Player p, Inventory inv) {
        int totalXp = 0;
        int bookCount = 0;

        for (int slot : SALVAGE_INPUT_SLOTS) {
            ItemStack item = inv.getItem(slot);
            if (item == null || item.getType() == Material.AIR) continue;
            if (!item.hasItemMeta() || !item.getItemMeta().hasLore()) continue;

            // Authenticity check: must have the "Drag & Drop to Apply!" line
            boolean authentic = false;
            for (String line : item.getItemMeta().getLore()) {
                if (ChatColor.stripColor(line).equals("Drag & Drop to Apply!")) {
                    authentic = true;
                    break;
                }
            }
            if (!authentic) continue;

            ApexEnchant enchant = resolveApexEnchantFromBook(item);
            if (enchant == null) continue;

            int tier = enchant.getRarityTier();
            int level = resolveBookLevel(item, enchant);
            level = Math.max(1, Math.min(level, enchant.getMaxLevel()));
            int xpPerBook = getSalvageXp(tier) * level;
            totalXp += xpPerBook;
            bookCount++;
            inv.setItem(slot, null);
        }

        if (bookCount == 0) {
            p.sendMessage(ChatColor.RED + "✘ No valid CE books found in the salvage slots.");
            p.playSound(p.getLocation(), Sound.VILLAGER_NO, 1f, 1f);
            return;
        }

        p.giveExpLevels(totalXp);
        p.sendMessage(ChatColor.GRAY + "Salvaged " + ChatColor.YELLOW + bookCount
                + ChatColor.GRAY + " book(s) for " + ChatColor.YELLOW + totalXp
                + " XP levels" + ChatColor.GRAY + ".");
        p.playSound(p.getLocation(), Sound.LEVEL_UP, 1f, 1.5f);

        // Refresh confirm button text
        Bukkit.getScheduler().runTask(plugin, () -> {
            Inventory top = p.getOpenInventory().getTopInventory();
            if (top != null && isSalvageTitle(top)) {
                top.setItem(SALVAGE_SLOT_CONFIRM, makeItem(Material.EMERALD, 0,
                        ChatColor.GREEN + "" + ChatColor.BOLD + "Confirm Salvage",
                        ChatColor.GRAY + "Click to salvage placed books.",
                        ChatColor.GRAY + "Unrecognised or non-CE books",
                        ChatColor.GRAY + "will be skipped."));
            }
        });
    }

    /** Same resolution as {@link gg.theapex.core.listeners.EnchantListener} drag-drop apply. */
    private ApexEnchant resolveApexEnchantFromBook(ItemStack book) {
        if (!book.hasItemMeta() || !book.getItemMeta().hasDisplayName()) return null;
        String raw = ChatColor.stripColor(book.getItemMeta().getDisplayName()).trim();
        for (ApexEnchant ae : ApexEnchant.values()) {
            if (raw.startsWith(ae.getDisplayName())) return ae;
        }
        return null;
    }

    private int resolveBookLevel(ItemStack book, ApexEnchant enchant) {
        if (!book.hasItemMeta() || !book.getItemMeta().hasDisplayName()) return 1;
        String raw = ChatColor.stripColor(book.getItemMeta().getDisplayName()).trim();
        if (raw.endsWith(" Book")) {
            raw = raw.substring(0, raw.length() - 5).trim();
        }
        String base = enchant.getDisplayName();
        if (!raw.startsWith(base)) return 1;
        return parseRomanNumeral(raw.substring(base.length()).trim());
    }

    private int parseRomanNumeral(String s) {
        if (s == null || s.trim().isEmpty()) return 1;
        s = s.trim().toUpperCase();
        if (s.equals("I")) return 1;
        if (s.equals("II")) return 2;
        if (s.equals("III")) return 3;
        if (s.equals("IV")) return 4;
        if (s.equals("V")) return 5;
        try {
            return Integer.parseInt(s);
        } catch (NumberFormatException ex) {
            return 1;
        }
    }

    private int getSalvageXp(int tier) {
        if (tier == 3) return SALVAGE_LEGENDARY;
        if (tier == 2) return SALVAGE_RARE;
        return SALVAGE_COMMON;
    }

    private boolean isSalvageTitle(Inventory inv) {
        return inv != null && SALVAGE_TITLE.equals(inv.getTitle());
    }

    // =========================================================================
    // TIER BUTTON BUILDER
    // =========================================================================

    /**
     * Builds a purchase button for a given tier.
     * Lore lists which CEs can roll in each slot category (name + max tier only).
     * Per-enchant descriptions are only in the custom enchant / browse menu.
     */
    private ItemStack buildTierButton(int tier) {
        ChatColor color = getTierColor(tier);
        String    name  = getTierName(tier);
        int       cost  = getTierCost(tier);

        List<String> lore = new ArrayList<>();
        lore.add(ChatColor.DARK_GRAY + "▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬");
        lore.add(ChatColor.GRAY + "Roll a random " + color + ChatColor.BOLD + name
                + ChatColor.RESET + ChatColor.GRAY + " enchant book.");
        lore.add("");
        lore.add(ChatColor.GRAY + "Possible rolls (by slot):");
        lore.add("");

        // Group enchants by type for readability
        for (ApexEnchant.EnchantType t : ApexEnchant.EnchantType.values()) {
            List<ApexEnchant> group = new ArrayList<>();
            for (ApexEnchant ae : ApexEnchant.values()) {
                if (ae.getRarityTier() == tier && ae.getType() == t) group.add(ae);
            }
            if (group.isEmpty()) continue;
            lore.add(ChatColor.DARK_AQUA + "" + ChatColor.BOLD + formatType(t) + ":");
            for (ApexEnchant ae : group) {
                lore.add(color + "  " + ae.getDisplayName()
                        + ChatColor.DARK_GRAY + " (I–" + toRoman(ae.getMaxLevel()) + ")");
            }
            lore.add("");
        }

        lore.add(ChatColor.DARK_GRAY + "▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬");
        lore.add(ChatColor.YELLOW + "Cost: " + ChatColor.WHITE + cost + " XP levels each");

        ItemStack item = new ItemStack(Material.ENCHANTED_BOOK);
        ItemMeta meta = item.getItemMeta();
        meta.setDisplayName(color + "" + ChatColor.BOLD + name + " Book");
        meta.setLore(lore);
        item.setItemMeta(meta);
        return item;
    }

    private String formatType(ApexEnchant.EnchantType t) {
        return ApexEnchant.getEnchantTypeDisplayName(t);
    }

    private String toRoman(int n) {
        switch (n) {
            case 1: return "I"; case 2: return "II"; case 3: return "III";
            case 4: return "IV"; case 5: return "V"; default: return String.valueOf(n);
        }
    }

    // =========================================================================
    // HELPERS
    // =========================================================================

    private boolean isTinkerTitle(Inventory inv) {
        return inv != null && TITLE.equals(inv.getTitle());
    }

    private int getTierCost(int tier) {
        if (tier == 2) return COST_RARE;
        if (tier == 3) return COST_LEGENDARY;
        return COST_COMMON;
    }

    private String getTierName(int tier) {
        if (tier == 2) return "Rare";
        if (tier == 3) return "Legendary";
        return "Common";
    }

    private ChatColor getTierColor(int tier) {
        if (tier == 2) return ChatColor.YELLOW;
        if (tier == 3) return ChatColor.GOLD;
        return ChatColor.GREEN;
    }

    private int countFreeSlots(Player p) {
        int free = 0;
        for (ItemStack slot : p.getInventory().getContents()) {
            if (slot == null || slot.getType() == Material.AIR) free++;
        }
        return free;
    }

    private ItemStack glass(int data, String name) {
        ItemStack item = new ItemStack(Material.STAINED_GLASS_PANE, 1, (short) data);
        ItemMeta meta = item.getItemMeta();
        meta.setDisplayName(name);
        item.setItemMeta(meta);
        return item;
    }

    private ItemStack makeItem(Material mat, int data, String name, String... lore) {
        ItemStack item = new ItemStack(mat, 1, (short) data);
        ItemMeta meta = item.getItemMeta();
        meta.setDisplayName(name);
        if (lore.length > 0) {
            List<String> l = new ArrayList<>();
            for (String s : lore) l.add(s);
            meta.setLore(l);
        }
        item.setItemMeta(meta);
        return item;
    }
}