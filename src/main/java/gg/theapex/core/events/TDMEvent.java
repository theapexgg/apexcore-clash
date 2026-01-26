package gg.theapex.core.events;

import gg.theapex.core.ApexCore;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.Color;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.LeatherArmorMeta;
import org.bukkit.scheduler.BukkitRunnable;
import java.util.*;

public class TDMEvent extends ArenaEvent {
    private final List<UUID> redTeam = new ArrayList<>();
    private final List<UUID> blueTeam = new ArrayList<>();
    private int redScore = 0;
    private int blueScore = 0;
    private final int WIN_SCORE = 25; // First team to 25 kills wins

    public TDMEvent(ApexCore plugin) {
        super(plugin, "TDM");
    }

    @Override
    public Location getSpawnLocation() {
        return parseLoc("locations.tdm.spectator");
    }

    public void broadcast(String msg) {
        Bukkit.broadcastMessage(ChatColor.translateAlternateColorCodes('&', msg));
    }

    @Override
    public void onStartGame() {
        redTeam.clear();
        blueTeam.clear();
        redScore = 0;
        blueScore = 0;

        // Balance teams
        List<UUID> shuffled = new ArrayList<>(players);
        Collections.shuffle(shuffled);

        for (int i = 0; i < shuffled.size(); i++) {
            if (i % 2 == 0) redTeam.add(shuffled.get(i));
            else blueTeam.add(shuffled.get(i));
        }

        Location redSpawn = parseLoc("locations.tdm.red");
        Location blueSpawn = parseLoc("locations.tdm.blue");

        // Equip teams
        for (UUID uuid : redTeam) {
            Player p = Bukkit.getPlayer(uuid);
            if (p != null) setupTeamPlayer(p, Color.RED, redSpawn);
        }
        for (UUID uuid : blueTeam) {
            Player p = Bukkit.getPlayer(uuid);
            if (p != null) setupTeamPlayer(p, Color.BLUE, blueSpawn);
        }

        broadcast("&c&lRED TEAM: &f" + redTeam.size() + " &9&lBLUE TEAM: &f" + blueTeam.size());
        broadcast("&e&lTEAM DEATHMATCH &7- First team to 25 kills wins!");
    }

    private void setupTeamPlayer(Player p, Color color, Location spawn) {
        p.teleport(spawn);
        p.setHealth(20);
        p.setFoodLevel(20);

        // Colored leather armor
        p.getInventory().setHelmet(coloredArmor(Material.LEATHER_HELMET, color));
        p.getInventory().setChestplate(coloredArmor(Material.LEATHER_CHESTPLATE, color));
        p.getInventory().setLeggings(coloredArmor(Material.LEATHER_LEGGINGS, color));
        p.getInventory().setBoots(coloredArmor(Material.LEATHER_BOOTS, color));

        // TDM Kit
        p.getInventory().setItem(0, new ItemStack(Material.IRON_SWORD));
        p.getInventory().setItem(1, new ItemStack(Material.BOW));
        p.getInventory().setItem(2, new ItemStack(Material.GOLDEN_APPLE, 8));
        p.getInventory().setItem(8, new ItemStack(Material.ARROW, 32));

        p.sendMessage(ChatColor.BOLD + "You are on " +
                (color == Color.RED ? "§cRED" : "§9BLUE") + " §fTEAM!");
    }

    private ItemStack coloredArmor(Material mat, Color color) {
        ItemStack item = new ItemStack(mat);
        LeatherArmorMeta meta = (LeatherArmorMeta) item.getItemMeta();
        meta.setColor(color);
        item.setItemMeta(meta);
        return item;
    }

    @Override
    public void onGameTick() {
        // No special tick logic for TDM
    }

    @Override
    public void onEliminate(Player player) {
        boolean isRed = redTeam.contains(player.getUniqueId());

        if (isRed) {
            blueScore++;
        } else {
            redScore++;
        }

        broadcastScore();

        // Check win condition
        if (redScore >= WIN_SCORE) {
            endTDM("Red");
        } else if (blueScore >= WIN_SCORE) {
            endTDM("Blue");
        } else {
            // Respawn
            respawnPlayer(player);
        }
    }

    private void respawnPlayer(Player player) {
        new BukkitRunnable() {
            @Override
            public void run() {
                if (player.isOnline()) {
                    player.spigot().respawn();
                    Location spawn = redTeam.contains(player.getUniqueId()) ?
                            parseLoc("locations.tdm.red") : parseLoc("locations.tdm.blue");
                    if (spawn != null) {
                        player.teleport(spawn);
                        setupTeamPlayer(player,
                                redTeam.contains(player.getUniqueId()) ? Color.RED : Color.BLUE,
                                spawn);
                    }
                }
            }
        }.runTaskLater(plugin, 40L); // 2 second respawn
    }

    private void broadcastScore() {
        Bukkit.broadcastMessage(ChatColor.GOLD + "TDM Score: " +
                ChatColor.RED + redScore + ChatColor.WHITE + " - " +
                ChatColor.BLUE + blueScore + ChatColor.GOLD + " | " +
                ChatColor.WHITE + (WIN_SCORE - Math.max(redScore, blueScore)) + " more to win!");
    }

    private void endTDM(String winningTeam) {
        Bukkit.broadcastMessage("");
        Bukkit.broadcastMessage(ChatColor.GOLD + "TEAM DEATHMATCH ENDED");
        Bukkit.broadcastMessage("");
        Bukkit.broadcastMessage("§" + (winningTeam.equals("Red") ? "c" : "9") +
                winningTeam.toUpperCase() + " TEAM WINS!");
        Bukkit.broadcastMessage("Final Score: " + ChatColor.RED + redScore +
                ChatColor.WHITE + " - " + ChatColor.BLUE + blueScore);
        Bukkit.broadcastMessage("");

        // Rewards
        List<UUID> winners = winningTeam.equals("Red") ? redTeam : blueTeam;
        for (UUID uuid : winners) {
            Player p = Bukkit.getPlayer(uuid);
            if (p != null) {
                plugin.getEconomyManager().deposit(p, 750);
                p.sendMessage(ChatColor.GREEN + "✔ +$750 TDM Win!");
            }
        }

        stop();
    }
}
