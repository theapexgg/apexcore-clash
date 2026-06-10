package gg.theapex.core.gui;

import gg.theapex.core.ApexCore;
import gg.theapex.core.crates.Crate;
import gg.theapex.core.crates.CrateReward;
import gg.theapex.core.managers.CrateManager;
import gg.theapex.core.sets.SetBonus;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.text.DecimalFormat;
import java.util.ArrayList;
import java.util.List;

public class CratePreviewGUI {

    public static final String PREVIEW_TITLE_PREFIX = ChatColor.translateAlternateColorCodes('&', "&f&lPREVIEW &8» ");

    private static final short GLASS_BLACK = 15;
    private static final short GLASS_GRAY = 7;
    private static final DecimalFormat df = new DecimalFormat("0.##");

    public static void open(Player p, Crate crate) {
        String title = PREVIEW_TITLE_PREFIX + crate.getDisplayName();
        int size = 54;
        PreviewHolder holder = new PreviewHolder(crate.getId());
        Inventory inv = Bukkit.createInventory(holder, size, title);
        holder.bind(inv);

        // Fill Background
        for (int i = 0; i < size; i++) inv.setItem(i, createGlass((i % 2 == 0) ? GLASS_BLACK : GLASS_GRAY));

        // Borders
        ItemStack border = createGlass(GLASS_BLACK);
        int[] borderSlots = {0,1,2,3,4,5,6,7,8, 45,46,47,48,49,50,51,52,53, 9,18,27,36, 17,26,35,44};
        for (int slot : borderSlots) inv.setItem(slot, border);

        // Populate Rewards
        double totalWeight = crate.getTotalChance();
        int[] slots = {10,11,12,13,14,15,16, 19,20,21,22,23,24,25, 28,29,30,31,32,33,34, 37,38,39,40,41,42,43};
        int index = 0;
        for (CrateReward reward : crate.getRewards()) {
            if (index >= slots.length) break;
            inv.setItem(slots[index], createSmartRewardDisplay(reward, totalWeight));
            index++;
        }

        p.openInventory(inv);
        p.playSound(p.getLocation(), Sound.CHEST_OPEN, 1f, 1f);
    }

    public static boolean isPreviewInventory(Inventory inventory) {
        return inventory != null && inventory.getHolder() instanceof PreviewHolder;
    }

    public static Crate getCrateFromPreview(Inventory inventory, java.util.Map<String, Crate> crates) {
        if (!(inventory.getHolder() instanceof PreviewHolder)) return null;
        return crates.get(((PreviewHolder) inventory.getHolder()).crateId);
    }

    public static ItemStack createSmartRewardDisplay(CrateReward reward) {
        return createSmartRewardDisplay(reward, 0);
    }

