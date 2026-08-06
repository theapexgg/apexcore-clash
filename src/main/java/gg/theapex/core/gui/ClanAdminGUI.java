package gg.theapex.core.gui;

import gg.theapex.core.ApexCore;
import gg.theapex.core.data.Clan;
import gg.theapex.core.managers.ClanManager;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.text.DecimalFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Arrays;
/**
 * Staff inspection GUI for a single clan.
 * Open via:  new ClanAdminGUI(plugin).open(staffPlayer, clan);
 *
 * Register in your main class:
 *   ClanAdminGUI gui = new ClanAdminGUI(plugin);
 *   getServer().getPluginManager().registerEvents(gui, plugin);
 *
 * Add to handleAdmin() in ClanCommand:
 *   else if (action.equalsIgnoreCase("inspect")) {
 *       Clan c = clanManager.getClanByName(args[2]);
 *       if (c == null) { p.sendMessage(ERROR_PREFIX + "Clan not found."); return; }
 *       new ClanAdminGUI(plugin).open(p, c);
 *   }
 */
public class ClanAdminGUI implements Listener {

    private static final String TITLE_PREFIX = ChatColor.DARK_RED + "Admin: ";
    private static final DecimalFormat df = new DecimalFormat("0.00");

    // Slot constants
    private static final int SLOT_INFO        = 4;
    private static final int SLOT_VAULT       = 10;
    private static final int SLOT_STRIKE      = 12;
    private static final int SLOT_RMSTRIKE    = 14;
    private static final int SLOT_CLRSTRIKE   = 16;
    private static final int SLOT_POINT_HIST  = 20;
    private static final int SLOT_POINT_SUM   = 21;
    private static final int SLOT_BANK_LOG    = 24;
    private static final int SLOT_EDIT_BANK   = 26;
    private static final int SLOT_DISBAND     = 22;
    private static final int SLOT_POINTS      = 28;
    private static final int SLOT_ANNOUNCE    = 30;
    private static final int SLOT_RENAME      = 32;
    private static final int SLOT_TRANSFER    = 34;

    private final ApexCore plugin;

    public ClanAdminGUI(ApexCore plugin) { this.plugin = plugin; }

