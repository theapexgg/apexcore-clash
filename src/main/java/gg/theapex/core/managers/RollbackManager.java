package gg.theapex.core.managers;
import com.google.gson.Gson;
import com.mongodb.client.model.Filters;
import com.mongodb.client.model.Sorts;
import gg.theapex.core.ApexCore;
import gg.theapex.core.data.InventoryBackup;
import gg.theapex.core.utils.BukkitSerialization;
import org.bson.Document;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
public class RollbackManager {

    private final ApexCore plugin;
    private final Gson gson;
    private boolean globalAutoRollback;
    private boolean globalPreventDrops;

    public RollbackManager(ApexCore plugin) {
        this.plugin = plugin;
        this.gson = new Gson();
        this.globalAutoRollback = plugin.getConfig().getBoolean("rollback.auto-rollback", false);
        this.globalPreventDrops = plugin.getConfig().getBoolean("rollback.prevent-drops", false);
    }

    public void createDeathBackup(Player player, String reason, boolean dropped) {
        UUID uuid = player.getUniqueId();
        String name = player.getName();
        String invBase64 = BukkitSerialization.toBase64(player.getInventory().getContents());
        String armorBase64 = BukkitSerialization.toBase64(player.getInventory().getArmorContents());
        long now = System.currentTimeMillis();
        String id = UUID.randomUUID().toString().substring(0, 8);

        InventoryBackup backup = new InventoryBackup(id, uuid, name, invBase64, armorBase64, now, reason, dropped);

        CompletableFuture.runAsync(() -> {
            Document doc = Document.parse(gson.toJson(backup));
            doc.put("_id", id);
            doc.put("owner", uuid.toString());
            plugin.getMongoManager().getInventoryCollection().insertOne(doc);

            long count = plugin.getMongoManager().getInventoryCollection().countDocuments(Filters.eq("owner", uuid.toString()));
            if (count > 100) {
                Document oldest = plugin.getMongoManager().getInventoryCollection()
                        .find(Filters.eq("owner", uuid.toString()))
                        .sort(Sorts.ascending("timestamp"))
                        .first();
                if (oldest != null) {
                    plugin.getMongoManager().getInventoryCollection().deleteOne(Filters.eq("_id", oldest.getString("_id")));
                }
            }
        });

        if (globalAutoRollback) {
            restoreBackup(player, invBase64, armorBase64,
                    ChatColor.GREEN + "Your inventory has been automatically restored.");
        }
    }

    private void restoreBackup(Player player, String invData, String armorData, String message) {
        Bukkit.getScheduler().runTask(plugin, () -> {
            player.getInventory().setContents(BukkitSerialization.itemStackArrayFromBase64(invData));
            player.getInventory().setArmorContents(BukkitSerialization.itemStackArrayFromBase64(armorData));
            player.updateInventory();
            if (message != null && !message.isEmpty()) {
                player.sendMessage(message);
            }
        });
    }

    public void restoreBackup(Player staff, Player target, String backupId) {
        CompletableFuture.runAsync(() -> {
            Document doc = plugin.getMongoManager().getInventoryCollection().find(Filters.eq("_id", backupId)).first();
            if (doc == null) {
                Bukkit.getScheduler().runTask(plugin,
                        () -> staff.sendMessage(ChatColor.RED + "Backup data not found."));
                return;
            }

            InventoryBackup backup = gson.fromJson(doc.toJson(), InventoryBackup.class);
            restoreBackup(target, backup.getInventoryData(), backup.getArmorData(),
                    ChatColor.GREEN + "Your inventory has been restored by staff.");
            Bukkit.getScheduler().runTask(plugin, () -> {
                staff.sendMessage(ChatColor.GREEN + "Restored inventory for " + target.getName());
                staff.playSound(staff.getLocation(), Sound.LEVEL_UP, 1f, 1.5f);
            });
        });
    }

    public CompletableFuture<List<InventoryBackup>> getBackups(UUID uuid) {
        return CompletableFuture.supplyAsync(() -> {
            List<InventoryBackup> list = new ArrayList<>();
            for (Document doc : plugin.getMongoManager().getInventoryCollection()
                    .find(Filters.eq("owner", uuid.toString()))
                    .sort(Sorts.descending("timestamp"))) {
                list.add(gson.fromJson(doc.toJson(), InventoryBackup.class));
            }
            return list;
        });
    }

    public CompletableFuture<InventoryBackup> getBackup(String backupId) {
        return CompletableFuture.supplyAsync(() -> {
            Document doc = plugin.getMongoManager().getInventoryCollection()
                    .find(Filters.eq("_id", backupId)).first();
            if (doc == null) return null;
            return gson.fromJson(doc.toJson(), InventoryBackup.class);
        });
    }

    public boolean isGlobalAutoRollback() { return globalAutoRollback; }
    public void setGlobalAutoRollback(boolean val) {
        this.globalAutoRollback = val;
        plugin.getConfig().set("rollback.auto-rollback", val);
        plugin.saveConfig();
    }

    public boolean isGlobalPreventDrops() { return globalPreventDrops; }
    public void setGlobalPreventDrops(boolean val) {
        this.globalPreventDrops = val;
        plugin.getConfig().set("rollback.prevent-drops", val);
        plugin.saveConfig();
    }
}