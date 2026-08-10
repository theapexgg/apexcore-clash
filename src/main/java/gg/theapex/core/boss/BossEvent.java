package gg.theapex.core.boss;

import gg.theapex.core.ApexCore;
import gg.theapex.core.managers.BossManager;
import gg.theapex.core.util.WeekendRewardBoost;
import gg.theapex.core.utils.ApexTheme;
import gg.theapex.core.utils.BroadcastUtil;
import gg.theapex.core.utils.ChatUtil;
import gg.theapex.core.utils.TitleUtils;
import gg.theapex.core.utils.VanillaXpUtil;
import org.bukkit.*;
import org.bukkit.block.BlockState;
import org.bukkit.block.Chest;
import org.bukkit.entity.*;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.HandlerList;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.event.inventory.InventoryOpenEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.projectiles.ProjectileSource;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.scheduler.BukkitTask;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ThreadLocalRandom;

/**
 * BossEvent — a single active boss encounter, tier-aware.
 *
 * Tier 1 (Warden Scout):   Zombie, 1 000 HP,  frequent/casual
 * Tier 2 (Iron Sovereign): Iron Golem, 4 000 HP, mid-intensity
 * Tier 3 (APEX Overlord):  Iron Golem, 15 000 HP, server-stopping
 *
 * All mechanics are 1.8-compatible: action-bar HUD, Effect particles,
 * velocity packets, no BossBar API.
 */
public class BossEvent implements Listener {

    // ── Phase enum ─────────────────────────────────────────────────────────────
    public enum Phase { ONE, TWO, THREE }

    // ── Phase thresholds ───────────────────────────────────────────────────────
    private static final double P2_THRESHOLD = 0.65;
    private static final double P3_THRESHOLD = 0.32;

    // ── Ability cooldown ticks per phase (retarget / heavy ability) ────────────
    private static final int[] RETARGET_TICKS = {100, 50, 20};
    private static final int[] ABILITY_TICKS  = {160, 100, 60};

    // ── Reward rank keys (indices match rank 0–4) ──────────────────────────────
    private static final String[] RANK_KEYS = {"first", "second", "third", "fourth", "fifth"};

    private static final int MINION_LIMIT = 8;
    private static final double VANILLA_HEALTH_CAP = 2048.0;

    // ── Core references ────────────────────────────────────────────────────────
    private final ApexCore    plugin;
    private final BossManager manager;
    private final BossTier    tier;
    private final Location    spawnLoc;
    private final String      label;

    // ── Boss entity (Zombie for T1, IronGolem for T2/T3) ──────────────────────
    private LivingEntity boss;
    private double       maxHealth;
    private double       displayedMaxHealth;
    private boolean      useVirtualHealth;
    private double       virtualHealth;

    // ── Fight state ────────────────────────────────────────────────────────────
    private Phase   currentPhase   = Phase.ONE;
    private boolean alive          = false;
    private boolean ended          = false;
    private boolean leaping        = false;
    private boolean bossImmune     = false;    // T3 sovereign immunity window
    private boolean enraged        = false;    // T3 enrage flag (damage multiplier + KB immunity)

    // ── One-time phase flags ───────────────────────────────────────────────────
    private boolean silverfishSpawned  = false; // T1 50%
    private boolean t1MinibossSpawned  = false; // T2 33%
    private boolean sovereignSpawned   = false; // T3 66%
    private boolean enrageTriggered    = false; // T3 33%

    // ── Tick counters ──────────────────────────────────────────────────────────
    private int tickCount         = 0;
    private int retargetCountdown = 0;
    private int abilityCountdown  = 0;

    // ── Tier-specific periodic cooldowns (ticks) ──────────────────────────────
    private int teleportCountdown  = 300;   // T1 — teleport every ~15s
    private int shockwaveCountdown = 1800;  // T2 — shockwave every ~90s
    private int slownessCountdown  = 400;   // T2 — slowness target every ~20s
    private int curseCountdown     = 1200;  // T3 — curse phase every ~60s
    private int cageTrapCountdown  = 2400;  // T3 — cage trap every ~120s

    // ── T3 death chest ─────────────────────────────────────────────────────────
    private Location deathChestLocation = null;
    private boolean  deathChestOpened   = false;

    // ── T3 cage trap — blocks placed, tracked for removal ─────────────────────
    private final List<Location> cageBlocks = new ArrayList<Location>();

    // ── Damage contribution: UUID → total damage this encounter ───────────────
    private final Map<UUID, Double> contributions = new ConcurrentHashMap<UUID, Double>();
    private final Set<UUID>         minions       = new HashSet<UUID>();

    private BukkitTask mainTask;
    private BukkitTask timeoutTask;
    private BukkitTask bossBarTask;

    public BossEvent(ApexCore plugin, BossManager manager, BossTier tier, Location spawnLoc, String label) {
        this.plugin    = plugin;
        this.manager   = manager;
        this.tier      = tier;
        this.spawnLoc  = spawnLoc;
        this.label     = label;
        this.maxHealth = manager.getTierHealth(tier);
        this.displayedMaxHealth = Math.min(this.maxHealth, VANILLA_HEALTH_CAP);
        this.useVirtualHealth = this.maxHealth > VANILLA_HEALTH_CAP;
        this.virtualHealth = this.maxHealth;
    }

    // ── Lifecycle ──────────────────────────────────────────────────────────────

    public void start() {
        alive = true;
        ended = false;

        spawnBossEntity();
        Bukkit.getPluginManager().registerEvents(this, plugin);
        broadcastSpawn();

        mainTask = new BukkitRunnable() {
            @Override public void run() {
                if (!alive || boss == null || boss.isDead()) { endFromDeath(); cancel(); return; }
                tickCount++;
                tick();
            }
        }.runTaskTimer(plugin, 10L, 1L);

        final int timeout = manager.getTierTimeout(tier);
        timeoutTask = Bukkit.getScheduler().runTaskLater(plugin, new Runnable() {
            @Override public void run() {
                if (alive) forceEnd("Event timed out after " + (timeout / 60) + " minutes.");
            }
        }, 20L * timeout);

        bossBarTask = new BukkitRunnable() {
            @Override public void run() {
                if (!alive) { cancel(); return; }
                String bar = buildBossBar();
                for (Player p : getNearbyPlayers(manager.getTierZoneRadius(tier) * 2.0)) {
                    TitleUtils.sendActionBar(p, bar);
                }
            }
        }.runTaskTimer(plugin, 40L, 100L);
    }

    private void spawnBossEntity() {
        if (tier == BossTier.TIER_1) {
            Zombie z = (Zombie) spawnLoc.getWorld().spawnEntity(spawnLoc, EntityType.ZOMBIE);
            z.setMaxHealth(displayedMaxHealth);
            z.setHealth(displayedMaxHealth);
            z.setCustomName(phaseTitle(Phase.ONE));
            z.setCustomNameVisible(true);
            z.setRemoveWhenFarAway(false);
            z.setBaby(false);
            z.getEquipment().setHelmet(new ItemStack(Material.IRON_HELMET));
            z.getEquipment().setChestplate(new ItemStack(Material.CHAINMAIL_CHESTPLATE));
            z.getEquipment().setLeggings(new ItemStack(Material.IRON_LEGGINGS));
            z.getEquipment().setBoots(new ItemStack(Material.CHAINMAIL_BOOTS));
            z.getEquipment().setHelmetDropChance(0);
            z.getEquipment().setChestplateDropChance(0);
            z.getEquipment().setLeggingsDropChance(0);
            z.getEquipment().setBootsDropChance(0);
            z.addPotionEffect(new PotionEffect(PotionEffectType.SPEED, Integer.MAX_VALUE, 1, false, false));
            z.addPotionEffect(new PotionEffect(PotionEffectType.FIRE_RESISTANCE, Integer.MAX_VALUE, 0, false, false));
            boss = z;
        } else {
            IronGolem g = (IronGolem) spawnLoc.getWorld().spawnEntity(spawnLoc, EntityType.IRON_GOLEM);
            g.setMaxHealth(displayedMaxHealth);
            g.setHealth(displayedMaxHealth);
            g.setCustomName(phaseTitle(Phase.ONE));
            g.setCustomNameVisible(true);
            g.setRemoveWhenFarAway(false);
            g.addPotionEffect(new PotionEffect(PotionEffectType.SLOW, Integer.MAX_VALUE, 0, false, false));
            boss = g;
        }
    }

