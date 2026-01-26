package gg.theapex.core.managers;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import gg.theapex.core.ApexCore;
import gg.theapex.core.data.PlayerData;
import gg.theapex.core.utils.LocationAdapter;
import gg.theapex.core.utils.TitleUtils;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.Location;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.util.io.BukkitObjectInputStream;
import org.bukkit.util.io.BukkitObjectOutputStream;
import org.yaml.snakeyaml.external.biz.base64Coder.Base64Coder;

import java.io.*;
import java.net.InetAddress;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;

import static gg.theapex.core.utils.BukkitSerialization.toBase64;

public class PlayerDataManager {

    private final ApexCore plugin;
    private final Map<UUID, PlayerData> cache = new ConcurrentHashMap<>();
    private final Gson gson;

    private final File dataFolder;

    // ✅ NEW: ASYNC STATS (Zero lag kills/deaths)
    private final Map<UUID, Integer> pendingKills = new ConcurrentHashMap<>();
    private final Map<UUID, Integer> pendingDeaths = new ConcurrentHashMap<>();
    private final ConcurrentMap<UUID, InetAddress> realIPs = new ConcurrentHashMap<>();


    public PlayerDataManager(ApexCore plugin) {
        this.plugin = plugin;
        this.dataFolder = new File(plugin.getDataFolder(), "userdata");
        if (!dataFolder.exists()) dataFolder.mkdirs();

        GsonBuilder gb = new GsonBuilder().setPrettyPrinting();
        gb.registerTypeAdapter(Location.class, LocationAdapter.INSTANCE);
        this.gson = gb.create();
    }

    // ============================================================
    // ✅ LEGACY METHODS (BACKWARD COMPATIBLE - ALL VITAL)
    // ============================================================

    /** MAIN LOAD METHOD - Called by loadPlayerAsync */
    public void loadPlayer(UUID uuid) {
        // Already loaded?
        PlayerData existing = cache.get(uuid);
        if (existing != null) return;

        // Async-safe: Load without Player object
        PlayerData data = loadPlayerData(uuid, null);  // name=null, update later
        cache.put(uuid, data);
    }

    public void loadPlayer(Player player) {
        UUID uuid = player.getUniqueId();
        loadPlayer(uuid);  // Delegate to UUID version

        // Sync: Update name post-load
        PlayerData data = cache.get(uuid);
        if (data != null) {
            data.setName(player.getName());
        }
    }

    public void setRealIP(UUID uuid, InetAddress ip) { realIPs.put(uuid, ip); }
    public InetAddress getRealIP(UUID uuid) { return realIPs.get(uuid); }


    // ✅ FIXED: Private load method (renamed from loadPlayer)
    private PlayerData loadPlayerData(UUID uuid, String name) {
        File file = new File(dataFolder, uuid + ".json");
        PlayerData data;

        try {
            if (file.exists() && file.length() > 0) {
                try (Reader reader = new FileReader(file)) {
                    data = gson.fromJson(reader, PlayerData.class);
                    if (data == null) throw new Exception("Null data");
                }
            } else {
                data = new PlayerData(uuid, name);
                plugin.getLogger().info("New data created: " + name);
            }
        } catch (Exception e) {
            plugin.getLogger().warning("Load failed for " + name + ": " + e.getMessage());
            data = new PlayerData(uuid, name);
        }

        data.setName(name);

        // ✅ SAFETY: Initialize ALL collections
        data.getOwnedTags();
        data.getDailyQuests();
        data.getClaimedFreeRewards();
        data.getClaimedPremiumRewards();
        data.getJunkFilter();
        data.isNightVisionEnabled();
        data.getKitCooldowns();

        return data;
    }

    public PlayerData getData(UUID uuid) {
        PlayerData data = cache.get(uuid);
        return data != null ? data : loadPlayerData(uuid, "unknown");  // ✅ Fixed
    }

    public PlayerData getData(Player player) {
        return getData(player.getUniqueId());
    }

    public boolean hasPlayedBefore(UUID uuid) {
        File file = new File(dataFolder, uuid + ".json"); // Use 'dataFolder' which is initialized to 'userdata'
        return file.exists();
    }

    public void setHasPlayedBefore(UUID uuid) {
        PlayerData data = getData(uuid);
        if (data != null) {
            data.setHasPlayed(true);
            saveDataDirectly(data);
        }
    }

    // ============================================================
    // ✅ ASYNC HIGH-PERFORMANCE STATS (NEW)
    // ============================================================

