package gg.theapex.core.gui;

import gg.theapex.core.ApexCore;
import gg.theapex.core.managers.EventManager;
import gg.theapex.core.utils.ChatUtil;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.util.*;

public class EventManageGUI implements Listener {

    private final ApexCore plugin;
    private final EventManager manager;

    public EventManageGUI(ApexCore plugin) {
        this.plugin = plugin;
        this.manager = plugin.getEventManager();
        Bukkit.getPluginManager().registerEvents(this, plugin);
    }

    public void open(Player p) {
        Inventory inv = Bukkit.createInventory(null, 45, ChatUtil.color("&8» &0Architectural Hub"));
        drawBorder(inv);

        inv.setItem(19, createItem(Material.DIAMOND_SWORD, "&6&lTDM Editor", "&7Configure Team Spawns"));
        inv.setItem(20, createItem(Material.IRON_SWORD, "&e&lFFA Editor", "&7Configure Free For All"));
        inv.setItem(21, createItem(Material.LEASH, "&b&lSUMO Editor", "&7Configure Sumo Arena"));
        inv.setItem(22, createItem(Material.DIAMOND_SPADE, "&f&lSPLEEF Editor", "&7Configure Spleef Arena"));
        inv.setItem(23, createItem(Material.BOW, "&c&lOITC Editor", "&7Configure OITC Spawns"));
        inv.setItem(24, createItem(Material.WOOL, "&d&lBLOCK PARTY Editor", (short) 6, "&7Configure Colors"));

        p.openInventory(inv);
        p.playSound(p.getLocation(), Sound.CHEST_OPEN, 1f, 1f);
    }

    public void openMapSelect(Player p, String mode) {
        Inventory inv = Bukkit.createInventory(null, 45, ChatUtil.color("&8» &0Database: " + mode.toUpperCase()));
        drawBorder(inv);

        List<String> maps = manager.getMaps(mode);
        if (maps.isEmpty()) {
            inv.setItem(22, createItem(Material.COAL_BLOCK, "&c&lNO RECORDS FOUND"));
        } else {
            for (String map : maps) {
                inv.addItem(createItem(Material.EMPTY_MAP, "&6&lARENA: &f" + map));
            }
        }

        inv.setItem(40, createItem(Material.ARROW, "&c« Back"));
        p.openInventory(inv);
    }

    public void openMapDetails(Player p, String mode, String map) {
        boolean oitcExtended = mode.equalsIgnoreCase("OITC");
        int invSize = oitcExtended ? 54 : 45;
        Inventory inv = Bukkit.createInventory(null, invSize,
                ChatUtil.color("&8» &0Settings: " + mode.toUpperCase() + " / " + map));
        drawBorder(inv, invSize);

        List<ItemStack> pointItems = new ArrayList<>();
        String[] required;

        if (mode.equalsIgnoreCase("OITC")) {
            required = EventManager.buildOitcSpawnPointNames(manager.getOitcMaxSpawnPoints());
        } else if (mode.equalsIgnoreCase("FFA") || mode.equalsIgnoreCase("SPLEEF") || mode.equalsIgnoreCase("BLOCKPARTY")) {
            required = new String[]{"L1", "L2", "L3", "L4", "lobby", "spectator"};
        } else {
            required = new String[]{"team1", "team2", "lobby", "spectator"};
        }

        for (String type : required) {
            boolean isSet = manager.getLocation(mode, map, type) != null;
            Material mat = isSet ? Material.EMERALD_BLOCK : Material.REDSTONE_BLOCK;
            pointItems.add(createItem(mat, "&6&lPOINT: &e" + type.toUpperCase(),
                    "&7Status: " + (isSet ? "&a&lSET" : "&c&lNOT SET"), "", isSet ? "&4&nShift-Click to Delete" : "&8Waiting..."));
        }

        if (mode.equalsIgnoreCase("SUMO") || mode.equalsIgnoreCase("SPLEEF") || mode.equalsIgnoreCase("BLOCKPARTY")) {
            boolean regionSet = plugin.getConfig().contains("events." + mode.toLowerCase() + ".regions." + map);
            Material mat = regionSet ? Material.EMERALD_BLOCK : Material.REDSTONE_BLOCK;
            pointItems.add(createItem(mat, "&b&lREGION LINK", "&7Status: " + (regionSet ? "&a&lLINKED" : "&c&lUNLINKED"), "", "&7Use /event setlocation ... region"));
        }

        int[] dynamicSlots = oitcExtended
                ? new int[]{10, 11, 12, 13, 14, 15, 16, 19, 20, 21, 22, 23, 24, 25}
                : layoutSlotsForCount(pointItems.size());

        for (int i = 0; i < pointItems.size() && i < dynamicSlots.length; i++) {
            inv.setItem(dynamicSlots[i], pointItems.get(i));
        }

        int backSlot = oitcExtended ? 49 : 40;
        int wipeSlot = oitcExtended ? 53 : 44;
        inv.setItem(backSlot, createItem(Material.ARROW, "&c« Back"));
        inv.setItem(wipeSlot, createItem(Material.TNT, "&4&lWIPE REGISTRY"));
        p.openInventory(inv);
    }

