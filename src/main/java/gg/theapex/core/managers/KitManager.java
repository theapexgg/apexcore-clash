package gg.theapex.core.managers;

import gg.theapex.core.ApexCore;
import gg.theapex.core.data.PlayerData;
import gg.theapex.core.utils.ChatUtil;
import gg.theapex.core.utils.ItemBuilder;
import gg.theapex.core.utils.StackableItemUtil;
import gg.theapex.core.utils.TitleUtils;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.Player;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.inventory.*;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.potion.Potion;
import org.bukkit.potion.PotionType;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.scheduler.BukkitTask;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

public class KitManager {

    private final ApexCore plugin;
    private final Map<String, Kit> kitMap = new ConcurrentHashMap<>();
    private final List<Kit> allKits = new ArrayList<>();
    private final Set<UUID> claiming = Collections.newSetFromMap(new ConcurrentHashMap<>());
    private final Map<UUID, String> kitReminderSignature = new ConcurrentHashMap<>();
    private BukkitTask kitReminderTask;

    // ── GUI titles ─────────────────────────────────────────────────────────────
    public static final String HUB_TITLE     = ChatUtil.color("&8» &6&lKIT MENU &8«");
    public static final String PREVIEW_PREFIX = ChatUtil.color("&8Preview &8» &f");

    // ── Messaging prefix ──────────────────────────────────────────────────────
    private static final String PREFIX = ChatUtil.channel("KITS");

    /** Paid rank tiers (low → high). Higher tiers inherit all kits below. */
    private static final String[] RANK_TIER_PERMS = {
            "apex.rank.warrior", "apex.rank.vanguard", "apex.rank.serpent", "apex.rank.apex"
    };
    private static final String[][] RANK_TIER_KITS = {
            {"warrior247", "warriordaily", "warriorweekly"},
            {"vanguard247", "vanguarddaily", "vanguardweekly"},
            {"serpent247", "serpentdaily", "serpentweekly"},
            {"apex247", "apexdaily", "apexweekly"},
    };

    // ── First-login loadout (held separately — not in the kit menu) ───────────
    private KitLoadout firstLoginLoadout;

    public KitManager(ApexCore plugin) {
        this.plugin = plugin;
        buildFirstLoginLoadout();
        registerKits();
        startKitReminderTask();
    }

    public void shutdown() {
        if (kitReminderTask != null) {
            kitReminderTask.cancel();
            kitReminderTask = null;
        }
        kitReminderSignature.clear();
    }

    // ==========================================================================
    // FIRST-LOGIN KIT
    // ==========================================================================

    private void buildFirstLoginLoadout() {
        firstLoginLoadout = new KitLoadout()
                .helm(armor(Material.IRON_HELMET, 1, 1))
                .chest(armor(Material.IRON_CHESTPLATE, 1, 1))
                .legs(armor(Material.IRON_LEGGINGS, 1, 1))
                .boots(armor(Material.IRON_BOOTS, 1, 1))
                .weapon(weapon(Material.IRON_SWORD, 1, 0, 0))
                .extra(gapple(2), cooked(32));
    }

    public void giveFirstLoginKit(Player p) {
        firstLoginLoadout.equip(p);
        p.sendMessage(ChatUtil.color("&8&m━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━"));
        p.sendMessage(ChatUtil.color("  &6&lWELCOME TO &f&lAPEX KITPVP"));
        p.sendMessage(ChatUtil.color(""));
        p.sendMessage(ChatUtil.color("  &7You've received your &fFirst-Time Login Kit&7."));
        p.sendMessage(ChatUtil.color("  &7Fight, bank gear, unlock kits, and build your god set."));
        p.sendMessage(ChatUtil.color(""));
        p.sendMessage(ChatUtil.color("  &8» &7Type &f/kit &7to browse all kits."));
        p.sendMessage(ChatUtil.color("  &8» &7Store: &fstore.theapex.gg"));
        p.sendMessage(ChatUtil.color("&8&m━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━"));
        TitleUtils.sendTitle(p, "&6&lWELCOME", "&7Your starter kit is ready.", 10, 60, 15);
        p.playSound(p.getLocation(), Sound.LEVEL_UP, 1f, 1f);
    }

    // ==========================================================================
    // RESPAWN KIT
    // ==========================================================================

    /** Returns the ID of the best kit this player can use without cooldown gating. */
    public String getBestRespawnKitId(Player p) {
        if (p.hasPermission("apex.rank.apex"))      return "apex247";
        if (p.hasPermission("apex.rank.serpent"))   return "serpent247";
        if (p.hasPermission("apex.rank.vanguard"))  return "vanguard247";
        if (p.hasPermission("apex.rank.warrior"))   return "warrior247";
        if (canUseLevelKit(p, "legend"))    return "legend";
        if (canUseLevelKit(p, "platinum"))  return "platinum";
        if (canUseLevelKit(p, "gold"))      return "gold";
        if (canUseLevelKit(p, "silver"))    return "silver";
        if (canUseLevelKit(p, "bronze"))    return "bronze";
        return "default";
    }

    /**
     * Silently clears the inventory and equips the player's best respawn kit.
     * Does NOT consume cooldown and fires no GUI messages — purely a respawn restore.
     */
    public void autoEquipRespawnKit(Player p) {
        if (!p.isOnline()) return;
        p.getInventory().clear();
        p.getInventory().setArmorContents(new ItemStack[4]);
        Kit kit = getKit(getBestRespawnKitId(p));
        if (kit != null) kit.applyFresh(p);
    }

    // ==========================================================================
    // KIT REGISTRATION
    // ==========================================================================

