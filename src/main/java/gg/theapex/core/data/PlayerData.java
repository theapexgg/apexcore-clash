package gg.theapex.core.data;

import gg.theapex.core.quests.Quest;
import org.bukkit.Location;
import org.bukkit.Material;

import java.util.*;

public class PlayerData {
    private UUID uuid; // Removed final to allow setter
    private String name;

    private String inventoryData;
    private String armorData;

    private Location lastLocation;

    // PvP Stats
    private int kills;
    private int deaths;
    private int currentStreak;
    private int bestStreak;
    private double bounty;

    // Target Event Stats
    private int targetKills = 0;
    private int targetSurvivals = 0;

    // Duel Stats
    private int duelWins = 0;
    private int duelLosses = 0;

    // Progression
    private int xp;
    private long lastParkourClaim = 0;

    // --- APEX PASS FIELDS ---
    private boolean apexPlus = false;
    private Set<Integer> claimedFreeRewards = new HashSet<>();
    private Set<Integer> claimedPremiumRewards = new HashSet<>();

    // --- BOUNTY STATS ---
    private int bountiesClaimedCount = 0;
    private double totalBountyEarned = 0.0;

    // --- QUESTS ---
    private List<Quest> dailyQuests = new ArrayList<>();
    private long lastQuestReset = 0;

    // --- NAME MC LIKE REWARD ---
    private boolean claimedNameMC = false;

    // --- CHAT TAGS ---
    private Set<String> ownedTags = new HashSet<>();

    // --- PLAYER VAULTS ---
    private Map<Integer, String> vaultContents = new HashMap<>();
    private Map<Integer, String> vaultHashes = new HashMap<>();
    private Map<Integer, Long> vaultLastAccess = new HashMap<>();

    // --- KIT COOLDOWNS ---
    private Map<String, Long> kitCooldowns = new HashMap<>();

    // DAILY STREAK + PLAYTIME
    private int dailyStreak = 0;
    private long lastDailyClaim = 0;
    private long playtimeSeconds = 0;
    private List<String> claimedPlaytimeRewards = new ArrayList<>();

    // NIGHT VISION
    private boolean nightVisionEnabled = true;

    // ITEM FILTER
    private boolean filterEnabled = true;
    private List<String> junkFilter = new ArrayList<>();

    // COINFLIP STATS
    private int cfWins = 0;
    private int cfLosses = 0;
    private double cfProfit = 0.0;

    // Constructor
    public PlayerData(UUID uuid, String name) {
        this.uuid = uuid;
        this.name = name;
        this.initCollections();

        this.kills = 0;
        this.deaths = 0;
        this.currentStreak = 0;
        this.bestStreak = 0;
        this.nightVisionEnabled = false;
        this.filterEnabled = true;
    }

    public void initCollections() {
        if (this.claimedFreeRewards == null) this.claimedFreeRewards = new HashSet<>();
        if (this.claimedPremiumRewards == null) this.claimedPremiumRewards = new HashSet<>();
        if (this.dailyQuests == null) this.dailyQuests = new ArrayList<>();
        if (this.ownedTags == null) this.ownedTags = new HashSet<>();
        if (this.vaultContents == null) this.vaultContents = new HashMap<>();
        if (this.vaultHashes == null) this.vaultHashes = new HashMap<>();
        if (this.vaultLastAccess == null) this.vaultLastAccess = new HashMap<>();
        if (this.kitCooldowns == null) this.kitCooldowns = new HashMap<>();
        if (this.claimedPlaytimeRewards == null) this.claimedPlaytimeRewards = new ArrayList<>();
        if (this.junkFilter == null) this.junkFilter = new ArrayList<>();
    }

    // --- CORE GETTERS & SETTERS ---
    public UUID getUuid() { return uuid; }

    // ✅ ADDED THIS METHOD TO FIX COMPILATION ERROR
    public void setUuid(UUID uuid) { this.uuid = uuid; }

