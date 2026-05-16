package gg.theapex.core.data;

import gg.theapex.core.ApexCore;
import gg.theapex.core.crates.CrateCosmeticType;
import gg.theapex.core.managers.CrateManager;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.entity.Player;

import java.util.*;
import java.util.concurrent.CopyOnWriteArrayList;

public class PlayerData {

    private final UUID uuid;
    private String name;

    // ── Combat ──────────────────────────────────────────────────────────────
    private int kills           = 0;
    private int deaths          = 0;
    private int assists         = 0;
    private int currentStreak   = 0;
    private int bestStreak      = 0;
    private int targetKills     = 0;
    private int targetSurvivals = 0;

    // ── Profile XP (permanent, never resets — 1000 XP per level) ───────────
    private int profileXp = 0;

    // ── Duels / CoinFlip ────────────────────────────────────────────────────
    private int    cfWins    = 0;
    private int    cfLosses  = 0;
    private double cfProfit  = 0;
    private int    duelWins  = 0;
    private int    duelLosses = 0;

    // ── Flags / location ────────────────────────────────────────────────────
    private boolean  apexPlus           = false;
    private boolean  hasPlayed          = false;
    private boolean  nightVisionEnabled = false;
    private Location lastLocation;

    // ── Inventory serialization ─────────────────────────────────────────────
    private String inventoryData;
    private String armorData;
    private String enderChestData;

    // ── Vault ────────────────────────────────────────────────────────────────
    private Map<Integer, String> vaultContents   = new HashMap<>();
    private Map<Integer, String> vaultHashes     = new HashMap<>();
    private Map<Integer, Long>   vaultLastAccess = new HashMap<>();

    // ── Discord link ─────────────────────────────────────────────────────────
    private boolean discordLinked             = false;
    private long    discordLinkedAt           = 0;
    private boolean discordVerifyRewardClaimed = false;

    // ── Tags ─────────────────────────────────────────────────────────────────
    private boolean claimedNameMC    = false;
    private long    lastParkourClaim = 0;

    private Set<String> ownedTags = new HashSet<>();
    private String      activeTag;

    // ── Junk filter ──────────────────────────────────────────────────────────
    private boolean     filterEnabled = true;
    private Set<String> junkFilter    = new HashSet<>();

    // ── Playtime & daily streak ──────────────────────────────────────────────
    private int         playtimeSeconds        = 0;
    private Set<String> claimedPlaytimeRewards = new HashSet<>();
    private int         dailyStreak            = 0;
    private long        lastDailyClaim         = 0;

    // ── Jail ─────────────────────────────────────────────────────────────────
    private boolean     jailed            = false;
    private int         jailCredits       = 0;
    private boolean     jailTaskFinished  = false;
    private Set<String> jailFlags         = new HashSet<>();
    private String      jailInventoryBackup;
    private String      jailArmorBackup;

    // ── Staff mode backup (crash-safe inventory restore) ─────────────────────
    // Written when a staff member enters staff mode, cleared on disable/restore.
    // If populated on login, JoinListener will restore and wipe.
    private String      staffInventoryBackup;
    private String      staffArmorBackup;
    private boolean     staffModePersisted = false;

    // ── Bounty ───────────────────────────────────────────────────────────────
    private double bounty               = 0;
    private int    bountiesClaimedCount = 0;
    private double totalBountyEarned    = 0;

    // ── Battle Pass reward tracking (manager map is source of truth) ─────────
    private Set<Integer> claimedFreeRewards    = new HashSet<>();
    private Set<Integer> claimedPremiumRewards = new HashSet<>();

    // ── Kit cooldowns (local copy — manager map is source of truth) ──────────
    private Map<String, Long> kitCooldowns = new HashMap<>();

    // ── Daily quests (legacy clan missions only; competitive quests use competitiveDailyMs + Mongo list) ──
    private List<Object> dailyQuests   = new ArrayList<>();
    private long         lastQuestReset = 0;
    /** Epoch ms when this player's competitive daily quests were last rolled. */
    private long         competitiveDailyMs = 0;

    /** Consecutive days all dailies (Easy+Normal+Hard) were finished before reset. */
    private int          questDailyStreak = 0;
    /** One streak-save charge per ISO week — consumes on a missed day to preserve {@link #questDailyStreak}. */
    private boolean      questStreakFreezeAvailable = true;
    /** ISO week key ({@code year * 100 + week}) when a freeze charge was last granted. */
    private int          questStreakFreezeWeekKey = 0;

    // ── Apex Coins (AC) — staff-managed real-money balance ──────────────────
    private int    apexCoins      = 0;
    private List<AwardedBalanceEntry> awardedBalances = new CopyOnWriteArrayList<>();

