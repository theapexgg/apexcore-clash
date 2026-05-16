package gg.theapex.core.managers;

import gg.theapex.core.ApexCore;
import gg.theapex.core.duels.DuelArena;
import gg.theapex.core.duels.DuelBase;
import gg.theapex.core.duels.DuelKit;
import gg.theapex.core.duels.DuelState;
import gg.theapex.core.utils.MapUtils;
import gg.theapex.core.utils.Pair;

import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.Location;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.block.Action;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.entity.ProjectileLaunchEvent;
import org.bukkit.entity.EnderPearl;
import org.bukkit.event.player.*;
import org.bukkit.Material;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.PluginManager;
import org.bukkit.scheduler.BukkitRunnable;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

public class DuelManager implements Listener {
    private final ApexCore plugin;

    private final List<DuelArena> activeArenas    = new ArrayList<>();
    private final List<DuelArena.Available> availableArenas = new ArrayList<>();
    private final Map<Player, Player>   duelRequests      = new ConcurrentHashMap<>();
    private final Map<Player, DuelKit>  pendingKits       = new ConcurrentHashMap<>(); // kit chosen per invite
    private final Map<Player, Double>   pendingWagers     = new ConcurrentHashMap<>(); // optional money wager

    // Rematch tracking: last opponent + kit after a duel ends
    private final Map<Player, Player>   rematchOpponents  = new ConcurrentHashMap<>();
    private final Map<Player, DuelKit>  rematchKits       = new ConcurrentHashMap<>();
    private final Map<Player, Double>   rematchWagers     = new ConcurrentHashMap<>();
    private final Map<Player, Player>   rematchRequests   = new ConcurrentHashMap<>(); // sender → receiver

    private static final List<String> ALLOWED_COMMANDS = Arrays.asList(
            "/msg", "/tell", "/r", "/reply", "/w", "/report"
    );

    public DuelManager(ApexCore plugin) {
        this.plugin = plugin;
        loadArenas();
        plugin.getServer().getPluginManager().registerEvents(this, plugin);
    }

    // ── Arena loading ─────────────────────────────────────────────────────────

    public void loadArenas() {
        availableArenas.clear();
        if (plugin.getConfig().getConfigurationSection("duels.arenas") == null) {
            plugin.getLogger().warning("[DuelManager] No duel arenas found in config!");
            return;
        }
        for (String key : plugin.getConfig().getConfigurationSection("duels.arenas").getKeys(false)) {
            String path = "duels.arenas." + key;
            Location pos1 = parseConfigLoc(path + ".pos1");
            Location pos2 = parseConfigLoc(path + ".pos2");
            if (pos1 != null && pos2 != null) {
                availableArenas.add(new DuelArena.Available(new Pair<>(pos1, pos2), key));
            }
        }
        plugin.getLogger().info("[DuelManager] Loaded " + availableArenas.size() + " arenas.");
    }

    private Location parseConfigLoc(String path) {
        String s = plugin.getConfig().getString(path);
        if (s == null || s.equals("unset")) return null;
        try {
            String[] p = s.split(":");
            return new Location(Bukkit.getWorld(p[0]),
                    Double.parseDouble(p[1]), Double.parseDouble(p[2]), Double.parseDouble(p[3]),
                    Float.parseFloat(p[4]),  Float.parseFloat(p[5]));
        } catch (Exception e) { return null; }
    }

    // ── Request system ────────────────────────────────────────────────────────

    public void sendRequest(Player sender, Player receiver, DuelKit kit) {
        sendRequest(sender, receiver, kit, 0);
    }

