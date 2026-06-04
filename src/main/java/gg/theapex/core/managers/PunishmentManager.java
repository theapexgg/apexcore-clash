package gg.theapex.core.managers;

import gg.theapex.core.ApexCore;
import gg.theapex.core.data.Punishment;
import gg.theapex.core.managers.punishment.JsonPunishmentStorage;
import gg.theapex.core.managers.punishment.MongoPunishmentStorage;
import gg.theapex.core.managers.punishment.PunishmentStorage;
import gg.theapex.core.utils.ChatUtil;
import org.bukkit.Bukkit;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;

import java.io.*;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.text.SimpleDateFormat;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Pattern;

public class PunishmentManager {

    private static final Pattern DURATION_PATTERN = Pattern.compile("^\\d+[dhms]$|^perm$", Pattern.CASE_INSENSITIVE);

    private final ApexCore plugin;
    private Map<String, List<Punishment>> historyCache = new ConcurrentHashMap<>();

    private final Map<String, List<Long>> banLadders  = new LinkedHashMap<>();
    private final Map<String, List<Long>> muteLadders = new LinkedHashMap<>();
    private final Map<String, Long> banTemplates  = new LinkedHashMap<>();
    private final Map<String, Long> muteTemplates = new LinkedHashMap<>();
    private final Map<String, String> categoryAliases = new HashMap<>();

    private final List<String> announceBanLines = new ArrayList<>();
    private final List<String> announceCheatingLines = new ArrayList<>();
    private final List<String> announceMuteLines = new ArrayList<>();
    private final List<String> announceBlacklistLines = new ArrayList<>();
    private boolean announceEnabled = true;

    private String blacklistKickMessage = "&c&lBLACKLISTED\n\n&7You are not allowed on this server.\n&7Reason: &f%reason%";
    private String anticheatIssuer = "AntiCheat";

    private PunishmentStorage primaryStorage;
    private JsonPunishmentStorage jsonStorage;
    private MongoPunishmentStorage mongoStorage;
    private boolean useMongo;

    /** Fast active lookup: UUID -> type -> punishment (main-thread + pre-login safe reads). */
    private final Map<UUID, Map<Punishment.Type, Punishment>> activeIndex = new ConcurrentHashMap<>();

    private volatile boolean shutdown;

    public PunishmentManager(ApexCore plugin) {
        this.plugin = plugin;
        this.jsonStorage = new JsonPunishmentStorage(plugin);
        loadConfig();
        initStorage();
        loadData();
    }

    private void initStorage() {
        String mode = plugin.getConfig().getString("punishments.storage", "mongo").toLowerCase();
        anticheatIssuer = plugin.getConfig().getString("punishments.anticheat-issuer", "AntiCheat");
        useMongo = mode.equals("mongo");
        mongoStorage = new MongoPunishmentStorage(plugin);
        if (useMongo && mongoStorage.isAvailable()) {
            primaryStorage = mongoStorage;
            migrateJsonToMongoIfNeeded();
        } else {
            if (useMongo) {
                plugin.getLogger().warning("[PunishmentManager] Mongo unavailable — falling back to JSON.");
            }
            primaryStorage = jsonStorage;
            useMongo = false;
        }
    }

    private void migrateJsonToMongoIfNeeded() {
        if (mongoStorage.countDocuments() > 0) return;
        Map<String, List<Punishment>> fromJson = jsonStorage.loadAll();
        if (fromJson.isEmpty()) return;
        plugin.getLogger().info("[PunishmentManager] Importing " + countRecords(fromJson) + " punishments from JSON to Mongo...");
        historyCache = new ConcurrentHashMap<>(fromJson);
        mongoStorage.saveAll(historyCache);
    }

    private int countRecords(Map<String, List<Punishment>> map) {
        int n = 0;
        for (List<Punishment> list : map.values()) n += list.size();
        return n;
    }

