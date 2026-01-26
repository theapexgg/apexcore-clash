package gg.theapex.core.managers;

import com.google.gson.*;
import gg.theapex.core.ApexCore;
import gg.theapex.core.classes.Clan; // FIXED IMPORT
import gg.theapex.core.hooks.NametagHook;
import gg.theapex.core.utils.BukkitSerialization;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.IllegalPluginAccessException;
import org.bukkit.util.io.BukkitObjectInputStream;
import java.io.ByteArrayInputStream;
import java.util.Base64; // For JDK 8
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.io.Reader;
import java.io.FileReader;

import java.util.Map;
import java.io.*;
import java.lang.reflect.Type;
import java.text.DecimalFormat;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Collectors;

public class ClanManager {

    private final ApexCore plugin;
    private final Gson gson;
    private final File clanFolder;

    // Caches
    private final Map<UUID, Clan> clansById = new ConcurrentHashMap<>();
    private final Map<String, Clan> clansByName = new StringCaseInsensitiveMap<>();
    private final Map<UUID, Clan> playerClanCache = new ConcurrentHashMap<>();
    private final Map<UUID, Set<UUID>> pendingInvites = new ConcurrentHashMap<>();



    // Leaderboard
    private List<Clan> topClans = new ArrayList<>();
    private long lastLeaderboardUpdate = 0;
    private static final long REFRESH_COOLDOWN = 120000;

    public static final String TOP_TITLE = "§6§lSEASON 1";

    private final Object saveLock = new Object();

    private void trimBankLogs(Clan clan) {
        List<String> logs = clan.getLogs();
        if (logs != null && logs.size() > 50) {
            // Create a new list containing only the last 50 elements
            List<String> recentLogs = new ArrayList<>(logs.subList(logs.size() - 50, logs.size()));
            clan.setLogs(recentLogs);
        }
    }

    // --- CONSTANTS ---
    public static final int MAX_MEMBERS = 8;
    public static final int[] BARD_UPGRADE_COSTS = {0, 3000, 6000, 9000, 12000};
    public static final int[] VAULT_UPGRADE_COSTS = {0, 1500, 3000, 4500, 6000};

    public ClanManager(ApexCore plugin) {
        this.plugin = plugin;

        this.gson = new GsonBuilder()
                .setPrettyPrinting()
                .registerTypeHierarchyAdapter(ItemStack.class, new ItemStackAdapter())
                .create();

        this.clanFolder = new File(plugin.getDataFolder(), "clans");
        if (!clanFolder.exists()) clanFolder.mkdirs();

        loadClans();
        updateLeaderboard();
    }

    // --- UPGRADES ---
    public boolean upgradeBard(Player player, Clan clan) {
        int currentLvl = clan.getBardLevel();
        // DYNAMIC CHECK: Matches array length automatically
        if (currentLvl >= BARD_UPGRADE_COSTS.length) {
            player.sendMessage(ChatColor.RED + "Max level reached.");
            return false;
        }
        int cost = BARD_UPGRADE_COSTS[currentLvl];
        if (plugin.getEconomy().getBalance(player) < cost) {
            player.sendMessage(ChatColor.RED + "Need $" + cost);
            return false;
        }
        plugin.getEconomy().withdrawPlayer(player, cost);
        clan.setBardLevel(currentLvl + 1);
        saveClan(clan);
        clan.broadcast(ChatColor.GREEN + player.getName() + " upgraded Bard to Level " + (currentLvl + 1));
        return true;
    }

    public boolean upgradeVault(Player player, Clan clan) {
        int currentLvl = clan.getVaultLevel();
        // DYNAMIC CHECK
        if (currentLvl >= VAULT_UPGRADE_COSTS.length) {
            player.sendMessage(ChatColor.RED + "Max level reached.");
            return false;
        }
        int cost = VAULT_UPGRADE_COSTS[currentLvl];
        if (plugin.getEconomy().getBalance(player) < cost) {
            player.sendMessage(ChatColor.RED + "Need $" + cost);
            return false;
        }
        plugin.getEconomy().withdrawPlayer(player, cost);
        clan.setVaultLevel(currentLvl + 1);
        saveClan(clan);
        clan.broadcast(ChatColor.GREEN + player.getName() + " upgraded Vault to Level " + (currentLvl + 1));
        return true;
    }