    // ── Main AI tick ───────────────────────────────────────────────────────────

    private void tick() {
        Phase phase = computePhase();
        if (phase != currentPhase) transitionPhase(phase);

        int idx = phaseIndex();

        retargetCountdown--;
        if (retargetCountdown <= 0) {
            retargetCountdown = RETARGET_TICKS[idx] + ThreadLocalRandom.current().nextInt(20) - 10;
            retargetNearest();
        }

        double radius = manager.getTierZoneRadius(tier);
        if (boss.getLocation().distance(spawnLoc) > radius) {
            boss.teleport(spawnLoc);
            alertNearby(barBoss("&7Returned to spawn"), radius * 1.5);
        }

        abilityCountdown--;
        if (abilityCountdown <= 0) {
            abilityCountdown = ABILITY_TICKS[idx] + ThreadLocalRandom.current().nextInt(20) - 10;
            dispatchAbility(currentPhase);
        }

        checkTierMechanics();
    }

    // ── Tier-specific periodic + one-time mechanics ────────────────────────────

    private void checkTierMechanics() {
        double hpPct = healthPct();

        switch (tier) {
            case TIER_1: {
                // Random teleport to a player every ~15s
                teleportCountdown--;
                if (teleportCountdown <= 0) {
                    teleportCountdown = 300 + ThreadLocalRandom.current().nextInt(40) - 20;
                    doRandomTeleport();
                }
                // Silverfish at 50% HP — one time
                if (!silverfishSpawned && hpPct <= 0.50) {
                    silverfishSpawned = true;
                    doSilverfishSpawn();
                }
                break;
            }
            case TIER_2: {
                // Shockwave every ~90s
                shockwaveCountdown--;
                if (shockwaveCountdown <= 0) {
                    shockwaveCountdown = 1800 + ThreadLocalRandom.current().nextInt(100) - 50;
                    doShockwave();
                }
                // Slowness on current target every ~20s
                slownessCountdown--;
                if (slownessCountdown <= 0) {
                    slownessCountdown = 400 + ThreadLocalRandom.current().nextInt(60) - 30;
                    doApplySlowness();
                }
                // T1 minibosses at 33% HP — one time
                if (!t1MinibossSpawned && hpPct <= 0.33) {
                    t1MinibossSpawned = true;
                    spawnT1Minibosses();
                }
                // Notify when arrow immunity lifts (first tick after 30s)
                if (tickCount == 601) {
                    alertNearby(barBoss("&7Arrow immunity lifted &8| &fRanged now effective"), radius());
                }
                break;
            }
            case TIER_3: {
                // Curse phase every ~60s
                curseCountdown--;
                if (curseCountdown <= 0) {
                    curseCountdown = 1200 + ThreadLocalRandom.current().nextInt(100) - 50;
                    doCursePhase();
                }
                // Sovereign spawn + immune window at 66% HP — one time
                if (!sovereignSpawned && hpPct <= 0.66) {
                    sovereignSpawned = true;
                    spawnSovereignMinibosses();
                }
                // Enrage at 33% HP — one time
                if (!enrageTriggered && hpPct <= 0.33) {
                    enrageTriggered = true;
                    doEnrage();
                }
                // Cage trap every ~120s
                cageTrapCountdown--;
                if (cageTrapCountdown <= 0) {
                    cageTrapCountdown = 2400 + ThreadLocalRandom.current().nextInt(200) - 100;
                    doCageTrap();
                }
                break;
            }
        }
    }

    private double radius() {
        return manager.getTierZoneRadius(tier);
    }

    // ── Phase resolution ───────────────────────────────────────────────────────

    private Phase computePhase() {
        double pct = healthPct();
        if (pct > P2_THRESHOLD) return Phase.ONE;
        if (pct > P3_THRESHOLD) return Phase.TWO;
        return Phase.THREE;
    }

    private int phaseIndex() {
        switch (currentPhase) {
            case TWO:   return 1;
            case THREE: return 2;
            default:    return 0;
        }
    }

    private void transitionPhase(Phase newPhase) {
        currentPhase = newPhase;
        boss.setCustomName(phaseTitle(newPhase));

        String phaseName, phaseDesc, colorTag;
        switch (newPhase) {
            case TWO:
                phaseName = "Phase II";
                phaseDesc = "Pressure increases — collapse on the boss.";
                colorTag  = "&6";
                boss.removePotionEffect(PotionEffectType.SPEED);
                boss.addPotionEffect(new PotionEffect(PotionEffectType.SPEED, Integer.MAX_VALUE, 0, false, false));
                break;
            case THREE:
                phaseName = "Phase III";
                phaseDesc = tier == BossTier.TIER_3 ? "Enraged — speed, damage, no knockback." : "Last stand — burst damage.";
                colorTag  = "&c";
                boss.removePotionEffect(PotionEffectType.SPEED);
                boss.addPotionEffect(new PotionEffect(PotionEffectType.SPEED, Integer.MAX_VALUE, 1, false, false));
                break;
            default:
                return;
        }

        double hpPct = healthPct() * 100.0;
        BroadcastUtil.inline(tier.colorTag + "&l" + tier.plainName
                + " &8| " + colorTag + "&l" + phaseName
                + " &8| &f" + String.format("%.0f%%", hpPct) + " &8| &7" + phaseDesc);

        for (Player p : Bukkit.getOnlinePlayers()) {
            TitleUtils.sendTitle(p, cc(colorTag + "&l" + phaseName), cc("&7" + phaseDesc), 5, 35, 10);
            p.playSound(p.getLocation(), Sound.WITHER_SPAWN, 0.55f, 0.85f);
        }
    }

    // ── General phase ability dispatch ─────────────────────────────────────────

    private void dispatchAbility(Phase phase) {
        if (leaping) return;
        List<Player> near = getNearbyPlayers(radius());
        if (near.isEmpty()) return;

        switch (phase) {
            case ONE:   doPhaseOneAbility(near);   break;
            case TWO:   doPhaseTwoAbility(near);   break;
            case THREE: doPhaseThreeAbility(near); break;
        }
    }

    private void doPhaseOneAbility(List<Player> near) {
        int roll = ThreadLocalRandom.current().nextInt(4);
        if      (roll == 0) doSlam(near);
        else if (roll == 1) doLightningPoke(near);
        else if (roll == 2) doLeapSlam(near);
        // roll 3 = rest tick
    }

    private void doPhaseTwoAbility(List<Player> near) {
        int roll = ThreadLocalRandom.current().nextInt(5);
        if      (roll == 0) doAntiRangePull(near);
        else if (roll == 1) doPoisonSplash();
        else if (roll == 2) doSummonMinions();
        else if (roll == 3) doLeapSlam(near);
        else                doSlam(near);
    }

    private void doPhaseThreeAbility(List<Player> near) {
        int roll = ThreadLocalRandom.current().nextInt(4);
        if      (roll == 0) doKnockbackBurst();
        else if (roll == 1) doSlowRing();
        else if (roll == 2) doLeapSlam(near);
        else                doLightningPoke(near);
    }

    // ── Shared abilities (inherited from original Juggernaut) ──────────────────

