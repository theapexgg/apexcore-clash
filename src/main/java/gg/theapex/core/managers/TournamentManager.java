package gg.theapex.core.managers;

import gg.theapex.core.ApexCore;
import gg.theapex.core.tournament.TournamentMatch;
import gg.theapex.core.tournament.TournamentTeam;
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
import java.util.*;

public class TournamentManager {

    private final ApexCore plugin;

    // --- State ---
    private boolean active = false;
    private boolean registrationOpen = false;
    private boolean is1v1Mode = false; // NEW: Track tournament mode

    // --- Data Structures ---
    private final List<TournamentTeam> teams = new ArrayList<>();
    private final Set<UUID> spectators = new HashSet<>();
    private final Map<UUID, UUID> invites = new HashMap<>(); // Inviter -> Target

    // --- Multi-Arena Logic ---
    private final List<String> arenaNames = new ArrayList<>(); // Loaded from config
    private final Set<String> busyArenas = new HashSet<>(); // Arenas currently in use
    private final Map<TournamentTeam, TournamentMatch> activeMatches = new HashMap<>(); // Team -> Match map
    private final Queue<TournamentMatch> matchQueue = new LinkedList<>();

    // --- Inventory Snapshots ---
    private final Map<UUID, ItemStack[]> savedInventory = new HashMap<>();
    private final Map<UUID, ItemStack[]> savedArmor = new HashMap<>();

    private final List<String> blockedCommands = new ArrayList<>();

    public TournamentManager(ApexCore plugin) {
        this.plugin = plugin;
        loadBlockedCommands();
        loadArenas();
    }

    public void loadArenas() {
        arenaNames.clear();
        ConfigurationSection section = plugin.getConfig().getConfigurationSection("tournament.arenas");
        if (section != null) {
            arenaNames.addAll(section.getKeys(false));
            plugin.getLogger().info("[Tournament] Loaded " + arenaNames.size() + " arenas.");
        } else {
            plugin.getLogger().warning("[Tournament] No arenas found in config!");
        }
    }

    public boolean isRegistrationOpen() {
        return registrationOpen;
    }

    // =============================================================================
    // CORE COMMANDS
    // =============================================================================

    /**
     * Starts the registration phase.
     * @param mode1v1 true for 1v1, false for 2v2
     */
    public void hostTournament(boolean mode1v1) {
        if (active) return;

        this.active = true;
        this.registrationOpen = true;
        this.is1v1Mode = mode1v1;
        this.teams.clear();
        this.spectators.clear();
        this.matchQueue.clear();
        this.activeMatches.clear();
        this.busyArenas.clear();
        this.savedInventory.clear();
        this.savedArmor.clear();

        loadArenas(); // Ensure arenas are fresh

        String modeStr = is1v1Mode ? "1v1" : "2v2";
        String prizeMsg = is1v1Mode
                ? "§61st Place: §a$30 PayPal\n§62nd Place: §a$20 Buycraft\n§63rd Place: §a$10 Buycraft"
                : "§61st Place: §a$30 PayPal §7($15 each)\n§62nd Place: §a$30 Buycraft §7($15 each)\n§63rd Place: §a$20 Buycraft §7($10 each)";

        Bukkit.broadcastMessage("§8§m");
        Bukkit.broadcastMessage("§6§l" + modeStr.toUpperCase() + " TOURNAMENT is starting!");
        Bukkit.broadcastMessage(" ");
        Bukkit.broadcastMessage("§e§lPRIZES:");
        Bukkit.broadcastMessage(prizeMsg);
        Bukkit.broadcastMessage(" ");

        if (is1v1Mode) {
            Bukkit.broadcastMessage("§7Type §e/tournament join §7to register!");
        } else {
            Bukkit.broadcastMessage("§7Type §e/tournament join <player> §7to invite a teammate!");
        }
        Bukkit.broadcastMessage("§8§m");
    }

    // Overload for backward compatibility (defaults to 2v2)
    public void hostTournament() {
        hostTournament(false);
    }

    public boolean is1v1Mode() {
        return is1v1Mode;
    }