    private static int[] layoutSlotsForCount(int size) {
        if (size == 4) return new int[]{20, 21, 23, 24};
        if (size == 5) return new int[]{20, 21, 22, 23, 24};
        if (size == 6) return new int[]{19, 20, 21, 23, 24, 25};
        return new int[]{19, 20, 21, 22, 23, 24, 25};
    }

    @EventHandler
    public void onClick(InventoryClickEvent e) {
        if (e.getInventory() == null || e.getInventory().getTitle() == null) return;
        String rawTitle = e.getInventory().getTitle();
        String plainTitle = ChatColor.stripColor(rawTitle);
        if (!plainTitle.startsWith("» Architectural Hub")
                && !plainTitle.startsWith("» Database:")
                && !plainTitle.startsWith("» Settings:")) return;

        e.setCancelled(true);
        ItemStack item = e.getCurrentItem();
        if (item == null || item.getType() == Material.AIR) return;
        Player p = (Player) e.getWhoClicked();

        if (plainTitle.equals("» Architectural Hub")) {
            if (item.getType() == Material.DIAMOND_SWORD) openMapSelect(p, "TDM");
            else if (item.getType() == Material.IRON_SWORD) openMapSelect(p, "FFA");
            else if (item.getType() == Material.LEASH) openMapSelect(p, "SUMO");
            else if (item.getType() == Material.DIAMOND_SPADE) openMapSelect(p, "SPLEEF");
            else if (item.getType() == Material.BOW) openMapSelect(p, "OITC");
            else if (item.getType() == Material.WOOL) openMapSelect(p, "BLOCKPARTY");
        }
        else if (plainTitle.contains("Database:")) {
            String mode = plainTitle.replace("» Database: ", "").trim();
            if (item.getType() == Material.ARROW) open(p);
            else if (item.getType() == Material.EMPTY_MAP) {
                String mapName = ChatColor.stripColor(item.getItemMeta().getDisplayName()).replace("ARENA: ", "");
                openMapDetails(p, mode, mapName);
            }
        }
        else if (plainTitle.contains("Settings:")) {
            String content = plainTitle.replace("» Settings: ", "");
            String[] parts = content.split(" / ");
            String mode = parts[0].trim();
            String map = parts[1].trim();

            if (item.getType() == Material.ARROW) openMapSelect(p, mode);
            else if (item.getType() == Material.TNT && e.isShiftClick()) {
                manager.removeMap(mode, map);
                openMapSelect(p, mode);
            }
            else if ((item.getType() == Material.EMERALD_BLOCK || item.getType() == Material.REDSTONE_BLOCK) && e.isShiftClick()) {
                String type = ChatColor.stripColor(item.getItemMeta().getDisplayName()).replace("POINT: ", "").toLowerCase();
                if (!type.contains("region")) {
                    manager.removeLocation(mode, map, type);
                    openMapDetails(p, mode, map);
                }
            }
        }
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onDrag(InventoryDragEvent e) {
        if (e.getView() == null) return;
        String title = e.getView().getTitle();
        if (title == null) return;
        String plain = ChatColor.stripColor(title);
        if (!plain.startsWith("» Architectural Hub")
                && !plain.startsWith("» Database:")
                && !plain.startsWith("» Settings:")) return;

        int top = e.getView().getTopInventory().getSize();
        for (int raw : e.getRawSlots()) {
            if (raw < top) {
                e.setCancelled(true);
                return;
            }
        }
    }

    private void drawBorder(Inventory inv) {
        drawBorder(inv, inv.getSize());
    }

    private void drawBorder(Inventory inv, int size) {
        ItemStack dark = createItem(Material.STAINED_GLASS_PANE, " ", (short) 15);
        int rows = size / 9;
        for (int i = 0; i < size; i++) {
            int row = i / 9;
            int col = i % 9;
            if (row == 0 || row == rows - 1 || col == 0 || col == 8) {
                inv.setItem(i, dark);
            }
        }
    }

    private ItemStack createItem(Material mat, String name, String... lore) { return createItem(mat, name, (short) 0, lore); }
    private ItemStack createItem(Material mat, String name, short data, String... lore) {
        ItemStack item = new ItemStack(mat, 1, data);
        ItemMeta meta = item.getItemMeta();
        meta.setDisplayName(ChatUtil.color(name));
        List<String> list = new ArrayList<>();
        for (String s : lore) list.add(ChatUtil.color(s));
        meta.setLore(list);
        meta.addItemFlags(ItemFlag.HIDE_ATTRIBUTES);
        item.setItemMeta(meta);
        return item;
    }
}