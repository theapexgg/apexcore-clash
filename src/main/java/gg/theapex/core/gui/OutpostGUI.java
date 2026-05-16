package gg.theapex.core.gui;

import gg.theapex.core.ApexCore;
import gg.theapex.core.data.Clan;
import gg.theapex.core.data.Outpost;
import gg.theapex.core.data.Outpost.*;
import gg.theapex.core.utils.ChatUtil;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.Material;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.util.*;

public class OutpostGUI {

    public static final String TITLE = ChatUtil.color("&8\u00BB &6&lOUTPOST &8\u00AB &7Territory");

    private static final String BAR = ChatColor.DARK_GRAY + "\u25ac\u25ac\u25ac\u25ac\u25ac\u25ac\u25ac\u25ac\u25ac\u25ac\u25ac\u25ac\u25ac\u25ac\u25ac\u25ac\u25ac\u25ac\u25ac\u25ac\u25ac\u25ac\u25ac\u25ac";

    private final ApexCore plugin;

    public OutpostGUI(ApexCore plugin) {
        this.plugin = plugin;
    }

    // =========================================================================
    // OPEN
    // =========================================================================

    public void open(Player p) {
        Collection<Outpost> all = plugin.getOutpostManager().getAllOutposts();
        List<Outpost> visible = new ArrayList<Outpost>();
        for (Outpost op : all) {
            if (!op.isHidden()) visible.add(op);
        }

        Inventory inv = Bukkit.createInventory(null, 54, TITLE);
        fillBackground(inv);

        // Header item — slot 4
        inv.setItem(4, buildHeaderItem());

        // Outpost items centered in row 2 (inner slots 19–25)
        int[] slots = centeredSlots(visible.size());
        Clan playerClan = plugin.getClanManager() != null
                ? plugin.getClanManager().getClanByPlayer(p) : null;

        for (int i = 0; i < visible.size() && i < slots.length; i++) {
            inv.setItem(slots[i], buildOutpostItem(visible.get(i), playerClan));
        }

        // Info item — slot 49
        inv.setItem(49, buildInfoItem());

        p.openInventory(inv);
    }

    /** Centers up to 7 items in the inner slots (19–25) of row 2. */
    private int[] centeredSlots(int count) {
        int[] inner = {19, 20, 21, 22, 23, 24, 25};
        int n = Math.min(count, inner.length);
        if (n == 0) return new int[0];
        int start = (inner.length - n) / 2;
        int[] out = new int[n];
        for (int i = 0; i < n; i++) out[i] = inner[start + i];
        return out;
    }

    // =========================================================================
    // OUTPOST ITEM
    // =========================================================================

