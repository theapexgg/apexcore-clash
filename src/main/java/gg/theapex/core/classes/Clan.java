package gg.theapex.core.classes;

import gg.theapex.core.ApexCore;
import gg.theapex.core.quests.Quest;
import gg.theapex.core.utils.BukkitSerialization;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import java.text.SimpleDateFormat;
import java.util.*;
import java.util.stream.Collectors;

public class Clan {

    private final UUID id;
    private final String name;
    private UUID leader;

    // UUID -> Rank Name
    private final Map<UUID, String> members = new HashMap<>();

    private double points;
    private int kills;
    private int deaths;
    private double balance = 0.0; // Clan Bank Money
    private boolean friendlyFire = false; // Friendly Fire Status

    private Map<UUID, String> memberNames = new HashMap<>();
    // Upgrades
    private int bardLevel = 1;
    private int vaultLevel = 1;

    // Quest/Missions Data
    private List<Quest> activeMissions = new ArrayList<>();
    private List<String> pendingRewards = new ArrayList<>();
    private List<String> bankLogs = new ArrayList<>(); // Bank logs

    // JSON Serialization
    private ItemStack[] vaultItems;
    private transient Inventory vault;

    public Clan(String name, UUID leader) {
        this.id = UUID.randomUUID();
        this.name = name;
        this.leader = leader;
        this.members.put(leader, "LEADER");
        this.points = 0;

        // best-effort cache
        String leaderName = Bukkit.getOfflinePlayer(leader).getName();
        if (leaderName != null) getMemberNames().put(leader, leaderName);
    }

    // ==========================================
    // BANK LOGS
    // ==========================================

    public void addLog(String log) {
        if (bankLogs == null) bankLogs = new ArrayList<>(); // Lazy Init prevents NPE
        if (bankLogs.size() > 20) bankLogs.remove(0);
        bankLogs.add(ChatColor.GRAY + "[" + new SimpleDateFormat("HH:mm").format(new Date()) + "] " + log);
    }

    public List<String> getLogs() { return bankLogs; }

    // ✅ ADDED THIS METHOD TO FIX COMPILATION ERROR
    public void setLogs(List<String> logs) {
        this.bankLogs = logs;
    }

    // ==========================================
    // FRIENDLY FIRE
    // ==========================================
    public boolean isFriendlyFire() { return friendlyFire; }
    public void setFriendlyFire(boolean friendlyFire) { this.friendlyFire = friendlyFire; }

    // ==========================================
    // BALANCE
    // ==========================================
    public double getBalance() { return balance; }
    public void setBalance(double balance) { this.balance = balance; }

    // Compatibility (OutpostManager)
    public void deposit(int amount) { this.balance += amount; }
    public void deposit(double amount) { this.balance += amount; }

    public void deposit(double amount, String player) {
        if (amount <= 0) return; // Prevent negative exploit
        this.balance += amount;
        addLog(ChatColor.GREEN + "+$" + String.format("%.0f", amount) + ChatColor.GRAY + " by " + player);

        // Auto-save to prevent data loss on crash
        ApexCore.getInstance().getClanManager().saveClan(this);
    }

    public boolean withdraw(double amount, String player) {
        if (amount <= 0) return false;
        if (this.balance < amount) return false;

        this.balance -= amount;
        addLog(ChatColor.RED + "-$" + String.format("%.0f", amount) + ChatColor.GRAY + " by " + player);

        // Auto-save
        ApexCore.getInstance().getClanManager().saveClan(this);
        return true;
    }


    // ==========================================
    // UPGRADE & VAULT
    // ==========================================
    public int getBardLevel() { return bardLevel; }
    public void setBardLevel(int bardLevel) { this.bardLevel = bardLevel; }
    public int getVaultLevel() { return vaultLevel; }
    public void setVaultLevel(int vaultLevel) { this.vaultLevel = vaultLevel; }

    public Inventory getVault() {
        int size = Math.min(54, Math.max(9, vaultLevel * 9));
        if (vault == null) {
            vault = Bukkit.createInventory(null, size, ChatColor.GOLD + name + "'s Vault");
            if (vaultItems != null && vaultItems.length > 0) {
                for (int i = 0; i < Math.min(vault.getSize(), vaultItems.length); i++) {
                    if (vaultItems[i] != null) vault.setItem(i, vaultItems[i]);
                }
            }
        } else if (vault.getSize() < size) {
            Inventory newVault = Bukkit.createInventory(null, size, ChatColor.GOLD + name + "'s Vault");
            newVault.setContents(vault.getContents());
            vault = newVault;
        }
        return vault;
    }

