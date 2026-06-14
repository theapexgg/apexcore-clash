package gg.theapex.core.gui;

import gg.theapex.core.ApexCore;
import gg.theapex.core.managers.KothManager;
import gg.theapex.core.utils.KothRegionUtil;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.util.ArrayList;
import java.util.List;

/**
 * In-game admin panel for KoTH / Conquest: WG capture zones, Conquest caps, Conquest spawns.
 */
public class KothSetupGUI implements Listener {

    public static final String TITLE = ChatColor.translateAlternateColorCodes('&', "&8&lKoTH &8» &cSetup");

    private static final int SIZE = 36;
    private static final int SLOT_KOTH_REGION = 10;
    private static final int SLOT_DINOSAUR_REGION = 11;
    private static final int SLOT_END_REGION = 12;
    private static final int SLOT_CONQUEST_REGION = 14;
    private static final int SLOT_ADD_CONQUEST_CAP = 15;
    private static final int SLOT_ADD_SPAWN = 16;
    private static final int SLOT_ADD_DINOSAUR_SPAWN = 17;
    private static final int SLOT_LIST_REGIONS = 4;
    private static final int SLOT_LIST_CAPS = 20;
    private static final int SLOT_LIST_SPAWNS = 22;
    private static final int SLOT_REWARDS = 29;
    private static final int SLOT_SCHEDULE = 31;

    private final ApexCore plugin;

    public KothSetupGUI(ApexCore plugin) {
        this.plugin = plugin;
    }

    public void open(Player p) {
        Inventory inv = Bukkit.createInventory(null, SIZE, TITLE);
        fillBorder(inv);
        inv.setItem(SLOT_KOTH_REGION, icon(Material.BEACON, "&e&lSet Snow KoTH zone",
                "&7Uses the &fWorldGuard &7region at your feet",
                "&7(highest priority, not &f__global__&7).",
                "",
                "&aClick &7— stand inside the Snow hill poly."));
        inv.setItem(SLOT_DINOSAUR_REGION, icon(Material.MONSTER_EGG, "&2&lSet Dinosaur KoTH zone",
                "&7WG region at your feet",
                "&7saved as &fkoth.dinosaur-region&7.",
                "",
                "&2Click &7— stand inside the Dinosaur hill poly."));
        inv.setItem(SLOT_END_REGION, icon(Material.ENDER_STONE, "&b&lSet End KoTH zone",
                "&7Same as Snow: WG region at your feet",
                "&7saved as &fkoth.end-region&7.",
                "",
                "&bClick &7— stand inside the End hill poly."));
        inv.setItem(SLOT_CONQUEST_REGION, icon(Material.NETHER_STAR, "&5&lSet Conquest main zone",
                "&7Big / center capture zone at your feet",
                "&7saved as &fkoth.conquest-region&7.",
                "",
                "&dClick &7— stand in the main Conquest zone."));
        inv.setItem(SLOT_ADD_CONQUEST_CAP, icon(Material.QUARTZ_BLOCK, "&d&lAdd Conquest cap",
                "&7Adds a &fsmall cap zone &7at your feet",
                "&7to &fkoth.conquest-caps&7 (scores +1 like main).",
                "",
                "&dClick &7— stand in a small cap zone."));
        inv.setItem(SLOT_ADD_SPAWN, icon(Material.EMERALD, "&a&lAdd Conquest spawn",
                "&7Conquest &fmenu teleport &7only",
                "&7(&8not used by Snow/End KoTH&7).",
                "",
                "&aClick"));
        inv.setItem(SLOT_ADD_DINOSAUR_SPAWN, icon(Material.SLIME_BALL, "&2&lAdd Dinosaur spawn",
                "&7Dinosaur KoTH &fmenu teleport &7only",
                "&7when that hill is live.",
                "",
                "&2Click"));
        inv.setItem(SLOT_LIST_REGIONS, icon(Material.MAP, "&f&lWG regions here",
                "&7Prints every non-global region",
                "&7over your feet block (&esorted by priority&7).",
                "",
                "&eClick"));
        inv.setItem(SLOT_LIST_CAPS, icon(Material.BOOK_AND_QUILL, "&5&lList Conquest caps",
                "&7Main zone + small caps for scoring.",
                "&7Remove small caps: &f/koth setcap remove <#>",
                "",
                "&eClick"));
        inv.setItem(SLOT_LIST_SPAWNS, icon(Material.BOOK, "&6&lList menu TP spawns",
                "&7Conquest + Dinosaur landing points.",
                "&f/koth setconquestspawn &7| &fsetdinosaurspawn",
                "",
                "&eClick"));
        inv.setItem(SLOT_SCHEDULE, icon(Material.WATCH, "&e&lEdit schedule",
                "&7Add, edit, or remove auto-start times",
                "&7for Snow, End, Dinosaur, and Conquest.",
                "",
                "&aClick"));
        inv.setItem(SLOT_REWARDS, icon(Material.GOLD_INGOT, "&6&lEdit rewards",
                "&7Configure #1 / #2 / #3 payouts",
                "&7for KoTH and Conquest.",
                "",
                "&aClick"));
        p.openInventory(inv);
        p.playSound(p.getLocation(), Sound.CHEST_OPEN, 0.5f, 1.1f);
    }

