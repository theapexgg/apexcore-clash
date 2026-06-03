package gg.theapex.core.classes;

import com.sk89q.worldguard.bukkit.WorldGuardPlugin;
import com.sk89q.worldguard.protection.ApplicableRegionSet;
import com.sk89q.worldguard.protection.managers.RegionManager;
import com.sk89q.worldguard.protection.regions.ProtectedRegion;
import gg.theapex.core.ApexCore;
import gg.theapex.core.data.Clan;
import gg.theapex.core.utils.TitleUtils;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.Effect;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.scheduler.BukkitTask;

import java.util.*;

public class BardManager {

    private final ApexCore plugin;

    private final Set<UUID> activeBards = new HashSet<>();
    private final Map<UUID, Float> bardEnergy = new HashMap<>();
    private final Map<UUID, Long> globalCooldown = new HashMap<>();
    private final Map<UUID, Map<PotionEffectType, BukkitTask>> activeRestorationTasks = new HashMap<>();

    // PERFORMANCE FIX: Cache bard status to avoid expensive lore checks every second
    private final Map<UUID, Boolean> bardStatusCache = new java.util.concurrent.ConcurrentHashMap<>();
    private final Map<UUID, Integer> armorHashCache = new java.util.concurrent.ConcurrentHashMap<>();

    // Settings
    private final double MAX_ENERGY = 100.0;
    private final double ENERGY_PER_SEC = 1.5;
    private final int EFFECT_RANGE = 20;

    private static final int PASSIVE_RESISTANCE_AMPLIFIER = 0; // Resistance I
    private static final int PASSIVE_SPEED_AMPLIFIER = 1;      // Speed II
    // Refreshed by the energy task (every 20 ticks). We use a short, finite duration instead of
    // Integer.MAX_VALUE: near-infinite Speed potions cause movement anticheats (Karhu Speed(A))
    // to false-flag legit Bard speed. A regularly-refreshed finite effect reads as a normal potion.
    private static final int PASSIVE_DURATION_TICKS = 60; // 3s, topped up every 1s
    private static final String PREBUILT_ENERGY_PREFIX = ChatColor.translateAlternateColorCodes('&', "&e&lBARD &8» &f");

    public BardManager(ApexCore plugin) {
        this.plugin = plugin;
        startEnergyTask();
    }

    /**
     * Periodic check to toggle Bard state based on Armor.
     * Runs frequently, so logic must be efficient.
     */
    public void checkBardStatus(Player p) {
        if (p == null) return;
        UUID uuid = p.getUniqueId();

        boolean wasBard = activeBards.contains(uuid);
        boolean isNowBard = isBard(p);

        if (isNowBard && !wasBard) {
            // --- ENABLE BARD ---
            activeBards.add(uuid);
            bardEnergy.put(uuid, 0f);
            applyPassiveEffects(p);
            p.sendMessage(ChatColor.translateAlternateColorCodes('&', "&e&lBARD &8» &aBard mode activated! Energy regenerating..."));

            // UPDATE NAMETAG: Clan + Bard Suffix
            if (plugin.getClanManager() != null) {
                // Assuming ClanManager and NametagHook exist based on original file
                // Clan clan = plugin.getClanManager().getClanByPlayer(p);
                // NametagHook.update(p, clan, " §8[§eBard§8]");
            }

        } else if (!isNowBard && wasBard) {
            // --- DISABLE BARD ---
            disableBard(p);
        }
    }

    /**
     * Returns true if this player is currently an active Bard.
     * Used by PetManager to decide whether to restore passives after pet expires.
     */
    public boolean isActiveBard(Player p) {
        return activeBards.contains(p.getUniqueId());
    }

