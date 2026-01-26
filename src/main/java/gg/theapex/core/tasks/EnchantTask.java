package gg.theapex.core.tasks;

import gg.theapex.core.ApexCore;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.scheduler.BukkitRunnable;

import java.util.*;

public class EnchantTask extends BukkitRunnable {

    private final ApexCore plugin;
    // Cache map to store the last calculated stats and armor state for players
    private final Map<UUID, ArmorState> cache = new HashMap<>();

    public EnchantTask(ApexCore plugin) {
        this.plugin = plugin;
    }

    @Override
    public void run() {
        // Cleanup cache for offline players to prevent memory leaks
        if (!cache.isEmpty()) {
            cache.keySet().removeIf(uuid -> Bukkit.getPlayer(uuid) == null);
        }

        for (Player p : Bukkit.getOnlinePlayers()) {
            handlePassives(p);
        }
    }

    private void handlePassives(Player p) {
        ItemStack[] currentArmor = p.getInventory().getArmorContents();
        ArmorState state = cache.get(p.getUniqueId());

        // Check if we need to recalculate (Armor changed or no cache exists)
        if (state == null || shouldRecalculate(state.armorCache, currentArmor)) {
            state = calculateStats(p, currentArmor);
            cache.put(p.getUniqueId(), state);
        }

        // Apply health modification (Full Set Check)
        double newMaxHealth = 20.0;
        if (state.overloadCount == 4) {
            newMaxHealth += (state.minOverloadLevel * 2.0);
        }

        // Only set max health if it actually changed to avoid attribute recalculations
        if (Math.abs(p.getMaxHealth() - newMaxHealth) > 0.1) {
            p.setMaxHealth(newMaxHealth);
        }

        // Apply Potion Effects efficiently
        updateEffect(p, PotionEffectType.SPEED, state.speedLevel);
        updateEffect(p, PotionEffectType.JUMP, state.jumpLevel);

        if (state.saturation) {
            // Apply saturation every tick to lock food bar
            p.setSaturation(20f);
            if (p.getFoodLevel() < 20) p.setFoodLevel(20);
        }
    }

    /**
     * Calculates stats by parsing lore. This is the "Heavy" operation
     * that we only run when absolutely necessary.
     */
    private ArmorState calculateStats(Player p, ItemStack[] armor) {
        int speed = 0;
        int jump = 0;
        boolean sat = false;
        int overloadCnt = 0;
        int minOverload = 3;

        for (ItemStack item : armor) {
            if (item == null || item.getType() == Material.AIR) continue;
            if (!item.hasItemMeta()) continue;

            ItemMeta meta = item.getItemMeta();
            if (!meta.hasLore()) continue;

            List<String> lore = meta.getLore();
            boolean hasOverloadPiece = false;

            for (String line : lore) {
                // Optimization: Fail fast on short lines
                if (line.length() < 5) continue;

                // Optimization: Check raw strings. "contains" is very fast.
                // We assume the standard format &7Enchant Name II
                if (line.contains("Flash")) {
                    speed = Math.max(speed, getRawLevel(line));
                } else if (line.contains("Bunny")) {
                    jump = Math.max(jump, getRawLevel(line));
                } else if (line.contains("Well-Fed")) {
                    sat = true;
                } else if (line.contains("Overload")) {
                    int lvl = getRawLevel(line);
                    minOverload = Math.min(minOverload, lvl);
                    hasOverloadPiece = true;
                }
            }

            if (hasOverloadPiece) overloadCnt++;
        }

        return new ArmorState(deepClone(armor), speed, jump, sat, overloadCnt, minOverload);
    }

    /**
     * Determines if armor has changed meaningfully (ignoring durability).
     * Ignoring durability is critical for PvP performance, otherwise taking damage
     * would force a lore re-parse every hit.
     */
    private boolean shouldRecalculate(ItemStack[] cached, ItemStack[] current) {
        if (cached.length != current.length) return true;

        for (int i = 0; i < cached.length; i++) {
            ItemStack c = cached[i]; // Cached
            ItemStack n = current[i]; // New/Current

            if (c == null && n == null) continue;
            if (c == null || n == null) return true; // One is null, one isn't

            if (c.getType() != n.getType()) return true;

            // If it has meta, we assume it might have changed.
            // Comparing meta fully is heavy, but checking hasItemMeta is cheap.
            boolean cMeta = c.hasItemMeta();
            boolean nMeta = n.hasItemMeta();

            if (cMeta != nMeta) return true;

            // If both have meta, checking .equals() on meta is still safer/faster
            // than re-parsing the lore strings manually.
            if (cMeta && !c.getItemMeta().equals(n.getItemMeta())) return true;
        }
        return false;
    }

    private int getRawLevel(String line) {
        // Fast suffix check
        if (line.endsWith("III")) return 3;
        if (line.endsWith("II")) return 2;
        return 1;
    }

    private void updateEffect(Player p, PotionEffectType type, int level) {
        if (level > 0) {
            int amplifier = level - 1;
            boolean active = false;

            for (PotionEffect pe : p.getActivePotionEffects()) {
                if (pe.getType().equals(type)) {
                    // If we already have the effect at the right level and long duration, do nothing
                    if (pe.getAmplifier() == amplifier && pe.getDuration() > 10000) {
                        active = true;
                    }
                    // If we have a HIGHER level from a potion (not infinite), don't overwrite it
                    else if (pe.getAmplifier() > amplifier && pe.getDuration() < 100000) {
                        active = true;
                    }
                    break;
                }
            }

            if (!active) {
                // Remove lower levels or expired infinite effects before adding
                p.removePotionEffect(type);
                p.addPotionEffect(new PotionEffect(type, Integer.MAX_VALUE, amplifier, false, false));
            }
        } else {
            // Remove infinite effects if we no longer have the armor
            for (PotionEffect pe : p.getActivePotionEffects()) {
                if (pe.getType().equals(type) && pe.getDuration() > 100000) {
                    p.removePotionEffect(type);
                    break;
                }
            }
        }
    }

    private ItemStack[] deepClone(ItemStack[] input) {
        ItemStack[] clone = new ItemStack[input.length];
        for (int i = 0; i < input.length; i++) {
            if (input[i] != null) clone[i] = input[i].clone();
        }
        return clone;
    }

    // Simple data class to hold the cached state
    private static class ArmorState {
        final ItemStack[] armorCache;
        final int speedLevel;
        final int jumpLevel;
        final boolean saturation;
        final int overloadCount;
        final int minOverloadLevel;

        ArmorState(ItemStack[] armorCache, int speedLevel, int jumpLevel, boolean saturation, int overloadCount, int minOverloadLevel) {
            this.armorCache = armorCache;
            this.speedLevel = speedLevel;
            this.jumpLevel = jumpLevel;
            this.saturation = saturation;
            this.overloadCount = overloadCount;
            this.minOverloadLevel = minOverloadLevel;
        }
    }
}
