package gg.theapex.core.data;

import gg.theapex.core.clans.ClanRole;
import gg.theapex.core.clans.ClanVaultPermission;
import gg.theapex.core.quests.Quest;
import gg.theapex.core.utils.GuiTitles;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;

import java.text.SimpleDateFormat;
import java.util.*;

/**
 * Core Clan data model.
 * All fields are serialised to/from MongoDB via Gson.
 *
 * ADDED / CHANGED vs original dump:
 *  - announcement (String)             – clan MOTD shown on member login
 *  - tag (String, max 4 chars)         – short prefix e.g. [APEX]
 *  - kothWins (int)                    – KoTH captures credited to clan
 *  - maxMembers (int)                  – base 8, expandable via +1 slot upgrade
 *  - vaultPermissions (Map)            – per-role vault access flags
 *  - chatToggled (Set<UUID>)           – players with team chat locked on (/cc)
 *  - getOnlineMembers(), broadcast()   – utility helpers
 */
public class Clan {

    // ─── Identity ───────────────────────────────────────────────────────────
    private final String id;
    private String name;
    private String tag;           // 2-4 char tag, e.g. "APEX"
    private String announcement;  // MOTD, shown on member login
    private long createdAt;
    private long publicUpdatedAt;

    // ─── Roster ─────────────────────────────────────────────────────────────
    private Map<UUID, ClanRole> members = new LinkedHashMap<>();
    private UUID leader;
    private int maxMembers = 8;   // expandable by upgrade

    // ─── Stats ──────────────────────────────────────────────────────────────
    private int kills;
    private int deaths;
    private double points;
    private int kothWins;

    // ─── Economy ────────────────────────────────────────────────────────────
    private double balance;
    private List<String> logs = new ArrayList<>();

    /** Dedicated team point audit trail — separate from bank logs. */
    private List<String> pointHistory = new ArrayList<>();
    public static final String POINT_HISTORY_DELIM = "|";
    /** Keep every point history entry from the last 30 days. */
    public static final long POINT_HISTORY_RETENTION_MS = 30L * 24L * 60L * 60L * 1000L;

    // ─── Strikes ────────────────────────────────────────────────────────────
    private int strikes;
    /** Delimiter for strike records: timestamp|admin|reason */
    public static final String STRIKE_RECORD_DELIM = "|";
    private List<String> strikeRecords = new ArrayList<>();

    // ─── Upgrades ────────────────────────────────────────────────────────────
    private int vaultLevel      = 1;
    private int bardLevel       = 0; // legacy, kept for compat
    private int bardStrengthLevel = 0;
    private int bardSpeedLevel  = 0;
    private int bardJumpLevel   = 0;

    // ─── Settings ────────────────────────────────────────────────────────────
    private boolean friendlyFire = false;

    // ─── Nametag colour (Season 2 upgrade) ───────────────────────────────────
    // Stored as a single-char ChatColor char, e.g. "6" = GOLD, "9" = BLUE.
    // Null / empty means no custom colour (default white).
    private String nametagColorCode = null;

    // ─── Vault Permissions ────────────────────────────────────────────────
    /** Which roles can VIEW/DEPOSIT/WITHDRAW from the vault. Default: RECRUIT can view only. */
    private Map<String, Boolean> vaultPermissions = new LinkedHashMap<>();

    // ─── Runtime (not persisted) ─────────────────────────────────────────
    private transient Inventory vaultInventory;
    private transient String vaultBase64;          // persisted field backing the vault
    private transient Set<UUID> chatToggled = new HashSet<>(); // players locked into /cc

    // ─────────────────────────────────────────────────────────────────────────
    // Constructor
    // ─────────────────────────────────────────────────────────────────────────

    public Clan(String name, UUID leader) {
        this.id     = UUID.randomUUID().toString();
        this.name   = name;
        this.leader = leader;
        this.members.put(leader, ClanRole.LEADER);
        this.createdAt = System.currentTimeMillis();
        this.publicUpdatedAt = this.createdAt;
        initDefaultVaultPermissions();
    }