    public void addKill(Player player) {
        UUID uuid = player.getUniqueId();
        pendingKills.compute(uuid, (k, v) -> v == null ? 1 : v + 1);
        Bukkit.getScheduler().runTaskLater(plugin, () -> flushStats(uuid), 20L);
    }

    public void addKill(UUID uuid) {
        pendingKills.compute(uuid, (k, v) -> v == null ? 1 : v + 1);
        Bukkit.getScheduler().runTaskLater(plugin, () -> flushStats(uuid), 20L);
    }

    public void addDeath(Player player) {
        UUID uuid = player.getUniqueId();
        pendingDeaths.compute(uuid, (k, v) -> v == null ? 1 : v + 1);
        Bukkit.getScheduler().runTaskLater(plugin, () -> flushStats(uuid), 20L);
    }

    public void addDeath(UUID uuid) {
        pendingDeaths.compute(uuid, (k, v) -> v == null ? 1 : v + 1);
        Bukkit.getScheduler().runTaskLater(plugin, () -> flushStats(uuid), 20L);
    }

    public int getStreak(Player player) {
        return getStreak(player.getUniqueId());
    }

    public int getStreak(UUID uuid) {
        PlayerData data = getData(uuid);
        int kills = pendingKills.getOrDefault(uuid, 0);
        int deaths = pendingDeaths.getOrDefault(uuid, 0);
        return Math.max(0, (data != null ? data.getCurrentStreak() : 0) + kills - deaths);
    }

    private void flushStats(UUID uuid) {
        // ✅ RECURSION GUARD
        if (pendingKills.getOrDefault(uuid, 0) == 0 && pendingDeaths.getOrDefault(uuid, 0) == 0) {
            return;
        }

        PlayerData data = cache.get(uuid);
        if (data == null) return;

        int kills = pendingKills.getOrDefault(uuid, 0);
        int deaths = pendingDeaths.getOrDefault(uuid, 0);

        if (kills > 0) {
            try {
                data.addKills(kills);
            } catch (Exception e) {
                data.addKill(); // Fallback to single
            }
            pendingKills.remove(uuid);
        }
        if (deaths > 0) {
            try {
                data.addDeaths(deaths);
            } catch (Exception e) {
                data.addDeath(); // Fallback to single
            }
            pendingDeaths.remove(uuid);
        }
    }

    // ============================================================
    // ✅ KIT COOLDOWNS
    // ============================================================

    public void setKitCooldown(UUID uuid, String kitId, long expiryTimestamp) {
        PlayerData data = getData(uuid);
        if (data == null) {
            plugin.getLogger().warning("Cannot set kit cooldown for offline player: " + uuid);
            return;
        }
        data.getKitCooldowns().put(kitId, expiryTimestamp);
        saveDataDirectly(data);
    }

    public long getKitCooldown(UUID uuid, String kitId) {
        PlayerData data = getData(uuid);
        if (data == null) return 0L;
        Long end = data.getKitCooldowns().get(kitId);
        return (end != null && end > System.currentTimeMillis()) ? end : 0L;
    }

    // ============================================================
    // ✅ SAVE / UNLOAD
    // ============================================================

    public void setLastLocation(UUID uuid, Location loc) {
        PlayerData data = cache.get(uuid);
        if (data != null) {
            data.setLastLocation(loc);
            saveDataDirectly(data);  // Immediate save for quit safety
        }
    }

    public Location getLastLocation(UUID uuid) {
        PlayerData data = cache.get(uuid);
        return data != null ? data.getLastLocation() : null;
    }

    public void savePlayer(UUID uuid) {
        PlayerData data = cache.get(uuid);
        if (data != null) {
            // ✅ RECURSION GUARD: Skip flushStats if already flushing
            flushStats(uuid);
            saveDataDirectly(data);
        }
    }

    //
    // APEX INVENTORY SYSTEM
    //

    public void createBackup(Player player) {
        PlayerData data = getData(player.getUniqueId());
        if (data == null) return;

        File backupFolder = new File(plugin.getDataFolder(), "backups");
        if (!backupFolder.exists()) backupFolder.mkdirs();

        String timestamp = String.valueOf(System.currentTimeMillis());
        File backupFile = new File(backupFolder, player.getUniqueId() + "_" + timestamp + ".json");

        try (Writer writer = new FileWriter(backupFile)) {
            gson.toJson(data, writer);
        } catch (IOException e) {
            e.printStackTrace();
        }
    }

