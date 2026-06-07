package gg.theapex.core.listeners;

import gg.theapex.core.ApexCore;
import gg.theapex.core.events.OITCEvent;
import gg.theapex.core.quests.QuestType;
import org.bukkit.Material;
import org.bukkit.entity.*;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.player.PlayerItemDamageEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.projectiles.ProjectileSource;

public class CombatMechanicsListener implements Listener {

    private final ApexCore plugin;

    /**
     * Durability model — KitPvP drain, tuned for multi-fight sessions:
     *
     *   Armor  : sword 1 / axe 2 per PvP melee hit (no Unbreaking skip).
     *            Axes shred armor faster than swords — trade-off for slower swing cadence.
     *   Weapons: 1 per connecting swing vs a player.
     *            Diamond sword (1561 dura) @ ~3 swings/s = ~520s of combat.
     *
     * Non-PvP (mobs, fall, fire, magic, explosions…) → always 0.
     * Unbreaking is ignored so drain is consistent regardless of enchant level.
     * Adjust ARMOR_LOSS_* constants if in-game feedback wants it faster or slower.
     */

    private static final int ARMOR_LOSS_SWORD_PER_HIT = 1;
    private static final int ARMOR_LOSS_AXE_PER_HIT   = 2;
    /** Bows / other projectiles — between sword and axe. */
    private static final int ARMOR_LOSS_PROJECTILE_PER_HIT = 1;
    private static final int WEAPON_LOSS_PER_HIT = 1;

    public CombatMechanicsListener(ApexCore plugin) {
        this.plugin = plugin;
    }

    // ─────────────────────────────────────────────────────────────────────────
    // 1. ARMOR DURABILITY — flat loss per PvP hit, 0 for everything else
    // ─────────────────────────────────────────────────────────────────────────

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onArmorDurability(PlayerItemDamageEvent e) {
        if (!isArmor(e.getItem().getType())) return;

        Player victim = e.getPlayer();
        EntityDamageEvent lastDamage = victim.getLastDamageCause();

        if (lastDamage == null) { e.setDamage(0); return; }

        EntityDamageEvent.DamageCause cause = lastDamage.getCause();
        if (cause != EntityDamageEvent.DamageCause.ENTITY_ATTACK
                && cause != EntityDamageEvent.DamageCause.PROJECTILE) {
            e.setDamage(0);
            return;
        }

        if (!(lastDamage instanceof EntityDamageByEntityEvent)) { e.setDamage(0); return; }

        Entity damager = ((EntityDamageByEntityEvent) lastDamage).getDamager();
        if (resolvePlayer(damager) == null) { e.setDamage(0); return; }

        // Empty-hand fist hits: no durability loss
        if (cause == EntityDamageEvent.DamageCause.ENTITY_ATTACK) {
            Player attacker = resolvePlayer(damager);
            if (attacker == null) { e.setDamage(0); return; }
            ItemStack hand = attacker.getItemInHand();
            if (hand == null || hand.getType() == Material.AIR) { e.setDamage(0); return; }
            e.setDamage(isAxe(hand.getType()) ? ARMOR_LOSS_AXE_PER_HIT : ARMOR_LOSS_SWORD_PER_HIT);
            return;
        }

        e.setDamage(ARMOR_LOSS_PROJECTILE_PER_HIT);
    }

    // ─────────────────────────────────────────────────────────────────────────
    // 2. WEAPON DURABILITY — 1 per connected swing vs a player, 0 vs mobs/env
    // ─────────────────────────────────────────────────────────────────────────

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onWeaponDurability(PlayerItemDamageEvent e) {
        if (!isWeapon(e.getItem().getType())) return;
        // PlayerItemDamageEvent fires on the attacker when they hit something.
        // Zero it out by default; we let it through only on the EntityDamage event below.
        e.setDamage(0);
    }

