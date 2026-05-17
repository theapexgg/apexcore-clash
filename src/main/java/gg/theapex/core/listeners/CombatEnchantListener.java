package gg.theapex.core.listeners;

import de.tr7zw.changeme.nbtapi.NBTItem;
import gg.theapex.core.ApexCore;
import gg.theapex.core.enums.ApexEnchant;
import gg.theapex.core.sets.SetBonus;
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
    // Snapshot bow used for each projectile so enchants remain accurate
    // even if shooter swaps hotbar item before arrow lands.
    private final Map<UUID, ItemStack> projectileBowSnapshot = new ConcurrentHashMap<>();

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

    public CombatEnchantListener(ApexCore plugin) {
        this.plugin = plugin;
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
        if (onCooldown(victim, "plasmaprocessing")) return;

        double finalDamage = e.getDamage();

        // ═══════════════════════════════════════════════════════════════════
        // MELEE ENCHANTS
        // ═══════════════════════════════════════════════════════════════════
        if (!isBow) {
            ItemStack weapon = attacker.getItemInHand();
            if (weapon == null || weapon.getType() == Material.AIR) return;

            int weaponDamageBonus = getWeaponDamageBonus(weapon);
            if (weaponDamageBonus > 0) {
                finalDamage *= (1.0 + weaponDamageBonus / 100.0D);
            }

            // ── LIFE LEECH ──────────────────────────────────────────────────
            // Chance: 13%/16%/19% | Heals: 0.5/0.75/1.0 hearts (1.0/1.5/2.0 half-hearts)
            // Cooldown: 1200ms (1.2s) — prevents leech spam
            int leech = getEnchantLevel(weapon, ApexEnchant.LIFE_LEECH);
            if (leech > 0 && !onCooldown(attacker, "leech")) {
                double chance = 0.10 + leech * 0.03;
                if (roll(chance)) {
                    double halfHearts = leech == 1 ? 1.0 : leech == 2 ? 1.5 : 2.0;
                    healSafe(attacker, halfHearts);
                    attacker.playSound(attacker.getLocation(), Sound.ORB_PICKUP, 0.6f, 1.6f);
                    setCooldown(attacker, "leech", 1200);
                }
            }

            // ── PLASMA ─────────────────────────────────────────────────────
            // Chance: 10%/12%/14% | True dmg: 1.0/2.0/3.0 half-hearts
            // NOTE: true damage bypasses armor — kept low to avoid being OP with prot4
            // Cooldown on VICTIM: 4000ms — prevents rapid true-damage stacking
            int plasma = getEnchantLevel(weapon, ApexEnchant.PLASMA);
            if (plasma > 0 && !onCooldown(victim, "plasma")) {
                double chance = 0.08 + plasma * 0.02;
                if (roll(chance)) {
                    double trueDmg = plasma == 1 ? 1.0 : plasma == 2 ? 2.0 : 3.0;
                    setCooldown(victim, "plasmaprocessing", 100);
                    victim.damage(trueDmg, attacker);
                    victim.getWorld().spigot().playEffect(
                            victim.getLocation().add(0, 1.2, 0),
                            Effect.WITCH_MAGIC, 0, 0, 0.4f, 0.4f, 0.4f, 0.1f, 20, 30);
                    victim.getWorld().playSound(victim.getLocation(), Sound.FIZZ, 0.7f, 0.4f);
                    setCooldown(victim, "plasma", 4000);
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
            // Flat bonus: +1.5/3.0/4.5 half-hearts
            // Balanced: Execute T3 = +2.25 hearts max. Strong but victim is almost dead anyway.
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
                    finalDamage = calculateDistanceBasedDamage(attacker, victim, finalDamage);
                    fakeLightning(victim.getLocation());

                    int blindTicks = thunder * 20;
                    victim.addPotionEffect(new PotionEffect(PotionEffectType.BLINDNESS, blindTicks, 0, true));

                    setCooldown(victim, "thunder", 8000);
                }
            }

            // ── COMBO ───────────────────────────────────────────────────────
            // Activates on 4th+ consecutive hit vs same target (2s window)
            // Bonus: +0.5/1.0/1.5 per hit above 3-hit chain
            // Hard cap: +1.5/3.0/4.5 total (3x bonus per tier level)
            // Cooldown on chain reset: 2000ms window between hits
            int comboLevel = getEnchantLevel(weapon, ApexEnchant.COMBO);
            if (comboLevel > 0) {
                UUID attackerUUID = attacker.getUniqueId();
                UUID victimUUID   = victim.getUniqueId();
                long now = System.currentTimeMillis();

                ComboTracker combo = combos.get(attackerUUID);
                if (combo == null || !combo.target.equals(victimUUID) || now - combo.lastHit > 2000) {
                    combos.put(attackerUUID, new ComboTracker(victimUUID, now));
                } else {
                    combo.hits++;
                    combo.lastHit = now;

                    if (combo.hits >= 4) {
                        double bonusPerHit = comboLevel * 0.5;
                        double totalBonus  = Math.min((combo.hits - 3) * bonusPerHit, comboLevel * 1.75);

                        finalDamage += totalBonus;
                        attacker.sendMessage(ChatColor.GOLD + ChatColor.BOLD.toString()
                                + "COMBO x" + combo.hits + " " + ChatColor.YELLOW
                                + String.format("+%.1f", totalBonus));
                    }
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

        // ═══════════════════════════════════════════════════════════════════
        // ARMOR / DEFENSIVE ENCHANTS — checked on VICTIM
        // ═══════════════════════════════════════════════════════════════════

        // ── SET: incoming damage reduction (Aether / Oblivion / Immortal DR half) ─
        // Ward enchant removed in Season 2 — damage reduction now only from set bonuses.
        SetBonus victimArmorSet = plugin.getSetBonusManager().getActiveSet(victim);
        if (victimArmorSet != null) {
            SetBonus.SetType vt = victimArmorSet.getType();
            if (vt == SetBonus.SetType.PVP_TAKEN_REDUCTION || vt == SetBonus.SetType.PVP_TUNING_MIRROR) {
                double m = Math.min(plugin.getSetBonusManager().getEffectiveMultiplier(victim), 0.45);
                finalDamage *= (1.0 - m);
            }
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
            if (type == SetBonus.SetType.PVP_DAMAGE || type == SetBonus.SetType.PVP_DAMAGE_COINS) {
                finalDamage *= (1.0 + plugin.getSetBonusManager().getEffectiveMultiplier(attacker));
            } else if (type == SetBonus.SetType.PVP_TUNING_MIRROR) {
                finalDamage *= (1.0 + Math.min(plugin.getSetBonusManager().getEffectiveMultiplier(attacker), 0.45));
            }
        }

        // Prestige scaling: +1.0 damage per 100 profile levels.
        finalDamage += plugin.getPlayerDataManager().getPrestigeDamageBonus(attacker);

        // Always write finalDamage back — previously was inside the set-bonus block only
        e.setDamage(finalDamage);
    }

    private void fakeLightning(Location location) {
        EntityLightning lightning = new EntityLightning(
                ((CraftWorld) location.getWorld()).getHandle(),
                location.getX(),
                location.getY(),
                location.getZ(),
                true
        );

        PacketPlayOutSpawnEntityWeather packet = new PacketPlayOutSpawnEntityWeather(lightning);

        for (Player viewer : Bukkit.getOnlinePlayers()) {
            if (viewer.getLocation().distance(location) > 30) continue;

            ((CraftPlayer) viewer).getHandle().playerConnection.sendPacket(packet);
        }

        location.getWorld().playSound(location, Sound.AMBIENCE_THUNDER, 1f, 1f);
    }

    private double calculateDistanceBasedDamage(Player attacker, Player victim, double baseDamage) {
        double distance = attacker.getLocation().distance(victim.getLocation());

        if (distance >= 5) {
            distance = 4;
        }

        return baseDamage * ((distance < 2 ? 1 : 0) + (distance / 2) * 2);
    }

    private int getWeaponDamageBonus(ItemStack weapon) {
        try {
            NBTItem nbt = new NBTItem(weapon);
            if (nbt.hasKey("apex_pvp_damage_bonus")) {
                int bonus = nbt.getInteger("apex_pvp_damage_bonus");
                if (bonus > 0 && bonus <= 100) return bonus;
            }
        } catch (Throwable ignored) {}

        if (!weapon.hasItemMeta() || !weapon.getItemMeta().hasLore()) return 0;
        for (String line : weapon.getItemMeta().getLore()) {
            String stripped = ChatColor.stripColor(line);
            if (stripped == null || (!stripped.contains("PvP Damage") && !stripped.contains("Damage Increase"))) continue;
            try {
                String digits = stripped.replaceAll(".*?(\\d+)%.*", "$1");
                int bonus = Integer.parseInt(digits);
                return (bonus > 0 && bonus <= 100) ? bonus : 0;
            } catch (Exception ignored) {
                return 0;
            }
        }
        return 0;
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
                if (suffix.isEmpty() || suffix.equals("I"))   return 1;
                if (suffix.equals("II"))  return 2;
                if (suffix.equals("III")) return 3;
                try { return Integer.parseInt(suffix); } catch (NumberFormatException ignored) {}
                return 1;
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
        for (ItemStack piece : p.getInventory().getArmorContents()) {
            if (getEnchantLevel(piece, enchant) == 0) return false;
        }
        return true;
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
        cooldowns.keySet().removeIf(key -> key.startsWith(uuid.toString()));
    }

    public void shutdown() {
        cooldowns.clear();
        combos.clear();
        projectileBowSnapshot.clear();
    }
}