    private void registerKits() {

        // ── Free kits ──────────────────────────────────────────────────────────
        reg("default", "&7Default", "&7Starter combat kit.\n&7Free for all players.", Material.IRON_SWORD, 10, null, 0,
                new KitLoadout()
                        .helm(armor(Material.IRON_HELMET, 0, 0)).chest(armor(Material.IRON_CHESTPLATE, 0, 0))
                        .legs(armor(Material.IRON_LEGGINGS, 0, 0)).boots(armor(Material.IRON_BOOTS, 0, 0))
                        .weapon(weapon(Material.IRON_SWORD, 0, 0, 0))
                        .bow(new ItemStack(Material.BOW))
                        .extra(gapple(5), cooked(32), arrows(32)));

        reg("defaultweekly", "&aWeekly Kit", "&7Better gear, free once per &e7 days&7.", Material.IRON_SWORD, 604800, null, 0,
                new KitLoadout()
                        .helm(armor(Material.IRON_HELMET, 2, 1)).chest(armor(Material.IRON_CHESTPLATE, 2, 1))
                        .legs(armor(Material.IRON_LEGGINGS, 2, 1)).boots(armor(Material.IRON_BOOTS, 2, 1))
                        .weapon(weapon(Material.IRON_SWORD, 2, 0, 1))
                        .bow(new ItemStack(Material.BOW))
                        .extra(gapple(6), cooked(32), arrows(32), fishrod()));

        reg("defaultmonthly", "&6Monthly Kit", "&7Premium loot, free once per &e30 days&7.", Material.DIAMOND_SWORD, 2592000, null, 0,
                new KitLoadout()
                        .helm(armor(Material.IRON_HELMET, 3, 1)).chest(armor(Material.IRON_CHESTPLATE, 3, 1))
                        .legs(armor(Material.IRON_LEGGINGS, 3, 1)).boots(armor(Material.IRON_BOOTS, 3, 1))
                        .weapon(weapon(Material.IRON_SWORD, 3, 0, 1))
                        .bow(bow(3, 2, 2))
                        .extra(gapple(8), cooked(32), arrows(32), fishrod()));

        // ── XP progression kits ────────────────────────────────────────────────
        reg("bronze", "&eBronze", "&7Requires &eLevel 10&7.\nIron armor, Sharp II sword.", Material.STONE_SWORD, 140, null, 10,
                new KitLoadout()
                        .helm(armor(Material.IRON_HELMET, 2, 1)).chest(armor(Material.IRON_CHESTPLATE, 2, 1))
                        .legs(armor(Material.IRON_LEGGINGS, 1, 1)).boots(armor(Material.IRON_BOOTS, 2, 1))
                        .weapon(weapon(Material.IRON_SWORD, 2, 0, 0))
                        .bow(new ItemStack(Material.BOW))
                        .extra(gapple(5), cooked(32), arrows(32), fishrod()));

        reg("silver", "&fSilver", "&7Requires &eLevel 25&7.\nFull Iron Prot I, Sharp II.", Material.IRON_SWORD, 140, null, 25,
                new KitLoadout()
                        .helm(armor(Material.IRON_HELMET, 2, 1)).chest(armor(Material.IRON_CHESTPLATE, 1, 1))
                        .legs(armor(Material.IRON_LEGGINGS, 1, 1)).boots(armor(Material.IRON_BOOTS, 2, 1))
                        .weapon(weapon(Material.IRON_SWORD, 2, 0, 0))
                        .bow(new ItemStack(Material.BOW))
                        .extra(gapple(6), cooked(32), arrows(32), fishrod()));

        reg("gold", "&6Gold", "&7Requires &eLevel 50&7.\nIron Prot II + Diamond Sharp II.", Material.GOLD_SWORD, 140, null, 50,
                new KitLoadout()
                        .helm(armor(Material.IRON_HELMET, 2, 1)).chest(armor(Material.IRON_CHESTPLATE, 2, 1))
                        .legs(armor(Material.IRON_LEGGINGS, 2, 1)).boots(armor(Material.IRON_BOOTS, 2, 1))
                        .weapon(weapon(Material.DIAMOND_SWORD, 2, 0, 0))
                        .bow(new ItemStack(Material.BOW))
                        .extra(gapple(8), cooked(32), arrows(32), fishrod()));

        reg("platinum", "&bPlatinum", "&7Requires &eLevel 75&7.\nIron Prot III + Diamond Sharp III.", Material.DIAMOND_SWORD, 140, null, 75,
                new KitLoadout()
                        .helm(armor(Material.IRON_HELMET, 3, 1)).chest(armor(Material.IRON_CHESTPLATE, 3, 1))
                        .legs(armor(Material.IRON_LEGGINGS, 3, 1)).boots(armor(Material.IRON_BOOTS, 3, 1))
                        .weapon(weapon(Material.DIAMOND_SWORD, 3, 0, 0))
                        .bow(new ItemStack(Material.BOW))
                        .extra(gapple(9), cooked(32), arrows(32), speed(1, 1)));

        reg("legend", "&d&lLEGEND", "&7Requires &eLevel 100&7.\nDiamond Prot III + Sharp IV.", Material.DIAMOND_SWORD, 140, null, 100,
                new KitLoadout()
                        .helm(armor(Material.DIAMOND_HELMET, 3, 2)).chest(armor(Material.DIAMOND_CHESTPLATE, 3, 2))
                        .legs(armor(Material.DIAMOND_LEGGINGS, 3, 2)).boots(armor(Material.DIAMOND_BOOTS, 3, 2))
                        .weapon(weapon(Material.DIAMOND_SWORD, 4, 0, 2))
                        .bow(bow(4, 1, 2))
                        .extra(gapple(10), cooked(32), arrows(64), speed(1, 2)));

        // ── Vanguard ──────────────────────────────────────────────────────────
        reg("vanguard247", "&dVanguard &724/7", "&7Default 24/7 kit.\nIron Prot II + Sharp II.",
                Material.DIAMOND_HELMET, 10, "apex.rank.vanguard", 0,
                new KitLoadout()
                        .helm(armor(Material.IRON_HELMET, 2, 1)).chest(armor(Material.IRON_CHESTPLATE, 2, 1))
                        .legs(armor(Material.IRON_LEGGINGS, 2, 1)).boots(armor(Material.IRON_BOOTS, 2, 1))
                        .weapon(weapon(Material.IRON_SWORD, 2, 0, 0))
                        .bow(new ItemStack(Material.BOW))
                        .extra(gapple(5), cooked(32), arrows(32), fishrod()));

        reg("vanguarddaily", "&dVanguard &7Daily", "&7Daily kit. Cooldown: &e24h&7.",
                Material.DIAMOND_HELMET, 86400, "apex.donator.daily", 0,
                new KitLoadout()
                        .helm(armor(Material.IRON_HELMET, 2, 1)).chest(armor(Material.IRON_CHESTPLATE, 2, 1))
                        .legs(armor(Material.IRON_LEGGINGS, 2, 1)).boots(armor(Material.IRON_BOOTS, 2, 1))
                        .weapon(weapon(Material.IRON_SWORD, 2, 0, 0))
                        .bow(new ItemStack(Material.BOW))
                        .extra(gapple(6), cooked(32), arrows(32), fishrod()));

        reg("vanguardweekly", "&dVanguard &7Weekly", "&7Weekly kit. Cooldown: &e7 days&7.",
                Material.DIAMOND_SWORD, 604800, "apex.donator.weekly", 0,
                new KitLoadout()
                        .helm(armor(Material.DIAMOND_HELMET, 2, 1)).chest(armor(Material.DIAMOND_CHESTPLATE, 1, 1))
                        .legs(armor(Material.DIAMOND_LEGGINGS, 1, 1)).boots(armor(Material.DIAMOND_BOOTS, 2, 1))
                        .weapon(weapon(Material.DIAMOND_SWORD, 2, 0, 0))
                        .bow(new ItemStack(Material.BOW))
                        .extra(gapple(8), cooked(32), arrows(32), fishrod()));

        // ── Warrior ───────────────────────────────────────────────────────────
        reg("warrior247", "&6Warrior &724/7", "&7Default 24/7 kit.\nIron Prot III + Sharp III.",
                Material.IRON_CHESTPLATE, 10, "apex.rank.warrior", 0,
                new KitLoadout()
                        .helm(armor(Material.IRON_HELMET, 3, 1)).chest(armor(Material.IRON_CHESTPLATE, 3, 1))
                        .legs(armor(Material.IRON_LEGGINGS, 3, 1)).boots(armor(Material.IRON_BOOTS, 3, 1))
                        .weapon(weapon(Material.IRON_SWORD, 3, 0, 0))
                        .bow(new ItemStack(Material.BOW))
                        .extra(gapple(6), cooked(32), arrows(40), fishrod()));

        reg("warriordaily", "&6Warrior &7Daily", "&7Daily kit. Cooldown: &e24h&7.",
                Material.IRON_HELMET, 86400, "apex.donator.daily", 0,
                new KitLoadout()
                        .helm(armor(Material.IRON_HELMET, 3, 2)).chest(armor(Material.IRON_CHESTPLATE, 3, 2))
                        .legs(armor(Material.IRON_LEGGINGS, 3, 2)).boots(armor(Material.IRON_BOOTS, 3, 2))
                        .weapon(weapon(Material.IRON_SWORD, 3, 0, 0))
                        .bow(new ItemStack(Material.BOW))
                        .extra(gapple(8), cooked(32), arrows(40), fishrod()));

        reg("warriorweekly", "&6Warrior &7Weekly", "&7Weekly kit. Cooldown: &e7 days&7.",
                Material.DIAMOND_SWORD, 604800, "apex.donator.weekly", 0,
                new KitLoadout()
                        .helm(armor(Material.DIAMOND_HELMET, 3, 2)).chest(armor(Material.DIAMOND_CHESTPLATE, 3, 2))
                        .legs(armor(Material.DIAMOND_LEGGINGS, 3, 2)).boots(armor(Material.DIAMOND_BOOTS, 3, 2))
                        .weapon(weapon(Material.DIAMOND_SWORD, 3, 0, 0))
                        .bow(bow(3, 1, 2))
                        .extra(gapple(10), cooked(32), arrows(48), fishrod()));

        // ── Serpent ───────────────────────────────────────────────────────────
        reg("serpent247", "&aSerpent &724/7", "&7Default 24/7 kit.\nIron Prot III + Sharp III Bow setup.",
                Material.BOW, 10, "apex.rank.serpent", 0,
                new KitLoadout()
                        .helm(armor(Material.IRON_HELMET, 3, 1)).chest(armor(Material.IRON_CHESTPLATE, 3, 1))
                        .legs(armor(Material.IRON_LEGGINGS, 3, 1)).boots(armor(Material.IRON_BOOTS, 3, 1))
                        .weapon(weapon(Material.IRON_SWORD, 3, 0, 0))
                        .bow(bow(2, 1, 1))
                        .extra(gapple(7), cooked(32), arrows(48), fishrod()));

        reg("serpentdaily", "&aSerpent &7Daily", "&7Daily kit. Cooldown: &e24h&7.",
                Material.DIAMOND_HELMET, 86400, "apex.donator.daily", 0,
                new KitLoadout()
                        .helm(armor(Material.IRON_HELMET, 3, 1)).chest(armor(Material.IRON_CHESTPLATE, 2, 1))
                        .legs(armor(Material.IRON_LEGGINGS, 2, 1)).boots(armor(Material.IRON_BOOTS, 3, 1))
                        .weapon(weapon(Material.IRON_SWORD, 2, 0, 0))
                        .bow(bow(3, 1, 1))
                        .extra(gapple(8), cooked(32), arrows(48), fishrod()));

        reg("serpentweekly", "&aSerpent &7Weekly", "&7Weekly kit. Cooldown: &e7 days&7.",
                Material.DIAMOND_SWORD, 604800, "apex.donator.weekly", 0,
                new KitLoadout()
                        .helm(armor(Material.DIAMOND_HELMET, 2, 1)).chest(armor(Material.DIAMOND_CHESTPLATE, 2, 1))
                        .legs(armor(Material.DIAMOND_LEGGINGS, 2, 1)).boots(armor(Material.DIAMOND_BOOTS, 2, 1))
                        .weapon(weapon(Material.DIAMOND_SWORD, 3, 0, 0))
                        .bow(bow(4, 1, 2))
                        .extra(gapple(10), cooked(32), arrows(64), fishrod()));

        reg("serpentmonthly", "&aSerpent &7Monthly", "&7Monthly kit. Cooldown: &e30 days&7.",
                Material.DIAMOND_SWORD, 2592000, "apex.donator.weekly", 0,
                new KitLoadout()
                        .helm(armor(Material.DIAMOND_HELMET, 2, 1)).chest(armor(Material.DIAMOND_CHESTPLATE, 2, 1))
                        .legs(armor(Material.DIAMOND_LEGGINGS, 2, 1)).boots(armor(Material.DIAMOND_BOOTS, 2, 1))
                        .weapon(weapon(Material.DIAMOND_SWORD, 3, 0, 0))
                        .bow(bow(4, 2, 2))
                        .extra(gapple(10), cooked(32), arrows(64), fishrod()));

        // ── Apex ──────────────────────────────────────────────────────────────
        reg("apex247", "&cAPEX &724/7", "&7Default 24/7 kit.\nIron Prot III Unb II + Diamond Sharp III.",
                Material.DIAMOND_CHESTPLATE, 10, "apex.rank.apex", 0,
                new KitLoadout()
                        .helm(armor(Material.IRON_HELMET, 3, 2)).chest(armor(Material.IRON_CHESTPLATE, 3, 2))
                        .legs(armor(Material.IRON_LEGGINGS, 3, 2)).boots(armor(Material.IRON_BOOTS, 3, 2))
                        .weapon(weapon(Material.DIAMOND_SWORD, 3, 0, 0))
                        .bow(bow(2, 1, 1))
                        .extra(gapple(8), cooked(32), arrows(40), fishrod()));

        reg("apexdaily", "&cAPEX &7Daily", "&7Daily kit. Cooldown: &e24h&7.",
                Material.DIAMOND_HELMET, 86400, "apex.donator.daily", 0,
                new KitLoadout()
                        .helm(armor(Material.IRON_HELMET, 3, 1)).chest(armor(Material.IRON_CHESTPLATE, 3, 1))
                        .legs(armor(Material.IRON_LEGGINGS, 3, 1)).boots(armor(Material.IRON_BOOTS, 3, 1))
                        .weapon(weapon(Material.IRON_SWORD, 3, 0, 0))
                        .bow(new ItemStack(Material.BOW))
                        .extra(gapple(9), cooked(32), arrows(40), fishrod()));

        reg("apexweekly", "&cAPEX &7Weekly", "&7Weekly kit. Cooldown: &e7 days&7.",
                Material.DIAMOND_SWORD, 604800, "apex.donator.weekly", 0,
                new KitLoadout()
                        .helm(armor(Material.DIAMOND_HELMET, 4, 3)).chest(armor(Material.DIAMOND_CHESTPLATE, 4, 3))
                        .legs(armor(Material.DIAMOND_LEGGINGS, 4, 3)).boots(armor(Material.DIAMOND_BOOTS, 4, 3))
                        .weapon(weapon(Material.DIAMOND_SWORD, 4, 0, 0))
                        .bow(apexGodBow())
                        .extra(gapple(12), cooked(32), arrows(48), fishrod()));

        reg("apexmonthly", "&cAPEX &7Monthly", "&7Monthly kit. Cooldown: &e30 days&7.",
                Material.DIAMOND_SWORD, 2592000, "apex.donator.weekly", 0,
                new KitLoadout()
                        .helm(armor(Material.DIAMOND_HELMET, 4, 3)).chest(armor(Material.DIAMOND_CHESTPLATE, 4, 3))
                        .legs(armor(Material.DIAMOND_LEGGINGS, 4, 3)).boots(armor(Material.DIAMOND_BOOTS, 4, 3))
                        .weapon(weapon(Material.DIAMOND_SWORD, 4, 0, 0))
                        .bow(apexGodBow())
                        .extra(gapple(12), cooked(32), arrows(48), fishrod()));

        // ── Bard ──────────────────────────────────────────────────────────────
        reg("bard", "&6Bard", "&7Support / Buff class.\nProt III Iron + Speed II.",
                Material.BLAZE_ROD, 43200, "apex.class.bard", 0,
                new KitLoadout()
                        .helm(bardArmor(Material.IRON_HELMET, 3)).chest(bardArmor(Material.IRON_CHESTPLATE, 3))
                        .legs(bardArmor(Material.IRON_LEGGINGS, 3)).boots(bardArmor(Material.IRON_BOOTS, 3))
                        .weapon(weapon(Material.IRON_SWORD, 3, 0, 0))
                        .extra(gapple(8), cooked(32), speed(2, 1)));

        reg("bardplus", "&6&lBard Plus", "&7Upgraded Bard class.\nProt V Iron + Speed II x2.",
                Material.BLAZE_POWDER, 43200, "apex.kit.special", 0,
                new KitLoadout()
                        .helm(bardArmor(Material.IRON_HELMET, 5)).chest(bardArmor(Material.IRON_CHESTPLATE, 5))
                        .legs(bardArmor(Material.IRON_LEGGINGS, 5)).boots(bardArmor(Material.IRON_BOOTS, 5))
                        .weapon(weapon(Material.IRON_SWORD, 5, 0, 3))
                        .extra(gapple(12), cooked(32), speed(2, 2)));
    }

