package gg.theapex.core.duels;

import gg.theapex.core.ApexCore;
import gg.theapex.core.managers.CombatManager;
import gg.theapex.core.managers.DuelKitManager;
import gg.theapex.core.managers.DuelManager;
import gg.theapex.core.managers.InventoryManager;
import gg.theapex.core.utils.ChatUtil;
import gg.theapex.core.utils.Pair;
import net.md_5.bungee.api.chat.BaseComponent;
import net.md_5.bungee.api.chat.ClickEvent;
import net.md_5.bungee.api.chat.ComponentBuilder;
import net.md_5.bungee.api.chat.HoverEvent;
import net.md_5.bungee.api.chat.TextComponent;

import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Sound;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Item;
import org.bukkit.entity.Player;
import org.bukkit.inventory.CraftingInventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.scheduler.BukkitTask;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

public class DuelArena {
    private static final String PREFIX = "&6&lDUELS &8» &r";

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
    private long fightStartTime = -1;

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
        firstBase.applyKit();
        secondBase.applyKit();
        letsStart();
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
        clearCraftingGrid(player);
        ApexCore core = ApexCore.getInstance();
        if (core != null) {
            if (core.getItemManager() != null) {
                core.getItemManager().stripBankNotesFromInventory(player);
            }
            if (core.getMoneyPouchManager() != null) {
                core.getMoneyPouchManager().stripFromInventory(player);
            }
            if (core.getCooldownManager() != null) {
                core.getCooldownManager().clearGodAppleCooldown(player);
            }
        }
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

        // Server-wide duel start announcement
        if (!firstBase.getPlayers().isEmpty() && !secondBase.getPlayers().isEmpty()) {
            String p1 = firstBase.getPlayers().get(0).getName();
            String p2 = secondBase.getPlayers().get(0).getName();
            Bukkit.broadcastMessage(ChatUtil.color(PREFIX + "&6" + p1 + " &7vs &6" + p2 + " &8— &7Duel started!"));
            TextComponent spectateLine = createSpectateClickComponent(p1);
            Set<UUID> participants = new HashSet<>();
            firstBase.getPlayers().forEach(pl -> participants.add(pl.getUniqueId()));
            secondBase.getPlayers().forEach(pl -> participants.add(pl.getUniqueId()));
            for (Player online : Bukkit.getOnlinePlayers()) {
                if (participants.contains(online.getUniqueId())) continue;
                online.spigot().sendMessage(spectateLine);
            }
        }

