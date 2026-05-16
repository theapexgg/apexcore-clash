package gg.theapex.core.managers;

import gg.theapex.core.ApexCore;
import gg.theapex.core.tournament.TournamentMatch;
import gg.theapex.core.tournament.TournamentTeam;
import net.md_5.bungee.api.chat.ClickEvent;
import net.md_5.bungee.api.chat.ComponentBuilder;
import net.md_5.bungee.api.chat.HoverEvent;
import net.md_5.bungee.api.chat.TextComponent;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.potion.PotionEffect;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.scheduler.BukkitTask;

import java.util.*;

public class TournamentManager {

    private final ApexCore plugin;

    private boolean active = false;
    private boolean registrationOpen = false;
    private int teamSize = 1; // players per team (1v1 … 10v10)
    private BukkitTask timeoutTask;

    private final List<TournamentTeam> teams = new ArrayList<>();
    // Partial teams waiting to be filled (captain UUID → team)
    private final Map<UUID, TournamentTeam> partialTeams = new HashMap<>();
    private final Set<UUID> spectators = new HashSet<>();
    private final Map<UUID, UUID> invites = new HashMap<>();

    private final Map<String, Location[]> arenaCache = new HashMap<>();
    private final Set<String> busyArenas = new HashSet<>();
    private final Map<TournamentTeam, TournamentMatch> activeMatches = new HashMap<>();
    private final Queue<TournamentMatch> matchQueue = new LinkedList<>();

    private final Map<UUID, ItemStack[]> savedInventory = new HashMap<>();
    private final Map<UUID, ItemStack[]> savedArmor = new HashMap<>();
    private final List<String> blockedCommands = new ArrayList<>();
    private String activePrizeKey = "default";

    public TournamentManager(ApexCore plugin) {
        this.plugin = plugin;
        loadBlockedCommands();
        loadArenas();
    }

    // ── Arena loading ─────────────────────────────────────────────────────────