    /** One-call registration helper. */
    private void reg(String id, String display, String desc, Material icon,
                     long cooldown, String perm, int levelReq, KitLoadout loadout) {
        Kit kit = new Kit(id, ChatUtil.color(display), desc, icon, cooldown, perm, levelReq, loadout);
        kitMap.put(id, kit);
        allKits.add(kit);
    }

    public Kit getKit(String id) {
        return id != null ? kitMap.get(id.toLowerCase()) : null;
    }

    // ==========================================================================
    // HUB GUI
    // ==========================================================================

    public void openHubGUI(Player p) {
        Inventory gui = Bukkit.createInventory(new HubGUIHolder(), 54, HUB_TITLE);
        PlayerData data = plugin.getPlayerDataManager().getData(p.getUniqueId());
        int level = (data != null) ? data.getProfileLevel() : 0;

        fillBorders(gui);

        // ── Category buttons ─────────────────────────────────────────────────

        // Free Kits
        gui.setItem(11, catItem(Material.WOOD_SWORD, "&f&lFREE KITS",
                "Default, weekly, and monthly rewards.",
                "Available to all players."));

        // XP Kits (progression)
        gui.setItem(12, catItem(Material.NETHER_STAR, "&e&lXP KITS",
                "Unlock at level milestones.",
                "Your level: &e" + level + "&7/&e100"));

        // Rank Kits — dimmed if no rank
        String rankPerm = getRankPermission(p);
        if (rankPerm != null) {
            String rankLabel = getRankLabel(p);
            gui.setItem(14, catItem(Material.DIAMOND_CHESTPLATE, "&5&lEXCLUSIVE KITS",
                    "Exclusive kits for ranked players.",
                    "&a✔ " + rankLabel + " &7rank detected."));
        } else {
            gui.setItem(14, lockedCatItem(Material.DIAMOND_CHESTPLATE, "&7EXCLUSIVE KITS",
                    "&7Exclusive kits for ranked players.",
                    "&cRequires a rank &8— &fstore.theapex.gg"));
        }

        // Bard Class — dimmed if no permission
        if (p.hasPermission("apex.class.bard") || p.hasPermission("apex.kit.special")) {
            gui.setItem(15, catItem(Material.BLAZE_ROD, "&6&lBARD CLASS",
                    "Support and buff role loadouts.",
                    "&a✔ Unlocked"));
        } else {
            gui.setItem(15, lockedCatItem(Material.BLAZE_ROD, "&7BARD CLASS",
                    "&7Support and buff role loadouts.",
                    "&cRequires &6apex.class.bard"));
        }

        // ── Player head (info) ──────────────────────────────────────────────
        Kit bestKit = getKit(getBestRespawnKitId(p));
        String bestKitName = bestKit != null ? ChatColor.stripColor(bestKit.getDisplayName()) : "Default";
        gui.setItem(49, new ItemBuilder(Material.SKULL_ITEM, 1, (short) 3)
                .setSkullOwner(p.getName())
                .setName("&6&l" + p.getName())
                .setLore(
                        "&7Level &8» &e" + level,
                        "&7Rank  &8» &f" + getRankDisplay(p),
                        "&7Best kit &8» &f" + bestKitName,
                        "",
                        "&7Left-click a category to browse."
                ).build());

        p.openInventory(gui);
        sound(p, Sound.CHEST_OPEN);
    }

    // ==========================================================================
    // SUB GUI
    // ==========================================================================

    public void openSubGUI(Player p, String category) {
        PlayerData data = plugin.getPlayerDataManager().getData(p.getUniqueId());
        int level = (data != null) ? data.getProfileLevel() : 0;

        String title;
        List<String> kitIds;

        switch (category.toLowerCase()) {
            case "free":
                title = ChatUtil.color("&8» &f&lFREE KITS");
                kitIds = Arrays.asList("default", "defaultweekly", "defaultmonthly");
                break;
            case "xp":
            case "progression":
                title = ChatUtil.color("&8» &e&lXP KITS &8— &7Lv" + level + "/100");
                kitIds = Arrays.asList("bronze", "silver", "gold", "platinum", "legend");
                break;
            case "rank":
            case "donator":
                title = buildRankTitle(p);
                kitIds = getRankKitIds(p);
                break;
            case "bard":
                title = ChatUtil.color("&8» &6&lBARD CLASS");
                kitIds = Arrays.asList("bard", "bardplus");
                break;
            default:
                return;
        }

        Map<Integer, String> slotMap = new HashMap<>(kitIds.size() * 2);
        Inventory gui = Bukkit.createInventory(new SubGUIHolder(category, slotMap), 54, title);
        fillBorders(gui);

        int[] slots = getSlotsForCount(kitIds.size());
        int index = 0;
        for (String kid : kitIds) {
            Kit k = getKit(kid);
            if (k != null && index < slots.length) {
                gui.setItem(slots[index], buildKitDisplayItem(k, p));
                slotMap.put(slots[index], kid);
                index++;
            }
        }

        gui.setItem(49, new ItemBuilder(Material.ARROW)
                .setName("&c&lBack").setLore("&7Return to Kit Menu.").build());
        p.openInventory(gui);
        sound(p, Sound.CLICK);
    }

    private String buildRankTitle(Player p) {
        String rankLabel;
        if (p.hasPermission("apex.rank.apex"))          rankLabel = "&c&lAPEX";
        else if (p.hasPermission("apex.rank.serpent"))  rankLabel = "&a&lSERPENT";
        else if (p.hasPermission("apex.rank.vanguard")) rankLabel = "&d&lVANGUARD";
        else if (p.hasPermission("apex.rank.warrior")) rankLabel = "&6&lWARRIOR";
        else return ChatUtil.color("&8» &5&lEXCLUSIVE KITS &8— &cNo Rank");
        return ChatUtil.color("&8» &5&lEXCLUSIVE KITS &8— " + rankLabel);
    }

    private List<String> getRankKitIds(Player p) {
        int tier = getRankTier(p);
        if (tier < 0) {
            // No rank — locked preview of every exclusive kit
            List<String> preview = new ArrayList<>();
            for (int i = RANK_TIER_KITS.length - 1; i >= 0; i--) {
                preview.addAll(Arrays.asList(RANK_TIER_KITS[i]));
            }
            return preview;
        }
        List<String> ids = new ArrayList<>();
        for (int i = 0; i <= tier; i++) {
            ids.addAll(Arrays.asList(RANK_TIER_KITS[i]));
        }
        return ids;
    }

