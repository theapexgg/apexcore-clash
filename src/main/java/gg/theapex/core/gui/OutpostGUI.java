package gg.theapex.core.gui;

import gg.theapex.core.ApexCore;
import gg.theapex.core.classes.Clan;
import gg.theapex.core.data.Outpost;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.Material;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.util.ArrayList;
import java.util.List;

public class OutpostGUI {

    // Title used in GUIListener
    public static final String TITLE = ChatColor.DARK_GRAY + "Outpost Control";

    public OutpostGUI(ApexCore plugin) {
    }

    public void open(Player p) {
        Inventory inv = Bukkit.createInventory(null, 27, TITLE);
        fillBackground(inv);

        ApexCore plugin = ApexCore.getInstance();

        // 1. MINT (Economy)
        inv.setItem(10, createMintItem(plugin.getOutpostManager().getOutpost("mint")));

        // 2. FORGE (Key Drops)
        inv.setItem(12, createForgeItem(plugin.getOutpostManager().getOutpost("forge")));

        // 3. ARSENAL (Combat Supplies)
        inv.setItem(14, createArsenalItem(plugin.getOutpostManager().getOutpost("arsenal")));

        // 4. SHRINE (Point Boost)
        inv.setItem(16, createShrineItem(plugin.getOutpostManager().getOutpost("shrine")));

        // 5. INFO BOOK
        inv.setItem(22, createItem(Material.BOOK, "&e&lCapture Information", false,
                "&8&m------------------",
                " &fTo capture an outpost,",
                " &fstand in the &6Capture Zone",
                " &funtil the progress reaches 100%.",
                "",
                " &7Time to Capture: &f60s",
                "&8&m------------------"
        ));

        p.openInventory(inv);
    }

    // --- ITEM BUILDERS ---

    private ItemStack createMintItem(Outpost op) {
        if (op == null) return createDisabled("The Mint");

        return createOutpostItem(op, Material.EMERALD, "&a&lThe Mint",
                "&8Economy Generator",
                "&7Generates passive clan income.",
                "",
                "&6&lHourly Cash Deposits:",
                "&7Approximately once every hour,m&7, $300-750 is",
                "&7deposited to your &eClan Bank&7!"
        );
    }

    private ItemStack createForgeItem(Outpost op) {
        if (op == null) return createDisabled("The Forge");

        return createOutpostItem(op, Material.TRIPWIRE_HOOK, "&e&lThe Forge",
                "&8Key Generator",
                "&7Forges rare keys from raw metal.",
                "",
                "&6&lRandom Key Drops:",
                "&7Approximately every 30 minutes&7, a random",
                "&eVote Key&7, &bWinter Key&7, &6Event Key &7is added to your &eVault&7!"
        );
    }

    private ItemStack createArsenalItem(Outpost op) {
        if (op == null) return createDisabled("The Arsenal");

        return createOutpostItem(op, Material.CHEST, "&c&lThe Arsenal",
                "&8Combat Supplies",
                "&7Controls the flow of war.",
                "",
                "&6&lSupply Drop Rewards:",
                "&7Approximately once every hour,m&7, PvP Gear",
                "&7are added to your &eClan Vault&7!"
        );
    }

    private ItemStack createShrineItem(Outpost op) {
        if (op == null) return createDisabled("The Shrine");

        return createOutpostItem(op, Material.YELLOW_FLOWER, "&6&lThe Shrine",
                "&8Point Booster",
                "&7A sacred place of power.",
                "",
                "&6&lClan Point Boost:",
                "&7Gain &6+25% Points &7from all",
                "&7sources while controlling this."
        );
    }

    // --- GENERIC BUILDER (Standardizes Layout) ---
    private ItemStack createOutpostItem(Outpost op, Material mat, String name, String... desc) {
        List<String> lore = new ArrayList<>();
        lore.add("&8&m------------------");
        for (String line : desc) {
            lore.add(ChatColor.translateAlternateColorCodes('&', line));
        }
        lore.add("&8&m------------------"); // Separator before status

        addStatusLore(op, lore);

        // glow if controlled
        boolean glow = (op.getController() != null);
        return createItem(mat, name, glow, lore.toArray(new String[0]));
    }