    // Fires on attacker when their weapon strikes a player — apply flat weapon loss.
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onWeaponHitPlayer(EntityDamageByEntityEvent e) {
        if (!(e.getEntity() instanceof Player)) return;
        Player attacker = resolvePlayer(e.getDamager());
        if (attacker == null) return;
        ItemStack weapon = attacker.getItemInHand();
        if (weapon == null || !isWeapon(weapon.getType())) return;

        int current = weapon.getDurability();
        int max = weapon.getType().getMaxDurability();
        int next = current + WEAPON_LOSS_PER_HIT;
        if (next >= max) {
            // Break the item
            attacker.getInventory().setItemInHand(new ItemStack(Material.AIR));
            attacker.playSound(attacker.getLocation(),
                    org.bukkit.Sound.ITEM_BREAK, 1f, 1f);
        } else {
            weapon.setDurability((short) next);
        }
        attacker.updateInventory();
    }

    // ─────────────────────────────────────────────────────────────────────────
    // 2. HIT REGISTRATION — Outpost Buffs + Quests + Projectile Mechanics
    //    Priority HIGH: runs after WorldGuard, before most other plugins.
    //    ignoreCancelled = true: no processing inside safezones.
    // ─────────────────────────────────────────────────────────────────────────

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onCombatDamage(EntityDamageByEntityEvent e) {
        if (!(e.getEntity() instanceof Player)) return;

        Player victim   = (Player) e.getEntity();
        Player attacker = resolvePlayer(e.getDamager());

        // ── Rod / throwable mechanics (zero damage, keep knockback) ──────────
        if (e.getDamager() instanceof FishHook
                || e.getDamager() instanceof Snowball
                || e.getDamager() instanceof Egg) {
            e.setDamage(0);
            return;
        }

        if (attacker != null && !attacker.equals(victim)) {
            if (plugin.getCompetitiveQuestManager() != null) {
                int dmgPoints = (int) (e.getFinalDamage() / 2);
                if (dmgPoints > 0) {
                    plugin.getCompetitiveQuestManager().addProgress(attacker, QuestType.DEAL_DAMAGE, dmgPoints);
                }
            }
        }

        // ── Outpost combat buffs ──────────────────────────────────────────────
        // Applied BEFORE getFinalDamage() is used for rewards/quests.
        if (attacker != null && !attacker.equals(victim)
                && !(plugin.getEventManager() != null
                && plugin.getEventManager().isEventRunning()
                && plugin.getEventManager().getCurrentEvent() instanceof OITCEvent
                && plugin.getEventManager().isPlayerInEvent(attacker)
                && plugin.getEventManager().isPlayerInEvent(victim))) {
            double damage = e.getDamage();

            double boost = plugin.getOutpostManager().getDamageBoost(attacker);
            if (boost > 0) damage *= (1.0 + (boost / 100.0));

            double reduction = plugin.getOutpostManager().getDamageReduction(victim);
            if (reduction > 0) damage *= (1.0 - (reduction / 100.0));

            e.setDamage(damage);
        }
    }

    // ─────────────────────────────────────────────────────────────────────────
    // UTILS
    // ─────────────────────────────────────────────────────────────────────────

    private Player resolvePlayer(Entity damager) {
        if (damager instanceof Player) return (Player) damager;
        if (damager instanceof Projectile) {
            ProjectileSource source = ((Projectile) damager).getShooter();
            if (source instanceof Player) return (Player) source;
        }
        return null;
    }

    private boolean isArmor(Material m) {
        if (m == null) return false;
        String n = m.name();
        return n.endsWith("_HELMET") || n.endsWith("_CHESTPLATE")
                || n.endsWith("_LEGGINGS") || n.endsWith("_BOOTS");
    }

    private boolean isWeapon(Material m) {
        if (m == null) return false;
        String n = m.name();
        return n.endsWith("_SWORD") || n.endsWith("_AXE");
    }

    private boolean isAxe(Material m) {
        return m != null && m.name().endsWith("_AXE");
    }
}