    /** Highest paid rank tier, or -1 if none. */
    private int getRankTier(Player p) {
        for (int i = RANK_TIER_PERMS.length - 1; i >= 0; i--) {
            if (p.hasPermission(RANK_TIER_PERMS[i])) return i;
        }
        return -1;
    }

    /**
     * Rank kits inherit downward (Serpent may claim Warrior/Vanguard kits).
     * {@code apex.donator.daily} / {@code apex.donator.weekly} are shared node names on
     * timed kits — gate by kit id + rank tier, not "any rank sees every weekly kit".
     */
    private boolean hasKitPermission(Player p, Kit kit) {
        if (kit == null || kit.getPermission() == null) return true;
        String perm = kit.getPermission();
        if ("apex.donator.daily".equals(perm)) {
            return canClaimDonatorDailyKit(p, kit.getId());
        }
        if ("apex.donator.weekly".equals(perm)) {
            return canClaimDonatorWeeklyKit(p, kit.getId());
        }
        for (int i = 0; i < RANK_TIER_PERMS.length; i++) {
            if (RANK_TIER_PERMS[i].equals(perm)) {
                return getRankTier(p) >= i;
            }
        }
        return p.hasPermission(perm);
    }

    /** Lowest paid rank tier required for a timed kit id (0=Warrior … 3=APEX). Free kits return -1. */
    private int getMinRankTierForKitId(String kitId) {
        if (kitId == null) return Integer.MAX_VALUE;
        String id = kitId.toLowerCase(Locale.ROOT);
        if (id.startsWith("warrior")) return 0;
        if (id.startsWith("vanguard")) return 1;
        if (id.startsWith("serpent")) return 2;
        if (id.startsWith("apex")) return 3;
        return -1;
    }

    private boolean canClaimDonatorDailyKit(Player p, String kitId) {
        if ("default".equals(kitId) || kitId == null) return true;
        int required = getMinRankTierForKitId(kitId);
        if (required < 0) return true;
        int tier = getRankTier(p);
        if (tier >= required) return true;
        return p.hasPermission("apex.donator.daily");
    }

    private boolean canClaimDonatorWeeklyKit(Player p, String kitId) {
        if ("defaultweekly".equals(kitId) || "defaultmonthly".equals(kitId)) return true;
        int required = getMinRankTierForKitId(kitId);
        if (required < 0) return true;
        int tier = getRankTier(p);
        if (tier >= required) return true;
        return p.hasPermission("apex.donator.weekly");
    }

    private int[] getSlotsForCount(int count) {
        if (count == 1) return new int[]{22};
        if (count == 2) return new int[]{21, 23};
        if (count == 3) return new int[]{20, 22, 24};
        if (count <= 4) return new int[]{20, 21, 23, 24};
        if (count <= 7) return new int[]{20, 21, 22, 23, 24, 30, 32};
        return new int[]{19, 20, 21, 22, 23, 24, 25, 28, 29, 30, 31, 32, 33, 34};
    }

    // ==========================================================================
    // CLICK HANDLER
    // ==========================================================================

    public void handleKitClick(Player p, int slot, ClickType clickType, InventoryHolder holder) {
        if (holder instanceof HubGUIHolder) {
            switch (slot) {
                case 11: openSubGUI(p, "free");  break;
                case 12: openSubGUI(p, "xp");    break;
                case 14: openSubGUI(p, "rank");  break;
                case 15: openSubGUI(p, "bard");  break;
            }
            return;
        }

        if (holder instanceof SubGUIHolder) {
            SubGUIHolder sub = (SubGUIHolder) holder;
            if (slot == 49) { openHubGUI(p); return; }
            String kitId = sub.getKitId(slot);
            if (kitId == null) return;
            Kit kit = getKit(kitId);
            if (kit == null) return;
            if (clickType == ClickType.RIGHT && kit.hasPreview()) {
                openPreviewGUI(p, kit, sub.getCategory());
                sound(p, Sound.CLICK);
                return;
            }
            attemptClaimKit(p, kit);
            return;
        }

        if (holder instanceof PreviewGUIHolder) {
            PreviewGUIHolder ph = (PreviewGUIHolder) holder;
            if (slot == 45) {
                // Back button — return to sub/admin depending on origin.
                if ("admin".equals(ph.getFromCategory())) {
                    if (p.hasPermission("apex.admin")) openAdminGUI(p, 1);
                    else p.closeInventory();
                } else {
                    openSubGUI(p, ph.getFromCategory());
                }
                return;
            }
            if (slot == 49) {
                // Claim button — only works from player-facing preview.
                if ("admin".equals(ph.getFromCategory())) return;
                Kit kit = findKitByPreviewTitle(p);
                if (kit != null) attemptClaimKit(p, kit);
            }
            return;
        }

        if (holder instanceof AdminGUIHolder) {
            handleAdminClick(p, slot, clickType, holder);
        }
    }

    /**
     * Resolves the kit a player is currently previewing by matching the
     * inventory title against known kit display names. Used so the claim
     * button on the preview screen can find its target without adding
     * another field to {@link PreviewGUIHolder}.
     */
    private Kit findKitByPreviewTitle(Player p) {
        if (p.getOpenInventory() == null) return null;
        String title = p.getOpenInventory().getTitle();
        if (title == null) return null;
        String stripped = ChatColor.stripColor(title);
        for (Kit kit : allKits) {
            if (stripped.contains(ChatColor.stripColor(kit.getDisplayName()))) return kit;
        }
        return null;
    }

    // ==========================================================================
    // KIT CLAIM
    // ==========================================================================

    /**
     * @return true if the kit was actually equipped, false if blocked by
     *         permission/level/cooldown/reentry — callers should use this to
     *         decide whether to consume/refund vouchers.
     */
    private boolean attemptClaimKit(Player p, Kit kit) {
        UUID uuid = p.getUniqueId();
        if (!claiming.add(uuid)) return false;
        try {
            boolean hasPerm = hasKitPermission(p, kit);
            if (!hasPerm) {
                p.sendMessage(PREFIX + ChatUtil.color("&cThis kit requires a rank. &7Visit &fstore.theapex.gg"));
                TitleUtils.sendTitle(p, "&c&lLOCKED", "&7Rank required", 10, 40, 10);
                sound(p, Sound.ANVIL_BREAK);
                return false;
            }

            boolean levelOk = kit.getLevelReq() == 0 || canUseLevelKit(p, kit.getId());
            if (!levelOk) {
                p.sendMessage(PREFIX + ChatUtil.color("&cRequires &eLevel " + kit.getLevelReq() + "&c. Keep grinding!"));
                TitleUtils.sendTitle(p, "&c&lLOCKED", "&7Level " + kit.getLevelReq() + " required", 10, 40, 10);
                sound(p, Sound.ANVIL_BREAK);
                return false;
            }

            if (isKitOnCooldown(p, kit.getId())) {
                long left = getCooldownSecondsLeft(p, kit.getId());
                String time = formatTime(left);
                p.sendMessage(PREFIX + ChatUtil.color("&eCooldown: &f" + time + " &7remaining."));
                TitleUtils.sendTitle(p, "&e&lCOOLDOWN", "&7" + time + " remaining", 10, 40, 10);
                sound(p, Sound.ANVIL_BREAK);
                return false;
            }

            p.setItemOnCursor(null);
            kit.apply(p);
            setKitCooldown(p, kit.getId(), kit.getCooldownSeconds());

            p.sendMessage(PREFIX + ChatUtil.color("&aEquipped &f" + kit.getDisplayName() + "&a."));
            TitleUtils.sendTitle(p, "&a&lEQUIPPED", "&f" + ChatColor.stripColor(kit.getDisplayName()), 10, 40, 10);
            sound(p, Sound.LEVEL_UP);
            p.closeInventory();
            kitReminderSignature.remove(uuid);
            return true;
        } finally {
            claiming.remove(uuid);
        }
    }

    /**
     * Returns true if the kit would currently succeed if claimed
     * (no permission/level/cooldown blocks). Used by voucher redemption
     * so we can validate before consuming the voucher item.
     */
    public boolean canClaimKit(Player p, String kitId) {
        if (p == null || kitId == null) return false;
        Kit kit = getKit(kitId.trim().toLowerCase());
        if (kit == null) return false;
        if (!hasKitPermission(p, kit)) return false;
        if (kit.getLevelReq() != 0 && !canUseLevelKit(p, kit.getId())) return false;
        if (isKitOnCooldown(p, kit.getId())) return false;
        return true;
    }

    /**
     * Voucher-aware eligibility check. Loadout vouchers are rare "gear
     * packages" — the only thing that should stop them is a missing kit id.
     * Rank, level, and cooldown are explicitly NOT checked here.
     */
    public boolean canRedeemVoucherKit(Player p, String kitId) {
        if (p == null || kitId == null) return false;
        Kit kit = getKit(kitId.trim().toLowerCase());
        return kit != null;
    }

    /**
     * External entry point — used by admin commands, etc.
     *
     * Returns the REAL success of the kit claim so the caller can consume or
     * refund vouchers based on the outcome. Honors permission/level/cooldown.
     */
    public boolean claimKitByExternal(Player p, String kitId) {
        if (p == null || kitId == null) return false;
        Kit kit = getKit(kitId.trim().toLowerCase());
        if (kit == null) {
            p.sendMessage(PREFIX + ChatUtil.color("&cKit &f" + kitId + " &cnot found."));
            return false;
        }
        return attemptClaimKit(p, kit);
    }