    /**
     * Called by ClanManager after Gson deserialization.
     * Gson uses Unsafe.allocateInstance(), bypassing the constructor, so
     * inline field initializers do NOT run for fields missing in the JSON
     * document (e.g. fields added after the team was first persisted).
     * This method null-checks every collection and re-initialises any that
     * were not populated by the deserialiser.
     */
    public void initCollections() {
        if (members         == null) members         = new LinkedHashMap<>();
        if (logs            == null) logs             = new ArrayList<>();
        if (pointHistory    == null) pointHistory     = new ArrayList<>();
        if (strikeRecords   == null) strikeRecords    = new ArrayList<>();
        if (pendingRewards  == null) pendingRewards   = new ArrayList<>();
        if (memberNameCache == null) memberNameCache  = new LinkedHashMap<>();
        if (vaultPermissions == null) {
            vaultPermissions = new LinkedHashMap<>();
            initDefaultVaultPermissions();
        } else if (vaultPermissions.isEmpty()) {
            initDefaultVaultPermissions();
        }
        if (chatToggled    == null) chatToggled    = new HashSet<>();
        if (activeMissions == null) activeMissions = new ArrayList<>();
    }

    private void initDefaultVaultPermissions() {
        // Default permissions: RECRUIT=view, MEMBER=view+deposit, CAPTAIN+=full
        vaultPermissions.put("RECRUIT_VIEW",    true);
        vaultPermissions.put("RECRUIT_DEPOSIT",  false);
        vaultPermissions.put("RECRUIT_WITHDRAW", false);
        vaultPermissions.put("MEMBER_VIEW",      true);
        vaultPermissions.put("MEMBER_DEPOSIT",   true);
        vaultPermissions.put("MEMBER_WITHDRAW",  false);
        vaultPermissions.put("CAPTAIN_VIEW",     true);
        vaultPermissions.put("CAPTAIN_DEPOSIT",  true);
        vaultPermissions.put("CAPTAIN_WITHDRAW", true);
        vaultPermissions.put("LEADER_VIEW",      true);
        vaultPermissions.put("LEADER_DEPOSIT",   true);
        vaultPermissions.put("LEADER_WITHDRAW",  true);
    }

    // ─────────────────────────────────────────────────────────────────────────
    // Vault helpers
    // ─────────────────────────────────────────────────────────────────────────

    public Inventory getVault() {
        if (vaultInventory == null) {
            int size = Math.max(9, vaultLevel * 9);
            vaultInventory = Bukkit.createInventory(new VaultHolder(id), size,
                    GuiTitles.action("TEAM VAULT", name));
            if (vaultBase64 != null && !vaultBase64.isEmpty()) {
                try {
                    ItemStack[] items = gg.theapex.core.utils.BukkitSerialization
                            .itemStackArrayFromBase64(vaultBase64);
                    for (int i = 0; i < Math.min(items.length, vaultInventory.getSize()); i++) {
                        vaultInventory.setItem(i, items[i]);
                    }
                } catch (Exception ignored) {}
            }
        }
        return vaultInventory;
    }

    /** InventoryHolder for team vaults — preferred over title parsing for logs/listeners. */
    public static final class VaultHolder implements InventoryHolder {
        private final String clanId;

        public VaultHolder(String clanId) {
            this.clanId = clanId;
        }

        public String getClanId() {
            return clanId;
        }

        @Override
        public Inventory getInventory() {
            return null;
        }
    }

    public void saveVaultState() {
        if (vaultInventory != null) {
            vaultBase64 = gg.theapex.core.utils.BukkitSerialization
                    .toBase64(vaultInventory.getContents());
        }
    }

    /** Returns whether the given role has a specific vault permission. */
    public boolean hasVaultPermission(ClanRole role, ClanVaultPermission perm) {
        String key = role.name() + "_" + perm.name();
        return vaultPermissions.getOrDefault(key, false);
    }