    public String getName() { return name; }
    public void setName(String name) { this.name = name; }

    // --- PVP LOGIC ---
    public int getKills() { return kills; }

    public void addKill() {
        this.kills++;
        this.currentStreak++;
        if (this.currentStreak > this.bestStreak) this.bestStreak = this.currentStreak;
    }

    public void addKills(int amount) {
        this.kills += amount;
        this.currentStreak += amount;
        if (this.currentStreak > this.bestStreak) this.bestStreak = this.currentStreak;
    }

    public void setKills(int kills) { this.kills = kills; }

    public int getDeaths() { return deaths; }

    public void addDeath() {
        this.deaths++;
        this.currentStreak = 0;
    }

    public void addDeaths(int amount) {
        this.deaths += amount;
        this.currentStreak = 0;
    }

    public void setDeaths(int deaths) {
        this.deaths = deaths;
        this.currentStreak = 0;
    }

    private boolean hasPlayed = false;
    public boolean isHasPlayed() { return hasPlayed; }
    public void setHasPlayed(boolean hasPlayed) { this.hasPlayed = hasPlayed; }

    public int getCurrentStreak() { return currentStreak; }
    public void setCurrentStreak(int streak) { this.currentStreak = streak; }
    public int getBestStreak() { return bestStreak; }
    public void setBestStreak(int streak) { this.bestStreak = streak; }

    public double getKDR() {
        if (deaths == 0) return kills;
        return (double) kills / deaths;
    }

    public double getBounty() { return bounty; }
    public void setBounty(double bounty) { this.bounty = bounty; }

    // Duel Stats
    public int getDuelWins() { return duelWins; }
    public void addDuelWin() { this.duelWins++; }
    public void setDuelWins(int wins) { this.duelWins = wins; }

    public int getDuelLosses() { return duelLosses; }
    public void addDuelLoss() { this.duelLosses++; }
    public void setDuelLosses(int losses) { this.duelLosses = losses; }

    public double getDuelWinRate() {
        int total = duelWins + duelLosses;
        return total == 0 ? 0 : (double) duelWins / total * 100;
    }

    // Coinflip Stats
    public int getCfWins() { return cfWins; }
    public void addCfWin(double amountWon) {
        this.cfWins++;
        this.cfProfit += amountWon;
    }
    public void setCfWins(int wins) { this.cfWins = wins; }

    public int getCfLosses() { return cfLosses; }
    public void addCfLoss(double amountLost) {
        this.cfLosses++;
        this.cfProfit -= amountLost;
    }
    public void setCfLosses(int losses) { this.cfLosses = losses; }

    public double getCfProfit() { return cfProfit; }
    public void setCfProfit(double profit) { this.cfProfit = profit; }

    public double getCfWinRate() {
        int total = cfWins + cfLosses;
        return total == 0 ? 0 : (double) cfWins / total * 100;
    }

    // Kits
    public Map<String, Long> getKitCooldowns() {
        if (kitCooldowns == null) kitCooldowns = new HashMap<>();
        return kitCooldowns;
    }

    public void setKitCooldowns(Map<String, Long> kitCooldowns) {
        this.kitCooldowns = kitCooldowns != null ? kitCooldowns : new HashMap<>();
    }

    // NIGHT VISION
    public boolean isNightVisionEnabled() { return nightVisionEnabled; }
    public void setNightVisionEnabled(boolean enabled) { this.nightVisionEnabled = enabled; }

    // --- TARGET EVENT ---
    public int getTargetKills() { return targetKills; }
    public void addTargetKill() { this.targetKills++; }
    public void setTargetKills(int k) { this.targetKills = k; }

    public int getTargetSurvivals() { return targetSurvivals; }
    public void addTargetSurvival() { this.targetSurvivals++; }
    public void setTargetSurvivals(int s) { this.targetSurvivals = s; }