    /**
     * Loadout-voucher redemption path. Unlike a normal kit claim, this
     * BYPASSES the permission/level/cooldown gates — a loadout voucher is
     * a rare "gear package" item; if the player holds one, they've already
     * paid for the privilege. We just hand over the contents.
     *
     * <p>Still honors the reentry guard so rapid double-click can't dupe.
     *
     * @return true if items were actually applied.
     */
    public boolean claimVoucherKit(Player p, String kitId) {
        if (p == null || kitId == null) return false;
        Kit kit = getKit(kitId.trim().toLowerCase());
        if (kit == null) {
            p.sendMessage(PREFIX + ChatUtil.color("&cKit &f" + kitId + " &cnot found."));
            return false;
        }
        UUID uuid = p.getUniqueId();
        if (!claiming.add(uuid)) return false;
        try {
            p.setItemOnCursor(null);
            kit.applyVoucher(p);
            // Deliberately NOT calling setKitCooldown — voucher redemption
            // is independent of the rank-kit cooldown ladder. A player can
            // still claim their normal rank kit on its own schedule.
            p.sendMessage(PREFIX + ChatUtil.color("&aAdded &f" + kit.getDisplayName() + " &ato your inventory."));
            TitleUtils.sendTitle(p, "&a&lCLAIMED", "&f" + ChatColor.stripColor(kit.getDisplayName()), 10, 40, 10);
            sound(p, Sound.LEVEL_UP);
            p.closeInventory();
            return true;
        } finally {
            claiming.remove(uuid);
        }
    }

    // ==========================================================================
    // KIT DISPLAY ITEM
    // ==========================================================================

    private ItemStack buildKitDisplayItem(Kit kit, Player p) {
        boolean hasPerm  = hasKitPermission(p, kit);
        boolean levelOk  = kit.getLevelReq() == 0 || canUseLevelKit(p, kit.getId());
        boolean locked   = !hasPerm || !levelOk;
        boolean onCd     = !locked && isKitOnCooldown(p, kit.getId());

        ItemStack item = new ItemStack(kit.getIcon());
        ItemMeta meta = item.getItemMeta();
        if (meta == null) return item;

        String cleanName = ChatColor.stripColor(kit.getDisplayName());
        if (locked)    meta.setDisplayName(ChatUtil.color("&c" + cleanName + " &8[LOCKED]"));
        else if (onCd) meta.setDisplayName(ChatUtil.color("&e" + cleanName));
        else           meta.setDisplayName(ChatUtil.color("&a" + cleanName));

        List<String> lore = new ArrayList<>();
        lore.add(ChatUtil.color("&8▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬"));

        if (kit.getDescription() != null) {
            for (String line : kit.getDescription().split("\n")) {
                lore.add(ChatUtil.color(line));
            }
            lore.add("");
        }

        if (locked) {
            if (!hasPerm) {
                lore.add(ChatUtil.color("&c✗ &7Requires a rank"));
                lore.add(ChatUtil.color("  &8» &fstore.theapex.gg"));
            } else {
                lore.add(ChatUtil.color("&c✗ &7Requires &eLevel " + kit.getLevelReq()));
            }
        } else if (onCd) {
            long left = getCooldownSecondsLeft(p, kit.getId());
            lore.add(ChatUtil.color("&e⏳ &7Cooldown: &f" + formatTime(left)));
        } else {
            lore.add(ChatUtil.color("&a✔ &7Ready to equip"));
        }

        lore.add("");
        lore.add(ChatUtil.color("&8▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬"));
        if (!locked && !onCd) lore.add(ChatUtil.color("&eLeft-click &7to equip"));
        if (kit.hasPreview())  lore.add(ChatUtil.color("&7Right-click &7to preview"));

        meta.setLore(lore);
        meta.addItemFlags(ItemFlag.HIDE_ATTRIBUTES, ItemFlag.HIDE_ENCHANTS, ItemFlag.HIDE_POTION_EFFECTS);
        item.setItemMeta(meta);
        return item;
    }

    // ==========================================================================
    // PREVIEW GUI
    // ==========================================================================

    public void openPreviewGUI(Player p, Kit kit, String fromCategory) {
        String title = PREVIEW_PREFIX + ChatColor.stripColor(kit.getDisplayName());
        // Bukkit truncates titles over 32 chars on 1.8.
        if (title.length() > 32) title = title.substring(0, 32);

        Inventory inv = Bukkit.createInventory(new PreviewGUIHolder(fromCategory), 54, title);

        // ── APEX-themed border (gold accents + dark frame) ────────────────────
        ItemStack gold  = glass((short) 4,  " ");  // orange/gold
        ItemStack black = glass((short) 15, " ");
        ItemStack gray  = glass((short) 7,  " ");
        for (int i = 0; i < 54; i++) {
            boolean corner = i == 0 || i == 8 || i == 45 || i == 53;
            boolean topBottom = i < 9 || i >= 45;
            boolean sideEdge = (i % 9 == 0 || i % 9 == 8);
            if (corner) inv.setItem(i, gold);
            else if (topBottom) inv.setItem(i, black);
            else if (sideEdge)  inv.setItem(i, gray);
        }

        // ── Header banner ─────────────────────────────────────────────────────
        inv.setItem(4, new ItemBuilder(kit.getIcon()).addGlow()
                .setName("&6&l" + ChatColor.stripColor(kit.getDisplayName()))
                .setLore(buildHeaderLore(p, kit))
                .build());

        // ── Mannequin (armor stack, col 1) ────────────────────────────────────
        KitLoadout lo = kit.getLoadout();
        inv.setItem(10, armorOrPlaceholder(lo != null ? lo.helm  : null, Material.IRON_HELMET,     "Helmet"));
        inv.setItem(19, armorOrPlaceholder(lo != null ? lo.chest : null, Material.IRON_CHESTPLATE, "Chestplate"));
        inv.setItem(28, armorOrPlaceholder(lo != null ? lo.legs  : null, Material.IRON_LEGGINGS,   "Leggings"));
        inv.setItem(37, armorOrPlaceholder(lo != null ? lo.boots : null, Material.IRON_BOOTS,      "Boots"));

        // ── Weapons column (col 3) ────────────────────────────────────────────
        if (lo != null) {
            if (lo.weapon != null) inv.setItem(21, lo.weapon.clone());
            if (lo.bow    != null) inv.setItem(30, lo.bow.clone());
        }
        // Label for weapon column
        inv.setItem(12, new ItemBuilder(Material.WOOD_SWORD)
                .setName("&e&lWEAPONS")
                .setLore(ChatUtil.color("&7Melee & ranged loadout"))
                .build());

        // ── Extras grid (right side, cols 4-7) ────────────────────────────────
        int[] extraSlots = { 23, 24, 25, 32, 33, 34, 41, 42 };
        if (lo != null) {
            int count = Math.min(lo.extras.size(), extraSlots.length);
            for (int i = 0; i < count; i++) {
                inv.setItem(extraSlots[i], lo.extras.get(i).clone());
            }
        }
        inv.setItem(14, new ItemBuilder(Material.CHEST)
                .setName("&e&lCONSUMABLES")
                .setLore(ChatUtil.color("&7Potions, food, arrows, etc."))
                .build());

        // ── Status / claim footer ─────────────────────────────────────────────
        inv.setItem(49, buildClaimButton(p, kit));
        inv.setItem(45, new ItemBuilder(Material.ARROW)
                .setName("&c&l« Back")
                .setLore(ChatUtil.color("&7Return to kit list"))
                .build());

        p.openInventory(inv);
        sound(p, Sound.CHEST_OPEN);
    }

    private List<String> buildHeaderLore(Player p, Kit kit) {
        List<String> lore = new ArrayList<String>();
        lore.add("");
        if (kit.getDescription() != null && !kit.getDescription().isEmpty()) {
            for (String line : kit.getDescription().split("\\n")) {
                lore.add(ChatUtil.color("&7" + line));
            }
            lore.add("");
        }

        lore.add(ChatUtil.color("&8&m                                   "));
        // Cooldown
        long cd = kit.getCooldownSeconds();
        if (cd <= 0) {
            lore.add(ChatUtil.color(" &7Cooldown: &aNone"));
        } else {
            lore.add(ChatUtil.color(" &7Cooldown: &e" + formatCooldown(cd)));
        }
        // Rank / level
        if (kit.getPermission() != null) {
            boolean has = hasKitPermission(p, kit);
            lore.add(ChatUtil.color(" &7Rank: " + (has ? "&a\u2714 Unlocked" : "&cRank required")));
        }
        if (kit.getLevelReq() > 0) {
            boolean ok = canUseLevelKit(p, kit.getId());
            lore.add(ChatUtil.color(" &7Level: " + (ok ? "&a\u2714 " + kit.getLevelReq() : "&cRequires " + kit.getLevelReq())));
        }
        // Current cooldown state
        long left = getCooldownSecondsLeft(p, kit.getId());
        if (left > 0) {
            lore.add(ChatUtil.color(" &7Ready in: &c" + formatCooldown(left)));
        } else {
            lore.add(ChatUtil.color(" &7Status: &aReady"));
        }
        lore.add(ChatUtil.color("&8&m                                   "));
        return lore;
    }

    private ItemStack buildClaimButton(Player p, Kit kit) {
        boolean permOk  = hasKitPermission(p, kit);
        boolean levelOk = kit.getLevelReq() == 0 || canUseLevelKit(p, kit.getId());
        boolean cdOk    = !isKitOnCooldown(p, kit.getId());

        if (permOk && levelOk && cdOk) {
            return new ItemBuilder(Material.EMERALD_BLOCK).addGlow()
                    .setName("&a&l\u2714 CLAIM KIT")
                    .setLore(ChatUtil.color("&7Equip this kit now."),
                             "",
                             ChatUtil.color("&eClick to claim!"))
                    .build();
        }
        if (!permOk) {
            return new ItemBuilder(Material.REDSTONE_BLOCK)
                    .setName("&c&l\u2716 RANK LOCKED")
                    .setLore(ChatUtil.color("&7Purchase this rank at"),
                             ChatUtil.color("&fstore.theapex.gg"))
                    .build();
        }
        if (!levelOk) {
            return new ItemBuilder(Material.REDSTONE_BLOCK)
                    .setName("&c&l\u2716 LEVEL " + kit.getLevelReq() + " REQUIRED")
                    .setLore(ChatUtil.color("&7Earn XP by playing."))
                    .build();
        }
        long left = getCooldownSecondsLeft(p, kit.getId());
        return new ItemBuilder(Material.REDSTONE_BLOCK)
                .setName("&c&l\u2716 ON COOLDOWN")
                .setLore(ChatUtil.color("&7Ready in &f" + formatCooldown(left)))
                .build();
    }

