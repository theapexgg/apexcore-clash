package gg.theapex.core.events;

import com.sk89q.worldguard.bukkit.WGBukkit;
import com.sk89q.worldguard.protection.ApplicableRegionSet;
import com.sk89q.worldguard.protection.managers.RegionManager;
import com.sk89q.worldguard.protection.regions.ProtectedRegion;
import com.sk89q.worldedit.Vector;
import gg.theapex.core.ApexCore;
import gg.theapex.core.data.Clan;
import gg.theapex.core.managers.KothHill;
import gg.theapex.core.quests.QuestType;
import gg.theapex.core.util.EventBonusLoot;
import gg.theapex.core.utils.ActionBar;
import gg.theapex.core.utils.ApexTheme;
import gg.theapex.core.utils.BroadcastUtil;
import gg.theapex.core.utils.TitleUtils;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Sound;
import org.bukkit.entity.Player;

import java.util.*;
import java.util.concurrent.ThreadLocalRandom;

public class KothEvent extends GameEvent {

    private final String regionName;
    private final int maxTime;
    private final KothType type;
    private final KothHill hill;

    // --- STANDARD KoTH State ---
    private String cappingId = null;
    private String cappingName = "None";
    private Player dominantPlayer = null;
    private Clan cappingClan = null;
    /** Seconds held on the current uninterrupted cap (resets on contest / empty / new capper). */
    private int capStreakSeconds = 0;
    /** Seconds remaining until capture by cumulative hold; {@code maxTime - currentCapperTotal}. */
    private int timer;

    // Standard KoTH time leaderboard — tracks cumulative seconds per clan/player
    private final Map<String, Integer> kothTimeHeld = new LinkedHashMap<>();
    private final Map<String, String> kothClanNames = new LinkedHashMap<>();
    private final Map<String, UUID> kothRepresentatives = new LinkedHashMap<>();

    // --- CONQUEST State (single WorldGuard capture zone) ---
    private List<String> conquestCapRegions = new ArrayList<>();
    private final Map<String, Integer> conquestPoints       = new LinkedHashMap<>();
    private final Map<String, String>  conquestFactionNames = new LinkedHashMap<>();
    private final Map<String, Long>    conquestLastOnCap    = new HashMap<>();
    private final Map<String, Integer> conquestIdleSecs     = new HashMap<>();

    // Per-cap arrays — sized to conquestCapRegions.size() on start
    private String[] capHolder;
    private String[] capHolderName;
    private int[]    capProgress;

    // Config-driven values (loaded in onStart)
    private int  conquestWinPoints        = 250;
    private int  conquestCaptureSeconds   = 30;
    private int  conquestDeathPenalty     = 5;
    private long conquestIdleGraceMs      = 5 * 60 * 1000L;
    private int  conquestIdleDeductEvery  = 60; // seconds per -1 deduction

    // Legacy fields still used by handleConquestEnd rewards path
    private Player conquestDominantPlayer = null;
    private Clan   conquestCappingClan    = null;
    public enum KothType { STANDARD, CONQUEST }
    public enum KothStatus { IDLE, ACTIVE, CONTESTED, GRACE }

    private KothStatus kothStatus = KothStatus.IDLE;
    private String prefix = "&6&lKoTH &8» &r";

    /** Human-readable name derived from the region key (underscores → spaces, title-cased). */
    private final String displayName;

    public KothEvent(ApexCore plugin, int maxTime, KothType type) {
        this(plugin, maxTime, type, KothHill.SNOW);
    }

    public KothEvent(ApexCore plugin, int maxTime, KothType type, KothHill hill) {
        super(plugin, plugin.getEventManager());
        this.type = type;
        this.hill = type == KothType.STANDARD ? (hill != null ? hill : KothHill.SNOW) : null;
        this.maxTime = maxTime;
        this.capStreakSeconds = 0;
        this.timer = maxTime;

        if (type == KothType.CONQUEST) {
            this.regionName = plugin.getKothManager().getConquestRegion();
            this.displayName = plugin.getKothManager().getConquestDisplayName();
            this.prefix = "&5&lCONQUEST &8» &r";
        } else {
            this.regionName = plugin.getKothManager().getRegionForHill(this.hill);
            this.displayName = plugin.getKothManager().getDisplayNameForHill(this.hill);
        }
    }

    public KothHill getHill() {
        return hill;
    }

