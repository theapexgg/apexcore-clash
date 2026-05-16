package gg.theapex.core.duels;

import gg.theapex.core.ApexCore;
import gg.theapex.core.managers.DuelManager;
import gg.theapex.core.managers.InventoryManager;
import gg.theapex.core.managers.SpawnManager;
import gg.theapex.core.utils.ChatUtil;
import gg.theapex.core.utils.Pair;

import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Sound;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Item;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.scheduler.BukkitTask;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

public class DuelArena {
    private final List<Player> spectators = new ArrayList<>();
    private final DuelBase firstBase;
    private final DuelBase secondBase;
    private DuelState state = DuelState.AVAILABLE;
    private double wager = 0;
    private BukkitTask waitingTask;
    private BukkitTask startingTask;
    private BukkitTask lootingTask;
    private final String arenaName;

    private final Set<Item> lootItems = Collections.newSetFromMap(new ConcurrentHashMap<>());

    public DuelArena(DuelBase firstBase, DuelBase secondBase, String arenaName) {
        this.firstBase  = firstBase;
        this.secondBase = secondBase;
        this.arenaName  = arenaName;
    }

    public DuelBase getFirstBase()  { return firstBase; }
    public DuelBase getSecondBase() { return secondBase; }
    public Set<Item> getLootItems() { return lootItems; }

    // ── Entry point ───────────────────────────────────────────────────────────

    public void start() {
        prepareDuelists();

        boolean isKitDuel = firstBase.getKit() != DuelKit.OWN_ITEMS;

        if (isKitDuel) {
            firstBase.applyKit();
            secondBase.applyKit();
            letsStart();
        } else {
            letsWaiting();
        }
    }

    // ── Prepare ───────────────────────────────────────────────────────────────

    public void prepareDuelists() {
        InventoryManager im = ApexCore.getInstance().getInventoryManager();

        // Deep-clone snapshot BEFORE any manipulation — this is the restore source
        firstBase.saveState();
        secondBase.saveState();

        firstBase.getPlayers().forEach(p -> {
            im.saveInventoryOnly(p); // backup only — does NOT clear
            p.teleport(firstBase.getSpawnLocation());
            preparePlayer(p);
        });
        secondBase.getPlayers().forEach(p -> {
            im.saveInventoryOnly(p); // backup only — does NOT clear
            p.teleport(secondBase.getSpawnLocation());
            preparePlayer(p);
        });
    }

    public void preparePlayer(Player player) {
        player.setGameMode(GameMode.SURVIVAL);
        player.setAllowFlight(false);
        player.setFlying(false);
        player.setHealth(20);
        player.setFoodLevel(20);
        player.setSaturation(20);
        player.setFireTicks(0);
        player.getActivePotionEffects().forEach(e -> player.removePotionEffect(e.getType()));
    }

    // ── Waiting phase (OWN_ITEMS only) ────────────────────────────────────────

    public void letsWaiting() {
        new BukkitRunnable() {
            @Override public void run() {
                if (firstBase.getOpponentPreview() != null && !secondBase.getPlayers().isEmpty())
                    firstBase.getOpponentPreview().open(secondBase.getPlayers().get(0));
                if (secondBase.getOpponentPreview() != null && !firstBase.getPlayers().isEmpty())
                    secondBase.getOpponentPreview().open(firstBase.getPlayers().get(0));
            }
        }.runTaskLater(ApexCore.getInstance(), 5L);

        this.waitingTask = new BukkitRunnable() {
            int index = 0;
            @Override public void run() {
                if (index >= 10) {
                    waitingTask = null;
                    cancel();
                    letsStart();
                    return;
                }
                playAll(Sound.LEVEL_UP, 1f, 1f);
                index++;
            }
        }.runTaskTimer(ApexCore.getInstance(), 0L, 20L);

        setState(DuelState.WAITING);
    }

    // ── Starting phase ────────────────────────────────────────────────────────