    private void loadConfig() {
        File file = new File(plugin.getDataFolder(), "punishments.yml");
        if (!file.exists() && plugin.getResource("punishments.yml") != null) {
            plugin.saveResource("punishments.yml", false);
        }

        YamlConfiguration config = YamlConfiguration.loadConfiguration(file);
        banTemplates.clear();
        muteTemplates.clear();
        banLadders.clear();
        muteLadders.clear();
        categoryAliases.clear();
        announceBanLines.clear();
        announceCheatingLines.clear();
        announceMuteLines.clear();
        announceBlacklistLines.clear();

        if (config.contains("ladders")) {
            for (String cat : config.getConfigurationSection("ladders").getKeys(false)) {
                banLadders.put(cat, parseDurationList(config.getStringList("ladders." + cat)));
            }
        }
        if (config.contains("mute-ladders")) {
            for (String cat : config.getConfigurationSection("mute-ladders").getKeys(false)) {
                muteLadders.put(cat, parseDurationList(config.getStringList("mute-ladders." + cat)));
            }
        }
        if (config.contains("bans")) {
            for (String key : config.getConfigurationSection("bans").getKeys(false)) {
                banTemplates.put(key, parseDuration(config.getString("bans." + key)));
            }
        }
        if (config.contains("mutes")) {
            for (String key : config.getConfigurationSection("mutes").getKeys(false)) {
                muteTemplates.put(key, parseDuration(config.getString("mutes." + key)));
            }
        }
        if (config.contains("category-aliases")) {
            for (String alias : config.getConfigurationSection("category-aliases").getKeys(false)) {
                categoryAliases.put(alias.toLowerCase(), config.getString("category-aliases." + alias));
            }
        }

        announceEnabled = config.getBoolean("announce.enabled", true);
        announceBanLines.addAll(config.getStringList("announce.ban"));
        announceCheatingLines.addAll(config.getStringList("announce.cheating"));
        announceMuteLines.addAll(config.getStringList("announce.mute"));
        announceBlacklistLines.addAll(config.getStringList("announce.blacklist"));
        blacklistKickMessage = config.getString("blacklist.kick-message", blacklistKickMessage);
    }

    private List<Long> parseDurationList(List<String> steps) {
        List<Long> durations = new ArrayList<>();
        for (String s : steps) durations.add(parseDuration(s));
        return durations;
    }

    private void loadData() {
        historyCache = new ConcurrentHashMap<>(primaryStorage.loadAll());
        rebuildActiveIndex();
    }

    private void rebuildActiveIndex() {
        activeIndex.clear();
        long now = System.currentTimeMillis();
        for (List<Punishment> list : historyCache.values()) {
            for (Punishment p : list) {
                if (!p.isActive()) continue;
                if (p.getExpiry() != -1L && now > p.getExpiry()) {
                    p.setActive(false);
                    continue;
                }
                putActiveIndex(p);
            }
        }
    }

    private void putActiveIndex(Punishment p) {
        activeIndex
                .computeIfAbsent(p.getTargetID(), k -> new ConcurrentHashMap<>())
                .put(p.getType(), p);
    }

    private void removeActiveIndex(UUID uuid, Punishment.Type type) {
        Map<Punishment.Type, Punishment> map = activeIndex.get(uuid);
        if (map != null) {
            map.remove(type);
            if (map.isEmpty()) activeIndex.remove(uuid);
        }
    }

    /** Stop async Mongo writes; call before final {@link #saveData()} on plugin disable. */
    public void shutdown() {
        shutdown = true;
    }

    private void persistPunishment(Punishment p) {
        if (!useMongo || shutdown) return;
        plugin.getServer().getScheduler().runTaskAsynchronously(plugin, () -> {
            if (shutdown) return;
            mongoStorage.upsert(p);
        });
    }

    public void saveData() {
        if (useMongo) {
            primaryStorage.saveAll(historyCache);
        } else {
            jsonStorage.saveAll(historyCache);
        }
    }

