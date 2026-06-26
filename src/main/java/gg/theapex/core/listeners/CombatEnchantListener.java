package gg.theapex.core.listeners;

import de.tr7zw.changeme.nbtapi.NBTItem;
import gg.theapex.core.ApexCore;
import gg.theapex.core.enums.ApexEnchant;
import gg.theapex.core.events.OITCEvent;
import gg.theapex.core.managers.CombatManager;
import gg.theapex.core.sets.SetBonus;
import gg.theapex.core.utils.ChatUtil;
import gg.theapex.core.utils.TitleUtils;
import net.minecraft.server.v1_8_R3.EntityLightning;
import net.minecraft.server.v1_8_R3.PacketPlayOutSpawnEntityWeather;
import org.bukkit.*;
import org.bukkit.craftbukkit.v1_8_R3.CraftWorld;
import org.bukkit.craftbukkit.v1_8_R3.entity.CraftPlayer;
import org.bukkit.entity.Arrow;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.EntityShootBowEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.util.Vector;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ThreadLocalRandom;

public class CombatEnchantListener implements Listener {

    private final ApexCore plugin;

    // key = playerUUID + enchantKey, value = expiry timestamp
    private final Map<String, Long> cooldowns = new ConcurrentHashMap<>();

    // Combo tracker per attacker
    private final Map<UUID, ComboTracker> combos = new ConcurrentHashMap<>();

    private double pvpMeleeDamageMultiplier = 1.28D;
    private double strengthTwoDamageMultiplier = 1.18D;
    private double maxCombinedOffensePercent = 12.0D;
    private int weaponDamageCapPercent = 7;
    private double offenseSetInsulationEffectiveness = 0.5D;
    private double maxTotalCustomDrPercent = 15.0D;
    private int drSetMaxWeaponBonusPercent = 5;
    private double executeFlatHeartsPerLevel = 1.0D;
    private double executeHpThreshold = 0.20D;
    private double plasmaProcChanceBase = 0.04D;
    private double plasmaProcChancePerLevel = 0.015D;
    private double plasmaTrueDamageLevel1 = 0.5D;
    private double plasmaTrueDamageLevel2 = 0.75D;
    private double lifeLeechProcChanceBase = 0.05D;
    private double lifeLeechProcChancePerLevel = 0.015D;
    private double lifeLeechHealLevel1 = 0.4D;
    private double lifeLeechHealLevel2 = 0.75D;
    private long lifeLeechCooldownMs = 3000L;
    private double poisonProcChanceBase = 0.12D;
    private double poisonProcChancePerLevel = 0.025D;
    private int poisonDurationTicksPerLevel = 20;
    private long poisonCooldownMs = 5000L;
    private double witherProcChanceBase = 0.06D;
    private double witherProcChancePerLevel = 0.015D;
    private int witherDurationTicksPerLevel = 15;
    private long witherCooldownMs = 5000L;
    private double thunderProcChanceBase = 0.04D;
    private double thunderProcChancePerLevel = 0.015D;
    private int thunderBlindTicksPerLevel = 20;
    private long thunderCooldownMs = 8000L;
    private double repulseProcChanceBase = 0.08D;
    private double repulseProcChancePerLevel = 0.02D;
    private double repulseKnockbackBase = 1.0D;
    private double repulseKnockbackPerLevel = 0.15D;
    private double repulseKnockbackY = 0.35D;
    private long repulseCooldownMs = 8000L;
    private double insulationMaxPercent = 5.5D;
    private double insulationFullSetMultiplier = 1.10D;

    private int comboWindowMs = 2500;
    private int comboStartHits = 3;
    private double comboBonusPerLevel = 0.15;
    private double comboMaxBonusPerLevel = 0.75;
    // Snapshot bow used for each projectile so enchants remain accurate
    // even if shooter swaps hotbar item before arrow lands.
    private final Map<UUID, ItemStack> projectileBowSnapshot = new ConcurrentHashMap<>();
    private final Map<UUID, BerserkerTracker> berserkerStreaks = new ConcurrentHashMap<>();
    private final Set<UUID> combatDebugPlayers = ConcurrentHashMap.newKeySet();

    private static class ComboTracker {
        UUID target;
        int hits;
        long lastHit;
        ComboTracker(UUID target, long time) {
            this.target  = target;
            this.hits    = 1;
            this.lastHit = time;
        }
    }

    private static class BerserkerTracker {
        UUID target;
        int hits;
        /** Last outgoing hit or counter-hit from {@link #target} — victim hits back do not break the streak. */
        long lastEngaged;
        BerserkerTracker(UUID target, long time) {
            this.target      = target;
            this.hits        = 1;
            this.lastEngaged = time;
        }
    }

    public CombatEnchantListener(ApexCore plugin) {
        this.plugin = plugin;
        reloadCombatBalanceSettings();
        // Purge expired cooldowns every 60 s
        new BukkitRunnable() {
            @Override public void run() {
                long now = System.currentTimeMillis();
                cooldowns.entrySet().removeIf(e -> e.getValue() < now);
            }
        }.runTaskTimerAsynchronously(plugin, 1200L, 1200L);
    }

