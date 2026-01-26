package gg.theapex.core.duels;

import org.bukkit.Material;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;

public enum DuelKit {

    NODEBUFF("NoDebuff", Material.DIAMOND_SWORD,
            "Standard 1v1 kit",
            "Diamond armor P2",
            "Sharpness 2 sword",
            "Speed 2, 32 gapples"),

    UHC("UHC", Material.GOLDEN_APPLE,
            "No natural regen",
            "Diamond armor P3 U3",
            "Sharp 3, 16 gapples, bow"),

    GAPPLE("Gapple", Material.GOLDEN_APPLE,
            "Unlimited gapples",
            "Diamond armor P4",
            "Sharp 4 sword");

    private final String displayName;
    private final Material icon;
    private final String[] description;

    DuelKit(String displayName, Material icon, String... description) {
        this.displayName = displayName;
        this.icon = icon;
        this.description = description;
    }

    public String getDisplayName() {
        return displayName;
    }

    public Material getIcon() {
        return icon;
    }

    public String[] getDescription() {
        return description;
    }

    // ✅ OPTIMIZED: Apply kit directly without cloning
    public void applyKit(Player player) {
        player.getInventory().clear();
        player.getInventory().setArmorContents(null);

        switch (this) {
            case NODEBUFF:
                applyNoDebuffKit(player);
                break;
            case UHC:
                applyUHCKit(player);
                break;
            case GAPPLE:
                applyGappleKit(player);
                break;
        }

        player.setHealth(20);
        player.setFoodLevel(20);
        player.setSaturation(20f);
        player.setFireTicks(0);
        player.updateInventory();
    }

    private void applyNoDebuffKit(Player p) {
        // Armor: Diamond P2 U3
        ItemStack helmet = new ItemStack(Material.DIAMOND_HELMET);
        helmet.addEnchantment(Enchantment.PROTECTION_ENVIRONMENTAL, 2);
        helmet.addEnchantment(Enchantment.DURABILITY, 3);

        ItemStack chest = new ItemStack(Material.DIAMOND_CHESTPLATE);
        chest.addEnchantment(Enchantment.PROTECTION_ENVIRONMENTAL, 2);
        chest.addEnchantment(Enchantment.DURABILITY, 3);

        ItemStack legs = new ItemStack(Material.DIAMOND_LEGGINGS);
        legs.addEnchantment(Enchantment.PROTECTION_ENVIRONMENTAL, 2);
        legs.addEnchantment(Enchantment.DURABILITY, 3);

        ItemStack boots = new ItemStack(Material.DIAMOND_BOOTS);
        boots.addEnchantment(Enchantment.PROTECTION_ENVIRONMENTAL, 2);
        boots.addEnchantment(Enchantment.DURABILITY, 3);

        p.getInventory().setHelmet(helmet);
        p.getInventory().setChestplate(chest);
        p.getInventory().setLeggings(legs);
        p.getInventory().setBoots(boots);

        // Weapons
        ItemStack sword = new ItemStack(Material.DIAMOND_SWORD);
        sword.addEnchantment(Enchantment.DAMAGE_ALL, 2);
        p.getInventory().setItem(0, sword);

        // Consumables
        p.getInventory().setItem(1, new ItemStack(Material.GOLDEN_APPLE, 32));
        p.getInventory().setItem(2, new ItemStack(Material.ENDER_PEARL, 16));

        // Effects
        p.addPotionEffect(new PotionEffect(PotionEffectType.SPEED, Integer.MAX_VALUE, 1));
    }

    private void applySumoKit(Player p) {
        // No armor - just knockback stick
        ItemStack stick = new ItemStack(Material.STICK);
        ItemMeta meta = stick.getItemMeta();
        meta.setDisplayName("§c§lSumo Stick");
        stick.setItemMeta(meta);
        p.getInventory().setItem(0, stick);

        // Resistance to prevent damage
        p.addPotionEffect(new PotionEffect(PotionEffectType.DAMAGE_RESISTANCE, Integer.MAX_VALUE, 255));
    }

