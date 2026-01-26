package gg.theapex.core.events;

import gg.theapex.core.ApexCore;
import gg.theapex.core.classes.Clan;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.Location;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.HandlerList;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.player.PlayerQuitEvent;

import java.util.*;

public abstract class ArenaEvent extends GameEvent implements Listener {

    protected final ApexCore plugin;
    protected final List<UUID> players = new ArrayList<>();
    protected final List<UUID> spectators = new ArrayList<>();
    protected EventState state = EventState.WAITING;
    protected int countdown;

    public enum EventState { WAITING, STARTING, RUNNING, ENDING }

    public ArenaEvent(ApexCore plugin, String name) {
        super(name);
        this.plugin = plugin;
        this.countdown = plugin.getConfig().getInt("events.countdown-seconds", 30);
    }

    public abstract void onStartGame();
    public abstract void onGameTick();
    public abstract void onEliminate(Player player);
    public abstract Location getSpawnLocation();

    @Override
    public void start() {
        this.active = true;
        this.state = EventState.WAITING;
        this.players.clear();
        this.spectators.clear();
        this.countdown = plugin.getConfig().getInt("events.countdown-seconds", 30);

        Bukkit.getPluginManager().registerEvents(this, plugin);
        broadcast("&6&l⚔ " + getName().toUpperCase() + " EVENT &eis now open!");
        broadcast("&7Type &b/event join &7to participate! &8(" + countdown + "s)");
    }

    @Override
    public void stop() {
        this.active = false;
        this.state = EventState.ENDING;

        Location exit = getExitLocation();

        for (UUID uuid : new ArrayList<>(players)) {
            Player p = Bukkit.getPlayer(uuid);
            if (p != null) {
                p.teleport(exit);
                plugin.getInventoryManager().restoreInventory(p);
            }
        }

        for (UUID uuid : new ArrayList<>(spectators)) {
            Player p = Bukkit.getPlayer(uuid);
            if (p != null) {
                p.teleport(exit);
                plugin.getInventoryManager().restoreInventory(p);
                p.spigot().setCollidesWithEntities(true);
                for (Player online : Bukkit.getOnlinePlayers()) {
                    online.showPlayer(p);
                }
            }
        }

        players.clear();
        spectators.clear();
        HandlerList.unregisterAll(this);
    }
    public boolean isParticipant(Player p) { return players.contains(p.getUniqueId()); }

    @Override
    public void tick() {
        if (!active) return;

        if (state == EventState.WAITING) {
            if (countdown > 0) {
                if (countdown % 10 == 0 || countdown <= 5) {
                    broadcast("&eEvent starts in &b" + countdown + "&es! &7/event join &8(" + players.size() + " joined)");

                    for (UUID uuid : players) {
                        Player p = Bukkit.getPlayer(uuid);
                        if (p != null) {
                            p.playSound(p.getLocation(), Sound.NOTE_PLING, 1f, 1f);
                        }
                    }
                }
                countdown--;
            } else {
                int minPlayers = plugin.getConfig().getInt("events.min-players", 2);
                if (players.size() < minPlayers) {
                    broadcast("&cNot enough players! Event cancelled. &7(" + players.size() + "/" + minPlayers + ")");
                    stop();
                } else {
                    state = EventState.RUNNING;
                    broadcast("&6&lSTARTING! &7Teleporting players...");
                    teleportAllToArena();

                    Bukkit.getScheduler().runTaskLater(plugin, () -> {
                        if (active) onStartGame();
                    }, 10L);
                }
            }
        }

        if (state == EventState.RUNNING) {
            if (players.size() <= 1) {
                checkWinner();
            } else {
                onGameTick();
            }
        }
    }

    public void join(Player player) {
        if (state != EventState.WAITING) {
            player.sendMessage(ChatColor.RED + "The event has already started!");
            return;
        }

        if (players.contains(player.getUniqueId())) {
            player.sendMessage(ChatColor.RED + "You already joined!");
            return;
        }

        plugin.getInventoryManager().saveInventory(player);
        players.add(player.getUniqueId());
        player.setHealth(player.getMaxHealth());
        player.setFoodLevel(20);
        player.getInventory().clear();
        player.sendMessage(ChatColor.GREEN + "✔ You joined " + getName() + "!");
        broadcast("&6&l» &e" + player.getName() + " &7joined! &8(" + players.size() + " players)");
    }

    public void eliminate(Player player) {
        if (!players.contains(player.getUniqueId())) return;

        players.remove(player.getUniqueId());
        spectators.add(player.getUniqueId());

        player.sendMessage(ChatColor.RED + "☠ You were eliminated!");
        broadcast("&c☠ " + player.getName() + " &7was eliminated! &8(" + players.size() + " remaining)");

        onEliminate(player);
        checkWinner();
    }

