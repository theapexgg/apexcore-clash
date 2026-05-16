package gg.theapex.core.listeners;

import gg.theapex.core.ApexCore;
import gg.theapex.core.data.Clan;
import gg.theapex.core.data.PlayerData;
import gg.theapex.core.hooks.NametagHook;
import gg.theapex.core.utils.ChatUtil;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.AsyncPlayerPreLoginEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;

import java.util.UUID;

public class JoinListener implements Listener {

    private final ApexCore plugin;

    public JoinListener(ApexCore plugin) {
        this.plugin = plugin;
    }

    // ==========================================
    // PRE-LOGIN — runs on async thread.
    // MongoDB read happens here, not on main thread.
    // Kit cooldowns (weekly/monthly) are loaded
    // before the player ever spawns in.
    // ==========================================
    @EventHandler(priority = EventPriority.MONITOR)
    public void onPreLogin(AsyncPlayerPreLoginEvent e) {
        if (e.getLoginResult() == AsyncPlayerPreLoginEvent.Result.ALLOWED) {
            plugin.getPlayerDataManager().loadProfile(e.getUniqueId(), e.getName());
        }
    }

    // ==========================================
    // JOIN — main thread, data already loaded.
    // ==========================================
    @EventHandler
    public void onJoin(PlayerJoinEvent e) {
        Player p = e.getPlayer();
        UUID uuid = p.getUniqueId();

        // Fallback: covers offline-mode servers or rare pre-login miss
        if (plugin.getPlayerDataManager().getData(uuid) == null) {
            plugin.getPlayerDataManager().loadPlayer(p);
        }

        plugin.getPlayerDataManager().applyPrestigeAttributes(p);

        // Crash-recovery: if this player's staff-mode inventory backup is
        // still on disk, it means the server died mid-session and their
        // real gear never got restored. Restore from the persisted backup
        // before any other listener can touch their inventory.
        if (plugin.getStaffManager() != null) {
            try { plugin.getStaffManager().restoreCrashBackup(p); } catch (Exception ignored) {}
        }

        // First-login kit — one-time onboarding package.
        // Gate on BOTH the persisted `hasPlayed` flag AND the Mongo document
        // existence ("returning player" cache populated during loadProfile)
        // so a player never receives the starter kit twice, even if one signal
        // hasn't persisted yet.
        PlayerData data = plugin.getPlayerDataManager().getData(uuid);
        boolean isReturning = plugin.getPlayerDataManager().hasPlayedBefore(uuid);
        if (data != null && !data.hasPlayed() && !isReturning) {
            data.setHasPlayed(true);
            // Persist the flag immediately so a crash before quit can't
            // retrigger the starter kit on the next login.
            plugin.getPlayerDataManager().saveData(uuid);
            // Defer one tick so the player is fully spawned before we touch inventory
            org.bukkit.scheduler.BukkitRunnable firstJoinTask = new org.bukkit.scheduler.BukkitRunnable() {
                @Override public void run() {
                    if (p.isOnline()) plugin.getKitManager().giveFirstLoginKit(p);
                }
            };
            firstJoinTask.runTaskLater(plugin, 2L);
        }

        // Flush any KoTH/event keys that were queued while this player was offline
        if (plugin.getEventManager() != null) {
            plugin.getEventManager().givePendingEventKeys(p);
        }

        // Inject NPC visibility packets for this player
        plugin.getNPCManager().inject(p);

        // Refresh clan nametag suffix — deferred so TAB has registered the TabPlayer
        org.bukkit.scheduler.BukkitRunnable nametagTask = new org.bukkit.scheduler.BukkitRunnable() {
            @Override public void run() {
                if (!p.isOnline()) return;
                Clan clan = plugin.getClanManager() != null
                        ? plugin.getClanManager().getClanByPlayer(p) : null;
                NametagHook.update(p, clan);
            }
        };
        nametagTask.runTaskLater(plugin, 5L);

        p.sendMessage(ChatUtil.color("&8"));
        p.sendMessage(ChatUtil.color("&8&l             &6&lThe APEX"));  // ~17 spaces total prefix
        p.sendMessage(ChatUtil.color("&8"));
        p.sendMessage(ChatUtil.color("&8&l┃    &7Welcome back, &f" + p.getName() + "&7!"));  // Adjusted prefix
        p.sendMessage(ChatUtil.color("&8&l┃    &8» &7Discord: &fdiscord.gg/theapex"));
        p.sendMessage(ChatUtil.color("&8&l┃    &8» &7Store: &fstore.theapex.gg"));
        p.sendMessage(ChatUtil.color(""));
        p.sendMessage(ChatUtil.color("&8"));


    }

    // ==========================================
    // QUIT — async save + memory unload.
    // ==========================================
    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        UUID uuid = e.getPlayer().getUniqueId();
        plugin.getPlayerDataManager().unloadData(uuid);
        plugin.getMessageManager().unload(uuid);
        plugin.getBackManager().unload(uuid);
    }
}