    private void fillBorder(Inventory inv) {
        ItemStack glass = new ItemStack(Material.STAINED_GLASS_PANE, 1, (short) 15);
        ItemMeta m = glass.getItemMeta();
        m.setDisplayName(" ");
        glass.setItemMeta(m);
        for (int i = 0; i < SIZE; i++) {
            if (i == SLOT_KOTH_REGION || i == SLOT_DINOSAUR_REGION || i == SLOT_END_REGION
                    || i == SLOT_CONQUEST_REGION || i == SLOT_ADD_CONQUEST_CAP || i == SLOT_ADD_SPAWN
                    || i == SLOT_ADD_DINOSAUR_SPAWN || i == SLOT_LIST_REGIONS
                    || i == SLOT_LIST_CAPS || i == SLOT_LIST_SPAWNS
                    || i == SLOT_SCHEDULE || i == SLOT_REWARDS) continue;
            if (i < 9 || i >= 27 || i % 9 == 0 || i % 9 == 8) inv.setItem(i, glass);
        }
    }

    private ItemStack icon(Material mat, String name, String... loreLines) {
        ItemStack it = new ItemStack(mat, 1);
        ItemMeta meta = it.getItemMeta();
        meta.setDisplayName(ChatColor.translateAlternateColorCodes('&', name));
        List<String> lore = new ArrayList<>();
        for (String line : loreLines) {
            lore.add(ChatColor.translateAlternateColorCodes('&', line));
        }
        meta.setLore(lore);
        it.setItemMeta(meta);
        return it;
    }

