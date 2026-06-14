package gg.theapex.core.managers;

import gg.theapex.core.ApexCore;
import gg.theapex.core.tournament.TournamentInventoryUtil;
import gg.theapex.core.tournament.TournamentMatch;
import gg.theapex.core.tournament.TournamentMessages;
import gg.theapex.core.tournament.TournamentPrizePreset;
import gg.theapex.core.tournament.TournamentTeam;
import gg.theapex.core.utils.ActionBar;
import gg.theapex.core.utils.ApexTheme;
import gg.theapex.core.utils.BukkitSerialization;
import gg.theapex.core.utils.ChatUtil;
import gg.theapex.core.utils.PlayerVisibilityUtil;
import gg.theapex.core.utils.SpawnRegionUtil;
import net.md_5.bungee.api.chat.ClickEvent;
import net.md_5.bungee.api.chat.ComponentBuilder;
import net.md_5.bungee.api.chat.HoverEvent;
import net.md_5.bungee.api.chat.TextComponent;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Sound;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.potion.PotionEffect;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.scheduler.BukkitTask;

import java.util.*;

public class TournamentManager {

    private static final String BACKUP_ROOT = "tournament.backups.";

    private final ApexCore plugin;

    private boolean active;
    private boolean registrationOpen;
    private int teamSize = 1;
    private BukkitTask timeoutTask;
    private BukkitTask registrationTask;
    private BukkitTask registrationReminderTask;
    private String activeKitId = DuelKitManager.DEFAULT_TOURNAMENT_KIT;
    private String activePrizeKey = "default";
    private Location lobbyLocation;

    private final List<TournamentTeam> teams = new ArrayList<>();
    private final Map<UUID, TournamentTeam> partialTeams = new HashMap<>();
    private final Map<UUID, UUID> pendingInvites = new HashMap<>();
    private final Set<UUID> spectators = new HashSet<>();
    private final Map<UUID, String> externalSpectatorArena = new HashMap<>();
    private final Map<UUID, BukkitTask> spectatorActionBarTasks = new HashMap<>();

    private final Map<String, Location[]> arenaCache = new HashMap<>();
    private final Set<String> busyArenas = new HashSet<>();
    private final Map<TournamentTeam, TournamentMatch> activeMatches = new HashMap<>();
    private final Queue<TournamentMatch> matchQueue = new LinkedList<>();

    private final Map<UUID, ItemStack[]> savedInventory = new HashMap<>();
    private final Map<UUID, ItemStack[]> savedArmor = new HashMap<>();
    private final List<String> blockedCommands = new ArrayList<>();

    public TournamentManager(ApexCore plugin) {
        this.plugin = plugin;
        loadBlockedCommands();
        loadLobby();
        loadArenas();
    }

    // ── Arena ─────────────────────────────────────────────────────────────────

    public void loadArenas() {
        arenaCache.clear();
        ConfigurationSection section = plugin.getConfig().getConfigurationSection("tournament.arenas");
        if (section == null) {
            plugin.getLogger().warning("[Tournament] No arenas found in config!");
            return;
        }
        boolean migrated = false;
        for (String key : new ArrayList<>(section.getKeys(false))) {
            String normalized = key.toLowerCase(Locale.ROOT);
            if (!key.equals(normalized)) {
                Object node = plugin.getConfig().get("tournament.arenas." + key);
                plugin.getConfig().set("tournament.arenas." + key, null);
                plugin.getConfig().set("tournament.arenas." + normalized, node);
                migrated = true;
            }
        }
        if (migrated) plugin.saveConfig();

        section = plugin.getConfig().getConfigurationSection("tournament.arenas");
        if (section == null) return;

        for (String key : section.getKeys(false)) {
            String normalized = key.toLowerCase(Locale.ROOT);
            Location p1 = parseLoc(section.getString(key + ".pos1"));
            Location p2 = parseLoc(section.getString(key + ".pos2"));
            if (p1 != null && p2 != null) {
                arenaCache.put(normalized, new Location[]{p1, p2});
            }
        }
        plugin.getLogger().info("[Tournament] Cached " + arenaCache.size() + " arenas.");
    }

    private void loadLobby() {
        lobbyLocation = parseLoc(plugin.getConfig().getString("tournament.lobby"));
    }

    public void setLobby(Location loc) {
        if (loc == null || loc.getWorld() == null) return;
        lobbyLocation = loc.clone();
        plugin.getConfig().set("tournament.lobby",
                loc.getWorld().getName() + ":" + loc.getX() + ":" + loc.getY() + ":" + loc.getZ()
                        + ":" + loc.getYaw() + ":" + loc.getPitch());
        plugin.saveConfig();
    }

    public Location getLobbyLocation() {
        return lobbyLocation;
    }

    private Location parseLoc(String raw) {
        if (raw == null) return null;
        try {
            String[] parts = raw.split(":");
            return new Location(Bukkit.getWorld(parts[0]), Double.parseDouble(parts[1]),
                    Double.parseDouble(parts[2]), Double.parseDouble(parts[3]),
                    Float.parseFloat(parts[4]), Float.parseFloat(parts[5]));
        } catch (Exception e) {
            return null;
        }
    }

    public List<String> getArenaNames() { return new ArrayList<>(arenaCache.keySet()); }

    /** All arena keys in config (including incomplete). */
    public List<String> getAllArenaConfigKeys() {
        ConfigurationSection section = plugin.getConfig().getConfigurationSection("tournament.arenas");
        if (section == null) return Collections.emptyList();
        List<String> keys = new ArrayList<>();
        for (String key : section.getKeys(false)) {
            keys.add(key.toLowerCase(Locale.ROOT));
        }
        Collections.sort(keys);
        return keys;
    }

    public Location[] getArenaConfigLocations(String name) {
        if (name == null) return null;
        String key = resolveArenaConfigKey(name);
        if (key == null) return null;
        ConfigurationSection section = plugin.getConfig().getConfigurationSection("tournament.arenas." + key);
        if (section == null) return null;
        return new Location[]{parseLoc(section.getString("pos1")), parseLoc(section.getString("pos2"))};
    }

    public String resolveArenaConfigKey(String name) {
        ConfigurationSection section = plugin.getConfig().getConfigurationSection("tournament.arenas");
        if (section == null) return null;
        String target = name.toLowerCase(Locale.ROOT);
        for (String key : section.getKeys(false)) {
            if (key.equalsIgnoreCase(target)) return key;
        }
        return null;
    }

    public void deleteArena(String name, org.bukkit.command.CommandSender sender) {
        ConfigurationSection section = plugin.getConfig().getConfigurationSection("tournament.arenas");
        if (section == null || name == null) {
            TournamentMessages.send(sender, "&cArena not found.");
            return;
        }
        String target = name.toLowerCase(Locale.ROOT);
        boolean removed = false;
        for (String key : new ArrayList<>(section.getKeys(false))) {
            if (!key.equalsIgnoreCase(target)) continue;
            if (isArenaBusy(key)) {
                TournamentMessages.send(sender, "&cThat arena is in use by an active match.");
                return;
            }
            plugin.getConfig().set("tournament.arenas." + key, null);
            removed = true;
        }
        if (!removed) {
            TournamentMessages.send(sender, "&cArena not found.");
            return;
        }
        plugin.saveConfig();
        loadArenas();
        TournamentMessages.send(sender, "&aDeleted arena &f" + target + "&a.");
    }

    // ── Accessors ─────────────────────────────────────────────────────────────

    public boolean isRegistrationOpen() { return registrationOpen; }
    public boolean is1v1Mode() { return teamSize == 1; }
    public int getTeamSize() { return teamSize; }
    public String getModeString() { return teamSize + "v" + teamSize; }
    public String getActiveKitId() { return activeKitId; }
    public String getActiveKitName() { return activeKitId; }

    /** @deprecated Use {@link #getActiveKitId()} */
    public gg.theapex.core.duels.DuelKit getActiveKit() {
        gg.theapex.core.duels.DuelKit k = DuelKitManager.enumFromId(activeKitId);
        return k != null ? k : gg.theapex.core.duels.DuelKit.GAPPLE;
    }

    public void hostTournament(boolean mode1v1) { hostTournament(mode1v1 ? 1 : 2, "default", "gapple"); }
    public void hostTournament(boolean mode1v1, String prizeKey) { hostTournament(mode1v1 ? 1 : 2, prizeKey, "gapple"); }
    public void hostTournament() { hostTournament(1, "default", "gapple"); }

    public void hostTournament(int teamSize, String prizeKey) {
        hostTournament(teamSize, prizeKey, "gapple");
    }

