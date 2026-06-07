package gg.theapex.core.managers;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.reflect.TypeToken;
import gg.theapex.core.ApexCore;
import gg.theapex.core.data.Punishment;
import gg.theapex.core.utils.ChatUtil;
import org.bukkit.Bukkit;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;

import java.io.*;
import java.lang.reflect.Type;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;

public class PunishmentManager {

    private final ApexCore plugin;
    private Map<String, List<Punishment>> historyCache = new ConcurrentHashMap<>();

    // All ladders keyed by category name — used for both ban and mute GUIs
    private final Map<String, List<Long>> ladders = new LinkedHashMap<>();

    // Separate template maps for categories not in ladders
    private final Map<String, Long> banTemplates  = new LinkedHashMap<>();
    private final Map<String, Long> muteTemplates = new LinkedHashMap<>();

    private final Gson gson;
    private final File dataFile;

    public PunishmentManager(ApexCore plugin) {
        this.plugin   = plugin;
        this.gson     = new GsonBuilder().setPrettyPrinting().create();
        this.dataFile = new File(plugin.getDataFolder(), "data/punishments.json");
        loadConfig();
        loadData();
    }

    // ─────────────────────────────────────────────
    // CONFIG
    // ─────────────────────────────────────────────

    private void loadConfig() {
        File file = new File(plugin.getDataFolder(), "punishments.yml");
        if (!file.exists()) {
            if (plugin.getResource("punishments.yml") != null)
                plugin.saveResource("punishments.yml", false);
        }

        YamlConfiguration config = YamlConfiguration.loadConfiguration(file);
        banTemplates.clear();
        muteTemplates.clear();
        ladders.clear();

        // Load ladder categories — these appear in both ban and mute GUIs
        if (config.contains("ladders")) {
            for (String cat : config.getConfigurationSection("ladders").getKeys(false)) {
                List<String> steps = config.getStringList("ladders." + cat);
                List<Long> durations = new ArrayList<>();
                for (String s : steps) durations.add(parseDuration(s));
                ladders.put(cat, durations);
            }
        }

        // Explicit ban/mute templates (non-ladder quick punishments)
        if (config.contains("bans")) {
            for (String key : config.getConfigurationSection("bans").getKeys(false))
                banTemplates.put(key, parseDuration(config.getString("bans." + key)));
        }
        if (config.contains("mutes")) {
            for (String key : config.getConfigurationSection("mutes").getKeys(false))
                muteTemplates.put(key, parseDuration(config.getString("mutes." + key)));
        }
    }

    // ─────────────────────────────────────────────
    // PERSISTENCE
    // ─────────────────────────────────────────────

    private void loadData() {
        if (!dataFile.exists()) return;
        try (FileReader reader = new FileReader(dataFile)) {
            Type type = new TypeToken<ConcurrentHashMap<String, List<Punishment>>>(){}.getType();
            Map<String, List<Punishment>> loaded = gson.fromJson(reader, type);
            if (loaded != null) this.historyCache = new ConcurrentHashMap<>(loaded);
        } catch (IOException e) {
            plugin.getLogger().severe("[PunishmentManager] Failed to load data: " + e.getMessage());
        }
    }

    public void saveData() {
        if (!dataFile.getParentFile().exists()) dataFile.getParentFile().mkdirs();
        try (FileWriter writer = new FileWriter(dataFile)) {
            gson.toJson(historyCache, writer);
        } catch (IOException e) {
            plugin.getLogger().severe("[PunishmentManager] Failed to save data: " + e.getMessage());
        }
    }

    // ─────────────────────────────────────────────
    // LADDER / DURATION
    // ─────────────────────────────────────────────

    /**
     * Returns the next duration for a player in a given category.
     * Only counts punishments where countsTowardLadder = true.
     */
    public long getNextDuration(UUID targetUUID, String category, Punishment.Type type) {
        if (ladders.containsKey(category)) {
            int offenses = getPastOffenses(targetUUID, category);
            List<Long> ladder = ladders.get(category);
            int tier = Math.min(offenses, ladder.size() - 1);
            return ladder.get(tier);
        }
        if (type == Punishment.Type.BAN)  return banTemplates.getOrDefault(category, -1L);
        if (type == Punishment.Type.MUTE) return muteTemplates.getOrDefault(category, -1L);
        return 0L;
    }

    /**
     * Returns which tier (1-indexed) the player will receive next for a category.
     */
    public int getNextTier(UUID targetUUID, String category) {
        if (!ladders.containsKey(category)) return 1;
        int offenses = getPastOffenses(targetUUID, category);
        int tier = Math.min(offenses, ladders.get(category).size() - 1);
        return tier + 1;
    }

    public int getLadderSize(String category) {
        return ladders.containsKey(category) ? ladders.get(category).size() : 1;
    }

    /**
     * Counts past offenses for a category — only punishments marked
     * countsTowardLadder=true are included.
     */
    private int getPastOffenses(UUID uuid, String category) {
        return (int) getHistory(uuid).stream()
                .filter(p -> p.isCountsTowardLadder()
                        && (p.getReason().startsWith(category) || p.getReason().equals(category)))
                .count();
    }

    // ─────────────────────────────────────────────
    // ISSUE
    // ─────────────────────────────────────────────

    public void issueLadderPunishment(String targetName, UUID targetUUID,
                                      CommandSender issuer, Punishment.Type type, String category) {
        long duration = getNextDuration(targetUUID, category, type);
        int tier = getNextTier(targetUUID, category);
        String reason = category + " (Tier " + tier + ")";
        issuePunishment(targetName, targetUUID, issuer, type, reason, duration);
    }

