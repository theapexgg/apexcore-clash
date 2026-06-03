package gg.theapex.core.managers;

import gg.theapex.core.ApexCore;
import gg.theapex.core.utils.BukkitSerialization;
import org.bukkit.Material;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.inventory.ItemStack;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.function.Predicate;

/**
 * Player gifts stored as YAML string list of Base64 {@link ItemStack} arrays (usually length 1).
 * Each {@link GiftEntry} carries the real YAML line index so claiming never desyncs when some lines fail to load.
 */
public class GiftManager {

    private final File file;
    private FileConfiguration config;

    public GiftManager(ApexCore plugin) {
        this.file = new File(plugin.getDataFolder(), "gifts.yml");
        load();
    }

    private void load() {
        if (!file.exists()) {
            try { file.createNewFile(); } catch (IOException ignored) {}
        }
        config = YamlConfiguration.loadConfiguration(file);
    }

    private void save() {
        try {
            config.save(file);
        } catch (IOException e) {
            e.printStackTrace();
        }
    }

    /** Wipes all pending gift inbox entries (season / map reset). */
    public void clearAllStoredGifts() {
        config = new YamlConfiguration();
        save();
    }

    /**
     * One stored package: one Base64 blob (serialized {@link ItemStack} array).
     */
    public void addGift(UUID receiver, ItemStack item) {
        if (item == null || item.getType() == Material.AIR) return;
        ItemStack put = item.clone();
        List<String> gifts = config.getStringList(receiver.toString());
        gifts.add(BukkitSerialization.toBase64(new ItemStack[]{put}));
        config.set(receiver.toString(), gifts);
        save();
    }

    /**
     * Stores several items as a single gift (one inbox slot / one claim delivers all).
     */
    public void addGiftBundle(UUID receiver, ItemStack[] items) {
        if (items == null || items.length == 0) return;
        List<ItemStack> nonAir = new ArrayList<>();
        for (ItemStack it : items) {
            if (it != null && it.getType() != Material.AIR) {
                nonAir.add(it.clone());
            }
        }
        if (nonAir.isEmpty()) return;
        List<String> gifts = config.getStringList(receiver.toString());
        gifts.add(BukkitSerialization.toBase64(nonAir.toArray(new ItemStack[0])));
        config.set(receiver.toString(), gifts);
        save();
    }

    /**
     * Gifts in display order, each tagged with its YAML line index for correct removal on claim.
     * Corrupt lines are pruned from disk (reverse order) so storage stays aligned with reality.
     */
    public List<GiftEntry> listGifts(UUID receiver) {
        List<String> lines = new ArrayList<>(config.getStringList(receiver.toString()));
        List<Integer> corrupt = new ArrayList<>();

        for (int i = 0; i < lines.size(); i++) {
            String b64 = lines.get(i);
            if (b64 == null || b64.isEmpty()) {
                corrupt.add(i);
                continue;
            }
            try {
                ItemStack[] arr = BukkitSerialization.itemStackArrayFromBase64(b64);
                if (arr == null || arr.length == 0) {
                    corrupt.add(i);
                    continue;
                }
                boolean any = false;
                for (ItemStack st : arr) {
                    if (st != null && st.getType() != Material.AIR) {
                        any = true;
                        break;
                    }
                }
                if (!any) {
                    corrupt.add(i);
                }
            } catch (Exception ex) {
                corrupt.add(i);
            }
        }

        if (!corrupt.isEmpty()) {
            Collections.sort(corrupt, Collections.reverseOrder());
            for (int idx : corrupt) {
                lines.remove(idx);
            }
            config.set(receiver.toString(), lines);
            save();
        }

        List<GiftEntry> out = new ArrayList<>();
        for (int i = 0; i < lines.size(); i++) {
            try {
                ItemStack[] arr = BukkitSerialization.itemStackArrayFromBase64(lines.get(i));
                if (arr == null || arr.length == 0) continue;
                ItemStack[] clone = new ItemStack[arr.length];
                for (int j = 0; j < arr.length; j++) {
                    clone[j] = arr[j] == null ? null : arr[j].clone();
                }
                out.add(new GiftEntry(i, clone));
            } catch (Exception ignored) {}
        }
        return out;
    }

    public void removeGiftAtYamlIndex(UUID receiver, int yamlLineIndex) {
        List<String> gifts = config.getStringList(receiver.toString());
        if (yamlLineIndex >= 0 && yamlLineIndex < gifts.size()) {
            gifts.remove(yamlLineIndex);
            config.set(receiver.toString(), gifts);
            save();
        }
    }