    public void hostTournament(int teamSize, String prizeKey, String kitName) {
        if (active) return;

        this.active = true;
        this.registrationOpen = true;
        this.teamSize = clampTeamSize(teamSize);
        this.teams.clear();
        this.partialTeams.clear();
        this.pendingInvites.clear();
        this.spectators.clear();
        this.matchQueue.clear();
        this.activeMatches.clear();
        this.busyArenas.clear();
        this.savedInventory.clear();
        this.savedArmor.clear();
        this.activePrizeKey = (prizeKey == null || prizeKey.trim().isEmpty()) ? "default" : prizeKey.toLowerCase(Locale.ROOT);
        this.activeKitId = plugin.getDuelKitManager().resolveTournamentKitId(kitName);

        loadArenas();
        loadLobby();
        startMatchTimeoutTask();
        startRegistrationTasks();

        String modeStr = getModeString();
        int maxTeams = plugin.getConfig().getInt("tournament.max-teams", 64);
        List<String> prizeBody = resolvePrizeAnnouncementBody(activePrizeKey);
        TournamentMessages.announceHost(modeStr, getActiveKitName(), maxTeams, prizeBody, this.teamSize > 1);
        sendRegistrationClickable(this.teamSize == 1);
    }

    private void startMatchTimeoutTask() {
        if (timeoutTask != null) timeoutTask.cancel();
        final long matchTimeoutMs = plugin.getConfig().getInt("tournament.match-time", 300) * 1000L;
        timeoutTask = new BukkitRunnable() {
            @Override
            public void run() {
                if (!active || activeMatches.isEmpty()) return;
                long now = System.currentTimeMillis();
                for (TournamentMatch match : new HashSet<>(activeMatches.values())) {
                    if (now - match.getStartTime() > matchTimeoutMs) resolveStalledMatch(match);
                }
            }
        }.runTaskTimer(plugin, 600L, 600L);
    }

    private void startRegistrationTasks() {
        cancelRegistrationTasks();
        final int registrationSeconds = plugin.getConfig().getInt("tournament.registration-time", 1800);
        final int reminderSeconds = plugin.getConfig().getInt("tournament.broadcast-interval", 300);
        if (reminderSeconds > 0) {
            registrationReminderTask = new BukkitRunnable() {
                @Override
                public void run() {
                    if (!active || !registrationOpen) return;
                    int maxTeams = plugin.getConfig().getInt("tournament.max-teams", 64);
                    ApexTheme.announceTournamentRegistrationReminder(getModeString(), teams.size(), maxTeams);
                }
            }.runTaskTimer(plugin, reminderSeconds * 20L, reminderSeconds * 20L);
        }
        if (registrationSeconds > 0) {
            registrationTask = new BukkitRunnable() {
                @Override
                public void run() {
                    if (!active || !registrationOpen) return;
                    registrationOpen = false;
                    ApexTheme.announceTournamentRegistrationClosed();
                }
            }.runTaskLater(plugin, registrationSeconds * 20L);
        }
    }

    private void cancelRegistrationTasks() {
        if (registrationTask != null) {
            registrationTask.cancel();
            registrationTask = null;
        }
        if (registrationReminderTask != null) {
            registrationReminderTask.cancel();
            registrationReminderTask = null;
        }
    }

    private void sendRegistrationClickable(boolean solo) {
        TextComponent msg = new TextComponent(ChatUtil.color("  &7"));
        TextComponent click = new TextComponent(ChatUtil.color(solo ? "&e&l[CLICK TO REGISTER]" : "&e&l[CREATE TEAM]"));
        click.setClickEvent(new ClickEvent(ClickEvent.Action.RUN_COMMAND, "/t join"));
        click.setHoverEvent(new HoverEvent(HoverEvent.Action.SHOW_TEXT, new ComponentBuilder(
                ChatUtil.color(solo
                        ? "&aRegister for the tournament!\n&8* &7Must be at &fspawn\n&8* &7Not in &fcombat"
                        : "&aCreate your team (captain)\n&7Invite teammates with &f/t invite\n&8* &7Must be at &fspawn\n&8* &7Not in &fcombat")).create()));
        msg.addExtra(click);
        for (Player p : Bukkit.getOnlinePlayers()) {
            p.spigot().sendMessage(msg);
            p.playSound(p.getLocation(), Sound.LEVEL_UP, 1f, 1.5f);
        }
    }

    public void cancelTournament() {
        if (!active) {
            ApexTheme.broadcastTournament("&cNo active tournament to cancel.");
            return;
        }
        ApexTheme.announceTournamentCancelled("Ended by staff");
        releaseAllParticipants();
        activeMatches.clear();
        busyArenas.clear();
        matchQueue.clear();
        teams.clear();
        partialTeams.clear();
        pendingInvites.clear();
        spectators.clear();
        externalSpectatorArena.clear();
        cancelAllSpectatorActionBars();
        if (timeoutTask != null) timeoutTask.cancel();
        cancelRegistrationTasks();
        active = false;
        registrationOpen = false;
    }

    public void leaveTournament(Player p) {
        if (p == null) return;

        if (isInActiveMatch(p) || isMatchSpectator(p)) {
            forfeitActiveMatch(p, "left the tournament");
            return;
        }

        if (isExternalSpectator(p)) {
            stopExternalSpectating(p);
            TournamentMessages.send(p, "&aYou are no longer spectating.");
            return;
        }

        if (isSpectator(p) || hasBackup(p.getUniqueId())) {
            releasePlayerFromTournament(p);
            TournamentMessages.send(p, "&aYou left the tournament and your inventory was restored.");
            return;
        }

        removeFromRegistration(p.getUniqueId(), true);
        teleportToMainSpawn(p);
        TournamentMessages.send(p, "&aYou left the tournament.");
    }

    public void startBrackets() {
        if (!partialTeams.isEmpty()) {
            for (Map.Entry<UUID, TournamentTeam> entry : new HashMap<>(partialTeams).entrySet()) {
                for (UUID uid : entry.getValue().getMembers()) {
                    Player member = Bukkit.getPlayer(uid);
                    if (member != null) {
                        TournamentMessages.send(member, "&cYour team was incomplete and was removed.");
                    }
                }
            }
            partialTeams.clear();
        }
        teams.removeIf(team -> team.getMembers().size() != teamSize);

        if (teams.size() < 2) {
            ApexTheme.announce("&6&lTOURNAMENT &8| &cCannot Start", "&cNeed at least &f2 &7teams.");
            active = false;
            registrationOpen = false;
            cancelRegistrationTasks();
            return;
        }

        registrationOpen = false;
        cancelRegistrationTasks();
        Collections.shuffle(teams);

        ApexTheme.announceTournamentStart(getModeString(), teams.size());

        new BukkitRunnable() {
            @Override public void run() { generateRoundMatches(); fillArenas(); }
        }.runTaskLater(plugin, 100L);
    }

    // ── Registration ──────────────────────────────────────────────────────────

    private boolean canAcceptInvite(Player target, Player captain) {
        if (!registrationOpen) {
            TournamentMessages.error(captain, "Registration is closed.");
            return false;
        }
        if (getTeam(target) != null) {
            TournamentMessages.error(captain, target.getName() + " is already on a team.");
            return false;
        }
        if (plugin.getCombatManager() != null && plugin.getCombatManager().isTagged(target)) {
            TournamentMessages.error(captain, target.getName() + " is in combat.");
            return false;
        }
        if (plugin.getDuelManager() != null && plugin.getDuelManager().isInDuel(target)) {
            TournamentMessages.error(captain, target.getName() + " is in a duel.");
            return false;
        }
        if (plugin.getEventManager() != null && plugin.getEventManager().isPlayerInEvent(target)) {
            TournamentMessages.error(captain, target.getName() + " is in another event.");
            return false;
        }
        if (!SpawnRegionUtil.isInSpawn(target)) {
            TournamentMessages.error(captain, target.getName() + " must be at spawn.");
            return false;
        }
        return true;
    }