    /**
     * Returns the Bard passive amplifier for a given effect type, or -1 if
     * this effect type has no Bard passive (meaning no restoration needed).
     *
     * SPEED    → amplifier 1  (Speed II)
     * DAMAGE_RESISTANCE → amplifier 0 (Resistance I)
     * anything else → -1 (no passive)
     */
    public int getBardPassiveAmplifier(PotionEffectType type) {
        if (type.equals(PotionEffectType.SPEED))              return PASSIVE_SPEED_AMPLIFIER;
        if (type.equals(PotionEffectType.DAMAGE_RESISTANCE))  return PASSIVE_RESISTANCE_AMPLIFIER;
        return -1;
    }

    private void disableBard(Player p) {
        if (p == null) return;
        UUID uuid = p.getUniqueId();

        activeBards.remove(uuid);
        bardEnergy.remove(uuid);
        globalCooldown.remove(uuid);
        cancelAllRestorationTasks(uuid);
        removePassiveEffects(p);
        TitleUtils.sendActionBar(p, "");

        // PERFORMANCE: Clear cache
        invalidateCache(uuid);

        p.sendMessage(ChatColor.translateAlternateColorCodes('&', "&e&lBARD &8» &cBard mode deactivated."));

        // RESET NAMETAG: Clan Only (Remove Suffix)
        if (plugin.getClanManager() != null) {
            // Clan clan = plugin.getClanManager().getClanByPlayer(p);
            // NametagHook.update(p, clan, null);
        }
    }

    public boolean isBard(Player p) {
        UUID uuid = p.getUniqueId();
        ItemStack[] armor = p.getInventory().getArmorContents();

        // Safety check for armor array size (standard Bukkit is 4)
        if (armor == null || armor.length < 4) {
            bardStatusCache.put(uuid, false);
            return false;
        }

        // PERFORMANCE: Check if armor changed using hash
        int currentHash = calculateArmorHash(armor);
        Integer cachedHash = armorHashCache.get(uuid);

        if (cachedHash != null && cachedHash == currentHash) {
            // Armor unchanged, return cached result
            return bardStatusCache.getOrDefault(uuid, false);
        }

        // Armor changed or first check - perform full validation
        boolean result = isBardArmor(armor);

        // Update caches
        bardStatusCache.put(uuid, result);
        armorHashCache.put(uuid, currentHash);

        return result;
    }

    /**
     * Fast armor hash calculation (avoids expensive deep equality checks)
     */
    private int calculateArmorHash(ItemStack[] armor) {
        int hash = 0;
        for (ItemStack piece : armor) {
            if (piece != null) {
                hash = 31 * hash + piece.getType().ordinal();
                hash = 31 * hash + (piece.hasItemMeta() ? piece.getItemMeta().hashCode() : 0);
            }
        }
        return hash;
    }

    /**
     * Full armor validation (expensive, only called when armor changes)
     */
    private boolean isBardArmor(ItemStack[] armor) {
        for (ItemStack piece : armor) {
            if (piece == null) return false;

            // 1. Strict Material Check
            Material type = piece.getType();
            if (type != Material.IRON_HELMET && type != Material.IRON_CHESTPLATE &&
                    type != Material.IRON_LEGGINGS && type != Material.IRON_BOOTS) {
                return false;
            }

            // 2. Strict Meta Check
            if (!piece.hasItemMeta() || !piece.getItemMeta().hasLore()) return false;

            // 3. Lore Check
            boolean hasBardLore = false;
            for (String line : piece.getItemMeta().getLore()) {
                if (line.contains("Bard Class") || ChatColor.stripColor(line).contains("Class Set")) {
                    hasBardLore = true;
                    break;
                }
            }

            if (!hasBardLore) return false;
        }

        return true;
    }

    /**
     * Call this when a player's armor changes (e.g., in InventoryClickEvent for armor slots)
     */
    public void invalidateCache(UUID uuid) {
        bardStatusCache.remove(uuid);
        armorHashCache.remove(uuid);
    }

    public float getEnergy(Player p) {
        return bardEnergy.getOrDefault(p.getUniqueId(), 0f);
    }

    public void setEnergy(Player p, float amount) {
        bardEnergy.put(p.getUniqueId(), Math.min(amount, (float) MAX_ENERGY));
    }

