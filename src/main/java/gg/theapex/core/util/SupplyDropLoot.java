package gg.theapex.core.util;

import gg.theapex.core.ApexCore;
import gg.theapex.core.crates.Crate;
import gg.theapex.core.utils.StackableItemUtil;
import gg.theapex.core.utils.TitleUtils;
import org.bukkit.ChatColor;
import org.bukkit.Material;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/**
 * Shared loot for timed warzone supply caches ({@link gg.theapex.core.envoy.ApexEnvoy})
 * and player-placed supply signals ({@link gg.theapex.core.managers.SupplySignalManager}).
 */
public final class SupplyDropLoot {

    public enum Profile {
        /** Timed warzone crates. */
        ENVOY,
        /** Player-placed supply signal chest. */
        SIGNAL
    }

    private SupplyDropLoot() {}

    public static void fillSignalChest(ApexCore plugin, Inventory inv, Random random) {
        inv.clear();
        inv.setItem(0, plainStack(Material.ENDER_PEARL, 2 + random.nextInt(2)));
        inv.setItem(1, plainStack(Material.EXP_BOTTLE, 16 + random.nextInt(9)));
        inv.setItem(2, plainStack(Material.GOLDEN_APPLE, 1 + random.nextInt(2)));

        int rolls = 6 + random.nextInt(3);
        for (int i = 0; i < rolls; i++) {
            int slot = firstEmpty(inv);
            if (slot < 0) break;
            inv.setItem(slot, roll(plugin, random, Profile.SIGNAL).item);
        }
    }

    public static void fillEnvoyChest(ApexCore plugin, Inventory inv, Random random, int rolls) {
        inv.clear();
        for (int i = 0; i < rolls; i++) {
            RollOutcome outcome = roll(plugin, random, Profile.ENVOY);
            inv.addItem(outcome.item);
        }
    }

    public static RollOutcome roll(ApexCore plugin, Random random, Profile profile) {
        int roll = random.nextInt(1000);
        if (profile == Profile.SIGNAL) {
            if (roll >= 975) return new RollOutcome(rollJackpot(plugin, random, true), true, true);
            if (roll >= 855) return new RollOutcome(rollLucky(plugin, random, true), true, false);
            if (roll >= 630) return new RollOutcome(rollUncommon(plugin, random, true), false, false);
            if (roll >= 350) return new RollOutcome(rollUtility(plugin, random, true), false, false);
            return new RollOutcome(rollScrap(plugin, random, true), false, false);
        }
        if (roll >= 985) return new RollOutcome(rollJackpot(plugin, random, false), true, true);
        if (roll >= 865) return new RollOutcome(rollLucky(plugin, random, false), true, false);
        if (roll >= 665) return new RollOutcome(rollUncommon(plugin, random, false), false, false);
        if (roll >= 415) return new RollOutcome(rollUtility(plugin, random, false), false, false);
        return new RollOutcome(rollScrap(plugin, random, false), false, false);
    }

    public static void notifyLuckyPull(Player player, RollOutcome outcome) {
        if (player == null || outcome == null || !outcome.lucky) return;
        if (outcome.jackpot) {
            TitleUtils.sendActionBar(player, ChatColor.GOLD + "" + ChatColor.BOLD + "APEX"
                    + ChatColor.GRAY + " » " + ChatColor.YELLOW + "High-tier cache pull");
        } else {
            TitleUtils.sendActionBar(player, ChatColor.GOLD + "APEX"
                    + ChatColor.GRAY + " » " + ChatColor.WHITE + "Solid cache pull");
        }
    }

    private static ItemStack rollScrap(ApexCore plugin, Random random, boolean signal) {
        switch (random.nextInt(6)) {
            case 0:
                int note = signal ? 40 + random.nextInt(26) : 30 + random.nextInt(21);
                return cacheTag(plugin.getItemManager().createBankNote(note), null);
            case 1:
                return cacheTag(createStack(Material.DIAMOND, 2 + random.nextInt(signal ? 3 : 2)), "&bDiamond");
            case 2:
                return plainStack(Material.EXP_BOTTLE, 8 + random.nextInt(signal ? 8 : 6));
            case 3:
                return plainStack(Material.ENDER_PEARL, 2 + random.nextInt(2));
            case 4:
                return plainStack(Material.GOLDEN_APPLE, 1);
            default:
                return plainStack(Material.ARROW, 16 + random.nextInt(17));
        }
    }

    private static ItemStack rollUtility(ApexCore plugin, Random random, boolean signal) {
        if (random.nextInt(100) < 8) {
            return cacheTag(createPotion(8201, "&cStrength I"), null);
        }
        switch (random.nextInt(5)) {
            case 0:
                return cacheTag(createPotion(16388, "&2Poison Splash"), null);
            case 1:
                return plainStack(Material.ENDER_PEARL, 2 + random.nextInt(2));
            case 2:
                int cash = signal ? 55 + random.nextInt(31) : 45 + random.nextInt(26);
                return cacheTag(plugin.getItemManager().createBankNote(cash), null);
            case 3:
                return plainStack(Material.GOLDEN_APPLE, 1 + random.nextInt(signal ? 2 : 1));
            default:
                return cacheTag(createPotion(8194, "&dSpeed II"), null);
        }
    }