    public boolean canJoinTournament(Player p) {
        if (!registrationOpen) {
            TournamentMessages.error(p, "Registration is closed.");
            return false;
        }
        if (getTeam(p) != null) {
            TournamentMessages.error(p, "You are already on a team.");
            return false;
        }
        if (plugin.getCombatManager() != null && plugin.getCombatManager().isTagged(p)) {
            TournamentMessages.error(p, "You cannot join while in combat.");
            return false;
        }
        if (plugin.getDuelManager() != null && plugin.getDuelManager().isInDuel(p)) {
            TournamentMessages.error(p, "You cannot join while in a duel.");
            return false;
        }
        if (plugin.getEventManager() != null && plugin.getEventManager().isPlayerInEvent(p)) {
            TournamentMessages.error(p, "You cannot join during another event.");
            return false;
        }
        if (!SpawnRegionUtil.isInSpawn(p)) {
            TournamentMessages.error(p, "You must be at spawn to join.");
            return false;
        }
        int maxTeams = plugin.getConfig().getInt("tournament.max-teams", 64);
        if (teams.size() >= maxTeams) {
            TournamentMessages.error(p, "This tournament is full.");
            return false;
        }
        return true;
    }

    public void requestTeam(Player sender, Player target) {
        if (!canJoinTournament(sender)) return;

        if (teamSize == 1) {
            if (target != null) {
                TournamentMessages.error(sender, "Use &f/t join &7with no arguments for 1v1.");
                return;
            }
            createSoloTeam(sender);
            return;
        }

        if (target != null) {
            TournamentMessages.error(sender, "You need an invite to join a team. Wait for &f/t invite &7from your captain.");
            return;
        }

        for (TournamentTeam partial : partialTeams.values()) {
            if (partial.contains(sender)) {
                TournamentMessages.error(sender, "You are already on a team. Use &f/t invite <player> &7to invite teammates.");
                return;
            }
        }
        TournamentTeam partial = new TournamentTeam(sender.getUniqueId());
        partialTeams.put(sender.getUniqueId(), partial);
        TournamentMessages.send(sender, "&aTeam created. Invite &f" + (teamSize - 1) + " &7teammate(s) with &f/t invite <player>");
        enterWaitingLobby(sender);
    }

    public void inviteTeammate(Player captain, Player target) {
        if (teamSize == 1) {
            TournamentMessages.error(captain, "1v1 mode — use &f/t join &7to register.");
            return;
        }
        if (!registrationOpen) {
            TournamentMessages.error(captain, "Registration is closed.");
            return;
        }
        TournamentTeam captainTeam = partialTeams.get(captain.getUniqueId());
        if (captainTeam == null) {
            TournamentMessages.error(captain, "Create your team first with &f/t join&7.");
            return;
        }
        if (captainTeam.getMembers().size() >= teamSize) {
            TournamentMessages.error(captain, "Your team is full.");
            return;
        }
        if (captain.getUniqueId().equals(target.getUniqueId())) {
            TournamentMessages.error(captain, "You cannot invite yourself.");
            return;
        }
        if (getTeam(target) != null || pendingInvites.containsKey(target.getUniqueId())) {
            TournamentMessages.error(captain, target.getName() + " is already on a team or has a pending invite.");
            return;
        }
        if (!canAcceptInvite(target, captain)) return;

        clearInvitesForCaptain(captain.getUniqueId());
        pendingInvites.put(target.getUniqueId(), captain.getUniqueId());

        captain.sendMessage(TournamentMessages.prefix("&aInvite sent to &f" + target.getName() + "&a."));
        target.playSound(target.getLocation(), Sound.ORB_PICKUP, 1f, 1f);
        target.sendMessage(ChatUtil.color("&8&m---------------------------"));
        target.sendMessage(ChatUtil.color("  &6&lTOURNAMENT INVITE"));
        target.sendMessage(ChatUtil.color("  &f" + captain.getName() + " &7invited you to their &e" + getModeString() + " &7team."));
        target.sendMessage("");

        TextComponent accept = new TextComponent(ChatUtil.color("  &e&l[ACCEPT]"));
        accept.setClickEvent(new ClickEvent(ClickEvent.Action.RUN_COMMAND, "/t accept"));
        accept.setHoverEvent(new HoverEvent(HoverEvent.Action.SHOW_TEXT, new ComponentBuilder(
                ChatUtil.color("&aJoin " + captain.getName() + "'s team")).create()));
        TextComponent deny = new TextComponent(ChatUtil.color("  &c&l[DENY]"));
        deny.setClickEvent(new ClickEvent(ClickEvent.Action.RUN_COMMAND, "/t deny"));
        deny.setHoverEvent(new HoverEvent(HoverEvent.Action.SHOW_TEXT, new ComponentBuilder(
                ChatUtil.color("&cDecline invite")).create()));
        TextComponent line = new TextComponent("");
        line.addExtra(accept);
        line.addExtra(deny);
        target.spigot().sendMessage(line);
        target.sendMessage(ChatUtil.color("&8&m---------------------------"));

        final UUID inviteeId = target.getUniqueId();
        final UUID captainId = captain.getUniqueId();
        new BukkitRunnable() {
            @Override
            public void run() {
                UUID pendingCaptain = pendingInvites.get(inviteeId);
                if (pendingCaptain != null && pendingCaptain.equals(captainId)) {
                    pendingInvites.remove(inviteeId);
                    Player cap = Bukkit.getPlayer(captainId);
                    Player invitee = Bukkit.getPlayer(inviteeId);
                    if (cap != null) {
                        TournamentMessages.send(cap, "&7Invite to &f" + (invitee != null ? invitee.getName() : "player") + " &7expired.");
                    }
                    if (invitee != null) {
                        TournamentMessages.send(invitee, "&7Tournament invite expired.");
                    }
                }
            }
        }.runTaskLater(plugin, 60L * 20L);
    }

    public void acceptInvite(Player player) {
        UUID captainId = pendingInvites.remove(player.getUniqueId());
        if (captainId == null) {
            TournamentMessages.error(player, "You have no pending tournament invite.");
            return;
        }
        if (!canJoinTournament(player)) return;

        Player captain = Bukkit.getPlayer(captainId);
        if (captain == null || !captain.isOnline()) {
            TournamentMessages.error(player, "That captain is offline.");
            return;
        }

        TournamentTeam captainTeam = partialTeams.get(captainId);
        if (captainTeam == null) {
            TournamentMessages.error(player, "That team no longer exists.");
            return;
        }
        if (captainTeam.getMembers().size() >= teamSize) {
            TournamentMessages.error(player, "That team is full.");
            return;
        }

        captainTeam.addMember(player.getUniqueId());
        int current = captainTeam.getMembers().size();
        TournamentMessages.send(player, "&aJoined &f" + captain.getName() + "&a's team (&f" + current + "/" + teamSize + "&a).");
        TournamentMessages.send(captain, "&f" + player.getName() + " &7joined your team (&f" + current + "/" + teamSize + "&7).");
        enterWaitingLobby(player);

        if (current >= teamSize) {
            teams.add(captainTeam);
            partialTeams.remove(captainId);
            clearInvitesForCaptain(captainId);
            for (UUID uid : captainTeam.getMembers()) {
                Player member = Bukkit.getPlayer(uid);
                if (member != null) {
                    TournamentMessages.send(member, "&aTeam registered for &e" + getModeString() + "&a!");
                    enterWaitingLobby(member);
                }
            }
        }
    }

    public void denyInvite(Player player) {
        UUID captainId = pendingInvites.remove(player.getUniqueId());
        if (captainId == null) {
            TournamentMessages.error(player, "You have no pending tournament invite.");
            return;
        }
        TournamentMessages.send(player, "&7Invite declined.");
        Player captain = Bukkit.getPlayer(captainId);
        if (captain != null) {
            TournamentMessages.send(captain, "&f" + player.getName() + " &7declined your invite.");
        }
    }

    private void clearInvitesForCaptain(UUID captainId) {
        pendingInvites.entrySet().removeIf(entry -> entry.getValue().equals(captainId));
    }

    private void createSoloTeam(Player p) {
        teams.add(new TournamentTeam(p.getUniqueId()));
        TournamentMessages.send(p, "&aRegistered for &e1v1&a! (&f" + teams.size() + " &ateams)");
        enterWaitingLobby(p);
    }

    private void enterWaitingLobby(Player p) {
        if (p == null || !p.isOnline()) return;
        UUID uuid = p.getUniqueId();
        spectators.remove(uuid);
        saveBackupOnce(uuid, p);
        clearLiveInventory(p);
        resetTournamentPlayerState(p);
        reevaluateSet(p);
        if (lobbyLocation != null && lobbyLocation.getWorld() != null) {
            p.teleport(lobbyLocation.clone());
        } else {
            teleportToMainSpawn(p);
        }
    }

    private void teleportToLobby(Player p) {
        if (lobbyLocation != null && lobbyLocation.getWorld() != null) {
            p.teleport(lobbyLocation.clone());
        }
    }

    private void teleportToMainSpawn(Player p) {
        Location spawn = plugin.getSpawnManager().getSpawn();
        if (spawn != null) p.teleport(spawn);
    }