    /**
     * Converts a WorldGuard region key to a clean player-facing label.
     * <pre>
     *   koth_highlands_1  → "Highlands 1"
     *   koth1_cap         → "Hill 1" (unless overridden by {@code koth.display-name})
     *   conquest_cap      → "Capture Zone"
     * </pre>
     * Strips leading {@code koth}/{@code conquest} prefixes and trailing
     * {@code _cap}/{@code _zone}/{@code _arena} suffixes, then title-cases.
     */
    public static String buildDisplayName(String regionName) {
        if (regionName == null || regionName.trim().isEmpty()) return "Hill";
        String s = regionName.toLowerCase().trim()
                .replaceAll("^(koth|conquest)[_-]?", "")
                .replaceAll("[_-]?(cap|zone|capture|arena|region)$", "")
                .replace('_', ' ')
                .replace('-', ' ')
                .trim();
        if (s.isEmpty()) {
            return regionName.toLowerCase().startsWith("conquest") ? "Capture Zone" : "Hill";
        }
        // Numeric suffix only (e.g. "1" leftover from koth1_cap)
        if (s.matches("\\d+")) {
            return (regionName.toLowerCase().startsWith("conquest") ? "Zone " : "Hill ") + s;
        }
        StringBuilder sb = new StringBuilder();
        for (String word : s.split(" ")) {
            if (!word.isEmpty()) {
                sb.append(Character.toUpperCase(word.charAt(0)));
                if (word.length() > 1) sb.append(word.substring(1));
                sb.append(' ');
            }
        }
        return sb.toString().trim();
    }

    public void forceActiveState() {
        this.kothStatus = KothStatus.ACTIVE;
        this.state = GameState.RUNNING;
    }

    @Override
    public String getName() {
        return type == KothType.CONQUEST ? "Conquest" : "KoTH";
    }

    @Override
    public void onStart() {
        this.state = GameState.RUNNING;
        resetCapData();

        if (type == KothType.CONQUEST) {
            // Single capture zone: always koth.conquest-region (KothManager), never multi-cap list
            conquestCapRegions = new ArrayList<>();
            String cap = plugin.getKothManager().getConquestRegion();
            if (cap != null && !cap.isEmpty()) {
                conquestCapRegions.add(cap);
            } else if (regionName != null && !regionName.isEmpty()) {
                conquestCapRegions.add(regionName);
            }
            conquestWinPoints       = plugin.getConfig().getInt("koth.conquest-win-points",       250);
            conquestCaptureSeconds  = plugin.getConfig().getInt("koth.conquest-capture-seconds",  30);
            conquestDeathPenalty    = plugin.getConfig().getInt("koth.conquest-death-penalty",     5);
            int graceMin            = plugin.getConfig().getInt("koth.conquest-idle-grace-minutes",5);
            conquestIdleGraceMs     = graceMin * 60 * 1000L;
            int deductRate          = plugin.getConfig().getInt("koth.conquest-idle-deduct-per-minute", 1);
            conquestIdleDeductEvery = deductRate > 0 ? (60 / deductRate) : 60;

            int caps = Math.max(1, conquestCapRegions.size());
            capHolder     = new String[caps];
            capHolderName = new String[caps];
            capProgress   = new int[caps];

            conquestPoints.clear();
            conquestFactionNames.clear();
            conquestLastOnCap.clear();
            conquestIdleSecs.clear();
            conquestDominantPlayer = null;
            conquestCappingClan    = null;

            BroadcastUtil.frame(
                "&5&lCONQUEST &8— &f" + displayName,
                "&7Hold the capture zone uncontested to score points.",
                "&8┃ &7Win at &d" + conquestWinPoints + " pts &8┃ &7Capture &d+1 &8┃ &7Death &c-" + conquestDeathPenalty,
                "&8┃ &7Rewards &8» &d#1 &7$20k + 8 Keys  &8·  &d#2 &7$10k + 4 Keys  &8·  &d#3 &7$5k + 2 Keys",
                "",
                "&eHead to the &cWarzone &eto fight for the zone!"
            );
            if (conquestCapRegions.isEmpty()) {
                BroadcastUtil.inline("&cConquest has no zone configured — admins: &f/koth setup");
            }
        } else {
            kothTimeHeld.clear();
            kothClanNames.clear();
            kothRepresentatives.clear();

            ApexTheme.announceKothStart(displayName, maxTime);
        }
    }

    @Override
    public void onStop() {
        clearZoneActionBars();
        this.state = GameState.ENDING;
        this.kothStatus = KothStatus.IDLE;

        if (type == KothType.CONQUEST) {
            handleConquestEnd(false);
        } else {
            handleStandardEnd();
        }
    }

    // ── CONQUEST END ─────────────────────────────────────────────────────────