    // ── AFK pool claim tracking ──────────────────────────────────────────────
    private String afkPoolRewardDay   = "";   // YYYY-MM-DD of last claim day
    private int    afkPoolRewardsToday = 0;   // claims made today (max 2)

    // ── Crate cosmetic (permission-driven, 15s cache) ────────────────────────
    private long              ccCooldown    = -1L;
    private CrateCosmeticType crateCosmetic = null;

    // ─────────────────────────────────────────────────────────────────────────
    // Constructors
    // ─────────────────────────────────────────────────────────────────────────

    public PlayerData(UUID uuid) {
        this.uuid = uuid;
        this.name = "Unknown";
    }

    public PlayerData(UUID uuid, String name) {
        this.uuid = uuid;
        this.name = name;
    }

    // ─────────────────────────────────────────────────────────────────────────
    // Null-safety init (call after Mongo deserialization)
    // ─────────────────────────────────────────────────────────────────────────

    public void initCollections() {
        if (vaultContents          == null) vaultContents          = new HashMap<>();
        if (vaultHashes            == null) vaultHashes            = new HashMap<>();
        if (vaultLastAccess        == null) vaultLastAccess        = new HashMap<>();
        if (ownedTags              == null) ownedTags              = new HashSet<>();
        if (junkFilter             == null) junkFilter             = new HashSet<>();
        if (claimedPlaytimeRewards == null) claimedPlaytimeRewards = new HashSet<>();
        if (jailFlags              == null) jailFlags              = new HashSet<>();
        if (claimedFreeRewards     == null) claimedFreeRewards     = new HashSet<>();
        if (claimedPremiumRewards  == null) claimedPremiumRewards  = new HashSet<>();
        if (kitCooldowns           == null) kitCooldowns           = new HashMap<>();
        if (dailyQuests            == null) dailyQuests            = new ArrayList<>();
        if (awardedBalances        == null) awardedBalances        = new CopyOnWriteArrayList<>();
    }

    // ─────────────────────────────────────────────────────────────────────────
    // Identity
    // ─────────────────────────────────────────────────────────────────────────

    public UUID   getUuid() { return uuid; }
    public String getName() { return name; }
    public void   setName(String name) { this.name = name; }

    // ─────────────────────────────────────────────────────────────────────────
    // Combat stats
    // ─────────────────────────────────────────────────────────────────────────

    public int  getKills()  { return kills; }
    public void setKills(int kills) { this.kills = kills; }
    public void addKill() {
        kills++;
        currentStreak++;
        if (currentStreak > bestStreak) bestStreak = currentStreak;
    }

    public int  getDeaths() { return deaths; }
    public void setDeaths(int d) { this.deaths = d; }

    public int  getAssists() { return assists; }
    public void setAssists(int a) { this.assists = Math.max(0, a); }
    public void addAssist() { assists++; }
    public void addDeath() {
        deaths++;
        currentStreak = 0;
    }

    public double getKDR() {
        return deaths == 0 ? kills : (double) kills / deaths;
    }

    // ─────────────────────────────────────────────────────────────────────────
    // Profile XP & Level  (permanent — 1000 XP per level, never resets)
    //
    //  USE THIS for: scoreboard level display, tab level, profile GUIs
    //  DO NOT use this for Battle Pass tiers — use PlayerDataManager.getApexLevel()

    // mob shop ?
    // ─────────────────────────────────────────────────────────────────────────

    public int  getProfileXp()           { return profileXp; }
    public void setProfileXp(int xp)     { this.profileXp = Math.max(0, xp); }
    public void addProfileXp(int amount) { this.profileXp += Math.max(0, amount); }

    /** Level derived from profileXp. Always consistent — never stored separately. */
    public int getProfileLevel() {
        return (profileXp / 1000) + 1;
    }

    /**
     * Prestige steps are derived from profile level (no extra persistence).
     * 100 => 1 step, 200 => 2 steps, etc.
     */
    public int getPrestigeSteps() {
        return getProfileLevel() / 100;
    }

    /**
     * +1.0 damage per 100 profile levels.
     * 100 => +1.0, 200 => +2.0
     */
    public double getPrestigeDamageBonus() {
        return getPrestigeSteps() * 1.0D;
    }

    /**
     * +1.0 hearts max health per 100 profile levels.
     * 100 => +1.0 hearts, 200 => +2.0 hearts
     */
    public double getPrestigeHealthBonusHearts() {
        return getPrestigeSteps() * 1.0D;
    }