    public static ItemStack createSmartRewardDisplay(CrateReward reward, double totalWeight) {
        if (reward == null) {
            ItemStack barrier = new ItemStack(Material.BARRIER);
            ItemMeta meta = barrier.getItemMeta();
            if (meta != null) {
                meta.setDisplayName(color("&c&lInvalid Reward"));
                barrier.setItemMeta(meta);
            }
            return barrier;
        }

        boolean randomSetPiece = isRandomSetPieceReward(reward);
        SetBonus randomSet = randomSetPiece ? resolveRandomSetBonus(reward) : null;
        ItemStack item;

        if (reward.getPreviewItem() != null) {
            // Rich override — real item from giveitem / set piece / pet (set at crate load)
            item = reward.getPreviewItem().clone();
        } else if (reward.getDisplayMaterial() != null && reward.getDisplayMaterial() != Material.PAPER) {
            item = new ItemStack(reward.getDisplayMaterial());
        } else if (!reward.getItems().isEmpty()) {
            CrateManager crateManager = ApexCore.getInstance().getCrateManager();
            ItemStack parsed = crateManager != null
                    ? crateManager.parseItem(reward.getItems().get(0))
                    : null;
            item = (parsed != null && parsed.getType() != Material.BEDROCK)
                    ? parsed.clone()
                    : parseConfigItemMaterial(reward.getItems().get(0));
        } else if (!reward.getCommands().isEmpty()) {
            item = generateCommandIcon(reward);
        } else {
            item = new ItemStack(Material.BARRIER);
        }

        // God Apple SPECIAL CASE (1.8.9 fix)
        if (reward.getDisplayMaterial() == Material.GOLDEN_APPLE) {
            item.setDurability((short) 1);  // data:1 = God Apple
        }

        // Rarity glow
        if (reward.getChance() < 5.0) addGlow(item);

        ItemMeta meta = item.getItemMeta();
        if (meta != null) {
            // FIXED ENCHANTS (only when no preview-material)
            if (reward.getDisplayMaterial() == null && !reward.getItems().isEmpty()) {
                String itemStr = reward.getItems().get(0);
                String[] parts = itemStr.split(" ");
                for (int i = 1; i < parts.length; i++) {
                    String part = parts[i];
                    if (part.contains(":")) {
                        try {
                            String[] data = part.split(":");
                            if (data[0].equalsIgnoreCase("name") || data[0].equalsIgnoreCase("color")) continue;
                            Enchantment enchant = getEnchantment(data[0]);
                            if (enchant != null) {
                                int level = Integer.parseInt(data[1]);
                                item.addUnsafeEnchantment(enchant, level);
                            }
                        } catch (Exception ignored) {}
                    }
                }
                meta = item.getItemMeta();
            }

            meta.setDisplayName(color("&r&l" + (reward.getName() != null ? reward.getName() : "&fUnknown Reward")));
            List<String> lore = new ArrayList<>();

            // Rich preview — keep real item name + lore (legendary swords, pets, set pieces, etc.)
            if (reward.getPreviewItem() != null) {
                ItemMeta richMeta = reward.getPreviewItem().getItemMeta();
                if (richMeta != null && richMeta.hasLore()) {
                    lore.addAll(richMeta.getLore());
                    lore.add("");
                }
            }

            if (randomSetPiece && randomSet != null) {
                lore.add(color("&r" + randomSet.describeBonus()));
                lore.add(color("&r&7Random piece &8— &7helmet, chest, legs, or boots"));
            } else if (reward.getItems().isEmpty() && lore.isEmpty()) {
                lore.add(color("&7Spin to win this reward!"));
            }
            lore.add("");
            // FIXED: Force NON-ITALIC lore lines with &r reset
            // Show effective probability when total weight != ~100 so players see true odds
            if (totalWeight > 0 && Math.abs(totalWeight - 100.0) > 1.0) {
                double effectivePct = (reward.getChance() / totalWeight) * 100.0;
                lore.add(color("&r&7Chance: " + getRarityColor(effectivePct) + df.format(effectivePct) + "%"));
                lore.add(color("&r&8(weight &7" + df.format(reward.getChance()) + " &8/ " + df.format(totalWeight) + "&8)"));
            } else {
                lore.add(color("&r&7Chance: " + getRarityColor(reward.getChance()) + df.format(reward.getChance()) + "%"));
            }
            lore.add(color("&r&7Rarity: " + getRarityName(reward.getChance())));
            meta.setLore(lore);
            item.setItemMeta(meta);
        }
        return item;
    }

    // Helper: Material/Data parser only
    private static ItemStack parseConfigItemMaterial(String itemString) {
        try {
            String[] parts = itemString.split(" ");
            Material mat = Material.matchMaterial(parts[0].split(":")[0]);
            if (mat == null) return new ItemStack(Material.STONE);

            short data = 0;
            if (parts.length >= 3 && parts[2].matches("\\d+")) {
                data = Short.parseShort(parts[2]);
            } else if (parts[0].contains(":")) {
                data = Short.parseShort(parts[0].split(":")[1]);
            }
            return new ItemStack(mat, 1, data);
        } catch (Exception e) {
            return new ItemStack(Material.STONE);
        }
    }

