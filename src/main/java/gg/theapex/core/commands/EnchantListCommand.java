package gg.theapex.core.commands;

import gg.theapex.core.ApexCore;
import gg.theapex.core.enums.ApexEnchant;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.Material;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.ConsoleCommandSender;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

public class EnchantListCommand implements CommandExecutor, Listener {

    private final ApexCore plugin;
    private final EnchantAdminCommand adminGuiBridge;
    public static final String TITLE = ChatColor.DARK_GRAY + "Enchantments: ";

    // Cached inventories (O(1) open, no GC per player)
    private final Inventory[] cachedTierMenus = new Inventory[3];

    public EnchantListCommand(ApexCore plugin) {
        this.plugin = plugin;
        this.adminGuiBridge = new EnchantAdminCommand(plugin);
        // Register dedicated admin GUI click listener once through this command module.
        Bukkit.getPluginManager().registerEvents(adminGuiBridge, plugin);
        buildCachedMenus();
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        // Admin GUI route: /ce admin  (or /ce gui for admins)
        if (args.length >= 1 && (args[0].equalsIgnoreCase("admin") || args[0].equalsIgnoreCase("gui"))) {
            if (!sender.hasPermission("apex.admin")) {
                sender.sendMessage(ChatColor.RED + "No permission.");
                return true;
            }
            // Delegate to the dedicated admin GUI command handler.
            return adminGuiBridge.onCommand(sender, command, label, new String[]{"gui"});
        }

        // Admin utility: /ce give <player> <enchant> <level>
        if (args.length >= 1 && args[0].equalsIgnoreCase("give")) {
            if (!sender.hasPermission("apex.admin")) {
                sender.sendMessage(ChatColor.RED + "No permission.");
                return true;
            }
            if (args.length < 4) {
                sender.sendMessage(ChatColor.RED + "Usage: /" + label + " give <player> <enchant> <level>");
                return true;
            }

            Player target = Bukkit.getPlayer(args[1]);
            if (target == null) {
                sender.sendMessage(ChatColor.RED + "Player not found.");
                return true;
            }

            ApexEnchant selected = resolveEnchant(args[2]);
            if (selected == null) {
                sender.sendMessage(ChatColor.RED + "Invalid enchant. Use enum name or display name.");
                return true;
            }

            int level;
            try {
                level = Integer.parseInt(args[3]);
            } catch (NumberFormatException ex) {
                sender.sendMessage(ChatColor.RED + "Level must be a number.");
                return true;
            }
            level = Math.max(1, Math.min(level, selected.getMaxLevel()));

            ItemStack book = plugin.getEnchantManager().createSecureBook(selected, level);
            if (target.getInventory().firstEmpty() == -1) {
                target.getWorld().dropItemNaturally(target.getLocation(), book);
            } else {
                target.getInventory().addItem(book);
            }

            String name = selected.getDisplayName(level);
            sender.sendMessage(ChatColor.GREEN + "✔ Gave " + selected.getRarity().getColor() + name
                    + ChatColor.GREEN + " to " + target.getName());
            if (!(sender instanceof ConsoleCommandSender) && sender.equals(target)) {
                // already informed by sender message
            } else {
                target.sendMessage(ChatColor.GREEN + "✔ Received " + selected.getRarity().getColor() + name);
            }
            return true;
        }

        if (!(sender instanceof Player)) {
            sender.sendMessage(ChatColor.RED + "Usage: /" + label + " give <player> <enchant> <level>");
            return true;
        }
        ((Player) sender).openInventory(cachedTierMenus[0]);
        return true;
    }

    /** Open a specific tier page (1=Common, 2=Rare, 3=Legendary). */
    public void openEnchantMenu(Player p, int page) {
        if (page < 1 || page > 3) page = 1;
        p.openInventory(cachedTierMenus[page - 1]);
    }