    /** XP accumulated within the current level (0–999). */
    public int getXpIntoCurrentLevel() {
        return profileXp % 1000;
    }

    /** XP required to reach the next level (always 1000 flat). */
    public int getXpForNextLevel() {
        return 1000;
    }

    /**
     * 10-segment progress bar.
     * Green (§a|) = filled segments, Gray (§7|) = empty segments.
     * Example at 73%: §a|§a|§a|§a|§a|§a|§a|§7|§7|§7|
     */
    public String getProgressBar() {
        int filled = (int) ((getXpIntoCurrentLevel() / (double) getXpForNextLevel()) * 10);
        // Each segment = 3 chars (color + pipe), 10 segments = 30 chars max
        StringBuilder sb = new StringBuilder(30);
        for (int i = 0; i < filled; i++)      sb.append("§a|");
        for (int i = filled; i < 10; i++)     sb.append("§7|");
        return sb.toString();
    }

    /** e.g. "73%" */
    public String getProgressPercent() {
        int pct = (int) ((getXpIntoCurrentLevel() / (double) getXpForNextLevel()) * 100);
        return pct + "%";
    }

    // ─────────────────────────────────────────────────────────────────────────
    // Streaks & quest targets
    // ─────────────────────────────────────────────────────────────────────────

    public int  getCurrentStreak()      { return currentStreak; }
    public void setCurrentStreak(int s) { this.currentStreak = s; }
    public int  getBestStreak()         { return bestStreak; }
    public void setBestStreak(int s)    { this.bestStreak = s; }
    public int  getTargetKills()        { return targetKills; }
    public void setTargetKills(int k)   { this.targetKills = k; }
    public void addTargetKill()         { targetKills++; }
    public int  getTargetSurvivals()    { return targetSurvivals; }
    public void addTargetSurvival()     { targetSurvivals++; }

    // ─────────────────────────────────────────────────────────────────────────
    // Duels / CoinFlip
    // ─────────────────────────────────────────────────────────────────────────

    public double getDuelWinRate() {
        int total = duelWins + duelLosses;
        return total == 0 ? 0.0 : (double) duelWins / total * 100.0;
    }
    public int    getDuelWins()              { return duelWins; }
    public void   addDuelWin()               { duelWins++; }
    public int    getDuelLosses()            { return duelLosses; }
    public void   addDuelLoss()              { duelLosses++; }
    public int    getCfWins()                { return cfWins; }
    public void   addCfWin()                 { cfWins++; }
    public int    getCfLosses()              { return cfLosses; }
    public void   addCfLoss()                { cfLosses++; }
    public double getCfProfit()              { return cfProfit; }
    public void   addCfProfit(double amount) { cfProfit += amount; }

    // ─────────────────────────────────────────────────────────────────────────
    // Flags / location
    // ─────────────────────────────────────────────────────────────────────────

    public boolean  isApexPlus()                    { return apexPlus; }
    public void     setApexPlus(boolean v)          { apexPlus = v; }
    public boolean  hasPlayed()                     { return hasPlayed; }
    public void     setHasPlayed(boolean v)         { hasPlayed = v; }
    public boolean  isNightVisionEnabled()          { return nightVisionEnabled; }
    public void     setNightVisionEnabled(boolean v){ nightVisionEnabled = v; }
    public Location getLastLocation()               { return lastLocation; }
    public void     setLastLocation(Location l)     { lastLocation = l; }

    // ─────────────────────────────────────────────────────────────────────────
    // Inventory serialization
    // ─────────────────────────────────────────────────────────────────────────

    public String getInventoryData()           { return inventoryData; }
    public void   setInventoryData(String d)   { inventoryData = d; }
    public String getArmorData()               { return armorData; }
    public void   setArmorData(String d)       { armorData = d; }
    public String getEnderChestData()          { return enderChestData; }
    public void   setEnderChestData(String d)  { enderChestData = d; }

    // ─────────────────────────────────────────────────────────────────────────
    // Vault
    // ─────────────────────────────────────────────────────────────────────────

    public String getVaultContents(int id)           { return vaultContents.get(id); }
    public void   setVaultContents(int id, String c) { vaultContents.put(id, c); }
    public String getVaultHash(int id)               { return vaultHashes.get(id); }
    public void   setVaultHash(int id, String h)     { vaultHashes.put(id, h); }
    public void   setVaultLastAccess(int id, long t) { vaultLastAccess.put(id, t); }

    // ─────────────────────────────────────────────────────────────────────────
    // Tags
    // ─────────────────────────────────────────────────────────────────────────