    public void open(Player staff, Clan clan) {
        Inventory inv = Bukkit.createInventory(null, 54,
                TITLE_PREFIX + clan.getName());

        // Background
        ItemStack black = glass((short) 15);
        ItemStack gray  = glass((short) 7);
        for (int i = 0; i < 54; i++) inv.setItem(i, gray);
        for (int s : new int[]{0,1,2,3,4,5,6,7,8,9,17,18,26,27,35,36,44,45,46,47,48,49,50,51,52,53})
            inv.setItem(s, black);

        // ── Team Info ──────────────────────────────────────────────────────
        List<String> infoLore = new ArrayList<>();
        infoLore.add(cc("&8⎯⎯⎯⎯⎯⎯⎯⎯⎯⎯⎯⎯⎯⎯⎯⎯⎯⎯⎯"));
        infoLore.add(cc("&7Tag: &f[" + clan.getTag() + "]"));
        infoLore.add(cc("&7Members: &f" + clan.getMembers().size() + "/" + clan.getMaxMembers()));
        infoLore.add(cc("&7Points: &e" + df.format(clan.getPoints())));
        infoLore.add(cc("&7Kills: &a" + clan.getKills() + "  &7Deaths: &c" + clan.getDeaths()));
        infoLore.add(cc("&7KDR: &f" + df.format(clan.getKDR())));
        infoLore.add(cc("&7KoTH Wins: &6" + clan.getKothWins()));
        infoLore.add(cc("&7Balance: &a$" + df.format(clan.getBalance())));
        infoLore.add(cc("&7Strikes: " + (clan.getStrikes() >= 2 ? "&c" : "&e") + clan.getStrikes() + "/3"));
        if (!clan.getAnnouncement().isEmpty())
            infoLore.add(cc("&7MOTD: &f" + clan.getAnnouncement()));
        infoLore.add(cc("&8⎯⎯⎯⎯⎯⎯⎯⎯⎯⎯⎯⎯⎯⎯⎯⎯⎯⎯⎯"));
        inv.setItem(SLOT_INFO, makeItem(Material.NETHER_STAR,
                cc("&6&l" + clan.getName().toUpperCase()), infoLore));

        // ── Vault ─────────────────────────────────────────────────────────
        inv.setItem(SLOT_VAULT, makeItem(Material.CHEST,
                cc("&6&lVIEW VAULT"),
                Collections.singletonList(cc("&7Click to silently open the team item vault."))));

        // ── Point History ─────────────────────────────────────────────────
        inv.setItem(SLOT_POINT_HIST, makeItem(Material.BOOK,
                cc("&6&lPOINT HISTORY"),
                Arrays.asList(cc("&7View audited team point changes."),
                        cc("&7Sources, amounts, players, timestamps."))));

        // ── Point Breakdown ───────────────────────────────────────────────
        inv.setItem(SLOT_POINT_SUM, makeItem(Material.GOLD_NUGGET,
                cc("&e&lPOINT BREAKDOWN"),
                Arrays.asList(cc("&7Totals grouped by source."),
                        cc("&7Useful for spotting farming patterns."))));

        // ── Bank Log ──────────────────────────────────────────────────────
        inv.setItem(SLOT_BANK_LOG, makeItem(Material.GOLD_INGOT,
                cc("&a&lVIEW BANK LOG"),
                Arrays.asList(cc("&7Balance: &a$" + df.format(clan.getBalance())),
                        cc("&7Click to view recent bank transactions."))));

        // ── Edit Bank ─────────────────────────────────────────────────────
        inv.setItem(SLOT_EDIT_BANK, makeItem(Material.EMERALD_BLOCK,
                cc("&2&lEDIT BANK"),
                Arrays.asList(cc("&7Use chat command:"),
                        cc("&e/team admin bank " + clan.getName() + " <add/remove/set> <amount>"))));

        // ── Issue Strike ──────────────────────────────────────────────────
        inv.setItem(SLOT_STRIKE, makeItem(Material.REDSTONE,
                cc("&c&lISSUE STRIKE"),
                Arrays.asList(cc("&7Left-click to issue a strike."),
                        cc("&8Broadcasts server-wide (TheArchon style)."),
                        cc("&8Penalties: 1st=−10% pts, 2nd=−20% pts, 3rd=disband."))));

        // ── Remove Strike ─────────────────────────────────────────────────
        inv.setItem(SLOT_RMSTRIKE, makeItem(Material.EMERALD,
                cc("&a&lREMOVE LAST STRIKE"),
                Arrays.asList(cc("&7Removes the most recent strike."),
                        cc("&7Current: &e" + clan.getStrikes() + "/3"))));

        // ── Clear All Strikes ─────────────────────────────────────────────
        inv.setItem(SLOT_CLRSTRIKE, makeItem(Material.BARRIER,
                cc("&e&lCLEAR ALL STRIKES"),
                Collections.singletonList(cc("&7Clears all " + clan.getStrikes() + " strike(s)."))));

        // ── Force Disband ─────────────────────────────────────────────────
        inv.setItem(SLOT_DISBAND, makeItem(Material.TNT,
                cc("&4&lFORCE DISBAND"),
                Arrays.asList(cc("&cShift+Click to permanently disband this team."),
                        cc("&8This cannot be undone."))));

        // ── Edit Points ───────────────────────────────────────────────────
        inv.setItem(SLOT_POINTS, makeItem(Material.GOLD_INGOT,
                cc("&6&lEDIT POINTS"),
                Arrays.asList(cc("&7Use chat command:"),
                        cc("&e/team admin points " + clan.getName() + " <add/remove/set> <amount>"))));

        // ── Set Announcement ──────────────────────────────────────────────
        inv.setItem(SLOT_ANNOUNCE, makeItem(Material.SIGN,
                cc("&b&lSET ANNOUNCEMENT"),
                Arrays.asList(cc("&7Use chat command:"),
                        cc("&e/team admin announce " + clan.getName() + " <message>"))));

        // ── Rename ────────────────────────────────────────────────────────
        inv.setItem(SLOT_RENAME, makeItem(Material.NAME_TAG,
                cc("&d&lRENAME CLAN"),
                Arrays.asList(cc("&7Use chat command:"),
                        cc("&e/team admin rename " + clan.getName() + " <newname>"))));

        // ── Transfer Leader ───────────────────────────────────────────────
        inv.setItem(SLOT_TRANSFER, makeItem(Material.GOLD_HELMET,
                cc("&e&lTRANSFER LEADERSHIP"),
                Arrays.asList(cc("&7Use chat command:"),
                        cc("&e/team admin transfer " + clan.getName() + " <player>"))));

        staff.openInventory(inv);
    }

