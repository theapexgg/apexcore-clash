package gg.theapex.core.commands;

import gg.theapex.core.ApexCore;
import gg.theapex.core.data.PlayerData;
import gg.theapex.core.utils.BukkitSerialization;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.event.EventPriority;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.block.Action;
import org.bukkit.block.Block;
import org.bukkit.Material;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;

public class EnderChestCommand implements CommandExecutor, Listener {

    public static final ConcurrentMap<UUID, Boolean> OPEN_CHESTS = new ConcurrentHashMap<>();

    private final ApexCore plugin;
    private final Map<UUID, Integer> openSizes = new HashMap<>();

    public EnderChestCommand(ApexCore plugin) {
        this.plugin = plugin;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!(sender instanceof Player)) return true;

        Player player = (Player) sender;
        if (OPEN_CHESTS.containsKey(player.getUniqueId()) && OPEN_CHESTS.get(player.getUniqueId())) {
            player.sendMessage(ChatColor.RED + "You already have an ender chest open.");
            return true;
        }

        openCustomEnderChest(player);

        return true;
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onEnderChestInteract(PlayerInteractEvent event) {
        if (event.getAction() != Action.RIGHT_CLICK_BLOCK) return;
        Block clicked = event.getClickedBlock();
        if (clicked == null || clicked.getType() != Material.ENDER_CHEST) return;

        event.setCancelled(true);
        openCustomEnderChest(event.getPlayer());
    }

    private void openCustomEnderChest(Player player) {
        int size = getEnderChestSize(player);
        PlayerData data = plugin.getPlayerDataManager().getData(player);
        if (data == null) {
            player.sendMessage(ChatColor.RED + "Could not load your profile data.");
            return;
        }

        Inventory inv = Bukkit.createInventory(null, size, ChatColor.GOLD + "Enderchest");
        if (data.getEnderChestData() != null) {
            try {
                ItemStack[] raw = BukkitSerialization.itemStackArrayFromBase64(data.getEnderChestData());
                ItemStack[] resized = new ItemStack[size];
                System.arraycopy(raw, 0, resized, 0, Math.min(raw.length, size));
                inv.setContents(resized);
            } catch (Exception ignored) {}
        }

        openSizes.put(player.getUniqueId(), size);
        OPEN_CHESTS.put(player.getUniqueId(), true);

        player.openInventory(inv);
    }

    @EventHandler
    public void onClose(InventoryCloseEvent event) {
        if (!(event.getPlayer() instanceof Player)) return;
        Player player = (Player) event.getPlayer();
        UUID uuid = player.getUniqueId();
        Integer size = openSizes.remove(uuid);
        if (size == null) return;

        if (!event.getView().getTitle().equals(ChatColor.GOLD + "Enderchest")) return;
        PlayerData data = plugin.getPlayerDataManager().getData(uuid);
        if (data == null) return;

        ItemStack[] contents = event.getInventory().getContents();
        ItemStack[] truncated = new ItemStack[size];
        System.arraycopy(contents, 0, truncated, 0, Math.min(contents.length, size));
        data.setEnderChestData(BukkitSerialization.toBase64(truncated));
        plugin.getPlayerDataManager().saveDataDirectly(data);
    }

    private int getEnderChestSize(Player player) {
        if (player.hasPermission("apex.rank.apex")
                || player.hasPermission("apex.rank.serpent")
                || player.hasPermission("apex.rank.vanguard")
                || player.hasPermission("apex.rank.warrior")) {
            return 54;
        }
        return 27;
    }
}
