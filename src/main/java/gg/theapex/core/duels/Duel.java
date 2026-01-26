package gg.theapex.core.duels;

import gg.theapex.core.ApexCore;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.scheduler.BukkitRunnable;
import java.util.UUID;

public class Duel {
    private final Player player1;
    private final Player player2;
    private final DuelKit kit;
    private final Location spawn1;
    private final Location spawn2;
    private final DuelState state1;
    private final DuelState state2;

    // Kept private, but exposed via isActive()
    private boolean active = false;
    private long startTime;

    public Duel(Player p1, Player p2, DuelKit kit, Location spawn1, Location spawn2) {
        this.player1 = p1;
        this.player2 = p2;
        this.kit = kit;
        this.spawn1 = spawn1;
        this.spawn2 = spawn2;
        this.state1 = new DuelState(p1);
        this.state2 = new DuelState(p2);
    }

    // ✅ FIX: Added Getter
    public boolean isActive() {
        return active;
    }

    public void start() {
        this.active = true;
        this.startTime = System.currentTimeMillis();
        preparePlayer(player1, spawn1);
        preparePlayer(player2, spawn2);
        startMessage(player1, player2);
        startMessage(player2, player1);
    }

    private void preparePlayer(Player p, Location loc) {
        p.teleport(loc);
        p.setHealth(p.getMaxHealth());
        p.setFoodLevel(20);
        p.getActivePotionEffects().forEach(effect -> p.removePotionEffect(effect.getType()));
        kit.applyKit(p);
        p.playSound(p.getLocation(), Sound.LEVEL_UP, 1f, 1f);
    }

    private void startMessage(Player p, Player opponent) {
        p.sendMessage("");
        p.sendMessage("§6§l━━━━━━━━━━━━━━━━━━━━━━━━━━━━");
        p.sendMessage("§e§l   DUEL STARTED");
        p.sendMessage("§7   Opponent: §c" + opponent.getName());
        p.sendMessage("§7   Kit: §f" + kit.getDisplayName());
        p.sendMessage("§6§l━━━━━━━━━━━━━━━━━━━━━━━━━━━━");
        p.sendMessage("");
    }

    public void end(Player winner) {
        if (!active) return;
        this.active = false;

        Player loser = winner.equals(player1) ? player2 : player1;
        endMessage(winner, loser, winner);
        endMessage(loser, winner, winner);

        new BukkitRunnable() {
            @Override
            public void run() {
                if (player1.isOnline()) {
                    state1.restore(player1);
                    player1.teleport(ApexCore.getInstance().getSpawnManager().getSpawnLocation());
                }
                if (player2.isOnline()) {
                    state2.restore(player2);
                    player2.teleport(ApexCore.getInstance().getSpawnManager().getSpawnLocation());
                }
            }
        }.runTaskLater(ApexCore.getInstance(), 60L);
    }

    private void endMessage(Player p, Player opponent, Player winner) {
        p.sendMessage("");
        p.sendMessage("§6§l━━━━━━━━━━━━━━━━━━━━━━━━━━━━");
        p.sendMessage("§e§l   DUEL ENDED");
        p.sendMessage("§7   Winner: §a" + winner.getName());
        p.sendMessage("§6§l━━━━━━━━━━━━━━━━━━━━━━━━━━━━");
        p.sendMessage("");
    }

    public boolean isParticipant(Player p) {
        return p.getUniqueId().equals(player1.getUniqueId()) ||
                p.getUniqueId().equals(player2.getUniqueId());
    }

    public Player getOpponent(Player p) {
        if (p.equals(player1)) return player2;
        if (p.equals(player2)) return player1;
        return null;
    }

    public Location getSpawn1() { return spawn1; }
    public Location getSpawn2() { return spawn2; }
}