    @EventHandler
    public void onClick(InventoryClickEvent e) {
        if (!(e.getWhoClicked() instanceof Player)) return;
        if (!TITLE.equals(e.getView().getTitle())) return;
        e.setCancelled(true);
        if (e.getRawSlot() >= SIZE) return;

        Player p = (Player) e.getWhoClicked();
        if (!p.hasPermission("apex.koth.admin")) {
            p.closeInventory();
            return;
        }

        int slot = e.getRawSlot();
        KothManager km = plugin.getKothManager();

        if (slot == SLOT_KOTH_REGION) {
            p.closeInventory();
            if (km.setKothRegionFromFeet(p)) {
                p.playSound(p.getLocation(), Sound.LEVEL_UP, 0.4f, 1.4f);
            } else {
                p.playSound(p.getLocation(), Sound.NOTE_BASS, 1f, 0.5f);
            }
            return;
        }
        if (slot == SLOT_DINOSAUR_REGION) {
            p.closeInventory();
            if (km.setDinosaurRegionFromFeet(p)) {
                p.playSound(p.getLocation(), Sound.LEVEL_UP, 0.4f, 1.45f);
            } else {
                p.playSound(p.getLocation(), Sound.NOTE_BASS, 1f, 0.5f);
            }
            return;
        }
        if (slot == SLOT_END_REGION) {
            p.closeInventory();
            if (km.setEndRegionFromFeet(p)) {
                p.playSound(p.getLocation(), Sound.LEVEL_UP, 0.4f, 1.5f);
            } else {
                p.playSound(p.getLocation(), Sound.NOTE_BASS, 1f, 0.5f);
            }
            return;
        }
        if (slot == SLOT_CONQUEST_REGION) {
            p.closeInventory();
            if (km.setConquestRegionFromFeet(p)) {
                p.playSound(p.getLocation(), Sound.LEVEL_UP, 0.4f, 1.6f);
            } else {
                p.playSound(p.getLocation(), Sound.NOTE_BASS, 1f, 0.5f);
            }
            return;
        }
        if (slot == SLOT_ADD_CONQUEST_CAP) {
            p.closeInventory();
            if (km.addConquestCapFromFeet(p)) {
                p.playSound(p.getLocation(), Sound.ORB_PICKUP, 0.6f, 1.3f);
            } else {
                p.playSound(p.getLocation(), Sound.NOTE_BASS, 1f, 0.5f);
            }
            return;
        }
        if (slot == SLOT_ADD_SPAWN) {
            p.closeInventory();
            km.addConquestSpawnPoint(p.getLocation());
            p.sendMessage(ChatColor.GREEN + "✓ Added Conquest spawn #"
                    + km.getConquestSpawnPoints().size() + " at your location.");
            p.playSound(p.getLocation(), Sound.ORB_PICKUP, 0.6f, 1.2f);
            return;
        }
        if (slot == SLOT_ADD_DINOSAUR_SPAWN) {
            p.closeInventory();
            km.addDinosaurSpawnPoint(p.getLocation());
            p.sendMessage(ChatColor.GREEN + "✓ Added Dinosaur KoTH spawn #"
                    + km.getDinosaurSpawnPoints().size() + " at your location.");
            p.playSound(p.getLocation(), Sound.ORB_PICKUP, 0.6f, 1.2f);
            return;
        }
        if (slot == SLOT_LIST_REGIONS) {
            List<String> ids = KothRegionUtil.listRegionIdsAt(p.getLocation());
            p.sendMessage(ChatColor.GOLD + "WorldGuard at your feet:");
            if (ids.isEmpty()) {
                p.sendMessage(ChatColor.GRAY + "  (none except possibly __global__)");
            } else {
                for (int i = 0; i < ids.size(); i++) {
                    p.sendMessage(ChatColor.GRAY + "  " + ChatColor.WHITE + "#" + (i + 1) + " " + ids.get(i));
                }
            }
            p.playSound(p.getLocation(), Sound.CLICK, 0.5f, 1.2f);
            return;
        }
        if (slot == SLOT_LIST_CAPS) {
            p.sendMessage(ChatColor.LIGHT_PURPLE + "Conquest scoring zones ("
                    + km.getConquestCapRegions().size() + "):");
            p.sendMessage(ChatColor.GRAY + "  Main: " + ChatColor.WHITE + km.getConquestRegion());
            List<String> caps = km.getConquestCaps();
            for (int i = 0; i < caps.size(); i++) {
                p.sendMessage(ChatColor.GRAY + "  #" + (i + 1) + " " + ChatColor.WHITE + caps.get(i));
            }
            if (caps.isEmpty()) {
                p.sendMessage(ChatColor.DARK_GRAY + "  Add small caps via quartz block or /koth setcap add");
            }
            p.playSound(p.getLocation(), Sound.CLICK, 0.5f, 1.2f);
            return;
        }
        if (slot == SLOT_LIST_SPAWNS) {
            List<org.bukkit.Location> conquestPts = km.getConquestSpawnPoints();
            p.sendMessage(ChatColor.GOLD + "Conquest menu TP spawns (" + conquestPts.size() + "):");
            for (int i = 0; i < conquestPts.size(); i++) {
                org.bukkit.Location l = conquestPts.get(i);
                p.sendMessage(ChatColor.GRAY + "  #" + (i + 1) + " " + ChatColor.WHITE + l.getWorld().getName()
                        + " " + Math.round(l.getX()) + " " + Math.round(l.getY()) + " " + Math.round(l.getZ()));
            }
            if (conquestPts.isEmpty()) {
                p.sendMessage(ChatColor.DARK_GRAY + "  Use emerald in this menu or /koth setconquestspawn add");
            }
            List<org.bukkit.Location> dinoPts = km.getDinosaurSpawnPoints();
            p.sendMessage(ChatColor.DARK_GREEN + "Dinosaur KoTH menu TP spawns (" + dinoPts.size() + "):");
            for (int i = 0; i < dinoPts.size(); i++) {
                org.bukkit.Location l = dinoPts.get(i);
                p.sendMessage(ChatColor.GRAY + "  #" + (i + 1) + " " + ChatColor.WHITE + l.getWorld().getName()
                        + " " + Math.round(l.getX()) + " " + Math.round(l.getY()) + " " + Math.round(l.getZ()));
            }
            if (dinoPts.isEmpty()) {
                p.sendMessage(ChatColor.DARK_GRAY + "  Use slime ball in this menu or /koth setdinosaurspawn add");
            }
            p.playSound(p.getLocation(), Sound.CLICK, 0.5f, 1.2f);
            return;
        }
        if (slot == SLOT_SCHEDULE) {
            p.closeInventory();
            plugin.getKothScheduleGUI().openList(p, true);
            return;
        }
        if (slot == SLOT_REWARDS) {
            p.closeInventory();
            plugin.getKothRewardsGUI().openHub(p, true);
        }
    }
}

