package gg.theapex.core.managers;

import gg.theapex.core.ApexCore;
import gg.theapex.core.tournament.TournamentInventoryUtil;
import gg.theapex.core.tournament.TournamentMatch;
import gg.theapex.core.tournament.TournamentMessages;
import gg.theapex.core.tournament.TournamentTeam;
import gg.theapex.core.utils.BroadcastUtil;
import gg.theapex.core.utils.ChatUtil;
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
    private String activeKitId = DuelKitManager.DEFAULT_TOURNAMENT_KIT;
    private String activePrizeKey = "default";
    private Location lobbyLocation;

    private final List<TournamentTeam> teams = new ArrayList<>();
    private final Map<UUID, TournamentTeam> partialTeams = new HashMap<>();
    private final Set<UUID> spectators = new HashSet<>();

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

        if (timeoutTask != null) timeoutTask.cancel();
        timeoutTask = new BukkitRunnable() {
            @Override
            public void run() {
                if (!active || activeMatches.isEmpty()) return;
                long now = System.currentTimeMillis();
                for (TournamentMatch match : new HashSet<>(activeMatches.values())) {
                    if (now - match.getStartTime() > 600000L) resolveStalledMatch(match);
                }
            }
        }.runTaskTimer(plugin, 600L, 600L);

        String modeStr = getModeString();
        List<String> prizeLines = resolvePrizeLines(activePrizeKey, this.teamSize);
        TournamentMessages.announceHost(modeStr, activePrizeKey, getActiveKitName(), prizeLines);

        TextComponent msg = new TextComponent(ChatUtil.color("  &7"));
        if (this.teamSize == 1) {
            TextComponent click = new TextComponent(ChatUtil.color("&e&l[CLICK TO REGISTER]"));
            click.setClickEvent(new ClickEvent(ClickEvent.Action.RUN_COMMAND, "/t join"));
            click.setHoverEvent(new HoverEvent(HoverEvent.Action.SHOW_TEXT, new ComponentBuilder(
                    ChatUtil.color("&aRegister for the tournament!\n&8* &7Must be at &fspawn\n&8* &7Not in &fcombat")).create()));
            msg.addExtra(click);
        } else {
            TextComponent click = new TextComponent(ChatUtil.color("&e&l[REGISTER TEAM]"));
            click.setClickEvent(new ClickEvent(ClickEvent.Action.RUN_COMMAND, "/t join"));
            click.setHoverEvent(new HoverEvent(HoverEvent.Action.SHOW_TEXT, new ComponentBuilder(
                    ChatUtil.color("&aCreate your team (captain)\n&7Partner: &f/t join <captain>\n&8* &7Must be at &fspawn\n&8* &7Not in &fcombat")).create()));
            msg.addExtra(click);
            msg.addExtra(new TextComponent(ChatUtil.color("  &8|  &7Captain &f/t join &7· Partner &f/t join <name>")));
        }
        for (Player p : Bukkit.getOnlinePlayers()) {
            p.spigot().sendMessage(msg);
            p.playSound(p.getLocation(), Sound.LEVEL_UP, 1f, 1.5f);
        }
    }

    public void cancelTournament() {
        if (!active) {
            BroadcastUtil.inline("&6&lTOURNAMENT &8| &cNo active tournament to cancel.");
            return;
        }
        BroadcastUtil.inline("&6&lTOURNAMENT &8| &cCancelled by staff.");
        releaseAllParticipants();
        activeMatches.clear();
        busyArenas.clear();
        matchQueue.clear();
        teams.clear();
        partialTeams.clear();
        spectators.clear();
        if (timeoutTask != null) timeoutTask.cancel();
        active = false;
        registrationOpen = false;
    }

    public void leaveTournament(Player p) {
        if (p == null) return;

        if (isFighting(p)) {
            forfeitActiveMatch(p, "left the tournament");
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
            BroadcastUtil.inline("&6&lTOURNAMENT &8| &cNot enough teams (need at least 2).");
            active = false;
            registrationOpen = false;
            return;
        }

        registrationOpen = false;
        Collections.shuffle(teams);

        BroadcastUtil.inline("&6&lTOURNAMENT &8| &e" + getModeString() + " &7brackets — &f" + teams.size() + " &7teams.");
        BroadcastUtil.inline("&6&lTOURNAMENT &8| &7Matches start in &e5 &7seconds…");

        new BukkitRunnable() {
            @Override public void run() { generateRoundMatches(); fillArenas(); }
        }.runTaskLater(plugin, 100L);
    }

    // ── Registration ──────────────────────────────────────────────────────────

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

        if (target == null) {
            for (TournamentTeam partial : partialTeams.values()) {
                if (partial.contains(sender)) {
                    TournamentMessages.error(sender, "You are already on a team. Ask your captain.");
                    return;
                }
            }
            TournamentTeam partial = new TournamentTeam(sender.getUniqueId());
            partialTeams.put(sender.getUniqueId(), partial);
            TournamentMessages.send(sender, "&aTeam created. Need &f" + (teamSize - 1) + " &7more — partner runs &f/t join " + sender.getName());
            teleportToLobby(sender);
            return;
        }

        TournamentTeam captainTeam = partialTeams.get(target.getUniqueId());
        if (captainTeam != null) {
            if (captainTeam.getMembers().size() >= teamSize) {
                TournamentMessages.error(sender, target.getName() + "'s team is full.");
                return;
            }
            captainTeam.addMember(sender.getUniqueId());
            int current = captainTeam.getMembers().size();
            TournamentMessages.send(sender, "&aJoined &f" + target.getName() + "&a's team (&f" + current + "/" + teamSize + "&a).");
            Player captain = Bukkit.getPlayer(target.getUniqueId());
            if (captain != null) {
                TournamentMessages.send(captain, "&f" + sender.getName() + " &7joined your team (&f" + current + "/" + teamSize + "&7).");
            }
            teleportToLobby(sender);

            if (current >= teamSize) {
                teams.add(captainTeam);
                partialTeams.remove(target.getUniqueId());
                for (UUID uid : captainTeam.getMembers()) {
                    Player member = Bukkit.getPlayer(uid);
                    if (member != null) {
                        TournamentMessages.send(member, "&aTeam registered for &e" + getModeString() + "&a!");
                        teleportToLobby(member);
                    }
                }
            }
            return;
        }

        TournamentMessages.error(sender, target.getName() + " has no team yet. They must run &f/t join &7first, then you run &f/t join " + target.getName() + "&7.");
    }

    private void createSoloTeam(Player p) {
        teams.add(new TournamentTeam(p.getUniqueId()));
        TournamentMessages.send(p, "&aRegistered for &e1v1&a! (&f" + teams.size() + " &ateams)");
        teleportToLobby(p);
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
                BroadcastUtil.inline("&6&lTOURNAMENT &8| &eRound complete — &f" + teams.size() + " &7teams left.");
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
            BroadcastUtil.inline(msg);
        } else {
            match.getTeamA().sendMessage(TournamentMessages.prefix(msg));
            match.getTeamB().sendMessage(TournamentMessages.prefix(msg));
        }
        prepareTeam(match.getTeamA(), locs[0]);
        prepareTeam(match.getTeamB(), locs[1]);
    }

    private void resolveStalledMatch(TournamentMatch match) {
        if (!activeMatches.containsValue(match) || !match.tryLockRound()) return;
        BroadcastUtil.inline("&6&lTOURNAMENT &8| &7Match timed out — resolving by health.");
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
    public boolean onPlayerEliminatedInMatch(Player dead, TournamentMatch match) {
        if (match == null || !activeMatches.containsValue(match)) return false;

        match.markEliminated(dead.getUniqueId());
        returnEliminatedPlayerToSpawn(dead.getUniqueId(), dead, "&cYou were eliminated from this round.");

        TournamentTeam loserTeam = match.getTeam(dead);
        if (loserTeam == null || !match.isTeamEliminated(loserTeam)) {
            return false;
        }

        TournamentTeam winnerTeam = match.getOpponent(dead);
        if (winnerTeam == null) return false;

        finalizeMatchVictory(match, winnerTeam, loserTeam);
        return true;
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
                        prepareTeam(winner, locs[0]);
                        prepareTeam(loser, locs[1]);
                        winner.sendMessage(TournamentMessages.prefix("&eNext round — fight!"));
                        loser.sendMessage(TournamentMessages.prefix("&eNext round — fight!"));
                    }
                }.runTaskLater(plugin, 100L);
                return;
            }
        }

        BroadcastUtil.inline("&6&lTOURNAMENT &8| &a" + winner.getName() + " &7defeated &c" + loser.getName());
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
                spectators.remove(uuid);
                resetTournamentPlayerState(p);
                teleportToLobby(p);
                TournamentMessages.send(p, "&aYou advance to the next round!");
            }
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

        if (winner != null) {
            List<String> prizeLines = resolvePrizeLines(activePrizeKey, teamSize);
            TournamentMessages.announceChampion(winner.getName(), prizeLines);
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
        for (Player other : Bukkit.getOnlinePlayers()) {
            other.showPlayer(player);
            player.showPlayer(other);
        }
    }

    public void releasePlayerFromTournament(Player p) {
        if (p == null) return;
        releasePlayerFromTournament(p.getUniqueId(), p);
    }

    public void releasePlayerFromTournament(UUID uuid, Player online) {
        spectators.remove(uuid);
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
            releasePlayerFromTournament(uid, p);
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

    private void prepareTeam(TournamentTeam team, Location loc) {
        for (UUID uuid : team.getMembers()) {
            Player p = Bukkit.getPlayer(uuid);
            if (p == null || !p.isOnline() || p.isDead()) continue;
            spectators.remove(uuid);
            saveBackupOnce(uuid, p);
            resetTournamentPlayerState(p);
            p.teleport(loc.clone());
            plugin.getDuelKitManager().applyTo(p, activeKitId);
        }
    }

    private void spectateAtArena(Player p, TournamentMatch match) {
        spectators.add(p.getUniqueId());
        p.setGameMode(GameMode.SPECTATOR);
        Location[] locs = arenaCache.get(match.getArenaName());
        if (locs != null && locs[0] != null && locs[1] != null) {
            double midX = (locs[0].getX() + locs[1].getX()) / 2;
            double midY = Math.max(locs[0].getY(), locs[1].getY()) + 5;
            double midZ = (locs[0].getZ() + locs[1].getZ()) / 2;
            p.teleport(new Location(locs[0].getWorld(), midX, midY, midZ));
        }
    }

    // ── Quit / join safety ────────────────────────────────────────────────────

    public void onPlayerQuit(Player p) {
        UUID uuid = p.getUniqueId();

        if (isFighting(p)) {
            forfeitActiveMatch(p, "disconnected");
            return;
        }

        if (isSpectator(p) || hasBackup(uuid)) {
            releasePlayerFromTournament(uuid, p);
            return;
        }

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
        BroadcastUtil.inline("&6&lTOURNAMENT &8| &c" + player.getName() + " &7" + reason + " — &c" + leavingTeam.getName() + " &7forfeited.");
        finalizeMatchVictory(match, winner, leavingTeam, true);
    }

    public void onPlayerJoin(Player p) {
        UUID uuid = p.getUniqueId();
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

        if (partialTeams.containsKey(uuid)) {
            TournamentTeam partial = partialTeams.remove(uuid);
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
        spectators.add(p.getUniqueId());
        p.setGameMode(GameMode.SPECTATOR);
        if (activeMatches.isEmpty()) {
            TournamentMessages.error(p, "No matches are running.");
            return;
        }
        TournamentMatch match = activeMatches.values().iterator().next();
        spectateAtArena(p, match);
        TournamentMessages.send(p, "&7Spectating &f" + match.getTeamA().getName() + " &7vs &f" + match.getTeamB().getName());
    }

    public void removeSpectator(Player p) {
        if (!spectators.contains(p.getUniqueId())) return;
        releasePlayerFromTournament(p);
        TournamentMessages.send(p, "&aYou are no longer spectating.");
    }

    public void setSpectatorAtMatch(Player p, TournamentMatch match) {
        spectators.add(p.getUniqueId());
        spectateAtArena(p, match);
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

    public boolean isFighting(Player p) {
        TournamentTeam team = getRegisteredTeam(p);
        return team != null && activeMatches.containsKey(team);
    }

    public boolean isInTournament(Player p) {
        return isFighting(p) || isSpectator(p) || getTeam(p) != null || hasBackup(p.getUniqueId());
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

    private List<String> resolvePrizeLines(String prizeKey, int size) {
        String base = "tournament.prizes." + prizeKey;
        List<String> lines = plugin.getConfig().getStringList(base + ".lines");
        if (!lines.isEmpty()) {
            List<String> translated = new ArrayList<>();
            for (String line : lines) {
                translated.add(ChatUtil.color(line.replace('§', '&')));
            }
            return translated;
        }
        switch (size) {
            case 1:
                return Arrays.asList(
                        ChatUtil.color("&6&l1st &7» &a$30 PayPal"),
                        ChatUtil.color("&7&l2nd &7» &a$20 Store Credit"),
                        ChatUtil.color("&7&l3rd &7» &a$10 Store Credit"));
            case 2:
                return Arrays.asList(
                        ChatUtil.color("&6&l1st &7» &a$30 PayPal &8(&7$15/player&8)"),
                        ChatUtil.color("&7&l2nd &7» &a$30 Store Credit &8(&7$15/player&8)"),
                        ChatUtil.color("&7&l3rd &7» &a$20 Store Credit &8(&7$10/player&8)"));
            default:
                return Collections.singletonList(ChatUtil.color("&7Prizes announced by staff."));
        }
    }

    private static int clampTeamSize(int size) {
        if (size <= 1) return 1;
        if (size == 10) return 10;
        return Math.max(2, Math.min(5, size));
    }
}
