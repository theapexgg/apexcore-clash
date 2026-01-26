package gg.theapex.core.duels;

import org.bukkit.GameMode;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.potion.PotionEffect;

import java.util.Collection;

public class DuelState {
    private final ItemStack[] contents;
    private final ItemStack[] armor;
    private final double health;
    private final int food;
    private final int level;
    private final float exp;
    private final GameMode gameMode;
    private final Collection<PotionEffect> effects;

    public DuelState(Player player) {
        contents = player.getInventory().getContents().clone();
        armor = player.getInventory().getArmorContents().clone();
        health = player.getHealth();
        food = player.getFoodLevel();
        level = player.getLevel();
        exp = player.getExp();
        gameMode = player.getGameMode();
        effects = player.getActivePotionEffects();
    }

    public void restore(Player player) {
        player.getInventory().clear();
        player.getInventory().setArmorContents(null);
        player.getInventory().setContents(contents);
        player.getInventory().setArmorContents(armor);
        player.setHealth(health);
        player.setFoodLevel(food);
        player.setLevel(level);
        player.setExp(exp);
        player.setGameMode(gameMode);
        for (PotionEffect effect : player.getActivePotionEffects()) {
            player.removePotionEffect(effect.getType());
        }
        for (PotionEffect effect : effects) {
            player.addPotionEffect(effect);
        }
        player.updateInventory();
    }
}
