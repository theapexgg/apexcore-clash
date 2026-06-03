package gg.theapex.core.managers;

import gg.theapex.core.ApexCore;
import gg.theapex.core.data.PlayerData;
import gg.theapex.core.utils.ChatUtil;
import gg.theapex.core.utils.ItemFilterUtil;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.scheduler.BukkitTask;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

public class FilterManager {

    private static final long SAVE_DELAY_TICKS = 40L;

    public static final class FilterSnapshot {
        private final boolean enabled;
        private final Set<String> keys;
        private final Set<Material> materialGate;

        FilterSnapshot(boolean enabled, Set<String> keys) {
            this.enabled = enabled;
            this.keys = keys == null ? new HashSet<>() : new HashSet<>(keys);
            this.materialGate = buildMaterialGate(this.keys);
        }

        private static Set<Material> buildMaterialGate(Set<String> keys) {
            Set<Material> gate = new HashSet<>();
            for (String key : keys) {
                Material m = ItemFilterUtil.materialFromKey(key);
                if (m != null) gate.add(m);
            }
            return gate;
        }

        public boolean isEnabled() { return enabled; }
        public Set<String> getKeys() { return keys; }
        public Set<Material> getMaterialGate() { return materialGate; }
    }

    private final ApexCore plugin;
    private final FilterCatalog catalog = new FilterCatalog();
    private final Map<UUID, FilterSnapshot> snapshots = new HashMap<>();
    private final Map<UUID, BukkitTask> pendingSaves = new HashMap<>();

    public FilterManager(ApexCore plugin) {
        this.plugin = plugin;
        catalog.load(plugin);
    }

    public FilterCatalog getCatalog() {
        return catalog;
    }

    public void reloadCatalog() {
        catalog.load(plugin);
    }

    /** Rebuild in-memory snapshot after PlayerData load or edit. */
    public void refreshSnapshot(PlayerData data) {
        if (data == null) return;
        snapshots.put(data.getUuid(), new FilterSnapshot(data.isFilterEnabled(), data.getJunkFilter()));
    }

    public void invalidateSnapshot(UUID uuid) {
        snapshots.remove(uuid);
    }

    private FilterSnapshot snapshot(Player player) {
        if (player == null) return new FilterSnapshot(false, new HashSet<>());
        UUID uuid = player.getUniqueId();
        FilterSnapshot cached = snapshots.get(uuid);
        if (cached != null) return cached;

        PlayerData data = plugin.getPlayerDataManager().getData(player);
        if (data == null) return new FilterSnapshot(false, new HashSet<>());

        FilterSnapshot snap = new FilterSnapshot(data.isFilterEnabled(), data.getJunkFilter());
        snapshots.put(uuid, snap);
        return snap;
    }

    // ── Pickup ─────────────────────────────────────────────────────────────

    public boolean shouldBlockPickup(Player player, ItemStack stack) {
        if (player == null || stack == null) return false;
        FilterSnapshot snap = snapshot(player);
        return ItemFilterUtil.shouldBlock(plugin, stack, snap.isEnabled(), snap.getKeys(), snap.getMaterialGate());
    }

    // ── Toggle / edit ────────────────────────────────────────────────────────

    public void toggleFilter(Player player) {
        PlayerData data = plugin.getPlayerDataManager().getData(player);
        if (data == null) return;

        boolean newState = !data.isFilterEnabled();
        data.setFilterEnabled(newState);
        refreshSnapshot(data);
        scheduleSave(data);

        player.sendMessage(ChatUtil.color(newState
                ? "&6&lFilter &8» &aItem filter enabled."
                : "&6&lFilter &8» &cItem filter disabled."));
    }

    public void addKey(Player player, String rawKey) {
        String key = ItemFilterUtil.normalizeKey(rawKey);
        if (key == null || ItemFilterUtil.materialFromKey(key) == null) {
            player.sendMessage(ChatUtil.color("&cInvalid item name."));
            return;
        }
        addKeyInternal(player, key);
    }

    public void addKeyFromHand(Player player, ItemStack hand) {
        if (hand == null || hand.getType() == Material.AIR) {
            player.sendMessage(ChatUtil.color("&cNothing in hand!"));
            return;
        }
        String key = ItemFilterUtil.resolveKeyFromHand(hand);
        if (key == null) {
            player.sendMessage(ChatUtil.color("&cCould not resolve filter key."));
            return;
        }
        addKeyInternal(player, key);
    }

    private void addKeyInternal(Player player, String key) {
        PlayerData data = plugin.getPlayerDataManager().getData(player);
        if (data == null) return;

        if (data.getJunkFilter().contains(key)) {
            player.sendMessage(ChatUtil.color("&cThat item is already filtered."));
            return;
        }

        data.addJunkItem(key);
        refreshSnapshot(data);
        scheduleSave(data);
        player.sendMessage(ChatUtil.color("&6&lFilter &8» &aAdded &f" + key + " &ato filter."));
    }