    public GiftPurgeResult purgeMatchingItems(Predicate<ItemStack> matcher, boolean execute) {
        GiftPurgeResult result = new GiftPurgeResult();
        if (matcher == null) return result;

        for (String key : config.getKeys(false)) {
            List<String> gifts = new ArrayList<>(config.getStringList(key));
            if (gifts.isEmpty()) continue;
            result.receiversScanned++;

            boolean receiverAffected = false;
            boolean receiverChanged = false;

            for (int i = 0; i < gifts.size(); i++) {
                String encoded = gifts.get(i);
                if (encoded == null || encoded.isEmpty()) continue;

                try {
                    ItemStack[] arr = BukkitSerialization.itemStackArrayFromBase64(encoded);
                    if (arr == null || arr.length == 0) continue;

                    boolean giftChanged = false;
                    int removedInGift = 0;
                    for (int slot = 0; slot < arr.length; slot++) {
                        ItemStack item = arr[slot];
                        if (item == null || item.getType() == Material.AIR) continue;
                        if (!matcher.test(item)) continue;
                        removedInGift += Math.max(1, item.getAmount());
                        giftChanged = true;
                        if (execute) arr[slot] = null;
                    }

                    if (!giftChanged) continue;

                    receiverAffected = true;
                    receiverChanged = true;
                    result.giftEntriesTouched++;
                    result.itemsRemoved += removedInGift;

                    if (execute) {
                        gifts.set(i, BukkitSerialization.toBase64(arr));
                    }
                } catch (Exception ignored) {
                    result.errors++;
                }
            }

            if (receiverAffected) result.receiversAffected++;
            if (execute && receiverChanged) {
                config.set(key, gifts);
            }
        }

        if (execute) save();
        return result;
    }

    public Set<String> getAllReceiverKeys() {
        return new HashSet<>(config.getKeys(false));
    }

    /**
     * Purges matching items from one receiver's gift inbox only.
     */
    public GiftPurgeResult purgeMatchingItemsForReceiver(UUID receiver, Predicate<ItemStack> matcher, boolean execute) {
        GiftPurgeResult result = new GiftPurgeResult();
        if (receiver == null || matcher == null) return result;

        String key = receiver.toString();
        List<String> gifts = new ArrayList<>(config.getStringList(key));
        if (gifts.isEmpty()) return result;

        result.receiversScanned = 1;
        boolean receiverChanged = false;

        for (int i = 0; i < gifts.size(); i++) {
            String encoded = gifts.get(i);
            if (encoded == null || encoded.isEmpty()) continue;

            try {
                ItemStack[] arr = BukkitSerialization.itemStackArrayFromBase64(encoded);
                if (arr == null || arr.length == 0) continue;

                boolean giftChanged = false;
                int removedInGift = 0;
                for (int slot = 0; slot < arr.length; slot++) {
                    ItemStack item = arr[slot];
                    if (item == null || item.getType() == Material.AIR) continue;
                    if (!matcher.test(item)) continue;
                    removedInGift += Math.max(1, item.getAmount());
                    giftChanged = true;
                    if (execute) arr[slot] = null;
                }

                if (!giftChanged) continue;

                receiverChanged = true;
                result.giftEntriesTouched++;
                result.itemsRemoved += removedInGift;

                if (execute) {
                    gifts.set(i, BukkitSerialization.toBase64(arr));
                }
            } catch (Exception ignored) {
                result.errors++;
            }
        }

        if (receiverChanged) result.receiversAffected = 1;
        if (execute && receiverChanged) {
            config.set(key, gifts);
            save();
        }
        return result;
    }

    public static final class GiftPurgeResult {
        private int receiversScanned;
        private int receiversAffected;
        private int giftEntriesTouched;
        private int itemsRemoved;
        private int errors;

        public int getReceiversScanned() { return receiversScanned; }
        public int getReceiversAffected() { return receiversAffected; }
        public int getGiftEntriesTouched() { return giftEntriesTouched; }
        public int getItemsRemoved() { return itemsRemoved; }
        public int getErrors() { return errors; }
    }

    public static final class GiftEntry {
        private final int yamlLineIndex;
        private final ItemStack[] contents;

        public GiftEntry(int yamlLineIndex, ItemStack[] contents) {
            this.yamlLineIndex = yamlLineIndex;
            this.contents = contents;
        }

        public int getYamlLineIndex() {
            return yamlLineIndex;
        }

        /** Defensive copy — safe to mutate for {@link org.bukkit.inventory.Inventory#addItem}. */
        public ItemStack[] getContents() {
            ItemStack[] out = new ItemStack[contents.length];
            for (int i = 0; i < contents.length; i++) {
                out[i] = contents[i] == null ? null : contents[i].clone();
            }
            return out;
        }

        /** Icon for inbox: first non-air, or chest for multi-type bundles. */
        public ItemStack getDisplayIcon() {
            int nonNull = 0;
            ItemStack first = null;
            for (ItemStack s : contents) {
                if (s != null && s.getType() != Material.AIR) {
                    nonNull++;
                    if (first == null) first = s;
                }
            }
            if (nonNull == 0) {
                return new ItemStack(Material.BARRIER);
            }
            if (nonNull == 1) {
                return first.clone();
            }
            ItemStack chest = new ItemStack(Material.CHEST);
            org.bukkit.inventory.meta.ItemMeta meta = chest.getItemMeta();
            meta.setDisplayName(org.bukkit.ChatColor.GOLD + "" + org.bukkit.ChatColor.BOLD + "Gift Bundle");
            List<String> lore = new ArrayList<>();
            lore.add(org.bukkit.ChatColor.GRAY + "Contains " + org.bukkit.ChatColor.WHITE + nonNull + org.bukkit.ChatColor.GRAY + " item types.");
            lore.add(org.bukkit.ChatColor.DARK_GRAY + "Click to claim all.");
            meta.setLore(lore);
            chest.setItemMeta(meta);
            return chest;
        }

        public int countNonEmptyTypes() {
            int n = 0;
            for (ItemStack s : contents) {
                if (s != null && s.getType() != Material.AIR) n++;
            }
            return n;
        }
    }
}
