package gg.theapex.core.listeners;

import de.tr7zw.changeme.nbtapi.NBTItem;
import gg.theapex.core.ApexCore;
import gg.theapex.core.enums.ApexEnchant;
import gg.theapex.core.events.OITCEvent;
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
    /** Cap combined weapon + set PvP damage bonus at +18%. */
    private static final double MAX_COMBINED_PVP_DAMAGE_BONUS = 0.18;

    // key = playerUUID + enchantKey, value = expiry timestamp
    private final Map<String, Long> cooldowns = new ConcurrentHashMap<>();

    // Combo tracker per attacker
    private final Map<UUID, ComboTracker> combos = new ConcurrentHashMap<>();
    // Berserker streak per attacker (consecutive hits on same victim)
    private final Map<UUID, BerserkerTracker> berserkerStreaks = new ConcurrentHashMap<>();

    private int comboWindowMs = 2500;
    private int comboStartHits = 3;
    private double comboBonusPerLevel = 0.25;
    private double comboMaxBonusPerLevel = 1.5;
    // Snapshot bow used for each projectile so enchants remain accurate
    // even if shooter swaps hotbar item before arrow lands.
    private final Map<UUID, ItemStack> projectileBowSnapshot = new ConcurrentHashMap<>();

    // Passive enchant effects we apply (Speed/Jump/Fire Resistance). We deliberately use a
    // SHORT, finite duration that EnchantTask tops back up every 4 ticks instead of an
    // Integer.MAX_VALUE "infinite" potion. Movement anticheats (e.g. Karhu Speed(A)) misread
    // near-infinite potion durations and false-flag legit Speed — a finite, regularly refreshed
    // effect looks like a normal potion to the anticheat. Tracked per player so we only ever
    // strip an effect WE granted, never a real potion the player drank.
    private static final int MANAGED_EFFECT_TICKS = 100; // 5s, refreshed every 0.2s by EnchantTask
    /** Slack so refresh timing does not spam potion packets every EnchantTask tick. */
    private static final int MANAGED_EFFECT_REFRESH_SLACK_TICKS = 40;
    /** Pre–Season 2 passives used near-infinite duration; still saved on player files after relog. */
    private static final int LEGACY_INFINITE_THRESHOLD_TICKS = 100_000;
    private final Map<UUID, Set<PotionEffectType>> managedEffects = new ConcurrentHashMap<>();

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
        reloadComboSettings();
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

        // Berserker: counter-hits from your streak target keep the engagement window alive (no hit-count change).
        preserveBerserkerStreakOnCounterHit(victim, attacker);

        if (onCooldown(victim, "plasmaprocessing")) return;
        if (plugin.getEventManager() != null
                && plugin.getEventManager().isEventRunning()
                && plugin.getEventManager().getCurrentEvent() instanceof OITCEvent
                && (plugin.getEventManager().isPlayerInEvent(attacker)
                || plugin.getEventManager().isPlayerInEvent(victim))) {
            return;
        }

        double finalDamage = e.getDamage();
        int weaponDamageBonus = 0;

        // ═══════════════════════════════════════════════════════════════════
        // MELEE ENCHANTS
        // ═══════════════════════════════════════════════════════════════════
        if (!isBow) {
            ItemStack weapon = attacker.getItemInHand();
            if (weapon == null || weapon.getType() == Material.AIR) return;

            weaponDamageBonus = getWeaponDamageBonus(weapon);
            if (weaponDamageBonus > 0) {
                finalDamage *= (1.0 + weaponDamageBonus / 100.0D);
            }

            // ── LIFE LEECH ──────────────────────────────────────────────────
            // Chance: 8%/10% | Heals: 0.25/0.5 hearts | Cooldown: 2.5s
            int leech = getEnchantLevel(weapon, ApexEnchant.LIFE_LEECH);
            if (leech > 0 && !onCooldown(attacker, "leech")) {
                double chance = 0.06 + leech * 0.02;
                if (roll(chance)) {
                    double halfHearts = leech == 1 ? 0.5 : 1.0;
                    healSafe(attacker, halfHearts);
                    attacker.playSound(attacker.getLocation(), Sound.ORB_PICKUP, 0.6f, 1.6f);
                    setCooldown(attacker, "leech", 2500);
                }
            }

            // ── PLASMA ─────────────────────────────────────────────────────
            // Chance: 5.5%/7% | True dmg: 0.5/0.75 hearts | Victim CD: 6s
            int plasma = getEnchantLevel(weapon, ApexEnchant.PLASMA);
            if (plasma > 0 && !onCooldown(victim, "plasma")) {
                double chance = 0.04 + plasma * 0.015;
                if (roll(chance)) {
                    double trueDmg = plasma == 1 ? 1.0 : 1.5;
                    setCooldown(victim, "plasmaprocessing", 100);
                    victim.damage(trueDmg, attacker);
                    victim.getWorld().spigot().playEffect(
                            victim.getLocation().add(0, 1.2, 0),
                            Effect.WITCH_MAGIC, 0, 0, 0.4f, 0.4f, 0.4f, 0.1f, 20, 30);
                    victim.getWorld().playSound(victim.getLocation(), Sound.FIZZ, 0.7f, 0.4f);
                    setCooldown(victim, "plasma", 6000);
                }
            }

            // ── POISON ─────────────────────────────────────────────────────
            // Chance: 18%/21%/24% | Duration: T1=20t(1s), T2=40t(2s), T3=60t(3s)
            // Cooldown on VICTIM: 5000ms — prevents perma-poison
            int poison = getEnchantLevel(weapon, ApexEnchant.POISON);
            if (poison > 0 && !onCooldown(victim, "poison")) {
                double chance = 0.15 + poison * 0.03;
                if (roll(chance)) {
                    int ticks = poison * 20; // 20/40/60 ticks = 1s/2s/3s
                    victim.addPotionEffect(new PotionEffect(PotionEffectType.POISON, ticks, 1, true));
                    setCooldown(victim, "poison", 5000);
                }
            }

            // ── WITHER ─────────────────────────────────────────────────────
            // Chance: 10%/12%/14% | Duration: T1=15t, T2=30t, T3=45t
            // Cooldown on VICTIM: 5000ms
            int wither = getEnchantLevel(weapon, ApexEnchant.WITHER);
            if (wither > 0 && !onCooldown(victim, "wither")) {
                double chance = 0.08 + wither * 0.02;
                if (roll(chance)) {
                    int ticks = wither * 15; // 15/30/45 ticks
                    victim.addPotionEffect(new PotionEffect(PotionEffectType.WITHER, ticks, 1, true));
                    setCooldown(victim, "wither", 5000);
                }
            }

            // ── EXECUTE (passive — fires unconditionally below 20% HP) ─────
            // Flat bonus: +1.5/3.0 half-hearts
            int execute = getEnchantLevel(weapon, ApexEnchant.EXECUTE);
            if (execute > 0 && victim.getHealth() < victim.getMaxHealth() * 0.20) {
                finalDamage += 1.5 * execute;
                attacker.getWorld().spigot().playEffect(
                        victim.getLocation().add(0, 1, 0),
                        Effect.CRIT, 0, 0, 0.3f, 0.3f, 0.3f, 0.1f, 12, 20);
            }

            // ── THUNDERSTRIKE ───────────────────────────────────────────────
            // Chance: 7%/9%/11% | Blind: 1s/2s/3s
            // Cooldown on VICTIM: 8000ms — lightning is dramatic, must be rare
            int thunder = getEnchantLevel(weapon, ApexEnchant.THUNDERSTRIKE);

            if (thunder > 0 && !onCooldown(victim, "thunder")) {
                double chance = 0.05 + thunder * 0.02;

                if (roll(chance)) {
                    fakeLightning(victim.getLocation());

                    int blindTicks = thunder * 20;
                    victim.addPotionEffect(new PotionEffect(PotionEffectType.BLINDNESS, blindTicks, 0, true));

                    setCooldown(victim, "thunder", 8000);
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
                    TitleUtils.sendActionBar(attacker, ChatUtil.color(
                            "&6&lCOMBO &8x" + hitsOut[0] + " &e+" + String.format("%.1f", bonusOut[0])));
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
                }
            }
        }

        // ═══════════════════════════════════════════════════════════════════
        // ARMOR / DEFENSIVE ENCHANTS — checked on VICTIM
        // ═══════════════════════════════════════════════════════════════════

        // ── INSULATION (per armor piece; full-set bonus when all 4 pieces have it) ─
        double insulationPct = getInsulationDamageReductionPercent(victim);
        if (insulationPct > 0) {
            finalDamage *= (1.0 - (insulationPct / 100.0));
        }

        // ── SET: incoming damage reduction (Aether / Oblivion / Immortal DR half) ─
        SetBonus victimArmorSet = plugin.getSetBonusManager().getActiveSet(victim);
        if (victimArmorSet != null) {
            SetBonus.SetType vt = victimArmorSet.getType();
            if (vt == SetBonus.SetType.PVP_TAKEN_REDUCTION || vt == SetBonus.SetType.PVP_TUNING_MIRROR) {
                boolean immortalOffenseMode = vt == SetBonus.SetType.PVP_TUNING_MIRROR
                        && victimArmorSet == SetBonus.IMMORTAL
                        && plugin.getItemManager().isImmortalSynergyWeapon(victim.getItemInHand());
                if (!immortalOffenseMode) {
                    double m = Math.min(plugin.getSetBonusManager().getEffectiveMultiplier(victim), 0.45);
                    finalDamage *= (1.0 - m);
                }
            }
        }

        // ── REPULSE ─────────────────────────────────────────────────────────
        // Chance: 15%/18%/21% | Knockback: 1.5/1.8/2.1 multiplier
        // Cooldown on VICTIM: 5000ms
        int repulse = getArmorEnchantMax(victim, ApexEnchant.REPULSE);
        if (repulse > 0 && !onCooldown(victim, "repulse")) {
            double chance = 0.12 + repulse * 0.03;
            if (roll(chance)) {
                Vector push = attacker.getLocation().subtract(victim.getLocation())
                        .toVector().normalize()
                        .multiply(1.2 + repulse * 0.3)
                        .setY(0.4);
                attacker.setVelocity(push);
                victim.getWorld().playSound(victim.getLocation(), Sound.IRONGOLEM_THROW, 0.8f, 1f);
                setCooldown(victim, "repulse", 5000);
            }
        }

        // ═══════════════════════════════════════════════════════════════════
        // SET BONUS MULTIPLIER + UNCONDITIONAL DAMAGE WRITE
        // ═══════════════════════════════════════════════════════════════════
        SetBonus attackerSet = plugin.getSetBonusManager().getActiveSet(attacker);
        if (attackerSet != null) {
            SetBonus.SetType type = attackerSet.getType();
            double rawSetMultiplier = 0.0D;
            if (type == SetBonus.SetType.PVP_DAMAGE || type == SetBonus.SetType.PVP_DAMAGE_COINS) {
                rawSetMultiplier = plugin.getSetBonusManager().getEffectiveMultiplier(attacker);
            } else if (type == SetBonus.SetType.PVP_TUNING_MIRROR) {
                rawSetMultiplier = Math.min(plugin.getSetBonusManager().getEffectiveMultiplier(attacker), 0.45);
            }
            if (rawSetMultiplier > 0.0D) {
                double weaponBonusMultiplier = weaponDamageBonus / 100.0D;
                double cappedSetMultiplier = getCappedSetDamageMultiplier(weaponBonusMultiplier, rawSetMultiplier);
                if (cappedSetMultiplier > 0.0D) {
                    finalDamage *= (1.0D + cappedSetMultiplier);
                }
            }
        }

        // Prestige scaling: +1% damage per 100 profile levels (capped, default 3% at 300+).
        double prestigeDmgPct = plugin.getPlayerDataManager().getPrestigeDamageBonus(attacker);
        if (prestigeDmgPct > 0.0D) {
            finalDamage *= (1.0D + prestigeDmgPct / 100.0D);
        }

        // Always write finalDamage back — previously was inside the set-bonus block only
        e.setDamage(finalDamage);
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
                if (bonus > 0) return Math.min(10, bonus);
            }
        } catch (Throwable ignored) {}

        if (!weapon.hasItemMeta() || !weapon.getItemMeta().hasLore()) return 0;
        for (String line : weapon.getItemMeta().getLore()) {
            String stripped = ChatColor.stripColor(line);
            if (stripped == null || (!stripped.contains("PvP Damage") && !stripped.contains("Damage Increase"))) continue;
            try {
                String digits = stripped.replaceAll(".*?(\\d+)%.*", "$1");
                int bonus = Integer.parseInt(digits);
                return (bonus > 0) ? Math.min(10, bonus) : 0;
            } catch (Exception ignored) {
                return 0;
            }
        }
        return 0;
    }

    private double getCappedSetDamageMultiplier(double weaponBonusMultiplier, double rawSetMultiplier) {
        double weaponBonus = Math.max(0.0D, weaponBonusMultiplier);
        double setBonus = Math.max(0.0D, rawSetMultiplier);
        double maxCombined = 1.0D + MAX_COMBINED_PVP_DAMAGE_BONUS;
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
            stripLegacyInfiniteEnchantPassive(p, PotionEffectType.SPEED);
        }

        // ── JUMPBOOST ──────────────────────────────────────────────────────
        // T1 = Jump I (amp 0), T2 = Jump II (amp 1), T3 = Jump III (amp 2)
        int jumpLevel = getBootsEnchant(p, ApexEnchant.JUMPBOOST);
        if (jumpLevel > 0) {
            int amp = jumpLevel - 1;
            applyPermanentEffect(p, PotionEffectType.JUMP, amp);
        } else {
            removePermanentEffect(p, PotionEffectType.JUMP);
            stripLegacyInfiniteEnchantPassive(p, PotionEffectType.JUMP);
        }

        // ── BLAZE ──────────────────────────────────────────────────────────
        int blaze = getArmorEnchantMax(p, ApexEnchant.BLAZE);
        if (blaze > 0) {
            applyPermanentEffect(p, PotionEffectType.FIRE_RESISTANCE, 0);
        } else {
            removePermanentEffect(p, PotionEffectType.FIRE_RESISTANCE);
            stripLegacyInfiniteEnchantPassive(p, PotionEffectType.FIRE_RESISTANCE);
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
        // Never downgrade or clobber a stronger effect (e.g. a real potion the player drank).
        if (current != null && current.getAmplifier() > amplifier) {
            return;
        }
        if (current != null && current.getAmplifier() == amplifier) {
            int duration = current.getDuration();
            // Real potion — leave it alone and do not mark as enchant-managed.
            if (duration > MANAGED_EFFECT_TICKS + MANAGED_EFFECT_REFRESH_SLACK_TICKS
                    && duration <= LEGACY_INFINITE_THRESHOLD_TICKS) {
                return;
            }
            // Our short, regularly refreshed effect — keep flag, skip packet spam.
            if (duration > MANAGED_EFFECT_TICKS / 2
                    && duration <= MANAGED_EFFECT_TICKS + MANAGED_EFFECT_REFRESH_SLACK_TICKS) {
                markManaged(p, type);
                return;
            }
            // Legacy near-infinite enchant passive — fall through and replace with finite.
        }
        p.addPotionEffect(new PotionEffect(type, MANAGED_EFFECT_TICKS, amplifier, false, false), true);
        markManaged(p, type);
    }

    private void removePermanentEffect(Player p, PotionEffectType type) {
        if (!isManaged(p, type)) return;
        unmarkManaged(p, type);
        p.removePotionEffect(type);
    }

    /** Removes old Integer.MAX_VALUE passives that survive relog after managedEffects is cleared. */
    private void stripLegacyInfiniteEnchantPassive(Player p, PotionEffectType type) {
        for (PotionEffect pe : p.getActivePotionEffects()) {
            if (!pe.getType().equals(type)) continue;
            if (pe.getDuration() > LEGACY_INFINITE_THRESHOLD_TICKS) {
                p.removePotionEffect(type);
            }
            return;
        }
    }

    private void clearEnchantPassivesOnDisconnect(Player p) {
        UUID uuid = p.getUniqueId();
        Set<PotionEffectType> tracked = managedEffects.remove(uuid);
        if (tracked != null) {
            for (PotionEffectType type : tracked) {
                p.removePotionEffect(type);
            }
        }
        stripLegacyInfiniteEnchantPassive(p, PotionEffectType.SPEED);
        stripLegacyInfiniteEnchantPassive(p, PotionEffectType.JUMP);
        stripLegacyInfiniteEnchantPassive(p, PotionEffectType.FIRE_RESISTANCE);
    }

    private boolean isManaged(Player p, PotionEffectType type) {
        Set<PotionEffectType> set = managedEffects.get(p.getUniqueId());
        return set != null && set.contains(type);
    }

    private void markManaged(Player p, PotionEffectType type) {
        managedEffects.computeIfAbsent(p.getUniqueId(), k -> new HashSet<>()).add(type);
    }

    private void unmarkManaged(Player p, PotionEffectType type) {
        Set<PotionEffectType> set = managedEffects.get(p.getUniqueId());
        if (set == null) return;
        set.remove(type);
        if (set.isEmpty()) managedEffects.remove(p.getUniqueId());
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

    /** Total PvP damage reduction % from Insulation (max 11%). */
    private static final double INSULATION_MAX_PERCENT = 11.0;
    private static final double INSULATION_FULL_SET_MULTIPLIER = 1.10;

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
            total *= INSULATION_FULL_SET_MULTIPLIER;
        }
        return Math.min(total, INSULATION_MAX_PERCENT);
    }

    private int getBootsEnchant(Player p, ApexEnchant enchant) {
        return getEnchantLevel(p.getInventory().getBoots(), enchant);
    }

    // ─────────────────────────────────────────────────────────────────────────
    // CLEANUP
    // ─────────────────────────────────────────────────────────────────────────

    @EventHandler
    public void onPlayerQuit(PlayerQuitEvent e) {
        Player player = e.getPlayer();
        UUID uuid = player.getUniqueId();
        clearEnchantPassivesOnDisconnect(player);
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

    public void reloadComboSettings() {
        comboWindowMs = plugin.getConfig().getInt("combo.window-ms", 2500);
        comboStartHits = plugin.getConfig().getInt("combo.start-hits", 3);
        comboBonusPerLevel = plugin.getConfig().getDouble("combo.bonus-per-level", 0.25);
        comboMaxBonusPerLevel = plugin.getConfig().getDouble("combo.max-bonus-per-level", 1.5);
        comboStartHits = Math.max(1, comboStartHits);
        comboWindowMs = Math.max(500, comboWindowMs);
    }

    public void shutdown() {
        cooldowns.clear();
        combos.clear();
        berserkerStreaks.clear();
        projectileBowSnapshot.clear();
    }
}