    public void sendRequest(Player sender, Player receiver, DuelKit kit, double wager) {
        if (isDuelBlockedByCombat(sender, receiver)) return;

        duelRequests.put(sender, receiver);
        pendingKits.put(sender, kit);
        if (wager > 0) pendingWagers.put(sender, wager);

        String wagerSuffix = wager > 0 ? ChatColor.GOLD + " (wager: $" + String.format("%.0f", wager) + ")" : "";

        // Notify sender
        sender.sendMessage(ChatColor.YELLOW + "✔ Duel invite sent to " + receiver.getName() + wagerSuffix);
        sender.sendMessage(ChatColor.GRAY + "  Kit: " + kit.getDisplayName());

        // Notify receiver with clickable accept/deny buttons
        receiver.sendMessage("");
        receiver.sendMessage(ChatColor.GOLD + "" + ChatColor.BOLD + "DUEL INVITE " + ChatColor.GRAY + "from " + ChatColor.WHITE + sender.getName() + wagerSuffix);
        receiver.sendMessage(ChatColor.GRAY + "  Kit: " + kit.getDisplayName());

        net.md_5.bungee.api.chat.TextComponent accept = new net.md_5.bungee.api.chat.TextComponent(ChatColor.GREEN + "" + ChatColor.BOLD + "[ACCEPT]");
        accept.setClickEvent(new net.md_5.bungee.api.chat.ClickEvent(
                net.md_5.bungee.api.chat.ClickEvent.Action.RUN_COMMAND, "/duel accept"));
        accept.setHoverEvent(new net.md_5.bungee.api.chat.HoverEvent(
                net.md_5.bungee.api.chat.HoverEvent.Action.SHOW_TEXT,
                new net.md_5.bungee.api.chat.ComponentBuilder(ChatColor.GREEN + "Accept the duel!").create()));

        net.md_5.bungee.api.chat.TextComponent deny = new net.md_5.bungee.api.chat.TextComponent(ChatColor.RED + "" + ChatColor.BOLD + " [DENY]");
        deny.setClickEvent(new net.md_5.bungee.api.chat.ClickEvent(
                net.md_5.bungee.api.chat.ClickEvent.Action.RUN_COMMAND, "/duel deny"));
        deny.setHoverEvent(new net.md_5.bungee.api.chat.HoverEvent(
                net.md_5.bungee.api.chat.HoverEvent.Action.SHOW_TEXT,
                new net.md_5.bungee.api.chat.ComponentBuilder(ChatColor.RED + "Deny the duel.").create()));

        net.md_5.bungee.api.chat.TextComponent line = new net.md_5.bungee.api.chat.TextComponent("  ");
        line.addExtra(accept);
        line.addExtra(deny);
        receiver.spigot().sendMessage(line);
        receiver.sendMessage("");

        // Auto-expire after 60s
        new BukkitRunnable() {
            @Override public void run() {
                if (duelRequests.containsKey(sender) && receiver.equals(duelRequests.get(sender))) {
                    duelRequests.remove(sender);
                    pendingKits.remove(sender);
                    pendingWagers.remove(sender);
                    if (sender.isOnline())   sender.sendMessage(ChatColor.RED + "✖ Your duel request to " + receiver.getName() + " expired.");
                    if (receiver.isOnline()) receiver.sendMessage(ChatColor.RED + "✖ Duel request from " + sender.getName() + " expired.");
                }
            }
        }.runTaskLater(plugin, 20L * 60);
    }

    // Legacy overload
    public void sendRequest(Player sender, Player receiver) {
        sendRequest(sender, receiver, DuelKit.OWN_ITEMS, 0);
    }

    // Wager helpers
    public void setPendingWager(Player sender, double wager) { pendingWagers.put(sender, wager); }
    public double getPendingWager(Player sender) { return pendingWagers.getOrDefault(sender, 0.0); }