    protected void checkWinner() {
        if (state != EventState.RUNNING) return;

        if (players.size() == 1) {
            Player winner = Bukkit.getPlayer(players.get(0));
            if (winner != null) {
                announceWinner(winner);
            }
            stop();
        } else if (players.isEmpty()) {
            broadcast("&c✖ No winner! Event ended.");
            stop();
        }
    }

    @EventHandler
    public void onPlayerDeath(PlayerDeathEvent e) {
        if (!active || state != EventState.RUNNING) return;

        Player p = e.getEntity();
        if (players.contains(p.getUniqueId())) {
            e.getDrops().clear();
            e.setDroppedExp(0);

            Bukkit.getScheduler().runTaskLater(plugin, () -> {
                if (p.isOnline()) {
                    p.spigot().respawn();
                    p.teleport(getExitLocation());
                    plugin.getInventoryManager().restoreInventory(p);
                }
            }, 2L);

            eliminate(p);
        }
    }

    @EventHandler
    public void onPlayerQuit(PlayerQuitEvent e) {
        if (players.contains(e.getPlayer().getUniqueId())) {
            plugin.getInventoryManager().restoreInventory(e.getPlayer());
            eliminate(e.getPlayer());
        }
    }

    protected void teleportAllToArena() {
        Location loc = getSpawnLocation();
        if (loc == null) {
            broadcast("&c✖ Arena spawn not set!");
            stop();
            return;
        }

        for (UUID uuid : players) {
            Player p = Bukkit.getPlayer(uuid);
            if (p != null) {
                p.teleport(loc);
                p.playSound(p.getLocation(), Sound.ENDERMAN_TELEPORT, 1f, 1f);
            }
        }
    }

    // ✅ FIX: Complete reward system
    protected void announceWinner(Player winner) {
        Bukkit.broadcastMessage("");
        Bukkit.broadcastMessage(ChatColor.GOLD + "━━━━━━━━━━━━━━━━━━━━━━━━━━━━");
        Bukkit.broadcastMessage(ChatColor.YELLOW + "⚔ " + ChatColor.GOLD + getName().toUpperCase() + " WINNER:");
        Bukkit.broadcastMessage(ChatColor.YELLOW + "   " + winner.getName());
        Bukkit.broadcastMessage(ChatColor.GOLD + "━━━━━━━━━━━━━━━━━━━━━━━━━━━━");
        Bukkit.broadcastMessage("");

        // 1. Cash reward
        int cashReward = plugin.getConfig().getInt("events." + getName().toLowerCase() + ".rewards.cash", 1000);
        plugin.getEconomyManager().deposit(winner, cashReward);
        winner.sendMessage(ChatColor.GREEN + "✔ +$" + cashReward);

        // 2. Crate key reward
        String crateType = plugin.getConfig().getString("events." + getName().toLowerCase() + ".rewards.crate-type", "event");
        int crateAmount = plugin.getConfig().getInt("events." + getName().toLowerCase() + ".rewards.crate-amount", 1);

        if (plugin.getCrateManager() != null) {
            plugin.getCrateManager().giveKey(winner, crateType, crateAmount);
            winner.sendMessage(ChatColor.LIGHT_PURPLE + "✔ +" + crateAmount + "x " + crateType.toUpperCase() + " Crate Key");
        }

        // 3. Clan points (if in clan)
        Clan clan = plugin.getClanManager().getClanByPlayer(winner);
        if (clan != null) {
            int clanPoints = plugin.getConfig().getInt("events." + getName().toLowerCase() + ".rewards.clan-points", 50);
            clan.addPoints(clanPoints);
            plugin.getClanManager().saveClan(clan);
            winner.sendMessage(ChatColor.AQUA + "✔ +" + clanPoints + " Clan Points for " + clan.getName());
        }

    }

    protected Location parseLoc(String path) {
        String str = plugin.getConfig().getString(path);
        if (str == null) return null;
        try {
            String[] parts = str.split(":");
            return new Location(
                    Bukkit.getWorld(parts[0]),
                    Double.parseDouble(parts[1]),
                    Double.parseDouble(parts[2]),
                    Double.parseDouble(parts[3]),
                    Float.parseFloat(parts[4]),
                    Float.parseFloat(parts[5])
            );
        } catch (Exception e) {
            plugin.getLogger().severe("Invalid location format for " + path);
            return null;
        }
    }

    private Location getExitLocation() {
        Location loc = parseLoc("locations.spawn");
        return (loc != null) ? loc : Bukkit.getWorlds().get(0).getSpawnLocation();
    }

    void broadcast(String msg) {
        Bukkit.broadcastMessage(ChatColor.translateAlternateColorCodes('&', msg));
    }
}