    private ItemStack buildOutpostItem(Outpost op, Clan viewerClan) {
        Clan owner  = plugin.getOutpostManager().getOutpostOwner(op.getId());
        int  pct    = op.getPercentage();
        boolean contested = pct > 0 && pct < 100;
        boolean secured   = owner != null && !contested;
        boolean isYours   = secured && viewerClan != null && owner.getId().equals(viewerClan.getId());

        List<String> lore = new ArrayList<String>();
        lore.add(BAR);

        // Role tagline
        String role = roleTagline(op.getId());
        if (role != null) lore.add(role);
        lore.add("");

        // Buffs
        Map<OutpostBuffType, BuffConfig> buffs = op.getBuffs();
        if (!buffs.isEmpty()) {
            lore.add(c("&6&lPassive Buff" + (buffs.size() > 1 ? "s" : "")));
            for (BuffConfig buff : buffs.values()) {
                lore.add(c("  &8\u25b8 " + formatBuff(buff)));
            }
            lore.add("");
        }

        // Rewards
        Map<OutpostRewardType, RewardConfig> rewards = op.getRewards();
        if (!rewards.isEmpty()) {
            lore.add(c("&6&lPeriodic Reward"));
            for (Map.Entry<OutpostRewardType, RewardConfig> e : rewards.entrySet()) {
                lore.add(c("  &8\u25b8 " + formatReward(op, e.getValue())));
                if (secured) {
                    String timer = plugin.getOutpostManager().getNextRewardTime(op.getId(), e.getKey());
                    if (timer != null && !timer.isEmpty() && !timer.equals("N/A")) {
                        lore.add(c("  &8\u25b8 &7Next &8\u00bb &e" + timer));
                    }
                }
            }
            lore.add("");
        }

        // Lock rule
        String lockLine = lockSummary(op);
        lore.add(c("&6&lLock Rule"));
        lore.add(c("  &8\u25b8 " + lockLine));
        lore.add("");

        lore.add(BAR);

        // Status
        if (contested && owner == null) {
            lore.add(c("  &fStatus   &8\u00bb &e&lCAPTURING"));
            lore.add(c("  &fProgress &8\u00bb " + progressBar(pct)));
        } else if (contested) {
            lore.add(c("  &fStatus   &8\u00bb &c&lCONTESTED"));
            lore.add(c("  &fHeld by  &8\u00bb &6" + owner.getName()));
            lore.add(c("  &fProgress &8\u00bb " + progressBar(pct)));
        } else if (secured) {
            String statusLabel = isYours ? "&a&lYOURS" : "&a&lSECURED";
            lore.add(c("  &fStatus   &8\u00bb " + statusLabel));
            lore.add(c("  &fHeld by  &8\u00bb &6" + owner.getName()));
        } else {
            lore.add(c("  &fStatus   &8\u00bb &7NEUTRAL"));
            lore.add(c("  &fHeld by  &8\u00bb &7None"));
        }

        lore.add(BAR);

        // Hidden ID for GUIListener lookup
        lore.add(ChatColor.DARK_GRAY + op.getId());

        // Name color based on ownership
        String prefix;
        if (isYours)          prefix = "&a&l";
        else if (secured)     prefix = "&c&l";
        else if (contested)   prefix = "&e&l";
        else                  prefix = "&7&l";

        Material mat = iconMaterial(op.getId());
        ItemStack item = new ItemStack(mat);
        ItemMeta meta = item.getItemMeta();
        meta.setDisplayName(c(prefix + op.getDisplayName()));
        meta.setLore(lore);
        if (owner != null) {
            meta.addEnchant(Enchantment.DURABILITY, 1, true);
            meta.addItemFlags(ItemFlag.HIDE_ENCHANTS);
        }
        meta.addItemFlags(ItemFlag.HIDE_ATTRIBUTES);
        item.setItemMeta(meta);
        return item;
    }

    // =========================================================================
    // PER-OUTPOST METADATA  (keyed on config id, not display name)
    // =========================================================================

    /** Thematic icon per config outpost ID. */
    private Material iconMaterial(String id) {
        switch (id.toLowerCase(Locale.ROOT)) {
            case "arsenal": return Material.IRON_SWORD;
            case "forge":   return Material.NETHER_STAR;   // Shrine outpost
            case "shrine":  return Material.COMPASS;        // Drip outpost
            case "mint":    return Material.EMERALD;
            case "vault":   return Material.EXP_BOTTLE;    // Forge outpost
            default:        return Material.BEACON;
        }
    }

    /** Short role description per config outpost ID. */
    private String roleTagline(String id) {
        switch (id.toLowerCase(Locale.ROOT)) {
            case "arsenal": return c("&c\u2694 &7Combat Advantage &8\u2014 &7makes your clan hit harder");
            case "forge":   return c("&e\u2726 &7Clan Progression &8\u2014 &7accelerates season ranking");
            case "shrine":  return c("&a\u21ba &7Constant Conflict &8\u2014 &7always capturable, pure pts");
            case "mint":    return c("&2$ &7Economic Edge &8\u2014 &7money multiplier outpost");
            case "vault":   return c("&b\u2605 &7Utility &8& &7Sustain &8\u2014 &7XP, comfort, defence");
            default:        return null;
        }
    }

