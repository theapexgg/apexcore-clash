package gg.theapex.core.commands;

import gg.theapex.core.ApexCore;
import gg.theapex.core.boss.BossEvent;
import gg.theapex.core.boss.BossTier;
import gg.theapex.core.managers.BossManager;
import gg.theapex.core.utils.ChatUtil;
import org.bukkit.Location;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;

import java.util.*;

/**
 * /boss — admin command for the tiered boss system.
 *
 * Subcommands:
 *   spawn [tier1|tier2|tier3]            — spawn a boss (default tier1)
 *   stop [reason]                        — force-end the active encounter
 *   status                               — active tier, phase, HP%
 *   setlocation [tier1|tier2|tier3]      — save your location as that tier's spawn
 *   reload                               — reload config
 *   info [tier1|tier2|tier3]             — per-tier config summary
 */
public class BossCommand implements CommandExecutor, TabCompleter {

    private static final String PERM   = "apex.admin";
    private static final String PREFIX = BossManager.PREFIX;

    private static final List<String> TIERS = Arrays.asList("tier1", "tier2", "tier3");

    private final ApexCore plugin;

    public BossCommand(ApexCore plugin) {
        this.plugin = plugin;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command cmd, String label, String[] args) {
        BossManager bm = plugin.getBossManager();

        if (!sender.hasPermission(PERM)) {
            sender.sendMessage(PREFIX + cc(" &cNo permission."));
            return true;
        }

        if (args.length == 0) { sendHelp(sender); return true; }

        switch (args[0].toLowerCase()) {

            // ── spawn [tier] ───────────────────────────────────────────────────
            case "spawn": {
                BossTier tier = parseTier(args, 1, BossTier.TIER_1);
                bm.spawnBoss(sender, tier, "manual/" + tier.configKey);
                break;
            }

            // ── stop [reason] ──────────────────────────────────────────────────
            case "stop": {
                String reason = args.length > 1
                        ? String.join(" ", Arrays.copyOfRange(args, 1, args.length))
                        : "Stopped by " + sender.getName();
                bm.stopBoss(sender, reason);
                break;
            }

            // ── status ─────────────────────────────────────────────────────────
            case "status": {
                if (!bm.isActive()) {
                    sender.sendMessage(PREFIX + cc(" &8| &7No active encounter."));
                    return true;
                }
                BossEvent ev   = bm.getActiveEvent();
                BossTier  tier = bm.getActiveTier();
                sender.sendMessage("");
                sender.sendMessage(cc("&6&lAPEX &8| &6&lBoss Status"));
                sender.sendMessage(cc("&8| &7Tier   &8| &f") + tier.displayName);
                sender.sendMessage(cc("&8| &7Phase  &8| &f") + ev.getPhase().name());
                sender.sendMessage(cc("&8| &7Health &8| &f") + ev.getBossHpPercentRounded() + "%");
                sender.sendMessage("");
                break;
            }

            // ── setlocation [tier] ─────────────────────────────────────────────
            case "setlocation": {
                if (!(sender instanceof Player)) {
                    sender.sendMessage(PREFIX + cc(" &cIn-game only."));
                    return true;
                }
                BossTier tier = parseTier(args, 1, BossTier.TIER_1);
                Location loc  = ((Player) sender).getLocation();
                bm.setSpawnLocation(loc, tier, sender);
                break;
            }

            // ── reload ─────────────────────────────────────────────────────────
            case "reload": {
                bm.reload();
                sender.sendMessage(PREFIX + cc(" &aConfig reloaded."));
                break;
            }

            // ── info [tier] ────────────────────────────────────────────────────
            case "info": {
                if (args.length >= 2) {
                    BossTier tier = parseTier(args, 1, null);
                    if (tier == null) {
                        sender.sendMessage(PREFIX + cc(" &cUnknown tier. Use: tier1, tier2, tier3."));
                        return true;
                    }
                    sendTierInfo(sender, bm, tier);
                } else {
                    // Print summary for all tiers
                    for (BossTier t : BossTier.values()) sendTierInfo(sender, bm, t);
                }
                break;
            }

            default:
                sendHelp(sender);
                break;
        }
        return true;
    }