    private ItemStack armorOrPlaceholder(ItemStack piece, Material placeholder, String label) {
        if (piece != null && piece.getType() != Material.AIR) return piece.clone();
        ItemStack glassPane = new ItemStack(Material.STAINED_GLASS_PANE, 1, (short) 7);
        ItemMeta meta = glassPane.getItemMeta();
        if (meta != null) {
            meta.setDisplayName(ChatUtil.color("&8" + label + " slot"));
            meta.setLore(Arrays.asList(ChatUtil.color("&7Not included in this kit.")));
            glassPane.setItemMeta(meta);
        }
        return glassPane;
    }

    private String formatCooldown(long seconds) {
        if (seconds <= 0) return "Ready";
        if (seconds < 60)           return seconds + "s";
        if (seconds < 3600)         return (seconds / 60) + "m " + (seconds % 60) + "s";
        if (seconds < 86400)        return (seconds / 3600) + "h " + ((seconds % 3600) / 60) + "m";
        return (seconds / 86400) + "d " + ((seconds % 86400) / 3600) + "h";
    }

    // ==========================================================================
    // ADMIN BROWSER (staff-only paginated inspector)
    // ==========================================================================

    public void openAdminGUI(Player staff, int page) {
        int size = 54;
        String title = ChatUtil.color("&4&lAPEX KIT ADMIN &8\u00BB &fPage " + page);
        if (title.length() > 32) title = title.substring(0, 32);
        Inventory inv = Bukkit.createInventory(new AdminGUIHolder(page, new HashMap<Integer, String>()), size, title);

        // Border
        ItemStack red   = glass((short) 14, " ");
        ItemStack black = glass((short) 15, " ");
        for (int i = 0; i < 54; i++) {
            if (i < 9 || i >= 45 || i % 9 == 0 || i % 9 == 8) {
                inv.setItem(i, (i == 0 || i == 8 || i == 45 || i == 53) ? red : black);
            }
        }

        // Page kits (28 items per page: rows 1-4, cols 1-7 = slots 10-16, 19-25, 28-34, 37-43)
        int[] kitSlots = new int[28];
        int idx = 0;
        for (int row = 1; row <= 4; row++) {
            for (int col = 1; col <= 7; col++) {
                kitSlots[idx++] = row * 9 + col;
            }
        }

        List<Kit> sorted = new ArrayList<Kit>(allKits);
        int perPage = kitSlots.length;
        int totalPages = Math.max(1, (int) Math.ceil(sorted.size() / (double) perPage));
        if (page < 1) page = 1;
        if (page > totalPages) page = totalPages;
        int start = (page - 1) * perPage;
        int end   = Math.min(start + perPage, sorted.size());

        HashMap<Integer, String> slotMap = new HashMap<Integer, String>();
        for (int i = start; i < end; i++) {
            Kit kit = sorted.get(i);
            int slot = kitSlots[i - start];
            slotMap.put(slot, kit.getId());
            inv.setItem(slot, buildAdminKitIcon(kit));
        }

        // Replace holder with correct slot map
        inv = Bukkit.createInventory(new AdminGUIHolder(page, slotMap), size, title);
        // Re-fill (quick — small inventory)
        for (int i = 0; i < 54; i++) {
            if (i < 9 || i >= 45 || i % 9 == 0 || i % 9 == 8) {
                inv.setItem(i, (i == 0 || i == 8 || i == 45 || i == 53) ? red : black);
            }
        }
        for (Map.Entry<Integer, String> entry : slotMap.entrySet()) {
            Kit kit = getKit(entry.getValue());
            if (kit != null) inv.setItem(entry.getKey(), buildAdminKitIcon(kit));
        }

        // Nav
        if (page > 1) {
            inv.setItem(48, new ItemBuilder(Material.ARROW).setName("&e« Previous").setLore("&7Page " + (page - 1)).build());
        }
        inv.setItem(49, new ItemBuilder(Material.BOOK).addGlow()
                .setName("&6&lKIT ADMIN")
                .setLore(ChatUtil.color("&7Total kits: &f" + allKits.size()),
                        ChatUtil.color("&7Page: &f" + page + "/" + totalPages),
                        "",
                        ChatUtil.color("&7Left-click: &fpreview"),
                        ChatUtil.color("&7Right-click: &fequip to self"),
                        ChatUtil.color("&7Shift+click: &fgive to player you're looking at"))
                .build());
        if (page < totalPages) {
            inv.setItem(50, new ItemBuilder(Material.ARROW).setName("&e» Next").setLore("&7Page " + (page + 1)).build());
        }

        staff.openInventory(inv);
        sound(staff, Sound.CHEST_OPEN);
    }

    private ItemStack buildAdminKitIcon(Kit kit) {
        List<String> lore = new ArrayList<String>();
        lore.add("");
        lore.add(ChatUtil.color("&7ID: &f" + kit.getId()));
        lore.add(ChatUtil.color("&7Cooldown: &f" + (kit.getCooldownSeconds() > 0 ? formatCooldown(kit.getCooldownSeconds()) : "None")));
        if (kit.getPermission() != null) lore.add(ChatUtil.color("&7Rank: &f" + kit.getPermission()));
        if (kit.getLevelReq() > 0)       lore.add(ChatUtil.color("&7Level: &f" + kit.getLevelReq()));
        lore.add("");
        lore.add(ChatUtil.color("&eLeft-click &7\u2192 preview"));
        lore.add(ChatUtil.color("&eRight-click &7\u2192 equip to self"));
        lore.add(ChatUtil.color("&eShift+click &7\u2192 give to target"));
        return new ItemBuilder(kit.getIcon()).addGlow()
                .setName("&6&l" + ChatColor.stripColor(kit.getDisplayName()))
                .setLore(lore)
                .build();
    }

    /**
     * Click router for the admin GUI — called from GUIListener.
     */
    public void handleAdminClick(Player staff, int slot, ClickType click, InventoryHolder holder) {
        if (!(holder instanceof AdminGUIHolder)) return;
        AdminGUIHolder h = (AdminGUIHolder) holder;

        if (slot == 48 && h.getPage() > 1) { openAdminGUI(staff, h.getPage() - 1); return; }
        if (slot == 50) { openAdminGUI(staff, h.getPage() + 1); return; }
        if (slot == 49) return; // info

        String kitId = h.getKitId(slot);
        if (kitId == null) return;
        Kit kit = getKit(kitId);
        if (kit == null) return;

        if (click == ClickType.LEFT) {
            openPreviewGUI(staff, kit, "admin");
        } else if (click == ClickType.RIGHT) {
            staff.closeInventory();
            // Force-equip the kit to staff, bypassing cooldown.
            claimVoucherKit(staff, kitId);
            staff.sendMessage(PREFIX + ChatUtil.color("&aAdmin-equipped &f" + ChatColor.stripColor(kit.getDisplayName())));
        } else if (click == ClickType.SHIFT_LEFT || click == ClickType.SHIFT_RIGHT) {
            Player target = getNearestLookedAtPlayer(staff);
            if (target == null) {
                staff.sendMessage(PREFIX + ChatUtil.color("&cNo player in your line of sight within 30 blocks."));
                sound(staff, Sound.ANVIL_BREAK);
                return;
            }
            claimVoucherKit(target, kitId);
            staff.sendMessage(PREFIX + ChatUtil.color("&aGave &f" + ChatColor.stripColor(kit.getDisplayName()) + " &ato &f" + target.getName()));
            target.sendMessage(PREFIX + ChatUtil.color("&7You were given &f" + ChatColor.stripColor(kit.getDisplayName()) + " &7by an admin."));
        }
    }

    private Player getNearestLookedAtPlayer(Player staff) {
        org.bukkit.util.Vector look = staff.getLocation().getDirection().normalize();
        org.bukkit.Location eye = staff.getEyeLocation();
        Player best = null;
        double bestDot = 0.95;
        for (Player other : eye.getWorld().getPlayers()) {
            if (other.equals(staff)) continue;
            if (other.getLocation().distanceSquared(eye) > 30 * 30) continue;
            org.bukkit.util.Vector toOther = other.getLocation().add(0, 1, 0).toVector().subtract(eye.toVector()).normalize();
            double dot = look.dot(toOther);
            if (dot > bestDot) { bestDot = dot; best = other; }
        }
        return best;
    }

    // ==========================================================================
    // INVENTORY HOLDERS
    // ==========================================================================

    public static class HubGUIHolder implements InventoryHolder {
        @Override public Inventory getInventory() { return null; }
    }

    public static class SubGUIHolder implements InventoryHolder {
        private final String category;
        private final Map<Integer, String> slotToKit;
        public SubGUIHolder(String cat, Map<Integer, String> map) { this.category = cat; this.slotToKit = map; }
        public String getCategory()         { return category; }
        public String getKitId(int slot)    { return slotToKit.get(slot); }
        @Override public Inventory getInventory() { return null; }
    }

    public static class PreviewGUIHolder implements InventoryHolder {
        private final String fromCategory;
        public PreviewGUIHolder(String from)    { this.fromCategory = from; }
        public String getFromCategory()          { return fromCategory; }
        @Override public Inventory getInventory() { return null; }
    }

    public static class AdminGUIHolder implements InventoryHolder {
        private final int page;
        private final Map<Integer, String> slotToKit;
        public AdminGUIHolder(int page, Map<Integer, String> map) { this.page = page; this.slotToKit = map; }
        public int getPage() { return page; }
        public String getKitId(int slot) { return slotToKit.get(slot); }
        @Override public Inventory getInventory() { return null; }
    }

    // ==========================================================================
    // KIT CLASS
    // ==========================================================================

