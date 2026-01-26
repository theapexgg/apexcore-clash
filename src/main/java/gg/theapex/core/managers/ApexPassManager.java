package gg.theapex.core.managers;

import gg.theapex.core.ApexCore;
import org.bukkit.ChatColor;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.util.HashMap;
import java.util.Map;
import java.util.Random;
import java.util.concurrent.ThreadLocalRandom;
import java.util.function.Consumer;

public class ApexPassManager {

    private final ApexCore plugin;
    private final Map<Integer, PassReward> freeRewards = new HashMap<>();
    private final Map<Integer, PassReward> premiumRewards = new HashMap<>();
    private final Random random = new Random();

    public ApexPassManager(ApexCore plugin) {
        this.plugin = plugin;
        initRewards();
    }

    /**
     * ==========================================
     *        EDIT BATTLE PASS REWARDS HERE
     * ==========================================
     */
    private void initRewards() {
        // --- FREE TRACK (Basic Gear, Consumables, Small Money) ---
        addFree(1, "Diamond Sword", p -> p.getInventory().addItem(new ItemStack(Material.DIAMOND_SWORD)));
        addFree(5, "$500", p -> plugin.getEconomyManager().deposit(p, 500));
        addFree(10, "16x Golden Apples", p -> p.getInventory().addItem(new ItemStack(Material.GOLDEN_APPLE, 16)));
        addFree(15, "Diamond Sword", p -> p.getInventory().addItem(new ItemStack(Material.DIAMOND_SWORD)));
        addFree(20, "Diamond Armor Set", p -> {
            p.getInventory().addItem(new ItemStack(Material.DIAMOND_HELMET));
            p.getInventory().addItem(new ItemStack(Material.DIAMOND_CHESTPLATE));
            p.getInventory().addItem(new ItemStack(Material.DIAMOND_LEGGINGS));
            p.getInventory().addItem(new ItemStack(Material.DIAMOND_BOOTS));
        });
        addFree(25, "16x Ender Pearls", p -> p.getInventory().addItem(new ItemStack(Material.ENDER_PEARL, 16)));
        addFree(30, "$1,000", p -> plugin.getEconomyManager().deposit(p, 1000));
        addFree(40, "Diamond Chestplate", p -> p.getInventory().addItem(new ItemStack(Material.DIAMOND_CHESTPLATE)));
        addFree(50, "64x XP Bottles", p -> p.getInventory().addItem(new ItemStack(Material.EXP_BOTTLE, 64)));
        addFree(60, "$2,500", p -> plugin.getEconomyManager().deposit(p, 2500));
        addFree(75, "Full Diamond Armor", p -> {
            p.getInventory().addItem(new ItemStack(Material.DIAMOND_HELMET));
            p.getInventory().addItem(new ItemStack(Material.DIAMOND_CHESTPLATE));
            p.getInventory().addItem(new ItemStack(Material.DIAMOND_LEGGINGS));
            p.getInventory().addItem(new ItemStack(Material.DIAMOND_BOOTS));
        });
        addFree(90, "Sharpness 5 Diamond Sword", p -> p.getInventory().addItem(createEnchantedItem(Material.DIAMOND_SWORD, 1, Enchantment.DAMAGE_ALL, 5)));
        addFree(100, "$5,000 + 32x Gapples", p -> {
            plugin.getEconomyManager().deposit(p, 5000);
            p.getInventory().addItem(new ItemStack(Material.GOLDEN_APPLE, 32));
        });

        // --- PREMIUM TRACK (Enchanted Gear, God Apples, Big Money) ---
        addPrem(1, "Sharpness 5 Diamond Sword", p -> p.getInventory().addItem(createEnchantedItem(Material.DIAMOND_SWORD, 5, Enchantment.DAMAGE_ALL, 1)));
        addPrem(5, "$2,000", p -> plugin.getEconomyManager().deposit(p, 2000));
        addPrem(10, "Protection 1 Diamond Armor", p -> giveArmorSet(p, 1));
        addPrem(15, "64x Golden Apples", p -> p.getInventory().addItem(new ItemStack(Material.GOLDEN_APPLE, 64)));
        addPrem(20, "$5,000", p -> plugin.getEconomyManager().deposit(p, 5000));
        addPrem(25, "Sharpness 2 Diamond Sword", p -> p.getInventory().addItem(createEnchantedItem(Material.DIAMOND_SWORD, 1, Enchantment.DAMAGE_ALL, 2)));
        addPrem(30, "32x Ender Pearls", p -> p.getInventory().addItem(new ItemStack(Material.ENDER_PEARL, 32)));
        addPrem(40, "Protection 2 Diamond Armor", p -> giveArmorSet(p, 2));
        addPrem(50, "8x God Apples", p -> p.getInventory().addItem(new ItemStack(Material.GOLDEN_APPLE, 8, (short) 1)));
        addPrem(60, "Sharpness 3 Diamond Sword", p -> p.getInventory().addItem(createEnchantedItem(Material.DIAMOND_SWORD, 1, Enchantment.DAMAGE_ALL, 3)));
        addPrem(70, "$10,000", p -> plugin.getEconomyManager().deposit(p, 10000));
        addPrem(80, "Protection 3 Diamond Armor", p -> giveArmorSet(p, 3));
        addPrem(90, "32x God Apples", p -> p.getInventory().addItem(new ItemStack(Material.GOLDEN_APPLE, 32, (short) 1)));
        addPrem(95, "Sharpness 4 Diamond Sword", p -> p.getInventory().addItem(createEnchantedItem(Material.DIAMOND_SWORD, 1, Enchantment.DAMAGE_ALL, 4)));
        addPrem(100, "Sharp 5 Sword + Prot 4 Set", p -> {
            p.getInventory().addItem(createEnchantedItem(Material.DIAMOND_SWORD, 1, Enchantment.DAMAGE_ALL, 5));
            giveArmorSet(p, 4);
            plugin.getEconomyManager().deposit(p, 25000);
        });
    }