    // --- PASSIVES ---

    private void applyPassiveEffects(Player p) {
        applyPassiveEffect(p, PotionEffectType.DAMAGE_RESISTANCE, PASSIVE_RESISTANCE_AMPLIFIER);
        applyPassiveEffect(p, PotionEffectType.SPEED, PASSIVE_SPEED_AMPLIFIER);
    }

    /**
     * Re-applies Bard passives (anticheat-safe finite durations) if the player is an active Bard.
     * Used by external systems (e.g. pets) to restore the passive after a temporary effect ends,
     * without resorting to Integer.MAX_VALUE potions.
     */
    public void refreshPassives(Player p) {
        if (p != null && isActiveBard(p)) {
            applyPassiveEffects(p);
        }
    }

    /**
     * Tops up a Bard passive using a short finite duration (anticheat-safe). Won't clobber a
     * stronger effect, and skips the re-apply while plenty of time remains so we don't spam
     * potion packets each tick.
     */
    private void applyPassiveEffect(Player p, PotionEffectType type, int amplifier) {
        for (PotionEffect pe : p.getActivePotionEffects()) {
            if (!pe.getType().equals(type)) continue;
            if (pe.getAmplifier() > amplifier) return; // stronger effect active — leave it
            if (pe.getAmplifier() == amplifier && pe.getDuration() > PASSIVE_DURATION_TICKS / 2) return;
            break;
        }
        p.addPotionEffect(new PotionEffect(type, PASSIVE_DURATION_TICKS, amplifier, true, false), true);
    }

    private void removePassiveEffects(Player p) {
        if (p == null) return;
        p.removePotionEffect(PotionEffectType.DAMAGE_RESISTANCE);
        p.removePotionEffect(PotionEffectType.SPEED);
    }

    // --- ITEM USE ---

    /**
     * Checks if the player is in a region with "box" in the ID.
     */
    private boolean isInBoxRegion(Player p) {
        WorldGuardPlugin wg = (WorldGuardPlugin) Bukkit.getPluginManager().getPlugin("WorldGuard");
        if (wg == null) return false;

        RegionManager regionManager = wg.getRegionManager(p.getWorld());
        if (regionManager == null) return false;

        ApplicableRegionSet set = regionManager.getApplicableRegions(p.getLocation());
        for (ProtectedRegion region : set) {
            String id = region.getId().toLowerCase();
            if (id.equals("box") || id.contains("box")) {
                return true;
            }
        }
        return false;
    }

    public boolean useBardItem(Player bard, ItemStack item) {
        if (!isBard(bard)) {
            bard.sendMessage(ChatColor.RED + "You must be equipped with Bard Armor to use this.");
            return false;
        }

        // 1. REGION CHECK (Source)
        if (isInBoxRegion(bard)) {
            bard.sendMessage(ChatColor.RED + "You cannot use Bard items while in this region.");
            return false;
        }

        UUID uuid = bard.getUniqueId();
        long now = System.currentTimeMillis();

        if (globalCooldown.containsKey(uuid) && globalCooldown.get(uuid) > now) {
            bard.sendMessage(ChatColor.RED + "Bard is on cooldown.");
            return false;
        }

        BardEffect effect = getEffectByItem(item.getType(), bard);
        if (effect == null) return false;

        float currentEnergy = getEnergy(bard);
        if (currentEnergy < effect.energyCost) {
            bard.sendMessage(ChatColor.RED + "Not enough energy! Need " + (int) effect.energyCost + ".");
            return false;
        }

        setEnergy(bard, currentEnergy - effect.energyCost);
        globalCooldown.put(uuid, now + 1500);

        // Self
        applyRestorableEffect(bard, effect);
        bard.getWorld().playSound(bard.getLocation(), Sound.NOTE_PLING, 1f, 2.0f);

        // Teammates
        int teammatesBuffed = 0;
        for (Entity e : bard.getNearbyEntities(EFFECT_RANGE, EFFECT_RANGE, EFFECT_RANGE)) {
            if (e instanceof Player) {
                Player target = (Player) e;

                // 2. REGION CHECK (Target)
                // Skip teammates inside box regions
                if (isInBoxRegion(target)) {
                    continue;
                }

                if (isTeammate(bard, target)) {
                    applyRestorableEffect(target, effect);
                    target.sendMessage(ChatColor.translateAlternateColorCodes('&', "&e&lBARD &8» &7Received &f" + effect.name + " &7from &f" + bard.getName()));
                    target.getWorld().playEffect(target.getEyeLocation(), Effect.HEART, 1);
                    teammatesBuffed++;
                }
            }
        }

        bard.sendMessage(ChatColor.translateAlternateColorCodes('&', "&e&lBARD &8» &7Used &6" + effect.name + "&7! Buffed &f" + teammatesBuffed + " &7allies."));

        if (item.getAmount() > 1) {
            item.setAmount(item.getAmount() - 1);
        } else {
            bard.setItemInHand(new ItemStack(Material.AIR));
        }

        return true;
    }

