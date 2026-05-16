package gg.theapex.core.gui;

import gg.theapex.core.ApexCore;
import gg.theapex.core.managers.TournamentManager;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.HandlerList;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.event.player.AsyncPlayerChatEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.util.*;

/**
 * Admin Arena CRUD GUI for Tournament management.
 *
 * Layout (54 slots):
 *  Row 0: border (glass)
 *  Rows 1-4: arena items (up to 28 per page)
 *  Row 5: toolbar — [◄ Prev] [Info] [+ New Arena] [Reload] [► Next] [Close]
 *
 * Per-arena item interactions:
 *  Left-click  = Set Pos1 at your current standing location
 *  Right-click = Set Pos2 at your current standing location
 *  Shift+Left  = Delete arena  (requires confirmation — type YES in chat)
 *  Middle/Drop = Teleport to arena Pos1
 */
public class TournamentArenaGUI implements InventoryHolder, Listener {

    public static final String TITLE = ChatColor.DARK_RED + "" + ChatColor.BOLD + "Admin" + ChatColor.DARK_GRAY + " ✦ " + ChatColor.GOLD + "Tournament Arenas";

    private static final int[] ARENA_SLOTS = {
            10, 11, 12, 13, 14, 15, 16,
            19, 20, 21, 22, 23, 24, 25,
            28, 29, 30, 31, 32, 33, 34,
            37, 38, 39, 40, 41, 42, 43
    };

    private final ApexCore plugin;
    private final TournamentManager tm;
    private Inventory inventory;
    private int page = 0;

    // Slot → arena name for this render
    private final Map<Integer, String> slotToArena = new HashMap<>();
    // Players awaiting confirmation to delete an arena (UUID → arenaName)
    private final Map<UUID, String> pendingDelete = new HashMap<>();
    // Players awaiting a new arena name to be typed (UUID waiting)
    private final Set<UUID> awaitingNewName = new HashSet<>();
    /** Prevents duplicate PluginManager registrations when open() is called repeatedly (e.g. scheduleReopen). */
    private boolean eventsRegistered = false;

    public TournamentArenaGUI(ApexCore plugin) {
        this.plugin = plugin;
        this.tm = plugin.getTournamentManager();
    }

    // ── Open / Render ─────────────────────────────────────────────────────────

    public void open(Player player) {
        this.page = 0;
        render(player);
        if (!eventsRegistered) {
            Bukkit.getPluginManager().registerEvents(this, plugin);
            eventsRegistered = true;
        }
    }

    private void render(Player player) {
        slotToArena.clear();
        this.inventory = Bukkit.createInventory(this, 54, TITLE);

        // Border
        fillBorder();

        // Toolbar
        buildToolbar(player);

        // Arena items
        List<Map.Entry<String, Location[]>> arenas = new ArrayList<>(tm.getArenaCache().entrySet());
        arenas.sort(Comparator.comparing(Map.Entry::getKey));

        int perPage = ARENA_SLOTS.length;
        int startIdx = page * perPage;

        for (int i = 0; i < perPage; i++) {
            int dataIdx = startIdx + i;
            if (dataIdx >= arenas.size()) break;
            Map.Entry<String, Location[]> entry = arenas.get(dataIdx);
            inventory.setItem(ARENA_SLOTS[i], buildArenaItem(entry.getKey(), entry.getValue()));
            slotToArena.put(ARENA_SLOTS[i], entry.getKey());
        }

        // Empty slot filler inside content area
        ItemStack filler = glassPane(8); // light gray
        for (int slot : ARENA_SLOTS) {
            if (inventory.getItem(slot) == null) inventory.setItem(slot, filler);
        }

        if (player.getOpenInventory() != null
                && player.getOpenInventory().getTopInventory().getHolder() == this) {
            player.getOpenInventory().getTopInventory().setContents(inventory.getContents());
        } else {
            player.openInventory(inventory);
            player.playSound(player.getLocation(), Sound.CHEST_OPEN, 1f, 1f);
        }
    }