    public void removeKey(Player player, String rawKey) {
        String key = ItemFilterUtil.normalizeKey(rawKey);
        if (key == null) {
            player.sendMessage(ChatUtil.color("&cInvalid item name."));
            return;
        }

        PlayerData data = plugin.getPlayerDataManager().getData(player);
        if (data == null) return;

        if (!data.getJunkFilter().contains(key)) {
            player.sendMessage(ChatUtil.color("&cThat item is not in your filter."));
            return;
        }

        data.removeJunkItem(key);
        refreshSnapshot(data);
        scheduleSave(data);
        player.sendMessage(ChatUtil.color("&6&lFilter &8» &aRemoved &f" + key + " &afrom filter."));
    }

    public void toggleKey(Player player, String key) {
        PlayerData data = plugin.getPlayerDataManager().getData(player);
        if (data == null) return;

        if (data.getJunkFilter().contains(key)) {
            data.removeJunkItem(key);
        } else {
            data.addJunkItem(key);
        }
        refreshSnapshot(data);
        scheduleSave(data);
    }

    public boolean isKeyFiltered(Player player, String key) {
        return snapshot(player).getKeys().contains(key);
    }

    public Set<String> getFilteredKeys(Player player) {
        return new HashSet<>(snapshot(player).getKeys());
    }

    public boolean isFilterEnabled(Player player) {
        return snapshot(player).isEnabled();
    }

    public void applyPreset(Player player, String presetId) {
        FilterCatalog.Preset preset = null;
        for (FilterCatalog.Preset p : catalog.getPresets()) {
            if (p.getId().equalsIgnoreCase(presetId)) {
                preset = p;
                break;
            }
        }
        if (preset == null) return;

        PlayerData data = plugin.getPlayerDataManager().getData(player);
        if (data == null) return;

        if (preset.isClear()) {
            data.getJunkFilter().clear();
            player.sendMessage(ChatUtil.color("&6&lFilter &8» &7All filters cleared."));
        } else {
            int added = 0;
            for (String key : preset.getItems()) {
                if (!data.getJunkFilter().contains(key)) {
                    data.addJunkItem(key);
                    added++;
                }
            }
            player.sendMessage(ChatUtil.color("&6&lFilter &8» &7Applied preset: "
                    + ChatUtil.color(preset.getName()) + " &7(&f+" + added + "&7)"));
        }

        refreshSnapshot(data);
        scheduleSave(data);
    }

    public void clearAll(Player player) {
        applyPreset(player, "clear_all");
    }

    // ── List ─────────────────────────────────────────────────────────────────

    public void listFilter(Player player) {
        PlayerData data = plugin.getPlayerDataManager().getData(player);
        if (data == null) return;

        Set<String> keys = data.getJunkFilter();
        player.sendMessage(ChatUtil.color("&8&l✦ &6&lItem Filter &8&l✦"));
        player.sendMessage(ChatUtil.color("&7Status: " + (data.isFilterEnabled() ? "&aEnabled" : "&cDisabled")
                + " &8| &7Filtered: &f" + keys.size()));
        player.sendMessage(ChatUtil.color("&8▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬"));

        if (keys.isEmpty()) {
            player.sendMessage(ChatUtil.color("&7No items filtered. Use &e/itemfilter &7to open the GUI."));
            return;
        }

        Map<String, List<String>> grouped = new LinkedHashMap<>();
        for (String key : keys) {
            String catId = catalog.categoryForKey(key);
            FilterCatalog.Category cat = catalog.getCategory(catId);
            String label = cat != null ? ChatUtil.color(cat.getDisplay()) : "&7Other";
            grouped.computeIfAbsent(label, k -> new ArrayList<>()).add(key);
        }

        for (Map.Entry<String, List<String>> entry : grouped.entrySet()) {
            player.sendMessage(entry.getKey());
            for (String key : entry.getValue()) {
                player.sendMessage(ChatUtil.color("  &7- &f" + key));
            }
        }
    }

    // ── Persistence ──────────────────────────────────────────────────────────

    private void scheduleSave(PlayerData data) {
        UUID uuid = data.getUuid();
        BukkitTask existing = pendingSaves.remove(uuid);
        if (existing != null) existing.cancel();

        BukkitTask task = Bukkit.getScheduler().runTaskLater(plugin, () -> {
            pendingSaves.remove(uuid);
            plugin.getPlayerDataManager().saveDataDirectly(data);
        }, SAVE_DELAY_TICKS);
        pendingSaves.put(uuid, task);
    }

    public void flushSave(Player player) {
        if (player == null) return;
        flushSaveUuid(player.getUniqueId());
    }

    public void flushSaveUuid(UUID uuid) {
        BukkitTask existing = pendingSaves.remove(uuid);
        if (existing != null) existing.cancel();

        PlayerData data = plugin.getPlayerDataManager().getData(uuid);
        if (data != null && !plugin.isMongoWritesSuspended()) {
            plugin.getPlayerDataManager().saveDataDirectly(data);
        }
    }

    public void flushAllSaves() {
        for (UUID uuid : new HashSet<>(pendingSaves.keySet())) {
            flushSaveUuid(uuid);
        }
        pendingSaves.clear();
    }

    // ── Legacy API (commands / compat) ───────────────────────────────────────

    public void addJunkItem(Player player, String materialName) {
        addKey(player, materialName);
    }

    public void removeJunkItem(Player player, String materialName) {
        removeKey(player, materialName);
    }

    public List<String> getFilterList(Player player) {
        return new ArrayList<>(getFilteredKeys(player));
    }
}