    public static class Kit {
        private final String id, displayName, description, permission;
        private final long cooldownSeconds;
        private final int levelReq;
        private final Material icon;
        private final KitLoadout loadout;

        Kit(String id, String display, String desc, Material icon,
            long cooldown, String perm, int levelReq, KitLoadout loadout) {
            this.id              = id;
            this.displayName     = display;
            this.description     = desc;
            this.icon            = icon;
            this.cooldownSeconds = cooldown;
            this.permission      = perm;
            this.levelReq        = levelReq;
            this.loadout         = loadout;
        }

        public void apply(Player p)           { if (loadout != null) loadout.equipVoucher(p); }
        public void applyVoucher(Player p)    { if (loadout != null) loadout.equipVoucher(p); }
        public void applyFresh(Player p)      { if (loadout != null) loadout.equip(p); }
        public void fillPreview(Inventory inv) { if (loadout != null) loadout.fillPreview(inv); }

        public String getId()              { return id; }
        public String getDisplayName()     { return displayName; }
        public String getDescription()     { return description; }
        public String getPermission()      { return permission; }
        public long getCooldownSeconds()   { return cooldownSeconds; }
        public Material getIcon()          { return icon; }
        public int getLevelReq()           { return levelReq; }
        public boolean hasPreview()        { return loadout != null; }
        public KitLoadout getLoadout()     { return loadout; }
    }

    // ==========================================================================
    // KIT LOADOUT — single definition drives both equip and preview
    // ==========================================================================

    public static class KitLoadout {
        // Package-private so the rich preview can render a mannequin layout.
        ItemStack helm, chest, legs, boots;
        ItemStack weapon, bow;
        final List<ItemStack> extras = new ArrayList<>();

        public KitLoadout helm(ItemStack i)   { this.helm = i;   return this; }
        public KitLoadout chest(ItemStack i)  { this.chest = i;  return this; }
        public KitLoadout legs(ItemStack i)   { this.legs = i;   return this; }
        public KitLoadout boots(ItemStack i)  { this.boots = i;  return this; }
        public KitLoadout weapon(ItemStack i) { this.weapon = i; return this; }
        public KitLoadout bow(ItemStack i)    { this.bow = i;    return this; }

        public KitLoadout extra(ItemStack... items) {
            for (ItemStack i : items) {
                if (i != null && i.getType() != Material.AIR) extras.add(i);
            }
            return this;
        }

        public KitLoadout armor(ItemStack h, ItemStack c, ItemStack l, ItemStack b) {
            return helm(h).chest(c).legs(l).boots(b);
        }

        void equip(Player p) {
            give(p, helm);
            give(p, chest);
            give(p, legs);
            give(p, boots);
            give(p, weapon);
            give(p, bow);
            for (ItemStack e : extras) give(p, e);
        }

        void equipVoucher(Player p) {
            boolean preserveArmor = hasAnyArmorEquipped(p.getInventory());
            give(p, helm, preserveArmor);
            give(p, chest, preserveArmor);
            give(p, legs, preserveArmor);
            give(p, boots, preserveArmor);
            give(p, weapon, false);
            give(p, bow, false);
            for (ItemStack e : extras) give(p, e, preserveArmor);
        }

        void fillPreview(Inventory inv) {
            if (helm   != null) inv.setItem(12, helm.clone());
            if (chest  != null) inv.setItem(21, chest.clone());
            if (legs   != null) inv.setItem(30, legs.clone());
            if (boots  != null) inv.setItem(39, boots.clone());
            if (weapon != null) inv.setItem(14, weapon.clone());
            if (bow    != null) inv.setItem(23, bow.clone());
            int[] extraSlots = {28, 29, 31, 32, 33};
            for (int i = 0; i < Math.min(extras.size(), extraSlots.length); i++) {
                inv.setItem(extraSlots[i], extras.get(i).clone());
            }
        }

        private static void give(Player p, ItemStack item) {
            give(p, item, false);
        }

        private static void give(Player p, ItemStack item, boolean preserveArmor) {
            if (item == null || item.getType() == Material.AIR) return;
            ItemStack copy = item.clone();
            String type = copy.getType().name();
            PlayerInventory inv = p.getInventory();
            if (!preserveArmor) {
                if (type.endsWith("HELMET") || type.endsWith("SKULL"))    { inv.setHelmet(copy);     return; }
                if (type.endsWith("CHESTPLATE"))                          { inv.setChestplate(copy); return; }
                if (type.endsWith("LEGGINGS"))                            { inv.setLeggings(copy);   return; }
                if (type.endsWith("BOOTS"))                               { inv.setBoots(copy);      return; }
            }
            if (copy.getType() == Material.POTION) {
                StackableItemUtil.giveItem(p, copy);
                return;
            }
            Map<Integer, ItemStack> leftover = inv.addItem(copy);
            leftover.values().forEach(drop -> p.getWorld().dropItemNaturally(p.getLocation(), drop));
        }

        private static boolean hasAnyArmorEquipped(PlayerInventory inv) {
            return hasItem(inv.getHelmet())
                    || hasItem(inv.getChestplate())
                    || hasItem(inv.getLeggings())
                    || hasItem(inv.getBoots());
        }

        private static boolean hasItem(ItemStack item) {
            return item != null && item.getType() != Material.AIR;
        }
    }

    // ==========================================================================
    // COOLDOWN
    // ==========================================================================

    private boolean isKitOnCooldown(Player p, String kitId) {
        long end = plugin.getPlayerDataManager().getKitCooldown(p.getUniqueId(), kitId);
        return System.currentTimeMillis() < end;
    }

    // ==========================================================================
    // KIT AVAILABILITY REMINDERS
    // ==========================================================================

    private void startKitReminderTask() {
        if (!plugin.getConfig().getBoolean("kits.reminder.enabled", true)) return;
        long intervalSec = plugin.getConfig().getLong("kits.reminder.check-interval-seconds", 60L);
        long intervalTicks = Math.max(20L, intervalSec * 20L);
        kitReminderTask = new BukkitRunnable() {
            @Override
            public void run() {
                for (Player online : Bukkit.getOnlinePlayers()) {
                    checkAndNotifyAvailableKits(online, false);
                }
            }
        }.runTaskTimer(plugin, intervalTicks, intervalTicks);
    }

    /**
     * Notifies the player when weekly/monthly (and rank weekly) kits are off cooldown.
     *
     * @param onJoin when true, always sends if any kit is ready (login reminder)
     */
    public void checkAndNotifyAvailableKits(Player p, boolean onJoin) {
        if (p == null || !p.isOnline()) return;
        if (!plugin.getConfig().getBoolean("kits.reminder.enabled", true)) return;

        List<String> ready = collectReadyTimedKitNames(p);
        if (ready.isEmpty()) {
            kitReminderSignature.remove(p.getUniqueId());
            return;
        }

        String signature = String.join("|", ready);
        if (!onJoin && signature.equals(kitReminderSignature.get(p.getUniqueId()))) {
            return;
        }
        kitReminderSignature.put(p.getUniqueId(), signature);
        sendKitAvailabilityReminder(p, ready);
    }

    public void clearKitReminderState(UUID uuid) {
        if (uuid != null) kitReminderSignature.remove(uuid);
    }

    /**
     * Timed kits the player can see in /kit (free tab + inherited rank weeklies).
     * Excludes monthly kits that are not registered in {@link #RANK_TIER_KITS} / sub-GUIs.
     */
    private List<String> getVisibleTimedKitIds(Player p) {
        List<String> ids = new ArrayList<>();
        ids.add("defaultweekly");
        ids.add("defaultmonthly");
        for (String kitId : getRankKitIds(p)) {
            String lower = kitId.toLowerCase(Locale.ROOT);
            if (lower.endsWith("weekly")) {
                ids.add(kitId);
            }
        }
        return ids;
    }

    private List<String> collectReadyTimedKitNames(Player p) {
        List<String> names = new ArrayList<>();
        for (String kitId : getVisibleTimedKitIds(p)) {
            Kit kit = getKit(kitId);
            if (kit == null) continue;
            if (!hasKitPermission(p, kit)) continue;
            if (kit.getLevelReq() != 0 && !canUseLevelKit(p, kit.getId())) continue;
            if (isKitOnCooldown(p, kit.getId())) continue;
            names.add(ChatColor.stripColor(kit.getDisplayName()));
        }
        return names;
    }

    private void sendKitAvailabilityReminder(Player p, List<String> readyKits) {
        boolean hasWeekly = false;
        boolean hasMonthly = false;
        for (String name : readyKits) {
            String lower = name.toLowerCase();
            if (lower.contains("monthly")) hasMonthly = true;
            if (lower.contains("weekly")) hasWeekly = true;
        }

        String headline;
        if (hasWeekly && hasMonthly) {
            headline = "&aYou have &fweekly &aand &fmonthly &akits ready!";
        } else if (hasMonthly) {
            headline = "&aYour &fmonthly kit &ais ready to claim!";
        } else if (hasWeekly) {
            headline = "&aYour &fweekly kit &ais ready to claim!";
        } else {
            headline = "&aYou have &f" + readyKits.size() + " &akit(s) ready!";
        }

        p.sendMessage(ChatUtil.color("&8&m━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━"));
        p.sendMessage(ChatUtil.color(PREFIX + " " + headline));
        for (String kitName : readyKits) {
            String lower = kitName.toLowerCase();
            String color = lower.contains("monthly") ? "&6" : (lower.contains("weekly") ? "&a" : "&f");
            p.sendMessage(ChatUtil.color("  &8» " + color + kitName));
        }
        p.sendMessage(ChatUtil.color("  &8» &7Open &f/kit &7and claim your loadout."));
        p.sendMessage(ChatUtil.color("&8&m━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━"));

        TitleUtils.sendTitle(p, "&6&lKITS READY", "&7Type &f/kit", 10, 50, 12);
        if (readyKits.size() == 1) {
            TitleUtils.sendActionBar(p, ChatUtil.color("&6&lKITS &8» &a" + readyKits.get(0) + " &7ready &8| &f/kit"));
        } else {
            TitleUtils.sendActionBar(p, ChatUtil.color("&6&lKITS &8» &a" + readyKits.size() + " &7kits ready &8| &f/kit"));
        }
        sound(p, Sound.NOTE_PLING);
    }