    public void letsStart() {
        // Close GUI first, then unregister listeners — order matters on 1.8
        firstBase.getPlayers().forEach(Player::closeInventory);
        secondBase.getPlayers().forEach(Player::closeInventory);

        if (firstBase.getOpponentPreview()  != null) firstBase.getOpponentPreview().unregister();
        if (secondBase.getOpponentPreview() != null) secondBase.getOpponentPreview().unregister();

        // OWN_ITEMS: no-op. Kit duels: already applied in start().
        firstBase.applyKit();
        secondBase.applyKit();

        this.startingTask = new BukkitRunnable() {
            int index = 3;
            @Override public void run() {
                if (index <= 0) {
                    startingTask = null;
                    cancel();
                    letsFight();
                    return;
                }
                String sub = ChatUtil.color("&e&l" + index);
                allPlayers().forEach(p -> {
                    p.sendTitle(ChatUtil.color("&6&lStarting in"), sub);
                    p.playSound(p.getLocation(), Sound.NOTE_PIANO, 1f, 1f);
                });
                index--;
            }
        }.runTaskTimer(ApexCore.getInstance(), 0L, 20L);

        setState(DuelState.STARTING);
    }

    // ── Fight phase ───────────────────────────────────────────────────────────

    public void letsFight() {
        allPlayers().forEach(p -> {
            p.sendTitle(ChatUtil.color("&a&lFIGHT"), "");
            p.playSound(p.getLocation(), Sound.ENDERDRAGON_GROWL, 1f, 1f);
        });
        setState(DuelState.FIGHTING);
    }

    // ── Loot phase ────────────────────────────────────────────────────────────

    public void letsLoot() {
        DuelBase winnerBase = getWinner();
        DuelBase loserBase  = getLoser();
        boolean isOwnItems  = firstBase.getKit() == DuelKit.OWN_ITEMS;

        // ── Wager payout ──────────────────────────────────────────────────────
        if (wager > 0 && winnerBase != null && loserBase != null) {
            gg.theapex.core.managers.EconomyManager eco = ApexCore.getInstance().getEconomyManager();
            for (Player loser : loserBase.getPlayers()) {
                double available = Math.min(eco.getBalance(loser), wager);
                if (available > 0) eco.withdraw(loser, available);
            }
            for (Player winner : winnerBase.getPlayers()) {
                eco.deposit(winner, wager);
                winner.sendMessage(ChatUtil.color("&6&l✦ WAGER WIN &8» &a+$" + String.format("%.0f", wager) + " &7added to your balance!"));
            }
            for (Player loser : loserBase.getPlayers()) {
                loser.sendMessage(ChatUtil.color("&c&l✦ WAGER LOSS &8» &c-$" + String.format("%.0f", wager) + " &7deducted from your balance."));
            }
        }

        // ── Record for rematch ────────────────────────────────────────────────
        if (winnerBase != null && loserBase != null) {
            List<Player> winners = new ArrayList<>(winnerBase.getPlayers());
            List<Player> losers  = new ArrayList<>(loserBase.getPlayers());
            if (!winners.isEmpty() && !losers.isEmpty()) {
                ApexCore.getInstance().getDuelManager().recordDuelEnd(
                        winners.get(0), losers.get(0), firstBase.getKit(), wager);
            }
        }

        if (winnerBase != null) {
            final String winSubtitle = isOwnItems
                    ? ChatUtil.color("&730 seconds to loot!")
                    : ChatUtil.color(wager > 0 ? "&a+$" + String.format("%.0f", wager) + " earned!" : "&7Well played!");
            winnerBase.getPlayers().forEach(w -> {
                preparePlayer(w);
                w.sendTitle(ChatUtil.color("&6&lVICTORY"), winSubtitle);
                w.playSound(w.getLocation(), Sound.ENDERDRAGON_DEATH, 1f, 1f);
            });
        }

        if (loserBase != null) {
            final String loseSubtitle = wager > 0
                    ? ChatUtil.color("&c-$" + String.format("%.0f", wager) + " lost.")
                    : ChatUtil.color("&7Better luck next time.");
            loserBase.getPlayers().forEach(l -> {
                l.sendTitle(ChatUtil.color("&c&lDEFEAT"), loseSubtitle);
                l.playSound(l.getLocation(), Sound.BAT_DEATH, 1f, 1f);
            });
        }

        if (isOwnItems) {
            this.lootingTask = new BukkitRunnable() {
                int index = 30;
                @Override public void run() {
                    if (index <= 0) {
                        lootingTask = null;
                        cancel();
                        stop();
                        return;
                    }
                    index--;
                }
            }.runTaskTimer(ApexCore.getInstance(), 0L, 20L);
            setState(DuelState.LOOTING);
        } else {
            new BukkitRunnable() {
                @Override public void run() { stop(); }
            }.runTaskLater(ApexCore.getInstance(), 60L);
            setState(DuelState.LOOTING);
        }
    }