    // --- CORE LOGIC ---
    public Clan createClan(Player owner, String name) {
        if (getClanByName(name) != null) return null;

        Clan clan = new Clan(name, owner.getUniqueId());
        cacheClan(clan);
        saveClan(clan);

        // HOOK: Update Owner Nametag
        NametagHook.update(owner, clan);

        return clan;
    }


    public void disbandClan(Clan clan) {
        clansById.remove(clan.getId());
        clansByName.remove(clan.getName());

        // HOOK: Remove tags from ALL online members before clearing cache
        for (UUID memberId : clan.getMembers().keySet()) {
            playerClanCache.remove(memberId);
            Player p = Bukkit.getPlayer(memberId);
            if (p != null && p.isOnline()) {
                NametagHook.update(p, (Clan) null);
            }
        }

        File file = new File(clanFolder, clan.getId().toString() + ".json");
        if (file.exists()) file.delete();
        updateLeaderboard();
    }

    private final DecimalFormat df = new DecimalFormat("0");
    public double addCompetitivePoints(Clan clan, double basePoints, boolean applyShrineMultiplier) {
        if (clan == null) return 0;
        double finalPoints = basePoints;

        if (applyShrineMultiplier && basePoints > 0) {
            if (!clan.getOnlineMembers().isEmpty()) {
                if (plugin.getOutpostManager().hasBuff(clan.getOnlineMembers().get(0), "shrine")) {
                    finalPoints *= 1.25;
                    String bonusMsg = ChatColor.GOLD + "§lOUTPOST §8» §eShrine Bonus §7- §e+" +
                            df.format(finalPoints * 0.20) + " §6Clan Points";
                    for (Player clanPlayer : clan.getOnlineMembers()) clanPlayer.sendMessage(bonusMsg);
                }
            }
        }
        clan.addPoints(finalPoints);
        saveClan(clan);
        return finalPoints;
    }

    // --- LOOKUPS ---
    public Clan getClanByPlayer(UUID playerId) { return playerClanCache.get(playerId); }
    public Clan getClanByPlayer(Player player) { return getClanByPlayer(player.getUniqueId()); }
    public Clan getClanByName(String name) { return clansByName.get(name); }
    public Clan getClanById(UUID id) { return clansById.get(id); }
    public Collection<Clan> getAllClans() { return clansById.values(); }
    public Clan getClan(String name) { return clansByName.get(name); } // Duplicate method alias for compatibility

// REPLACE the existing saveClan(Clan clan) and saveAll() methods with this:

    /**
     * Saves a specific clan's data to disk.
     *
     * @param clan  The clan to save
     * @param async If true, offloads I/O to a separate thread (use for runtime).
     *              If false, writes immediately on current thread (use for shutdown).
     */
    public void saveClan(Clan clan, boolean async) {
        if (clan == null) return;

        // 1. Capture state on Main Thread (Critical for Inventory/Vault safety)
        // This snapshot prevents race conditions if the player inventory changes during I/O
        clan.saveVaultState();
        final String json = gson.toJson(clan);
        final UUID clanId = clan.getId();

        // 2. Define the I/O Task
        Runnable ioTask = () -> {
            synchronized (saveLock) { // Keep lock to prevent file corruption
                File file = new File(clanFolder, clanId.toString() + ".json");
                try (Writer writer = new FileWriter(file)) {
                    writer.write(json);
                } catch (IOException e) {
                    plugin.getLogger().severe("Failed to save clan " + clanId);
                    e.printStackTrace();
                }
            }
        };

        // 3. Execute based on mode
        if (async) {
            try {
                // Runtime: Offload to avoid main thread lag
                Bukkit.getScheduler().runTaskAsynchronously(plugin, ioTask);
            } catch (IllegalPluginAccessException | IllegalStateException e) {
                // Failsafe: If plugin is disabling or task fails, force sync save
                // This catches edge cases where a save is triggered right as server stops
                ioTask.run();
            }
        } else {
            // Shutdown: Run immediately to ensure data is written before JVM exits
            ioTask.run();
        }
    }