    // =========================================================
    // GUI CLICK — Tab switching between Common / Rare / Legendary
    // =========================================================
    @EventHandler
    public void onTabClick(InventoryClickEvent e) {
        if (!(e.getWhoClicked() instanceof Player)) return;
        String title = e.getInventory().getTitle();
        if (title == null || !title.startsWith(TITLE)) return;

        e.setCancelled(true);
        // Ignore clicks on the player's own bottom inventory
        if (e.getRawSlot() >= e.getInventory().getSize()) return;

        Player p = (Player) e.getWhoClicked();
        int slot = e.getRawSlot();

        // Admin utility: shift-click an enchant icon to receive that secure book instantly.
        if ((e.getClick() == ClickType.SHIFT_LEFT || e.getClick() == ClickType.SHIFT_RIGHT)
                && p.hasPermission("apex.admin")) {
            ItemStack clicked = e.getCurrentItem();
            if (clicked != null && clicked.getType() == Material.ENCHANTED_BOOK
                    && clicked.hasItemMeta() && clicked.getItemMeta().hasDisplayName()) {
                ApexEnchant selected = resolveEnchantFromIcon(clicked);
                if (selected != null) {
                    int level = selected.getMaxLevel();
                    ItemStack book = plugin.getEnchantManager().createSecureBook(selected, level);
                    if (p.getInventory().firstEmpty() == -1) {
                        p.getWorld().dropItemNaturally(p.getLocation(), book);
                    } else {
                        p.getInventory().addItem(book);
                    }
                    p.sendMessage(ChatColor.GREEN + "✔ Received " + selected.getRarity().getColor()
                            + selected.getDisplayName(level));
                    p.updateInventory();
                    return;
                }
            }
        }

        // Tab slots: 11=Common, 13=Rare, 15=Legendary
        if (slot == 11) openEnchantMenu(p, 1);
        else if (slot == 13) openEnchantMenu(p, 2);
        else if (slot == 15) openEnchantMenu(p, 3);
        // All other slots: cancelled (read-only menu)
    }

    // =========================================================
    // CACHING LOGIC
    // =========================================================

    private void buildCachedMenus() {
        for (int tier = 1; tier <= 3; tier++) {
            Inventory inv = Bukkit.createInventory(null, 54, TITLE + getTierName(tier));
            ItemStack filler = createGlass(15, " ");
            for (int i = 0; i < 54; i++) inv.setItem(i, filler);

            // Tier tabs — active tab has glow
            inv.setItem(11, createTabItem("&a&lCOMMON",    Material.STAINED_GLASS_PANE, 5, tier == 1));
            inv.setItem(13, createTabItem("&e&lRARE",      Material.STAINED_GLASS_PANE, 4, tier == 2));
            inv.setItem(15, createTabItem("&6&lLEGENDARY", Material.STAINED_GLASS_PANE, 1, tier == 3));

            // Content slots (3 rows of 5, skipping borders)
            int[] slots = { 20, 21, 22, 23, 24, 29, 30, 31, 32, 33, 38, 39, 40, 41, 42 };
            int slotIndex = 0;

            for (ApexEnchant e : ApexEnchant.values()) {
                if (e.getRarityTier() == tier && slotIndex < slots.length) {
                    inv.setItem(slots[slotIndex++], createEnchantIcon(e));
                }
            }

            // Info item at bottom
            ItemStack info = new ItemStack(Material.BOOK);
            ItemMeta im = info.getItemMeta();
            im.setDisplayName(ChatColor.YELLOW + "How to obtain?");
            im.setLore(Arrays.asList(
                    ChatColor.GRAY + "Purchase enchant books from",
                    ChatColor.GRAY + "the enchanter using XP."
            ));
            info.setItemMeta(im);
            inv.setItem(49, info);

            cachedTierMenus[tier - 1] = inv;
        }
    }

    // =========================================================
    // ITEM HELPERS
    // =========================================================

    private static ItemStack createTabItem(String name, Material mat, int data, boolean active) {
        ItemStack item = new ItemStack(mat, 1, (short) data);
        ItemMeta meta = item.getItemMeta();
        meta.setDisplayName(ChatColor.translateAlternateColorCodes('&', name));

        List<String> lore = new ArrayList<>(2);
        lore.add("");
        if (active) {
            lore.add(ChatColor.GREEN + "▶ Currently Viewing");
            meta.addEnchant(Enchantment.DURABILITY, 1, true);
            meta.addItemFlags(ItemFlag.HIDE_ENCHANTS);
        } else {
            lore.add(ChatColor.GRAY + "Click to view this tier");
        }

        meta.setLore(lore);
        item.setItemMeta(meta);
        return item;
    }

    private static ItemStack createEnchantIcon(ApexEnchant e) {
        ItemStack item = new ItemStack(Material.ENCHANTED_BOOK);
        ItemMeta meta = item.getItemMeta();

        meta.setDisplayName(getTierColor(e.getRarityTier()) + e.getDisplayName(e.getMaxLevel()));

        List<String> lore = new ArrayList<>();
        lore.add("");
        lore.add(ChatColor.WHITE + "Description:");
        for (String line : e.getDescriptionLines()) lore.add(ChatColor.GRAY + " " + line);
        lore.add("");
        lore.add(ChatColor.WHITE + "Stats:");
        lore.add(ChatColor.GRAY + " • Max Level: "  + ChatColor.WHITE + e.getMaxLevel());
        lore.add(ChatColor.GRAY + " • Applies to: " + ChatColor.WHITE + getAppliesTo(e));
        lore.add(ChatColor.GRAY + " • Rarity: "     + getRarityDisplay(e.getRarityTier()));
        lore.add(ChatColor.GRAY + " • Effect: "     + ChatColor.WHITE + getEffectSummary(e));
        lore.add("");

        meta.setLore(lore);
        item.setItemMeta(meta);
        return item;
    }