    public Set<String> getOwnedTags()         { return ownedTags; }
    public void        addOwnedTag(String t)  { ownedTags.add(t); }
    public String      getActiveTag()         { return activeTag; }
    public void        setActiveTag(String t) { activeTag = t; }

    // ─────────────────────────────────────────────────────────────────────────
    // Junk filter
    // ─────────────────────────────────────────────────────────────────────────

    public boolean     isFilterEnabled()            { return filterEnabled; }
    public void        setFilterEnabled(boolean v)  { filterEnabled = v; }
    public Set<String> getJunkFilter()              { return junkFilter; }
    public void        addJunkItem(String mat)      { junkFilter.add(mat); }
    public void        removeJunkItem(String mat)   { junkFilter.remove(mat); }
    public boolean     isJunkItem(Material mat)     { return junkFilter.contains(mat.name()); }

    // ─────────────────────────────────────────────────────────────────────────
    // Playtime & daily streak
    // ─────────────────────────────────────────────────────────────────────────

    public int         getPlaytimeSeconds()          { return playtimeSeconds; }
    public void        addPlaytime(int secs)         { playtimeSeconds += secs; }
    public Set<String> getClaimedPlaytimeRewards()   { return claimedPlaytimeRewards; }
    public boolean     hasClaimedPlaytime(String id) { return claimedPlaytimeRewards.contains(id); }
    public void        addClaimedPlaytime(String id) { claimedPlaytimeRewards.add(id); }
    public int         getDailyStreak()              { return dailyStreak; }
    public void        setDailyStreak(int s)         { dailyStreak = s; }
    public long        getLastDailyClaim()           { return lastDailyClaim; }
    public void        setLastDailyClaim(long t)     { lastDailyClaim = t; }

    // ─────────────────────────────────────────────────────────────────────────
    // Discord link
    // ─────────────────────────────────────────────────────────────────────────

    public boolean isDiscordLinked()                        { return discordLinked; }
    public void    setDiscordLinked(boolean v)              { discordLinked = v; }
    public long    getDiscordLinkedAt()                     { return discordLinkedAt; }
    public void    setDiscordLinkedAt(long t)               { discordLinkedAt = t; }
    public boolean isDiscordVerifyRewardClaimed()           { return discordVerifyRewardClaimed; }
    public void    setDiscordVerifyRewardClaimed(boolean v) { discordVerifyRewardClaimed = v; }

    // ─────────────────────────────────────────────────────────────────────────
    // NameMC / Parkour
    // ─────────────────────────────────────────────────────────────────────────

    public boolean hasClaimedNameMC()          { return claimedNameMC; }
    public void    setClaimedNameMC(boolean v) { claimedNameMC = v; }
    public long    getLastParkourClaim()       { return lastParkourClaim; }
    public void    setLastParkourClaim(long t) { lastParkourClaim = t; }

    // ─────────────────────────────────────────────────────────────────────────
    // Jail
    // ─────────────────────────────────────────────────────────────────────────

    public boolean     isJailed()                       { return jailed; }
    public void        setJailed(boolean v)             { jailed = v; }
    public int         getJailCredits()                 { return jailCredits; }
    public void        setJailCredits(int c)            { jailCredits = c; }
    public void        addJailCredit()                  { jailCredits++; }
    public boolean     isJailTaskFinished()             { return jailTaskFinished; }
    public void        setJailTaskFinished(boolean v)   { jailTaskFinished = v; }
    public Set<String> getJailFlags()                   { return jailFlags; }
    public String      getJailInventoryBackup()         { return jailInventoryBackup; }
    public void        setJailInventoryBackup(String d) { jailInventoryBackup = d; }
    public String      getJailArmorBackup()             { return jailArmorBackup; }
    public void        setJailArmorBackup(String d)     { jailArmorBackup = d; }

    public String      getStaffInventoryBackup()         { return staffInventoryBackup; }
    public void        setStaffInventoryBackup(String d) { staffInventoryBackup = d; }
    public String      getStaffArmorBackup()             { return staffArmorBackup; }
    public void        setStaffArmorBackup(String d)     { staffArmorBackup = d; }
    public boolean     isStaffModePersisted()            { return staffModePersisted; }
    public void        setStaffModePersisted(boolean b)  { staffModePersisted = b; }

    // ─────────────────────────────────────────────────────────────────────────
    // Bounty
    // ─────────────────────────────────────────────────────────────────────────

    public double getBounty()                { return bounty; }
    public void   setBounty(double v)        { bounty = v; }
    public int    getBountiesClaimedCount()  { return bountiesClaimedCount; }
    public void   addBountyClaimedCount()    { bountiesClaimedCount++; }
    public double getTotalBountyEarned()     { return totalBountyEarned; }
    public void   addBountyEarned(double a)  { totalBountyEarned += a; }

