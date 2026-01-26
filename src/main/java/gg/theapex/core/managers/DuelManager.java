package gg.theapex.core.managers;

import gg.theapex.core.ApexCore;
import gg.theapex.core.duels.Duel;
import gg.theapex.core.duels.DuelKit;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.Location;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.scheduler.BukkitRunnable;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

public class DuelManager {
    private final ApexCore plugin;
    private final List<Duel> activeDuels = new ArrayList<>();

    // Map: Sender -> Target (Pending Requests)
    private final Map<UUID, UUID> duelRequests = new ConcurrentHashMap<>();
    private final Map<UUID, DuelKit> requestKits = new ConcurrentHashMap<>();

    // Map: Player -> Target (Who they are selecting a kit for)
    private final Map<UUID, UUID> selectingKitFor = new ConcurrentHashMap<>();

    private final List<ArenaPair> availableArenas = new ArrayList<>();

    public DuelManager(ApexCore plugin) {
        this.plugin = plugin;
        loadArenas();
    }

    private void loadArenas() {
        availableArenas.clear();
        if (plugin.getConfig().getConfigurationSection("duels.arenas") == null) {
            plugin.getLogger().warning("No duel arenas found in config!");
            return;
        }

        for (String key : plugin.getConfig().getConfigurationSection("duels.arenas").getKeys(false)) {
            String path = "duels.arenas." + key;
            Location loc1 = parseConfigLoc(path + ".pos1");
            Location loc2 = parseConfigLoc(path + ".pos2");

            if (loc1 != null && loc2 != null) {
                availableArenas.add(new ArenaPair(loc1, loc2));
            }
        }
        plugin.getLogger().info("[DuelManager] Loaded " + availableArenas.size() + " arenas.");
    }

    private Location parseConfigLoc(String path) {
        String s = plugin.getConfig().getString(path);
        if (s == null) return null;
        try {
            String[] parts = s.split(":");
            return new Location(
                    Bukkit.getWorld(parts[0]),
                    Double.parseDouble(parts[1]),
                    Double.parseDouble(parts[2]),
                    Double.parseDouble(parts[3]),
                    Float.parseFloat(parts[4]),
                    Float.parseFloat(parts[5])
            );
        } catch (Exception e) { return null; }
    }

    public void openKitSelectionGUI(Player player, Player target) {
        selectingKitFor.put(player.getUniqueId(), target.getUniqueId());

        Inventory inv = Bukkit.createInventory(null, 27, "Select Duel Kit");

        int slot = 10;
        for (DuelKit kit : DuelKit.values()) {
            ItemStack icon = new ItemStack(kit.getIcon());
            ItemMeta meta = icon.getItemMeta();
            meta.setDisplayName(ChatColor.GOLD + kit.getDisplayName());
            List<String> lore = new ArrayList<>();
            lore.add(ChatColor.GRAY + "Click to challenge");
            lore.add("");
            for (String line : kit.getDescription()) {
                lore.add(ChatColor.YELLOW + line);
            }
            meta.setLore(lore);
            icon.setItemMeta(meta);

            if (slot < 27) inv.setItem(slot++, icon);
        }

        player.openInventory(inv);
    }

    public void sendRequest(Player sender, DuelKit kit) {
        UUID targetUUID = selectingKitFor.remove(sender.getUniqueId());
        if (targetUUID == null) return;

        Player target = Bukkit.getPlayer(targetUUID);
        if (target == null) {
            sender.sendMessage(ChatColor.RED + "Player is no longer online.");
            return;
        }

        if (isInDuel(target) || isInDuel(sender)) {
            sender.sendMessage(ChatColor.RED + "One of you is already in a duel.");
            return;
        }

        duelRequests.put(sender.getUniqueId(), target.getUniqueId());
        requestKits.put(sender.getUniqueId(), kit);

        sender.sendMessage(ChatColor.GREEN + "Duel request sent to " + target.getName() + " (" + kit.getDisplayName() + ")");
        target.sendMessage("");
        target.sendMessage(ChatColor.GOLD + "⚔ DUEL REQUEST");
        target.sendMessage(ChatColor.YELLOW + "From: " + ChatColor.WHITE + sender.getName());
        target.sendMessage(ChatColor.YELLOW + "Kit: " + ChatColor.WHITE + kit.getDisplayName());
        target.sendMessage(ChatColor.GRAY + "Type " + ChatColor.GREEN + "/duel accept " + ChatColor.GRAY + "to fight!");
        target.sendMessage("");

        new BukkitRunnable() {
            @Override
            public void run() {
                if (duelRequests.containsKey(sender.getUniqueId()) &&
                        duelRequests.get(sender.getUniqueId()).equals(target.getUniqueId())) {

                    duelRequests.remove(sender.getUniqueId());
                    requestKits.remove(sender.getUniqueId());

                    if (sender.isOnline()) sender.sendMessage(ChatColor.GRAY + "Duel request to " + target.getName() + " expired.");
                }
            }
        }.runTaskLater(plugin, 600L);
    }