    public void setVaultPermission(ClanRole role, ClanVaultPermission perm, boolean value) {
        vaultPermissions.put(role.name() + "_" + perm.name(), value);
    }

    // ─────────────────────────────────────────────────────────────────────────
    // Members
    // ─────────────────────────────────────────────────────────────────────────

    public void addMember(UUID uuid) {
        members.put(uuid, ClanRole.RECRUIT);
    }

    public void removeMember(UUID uuid) {
        members.remove(uuid);
        if (chatToggled != null) chatToggled.remove(uuid);
    }

    public Map<UUID, ClanRole> getMembers() { return members; }

    public ClanRole getRole(UUID uuid) {
        return members.getOrDefault(uuid, null);
    }

    public boolean isLeader(UUID uuid) {
        ClanRole r = members.get(uuid);
        return r == ClanRole.LEADER;
    }

    public boolean isCaptain(UUID uuid) {
        ClanRole r = members.get(uuid);
        return r != null && r.isAtLeast(ClanRole.CAPTAIN);
    }

    public List<Player> getOnlineMembers() {
        List<Player> online = new ArrayList<>();
        for (UUID uuid : members.keySet()) {
            Player p = Bukkit.getPlayer(uuid);
            if (p != null && p.isOnline()) online.add(p);
        }
        return online;
    }

    /** Broadcasts a message to all online team members. */
    public void broadcast(String message) {
        for (Player p : getOnlineMembers()) {
            p.sendMessage(message);
        }
    }

    // ─────────────────────────────────────────────────────────────────────────
// Member name cache
// ─────────────────────────────────────────────────────────────────────────

    private Map<UUID, String> memberNameCache = new LinkedHashMap<>();

    /** Called by ClanManager.joinClan() and cacheClan() to store the name. */
    public void cacheMemberName(UUID uuid, String name) {
        memberNameCache.put(uuid, name);
    }

    /** Returns the cached offline name, or null if not yet cached. */
    public String getCachedMemberName(UUID uuid) {
        return memberNameCache.get(uuid);
    }

// ─────────────────────────────────────────────────────────────────────────
// Role helpers (used by ClanCommand promote/demote)
// ─────────────────────────────────────────────────────────────────────────

    /** Sets a member's role by string name. e.g. "CAPTAIN", "MEMBER" */
    public void setRank(UUID uuid, String roleName) {
        if (!members.containsKey(uuid)) return;
        try {
            members.put(uuid, ClanRole.valueOf(roleName.toUpperCase()));
        } catch (IllegalArgumentException ignored) {}
    }

// ─────────────────────────────────────────────────────────────────────────
// Vault item deposit (used by OutpostManager)
// ─────────────────────────────────────────────────────────────────────────

    /**
     * Attempts to deposit items into the team vault.
     * Returns any items that didn't fit (vault full).
     */
    public List<ItemStack> depositItems(List<ItemStack> items) {
        Inventory vault = getVault();
        List<ItemStack> leftovers = new ArrayList<>();
        for (ItemStack item : items) {
            if (item == null) continue;
            Map<Integer, ItemStack> failed = vault.addItem(item.clone());
            leftovers.addAll(failed.values());
        }
        saveVaultState();
        return leftovers;
    }

// ─────────────────────────────────────────────────────────────────────────
// Pending rewards (offline vault overflow queue)
// ─────────────────────────────────────────────────────────────────────────

    private List<String> pendingRewards = new ArrayList<>(); // base64 encoded

    /**
     * Queues an item as a pending reward (given when vault has space / member logs in).
     */
    public void addPendingReward(ItemStack item) {
        if (item == null) return;
        String encoded = gg.theapex.core.utils.BukkitSerialization
                .toBase64(new ItemStack[]{item});
        pendingRewards.add(encoded);
    }

    public List<String> getPendingRewards() { return pendingRewards; }

    public void clearPendingRewards() { pendingRewards.clear(); }

    // ─────────────────────────────────────────────────────────────────────────
    // Stats
    // ─────────────────────────────────────────────────────────────────────────