    // ─────────────────────────────────────────────────────────────────────────
    // MAIN COMBAT EVENT
    // ─────────────────────────────────────────────────────────────────────────

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onCombat(EntityDamageByEntityEvent e) {
        if (!(e.getEntity() instanceof Player)) return;

        // Prevent Plasma's recursive CUSTOM-cause damage from re-entering
        if (e.getCause() == EntityDamageEvent.DamageCause.CUSTOM) return;

        Player victim   = (Player) e.getEntity();
        Player attacker = null;
        boolean isBow   = false;

        if (e.getDamager() instanceof Player) {
            attacker = (Player) e.getDamager();
        } else if (e.getDamager() instanceof Arrow) {
            Arrow arrow = (Arrow) e.getDamager();
            if (arrow.getShooter() instanceof Player) {
                attacker = (Player) arrow.getShooter();
                isBow    = true;
            }
        }

        if (attacker == null || attacker.equals(victim)) return;
        preserveBerserkerStreakOnCounterHit(victim, attacker);
        if (onCooldown(victim, "plasmaprocessing")) return;
        if (plugin.getEventManager() != null
                && plugin.getEventManager().isEventRunning()
                && plugin.getEventManager().getCurrentEvent() instanceof OITCEvent
                && (plugin.getEventManager().isPlayerInEvent(attacker)
                || plugin.getEventManager().isPlayerInEvent(victim))) {
            return;
        }

        final boolean tournamentNeutralized = isTournamentNeutralized(attacker, victim);
        double finalDamage = e.getDamage();
        double vanillaBaseDamage = finalDamage;
        int weaponDamageBonus = 0;

        // ═══════════════════════════════════════════════════════════════════
        // MELEE ENCHANTS
        // ═══════════════════════════════════════════════════════════════════
        if (!isBow) {
            ItemStack weapon = attacker.getItemInHand();
            if (weapon == null || weapon.getType() == Material.AIR) return;

            weaponDamageBonus = getWeaponDamageBonus(weapon);
            if (!tournamentNeutralized && isDefenseLaneSet(attacker)) {
                weaponDamageBonus = Math.min(weaponDamageBonus, drSetMaxWeaponBonusPercent);
            }
            if (weaponDamageBonus > 0) {
                finalDamage *= (1.0 + weaponDamageBonus / 100.0D);
            }

            // ── LIFE LEECH ──────────────────────────────────────────────────
            int leech = getEnchantLevel(weapon, ApexEnchant.LIFE_LEECH);
            if (leech > 0 && !onCooldown(attacker, "leech")) {
                double chance = lifeLeechProcChanceBase + leech * lifeLeechProcChancePerLevel;
                if (roll(chance)) {
                    double halfHearts = leech == 1 ? lifeLeechHealLevel1 : lifeLeechHealLevel2;
                    healSafe(attacker, halfHearts);
                    attacker.playSound(attacker.getLocation(), Sound.ORB_PICKUP, 0.6f, 1.6f);
                    setCooldown(attacker, "leech", lifeLeechCooldownMs);
                    notifyEnchantProc(attacker, "&6Used Life Leech");
                }
            }

            // ── PLASMA ─────────────────────────────────────────────────────
            // Chance: 5.5%/7% | True dmg: 0.5/0.75 hearts | Victim CD: 6s
            int plasma = getEnchantLevel(weapon, ApexEnchant.PLASMA);
            if (plasma > 0 && !onCooldown(victim, "plasma")) {
                double chance = plasmaProcChanceBase + plasma * plasmaProcChancePerLevel;
                if (roll(chance)) {
                    double trueDmg = plasma == 1 ? plasmaTrueDamageLevel1 : plasmaTrueDamageLevel2;
                    setCooldown(victim, "plasmaprocessing", 100);
                    victim.damage(trueDmg, attacker);
                    victim.getWorld().spigot().playEffect(
                            victim.getLocation().add(0, 1.2, 0),
                            Effect.WITCH_MAGIC, 0, 0, 0.4f, 0.4f, 0.4f, 0.1f, 20, 30);
                    victim.getWorld().playSound(victim.getLocation(), Sound.FIZZ, 0.7f, 0.4f);
                    setCooldown(victim, "plasma", 6000);
                    notifyEnchantProc(attacker, "&6Used Plasma");
                }
            }

            // ── POISON ─────────────────────────────────────────────────────
            // Chance: 18%/21%/24% | Duration: T1=20t(1s), T2=40t(2s), T3=60t(3s)
            // Cooldown on VICTIM: 5000ms — prevents perma-poison
            int poison = getEnchantLevel(weapon, ApexEnchant.POISON);
            if (poison > 0 && !onCooldown(victim, "poison")) {
                double chance = poisonProcChanceBase + poison * poisonProcChancePerLevel;
                if (roll(chance)) {
                    int ticks = poison * poisonDurationTicksPerLevel;
                    victim.addPotionEffect(new PotionEffect(PotionEffectType.POISON, ticks, 1, true));
                    setCooldown(victim, "poison", poisonCooldownMs);
                    notifyEnchantProc(attacker, "&6Used Poison");
                }
            }

            // ── WITHER ─────────────────────────────────────────────────────
            // Chance: 10%/12%/14% | Duration: T1=15t, T2=30t, T3=45t
            // Cooldown on VICTIM: 5000ms
            int wither = getEnchantLevel(weapon, ApexEnchant.WITHER);
            if (wither > 0 && !onCooldown(victim, "wither")) {
                double chance = witherProcChanceBase + wither * witherProcChancePerLevel;
                if (roll(chance)) {
                    int ticks = wither * witherDurationTicksPerLevel;
                    victim.addPotionEffect(new PotionEffect(PotionEffectType.WITHER, ticks, 1, true));
                    setCooldown(victim, "wither", witherCooldownMs);
                    notifyEnchantProc(attacker, "&6Used Wither");
                }
            }

            // ── EXECUTE (passive — fires unconditionally below 20% HP) ─────
            // Flat bonus: +1.5/3.0 half-hearts
            int execute = getEnchantLevel(weapon, ApexEnchant.EXECUTE);
            if (execute > 0 && victim.getHealth() < victim.getMaxHealth() * executeHpThreshold) {
                finalDamage += executeFlatHeartsPerLevel * execute;
                attacker.getWorld().spigot().playEffect(
                        victim.getLocation().add(0, 1, 0),
                        Effect.CRIT, 0, 0, 0.3f, 0.3f, 0.3f, 0.1f, 12, 20);
            }

            // ── THUNDERSTRIKE ───────────────────────────────────────────────
            // Chance: 7%/9%/11% | Blind: 1s/2s/3s
            // Cooldown on VICTIM: 8000ms — lightning is dramatic, must be rare
            int thunder = getEnchantLevel(weapon, ApexEnchant.THUNDERSTRIKE);

            if (thunder > 0 && !onCooldown(victim, "thunder")) {
                double chance = thunderProcChanceBase + thunder * thunderProcChancePerLevel;
                if (roll(chance)) {
                    fakeLightning(victim.getLocation());
                    int blindTicks = thunder * thunderBlindTicksPerLevel;
                    victim.addPotionEffect(new PotionEffect(PotionEffectType.BLINDNESS, blindTicks, 0, true));
                    setCooldown(victim, "thunder", thunderCooldownMs);
                    notifyEnchantProc(attacker, "&6Used Thunderstrike");
                }
            }

            // ── COMBO ───────────────────────────────────────────────────────
            // Consecutive hits vs same target within combo.window-ms (config.yml).
            int comboLevel = getEnchantLevel(weapon, ApexEnchant.COMBO);
            if (comboLevel > 0) {
                UUID attackerUUID = attacker.getUniqueId();
                UUID victimUUID   = victim.getUniqueId();
                long now = System.currentTimeMillis();
                final double[] bonusOut = {0};
                final int[] hitsOut = {0};

                combos.compute(attackerUUID, (id, existing) -> {
                    ComboTracker tracker;
                    if (existing == null || !existing.target.equals(victimUUID)
                            || now - existing.lastHit > comboWindowMs) {
                        tracker = new ComboTracker(victimUUID, now);
                    } else {
                        existing.hits++;
                        existing.lastHit = now;
                        tracker = existing;
                    }
                    if (tracker.hits >= comboStartHits) {
                        double bonusPerHit = comboLevel * comboBonusPerLevel;
                        double maxBonus = comboLevel * comboMaxBonusPerLevel;
                        bonusOut[0] = Math.min(
                                (tracker.hits - (comboStartHits - 1)) * bonusPerHit,
                                maxBonus);
                        hitsOut[0] = tracker.hits;
                    }
                    return tracker;
                });

                if (bonusOut[0] > 0) {
                    finalDamage += bonusOut[0];
                    notifyEnchantProc(attacker, "&6Combo &8x" + hitsOut[0]
                            + " &e+" + String.format("%.1f", bonusOut[0]));
                }
            }
        }

        // ═══════════════════════════════════════════════════════════════════
        // BOW ENCHANTS
        // ═══════════════════════════════════════════════════════════════════
        if (isBow) {
            ItemStack bow = null;
            if (e.getDamager() instanceof Arrow) {
                Arrow arrow = (Arrow) e.getDamager();
                bow = projectileBowSnapshot.remove(arrow.getUniqueId());
            }
            if (bow == null || bow.getType() != Material.BOW) {
                bow = attacker.getItemInHand();
            }
            if (bow == null || bow.getType() != Material.BOW) return;

            // ── CRIPPLE ─────────────────────────────────────────────────────
            // Chance: 11%/14%/17% | Slow I: 1s/2s/3s
            // Cooldown on VICTIM: 4000ms
            int cripple = getEnchantLevel(bow, ApexEnchant.CRIPPLE);
            if (cripple > 0 && !onCooldown(victim, "cripple")) {
                double chance = 0.08 + cripple * 0.03;
                if (roll(chance)) {
                    int ticks = cripple * 20;
                    victim.addPotionEffect(new PotionEffect(PotionEffectType.SLOW, ticks, 0, true));
                    setCooldown(victim, "cripple", 4000);
                }
            }

            // ── WEB ─────────────────────────────────────────────────────────
            // Chance: 7.5%/10%/12.5% | Duration: 4s/5s/6s
            // Cooldown on VICTIM: 10000ms — cobweb trap is very strong in bow fights
            // Only places if BOTH feet AND head blocks are air (prevents griefing builds)
            int web = getEnchantLevel(bow, ApexEnchant.WEB);
            if (web > 0 && !onCooldown(victim, "web")) {
                double chance = 0.05 + web * 0.025;
                if (roll(chance)) {
                    org.bukkit.block.Block feet = victim.getLocation().getBlock();
                    org.bukkit.block.Block head = feet.getRelative(0, 1, 0);
                    if (feet.getType() == Material.AIR && head.getType() == Material.AIR) {
                        feet.setType(Material.WEB);
                        head.setType(Material.WEB);
                        int removeTick = (3 + web) * 20;
                        new BukkitRunnable() {
                            @Override public void run() {
                                if (feet.getType() == Material.WEB) feet.setType(Material.AIR);
                                if (head.getType() == Material.WEB) head.setType(Material.AIR);
                            }
                        }.runTaskLater(plugin, removeTick);

                        setCooldown(victim, "web", 10000);
                    }
                }
            }

            // ── EXPLOSIVE ───────────────────────────────────────────────────
            // Chance: 8%/10%/12% | Visual only explosion + launch Y: 0.7/0.8/0.9
            // Cooldown on VICTIM: 3000ms
            int explosive = getEnchantLevel(bow, ApexEnchant.EXPLOSIVE);
            if (explosive > 0 && !onCooldown(victim, "explosive")) {
                double chance = 0.06 + explosive * 0.02;
                if (roll(chance)) {
                    victim.getWorld().createExplosion(
                            victim.getLocation().getX(),
                            victim.getLocation().getY(),
                            victim.getLocation().getZ(),
                            0F, false, false);
                    victim.setVelocity(new Vector(0, 0.6 + explosive * 0.1, 0));
                    setCooldown(victim, "explosive", 3000);
                }
            }
        }

        // ── BERSERKER (full armor set on attacker) ──────────────────────────
        // After 5/4/4 consecutive hits on same victim (combo.window-ms), roll 4%/5%/6%
        // Attacker gains Strength II: 1s/2.5s/5s | Cooldown: 15000ms
        if (!onCooldown(attacker, "berserker") && hasFullSet(attacker, ApexEnchant.BERSERKER)) {
            int berserk = getArmorEnchantMax(attacker, ApexEnchant.BERSERKER);
            if (berserk > 0) {
                UUID attackerUuid = attacker.getUniqueId();
                UUID victimUuid = victim.getUniqueId();
                long now = System.currentTimeMillis();
                final boolean[] procOut = {false};

                berserkerStreaks.compute(attackerUuid, (id, existing) -> {
                    BerserkerTracker tracker;
                    if (existing == null || !existing.target.equals(victimUuid)
                            || now - existing.lastEngaged > comboWindowMs) {
                        tracker = new BerserkerTracker(victimUuid, now);
                    } else {
                        existing.hits++;
                        existing.lastEngaged = now;
                        tracker = existing;
                    }
                    if (tracker.hits >= getBerserkerHitThreshold(berserk)
                            && roll(getBerserkerProcChance(berserk))) {
                        procOut[0] = true;
                        return null;
                    }
                    return tracker;
                });

                if (procOut[0]) {
                    int ticks = berserk == 1 ? 20 : berserk == 2 ? 50 : 100;
                    attacker.addPotionEffect(new PotionEffect(PotionEffectType.INCREASE_DAMAGE, ticks, 1, true));
                    attacker.getWorld().playSound(attacker.getLocation(), Sound.ZOMBIE_PIG_ANGRY, 0.8f, 0.5f);
                    setCooldown(attacker, "berserker", 15000);
                    notifyEnchantProc(attacker, "&6Used Berserker");
                }
            }
        }

        // ═══════════════════════════════════════════════════════════════════
        // ARMOR / DEFENSIVE ENCHANTS — checked on VICTIM
        // ═══════════════════════════════════════════════════════════════════

        // ── INSULATION + DR set (capped combined custom DR) ─
        double insulationPct = 0.0D;
        double setDrPct = 0.0D;
        if (!tournamentNeutralized) {
            insulationPct = getInsulationDamageReductionPercent(victim);
            if (insulationPct > 0 && isOffenseSet(plugin.getSetBonusManager().getActiveSet(victim))) {
                insulationPct *= offenseSetInsulationEffectiveness;
            }

            SetBonus victimArmorSet = plugin.getSetBonusManager().getActiveSet(victim);
            if (victimArmorSet != null) {
                SetBonus.SetType vt = victimArmorSet.getType();
                if (vt == SetBonus.SetType.PVP_TAKEN_REDUCTION || vt == SetBonus.SetType.PVP_TUNING_MIRROR) {
                    boolean immortalOffenseMode = vt == SetBonus.SetType.PVP_TUNING_MIRROR
                            && victimArmorSet == SetBonus.IMMORTAL
                            && plugin.getItemManager().isImmortalSynergyWeapon(victim.getItemInHand());
                    if (!immortalOffenseMode) {
                        setDrPct = Math.min(
                                plugin.getSetBonusManager().getEffectiveMultiplier(victim),
                                plugin.getSetBonusManager().getDrCapMultiplier()) * 100.0D;
                    }
                }
            }
        }

        double totalCustomDrPct = Math.min(maxTotalCustomDrPercent, insulationPct + setDrPct);
        if (totalCustomDrPct > 0.0D) {
            finalDamage *= (1.0 - (totalCustomDrPct / 100.0D));
        }

        // ── BERSERKER (full set required) ───────────────────────────────────
        // Strength II on receiving a hit. Chance: 7%/9%/11%
        // Duration: 1s/2.5s/5s | Cooldown: 15000ms
        if (!onCooldown(victim, "berserker") && hasFullSet(victim, ApexEnchant.BERSERKER)) {
            int berserk = getArmorEnchantMax(victim, ApexEnchant.BERSERKER);
            double chance = 0.05 + berserk * 0.02;
            if (roll(chance)) {
                int ticks = berserk == 1 ? 20 : berserk == 2 ? 50 : 100;
                victim.addPotionEffect(new PotionEffect(PotionEffectType.INCREASE_DAMAGE, ticks, 1, true));
                victim.getWorld().playSound(victim.getLocation(), Sound.ZOMBIE_PIG_ANGRY, 0.8f, 0.5f);
                setCooldown(victim, "berserker", 15000);
            }
        }

        // ── REPULSE ─────────────────────────────────────────────────────────
        // Chance: 15%/18%/21% | Knockback: 1.5/1.8/2.1 multiplier
        // Cooldown on VICTIM: 5000ms
        int repulse = getArmorEnchantMax(victim, ApexEnchant.REPULSE);
        if (repulse > 0 && !onCooldown(victim, "repulse")) {
            double chance = repulseProcChanceBase + repulse * repulseProcChancePerLevel;
            if (roll(chance)) {
                Vector push = attacker.getLocation().subtract(victim.getLocation())
                        .toVector().normalize()
                        .multiply(repulseKnockbackBase + repulse * repulseKnockbackPerLevel)
                        .setY(repulseKnockbackY);
                attacker.setVelocity(push);
                victim.getWorld().playSound(victim.getLocation(), Sound.IRONGOLEM_THROW, 0.8f, 1f);
                setCooldown(victim, "repulse", repulseCooldownMs);
            }
        }

        // ═══════════════════════════════════════════════════════════════════
        // SET BONUS MULTIPLIER + UNCONDITIONAL DAMAGE WRITE
        // ═══════════════════════════════════════════════════════════════════
        if (!tournamentNeutralized) {
            SetBonus attackerSet = plugin.getSetBonusManager().getActiveSet(attacker);
            if (attackerSet != null) {
                SetBonus.SetType type = attackerSet.getType();
                double rawSetMultiplier = 0.0D;
                if (type == SetBonus.SetType.PVP_DAMAGE || type == SetBonus.SetType.PVP_DAMAGE_COINS) {
                    rawSetMultiplier = plugin.getSetBonusManager().getEffectiveMultiplier(attacker);
                } else if (type == SetBonus.SetType.PVP_TUNING_MIRROR) {
                    rawSetMultiplier = Math.min(
                            plugin.getSetBonusManager().getEffectiveMultiplier(attacker),
                            plugin.getSetBonusManager().getDrCapMultiplier());
                }
                if (rawSetMultiplier > 0.0D) {
                    double weaponBonusMultiplier = weaponDamageBonus / 100.0D;
                    double cappedSetMultiplier = getCappedSetDamageMultiplier(weaponBonusMultiplier, rawSetMultiplier);
                    if (cappedSetMultiplier > 0.0D) {
                        finalDamage *= (1.0D + cappedSetMultiplier);
                    }
                }
            }
        }

        // Prestige scaling: +1% damage per 100 profile levels (capped, default 3% at 300+).
        double prestigeDmgPct = plugin.getPlayerDataManager().getPrestigeDamageBonus(attacker);
        if (prestigeDmgPct > 0.0D) {
            finalDamage *= (1.0D + prestigeDmgPct / 100.0D);
        }

        if (!isBow && pvpMeleeDamageMultiplier > 1.0D) {
            finalDamage *= pvpMeleeDamageMultiplier;
        }

        // 1.8 Strength II can push burst damage too high. Normalize the vanilla/custom
        // Strength II+ contribution down to a configurable Apex multiplier.
        int strengthAmp = getStrengthAmplifier(attacker);
        if (!isBow && strengthAmp >= 1) {
            finalDamage = (finalDamage / 1.30D) * strengthTwoDamageMultiplier;
        }

        e.setDamage(finalDamage);
        maybeSendCombatDebug(attacker, victim, vanillaBaseDamage, finalDamage, weaponDamageBonus, isBow);
    }