    /** APEX crate / weekly-kit god bow — Punch II, Power V, Unbreaking V, Infinity. */
    public ItemStack createApexGodBow() {
        return apexGodBow();
    }

    private void setKitCooldown(Player p, String kitId, long seconds) {
        if (seconds <= 0) return;
        long expiry = System.currentTimeMillis() + (seconds * 1000L);
        plugin.getPlayerDataManager().setKitCooldown(p.getUniqueId(), kitId, expiry);
        plugin.getPlayerDataManager().flushAsync(p.getUniqueId());
    }

    private long getCooldownSecondsLeft(Player p, String kitId) {
        long end = plugin.getPlayerDataManager().getKitCooldown(p.getUniqueId(), kitId);
        return Math.max(0L, (end - System.currentTimeMillis()) / 1000L);
    }

    // ==========================================================================
    // LEVEL CHECKS
    // ==========================================================================

    private static final Map<String, Integer> LEVEL_REQS = new HashMap<>();
    static {
        LEVEL_REQS.put("bronze",   10);
        LEVEL_REQS.put("silver",   25);
        LEVEL_REQS.put("gold",     50);
        LEVEL_REQS.put("platinum", 75);
        LEVEL_REQS.put("legend",   100);
    }

    private boolean canUseLevelKit(Player p, String id) {
        Integer req = LEVEL_REQS.get(id);
        if (req == null) return true;
        PlayerData d = plugin.getPlayerDataManager().getData(p.getUniqueId());
        return d != null && d.getProfileLevel() >= req;
    }

    // ==========================================================================
    // GUI HELPERS
    // ==========================================================================

    private void fillBorders(Inventory inv) {
        ItemStack dark   = glass((short) 15, " ");  // black — inner background
        ItemStack border = glass((short) 7,  " ");  // gray  — top/bottom rows
        ItemStack accent = glass((short) 4,  " ");  // yellow — corner accents
        int size = inv.getSize();
        int lastRow = size - 9;
        for (int i = 0; i < size; i++) {
            if (i < 9 || i >= lastRow) {
                // top & bottom rows: gray; gold corners
                boolean isCorner = (i == 0 || i == 8 || i == lastRow || i == lastRow + 8);
                inv.setItem(i, isCorner ? accent : border);
            } else if (i % 9 == 0 || i % 9 == 8) {
                inv.setItem(i, border);
            } else {
                inv.setItem(i, dark);
            }
        }
    }

    private ItemStack catItem(Material mat, String name, String... loreLines) {
        ItemBuilder b = new ItemBuilder(mat).setName(name).addGlow();
        List<String> lore = new ArrayList<>();
        lore.add("");
        for (String l : loreLines) {
            if (l != null && !l.isEmpty()) lore.add(ChatUtil.color("&7" + l));
        }
        lore.add("");
        lore.add(ChatUtil.color("&eClick to browse!"));
        b.setLore(lore);
        return b.build();
    }

    private ItemStack lockedCatItem(Material mat, String name, String... loreLines) {
        List<String> lore = new ArrayList<>();
        lore.add("");
        for (String l : loreLines) lore.add(ChatUtil.color(l));
        lore.add("");
        return new ItemBuilder(mat).setName("&8" + name).setLore(lore).build();
    }

    private ItemStack glass(short data, String name) {
        ItemStack item = new ItemStack(Material.STAINED_GLASS_PANE, 1, data);
        ItemMeta meta = item.getItemMeta();
        if (meta != null) { meta.setDisplayName(ChatUtil.color(name)); item.setItemMeta(meta); }
        return item;
    }

    // ==========================================================================
    // RANK UTILS
    // ==========================================================================

    private String getRankPermission(Player p) {
        int tier = getRankTier(p);
        return tier >= 0 ? RANK_TIER_PERMS[tier] : null;
    }

    private String getRankLabel(Player p) {
        if (p.hasPermission("apex.rank.apex"))      return "&c&lAPEX";
        if (p.hasPermission("apex.rank.serpent"))   return "&a&lSERPENT";
        if (p.hasPermission("apex.rank.vanguard"))  return "&d&lVANGUARD";
        if (p.hasPermission("apex.rank.warrior"))   return "&6&lWARRIOR";
        return "&7PLAYER";
    }

    private String getRankDisplay(Player p) {
        if (p.hasPermission("apex.rank.apex"))      return ChatUtil.color("&cAPEX");
        if (p.hasPermission("apex.rank.serpent"))   return ChatUtil.color("&aSerpent");
        if (p.hasPermission("apex.rank.vanguard"))  return ChatUtil.color("&dVanguard");
        if (p.hasPermission("apex.rank.warrior"))   return ChatUtil.color("&6Warrior");
        return ChatUtil.color("&7Player");
    }

    // ==========================================================================
    // ITEM BUILDERS (shared by loadout definitions)
    // ==========================================================================

    private ItemStack armor(Material mat, int prot, int dura) {
        ItemStack item = new ItemStack(mat);
        ItemMeta meta = item.getItemMeta();
        if (meta == null) return item;
        if (prot > 0) meta.addEnchant(Enchantment.PROTECTION_ENVIRONMENTAL, prot, true);
        if (dura > 0) meta.addEnchant(Enchantment.DURABILITY, dura, true);
        item.setItemMeta(meta);
        return item;
    }

    private ItemStack weapon(Material mat, int sharp, int fire, int dura) {
        ItemStack item = new ItemStack(mat);
        ItemMeta meta = item.getItemMeta();
        if (meta == null) return item;
        if (sharp > 0) meta.addEnchant(Enchantment.DAMAGE_ALL, sharp, true);
        if (fire  > 0) meta.addEnchant(Enchantment.FIRE_ASPECT, fire, true);
        if (dura  > 0) meta.addEnchant(Enchantment.DURABILITY, dura, true);
        item.setItemMeta(meta);
        return item;
    }

    private ItemStack bow(int power, int punch, int dura) {
        return bow(power, punch, dura, false);
    }

    private ItemStack bow(int power, int punch, int dura, boolean flame) {
        ItemStack item = new ItemStack(Material.BOW);
        ItemMeta meta = item.getItemMeta();
        if (meta == null) return item;
        if (power > 0) meta.addEnchant(Enchantment.ARROW_DAMAGE, power, true);
        if (punch > 0) meta.addEnchant(Enchantment.ARROW_KNOCKBACK, punch, true);
        if (flame)     meta.addEnchant(Enchantment.ARROW_FIRE, 1, true);
        meta.addEnchant(Enchantment.ARROW_INFINITE, 1, true);
        if (dura  > 0) meta.addEnchant(Enchantment.DURABILITY, dura, true);
        item.setItemMeta(meta);
        return item;
    }

    private ItemStack apexGodBow() {
        ItemStack item = new ItemStack(Material.BOW);
        ItemMeta meta = item.getItemMeta();
        if (meta == null) return item;
        meta.setDisplayName(ChatUtil.color("&5&lAPEX God Bow"));
        meta.addEnchant(Enchantment.ARROW_KNOCKBACK, 2, true);
        meta.addEnchant(Enchantment.ARROW_DAMAGE, 5, true);
        meta.addEnchant(Enchantment.DURABILITY, 5, true);
        meta.addEnchant(Enchantment.ARROW_INFINITE, 1, true);
        meta.addItemFlags(ItemFlag.HIDE_ENCHANTS, ItemFlag.HIDE_ATTRIBUTES);
        item.setItemMeta(meta);
        return item;
    }

    private ItemStack bardArmor(Material mat, int prot) {
        ItemStack item = new ItemStack(mat);
        ItemMeta meta = item.getItemMeta();
        if (meta == null) return item;
        meta.addEnchant(Enchantment.PROTECTION_ENVIRONMENTAL, prot, true);
        meta.addEnchant(Enchantment.DURABILITY, 3, true);
        int tier = (prot >= 5) ? 2 : 1;
        meta.setLore(Collections.singletonList(ChatUtil.color(tier == 2 ? "&6Bard Plus Class Set" : "&eBard Class Set")));
        item.setItemMeta(meta);
        return item;
    }

    private ItemStack gapple(int n)  { return StackableItemUtil.createGoldenApple(n); }
    private ItemStack cooked(int n)  { return new ItemStack(Material.COOKED_BEEF, n); }
    private ItemStack arrows(int n)  { return new ItemStack(Material.ARROW, n); }
    private ItemStack fishrod()      { return new ItemStack(Material.FISHING_ROD); }

    private ItemStack speed(int level, int count) {
        Potion p = new Potion(PotionType.SPEED);
        p.setLevel(level);
        p.setHasExtendedDuration(false);
        ItemStack stack = p.toItemStack(1);
        stack.setAmount(Math.max(1, count));
        return stack;
    }

    // ==========================================================================
    // MISC
    // ==========================================================================

    private String formatTime(long seconds) {
        if (seconds <= 0) return "0s";
        long d = seconds / 86400; seconds %= 86400;
        long h = seconds / 3600;  seconds %= 3600;
        long m = seconds / 60;    seconds %= 60;
        StringBuilder sb = new StringBuilder();
        if (d > 0) sb.append(d).append("d ");
        if (h > 0) sb.append(h).append("h ");
        if (m > 0) sb.append(m).append("m ");
        if (d == 0 && h == 0) sb.append(seconds).append("s");
        return sb.toString().trim();
    }

    private void sound(Player p, Sound s) {
        try { p.playSound(p.getLocation(), s, 1f, 1f); } catch (Exception ignored) {}
    }
}
