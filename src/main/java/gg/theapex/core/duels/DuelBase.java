package gg.theapex.core.duels;

import gg.theapex.core.ApexCore;
import gg.theapex.core.managers.DuelKitManager;
import gg.theapex.core.managers.ItemManager;
import gg.theapex.core.managers.MoneyPouchManager;
import org.bukkit.Location;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.potion.PotionEffect;

import java.util.*;
import java.util.Locale;

public class DuelBase {
    private final List<Player> players;
    private final List<Player> alivePlayers;
    private final Location spawnLocation;
    private final DuelPreviewInventory opponentPreview;
    private boolean lost = false;
    private String kitId = DuelKitManager.DEFAULT_DUEL_KIT_ID;

    private final Map<UUID, ItemStack[]>              savedContents = new HashMap<>();
    private final Map<UUID, ItemStack[]>              savedArmor    = new HashMap<>();
    private final Map<UUID, Collection<PotionEffect>> savedEffects  = new HashMap<>();

    public DuelBase(Player player, Location spawnLocation) {
        this.players = new ArrayList<>();
        this.players.add(player);
        this.alivePlayers = new ArrayList<>();
        this.alivePlayers.add(player);
        this.opponentPreview = new DuelPreviewInventory(player);
        this.spawnLocation = spawnLocation;
    }

    /**
     * Deep-clones inventory + armor + effects before the duel starts.
     * Called once in prepareDuelists(), BEFORE im.saveInventoryOnly().
     */
    public void saveState() {
        ItemManager items = itemManager();
        for (Player p : players) {
            ItemStack[] contents = deepClone(p.getInventory().getContents());
            ItemStack[] armor = deepClone(p.getInventory().getArmorContents());
            if (items != null) {
                contents = items.stripBankNotes(contents);
                armor = items.stripBankNotes(armor);
            }
            MoneyPouchManager pouches = moneyPouchManager();
            if (pouches != null && pouches.shouldStripFromDuels()) {
                contents = pouches.strip(contents);
                armor = pouches.strip(armor);
            }
            savedContents.put(p.getUniqueId(), contents);
            savedArmor.put(p.getUniqueId(), armor);
            savedEffects.put(p.getUniqueId(), new ArrayList<>(p.getActivePotionEffects()));
        }
    }

    /** @deprecated Use saveState() */
    public void saveInventories() { saveState(); }

    /**
     * Applies kit loadout to all players in this base.
     * No-op for OWN_ITEMS — player keeps their own items.
     */
    public void applyKit() {
        ApexCore core = ApexCore.getInstance();
        if (core == null || core.getDuelKitManager().isOwnItems(kitId)) return;
        for (Player p : players) {
            core.getDuelKitManager().applyTo(p, kitId);
        }
    }

    /**
     * Restores inventory + armor + effects for a single player.
     * Called from DuelArena.leave() for participants.
     */
    public void restoreState(Player p) {
        if (!p.isOnline()) return;

        ItemStack[] contents = savedContents.get(p.getUniqueId());
        ItemStack[] armor    = savedArmor.get(p.getUniqueId());

        p.getInventory().clear();
        p.getInventory().setArmorContents(new ItemStack[4]);

        if (contents != null) p.getInventory().setContents(deepClone(contents));
        if (armor    != null) p.getInventory().setArmorContents(deepClone(armor));
        p.updateInventory();

        p.getActivePotionEffects().forEach(e -> p.removePotionEffect(e.getType()));
        Collection<PotionEffect> effects = savedEffects.get(p.getUniqueId());
        if (effects != null) effects.forEach(p::addPotionEffect);
    }

    /** Restores all players in this base (used on abort/forcestop). */
    public void restoreAll() {
        players.forEach(this::restoreState);
    }

    // ── Internal ──────────────────────────────────────────────────────────────

    private static ItemManager itemManager() {
        ApexCore core = ApexCore.getInstance();
        return core != null ? core.getItemManager() : null;
    }

    private static MoneyPouchManager moneyPouchManager() {
        ApexCore core = ApexCore.getInstance();
        return core != null ? core.getMoneyPouchManager() : null;
    }

    private ItemStack[] deepClone(ItemStack[] original) {
        if (original == null) return new ItemStack[0];
        ItemStack[] copy = new ItemStack[original.length];
        for (int i = 0; i < original.length; i++) {
            copy[i] = (original[i] != null) ? original[i].clone() : null;
        }
        return copy;
    }

    // ── Getters / Setters ─────────────────────────────────────────────────────

    public String getKitId()              { return kitId; }
    public void setKitId(String kitId) {
        this.kitId = kitId == null ? DuelKitManager.DEFAULT_DUEL_KIT_ID : kitId;
    }

    public void removePlayer(Player player) {
        if (player == null) return;
        players.remove(player);
        alivePlayers.remove(player);
    }

    /** @deprecated Use {@link #getKitId()} */
    public DuelKit getKit() {
        DuelKit k = DuelKitManager.enumFromId(kitId);
        return k != null ? k : DuelKit.OWN_ITEMS;
    }

    /** @deprecated Use {@link #setKitId(String)} */
    public void setKit(DuelKit kit) {
        this.kitId = kit == null ? DuelKitManager.OWN_ITEMS_ID : kit.name().toLowerCase(Locale.ROOT);
    }

    public Player getPlayer()             { return players.isEmpty() ? null : players.get(0); }
    public List<Player> getPlayers()      { return players; }
    public List<Player> getAlivePlayers() { return alivePlayers; }
    public Location getSpawnLocation()    { return spawnLocation; }
    public DuelPreviewInventory getOpponentPreview() { return opponentPreview; }
    public boolean isLost()               { return lost; }
    public void setLost(boolean lost)     { this.lost = lost; }

    public void kill(Player player) {
        alivePlayers.remove(player);
        if (alivePlayers.isEmpty()) setLost(true);
    }
}