    public void issuePunishment(String targetName, UUID targetUUID,
                                CommandSender issuer, Punishment.Type type,
                                String reason, long duration) {
        // Overwrite existing active punishment of same type
        Punishment active = getActivePunishment(targetUUID, type);
        if (active != null) {
            active.setActive(false);
            active.setRemovedBy(issuer.getName());
            active.setRemoveReason("Overwritten by new " + type.name());
        }

        long expiry = (duration == -1L) ? -1L : System.currentTimeMillis() + duration;

        Punishment punishment = new Punishment(
                UUID.randomUUID(), type, targetUUID, targetName,
                issuer.getName(), reason, System.currentTimeMillis(), expiry, true
        );
        getHistory(targetUUID).add(punishment);
        saveData();

        Player target = Bukkit.getPlayer(targetUUID);

        if (type == Punishment.Type.BAN) {
            // JailManager owns all credit calculation — just call jailPlayer
            plugin.getJailManager().jailPlayer(targetUUID);

            if (target != null) {
                target.sendMessage(ChatUtil.color("&8&m--------------------------------------------------"));
                target.sendMessage(ChatUtil.color("&c&lYOU HAVE BEEN JAILED"));
                target.sendMessage(ChatUtil.color("&7Reason: &f" + reason));
                target.sendMessage(ChatUtil.color("&7Duration: &f" + formatDuration(duration)));
                target.sendMessage(ChatUtil.color("&7Mine credits to reduce your sentence."));
                target.sendMessage(ChatUtil.color("&8&m--------------------------------------------------"));
            }

        } else if (type == Punishment.Type.MUTE) {
            if (target != null) {
                target.sendMessage(ChatUtil.color("&8&m--------------------------------------------------"));
                target.sendMessage(ChatUtil.color("&c&lYOU HAVE BEEN MUTED"));
                target.sendMessage(ChatUtil.color("&7Reason: &f" + reason));
                target.sendMessage(ChatUtil.color("&7Duration: &f" + formatDuration(duration)));
                target.sendMessage(ChatUtil.color("&8&m--------------------------------------------------"));
            }

        } else if (type == Punishment.Type.KICK) {
            if (target != null) {
                target.kickPlayer(ChatUtil.color(
                        "&c&lKICKED\n\n&7Reason: &f" + reason + "\n&7Issued by: &f" + issuer.getName()
                ));
            }

        } else if (type == Punishment.Type.WARN) {
            if (target != null) {
                target.sendMessage(ChatUtil.color("&8&m--------------------------------------------------"));
                target.sendMessage(ChatUtil.color("&e&lWARNING"));
                target.sendMessage(ChatUtil.color("&7Reason: &f" + reason));
                target.sendMessage(ChatUtil.color("&7Issued by: &f" + issuer.getName()));
                target.sendMessage(ChatUtil.color("&8&m--------------------------------------------------"));
            }
        }

        issuer.sendMessage(ChatUtil.color(
                "&a✔ Punished &f" + targetName
                        + " &8| &e" + type.name()
                        + " &8| &f" + reason
                        + " &8| &7" + formatDuration(duration)
        ));
    }

    // Overload for permanent / no duration
    public void issuePunishment(String targetName, UUID targetUUID,
                                CommandSender issuer, Punishment.Type type, String reason) {
        issuePunishment(targetName, targetUUID, issuer, type, reason, -1L);
    }

    // ─────────────────────────────────────────────
    // REVOKE
    // ─────────────────────────────────────────────

    /**
     * @param countsTowardLadder false = staff error/false ban, does not escalate ladder
     */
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
                found = true;
            }
        }

        if (found) {
            saveData();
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

    // Backwards-compatible overload — defaults to counting toward ladder
    public void revokePunishment(CommandSender issuer, String targetName,
                                 UUID targetUUID, Punishment.Type type) {
        revokePunishment(issuer, targetName, targetUUID, type, true);
    }

    // ─────────────────────────────────────────────
    // QUERY
    // ─────────────────────────────────────────────

    /**
     * Returns the active punishment and auto-expires it if overdue.
     */
    public Punishment getActivePunishment(UUID uuid, Punishment.Type type) {
        List<Punishment> list = getHistory(uuid);
        for (Punishment p : list) {
            if (p.getType() != type || !p.isActive()) continue;
            if (p.getExpiry() != -1L && System.currentTimeMillis() > p.getExpiry()) {
                // Auto-expire — mark inactive, don't remove from history
                p.setActive(false);
                saveData();
                continue;
            }
            return p;
        }
        return null;
    }

    public boolean isMuted(Player player) {
        return player != null && getActivePunishment(player.getUniqueId(), Punishment.Type.MUTE) != null;
    }

    /** Sends the standard mute notice. Returns true if the player is muted. */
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
        // Resolve name once, then filter in-memory — no blocking I/O per entry
        String staffName = Bukkit.getOfflinePlayer(staffUUID).getName();
        if (staffName == null) return Collections.emptyList();
        List<Punishment> all = new ArrayList<>();
        for (List<Punishment> list : historyCache.values()) {
            for (Punishment p : list) {
                if (staffName.equalsIgnoreCase(p.getIssuer())) all.add(p);
            }
        }
        return all;
    }

    public void resetLadder(UUID uuid, Punishment.Type type) {
        getHistory(uuid).removeIf(p -> p.getType() == type);
        saveData();
    }

    // ─────────────────────────────────────────────
    // TEMPLATES — for GUI access
    // ─────────────────────────────────────────────

    public Map<String, Long> getBanTemplates()  { return banTemplates; }
    public Map<String, Long> getMuteTemplates() { return muteTemplates; }
    public Map<String, List<Long>> getLadders() { return ladders; }
    public Set<String> getCategories()          { return ladders.keySet(); }

    // ─────────────────────────────────────────────
    // UTILS
    // ─────────────────────────────────────────────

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
}