    // ─────────────────────────────────────────────────────────────────────────
    // Battle Pass reward tracking  (manager map is source of truth)
    // ─────────────────────────────────────────────────────────────────────────

    public void         addClaimedFreeReward(int level)    { claimedFreeRewards.add(level); }
    public void         addClaimedPremiumReward(int level) { claimedPremiumRewards.add(level); }
    public Set<Integer> getClaimedFreeRewards()            { return claimedFreeRewards; }
    public Set<Integer> getClaimedPremiumRewards()         { return claimedPremiumRewards; }

    // ─────────────────────────────────────────────────────────────────────────
    // Kit cooldowns (local copy — manager map is source of truth)
    // ─────────────────────────────────────────────────────────────────────────

    public Map<String, Long> getKitCooldowns() { return kitCooldowns; }

    // ─────────────────────────────────────────────────────────────────────────
    // Daily quests
    // ─────────────────────────────────────────────────────────────────────────

    @SuppressWarnings("unchecked")
    public <T> List<T> getDailyQuests()        { return (List<T>) dailyQuests; }

    public void setDailyQuests(List<?> quests) {
        dailyQuests.clear();
        if (quests != null) dailyQuests.addAll(quests);
    }

    public long getLastQuestReset()       { return lastQuestReset; }
    public void setLastQuestReset(long t) { lastQuestReset = t; }

    public long getCompetitiveDailyMs()       { return competitiveDailyMs; }
    public void setCompetitiveDailyMs(long t) { this.competitiveDailyMs = t; }

    public int  getQuestDailyStreak()                  { return questDailyStreak; }
    public void setQuestDailyStreak(int v)             { this.questDailyStreak = Math.max(0, v); }
    public boolean isQuestStreakFreezeAvailable()      { return questStreakFreezeAvailable; }
    public void setQuestStreakFreezeAvailable(boolean v) { this.questStreakFreezeAvailable = v; }
    public int  getQuestStreakFreezeWeekKey()          { return questStreakFreezeWeekKey; }
    public void setQuestStreakFreezeWeekKey(int v)     { this.questStreakFreezeWeekKey = v; }

    // ─────────────────────────────────────────────────────────────────────────
    // Apex Coins (AC)
    // ─────────────────────────────────────────────────────────────────────────

    public int  getApexCoins()          { return apexCoins; }
    public void setApexCoins(int v)     { apexCoins = Math.max(0, v); }
    public void addApexCoins(int v)     { apexCoins = Math.max(0, apexCoins + v); }

    public List<AwardedBalanceEntry> getAwardedBalances() { return awardedBalances; }

    public void addAwardedBalance(AwardedBalanceEntry entry) {
        if (awardedBalances == null) awardedBalances = new CopyOnWriteArrayList<>();
        awardedBalances.add(entry);
    }

    // ─────────────────────────────────────────────────────────────────────────
    // AFK pool
    // ─────────────────────────────────────────────────────────────────────────

    public String getAfkPoolRewardDay()        { return afkPoolRewardDay; }
    public void   setAfkPoolRewardDay(String d) { afkPoolRewardDay = d; }
    public int    getAfkPoolRewardsToday()      { return afkPoolRewardsToday; }
    public void   setAfkPoolRewardsToday(int n) { afkPoolRewardsToday = n; }

    // ─────────────────────────────────────────────────────────────────────────
    // Crate cosmetic (permission-driven, 15s cache)
    // ─────────────────────────────────────────────────────────────────────────

    public CrateCosmeticType getCrateCosmetic() {
        CrateManager crateManager = ApexCore.getInstance().getCrateManager();
        CrateCosmeticType defaultCosmetic = crateManager.getDefaultCosmetic();

        Player player = Bukkit.getPlayer(uuid);
        if (player == null || !player.isOnline()) return defaultCosmetic;

        long now = System.currentTimeMillis();
        if (now >= ccCooldown) {
            ccCooldown = now + 15_000L;
            crateCosmetic = defaultCosmetic; // reset before re-checking

            for (Map.Entry<CrateCosmeticType, String> entry : crateManager.getLoadedCosmetics().entrySet()) {
                CrateCosmeticType type = entry.getKey();
                if (type == defaultCosmetic) continue;
                if (!player.hasPermission(entry.getValue())) continue;
                crateCosmetic = type;
                return crateCosmetic;
            }
        }

        return crateCosmetic != null ? crateCosmetic : defaultCosmetic;
    }
}