    public void cancelTournament() {
        if (!active) {
            Bukkit.broadcastMessage("§c§lTOURNAMENT §8» §cForce cancel failed (Not active).");
            return;
        }

        Bukkit.broadcastMessage("§c§lTOURNAMENT §8» §cCancelled by staff");

        // 1. Clear matches
        activeMatches.clear();
        busyArenas.clear();
        matchQueue.clear();

        // 2. Restore all teams
        // Create a copy to avoid ConcurrentModificationException if we modify the list inside restore
        List<TournamentTeam> allTeams = new ArrayList<>(teams);
        for (TournamentTeam team : allTeams) {
            restoreTeam(team);
        }
        teams.clear();
        invites.clear();

        // 3. Reset Spectators
        for (UUID uid : new HashSet<>(spectators)) {
            Player p = Bukkit.getPlayer(uid);
            if (p != null) removeSpectator(p);
        }
        spectators.clear();

        // 4. Reset Flags
        active = false;
        registrationOpen = false;
    }

    /**
     * Allows a player to leave during registration.
     */
    public void leaveTournament(Player p) {
        if (!registrationOpen) {
            p.sendMessage("§cYou cannot leave now. The tournament has started.");
            return;
        }

        TournamentTeam team = getTeam(p);
        if (team == null) {
            p.sendMessage("§cYou are not in a team.");
            return;
        }

        // Remove player from team
        team.getMembers().remove(p.getUniqueId());
        p.sendMessage("§aYou left the tournament.");

        if (team.getMembers().isEmpty()) {
            teams.remove(team);
        } else {
            // Notify other member
            for (UUID uid : team.getMembers()) {
                Player member = Bukkit.getPlayer(uid);
                if (member != null) member.sendMessage("§cYour teammate left the tournament. Your team has been removed.");
            }
            teams.remove(team); // Remove incomplete team
        }
    }

    /**
     * Closes registration and starts the bracket system.
     */
    public void startBrackets() {
        if (is1v1Mode) {
            // 1v1: Each team must have exactly 1 member
            teams.removeIf(team -> team.getMembers().size() != 1);
        } else {
            // 2v2: Each team must have exactly 2 members
            teams.removeIf(team -> team.getMembers().size() != 2);
        }

        if (teams.size() < 2) {
            Bukkit.broadcastMessage("§c§lTOURNAMENT §8» §cCancelled. Not enough teams.");
            active = false;
            registrationOpen = false;
            return;
        }

        registrationOpen = false;
        Collections.shuffle(teams);

        String modeStr = is1v1Mode ? "1v1" : "2v2";
        Bukkit.broadcastMessage("§6§lTOURNAMENT §8» §e" + modeStr + " Brackets generated with " + teams.size() + " teams!");
        Bukkit.broadcastMessage("§6§lTOURNAMENT §8» §7Matches starting in 5 seconds...");

        new BukkitRunnable() {
            @Override
            public void run() {
                generateRoundMatches();
                fillArenas();
            }
        }.runTaskLater(plugin, 100L);
    }

    // =============================================================================
    // TEAM LOGIC
    // =============================================================================

    public void requestTeam(Player sender, Player target) {
        if (!registrationOpen) {
            sender.sendMessage("§cTournament registration is closed.");
            return;
        }

        if (getTeam(sender) != null) {
            sender.sendMessage("§cYou are already in a team.");
            return;
        }

        // 1v1 MODE: Solo registration (target is null)
        if (is1v1Mode) {
            if (target != null) {
                sender.sendMessage("§cThis is a 1v1 tournament. Use §e/tournament join §cwith no arguments.");
                return;
            }
            createSoloTeam(sender);
            return;
        }

        // 2v2 MODE: Duo invite/accept
        if (target == null) {
            sender.sendMessage("§cUsage: /tournament join <player>");
            return;
        }

        if (sender.getUniqueId().equals(target.getUniqueId())) {
            sender.sendMessage("§cYou cannot invite yourself.");
            return;
        }

        if (getTeam(target) != null) {
            sender.sendMessage("§c" + target.getName() + " is already in a team.");
            return;
        }

        // Check for incoming invite from target
        if (invites.containsKey(target.getUniqueId()) && invites.get(target.getUniqueId()).equals(sender.getUniqueId())) {
            createDuoTeam(target, sender);
            invites.remove(target.getUniqueId());
            return;
        }

        invites.put(sender.getUniqueId(), target.getUniqueId());
        sender.sendMessage("§e§lTOURNAMENT §8» §7Invite sent to §f" + target.getName());
        target.sendMessage("§e§lTOURNAMENT §8» §f" + sender.getName() + " §7invited you. Type §e/t join " + sender.getName() + " §7to accept.");
    }