    private int getStrengthAmplifier(Player player) {
        if (player == null) return -1;
        for (PotionEffect pe : player.getActivePotionEffects()) {
            if (pe.getType().equals(PotionEffectType.INCREASE_DAMAGE)) return pe.getAmplifier();
        }
        return -1;
    }

    public boolean toggleCombatDebug(UUID playerId) {
        if (combatDebugPlayers.contains(playerId)) {
            combatDebugPlayers.remove(playerId);
            return false;
        }
        combatDebugPlayers.add(playerId);
        return true;
    }

    private void maybeSendCombatDebug(Player attacker, Player victim, double vanillaBase,
                                      double finalPreArmor, int weaponBonus, boolean isBow) {
        boolean debugAttacker = combatDebugPlayers.contains(attacker.getUniqueId());
        boolean debugVictim = combatDebugPlayers.contains(victim.getUniqueId());
        if (!debugAttacker && !debugVictim) return;

        int strAmp = -1;
        for (PotionEffect pe : attacker.getActivePotionEffects()) {
            if (pe.getType().equals(PotionEffectType.INCREASE_DAMAGE)) {
                strAmp = pe.getAmplifier();
                break;
            }
        }
        String strLabel = strAmp < 0 ? "none" : strAmp == 0 ? "Str I" : "Str II+";
        double hearts = finalPreArmor / 2.0D;
        String line = ChatUtil.color("&6Combat &8» &7pre-armor &f" + String.format("%.2f", finalPreArmor)
                + " &7(~" + String.format("%.2f", hearts) + " hearts) &8| &7vanilla base &f"
                + String.format("%.2f", vanillaBase)
                + " &8| &7wpn% &f" + weaponBonus
                + " &8| &7" + strLabel
                + (isBow ? " &8(bow)" : " &8(x" + String.format("%.2f", pvpMeleeDamageMultiplier) + " melee)"));

        if (debugAttacker) attacker.sendMessage(line);
        if (debugVictim && !attacker.getUniqueId().equals(victim.getUniqueId())) {
            victim.sendMessage(line);
        }
    }