    private void doSlam(List<Player> targets) {
        if (targets.isEmpty()) return;
        Player target = closestPlayer(targets);
        if (target == null) return;
        target.damage(4.0, boss);
        org.bukkit.util.Vector dir = target.getLocation()
                .subtract(boss.getLocation()).toVector().normalize().multiply(1.2).setY(0.5);
        target.setVelocity(dir);
        TitleUtils.sendActionBar(target, barBoss("&7Slam &8| &fReposition"));
        target.playSound(target.getLocation(), Sound.ANVIL_LAND, 0.85f, 0.55f);
        spawnLoc.getWorld().playEffect(target.getLocation(), Effect.STEP_SOUND, Material.STONE);
    }

    private void doLightningPoke(List<Player> targets) {
        Player target = targets.get(ThreadLocalRandom.current().nextInt(targets.size()));
        double dx = ThreadLocalRandom.current().nextDouble(-2, 2);
        double dz = ThreadLocalRandom.current().nextDouble(-2, 2);
        Location strikeLoc = target.getLocation().clone().add(dx, 0, dz);
        strikeLoc.getWorld().strikeLightningEffect(strikeLoc);
        TitleUtils.sendActionBar(target, barBoss("&eLightning &8| &7Watch your feet"));
    }

    private void doAntiRangePull(List<Player> targets) {
        int pulled = 0;
        for (Player p : targets) {
            if (p.getInventory().getItemInHand() != null
                    && p.getInventory().getItemInHand().getType() == Material.BOW) {
                Location pullTo = boss.getLocation().clone().add(
                        ThreadLocalRandom.current().nextDouble(-3, 3), 0,
                        ThreadLocalRandom.current().nextDouble(-3, 3));
                p.teleport(pullTo);
                p.addPotionEffect(new PotionEffect(PotionEffectType.CONFUSION, 60, 0, false, false));
                TitleUtils.sendActionBar(p, barBoss("&7Dragged in &8| &fBow line broken"));
                p.playSound(p.getLocation(), Sound.ENDERMAN_TELEPORT, 0.85f, 1.05f);
                pulled++;
            }
        }
        if (pulled > 0) {
            alertNearby(barBoss("&f" + pulled + " &7ranged pulled to melee"), radius());
        }
    }

    private void doLeapSlam(List<Player> targets) {
        if (leaping || targets.isEmpty()) return;
        final Player target = selectLeapTarget(targets);
        if (target == null) return;

        leaping = true;
        ((Creature) boss).setTarget(target);

        org.bukkit.util.Vector launch = target.getLocation().subtract(boss.getLocation()).toVector();
        if (launch.lengthSquared() > 0.01) {
            launch.normalize().multiply(0.85).setY(0.95);
            boss.setVelocity(launch);
        }

        alertNearby(barBoss("&cLeap slam &8| &7Spread from &f" + target.getName()), radius());
        TitleUtils.sendActionBar(target, barBoss("&cLeap slam &8| &fMove"));
        boss.getWorld().playSound(boss.getLocation(), Sound.WITHER_SHOOT, 0.9f, 0.65f);

        Bukkit.getScheduler().runTaskLater(plugin, new Runnable() {
            @Override public void run() {
                if (!alive || ended || boss == null || boss.isDead()) { leaping = false; return; }
                Location landAt = target.isOnline()
                        ? target.getLocation().clone() : boss.getLocation().clone();
                if (landAt.distanceSquared(spawnLoc) > radius() * radius()) landAt = spawnLoc.clone();
                boss.teleport(landAt);
                boss.setFallDistance(0.0f);
                doLeapImpact();
                leaping = false;
            }
        }, 14L);
    }

    private Player selectLeapTarget(List<Player> targets) {
        Player best = null;
        double bestScore = -1.0;
        for (Player p : targets) {
            if (p == null || !p.isOnline()) continue;
            double distSq = p.getLocation().distanceSquared(boss.getLocation());
            boolean bowing = p.getInventory().getItemInHand() != null
                    && p.getInventory().getItemInHand().getType() == Material.BOW;
            double score = distSq + (bowing ? 900.0 : 0.0);
            if (score > bestScore && (bowing || distSq > 64.0)) { best = p; bestScore = score; }
        }
        return best != null ? best : closestPlayer(targets);
    }

    private void doLeapImpact() {
        for (Player p : getNearbyPlayers(5.5)) {
            p.damage(5.0, boss);
            org.bukkit.util.Vector dir = p.getLocation().subtract(boss.getLocation()).toVector();
            if (dir.lengthSquared() < 0.01) dir = new org.bukkit.util.Vector(0, 0, 0);
            else dir.normalize().multiply(1.45);
            dir.setY(0.55);
            p.setVelocity(dir);
            TitleUtils.sendActionBar(p, barBoss("&cCrater &8| &fReset spacing"));
        }
        spawnParticles(boss.getLocation(), Effect.EXPLOSION_LARGE, 1, 0);
        spawnRingParticles(boss.getLocation(), 4.5, 28);
        boss.getWorld().playSound(boss.getLocation(), Sound.EXPLODE, 1.15f, 0.62f);
    }

    private void doPoisonSplash() {
        for (Player p : getNearbyPlayers(7.0)) {
            if (ThreadLocalRandom.current().nextDouble() < 0.6) {
                p.addPotionEffect(new PotionEffect(PotionEffectType.POISON, 40, 0, false, false));
            }
        }
        spawnParticles(boss.getLocation(), Effect.POTION_BREAK, 8, 3.0);
        alertNearby(barBoss("&aPoison cloud &8| &fCleanse / gap"), radius());
    }

    private void doSummonMinions() {
        Iterator<UUID> it = minions.iterator();
        while (it.hasNext()) {
            Entity e = getEntityByUUID(it.next());
            if (e == null || e.isDead()) it.remove();
        }
        if (minions.size() >= MINION_LIMIT) return;

        int count = 2 + ThreadLocalRandom.current().nextInt(2);
        for (int i = 0; i < count; i++) {
            double dx = ThreadLocalRandom.current().nextDouble(-4, 4);
            double dz = ThreadLocalRandom.current().nextDouble(-4, 4);
            Zombie minion = (Zombie) boss.getLocation().clone().add(dx, 0, dz)
                    .getWorld().spawnEntity(boss.getLocation().clone().add(dx, 0, dz), EntityType.ZOMBIE);
            minion.setCustomName(cc("&7Add"));
            minion.setCustomNameVisible(true);
            minion.addPotionEffect(new PotionEffect(PotionEffectType.SPEED, Integer.MAX_VALUE, 1, false, false));
            minions.add(minion.getUniqueId());
        }
        alertNearby(barBoss("&7Adds spawned &8| &fClear them"), radius());
        boss.getWorld().playEffect(boss.getLocation(), Effect.SMOKE, 4);
    }

    private void doKnockbackBurst() {
        for (Player p : getNearbyPlayers(10.0)) {
            org.bukkit.util.Vector dir = p.getLocation()
                    .subtract(boss.getLocation()).toVector().normalize().multiply(1.8).setY(0.45);
            p.setVelocity(dir);
            p.damage(3.0, boss);
        }
        spawnParticles(boss.getLocation(), Effect.EXPLOSION_LARGE, 1, 0);
        boss.getWorld().playSound(boss.getLocation(), Sound.EXPLODE, 1.05f, 0.72f);
        alertNearby(barBoss("&cAoE pulse &8| &fCreate space"), radius() * 1.25);
    }

    private void doSlowRing() {
        for (Player p : getNearbyPlayers(8.0)) {
            p.addPotionEffect(new PotionEffect(PotionEffectType.SLOW, 60, 2, false, false));
            TitleUtils.sendActionBar(p, barBoss("&6Slow ring &8| &fStrip slowness"));
        }
        spawnRingParticles(boss.getLocation(), 6.0, 24);
    }