    public boolean acceptRequest(Player receiver) {
        if (!isHaveRequest(receiver)) return false;
        Player sender = MapUtils.getKeyByValue(duelRequests, receiver);
        if (sender == null || !sender.isOnline()) return false;

        if (isDuelBlockedByCombat(sender, receiver, true)) return false;

        DuelKit kit    = pendingKits.getOrDefault(sender, DuelKit.OWN_ITEMS);
        double  wager  = pendingWagers.getOrDefault(sender, 0.0);
        duelRequests.remove(sender);
        pendingKits.remove(sender);
        pendingWagers.remove(sender);

        // Validate wager on accept
        if (wager > 0) {
            double senderBal   = plugin.getEconomyManager().getBalance(sender);
            double receiverBal = plugin.getEconomyManager().getBalance(receiver);
            if (senderBal < wager) {
                sender.sendMessage(ChatColor.RED + "✖ Insufficient balance for wager ($" + String.format("%.0f", wager) + ").");
                receiver.sendMessage(ChatColor.RED + "✖ Duel wager cancelled (sender has insufficient funds).");
                wager = 0;
            } else if (receiverBal < wager) {
                receiver.sendMessage(ChatColor.RED + "✖ You don't have enough to cover the $" + String.format("%.0f", wager) + " wager.");
                sender.sendMessage(ChatColor.RED + "✖ " + receiver.getName() + " can't cover the wager. Duel cancelled.");
                return false;
            }
        }

        if (!availableArenas.isEmpty()) {
            DuelArena.Available arena = availableArenas.get(0);
            DuelArena duelArena = arena.activate(sender, receiver, kit);
            duelArena.setWager(wager);
            duelArena.start();
            return true;
        }
        return false;
    }

    private boolean isDuelBlockedByCombat(Player a, Player b) {
        return isDuelBlockedByCombat(a, b, false);
    }

    /** When {@code onAccept} is true, pending invite is left intact on failure. */
    private boolean isDuelBlockedByCombat(Player a, Player b, boolean onAccept) {
        if (plugin.getCombatManager() == null) return false;
        boolean taggedA = plugin.getCombatManager().isTagged(a);
        boolean taggedB = plugin.getCombatManager().isTagged(b);
        if (!taggedA && !taggedB) return false;

        if (onAccept) {
            if (taggedA && taggedB) {
                String both = ChatColor.RED + "✖ Duel cancelled — both players are in combat.";
                a.sendMessage(both);
                b.sendMessage(both);
            } else if (taggedA) {
                a.sendMessage(ChatColor.RED + "✖ You cannot start a duel while in combat.");
                b.sendMessage(ChatColor.RED + "✖ Duel cancelled — " + a.getName() + " is in combat.");
            } else {
                b.sendMessage(ChatColor.RED + "✖ You cannot accept a duel while in combat.");
                a.sendMessage(ChatColor.RED + "✖ " + b.getName() + " cannot accept — they are in combat.");
            }
        } else {
            if (taggedA) {
                a.sendMessage(ChatColor.RED + "✖ You cannot send a duel invite while in combat.");
            }
            if (taggedB) {
                a.sendMessage(ChatColor.RED + "✖ " + b.getName() + " is in combat — try again later.");
            }
        }
        return true;
    }

    public boolean denyRequest(Player player) {
        if (isSentRequest(player)) { duelRequests.remove(player); pendingKits.remove(player); return true; }
        if (isHaveRequest(player)) {
            Player sender = MapUtils.getKeyByValue(duelRequests, player);
            if (sender != null) { duelRequests.remove(sender); pendingKits.remove(sender); }
            return true;
        }
        return false;
    }

    public boolean isHaveRequest(Player receiver) { return duelRequests.containsValue(receiver); }
    public boolean isSentRequest(Player sender)   { return duelRequests.containsKey(sender); }

    // ── Arena queries ─────────────────────────────────────────────────────────

    public boolean isInDuel(Player player) {
        for (DuelArena a : activeArenas) if (a.isParticipant(player)) return true;
        return false;
    }

    public boolean isSpectating(Player player) {
        for (DuelArena a : activeArenas) if (a.isSpectator(player)) return true;
        return false;
    }

    public DuelArena getPlayerArena(Player player) {
        for (DuelArena a : activeArenas) if (a.isParticipant(player)) return a;
        return null;
    }

    // ── Events ────────────────────────────────────────────────────────────────

    // ── Rematch ───────────────────────────────────────────────────────────────