    public void backupDataOnDisable() {
        if (!jsonStorage.getDataFile().exists()) return;
        try {
            File backupDir = new File(plugin.getDataFolder(), "data/backups");
            if (!backupDir.exists()) backupDir.mkdirs();
            String stamp = new SimpleDateFormat("yyyy-MM-dd_HH-mm-ss").format(new Date());
            File dest = new File(backupDir, "punishments_" + stamp + ".json");
            Files.copy(jsonStorage.getDataFile().toPath(), dest.toPath(), StandardCopyOption.REPLACE_EXISTING);
            jsonStorage.saveAll(historyCache);
        } catch (IOException e) {
            plugin.getLogger().warning("[PunishmentManager] Backup failed: " + e.getMessage());
        }
    }

    // ─────────────────────────────────────────────
    // LADDER / DURATION
    // ─────────────────────────────────────────────

    public String resolveCategory(String raw) {
        if (raw == null || raw.trim().isEmpty()) return "Cheating";
        String trimmed = raw.trim();
        String alias = categoryAliases.get(trimmed.toLowerCase());
        if (alias != null) return alias;
        for (String cat : getCategories(Punishment.Type.BAN)) {
            if (cat.equalsIgnoreCase(trimmed)) return cat;
        }
        for (String cat : getCategories(Punishment.Type.MUTE)) {
            if (cat.equalsIgnoreCase(trimmed)) return cat;
        }
        return trimmed;
    }

    public boolean isDurationToken(String token) {
        return token != null && DURATION_PATTERN.matcher(token.toLowerCase()).matches();
    }

    public long getNextDuration(UUID targetUUID, String category, Punishment.Type type) {
        Map<String, List<Long>> ladderMap = getLadderMap(type);
        if (ladderMap.containsKey(category)) {
            int offenses = getPastOffenses(targetUUID, category, type);
            List<Long> ladder = ladderMap.get(category);
            int tier = Math.min(offenses, ladder.size() - 1);
            return ladder.get(tier);
        }
        if (type == Punishment.Type.BAN)  return banTemplates.getOrDefault(category, -1L);
        if (type == Punishment.Type.MUTE) return muteTemplates.getOrDefault(category, -1L);
        return 0L;
    }

    public int getNextTier(UUID targetUUID, String category, Punishment.Type type) {
        Map<String, List<Long>> ladderMap = getLadderMap(type);
        if (!ladderMap.containsKey(category)) return 1;
        int offenses = getPastOffenses(targetUUID, category, type);
        int tier = Math.min(offenses, ladderMap.get(category).size() - 1);
        return tier + 1;
    }

    public int getLadderSize(String category, Punishment.Type type) {
        Map<String, List<Long>> ladderMap = getLadderMap(type);
        return ladderMap.containsKey(category) ? ladderMap.get(category).size() : 1;
    }

    private Map<String, List<Long>> getLadderMap(Punishment.Type type) {
        return type == Punishment.Type.MUTE ? muteLadders : banLadders;
    }

    private int getPastOffenses(UUID uuid, String category, Punishment.Type type) {
        List<Punishment> history = getHistory(uuid);
        int count = 0;
        for (Punishment p : history) {
            if (p.getType() != type || !p.isCountsTowardLadder()) continue;
            String reason = p.getReason();
            if (reason.startsWith(category) || reason.equals(category)) count++;
        }
        return count;
    }

    // ─────────────────────────────────────────────
    // ISSUE
    // ─────────────────────────────────────────────

    public void issueLadderPunishment(String targetName, UUID targetUUID,
                                      CommandSender issuer, Punishment.Type type, String category) {
        issueLadderPunishment(targetName, targetUUID, issuer.getName(), type, resolveCategory(category));
    }

    public void issueLadderPunishment(String targetName, UUID targetUUID,
                                      String issuerName, Punishment.Type type, String category) {
        String resolved = resolveCategory(category);
        Map<String, List<Long>> ladderMap = getLadderMap(type);
        List<Long> ladder = ladderMap.get(resolved);

        long duration;
        int tier;
        if (ladder != null) {
            int offenses = getPastOffenses(targetUUID, resolved, type);
            int tierIndex = Math.min(offenses, ladder.size() - 1);
            tier = tierIndex + 1;
            duration = ladder.get(tierIndex);
        } else if (type == Punishment.Type.BAN) {
            tier = 1;
            duration = banTemplates.getOrDefault(resolved, -1L);
        } else if (type == Punishment.Type.MUTE) {
            tier = 1;
            duration = muteTemplates.getOrDefault(resolved, -1L);
        } else {
            tier = 1;
            duration = 0L;
        }

        String reason = resolved + " (Tier " + tier + ")";
        issuePunishment(targetName, targetUUID, issuerName, type, reason, duration, tier);
    }