    // --- PARKOUR ---
    public long getLastParkourClaim() { return lastParkourClaim; }
    public void setLastParkourClaim(long time) { this.lastParkourClaim = time; }

    // --- XP & LEVELING ---
    public int getXp() { return xp; }
    public void addXp(int amount) { this.xp += amount; }
    public void setXp(int xp) { this.xp = xp; }

    public int getLevel() { return 1 + (this.xp / 2500); }
    public int getXpIntoCurrentLevel() { return this.xp % 2500; }
    public int getXpForNextLevel() { return 2500; }

    public String getProgressBar() {
        int current = getXpIntoCurrentLevel();
        int max = getXpForNextLevel();
        int totalBars = 20;
        double percent = Math.min(1.0, (double) current / max);
        int filled = (int) (percent * totalBars);

        StringBuilder bar = new StringBuilder("&a");
        for (int i = 0; i < filled; i++) bar.append(":");
        bar.append("&7");
        for (int i = filled; i < totalBars; i++) bar.append(":");
        return bar.toString();
    }

    public String getProgressPercent() {
        int current = getXpIntoCurrentLevel();
        int max = getXpForNextLevel();
        return String.format("%.1f%%", ((double) current / max) * 100);
    }

    // --- APEX PASS ---
    public boolean isApexPlus() { return apexPlus; }
    public void setApexPlus(boolean apexPlus) { this.apexPlus = apexPlus; }

    public Set<Integer> getClaimedFreeRewards() {
        if (claimedFreeRewards == null) claimedFreeRewards = new HashSet<>();
        return claimedFreeRewards;
    }
    public void addClaimedFreeReward(int level) { getClaimedFreeRewards().add(level); }
    public void setClaimedFreeRewards(Set<Integer> set) {
        this.claimedFreeRewards = (set == null) ? new HashSet<>() : new HashSet<>(set);
    }

    public Set<Integer> getClaimedPremiumRewards() {
        if (claimedPremiumRewards == null) claimedPremiumRewards = new HashSet<>();
        return claimedPremiumRewards;
    }
    public void addClaimedPremiumReward(int level) { getClaimedPremiumRewards().add(level); }
    public void setClaimedPremiumRewards(Set<Integer> set) {
        this.claimedPremiumRewards = (set == null) ? new HashSet<>() : new HashSet<>(set);
    }

    // --- BOUNTY ---
    public int getBountiesClaimedCount() { return bountiesClaimedCount; }
    public void addBountyClaimedCount() { this.bountiesClaimedCount++; }
    public void setBountiesClaimedCount(int count) { this.bountiesClaimedCount = count; }

    public double getTotalBountyEarned() { return totalBountyEarned; }
    public void addBountyEarned(double amount) { this.totalBountyEarned += amount; }
    public void setTotalBountyEarned(double amount) { this.totalBountyEarned = amount; }

    // --- QUESTS ---
    public List<Quest> getDailyQuests() {
        if (dailyQuests == null) dailyQuests = new ArrayList<>();
        return dailyQuests;
    }
    public void setDailyQuests(List<Quest> quests) {
        this.dailyQuests = (quests == null) ? new ArrayList<>() : quests;
    }
    public long getLastQuestReset() { return lastQuestReset; }
    public void setLastQuestReset(long lastQuestReset) { this.lastQuestReset = lastQuestReset; }

    // --- NAME MC LIKE REWARD ---
    public boolean hasClaimedNameMC() { return claimedNameMC; }
    public void setClaimedNameMC(boolean claimed) { this.claimedNameMC = claimed; }

    // --- CHAT TAGS ---
    public Set<String> getOwnedTags() {
        if (ownedTags == null) ownedTags = new HashSet<>();
        return ownedTags;
    }
    public void setOwnedTags(Set<String> ownedTags) {
        this.ownedTags = (ownedTags == null) ? new HashSet<>() : new HashSet<>(ownedTags);
    }
    public boolean hasTag(String id) {
        if (id == null) return false;
        return getOwnedTags().contains(id.toLowerCase());
    }
    public void addOwnedTag(String id) {
        if (id != null) getOwnedTags().add(id.toLowerCase());
    }