    private void createSoloTeam(Player p) {
        TournamentTeam team = new TournamentTeam(p.getUniqueId());
        teams.add(team);
        p.sendMessage("§a§lREGISTERED §8» §7You are in the tournament!");
    }

    public void createDuoTeam(Player p1, Player p2) {
        TournamentTeam team = new TournamentTeam(p1.getUniqueId());
        team.addMember(p2.getUniqueId());
        teams.add(team);
        p1.sendMessage("§a§lTEAM §8» §7Duo formed with §f" + p2.getName());
        p2.sendMessage("§a§lTEAM §8» §7Duo formed with §f" + p1.getName());
    }

    public void adminForceTeam(Player p1, Player p2) {
        createDuoTeam(p1, p2);
        Bukkit.broadcastMessage("§e§lTOURNAMENT §8» §7Admin formed team: " + p1.getName() + " & " + p2.getName());
    }

    // =============================================================================
    // MATCH LOGIC
    // =============================================================================

    private void generateRoundMatches() {
        matchQueue.clear();

        // Check active teams count
        int activeTeams = teams.size();
        boolean isBO3 = activeTeams <= 4; // Semi-Finals & Finals are BO3

        for (int i = 0; i < activeTeams; i += 2) {
            if (i + 1 < activeTeams) {
                TournamentTeam t1 = teams.get(i);
                TournamentTeam t2 = teams.get(i + 1);
                matchQueue.add(new TournamentMatch(t1, t2, isBO3));
            } else {
                // Bye Round
                TournamentTeam byeTeam = teams.get(i);
                byeTeam.sendMessage("§a§lTOURNAMENT §8» §7Your team has a BYE this round.");
            }
        }
    }

    /**
     * Tries to start matches in all empty arenas.
     */
    public void fillArenas() {
        if (matchQueue.isEmpty() && activeMatches.isEmpty()) {
            // Round Complete?
            if (teams.size() <= 1) {
                endTournament(teams.isEmpty() ? null : teams.get(0));
            } else {
                Bukkit.broadcastMessage("§6§lTOURNAMENT §8» §eRound complete! " + teams.size() + " teams remaining.");
                new BukkitRunnable() {
                    @Override public void run() {
                        generateRoundMatches();
                        fillArenas();
                    }
                }.runTaskLater(plugin, 60L);
            }
            return;
        }

        // Loop while we have matches AND free arenas
        Iterator<String> arenaIt = arenaNames.iterator();
        while (arenaIt.hasNext() && !matchQueue.isEmpty()) {
            String arena = arenaIt.next();
            if (busyArenas.contains(arena)) continue; // Arena in use

            // Found free arena, start match
            startMatch(matchQueue.poll(), arena);
        }
    }

    private void startMatch(TournamentMatch match, String arena) {
        Location pos1 = getArenaLocation(arena, "pos1");
        Location pos2 = getArenaLocation(arena, "pos2");
        if (pos1 == null || pos2 == null) {
            plugin.getLogger().warning("Arena " + arena + " is missing spawn points! Skipping.");
            return;
        }

        busyArenas.add(arena);
        activeMatches.put(match.getTeamA(), match);
        activeMatches.put(match.getTeamB(), match);
        match.setArenaName(arena);

        String format = match.isBO3() ? " §c(Best of 3)" : " §7(Best of 1)";
        String msg = "§6§lMATCH §8» §e" + match.getTeamA().getName() + " §7vs §e" + match.getTeamB().getName() + format;

        match.getTeamA().sendMessage(msg);
        match.getTeamB().sendMessage(msg);

        // Broadcast high stakes or all matches
        if (teams.size() <= 4) {
            Bukkit.broadcastMessage(msg);
        } else {
            Bukkit.broadcastMessage("§e[Match] §f" + match.getTeamA().getName() + " vs " + match.getTeamB().getName() + " started.");
        }

        prepareTeam(match.getTeamA(), pos1);
        prepareTeam(match.getTeamB(), pos2);
        match.start();
    }

