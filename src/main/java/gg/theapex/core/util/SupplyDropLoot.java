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
 *
 * KitPvP tier goals (per roll):
 * <ul>
 *   <li>Junk — mostly salvage; envoy ~48%, signal ~38%</li>
 *   <li>Usable — pearls, XP, str/poison/slow splash; envoy ~25%, signal ~27%</li>
 *   <li>Uncommon — instant health, speed II, books, P2 iron, diamonds; ~17–23%</li>
 *   <li>Lucky — jump boost splash (rare here), rare books, webs, keys, supply sword; ~8–10%</li>
 *   <li>Jackpot — legendary book, P3+ gear, crate keys, FA supply blade; envoy ~1.5%, signal ~2.5%</li>
 * </ul>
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
        inv.setItem(0, plainStack(Material.ENDER_PEARL, 1 + random.nextInt(2)));
        inv.setItem(1, plainStack(Material.EXP_BOTTLE, 8 + random.nextInt(9)));
        inv.setItem(2, plainStack(Material.EXP_BOTTLE, 12));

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
            if (roll >= 880) return new RollOutcome(rollLucky(plugin, random, true), true, false);
            if (roll >= 650) return new RollOutcome(rollUncommon(plugin, random, true), false, false);
            if (roll >= 380) return new RollOutcome(rollUsable(plugin, random, true), false, false);
            return new RollOutcome(rollJunk(plugin, random, true), false, false);
        }
        if (roll >= 985) return new RollOutcome(rollJackpot(plugin, random, false), true, true);
        if (roll >= 900) return new RollOutcome(rollLucky(plugin, random, false), true, false);
        if (roll >= 730) return new RollOutcome(rollUncommon(plugin, random, false), false, false);
        if (roll >= 480) return new RollOutcome(rollUsable(plugin, random, false), false, false);
        return new RollOutcome(rollJunk(plugin, random, false), false, false);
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

    /** Low-value salvage — feels like warzone fluff, occasional bonus XP. */
    private static ItemStack rollJunk(ApexCore plugin, Random random, boolean signal) {
        switch (random.nextInt(10)) {
            case 0:
                return cacheTag(plainStack(Material.ROTTEN_FLESH, 8 + random.nextInt(9)), "&7Salvaged Rations");
            case 1:
                return cacheTag(plainStack(Material.BONE, 4 + random.nextInt(5)), "&7Bone Scrap");
            case 2:
                return cacheTag(plainStack(Material.STRING, 8 + random.nextInt(9)), "&7Tangled String");
            case 3:
                return cacheTag(plainStack(Material.LEATHER, 4 + random.nextInt(5)), "&7Worn Leather");
            case 4:
                return cacheTag(plainStack(Material.COBBLESTONE, 32 + random.nextInt(33)), "&7Warzone Rubble");
            case 5:
                return plainStack(Material.ARROW, 16 + random.nextInt(17));
            case 6:
                return cacheTag(plainStack(Material.COAL, 8 + random.nextInt(9)), "&7Charcoal Bundle");
            case 7:
                return plainStack(Material.EXP_BOTTLE, signal ? 6 + random.nextInt(5) : 4 + random.nextInt(4));
            case 8:
                return cacheTag(createScavengerBoots(), null);
            default:
                return plainStack(Material.EXP_BOTTLE, 4 + random.nextInt(signal ? 5 : 4));
        }
    }

    /**
     * Fight staples only — no jump boost, no instant health, no diamonds (those sit higher).
     */
    private static ItemStack rollUsable(ApexCore plugin, Random random, boolean signal) {
        int pick = random.nextInt(100);
        if (pick < 22) {
            return plainStack(Material.ENDER_PEARL, 2 + random.nextInt(2));
        }
        if (pick < 58) {
            return plainStack(Material.EXP_BOTTLE, 12 + random.nextInt(signal ? 17 : 13));
        }
        if (pick < 70) {
            return cacheTag(createPotion(8201, "&cStrength I"), null);
        }
        if (pick < 80) {
            return cacheTag(createPotion(16388, "&2Poison Splash"), null);
        }
        if (pick < 88) {
            return cacheTag(createPotion(16426, "&7Slowness Splash"), null);
        }
        if (pick < 95) {
            return plainStack(Material.EXP_BOTTLE, signal ? 20 + random.nextInt(13) : 16 + random.nextInt(9));
        }
        return cacheTag(plugin.getItemManager().getCombatWeb(1), null);
    }

    private static ItemStack rollUncommon(ApexCore plugin, Random random, boolean signal) {
        int pick = random.nextInt(100);
        if (pick < 18) {
            return cacheTag(plugin.getItemManager().getMysteryBook("Common"), null);
        }
        if (pick < 28) {
            if (random.nextInt(100) < (signal ? 22 : 12)) {
                return cacheTag(plugin.getItemManager().getMysteryBook("Rare"), null);
            }
            return cacheTag(plugin.getItemManager().getMysteryBook("Common"), null);
        }
        if (pick < 42) {
            return cacheTag(plugin.getItemManager().createInstantHealthSplash(1), null);
        }
        if (pick < 52) {
            return cacheTag(createPotion(8194, "&dSpeed II"), null);
        }
        if (pick < 62) {
            return cacheTag(createStack(Material.DIAMOND, 1 + random.nextInt(signal ? 3 : 2)), "&bDiamonds");
        }
        if (pick < 72) {
            return cacheTag(createIronPiece(random), null);
        }
        if (pick < 82) {
            return cacheTag(plugin.getItemManager().getRareCombatWeb(1), null);
        }
        if (pick < 90) {
            return cacheTag(createStack(Material.IRON_INGOT, signal ? 6 + random.nextInt(5) : 4 + random.nextInt(4)), "&7Iron Bundle");
        }
        if (pick < 96 && signal) {
            return cacheTag(crateKey(plugin, "vote", 1), null);
        }
        return plainStack(Material.ENDER_PEARL, 2 + random.nextInt(2));
    }

    private static ItemStack rollLucky(ApexCore plugin, Random random, boolean signal) {
        // Jump boost is strong in KitPvP — only a small slice of lucky rolls (~0.8–1% of all cache loot).
        if (random.nextInt(100) < (signal ? 14 : 10)) {
            return cacheTag(plugin.getItemManager().createJumpBoostSplash(1), "&a&lJump Boost II Splash");
        }

        switch (random.nextInt(9)) {
            case 0:
                return cacheTag(plugin.getItemManager().getMysteryBook("Rare"), null);
            case 1:
                if (random.nextInt(100) < (signal ? 10 : 5)) {
                    return cacheTag(plugin.getItemManager().getMysteryBook("Legendary"), null);
                }
                return cacheTag(plugin.getItemManager().getMysteryBook("Rare"), null);
            case 2:
                return cacheTag(plugin.getItemManager().getMysteryBook("Common"), "&6Lucky Pull");
            case 3:
                return cacheTag(createDiamondPiece(random, 2), null);
            case 4:
                return cacheTag(rollSupplySword(random, SwordTier.LUCKY), null);
            case 5:
                return cacheTag(createPunchBow(2), null);
            case 6:
                return plainStack(Material.EXP_BOTTLE, 16 + random.nextInt(8));
            case 7:
                if (random.nextInt(100) < (signal ? 22 : 14)) {
                    return cacheTag(crateKey(plugin, "vote", 1), null);
                }
                return cacheTag(plugin.getItemManager().getRareCombatWeb(2), null);
            default:
                if (signal && random.nextInt(100) < 6) {
                    return cacheTag(crateKey(plugin, "kill", 1), null);
                }
                if (random.nextInt(100) < (signal ? 10 : 6)) {
                    return cacheTag(crateKey(plugin, "event", 1), null);
                }
                return cacheTag(plugin.getItemManager().getRenameToken(), null);
        }
    }

    private static ItemStack rollJackpot(ApexCore plugin, Random random, boolean signal) {
        switch (random.nextInt(8)) {
            case 0:
                return cacheTag(plugin.getItemManager().getMysteryBook("Legendary"), null);
            case 1:
                return cacheTag(createDiamondPiece(random, signal ? 3 : 2), null);
            case 2:
                return cacheTag(createDiamondPiece(random, signal ? 4 : 3), null);
            case 3:
                return plainStack(Material.EXP_BOTTLE, signal ? 32 + random.nextInt(17) : 24 + random.nextInt(13));
            case 4:
                if (random.nextInt(100) < (signal ? 40 : 28)) {
                    return cacheTag(crateKey(plugin, "event", 1), null);
                }
                return cacheTag(crateKey(plugin, "vote", 1), null);
            case 5:
                return cacheTag(rollSupplySword(random, SwordTier.JACKPOT), null);
            case 6:
                if (signal && random.nextInt(100) < 20) {
                    return cacheTag(crateKey(plugin, "kill", 1), null);
                }
                return cacheTag(plugin.getItemManager().getMysteryBook("Rare"), null);
            default:
                return cacheTag(rollSupplySword(random, SwordTier.JACKPOT), null);
        }
    }

    private static ItemStack createScavengerBoots() {
        ItemStack boots = new ItemStack(Material.LEATHER_BOOTS);
        boots.addUnsafeEnchantment(Enchantment.PROTECTION_FALL, 1);
        ItemMeta meta = boots.getItemMeta();
        meta.setDisplayName(color("&7Scavenger Boots"));
        List<String> lore = new ArrayList<>();
        lore.add(color("&8Supply cache"));
        lore.add(color("&7Weak salvage gear"));
        meta.setLore(lore);
        boots.setItemMeta(meta);
        return boots;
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
        piece.addUnsafeEnchantment(Enchantment.PROTECTION_ENVIRONMENTAL, 2);
        piece.addUnsafeEnchantment(Enchantment.DURABILITY, 2);
        ItemMeta meta = piece.getItemMeta();
        meta.setDisplayName(color("&7P2 &7" + formatArmorName(type)));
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

    private static ItemStack rollSupplySword(Random random, SwordTier tier) {
        int roll = random.nextInt(100);
        if (tier == SwordTier.JACKPOT) {
            if (roll < 25) return createCombatSword(0, 0);
            if (roll < 50) return createCombatSword(2, 0);
            if (roll < 75) return createCombatSword(0, 3);
            return createCombatSword(2, 3);
        }
        if (roll < 35) return createCombatSword(0, 0);
        if (roll < 60) return createCombatSword(2, 0);
        if (roll < 85) return createCombatSword(0, 3);
        return createCombatSword(2, 3);
    }

    private static ItemStack createCombatSword(int fireAspect, int unbreaking) {
        ItemStack sword = new ItemStack(Material.DIAMOND_SWORD);
        sword.addUnsafeEnchantment(Enchantment.DAMAGE_ALL, 5);
        if (fireAspect > 0) sword.addUnsafeEnchantment(Enchantment.FIRE_ASPECT, fireAspect);
        if (unbreaking > 0) sword.addUnsafeEnchantment(Enchantment.DURABILITY, unbreaking);
        ItemMeta meta = sword.getItemMeta();
        meta.setDisplayName(color("&bSupply Blade"));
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

    private static ItemStack cacheTag(ItemStack item, String displayName) {
        if (item == null) return new ItemStack(Material.AIR);
        ItemMeta meta = item.getItemMeta();
        if (meta == null) return item;

        if (displayName != null) {
            meta.setDisplayName(color(displayName));
        }

        List<String> lore = meta.hasLore() ? new ArrayList<>(meta.getLore()) : new ArrayList<>();
        if (lore.stream().noneMatch(line -> ChatColor.stripColor(line).equalsIgnoreCase("Supply cache"))) {
            lore.add(color("&8Supply cache"));
        }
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
