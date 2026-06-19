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
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.util.ArrayList;
import java.util.List;

public class CratePreviewGUI {

    public static final String PREVIEW_TITLE_PREFIX = ChatColor.translateAlternateColorCodes('&', "&f&lPREVIEW &8» ");

    private static final short GLASS_BLACK = 15;
    private static final short GLASS_GRAY = 7;
    private static final int[] REWARD_SLOTS = {
            10,11,12,13,14,15,16,
            19,20,21,22,23,24,25,
            28,29,30,31,32,33,34,
            37,38,39,40,41,42,43
    };

    public static void open(Player p, Crate crate) {
        open(p, crate, 1);
    }

    public static void open(Player p, Crate crate, int page) {
        if (p == null || crate == null) return;

        List<CrateReward> rewards = crate.getRewards();
        int totalPages = Math.max(1, (int) Math.ceil(rewards.size() / (double) REWARD_SLOTS.length));
        if (page < 1) page = 1;
        if (page > totalPages) page = totalPages;

        String title = PREVIEW_TITLE_PREFIX + crate.getDisplayName();
        int size = 54;
        PreviewHolder holder = new PreviewHolder(crate.getId(), page);
        Inventory inv = Bukkit.createInventory(holder, size, title);
        holder.bind(inv);

        for (int i = 0; i < size; i++) inv.setItem(i, createGlass((i % 2 == 0) ? GLASS_BLACK : GLASS_GRAY));

        ItemStack border = createGlass(GLASS_BLACK);
        int[] borderSlots = {0,1,2,3,4,5,6,7,8, 45,46,47,48,49,50,51,52,53, 9,18,27,36, 17,26,35,44};
        for (int slot : borderSlots) inv.setItem(slot, border);

        int start = (page - 1) * REWARD_SLOTS.length;
        int end = Math.min(start + REWARD_SLOTS.length, rewards.size());
        for (int i = start; i < end; i++) {
            inv.setItem(REWARD_SLOTS[i - start], createSmartRewardDisplay(rewards.get(i)));
        }

        if (totalPages > 1 && page > 1) {
            inv.setItem(48, simpleItem(Material.ARROW, "&e« Previous Page", "&7Page &f" + (page - 1) + "&7/&f" + totalPages));
        }
        inv.setItem(49, simpleItem(Material.PAPER, "&6&lAPEX Rewards",
                "&7Rewards: &f" + rewards.size(),
                "&7Page: &f" + page + "&7/&f" + totalPages,
                "",
                "&7Browse the full crate table",
                "&7without roll values shown."));
        if (totalPages > 1 && page < totalPages) {
            inv.setItem(50, simpleItem(Material.ARROW, "&eNext Page »", "&7Page &f" + (page + 1) + "&7/&f" + totalPages));
        }

        p.openInventory(inv);
        p.playSound(p.getLocation(), Sound.CHEST_OPEN, 1f, 1f);
    }