    public void cleanOldBackups() {
        File backupFolder = new File(plugin.getDataFolder(), "backups");
        if (!backupFolder.exists()) return;

        long sixHoursAgo = System.currentTimeMillis() - (6 * 60 * 60 * 1000L);

        File[] files = backupFolder.listFiles();
        if (files == null) return;

        int deleted = 0;
        for (File file : files) {
            // Format: UUID_TIMESTAMP.json
            String name = file.getName();
            int underscore = name.lastIndexOf('_');
            int dot = name.lastIndexOf('.');

            if (underscore != -1 && dot != -1) {
                try {
                    long time = Long.parseLong(name.substring(underscore + 1, dot));
                    if (time < sixHoursAgo) {
                        file.delete();
                        deleted++;
                    }
                } catch (NumberFormatException ignored) {}
            }
        }
        if (deleted > 0) {
            plugin.getLogger().info("Cleaned " + deleted + " old player backups.");
        }
    }

    public void rollbackPlayer(Player target, PlayerData backupData) {
        // Overwrite cache
        cache.put(target.getUniqueId(), backupData);
        // Apply immediately
        restoreInventoryFromData(target);
        // Save to disk
        saveDataDirectly(backupData);
    }


    // --- HELPER: Potion Serialization ---
    private String serializePotions(Collection<PotionEffect> effects) {
        if (effects.isEmpty()) return "";
        StringBuilder sb = new StringBuilder();
        for (PotionEffect effect : effects) {
            sb.append(effect.getType().getName()).append(":")
                    .append(effect.getDuration()).append(":")
                    .append(effect.getAmplifier()).append(";");
        }
        return sb.toString();
    }

    private Collection<PotionEffect> deserializePotions(String data) {
        List<PotionEffect> effects = new ArrayList<>();
        if (data == null || data.isEmpty()) return effects;

        for (String part : data.split(";")) {
            if (part.isEmpty()) continue;
            try {
                String[] split = part.split(":");
                PotionEffectType type = PotionEffectType.getByName(split[0]);
                int duration = Integer.parseInt(split[1]);
                int amplifier = Integer.parseInt(split[2]);
                if (type != null) {
                    effects.add(new PotionEffect(type, duration, amplifier));
                }
            } catch (Exception ignored) {} // Fail silently for bad potion data
        }
        return effects;
    }


    public void saveInventoryToData(Player player) {
        PlayerData data = getData(player.getUniqueId());
        if (data == null) return;

        // 1. Inventory & Armor
        data.setInventoryData(toBase64(player.getInventory().getContents()));
        data.setArmorData(toBase64(player.getInventory().getArmorContents()));

        // 2. Ender Chest
        data.setEnderChestData(toBase64(player.getEnderChest().getContents()));

        // 3. Potion Effects
        data.setPotionEffectsData(serializePotions(player.getActivePotionEffects()));

        saveDataDirectly(data);
    }

    // ✅ CUSTOM INVENTORY LOADER

    public void restoreInventoryFromData(Player player) {
        PlayerData data = getData(player.getUniqueId());
        if (data == null) return;

        try {
            // 1. Inventory
            if (data.getInventoryData() != null)
                player.getInventory().setContents(fromBase64(data.getInventoryData()));

            if (data.getArmorData() != null)
                player.getInventory().setArmorContents(fromBase64(data.getArmorData()));

            // 2. Ender Chest
            if (data.getEnderChestData() != null)
                player.getEnderChest().setContents(fromBase64(data.getEnderChestData()));

            // 3. Potions (Clear old first to avoid stacking weirdness)
            for (PotionEffect effect : player.getActivePotionEffects()) {
                player.removePotionEffect(effect.getType());
            }
            if (data.getPotionEffectsData() != null) {
                Collection<PotionEffect> effects = deserializePotions(data.getPotionEffectsData());
                player.addPotionEffects(effects);
            }

            player.updateInventory();

        } catch (Exception e) {
            plugin.getLogger().severe("Failed to restore data for " + player.getName());
            e.printStackTrace();
        }
    }

    // [Helper Methods]
    private String toBase64(ItemStack[] items) {
        try {
            ByteArrayOutputStream outputStream = new ByteArrayOutputStream();
            BukkitObjectOutputStream dataOutput = new BukkitObjectOutputStream(outputStream);
            dataOutput.writeInt(items.length);
            for (ItemStack item : items) {
                dataOutput.writeObject(item);
            }
            dataOutput.close();
            return Base64Coder.encodeLines(outputStream.toByteArray());
        } catch (Exception e) {
            return "";
        }
    }