    private void sendTierInfo(CommandSender s, BossManager bm, BossTier tier) {
        Location spawn = bm.getTierSpawn(tier);
        String spawnStr = spawn != null
                ? String.format("%.0f, %.0f, %.0f", spawn.getX(), spawn.getY(), spawn.getZ())
                : cc("&cnot set");

        s.sendMessage("");
        s.sendMessage(cc(tier.colorTag + "&l" + tier.plainName + " &8| &7Config"));
        s.sendMessage(cc("&8| &7Spawn   &8| &f") + spawnStr);
        s.sendMessage(cc("&8| &7Health  &8| &f") + (int) bm.getTierHealth(tier));
        s.sendMessage(cc("&8| &7Radius  &8| &f") + bm.getTierZoneRadius(tier));
        s.sendMessage(cc("&8| &7Timeout &8| &f") + bm.getTierTimeout(tier) + "s");
        s.sendMessage(cc("&8| &7Min dmg &8| &f") + bm.getTierMinContribution(tier));
        s.sendMessage(cc("&8| &7Schedule:"));
        List<String> sched = bm.getTierSchedule(tier);
        if (sched.isEmpty()) {
            s.sendMessage(cc("    &8- &7(none)"));
        } else {
            for (String t : sched) s.sendMessage(cc("    &8- &f") + t);
        }
        s.sendMessage(cc("&8| &7Rewards:"));
        String[] ranks = tier == BossTier.TIER_1
                ? new String[]{"first", "second", "third", "participation"}
                : new String[]{"first", "second", "third", "fourth", "fifth", "participation"};
        for (String rank : ranks) {
            double money = bm.getTierRewardMoney(tier, rank);
            String key   = bm.getTierRewardKey(tier, rank);
            int    kc    = bm.getTierRewardKeyCount(tier, rank);
            StringBuilder line = new StringBuilder(cc("    &8- &e") + rank + "&8: ");
            if (money > 0) line.append(cc("&a$")).append(String.format("%,.0f", money)).append(" ");
            if (kc    > 0) line.append(cc("&e+")).append(kc).append("x ").append(key).append(" ");
            s.sendMessage(line.toString().trim());
        }
        if (tier == BossTier.TIER_3) {
            double dcm = bm.getDeathChestMoney();
            String dck = bm.getDeathChestKey();
            int dckc   = bm.getDeathChestKeyCount();
            s.sendMessage(cc("    &8- &5death-chest&8: &a$") + String.format("%,.0f", dcm)
                    + (dckc > 0 ? cc(" &e+") + dckc + "x " + dck : ""));
        }
        s.sendMessage("");
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command cmd, String alias, String[] args) {
        if (!sender.hasPermission(PERM)) return Collections.emptyList();
        if (args.length == 1) {
            return Arrays.asList("spawn", "stop", "status", "setlocation", "reload", "info");
        }
        if (args.length == 2) {
            String sub = args[0].toLowerCase();
            if (sub.equals("spawn") || sub.equals("setlocation") || sub.equals("info")) {
                return TIERS;
            }
        }
        return Collections.emptyList();
    }

    // ── Helpers ────────────────────────────────────────────────────────────────

    private BossTier parseTier(String[] args, int idx, BossTier fallback) {
        if (args.length > idx) {
            BossTier t = BossTier.fromKey(args[idx]);
            if (t != null) return t;
        }
        return fallback;
    }

    private void sendHelp(CommandSender s) {
        s.sendMessage("");
        s.sendMessage(cc("&6&lAPEX &8| &6&lBoss Admin"));
        s.sendMessage("");
        s.sendMessage(cc("&e/boss spawn [tier1|tier2|tier3]        &8| &7Spawn a boss"));
        s.sendMessage(cc("&e/boss stop [reason]                    &8| &7Force-end encounter"));
        s.sendMessage(cc("&e/boss status                           &8| &7Active tier, phase, HP%"));
        s.sendMessage(cc("&e/boss setlocation [tier1|tier2|tier3]  &8| &7Save spawn for tier"));
        s.sendMessage(cc("&e/boss reload                           &8| &7Reload config"));
        s.sendMessage(cc("&e/boss info [tier1|tier2|tier3]         &8| &7Config summary"));
        s.sendMessage("");
        s.sendMessage(cc("&7Config path: &fboss.tiers.<tier>.*"));
        s.sendMessage("");
    }

    private static String cc(String s) { return ChatUtil.color(s); }
}