    // ── Tier 1 — Warden Scout abilities ───────────────────────────────────────

    /** Teleport the boss onto a random nearby player. */
    private void doRandomTeleport() {
        List<Player> near = getNearbyPlayers(radius());
        if (near.isEmpty()) return;
        Player target = near.get(ThreadLocalRandom.current().nextInt(near.size()));
        boss.teleport(target.getLocation().clone().add(
                ThreadLocalRandom.current().nextDouble(-2, 2), 0,
                ThreadLocalRandom.current().nextDouble(-2, 2)));
        ((Creature) boss).setTarget(target);
        alertNearby(barBoss("&eTeleport &8| &7Scout blinks to &f" + target.getName()), radius());
        boss.getWorld().playSound(boss.getLocation(), Sound.ENDERMAN_TELEPORT, 0.8f, 1.1f);
    }

    /** Spawn 2–3 Silverfish when Warden Scout hits 50% HP. */
    private void doSilverfishSpawn() {
        int count = 2 + ThreadLocalRandom.current().nextInt(2);
        for (int i = 0; i < count; i++) {
            double dx = ThreadLocalRandom.current().nextDouble(-3, 3);
            double dz = ThreadLocalRandom.current().nextDouble(-3, 3);
            Silverfish sf = (Silverfish) boss.getLocation().clone().add(dx, 0, dz)
                    .getWorld().spawnEntity(boss.getLocation().clone().add(dx, 0, dz), EntityType.SILVERFISH);
            sf.setCustomName(cc("&7Swarmling"));
            sf.setCustomNameVisible(true);
            minions.add(sf.getUniqueId());
        }
        BroadcastUtil.inline(tier.colorTag + "&l" + tier.plainName
                + " &8| &7" + count + " Swarmlings at &f50%");
        boss.getWorld().playEffect(boss.getLocation(), Effect.SMOKE, 4);
    }

    // ── Tier 2 — Iron Sovereign abilities ─────────────────────────────────────

    /** Shockwave — knockback + 4 hearts to all players within 6 blocks. */
    private void doShockwave() {
        int hit = 0;
        for (Player p : getNearbyPlayers(6.0)) {
            org.bukkit.util.Vector dir = p.getLocation()
                    .subtract(boss.getLocation()).toVector().normalize().multiply(1.6).setY(0.4);
            p.setVelocity(dir);
            p.damage(8.0, boss); // 4 hearts
            hit++;
        }
        spawnRingParticles(boss.getLocation(), 5.0, 20);
        boss.getWorld().playSound(boss.getLocation(), Sound.EXPLODE, 1.0f, 0.6f);
        if (hit > 0) {
            BroadcastUtil.inline(tier.colorTag + "&l" + tier.plainName
                    + " &8| &6Shockwave &8| &7" + hit + " player(s) hit");
        }
    }

    /** Apply Slowness II for 3 seconds to the current target. */
    private void doApplySlowness() {
        Player target = currentTarget();
        if (target == null) return;
        target.addPotionEffect(new PotionEffect(PotionEffectType.SLOW, 60, 1, false, false));
        TitleUtils.sendActionBar(target, barBoss("&6Shackled &8| &fStrip slowness"));
    }

    /** Spawn 4 Warden Minion zombies when Iron Sovereign hits 33% HP. */
    private void spawnT1Minibosses() {
        for (int i = 0; i < 4; i++) {
            double dx = ThreadLocalRandom.current().nextDouble(-5, 5);
            double dz = ThreadLocalRandom.current().nextDouble(-5, 5);
            Location loc = boss.getLocation().clone().add(dx, 0, dz);
            Zombie minion = (Zombie) loc.getWorld().spawnEntity(loc, EntityType.ZOMBIE);
            minion.setMaxHealth(300.0);
            minion.setHealth(300.0);
            minion.setCustomName(cc("&e&lWarden Minion"));
            minion.setCustomNameVisible(true);
            minion.setBaby(false);
            minion.addPotionEffect(new PotionEffect(PotionEffectType.SPEED, Integer.MAX_VALUE, 1, false, false));
            minion.addPotionEffect(new PotionEffect(PotionEffectType.FIRE_RESISTANCE, Integer.MAX_VALUE, 0, false, false));
            minions.add(minion.getUniqueId());
        }
        BroadcastUtil.inline(tier.colorTag + "&l" + tier.plainName
                + " &8| &e4 Warden Minions &8| &733%");
        for (Player p : Bukkit.getOnlinePlayers()) {
            p.playSound(p.getLocation(), Sound.WITHER_SPAWN, 0.45f, 1.1f);
        }
    }

    // ── Tier 3 — APEX Overlord abilities ──────────────────────────────────────

    /** Curse Phase — Wither II (5s) + Blindness (3s) to all players in range. */
    private void doCursePhase() {
        int affected = 0;
        for (Player p : getNearbyPlayers(radius())) {
            p.addPotionEffect(new PotionEffect(PotionEffectType.WITHER,   100, 1, false, false)); // 5s
            p.addPotionEffect(new PotionEffect(PotionEffectType.BLINDNESS, 60, 0, false, false)); // 3s
            TitleUtils.sendActionBar(p, barBoss("&5Curse &8| &fStrip Wither / gap out"));
            affected++;
        }
        if (affected > 0) {
            BroadcastUtil.inline(tier.colorTag + "&l" + tier.plainName
                    + " &8| &5Curse Phase &8| &7Wither + Blindness on &f" + affected);
            boss.getWorld().playSound(boss.getLocation(), Sound.WITHER_SHOOT, 1.0f, 0.5f);
        }
    }

    /** 10-second immunity window + spawn 2 Iron Sovereign minibosses at 66% HP. */
    private void spawnSovereignMinibosses() {
        bossImmune = true;
        boss.setCustomName(phaseTitle(currentPhase) + cc(" &8| &7Immune"));

        BroadcastUtil.inline(tier.colorTag + "&l" + tier.plainName
                + " &8| &5Immune &8| &7Summoning Iron Sovereigns &8| &f10s");
        for (Player p : Bukkit.getOnlinePlayers()) {
            TitleUtils.sendTitle(p, cc("&5&lIMMUNE"), cc("&7Two Sovereigns summoned — clear them"), 5, 50, 10);
            p.playSound(p.getLocation(), Sound.WITHER_SPAWN, 0.8f, 0.7f);
        }

        for (int i = 0; i < 2; i++) {
            double dx = ThreadLocalRandom.current().nextDouble(-6, 6);
            double dz = ThreadLocalRandom.current().nextDouble(-6, 6);
            Location loc = boss.getLocation().clone().add(dx, 0, dz);
            IronGolem sovereign = (IronGolem) loc.getWorld().spawnEntity(loc, EntityType.IRON_GOLEM);
            sovereign.setMaxHealth(2000.0);
            sovereign.setHealth(2000.0);
            sovereign.setCustomName(cc("&6&lIron Sovereign &8| &7Minion"));
            sovereign.setCustomNameVisible(true);
            sovereign.addPotionEffect(new PotionEffect(PotionEffectType.SPEED, Integer.MAX_VALUE, 0, false, false));
            minions.add(sovereign.getUniqueId());
        }

        Bukkit.getScheduler().runTaskLater(plugin, new Runnable() {
            @Override public void run() {
                if (!alive || ended) return;
                bossImmune = false;
                boss.setCustomName(phaseTitle(currentPhase));
                alertNearby(barBoss("&7Immunity lifted &8| &fFocus the Overlord"), radius() * 1.5);
            }
        }, 200L); // 10s
    }