    private static ItemStack generateCommandIcon(CrateReward reward) {
        ItemStack icon;
        String cmdStr = reward.getCommands().toString().toLowerCase();
        if (cmdStr.contains("eco") || cmdStr.contains("money")) icon = new ItemStack(Material.GOLD_INGOT);
        else if (cmdStr.contains("rank") || cmdStr.contains("redeem")) icon = new ItemStack(Material.NAME_TAG);
        else if (cmdStr.contains("key") || cmdStr.contains("keyall")) {
            icon = new ItemStack(Material.TRIPWIRE_HOOK);
            addGlow(icon);
        } else if (cmdStr.contains("kit") || cmdStr.contains("kittoken")) icon = new ItemStack(Material.MAGMA_CREAM);
        else if (cmdStr.contains("pet give")) icon = new ItemStack(Material.SKULL_ITEM, 1, (short) 3);
        else if (cmdStr.contains("money_pouch")) icon = new ItemStack(Material.ENDER_CHEST);
        else if (cmdStr.contains("set_")) icon = new ItemStack(Material.DIAMOND_CHESTPLATE);
        else if (cmdStr.contains("book_")) icon = new ItemStack(Material.ENCHANTED_BOOK);
        else if (cmdStr.contains("sword") || cmdStr.contains("damagesword")) icon = new ItemStack(Material.DIAMOND_SWORD);
        else if (cmdStr.contains("cleave") || cmdStr.contains("fury") || cmdStr.contains("damageaxe")) icon = new ItemStack(Material.DIAMOND_AXE);
        else if (cmdStr.contains("web")) icon = new ItemStack(Material.WEB);
        else if (cmdStr.contains("flare") || cmdStr.contains("supplysignal")) icon = new ItemStack(Material.REDSTONE_TORCH_ON);
        else if (cmdStr.contains("mobcoin")) icon = new ItemStack(Material.GOLD_NUGGET);
        else if (cmdStr.contains("vault_unlocker")) icon = new ItemStack(Material.PAPER);
        else if (cmdStr.contains("stattrak")) icon = new ItemStack(Material.NAME_TAG);
        else if (cmdStr.contains("rename")) icon = new ItemStack(Material.PAPER);
        else if (cmdStr.contains("apexpass") || cmdStr.contains("pass")) icon = new ItemStack(Material.BLAZE_ROD);
        else icon = new ItemStack(Material.CHEST);

        if (reward.getChance() < 5.0) addGlow(icon);
        return icon;
    }

    private static void addGlow(ItemStack item) {
        ItemMeta meta = item.getItemMeta();
        meta.addEnchant(Enchantment.DURABILITY, 1, true);
        item.setItemMeta(meta);  // ← NO HIDE_ENCHANTS = Glint shows
    }

    private static String getRarityColor(double chance) {
        if (chance <= 1.0) return "&4&l";
        if (chance <= 5.0) return "&6&l";
        if (chance <= 15.0) return "&b&l";
        if (chance <= 30.0) return "&a";
        return "&7";
    }

    private static String getRarityName(double chance) {
        if (chance <= 1.0) return getRarityColor(chance) + "LEGENDARY";
        if (chance <= 5.0) return getRarityColor(chance) + "EPIC";
        if (chance <= 15.0) return getRarityColor(chance) + "RARE";
        if (chance <= 30.0) return getRarityColor(chance) + "UNCOMMON";
        return getRarityColor(chance) + "COMMON";
    }

    private static ItemStack createGlass(short data) {
        ItemStack item = new ItemStack(Material.STAINED_GLASS_PANE, 1, data);
        ItemMeta meta = item.getItemMeta();
        meta.setDisplayName(" ");
        item.setItemMeta(meta);
        return item;
    }

    private static boolean isRandomSetPieceReward(CrateReward reward) {
        return resolveRandomSetBonus(reward) != null;
    }

    private static SetBonus resolveRandomSetBonus(CrateReward reward) {
        if (reward == null || reward.getCommands() == null) return null;
        for (String cmd : reward.getCommands()) {
            SetBonus set = SetBonus.fromRandomSetCommand(cmd);
            if (set != null) return set;
        }
        return null;
    }

    private static Enchantment getEnchantment(String name) {
        name = name.toLowerCase();
        switch (name) {
            case "sharpness": return Enchantment.DAMAGE_ALL;
            case "protection": return Enchantment.PROTECTION_ENVIRONMENTAL;
            case "unbreaking": return Enchantment.DURABILITY;
            case "punch": return Enchantment.ARROW_KNOCKBACK;
            default: return Enchantment.getByName(name.toUpperCase());
        }
    }


    private static String color(String s) { return ChatColor.translateAlternateColorCodes('&', s); }

    public static final class PreviewHolder implements InventoryHolder {
        private final String crateId;
        private Inventory inventory;

        PreviewHolder(String crateId) {
            this.crateId = crateId;
        }

        public String getCrateId() { return crateId; }

        @Override
        public Inventory getInventory() { return inventory; }

        void bind(Inventory inventory) { this.inventory = inventory; }
    }
}