    private void fakeLightning(Location location) {
        World world = location.getWorld();
        if (world == null) return;

        EntityLightning lightning = new EntityLightning(
                ((CraftWorld) world).getHandle(),
                location.getX(),
                location.getY(),
                location.getZ(),
                true
        );

        PacketPlayOutSpawnEntityWeather packet = new PacketPlayOutSpawnEntityWeather(lightning);
        final double maxDistSq = 30.0 * 30.0;

        for (Player viewer : world.getPlayers()) {
            if (viewer.getLocation().distanceSquared(location) > maxDistSq) continue;
            ((CraftPlayer) viewer).getHandle().playerConnection.sendPacket(packet);
        }

        world.playSound(location, Sound.AMBIENCE_THUNDER, 1f, 1f);
    }

    private int getWeaponDamageBonus(ItemStack weapon) {
        try {
            NBTItem nbt = new NBTItem(weapon);
            if (nbt.hasKey("apex_pvp_damage_bonus")) {
                int bonus = nbt.getInteger("apex_pvp_damage_bonus");
                if (bonus > 0) return Math.min(weaponDamageCapPercent, bonus);
            }
        } catch (Throwable ignored) {}

        if (!weapon.hasItemMeta() || !weapon.getItemMeta().hasLore()) return 0;
        for (String line : weapon.getItemMeta().getLore()) {
            String stripped = ChatColor.stripColor(line);
            if (stripped == null || (!stripped.contains("PvP Damage") && !stripped.contains("Damage Increase"))) continue;
            try {
                String digits = stripped.replaceAll(".*?(\\d+)%.*", "$1");
                int bonus = Integer.parseInt(digits);
                return (bonus > 0) ? Math.min(weaponDamageCapPercent, bonus) : 0;
            } catch (Exception ignored) {
                return 0;
            }
        }
        return 0;
    }