    private String lockSummary(Outpost op) {
        switch (op.getPostCaptureLockMode()) {
            case NONE:
                return c("&aNone &8\u2014 &7always contestable after capture");
            case REWARD_AWARE: {
                long skipMs = op.getLockSkipRewardWithinMs() >= 0L
                        ? op.getLockSkipRewardWithinMs()
                        : plugin.getConfig().getLong("outposts.reward-lock-skip-within-ms", 900000L);
                return c("&eSkipped &7if next payout is within &f" + (skipMs / 60000L) + "m");
            }
            case NORMAL:
            default: {
                long globalLock = plugin.getConfig().getLong("outposts.lock-duration-ms", 900000L);
                long lockMs = op.resolvePostCaptureLockMs(globalLock);
                return c("&f" + (lockMs / 60000L) + "min &7post-capture, then contestable");
            }
        }
    }

    // =========================================================================
    // BUFF / REWARD FORMATTING
    // =========================================================================

    private String formatBuff(BuffConfig buff) {
        switch (buff.getType()) {
            case DAMAGE_BOOST:
                return c("&c+" + buff.getDouble("percent", 0) + "% Damage Dealt");
            case DAMAGE_REDUCTION:
                return c("&b-" + buff.getDouble("percent", 0) + "% Damage Taken");
            case COIN_BOOST: {
                double pct = buff.getDouble("percent", 0);
                return c("&6" + String.format(Locale.US, "%.2fx", 1.0 + pct / 100.0) + " Kill Money");
            }
            case POINTS_BOOST:
                return c("&e+" + buff.getDouble("percent", 0) + "% Clan Points");
            case XP_BOOST: {
                double pct = buff.getDouble("percent", 0);
                return c("&b" + String.format(Locale.US, "%.1fx", 1.0 + pct / 100.0) + " Vanilla XP");
            }
            case NO_HUNGER:
                return c("&aNo Hunger Loss");
            case SPEED:
                return c("&aSpeed " + roman(buff.getInt("level", 1)));
            case REGENERATION:
                return c("&dRegeneration " + roman(buff.getInt("level", 1)));
            case FIRE_RESISTANCE:
                return c("&6Fire Resistance");
            case ABSORPTION:
                return c("&eAbsorption " + roman(buff.getInt("level", 1)));
            default:
                return c("&7" + buff.getType().name());
        }
    }

    private String formatReward(Outpost op, RewardConfig reward) {
        String cadence = plugin.getOutpostManager().describeRewardCadence(reward);
        switch (reward.getType()) {
            case MONEY_PERIODIC:
                return c("&a$" + String.format("%,d", reward.getInt("amount", 1000))
                        + " &7\u2192 clan bank " + cadence);
            case CRATE_KEYS:
                if (reward.getBoolean("use-weighted-keys", false)) {
                    int bk   = reward.getInt("base-keys", 1);
                    double ch = reward.getDouble("bonus-third-chance", 0.0) * 100.0;
                    return c("&e" + bk + " weighted key" + (bk != 1 ? "s" : "")
                            + " &8(+" + String.format("%.0f", ch) + "% bonus) &7\u2192 vault " + cadence);
                }
                return c("&e" + reward.getInt("amount", 1) + "x "
                        + reward.getString("crate", "vote").toUpperCase()
                        + " key &7\u2192 vault " + cadence);
            case LOOT_DROP:
                return c("&6Combat supply &7\u2192 vault " + cadence);
            case CLAN_POINTS_DRIP: {
                String next = plugin.getOutpostManager().getClanPointsDripNextAmountColored(op.getId());
                return c(next + " &7clan pts " + cadence);
            }
            default:
                return c("&7" + reward.getType().name());
        }
    }

    // =========================================================================
    // PROGRESS BAR
    // =========================================================================

