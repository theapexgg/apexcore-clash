package gg.theapex.core.managers;

import gg.theapex.core.ApexCore;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.Location;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;

import java.io.File;
import java.io.IOException;

public class SpawnManager {

    private final ApexCore plugin;
    private Location spawnLocation;
    private final File spawnFile;

    public SpawnManager(ApexCore plugin) {
        this.plugin = plugin;
        this.spawnFile = new File(plugin.getDataFolder(), "spawn.yml");
        loadSpawn();
    }

    public Location getSpawnLocation() {
        return spawnLocation != null ? spawnLocation.clone() : Bukkit.getWorlds().get(0).getSpawnLocation();
    }

    // Alias method to fix "cannot find symbol .getSpawn()" error
    public Location getSpawn() {
        return getSpawnLocation();
    }

    public void setSpawnLocation(Location loc) {
        this.spawnLocation = loc.clone();
        saveSpawn();
        plugin.getConfig().set("spawn.world", loc.getWorld().getName());
        plugin.getConfig().set("spawn.x", loc.getX());
        plugin.getConfig().set("spawn.y", loc.getY());
        plugin.getConfig().set("spawn.z", loc.getZ());
        plugin.getConfig().set("spawn.yaw", loc.getYaw());
        plugin.getConfig().set("spawn.pitch", loc.getPitch());
        plugin.saveConfig();
    }

    public void teleportToSpawn(Player player) {
        Location spawn = getSpawnLocation();
        if (spawn != null) {
            player.teleport(spawn);
        }
    }

    private void loadSpawn() {
        if (spawnFile.exists()) {
            FileConfiguration config = YamlConfiguration.loadConfiguration(spawnFile);
            try {
                String world = config.getString("world");
                double x = config.getDouble("x");
                double y = config.getDouble("y");
                double z = config.getDouble("z");
                float yaw = (float) config.getDouble("yaw");
                float pitch = (float) config.getDouble("pitch");

                if (world != null) {
                    spawnLocation = new Location(Bukkit.getWorld(world), x, y, z, yaw, pitch);
                }
            } catch (Exception e) {
                plugin.getLogger().warning("Failed to load spawn: " + e.getMessage());
            }
        }

        // Fallback to config.yml
        if (spawnLocation == null && plugin.getConfig().contains("spawn.world")) {
            String world = plugin.getConfig().getString("spawn.world");
            double x = plugin.getConfig().getDouble("spawn.x");
            double y = plugin.getConfig().getDouble("spawn.y");
            double z = plugin.getConfig().getDouble("spawn.z");
            float yaw = (float) plugin.getConfig().getDouble("spawn.yaw");
            float pitch = (float) plugin.getConfig().getDouble("spawn.pitch");
            spawnLocation = new Location(Bukkit.getWorld(world), x, y, z, yaw, pitch);
        }
    }

    private void saveSpawn() {
        if (spawnLocation == null) return;

        FileConfiguration config = new YamlConfiguration();
        config.set("world", spawnLocation.getWorld().getName());
        config.set("x", spawnLocation.getX());
        config.set("y", spawnLocation.getY());
        config.set("z", spawnLocation.getZ());
        config.set("yaw", spawnLocation.getYaw());
        config.set("pitch", spawnLocation.getPitch());

        try {
            config.save(spawnFile);
        } catch (IOException e) {
            plugin.getLogger().severe("Could not save spawn.yml: " + e.getMessage());
        }
    }

    // ✅ COMMAND: /setspawn
    public void onSetSpawnCommand(Player player) {
        setSpawnLocation(player.getLocation());
        player.sendMessage(ChatColor.GREEN + "§aSpawn set!");
        Bukkit.broadcastMessage(ChatColor.GRAY + player.getName() + " §7set spawn location");
    }
}
