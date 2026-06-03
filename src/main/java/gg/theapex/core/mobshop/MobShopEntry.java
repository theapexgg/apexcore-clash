package gg.theapex.core.mobshop;

import gg.theapex.core.ApexCore;
import gg.theapex.core.crates.Crate;
import gg.theapex.core.utils.BukkitSerialization;
import gg.theapex.core.utils.ChatUtil;
import org.bukkit.ChatColor;
import org.bukkit.Material;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public class MobShopEntry {

    private String name;
    private int cost;
    private String description;
    private ItemStack reward;
    private String crateKeyId;
    private int crateKeyAmount;
    private int giveCount;
    private boolean randomP5u5;

    public MobShopEntry(String name, int cost, String description, ItemStack reward) {
        this(name, cost, description, reward, null, 0, 1, false);
    }

    public MobShopEntry(String name, int cost, String description, ItemStack reward, int giveCount) {
        this(name, cost, description, reward, null, 0, giveCount, false);
    }

    public MobShopEntry(String name, int cost, String description, ItemStack reward, boolean randomP5u5) {
        this(name, cost, description, reward, null, 0, 1, randomP5u5);
    }

    public MobShopEntry(String name, int cost, String description, ItemStack reward,
                        String crateKeyId, int crateKeyAmount) {
        this(name, cost, description, reward, crateKeyId, crateKeyAmount, 1, false);
    }

    public MobShopEntry(String name, int cost, String description, ItemStack reward,
                        String crateKeyId, int crateKeyAmount, int giveCount, boolean randomP5u5) {
        this.name = name == null || name.trim().isEmpty() ? "Shop Item" : name.trim();
        this.cost = Math.max(0, cost);
        this.description = description == null ? "" : description;
        this.reward = reward == null ? new ItemStack(Material.STONE) : reward.clone();
        this.crateKeyId = crateKeyId;
        this.crateKeyAmount = Math.max(1, crateKeyAmount);
        this.giveCount = Math.max(1, giveCount);
        this.randomP5u5 = randomP5u5;
    }

    public String getName() { return name; }
    public int getCost() { return cost; }
    public String getDescription() { return description; }
    public ItemStack getReward() { return reward.clone(); }
    public String getCrateKeyId() { return crateKeyId; }
    public int getCrateKeyAmount() { return crateKeyAmount; }
    public int getGiveCount() { return giveCount; }
    public boolean isRandomP5u5() { return randomP5u5; }
    public boolean isCrateKey() { return crateKeyId != null && !crateKeyId.isEmpty(); }

    public void setName(String name) {
        if (name != null && !name.trim().isEmpty()) this.name = name.trim();
    }

    public void setCost(int cost) {
        this.cost = Math.max(0, cost);
    }

    public void adjustCost(int delta) {
        setCost(this.cost + delta);
    }

    public void setDescription(String description) {
        this.description = description == null ? "" : description;
    }

    public void setReward(ItemStack reward) {
        if (reward != null) this.reward = reward.clone();
    }

    public void setGiveCount(int giveCount) {
        this.giveCount = Math.max(1, giveCount);
    }

    public void setRandomP5u5(boolean randomP5u5) {
        this.randomP5u5 = randomP5u5;
    }

    /** Player-facing shop icon (MobShop GUI). */
    public ItemStack asShopDisplayItem() {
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
        if (randomP5u5) {
            lore.add(ChatUtil.color("  &7Price: &612,500 &7– &615,000 &eMobCoins"));
            lore.add(ChatUtil.color("  &8» &7Piece rolled on purchase"));
        } else {
            lore.add(ChatUtil.color("  &7Price: &6" + cost + " &eMobCoins"));
            if (giveCount > 1) {
                lore.add(ChatUtil.color("  &8» &7Grants &f" + giveCount + " &7items"));
            }
        }
        if (!randomP5u5 && cost >= 5000) {
            lore.add(ChatUtil.color("  &8» &6Limited rotating stock"));
        }
        lore.add(ChatUtil.color("&8&m─────────────────"));
        lore.add(ChatUtil.color("  &a&l» &fClick to purchase"));

        meta.setLore(lore);
        display.setItemMeta(meta);
        return display;
    }

    /** Admin editor list icon with edit hints. */
    public ItemStack asAdminDisplayItem(int index, String tabLabel) {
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
        }
        lore.add(ChatUtil.color(""));
        if (randomP5u5) {
            lore.add(ChatUtil.color("  &7Price: &612.5k–15k &e(variable)"));
            lore.add(ChatUtil.color("  &dRandom P5U5: &aON"));
        } else {
            lore.add(ChatUtil.color("  &7Price: &6" + cost + " &eMobCoins"));
        }
        if (giveCount > 1) {
            lore.add(ChatUtil.color("  &7Give count: &f" + giveCount));
        }
        if (isCrateKey()) {
            lore.add(ChatUtil.color("  &7Crate key: &f" + crateKeyId));
        }
        lore.add(ChatUtil.color(""));
        lore.add(ChatUtil.color("  &8Tab: &f" + tabLabel + "  &8#&f" + (index + 1)));
        lore.add(ChatUtil.color(""));
        lore.add(ChatUtil.color("  &7Left / Right: &f±100 MC"));
        lore.add(ChatUtil.color("  &7Shift ±: &f±1000 MC"));
        if ("util".equalsIgnoreCase(tabLabel)) {
            lore.add(ChatUtil.color("  &7Middle-click: &ftoggle random P5U5"));
        }
        lore.add(ChatUtil.color("  &7Drop (Q): &cremove"));
        lore.add(ChatUtil.color("&8&m─────────────────"));

        meta.setLore(lore);
        display.setItemMeta(meta);
        return display;
    }

    public static MobShopEntry fromHeldItem(ItemStack item, int defaultCost) {
        if (item == null || item.getType() == Material.AIR) return null;
        ItemStack clone = item.clone();
        clone.setAmount(1);
        String displayName = clone.getItemMeta() != null && clone.getItemMeta().hasDisplayName()
                ? ChatColor.stripColor(clone.getItemMeta().getDisplayName())
                : formatMaterial(clone.getType());
        return new MobShopEntry(displayName, defaultCost, "", clone);
    }

    private static String formatMaterial(Material mat) {
        String raw = mat.name().toLowerCase().replace('_', ' ');
        return Character.toUpperCase(raw.charAt(0)) + raw.substring(1);
    }

    public static MobShopEntry fromSection(ConfigurationSection section, ApexCore plugin) {
        if (section == null) return null;

        String name = section.getString("name", "Shop Item");
        int cost = section.getInt("cost", 0);
        String description = section.getString("description", "");
        int giveCount = Math.max(1, section.getInt("give-count", 1));
        boolean randomP5u5 = section.getBoolean("random-p5u5", false);

        String crateKey = section.getString("crate-key");
        if (crateKey != null && !crateKey.trim().isEmpty()) {
            int keyAmount = Math.max(1, section.getInt("key-amount", 1));
            ItemStack display = resolveCrateKeyDisplay(plugin, crateKey.trim(), keyAmount);
            MobShopEntry entry = new MobShopEntry(name, cost, description, display, crateKey.trim(), keyAmount,
                    giveCount, randomP5u5);
            return entry;
        }

        ItemStack reward = resolveItem(section, plugin);
        if (reward == null) return null;
        return new MobShopEntry(name, cost, description, reward, null, 0, giveCount, randomP5u5);
    }

    public void writeToSection(ConfigurationSection section) {
        section.set("name", name);
        section.set("cost", cost);
        if (description != null && !description.isEmpty()) {
            section.set("description", description);
        } else {
            section.set("description", null);
        }
        if (giveCount > 1) {
            section.set("give-count", giveCount);
        } else {
            section.set("give-count", null);
        }
        if (randomP5u5) {
            section.set("random-p5u5", true);
        } else {
            section.set("random-p5u5", null);
        }

        if (isCrateKey()) {
            section.set("crate-key", crateKeyId);
            section.set("key-amount", crateKeyAmount);
            section.set("item-base64", null);
        } else {
            section.set("crate-key", null);
            section.set("key-amount", null);
            section.set("item-base64", BukkitSerialization.toBase64(new ItemStack[]{reward}));
        }
    }

    private static ItemStack resolveCrateKeyDisplay(ApexCore plugin, String crateId, int amount) {
        if (plugin.getCrateManager() != null) {
            Crate crate = plugin.getCrateManager().getCrate(crateId);
            if (crate != null) {
                ItemStack key = crate.getKeyItem().clone();
                key.setAmount(Math.max(1, amount));
                return key;
            }
        }
        ItemStack fallback = new ItemStack(Material.TRIPWIRE_HOOK, Math.max(1, amount));
        ItemMeta meta = fallback.getItemMeta();
        meta.setDisplayName(ChatUtil.color("&6" + crateId + " Key"));
        fallback.setItemMeta(meta);
        return fallback;
    }

    private static ItemStack resolveItem(ConfigurationSection section, ApexCore plugin) {
        String base64 = section.getString("item-base64");
        if (base64 != null && !base64.trim().isEmpty()) {
            ItemStack[] items = BukkitSerialization.itemStackArrayFromBase64(base64);
            if (items.length > 0 && items[0] != null && items[0].getType() != Material.AIR) {
                return items[0];
            }
        }

        ConfigurationSection itemSec = section.getConfigurationSection("item");
        if (itemSec != null) {
            String matName = itemSec.getString("material");
            if (matName != null) {
                Material mat = Material.matchMaterial(matName.trim().toUpperCase());
                if (mat != null) {
                    int amount = Math.max(1, itemSec.getInt("amount", 1));
                    short data = (short) itemSec.getInt("data", 0);
                    return new ItemStack(mat, amount, data);
                }
            }
        }
        return null;
    }

    /** Legacy map support when migrating from map-list saves. */
    public static MobShopEntry fromMap(Map<?, ?> map, ApexCore plugin) {
        if (map == null) return null;
        Map<String, Object> copy = new LinkedHashMap<>();
        for (Map.Entry<?, ?> e : map.entrySet()) {
            if (e.getKey() != null) copy.put(String.valueOf(e.getKey()), e.getValue());
        }
        org.bukkit.configuration.file.YamlConfiguration tmp = new org.bukkit.configuration.file.YamlConfiguration();
        for (Map.Entry<String, Object> e : copy.entrySet()) {
            tmp.set("entry." + e.getKey(), e.getValue());
        }
        return fromSection(tmp.getConfigurationSection("entry"), plugin);
    }
}