    public void issuePunishment(String targetName, UUID targetUUID,
                                CommandSender issuer, Punishment.Type type,
                                String reason, long duration) {
        issuePunishment(targetName, targetUUID, issuer.getName(), type, reason, duration, 0, issuer);
    }

    public void issuePunishment(String targetName, UUID targetUUID,
                                String issuerName, Punishment.Type type,
                                String reason, long duration, int tier) {
        issuePunishment(targetName, targetUUID, issuerName, type, reason, duration, tier, null);
    }

    private void issuePunishment(String targetName, UUID targetUUID,
                                String issuerName, Punishment.Type type,
                                String reason, long duration, int tier,
                                CommandSender feedbackTo) {
        Punishment active = getActivePunishment(targetUUID, type);
        if (active != null) {
            active.setActive(false);
            active.setRemovedBy(issuerName);
            active.setRemoveReason("Overwritten by new " + type.name());
            removeActiveIndex(targetUUID, type);
            persistPunishment(active);
        }

        long expiry = (duration == -1L) ? -1L : System.currentTimeMillis() + duration;

        Punishment punishment = new Punishment(
                UUID.randomUUID(), type, targetUUID, targetName,
                issuerName, reason, System.currentTimeMillis(), expiry, true
        );
        getHistory(targetUUID).add(punishment);
        putActiveIndex(punishment);
        persistPunishment(punishment);
        if (!useMongo) saveData();

        Player target = Bukkit.getPlayer(targetUUID);

        if (type == Punishment.Type.BAN) {
            plugin.getJailManager().jailPlayer(targetUUID);
            if (target != null) {
                target.sendMessage(ChatUtil.color("&8&m--------------------------------------------------"));
                target.sendMessage(ChatUtil.color("&c&lYOU HAVE BEEN JAILED"));
                target.sendMessage(ChatUtil.color("&7Reason: &f" + reason));
                target.sendMessage(ChatUtil.color("&7Duration: &f" + formatDuration(duration)));
                target.sendMessage(ChatUtil.color("&7Mine credits to reduce your sentence."));
                target.sendMessage(ChatUtil.color("&8&m--------------------------------------------------"));
            }
            broadcastBanAnnounce(targetName, issuerName, reason, duration, tier);

        } else if (type == Punishment.Type.MUTE) {
            if (target != null) {
                target.sendMessage(ChatUtil.color("&8&m--------------------------------------------------"));
                target.sendMessage(ChatUtil.color("&c&lYOU HAVE BEEN MUTED"));
                target.sendMessage(ChatUtil.color("&7Reason: &f" + reason));
                target.sendMessage(ChatUtil.color("&7Duration: &f" + formatDuration(duration)));
                target.sendMessage(ChatUtil.color("&8&m--------------------------------------------------"));
            }
            broadcastAnnounce(announceMuteLines, targetName, issuerName, reason, duration, tier);

        } else if (type == Punishment.Type.BLACKLIST) {
            String kickMsg = formatMessage(blacklistKickMessage, targetName, issuerName, reason, duration, tier);
            if (target != null) target.kickPlayer(ChatUtil.color(kickMsg));
            broadcastAnnounce(announceBlacklistLines, targetName, issuerName, reason, duration, tier);

        } else if (type == Punishment.Type.KICK) {
            if (target != null) {
                target.kickPlayer(ChatUtil.color(
                        "&c&lKICKED\n\n&7Reason: &f" + reason + "\n&7Issued by: &f" + issuerName
                ));
            }

        } else if (type == Punishment.Type.WARN) {
            if (target != null) {
                target.sendMessage(ChatUtil.color("&8&m--------------------------------------------------"));
                target.sendMessage(ChatUtil.color("&e&lWARNING"));
                target.sendMessage(ChatUtil.color("&7Reason: &f" + reason));
                target.sendMessage(ChatUtil.color("&7Issued by: &f" + issuerName));
                target.sendMessage(ChatUtil.color("&8&m--------------------------------------------------"));
            }
        }

        String confirm = ChatUtil.color(
                "&a✔ Punished &f" + targetName
                        + " &8| &e" + type.name()
                        + " &8| &f" + reason
                        + " &8| &7" + formatDuration(duration));
        if (feedbackTo != null) feedbackTo.sendMessage(confirm);
        else Bukkit.getConsoleSender().sendMessage(confirm);
    }

