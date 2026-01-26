package gg.theapex.core.listeners;

import gg.theapex.core.ApexCore;
import gg.theapex.core.enums.ApexEnchant;
import org.bukkit.ChatColor;
import org.bukkit.Effect;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.scheduler.BukkitRunnable;

import java.text.DecimalFormat;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

public class CombatEnchantListener implements Listener {

    private final ApexCore plugin;
    private final DecimalFormat df = new DecimalFormat("0.#");

    // Cooldown Maps
    private final Map<UUID, Long> bleedCooldowns = new HashMap<>();
    private final Map<UUID, Long> plasmaCooldowns = new HashMap<>();
    private final Map<UUID, Long> lifestealCooldowns = new HashMap<>();

    public CombatEnchantListener(ApexCore plugin) {
        this.plugin = plugin;

        // Cleanup task (Every 60s)
        new BukkitRunnable() {
            @Override
            public void run() {
                long cutoff = System.currentTimeMillis() - 30000;
                bleedCooldowns.entrySet().removeIf(e -> e.getValue() < cutoff);
                plasmaCooldowns.entrySet().removeIf(e -> e.getValue() < cutoff);
                lifestealCooldowns.entrySet().removeIf(e -> e.getValue() < cutoff);
            }
        }.runTaskTimer(plugin, 1200L, 1200L);
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onCombat(EntityDamageByEntityEvent e) {
        if (!(e.getDamager() instanceof Player) || !(e.getEntity() instanceof Player)) return;
        if (e.getCause() == EntityDamageEvent.DamageCause.CUSTOM) return;

        Player attacker = (Player) e.getDamager();
        Player victim = (Player) e.getEntity();
        ItemStack weapon = attacker.getItemInHand();

        if (weapon == null || weapon.getType() == Material.AIR) return;

        double finalDamage = e.getDamage();

        // --- OFFENSIVE ENCHANTS ---
        int plasma = getEnchantLevel(weapon, ApexEnchant.PLASMA);
        int lifesteal = getEnchantLevel(weapon, ApexEnchant.LIFESTEAL);
        int guillotine = getEnchantLevel(weapon, ApexEnchant.GUILLOTINE);
        int bleed = getEnchantLevel(weapon, ApexEnchant.BLEED);
        int trapped = getEnchantLevel(weapon, ApexEnchant.TRAPPED);

        // TRAPPED (Handled by Manager, triggered here)
        if (trapped > 0) {
            plugin.getEnchantManager().activateTrap(attacker, victim, trapped);
        }

        // PLASMA (True Damage)
        if (plasma > 0) {
            if (!isOnCooldown(plasmaCooldowns, victim.getUniqueId(), 3000)) {
                // 17% + (Level * 8%)
                if (ThreadLocalRandom.current().nextDouble() < (0.17 + (plasma * 0.08))) {
                    double trueDmg = plasma * 0.5;
                    // Direct health modification for TRUE damage (bypasses armor)
                    double newHealth = Math.max(0, victim.getHealth() - trueDmg);
                    victim.setHealth(newHealth);

                    updateCooldown(plasmaCooldowns, victim.getUniqueId());

                    // FX: Purple Particles + Burn Sound
                    victim.getWorld().spigot().playEffect(victim.getLocation().add(0, 1.2, 0), Effect.WITCH_MAGIC, 0, 0, 0.3f, 0.3f, 0.3f, 0.1f, 15, 30);
                    victim.getWorld().playSound(victim.getLocation(), Sound.FIZZ, 0.7f, 0.5f); // Low pitch fizz

                    plugin.getCombatManager().pushActionBarPriority(
                            attacker,
                            ChatColor.LIGHT_PURPLE + "" + ChatColor.BOLD + "PLASMA STRIKE",
                            30
                    );
                }
            }
        }

        // BLEED (DoT)
        if (bleed > 0) {
            if (!isOnCooldown(bleedCooldowns, victim.getUniqueId(), 6000)) {
                int duration = 20 + (bleed * 10);
                victim.addPotionEffect(new PotionEffect(PotionEffectType.WITHER, duration, 1));
                updateCooldown(bleedCooldowns, victim.getUniqueId());

                // FX: Redstone blood effect
                victim.getWorld().spigot().playEffect(victim.getLocation().add(0, 1, 0), Effect.COLOURED_DUST, 0, 0, 0.5f, 0.5f, 0.5f, 0.1f, 10, 20);
                plugin.getCombatManager().pushActionBarPriority(
                        victim,
                        ChatColor.DARK_RED + "" + ChatColor.BOLD + "BLEEDING",
                        40
                );
            }
        }

        // GUILLOTINE (Execute)
        if (guillotine > 0) {
            double threshold = 4.0 + (guillotine * 1.5);
            if (victim.getHealth() <= threshold) {
                finalDamage += 3.0;

                // FX: Crunch sound + Crit particles
                attacker.playSound(attacker.getLocation(), Sound.ITEM_BREAK, 1f, 0.8f);
                attacker.getWorld().spigot().playEffect(victim.getLocation().add(0, 1, 0), Effect.CRIT, 0, 0, 0.3f, 0.3f, 0.3f, 0.1f, 20, 20);

                plugin.getCombatManager().pushActionBarPriority(
                        attacker,
                        ChatColor.RED + "" + ChatColor.BOLD + "CRITICAL HIT",
                        30
                );
            }
        }

        // --- DEFENSIVE CALCULATIONS ---
        double reductionPoints = 0.0;

        int insulation = getTotalArmorEnchant(victim, ApexEnchant.INSULATION);
        if (insulation > 0) reductionPoints += (insulation * 0.02);

        int armored = getTotalArmorEnchant(victim, ApexEnchant.ARMORED);
        if (armored > 0) reductionPoints += (armored * 0.015);

        if (isCriticalHit(attacker)) {
            int reinforced = getTotalArmorEnchant(victim, ApexEnchant.REINFORCED);
            if (reinforced > 0) reductionPoints += (reinforced * 0.025);
        }

        reductionPoints = Math.min(0.20, reductionPoints);
        finalDamage = finalDamage * (1.0 - reductionPoints);

        // --- REFLECTION (BALANCED: P4U5 Viable) ---
        int reflective = getTotalArmorEnchant(victim, ApexEnchant.REFLECTIVE);
        if (reflective > 0 && hasFullSet(victim, ApexEnchant.REFLECTIVE)) {
            // Chance unchanged: 10% + 5% per level (competitive without being oppressive)
            double chance = 0.10 + (reflective * 0.05);
            if (ThreadLocalRandom.current().nextDouble() < chance) {

                // FIXED: Flat 2 dura dmg/proc. Sustainable for 1.8 KitPvP (gapple/Pot meta).
                // ~10-15% effective KB/dura tax per exchange vs full shred.
                damageDurability(attacker, 2);

                // FX unchanged
                victim.getWorld().playSound(victim.getLocation(), Sound.ANVIL_LAND, 0.25f, 2.0f);
            }
        }


        // --- LIFESTEAL (Sustain) ---
        if (lifesteal > 0) {
            if (!isOnCooldown(lifestealCooldowns, attacker.getUniqueId(), 45000)) {
                if (ThreadLocalRandom.current().nextDouble() < (0.20 + (lifesteal * 0.05))) {
                    double heal = Math.min(2.0, finalDamage * (lifesteal * 0.08));
                    double newHealth = Math.min(attacker.getMaxHealth(), attacker.getHealth() + heal);
                    attacker.setHealth(newHealth);
                    updateCooldown(lifestealCooldowns, attacker.getUniqueId());

                    // FX: Hearts + High Pitch Orb
                    attacker.getWorld().spigot().playEffect(attacker.getLocation().add(0, 2, 0), Effect.HEART, 0, 0, 0.3f, 0.3f, 0.3f, 0.1f, 1, 10);
                    attacker.playSound(attacker.getLocation(), Sound.ORB_PICKUP, 0.5f, 1.8f);

                    plugin.getCombatManager().pushActionBarPriority(
                            attacker,
                            ChatColor.GREEN + "Healed " + ChatColor.BOLD + "+" + df.format(heal) + " HP",
                            20
                    );
                }
            }
        }

        e.setDamage(finalDamage);
    }

    // --- HELPERS ---

    private void damageDurability(Player target, int amount) {
        // Damage Armor
        for (ItemStack armor : target.getInventory().getArmorContents()) {
            if (armor != null && armor.getType() != Material.AIR) {
                // Check Unbreaking logic if you want, but for pure CE feel we often ignore it to make Reflective scary
                short newDura = (short) (armor.getDurability() + amount);
                if (newDura >= armor.getType().getMaxDurability()) {
                    armor.setAmount(0); // Break item
                    target.playSound(target.getLocation(), Sound.ITEM_BREAK, 1f, 1f);
                } else {
                    armor.setDurability(newDura);
                }
            }
        }
        target.getInventory().setArmorContents(target.getInventory().getArmorContents()); // Update inventory
    }

    private boolean isOnCooldown(Map<UUID, Long> map, UUID uuid, long cdMillis) {
        Long last = map.get(uuid);
        return last != null && (System.currentTimeMillis() - last) < cdMillis;
    }

    private void updateCooldown(Map<UUID, Long> map, UUID uuid) {
        map.put(uuid, System.currentTimeMillis());
    }

    private boolean isCriticalHit(Player attacker) {
        return attacker.getFallDistance() > 0.0F &&
                !attacker.isOnGround() &&
                !attacker.getLocation().getBlock().isLiquid() &&
                !attacker.hasPotionEffect(PotionEffectType.BLINDNESS);
    }

    private int getEnchantLevel(ItemStack item, ApexEnchant enchant) {
        if (item == null || !item.hasItemMeta() || !item.getItemMeta().hasLore()) return 0;
        String targetName = ChatColor.stripColor(enchant.getName());
        List<String> lore = item.getItemMeta().getLore();

        for (String line : lore) {
            String strippedLine = ChatColor.stripColor(line);
            if (strippedLine.toLowerCase().contains(targetName.toLowerCase())) {
                String[] parts = strippedLine.split(" ");
                if (parts.length > 0) {
                    String lastPart = parts[parts.length - 1];
                    if (lastPart.matches("[IVXLCDM]+")) {
                        return parseRoman(lastPart);
                    }
                }
            }
        }
        return 0;
    }

    private int getTotalArmorEnchant(Player p, ApexEnchant enchant) {
        int total = 0;
        for (ItemStack armor : p.getInventory().getArmorContents()) {
            if (armor != null) total += getEnchantLevel(armor, enchant);
        }
        return total;
    }

    private boolean hasFullSet(Player p, ApexEnchant enchant) {
        for (ItemStack armor : p.getInventory().getArmorContents()) {
            if (armor == null || getEnchantLevel(armor, enchant) == 0) return false;
        }
        return true;
    }

    private int parseRoman(String roman) {
        if (roman == null || roman.isEmpty()) return 0;
        int total = 0;
        int prev = 0;
        for (int i = roman.length() - 1; i >= 0; i--) {
            int curr = getValue(roman.charAt(i));
            if (curr < prev) total -= curr;
            else total += curr;
            prev = curr;
        }
        return total;
    }

    private int getValue(char r) {
        switch (r) {
            case 'I': return 1;
            case 'V': return 5;
            case 'X': return 10;
            case 'L': return 50;
            case 'C': return 100;
            case 'D': return 500;
            case 'M': return 1000;
            default: return 0;
        }
    }
}
