package gg.theapex.core.gui;

import gg.theapex.core.ApexCore;
import gg.theapex.core.managers.TournamentManager;
import gg.theapex.core.tournament.TournamentMessages;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.event.inventory.InventoryAction;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.player.AsyncPlayerChatEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.InventoryHolder;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Singleton listener for {@link TournamentArenaGUI} clicks and chat confirmations.
 */
public class TournamentArenaGUIHandler implements Listener {

    private final ApexCore plugin;
    private final TournamentManager tm;

    private final Map<UUID, String> pendingDelete = new HashMap<>();
    private final Map<UUID, Long> pendingDeleteExpiry = new HashMap<>();
    private final Set<UUID> awaitingNewName = new HashSet<>();

    private static final long DELETE_CONFIRM_MS = 30_000L;

    public TournamentArenaGUIHandler(ApexCore plugin) {
        this.plugin = plugin;
        this.tm = plugin.getTournamentManager();
    }

    public void open(Player player) {
        pendingDelete.remove(player.getUniqueId());
        pendingDeleteExpiry.remove(player.getUniqueId());
        awaitingNewName.remove(player.getUniqueId());
        new TournamentArenaGUI(plugin).open(player);
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onClick(InventoryClickEvent e) {
        if (!(e.getWhoClicked() instanceof Player)) return;
        InventoryHolder holder = e.getView().getTopInventory().getHolder();
        if (!(holder instanceof TournamentArenaGUI)) return;

        e.setCancelled(true);
        Player p = (Player) e.getWhoClicked();
        TournamentArenaGUI gui = (TournamentArenaGUI) holder;

        int slot = e.getRawSlot();
        int topSize = e.getView().getTopInventory().getSize();
        if (slot < 0 || slot >= topSize) return;

        if (slot == 45) {
            if (gui.prevPage()) gui.render(p);
            return;
        }
        if (slot == 53) {
            if (gui.nextPage()) gui.render(p);
            return;
        }
        if (slot == 49) {
            p.closeInventory();
            awaitingNewName.add(p.getUniqueId());
            TournamentMessages.send(p, "&7Type the new arena name in chat (&ccancel&7 to abort):");
            return;
        }
        if (slot == 51) {
            tm.loadArenas();
            TournamentMessages.send(p, "&aArenas reloaded from config.");
            gui.render(p);
            p.playSound(p.getLocation(), Sound.NOTE_PLING, 1f, 1.5f);
            return;
        }

        String arenaName = gui.getArenaAtSlot(slot);
        if (arenaName == null) return;

        ClickType click = e.getClick();
        InventoryAction action = e.getAction();
        boolean shift = e.isShiftClick()
                || click == ClickType.SHIFT_LEFT
                || click == ClickType.SHIFT_RIGHT
                || action == InventoryAction.MOVE_TO_OTHER_INVENTORY;

        if (shift) {
            handleShiftClick(p, gui, arenaName);
            return;
        }

        if (isDeleteConfirmPending(p.getUniqueId(), arenaName)) {
            clearDeletePending(p.getUniqueId());
            executeDelete(p, gui, arenaName);
            return;
        }

        if (click == ClickType.LEFT || click == ClickType.NUMBER_KEY) {
            String locStr = serializeLoc(p.getLocation());
            String key = arenaName.toLowerCase();
            plugin.getConfig().set("tournament.arenas." + key + ".pos1", locStr);
            plugin.saveConfig();
            tm.loadArenas();
            TournamentMessages.send(p, "&aPos1 set for &f" + key);
            gui.render(p);
            p.playSound(p.getLocation(), Sound.NOTE_PLING, 1f, 1.5f);
            return;
        }

        if (click == ClickType.RIGHT) {
            String locStr = serializeLoc(p.getLocation());
            String key = arenaName.toLowerCase();
            plugin.getConfig().set("tournament.arenas." + key + ".pos2", locStr);
            plugin.saveConfig();
            tm.loadArenas();
            TournamentMessages.send(p, "&aPos2 set for &f" + key);
            gui.render(p);
            p.playSound(p.getLocation(), Sound.NOTE_PLING, 1f, 1.5f);
            return;
        }

        if (click == ClickType.MIDDLE || click == ClickType.DROP) {
            Location[] locs = tm.getArenaLocations(arenaName);
            if (locs != null && locs[0] != null) {
                p.closeInventory();
                p.teleport(locs[0]);
                TournamentMessages.send(p, "&7Teleported to &f" + arenaName + " &7pos1.");
            } else {
                TournamentMessages.send(p, "&cPos1 is not set for that arena.");
            }
        }
    }

    private void handleShiftClick(Player p, TournamentArenaGUI gui, String arenaName) {
        if (tm.isArenaBusy(arenaName)) {
            TournamentMessages.send(p, "&cThat arena is in use — cannot delete.");
            return;
        }

        UUID uid = p.getUniqueId();
        if (isDeleteConfirmPending(uid, arenaName)) {
            clearDeletePending(uid);
            executeDelete(p, gui, arenaName);
            return;
        }

        pendingDelete.put(uid, arenaName);
        pendingDeleteExpiry.put(uid, System.currentTimeMillis() + DELETE_CONFIRM_MS);
        TournamentMessages.send(p, "&cDelete &f" + arenaName + "&c?");
        TournamentMessages.send(p, "&7Confirm: shift-click again, type &fyes &7in chat, or &f/t yes&7.");
        p.playSound(p.getLocation(), Sound.VILLAGER_NO, 1f, 0.8f);
    }

    /** Confirms a pending GUI delete (also used by {@code /t yes}). */
    public boolean confirmPendingDelete(Player p) {
        UUID uid = p.getUniqueId();
        String arenaName = pendingDelete.get(uid);
        if (arenaName == null) {
            TournamentMessages.send(p, "&cNo arena delete pending. Shift-click an arena in &f/t arenas&c.");
            return false;
        }
        if (!isDeleteConfirmPending(uid, arenaName)) {
            TournamentMessages.send(p, "&cDelete confirmation expired. Shift-click the arena again.");
            return false;
        }
        clearDeletePending(uid);
        tm.deleteArena(arenaName, p);
        scheduleReopen(p);
        return true;
    }

    public void cancelPendingDelete(Player p) {
        UUID uid = p.getUniqueId();
        if (!pendingDelete.containsKey(uid) && !awaitingNewName.contains(uid)) {
            TournamentMessages.send(p, "&7Nothing to cancel.");
            return;
        }
        clearDeletePending(uid);
        awaitingNewName.remove(uid);
        TournamentMessages.send(p, "&7Arena action cancelled.");
        scheduleReopen(p);
    }

    public boolean hasPendingAction(UUID uid) {
        return pendingDelete.containsKey(uid) || awaitingNewName.contains(uid);
    }

    private void executeDelete(Player p, TournamentArenaGUI gui, String arenaName) {
        tm.deleteArena(arenaName, p);
        gui.render(p);
        p.playSound(p.getLocation(), Sound.NOTE_PLING, 1f, 0.5f);
    }

    private boolean isDeleteConfirmPending(UUID uid, String arenaName) {
        if (!pendingDelete.containsKey(uid)) return false;
        Long expiry = pendingDeleteExpiry.get(uid);
        if (expiry != null && System.currentTimeMillis() > expiry) {
            clearDeletePending(uid);
            return false;
        }
        return arenaName.equalsIgnoreCase(pendingDelete.get(uid));
    }

    private void clearDeletePending(UUID uid) {
        pendingDelete.remove(uid);
        pendingDeleteExpiry.remove(uid);
    }

    /**
     * LOWEST so we run before clan chat / global chat rewrite cancel the event.
     */
    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void onChat(AsyncPlayerChatEvent e) {
        Player p = e.getPlayer();
        UUID uid = p.getUniqueId();
        String raw = e.getMessage();
        if (raw == null) return;

        if (awaitingNewName.contains(uid)) {
            e.setCancelled(true);
            awaitingNewName.remove(uid);
            String input = raw.trim().toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9_-]", "");
            if (input.equals("cancel") || input.isEmpty()) {
                TournamentMessages.send(p, "&7Cancelled.");
                scheduleReopen(p);
                return;
            }
            if (tm.resolveArenaConfigKey(input) != null) {
                TournamentMessages.send(p, "&cArena '" + input + "' already exists.");
                scheduleReopen(p);
                return;
            }
            Bukkit.getScheduler().runTask(plugin, () -> {
                plugin.getConfig().set("tournament.arenas." + input + ".pos1", null);
                plugin.getConfig().set("tournament.arenas." + input + ".pos2", null);
                plugin.saveConfig();
                tm.loadArenas();
                TournamentMessages.send(p, "&aCreated arena &f" + input + "&a — set Pos1/Pos2 in the GUI.");
                scheduleReopen(p);
            });
            return;
        }

        if (!pendingDelete.containsKey(uid)) return;

        if (isCancelMessage(raw)) {
            e.setCancelled(true);
            Bukkit.getScheduler().runTask(plugin, () -> cancelPendingDelete(p));
            return;
        }

        if (!isDeleteConfirmMessage(raw)) {
            if (isLikelyConfirmAttempt(raw)) {
                e.setCancelled(true);
                TournamentMessages.send(p, "&cType &fyes &7to confirm, &f/t yes&7, shift-click again, or &fcancel&7.");
            }
            return;
        }

        e.setCancelled(true);
        Bukkit.getScheduler().runTask(plugin, () -> confirmPendingDelete(p));
    }