    private void handleConquestEnd(boolean naturalEnd) {
        if (conquestPoints.isEmpty()) {
            BroadcastUtil.frame("&5&lCONQUEST ENDED", "&cNo factions scored any points.");
            return;
        }

        List<Map.Entry<String, Integer>> sorted = new ArrayList<>(conquestPoints.entrySet());
        sorted.sort((a, b) -> b.getValue() - a.getValue());

        String winnerKey  = sorted.get(0).getKey();
        String winnerName = conquestFactionNames.getOrDefault(winnerKey, "Unknown");

        StringBuilder lb = new StringBuilder();
        for (int i = 0; i < Math.min(3, sorted.size()); i++) {
            String cName = conquestFactionNames.getOrDefault(sorted.get(i).getKey(), "Unknown");
            if (i > 0) lb.append("  ");
            lb.append(cc("&8#" + (i + 1) + " &5")).append(cName).append(cc(" &8— &d")).append(sorted.get(i).getValue()).append("pts");
        }

        BroadcastUtil.frame(
            "&5&lCONQUEST OVER",
            "&6" + winnerName + " &7wins with &d" + sorted.get(0).getValue() + " points&7!",
            lb.toString()
        );

        // Tiered rewards: #1 $20k + 8 keys | #2 $10k + 4 keys | #3 $5k + 2 keys
        int[] keyAmounts   = {8, 4, 2};
        double[] deposits  = {20000, 10000, 5000};
        double[] points    = {5000, 1000, 500};
        String[] placements = {"#1", "#2", "#3"};

        for (int rank = 0; rank < Math.min(3, sorted.size()); rank++) {
            String clanKey   = sorted.get(rank).getKey();
            String clanName  = conquestFactionNames.getOrDefault(clanKey, "Unknown");

            // Resolve clan (handles both "CLAN_<id>" and "SOLO_<uuid>" keys)
            Clan clan = null;
            String resolvedKey = clanKey.startsWith("CLAN_") ? clanKey.substring(5) : clanKey;
            if (clanKey.startsWith("CLAN_")) {
                clan = plugin.getClanManager().getClanById(resolvedKey);
            }

            // Find representative player
            Player rep = (rank == 0 && conquestDominantPlayer != null && conquestDominantPlayer.isOnline())
                    ? conquestDominantPlayer : findClanRepresentative(clan);

            // Clan bank deposit (falls back to personal if no clan)
            if (clan != null) {
                clan.deposit(deposits[rank], "Conquest " + placements[rank]);
                plugin.getClanManager().addCompetitivePoints(clan, points[rank], true);
                if (rank == 0) {
                    // Record actual Conquest win for clan top/papi stats.
                    clan.addKothWin();
                }
                plugin.getClanManager().saveClan(clan);
            } else if (rep != null) {
                plugin.getEconomyManager().deposit(rep, deposits[rank]);
            }

            // Keys + progression XP to representative
            if (rep != null && rep.isOnline()) {
                for (int k = 0; k < keyAmounts[rank]; k++) {
                    plugin.getCrateManager().giveKey(rep, "conquest", 1);
                }
                if (plugin.getCompetitiveQuestManager() != null) {
                    plugin.getCompetitiveQuestManager().addProgress(rep, QuestType.PLACE_TOP_3, 1);
                }
                if (rank == 0) {
                    int xp = plugin.getConfig().getInt("progression-xp.koth-capture", 180);
                    plugin.getPlayerDataManager().addProgressionXp(rep, xp);
                    if (plugin.getCompetitiveQuestManager() != null) {
                        plugin.getCompetitiveQuestManager().addProgress(rep, QuestType.WIN_KOTH, 1);
                    }
                    EventBonusLoot.rollKothWinBonus(plugin, rep);
                }
            }

            BroadcastUtil.inline("&5" + placements[rank] + " &8— &f" + clanName
                    + " &8» &e" + keyAmounts[rank] + "x Keys &7+ &a$" + String.format("%,.0f", deposits[rank])
                    + (points[rank] > 0 ? " &7+ &6" + (int) points[rank] + " Pts" : ""));
        }

        if (plugin.getCompetitiveQuestManager() != null) {
            Set<UUID> countedParticipation = new HashSet<>();
            for (Map.Entry<String, Integer> e : conquestPoints.entrySet()) {
                if (e.getValue() <= 0) continue;
                Player part = null;
                String key = e.getKey();
                if (key.startsWith("CLAN_")) {
                    Clan c = plugin.getClanManager().getClanById(key.substring(5));
                    part = findClanRepresentative(c);
                } else if (key.startsWith("SOLO_")) {
                    try {
                        part = Bukkit.getPlayer(java.util.UUID.fromString(key.substring(5)));
                    } catch (IllegalArgumentException ignored) { }
                }
                if (part == null || !part.isOnline()) continue;
                if (!countedParticipation.add(part.getUniqueId())) continue;
                plugin.getCompetitiveQuestManager().addProgress(part, QuestType.PARTICIPATE_EVENTS, 1);
            }
        }

        // Refresh clan top cache immediately after payouts so GUI/NPCs reflect results right away.
        if (plugin.getClanTopCache() != null) {
            Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> plugin.getClanTopCache().run());
        }
    }

    // ── STANDARD KOTH END — #1 payout only; #2/#3 quest credit ──────────────

    private void handleStandardEnd() {
        if (kothTimeHeld.isEmpty()) {
            announceStandardKothEmpty();
            return;
        }

        List<Map.Entry<String, Integer>> sorted = new ArrayList<>(kothTimeHeld.entrySet());
        sorted.sort((a, b) -> b.getValue() - a.getValue());

        double deposit = plugin.getConfig().getDouble("economy.koth-win-payout", 5000.0);
        int keyCount = 3 + ThreadLocalRandom.current().nextInt(3); // 3-5 keys
        double clanPts = standardFirstClanPoints();

        announceStandardKothResults(sorted, keyCount, deposit, clanPts);

        // #1 only — money from economy.koth-win-payout, 3-5 koth keys, hill-specific clan pts
        if (!sorted.isEmpty()) {
            String clanKey  = sorted.get(0).getKey();
            UUID repUuid    = kothRepresentatives.get(clanKey);
            Player rep      = (repUuid != null) ? Bukkit.getPlayer(repUuid) : null;

            Clan clan = null;
            if (!clanKey.startsWith("SOLO_")) {
                clan = plugin.getClanManager().getClanById(clanKey);
            }
            if (rep == null || !rep.isOnline()) rep = findClanRepresentative(clan);

            if (clan != null) {
                clan.deposit(deposit, "KoTH #1");
                plugin.getClanManager().addCompetitivePoints(clan, clanPts, true);
                clan.addKothWin();
                plugin.getClanManager().saveClan(clan);
            } else if (rep != null && rep.isOnline()) {
                plugin.getEconomyManager().deposit(rep, deposit);
            } else if (clanKey.startsWith("SOLO_")) {
                try {
                    UUID soloUuid = UUID.fromString(clanKey.substring(5));
                    plugin.getLogger().info("[KoTH] Offline solo winner " + soloUuid
                            + " — queuing " + keyCount + " keys + $" + String.format("%.0f", deposit));
                } catch (IllegalArgumentException ignored) {}
            }

            if (rep != null && rep.isOnline()) {
                for (int k = 0; k < keyCount; k++) {
                    plugin.getCrateManager().giveKey(rep, "koth", 1);
                }
                if (plugin.getCompetitiveQuestManager() != null) {
                    plugin.getCompetitiveQuestManager().addProgress(rep, QuestType.PLACE_TOP_3, 1);
                    plugin.getCompetitiveQuestManager().addProgress(rep, QuestType.WIN_KOTH, 1);
                }
                int xp = plugin.getConfig().getInt("progression-xp.koth-capture", 180);
                plugin.getPlayerDataManager().addProgressionXp(rep, xp);
                EventBonusLoot.rollKothWinBonus(plugin, rep);
                TitleUtils.sendTitle(rep, cc("&6&lKOTH"), cc("&7Hill secured"), 10, 70, 15);
            } else if (clanKey.startsWith("SOLO_") && plugin.getEventManager() != null) {
                try {
                    UUID soloUuid = UUID.fromString(clanKey.substring(5));
                    plugin.getEventManager().queuePendingKeys(soloUuid, keyCount);
                } catch (IllegalArgumentException ignored) {}
            }
        }

        // #2 / #3 — PLACE_TOP_3 quest credit only (no loot)
        for (int rank = 1; rank < Math.min(3, sorted.size()); rank++) {
            String clanKey = sorted.get(rank).getKey();
            UUID repUuid   = kothRepresentatives.get(clanKey);
            Player rep     = (repUuid != null) ? Bukkit.getPlayer(repUuid) : null;
            if (rep == null || !rep.isOnline()) {
                Clan clan = !clanKey.startsWith("SOLO_") ? plugin.getClanManager().getClanById(clanKey) : null;
                rep = findClanRepresentative(clan);
            }
            if (rep != null && rep.isOnline() && plugin.getCompetitiveQuestManager() != null) {
                plugin.getCompetitiveQuestManager().addProgress(rep, QuestType.PLACE_TOP_3, 1);
            }
        }

        if (plugin.getCompetitiveQuestManager() != null) {
            Set<UUID> countedParticipation = new HashSet<>();
            for (Map.Entry<String, Integer> e : kothTimeHeld.entrySet()) {
                if (e.getValue() < 30) continue;
                String clanKey = e.getKey();
                UUID ru = kothRepresentatives.get(clanKey);
                Player part = (ru != null) ? Bukkit.getPlayer(ru) : null;
                if (part == null || !part.isOnline()) {
                    Clan c = !clanKey.startsWith("SOLO_") ? plugin.getClanManager().getClanById(clanKey) : null;
                    part = findClanRepresentative(c);
                }
                if (part == null || !part.isOnline()) continue;
                if (!countedParticipation.add(part.getUniqueId())) continue;
                plugin.getCompetitiveQuestManager().addProgress(part, QuestType.PARTICIPATE_EVENTS, 1);
            }
        }

        // Refresh clan top cache immediately after payouts so GUI/NPCs reflect results right away.
        if (plugin.getClanTopCache() != null) {
            Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> plugin.getClanTopCache().run());
        }
    }

    private void announceStandardKothEmpty() {
        ApexTheme.announceKothNoWinner(displayName);
        playStandardKothEndSound(false);
    }

    private void announceStandardKothResults(List<Map.Entry<String, Integer>> sorted,
                                             int keyCount, double deposit, double clanPts) {
        String winnerName = kothClanNames.getOrDefault(sorted.get(0).getKey(), "Unknown");
        int winnerHold = sorted.get(0).getValue();

        int count = Math.min(3, sorted.size());
        String[] standingNames = new String[count];
        int[] standingSeconds = new int[count];
        for (int i = 0; i < count; i++) {
            standingNames[i] = kothClanNames.getOrDefault(sorted.get(i).getKey(), "Unknown");
            standingSeconds[i] = sorted.get(i).getValue();
        }

        ApexTheme.announceKothCaptured(winnerName, displayName, winnerHold,
                standingNames, standingSeconds, deposit, keyCount, (int) clanPts);
        playStandardKothEndSound(true);
    }

    private double standardFirstClanPoints() {
        KothHill activeHill = hill != null ? hill : KothHill.SNOW;
        return plugin.getKothManager().getRewardsForHill(activeHill).getFirst().getClanPoints();
    }

    private void playStandardKothEndSound(boolean captured) {
        Sound sound = captured ? Sound.LEVEL_UP : Sound.NOTE_PLING;
        float pitch = captured ? 1.35f : 0.85f;
        for (Player p : Bukkit.getOnlinePlayers()) {
            p.playSound(p.getLocation(), sound, 0.9f, pitch);
        }
    }

    /** Finds any online representative player for a given clan. */
    private Player findClanRepresentative(Clan clan) {
        if (clan == null) return null;
        for (UUID member : clan.getMembers().keySet()) {
            Player mp = Bukkit.getPlayer(member);
            if (mp != null && mp.isOnline()) return mp;
        }
        return null;
    }

    @Override
    public void tick() {
        if (state != GameState.RUNNING) return;

        if (type == KothType.CONQUEST) {
            tickConquest();
        } else {
            tickStandard();
        }
    }

    // -----------------------------------------------------------------------
    // CONQUEST TICK — single WG zone, race to win-points
    // -----------------------------------------------------------------------
    private void tickConquest() {
        if (conquestCapRegions.isEmpty()) return;
        final int i = 0;
        String wgRegion = conquestCapRegions.get(i);
        if (wgRegion == null || wgRegion.isEmpty()) return;

        long now = System.currentTimeMillis();

        Set<String> zone = new HashSet<>();
        Map<String, String> resolvedNames = new HashMap<>();
        for (Player p : getPlayersInZone(wgRegion)) {
            Clan clan = plugin.getClanManager().getClanByPlayer(p);
            String key  = clan != null ? "CLAN_" + clan.getId() : "SOLO_" + p.getUniqueId();
            String name = clan != null ? clan.getName() : p.getName();
            zone.add(key);
            resolvedNames.put(key, name);
            conquestFactionNames.put(key, name);
            conquestLastOnCap.put(key, now);
        }

        if (zone.size() > 1) {
            capProgress[i] = 0;
        } else if (zone.size() == 1) {
            String holder = zone.iterator().next();
            if (!holder.equals(capHolder[i])) {
                capHolder[i]     = holder;
                capHolderName[i] = resolvedNames.getOrDefault(holder, "Unknown");
                capProgress[i]   = 0;
            }
            capProgress[i]++;
            if (capProgress[i] >= conquestCaptureSeconds) {
                conquestPoints.merge(holder, 1, Integer::sum);
                conquestFactionNames.put(holder, capHolderName[i]);
                capProgress[i] = 0;
                BroadcastUtil.inline("&5" + capHolderName[i] + " &7scored &d+1 &8— &d" + conquestPoints.get(holder)
                        + " pts &8| &7" + displayName);
            }
        }

        // Idle decay — if a faction hasn't been in the zone for > grace period, deduct points
        for (String key : new HashSet<>(conquestPoints.keySet())) {
            long lastOn  = conquestLastOnCap.getOrDefault(key, now);
            long idleMs  = now - lastOn;
            if (idleMs > conquestIdleGraceMs) {
                int sec = conquestIdleSecs.getOrDefault(key, 0) + 1;
                if (sec >= conquestIdleDeductEvery) {
                    int pts = conquestPoints.getOrDefault(key, 0);
                    if (pts > 0) {
                        conquestPoints.put(key, pts - 1);
                        sec = 0;
                    }
                }
                conquestIdleSecs.put(key, sec);
            } else {
                conquestIdleSecs.put(key, 0);
            }
        }

        // Win check
        for (Map.Entry<String, Integer> e : conquestPoints.entrySet()) {
            if (e.getValue() >= conquestWinPoints) {
                plugin.getKothManager().stopKoth();
                return;
            }
        }

        List<Player> playersInZone = getPlayersInZone(wgRegion);
        if (playersInZone.isEmpty()) return;

        List<Player> audience = getActionBarAudience(wgRegion, playersInZone);

        if (zone.size() > 1) {
            sendConquestContestedBars(audience, zone);
        } else if (zone.size() == 1) {
            String holder = zone.iterator().next();
            int pct = (capProgress[i] * 100) / Math.max(1, conquestCaptureSeconds);
            String holderName = capHolderName[i] != null ? capHolderName[i] : conquestFactionNames.getOrDefault(holder, "Unknown");
            sendConquestCapturingBars(audience, playersInZone, holder, holderName, pct);
        } else {
            sendActionBarToPlayers(audience, ApexTheme.barConquestOpen());
        }
    }

    /**
     * Called by the death listener when a player dies during an active Conquest.
     * Subtracts death-penalty points from the victim's faction, floored at 0.
     */
    public void notifyConquestDeath(Player victim) {
        if (type != KothType.CONQUEST || state != GameState.RUNNING || conquestDeathPenalty <= 0) return;
        Clan clan = plugin.getClanManager().getClanByPlayer(victim);
        String key = clan != null ? "CLAN_" + clan.getId() : "SOLO_" + victim.getUniqueId();
        if (!conquestPoints.containsKey(key)) return; // not a scoring faction yet
        int current = conquestPoints.get(key);
        if (current <= 0) return;
        int newPts = Math.max(0, current - conquestDeathPenalty);
        conquestPoints.put(key, newPts);
        String name = conquestFactionNames.getOrDefault(key, victim.getName());
        BroadcastUtil.inline("&c-" + conquestDeathPenalty + " pts &8— &f" + name + " &7(" + newPts + " pts)");
    }

    // -----------------------------------------------------------------------
    // STANDARD KOTH TICK — capture = consecutive hold
    // -----------------------------------------------------------------------
    private void tickStandard() {
        List<Player> playersInZone = getPlayersInZone();
        Set<String> entitiesInZone = buildEntitySet(playersInZone);

        if (entitiesInZone.isEmpty()) {
            if (cappingId != null) {
                resetCapData();
            } else {
                kothStatus = KothStatus.IDLE;
            }
            return;
        }

        if (entitiesInZone.size() > 1) {
            kothStatus = KothStatus.CONTESTED;
            sendStandardContestedBars(playersInZone);
            return;
        }
        String currentEntityId = entitiesInZone.iterator().next();

        if (cappingId == null || !cappingId.equals(currentEntityId)) {
            cappingId = currentEntityId;
            dominantPlayer = playersInZone.get(0);
            cappingClan = plugin.getClanManager().getClanByPlayer(dominantPlayer);
            cappingName = (cappingClan != null) ? cappingClan.getName() : dominantPlayer.getName();
            capStreakSeconds = 0;
            timer = maxTime;
            kothStatus = KothStatus.ACTIVE;
            ApexTheme.announceKothCapActive(cappingName, displayName);
            sendStandardActiveBars(playersInZone);
            return;
        }

        kothStatus = KothStatus.ACTIVE;
        if (!playersInZone.contains(dominantPlayer)) dominantPlayer = playersInZone.get(0);

        // Accumulate time held for leaderboard rewards (whole event, all cap sessions)
        String timeKey  = (cappingClan != null) ? cappingClan.getId() : "SOLO_" + (dominantPlayer != null ? dominantPlayer.getUniqueId().toString() : "UNKNOWN");
        String timeName = (cappingClan != null) ? cappingClan.getName() : (dominantPlayer != null ? dominantPlayer.getName() : "Unknown");
        kothTimeHeld.merge(timeKey, 1, Integer::sum);
        int heldTotal = kothTimeHeld.getOrDefault(timeKey, 0);
        kothClanNames.put(timeKey, timeName);
        kothRepresentatives.putIfAbsent(timeKey, dominantPlayer != null ? dominantPlayer.getUniqueId() : null);

        // Keep tracking uninterrupted streak for admin UI context.
        capStreakSeconds++;
        timer = Math.max(0, maxTime - heldTotal);
        sendStandardActiveBars(playersInZone);

        if (heldTotal >= maxTime) {
            plugin.getKothManager().stopKoth();
        }
    }

    // -----------------------------------------------------------------------
    // SHARED UTILITIES
    // -----------------------------------------------------------------------

    private List<Player> getPlayersInZone() {
        return getPlayersInZone(regionName);
    }

    private List<Player> getPlayersInZone(String wgRegion) {
        List<Player> result = new ArrayList<>();
        if (wgRegion == null || wgRegion.isEmpty()) return result;
        for (Player p : Bukkit.getOnlinePlayers()) {
            if (!isValid(p)) continue;
            if (isInWgRegion(p, wgRegion)) {
                result.add(p);
            }
        }
        return result;
    }

    /** Players in the cap zone plus anyone within {@code koth.actionbar-nearby-blocks} of them. */
    private List<Player> getActionBarAudience(String wgRegion, List<Player> playersInZone) {
        if (playersInZone == null || playersInZone.isEmpty()) return Collections.emptyList();

        int nearby = plugin.getConfig().getInt("koth.actionbar-nearby-blocks", 48);
        if (nearby < 0) nearby = 0;

        LinkedHashMap<UUID, Player> audience = new LinkedHashMap<>();
        for (Player p : playersInZone) {
            audience.put(p.getUniqueId(), p);
        }

        if (nearby <= 0) {
            return new ArrayList<>(audience.values());
        }

        double nearbySq = (double) nearby * nearby;
        org.bukkit.World world = playersInZone.get(0).getWorld();
        for (Player p : Bukkit.getOnlinePlayers()) {
            if (!isValid(p) || audience.containsKey(p.getUniqueId())) continue;
            if (!p.getWorld().equals(world)) continue;
            for (Player anchor : playersInZone) {
                if (p.getLocation().distanceSquared(anchor.getLocation()) <= nearbySq) {
                    audience.put(p.getUniqueId(), p);
                    break;
                }
            }
        }

        Location regionCenter = getRegionCenter(world, wgRegion);
        if (regionCenter != null) {
            for (Player p : Bukkit.getOnlinePlayers()) {
                if (!isValid(p) || audience.containsKey(p.getUniqueId())) continue;
                if (!p.getWorld().equals(world)) continue;
                if (p.getLocation().distanceSquared(regionCenter) <= nearbySq) {
                    audience.put(p.getUniqueId(), p);
                }
            }
        }

        return new ArrayList<>(audience.values());
    }

    private Location getRegionCenter(org.bukkit.World world, String wgRegion) {
        if (world == null || wgRegion == null || wgRegion.isEmpty()) return null;
        RegionManager rm = WGBukkit.getRegionManager(world);
        if (rm == null) return null;
        ProtectedRegion region = rm.getRegion(wgRegion);
        if (region == null) return null;
        Vector min = region.getMinimumPoint();
        Vector max = region.getMaximumPoint();
        return new Location(world,
                (min.getX() + max.getX()) / 2.0,
                (min.getY() + max.getY()) / 2.0,
                (min.getZ() + max.getZ()) / 2.0);
    }

    private boolean isInWgRegion(Player player, String wgRegion) {
        RegionManager rm = WGBukkit.getRegionManager(player.getWorld());
        if (rm == null) return false;

        int x = player.getLocation().getBlockX();
        int y = player.getLocation().getBlockY();
        int z = player.getLocation().getBlockZ();

        ProtectedRegion region = rm.getRegion(wgRegion);
        if (region != null && region.contains(x, y, z)) {
            return true;
        }

        ApplicableRegionSet set = rm.getApplicableRegions(new Vector(x, y, z));
        if (set == null) return false;
        for (ProtectedRegion r : set) {
            if (r != null && r.getId().equalsIgnoreCase(wgRegion)) {
                return true;
            }
        }
        return false;
    }

    private Set<String> buildEntitySet(List<Player> playersInZone) {
        Set<String> entities = new HashSet<>();
        for (Player p : playersInZone) {
            Clan c = plugin.getClanManager().getClanByPlayer(p);
            if (c != null) {
                entities.add("CLAN_" + c.getId());
            } else {
                entities.add("SOLO_" + p.getUniqueId().toString());
            }
        }
        return entities;
    }

    private void resetCapData() {
        this.capStreakSeconds = 0;
        this.timer = maxTime;
        this.cappingId = null;
        this.cappingName = "None";
        this.dominantPlayer = null;
        this.cappingClan = null;
        this.kothStatus = KothStatus.IDLE;
    }

    private boolean isValid(Player p) {
        if (p.isDead()) return false;
        if (p.getGameMode() == GameMode.SPECTATOR || p.getGameMode() == GameMode.CREATIVE) return false;
        if (p.hasMetadata("vanished")) return false;
        return true;
    }

    private String cc(String s) {
        return ChatColor.translateAlternateColorCodes('&', s);
    }

    private void sendStandardContestedBars(List<Player> playersInZone) {
        String[] names = resolveContestingNames(playersInZone, 2);
        String bar = ApexTheme.barKothContested(names[0], names[1]);
        sendActionBarToPlayers(getActionBarAudience(regionName, playersInZone), bar);
    }

    private void sendStandardActiveBars(List<Player> playersInZone) {
        List<Player> audience = getActionBarAudience(regionName, playersInZone);
        Set<UUID> inZone = new HashSet<>();
        for (Player p : playersInZone) inZone.add(p.getUniqueId());

        Map<Player, String> bars = new LinkedHashMap<>();
        for (Player viewer : audience) {
            bars.put(viewer, inZone.contains(viewer.getUniqueId())
                    ? resolveStandardBarForViewer(viewer)
                    : ApexTheme.barKothNeutralCapping(cappingName, timer));
        }
        publishActionBars(bars);
    }

    private String resolveStandardBarForViewer(Player viewer) {
        if (dominantPlayer != null && viewer.getUniqueId().equals(dominantPlayer.getUniqueId())) {
            return ApexTheme.barKothYouCapping(timer);
        }
        Clan viewerClan = plugin.getClanManager().getClanByPlayer(viewer);
        if (cappingClan != null && viewerClan != null && cappingClan.getId().equals(viewerClan.getId())) {
            return ApexTheme.barKothClanCapping(cappingName, timer);
        }
        return ApexTheme.barKothEnemyCapping(cappingName, timer);
    }

    private void sendConquestContestedBars(List<Player> audience, Set<String> zoneFactions) {
        List<String> keys = new ArrayList<>(zoneFactions);
        keys.sort((a, b) -> Integer.compare(
                conquestPoints.getOrDefault(b, 0),
                conquestPoints.getOrDefault(a, 0)));

        String nameA = conquestFactionNames.getOrDefault(keys.get(0), "?");
        String nameB = keys.size() > 1
                ? conquestFactionNames.getOrDefault(keys.get(1), "?")
                : nameA;
        int ptsA = conquestPoints.getOrDefault(keys.get(0), 0);
        int ptsB = keys.size() > 1 ? conquestPoints.getOrDefault(keys.get(1), 0) : 0;

        String bar = ApexTheme.barConquestContested(nameA, nameB, ptsA, ptsB);
        sendActionBarToPlayers(audience, bar);
    }

    private void sendConquestCapturingBars(List<Player> audience, List<Player> playersInZone,
                                           String holderKey, String holderName, int percent) {
        Set<UUID> inZone = new HashSet<>();
        for (Player p : playersInZone) inZone.add(p.getUniqueId());

        Map<Player, String> bars = new LinkedHashMap<>();
        for (Player viewer : audience) {
            if (!inZone.contains(viewer.getUniqueId())) {
                bars.put(viewer, ApexTheme.barConquestEnemyCapturing(holderName, percent,
                        conquestPoints.getOrDefault(factionKey(viewer), 0)));
                continue;
            }
            String viewerKey = factionKey(viewer);
            int viewerPts = conquestPoints.getOrDefault(viewerKey, 0);
            bars.put(viewer, viewerKey.equals(holderKey)
                    ? ApexTheme.barConquestFriendlyCapturing(holderName, percent, viewerPts)
                    : ApexTheme.barConquestEnemyCapturing(holderName, percent, viewerPts));
        }
        publishActionBars(bars);
    }

    private String factionKey(Player player) {
        Clan clan = plugin.getClanManager().getClanByPlayer(player);
        return clan != null ? "CLAN_" + clan.getId() : "SOLO_" + player.getUniqueId();
    }

    /** Up to {@code limit} distinct faction/player names contesting the zone. */
    private String[] resolveContestingNames(List<Player> playersInZone, int limit) {
        LinkedHashSet<String> names = new LinkedHashSet<>();
        for (Player p : playersInZone) {
            Clan c = plugin.getClanManager().getClanByPlayer(p);
            names.add(c != null ? c.getName() : p.getName());
            if (names.size() >= limit) break;
        }
        String[] result = new String[limit];
        int i = 0;
        for (String name : names) {
            result[i++] = name;
            if (i >= limit) break;
        }
        while (i < limit) result[i++] = "?";
        return result;
    }

    private void clearZoneActionBars() {
        String wgRegion = type == KothType.CONQUEST
                ? (conquestCapRegions.isEmpty() ? regionName : conquestCapRegions.get(0))
                : regionName;
        List<Player> zonePlayers = getPlayersInZone(wgRegion);
        List<Player> audience = getActionBarAudience(wgRegion, zonePlayers);
        for (Player p : audience) {
            ActionBar.send(p, "");
        }
    }

    private void sendActionBarToPlayers(List<Player> players, String message) {
        if (players == null || players.isEmpty()) return;
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            for (Player p : players) {
                if (p.isOnline()) ActionBar.send(p, message);
            }
        }, 1L);
    }

    private void publishActionBars(Map<Player, String> bars) {
        if (bars == null || bars.isEmpty()) return;
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            for (Map.Entry<Player, String> e : bars.entrySet()) {
                Player p = e.getKey();
                if (p.isOnline()) ActionBar.send(p, e.getValue());
            }
        }, 1L);
    }

    // -----------------------------------------------------------------------
    // GETTERS
    // -----------------------------------------------------------------------
    public Clan getCapper() { return type == KothType.CONQUEST ? conquestCappingClan : cappingClan; }
    public String getCapperName() { return type == KothType.CONQUEST ? "N/A" : cappingName; }
    public Player getKing() { return type == KothType.CONQUEST ? conquestDominantPlayer : dominantPlayer; }
    /** Seconds remaining for the active capper to reach total-hold victory (0 when idle). */
    public int getTimer() { return timer; }
    /** Seconds held on the current uninterrupted cap. */
    public int getCapStreakSeconds() { return capStreakSeconds; }
    /** Current capper cumulative held seconds (total across all uncontested sessions). */
    public int getCurrentCapperTotalSeconds() {
        if (type != KothType.STANDARD || cappingId == null) return 0;
        String key = cappingClan != null ? cappingClan.getId()
                : (dominantPlayer != null ? "SOLO_" + dominantPlayer.getUniqueId() : null);
        if (key == null) return 0;
        return kothTimeHeld.getOrDefault(key, 0);
    }
    /** Current leader cumulative held seconds (best total among all clans/players). */
    public int getLeadingHoldSeconds() {
        if (type != KothType.STANDARD || kothTimeHeld.isEmpty()) return 0;
        return kothTimeHeld.values().stream().mapToInt(Integer::intValue).max().orElse(0);
    }
    public int getMaxTime() { return maxTime; }
    public String getRegionName() { return regionName; }
    public String getDisplayName() { return displayName; }
    public KothStatus getKothStatus() { return kothStatus; }
    public KothType getType() { return type; }

    // Conquest-specific getters for GUI/scoreboard
    public Map<String, Integer> getConquestPoints()      { return conquestPoints; }
    public Map<String, String>  getConquestFactionNames(){ return conquestFactionNames; }
    public int  getConquestWinPoints()                   { return conquestWinPoints; }
    // Legacy aliases kept for any existing scoreboard code
    public Map<String, Integer> getConquestTimeHeld()    { return conquestPoints; }
    public Map<String, String>  getConquestClanNames()   { return conquestFactionNames; }

    // Standard KoTH leaderboard getters
    public Map<String, Integer> getKothTimeHeld() { return kothTimeHeld; }
    public Map<String, String> getKothClanNames() { return kothClanNames; }
}