    public void addKill()  { kills++;  }
    public void addDeath() { deaths++; }
    public void addKothWin() { kothWins++; }
    public void addPoints(double p) { points += p; }

    public double getKDR() {
        return deaths == 0 ? kills : (double) kills / deaths;
    }

    // ─────────────────────────────────────────────────────────────────────────
    // Economy
    // ─────────────────────────────────────────────────────────────────────────

    public void deposit(double amount, String source) {
        balance += amount;
        addLog(ChatColor.GREEN + "+" + String.format("%.2f", amount)
                + ChatColor.GRAY + " from " + source);
        appendStaffBankLog(source, "+" + String.format("%.2f", amount) + " from " + source, "deposit", amount, source);
    }

    /** Convenience overload — used by OutpostManager and other internal systems. */
    public void deposit(double amount) {
        deposit(amount, "System");
    }

    public boolean withdraw(double amount, String playerName) {
        if (balance < amount) return false;
        balance -= amount;
        addLog(org.bukkit.ChatColor.RED + "-" + String.format("%.2f", amount)
                + org.bukkit.ChatColor.GRAY + " by " + playerName);
        appendStaffBankLog(playerName, "-" + String.format("%.2f", amount) + " by " + playerName, "withdraw", amount, playerName);
        return true;
    }

    private void addLog(String entry) {
        String timestamp = new SimpleDateFormat("MM/dd HH:mm").format(new Date());
        logs.add(org.bukkit.ChatColor.DARK_GRAY + "[" + timestamp + "] " + entry);
        if (logs.size() > 50) logs.remove(0);
    }

    /**
     * Appends a point history entry.
     * Format: epochMillis|source|baseAmount|appliedAmount|player|detail
     */
    public void addPointHistoryEntry(String source, double baseAmount, double appliedAmount,
                                     String playerName, String detail, int maxEntries) {
        String safeSource = (source == null || source.trim().isEmpty()) ? "unknown" : source.trim();
        String safePlayer = (playerName == null || playerName.trim().isEmpty()) ? "system" : playerName.trim();
        String safeDetail = detail == null ? "" : detail.replace(POINT_HISTORY_DELIM, "/");
        String entry = System.currentTimeMillis() + POINT_HISTORY_DELIM
                + safeSource + POINT_HISTORY_DELIM
                + String.format("%.4f", baseAmount) + POINT_HISTORY_DELIM
                + String.format("%.4f", appliedAmount) + POINT_HISTORY_DELIM
                + safePlayer + POINT_HISTORY_DELIM
                + safeDetail;
        pointHistory.add(entry);

        // Time-based retention: keep every entry from the last 30 days so daily
        // breakdowns are complete. Entries are chronological, so stop pruning at
        // the first entry inside the window.
        long cutoff = System.currentTimeMillis() - POINT_HISTORY_RETENTION_MS;
        java.util.Iterator<String> it = pointHistory.iterator();
        while (it.hasNext()) {
            String existing = it.next();
            int delim = existing.indexOf(POINT_HISTORY_DELIM);
            if (delim <= 0) { it.remove(); continue; }
            try {
                if (Long.parseLong(existing.substring(0, delim)) < cutoff) {
                    it.remove();
                } else {
                    break;
                }
            } catch (NumberFormatException ex) {
                it.remove();
            }
        }

        // Size cap is only a safety net so persisted documents stay bounded.
        int cap = Math.max(1000, maxEntries);
        while (pointHistory.size() > cap) {
            pointHistory.remove(0);
        }
    }

    /** @deprecated Use {@link #addPointHistoryEntry} via ClanManager.modifyCompetitivePoints. */
    @Deprecated
    public void addContributionLog(String source, double amount, String playerName) {
        addPointHistoryEntry(source, amount, amount, playerName, "", 200);
        appendStaffBankLog(playerName, "+CP " + String.format("%.2f", amount) + " source=" + source,
                "contribution", amount, playerName);
    }