        setState(DuelState.STARTING);
    }

    // ── Fight phase ───────────────────────────────────────────────────────────

    public void letsFight() {
        fightStartTime = System.currentTimeMillis();
        allPlayers().forEach(p -> {
            p.sendTitle(ChatUtil.color("&a&lFIGHT"), "");
            p.playSound(p.getLocation(), Sound.ENDERDRAGON_GROWL, 1f, 1f);
        });
        setState(DuelState.FIGHTING);
    }

    public int getFightDurationSeconds() {
        if (fightStartTime < 0) return 0;
        return (int) ((System.currentTimeMillis() - fightStartTime) / 1000L);
    }

    // ── Loot phase ────────────────────────────────────────────────────────────

    public void letsLoot() {
        DuelBase winnerBase = getWinner();
        DuelBase loserBase  = getLoser();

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
                        winners.get(0), losers.get(0), firstBase.getKitId(), wager);
            }
        }

        // Fight is over — clear combat tags so spawn TP at duel end is not blocked.
        ApexCore core = ApexCore.getInstance();
        CombatManager combat = core.getCombatManager();
        if (combat != null) {
            allPlayers().forEach(combat::clearTag);
        }

        if (winnerBase != null) {
            final String winSubtitle = ChatUtil.color(
                    wager > 0 ? "&a+$" + String.format("%.0f", wager) + " earned!" : "&7Well played!");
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

        // Server-wide winner announcement + XP reward
        if (winnerBase != null && loserBase != null
                && !winnerBase.getPlayers().isEmpty() && !loserBase.getPlayers().isEmpty()) {
            String winnerName = winnerBase.getPlayers().get(0).getName();
            String loserName  = loserBase.getPlayers().get(0).getName();
            String wagerStr   = wager > 0 ? " &8(&a$" + String.format("%.0f", wager) + "&8)" : "";
            Bukkit.broadcastMessage(ChatUtil.color(PREFIX + "&f" + winnerName
                    + " &7defeated &f" + loserName + " &7in a duel" + wagerStr));

            for (Player winner : winnerBase.getPlayers()) {
                int duelXp = core.getConfig().getInt("progression-xp.duel-win", 10);
                core.getPlayerDataManager().grantProfileXp(winner, duelXp);
                core.getPlayerDataManager().addApexXp(winner, duelXp);
            }
        }

        setState(DuelState.LOOTING);

        final DuelManager duelManager = core.getDuelManager();
        final String specEndMsg = ChatUtil.color("&7The duel has ended.");

        new BukkitRunnable() {
            @Override public void run() {
                for (Player p : new ArrayList<>(allPlayers())) {
                    if (p != null && p.isOnline()) {
                        duelManager.releasePlayerFromDuel(p, DuelArena.this, null);
                    }
                }
                for (Player s : new ArrayList<>(spectators)) {
                    if (s != null && s.isOnline()) {
                        duelManager.releasePlayerFromDuel(s, DuelArena.this, specEndMsg);
                    }
                }
            }
        }.runTaskLater(core, 1L);

        new BukkitRunnable() {
            @Override public void run() { release(); }
        }.runTaskLater(core, 2L);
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
        ApexCore core = ApexCore.getInstance();
        DuelManager duelManager = core.getDuelManager();
        final String specEndMsg = ChatUtil.color("&7The duel has ended.");

        for (Player p : new ArrayList<>(allPlayers())) {
            if (p != null && p.isOnline()) {
                duelManager.releasePlayerFromDuel(p, this, null);
            }
        }
        for (Player s : new ArrayList<>(spectators)) {
            if (s != null && s.isOnline()) {
                duelManager.releasePlayerFromDuel(s, this, specEndMsg);
            }
        }
        spectators.clear();
    }

    public void stop() {
        forceStop();
        release();
    }

    public void leave(Player player, boolean triggerRelease) {
        if (player == null) return;
        ApexCore core = ApexCore.getInstance();
        DuelManager duelManager = core.getDuelManager();

        if (triggerRelease && state != DuelState.AVAILABLE && isParticipant(player)) {
            DuelBase base = getParticipant(player);
            if (base != null) base.setLost(true);
            stop();
            return;
        }

        if (isSpectator(player) || isParticipant(player)) {
            duelManager.releasePlayerFromDuel(player, this, null);
        }
    }

    public void unbindPlayer(Player player) {
        if (player == null) return;
        spectators.remove(player);
        firstBase.removePlayer(player);
        secondBase.removePlayer(player);
        for (Player other : Bukkit.getOnlinePlayers()) {
            other.showPlayer(player);
            player.showPlayer(other);
        }
    }

    private void clearCraftingGrid(Player player) {
        if (player == null || player.getOpenInventory() == null) return;
        if (player.getOpenInventory().getTopInventory() instanceof CraftingInventory) {
            CraftingInventory crafting = (CraftingInventory) player.getOpenInventory().getTopInventory();
            crafting.setMatrix(new ItemStack[]{null, null, null, null});
            crafting.setResult(null);
        }
        player.setItemOnCursor(null);
    }

    public void release() {
        DuelManager duelManager = ApexCore.getInstance().getDuelManager();
        spectators.clear();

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
        // Force-destroy on clients too — a plain remove() can leave un-pickup-able ghost items
        // when the removal races with the end-of-duel teleport / arena chunk unload.
        gg.theapex.core.utils.GroundItemCleanupUtil.clearGroundItems(center, 50);
    }

    private static TextComponent createSpectateClickComponent(String targetPlayer) {
        TextComponent line = new TextComponent("");
        String legacy = ChatUtil.color("  &e&nClick here to spectate");
        for (BaseComponent part : TextComponent.fromLegacyText(legacy)) {
            line.addExtra(part);
        }
        line.setClickEvent(new ClickEvent(ClickEvent.Action.RUN_COMMAND, "/duel spectate " + targetPlayer));
        line.setHoverEvent(new HoverEvent(HoverEvent.Action.SHOW_TEXT,
                new ComponentBuilder(ChatUtil.color(
                        "&6&lSpectate this duel\n"
                                + "&8* &7Watching &f" + targetPlayer + "\n"
                                + "&8* &7Type &f/duel spectate &7to leave"))
                        .create()));
        return line;
    }

    // ── Spectator ─────────────────────────────────────────────────────────────

    public boolean spectate(Player player) {
        if (isSpectator(player) || isParticipant(player)) return false;
        InventoryManager im = ApexCore.getInstance().getInventoryManager();

        allPlayers().forEach(p -> { if (!p.equals(player)) p.hidePlayer(player); });

        im.saveInventory(player);
        player.setGameMode(GameMode.SPECTATOR);
        player.updateInventory();

        List<Player> alive = new ArrayList<>();
        alive.addAll(firstBase.getAlivePlayers());
        alive.addAll(secondBase.getAlivePlayers());
        if (!alive.isEmpty()) {
            player.teleport(alive.get((int) (Math.random() * alive.size())).getLocation());
        }

        spectators.add(player);

        String s1 = firstBase.getPlayers().isEmpty()  ? "?" : firstBase.getPlayers().get(0).getName();
        String s2 = secondBase.getPlayers().isEmpty() ? "?" : secondBase.getPlayers().get(0).getName();
        player.sendMessage(ChatUtil.color("&7You are now spectating &f" + s1 + " &7vs &f" + s2 + "&7."));

        allPlayers().forEach(p -> p.sendMessage(
                ChatUtil.color("&8[Spectator] &7" + player.getName() + " &8is now watching.")));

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

        public DuelArena activate(Player sender, Player receiver, String kitId) {
            DuelManager dm = ApexCore.getInstance().getDuelManager();
            DuelKitManager kits = ApexCore.getInstance().getDuelKitManager();
            String normalized = kits.normalizeDuelKitId(kitId);
            DuelBase first  = new DuelBase(sender,   baseLocations.getLeft());
            DuelBase second = new DuelBase(receiver, baseLocations.getRight());
            first.setKitId(normalized);
            second.setKitId(normalized);
            DuelArena arena = new DuelArena(first, second, arenaName);
            dm.getActiveArenas().add(arena);
            dm.getAvailableArenas().remove(this);
            return arena;
        }

        public DuelArena activate(Player sender, Player receiver) {
            return activate(sender, receiver, DuelKitManager.DEFAULT_DUEL_KIT_ID);
        }
    }
}