    private static String getAppliesTo(ApexEnchant e) {
        return e.getTypeDisplayName();
    }

    private static String getTierColor(int tier) {
        return tier == 1 ? ChatColor.GREEN.toString() : (tier == 2 ? ChatColor.YELLOW.toString() : ChatColor.GOLD.toString());
    }

    private static String getTierName(int tier) {
        return tier == 1 ? "Common" : (tier == 2 ? "Rare" : "Legendary");
    }

    private static String getRarityDisplay(int tier) {
        return tier == 1 ? ChatColor.GREEN + "Common" : (tier == 2 ? ChatColor.YELLOW + "Rare" : ChatColor.GOLD + "Legendary");
    }

    private static String getEffectSummary(ApexEnchant e) {
        switch (e) {
            case LIFE_LEECH:
                return "Leech " + valueByLevel(e, lvl -> hearts(e.getValue(lvl)));
            case PLASMA:
                return "True dmg " + valueByLevel(e, lvl -> hearts(e.getValue(lvl)));
            case EXECUTE:
                return "Bonus " + valueByLevel(e, lvl -> "+" + halfHearts(e.getValue(lvl)));
            case COMBO:
                return "3+ chain max " + valueByLevel(e, lvl -> "+" + halfHearts(e.getValue(lvl)));
            case POISON:
            case WITHER:
            case CRIPPLE:
                return "Duration " + valueByLevel(e, lvl -> seconds(e.getValue(lvl)));
            case AUTOSPEED:
                return "Speed I/II while equipped";
            case JUMPBOOST:
                return "Jump Boost I/II/III";
            case BERSERKER:
                return "Strength II proc (" + valueByLevel(e, lvl -> seconds(e.getValue(lvl))) + ")";
            case WEB:
                return "Web trap " + valueByLevel(e, lvl -> String.format("%.0f", e.getValue(lvl))) + "s";
            case REPULSE:
                return "KB power x1.5/x1.8/x2.1";
            case INSULATION:
                return "-" + valueByLevel(e, lvl -> String.format("%.2f", e.getValue(lvl))) + "% dmg per piece; full set x1.1 (max 11%)";
            default:
                return e.getDescription();
        }
    }

    private static String valueByLevel(ApexEnchant e, java.util.function.IntFunction<String> formatter) {
        StringBuilder out = new StringBuilder();
        for (int lvl = 1; lvl <= e.getMaxLevel(); lvl++) {
            if (lvl > 1) out.append("/");
            out.append(formatter.apply(lvl));
        }
        return out.toString();
    }

    private static String seconds(double ticks) {
        return String.format("%.1fs", ticks / 20.0);
    }

    private static String hearts(double halfHearts) {
        return String.format("%.2fh", halfHearts / 2.0);
    }

    private static String halfHearts(double value) {
        return String.format("%.1f", value);
    }

    private static ItemStack createGlass(int data, String name) {
        ItemStack item = new ItemStack(Material.STAINED_GLASS_PANE, 1, (short) data);
        ItemMeta meta = item.getItemMeta();
        meta.setDisplayName(name);
        item.setItemMeta(meta);
        return item;
    }

    private static ApexEnchant resolveEnchantFromIcon(ItemStack icon) {
        if (icon == null || !icon.hasItemMeta() || !icon.getItemMeta().hasDisplayName()) return null;
        String raw = ChatColor.stripColor(icon.getItemMeta().getDisplayName()).trim();
        for (ApexEnchant ae : ApexEnchant.values()) {
            if (raw.startsWith(ae.getDisplayName())) return ae;
        }
        return null;
    }

    private static ApexEnchant resolveEnchant(String input) {
        if (input == null) return null;
        String normalized = input.replaceAll("\\s+", "").toLowerCase();
        for (ApexEnchant ae : ApexEnchant.values()) {
            if (ae.name().equalsIgnoreCase(input)
                    || ae.getName().equalsIgnoreCase(input)
                    || ae.getDisplayName().replaceAll("\\s+", "").equalsIgnoreCase(normalized)) {
                return ae;
            }
        }
        return null;
    }
}