    // ── Match flow ────────────────────────────────────────────────────────────

    private void generateRoundMatches() {
        matchQueue.clear();
        int activeTeams = teams.size();
        boolean isBO3 = activeTeams <= 4;
        for (int i = 0; i < activeTeams; i += 2) {
            if (i + 1 < activeTeams) {
                matchQueue.add(new TournamentMatch(teams.get(i), teams.get(i + 1), isBO3));
            } else {
                teams.get(i).sendMessage(TournamentMessages.prefix("&aYour team has a &eBYE &athis round."));
            }
        }
    }

    public void fillArenas() {
        if (matchQueue.isEmpty() && activeMatches.isEmpty()) {
            if (teams.size() <= 1) {
                endTournament(teams.isEmpty() ? null : teams.get(0));
            } else {
                ApexTheme.announceTournamentRoundComplete(teams.size());
                new BukkitRunnable() {
                    @Override public void run() { generateRoundMatches(); fillArenas(); }
                }.runTaskLater(plugin, 60L);
            }
            return;
        }
        for (String arena : arenaCache.keySet()) {
            if (!busyArenas.contains(arena) && !matchQueue.isEmpty()) {
                startMatch(matchQueue.poll(), arena);
            }
        }
    }

    private void startMatch(TournamentMatch match, String arena) {
        Location[] locs = arenaCache.get(arena);
        if (locs == null || locs[0] == null || locs[1] == null) {
            plugin.getLogger().warning("[Tournament] Arena " + arena + " missing spawns.");
            return;
        }
        busyArenas.add(arena);
        activeMatches.put(match.getTeamA(), match);
        activeMatches.put(match.getTeamB(), match);
        match.setArenaName(arena);
        match.start();

        String format = match.isBO3() ? " &7(BO3)" : "";
        String msg = "&6&lMATCH &8| &e" + match.getTeamA().getName() + " &7vs &e" + match.getTeamB().getName() + format;
        if (teams.size() <= 4) {
            ApexTheme.broadcastTournament("&e" + match.getTeamA().getName() + " &7vs &e"
                    + match.getTeamB().getName() + format);
        } else {
            match.getTeamA().sendMessage(TournamentMessages.prefix(msg));
            match.getTeamB().sendMessage(TournamentMessages.prefix(msg));
        }
        prepareTeam(match.getTeamA(), locs[0]);
        prepareTeam(match.getTeamB(), locs[1]);
    }

    private void resolveStalledMatch(TournamentMatch match) {
        if (!activeMatches.containsValue(match) || !match.tryLockRound()) return;
        ApexTheme.announceTournamentMatchTimeout();
        double healthA = getTeamHealth(match.getTeamA(), match);
        double healthB = getTeamHealth(match.getTeamB(), match);
        TournamentTeam winner = healthA >= healthB ? match.getTeamA() : match.getTeamB();
        TournamentTeam loser = healthA >= healthB ? match.getTeamB() : match.getTeamA();
        finalizeMatchVictory(match, winner, loser);
    }

    private double getTeamHealth(TournamentTeam team, TournamentMatch match) {
        double hp = 0;
        for (UUID id : team.getMembers()) {
            if (match.isEliminated(id)) continue;
            Player p = Bukkit.getPlayer(id);
            if (p != null && p.isOnline()) hp += p.getHealth();
        }
        return hp;
    }

    /**
     * Called after a player respawns from a tournament death. Returns true if the whole team was eliminated.
     */
    public boolean onPlayerEliminatedInMatch(Player dead, TournamentMatch match, Location deathLoc) {
        if (match == null || !activeMatches.containsValue(match)) return false;
        if (match.isEliminated(dead.getUniqueId())) return false;

        match.markEliminated(dead.getUniqueId());

        TournamentTeam loserTeam = match.getTeam(dead);
        if (loserTeam == null) return false;

        if (!match.isTeamEliminated(loserTeam)) {
            enterMatchSpectator(dead, match, deathLoc);
            return false;
        }

        TournamentTeam winnerTeam = match.getOpponent(dead);
        if (winnerTeam == null) return false;

        finalizeMatchVictory(match, winnerTeam, loserTeam);
        return true;
    }

    /** @deprecated Use {@link #onPlayerEliminatedInMatch(Player, TournamentMatch, Location)} */
    public boolean onPlayerEliminatedInMatch(Player dead, TournamentMatch match) {
        Location loc = dead != null && dead.isOnline() ? dead.getLocation() : null;
        return onPlayerEliminatedInMatch(dead, match, loc);
    }

    public void finalizeMatchVictory(TournamentMatch match, TournamentTeam winner, TournamentTeam loser) {
        finalizeMatchVictory(match, winner, loser, false);
    }

    private void finalizeMatchVictory(TournamentMatch match, TournamentTeam winner, TournamentTeam loser, boolean forceMatchEnd) {
        if (!match.tryLockRound()) return;

        if (match.isBO3() && !forceMatchEnd) {
            int winnerScore = match.addWin(winner);
            int loserScore = match.getWins().getOrDefault(loser, 0);
            winner.sendMessage(TournamentMessages.prefix("&aRound won! &7Score &a" + winnerScore + " &7- &c" + loserScore));
            loser.sendMessage(TournamentMessages.prefix("&cRound lost. &7Score &a" + winnerScore + " &7- &c" + loserScore));
            if (winnerScore < 2) {
                match.resetRoundState();
                new BukkitRunnable() {
                    @Override public void run() {
                        String arena = match.getArenaName();
                        Location[] locs = arenaCache.get(arena);
                        if (locs == null || locs[0] == null || locs[1] == null) {
                            plugin.getLogger().warning("[Tournament] BO3 rematch missing arena " + arena);
                            match.unlockRound();
                            return;
                        }
                        restartBo3Round(match, locs);
                        match.unlockRound();
                        winner.sendMessage(TournamentMessages.prefix("&eNext round — fight!"));
                        loser.sendMessage(TournamentMessages.prefix("&eNext round — fight!"));
                    }
                }.runTaskLater(plugin, 100L);
                return;
            }
        }

        ApexTheme.announceTournamentMatchResult(winner.getName(), loser.getName());
        activeMatches.remove(winner);
        activeMatches.remove(loser);
        busyArenas.remove(match.getArenaName());
        teams.remove(loser);

        for (UUID uuid : loser.getMembers()) {
            Player p = Bukkit.getPlayer(uuid);
            returnEliminatedPlayerToSpawn(uuid, p, "&cYour team was eliminated. Your inventory was restored.");
            if (plugin.getEventManager() != null) {
                plugin.getEventManager().markSkipNextRespawnKit(uuid);
            }
        }
        for (UUID uuid : winner.getMembers()) {
            Player p = Bukkit.getPlayer(uuid);
            if (p != null && p.isOnline()) {
                enterWaitingLobby(p);
                TournamentMessages.send(p, "&aYou advance to the next round!");
            }
        }

        releaseExternalSpectatorsForArena(match.getArenaName());
        if (activeMatches.isEmpty()) {
            releaseAllExternalSpectators("&7No tournament matches are running.");
        }

        new BukkitRunnable() {
            @Override public void run() { fillArenas(); }
        }.runTaskLater(plugin, 40L);
    }

    /** @deprecated Use {@link #finalizeMatchVictory}; kept for listener transition. */
    public void handleWin(TournamentTeam winner, TournamentTeam loser) {
        TournamentMatch match = activeMatches.get(winner);
        if (match == null) match = activeMatches.get(loser);
        if (match == null) return;
        finalizeMatchVictory(match, winner, loser);
    }

    private void endTournament(TournamentTeam winner) {
        active = false;
        registrationOpen = false;
        if (timeoutTask != null) timeoutTask.cancel();
        cancelRegistrationTasks();

        if (winner != null) {
            List<String> prizeBody = resolvePrizeAnnouncementBody(activePrizeKey);
            TournamentMessages.announceChampion(winner.getName(), prizeBody);
            for (UUID uid : winner.getMembers()) {
                Player p = Bukkit.getPlayer(uid);
                if (p != null) {
                    p.playSound(p.getLocation(), Sound.ENDERDRAGON_DEATH, 1f, 1.2f);
                    TournamentMessages.send(p, "&6&lChampion! &7Staff will process your prize.");
                }
            }
            for (Player p : Bukkit.getOnlinePlayers()) {
                p.playSound(p.getLocation(), Sound.FIREWORK_LAUNCH, 1f, 1f);
            }
        }

        releaseAllParticipants();
        teams.clear();
        partialTeams.clear();
        spectators.clear();
        activeMatches.clear();
        busyArenas.clear();
        matchQueue.clear();
    }