    private String progressBar(int percent) {
        int total  = 16;
        int filled = (int) ((percent / 100.0) * total);
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < total; i++) {
            sb.append(i < filled ? ChatColor.YELLOW : ChatColor.DARK_GRAY).append("\u258c");
        }
        sb.append(ChatColor.WHITE).append(" ").append(percent).append("%");
        return sb.toString();
    }

    // =========================================================================
    // HEADER / INFO ITEMS
    // =========================================================================

    private ItemStack buildHeaderItem() {
        ItemStack item = new ItemStack(Material.BEACON);
        ItemMeta meta = item.getItemMeta();
        meta.setDisplayName(c("&6&lTERRITORY CONTROL"));
        List<String> lore = new ArrayList<String>();
        lore.add(BAR);
        lore.add(c("&7Capture &eoutposts &7to earn buffs and rewards"));
        lore.add(c("&7for your clan. Only clans can capture."));
        lore.add("");
        lore.add(c("&8\u25b8 &7Sites go &cneutral &7after &f2 hours &7of no activity."));
        lore.add(c("&8\u25b8 &7Rewards route to &eclan vault &7or &ebank&7."));
        lore.add(BAR);
        meta.setLore(lore);
        meta.addItemFlags(ItemFlag.HIDE_ATTRIBUTES);
        item.setItemMeta(meta);
        return item;
    }

    private ItemStack buildInfoItem() {
        ItemStack item = new ItemStack(Material.BOOK);
        ItemMeta meta = item.getItemMeta();
        meta.setDisplayName(c("&6&lHow to Capture"));
        List<String> lore = new ArrayList<String>();
        lore.add(BAR);
        lore.add(c(" &7Stand in the &6capture zone &7with"));
        lore.add(c(" &7clanmates until progress hits &a100%&7."));
        lore.add("");
        lore.add(c(" &8\u25b8 &7Solo players cannot take progress."));
        lore.add(c(" &8\u25b8 &7More clanmates = faster capture."));
        lore.add(c(" &8\u25b8 &7Enemy players contest and slow you down."));
        lore.add(BAR);
        meta.setLore(lore);
        item.setItemMeta(meta);
        return item;
    }

    // =========================================================================
    // BACKGROUND
    // =========================================================================

    private void fillBackground(Inventory inv) {
        ItemStack dark  = borderPane((short) 7);
        ItemStack black = borderPane((short) 15);

        for (int i = 0; i < 54; i++) inv.setItem(i, dark);
        for (int i = 0;  i < 9;  i++) inv.setItem(i, black);          // top row
        for (int i = 45; i < 54; i++) inv.setItem(i, black);          // bottom row
        for (int i = 0;  i < 54; i += 9) inv.setItem(i, black);       // left col
        for (int i = 8;  i < 54; i += 9) inv.setItem(i, black);       // right col
    }

    private ItemStack borderPane(short data) {
        ItemStack pane = new ItemStack(Material.STAINED_GLASS_PANE, 1, data);
        ItemMeta meta = pane.getItemMeta();
        meta.setDisplayName(" ");
        pane.setItemMeta(meta);
        return pane;
    }

    // =========================================================================
    // HELPERS
    // =========================================================================

    private String c(String s) {
        return ChatColor.translateAlternateColorCodes('&', s);
    }

    private String roman(int n) {
        switch (n) {
            case 1: return "I";
            case 2: return "II";
            case 3: return "III";
            default: return String.valueOf(n);
        }
    }

    // =========================================================================
    // STATIC — ID RESOLVER  (used by GUIListener to map clicked item → outpost)
    // =========================================================================

    public static String getOutpostIdFromItem(ApexCore plugin, ItemStack item) {
        if (item == null || !item.hasItemMeta()) return null;
        ItemMeta meta = item.getItemMeta();
        if (meta.hasLore()) {
            List<String> lore = meta.getLore();
            for (int i = lore.size() - 1; i >= 0; i--) {
                String stripped = ChatColor.stripColor(lore.get(i)).trim().toLowerCase(Locale.ROOT);
                if (stripped.isEmpty()) continue;
                if (plugin.getOutpostManager().getOutpost(stripped) != null) return stripped;
            }
        }
        if (meta.hasDisplayName()) {
            String disp = ChatColor.stripColor(meta.getDisplayName()).trim();
            for (Outpost op : plugin.getOutpostManager().getAllOutposts()) {
                if (op.getDisplayName().equalsIgnoreCase(disp)) return op.getId();
            }
        }
        return null;
    }
}