    private static ItemStack rollUncommon(ApexCore plugin, Random random, boolean signal) {
        switch (random.nextInt(6)) {
            case 0:
                return cacheTag(plugin.getItemManager().getMysteryBook("Common"), null);
            case 1:
                return cacheTag(plugin.getItemManager().getCombatWeb(1 + random.nextInt(signal ? 2 : 1)), null);
            case 2:
                return cacheTag(createIronPiece(random), null);
            case 3:
                return cacheTag(plugin.getItemManager().createBankNote(signal ? 70 + random.nextInt(36) : 60 + random.nextInt(31)), null);
            case 4:
                if (signal && random.nextInt(100) < 15) {
                    return cacheTag(crateKey(plugin, "vote", 1), null);
                }
                return plainStack(Material.EXP_BOTTLE, 12 + random.nextInt(7));
            default:
                return plainStack(Material.ENDER_PEARL, 2 + random.nextInt(2));
        }
    }

    private static ItemStack rollLucky(ApexCore plugin, Random random, boolean signal) {
        switch (random.nextInt(9)) {
            case 0:
                return cacheTag(plugin.getItemManager().getMysteryBook("Rare"), null);
            case 1:
                return cacheTag(plugin.getItemManager().createBankNote(signal ? 100 + random.nextInt(51) : 85 + random.nextInt(41)), null);
            case 2:
                return cacheTag(createDiamondPiece(random, 2), null);
            case 3:
                return cacheTag(rollSupplySword(random, SwordTier.LUCKY), null);
            case 4:
                return cacheTag(createPunchBow(2), null);
            case 5:
                return plainStack(Material.GOLDEN_APPLE, 1 + random.nextInt(signal ? 2 : 1));
            case 6:
                if (random.nextInt(100) < (signal ? 22 : 14)) {
                    return cacheTag(crateKey(plugin, "vote", 1), null);
                }
                return cacheTag(plugin.getItemManager().getCombatWeb(2 + random.nextInt(2)), null);
            case 7:
                if (signal && random.nextInt(100) < 10) {
                    return cacheTag(crateKey(plugin, "event", 1), null);
                }
                return cacheTag(plugin.getItemManager().getMysteryBook("Common"), null);
            default:
                if (random.nextInt(100) < 35) {
                    return cacheTag(rollSupplySword(random, SwordTier.LUCKY), null);
                }
                return cacheTag(createPotion(8194, "&dSpeed II"), null);
        }
    }

    private static ItemStack rollJackpot(ApexCore plugin, Random random, boolean signal) {
        switch (random.nextInt(7)) {
            case 0:
                return cacheTag(plugin.getItemManager().getMysteryBook("Rare"), null);
            case 1:
                return cacheTag(createDiamondPiece(random, signal ? 3 : 2), null);
            case 2:
                return cacheTag(createDiamondPiece(random, signal ? 4 : 3), null);
            case 3:
                return cacheTag(plugin.getItemManager().createBankNote(signal ? 150 + random.nextInt(71) : 125 + random.nextInt(51)), null);
            case 4:
                if (random.nextInt(100) < (signal ? 38 : 25)) {
                    return cacheTag(crateKey(plugin, "event", 1), null);
                }
                return cacheTag(crateKey(plugin, "vote", 1), null);
            case 5:
                return cacheTag(rollSupplySword(random, SwordTier.JACKPOT), null);
            default:
                if (random.nextInt(100) < 50) {
                    return cacheTag(rollSupplySword(random, SwordTier.JACKPOT), null);
                }
                return cacheTag(createDiamondPiece(random, signal ? 3 : 2), null);
        }
    }

    private static ItemStack crateKey(ApexCore plugin, String crateId, int amount) {
        if (plugin.getCrateManager() == null) return new ItemStack(Material.TRIPWIRE_HOOK, amount);
        Crate crate = plugin.getCrateManager().getCrate(crateId);
        if (crate == null) return new ItemStack(Material.TRIPWIRE_HOOK, amount);
        ItemStack key = crate.getKeyItem().clone();
        key.setAmount(amount);
        return key;
    }

    private static ItemStack createIronPiece(Random random) {
        Material[] armor = {
                Material.IRON_HELMET, Material.IRON_CHESTPLATE,
                Material.IRON_LEGGINGS, Material.IRON_BOOTS
        };
        Material type = armor[random.nextInt(armor.length)];
        ItemStack piece = new ItemStack(type);
        piece.addUnsafeEnchantment(Enchantment.PROTECTION_ENVIRONMENTAL, 1);
        piece.addUnsafeEnchantment(Enchantment.DURABILITY, 2);
        ItemMeta meta = piece.getItemMeta();
        meta.setDisplayName(color("&7" + formatArmorName(type)));
        piece.setItemMeta(meta);
        return piece;
    }