    // ── Inventory backup / release ────────────────────────────────────────────

    private void saveBackupOnce(UUID uuid, Player p) {
        if (savedInventory.containsKey(uuid)) return;
        ItemStack[] contents = TournamentInventoryUtil.cloneItems(p.getInventory().getContents());
        ItemStack[] armor = TournamentInventoryUtil.cloneItems(p.getInventory().getArmorContents());
        savedInventory.put(uuid, contents);
        savedArmor.put(uuid, armor);
        String base = BACKUP_ROOT + uuid;
        String invData = TournamentInventoryUtil.serialize(contents);
        String armorData = TournamentInventoryUtil.serialize(armor);
        if (invData != null) plugin.getConfig().set(base + ".inv", invData);
        if (armorData != null) plugin.getConfig().set(base + ".armor", armorData);
        plugin.saveConfig();
    }

    public boolean hasBackup(UUID uuid) {
        return savedInventory.containsKey(uuid)
                || plugin.getConfig().contains(BACKUP_ROOT + uuid);
    }

    private void returnEliminatedPlayerToSpawn(UUID uuid, Player online, String message) {
        spectators.remove(uuid);
        externalSpectatorArena.remove(uuid);
        stopSpectatorActionBar(uuid);
        if (online == null || !online.isOnline()) return;
        if (online.isDead()) {
            online.spigot().respawn();
        }
        restoreBackupToPlayer(uuid, online);
        resetTournamentPlayerState(online);
        teleportToMainSpawn(online);
        if (message != null && !message.isEmpty()) {
            TournamentMessages.send(online, message);
        }
    }

    private void enterMatchSpectator(Player p, TournamentMatch match, Location deathLoc) {
        if (p == null || !p.isOnline() || match == null) return;

        UUID uuid = p.getUniqueId();
        clearLiveInventory(p);
        reevaluateSet(p);

        p.setFireTicks(0);
        p.setFallDistance(0.0F);
        for (PotionEffect effect : p.getActivePotionEffects()) {
            p.removePotionEffect(effect.getType());
        }

        spectators.add(uuid);
        p.setGameMode(GameMode.SPECTATOR);
        p.setHealth(p.getMaxHealth());

        if (match.isBO3()) {
            Location spawn = getArenaRespawnLocation(p, match);
            if (spawn != null) {
                p.teleport(spawn);
            } else {
                teleportSpectatorToArenaMidpoint(p, match);
            }
        } else if (deathLoc != null && deathLoc.getWorld() != null) {
            p.teleport(deathLoc.clone());
        } else {
            teleportSpectatorToArenaMidpoint(p, match);
        }

        hideSpectatorFromMatchFighters(p, match);
        startSpectatorActionBar(p);
        TournamentMessages.send(p, "&cYou were eliminated — spectating your team. &8| &f/t leave &7to exit");
    }

    private void clearLiveInventory(Player p) {
        if (p == null) return;
        p.getInventory().clear();
        p.getInventory().setArmorContents(null);
        p.updateInventory();
    }

    private void reevaluateSet(Player p) {
        if (p == null || plugin.getSetBonusManager() == null) return;
        plugin.getSetBonusManager().reevaluateSet(p);
    }

    private void hideSpectatorFromMatchFighters(Player spectator, TournamentMatch match) {
        if (spectator == null || match == null) return;
        for (TournamentTeam team : new TournamentTeam[]{match.getTeamA(), match.getTeamB()}) {
            for (UUID memberId : team.getMembers()) {
                if (match.isEliminated(memberId)) continue;
                Player fighter = Bukkit.getPlayer(memberId);
                if (fighter != null && fighter.isOnline() && !fighter.equals(spectator)) {
                    PlayerVisibilityUtil.hide(fighter, spectator);
                }
            }
        }
    }

    private void teleportSpectatorToArenaMidpoint(Player p, TournamentMatch match) {
        Location[] locs = arenaCache.get(match.getArenaName());
        if (locs != null && locs[0] != null && locs[1] != null) {
            double midX = (locs[0].getX() + locs[1].getX()) / 2;
            double midY = Math.max(locs[0].getY(), locs[1].getY()) + 5;
            double midZ = (locs[0].getZ() + locs[1].getZ()) / 2;
            p.teleport(new Location(locs[0].getWorld(), midX, midY, midZ));
        }
    }

    private void resetTournamentPlayerState(Player player) {
        if (player == null || !player.isOnline()) return;
        player.setGameMode(GameMode.SURVIVAL);
        if (player.getHealth() > 0.0D) {
            player.setHealth(player.getMaxHealth());
        }
        player.setFoodLevel(20);
        player.setFireTicks(0);
        player.setFallDistance(0.0F);
        for (PotionEffect effect : player.getActivePotionEffects()) {
            player.removePotionEffect(effect.getType());
        }
        PlayerVisibilityUtil.showToAll(player);
        for (Player other : Bukkit.getOnlinePlayers()) {
            if (!other.equals(player)) {
                player.showPlayer(other);
            }
        }
    }

    public void releasePlayerFromTournament(Player p) {
        if (p == null) return;
        releasePlayerFromTournament(p.getUniqueId(), p);
    }

    public void releasePlayerFromTournament(UUID uuid, Player online) {
        spectators.remove(uuid);
        externalSpectatorArena.remove(uuid);
        stopSpectatorActionBar(uuid);
        removeFromRegistration(uuid, false);

        if (plugin.getEventManager() != null) {
            plugin.getEventManager().markSkipNextRespawnKit(uuid);
        }

        if (online != null && online.isOnline()) {
            if (online.isDead()) {
                online.spigot().respawn();
            }
            restoreBackupToPlayer(uuid, online);
            resetTournamentPlayerState(online);
            teleportToMainSpawn(online);
        }

        savedInventory.remove(uuid);
        savedArmor.remove(uuid);
        plugin.getConfig().set(BACKUP_ROOT + uuid, null);
        plugin.saveConfig();
    }

    private void restoreBackupToPlayer(UUID uuid, Player p) {
        ItemStack[] contents = savedInventory.get(uuid);
        ItemStack[] armor = savedArmor.get(uuid);
        if (contents == null) {
            String base = BACKUP_ROOT + uuid;
            contents = TournamentInventoryUtil.deserialize(plugin.getConfig().getString(base + ".inv"));
            armor = TournamentInventoryUtil.deserialize(plugin.getConfig().getString(base + ".armor"));
        }
        if (contents == null && armor == null) {
            return;
        }
        p.getInventory().clear();
        p.getInventory().setArmorContents(null);
        if (contents != null) p.getInventory().setContents(contents);
        if (armor != null) p.getInventory().setArmorContents(armor);
        p.updateInventory();
    }

    public void releaseAllParticipants() {
        Set<UUID> toRelease = new HashSet<>();
        toRelease.addAll(savedInventory.keySet());
        ConfigurationSection backups = plugin.getConfig().getConfigurationSection("tournament.backups");
        if (backups != null) {
            for (String key : backups.getKeys(false)) {
                try {
                    toRelease.add(UUID.fromString(key));
                } catch (IllegalArgumentException ignored) {
                }
            }
        }
        for (UUID uid : spectators) toRelease.add(uid);
        for (TournamentTeam team : teams) toRelease.addAll(team.getMembers());
        for (TournamentTeam team : partialTeams.values()) toRelease.addAll(team.getMembers());

        for (UUID uid : toRelease) {
            Player p = Bukkit.getPlayer(uid);
            if (wasExternalSpectator(uid)) {
                if (p != null && p.isOnline()) {
                    stopExternalSpectating(p);
                } else {
                    externalSpectatorArena.remove(uid);
                    spectators.remove(uid);
                    stopSpectatorActionBar(uid);
                    if (plugin.getInventoryManager() != null) {
                        plugin.getInventoryManager().discardSavedInventory(uid);
                    }
                }
            } else {
                releasePlayerFromTournament(uid, p);
            }
        }
    }

    public void restoreFromBackup(Player target, org.bukkit.command.CommandSender sender) {
        UUID uuid = target.getUniqueId();
        if (!hasBackup(uuid)) {
            TournamentMessages.send(sender, "&cNo backup for &f" + target.getName() + "&c.");
            return;
        }
        restoreBackupToPlayer(uuid, target);
        savedInventory.remove(uuid);
        savedArmor.remove(uuid);
        plugin.getConfig().set(BACKUP_ROOT + uuid, null);
        plugin.saveConfig();
        if (plugin.getEventManager() != null) {
            plugin.getEventManager().markSkipNextRespawnKit(uuid);
        }
        TournamentMessages.send(target, "&aInventory restored from tournament backup.");
        TournamentMessages.send(sender, "&aRestored inventory for &f" + target.getName() + "&a.");
    }

