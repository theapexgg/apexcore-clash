package gg.theapex.core.events;

import gg.theapex.core.ApexCore;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;

import java.util.UUID;

public class FFAEvent extends ArenaEvent {

    public FFAEvent(ApexCore plugin) {
        super(plugin, "FFA");
    }

    @Override
    public Location getSpawnLocation() {
        return parseLoc("locations.ffa.spawn");
    }

    @Override
    public void onStartGame() {
        for (UUID uuid : players) {
            Player p = Bukkit.getPlayer(uuid);
            if (p != null) {
                giveKit(p);
                p.sendMessage("§c§l⚔ FFA! §7Last player standing wins!");
            }
        }
    }

    // ✅ FIX: Complete FFA kit
    private void giveKit(Player p) {
        p.getInventory().clear();

        // Armor (Protection 2, Unbreaking 3)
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

        ItemStack rod = new ItemStack(Material.FISHING_ROD);
        rod.addEnchantment(Enchantment.DURABILITY, 3);
        p.getInventory().setItem(1, rod);

        // Food
        p.getInventory().setItem(2, new ItemStack(Material.GOLDEN_APPLE, 8));

        // Effects
        p.addPotionEffect(new PotionEffect(PotionEffectType.SPEED, Integer.MAX_VALUE, 1, false, false));

        p.setHealth(20);
        p.setFoodLevel(20);
        p.setSaturation(20f);
    }

    @Override
    public void onGameTick() {
        // ArenaEvent handles elimination on death automatically
    }

    @Override
    public void onEliminate(Player player) {
        // Clear effects
        player.removePotionEffect(PotionEffectType.SPEED);
    }
}
