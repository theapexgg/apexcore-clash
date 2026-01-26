package gg.theapex.core.events;

import gg.theapex.core.ApexCore;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.Location;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import java.util.LinkedList;
import java.util.Queue;
import java.util.UUID;

public class SumoEvent extends ArenaEvent {

    private final int deathY;
    private UUID fighter1;
    private UUID fighter2;
    private final Queue<UUID> fighterQueue = new LinkedList<>();
    private boolean roundInProgress = false;

    public SumoEvent(ApexCore plugin) {
        super(plugin, "Sumo");
        this.deathY = plugin.getConfig().getInt("locations.sumo.death-y", 145);
    }

    // --- Locations ---
    public Location getSpectatorLocation() { return parseLoc("locations.sumo.spectator"); }
    public Location getSpawn1() { return parseLoc("locations.sumo.spawn1"); }
    public Location getSpawn2() { return parseLoc("locations.sumo.spawn2"); }

    public void broadcast(String msg) {
        Bukkit.broadcastMessage(ChatColor.translateAlternateColorCodes('&', msg));
    }

    @Override
    public Location getSpawnLocation() {
        return getSpectatorLocation();
    }

    @Override
    public void onStartGame() {
        Location specLoc = getSpectatorLocation();
        if (specLoc == null) {
            broadcast("&cERROR: Sumo spectator location not set!");
            stop();
            return;
        }

        fighterQueue.clear();
        for (UUID uuid : players) {
            Player p = Bukkit.getPlayer(uuid);
            if (p != null) {
                p.teleport(specLoc);
                fighterQueue.add(uuid);
            }
        }

        broadcast("&e&lSUMO STARTED! &7Waiting for rounds to begin...");
        Bukkit.getScheduler().runTaskLater(plugin, this::startNextRound, 60L);
    }

    // --- Core Abstract Implementation ---
    @Override
    public void onEliminate(Player player) {
        // This method is called by the parent ArenaEvent.eliminate(player)
        // We handle the round logic here.

        UUID loserUUID = player.getUniqueId();

        // Remove from our internal queue/slots
        if (loserUUID.equals(fighter1)) fighter1 = null;
        else if (loserUUID.equals(fighter2)) fighter2 = null;
        fighterQueue.remove(loserUUID);

        // Teleport loser to spectator if they are still online/in event (as spectator)
        // Parent class handles adding them to 'spectators' list
        if (player.isOnline()) {
            player.teleport(getSpectatorLocation());
            // Optional: heal them back up so they don't die in spec
            player.setHealth(player.getMaxHealth());
        }

        // Logic for "Round End" vs "Game End"
        if (roundInProgress) {
            // Re-calc winner purely based on who is left in the slots
            // If we just cleared fighter1, then the "other guy" was fighter2.
            UUID actualWinner = (fighter1 != null) ? fighter1 : fighter2;

            Player winner = (actualWinner != null) ? Bukkit.getPlayer(actualWinner) : null;
            String winnerName = (winner != null) ? winner.getName() : "Unknown";

            broadcast("&a" + winnerName + " &7wins the round!");

            if (winner != null) {
                winner.playSound(winner.getLocation(), Sound.LEVEL_UP, 1f, 1f);
            }

            // Winner stays: ensure winner is in fighter1 slot for consistency
            if (fighter1 == null && fighter2 != null) {
                fighter1 = fighter2;
                fighter2 = null;
            }
            // If fighter1 won (fighter2 == null), they stay in fighter1 slot automatically.

            roundInProgress = false;
            Bukkit.getScheduler().runTaskLater(plugin, this::startNextRound, 40L);
        }
    }

    @Override
    public void onGameTick() {
        if (!roundInProgress) return;
        checkFall(fighter1);
        checkFall(fighter2);
    }

    private void checkFall(UUID uuid) {
        if (uuid == null) return;
        Player p = Bukkit.getPlayer(uuid);
        if (p == null || !p.isOnline()) {
            // Player logged out mid-fight
            eliminate(p != null ? p : Bukkit.getOfflinePlayer(uuid).getPlayer());
            return;
        }

        if (p.getLocation().getY() < deathY) {
            eliminate(p);
        }
    }

    // Override the public eliminate to ensure it calls super.eliminate() which triggers onEliminate()
    @Override
    public void eliminate(Player player) {
        if (!roundInProgress && players.contains(player.getUniqueId())) {
            // If they leave/die while waiting in queue/spec
            super.eliminate(player);
            return;
        }

        // Prevent double elimination if falling void + hit
        if (!roundInProgress) return;

        super.eliminate(player); // This calls onEliminate internally
    }

    private void startNextRound() {
        // If only 1 or 0 players left total, the parent class (ArenaEvent) checkWinner()
        // usually handles the game end. We check here to be safe.
        if (players.size() <= 1) {
            checkWinner();
            return;
        }

        // Fill empty slots
        if (fighter1 == null) fighter1 = getNextFighter();
        if (fighter2 == null) fighter2 = getNextFighter();

        // If we still don't have 2 fighters, something is wrong (maybe 1 guy left in queue)
        if (fighter1 == null || fighter2 == null) {
            // Technically should be handled by players.size() <= 1 check,
            // but if we have weird state, just try again later or end.
            if (players.size() > 1) {
                // Wait a bit, maybe someone glitched
                Bukkit.getScheduler().runTaskLater(plugin, this::startNextRound, 20L);
            } else {
                checkWinner();
            }
            return;
        }

        Player p1 = Bukkit.getPlayer(fighter1);
        Player p2 = Bukkit.getPlayer(fighter2);

        if (p1 == null || !p1.isOnline()) {
            eliminate(Bukkit.getOfflinePlayer(fighter1).getPlayer());
            return;
        }
        if (p2 == null || !p2.isOnline()) {
            eliminate(Bukkit.getOfflinePlayer(fighter2).getPlayer());
            return;
        }

        // Teleport to arena spawns
        p1.teleport(getSpawn1());
        p2.teleport(getSpawn2());

        // Prepare them
        prepareFighter(p1);
        prepareFighter(p2);

        roundInProgress = true;

        broadcast("");
        broadcast("&6&lSUMO ROUND");
        broadcast(" &f" + p1.getName() + " &7vs &f" + p2.getName());
        broadcast("");

        p1.playSound(p1.getLocation(), Sound.NOTE_PLING, 1f, 1f);
        p2.playSound(p2.getLocation(), Sound.NOTE_PLING, 1f, 1f);
    }

    private void prepareFighter(Player p) {
        p.setHealth(p.getMaxHealth());
        p.setFoodLevel(20);
        // Remove potion effects if any
        p.getActivePotionEffects().forEach(effect -> p.removePotionEffect(effect.getType()));
        // You could add Resistance here for 3 seconds to prevent spawn camping
    }

    private UUID getNextFighter() {
        if (fighterQueue.isEmpty()) return null;
        UUID uuid = fighterQueue.poll();

        // Validation: Ensure they are still in the player list
        if (!players.contains(uuid)) {
            return getNextFighter(); // Recursively find next valid
        }
        return uuid;
    }
}