    public void issuePunishment(String targetName, UUID targetUUID,
                                CommandSender issuer, Punishment.Type type, String reason) {
        issuePunishment(targetName, targetUUID, issuer, type, reason, -1L);
    }

    private void broadcastBanAnnounce(String player, String issuer, String reason,
                                      long duration, int tier) {
        List<String> lines = isCheatingAnnouncement(issuer, reason) && !announceCheatingLines.isEmpty()
                ? announceCheatingLines : announceBanLines;
        broadcastAnnounce(lines, player, issuer, reason, duration, tier);
    }

    private boolean isCheatingAnnouncement(String issuer, String reason) {
        if (issuer != null && issuer.equalsIgnoreCase(anticheatIssuer)) return true;
        return reason != null && reason.toLowerCase().startsWith("cheating");
    }

    private void broadcastAnnounce(List<String> lines, String player, String issuer,
                                   String reason, long duration, int tier) {
        if (!announceEnabled || lines == null || lines.isEmpty()) return;
        boolean hasContent = false;
        for (String line : lines) {
            String formatted = formatMessage(line, player, issuer, reason, duration, tier);
            if (formatted.trim().isEmpty()) continue;
            if (!hasContent) {
                Bukkit.broadcastMessage("");
                hasContent = true;
            }
            Bukkit.broadcastMessage(ChatUtil.color(formatted));
        }
        if (hasContent) Bukkit.broadcastMessage("");
    }

    private String extractCategory(String reason) {
        if (reason == null) return "";
        int idx = reason.indexOf(" (Tier");
        return idx > 0 ? reason.substring(0, idx) : reason;
    }

    private String formatMessage(String template, String player, String issuer,
                                 String reason, long duration, int tier) {
        if (template == null) return "";
        return template
                .replace("%player%", player)
                .replace("%issuer%", issuer)
                .replace("%reason%", reason)
                .replace("%category%", extractCategory(reason))
                .replace("%duration%", formatDuration(duration))
                .replace("%duration_natural%", formatDurationNatural(duration))
                .replace("%duration_phrase%", formatDurationPhrase(duration))
                .replace("%tier%", tier > 0 ? String.valueOf(tier) : "");
    }

    public String getBlacklistDenyMessage(Punishment bl) {
        if (bl == null) return ChatUtil.color("&cYou are blacklisted from this server.");
        return ChatUtil.color(formatMessage(blacklistKickMessage, bl.getTargetName(),
                bl.getIssuer(), bl.getReason(), -1L, 0));
    }

    public String getBlacklistDenyMessage(UUID uuid) {
        return getBlacklistDenyMessage(getActivePunishment(uuid, Punishment.Type.BLACKLIST));
    }

    public String getAnticheatIssuer() {
        return anticheatIssuer;
    }

    // ─────────────────────────────────────────────
    // REVOKE
    // ─────────────────────────────────────────────