    // ==========================================
    //              GUI INTEGRATION
    // ==========================================

    public Material getRewardIcon(int level, boolean isPremium) {
        Map<Integer, PassReward> rewards = isPremium ? premiumRewards : freeRewards;
        PassReward reward = rewards.get(level);

        if (reward == null) {
            // Filler icons
            if (isPremium) return Material.GOLD_INGOT;
            return Material.EXP_BOTTLE;
        }

        String nameLower = reward.name.toLowerCase();
        if (nameLower.contains("sword")) return Material.DIAMOND_SWORD;
        if (nameLower.contains("armor") || nameLower.contains("set") || nameLower.contains("chestplate")) return Material.DIAMOND_CHESTPLATE;
        if (nameLower.contains("apple")) return Material.GOLDEN_APPLE;
        if (nameLower.contains("pearl")) return Material.ENDER_PEARL;
        if (nameLower.contains("$")) return Material.GOLD_INGOT;

        return Material.CHEST;
    }

    public String getRewardName(int level, boolean isPremium) {
        Map<Integer, PassReward> map = isPremium ? premiumRewards : freeRewards;
        if (map.containsKey(level)) return map.get(level).name;
        return isPremium ? "Bonus Money/XP" : "Small Supply Drop";
    }

    public void claimSingleReward(Player p, int level, boolean isPremium) {
        PassReward reward;
        boolean isMilestone = (level % 10 == 0) || (level == 1) || (level == 100);

        if (isPremium) {
            reward = premiumRewards.getOrDefault(level, generateFillerReward(level, true));
            plugin.getPlayerDataManager().setPremiumRewardClaimed(p.getUniqueId(), level);
        } else {
            reward = freeRewards.getOrDefault(level, generateFillerReward(level, false));
            plugin.getPlayerDataManager().setPassRewardClaimed(p.getUniqueId(), level);
        }

        reward.action.accept(p);
        p.sendMessage(color("&6&lAPEX Pass &8&l» &7Claimed &f" + reward.name + " &7from level &e" + level));

        if (isMilestone) {
            p.playSound(p.getLocation(), Sound.LEVEL_UP, 1f, 1f);
        } else {
            p.playSound(p.getLocation(), Sound.ORB_PICKUP, 1f, 1.5f);
        }
    }