    // --- ITEM FILTER ---
    public boolean isFilterEnabled() { return filterEnabled; }
    public void setFilterEnabled(boolean enabled) { this.filterEnabled = enabled; }
    public List<String> getJunkFilter() {
        if (junkFilter == null) junkFilter = new ArrayList<>();
        return junkFilter;
    }
    public boolean addJunkItem(String materialName) {
        if (junkFilter == null) junkFilter = new ArrayList<>();
        if (!junkFilter.contains(materialName)) {
            junkFilter.add(materialName);
            return true;
        }
        return false;
    }
    public boolean removeJunkItem(String materialName) {
        if (junkFilter == null) junkFilter = new ArrayList<>();
        return junkFilter.remove(materialName);
    }
    public boolean isJunkItem(Material material) {
        if (junkFilter == null) junkFilter = new ArrayList<>();
        return junkFilter.contains(material.name());
    }

    public String getVaultContents(int vaultId) {
        if (vaultContents == null) vaultContents = new HashMap<>();
        return vaultContents.get(vaultId);
    }
    public void setVaultContents(int vaultId, String contents) {
        if (vaultContents == null) vaultContents = new HashMap<>();
        this.vaultContents.put(vaultId, contents);
    }

    public String getVaultHash(int vaultId) {
        if (vaultHashes == null) vaultHashes = new HashMap<>();
        return vaultHashes.get(vaultId);
    }
    public void setVaultHash(int vaultId, String hash) {
        if (vaultHashes == null) vaultHashes = new HashMap<>();
        this.vaultHashes.put(vaultId, hash);
    }

    public long getVaultLastAccess(int vaultId) {
        if (vaultLastAccess == null) vaultLastAccess = new HashMap<>();
        return vaultLastAccess.getOrDefault(vaultId, 0L);
    }
    public void setVaultLastAccess(int vaultId, long timestamp) {
        if (vaultLastAccess == null) vaultLastAccess = new HashMap<>();
        this.vaultLastAccess.put(vaultId, timestamp);
    }

    // DAILY STREAK + PLAYTIME
    public int getDailyStreak() { return dailyStreak; }
    public void setDailyStreak(int streak) { this.dailyStreak = streak; }

    public long getLastDailyClaim() { return lastDailyClaim; }
    public void setLastDailyClaim(long time) { this.lastDailyClaim = time; }

    public long getPlaytimeSeconds() { return playtimeSeconds; }
    public void addPlaytime(long seconds) { this.playtimeSeconds += seconds; }

    public boolean hasClaimedPlaytime(String id) {
        return claimedPlaytimeRewards != null && claimedPlaytimeRewards.contains(id);
    }
    public void addClaimedPlaytime(String id) {
        if (claimedPlaytimeRewards == null) {
            claimedPlaytimeRewards = new ArrayList<>();
        }
        if (!claimedPlaytimeRewards.contains(id)) {
            claimedPlaytimeRewards.add(id);
        }
    }

    public Location getLastLocation() { return lastLocation; }
    public void setLastLocation(Location lastLocation) { this.lastLocation = lastLocation; }

    // INVENTORY MANAGEMENT
    public String getInventoryData() { return inventoryData; }
    public void setInventoryData(String inventoryData) { this.inventoryData = inventoryData; }

    public String getArmorData() { return armorData; }
    public void setArmorData(String armorData) { this.armorData = armorData; }

    private String potionEffectsData;
    private String enderChestData;

    public String getPotionEffectsData() { return potionEffectsData; }
    public void setPotionEffectsData(String data) { this.potionEffectsData = data; }

    public String getEnderChestData() { return enderChestData; }
    public void setEnderChestData(String data) { this.enderChestData = data; }
}