    public boolean isGappleTournamentKit() {
        String id = activeKitId == null ? "" : activeKitId.toLowerCase(Locale.ROOT);
        if ("gapple".equals(id)) return true;
        gg.theapex.core.duels.DuelKit kit = DuelKitManager.enumFromId(id);
        return kit == gg.theapex.core.duels.DuelKit.GAPPLE;
    }

    /** Arena spawn for a fighter (team side + spread index). Used for BO3 respawns. */
    public Location getArenaRespawnLocation(Player p, TournamentMatch match) {
        if (p == null || match == null) return null;
        TournamentTeam team = match.getTeam(p);
        if (team == null) return null;
        Location[] locs = arenaCache.get(match.getArenaName());
        if (locs == null) return null;
        Location base = team == match.getTeamA() ? locs[0] : locs[1];
        if (base == null) return null;
        List<UUID> members = team.getMembers();
        int index = members.indexOf(p.getUniqueId());
        if (index < 0) index = 0;
        return spreadTeamSpawn(base, index, members.size());
    }

    /** Full BO3 round reset — both teams tp to spawn, re-kit (includes dead players). */
    private void restartBo3Round(TournamentMatch match, Location[] locs) {
        prepareBo3Team(match.getTeamA(), locs[0]);
        prepareBo3Team(match.getTeamB(), locs[1]);
    }

    private void prepareBo3Team(TournamentTeam team, Location base) {
        if (team == null || base == null) return;
        List<UUID> members = new ArrayList<>(team.getMembers());
        for (int i = 0; i < members.size(); i++) {
            UUID uuid = members.get(i);
            Player p = Bukkit.getPlayer(uuid);
            if (p == null || !p.isOnline()) continue;
            respawnBo3Fighter(p, spreadTeamSpawn(base, i, members.size()));
        }
    }

    private void respawnBo3Fighter(Player p, Location spawn) {
        spectators.remove(p.getUniqueId());
        if (p.isDead()) {
            p.spigot().respawn();
        }
        resetTournamentPlayerState(p);
        p.teleport(spawn);
        applyTournamentKit(p);
        reevaluateSet(p);
    }

    private void applyTournamentKit(Player p) {
        plugin.getDuelKitManager().applyTo(p, activeKitId);
        // Gapple tournaments keep god-apple cooldown between rounds (never cleared like duels).
    }

    private void prepareTeam(TournamentTeam team, Location loc) {
        List<UUID> members = new ArrayList<>(team.getMembers());
        for (int i = 0; i < members.size(); i++) {
            UUID uuid = members.get(i);
            Player p = Bukkit.getPlayer(uuid);
            if (p == null || !p.isOnline() || p.isDead()) continue;
            spectators.remove(uuid);
            saveBackupOnce(uuid, p);
            resetTournamentPlayerState(p);
            p.teleport(spreadTeamSpawn(loc, i, members.size()));
            applyTournamentKit(p);
            reevaluateSet(p);
        }
    }

    private Location spreadTeamSpawn(Location base, int index, int teamCount) {
        Location spawn = base.clone();
        if (teamCount <= 1) return spawn;
        double yawRad = Math.toRadians(spawn.getYaw());
        double rightX = Math.cos(yawRad);
        double rightZ = Math.sin(yawRad);
        double spacing = 1.5D;
        double offset = (index - (teamCount - 1) / 2.0D) * spacing;
        spawn.add(rightX * offset, 0.0D, rightZ * offset);
        return spawn;
    }

    private void spectateAtArena(Player p, TournamentMatch match) {
        spectators.add(p.getUniqueId());
        p.setGameMode(GameMode.SPECTATOR);
        teleportSpectatorToArenaMidpoint(p, match);
    }

    // ── Quit / join safety ────────────────────────────────────────────────────

    public void onPlayerQuit(Player p) {
        UUID uuid = p.getUniqueId();

        if (isInActiveMatch(p) || isMatchSpectator(p)) {
            forfeitActiveMatch(p, "disconnected");
            return;
        }

        if (isExternalSpectator(p)) {
            stopExternalSpectating(p);
            return;
        }

        if (isSpectator(p) || hasBackup(uuid)) {
            releasePlayerFromTournament(uuid, p);
            return;
        }

        pendingInvites.remove(uuid);
        pendingInvites.entrySet().removeIf(entry -> entry.getValue().equals(uuid));

        if (getTeam(p) != null || partialTeams.containsKey(uuid)) {
            removeFromRegistration(uuid, true);
        }
    }

    private void forfeitActiveMatch(Player player, String reason) {
        TournamentMatch match = getMatch(player);
        TournamentTeam leavingTeam = match != null ? match.getTeam(player) : null;
        TournamentTeam winner = match != null ? match.getOpponent(player) : null;

        if (match == null || leavingTeam == null || winner == null) {
            releasePlayerFromTournament(player);
            return;
        }

        for (UUID member : leavingTeam.getMembers()) {
            match.markEliminated(member);
        }
        ApexTheme.announceTournamentForfeit(player.getName(), leavingTeam.getName(), reason);
        finalizeMatchVictory(match, winner, leavingTeam, true);
    }

    public void onPlayerJoin(Player p) {
        UUID uuid = p.getUniqueId();
        if (wasExternalSpectator(uuid)) {
            externalSpectatorArena.remove(uuid);
            spectators.remove(uuid);
            stopSpectatorActionBar(uuid);
            resetTournamentPlayerState(p);
            if (plugin.getInventoryManager() != null) {
                plugin.getInventoryManager().discardSavedInventory(uuid);
            }
            TournamentMessages.send(p, "&7You were removed from spectating after disconnecting.");
            return;
        }
        boolean stale = hasBackup(uuid)
                || spectators.contains(uuid)
                || getTeam(p) != null
                || partialTeams.containsKey(uuid);
        if (stale) {
            releasePlayerFromTournament(p);
            TournamentMessages.send(p, "&7You were removed from the tournament after disconnecting.");
        }
    }

    private void removeFromRegistration(UUID uuid, boolean notifyTeammates) {
        spectators.remove(uuid);

        TournamentTeam registered = null;
        for (TournamentTeam t : teams) {
            if (t.contains(uuid)) {
                registered = t;
                break;
            }
        }
        if (registered != null) {
            registered.getMembers().remove(uuid);
            if (notifyTeammates) {
                for (UUID uid : new ArrayList<>(registered.getMembers())) {
                    Player member = Bukkit.getPlayer(uid);
                    if (member != null) {
                        TournamentMessages.send(member, "&cA teammate left — your team was removed.");
                        teleportToMainSpawn(member);
                    }
                }
            }
            teams.remove(registered);
            return;
        }

        pendingInvites.remove(uuid);
        pendingInvites.entrySet().removeIf(entry -> entry.getValue().equals(uuid));

        if (partialTeams.containsKey(uuid)) {
            TournamentTeam partial = partialTeams.remove(uuid);
            clearInvitesForCaptain(uuid);
            if (notifyTeammates) {
                for (UUID uid : partial.getMembers()) {
                    if (uid.equals(uuid)) continue;
                    Player member = Bukkit.getPlayer(uid);
                    if (member != null) {
                        TournamentMessages.send(member, "&cThe captain left — team disbanded.");
                        teleportToMainSpawn(member);
                    }
                }
            }
            return;
        }

        for (Map.Entry<UUID, TournamentTeam> entry : new HashMap<>(partialTeams).entrySet()) {
            if (entry.getValue().contains(uuid)) {
                entry.getValue().getMembers().remove(uuid);
                if (notifyTeammates) {
                    Player captain = Bukkit.getPlayer(entry.getKey());
                    if (captain != null) {
                        TournamentMessages.send(captain, "&7A player left your team (&f"
                                + entry.getValue().getMembers().size() + "/" + teamSize + "&7).");
                    }
                }
                return;
            }
        }
    }

    // ── Spectator ─────────────────────────────────────────────────────────────

    public void setSpectator(Player p) {
        if (!active) {
            TournamentMessages.error(p, "No tournament is running.");
            return;
        }
        if (activeMatches.isEmpty()) {
            TournamentMessages.error(p, "No matches are running.");
            return;
        }
        TournamentMatch match = activeMatches.values().iterator().next();
        setSpectatorAtMatch(p, match);
    }