    private void buildToolbar(Player player) {
        List<Map.Entry<String, Location[]>> arenas = new ArrayList<>(tm.getArenaCache().entrySet());
        int totalPages = Math.max(1, (int) Math.ceil(arenas.size() / (double) ARENA_SLOTS.length));

        // Slot 45 — Prev
        ItemStack prev = page > 0
                ? makeItem(Material.ARROW, ChatColor.YELLOW + "◄ Previous Page", ChatColor.GRAY + "Page " + page + "/" + totalPages)
                : glassPane(7);
        inventory.setItem(45, prev);

        // Slot 46 — blank
        inventory.setItem(46, glassPane(7));

        // Slot 47 — Info
        inventory.setItem(47, makeItem(Material.BOOK,
                ChatColor.GOLD + "" + ChatColor.BOLD + "Arena Manager",
                ChatColor.GRAY + "Total arenas: " + ChatColor.WHITE + arenas.size(),
                ChatColor.GRAY + "Page: " + ChatColor.WHITE + (page + 1) + "/" + totalPages,
                "",
                ChatColor.YELLOW + "Left-click arena " + ChatColor.GRAY + "→ Set Pos1 here",
                ChatColor.YELLOW + "Right-click arena " + ChatColor.GRAY + "→ Set Pos2 here",
                ChatColor.RED + "Shift+Left-click " + ChatColor.GRAY + "→ Delete arena",
                ChatColor.AQUA + "Middle/Drop " + ChatColor.GRAY + "→ Teleport to Pos1"));

        // Slot 48 — blank
        inventory.setItem(48, glassPane(7));

        // Slot 49 — New Arena
        inventory.setItem(49, makeItem(Material.EMERALD,
                ChatColor.GREEN + "" + ChatColor.BOLD + "+ Create New Arena",
                ChatColor.GRAY + "Click to name a new arena.",
                ChatColor.GRAY + "Then set Pos1 and Pos2 via click."));

        // Slot 50 — blank
        inventory.setItem(50, glassPane(7));

        // Slot 51 — Reload
        inventory.setItem(51, makeItem(Material.NETHER_STAR,
                ChatColor.AQUA + "↺ Reload Arenas",
                ChatColor.GRAY + "Re-reads arenas from config."));

        // Slot 52 — blank
        inventory.setItem(52, glassPane(7));

        // Slot 53 — Next
        ItemStack next = (page + 1) < totalPages
                ? makeItem(Material.ARROW, ChatColor.YELLOW + "Next Page ►", ChatColor.GRAY + "Page " + (page + 2) + "/" + totalPages)
                : glassPane(7);
        inventory.setItem(53, next);
    }

    private ItemStack buildArenaItem(String name, Location[] locs) {
        boolean hasPos1 = locs != null && locs[0] != null;
        boolean hasPos2 = locs != null && locs[1] != null;
        boolean ready = hasPos1 && hasPos2;

        // Color code: green = ready, yellow = partial, red = missing
        Material mat;
        short data;
        String statusColor;
        if (ready) { mat = Material.STAINED_CLAY; data = 5; statusColor = ChatColor.GREEN + "✔ Ready"; }
        else if (hasPos1 || hasPos2) { mat = Material.STAINED_CLAY; data = 4; statusColor = ChatColor.YELLOW + "⚠ Incomplete"; }
        else { mat = Material.STAINED_CLAY; data = 14; statusColor = ChatColor.RED + "✖ No Spawns"; }

        // Check if arena is busy
        boolean busy = tm.isArenaBusy(name);
        if (busy) { mat = Material.STAINED_CLAY; data = 1; statusColor = ChatColor.BLUE + "▶ In Use"; }

        List<String> lore = new ArrayList<>();
        lore.add(ChatColor.DARK_GRAY + "Arena: " + ChatColor.WHITE + name);
        lore.add(ChatColor.GRAY + "Status: " + statusColor);
        lore.add("");
        lore.add((hasPos1 ? ChatColor.GREEN + "✔" : ChatColor.RED + "✖") + ChatColor.GRAY + " Pos1: "
                + (hasPos1 ? formatLoc(locs[0]) : ChatColor.RED + "not set"));
        lore.add((hasPos2 ? ChatColor.GREEN + "✔" : ChatColor.RED + "✖") + ChatColor.GRAY + " Pos2: "
                + (hasPos2 ? formatLoc(locs[1]) : ChatColor.RED + "not set"));
        lore.add("");
        lore.add(ChatColor.YELLOW + "Left-click " + ChatColor.GRAY + "→ Set Pos1 from your location");
        lore.add(ChatColor.YELLOW + "Right-click " + ChatColor.GRAY + "→ Set Pos2 from your location");
        lore.add(ChatColor.RED + "Shift+Left " + ChatColor.GRAY + "→ Delete");
        if (hasPos1) lore.add(ChatColor.AQUA + "Drop (Q) " + ChatColor.GRAY + "→ Teleport to Pos1");

        ItemStack item = new ItemStack(mat, 1, data);
        ItemMeta meta = item.getItemMeta();
        meta.setDisplayName((busy ? ChatColor.AQUA : ready ? ChatColor.GREEN : ChatColor.YELLOW)
                + "" + ChatColor.BOLD + name.toUpperCase());
        meta.setLore(lore);
        item.setItemMeta(meta);
        return item;
    }