    private void appendStaffBankLog(String actorName, String change, String action, double amount, String related) {
        gg.theapex.core.ApexCore core = gg.theapex.core.ApexCore.getInstance();
        if (core == null || core.getStaffLogManager() == null) return;
        java.util.Map<String, Object> details = new java.util.LinkedHashMap<String, Object>();
        details.put("action", action);
        details.put("amount", amount);
        details.put("related", related);
        details.put("change", change);
        String summary = name + " bank: " + change;
        core.getStaffLogManager().append(
                gg.theapex.core.stafflogs.StaffLogType.CLAN_BANK,
                null, actorName,
                null, name,
                summary, details);
    }

    /** Parses a point history entry. Returns null if malformed. */
    public static String[] parsePointHistoryEntry(String entry) {
        if (entry == null) return null;
        String[] parts = entry.split("\\" + POINT_HISTORY_DELIM, 6);
        return parts.length >= 5 ? parts : null;
    }

    /** Bank transaction logs only — excludes legacy +CP lines mixed into logs. */
    public List<String> getBankLogs() {
        List<String> bankLogs = new ArrayList<>();
        if (logs == null) return bankLogs;
        for (String log : logs) {
            if (log == null) continue;
            String stripped = ChatColor.stripColor(log);
            if (stripped != null && stripped.contains("+CP ")) continue;
            bankLogs.add(log);
        }
        return bankLogs;
    }

    public void adminSetBalance(double newBalance, String staffName) {
        balance = Math.max(0, newBalance);
        addLog(ChatColor.YELLOW + "set to " + String.format("%.2f", balance)
                + ChatColor.GRAY + " by admin " + staffName);
    }

    public void adminModifyBalance(double delta, String action, String staffName) {
        if (delta >= 0) {
            balance += delta;
            addLog(ChatColor.GREEN + "+" + String.format("%.2f", delta)
                    + ChatColor.GRAY + " admin-" + action + " by " + staffName);
        } else {
            balance = Math.max(0, balance + delta);
            addLog(ChatColor.RED + "-" + String.format("%.2f", Math.abs(delta))
                    + ChatColor.GRAY + " admin-" + action + " by " + staffName);
        }
    }

    // ─────────────────────────────────────────────────────────────────────────
    // Strikes
    // ─────────────────────────────────────────────────────────────────────────

    public void addStrike(String reason, String adminName) {
        strikes++;
        strikeRecords.add(System.currentTimeMillis() + STRIKE_RECORD_DELIM + adminName + STRIKE_RECORD_DELIM + reason);
    }

    /** Parses a strike record (supports legacy colon format). */
    public static String[] parseStrikeRecord(String record) {
        if (record == null) return null;
        if (record.contains(STRIKE_RECORD_DELIM)) {
            String[] parts = record.split("\\" + STRIKE_RECORD_DELIM, 3);
            if (parts.length >= 2) return parts;
        }
        String[] legacy = record.split(":", 3);
        return legacy.length >= 2 ? legacy : null;
    }

    public void removeLastStrike() {
        if (strikes > 0) {
            strikes--;
            if (!strikeRecords.isEmpty()) strikeRecords.remove(strikeRecords.size() - 1);
        }
    }

    public void clearStrikes() {
        strikes = 0;
        strikeRecords.clear();
    }

    // ─────────────────────────────────────────────────────────────────────────
    // Team Chat Toggle (/cc)
    // ─────────────────────────────────────────────────────────────────────────

    public boolean isChatToggled(UUID uuid) {
        if (chatToggled == null) chatToggled = new HashSet<>();
        return chatToggled.contains(uuid);
    }

    public void toggleChat(UUID uuid) {
        if (chatToggled == null) chatToggled = new HashSet<>();
        if (chatToggled.contains(uuid)) chatToggled.remove(uuid);
        else chatToggled.add(uuid);
    }

    // ─────────────────────────────────────────────────────────────────────────
    // Getters / Setters
    // ─────────────────────────────────────────────────────────────────────────