    private void applyRestorableEffect(Player p, BardEffect bardEffect) {
        UUID uuid = p.getUniqueId();
        PotionEffectType type = bardEffect.type;

        if (activeRestorationTasks.containsKey(uuid) && activeRestorationTasks.get(uuid).containsKey(type)) {
            activeRestorationTasks.get(uuid).get(type).cancel();
            activeRestorationTasks.get(uuid).remove(type);
        }

        PotionEffect previousEffect = null;
        for (PotionEffect active : p.getActivePotionEffects()) {
            if (active.getType().equals(type)) {
                previousEffect = active;
                break;
            }
        }

        p.addPotionEffect(new PotionEffect(type, bardEffect.durationTicks, bardEffect.amplifier), true);

        if (previousEffect != null) {
            final PotionEffect effectToRestore = previousEffect;
            final long startTime = System.currentTimeMillis();

            BukkitTask task = new BukkitRunnable() {
                @Override
                public void run() {
                    if (activeRestorationTasks.containsKey(uuid)) {
                        activeRestorationTasks.get(uuid).remove(type);
                    }

                    if (!p.isOnline()) return;

                    long activeDurationMillis = (bardEffect.durationTicks / 20) * 1000L;
                    int newDuration;

                    if (effectToRestore.getDuration() > 32000) { // Infinite check
                        newDuration = Integer.MAX_VALUE;
                    } else {
                        int ticksPassed = (int) ((System.currentTimeMillis() - startTime) / 50);
                        newDuration = effectToRestore.getDuration() - ticksPassed;
                    }

                    if (newDuration > 20) {
                        p.removePotionEffect(type);
                        p.addPotionEffect(new PotionEffect(type, newDuration, effectToRestore.getAmplifier(), effectToRestore.isAmbient(), effectToRestore.hasParticles()));
                    }
                }
            }.runTaskLater(plugin, bardEffect.durationTicks + 2);

            activeRestorationTasks.computeIfAbsent(uuid, k -> new HashMap<>()).put(type, task);
        }
    }

    private void cancelAllRestorationTasks(UUID uuid) {
        if (activeRestorationTasks.containsKey(uuid)) {
            for (BukkitTask task : activeRestorationTasks.get(uuid).values()) {
                task.cancel();
            }
            activeRestorationTasks.remove(uuid);
        }
    }

    private boolean isTeammate(Player p1, Player p2) {
        if (p1.equals(p2)) return true;

        // Assuming ClanManager integration based on original file context
        if (plugin.getClanManager() != null) {
            Clan c1 = plugin.getClanManager().getClanByPlayer(p1);
            Clan c2 = plugin.getClanManager().getClanByPlayer(p2);
            return c1 != null && c1.equals(c2);
        }

        return false;
    }