    // ── Click handler ─────────────────────────────────────────────────────────

    @EventHandler
    public void onClick(InventoryClickEvent e) {
        if (!(e.getWhoClicked() instanceof Player)) return;
        if (e.getInventory().getHolder() != this) return;
        e.setCancelled(true);

        Player p = (Player) e.getWhoClicked();
        int slot = e.getRawSlot();
        if (slot < 0 || slot >= 54) return;

        // ── Toolbar actions ───────────────────────────────────────────────────
        if (slot == 45) { // Prev
            if (page > 0) { page--; render(p); } return;
        }
        if (slot == 53) { // Next
            List<String> arenas = new ArrayList<>(tm.getArenaCache().keySet());
            if ((page + 1) * ARENA_SLOTS.length < arenas.size()) { page++; render(p); } return;
        }
        if (slot == 49) { // New Arena
            p.closeInventory();
            awaitingNewName.add(p.getUniqueId());
            p.sendMessage(ChatColor.GOLD + "✦ " + ChatColor.GRAY + "Type the new arena name in chat (or §ccancel§7):");
            return;
        }
        if (slot == 51) { // Reload
            tm.loadArenas();
            p.sendMessage(ChatColor.GREEN + "✔ Arenas reloaded from config.");
            render(p);
            p.playSound(p.getLocation(), Sound.NOTE_PLING, 1f, 1.5f);
            return;
        }

        // ── Arena item actions ────────────────────────────────────────────────
        String arenaName = slotToArena.get(slot);
        if (arenaName == null) return;

        switch (e.getClick()) {
            case LEFT: {
                // Set Pos1 from player's current standing location
                String locStr = serializeLoc(p.getLocation());
                plugin.getConfig().set("tournament.arenas." + arenaName + ".pos1", locStr);
                plugin.saveConfig();
                tm.loadArenas();
                p.sendMessage(ChatColor.GREEN + "✔ Pos1 set for arena " + ChatColor.YELLOW + arenaName
                        + ChatColor.GRAY + " at " + formatLoc(p.getLocation()));
                p.playSound(p.getLocation(), Sound.NOTE_PLING, 1f, 1.5f);
                render(p);
                break;
            }
            case RIGHT: {
                // Set Pos2
                String locStr = serializeLoc(p.getLocation());
                plugin.getConfig().set("tournament.arenas." + arenaName + ".pos2", locStr);
                plugin.saveConfig();
                tm.loadArenas();
                p.sendMessage(ChatColor.GREEN + "✔ Pos2 set for arena " + ChatColor.YELLOW + arenaName
                        + ChatColor.GRAY + " at " + formatLoc(p.getLocation()));
                p.playSound(p.getLocation(), Sound.NOTE_PLING, 1f, 1.5f);
                render(p);
                break;
            }
            case SHIFT_LEFT: {
                // Delete — ask for confirmation
                p.closeInventory();
                pendingDelete.put(p.getUniqueId(), arenaName);
                p.sendMessage(ChatColor.RED + "" + ChatColor.BOLD + "⚠ DELETE ARENA: " + ChatColor.RED + arenaName);
                p.sendMessage(ChatColor.GRAY + "Type " + ChatColor.WHITE + "YES " + ChatColor.GRAY + "to confirm, or anything else to cancel.");
                break;
            }
            case MIDDLE:
            case DROP: {
                // Teleport to pos1
                Location[] locs = tm.getArenaLocations(arenaName);
                if (locs != null && locs[0] != null) {
                    p.closeInventory();
                    p.teleport(locs[0]);
                    p.sendMessage(ChatColor.AQUA + "→ Teleported to Pos1 of arena " + ChatColor.WHITE + arenaName);
                } else {
                    p.sendMessage(ChatColor.RED + "✖ Pos1 not set for this arena.");
                }
                break;
            }
            default:
                break;
        }
    }