    public void loadArenas() {
        arenaCache.clear();
        ConfigurationSection section = plugin.getConfig().getConfigurationSection("tournament.arenas");
        if (section != null) {
            for (String key : section.getKeys(false)) {
                Location p1 = parseLoc(section.getString(key + ".pos1"));
                Location p2 = parseLoc(section.getString(key + ".pos2"));
                if (p1 != null && p2 != null) {
                    arenaCache.put(key.toLowerCase(), new Location[]{p1, p2});
                }
            }
            plugin.getLogger().info("[Tournament] Cached " + arenaCache.size() + " arenas.");
        } else {
            plugin.getLogger().warning("[Tournament] No arenas found in config!");
        }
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

    public void deleteArena(String name, org.bukkit.command.CommandSender sender) {
        String target = name.toLowerCase();
        if (!arenaCache.containsKey(target)) { sender.sendMessage("§c§lTOURNAMENT §8» §cArena not found."); return; }
        plugin.getConfig().set("tournament.arenas." + target, null);
        plugin.saveConfig();
        loadArenas();
        sender.sendMessage("§a§lTOURNAMENT §8» §7Successfully deleted arena: §e" + target);
    }

    // ── Accessors ─────────────────────────────────────────────────────────────

    public boolean isRegistrationOpen() { return registrationOpen; }
    /** Legacy helper — true for 1v1 mode. */
    public boolean is1v1Mode() { return teamSize == 1; }
    public int getTeamSize() { return teamSize; }
    public String getModeString() { return teamSize + "v" + teamSize; }

    // ── Hosting ───────────────────────────────────────────────────────────────

    /** Convenience — kept for callers using old boolean API. */
    public void hostTournament(boolean mode1v1) { hostTournament(mode1v1 ? 1 : 2, "default"); }
    public void hostTournament(boolean mode1v1, String prizeKey) { hostTournament(mode1v1 ? 1 : 2, prizeKey); }
    public void hostTournament() { hostTournament(1, "default"); }

    /** Main entry point. teamSize = players per team (1, 2, 3, 4, 5, or 10). */
    public void hostTournament(int teamSize, String prizeKey) {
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
        this.invites.clear();
        this.activePrizeKey = (prizeKey == null || prizeKey.trim().isEmpty()) ? "default" : prizeKey.toLowerCase();

        loadArenas();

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
        List<String> prizeLines = resolvePrizeLines(this.activePrizeKey, this.teamSize);

        Bukkit.broadcastMessage("§8§m                                                  ");
        Bukkit.broadcastMessage("        §6§l✦ APEX TOURNAMENT §8— §e" + modeStr.toUpperCase());
        Bukkit.broadcastMessage(" ");
        Bukkit.broadcastMessage("  §7A §e" + modeStr + " §7tournament has been announced!");
        Bukkit.broadcastMessage("  §7Mode: §f" + modeStr + "  §8|  §7Prize: §f" + this.activePrizeKey);
        Bukkit.broadcastMessage(" ");
        Bukkit.broadcastMessage("  §e§lPRIZES:");
        for (String line : prizeLines) Bukkit.broadcastMessage("  " + line);
        Bukkit.broadcastMessage(" ");

        TextComponent msg = new TextComponent("  §7");
        if (this.teamSize == 1) {
            TextComponent click = new TextComponent("§e§l[CLICK TO REGISTER]");
            click.setClickEvent(new ClickEvent(ClickEvent.Action.RUN_COMMAND, "/tournament join"));
            click.setHoverEvent(new HoverEvent(HoverEvent.Action.SHOW_TEXT, new ComponentBuilder("§aRegister for the tournament!").create()));
            msg.addExtra(click);
        } else {
            TextComponent click = new TextComponent("§e§l[CLICK TO CREATE TEAM]");
            click.setClickEvent(new ClickEvent(ClickEvent.Action.RUN_COMMAND, "/tournament join"));
            click.setHoverEvent(new HoverEvent(HoverEvent.Action.SHOW_TEXT, new ComponentBuilder(
                    "§aCreate your " + modeStr + " team!\n§7Then invite teammates with §e/t join <player>").create()));
            msg.addExtra(click);
            msg.addExtra(new TextComponent("§7  (invite up to " + (this.teamSize - 1) + " teammate" + (this.teamSize > 2 ? "s" : "") + ")"));
        }
        for (Player p : Bukkit.getOnlinePlayers()) {
            p.spigot().sendMessage(msg);
            p.playSound(p.getLocation(), Sound.LEVEL_UP, 1f, 1.5f);
        }
        Bukkit.broadcastMessage("§8§m                                                  ");
    }

    // ── Cancel / leave ────────────────────────────────────────────────────────

    public void cancelTournament() {
        if (!active) { Bukkit.broadcastMessage("§c§lTOURNAMENT §8» §cForce cancel failed (Not active)."); return; }
        Bukkit.broadcastMessage("§c§lTOURNAMENT §8» §cCancelled by staff.");
        activeMatches.clear();
        busyArenas.clear();
        matchQueue.clear();
        for (TournamentTeam team : new ArrayList<>(teams)) restoreTeam(team, true);
        teams.clear();
        partialTeams.clear();
        invites.clear();
        for (UUID uid : new HashSet<>(spectators)) { Player p = Bukkit.getPlayer(uid); if (p != null) removeSpectator(p); }
        spectators.clear();
        if (timeoutTask != null) timeoutTask.cancel();
        active = false;
        registrationOpen = false;
    }

    public void leaveTournament(Player p) {
        if (!registrationOpen) { p.sendMessage("§cYou cannot leave now. The tournament has started."); return; }

        // Check full registered teams first
        TournamentTeam team = getRegisteredTeam(p);
        if (team != null) {
            team.getMembers().remove(p.getUniqueId());
            p.sendMessage("§aYou left the tournament.");
            if (team.getMembers().isEmpty()) {
                teams.remove(team);
            } else {
                for (UUID uid : team.getMembers()) {
                    Player member = Bukkit.getPlayer(uid);
                    if (member != null) member.sendMessage("§cYour teammate left the tournament. Your team has been removed.");
                }
                teams.remove(team);
            }
            return;
        }

        // Check partial teams (captain leaves → disband)
        if (partialTeams.containsKey(p.getUniqueId())) {
            TournamentTeam partial = partialTeams.remove(p.getUniqueId());
            p.sendMessage("§aYou disbanded your team.");
            for (UUID uid : partial.getMembers()) {
                if (uid.equals(p.getUniqueId())) continue;
                Player member = Bukkit.getPlayer(uid);
                if (member != null) member.sendMessage("§cThe team captain left. Your partial team was disbanded.");
            }
            return;
        }

        // Check if player is in someone else's partial team
        for (Map.Entry<UUID, TournamentTeam> entry : new HashMap<>(partialTeams).entrySet()) {
            if (entry.getValue().contains(p)) {
                entry.getValue().getMembers().remove(p.getUniqueId());
                p.sendMessage("§aYou left the team.");
                Player captain = Bukkit.getPlayer(entry.getKey());
                if (captain != null) captain.sendMessage("§c" + p.getName() + " §cleft your team. (" + entry.getValue().getMembers().size() + "/" + teamSize + ")");
                return;
            }
        }
        p.sendMessage("§cYou are not in a team.");
    }

    // ── Brackets ──────────────────────────────────────────────────────────────

    public void startBrackets() {
        // Flush any partial (incomplete) teams
        if (!partialTeams.isEmpty()) {
            int removed = partialTeams.size();
            partialTeams.clear();
            Bukkit.broadcastMessage("§e§lTOURNAMENT §8» §7Removed §c" + removed + " §7incomplete team(s).");
        }
        teams.removeIf(team -> team.getMembers().size() != teamSize);

        if (teams.size() < 2) {
            Bukkit.broadcastMessage("§c§lTOURNAMENT §8» §cCancelled. Not enough registered teams (need ≥ 2).");
            active = false;
            registrationOpen = false;
            return;
        }

        registrationOpen = false;
        Collections.shuffle(teams);

        String modeStr = getModeString();
        Bukkit.broadcastMessage("§6§lTOURNAMENT §8» §e" + modeStr + " Brackets generated — §f" + teams.size() + " teams!");
        Bukkit.broadcastMessage("§6§lTOURNAMENT §8» §7Matches starting in §e5 §7seconds…");

        new BukkitRunnable() {
            @Override public void run() { generateRoundMatches(); fillArenas(); }
        }.runTaskLater(plugin, 100L);
    }

    // ── Team formation ────────────────────────────────────────────────────────

    public void requestTeam(Player sender, Player target) {
        if (!registrationOpen) { sender.sendMessage("§cTournament registration is closed."); return; }
        if (getTeam(sender) != null) { sender.sendMessage("§cYou are already registered in a team."); return; }

        // 1v1: simple solo join
        if (teamSize == 1) {
            if (target != null) { sender.sendMessage("§cThis is a 1v1 tournament. Use §e/t join §cwith no arguments."); return; }
            createSoloTeam(sender);
            return;
        }

        // Multi-player modes
        if (target == null) {
            // Player is creating a new team slot (becomes captain)
            // Check if they're already in a partial team
            for (TournamentTeam partial : partialTeams.values()) {
                if (partial.contains(sender)) { sender.sendMessage("§cYou are already in a team. Ask your captain."); return; }
            }
            TournamentTeam partial = new TournamentTeam(sender.getUniqueId());
            partialTeams.put(sender.getUniqueId(), partial);
            sender.sendMessage("§a§lTEAM CREATED §8» §7You need §f" + (teamSize - 1) + " more member(s).");
            sender.sendMessage("§7Share: §e/tournament join " + sender.getName());
            return;
        }

        // Join target's open partial team
        TournamentTeam captainTeam = partialTeams.get(target.getUniqueId());
        if (captainTeam != null) {
            if (captainTeam.getMembers().size() >= teamSize) {
                sender.sendMessage("§c" + target.getName() + "'s team is already full.");
                return;
            }
            captainTeam.addMember(sender.getUniqueId());
            int current = captainTeam.getMembers().size();
            sender.sendMessage("§a§lJOINED §8» §7You joined §f" + target.getName() + "§7's team! (" + current + "/" + teamSize + ")");
            Player captain = Bukkit.getPlayer(target.getUniqueId());
            if (captain != null) captain.sendMessage("§a§lTEAM §8» §f" + sender.getName() + " §7joined! (" + current + "/" + teamSize + ")");
            // Notify other members
            for (UUID uid : captainTeam.getMembers()) {
                if (uid.equals(sender.getUniqueId()) || uid.equals(target.getUniqueId())) continue;
                Player member = Bukkit.getPlayer(uid);
                if (member != null) member.sendMessage("§7§o" + sender.getName() + " joined your team! (" + current + "/" + teamSize + ")");
            }
            // Team is full — register it
            if (current >= teamSize) {
                teams.add(captainTeam);
                partialTeams.remove(target.getUniqueId());
                for (UUID uid : captainTeam.getMembers()) {
                    Player p = Bukkit.getPlayer(uid);
                    if (p != null) p.sendMessage("§a§l✔ TEAM REGISTERED §8» §7Your §e" + getModeString() + " §7team is full and registered!");
                }
            }
            return;
        }

        // 2v2 legacy invite system (mutual invite)
        if (teamSize == 2) {
            if (sender.getUniqueId().equals(target.getUniqueId())) { sender.sendMessage("§cYou cannot invite yourself."); return; }
            if (getTeam(target) != null) { sender.sendMessage("§c" + target.getName() + " is already in a team."); return; }
            if (invites.containsKey(target.getUniqueId()) && invites.get(target.getUniqueId()).equals(sender.getUniqueId())) {
                createDuoTeam(target, sender);
                invites.remove(target.getUniqueId());
                return;
            }
            invites.put(sender.getUniqueId(), target.getUniqueId());
            sender.sendMessage("§e§lTOURNAMENT §8» §7Invite sent to §f" + target.getName());
            target.sendMessage("§e§lTOURNAMENT §8» §f" + sender.getName() + " §7invited you. Type §e/t join " + sender.getName() + " §7to accept.");
            return;
        }

        // 3v3+: target has no open team — suggest they create one first
        sender.sendMessage("§c" + target.getName() + " has no open team slot. Ask them to do §e/tournament join §cfirst to create one.");
    }

    private void createSoloTeam(Player p) {
        TournamentTeam team = new TournamentTeam(p.getUniqueId());
        teams.add(team);
        p.sendMessage("§a§l✔ REGISTERED §8» §7You are in the §e1v1 §7tournament! (" + teams.size() + " registered)");
    }

    public void createDuoTeam(Player p1, Player p2) {
        TournamentTeam team = new TournamentTeam(p1.getUniqueId());
        team.addMember(p2.getUniqueId());
        teams.add(team);
        p1.sendMessage("§a§l✔ TEAM REGISTERED §8» §7Duo with §f" + p2.getName() + "§7! (" + teams.size() + " teams)");
        p2.sendMessage("§a§l✔ TEAM REGISTERED §8» §7Duo with §f" + p1.getName() + "§7! (" + teams.size() + " teams)");
    }

    // ── Match logic ───────────────────────────────────────────────────────────

    private void generateRoundMatches() {
        matchQueue.clear();
        int activeTeams = teams.size();
        boolean isBO3 = activeTeams <= 4;
        for (int i = 0; i < activeTeams; i += 2) {
            if (i + 1 < activeTeams) {
                matchQueue.add(new TournamentMatch(teams.get(i), teams.get(i + 1), isBO3));
            } else {
                teams.get(i).sendMessage("§a§lTOURNAMENT §8» §7Your team has a §eBYE §7this round.");
            }
        }
    }

    public void fillArenas() {
        if (matchQueue.isEmpty() && activeMatches.isEmpty()) {
            if (teams.size() <= 1) {
                endTournament(teams.isEmpty() ? null : teams.get(0));
            } else {
                Bukkit.broadcastMessage("§6§lTOURNAMENT §8» §eRound complete! §f" + teams.size() + " §7teams remaining.");
                new BukkitRunnable() {
                    @Override public void run() { generateRoundMatches(); fillArenas(); }
                }.runTaskLater(plugin, 60L);
            }
            return;
        }
        Iterator<String> arenaIt = arenaCache.keySet().iterator();
        while (arenaIt.hasNext() && !matchQueue.isEmpty()) {
            String arena = arenaIt.next();
            if (!busyArenas.contains(arena)) startMatch(matchQueue.poll(), arena);
        }
    }

    private void startMatch(TournamentMatch match, String arena) {
        Location[] locs = arenaCache.get(arena);
        if (locs == null || locs[0] == null || locs[1] == null) {
            plugin.getLogger().warning("Arena " + arena + " missing spawn points! Skipping.");
            return;
        }
        busyArenas.add(arena);
        activeMatches.put(match.getTeamA(), match);
        activeMatches.put(match.getTeamB(), match);
        match.setArenaName(arena);
        String format = match.isBO3() ? " §c(Best of 3)" : " §7(Best of 1)";
        String msg = "§6§lMATCH §8» §e" + match.getTeamA().getName() + " §7vs §e" + match.getTeamB().getName() + format;
        if (teams.size() <= 4) {
            Bukkit.broadcastMessage(msg);
        } else {
            match.getTeamA().sendMessage(msg);
            match.getTeamB().sendMessage(msg);
        }
        prepareTeam(match.getTeamA(), locs[0]);
        prepareTeam(match.getTeamB(), locs[1]);
        match.start();
    }

    private void resolveStalledMatch(TournamentMatch match) {
        if (!activeMatches.containsValue(match)) return;
        Bukkit.broadcastMessage("§c§lTOURNAMENT §8» §7Match exceeded 10-minute limit. Forcing resolution by health.");
        double healthA = getTeamHealth(match.getTeamA());
        double healthB = getTeamHealth(match.getTeamB());
        TournamentTeam winner = healthA >= healthB ? match.getTeamA() : match.getTeamB();
        TournamentTeam loser  = healthA >= healthB ? match.getTeamB() : match.getTeamA();
        handleWin(winner, loser);
    }

    private double getTeamHealth(TournamentTeam team) {
        double hp = 0;
        for (UUID id : team.getMembers()) {
            Player p = Bukkit.getPlayer(id);
            if (p != null && p.isOnline() && !isSpectator(p)) hp += p.getHealth();
        }
        return hp;
    }

    public void handleWin(TournamentTeam winner, TournamentTeam loser) {
        TournamentMatch match = activeMatches.get(winner);
        if (match == null) return;
        if (match.isBO3()) {
            int winnerScore = match.addWin(winner);
            int loserScore  = match.getWins().getOrDefault(loser, 0);
            winner.sendMessage("§a§lROUND WON! §7Score: §a" + winnerScore + " §7- §c" + loserScore);
            loser.sendMessage("§c§lROUND LOST! §7Score: §a" + winnerScore + " §7- §c" + loserScore);
            if (winnerScore < 2) {
                new BukkitRunnable() {
                    @Override public void run() {
                        String arena = match.getArenaName();
                        Location[] locs = arenaCache.get(arena);
                        prepareTeam(winner, locs[0]);
                        prepareTeam(loser,  locs[1]);
                        winner.sendMessage("§e§lNEXT ROUND §8» §7Fight!");
                        loser.sendMessage("§e§lNEXT ROUND §8» §7Fight!");
                    }
                }.runTaskLater(plugin, 100L);
                return;
            }
        }
        Bukkit.broadcastMessage("§e§lTOURNAMENT §8» §a" + winner.getName() + " §7eliminated §c" + loser.getName());
        activeMatches.remove(winner);
        activeMatches.remove(loser);
        busyArenas.remove(match.getArenaName());
        teams.remove(loser);
        restoreTeam(winner, true);
        restoreTeam(loser, false);
        for (UUID uuid : loser.getMembers()) {
            Player p = Bukkit.getPlayer(uuid);
            if (p != null) { spectators.add(p.getUniqueId()); p.setGameMode(GameMode.SPECTATOR); }
        }
        winner.sendMessage("§a§lVICTORY §8» §7You advance to the next round!");
        new BukkitRunnable() {
            @Override public void run() { fillArenas(); }
        }.runTaskLater(plugin, 40L);
    }

    private void endTournament(TournamentTeam winner) {
        active = false;
        registrationOpen = false;
        if (timeoutTask != null) timeoutTask.cancel();

        if (winner != null) {
            Bukkit.broadcastMessage("§8§m                                                  ");
            Bukkit.broadcastMessage("        §6§l✦  TOURNAMENT CHAMPIONS  ✦");
            Bukkit.broadcastMessage("          §e§l" + winner.getName().toUpperCase());
            Bukkit.broadcastMessage(" ");
            // Dispatch winner prizes
            List<String> prizeLines = resolvePrizeLines(activePrizeKey, teamSize);
            Bukkit.broadcastMessage("  §7First Place Prizes:");
            for (String line : prizeLines) Bukkit.broadcastMessage("  " + line);
            Bukkit.broadcastMessage("§8§m                                                  ");
            // Announce to members
            for (UUID uid : winner.getMembers()) {
                Player p = Bukkit.getPlayer(uid);
                if (p != null) {
                    p.playSound(p.getLocation(), Sound.ENDERDRAGON_DEATH, 1f, 1.2f);
                    p.sendMessage("§6§l✦ CHAMPION §8» §7Congratulations! Staff will process your prize soon.");
                }
            }
            for (Player p : Bukkit.getOnlinePlayers()) p.playSound(p.getLocation(), Sound.FIREWORK_LAUNCH, 1f, 1f);
        }

        for (TournamentTeam team : new ArrayList<>(teams)) restoreTeam(team, true);
        teams.clear();
        for (UUID uid : new HashSet<>(spectators)) { Player p = Bukkit.getPlayer(uid); if (p != null) removeSpectator(p); }
        spectators.clear();
        activeMatches.clear();
        busyArenas.clear();
        matchQueue.clear();
        partialTeams.clear();
        invites.clear();
        savedInventory.clear();
        savedArmor.clear();
    }

    // ── Team prep / restore ───────────────────────────────────────────────────

    private void prepareTeam(TournamentTeam team, Location loc) {
        for (UUID uuid : team.getMembers()) {
            Player p = Bukkit.getPlayer(uuid);
            if (p == null) continue;
            if (!savedInventory.containsKey(uuid)) {
                ItemStack[] contents = p.getInventory().getContents();
                ItemStack[] armor    = p.getInventory().getArmorContents();
                savedInventory.put(uuid, contents);
                savedArmor.put(uuid, armor);
                plugin.getConfig().set("backups." + uuid + ".inv",   contents);
                plugin.getConfig().set("backups." + uuid + ".armor", armor);
                plugin.saveConfig();
            }
            p.setGameMode(GameMode.SURVIVAL);
            p.setHealth(p.getMaxHealth());
            p.setFoodLevel(20);
            p.setFireTicks(0);
            for (PotionEffect effect : p.getActivePotionEffects()) p.removePotionEffect(effect.getType());
            p.teleport(loc);
            applyGappleKit(p);
        }
    }

    private void restoreTeam(TournamentTeam team, boolean teleportToSpawn) {
        Location spawn = plugin.getSpawnManager().getSpawn();
        for (UUID uuid : team.getMembers()) {
            Player p = Bukkit.getPlayer(uuid);
            if (p == null) continue;
            p.getInventory().clear();
            p.getInventory().setArmorContents(null);
            for (PotionEffect effect : p.getActivePotionEffects()) p.removePotionEffect(effect.getType());
            if (teleportToSpawn) { p.teleport(spawn); p.setGameMode(GameMode.SURVIVAL); }
            if (savedInventory.containsKey(uuid)) {
                p.getInventory().setContents(savedInventory.remove(uuid));
                p.getInventory().setArmorContents(savedArmor.remove(uuid));
                plugin.getConfig().set("backups." + uuid, null);
                plugin.saveConfig();
            }
            p.setHealth(p.getMaxHealth());
            p.setFireTicks(0);
        }
    }

    public void restoreFromBackup(Player target, org.bukkit.command.CommandSender sender) {
        String path = "backups." + target.getUniqueId();
        if (!plugin.getConfig().contains(path)) { sender.sendMessage("§c§lERROR §8» §7No backup found for " + target.getName()); return; }
        try {
            List<?> invList   = plugin.getConfig().getList(path + ".inv");
            List<?> armorList = plugin.getConfig().getList(path + ".armor");
            if (invList   != null) target.getInventory().setContents(invList.toArray(new ItemStack[0]));
            if (armorList != null) target.getInventory().setArmorContents(armorList.toArray(new ItemStack[0]));
            plugin.getConfig().set(path, null);
            plugin.saveConfig();
            target.sendMessage("§a§lTOURNAMENT §8» §7Your inventory was restored from backup.");
            sender.sendMessage("§a§lSUCCESS §8» §7Restored inventory for " + target.getName());
        } catch (Exception e) {
            sender.sendMessage("§c§lERROR §8» §7Failed to parse backup data.");
        }
    }

    // ── Kit ───────────────────────────────────────────────────────────────────

    private void applyGappleKit(Player p) {
        PlayerInventory inv = p.getInventory();
        inv.clear();
        inv.setHelmet(makeItem(Material.DIAMOND_HELMET,     "§b§lTournament Helm",  Enchantment.PROTECTION_ENVIRONMENTAL, 2, Enchantment.DURABILITY, 3));
        inv.setChestplate(makeItem(Material.DIAMOND_CHESTPLATE, "§b§lTournament Chest", Enchantment.PROTECTION_ENVIRONMENTAL, 2, Enchantment.DURABILITY, 3));
        inv.setLeggings(makeItem(Material.DIAMOND_LEGGINGS,  "§b§lTournament Legs",  Enchantment.PROTECTION_ENVIRONMENTAL, 2, Enchantment.DURABILITY, 3));
        inv.setBoots(makeItem(Material.DIAMOND_BOOTS,       "§b§lTournament Boots", Enchantment.PROTECTION_ENVIRONMENTAL, 2, Enchantment.DURABILITY, 3, Enchantment.PROTECTION_FALL, 4));
        inv.setItem(0, makeItem(Material.DIAMOND_SWORD, "§b§lTournament Sword", Enchantment.DAMAGE_ALL, 3, Enchantment.DURABILITY, 3, Enchantment.FIRE_ASPECT, 2));
        inv.setItem(1, new ItemStack(Material.GOLDEN_APPLE, 32));
        inv.setItem(2, new ItemStack(Material.BOW));
        inv.setItem(3, new ItemStack(Material.FISHING_ROD, 1));
        ItemStack egapple = new ItemStack(Material.GOLDEN_APPLE, 16);
        egapple.setDurability((short) 1);
        inv.setItem(7, egapple);
        inv.setItem(8, new ItemStack(Material.ARROW, 64));
        p.updateInventory();
    }

    private ItemStack makeItem(Material mat, String name, Object... enchants) {
        ItemStack item = new ItemStack(mat);
        org.bukkit.inventory.meta.ItemMeta meta = item.getItemMeta();
        meta.setDisplayName(name);
        item.setItemMeta(meta);
        for (int i = 0; i < enchants.length; i += 2) {
            if (i + 1 < enchants.length) item.addUnsafeEnchantment((Enchantment) enchants[i], (int) enchants[i + 1]);
        }
        return item;
    }

    // ── Spectator ─────────────────────────────────────────────────────────────

    public void setSpectator(Player p) {
        if (!active) { p.sendMessage("§cNo tournament is running."); return; }
        spectators.add(p.getUniqueId());
        p.setGameMode(GameMode.SPECTATOR);
        if (activeMatches.isEmpty()) { p.sendMessage("§cNo matches currently running."); return; }
        TournamentMatch match = activeMatches.values().iterator().next();
        Location[] locs = arenaCache.get(match.getArenaName());
        if (locs != null && locs[0] != null) p.teleport(locs[0].clone().add(0, 5, 0));
        p.sendMessage("§b§lSPECTATOR §8» §7Watching " + match.getTeamA().getName() + " vs " + match.getTeamB().getName());
    }

    public void removeSpectator(Player p) {
        if (spectators.remove(p.getUniqueId())) {
            p.setGameMode(GameMode.SURVIVAL);
            p.teleport(plugin.getSpawnManager().getSpawn());
            p.setFireTicks(0);
            for (PotionEffect effect : p.getActivePotionEffects()) p.removePotionEffect(effect.getType());
            p.sendMessage("§aYou are no longer spectating.");
        }
    }

    public void clearInvites(Player p) {
        invites.remove(p.getUniqueId());
        invites.values().removeIf(uuid -> uuid.equals(p.getUniqueId()));
    }

    // ── Status / info ─────────────────────────────────────────────────────────

    public void sendStatus(Player p) {
        if (!active) { p.sendMessage("§cNo tournament is currently active."); return; }
        p.sendMessage("§8§m                                          ");
        p.sendMessage("  §6§lTOURNAMENT STATUS");
        p.sendMessage("  §7Mode: §e" + getModeString() + "  §8|  §7State: " + (registrationOpen ? "§aRegistration Open" : "§eIn Progress"));
        p.sendMessage("  §7Prize Pool: §f" + activePrizeKey + "  §8|  §7Teams: §f" + teams.size() + "  §8|  §7Partial: §f" + partialTeams.size());
        if (registrationOpen && teamSize > 1) {
            p.sendMessage("  §7Active partial teams:");
            for (Map.Entry<UUID, TournamentTeam> entry : partialTeams.entrySet()) {
                Player captain = Bukkit.getPlayer(entry.getKey());
                String name = captain != null ? captain.getName() : entry.getKey().toString().substring(0, 8);
                p.sendMessage("  §8» §f" + name + "'s team §8(" + entry.getValue().getMembers().size() + "/" + teamSize + ")");
            }
        }
        if (!activeMatches.isEmpty()) {
            p.sendMessage("  §7Active Matches §8(" + (activeMatches.size() / 2) + ")§7:");
            Set<TournamentMatch> seen = new HashSet<>(activeMatches.values());
            int count = 0;
            for (TournamentMatch m : seen) {
                if (count++ > 5) { p.sendMessage("  §8... and " + (seen.size() - 5) + " more."); break; }
                String score = m.isBO3() ? " §8[§a" + m.getWins().getOrDefault(m.getTeamA(), 0) + "§7-§c" + m.getWins().getOrDefault(m.getTeamB(), 0) + "§8]" : "";
                p.sendMessage("  §8» §e" + m.getTeamA().getName() + " §7vs §e" + m.getTeamB().getName() + score + " §8(" + m.getArenaName() + ")");
            }
        } else if (!registrationOpen) {
            p.sendMessage("  §7Waiting for available arenas…");
        }
        p.sendMessage("§8§m                                          ");
    }

    public void sendTeamList(Player p) {
        if (teams.isEmpty() && partialTeams.isEmpty()) { p.sendMessage("§cNo teams registered."); return; }
        p.sendMessage("§6§lREGISTERED TEAMS §8(" + teams.size() + "§8):");
        StringBuilder sb = new StringBuilder();
        for (TournamentTeam team : teams) {
            if (sb.length() > 0) sb.append("§7, ");
            sb.append("§f").append(team.getName());
        }
        if (sb.length() > 0) p.sendMessage(sb.toString());
        if (!partialTeams.isEmpty()) {
            p.sendMessage("§7Partial teams §8(" + partialTeams.size() + "§8):");
            for (Map.Entry<UUID, TournamentTeam> entry : partialTeams.entrySet()) {
                Player captain = Bukkit.getPlayer(entry.getKey());
                String name = captain != null ? captain.getName() : "?";
                p.sendMessage("  §8» §7" + name + " §8(" + entry.getValue().getMembers().size() + "/" + teamSize + ")");
            }
        }
    }

    // ── Queries ───────────────────────────────────────────────────────────────

    public boolean isFighting(Player p) { return activeMatches.containsKey(getTeam(p)); }
    public TournamentMatch getMatch(Player p) { return activeMatches.get(getTeam(p)); }

    /** Returns the raw activeMatches map (teams → match). GUIs use this. */
    public Map<TournamentTeam, TournamentMatch> getActiveMatches() { return activeMatches; }

    /** Returns arena location pair, or null if unknown. */
    public Location[] getArenaLocations(String arenaName) {
        if (arenaName == null) return null;
        return arenaCache.get(arenaName.toLowerCase());
    }

    /** Returns a copy of the arenaCache for the Arena CRUD GUI. */
    public Map<String, Location[]> getArenaCache() { return Collections.unmodifiableMap(arenaCache); }

    /** Whether a named arena is currently hosting an active match. */
    public boolean isArenaBusy(String name) { return name != null && busyArenas.contains(name.toLowerCase()); }

    /**
     * Teleports a player to spectate a specific match.
     * Handles adding them as a tournament spectator and positioning above the arena.
     */
    public void setSpectatorAtMatch(Player p, TournamentMatch match) {
        spectators.add(p.getUniqueId());
        p.setGameMode(GameMode.SPECTATOR);
        Location[] locs = arenaCache.get(match.getArenaName());
        if (locs != null && locs[0] != null) {
            // Midpoint between the two spawn locations, raised 5 blocks
            double midX = (locs[0].getX() + locs[1].getX()) / 2;
            double midY = Math.max(locs[0].getY(), locs[1].getY()) + 5;
            double midZ = (locs[0].getZ() + locs[1].getZ()) / 2;
            p.teleport(new Location(locs[0].getWorld(), midX, midY, midZ));
        }
    }

    /** Returns any team (registered or partial) the player is part of. */
    public TournamentTeam getTeam(Player p) {
        for (TournamentTeam t : teams) if (t.contains(p)) return t;
        for (TournamentTeam t : partialTeams.values()) if (t.contains(p)) return t;
        return null;
    }

    /** Returns only fully-registered teams the player is part of. */
    public TournamentTeam getRegisteredTeam(Player p) {
        for (TournamentTeam t : teams) if (t.contains(p)) return t;
        return null;
    }

    public boolean isSpectator(Player p) { return spectators.contains(p.getUniqueId()); }
    public boolean isCommandBlocked(String cmd) { return blockedCommands.contains(cmd.toLowerCase()); }
    public String getActivePrizeKey() { return activePrizeKey; }
    public boolean isActive() { return active; }

    public List<String> getPrizeKeys() {
        ConfigurationSection sec = plugin.getConfig().getConfigurationSection("tournament.prizes");
        if (sec == null) return Collections.singletonList("default");
        return new ArrayList<>(sec.getKeys(false));
    }

    // ── Internals ─────────────────────────────────────────────────────────────

    private void loadBlockedCommands() {
        blockedCommands.addAll(Arrays.asList(
                "/spawn", "/home", "/tpa", "/tpaccept", "/tpdeny", "/clan", "/c", "/f", "/warp", "/koth",
                "/w", "/ec", "/enderchest", "/pv", "/playervault", "/vault", "/fix", "/repair", "/outpost",
                "/ah", "/auction", "/shop", "/trade", "/fly", "/feed", "/heal"
        ));
    }

    private List<String> resolvePrizeLines(String prizeKey, int teamSize) {
        String base = "tournament.prizes." + prizeKey;
        List<String> lines = plugin.getConfig().getStringList(base + ".lines");
        if (!lines.isEmpty()) return lines;

        // Built-in fallback prizes by team size
        switch (teamSize) {
            case 1:
                return Arrays.asList(
                        "§6§l1st §7§l» §a$30 PayPal",
                        "§7§l2nd §7§l» §a$20 Store Credit",
                        "§7§l3rd §7§l» §a$10 Store Credit"
                );
            case 2:
                return Arrays.asList(
                        "§6§l1st §7§l» §a$30 PayPal §8(§7$15 per player§8)",
                        "§7§l2nd §7§l» §a$30 Store Credit §8(§7$15 per player§8)",
                        "§7§l3rd §7§l» §a$20 Store Credit §8(§7$10 per player§8)"
                );
            case 3:
                return Arrays.asList(
                        "§6§l1st §7§l» §a$45 Store Credit §8(§7$15/player§8)",
                        "§7§l2nd §7§l» §a$30 Store Credit §8(§7$10/player§8)",
                        "§7§l3rd §7§l» §a$15 Store Credit §8(§7$5/player§8)"
                );
            case 4:
                return Arrays.asList(
                        "§6§l1st §7§l» §a$60 Store Credit §8(§7$15/player§8)",
                        "§7§l2nd §7§l» §a$40 Store Credit §8(§7$10/player§8)",
                        "§7§l3rd §7§l» §a$20 Store Credit §8(§7$5/player§8)"
                );
            case 5:
                return Arrays.asList(
                        "§6§l1st §7§l» §a$75 Store Credit §8(§7$15/player§8)",
                        "§7§l2nd §7§l» §a$50 Store Credit §8(§7$10/player§8)",
                        "§7§l3rd §7§l» §a$25 Store Credit §8(§7$5/player§8)"
                );
            case 10:
                return Arrays.asList(
                        "§6§l1st §7§l» §a$150 Store Credit §8(§7$15/player§8)",
                        "§7§l2nd §7§l» §a$100 Store Credit §8(§7$10/player§8)",
                        "§7§l3rd §7§l» §a$50 Store Credit §8(§7$5/player§8)"
                );
            default:
                return Arrays.asList("§7Prizes TBD by staff.");
        }
    }

    private static int clampTeamSize(int size) {
        if (size <= 1) return 1;
        if (size == 10) return 10;
        return Math.max(2, Math.min(5, size));
    }
}