    public void removeSpectator(Player p) {
        if (!spectators.contains(p.getUniqueId())) return;
        if (isMatchSpectator(p)) {
            leaveTournament(p);
            return;
        }
        if (isExternalSpectator(p)) {
            stopExternalSpectating(p);
            TournamentMessages.send(p, "&aYou are no longer spectating.");
            return;
        }
        releasePlayerFromTournament(p);
        TournamentMessages.send(p, "&aYou are no longer spectating.");
    }

    public void setSpectatorAtMatch(Player p, TournamentMatch match) {
        if (p == null || match == null) return;
        if (wouldBeExternalSpectator(p)) {
            startExternalSpectating(p, match);
        } else {
            spectateAtArena(p, match);
            TournamentMessages.send(p, "&7Spectating &f" + match.getTeamA().getName()
                    + " &7vs &f" + match.getTeamB().getName());
        }
    }

    public boolean isExternalSpectator(Player p) {
        if (p == null) return false;
        return wasExternalSpectator(p.getUniqueId()) && spectators.contains(p.getUniqueId());
    }

    private boolean wouldBeExternalSpectator(Player p) {
        if (p == null) return false;
        if (isInActiveMatch(p) || isMatchSpectator(p)) return false;
        if (hasBackup(p.getUniqueId())) return false;
        return getRegisteredTeam(p) == null;
    }

    private boolean wasExternalSpectator(UUID uuid) {
        if (externalSpectatorArena.containsKey(uuid)) return true;
        if (!spectators.contains(uuid)) return false;
        if (hasBackup(uuid)) return false;
        for (TournamentTeam t : teams) {
            if (t.contains(uuid)) return false;
        }
        return true;
    }

    private void startExternalSpectating(Player p, TournamentMatch match) {
        UUID uuid = p.getUniqueId();
        InventoryManager im = plugin.getInventoryManager();
        if (im != null) {
            im.saveInventory(p);
        }
        spectators.add(uuid);
        externalSpectatorArena.put(uuid, match.getArenaName());
        p.setGameMode(GameMode.SPECTATOR);
        teleportSpectatorToArenaMidpoint(p, match);
        startSpectatorActionBar(p);
        TournamentMessages.send(p, "&7Spectating &f" + match.getTeamA().getName()
                + " &7vs &f" + match.getTeamB().getName()
                + " &8| &f/t leave &7or &f/t spectate &7to exit");
    }

    public void stopExternalSpectating(Player p) {
        if (p == null) return;
        UUID uuid = p.getUniqueId();
        spectators.remove(uuid);
        externalSpectatorArena.remove(uuid);
        stopSpectatorActionBar(uuid);

        InventoryManager im = plugin.getInventoryManager();
        if (im != null && im.hasSavedInventory(p)) {
            im.restoreInventory(p);
        }

        if (!p.isOnline()) return;
        if (p.isDead()) {
            p.spigot().respawn();
        }
        resetTournamentPlayerState(p);
        teleportToMainSpawn(p);
    }

    private void releaseExternalSpectatorsForArena(String arenaName) {
        if (arenaName == null) return;
        for (UUID uuid : new HashSet<>(externalSpectatorArena.keySet())) {
            String watched = externalSpectatorArena.get(uuid);
            if (watched == null || !watched.equalsIgnoreCase(arenaName)) continue;
            Player p = Bukkit.getPlayer(uuid);
            if (p != null && p.isOnline()) {
                stopExternalSpectating(p);
                TournamentMessages.send(p, "&7The match you were watching ended.");
            } else {
                externalSpectatorArena.remove(uuid);
                spectators.remove(uuid);
                stopSpectatorActionBar(uuid);
            }
        }
    }

    private void releaseAllExternalSpectators(String message) {
        for (UUID uuid : new HashSet<>(externalSpectatorArena.keySet())) {
            Player p = Bukkit.getPlayer(uuid);
            if (p != null && p.isOnline()) {
                stopExternalSpectating(p);
                if (message != null && !message.isEmpty()) {
                    TournamentMessages.send(p, message);
                }
            }
        }
        externalSpectatorArena.clear();
    }

    private void startSpectatorActionBar(Player p) {
        if (p == null) return;
        UUID uuid = p.getUniqueId();
        stopSpectatorActionBar(uuid);
        BukkitTask task = new BukkitRunnable() {
            @Override
            public void run() {
                if (!spectators.contains(uuid)) {
                    cancel();
                    spectatorActionBarTasks.remove(uuid);
                    return;
                }
                Player online = Bukkit.getPlayer(uuid);
                if (online == null || !online.isOnline()) {
                    cancel();
                    spectatorActionBarTasks.remove(uuid);
                    return;
                }
                ActionBar.send(online, "&7Tournament spectate &8| &f/t leave &7to exit");
            }
        }.runTaskTimer(plugin, 20L, 100L);
        spectatorActionBarTasks.put(uuid, task);
    }

    private void stopSpectatorActionBar(UUID uuid) {
        BukkitTask task = spectatorActionBarTasks.remove(uuid);
        if (task != null) {
            task.cancel();
        }
    }

    private void cancelAllSpectatorActionBars() {
        for (BukkitTask task : spectatorActionBarTasks.values()) {
            if (task != null) task.cancel();
        }
        spectatorActionBarTasks.clear();
    }

    // ── Status ────────────────────────────────────────────────────────────────

    public void sendStatus(Player p) {
        if (!active) {
            TournamentMessages.error(p, "No tournament is active.");
            return;
        }
        p.sendMessage(ChatUtil.color("&8&m━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━"));
        p.sendMessage(ChatUtil.color("  &6&lTOURNAMENT STATUS"));
        p.sendMessage(ChatUtil.color("  &7Mode: &e" + getModeString()
                + "  &8|  &7Kit: &f" + getActiveKitName()
                + "  &8|  &7" + (registrationOpen ? "&aRegistration open" : "&eIn progress")));
        p.sendMessage(ChatUtil.color("  &7Prize: &f" + activePrizeKey
                + "  &8|  &7Teams: &f" + teams.size()
                + "  &8|  &7Partial: &f" + partialTeams.size()));
        if (!activeMatches.isEmpty()) {
            Set<TournamentMatch> seen = new LinkedHashSet<>(activeMatches.values());
            p.sendMessage(ChatUtil.color("  &7Matches (&f" + (seen.size()) + "&7):"));
            int count = 0;
            for (TournamentMatch m : seen) {
                if (count++ > 5) {
                    p.sendMessage(ChatUtil.color("  &8… and more."));
                    break;
                }
                String score = m.isBO3()
                        ? " &8[&a" + m.getWins().getOrDefault(m.getTeamA(), 0)
                        + "&7-&c" + m.getWins().getOrDefault(m.getTeamB(), 0) + "&8]"
                        : "";
                p.sendMessage(ChatUtil.color("  &8» &e" + m.getTeamA().getName() + " &7vs &e" + m.getTeamB().getName()
                        + score + " &8(" + m.getArenaName() + ")"));
            }
        }
        p.sendMessage(ChatUtil.color("&8&m━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━"));
    }

    public void sendTeamList(Player p) {
        if (teams.isEmpty() && partialTeams.isEmpty()) {
            TournamentMessages.error(p, "No teams registered.");
            return;
        }
        TournamentMessages.send(p, "&7Registered (&f" + teams.size() + "&7):");
        StringBuilder sb = new StringBuilder();
        for (TournamentTeam team : teams) {
            if (sb.length() > 0) sb.append(ChatUtil.color("&7, "));
            sb.append(ChatUtil.color("&f")).append(team.getName());
        }
        if (sb.length() > 0) p.sendMessage(sb.toString());
        if (!partialTeams.isEmpty()) {
            p.sendMessage(ChatUtil.color("  &7Partial teams:"));
            for (Map.Entry<UUID, TournamentTeam> entry : partialTeams.entrySet()) {
                Player captain = Bukkit.getPlayer(entry.getKey());
                String name = captain != null ? captain.getName() : "?";
                p.sendMessage(ChatUtil.color("  &8» &f" + name + " &8("
                        + entry.getValue().getMembers().size() + "/" + teamSize + ")"));
            }
        }
    }

    // ── Queries ───────────────────────────────────────────────────────────────

    public boolean isInActiveMatch(Player p) {
        if (p == null) return false;
        TournamentTeam team = getRegisteredTeam(p);
        if (team == null || !activeMatches.containsKey(team)) return false;
        TournamentMatch match = activeMatches.get(team);
        return match != null && !match.isEliminated(p.getUniqueId());
    }

    public boolean isFighting(Player p) {
        return isInActiveMatch(p);
    }