    @EventHandler
    public void onClose(InventoryCloseEvent e) {
        if (e.getInventory().getHolder() == this) {
            // Don't unregister here — we need the chat listener for new-name and confirm-delete
            // Unregister after pending interactions resolve, or after 30s
        }
    }

    /** Chat listener — handles new arena name input + delete confirmation. */
    @EventHandler
    public void onChat(AsyncPlayerChatEvent e) {
        Player p = e.getPlayer();
        UUID uid = p.getUniqueId();

        if (awaitingNewName.contains(uid)) {
            e.setCancelled(true);
            awaitingNewName.remove(uid);
            String input = e.getMessage().trim().toLowerCase().replaceAll("[^a-z0-9_-]", "");
            if (input.equalsIgnoreCase("cancel") || input.isEmpty()) {
                p.sendMessage(ChatColor.GRAY + "Cancelled. No arena created.");
                scheduleReopen(p);
                return;
            }
            if (plugin.getConfig().contains("tournament.arenas." + input)) {
                p.sendMessage(ChatColor.RED + "✖ Arena '" + input + "' already exists.");
                scheduleReopen(p);
                return;
            }
            plugin.getConfig().set("tournament.arenas." + input + ".pos1", null);
            plugin.getConfig().set("tournament.arenas." + input + ".pos2", null);
            plugin.saveConfig();
            Bukkit.getScheduler().runTask(plugin, () -> {
                tm.loadArenas();
                p.sendMessage(ChatColor.GREEN + "✔ Arena '" + input + "' created. Click it to set Pos1/Pos2.");
                scheduleReopen(p);
            });
        } else if (pendingDelete.containsKey(uid)) {
            e.setCancelled(true);
            String arenaName = pendingDelete.remove(uid);
            if (e.getMessage().trim().equalsIgnoreCase("YES")) {
                Bukkit.getScheduler().runTask(plugin, () -> {
                    tm.deleteArena(arenaName, p);
                    scheduleReopen(p);
                });
            } else {
                p.sendMessage(ChatColor.GRAY + "Delete cancelled.");
                scheduleReopen(p);
            }
        }
    }

    private void scheduleReopen(Player p) {
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            if (p.isOnline()) {
                open(p);
            } else {
                HandlerList.unregisterAll(this);
                eventsRegistered = false;
            }
        }, 2L);
    }

    @Override
    public Inventory getInventory() { return inventory; }

    // ── Helpers ───────────────────────────────────────────────────────────────

    private ItemStack makeItem(Material mat, String name, String... loreLines) {
        ItemStack item = new ItemStack(mat);
        ItemMeta meta = item.getItemMeta();
        meta.setDisplayName(name);
        List<String> lore = new ArrayList<>();
        for (String line : loreLines) lore.add(line.startsWith("§") || line.startsWith(ChatColor.COLOR_CHAR + "") ? line : ChatColor.GRAY + line);
        meta.setLore(lore);
        item.setItemMeta(meta);
        return item;
    }

    private void fillBorder() {
        ItemStack border = glassPane(7);
        for (int i = 0; i < 9; i++) inventory.setItem(i, border);
        for (int i = 45; i < 54; i++) inventory.setItem(i, border); // toolbar row — will be overwritten
        for (int i = 9; i < 45; i += 9) { inventory.setItem(i, border); inventory.setItem(i + 8, border); }
    }

    private ItemStack glassPane(int colorData) {
        ItemStack glass = new ItemStack(Material.STAINED_GLASS_PANE, 1, (short) colorData);
        ItemMeta meta = glass.getItemMeta();
        meta.setDisplayName(" ");
        glass.setItemMeta(meta);
        return glass;
    }

    private String serializeLoc(Location loc) {
        return loc.getWorld().getName() + ":" + loc.getX() + ":" + loc.getY() + ":" + loc.getZ()
                + ":" + loc.getYaw() + ":" + loc.getPitch();
    }

    private String formatLoc(Location loc) {
        return String.format("%.0f, %.0f, %.0f", loc.getX(), loc.getY(), loc.getZ());
    }
}
