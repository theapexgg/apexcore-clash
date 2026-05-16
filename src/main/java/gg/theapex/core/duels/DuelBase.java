package gg.theapex.core.duels;

import org.bukkit.Location;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.potion.PotionEffect;

import java.util.*;

public class DuelBase {
    private final List<Player> players;
    private final List<Player> alivePlayers;
    private final Location spawnLocation;
    private final DuelPreviewInventory opponentPreview;
    private boolean lost = false;
    private DuelKit kit = DuelKit.OWN_ITEMS;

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
        for (Player p : players) {
            savedContents.put(p.getUniqueId(), deepClone(p.getInventory().getContents()));
            savedArmor.put(p.getUniqueId(),    deepClone(p.getInventory().getArmorContents()));
            savedEffects.put(p.getUniqueId(),  new ArrayList<>(p.getActivePotionEffects()));
        }
    }

    /** @deprecated Use saveState() */
    public void saveInventories() { saveState(); }

    /**
     * Applies kit loadout to all players in this base.
     * No-op for OWN_ITEMS — player keeps their own items.
     */
    public void applyKit() {
        if (kit == DuelKit.OWN_ITEMS) return;
        for (Player p : players) {
            p.getInventory().clear();
            p.getInventory().setArmorContents(new ItemStack[4]);
            if (kit.getArmor()    != null) p.getInventory().setArmorContents(kit.getArmor());
            if (kit.getContents() != null) p.getInventory().setContents(kit.getContents());
            p.updateInventory();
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

    private ItemStack[] deepClone(ItemStack[] original) {
        if (original == null) return new ItemStack[0];
        ItemStack[] copy = new ItemStack[original.length];
        for (int i = 0; i < original.length; i++) {
            copy[i] = (original[i] != null) ? original[i].clone() : null;
        }
        return copy;
    }

    // ── Getters / Setters ─────────────────────────────────────────────────────

    public DuelKit getKit()               { return kit; }
    public void setKit(DuelKit kit)       { this.kit = kit; }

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