    /**
     * Overload for default runtime behavior (Async).
     */
    public void saveClan(Clan clan) {
        saveClan(clan, true);
    }

    /**
     * Saves all clans synchronously.
     * CRITICAL for onDisable() to prevent data loss.
     */
    public void saveAll() {
        plugin.getLogger().info("Saving all clans...");
        int count = 0;

        for (Clan clan : clansById.values()) {
            // FORCE SYNC: Ensures all data is written before the plugin disables completely
            saveClan(clan, false);
            count++;
        }

        plugin.getLogger().info("Saved " + count + " clans.");
    }


    public void cacheClan(Clan clan) {
        clansById.put(clan.getId(), clan);
        clansByName.put(clan.getName(), clan);
        for (UUID member : clan.getMembers().keySet()) playerClanCache.put(member, clan);
    }

    private void loadClans() {
        File[] files = clanFolder.listFiles((dir, name) -> name.endsWith(".json"));
        if (files == null) return;

        // Use strict parser to inspect JSON before loading
        JsonParser parser = new JsonParser();

        for (File file : files) {
            try (Reader reader = new FileReader(file)) {
                // 1. Parse JSON manually first
                JsonElement element = parser.parse(reader);
                if (!element.isJsonObject()) continue;

                JsonObject json = element.getAsJsonObject();
                ItemStack[] migratedVault = null;


                // 2. DETECT & MIGRATE OLD VAULT
                if (json.has("vaultData")) {
                    try {
                        String base64 = json.get("vaultData").getAsString();
                        // Strip whitespace
                        base64 = base64.replaceAll("\\s+", "");

                        migratedVault = decodeOldVault(base64);

                        // Remove old field to prevent re-migration
                        json.remove("vaultData");
                        plugin.getLogger().info("Found and migrating old vault for: " + file.getName());

                    } catch (Exception ex) {
                        // CATCH ALL migration failures (OptionalDataException, IllegalArgumentException, etc)
                        plugin.getLogger().warning("Skipping corrupt vault data for " + file.getName() + " (" + ex.getClass().getSimpleName() + "). Vault will be empty.");
                        // CRITICAL: Remove the bad field so we don't try again next restart
                        json.remove("vaultData");
                    }
                }


                // 3. Load Clan Object
                Clan clan = gson.fromJson(json, Clan.class);

                if (clan != null) {
                    // 4. APPLY MIGRATION
                    if (migratedVault != null) {
                        clan.getVault().setContents(migratedVault);
                        // Force save immediately to write "vaultItems" format
                        saveClan(clan);
                    }

                    // 5. FIX NULL POINTERS (Fixes Deposit Crash)
                    if (clan.getPendingRewards() == null) clan.setPendingRewards(new ArrayList<>());
                    if (clan.getActiveMissions() == null) clan.setActiveMissions(new ArrayList<>());

                    // CRITICAL: Initialize bank logs if missing in old JSON
                    if (clan.getLogs() == null) {
                        try {
                            java.lang.reflect.Field logsField = Clan.class.getDeclaredField("bankLogs");
                            logsField.setAccessible(true);
                            logsField.set(clan, new ArrayList<>());
                        } catch (Exception e) {
                            e.printStackTrace();
                        }
                    }

                    if (clan.getBardLevel() < 1) clan.setBardLevel(1);
                    if (clan.getVaultLevel() < 1) clan.setVaultLevel(1);

                    cacheClan(clan);
                }

            } catch (Exception e) {
                plugin.getLogger().severe("Error loading clan file: " + file.getName());
                e.printStackTrace();
            }
        }
    }