    private static boolean isDeleteConfirmMessage(String raw) {
        String m = raw.trim().toLowerCase(Locale.ROOT);
        if (m.startsWith("/")) return false;
        m = m.replaceAll("[^a-z]", "");
        return m.equals("yes") || m.equals("y") || m.equals("confirm") || m.equals("ok");
    }

    private static boolean isCancelMessage(String raw) {
        String m = raw.trim().toLowerCase(Locale.ROOT).replaceAll("[^a-z]", "");
        return m.equals("cancel") || m.equals("no") || m.equals("abort");
    }

    private static boolean isLikelyConfirmAttempt(String raw) {
        String m = raw.trim().toLowerCase(Locale.ROOT).replaceAll("[^a-z]", "");
        return m.startsWith("ye") || m.equals("confirm") || m.equals("yep");
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        UUID uid = e.getPlayer().getUniqueId();
        pendingDelete.remove(uid);
        pendingDeleteExpiry.remove(uid);
        awaitingNewName.remove(uid);
    }

    private void scheduleReopen(Player p) {
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            if (p.isOnline()) open(p);
        }, 2L);
    }

    private static String serializeLoc(Location loc) {
        return loc.getWorld().getName() + ":" + loc.getX() + ":" + loc.getY() + ":" + loc.getZ()
                + ":" + loc.getYaw() + ":" + loc.getPitch();
    }
}