    public boolean isMatchSpectator(Player p) {
        if (p == null) return false;
        TournamentTeam team = getRegisteredTeam(p);
        if (team == null || !activeMatches.containsKey(team)) return false;
        TournamentMatch match = activeMatches.get(team);
        return match != null && match.isEliminated(p.getUniqueId());
    }

    public boolean isInWaitingLobby(Player p) {
        if (p == null || !active) return false;
        if (isInActiveMatch(p) || isMatchSpectator(p)) return false;
        if (isSpectator(p)) return false;
        return getRegisteredTeam(p) != null || partialTeams.containsKey(p.getUniqueId());
    }

    public boolean shouldNeutralizeCombat(Player p) {
        return isInActiveMatch(p);
    }

    public boolean isInTournament(Player p) {
        if (p == null) return false;
        UUID uuid = p.getUniqueId();
        return isFighting(p) || isSpectator(p) || getTeam(p) != null
                || hasBackup(uuid) || pendingInvites.containsKey(uuid)
                || partialTeams.containsKey(uuid);
    }

    public TournamentMatch getMatch(Player p) {
        TournamentTeam team = getRegisteredTeam(p);
        return team == null ? null : activeMatches.get(team);
    }

    public Map<TournamentTeam, TournamentMatch> getActiveMatches() { return activeMatches; }

    public Location[] getArenaLocations(String arenaName) {
        if (arenaName == null) return null;
        return arenaCache.get(arenaName.toLowerCase(Locale.ROOT));
    }

    public Map<String, Location[]> getArenaCache() { return Collections.unmodifiableMap(arenaCache); }

    public boolean isArenaBusy(String name) {
        return name != null && busyArenas.contains(name.toLowerCase(Locale.ROOT));
    }

    public TournamentTeam getTeam(Player p) {
        for (TournamentTeam t : teams) if (t.contains(p)) return t;
        for (TournamentTeam t : partialTeams.values()) if (t.contains(p)) return t;
        return null;
    }

    public TournamentTeam getRegisteredTeam(Player p) {
        for (TournamentTeam t : teams) if (t.contains(p)) return t;
        return null;
    }

    public boolean isSpectator(Player p) { return spectators.contains(p.getUniqueId()); }

    public boolean isCommandBlocked(String cmd) { return blockedCommands.contains(cmd.toLowerCase(Locale.ROOT)); }

    public String getActivePrizeKey() { return activePrizeKey; }

    public boolean isActive() { return active; }

    public List<String> getPrizeKeys() {
        ConfigurationSection sec = plugin.getConfig().getConfigurationSection("tournament.prizes");
        if (sec == null) return Collections.singletonList("default");
        return new ArrayList<>(sec.getKeys(false));
    }

    public List<String> getKitNames() {
        return plugin.getDuelKitManager().getTournamentKitIds();
    }

    // ── Internals ─────────────────────────────────────────────────────────────

    private void loadBlockedCommands() {
        blockedCommands.addAll(Arrays.asList(
                "/spawn", "/home", "/tpa", "/tpaccept", "/tpdeny", "/clan", "/c", "/f", "/warp", "/koth",
                "/w", "/ec", "/enderchest", "/pv", "/playervault", "/vault", "/fix", "/repair", "/outpost",
                "/ah", "/auction", "/shop", "/trade", "/fly", "/feed", "/heal"
        ));
    }

    public TournamentPrizePreset loadPrizePreset(String prizeKey) {
        String key = prizeKey == null ? "default" : prizeKey.toLowerCase(Locale.ROOT);
        String base = "tournament.prizes." + key;
        TournamentPrizePreset preset = new TournamentPrizePreset(key);
        preset.setDisplayName(plugin.getConfig().getString(base + ".display-name", key));
        preset.setFirst(plugin.getConfig().getStringList(base + ".first"));
        preset.setSecond(plugin.getConfig().getStringList(base + ".second"));
        preset.setThird(plugin.getConfig().getStringList(base + ".third"));
        preset.setLegacyLines(plugin.getConfig().getStringList(base + ".lines"));
        return preset;
    }

    public void savePrizePreset(TournamentPrizePreset preset) {
        if (preset == null || preset.getKey() == null) return;
        String base = "tournament.prizes." + preset.getKey();
        plugin.getConfig().set(base + ".display-name", preset.getDisplayName());
        plugin.getConfig().set(base + ".first", new ArrayList<>(preset.getFirst()));
        plugin.getConfig().set(base + ".second", new ArrayList<>(preset.getSecond()));
        plugin.getConfig().set(base + ".third", new ArrayList<>(preset.getThird()));
        if (!preset.getLegacyLines().isEmpty()) {
            plugin.getConfig().set(base + ".lines", new ArrayList<>(preset.getLegacyLines()));
        }
        plugin.saveConfig();
    }

    public void deletePrizePreset(String prizeKey) {
        if (prizeKey == null) return;
        plugin.getConfig().set("tournament.prizes." + prizeKey.toLowerCase(Locale.ROOT), null);
        plugin.saveConfig();
    }

    public String getPrizeDisplayName(String prizeKey) {
        return loadPrizePreset(prizeKey).getDisplayName();
    }

    public List<String> resolvePrizeAnnouncementBody(String prizeKey) {
        TournamentPrizePreset preset = loadPrizePreset(prizeKey);
        if (preset.hasStructuredTiers()) {
            return ApexTheme.formatTournamentPrizeBody(
                    preset.getFirst(), preset.getSecond(), preset.getThird());
        }
        List<String> body = new ArrayList<>();
        if (!preset.getLegacyLines().isEmpty()) {
            body.add("&7Prizes");
            for (String line : preset.getLegacyLines()) {
                if (line == null || line.trim().isEmpty()) continue;
                String trimmed = line.trim().replace('§', '&');
                if (trimmed.startsWith("&8-")) {
                    body.add(trimmed);
                } else {
                    body.add("&8- " + trimmed);
                }
            }
        }
        return body;
    }

    /**
     * Before jail/anticheat: restore pre-tournament loot and clear tournament state.
     * Returns true if the player had tournament state handled.
     */
    public boolean preparePlayerForPunishment(UUID uuid, Player online) {
        boolean inTournament = hasBackup(uuid) || isFighting(online) || isSpectator(online)
                || getTeam(online) != null || partialTeams.containsKey(uuid)
                || pendingInvites.containsKey(uuid);

        if (!inTournament) return false;

        if (online != null && online.isOnline() && (isInActiveMatch(online) || isMatchSpectator(online))) {
            forfeitActiveMatch(online, "was punished");
        }

        if (online != null && online.isOnline() && hasBackup(uuid)) {
            restoreBackupToPlayer(uuid, online);
            resetTournamentPlayerState(online);
        }

        clearParticipantState(uuid, online, false);
        return true;
    }

    /**
     * Offline punishment path: copy tournament backup into jail storage format.
     */
    public boolean transferBackupToJailOffline(UUID uuid, JailManager jailManager) {
        String base = BACKUP_ROOT + uuid;
        if (!plugin.getConfig().contains(base)) return false;

        ItemStack[] contents = TournamentInventoryUtil.deserialize(plugin.getConfig().getString(base + ".inv"));
        ItemStack[] armor = TournamentInventoryUtil.deserialize(plugin.getConfig().getString(base + ".armor"));
        if (contents == null && armor == null) return false;

        String content64 = contents != null ? BukkitSerialization.toBase64(contents) : "";
        String armor64 = armor != null ? BukkitSerialization.toBase64(armor) : "";
        jailManager.persistTournamentBackup(uuid, content64, armor64);
        clearTournamentBackup(uuid);
        clearParticipantState(uuid, null, false);
        return true;
    }

    private void clearParticipantState(UUID uuid, Player online, boolean restoreInventory) {
        spectators.remove(uuid);
        pendingInvites.remove(uuid);
        pendingInvites.entrySet().removeIf(entry -> entry.getValue().equals(uuid));
        removeFromRegistration(uuid, false);

        if (restoreInventory && online != null && online.isOnline()) {
            restoreBackupToPlayer(uuid, online);
            resetTournamentPlayerState(online);
        }
        clearTournamentBackup(uuid);
    }

    private void clearTournamentBackup(UUID uuid) {
        savedInventory.remove(uuid);
        savedArmor.remove(uuid);
        plugin.getConfig().set(BACKUP_ROOT + uuid, null);
        plugin.saveConfig();
    }

    private static int clampTeamSize(int size) {
        if (size <= 1) return 1;
        if (size == 10) return 10;
        return Math.max(2, Math.min(5, size));
    }
}