    public void revokePunishment(CommandSender issuer, String targetName, UUID targetUUID,
                                 Punishment.Type type, boolean countsTowardLadder) {
        List<Punishment> history = getHistory(targetUUID);
        boolean found = false;

        for (Punishment p : history) {
            if (p.getType() == type && p.isActive()) {
                p.setActive(false);
                p.setRemovedBy(issuer.getName());
                p.setRemoveReason("Manual Revoke");
                p.setCountsTowardLadder(countsTowardLadder);
                removeActiveIndex(targetUUID, type);
                persistPunishment(p);
                found = true;
            }
        }

        if (found) {
            if (!useMongo) saveData();
            issuer.sendMessage(ChatUtil.color("&a✔ Revoked " + type.name() + " for &f" + targetName));
            if (type == Punishment.Type.BAN) {
                Player target = Bukkit.getPlayer(targetUUID);
                if (target != null) plugin.getJailManager().unjailPlayer(target);
                else plugin.getJailManager().forceOfflineUnjail(targetUUID);
            }
        } else {
            issuer.sendMessage(ChatUtil.color("&cNo active " + type.name() + " found for " + targetName));
        }
    }

    public void revokePunishment(CommandSender issuer, String targetName,
                                 UUID targetUUID, Punishment.Type type) {
        revokePunishment(issuer, targetName, targetUUID, type, true);
    }

    /**
     * Reduces an active timed BAN's remaining time by {@code reduceMs} and persists it.
     * Permanent bans are not affected (returns -1). Does NOT revoke/unjail — when the
     * returned remaining time is 0 the caller should revoke the ban to release the player.
     *
     * @return new remaining milliseconds, -1 if the active ban is permanent,
     *         or 0 if there is no active timed ban (or it is now fully served).
     */
    public long reduceActiveBanExpiry(UUID uuid, long reduceMs) {
        Punishment ban = getActivePunishment(uuid, Punishment.Type.BAN);
        if (ban == null) return 0L;
        if (ban.getExpiry() == -1L) return -1L;

        long now = System.currentTimeMillis();
        long newExpiry = ban.getExpiry() - Math.max(0L, reduceMs);
        if (newExpiry < now) newExpiry = now;
        ban.setExpiry(newExpiry);
        persistPunishment(ban);
        if (!useMongo) saveData();
        return Math.max(0L, newExpiry - now);
    }

    // ─────────────────────────────────────────────
    // QUERY
    // ─────────────────────────────────────────────

    public Punishment getActivePunishment(UUID uuid, Punishment.Type type) {
        Map<Punishment.Type, Punishment> map = activeIndex.get(uuid);
        if (map == null) return null;

        Punishment p = map.get(type);
        if (p == null || !p.isActive()) return null;

        if (p.getExpiry() != -1L && System.currentTimeMillis() > p.getExpiry()) {
            p.setActive(false);
            removeActiveIndex(uuid, type);
            persistPunishment(p);
            if (!useMongo) saveData();
            return null;
        }
        return p;
    }

    public boolean isBlacklisted(UUID uuid) {
        return getActivePunishment(uuid, Punishment.Type.BLACKLIST) != null;
    }

    public boolean isMuted(Player player) {
        return player != null && getActivePunishment(player.getUniqueId(), Punishment.Type.MUTE) != null;
    }

    public boolean tryBlockMutedChat(Player player) {
        Punishment mute = player == null ? null
                : getActivePunishment(player.getUniqueId(), Punishment.Type.MUTE);
        if (mute == null) return false;

        long msLeft = mute.getExpiry() == -1L
                ? -1L
                : mute.getExpiry() - System.currentTimeMillis();
        player.sendMessage(ChatUtil.color("&cYou are muted."));
        player.sendMessage(ChatUtil.color("&7Reason: &f" + mute.getReason()));
        player.sendMessage(ChatUtil.color("&7Time remaining: &f" + formatDuration(msLeft)));
        return true;
    }

    public List<Punishment> getHistory(UUID uuid) {
        return historyCache.computeIfAbsent(uuid.toString(), k -> new ArrayList<>());
    }

    public List<Punishment> getStaffHistory(UUID staffUUID) {
        String staffName = Bukkit.getOfflinePlayer(staffUUID).getName();
        if (staffName == null) return Collections.emptyList();
        List<Punishment> all = new ArrayList<>();
        for (List<Punishment> list : historyCache.values()) {
            for (Punishment p : list) {
                if (staffName.equalsIgnoreCase(p.getIssuer())) all.add(p);
            }
        }
        all.sort((a, b) -> Long.compare(b.getCreated(), a.getCreated()));
        return all;
    }