    /** Enrage — Speed II, 1.5x damage output, knockback immunity. */
    private void doEnrage() {
        enraged = true;
        boss.removePotionEffect(PotionEffectType.SPEED);
        boss.addPotionEffect(new PotionEffect(PotionEffectType.SPEED, Integer.MAX_VALUE, 1, false, false));

        BroadcastUtil.inline(tier.colorTag + "&l" + tier.plainName
                + " &8| &cEnraged &8| &7Speed II, 1.5x damage, no knockback");
        for (Player p : Bukkit.getOnlinePlayers()) {
            TitleUtils.sendTitle(p, cc("&c&lENRAGED"), cc("&7Max pressure — dodge and burst"), 5, 55, 12);
            p.playSound(p.getLocation(), Sound.WITHER_SPAWN, 1.0f, 0.65f);
        }
        spawnRingParticles(boss.getLocation(), 5.0, 32);
    }

    /** Cage Trap — place barrier cage around the highest-damage player for 3 seconds. */
    private void doCageTrap() {
        if (!cageBlocks.isEmpty()) return; // previous cage still active
        UUID topUUID = topContributor();
        if (topUUID == null) return;
        Player target = Bukkit.getPlayer(topUUID);
        if (target == null || !target.isOnline()) return;

        Location center = target.getLocation().getBlock().getLocation().add(0.5, 0, 0.5);
        int[][] offsets = {{1,1,0},{-1,1,0},{0,1,1},{0,1,-1},{1,1,1},{-1,1,1},{1,1,-1},{-1,1,-1},
                           {0,2,0},{1,2,0},{-1,2,0},{0,2,1},{0,2,-1}};
        for (int[] off : offsets) {
            Location cage = center.clone().add(off[0], off[1] - 1, off[2]);
            if (cage.getBlock().getType() == Material.AIR) {
                cage.getBlock().setType(Material.BARRIER);
                cageBlocks.add(cage);
            }
        }

        TitleUtils.sendActionBar(target, barBoss("&5Cage Trap &8| &fBreak free"));
        alertNearby(barBoss("&5" + target.getName() + " &7is caged &8| &f3s"), radius());
        boss.getWorld().playSound(boss.getLocation(), Sound.ANVIL_LAND, 0.9f, 0.5f);

        Bukkit.getScheduler().runTaskLater(plugin, new Runnable() {
            @Override public void run() {
                removeCageBlocks();
            }
        }, 60L); // 3s
    }

    private void removeCageBlocks() {
        for (Location loc : cageBlocks) {
            if (loc.getBlock().getType() == Material.BARRIER) {
                loc.getBlock().setType(Material.AIR);
            }
        }
        cageBlocks.clear();
    }

    /** Place the T3 death chest at the boss's death location. */
    private void spawnDeathChest(final Location deathLoc) {
        final Location safeLoc = deathLoc.getBlock().getLocation();
        safeLoc.getBlock().setType(Material.CHEST);
        deathChestLocation = safeLoc;

        Bukkit.getScheduler().runTaskLater(plugin, new Runnable() {
            @Override public void run() {
                BlockState state = safeLoc.getBlock().getState();
                if (!(state instanceof Chest)) return;
                Inventory inv = ((Chest) state).getBlockInventory();
                inv.addItem(new ItemStack(Material.GOLDEN_APPLE, 2));
                inv.addItem(plugin.getItemManager().getMysteryBook("Rare"));
            }
        }, 2L);

        // Auto-remove chest after 5 minutes if uncollected
        Bukkit.getScheduler().runTaskLater(plugin, new Runnable() {
            @Override public void run() {
                if (deathChestLocation != null && safeLoc.getBlock().getType() == Material.CHEST) {
                    safeLoc.getBlock().setType(Material.AIR);
                    deathChestLocation = null;
                }
            }
        }, 20L * 300);

        BroadcastUtil.inline(tier.colorTag + "&l" + tier.plainName
                + " &8| &aDeath Chest spawned &8| &7First to open claims the bonus");
        safeLoc.getWorld().playEffect(safeLoc, Effect.MOBSPAWNER_FLAMES, 0);
    }

    // ── Event handlers ─────────────────────────────────────────────────────────