    // ── Death loot registration (called from DuelManager.onDeath) ────────────

    /**
     * Snapshots entities near the death location BEFORE the drop tick,
     * then registers only NEW items as loot after 2 ticks.
     * Prevents pre-existing world items from being flagged as loot.
     *
     * @param deathLocation location where the player died
     */
    public void registerDeathLoot(Location deathLocation) {
        if (deathLocation.getWorld() == null) return;

        // Capture pre-existing items at this tick — before death drops appear
        final Set<Entity> preExisting = new HashSet<>(
                deathLocation.getWorld().getNearbyEntities(deathLocation, 5, 5, 5)
        );

        new BukkitRunnable() {
            @Override public void run() {
                for (Entity entity : deathLocation.getWorld().getNearbyEntities(deathLocation, 5, 5, 5)) {
                    if (entity instanceof Item && !preExisting.contains(entity)) {
                        lootItems.add((Item) entity);
                    }
                }
            }
        }.runTaskLater(ApexCore.getInstance(), 2L);
    }

    // ── Stop / cleanup ────────────────────────────────────────────────────────

    public void forceStop() {
        new ArrayList<>(spectators).forEach(s -> leave(s, false));
        spectators.clear();
        new ArrayList<>(secondBase.getPlayers()).forEach(p -> leave(p, false));
        new ArrayList<>(firstBase.getPlayers()).forEach(p -> leave(p, false));
    }

    public void stop() {
        forceStop();
        release();
    }

    public void leave(Player player, boolean triggerRelease) {
        ApexCore core = ApexCore.getInstance();
        SpawnManager spawnManager = core.getSpawnManager();

        // ── External spectator ────────────────────────────────────────────────
        if (isSpectator(player) && !isParticipant(player)) {
            spawnManager.teleportToSpawn(player);
            core.getInventoryManager().restoreInventory(player);
            player.setGameMode(GameMode.SURVIVAL);
            player.setAllowFlight(false);
            player.setFlying(false);
            allPlayers().forEach(p -> { if (p.isOnline()) p.showPlayer(player); });
            spectators.remove(player);
            return;
        }

        // ── Duel participant ──────────────────────────────────────────────────
        if (isParticipant(player)) {
            DuelBase base = getParticipant(player);

            if (base != null) base.restoreState(player);

            spawnManager.teleportToSpawn(player);
            player.setGameMode(GameMode.SURVIVAL);
            player.setHealth(player.getMaxHealth());
            player.setFoodLevel(20);
            player.setFireTicks(0);

            allPlayers().forEach(p -> { if (p.isOnline() && !p.equals(player)) p.showPlayer(player); });

            if (triggerRelease && state != DuelState.AVAILABLE) {
                if (base != null) base.setLost(true);
                stop();
            }
        }
    }

    public void release() {
        DuelManager duelManager = ApexCore.getInstance().getDuelManager();

        if (waitingTask  != null) { waitingTask.cancel();  waitingTask  = null; }
        if (startingTask != null) { startingTask.cancel(); startingTask = null; }
        if (lootingTask  != null) { lootingTask.cancel();  lootingTask  = null; }

        // Cleanup arena loot/entities after duel ends so arenas don't accumulate dropped items.
        cleanupArenaItemsAround(firstBase.getSpawnLocation());
        cleanupArenaItemsAround(secondBase.getSpawnLocation());
        lootItems.clear();

        // cleanup() is safe — only unregisters listeners, does not touch inventory
        if (firstBase.getOpponentPreview()  != null) firstBase.getOpponentPreview().cleanup();
        if (secondBase.getOpponentPreview() != null) secondBase.getOpponentPreview().cleanup();

        duelManager.getActiveArenas().remove(this);
        Available available = new Available(
                new Pair<>(firstBase.getSpawnLocation(), secondBase.getSpawnLocation()), arenaName);
        if (duelManager.getAvailableArenas().stream()
                .noneMatch(a -> a.getBaseLocations().equals(available.getBaseLocations()))) {
            duelManager.getAvailableArenas().add(available);
        }

        state = DuelState.AVAILABLE;
    }

