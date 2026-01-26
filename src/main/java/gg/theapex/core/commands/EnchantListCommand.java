package gg.theapex.core.commands;

import gg.theapex.core.ApexCore;
import gg.theapex.core.enums.ApexEnchant;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.Material;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.stream.Collectors;

public class EnchantListCommand implements CommandExecutor {
    private final ApexCore plugin;
    public static final String TITLE = ChatColor.DARK_GRAY + "Enchantment List";

    public EnchantListCommand(ApexCore plugin) {
        this.plugin = plugin;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!(sender instanceof Player)) return true;
        Player p = (Player) sender;

        // Open the default view (Tier 1 - Common)
        openEnchantMenu(p, 1);
        return true;
    }

    /**
     * Opens the GUI for a specific Tier tab.
     * MADE STATIC so GUIListener can call it.
     */
    public static void openEnchantMenu(Player p, int tier) {
        Inventory inv = Bukkit.createInventory(null, 54, TITLE);

        // 1. FILLER (Dark Gray Glass everywhere)
        ItemStack filler = createGlass(15, " ");
        for (int i = 0; i < 54; i++) {
            inv.setItem(i, filler);
        }

        // 2. TABS (Slots 11, 13, 15)
        // Common (Tier 1) - Slot 11
        inv.setItem(11, createTabItem("&a&lCOMMON TIER", Material.STAINED_GLASS_PANE, 5, tier == 1));
        // Rare (Tier 2) - Slot 13
        inv.setItem(13, createTabItem("&e&lRARE TIER", Material.STAINED_GLASS_PANE, 4, tier == 2));
        // Legendary (Tier 3) - Slot 15
        inv.setItem(15, createTabItem("&6&lLEGENDARY TIER", Material.STAINED_GLASS_PANE, 1, tier == 3));

        // 3. CONTENT AREA
        List<ApexEnchant> enchants = Arrays.stream(ApexEnchant.values())
                .filter(e -> e.getRarityTier() == tier)
                .collect(Collectors.toList());

        int[] slots = {
                20, 21, 22, 23, 24,
                29, 30, 31, 32, 33,
                38, 39, 40, 41, 42
        };

        int index = 0;
        for (ApexEnchant e : enchants) {
            if (index >= slots.length) break;
            inv.setItem(slots[index++], createEnchantIcon(e));
        }

        // 4. DECORATION
        ItemStack info = new ItemStack(Material.BOOK);
        ItemMeta im = info.getItemMeta();
        im.setDisplayName(ChatColor.YELLOW + "How to obtain?");
        im.setLore(Arrays.asList(
                ChatColor.GRAY + "Purchase enchantment books",
                ChatColor.GRAY + "from the enchanter using XP."
        ));
        info.setItemMeta(im);
        inv.setItem(49, info);

        p.openInventory(inv);
    }

    // --- ITEM CREATION HELPERS (Now Static) ---
    private static ItemStack createTabItem(String name, Material mat, int data, boolean active) {
        ItemStack item = new ItemStack(mat, 1, (short) data);
        ItemMeta meta = item.getItemMeta();
        meta.setDisplayName(ChatColor.translateAlternateColorCodes('&', name));

        List<String> lore = new ArrayList<>();
        lore.add("");

        if (active) {
            lore.add(ChatColor.GREEN + "▶ Currently Viewing");
            meta.addEnchant(Enchantment.DURABILITY, 1, true); // Glow
            meta.addItemFlags(ItemFlag.HIDE_ENCHANTS);
        } else {
            lore.add(ChatColor.GRAY + "Click to view category");
        }

        meta.setLore(lore);
        item.setItemMeta(meta);
        return item;
    }

    private static ItemStack createEnchantIcon(ApexEnchant e) {
        ItemStack item = new ItemStack(Material.ENCHANTED_BOOK);
        ItemMeta meta = item.getItemMeta();

        // FIX: Strip default italics and apply tier-specific color
        String rawName = e.getDisplayName(e.getMaxLevel()).replace(ChatColor.ITALIC.toString(), "");
        String coloredName = getTierColor(e.getRarityTier()) + rawName;

        meta.setDisplayName(coloredName);

        List<String> lore = new ArrayList<>();
        lore.add("");
        lore.add(ChatColor.WHITE + "Description:");

        for (String line : e.getDescriptionLines()) {
            lore.add(ChatColor.GRAY + " " + line);
        }

        lore.add("");
        lore.add(ChatColor.WHITE + "Stats:");
        lore.add(ChatColor.GRAY + " • Max Level: " + ChatColor.WHITE + e.getMaxLevel());
        lore.add(ChatColor.GRAY + " • Applies to: " + ChatColor.WHITE + getAppliesTo(e));
        lore.add(ChatColor.GRAY + " • Rarity: " + getRarityName(e.getRarityTier()));
        lore.add("");

        meta.setLore(lore);
        item.setItemMeta(meta);
        return item;
    }

    /**
     * Helper to get the ChatColor for a specific tier.
     * Used to colorize the Enchantment Name in the GUI.
     */
    private static String getTierColor(int tier) {
        switch (tier) {
            case 1: return ChatColor.GREEN.toString();   // Common
            case 2: return ChatColor.YELLOW.toString();  // Rare
            case 3: return ChatColor.GOLD.toString();    // Legendary
            default: return ChatColor.GRAY.toString();
        }
    }

    private static String getRarityName(int tier) {
        switch(tier) {
            case 1: return "§aCommon";
            case 2: return "§eRare";
            case 3: return "§6Legendary";
            default: return "§7Unknown";
        }
    }

    private static String getAppliesTo(ApexEnchant e) {
        switch (e) {
            // --- ARMOR ---
            case ARMORED:
            case REINFORCED:
            case REFLECTIVE:
            case INSULATION:
            case OVERLOAD:
            case WELL_FED:
                return "Armor";

            // --- BOOTS ---
            case FLASH:
            case BUNNY:
                return "Boots";

            // --- AXE ---
            case BLEED:
            case GUILLOTINE:
                return "Axe";

            // --- SWORD ---
            case PLASMA:
            case LIFESTEAL:
            case TRAPPED:
                return "Sword";

            // --- FALLBACK ---
            default:
                // Handle cases like Sniper or Inquisitive if you add them later
                if (e.getName().equalsIgnoreCase("sniper")) return "Bow";
                if (e.getName().equalsIgnoreCase("inquisitive")) return "Sword/Axe";
                return "Sword";
        }
    }


    private static ItemStack createGlass(int data, String name) {
        ItemStack item = new ItemStack(Material.STAINED_GLASS_PANE, 1, (short) data);
        ItemMeta meta = item.getItemMeta();
        meta.setDisplayName(name);
        item.setItemMeta(meta);
        return item;
    }
}