    public void tryClaimReward(Player p) {
        int currentLevel = plugin.getPlayerDataManager().getApexLevel(p.getUniqueId());
        boolean hasPlus = plugin.getPlayerDataManager().hasApexPlus(p.getUniqueId());
        int count = 0;

        for (int i = 1; i <= currentLevel; i++) {
            if (!plugin.getPlayerDataManager().hasClaimedPassReward(p.getUniqueId(), i)) {
                claimSingleReward(p, i, false);
                count++;
            }
            if (hasPlus && !plugin.getPlayerDataManager().hasClaimedPremiumReward(p.getUniqueId(), i)) {
                claimSingleReward(p, i, true);
                count++;
            }
        }

        if (count == 0) p.sendMessage(ChatColor.RED + "No new rewards to claim!");
        else p.sendMessage(color("&aClaimed &e" + count + " &arewards!"));
    }

    private PassReward generateFillerReward(int level, boolean isPremium) {
        int chance = random.nextInt(100);

        if (isPremium) {
            // Premium Filler: Better money, Diamonds, XP
            if (chance < 50) {
                int amount = ThreadLocalRandom.current().nextInt(200, 500);
                return new PassReward("$" + amount, p -> plugin.getEconomyManager().deposit(p, amount));
            } else if (chance < 80) {
                return new PassReward("16x XP Bottles", p -> p.getInventory().addItem(new ItemStack(Material.EXP_BOTTLE, 16)));
            } else {
                return new PassReward("4x Diamonds", p -> p.getInventory().addItem(new ItemStack(Material.DIAMOND, 4)));
            }
        }

        // Free Filler: Small money, XP
        if (chance < 60) {
            int amount = ThreadLocalRandom.current().nextInt(50, 150);
            return new PassReward("$" + amount, p -> plugin.getEconomyManager().deposit(p, amount));
        } else {
            return new PassReward("8x XP Bottles", p -> p.getInventory().addItem(new ItemStack(Material.EXP_BOTTLE, 8)));
        }
    }

    // Helper to give full prot sets
    private void giveArmorSet(Player p, int protLevel) {
        p.getInventory().addItem(createEnchantedItem(Material.DIAMOND_HELMET, 1, Enchantment.PROTECTION_ENVIRONMENTAL, protLevel));
        p.getInventory().addItem(createEnchantedItem(Material.DIAMOND_CHESTPLATE, 1, Enchantment.PROTECTION_ENVIRONMENTAL, protLevel));
        p.getInventory().addItem(createEnchantedItem(Material.DIAMOND_LEGGINGS, 1, Enchantment.PROTECTION_ENVIRONMENTAL, protLevel));
        p.getInventory().addItem(createEnchantedItem(Material.DIAMOND_BOOTS, 1, Enchantment.PROTECTION_ENVIRONMENTAL, protLevel));
    }

    private ItemStack createEnchantedItem(Material mat, int amount, Enchantment ench, int level) {
        ItemStack item = new ItemStack(mat, amount);
        // We only add meta if we are enchanting, otherwise default name is fine
        ItemMeta meta = item.getItemMeta();
        if (meta != null) {
            meta.addEnchant(ench, level, true);
            item.setItemMeta(meta);
        }
        return item;
    }

    private void addFree(int level, String name, Consumer<Player> action) { freeRewards.put(level, new PassReward(name, action)); }
    private void addPrem(int level, String name, Consumer<Player> action) { premiumRewards.put(level, new PassReward(name, action)); }
    private String color(String s) { return ChatColor.translateAlternateColorCodes('&', s); }

    private static class PassReward {
        String name;
        Consumer<Player> action;
        public PassReward(String name, Consumer<Player> action) { this.name = name; this.action = action; }
    }
}