    public boolean acceptDuel(Player target) {
        UUID senderUUID = null;

        for (Map.Entry<UUID, UUID> entry : duelRequests.entrySet()) {
            if (entry.getValue().equals(target.getUniqueId())) {
                senderUUID = entry.getKey();
                break;
            }
        }

        if (senderUUID == null) return false;

        Player sender = Bukkit.getPlayer(senderUUID);
        if (sender == null) {
            target.sendMessage(ChatColor.RED + "Challenger is no longer online.");
            duelRequests.remove(senderUUID);
            return false;
        }

        if (isInDuel(sender)) {
            target.sendMessage(ChatColor.RED + sender.getName() + " is already in a match.");
            duelRequests.remove(senderUUID);
            return false;
        }

        DuelKit kit = requestKits.get(senderUUID);
        ArenaPair arena = getFreeArena();

        if (arena == null) {
            target.sendMessage(ChatColor.RED + "No arenas available! Try again shortly.");
            sender.sendMessage(ChatColor.RED + "Duel accepted but no arenas available.");
            return false;
        }

        duelRequests.remove(senderUUID);
        requestKits.remove(senderUUID);

        startDuel(sender, target, kit, arena);
        return true;
    }

    public boolean denyDuel(Player target) {
        UUID senderUUID = null;
        for (Map.Entry<UUID, UUID> entry : duelRequests.entrySet()) {
            if (entry.getValue().equals(target.getUniqueId())) {
                senderUUID = entry.getKey();
                break;
            }
        }

        if (senderUUID == null) return false;

        duelRequests.remove(senderUUID);
        requestKits.remove(senderUUID);

        Player sender = Bukkit.getPlayer(senderUUID);
        if (sender != null) {
            sender.sendMessage(ChatColor.RED + target.getName() + " denied your duel request.");
        }
        return true;
    }

    public boolean isInDuel(Player player) {
        return activeDuels.stream().anyMatch(d -> d.isParticipant(player));
    }

    // ✅ ADDED: Required by DuelListener
    public Duel getDuel(Player player) {
        for (Duel d : activeDuels) {
            if (d.isParticipant(player)) return d;
        }
        return null;
    }

    // ✅ ADDED: Required by DuelListener to safely end and cleanup
    public void endDuel(Duel duel, Player winner) {
        if (!activeDuels.contains(duel)) return;
        duel.end(winner);
        activeDuels.remove(duel);
    }

    private void startDuel(Player p1, Player p2, DuelKit kit, ArenaPair arena) {
        Duel duel = new Duel(p1, p2, kit, arena.loc1, arena.loc2);
        activeDuels.add(duel);
        duel.start();
    }

    public void removeDuel(Duel duel) {
        activeDuels.remove(duel);
    }

    private ArenaPair getFreeArena() {
        if (availableArenas.isEmpty()) return null;

        for (ArenaPair pair : availableArenas) {
            boolean occupied = false;
            for (Duel d : activeDuels) {
                if (d.getSpawn1().equals(pair.loc1) || d.getSpawn2().equals(pair.loc2)) {
                    occupied = true;
                    break;
                }
            }
            if (!occupied) return pair;
        }
        return null;
    }

    private static class ArenaPair {
        Location loc1, loc2;
        ArenaPair(Location l1, Location l2) { this.loc1 = l1; this.loc2 = l2; }
    }
}