    public void saveVaultState() {
        if (vault != null) this.vaultItems = vault.getContents();
    }

    // ==========================================
    public List<ItemStack> depositItems(List<ItemStack> items) {
        Inventory v = getVault();
        // addItem returns the items that DID NOT fit
        HashMap<Integer, ItemStack> leftover = v.addItem(items.toArray(new ItemStack[0]));

        saveVaultState();
        ApexCore.getInstance().getClanManager().saveClan(this);

        // Return only what couldn't be stored
        return new ArrayList<>(leftover.values());
    }

    // ==========================================
    // CORE METHODS
    // ==========================================
    public UUID getId() { return id; }
    public String getName() { return name; }
    public UUID getLeader() { return leader; }
    public void setLeader(UUID leader) { this.leader = leader; }
    public Map<UUID, String> getMembers() { return members; }

    public void addMember(Player player) {
        members.put(player.getUniqueId(), "MEMBER");
        getMemberNames().put(player.getUniqueId(), player.getName());
    }

    public void addMember(UUID uuid) {
        members.put(uuid, "MEMBER");
        // name unknown here (will be lazily cached by getCachedMemberName)
    }

    public void removeMember(UUID uuid) {
        members.remove(uuid);
        if (memberNames != null) memberNames.remove(uuid);
    }
    public List<Player> getOnlineMembers() {
        return members.keySet().stream()
                .map(Bukkit::getPlayer)
                .filter(p -> p != null && p.isOnline())
                .collect(Collectors.toList());
    }

    public boolean isMember(UUID uuid) { return members.containsKey(uuid); }
    public boolean isCaptain(UUID uuid) {
        String rank = members.get(uuid);
        return rank != null && (rank.equalsIgnoreCase("CAPTAIN") || rank.equalsIgnoreCase("LEADER"));
    }
    public boolean isLeader(UUID uuid) { return leader.equals(uuid); }

    public void setRank(UUID uuid, String rank) {
        if (members.containsKey(uuid)) members.put(uuid, rank.toUpperCase());
    }

    public void broadcast(String message) {
        for (Player p : getOnlineMembers()) {
            p.sendMessage(ChatColor.translateAlternateColorCodes('&', "&6&lCLAN &8» &7" + message));
        }
    }

    /**
     * Returns a cached name for roster display.
     * Falls back to online player name, then OfflinePlayer lookup once (and caches it).
     */
    public String getCachedMemberName(UUID uuid) {
        if (uuid == null) return null;

        if (memberNames != null) {
            String cached = memberNames.get(uuid);
            if (cached != null && !cached.trim().isEmpty()) return cached;
        } else {
            memberNames = new HashMap<>();
        }

        Player online = Bukkit.getPlayer(uuid);
        if (online != null) {
            memberNames.put(uuid, online.getName());
            return online.getName();
        }

        // Last resort (can be slow if not cached by server, but only done once per UUID)
        String offName = Bukkit.getOfflinePlayer(uuid).getName();
        if (offName != null && !offName.trim().isEmpty()) {
            memberNames.put(uuid, offName);
            return offName;
        }

        return null;
    }

    public Map<UUID, String> getMemberNames() {
        if (memberNames == null) memberNames = new HashMap<>();
        return memberNames;
    }

    public void setMemberNames(Map<UUID, String> memberNames) {
        this.memberNames = (memberNames == null ? new HashMap<>() : memberNames);
    }

    // ==========================================
    // STATS & POINTS
    // ==========================================
    public double getPoints() { return points; }
    public void setPoints(double points) { this.points = points; }
    public void addPoints(double amount) { this.points += amount; }
    public int getKills() { return kills; }
    public void addKill() { this.kills++; }
    public int getDeaths() { return deaths; }
    public void addDeath() { this.deaths++; }
    public double getKDR() {
        if (deaths == 0) return kills;
        return (double) kills / deaths;
    }

    // ==========================================
    // REWARDS & MISSIONS
    // ==========================================
    public List<String> getPendingRewards() { return pendingRewards; }
    public void setPendingRewards(List<String> pendingRewards) { this.pendingRewards = pendingRewards; }
    public void addPendingReward(ItemStack item) {
        this.pendingRewards.add(BukkitSerialization.toBase64(new ItemStack[]{item}));
    }

    public List<Quest> getActiveMissions() { return activeMissions; }
    public void setActiveMissions(List<Quest> missions) { this.activeMissions = missions; }
}