    public void handleWin(TournamentTeam winner, TournamentTeam loser) {
        TournamentMatch match = activeMatches.get(winner);
        if (match == null) return;

        // --- BO3 LOGIC ---
        if (match.isBO3()) {
            int winnerScore = match.addWin(winner);
            int loserScore = match.getWins().getOrDefault(loser, 0);

            winner.sendMessage("§a§lROUND WON! §7Score: §a" + winnerScore + " §7- §c" + loserScore);
            loser.sendMessage("§c§lROUND LOST! §7Score: §a" + winnerScore + " §7- §c" + loserScore);

            if (winnerScore < 2) {
                // Continue BO3 - KEEP ARENA BUSY
                new BukkitRunnable() {
                    @Override public void run() {
                        String arena = match.getArenaName();
                        Location pos1 = getArenaLocation(arena, "pos1");
                        Location pos2 = getArenaLocation(arena, "pos2");

                        prepareTeam(winner, pos1);
                        prepareTeam(loser, pos2);

                        winner.sendMessage("§e§lNEXT ROUND §8» §7Fight!");
                        loser.sendMessage("§e§lNEXT ROUND §8» §7Fight!");
                    }
                }.runTaskLater(plugin, 100L); // 5s delay
                return;
            }
        }

        // --- MATCH DECIDED ---
        Bukkit.broadcastMessage("§e§lTOURNAMENT §8» §a" + winner.getName() + " §7eliminated §c" + loser.getName());

        // Cleanup
        activeMatches.remove(winner);
        activeMatches.remove(loser);
        busyArenas.remove(match.getArenaName()); // FREE THE ARENA

        teams.remove(loser);
        restoreTeam(loser);
        restoreTeam(winner);

        winner.sendMessage("§a§lVICTORY §8» §7You advance to the next round!");

        // Fill empty arena with next match
        new BukkitRunnable() {
            @Override public void run() {
                fillArenas();
            }
        }.runTaskLater(plugin, 40L);
    }

    private void endTournament(TournamentTeam winner) {
        active = false;
        registrationOpen = false;

        if (winner != null) {
            Bukkit.broadcastMessage("§8§m--------------------------------------------------");
            Bukkit.broadcastMessage("§6§lTOURNAMENT CHAMPIONS");
            Bukkit.broadcastMessage(" ");
            Bukkit.broadcastMessage("§e§l" + winner.getName());
            Bukkit.broadcastMessage(" ");
            Bukkit.broadcastMessage("§7Please open a ticket to claim your §a$30 PayPal§7!");
            Bukkit.broadcastMessage("§8§m--------------------------------------------------");

            for (Player p : Bukkit.getOnlinePlayers()) {
                p.playSound(p.getLocation(), Sound.LEVEL_UP, 1f, 1f);
            }
        }
    }

    // =============================================================================
    // INVENTORY & KITS
    // =============================================================================

    private void prepareTeam(TournamentTeam team, Location loc) {
        for (UUID uuid : team.getMembers()) {
            Player p = Bukkit.getPlayer(uuid);
            if (p == null) continue;

            // 1. Save Inventory (If not already saved)
            if (!savedInventory.containsKey(uuid)) {
                savedInventory.put(uuid, p.getInventory().getContents());
                savedArmor.put(uuid, p.getInventory().getArmorContents());
            }

            // 2. Reset Player
            p.setGameMode(GameMode.SURVIVAL);
            p.setHealth(p.getMaxHealth());
            p.setFoodLevel(20);
            p.setFireTicks(0);
            for (PotionEffect effect : p.getActivePotionEffects()) {
                p.removePotionEffect(effect.getType());
            }

            // 3. Teleport & Kit
            p.teleport(loc);
            applyGappleKit(p);
        }
    }

    private void restoreTeam(TournamentTeam team) {
        Location spawn = plugin.getSpawnManager().getSpawn();
        for (UUID uuid : team.getMembers()) {
            Player p = Bukkit.getPlayer(uuid);
            if (p == null) continue;

            // 1. Clear Tournament Kit
            p.getInventory().clear();
            p.getInventory().setArmorContents(null);
            p.getActivePotionEffects().clear();

            // 2. Teleport Spawn
            p.teleport(spawn);

            // 3. Restore Original Items
            if (savedInventory.containsKey(uuid)) {
                p.getInventory().setContents(savedInventory.get(uuid));
                p.getInventory().setArmorContents(savedArmor.get(uuid));
                savedInventory.remove(uuid);
                savedArmor.remove(uuid);
            }

            p.setHealth(p.getMaxHealth());
            p.setFireTicks(0);
        }
    }