    /** Record last duel info so both players can /duel rematch. */
    public void recordDuelEnd(Player p1, Player p2, DuelKit kit, double wager) {
        rematchOpponents.put(p1, p2);
        rematchOpponents.put(p2, p1);
        rematchKits.put(p1, kit);
        rematchKits.put(p2, kit);
        if (wager > 0) { rematchWagers.put(p1, wager); rematchWagers.put(p2, wager); }
    }

    /**
     * Send or accept a rematch request.
     * @return true if a rematch was initiated or requested
     */
    public boolean handleRematch(Player player) {
        Player opponent = rematchOpponents.get(player);
        if (opponent == null || !opponent.isOnline()) return false;

        DuelKit kit = rematchKits.getOrDefault(player, DuelKit.OWN_ITEMS);
        double wager = rematchWagers.getOrDefault(player, 0.0);

        // If opponent has already requested a rematch with us, accept it.
        // (Map is sender → receiver, so for their request to target us,
        //  rematchRequests.get(opponent) must equal this player.)
        if (player.equals(rematchRequests.get(opponent))) {
            if (plugin.getCombatManager() != null
                    && (plugin.getCombatManager().isTagged(player) || plugin.getCombatManager().isTagged(opponent))) {
                String m = ChatColor.RED + "✖ Rematch cannot start — a player is in combat.";
                player.sendMessage(m);
                if (opponent.isOnline()) opponent.sendMessage(m);
                return true;
            }
            rematchRequests.remove(opponent);
            clearRematch(player);
            clearRematch(opponent);
            sendRequest(player, opponent, kit, wager);
            return true;
        }

        // Send rematch request
        if (plugin.getCombatManager() != null) {
            if (plugin.getCombatManager().isTagged(player)) {
                player.sendMessage(ChatColor.RED + "✖ You cannot request a rematch while in combat.");
                return true;
            }
            if (plugin.getCombatManager().isTagged(opponent)) {
                player.sendMessage(ChatColor.RED + "✖ " + opponent.getName() + " is in combat — try again later.");
                return true;
            }
        }
        rematchRequests.put(player, opponent);
        player.sendMessage(ChatColor.YELLOW + "✔ Rematch request sent to " + opponent.getName() + ".");
        opponent.sendMessage(ChatColor.GOLD + "" + ChatColor.BOLD + "REMATCH REQUEST " + ChatColor.GRAY + "from " + ChatColor.WHITE + player.getName());
        opponent.sendMessage(ChatColor.GRAY + "  Run §e/duel rematch §7to accept.");

        // Expire rematch after 30s
        new BukkitRunnable() {
            @Override public void run() {
                if (rematchRequests.containsKey(player) && opponent.equals(rematchRequests.get(player))) {
                    rematchRequests.remove(player);
                    if (player.isOnline())   player.sendMessage(ChatColor.RED + "✖ Rematch request expired.");
                    if (opponent.isOnline()) opponent.sendMessage(ChatColor.RED + "✖ Rematch request from " + player.getName() + " expired.");
                }
            }
        }.runTaskLater(plugin, 20L * 30);
        return true;
    }