    /**
     * Helper to decode old Base64 Vault Data
     */
    /**
     * Helper to decode old Base64 Vault Data
     */
    private ItemStack[] decodeOldVault(String base64) throws IOException, ClassNotFoundException {
        try {
            byte[] data = Base64.getDecoder().decode(base64);
            try (ByteArrayInputStream inputStream = new ByteArrayInputStream(data);
                 BukkitObjectInputStream dataInput = new BukkitObjectInputStream(inputStream)) {

                Object obj = dataInput.readObject();

                if (obj instanceof ItemStack[]) {
                    return (ItemStack[]) obj;
                } else if (obj instanceof List) {
                    return ((List<ItemStack>) obj).toArray(new ItemStack[0]);
                } else if (obj instanceof Map) {
                    // Handle wrapper maps if necessary
                    Map<Integer, ItemStack> map = (Map<Integer, ItemStack>) obj;
                    return map.values().toArray(new ItemStack[0]);
                }

                return null;
            }
        } catch (IllegalArgumentException | java.io.OptionalDataException e) {
            // Rethrow so the caller knows to skip this vault
            throw new IllegalArgumentException("Corrupt legacy vault data", e);
        }
    }





    public void uncachePlayer(UUID player) { playerClanCache.remove(player); }

    // --- INVITES ---
    public void invitePlayer(UUID player, Clan clan) {
        pendingInvites.computeIfAbsent(player, k -> ConcurrentHashMap.newKeySet()).add(clan.getId());
    }
    public boolean hasInvite(UUID player, Clan clan) {
        Set<UUID> invites = pendingInvites.get(player);
        return invites != null && invites.contains(clan.getId());
    }
    public void removeInvite(UUID player, Clan clan) {
        Set<UUID> invites = pendingInvites.get(player);
        if (invites != null) invites.remove(clan.getId());
    }

    public void joinClan(Player player, Clan clan) {
        clan.addMember(player.getUniqueId());
        playerClanCache.put(player.getUniqueId(), clan);
        saveClan(clan);

        // HOOK: Update Nametag
        NametagHook.update(player, clan);
    }

    public void leaveClan(Player player, Clan clan) {
        clan.removeMember(player.getUniqueId());
        playerClanCache.remove(player.getUniqueId());
        saveClan(clan);

        // FIXED AMBIGUITY: Explicitly cast null to Clan
        NametagHook.update(player, (Clan) null);
    }

    public void kickMember(UUID targetId, Clan clan) {
        clan.removeMember(targetId);
        playerClanCache.remove(targetId);
        saveClan(clan);

        // HOOK: Clear Nametag if online
        Player target = Bukkit.getPlayer(targetId);
        if (target != null && target.isOnline()) {
            // FIXED AMBIGUITY: Explicitly cast null to Clan
            NametagHook.update(target, (Clan) null);
        }
    }


    // --- LEADERBOARD ---
    public void updateLeaderboard() {
        if (clansById.isEmpty()) return;
        List<Clan> allClans = new ArrayList<>(clansById.values());
        this.topClans = allClans.stream()
                .sorted(Comparator.comparingDouble(Clan::getPoints).reversed())
                .limit(10)
                .collect(Collectors.toList());
        this.lastLeaderboardUpdate = System.currentTimeMillis();
    }
    public List<Clan> getTopClans() {
        if (topClans.isEmpty() || System.currentTimeMillis() - lastLeaderboardUpdate > REFRESH_COOLDOWN) {
            updateLeaderboard();
        }
        return topClans;
    }



    // --- UTILS ---
    private static class StringCaseInsensitiveMap<V> extends HashMap<String, V> {
        @Override
        public V put(String key, V value) { return super.put(key.toLowerCase(), value); }
        @Override
        public V get(Object key) { return super.get(key instanceof String ? ((String) key).toLowerCase() : key); }
        @Override
        public V remove(Object key) { return super.remove(key instanceof String ? ((String) key).toLowerCase() : key); }
        @Override
        public boolean containsKey(Object key) { return super.containsKey(key instanceof String ? ((String) key).toLowerCase() : key); }
    }

    private static class ItemStackAdapter implements JsonSerializer<ItemStack>, JsonDeserializer<ItemStack> {
        @Override
        public JsonElement serialize(ItemStack src, Type typeOfSrc, JsonSerializationContext context) {
            return new JsonPrimitive(BukkitSerialization.toBase64(new ItemStack[]{src}));
        }
        @Override
        public ItemStack deserialize(JsonElement json, Type typeOfT, JsonDeserializationContext context) throws JsonParseException {
            ItemStack[] items = BukkitSerialization.itemStackArrayFromBase64(json.getAsString());
            if (items != null && items.length > 0) return items[0];
            return null;
        }
    }
}