    public List<Punishment> getAllActive(Punishment.Type filter) {
        List<Punishment> active = new ArrayList<>();
        long now = System.currentTimeMillis();
        for (Map<Punishment.Type, Punishment> map : activeIndex.values()) {
            for (Punishment p : map.values()) {
                if (filter != null && p.getType() != filter) continue;
                if (!p.isActive()) continue;
                if (p.getExpiry() != -1L && now > p.getExpiry()) {
                    p.setActive(false);
                    removeActiveIndex(p.getTargetID(), p.getType());
                    persistPunishment(p);
                    continue;
                }
                active.add(p);
            }
        }
        active.sort((a, b) -> Long.compare(b.getCreated(), a.getCreated()));
        return active;
    }

    public void resetLadder(UUID uuid, Punishment.Type type) {
        List<Punishment> removed = new ArrayList<>();
        getHistory(uuid).removeIf(p -> {
            if (p.getType() == type) { removed.add(p); return true; }
            return false;
        });
        Map<Punishment.Type, Punishment> map = activeIndex.get(uuid);
        if (map != null) map.remove(type);

        if (removed.isEmpty()) return;
        if (useMongo) {
            final List<Punishment> toDelete = removed;
            plugin.getServer().getScheduler().runTaskAsynchronously(plugin, () -> {
                if (shutdown) return;
                mongoStorage.delete(toDelete);
            });
        } else {
            saveData();
        }
    }

    public Map<String, Long> getBanTemplates()  { return banTemplates; }
    public Map<String, Long> getMuteTemplates() { return muteTemplates; }
    public Map<String, List<Long>> getBanLadders()  { return banLadders; }
    public Map<String, List<Long>> getMuteLadders() { return muteLadders; }

    /** @deprecated use getBanLadders */
    public Map<String, List<Long>> getLadders() { return banLadders; }

    public Set<String> getCategories(Punishment.Type type) {
        Set<String> categories = new LinkedHashSet<>();
        if (type == Punishment.Type.MUTE) {
            categories.addAll(muteLadders.keySet());
            categories.addAll(muteTemplates.keySet());
        } else if (type == Punishment.Type.BAN) {
            categories.addAll(banLadders.keySet());
            categories.addAll(banTemplates.keySet());
        }
        return categories;
    }

    public long parseDurationPublic(String input) {
        return parseDuration(input);
    }

    private long parseDuration(String input) {
        if (input == null || input.equalsIgnoreCase("perm")) return -1L;
        return plugin.parseTimeToTicks(input) * 50L;
    }

    public String formatDuration(long millis) {
        if (millis == -1L) return "Permanent";
        if (millis <= 0)   return "Expired";
        long s = millis / 1000;
        long d = s / 86400; s %= 86400;
        long h = s / 3600;  s %= 3600;
        long m = s / 60;    s %= 60;
        StringBuilder sb = new StringBuilder();
        if (d > 0) sb.append(d).append("d ");
        if (h > 0) sb.append(h).append("h ");
        if (m > 0) sb.append(m).append("m ");
        if (d == 0 && h == 0) sb.append(s).append("s");
        return sb.toString().trim();
    }

    /** Human-readable duration for public chat, e.g. "12 days", "3 hours". */
    public String formatDurationNatural(long millis) {
        if (millis == -1L) return "permanently";
        if (millis <= 0)   return "0 seconds";
        long s = millis / 1000;
        long d = s / 86400; s %= 86400;
        long h = s / 3600;  s %= 3600;
        long m = s / 60;    s %= 60;

        if (d > 0) return d == 1 ? "1 day" : d + " days";
        if (h > 0) return h == 1 ? "1 hour" : h + " hours";
        if (m > 0) return m == 1 ? "1 minute" : m + " minutes";
        return s == 1 ? "1 second" : s + " seconds";
    }

    /** e.g. " for 12 days" or " permanently" — reads cleanly in chat sentences. */
    public String formatDurationPhrase(long millis) {
        if (millis == -1L) return " permanently";
        return " for " + formatDurationNatural(millis);
    }
}