    private static ItemStack createDiamondPiece(Random random, int prot) {
        Material[] armor = {
                Material.DIAMOND_HELMET, Material.DIAMOND_CHESTPLATE,
                Material.DIAMOND_LEGGINGS, Material.DIAMOND_BOOTS
        };
        Material type = armor[random.nextInt(armor.length)];
        ItemStack piece = new ItemStack(type);
        piece.addUnsafeEnchantment(Enchantment.PROTECTION_ENVIRONMENTAL, prot);
        piece.addUnsafeEnchantment(Enchantment.DURABILITY, prot >= 3 ? 3 : 2);
        ItemMeta meta = piece.getItemMeta();
        meta.setDisplayName(color("&bP" + prot + " &7" + formatArmorName(type)));
        piece.setItemMeta(meta);
        return piece;
    }

    private enum SwordTier { LUCKY, JACKPOT }

    /** Sharp III/IV/V + Fire II swords; Sharp V also gets Unbreaking III. */
    private static ItemStack rollSupplySword(Random random, SwordTier tier) {
        int roll = random.nextInt(100);
        if (tier == SwordTier.JACKPOT) {
            if (roll < 40) return createCombatSword(5, 2, 3, "&4&lSharp V &6Fire II &7Unb III");
            if (roll < 75) return createCombatSword(4, 2, 0, "&c&lSharp IV &6Fire II");
            return createCombatSword(3, 2, 0, "&cSharp III &6Fire II");
        }
        if (roll < 10) return createCombatSword(5, 2, 3, "&4&lSharp V &6Fire II &7Unb III");
        if (roll < 45) return createCombatSword(4, 2, 0, "&c&lSharp IV &6Fire II");
        return createCombatSword(3, 2, 0, "&cSharp III &6Fire II");
    }

    private static ItemStack createCombatSword(int sharp, int fireAspect, int unbreaking, String displayName) {
        ItemStack sword = new ItemStack(Material.DIAMOND_SWORD);
        sword.addUnsafeEnchantment(Enchantment.DAMAGE_ALL, sharp);
        if (fireAspect > 0) sword.addUnsafeEnchantment(Enchantment.FIRE_ASPECT, fireAspect);
        if (unbreaking > 0) sword.addUnsafeEnchantment(Enchantment.DURABILITY, unbreaking);
        ItemMeta meta = sword.getItemMeta();
        meta.setDisplayName(color(displayName));
        sword.setItemMeta(meta);
        return sword;
    }

    private static ItemStack createPunchBow(int punch) {
        ItemStack bow = new ItemStack(Material.BOW);
        bow.addUnsafeEnchantment(Enchantment.ARROW_KNOCKBACK, punch);
        bow.addUnsafeEnchantment(Enchantment.DURABILITY, 2);
        ItemMeta meta = bow.getItemMeta();
        meta.setDisplayName(color("&aPunch " + punch + " Bow"));
        bow.setItemMeta(meta);
        return bow;
    }

    private static String formatArmorName(Material type) {
        return type.name().replace("DIAMOND_", "").replace("IRON_", "").replace("_", " ");
    }

    private static ItemStack createPotion(int data, String name) {
        ItemStack pot = new ItemStack(Material.POTION, 1, (short) data);
        ItemMeta meta = pot.getItemMeta();
        meta.setDisplayName(color(name));
        pot.setItemMeta(meta);
        return pot;
    }

    private static ItemStack createStack(Material mat, int amount) {
        return new ItemStack(mat, amount);
    }

    private static ItemStack createStack(Material mat, int amount, int data) {
        return new ItemStack(mat, amount, (short) data);
    }

    private static ItemStack plainStack(Material mat, int amount) {
        return StackableItemUtil.createVanillaStack(mat, amount);
    }


    /** Subtle supply tag — no tier spam in lore. */
    private static ItemStack cacheTag(ItemStack item, String displayName) {
        if (item == null) return new ItemStack(Material.AIR);
        ItemMeta meta = item.getItemMeta();
        if (meta == null) return item;

        if (displayName != null) {
            meta.setDisplayName(color(displayName));
        }

        List<String> lore = meta.hasLore() ? new ArrayList<>(meta.getLore()) : new ArrayList<>();
        lore.add(color("&8Supply cache"));
        meta.setLore(lore);
        item.setItemMeta(meta);
        return item;
    }

    private static int firstEmpty(Inventory inv) {
        for (int i = 0; i < inv.getSize(); i++) {
            ItemStack item = inv.getItem(i);
            if (item == null || item.getType() == Material.AIR) return i;
        }
        return -1;
    }

    private static String color(String s) {
        return ChatColor.translateAlternateColorCodes('&', s);
    }

    public static final class RollOutcome {
        public final ItemStack item;
        public final boolean lucky;
        public final boolean jackpot;

        public RollOutcome(ItemStack item, boolean lucky, boolean jackpot) {
            this.item = item;
            this.lucky = lucky;
            this.jackpot = jackpot;
        }
    }
}
