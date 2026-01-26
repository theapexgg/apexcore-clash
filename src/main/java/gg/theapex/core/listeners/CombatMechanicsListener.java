package gg.theapex.core.listeners;

import com.sk89q.worldguard.bukkit.WGBukkit;
import com.sk89q.worldguard.protection.flags.DefaultFlag;
import gg.theapex.core.ApexCore;
import org.bukkit.Material;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.*;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.ProjectileLaunchEvent;
import org.bukkit.event.player.PlayerItemDamageEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.projectiles.ProjectileSource;

public class CombatMechanicsListener implements Listener {

    private final ApexCore plugin;

    // Durability: Sword hit = 6 dura loss (before unbreaking)
    private static final int BASE_DURA_LOSS = 6;

    public CombatMechanicsListener(ApexCore plugin) {
        this.plugin = plugin;
    }

    /**
     * 1. ARMOR DURABILITY (Competitive Math)
     */
    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onArmorDurability(PlayerItemDamageEvent e) {
        if (!isArmor(e.getItem().getType())) return;

        Player victim = e.getPlayer();
        EntityDamageEvent lastDamage = victim.getLastDamageCause();

        if (lastDamage == null || lastDamage.getCause() != EntityDamageEvent.DamageCause.ENTITY_ATTACK) {
            return;
        }

        if (lastDamage instanceof EntityDamageByEntityEvent) {
            Entity damager = ((EntityDamageByEntityEvent) lastDamage).getDamager();

            // Sword/Melee Logic
            if (damager instanceof Player) {
                ItemStack hand = ((Player) damager).getItemInHand();
                if (hand == null || hand.getType() == Material.AIR) {
                    e.setDamage(0); // Fists deal no durability damage
                    return;
                }
            }
            // Projectile Logic (Arrows/Rods)
            else if (damager instanceof Projectile) {
                e.setDamage(1); // Standard degradation for projectiles
                return;
            }
        }

        // P5U5 vs P4U3 Logic
        int ubLevel = e.getItem().getEnchantmentLevel(Enchantment.DURABILITY);
        int finalLoss = BASE_DURA_LOSS;

        if (ubLevel > 0) {
            // Unbreaking 3: 6 - 3 = 3 dmg
            // Unbreaking 5: 6 - 5 = 1 dmg (Tanks armor)
            finalLoss = BASE_DURA_LOSS - ubLevel;
        }

        if (finalLoss < 1) finalLoss = 1;

        e.setDamage(finalLoss);
    }

    /**
     * 2. HIT REGISTRATION & SPAWN SAFETY
     */
    @EventHandler(priority = EventPriority.LOWEST)
    public void onCombatDamage(EntityDamageByEntityEvent e) {
        if (!(e.getEntity() instanceof Player)) return;

        Player victim = (Player) e.getEntity();
        Player attacker = getAttacker(e.getDamager());

        // --- SPAWN SAFETY CHECKS ---
        // If either player is in a safezone, cancel EVERYTHING.
        // This stops: Bow boosting, Rod boosting, Border camping.
        if (isInSafeZone(victim)) {
            e.setCancelled(true);
            return;
        }
        if (attacker != null && isInSafeZone(attacker)) {
            e.setCancelled(true);
            return;
        }

        // --- ROD / PROJECTILE MECHANICS ---
        if (e.getDamager() instanceof FishHook || e.getDamager() instanceof Snowball || e.getDamager() instanceof Egg) {
            // 1. Deal 0 Heart Damage (Knockback only)
            e.setDamage(0);

            // 2. Prevent "Red Flash" invulnerability (Crucial for combos)
            // If we don't do this, a rod hit will block a sword hit for 0.5s
            // We set damage to 0, but we must ensures ticks don't spike.
            // Note: In 1.8, 0 damage events usually don't trigger noDamageTicks,
            // but explicitly handling it is safer for custom cores.
        }

        // --- HIT REGISTRATION FIX ---
        // Ensures 20 ticks (standard 1.8) consistency
        if (victim.getMaximumNoDamageTicks() != 20) {
            victim.setMaximumNoDamageTicks(20);
        }
    }

    /**
     * 3. ROD VELOCITY (Kohi/PotPvP Feel)
     */
    @EventHandler
    public void onRodLaunch(ProjectileLaunchEvent e) {
        if (e.getEntity() instanceof Fish) {
            Fish hook = (Fish) e.getEntity();
            // 1.175 is the "Sweet Spot" for fast but controllable rods
            hook.setVelocity(hook.getVelocity().multiply(1.175));
        }
    }

    // --- UTILS ---

    private Player getAttacker(Entity damager) {
        if (damager instanceof Player) return (Player) damager;
        if (damager instanceof Projectile) {
            ProjectileSource source = ((Projectile) damager).getShooter();
            if (source instanceof Player) return (Player) source;
        }
        return null;
    }

    private boolean isArmor(Material m) {
        String name = m.name();
        return name.endsWith("_HELMET") || name.endsWith("_CHESTPLATE")
                || name.endsWith("_LEGGINGS") || name.endsWith("_BOOTS");
    }

    private boolean isInSafeZone(Player p) {
        try {
            // Checks if the w at player location has PVP DENY flag
            return !WGBukkit.getRegionManager(p.getWorld())
                    .getApplicableRegions(p.getLocation())
                    .allows(DefaultFlag.PVP);
        } catch (NoClassDefFoundError | NullPointerException ignored) {
            // Fallback: If world has PVP false, it's a safe zone
            return !p.getWorld().getPVP();
        }
    }
}