    private void clearRematch(Player p) {
        rematchOpponents.remove(p);
        rematchKits.remove(p);
        rematchWagers.remove(p);
        rematchRequests.remove(p);
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        Player player = e.getPlayer();
        duelRequests.remove(player);
        pendingKits.remove(player);
        pendingWagers.remove(player);
        rematchRequests.remove(player);
        duelRequests.values().removeIf(t -> t.equals(player));
        for (DuelArena arena : new ArrayList<>(activeArenas)) {
            if (arena.isSpectator(player)) {
                arena.leave(player, false);
                break;
            }
        }
        DuelArena arena = getPlayerArena(player);
        if (arena != null) arena.leave(player, true);
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onCommand(PlayerCommandPreprocessEvent e) {
        if (!isInDuel(e.getPlayer())) return;
        String cmd = e.getMessage().toLowerCase().split(" ")[0];
        if (cmd.contains(":")) cmd = "/" + cmd.split(":")[1];
        for (String allowed : ALLOWED_COMMANDS) if (cmd.startsWith(allowed)) return;
        e.setCancelled(true);
        e.getPlayer().sendMessage(ChatColor.RED + "✖ Commands disabled during duels!");
    }

    @EventHandler
    public void onDrop(PlayerDropItemEvent e) {
        Player player = e.getPlayer();
        if (isSpectating(player)) { e.setCancelled(true); return; }
        DuelArena arena = getPlayerArena(player);
        if (arena != null && arena.getState() != DuelState.FIGHTING) e.setCancelled(true);
    }

    @EventHandler
    public void onPickup(PlayerPickupItemEvent e) {
        Player player = e.getPlayer();
        DuelArena arena = getPlayerArena(player);
        if (arena == null) return;
        if (isSpectating(player)) { e.setCancelled(true); return; }

        if (arena.getState() == DuelState.LOOTING) {
            // Only winner can pick up, and only tracked loot items
            boolean isWinner = arena.getWinner() != null && arena.getWinner().getPlayers().contains(player);
            boolean isLootItem = arena.getLootItems().contains(e.getItem());
            e.setCancelled(!isWinner || !isLootItem);
        } else {
            e.setCancelled(true);
        }
    }

    @EventHandler
    public void onBlockPlace(BlockPlaceEvent e) {
        if (isSpectating(e.getPlayer()) || isInDuel(e.getPlayer())) e.setCancelled(true);
    }

    @EventHandler
    public void onBlockBreak(BlockBreakEvent e) {
        if (isSpectating(e.getPlayer()) || isInDuel(e.getPlayer())) e.setCancelled(true);
    }

    /**
     * FIX: Only cancel BLOCK interactions, not air/entity.
     * Cancelling ALL PlayerInteractEvent prevents bow shooting (right-click air = bow draw).
     */
    @EventHandler
    public void onInteract(PlayerInteractEvent e) {
        Player player = e.getPlayer();
        boolean inDuel = isInDuel(player);
        boolean spectating = isSpectating(player);

        if (!inDuel && !spectating) return;

        Action action = e.getAction();
        boolean isBlockInteraction = (action == Action.RIGHT_CLICK_BLOCK
                || action == Action.LEFT_CLICK_BLOCK);

        if (spectating) {
            e.setCancelled(true);
            return;
        }

        // During duels: block only true interactive blocks.
        // This keeps throwables usable when clicking the floor directly.
        if (inDuel && isBlockInteraction) {
            if (e.getClickedBlock() == null) return;

            ItemStack hand = player.getItemInHand();
            boolean holdingPotion = hand != null
                    && (hand.getType() == Material.POTION || hand.getType() == Material.GLASS_BOTTLE);
            if (holdingPotion) return;

            Material clicked = e.getClickedBlock().getType();
            if (clicked == Material.CHEST
                    || clicked == Material.TRAPPED_CHEST
                    || clicked == Material.ENDER_CHEST
                    || clicked == Material.WOODEN_DOOR
                    || clicked == Material.IRON_DOOR_BLOCK
                    || clicked == Material.FENCE_GATE
                    || clicked == Material.TRAP_DOOR
                    || clicked == Material.WOOD_BUTTON
                    || clicked == Material.STONE_BUTTON
                    || clicked == Material.LEVER
                    || clicked == Material.ANVIL
                    || clicked == Material.WORKBENCH
                    || clicked == Material.ENCHANTMENT_TABLE) {
                e.setCancelled(true);
            }
        }
    }

    @EventHandler
    public void onDamageByEntity(EntityDamageByEntityEvent e) {
        if (e.getDamager() instanceof Player && isSpectating((Player) e.getDamager())) e.setCancelled(true);
    }

    @EventHandler
    public void onTakeDamage(EntityDamageEvent e) {
        if (!(e.getEntity() instanceof Player)) return;
        Player player = (Player) e.getEntity();
        DuelArena arena = getPlayerArena(player);
        if (arena == null) return;
        if (isSpectating(player) || arena.getState() != DuelState.FIGHTING) e.setCancelled(true);
    }

    @EventHandler
    public void onDeath(PlayerDeathEvent e) {
        Player player = e.getEntity();
        DuelArena arena = getPlayerArena(player);
        if (arena == null) return;

        if (arena.getState() != DuelState.FIGHTING) return;

        e.setDeathMessage(null);

        // FIX: For OWN_ITEMS duels — track dropped items so cleanup doesn't eat them
        DuelBase loserBase = arena.getParticipant(player);
        if (loserBase != null && loserBase.getKit() == DuelKit.OWN_ITEMS) {
            // Drop items and track them BEFORE clearing drops list
            // Items drop naturally on death; we register them after next tick
            arena.registerDeathLoot(player.getLocation());
        } else {
            // Kit duel — no drops
            e.getDrops().clear();
        }

        e.setDroppedExp(0);

        DuelBase participant = arena.getParticipant(player);
        if (participant != null) participant.kill(player);
        if (participant != null && participant.isLost()) arena.letsLoot();

        new BukkitRunnable() {
            @Override public void run() {
                if (!player.isOnline()) return;
                player.spigot().respawn();
                new BukkitRunnable() {
                    @Override public void run() {
                        if (!player.isOnline()) return;

                        DuelBase loser = arena.getParticipant(player);
                        boolean ownItemsDuel = loser != null && loser.getKit() == DuelKit.OWN_ITEMS;
                        if (ownItemsDuel) {
                            // OWN_ITEMS: loser exits immediately; winner keeps 30s loot window.
                            arena.leave(player, false);
                            return;
                        }

                        if (arena.getState() == DuelState.FIGHTING || arena.getState() == DuelState.LOOTING) {
                            arena.spectate(player);
                        }
                    }
                }.runTaskLater(plugin, 1L);
            }
        }.runTaskLater(plugin, 2L);
    }

    /**
     * Cancel ender pearl teleports for duel participants who are not yet FIGHTING,
     * and during LOOTING (prevents warping out of the arena before cleanup).
     */
    @EventHandler(priority = EventPriority.HIGH)
    public void onTeleport(PlayerTeleportEvent e) {
        if (e.getCause() != PlayerTeleportEvent.TeleportCause.ENDER_PEARL) return;
        Player player = e.getPlayer();
        DuelArena arena = getPlayerArena(player);
        if (arena == null) return;
        DuelState state = arena.getState();
        if (state != DuelState.FIGHTING) {
            e.setCancelled(true);
        }
    }

    /**
     * Block pearl throws in-arena during WAITING/STARTING only. Pending invites
     * do not block pearls; {@link #onTeleport} cancels pearl landings until FIGHTING.
     */
    @EventHandler(priority = EventPriority.HIGH)
    public void onProjectileLaunch(ProjectileLaunchEvent e) {
        if (!(e.getEntity() instanceof EnderPearl)) return;
        if (!(e.getEntity().getShooter() instanceof Player)) return;
        Player player = (Player) e.getEntity().getShooter();
        DuelArena arena = getPlayerArena(player);
        if (arena == null) return;
        DuelState state = arena.getState();
        if (state == DuelState.WAITING || state == DuelState.STARTING) {
            e.setCancelled(true);
            player.updateInventory();
        }
    }

    @EventHandler
    public void onMove(PlayerMoveEvent e) {
        Player player = e.getPlayer();
        DuelArena arena = getPlayerArena(player);
        if (arena == null) return;
        Location to = e.getTo(), from = e.getFrom();
        if (to == null || from == null) return;
        if (from.getBlockX() == to.getBlockX() && from.getBlockZ() == to.getBlockZ()) return;
        if (arena.getState() == DuelState.WAITING || arena.getState() == DuelState.STARTING) {
            player.teleport(from);
        }
    }

    // ── Getters ───────────────────────────────────────────────────────────────

    public Map<Player, Player> getDuelRequests()             { return duelRequests; }
    public Map<Player, DuelKit> getPendingKits()             { return pendingKits; }
    public List<DuelArena.Available> getAvailableArenas()    { return availableArenas; }
    public List<DuelArena> getActiveArenas()                 { return activeArenas; }
}