    private double getCappedSetDamageMultiplier(double weaponBonusMultiplier, double rawSetMultiplier) {
        double weaponBonus = Math.max(0.0D, weaponBonusMultiplier);
        double setBonus = Math.max(0.0D, rawSetMultiplier);
        double maxCombined = 1.0D + (maxCombinedOffensePercent / 100.0D);
        double maxSetAllowed = (maxCombined / (1.0D + weaponBonus)) - 1.0D;
        return Math.max(0.0D, Math.min(setBonus, maxSetAllowed));
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onShoot(EntityShootBowEvent e) {
        if (!(e.getEntity() instanceof Player)) return;
        if (!(e.getProjectile() instanceof Arrow)) return;
        ItemStack bow = e.getBow();
        if (bow == null || bow.getType() != Material.BOW) return;

        projectileBowSnapshot.put(e.getProjectile().getUniqueId(), bow.clone());
    }

    // ─────────────────────────────────────────────────────────────────────────
    // PASSIVE UPDATER — called from EnchantTask (every 4 ticks / 0.2s)
    // ─────────────────────────────────────────────────────────────────────────

    public void updatePassives(Player p) {

        // ── AUTOSPEED ──────────────────────────────────────────────────────
        // T1 = Speed I (amp 0), T2 = Speed II (amp 1)
        int speed = getBootsEnchant(p, ApexEnchant.AUTOSPEED);
        if (speed > 0) {
            int amp = (speed >= 2) ? 1 : 0;
            applyPermanentEffect(p, PotionEffectType.SPEED, amp);
        } else {
            removePermanentEffect(p, PotionEffectType.SPEED);
        }

        // ── JUMPBOOST ──────────────────────────────────────────────────────
        // T1 = Jump I (amp 0), T2 = Jump II (amp 1), T3 = Jump III (amp 2)
        int jumpLevel = getBootsEnchant(p, ApexEnchant.JUMPBOOST);
        if (jumpLevel > 0) {
            int amp = jumpLevel - 1;
            applyPermanentEffect(p, PotionEffectType.JUMP, amp);
        } else {
            removePermanentEffect(p, PotionEffectType.JUMP);
        }

        // ── BLAZE ──────────────────────────────────────────────────────────
        int blaze = getArmorEnchantMax(p, ApexEnchant.BLAZE);
        if (blaze > 0) {
            applyPermanentEffect(p, PotionEffectType.FIRE_RESISTANCE, 0);
        } else {
            removePermanentEffect(p, PotionEffectType.FIRE_RESISTANCE);
        }

        // Regrowth enchant removed in Season 2.
    }

    // ─────────────────────────────────────────────────────────────────────────
    // EFFECT HELPERS
    // ─────────────────────────────────────────────────────────────────────────

    private boolean roll(double chance) {
        return ThreadLocalRandom.current().nextDouble() < chance;
    }

    private void applyPermanentEffect(Player p, PotionEffectType type, int amplifier) {
        PotionEffect current = null;
        for (PotionEffect pe : p.getActivePotionEffects()) {
            if (pe.getType().equals(type)) { current = pe; break; }
        }
        if (current != null) {
            if (current.getAmplifier() > amplifier) return;
            if (current.getAmplifier() == amplifier && current.getDuration() < Integer.MAX_VALUE - 1000) return;
            if (current.getAmplifier() == amplifier && current.getDuration() > 100_000) return;
        }
        p.addPotionEffect(new PotionEffect(type, Integer.MAX_VALUE, amplifier, false, false), true);
    }

    private void removePermanentEffect(Player p, PotionEffectType type) {
        for (PotionEffect pe : p.getActivePotionEffects()) {
            if (!pe.getType().equals(type)) continue;
            if (pe.getDuration() > 100_000) {
                p.removePotionEffect(type);
            }
            return;
        }
    }

    private void healSafe(Player p, double halfHearts) {
        p.setHealth(Math.min(p.getMaxHealth(), p.getHealth() + halfHearts));
    }

    // ─────────────────────────────────────────────────────────────────────────
    // COOLDOWN HELPERS
    // ─────────────────────────────────────────────────────────────────────────

    private boolean onCooldown(Player p, String key) {
        Long expiry = cooldowns.get(p.getUniqueId() + key);
        return expiry != null && expiry > System.currentTimeMillis();
    }

    private void setCooldown(Player p, String key, long ms) {
        cooldowns.put(p.getUniqueId() + key, System.currentTimeMillis() + ms);
    }

    // ─────────────────────────────────────────────────────────────────────────
    // ENCHANT LEVEL READERS
    // ─────────────────────────────────────────────────────────────────────────

    public int getEnchantLevel(ItemStack item, ApexEnchant enchant) {
        if (item == null || !item.hasItemMeta() || !item.getItemMeta().hasLore()) return 0;
        String target = enchant.getDisplayName().toLowerCase();
        for (String line : item.getItemMeta().getLore()) {
            String clean = ChatColor.stripColor(line).trim().toLowerCase();
            if (clean.startsWith(target)) {
                String suffix = clean.substring(target.length()).trim().toUpperCase();
                int parsed = 1;
                if (suffix.equals("II")) parsed = 2;
                else if (suffix.equals("III")) parsed = 3;
                else if (suffix.equals("IV")) parsed = 4;
                else if (suffix.equals("V")) parsed = 5;
                else if (!suffix.isEmpty() && !suffix.equals("I")) {
                    try { parsed = Integer.parseInt(suffix); } catch (NumberFormatException ignored) { parsed = 1; }
                }
                return Math.max(1, Math.min(parsed, enchant.getMaxLevel()));
            }
        }
        return 0;
    }

    public int getArmorEnchantMax(Player p, ApexEnchant enchant) {
        int max = 0;
        for (ItemStack piece : p.getInventory().getArmorContents()) {
            max = Math.max(max, getEnchantLevel(piece, enchant));
        }
        return max;
    }

    public boolean hasFullSet(Player p, ApexEnchant enchant) {
        ItemStack[] armor = p.getInventory().getArmorContents();
        if (armor == null || armor.length < 4) return false;
        for (ItemStack piece : armor) {
            if (piece == null || piece.getType() == Material.AIR) return false;
            if (getEnchantLevel(piece, enchant) == 0) return false;
        }
        return true;
    }

    public double getInsulationDamageReductionPercent(Player p) {
        if (p == null) return 0.0;
        ItemStack[] armor = p.getInventory().getArmorContents();
        if (armor == null) return 0.0;

        double total = 0.0;
        for (ItemStack piece : armor) {
            if (piece == null || piece.getType() == Material.AIR) continue;
            int level = getEnchantLevel(piece, ApexEnchant.INSULATION);
            if (level > 0) {
                total += ApexEnchant.INSULATION.getValue(level);
            }
        }
        if (total <= 0) return 0.0;

        if (hasFullSet(p, ApexEnchant.INSULATION)) {
            total *= insulationFullSetMultiplier;
        }
        return Math.min(total, insulationMaxPercent);
    }

    private static boolean isOffenseSet(SetBonus set) {
        if (set == null) return false;
        SetBonus.SetType type = set.getType();
        return type == SetBonus.SetType.PVP_DAMAGE || type == SetBonus.SetType.PVP_DAMAGE_COINS;
    }

    private boolean isTournamentNeutralized(Player attacker, Player victim) {
        if (plugin.getTournamentManager() == null) return false;
        return plugin.getTournamentManager().shouldNeutralizeCombat(attacker)
                || plugin.getTournamentManager().shouldNeutralizeCombat(victim);
    }

    private boolean isDefenseLaneSet(Player player) {
        SetBonus set = plugin.getSetBonusManager().getActiveSet(player);
        if (set == null) return false;
        if (set.getType() == SetBonus.SetType.PVP_TAKEN_REDUCTION) return true;
        return set == SetBonus.IMMORTAL
                && !plugin.getItemManager().isImmortalSynergyWeapon(player.getItemInHand());
    }

    private int getBootsEnchant(Player p, ApexEnchant enchant) {
        return getEnchantLevel(p.getInventory().getBoots(), enchant);
    }

    // ─────────────────────────────────────────────────────────────────────────
    // CLEANUP
    // ─────────────────────────────────────────────────────────────────────────

    @EventHandler
    public void onPlayerQuit(PlayerQuitEvent e) {
        UUID uuid = e.getPlayer().getUniqueId();
        combos.remove(uuid);
        combos.entrySet().removeIf(entry -> uuid.equals(entry.getValue().target));
        berserkerStreaks.remove(uuid);
        berserkerStreaks.entrySet().removeIf(entry -> uuid.equals(entry.getValue().target));
        cooldowns.keySet().removeIf(key -> key.startsWith(uuid.toString()));
    }

    /** Victim hitting back does not reset hit count — only refreshes the engagement window. */
    private void preserveBerserkerStreakOnCounterHit(Player defender, Player damager) {
        long now = System.currentTimeMillis();
        UUID damagerUuid = damager.getUniqueId();
        berserkerStreaks.compute(defender.getUniqueId(), (id, existing) -> {
            if (existing != null && existing.target.equals(damagerUuid)) {
                existing.lastEngaged = now;
                return existing;
            }
            return existing;
        });
    }

    private static int getBerserkerHitThreshold(int level) {
        return level <= 1 ? 5 : 4;
    }

    private static double getBerserkerProcChance(int level) {
        if (level <= 1) return 0.04;
        if (level == 2) return 0.05;
        return 0.06;
    }

    private void notifyEnchantProc(Player player, String rawAmpersandMessage) {
        if (player == null || rawAmpersandMessage == null) return;
        String message = ChatUtil.color(rawAmpersandMessage);
        CombatManager combat = plugin.getCombatManager();
        if (combat != null) {
            combat.pushActionBarPriority(player, message, 40);
        } else {
            TitleUtils.sendActionBar(player, message);
        }
    }

    public void reloadCombatBalanceSettings() {
        String root = "combat-balance.";
        pvpMeleeDamageMultiplier = plugin.getConfig().getDouble(root + "pvp-melee-damage-multiplier", 1.28D);
        strengthTwoDamageMultiplier = plugin.getConfig().getDouble(root + "strength-2-damage-multiplier", 1.18D);
        maxCombinedOffensePercent = plugin.getConfig().getDouble(root + "max-combined-offense-percent", 8.0D);
        weaponDamageCapPercent = plugin.getConfig().getInt(root + "weapon-damage-cap-percent", 5);
        offenseSetInsulationEffectiveness = plugin.getConfig().getDouble(root + "offense-set-insulation-effectiveness", 0.5D);
        maxTotalCustomDrPercent = plugin.getConfig().getDouble(root + "max-total-custom-dr-percent", 10.0D);
        drSetMaxWeaponBonusPercent = plugin.getConfig().getInt(root + "dr-set-max-weapon-bonus-percent", 3);
        executeFlatHeartsPerLevel = plugin.getConfig().getDouble(root + "execute.flat-hearts-per-level", 0.75D);
        executeHpThreshold = plugin.getConfig().getDouble(root + "execute.hp-threshold", 0.20D);
        plasmaProcChanceBase = plugin.getConfig().getDouble(root + "plasma.proc-chance-base", 0.04D);
        plasmaProcChancePerLevel = plugin.getConfig().getDouble(root + "plasma.proc-chance-per-level", 0.015D);
        plasmaTrueDamageLevel1 = plugin.getConfig().getDouble(root + "plasma.true-damage-hearts-level-1", 0.5D);
        plasmaTrueDamageLevel2 = plugin.getConfig().getDouble(root + "plasma.true-damage-hearts-level-2", 0.75D);
        lifeLeechProcChanceBase = plugin.getConfig().getDouble(root + "life-leech.proc-chance-base", 0.05D);
        lifeLeechProcChancePerLevel = plugin.getConfig().getDouble(root + "life-leech.proc-chance-per-level", 0.015D);
        lifeLeechHealLevel1 = plugin.getConfig().getDouble(root + "life-leech.heal-half-hearts-level-1", 0.4D);
        lifeLeechHealLevel2 = plugin.getConfig().getDouble(root + "life-leech.heal-half-hearts-level-2", 0.75D);
        lifeLeechCooldownMs = plugin.getConfig().getLong(root + "life-leech.cooldown-ms", 3000L);
        poisonProcChanceBase = plugin.getConfig().getDouble(root + "poison.proc-chance-base", 0.12D);
        poisonProcChancePerLevel = plugin.getConfig().getDouble(root + "poison.proc-chance-per-level", 0.025D);
        poisonDurationTicksPerLevel = plugin.getConfig().getInt(root + "poison.duration-ticks-per-level", 20);
        poisonCooldownMs = plugin.getConfig().getLong(root + "poison.cooldown-ms", 5000L);
        witherProcChanceBase = plugin.getConfig().getDouble(root + "wither.proc-chance-base", 0.06D);
        witherProcChancePerLevel = plugin.getConfig().getDouble(root + "wither.proc-chance-per-level", 0.015D);
        witherDurationTicksPerLevel = plugin.getConfig().getInt(root + "wither.duration-ticks-per-level", 15);
        witherCooldownMs = plugin.getConfig().getLong(root + "wither.cooldown-ms", 5000L);
        thunderProcChanceBase = plugin.getConfig().getDouble(root + "thunderstrike.proc-chance-base", 0.04D);
        thunderProcChancePerLevel = plugin.getConfig().getDouble(root + "thunderstrike.proc-chance-per-level", 0.015D);
        thunderBlindTicksPerLevel = plugin.getConfig().getInt(root + "thunderstrike.blind-ticks-per-level", 20);
        thunderCooldownMs = plugin.getConfig().getLong(root + "thunderstrike.cooldown-ms", 8000L);
        repulseProcChanceBase = plugin.getConfig().getDouble(root + "repulse.proc-chance-base", 0.08D);
        repulseProcChancePerLevel = plugin.getConfig().getDouble(root + "repulse.proc-chance-per-level", 0.02D);
        repulseKnockbackBase = plugin.getConfig().getDouble(root + "repulse.knockback-base", 1.0D);
        repulseKnockbackPerLevel = plugin.getConfig().getDouble(root + "repulse.knockback-per-level", 0.15D);
        repulseKnockbackY = plugin.getConfig().getDouble(root + "repulse.knockback-y", 0.35D);
        repulseCooldownMs = plugin.getConfig().getLong(root + "repulse.cooldown-ms", 8000L);
        insulationMaxPercent = plugin.getConfig().getDouble(root + "insulation.max-percent", 4.0D);
        insulationFullSetMultiplier = plugin.getConfig().getDouble(root + "insulation.full-set-multiplier", 1.10D);
        comboWindowMs = plugin.getConfig().getInt(root + "combo.window-ms", 2500);
        comboStartHits = plugin.getConfig().getInt(root + "combo.start-hits", 3);
        comboBonusPerLevel = plugin.getConfig().getDouble(root + "combo.bonus-per-level", 0.12D);
        comboMaxBonusPerLevel = plugin.getConfig().getDouble(root + "combo.max-bonus-per-level", 0.6D);
        comboStartHits = Math.max(1, comboStartHits);
        comboWindowMs = Math.max(500, comboWindowMs);
        weaponDamageCapPercent = Math.max(1, weaponDamageCapPercent);
        maxCombinedOffensePercent = Math.max(0.0D, maxCombinedOffensePercent);
        pvpMeleeDamageMultiplier = Math.max(1.0D, pvpMeleeDamageMultiplier);
    }

    /** @deprecated use {@link #reloadCombatBalanceSettings()} */
    public void reloadComboSettings() {
        reloadCombatBalanceSettings();
    }

    public void shutdown() {
        cooldowns.clear();
        combos.clear();
        berserkerStreaks.clear();
        projectileBowSnapshot.clear();
        combatDebugPlayers.clear();
    }
}