    private void cleanupArenaItemsAround(Location center) {
        if (center == null || center.getWorld() == null) return;
        center.getWorld().getNearbyEntities(center, 50, 50, 50).forEach(entity -> {
            if (entity instanceof Item) entity.remove();
        });
    }

    // ── Spectator ─────────────────────────────────────────────────────────────

    public boolean spectate(Player player) {
        if (isSpectator(player)) return false;
        InventoryManager im = ApexCore.getInstance().getInventoryManager();

        allPlayers().forEach(p -> { if (!p.equals(player)) p.hidePlayer(player); });

        // Only save+clear inventory for external spectators.
        // Participants (dead players) already have their snapshot in DuelBase.saveState()
        // — do NOT overwrite the IM backup or clear their live inventory here.
        if (!isParticipant(player)) {
            im.saveInventory(player); // saves AND clears — correct for externals
            player.setGameMode(GameMode.SPECTATOR);
        } else {
            // Participant entering spectate after death — just switch gamemode.
            // inventory is already empty from natural death drops; restore happens in leave()
            player.setGameMode(GameMode.SPECTATOR);
        }

        player.updateInventory();

        if (isParticipant(player)) {
            DuelBase winnerBase = getWinner();
            List<Player> targets = (winnerBase != null) ? winnerBase.getAlivePlayers() : new ArrayList<>();
            if (!targets.isEmpty()) player.teleport(targets.get(0).getLocation());
        } else {
            List<Player> alive = new ArrayList<>();
            alive.addAll(firstBase.getAlivePlayers());
            alive.addAll(secondBase.getAlivePlayers());
            if (!alive.isEmpty()) player.teleport(alive.get((int) (Math.random() * alive.size())).getLocation());
        }

        spectators.add(player);
        return true;
    }

    // ── Helpers ───────────────────────────────────────────────────────────────

    private void playAll(Sound sound, float vol, float pitch) {
        allPlayers().forEach(p -> p.playSound(p.getLocation(), sound, vol, pitch));
    }

    public List<Player> allPlayers() {
        List<Player> all = new ArrayList<>();
        all.addAll(firstBase.getPlayers());
        all.addAll(secondBase.getPlayers());
        return all;
    }

    public DuelBase getWinner() {
        if (firstBase.isLost())  return secondBase;
        if (secondBase.isLost()) return firstBase;
        return null;
    }

    public DuelBase getLoser() {
        if (firstBase.isLost())  return firstBase;
        if (secondBase.isLost()) return secondBase;
        return null;
    }

    public DuelBase getParticipant(Player player) {
        if (firstBase.getPlayers().contains(player))  return firstBase;
        if (secondBase.getPlayers().contains(player)) return secondBase;
        return null;
    }

    public boolean isParticipant(Player player) {
        return firstBase.getPlayers().contains(player) || secondBase.getPlayers().contains(player);
    }

    public boolean isSpectator(Player player) { return spectators.contains(player); }
    public DuelState getState()               { return state; }
    public void setState(DuelState state)     { this.state = state; }
    public String getArenaName()              { return arenaName; }
    public double getWager()                  { return wager; }
    public void setWager(double wager)        { this.wager = wager; }

    // ── Available ─────────────────────────────────────────────────────────────

    public static class Available {
        private final Pair<Location, Location> baseLocations;
        private final String arenaName;

        public Available(Pair<Location, Location> baseLocations, String arenaName) {
            this.baseLocations = baseLocations;
            this.arenaName = arenaName;
        }

        public Pair<Location, Location> getBaseLocations() { return baseLocations; }
        public String getArenaName()                       { return arenaName; }

        public DuelArena activate(Player sender, Player receiver, DuelKit kit) {
            DuelManager dm = ApexCore.getInstance().getDuelManager();
            DuelBase first  = new DuelBase(sender,   baseLocations.getLeft());
            DuelBase second = new DuelBase(receiver, baseLocations.getRight());
            first.setKit(kit);
            second.setKit(kit);
            DuelArena arena = new DuelArena(first, second, arenaName);
            dm.getActiveArenas().add(arena);
            dm.getAvailableArenas().remove(this);
            return arena;
        }

        public DuelArena activate(Player sender, Player receiver) {
            return activate(sender, receiver, DuelKit.OWN_ITEMS);
        }
    }
}