    private void applyGappleKit(Player p) {
        PlayerInventory inv = p.getInventory();
        inv.clear();

        inv.setHelmet(makeItem(Material.DIAMOND_HELMET, "§b§lTournament Helm", Enchantment.PROTECTION_ENVIRONMENTAL, 2, Enchantment.DURABILITY, 3));
        inv.setChestplate(makeItem(Material.DIAMOND_CHESTPLATE, "§b§lTournament Chest", Enchantment.PROTECTION_ENVIRONMENTAL, 2, Enchantment.DURABILITY, 3));
        inv.setLeggings(makeItem(Material.DIAMOND_LEGGINGS, "§b§lTournament Legs", Enchantment.PROTECTION_ENVIRONMENTAL, 2, Enchantment.DURABILITY, 3));
        inv.setBoots(makeItem(Material.DIAMOND_BOOTS, "§b§lTournament Boots", Enchantment.PROTECTION_ENVIRONMENTAL, 2, Enchantment.DURABILITY, 3, Enchantment.PROTECTION_FALL, 4));

        inv.setItem(0, makeItem(Material.DIAMOND_SWORD, "§b§lTournament Sword", Enchantment.DAMAGE_ALL, 3, Enchantment.DURABILITY, 3, Enchantment.FIRE_ASPECT, 2));
        inv.setItem(1, new ItemStack(Material.GOLDEN_APPLE, 32));
        inv.setItem(2, new ItemStack(Material.BOW));
        inv.setItem(3, new ItemStack(Material.FISHING_ROD, 1)); // Standard 1.8 rod for consistent knockback/pull physics
        inv.setItem(7, createEnchantedGapple()); // Slot 7 keeps it accessible but not hotbar-frontloaded
        inv.setItem(8, new ItemStack(Material.ARROW, 64));

        p.updateInventory();
    }

    private ItemStack createEnchantedGapple() {
        ItemStack egapple = new ItemStack(Material.GOLDEN_APPLE, 16);
        egapple.setDurability((short) 1); // 1.8 data value for enchanted golden apple
        return egapple;
    }

    private ItemStack makeItem(Material mat, String name, Object... enchants) {
        ItemStack item = new ItemStack(mat);
        org.bukkit.inventory.meta.ItemMeta meta = item.getItemMeta();
        meta.setDisplayName(name);
        item.setItemMeta(meta);

        if (enchants.length > 0) {
            for (int i = 0; i < enchants.length; i += 2) {
                if (i + 1 < enchants.length) {
                    item.addUnsafeEnchantment((Enchantment) enchants[i], (int) enchants[i + 1]);
                }
            }
        }
        return item;
    }

    // =============================================================================
    // SPECTATOR & INFO
    // =============================================================================

    public void setSpectator(Player p) {
        if (!active) {
            p.sendMessage("§cNo tournament is running.");
            return;
        }

        if (activeMatches.isEmpty()) {
            p.sendMessage("§cNo matches currently running.");
            // Add to spectators list anyway so they can see next match
            spectators.add(p.getUniqueId());
            p.setGameMode(GameMode.SPECTATOR);
            return;
        }

        spectators.add(p.getUniqueId());
        p.setGameMode(GameMode.SPECTATOR);

        // Teleport to the first active match found
        TournamentMatch match = activeMatches.values().iterator().next();
        String arena = match.getArenaName();
        Location loc = getArenaLocation(arena, "pos1");

        if (loc != null) {
            p.teleport(loc.clone().add(0, 5, 0));
        }

        p.sendMessage("§b§lSPECTATOR §8» §7Spectating " + match.getTeamA().getName() + " vs " + match.getTeamB().getName());
    }

    public void removeSpectator(Player p) {
        if (spectators.remove(p.getUniqueId())) {
            p.setGameMode(GameMode.SURVIVAL);
            p.teleport(plugin.getSpawnManager().getSpawn());
            p.sendMessage("§aYou are no longer spectating.");
        }
    }

    public boolean isSpectator(Player p) {
        return spectators.contains(p.getUniqueId());
    }