    private void applyUHCKit(Player p) {
        // Armor: Diamond P3 U3
        ItemStack helmet = new ItemStack(Material.DIAMOND_HELMET);
        helmet.addEnchantment(Enchantment.PROTECTION_ENVIRONMENTAL, 3);
        helmet.addEnchantment(Enchantment.DURABILITY, 3);

        ItemStack chest = new ItemStack(Material.DIAMOND_CHESTPLATE);
        chest.addEnchantment(Enchantment.PROTECTION_ENVIRONMENTAL, 3);
        chest.addEnchantment(Enchantment.DURABILITY, 3);

        ItemStack legs = new ItemStack(Material.DIAMOND_LEGGINGS);
        legs.addEnchantment(Enchantment.PROTECTION_ENVIRONMENTAL, 3);
        legs.addEnchantment(Enchantment.DURABILITY, 3);

        ItemStack boots = new ItemStack(Material.DIAMOND_BOOTS);
        boots.addEnchantment(Enchantment.PROTECTION_ENVIRONMENTAL, 3);
        boots.addEnchantment(Enchantment.DURABILITY, 3);

        p.getInventory().setHelmet(helmet);
        p.getInventory().setChestplate(chest);
        p.getInventory().setLeggings(legs);
        p.getInventory().setBoots(boots);

        // Weapons
        ItemStack sword = new ItemStack(Material.DIAMOND_SWORD);
        sword.addEnchantment(Enchantment.DAMAGE_ALL, 3);
        p.getInventory().setItem(0, sword);

        ItemStack bow = new ItemStack(Material.BOW);
        bow.addEnchantment(Enchantment.ARROW_DAMAGE, 3);
        p.getInventory().setItem(1, bow);

        // Consumables
        p.getInventory().setItem(2, new ItemStack(Material.GOLDEN_APPLE, 16));
        p.getInventory().setItem(8, new ItemStack(Material.ARROW, 64));

        // Crafting table + materials
        p.getInventory().setItem(3, new ItemStack(Material.WORKBENCH));
        p.getInventory().setItem(4, new ItemStack(Material.WOOD, 64));
        p.getInventory().setItem(5, new ItemStack(Material.COBBLESTONE, 64));
    }

    private void applyGappleKit(Player p) {
        // Armor: Diamond P4 U3
        ItemStack helmet = new ItemStack(Material.DIAMOND_HELMET);
        helmet.addEnchantment(Enchantment.PROTECTION_ENVIRONMENTAL, 4);
        helmet.addEnchantment(Enchantment.DURABILITY, 3);

        ItemStack chest = new ItemStack(Material.DIAMOND_CHESTPLATE);
        chest.addEnchantment(Enchantment.PROTECTION_ENVIRONMENTAL, 4);
        chest.addEnchantment(Enchantment.DURABILITY, 3);

        ItemStack legs = new ItemStack(Material.DIAMOND_LEGGINGS);
        legs.addEnchantment(Enchantment.PROTECTION_ENVIRONMENTAL, 4);
        legs.addEnchantment(Enchantment.DURABILITY, 3);

        ItemStack boots = new ItemStack(Material.DIAMOND_BOOTS);
        boots.addEnchantment(Enchantment.PROTECTION_ENVIRONMENTAL, 4);
        boots.addEnchantment(Enchantment.DURABILITY, 3);

        p.getInventory().setHelmet(helmet);
        p.getInventory().setChestplate(chest);
        p.getInventory().setLeggings(legs);
        p.getInventory().setBoots(boots);

        // Weapons
        ItemStack sword = new ItemStack(Material.DIAMOND_SWORD);
        sword.addEnchantment(Enchantment.DAMAGE_ALL, 4);
        p.getInventory().setItem(0, sword);

        // Unlimited gapples (64 stacks in multiple slots)
        for (int i = 1; i <= 7; i++) {
            p.getInventory().setItem(i, new ItemStack(Material.GOLDEN_APPLE, 64));
        }
    }

    private void applyComboKit(Player p) {
        // Armor: Iron only
        p.getInventory().setHelmet(new ItemStack(Material.IRON_HELMET));
        p.getInventory().setChestplate(new ItemStack(Material.IRON_CHESTPLATE));
        p.getInventory().setLeggings(new ItemStack(Material.IRON_LEGGINGS));
        p.getInventory().setBoots(new ItemStack(Material.IRON_BOOTS));

        // Iron sword only
        p.getInventory().setItem(0, new ItemStack(Material.IRON_SWORD));
    }
}
