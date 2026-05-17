package gg.theapex.core.gui;

import gg.theapex.core.managers.ClanTopCache;
import gg.theapex.core.utils.ChatUtil;
import gg.theapex.core.utils.ItemBuilder;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;

import java.text.DecimalFormat;
import java.text.DecimalFormatSymbols;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Season clan leaderboard — podium layout, APEX-branded. Title must stay in sync with {@link #TITLE}.
 */
public class ClanTopGUI {

    public static final String TITLE = ChatUtil.color("&8&lTHE APEX &8» &6Clan Standings");

    private static final DecimalFormat DF_POINTS = new DecimalFormat("#,##0.##", DecimalFormatSymbols.getInstance(Locale.US));
    private static final DecimalFormat DF_KDR = new DecimalFormat("0.00", DecimalFormatSymbols.getInstance(Locale.US));

    /** Row 0 header accent + row 1 podium + row 2 standings strip (7) + bottom info. */
    private static final int SLOT_HEADER = 4;
    private static final int[] PODIUM = {11, 13, 15}; // #2, #1, #3
    private static final int[] STANDINGS = {28, 29, 30, 31, 32, 33, 34}; // #4–#10
    private static final int SLOT_SEASON = 49;

    public static void open(Player p) {
        Inventory inv = Bukkit.createInventory(null, 54, TITLE);

        fillFrame(inv);
        headerItem(inv);
        seasonPanel(inv);

        List<ClanTopCache.CachedClan> top = ClanTopCache.getTopClans();

        // Podium left→right: #2, #1, #3 (indices 1,0,2 in list)
        int[] podiumRank = {2, 1, 3};
        for (int i = 0; i < PODIUM.length; i++) {
            int rank = podiumRank[i];
            placeCachedSkull(inv, PODIUM[i], top, rank, true);
        }

        for (int i = 0; i < STANDINGS.length; i++) {
            int rank = 4 + i;
            placeCachedSkull(inv, STANDINGS[i], top, rank, false);
        }

        p.openInventory(inv);
    }

    private static void fillFrame(Inventory inv) {
        ItemStack edge = pane((short) 15);
        ItemStack inner = pane((short) 8);

        for (int i = 0; i < 54; i++) {
            inv.setItem(i, inner);
        }

        int[] edges = {
                0, 1, 2, 3, 5, 6, 7, 8,
                9, 17,
                18, 26,
                27, 35,
                36, 37, 38, 39, 41, 42, 43, 44,
                45, 46, 47, 48, 50, 51, 52, 53
        };
        for (int s : edges) {
            inv.setItem(s, edge);
        }
    }

    private static ItemStack pane(short data) {
        return new ItemBuilder(Material.STAINED_GLASS_PANE, 1, data).setName(" ").build();
    }

    private static void headerItem(Inventory inv) {
        List<String> lore = new ArrayList<>();
        lore.add(ChatUtil.color("&8Season 2 competitive ladder"));
        lore.add("");
        lore.add(ChatUtil.color("&7Top clans by &6season points&7."));
        lore.add(ChatUtil.color("&7Skulls show the &fleader &7face."));
        lore.add("");
        lore.add(ChatUtil.color("&8&m▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬"));

        ItemStack icon = new ItemBuilder(Material.DIAMOND_SWORD)
                .setName("&6&lAPEX &8// &f&lClan Season &7· &e&lII")
                .setLore(lore)
                .addGlow()
                .build();
        inv.setItem(SLOT_HEADER, icon);
    }

    private static void seasonPanel(Inventory inv) {
        List<String> lore = new ArrayList<>();
        lore.add(ChatUtil.color("&8&m▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬"));
        lore.add(ChatUtil.color("&7&lSeason 2 &8— &7rewards:"));
        lore.add(ChatUtil.color("  &6Clan Top 1 &8\u2E3B &f$350 USD"));
        lore.add(ChatUtil.color("  &eClan Top 2 &8\u2E3B &f$200 USD"));
        lore.add(ChatUtil.color("  &7Clan Top 3 &8\u2E3B &f$50 Store Credit"));
        lore.add("");
        lore.add(ChatUtil.color("&6Scoring"));
        lore.add(ChatUtil.color("  &8▪ &7Kill &8→ &a+5 &7pts"));
        lore.add(ChatUtil.color("  &8▪ &7Death &8→ &c-5 &7pts"));
        lore.add(ChatUtil.color("  &8▪ &7KoTH cap &8→ &a+50 &7pts"));
        lore.add("");
        lore.add(ChatUtil.color("&8&m▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬"));

        ItemStack star = new ItemBuilder(Material.NETHER_STAR)
                .setName("&6&lSeason &8· &e&lRewards &7&l&o// &7Rules")
                .setLore(lore)
                .setGlowing(true)
                .build();
        inv.setItem(SLOT_SEASON, star);
    }

    private static ItemStack emptyPodiumSlot(int rank) {
        String label = rank == 1 ? "&6&l#1 &8· &7Open" : (rank == 2 ? "&f&l#2 &8· &7Open" : "&6#3 &8· &7Open");
        short data = (short) (rank == 1 ? 1 : (rank == 2 ? 8 : 12)); // gold / silver / brown
        return new ItemBuilder(Material.STAINED_GLASS_PANE, 1, data)
                .setName(label)
                .setLore("&8No clan ranked here yet.")
                .build();
    }

    private static ItemStack emptyStandingSlot(int rank) {
        return new ItemBuilder(Material.STAINED_GLASS_PANE, 1, (short) 7)
                .setName("&8#" + rank + " &7—")
                .setLore("&8Awaiting standings")
                .build();
    }

    private static void placeCachedSkull(Inventory inv, int slot, List<ClanTopCache.CachedClan> top, int rank, boolean podium) {
        int idx = rank - 1;
        if (idx >= 0 && idx < top.size()) {
            ClanTopCache.CachedClan cache = top.get(idx);
            if (cache.skullItem != null) {
                inv.setItem(slot, cache.skullItem.clone());
                return;
            }
            inv.setItem(slot, podium ? emptyPodiumSlot(rank) : emptyStandingSlot(rank));
            return;
        }
        inv.setItem(slot, podium ? emptyPodiumSlot(rank) : emptyStandingSlot(rank));
    }

    /** Built async in {@link gg.theapex.core.managers.ClanTopCache} — avoid calling from main thread in hot paths. */
    public static ItemStack buildClanSkullItem(ClanTopCache.CachedClan cache, int rank) {
        return buildClanSkullItem(cache.clan, cache.leaderName, rank);
    }

    public static ItemStack buildClanSkullItem(gg.theapex.core.data.Clan clan, String leaderName, int rank) {
        RankStyle style = RankStyle.forRank(rank);

        String tag = clan.getTag();
        String tagBracket = (tag != null && !tag.isEmpty())
                ? "&8[&6" + tag.toUpperCase(Locale.US) + "&8] "
                : "";

        ItemBuilder b = new ItemBuilder(Material.SKULL_ITEM, 1, (short) 3)
                .setSkullOwner(leaderName)
                .setName(style.namePrefix + "#" + rank + " " + tagBracket + "&f" + clan.getName())
                .setLore(
                        "&8&m▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬",
                        "&7Leader &8» &f" + leaderName,
                        "&7Roster &8» &f" + clan.getMembers().size() + " &7members",
                        "&7KDR &8» &f" + DF_KDR.format(clan.getKDR()),
                        "",
                        "&6Points &8» &e" + DF_POINTS.format(clan.getPoints()),
                        "&aKills &8» &f" + clan.getKills(),
                        "&cDeaths &8» &f" + clan.getDeaths(),
                        "",
                        style.prizeLine,
                        "&8&m▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬"
                );

        if (rank <= 3) {
            b.addEnchant(Enchantment.DURABILITY, 1);
            b.addItemFlag(ItemFlag.HIDE_ENCHANTS);
        }

        return b.build();
    }

    private enum RankStyle {
        R1("&6&l", "&6&lClan Top 1 &8\u2E3B &f$350 USD"),
        R2("&f&l", "&f&lClan Top 2 &8\u2E3B &f$200 USD"),
        R3("&c&l", "&c&lClan Top 3 &8\u2E3B &f$50 Store Credit"),
        OTHER("&7&l", "&bPrize &8» &f10,000 &7store credit");

        final String namePrefix;
        final String prizeLine;

        RankStyle(String namePrefix, String prizeLine) {
            this.namePrefix = namePrefix;
            this.prizeLine = prizeLine;
        }

        static RankStyle forRank(int rank) {
            if (rank == 1) return R1;
            if (rank == 2) return R2;
            if (rank == 3) return R3;
            return OTHER;
        }
    }
}