    public String getId()                     { return id; }
    public String getName()                   { return name; }
    public void   setName(String name)        { this.name = name; }

    public String getTag()                    { return tag != null ? tag : ""; }
    public void   setTag(String tag)          { this.tag = tag; }

    public String getAnnouncement()           { return announcement != null ? announcement : ""; }
    public long   getCreatedAt()              { return createdAt; }
    public void   setCreatedAt(long value)    { this.createdAt = Math.max(0L, value); }
    public long   getPublicUpdatedAt()        { return publicUpdatedAt; }
    public void   touchPublicUpdatedAt()      { this.publicUpdatedAt = System.currentTimeMillis(); }
    public void   setAnnouncement(String a)   { this.announcement = a; }

    public UUID   getLeader()                 { return leader; }
    public void   setLeader(UUID leader)      { this.leader = leader; }

    public int    getMaxMembers()             { return maxMembers; }
    public void   setMaxMembers(int m)        { this.maxMembers = m; }

    public int    getKills()                  { return kills; }
    public int    getDeaths()                 { return deaths; }
    public double getPoints()                 { return points; }
    public void   setPoints(double p)         { this.points = p; }
    public int    getKothWins()               { return kothWins; }

    public double getBalance()                { return balance; }
    public List<String> getLogs()             { return logs; }
    public List<String> getPointHistory()     { return pointHistory; }

    public int    getStrikes()                { return strikes; }
    public List<String> getStrikeRecords()    { return strikeRecords; }

    public int    getVaultLevel()             { return vaultLevel; }
    public void   setVaultLevel(int l)        { this.vaultLevel = l; vaultInventory = null; }

    public int    getBardLevel()              { return bardLevel; }
    public void   setBardLevel(int l)         { this.bardLevel = l; }
    public int    getBardStrengthLevel()      { return bardStrengthLevel; }
    public void   setBardStrengthLevel(int l) { this.bardStrengthLevel = l; }
    public int    getBardSpeedLevel()         { return bardSpeedLevel; }
    public void   setBardSpeedLevel(int l)    { this.bardSpeedLevel = l; }
    public int    getBardJumpLevel()          { return bardJumpLevel; }
    public void   setBardJumpLevel(int l)     { this.bardJumpLevel = l; }

    public boolean isFriendlyFire()               { return friendlyFire; }
    public void    setFriendlyFire(boolean ff)     { this.friendlyFire = ff; }

    public Map<String,Boolean> getVaultPermissions() { return vaultPermissions; }

// ─────────────────────────────────────────────────────────────────────────
// Active Missions / Quests
// ─────────────────────────────────────────────────────────────────────────

    private List<Quest> activeMissions = new ArrayList<>();

    public List<Quest> getActiveMissions() {
        if (activeMissions == null) activeMissions = new ArrayList<>();
        return activeMissions;
    }

    public void setActiveMissions(List<Quest> missions) {
        this.activeMissions = missions;
    }

    public void clearMissions() {
        if (activeMissions != null) activeMissions.clear();
    }

    // ─── Nametag color ────────────────────────────────────────────────────────

    /** Returns the ChatColor code char (e.g. "6" for GOLD) or null for default. */
    public String getNametagColorCode() { return nametagColorCode; }

    public void setNametagColorCode(String code) {
        // Accept null (reset) or single valid ChatColor code char
        if (code == null || code.isEmpty()) { nametagColorCode = null; return; }
        char c = code.charAt(0);
        if (ChatColor.getByChar(c) != null) nametagColorCode = String.valueOf(c);
    }

    /** Returns the translated ChatColor string, or ChatColor.WHITE if unset. */
    public String getNametagColorFormatted() {
        if (nametagColorCode == null || nametagColorCode.isEmpty()) return ChatColor.WHITE.toString();
        ChatColor cc = ChatColor.getByChar(nametagColorCode.charAt(0));
        return cc != null ? cc.toString() : ChatColor.WHITE.toString();
    }
}