    public static boolean handlePreviewClick(Player player, int slot, CrateManager crateManager) {
        if (player == null || crateManager == null || player.getOpenInventory() == null) return false;
        Inventory top = player.getOpenInventory().getTopInventory();
        if (!isPreviewInventory(top)) return false;
        PreviewHolder holder = (PreviewHolder) top.getHolder();
        Crate crate = crateManager.getCrate(holder.getCrateId());
        if (crate == null) return false;

        int totalPages = Math.max(1, (int) Math.ceil(crate.getRewards().size() / (double) REWARD_SLOTS.length));
        if (slot == 48 && holder.getPage() > 1) {
            open(player, crate, holder.getPage() - 1);
            return true;
        }
        if (slot == 50 && holder.getPage() < totalPages) {
            open(player, crate, holder.getPage() + 1);
            return true;
        }
        return false;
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

    public static ItemStack createSmartRewardDisplay(CrateReward reward, double ignoredTotalWeight) {
        if (reward == null) {
            return simpleItem(Material.BARRIER, "&c&lInvalid Reward");
        }

        boolean randomSetPiece = isRandomSetPieceReward(reward);
        SetBonus randomSet = randomSetPiece ? resolveRandomSetBonus(reward) : null;
        ItemStack item;

        if (reward.getPreviewItem() != null) {
            item = reward.getPreviewItem().clone();
        } else if (reward.getDisplayMaterial() != null && reward.getDisplayMaterial() != Material.PAPER) {
            item = new ItemStack(reward.getDisplayMaterial());
        } else if (!reward.getItems().isEmpty()) {
            CrateManager crateManager = ApexCore.getInstance().getCrateManager();
            ItemStack parsed = crateManager != null ? crateManager.parseItem(reward.getItems().get(0)) : null;
            item = (parsed != null && parsed.getType() != Material.BEDROCK)
                    ? parsed.clone()
                    : parseConfigItemMaterial(reward.getItems().get(0));
        } else if (!reward.getCommands().isEmpty()) {
            item = generateCommandIcon(reward);
        } else {
            item = new ItemStack(Material.BARRIER);
        }

        if (reward.getDisplayMaterial() == Material.GOLDEN_APPLE) {
            item.setDurability((short) 1);
        }

        if (reward.getChance() < 5.0) addGlow(item);

        ItemMeta meta = item.getItemMeta();
        if (meta != null) {
            if (reward.getDisplayMaterial() == null && !reward.getItems().isEmpty()) {
                applyItemStringEnchants(item, reward.getItems().get(0));
                meta = item.getItemMeta();
            }

            meta.setDisplayName(color("&r&6&l" + (reward.getName() != null ? reward.getName() : "&fUnknown Reward")));
            List<String> lore = new ArrayList<>();

            if (reward.getPreviewItem() != null) {
                ItemMeta richMeta = reward.getPreviewItem().getItemMeta();
                if (richMeta != null && richMeta.hasLore()) {
                    for (String line : richMeta.getLore()) {
                        if (line == null) continue;
                        String stripped = ChatColor.stripColor(line).toLowerCase();
                        if (stripped.contains("chance") || stripped.contains("weight")) continue;
                        lore.add(line.startsWith(ChatColor.RESET.toString()) ? line : color("&r") + line);
                    }
                    if (!lore.isEmpty()) lore.add("");
                }
            }

            if (randomSetPiece && randomSet != null) {
                lore.add(color("&r&6&lSET BONUS"));
                lore.add(color("&r" + randomSet.describeBonus()));
                lore.add(color("&r&7Random armor piece included."));
                lore.add("");
            } else if (reward.getItems().isEmpty() && reward.getCommands().isEmpty() && lore.isEmpty()) {
                lore.add(color("&r&7A mystery reward is waiting inside."));
                lore.add("");
            }

            lore.add(color("&r&8&m----------------------"));
            lore.add(color("&r&6&lAPEX REWARD"));
            lore.add(color("&r&7Available inside this crate."));
            lore.add(color("&r&7Open the crate to roll for it."));
            lore.add(color("&r&8&m----------------------"));
            meta.setLore(lore);
            item.setItemMeta(meta);
        }
        return item;
    }

    private static void applyItemStringEnchants(ItemStack item, String itemStr) {
        if (item == null || itemStr == null) return;
        String[] parts = itemStr.split(" ");
        for (int i = 1; i < parts.length; i++) {
            String part = parts[i];
            if (!part.contains(":")) continue;
            try {
                String[] data = part.split(":");
                if (data[0].equalsIgnoreCase("name") || data[0].equalsIgnoreCase("color") || data[0].equalsIgnoreCase("lore")) continue;
                Enchantment enchant = getEnchantment(data[0]);
                if (enchant != null) item.addUnsafeEnchantment(enchant, Integer.parseInt(data[1]));
            } catch (Exception ignored) {}
        }
    }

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
        if (item == null) return;
        ItemMeta meta = item.getItemMeta();
        if (meta == null) return;
        meta.addEnchant(Enchantment.DURABILITY, 1, true);
        item.setItemMeta(meta);
    }

    private static ItemStack createGlass(short data) {
        ItemStack item = new ItemStack(Material.STAINED_GLASS_PANE, 1, data);
        ItemMeta meta = item.getItemMeta();
        if (meta != null) {
            meta.setDisplayName(" ");
            item.setItemMeta(meta);
        }
        return item;
    }

    private static ItemStack simpleItem(Material mat, String displayName, String... lore) {
        ItemStack it = new ItemStack(mat);
        ItemMeta meta = it.getItemMeta();
        if (meta == null) return it;
        meta.setDisplayName(color(displayName));
        if (lore != null && lore.length > 0) {
            List<String> out = new ArrayList<>();
            for (String line : lore) out.add(color(line));
            meta.setLore(out);
        }
        it.setItemMeta(meta);
        return it;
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
        private final int page;
        private Inventory inventory;

        PreviewHolder(String crateId, int page) {
            this.crateId = crateId;
            this.page = page;
        }

        public String getCrateId() { return crateId; }
        public int getPage() { return page; }

        @Override
        public Inventory getInventory() { return inventory; }

        void bind(Inventory inventory) { this.inventory = inventory; }
    }
}