    private void addStatusLore(Outpost op, List<String> lore) {
        ApexCore plugin = ApexCore.getInstance();
        Clan owner = (op.getController() != null) ? plugin.getClanManager().getClanById(op.getController()) : null;

        if (op.getCapTimer() > 0 && op.getCapTimer() < op.getMaxCapTime()) {
            lore.add(" &fStatus &8» &c&lCONTESTED");
            lore.add(" &fProgress &8» " + getProgressBar(op.getPercentage()));
        } else if (owner != null) {
            lore.add(" &fStatus &8» &a&lSECURE");
            lore.add(" &fController &8» &6" + owner.getName());
        } else {
            lore.add(" &fStatus &8» &7&lNEUTRAL");
            lore.add(" &fController &8» &cNone");
        }

        lore.add("");
        lore.add("&8&m------------------");
        lore.add("&7&lTeleport to Arena"); // Explicit delay notification
    }

    private ItemStack createDisabled(String name) {
        return createItem(Material.BARRIER, "&c&l" + name + " &7(Disabled)", false);
    }

    // --- ID IDENTIFIER (UPDATED) ---
    // Used by GUIListener to find which outpost to warp to
    public static String getWarpIdFrom(ItemStack item) {
        if (item == null || !item.hasItemMeta() || !item.getItemMeta().hasDisplayName()) return null;

        String display = ChatColor.stripColor(item.getItemMeta().getDisplayName());

        // Clean matching based on the known Display Names
        if (display.contains("Mint")) return "mint";
        if (display.contains("Forge")) return "forge";
        if (display.contains("Arsenal")) return "arsenal";
        if (display.contains("Shrine")) return "shrine";

        return null;
    }

    // --- HELPERS ---

    private String getProgressBar(int percent) {
        int bars = 10;
        int filled = (int) ((percent / 100.0) * bars);
        StringBuilder sb = new StringBuilder("&a");
        for (int i = 0; i < bars; i++) {
            if (i == filled) sb.append("&7");
            sb.append("■");
        }
        return sb.toString();
    }

    private void fillBackground(Inventory inv) {
        ItemStack gray = createGlass(7);
        ItemStack black = createGlass(15);

        for (int i = 0; i < inv.getSize(); i++) inv.setItem(i, gray);

        int[] borders = {0, 1, 7, 8, 9, 17, 18, 19, 25, 26};
        for (int slot : borders) inv.setItem(slot, black);
    }

    private ItemStack createGlass(int durability) {
        return createItem(Material.STAINED_GLASS_PANE, " ", false, durability);
    }

    private ItemStack createItem(Material mat, String name, boolean glow, int durability) {
        ItemStack item = new ItemStack(mat, 1, (short) durability);
        ItemMeta meta = item.getItemMeta();
        meta.setDisplayName(name);
        if (glow) {
            meta.addEnchant(Enchantment.DURABILITY, 1, true);
            meta.addItemFlags(ItemFlag.HIDE_ENCHANTS);
        }
        item.setItemMeta(meta);
        return item;
    }

    private ItemStack createItem(Material mat, String name, boolean glow, String... lore) {
        ItemStack item = new ItemStack(mat);
        ItemMeta meta = item.getItemMeta();
        meta.setDisplayName(ChatColor.translateAlternateColorCodes('&', name));

        List<String> finalLore = new ArrayList<>();
        for (String line : lore) {
            finalLore.add(ChatColor.translateAlternateColorCodes('&', line));
        }
        meta.setLore(finalLore);

        if (glow) {
            meta.addEnchant(Enchantment.DURABILITY, 1, true);
            meta.addItemFlags(ItemFlag.HIDE_ENCHANTS);
        }
        item.setItemMeta(meta);
        return item;
    }
}