    public void sendStatus(Player p) {
        if (!active) {
            p.sendMessage("§cNo tournament is currently active.");
            return;
        }

        p.sendMessage("§8§m--------------------------------------------------");
        p.sendMessage("§6§lTOURNAMENT STATUS");
        p.sendMessage("§7State: §f" + (registrationOpen ? "§aRegistration" : "§eIn Progress"));
        p.sendMessage("§7Teams: §f" + teams.size());
        p.sendMessage("§7Matches Running: §f" + (activeMatches.size() / 2));

        if (!activeMatches.isEmpty()) {
            p.sendMessage(" ");
            p.sendMessage("§e§lACTIVE MATCHES:");
            Set<TournamentMatch> uniqueMatches = new HashSet<>(activeMatches.values());
            int count = 0;

            for (TournamentMatch m : uniqueMatches) {
                if (count++ > 5) {
                    p.sendMessage("§7... and " + (uniqueMatches.size() - 5) + " more.");
                    break;
                }

                String score = m.isBO3() ? " [" + m.getWins().getOrDefault(m.getTeamA(), 0) + "-" + m.getWins().getOrDefault(m.getTeamB(), 0) + "]" : "";
                p.sendMessage(" §a" + m.getTeamA().getName() + " §7vs §c" + m.getTeamB().getName() + score + " §8(" + m.getArenaName() + ")");
            }
        } else {
            p.sendMessage(" ");
            p.sendMessage("§7Waiting for available arenas...");
        }
        p.sendMessage("§8§m--------------------------------------------------");
    }

    public void sendTeamList(Player p) {
        if (teams.isEmpty()) {
            p.sendMessage("§cNo teams registered.");
            return;
        }

        p.sendMessage("§6§lREGISTERED TEAMS (" + teams.size() + ")");
        StringBuilder sb = new StringBuilder();
        for (TournamentTeam team : teams) {
            if (sb.length() > 0) sb.append("§7, ");
            sb.append("§f").append(team.getName());
        }
        p.sendMessage(sb.toString());
    }

    // =============================================================================
    // HELPERS
    // =============================================================================

    public boolean isFighting(Player p) {
        return activeMatches.containsKey(getTeam(p));
    }

    // Correct method for Listener use
    public TournamentMatch getMatch(Player p) {
        return activeMatches.get(getTeam(p));
    }

    public TournamentTeam getTeam(Player p) {
        for (TournamentTeam t : teams) {
            if (t.contains(p)) return t;
        }
        return null;
    }

    public boolean isCommandBlocked(String cmd) {
        return blockedCommands.contains(cmd.toLowerCase());
    }

    private Location getArenaLocation(String arenaName, String key) {
        String path = "tournament.arenas." + arenaName + "." + key;
        String raw = plugin.getConfig().getString(path);
        if (raw == null) return null;

        try {
            String[] parts = raw.split(":");
            return new Location(
                    Bukkit.getWorld(parts[0]),
                    Double.parseDouble(parts[1]),
                    Double.parseDouble(parts[2]),
                    Double.parseDouble(parts[3]),
                    Float.parseFloat(parts[4]),
                    Float.parseFloat(parts[5])
            );
        } catch (Exception e) {
            plugin.getLogger().severe("Error parsing arena location: " + raw);
            return null;
        }
    }

    private void loadBlockedCommands() {
        blockedCommands.add("/spawn");
        blockedCommands.add("/home");
        blockedCommands.add("/tpa");
        blockedCommands.add("/tpaccept");
        blockedCommands.add("/tpdeny");
        blockedCommands.add("/clan");
        blockedCommands.add("/c");
        blockedCommands.add("/f");
        blockedCommands.add("/warp");
        blockedCommands.add("/koth");
        blockedCommands.add("/w");
        blockedCommands.add("/ec");
        blockedCommands.add("/enderchest");
        blockedCommands.add("/pv");
        blockedCommands.add("/playervault");
        blockedCommands.add("/vault");
        blockedCommands.add("/fix");
        blockedCommands.add("/repair");
        blockedCommands.add("/outpost");
        blockedCommands.add("/trash");
        blockedCommands.add("/ah");
        blockedCommands.add("/auction");
        blockedCommands.add("/shop");
        blockedCommands.add("/trade");
        blockedCommands.add("/fly");
        blockedCommands.add("/feed");
        blockedCommands.add("/heal");
    }
}
