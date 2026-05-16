package gg.theapex.core.duels;

import org.bukkit.Material;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.potion.Potion;
import org.bukkit.potion.PotionType;

import java.util.Arrays;
import java.util.HashMap;
import java.util.Map;

/**
 * Predefined duel kits. Each kit provides a full loadout.
 * Add new kits here — they auto-appear in /duel invite flow.
 */
public enum DuelKit {

    OWN_ITEMS("Own Items", Material.CHEST, "Use your own current inventory") {
        @Override public ItemStack[] getArmor()    { return null; }
        @Override public ItemStack[] getContents() { return null; }
    },

    NO_DEBUFF("NoDebuff", Material.DIAMOND_SWORD, "Full diamond, no debuff pots") {
        @Override
        public ItemStack[] getArmor() {
            ItemStack helmet  = enchant(new ItemStack(Material.DIAMOND_HELMET),  Enchantment.PROTECTION_ENVIRONMENTAL, 4);
            ItemStack chest   = enchant(new ItemStack(Material.DIAMOND_CHESTPLATE), Enchantment.PROTECTION_ENVIRONMENTAL, 4);
            ItemStack legs    = enchant(new ItemStack(Material.DIAMOND_LEGGINGS),  Enchantment.PROTECTION_ENVIRONMENTAL, 4);
            ItemStack boots   = enchant(new ItemStack(Material.DIAMOND_BOOTS),    Enchantment.PROTECTION_ENVIRONMENTAL, 4);
            applyUnbreaking(helmet, chest, legs, boots);
            return new ItemStack[]{ boots, legs, chest, helmet };
        }
        @Override
        public ItemStack[] getContents() {
            ItemStack sword = enchant(new ItemStack(Material.DIAMOND_SWORD), Enchantment.DAMAGE_ALL, 5);
            enchant(sword, Enchantment.DURABILITY, 3);

            // Health II splash x16
            ItemStack healthPot = makeSplashPotion(PotionType.INSTANT_HEAL, true, false);
            // Speed II splash x4
            ItemStack speedPot = makeSplashPotion(PotionType.SPEED, true, true);
            // Golden apples x4
            ItemStack gapple = new ItemStack(Material.GOLDEN_APPLE, 4);

            ItemStack[] inv = new ItemStack[36];
            inv[0] = sword;
            for (int i = 1; i <= 16; i++) inv[i] = healthPot.clone();
            for (int i = 17; i <= 20; i++) inv[i] = speedPot.clone();
            inv[21] = gapple;
            return inv;
        }
    },

    GAPPLE("Gapple", Material.GOLDEN_APPLE, "Sharp 2 iron sword, prot 2 iron, gapples") {
        @Override
        public ItemStack[] getArmor() {
            ItemStack helmet  = enchant(new ItemStack(Material.IRON_HELMET),     Enchantment.PROTECTION_ENVIRONMENTAL, 2);
            ItemStack chest   = enchant(new ItemStack(Material.IRON_CHESTPLATE), Enchantment.PROTECTION_ENVIRONMENTAL, 2);
            ItemStack legs    = enchant(new ItemStack(Material.IRON_LEGGINGS),   Enchantment.PROTECTION_ENVIRONMENTAL, 2);
            ItemStack boots   = enchant(new ItemStack(Material.IRON_BOOTS),      Enchantment.PROTECTION_ENVIRONMENTAL, 2);
            applyUnbreaking(helmet, chest, legs, boots);
            return new ItemStack[]{ boots, legs, chest, helmet };
        }
        @Override
        public ItemStack[] getContents() {
            ItemStack sword = enchant(new ItemStack(Material.IRON_SWORD), Enchantment.DAMAGE_ALL, 2);
            enchant(sword, Enchantment.DURABILITY, 3);

            ItemStack gapple  = new ItemStack(Material.GOLDEN_APPLE, 16);
            ItemStack gapple2 = new ItemStack(Material.GOLDEN_APPLE, 16); // stack cap

            ItemStack[] inv = new ItemStack[36];
            inv[0] = sword;
            inv[1] = gapple;
            inv[2] = gapple2;
            return inv;
        }
    },

    ARCHER("Archer", Material.BOW, "Bow, arrows, light armor") {
        @Override
        public ItemStack[] getArmor() {
            ItemStack helmet  = enchant(new ItemStack(Material.CHAINMAIL_HELMET),     Enchantment.PROTECTION_ENVIRONMENTAL, 2);
            ItemStack chest   = enchant(new ItemStack(Material.CHAINMAIL_CHESTPLATE), Enchantment.PROTECTION_ENVIRONMENTAL, 2);
            ItemStack legs    = enchant(new ItemStack(Material.CHAINMAIL_LEGGINGS),   Enchantment.PROTECTION_ENVIRONMENTAL, 2);
            ItemStack boots   = enchant(new ItemStack(Material.CHAINMAIL_BOOTS),      Enchantment.PROTECTION_PROJECTILE, 4);
            return new ItemStack[]{ boots, legs, chest, helmet };
        }
        @Override
        public ItemStack[] getContents() {
            ItemStack bow = enchant(new ItemStack(Material.BOW), Enchantment.ARROW_DAMAGE, 5);
            enchant(bow, Enchantment.ARROW_INFINITE, 1);
            ItemStack arrows  = new ItemStack(Material.ARROW, 1); // infinite bow needs 1 arrow
            ItemStack sword   = enchant(new ItemStack(Material.STONE_SWORD), Enchantment.DAMAGE_ALL, 2);
            ItemStack healthP = makeSplashPotion(PotionType.INSTANT_HEAL, true, false);

            ItemStack[] inv = new ItemStack[36];
            inv[0] = bow;
            inv[1] = sword;
            inv[2] = arrows;
            for (int i = 3; i <= 8; i++) inv[i] = healthP.clone();
            return inv;
        }
    };

    // ── Metadata ────────────────────────────────────────
    private final String displayName;
    private final Material icon;
    private final String description;

    DuelKit(String displayName, Material icon, String description) {
        this.displayName = displayName;
        this.icon = icon;
        this.description = description;
    }

    public String getDisplayName() { return displayName; }
    public Material getIcon()      { return icon; }
    public String getDescription() { return description; }

    // Subclasses override these
    public abstract ItemStack[] getArmor();
    public abstract ItemStack[] getContents();

    // ── Helpers ─────────────────────────────────────────
    protected static ItemStack enchant(ItemStack item, Enchantment enchantment, int level) {
        item.addUnsafeEnchantment(enchantment, level);
        return item;
    }

    protected static void applyUnbreaking(ItemStack... items) {
        for (ItemStack item : items) item.addUnsafeEnchantment(Enchantment.DURABILITY, 3);
    }

    @SuppressWarnings("deprecation")
    protected static ItemStack makeSplashPotion(PotionType type, boolean splash, boolean extended) {
        Potion potion = new Potion(type, 2, splash, extended);
        return potion.toItemStack(1);
    }

    public static DuelKit fromName(String name) {
        for (DuelKit k : values()) {
            if (k.name().equalsIgnoreCase(name) || k.displayName.equalsIgnoreCase(name)) return k;
        }
        return OWN_ITEMS;
    }
}