    /** Immunity and arrow immunity — runs BEFORE damage is finalized. */
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onBossShieldCheck(EntityDamageByEntityEvent e) {
        if (!alive || boss == null || !e.getEntity().equals(boss)) return;

        // T3 sovereign immunity window
        if (bossImmune) {
            e.setCancelled(true);
            Player attacker = resolveAttacker(e.getDamager());
            if (attacker != null) {
                TitleUtils.sendActionBar(attacker, barBoss("&5Immune &8| &7Damage deflected"));
            }
            return;
        }

        // T2 arrow immunity for the first 30 seconds
        if (tier == BossTier.TIER_2 && tickCount < 600 && e.getDamager() instanceof Projectile) {
            e.setCancelled(true);
            Player attacker = resolveAttacker(e.getDamager());
            if (attacker != null) {
                TitleUtils.sendActionBar(attacker, barBoss("&7Arrow deflected &8| &fArrow immune for 30s"));
            }
            return;
        }

        // 1.8 HP cap workaround: track health virtually for bosses > 2048 HP.
        if (useVirtualHealth) {
            e.setCancelled(true);
            Player attacker = resolveAttacker(e.getDamager());
            applyVirtualDamage(e.getFinalDamage(), attacker);
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onBossGenericDamage(EntityDamageEvent e) {
        if (!useVirtualHealth || !alive || boss == null || !e.getEntity().equals(boss)) return;
        if (e instanceof EntityDamageByEntityEvent) return;
        if (bossImmune) {
            e.setCancelled(true);
            return;
        }
        e.setCancelled(true);
        applyVirtualDamage(e.getDamage(), null);
    }

    /** Contribution tracking — MONITOR so only actual damage counts. */
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onBossDamage(EntityDamageByEntityEvent e) {
        if (!alive || boss == null || !e.getEntity().equals(boss)) return;
        if (useVirtualHealth) return; // handled in shield check to keep >2048 HP stable
        Player attacker = resolveAttacker(e.getDamager());
        if (attacker == null) return;
        double dmg = Math.min(e.getFinalDamage(), boss.getHealth());
        contributions.merge(attacker.getUniqueId(), dmg, Double::sum);
        creditBossQuestDamage(attacker, dmg);

        // T3 enrage: reset boss velocity 1 tick after each hit (knockback immunity)
        if (tier == BossTier.TIER_3 && enraged) {
            Bukkit.getScheduler().runTaskLater(plugin, new Runnable() {
                @Override public void run() {
                    if (boss != null && !boss.isDead()) {
                        boss.setVelocity(new org.bukkit.util.Vector(0, 0, 0));
                    }
                }
            }, 1L);
        }
    }

    /** T3 enrage damage multiplier — applied BEFORE damage resolves. */
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onBossAttackPlayer(EntityDamageByEntityEvent e) {
        if (!alive || boss == null) return;
        if (!(e.getEntity() instanceof Player) || !e.getDamager().equals(boss)) return;
        Player victim = (Player) e.getEntity();

        // T1: apply upward launch velocity after damage
        if (tier == BossTier.TIER_1) {
            final Player finalVictim = victim;
            Bukkit.getScheduler().runTaskLater(plugin, new Runnable() {
                @Override public void run() {
                    if (finalVictim.isOnline()) {
                        org.bukkit.util.Vector v = finalVictim.getVelocity();
                        v.setY(v.getY() + 0.65);
                        finalVictim.setVelocity(v);
                        TitleUtils.sendActionBar(finalVictim, barBoss("&eLaunched &8| &fLand safely"));
                    }
                }
            }, 1L);
        }

        // T3 enrage: 1.5x damage to players
        if (tier == BossTier.TIER_3 && enraged) {
            e.setDamage(e.getDamage() * 1.5);
        }
    }

    @EventHandler
    public void onBossDeath(EntityDeathEvent e) {
        if (!alive || boss == null || !e.getEntity().equals(boss)) return;
        e.getDrops().clear();
        e.setDroppedExp(0);
        endFromDeath();
    }

    /** Death chest — first player to open it claims the bonus. */
    @EventHandler
    public void onInventoryOpen(InventoryOpenEvent e) {
        if (deathChestLocation == null || deathChestOpened) return;
        if (!(e.getPlayer() instanceof Player)) return;
        if (!(e.getInventory().getHolder() instanceof Chest)) return;
        Chest holder = (Chest) e.getInventory().getHolder();
        if (!holder.getLocation().equals(deathChestLocation)) return;

        deathChestOpened = true;
        Player opener = (Player) e.getPlayer();
        giveDeathChestReward(opener);
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        // Contribution data is retained — offline players receive no reward at payout
    }

    // ── End conditions ─────────────────────────────────────────────────────────

    private synchronized void endFromDeath() {
        if (ended) return;
        ended = true;
        alive = false;

        Location deathLoc = boss != null ? boss.getLocation().clone() : spawnLoc.clone();
        cleanup(boss != null && !boss.isDead());

        announceWinners(true);

        if (tier.hasDeathChest) {
            spawnDeathChest(deathLoc);
        }

        manager.onEventEnd();
    }

    public void forceEnd(String reason) {
        if (ended) return;
        ended = true;
        alive = false;
        cleanup(true);
        BroadcastUtil.inline(tier.colorTag + "&l" + tier.plainName + " &8| &cEncounter ended. &7" + reason);
        manager.onEventEnd();
    }

    private void cleanup(boolean killBoss) {
        if (mainTask    != null) { mainTask.cancel();    mainTask    = null; }
        if (timeoutTask != null) { timeoutTask.cancel(); timeoutTask = null; }
        if (bossBarTask != null) { bossBarTask.cancel(); bossBarTask = null; }

        for (UUID uid : minions) {
            Entity e = getEntityByUUID(uid);
            if (e != null && !e.isDead()) e.remove();
        }
        minions.clear();

        removeCageBlocks();

        if (killBoss && boss != null && !boss.isDead()) boss.remove();

        Bukkit.getScheduler().runTaskLater(plugin, new Runnable() {
            @Override public void run() {
                for (Player p : Bukkit.getOnlinePlayers()) TitleUtils.sendActionBar(p, "");
            }
        }, 5L);

        HandlerList.unregisterAll(this);
    }

    // ── Rewards ────────────────────────────────────────────────────────────────

    private void announceWinners(boolean bossKilled) {
        List<Map.Entry<UUID, Double>> sorted = new ArrayList<Map.Entry<UUID, Double>>(contributions.entrySet());
        Collections.sort(sorted, new Comparator<Map.Entry<UUID, Double>>() {
            @Override public int compare(Map.Entry<UUID, Double> a, Map.Entry<UUID, Double> b) {
                return Double.compare(b.getValue(), a.getValue());
            }
        });

        String endTitle = bossKilled
                ? tier.colorTag + "&l" + tier.plainName + " &8| &aDefeated"
                : tier.colorTag + "&l" + tier.plainName + " &8| &7Encounter ended";
        String endSub = bossKilled ? "&7Well fought." : "&7This run was stopped early.";

        String[] medals = {cc("&6&l#1"), cc("&e&l#2"), cc("&c&l#3")};
        StringBuilder podium = new StringBuilder();
        int shown = 0;
        for (Map.Entry<UUID, Double> e : sorted) {
            if (shown >= 3 || e.getValue() < manager.getTierMinContribution(tier)) break;
            Player pp = Bukkit.getPlayer(e.getKey());
            if (pp == null) continue;
            if (shown > 0) podium.append("  ");
            podium.append(medals[shown]).append(cc(" &7")).append(pp.getName());
            shown++;
        }

        if (shown > 0) {
            ApexTheme.announce(endTitle, endSub, podium.toString());
        } else {
            ApexTheme.announce(endTitle, endSub);
        }

        double minContrib = manager.getTierMinContribution(tier);
        int rank = 0;
        Set<UUID> rewarded = new HashSet<UUID>();

        for (Map.Entry<UUID, Double> entry : sorted) {
            if (entry.getValue() < minContrib) break;
            if (rank < tier.topSlots) {
                Player p = Bukkit.getPlayer(entry.getKey());
                String name = p != null ? p.getName()
                        : Bukkit.getOfflinePlayer(entry.getKey()).getName();
                String medal = rank < medals.length ? medals[rank] : cc("&7#" + (rank + 1));
                Bukkit.broadcastMessage(cc("  ") + medal + cc(" &7") + name
                        + cc(" &8| &f") + String.format("%.0f dmg", entry.getValue()));
                if (p != null && p.isOnline()) {
                    giveRankedReward(p, rank);
                    celebrateTop(p, rank);
                }
                rewarded.add(entry.getKey());
            }
            rank++;
        }

        // Participation reward for everyone who qualified but didn't place
        for (Map.Entry<UUID, Double> entry : sorted) {
            if (rewarded.contains(entry.getKey())) continue;
            if (entry.getValue() < minContrib) break;
            Player p = Bukkit.getPlayer(entry.getKey());
            if (p != null && p.isOnline()) {
                giveParticipationReward(p);
            }
        }
    }

    private void giveRankedReward(Player player, int rank) {
        String rankKey = rank < RANK_KEYS.length ? RANK_KEYS[rank] : "participation";

        double money = manager.getTierRewardMoney(tier, rankKey);
        if (money > 0) plugin.getEconomyManager().deposit(player, money);

        String key   = manager.getTierRewardKey(tier, rankKey);
        int keyCount = manager.getTierRewardKeyCount(tier, rankKey);
        if (key != null && !key.isEmpty() && keyCount > 0) {
            plugin.getCrateManager().giveKey(player, key, keyCount);
        }

        // T3 first place also gets a second key type
        if (tier == BossTier.TIER_3 && rank == 0) {
            String key2   = manager.getTierRewardKey2(tier, rankKey);
            int keyCount2 = manager.getTierRewardKey2Count(tier, rankKey);
            if (key2 != null && !key2.isEmpty() && keyCount2 > 0) {
                plugin.getCrateManager().giveKey(player, key2, keyCount2);
            }
        }

        // Item rewards by tier + rank
        giveItemRewards(player, rank);
        awardScaledVanillaXp(player, "vanilla-xp.boss-top-rank");
        VanillaXpUtil.giveBottles(plugin, player, "boss-top-rank");

        String rankLabel = rankLabel(rank);
        player.sendMessage(barBoss("&7Reward " + rankLabel
                + (money > 0 ? cc(" &8| &a+$") + String.format("%,.0f", money) : "")
                + (keyCount > 0 ? cc(" &8| &e+") + keyCount + "x " + key : "")));
        WeekendRewardBoost.notifyEventBoostIfActive(player, plugin);
    }

    private void giveParticipationReward(Player player) {
        double money = manager.getTierRewardMoney(tier, "participation");
        if (money > 0) plugin.getEconomyManager().deposit(player, money);
        giveItemRewards(player, -1); // -1 = participation slot
        awardScaledVanillaXp(player, "vanilla-xp.boss-participation");
        VanillaXpUtil.giveBottles(plugin, player, "boss-participation");
        if (money > 0) {
            player.sendMessage(barBoss(cc("&7Participant &8| &a+$") + String.format("%,.0f", money)));
        }
        WeekendRewardBoost.notifyEventBoostIfActive(player, plugin);
    }

    /**
     * Give non-config item rewards (Ender Pearls, Gapples, CE books) per tier and rank.
     * rank -1 = participation.
     */
    private void giveItemRewards(Player player, int rank) {
        switch (tier) {
            case TIER_1: {
                if (rank == 0) {
                    giveItems(player, new ItemStack(Material.ENDER_PEARL, 2));
                } else if (rank == 1) {
                    giveItems(player, new ItemStack(Material.ENDER_PEARL, 2));
                } else if (rank == 2) {
                    giveItems(player, new ItemStack(Material.ENDER_PEARL, 1));
                } else if (rank < 0) { // participation
                    giveItems(player, new ItemStack(Material.GOLDEN_APPLE, 2));
                }
                break;
            }
            case TIER_2: {
                if (rank == 0) {
                    giveItems(player,
                            plugin.getItemManager().getMysteryBook("Rare"),
                            new ItemStack(Material.ENDER_PEARL, 2));
                } else if (rank == 1) {
                    giveItems(player, plugin.getItemManager().getMysteryBook("Common"));
                } else if (rank == 2) {
                    giveItems(player, new ItemStack(Material.ENDER_PEARL, 1));
                } else if (rank < 0) { // participation
                    giveItems(player, new ItemStack(Material.GOLDEN_APPLE, 1));
                }
                break;
            }
            case TIER_3: {
                if (rank == 0) {
                    giveItems(player,
                            plugin.getItemManager().getMysteryBook("Legendary"),
                            new ItemStack(Material.ENDER_PEARL, 2),
                            new ItemStack(Material.GOLDEN_APPLE, 4));
                } else if (rank == 1) {
                    giveItems(player,
                            plugin.getItemManager().getMysteryBook("Rare"),
                            new ItemStack(Material.ENDER_PEARL, 2));
                } else if (rank == 2) {
                    giveItems(player,
                            plugin.getItemManager().getMysteryBook("Rare"),
                            new ItemStack(Material.ENDER_PEARL, 1));
                } else if (rank == 3) {
                    giveItems(player, plugin.getItemManager().getMysteryBook("Common"));
                } else if (rank == 4) {
                    giveItems(player, new ItemStack(Material.ENDER_PEARL, 1));
                } else if (rank < 0) { // participation
                    giveItems(player, new ItemStack(Material.GOLDEN_APPLE, 2));
                }
                break;
            }
        }
    }

    private void giveDeathChestReward(Player player) {
        double money    = manager.getDeathChestMoney();
        String key      = manager.getDeathChestKey();
        int    keyCount = manager.getDeathChestKeyCount();

        if (money > 0)    plugin.getEconomyManager().deposit(player, money);
        if (key != null && !key.isEmpty() && keyCount > 0) {
            plugin.getCrateManager().giveKey(player, key, keyCount);
        }

        ApexTheme.announce(
                tier.colorTag + "&l" + tier.plainName + " &8| &aDeath Chest",
                "&7First opener: &f" + player.getName(),
                "&8| &a+$" + String.format("%,.0f", money)
                        + (keyCount > 0 ? " &8| &e+" + keyCount + "x " + key + " key" : "")
        );
        player.sendMessage(barBoss("&aDeath chest claimed &8| &f+$" + String.format("%,.0f", money)));
        WeekendRewardBoost.notifyEventBoostIfActive(player, plugin);
        player.playSound(player.getLocation(), Sound.LEVEL_UP, 0.9f, 1.2f);

        final Location chestLoc = deathChestLocation;
        deathChestLocation = null;
        Bukkit.getScheduler().runTaskLater(plugin, new Runnable() {
            @Override public void run() {
                if (chestLoc != null && chestLoc.getBlock().getType() == Material.CHEST) {
                    chestLoc.getBlock().setType(Material.AIR);
                }
            }
        }, 20L * 30);
    }

    private void giveItems(Player player, ItemStack... items) {
        for (ItemStack item : items) {
            if (item == null || item.getType() == Material.AIR) continue;
            Map<Integer, ItemStack> leftover = player.getInventory().addItem(item.clone());
            for (ItemStack left : leftover.values()) {
                player.getWorld().dropItemNaturally(player.getLocation(), left);
            }
        }
    }

    private void celebrateTop(Player p, int rank) {
        String titleText = rank == 0 ? cc("&6&lTOP DAMAGE")
                : rank == 1 ? cc("&e&l2ND")
                : rank == 2 ? cc("&c&l3RD")
                : cc("&7#" + (rank + 1));
        TitleUtils.sendTitle(p, titleText, cc("&7Payout delivered."), 6, 50, 12);
        p.playSound(p.getLocation(), Sound.LEVEL_UP, 0.9f, 1.35f);
    }

    // ── Boss bar / scoreboard ──────────────────────────────────────────────────

    public String buildBossBar() {
        if (boss == null || boss.isDead()) return "";
        double pct = Math.min(1.0, Math.max(0.0, healthPct()));
        final int seg = 12;
        int filled = (int) Math.floor(pct * seg);
        if (currentHealth() > 0.5 && filled == 0) filled = 1;
        if (pct >= 0.999) filled = seg;

        String fillTag  = pct > P2_THRESHOLD ? "&a" : pct > P3_THRESHOLD ? "&e" : "&c";
        String phaseTag = currentPhase == Phase.THREE ? "&4III"
                : currentPhase == Phase.TWO ? "&cII" : "&7I";
        String immuneTag = bossImmune ? cc(" &5[IMMUNE]") : "";

        StringBuilder bar = new StringBuilder(120);
        bar.append(cc(tier.colorTag + "&lAPEX &8| " + tier.displayName + " &8"));
        bar.append(cc(fillTag));
        for (int i = 0; i < filled;     i++) bar.append(':');
        bar.append(cc("&8"));
        for (int i = filled; i < seg;   i++) bar.append(':');
        bar.append(cc(" &f")).append(String.format("%.0f", pct * 100)).append(cc("&7% &8| "))
                .append(cc(phaseTag)).append(immuneTag);
        return bar.toString();
    }

    /** Compact scoreboard line — null when not alive. */
    public String getScoreboardLine() {
        if (boss == null || boss.isDead() || !alive) return null;
        double pct = healthPct();
        String col = pct > P2_THRESHOLD ? cc("&a") : pct > P3_THRESHOLD ? cc("&e") : cc("&c");
        String ph  = currentPhase == Phase.THREE ? "III" : currentPhase == Phase.TWO ? "II" : "I";
        return col + String.format("%.0f%%", pct * 100) + "|" + cc("&7Phase " + ph);
    }

    /** Display name for the scoreboard header line. */
    public String getScoreboardHeaderLine() {
        return tier.colorTag + "&l" + tier.plainName;
    }

    // ── Spawn announcement ─────────────────────────────────────────────────────

    private void broadcastSpawn() {
        String coords = String.format("XYZ &f%.0f %.0f %.0f",
                spawnLoc.getX(), spawnLoc.getY(), spawnLoc.getZ());

        switch (tier) {
            case TIER_1: {
                ApexTheme.announce(
                        tier.colorTag + "&l" + tier.plainName + " &8| &7Warzone",
                        "&8| &7Top 3 damage earn rewards.",
                        "&8| &7" + coords
                );
                for (Player p : Bukkit.getOnlinePlayers()) {
                    TitleUtils.sendTitle(p, cc(tier.colorTag + "&l" + tier.plainName),
                            cc("&7Top damage wins &8| Warzone"), 5, 35, 10);
                    p.playSound(p.getLocation(), Sound.ZOMBIE_WALK, 0.55f, 0.85f);
                }
                break;
            }
            case TIER_2: {
                ApexTheme.announce(
                        tier.colorTag + "&l" + tier.plainName + " &8| &7Warzone",
                        "&8| &7Top 5 damage earn ranked rewards.",
                        "&8| &7Arrow immune for &e30s &8| &7" + coords
                );
                for (Player p : Bukkit.getOnlinePlayers()) {
                    TitleUtils.sendTitle(p, cc(tier.colorTag + "&l" + tier.plainName),
                            cc("&7Top 5 earn rewards &8| Warzone"), 5, 40, 10);
                    p.playSound(p.getLocation(), Sound.WITHER_SPAWN, 0.55f, 0.85f);
                }
                break;
            }
            case TIER_3: {
                BroadcastUtil.frame(
                        tier.colorTag + "&lTHE APEX OVERLORD",
                        "&7Spawned in the Warzone — move now.",
                        "&7Top 5 earn premium rewards + &adeath chest&7.",
                        "&8" + coords
                );
                for (Player p : Bukkit.getOnlinePlayers()) {
                    TitleUtils.sendTitle(p, cc(tier.colorTag + "&lTHE APEX OVERLORD"),
                            cc("&7Warzone &8| &7This is the one"), 5, 55, 12);
                    p.playSound(p.getLocation(), Sound.WITHER_SPAWN, 1.0f, 0.75f);
                }
                break;
            }
        }
    }

    // ── Public accessors ───────────────────────────────────────────────────────

    public boolean      isAlive()               { return alive && boss != null && !boss.isDead(); }
    public Phase        getPhase()              { return currentPhase; }
    public LivingEntity getBoss()               { return boss; }
    public BossTier     getTier()               { return tier; }

    public int getBossHpPercentRounded() {
        if (boss == null || boss.isDead()) return 0;
        return (int) Math.min(100, Math.max(0, Math.round(healthPct() * 100.0)));
    }

    // ── Retarget ───────────────────────────────────────────────────────────────

    private void retargetNearest() {
        Player target = closestPlayer(getNearbyPlayers(radius()));
        if (target != null) ((Creature) boss).setTarget(target);
    }

    private Player currentTarget() {
        Entity target = ((Creature) boss).getTarget();
        return (target instanceof Player) ? (Player) target : null;
    }

    // ── Helpers ────────────────────────────────────────────────────────────────

    private String phaseTitle(Phase phase) {
        switch (phase) {
            case TWO:   return cc(tier.colorTag + "&l" + tier.plainName + " &8| &eII");
            case THREE: return cc(tier.colorTag + "&l" + tier.plainName + " &8| &4III");
            default:    return cc(tier.colorTag + "&l" + tier.plainName + " &8| &aI");
        }
    }

    /** Tier-aware action-bar prefix. */
    private String barBoss(String detail) {
        return cc(tier.colorTag + "&lAPEX &8| " + tier.displayName + " &8| " + detail);
    }

    private String rankLabel(int rank) {
        switch (rank) {
            case 0: return cc("&6&l1st");
            case 1: return cc("&e&l2nd");
            case 2: return cc("&c&l3rd");
            case 3: return cc("&74th");
            case 4: return cc("&75th");
            default: return cc("&7Participant");
        }
    }

    private UUID topContributor() {
        UUID best = null;
        double max = 0;
        for (Map.Entry<UUID, Double> e : contributions.entrySet()) {
            if (e.getValue() > max) { max = e.getValue(); best = e.getKey(); }
        }
        return best;
    }

    private List<Player> getNearbyPlayers(double radius) {
        List<Player> list = new ArrayList<Player>();
        if (boss == null) return list;
        for (Entity e : boss.getNearbyEntities(radius, radius, radius)) {
            if (e instanceof Player) {
                Player p = (Player) e;
                if (p.getGameMode() == GameMode.SURVIVAL || p.getGameMode() == GameMode.ADVENTURE) {
                    list.add(p);
                }
            }
        }
        return list;
    }

    private Player closestPlayer(List<Player> players) {
        if (boss == null || players.isEmpty()) return null;
        Player closest = null;
        double minDist = Double.MAX_VALUE;
        for (Player p : players) {
            double d = p.getLocation().distanceSquared(boss.getLocation());
            if (d < minDist) { minDist = d; closest = p; }
        }
        return closest;
    }

    private Player resolveAttacker(Entity damager) {
        if (damager instanceof Player) return (Player) damager;
        if (damager instanceof Projectile) {
            ProjectileSource shooter = ((Projectile) damager).getShooter();
            if (shooter instanceof Player) return (Player) shooter;
        }
        return null;
    }

    private Entity getEntityByUUID(UUID uid) {
        if (boss == null) return null;
        for (Entity e : boss.getWorld().getEntities()) {
            if (e.getUniqueId().equals(uid)) return e;
        }
        return null;
    }

    private void spawnParticles(Location center, Effect effect, int count, double radius) {
        for (int i = 0; i < count; i++) {
            double dx = ThreadLocalRandom.current().nextDouble(-radius, radius);
            double dz = ThreadLocalRandom.current().nextDouble(-radius, radius);
            center.getWorld().playEffect(center.clone().add(dx, 0.5, dz), effect, 0);
        }
    }

    private void spawnRingParticles(Location center, double radius, int points) {
        for (int i = 0; i < points; i++) {
            double angle = 2 * Math.PI * i / points;
            double x = center.getX() + radius * Math.cos(angle);
            double z = center.getZ() + radius * Math.sin(angle);
            center.getWorld().playEffect(
                    new Location(center.getWorld(), x, center.getY() + 0.1, z),
                    Effect.STEP_SOUND, Material.REDSTONE_BLOCK);
        }
    }

    private void alertNearby(String coloredMessage, double radius) {
        for (Player p : getNearbyPlayers(radius)) TitleUtils.sendActionBar(p, coloredMessage);
    }

    private double currentHealth() {
        if (useVirtualHealth) return virtualHealth;
        return boss != null ? boss.getHealth() : 0.0;
    }

    private double healthPct() {
        return maxHealth <= 0 ? 0 : (currentHealth() / maxHealth);
    }

    private void applyVirtualDamage(double rawDamage, Player attacker) {
        if (!alive || ended || boss == null || boss.isDead()) return;
        double dmg = Math.max(0.0, rawDamage);
        if (dmg <= 0.0) return;

        if (attacker != null) {
            contributions.merge(attacker.getUniqueId(), Math.min(dmg, virtualHealth), Double::sum);
            creditBossQuestDamage(attacker, Math.min(dmg, virtualHealth));
        }

        virtualHealth = Math.max(0.0, virtualHealth - dmg);

        if (tier == BossTier.TIER_3 && enraged) {
            Bukkit.getScheduler().runTaskLater(plugin, new Runnable() {
                @Override public void run() {
                    if (boss != null && !boss.isDead()) {
                        boss.setVelocity(new org.bukkit.util.Vector(0, 0, 0));
                    }
                }
            }, 1L);
        }

        if (virtualHealth <= 0.0) {
            endFromDeath();
            return;
        }

        // Keep visible health synced to the vanilla cap range without killing the entity.
        if (boss != null && !boss.isDead()) {
            double shown = Math.max(1.0, Math.min(displayedMaxHealth, healthPct() * displayedMaxHealth));
            boss.setHealth(shown);
        }
    }

    private static String cc(String s) { return ChatUtil.color(s); }

    /** Hearts of boss damage (same units as PvP DEAL_DAMAGE quests). */
    private void creditBossQuestDamage(Player attacker, double damage) {
        if (attacker == null || damage <= 0) return;
        if (plugin.getCompetitiveQuestManager() == null) return;
        int hearts = (int) (damage / 2.0);
        if (hearts <= 0) return;
        plugin.getCompetitiveQuestManager().addProgress(attacker, gg.theapex.core.quests.QuestType.DEAL_BOSS_DAMAGE, hearts);
    }

    private void awardScaledVanillaXp(Player player, String configPath) {
        int amount = plugin.getConfig().getInt(configPath, 0);
        amount = WeekendRewardBoost.scaleInt(plugin, WeekendRewardBoost.EVENT_CFG, amount);
        VanillaXpUtil.awardFlat(plugin, player, amount);
    }
}