    private BardEffect getEffectByItem(Material mat, Player bard) {
        int strengthLevel = 1;
        int speedLevel = 1;
        int jumpLevel = 1;

        if (plugin.getClanManager() != null) {
             Clan clan = plugin.getClanManager().getClanByPlayer(bard);
            if (clan != null) {
                 strengthLevel = clan.getBardStrengthLevel();
                 speedLevel = clan.getBardSpeedLevel();
                 jumpLevel = clan.getBardJumpLevel();
             }
        }

        switch (mat) {
            case SUGAR:
                // Speed: Base 6s + 3s/lvl (affected by speed upgrade)
                int speedDuration = 120 + ((speedLevel - 1) * 60);
                return new BardEffect("Speed III", PotionEffectType.SPEED, speedDuration, 2, 25);
            case BLAZE_POWDER:
                // Strength: Base 5s + 1s/lvl (affected by strength upgrade)
                int strengthDuration = 100 + ((strengthLevel - 1) * 20);
                return new BardEffect("Strength II", PotionEffectType.INCREASE_DAMAGE, strengthDuration, 1, 50);
            case FEATHER:
                // Jump: Base 5s + 3s/lvl (affected by jump upgrade)
                int jumpDuration = 100 + ((jumpLevel - 1) * 60);
                return new BardEffect("Jump VII", PotionEffectType.JUMP, jumpDuration, 6, 20);
            case IRON_INGOT:
                return new BardEffect("Resistance III", PotionEffectType.DAMAGE_RESISTANCE, 80, 2, 35);
            default:
                return null;
        }
    }

    private void startEnergyTask() {
        new BukkitRunnable() {
            @Override
            public void run() {
                long now = System.currentTimeMillis();
                for (Player p : Bukkit.getOnlinePlayers()) {
                    checkBardStatus(p);
                }

                for (UUID uuid : new ArrayList<>(activeBards)) {
                    Player p = Bukkit.getPlayer(uuid);

                    if (p != null && p.isOnline() && isBard(p)) {
                        applyPassiveEffects(p); // top up finite passive durations (anticheat-safe)
                        updateBardEnergy(p, now);
                    } else {
                        // Cleanup invalid bards (desync/offline/armor removed)
                        if (p != null && p.isOnline()) {
                            disableBard(p);
                        } else {
                            // Offline cleanup (Just remove from memory)
                            activeBards.remove(uuid);
                            bardEnergy.remove(uuid);
                            globalCooldown.remove(uuid);
                            cancelAllRestorationTasks(uuid);
                        }
                    }
                }

                // Cleanup old cooldowns
                globalCooldown.entrySet().removeIf(entry -> entry.getValue() < now);
            }
        }.runTaskTimer(plugin, 20L, 20L);
    }

    private void updateBardEnergy(Player p, long now) {
        float current = getEnergy(p);
        float newEnergy = (float) Math.min(MAX_ENERGY, current + ENERGY_PER_SEC);
        setEnergy(p, newEnergy);

        int percentage = (int) ((newEnergy / MAX_ENERGY) * 100);
        String bar = getProgressBar(newEnergy, MAX_ENERGY);
        String actionBar = PREBUILT_ENERGY_PREFIX + bar + ChatColor.GRAY + " &8[" + "&f" + percentage + "%" + "&8]";

        TitleUtils.sendActionBar(p, actionBar);
    }

    private String getProgressBar(double current, double max) {
        int totalBars = 15;
        int filledBars = (int) ((current / max) * totalBars);
        StringBuilder sb = new StringBuilder(ChatColor.GRAY + "[");

        for (int i = 0; i < totalBars; i++) {
            if (i < filledBars) sb.append(ChatColor.GREEN + "|");
            else sb.append(ChatColor.RED + "|");
        }

        sb.append(ChatColor.GRAY + "]");
        return sb.toString();
    }

    private static class BardEffect {
        String name;
        PotionEffectType type;
        int durationTicks, amplifier, energyCost;

        BardEffect(String n, PotionEffectType t, int d, int a, int e) {
            name = n;
            type = t;
            durationTicks = d;
            amplifier = a;
            energyCost = e;
        }
    }
}