    @EventHandler
    public void onClick(InventoryClickEvent e) {
        if (!(e.getWhoClicked() instanceof Player)) return;
        Player staff = (Player) e.getWhoClicked();
        if (!e.getView().getTitle().startsWith(ChatColor.DARK_RED + "Admin: ")) return;

        e.setCancelled(true);
        if (e.getCurrentItem() == null || e.getCurrentItem().getType() == Material.AIR) return;
        if (!staff.hasPermission("apex.admin")) return;

        // Extract team name from GUI title
        String clanName = ChatColor.stripColor(e.getView().getTitle()).replace("Admin: ", "").trim();
        Clan clan = plugin.getClanManager().getClanByName(clanName);
        if (clan == null) { staff.closeInventory(); return; }

        int slot = e.getRawSlot();

        switch (slot) {
            case SLOT_VAULT:
                staff.closeInventory();
                staff.openInventory(clan.getVault());
                gg.theapex.core.utils.LogUtil.logAdminAction(staff.getName(), "team vault open (gui)", clan.getName());
                staff.sendMessage(ChatColor.GREEN + "✔ " + ChatColor.GRAY
                        + "Opened " + clan.getName() + "'s vault.");
                break;

            case SLOT_POINT_HIST:
                staff.closeInventory();
                new ClanPointHistoryGUI(plugin).open(staff, clan, 1);
                break;

            case SLOT_POINT_SUM:
                staff.closeInventory();
                new ClanPointHistoryGUI(plugin).openBreakdown(staff, clan);
                break;

            case SLOT_BANK_LOG:
                staff.closeInventory();
                staff.performCommand("clan admin bank " + clan.getName());
                break;

            case SLOT_EDIT_BANK:
                staff.closeInventory();
                staff.sendMessage(ChatColor.GRAY + "Use: " + ChatColor.YELLOW
                        + "/team admin bank " + clan.getName() + " <add/remove/set> <amount>");
                break;

            case SLOT_STRIKE:
                staff.closeInventory();
                staff.sendMessage(ChatColor.YELLOW + "Type the strike reason in chat (or 'cancel'):");
                waitForChatInput(staff, clan, "STRIKE");
                break;

            case SLOT_RMSTRIKE:
                if (clan.getStrikes() == 0) {
                    staff.sendMessage(ChatColor.RED + "✖ " + ChatColor.GRAY + "No strikes to remove.");
                    return;
                }
                clan.removeLastStrike();
                plugin.getClanManager().saveClan(clan);
                staff.sendMessage(ChatColor.GREEN + "✔ Removed one strike. Now: "
                        + clan.getStrikes() + "/3");
                clan.broadcast(ChatColor.GREEN + "✔ A strike has been removed by " + staff.getName() + ".");
                open(staff, clan); // refresh
                break;

            case SLOT_CLRSTRIKE:
                int old = clan.getStrikes();
                clan.clearStrikes();
                plugin.getClanManager().saveClan(clan);
                staff.sendMessage(ChatColor.GREEN + "✔ Cleared " + old + " strikes.");
                clan.broadcast(ChatColor.GREEN + "✔ All strikes cleared by " + staff.getName() + ".");
                open(staff, clan);
                break;

            case SLOT_DISBAND:
                if (e.isShiftClick()) {
                    staff.closeInventory();
                    Bukkit.broadcastMessage(ChatColor.DARK_RED + "" + ChatColor.BOLD
                            + "⚠ " + ChatColor.RED + "Team " + clan.getName()
                            + " has been force-disbanded by staff!");
                    plugin.getClanManager().disbandClan(clan);
                    staff.sendMessage(ChatColor.GREEN + "✔ Team disbanded.");
                } else {
                    staff.sendMessage(ChatColor.RED + "Shift+Click to confirm disband.");
                }
                break;
        }
    }

    // ── Simple 1-message chat capture using a BukkitRunnable listener ─────
    private void waitForChatInput(Player staff, Clan clan, String action) {
        org.bukkit.event.Listener chatListener = new org.bukkit.event.Listener() {};
        plugin.getServer().getPluginManager().registerEvents(chatListener, plugin);

        new org.bukkit.scheduler.BukkitRunnable() {
            int ticks = 0;
            @Override public void run() {
                ticks++;
                if (ticks > 400) { cancel(); return; } // 20s timeout
            }
        }.runTaskTimer(plugin, 1L, 1L);

        // NOTE: For production use a proper ConversationAPI or ChatInputManager.
        // This is a lightweight placeholder that directs staff to the command.
        staff.sendMessage(ChatColor.GRAY + "Use: " + ChatColor.YELLOW
                + "/team admin strike " + clan.getName() + " <reason>");
    }

    // ── Helpers ───────────────────────────────────────────────────────────

    private ItemStack makeItem(Material mat, String name, List<String> lore) {
        ItemStack item = new ItemStack(mat);
        ItemMeta meta = item.getItemMeta();
        meta.setDisplayName(name);
        meta.setLore(lore);
        item.setItemMeta(meta);
        return item;
    }

    private ItemStack glass(short data) {
        ItemStack g = new ItemStack(Material.STAINED_GLASS_PANE, 1, data);
        ItemMeta m = g.getItemMeta();
        m.setDisplayName(" ");
        g.setItemMeta(m);
        return g;
    }

    private String cc(String s) {
        return ChatColor.translateAlternateColorCodes('&', s);
    }
}