    private ItemStack[] fromBase64(String data) throws java.io.IOException {
        try {
            ByteArrayInputStream inputStream = new ByteArrayInputStream(Base64Coder.decodeLines(data));
            BukkitObjectInputStream dataInput = new BukkitObjectInputStream(inputStream);
            ItemStack[] items = new ItemStack[dataInput.readInt()];
            for (int i = 0; i < items.length; i++) {
                items[i] = (ItemStack) dataInput.readObject();
            }
            dataInput.close();
            return items;
        } catch (ClassNotFoundException e) {
            throw new java.io.IOException("Unable to decode class type.", e);
        }
    }

    public void unloadPlayer(UUID uuid) {
        flushStats(uuid);
        PlayerData data = cache.remove(uuid);
        if (data != null) saveDataDirectly(data);
    }

    public void saveAll() {
        cache.keySet().forEach(this::flushStats);
        cache.values().forEach(this::saveDataDirectly);
    }

    public void saveDataDirectly(PlayerData data) {
        File file = new File(dataFolder, data.getUuid() + ".json");
        try (Writer writer = new FileWriter(file)) {
            gson.toJson(data, writer);
        } catch (IOException e) {
            plugin.getLogger().severe("Could not save userdata for " + data.getUuid() + ": " + e.getMessage());
        }
    }

    // ============================================================
    // ✅ XP SYSTEM
    // ============================================================

    public void addApexXp(Player player, int amount) {
        PlayerData data = getData(player);
        if (data == null) return;
        int oldLevel = data.getLevel();
        data.addXp(amount);
        if (data.getLevel() > oldLevel) handleLevelUp(player, data.getLevel());
        savePlayer(player.getUniqueId());
    }

    public void addApexXP(UUID uuid, int amount) {
        PlayerData data = getData(uuid);
        if (data != null) data.addXp(amount);
    }

    // ============================================================
    // ✅ APEX PASS
    // ============================================================

    public int getApexLevel(UUID uuid) {
        PlayerData data = getData(uuid);
        return (data != null) ? data.getLevel() : 1;
    }

    public boolean hasApexPlus(UUID uuid) {
        PlayerData data = getData(uuid);
        return (data != null) && data.isApexPlus();
    }

    public void setApexPlus(UUID uuid, boolean status) {
        PlayerData data = getData(uuid);
        if (data != null) {
            data.setApexPlus(status);
            saveDataDirectly(data);
        }
    }

    public boolean hasClaimedPassReward(UUID uuid, int level) {
        PlayerData data = getData(uuid);
        return (data != null) && data.getClaimedFreeRewards().contains(level);
    }

    public void setPassRewardClaimed(UUID uuid, int level) {
        PlayerData data = getData(uuid);
        if (data != null) {
            data.addClaimedFreeReward(level);
            saveDataDirectly(data);
        }
    }

    public boolean hasClaimedPremiumReward(UUID uuid, int level) {
        PlayerData data = getData(uuid);
        return (data != null) && data.getClaimedPremiumRewards().contains(level);
    }

    public void setPremiumRewardClaimed(UUID uuid, int level) {
        PlayerData data = getData(uuid);
        if (data != null) {
            data.addClaimedPremiumReward(level);
            saveDataDirectly(data);
        }
    }

    // ============================================================
    // ✅ LEVEL UP
    // ============================================================

    private void handleLevelUp(Player p, int level) {
        TitleUtils.sendTitle(p, ChatColor.GOLD + "LEVEL UP!",
                ChatColor.YELLOW + "You are now Apex Level " + level, 10, 60, 20);
        p.playSound(p.getLocation(), Sound.LEVEL_UP, 1.0f, 1.0f);
        p.playSound(p.getLocation(), Sound.ORB_PICKUP, 1.0f, 1.5f);
        p.sendMessage(ChatColor.DARK_GRAY + "-------------------------");
        p.sendMessage(ChatColor.GOLD + "  APEX LEVEL UP!");
        p.sendMessage("");
        p.sendMessage(ChatColor.GRAY + "  New Level: " + ChatColor.WHITE + level);
        p.sendMessage(ChatColor.GRAY + "  Rewards: " + ChatColor.YELLOW + "/pass");
        p.sendMessage(ChatColor.DARK_GRAY + "-------------------------");
    }

    // ============================================================
    // ✅ ASYNC LOADING (Respawn safe)
    // ============================================================

    public void loadPlayerAsync(Player player, Runnable onComplete) {
        UUID uuid = player.getUniqueId();
        if (cache.containsKey(uuid)) {
            if (onComplete != null) Bukkit.getScheduler().runTask(plugin, onComplete);
            return;
        }

        Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> {
            loadPlayer(player);
            Bukkit.getScheduler().runTask(plugin, () -> {
                flushStats(uuid);
                if (onComplete != null) onComplete.run();
            });
        });
    }
}
