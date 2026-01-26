package gg.theapex.core.events;

import com.sk89q.worldguard.bukkit.WGBukkit;
import com.sk89q.worldguard.protection.managers.RegionManager;
import com.sk89q.worldguard.protection.regions.ProtectedRegion;
import gg.theapex.core.ApexCore;
import gg.theapex.core.classes.Clan;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.List;

public class KothEvent extends GameEvent {

    private final ApexCore plugin;
    private final String regionName;
    private final int maxTime;

    private Player dominantPlayer = null;  // 👑 FIRST player who entered
    private Clan cappingClan = null;       // Clan gets rewards
    private int timer;
    private final String prefix = "&6&lKing of The Hill &8» &r";

    public KothEvent(ApexCore plugin, int maxTime) {
        super("KOTH");
        this.plugin = plugin;
        this.regionName = "koth1_cap";
        this.maxTime = maxTime;
        this.timer = maxTime;
    }

    @Override
    public void start() {
        this.active = true;
        this.timer = maxTime;
        this.dominantPlayer = null;
        this.cappingClan = null;

        Bukkit.broadcastMessage(ChatColor.translateAlternateColorCodes('&',
                prefix + "&eKing of the Hill &7has started!"));
        Bukkit.broadcastMessage(ChatColor.translateAlternateColorCodes('&',
                prefix + "&7First clan to hold the zone for &e" + (maxTime / 60) + " minutes &7wins for their clan!"));
    }

    @Override
    public void stop() {
        this.active = false;
        if (cappingClan != null && dominantPlayer != null) { // Ensure dominantPlayer exists
            Bukkit.broadcastMessage(ChatColor.translateAlternateColorCodes('&',
                    prefix + "&6" + cappingClan.getName() + " &7(&f" + dominantPlayer.getName() + "&7) &7has captured the &eKoTH&7!"));

            // REWARDS LOGIC
            int points = 500;
            int cashPrize = 5000;
            int keyAmount = 3;

            // 1. Give Cash to PLAYER directly
            plugin.getEconomyManager().deposit(dominantPlayer, cashPrize);

            // 2. Give Points to CLAN
            plugin.getClanManager().addCompetitivePoints(cappingClan, points, true);
            plugin.getClanManager().saveClan(cappingClan);

            // 3. Give Keys to PLAYER
            giveKothKey(dominantPlayer, keyAmount);

            Bukkit.broadcastMessage(ChatColor.translateAlternateColorCodes('&',
                    prefix + "&7Rewards: &a$" + cashPrize + " &7| &e" + keyAmount + "x KoTH Keys &7| &6" + points + " Points"));

        } else {
            Bukkit.broadcastMessage(ChatColor.translateAlternateColorCodes('&', prefix + "&cEvent cancelled."));
        }
    }

    @Override
    public void tick() {
        if (!active) return;

        Player dominant = getDominantPlayer();

        // 1. NOBODY IN ZONE
        if (dominant == null) {
            if (dominantPlayer != null) {
                Bukkit.broadcastMessage(ChatColor.translateAlternateColorCodes('&',
                        prefix + "&c" + dominantPlayer.getName() + " &7left the zone! Timer Reset."));
                dominantPlayer = null;
                cappingClan = null;
                timer = maxTime;
            }
            return;
        }

        Clan playerClan = plugin.getClanManager().getClanByPlayer(dominant);

        // 2. NEW KING (first player or old king left)
        if (dominantPlayer == null || !dominantPlayer.equals(dominant)) {
            dominantPlayer = dominant;
            cappingClan = playerClan;
            Bukkit.broadcastMessage(ChatColor.translateAlternateColorCodes('&',
                    prefix + "&6" + dominant.getName() + " &7is capturing KoTH for &e" + playerClan.getName()));
            timer = maxTime;
            return;
        }

        // 3. SAME KING → Continue countdown
        timer--;

        // Broadcast warnings
        if (timer > 0 && (timer == 180 || timer == 60 || timer == 30 || timer == 3 || timer == 2 || timer == 1)) {
            Bukkit.broadcastMessage(ChatColor.translateAlternateColorCodes('&',
                    prefix + " &e" + cappingClan.getName() + " &7captures in &c" + formatTime(timer)));
        }

        // 4. KING WINS
        if (timer <= 0) {
            stop();
            plugin.getEventManager().stopEvent();
        }
    }

    // 👑 NEW: Track FIRST player in zone
    private Player getDominantPlayer() {
        List<Player> playersInRegion = new ArrayList<>();

        // Get ALL clan players in region
        for (Player p : Bukkit.getOnlinePlayers()) {
            if (isInRegion(p, regionName)) {
                Clan c = plugin.getClanManager().getClanByPlayer(p);
                if (c != null) {
                    playersInRegion.add(p);
                }
            }
        }

        if (playersInRegion.isEmpty()) return null;

        // Current king still here? → He stays king
        if (dominantPlayer != null && playersInRegion.contains(dominantPlayer)) {
            return dominantPlayer;
        }

        // King left → First remaining player becomes new king
        return playersInRegion.get(0);
    }

    private boolean isInRegion(Player p, String regionId) {
        RegionManager manager = WGBukkit.getRegionManager(p.getWorld());
        if (manager == null) return false;
        ProtectedRegion region = manager.getRegion(regionId);
        if (region == null) return false;
        return region.contains(p.getLocation().getBlockX(), p.getLocation().getBlockY(), p.getLocation().getBlockZ());
    }

    private void giveKothKey(Player player, int amount) {
        if (plugin.getCrateManager() != null) {
            plugin.getCrateManager().giveKey(player, "koth", amount);
        }
    }

    private String formatTime(int seconds) {
        if (seconds >= 60) {
            return (seconds / 60) + "m " + (seconds % 60) + "s";
        }
        return seconds + "s";
    }

    public Clan getCapper() { return cappingClan; }
    public Player getKing() { return dominantPlayer; }
    public int getTimer() { return this.timer; }
    public int getMaxTime() { return this.maxTime; }
    public String getName() { return "KoTH"; }
}
