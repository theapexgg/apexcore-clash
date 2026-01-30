package gg.theapex.core.listeners;

import gg.theapex.core.ApexCore;
import gg.theapex.core.classes.Clan;
import gg.theapex.core.commands.EnchantListCommand;
import gg.theapex.core.crates.Crate;
import gg.theapex.core.data.CoinflipGame;
import gg.theapex.core.data.PlayerData;
import gg.theapex.core.gui.*;
import gg.theapex.core.managers.ClanManager;
import gg.theapex.core.managers.KitManager;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.inventory.InventoryType;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.SkullMeta;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.scheduler.BukkitTask;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public class GUIListener implements Listener {

    private final ApexCore plugin;
    private final RetentionGUI retentionGUI;

    // Click cooldown (anti-spam)
    private final ConcurrentHashMap<UUID, Long> clickCooldown = new ConcurrentHashMap<>();

    // Outpost teleport state
    private final Map<UUID, BukkitTask> outpostPendingTasks = new ConcurrentHashMap<>();
    private final Map<UUID, Location> outpostInitialLocations = new ConcurrentHashMap<>();
    private final Map<UUID, Long> outpostStartTimes = new ConcurrentHashMap<>();

    private final String GUIDE_TITLE = ChatColor.DARK_GRAY + "The Apex Wiki";
    private final String OUTPOST_GUI_TITLE = OutpostGUI.TITLE;
    private final String ENCHANT_LIST_TITLE = EnchantListCommand.TITLE;
    private final String BOUNTY_GUI_TITLE = BountyGUI.TITLE;
    private final String KOTH_GUI_TITLE = KothGUI.TITLE;
    private final String LOTTERY_TITLE = LotteryGUI.TITLE; // matches your LotteryGUI constant
    private final String CLAN_TOP_TITLE = ClanManager.TOP_TITLE;
    private final String QUEST_TITLE = "Daily Quests & Missions";
    private final String STATS_TITLE = "Statistics";
    private final String INV_INVENTORY_PREFIX = "'s Inventory";

    public static final String DUEL_GUI_PREFIX = ChatColor.RED + "" + ChatColor.BOLD + "DUEL";

    public GUIListener(ApexCore plugin) {
        this.plugin = plugin;
        this.retentionGUI = new RetentionGUI(plugin);
    }

    private boolean onCooldown(Player p) {
        long now = System.currentTimeMillis();
        Long last = clickCooldown.get(p.getUniqueId());
        if (last != null && (now - last) < 200L) {
            return true;
        }
        clickCooldown.put(p.getUniqueId(), now);
        Bukkit.getScheduler().runTaskLater(plugin, () -> clickCooldown.remove(p.getUniqueId()), 4L);
        return false;
    }

    private boolean isProtectedGuiTitle(String title) {
        if (title == null) return false;

        // Explicit exceptions (from your file)
        if (title.startsWith(ChatColor.GOLD + "Vault #")) return false;
        if (title.equals("Enchant")) return false;

        // NOTE: Shop titles are intentionally not here (ShopListener handles that)
        return title.equals(LeaderboardGUI.TITLE_MAIN) ||
                title.equals(LeaderboardGUI.TITLE_KILLS) ||
                title.equals(LeaderboardGUI.TITLE_KDR) ||
                title.equals(LeaderboardGUI.TITLE_STREAK) ||
                title.equals(LeaderboardGUI.TITLE_TARGET) ||
                title.equals(GUIDE_TITLE) ||
                title.equals(KOTH_GUI_TITLE) ||
                title.equals(STATS_TITLE) ||
                title.equals(CLAN_TOP_TITLE) ||
                title.equals(OUTPOST_GUI_TITLE) ||
                title.equals(ChatColor.YELLOW + "Flipping...") ||
                title.equals(QUEST_TITLE) ||
                title.equals(BOUNTY_GUI_TITLE) ||
                title.equals(CoinflipGUI.TITLE) ||
                title.equals(ChatColor.DARK_GRAY + "High Stakes Coinflip") ||
                title.startsWith(DUEL_GUI_PREFIX) ||
                title.equals(ENCHANT_LIST_TITLE) ||
                title.equals(KitManager.KIT_GUI_TITLE) ||
                title.startsWith(KitManager.PREVIEW_GUI_TITLE) ||
                title.equals(LOTTERY_TITLE) ||
                title.startsWith("Apex Pass") ||
                title.contains("RPS") ||
                title.contains("Quests") ||
                title.contains("Daily Quests") ||
                title.contains("High Stakes RPS") ||
                title.contains("Choose your Move!") ||
                title.equals(ChatColor.DARK_GRAY + "Enchantment List") ||
                title.equals(RetentionGUI.DAILY_TITLE) ||
                title.equals(RetentionGUI.PLAYTIME_TITLE) ||
                title.equals(ClanUpgradeGUI.TITLE) ||
                title.startsWith("Enchant");
    }

    @EventHandler
    public void onInventoryDrag(InventoryDragEvent event) {
        if (event.getView() == null) return;
        String title = event.getView().getTitle();
        if (title == null) return;

        if (!isProtectedGuiTitle(title)) return;

        // Cancel if ANY dragged slot is in the top inventory
        int topSize = event.getView().getTopInventory().getSize();
        for (int rawSlot : event.getRawSlots()) {
            if (rawSlot < topSize) {
                event.setCancelled(true);
                return;
            }
        }
    }

    @EventHandler
    public void onInventoryClick(InventoryClickEvent event) {
        if (!(event.getWhoClicked() instanceof Player)) return;
        Player p = (Player) event.getWhoClicked();

        Inventory clickedInv = event.getClickedInventory();
        String title = event.getView() != null ? event.getView().getTitle() : null;
        if (title == null || clickedInv == null) return;

        // Vanilla enchanting safety (from your file)
        if (event.getInventory() != null && event.getInventory().getType() == InventoryType.ENCHANTING) return;

        // Vault inventories are intentionally not protected here
        if (title.startsWith(ChatColor.GOLD + "Vault #")) return;

        final boolean protectedGui = isProtectedGuiTitle(title);

        // Cooldown only for protected GUIs
        if (protectedGui && onCooldown(p)) {
            event.setCancelled(true);
            return;
        }

        final boolean topInventoryClick = clickedInv.equals(event.getView().getTopInventory());

        // ---- Bottom inventory behavior (don’t break existing flow) ----
        if (!topInventoryClick) {
            // If you're viewing someone else’s inventory, block interaction
            if (title.endsWith(INV_INVENTORY_PREFIX)) {
                event.setCancelled(true);
                return;
            }

            // Prevent shift/keyboard moving items INTO protected GUIs (keeps UX of normal clicks)
            if (protectedGui) {
                ClickType click = event.getClick();
                if (event.isShiftClick() || click.isKeyboardClick() || click == ClickType.NUMBER_KEY) {
                    event.setCancelled(true);
                }
            }
            return;
        }

        // ---- Top inventory click handling ----

        // Hard-protected titles that should never allow moving items
        if (title.endsWith(INV_INVENTORY_PREFIX) ||
                title.equals(ChatColor.YELLOW + "Flipping...") ||
                title.startsWith("Choose")) {
            event.setCancelled(true);
            return;
        }

        // CRATES (your logic)
        if (title.contains("»") || title.contains("PREVIEW") || title.contains("OPENING")) {
            event.setCancelled(true);

            ItemStack current = event.getCurrentItem();
            if (current != null && current.getType() == Material.TRIPWIRE_HOOK && current.hasItemMeta()) {
                Crate crate = plugin.getCrateManager().getCrateByKey(current);
                if (crate != null) {
                    p.closeInventory();
                    CratePreviewGUI.open(p, crate);
                }
            }
            return;
        }

        // KITS (your logic)
        if (title.equals(KitManager.KIT_GUI_TITLE) || title.startsWith(KitManager.PREVIEW_GUI_TITLE)) {
            event.setCancelled(true);

            ItemStack item = event.getCurrentItem();
            if (item != null && item.getType() != Material.AIR) {
                plugin.getKitManager().handleKitClick(
                        p,
                        item,
                        event.getRawSlot(),
                        event.getClick(),
                        event.getInventory() != null ? event.getInventory().getHolder() : null
                );
            }
            return;
        }

        // If not protected, do nothing else
        if (!protectedGui) return;

        // General protected GUI: cancel item movement
        event.setCancelled(true);

        ItemStack item = event.getCurrentItem();
        if (item == null || item.getType() == Material.AIR) return;

        // Common close button behavior
        if (item.getType() == Material.BARRIER) {
            p.closeInventory();
            p.playSound(p.getLocation(), Sound.CLICK, 1f, 1f);
            return;
        }

        // -------------------------
        // CLAN UPGRADE GUI (FIXED)
        // -------------------------
        if (title.equals(ClanUpgradeGUI.TITLE)) {
            Clan clan = plugin.getClanManager().getClanByPlayer(p);
            if (clan == null) {
                p.closeInventory();
                return;
            }

            if (item.getType() == Material.JUKEBOX) {
                if (plugin.getClanManager().upgradeBard(p, clan)) {
                    p.playSound(p.getLocation(), Sound.LEVEL_UP, 1f, 1f);
                    new ClanUpgradeGUI(plugin).open(p, clan);
                } else {
                    p.playSound(p.getLocation(), Sound.VILLAGER_NO, 1f, 1f);
                }
            } else if (item.getType() == Material.CHEST) {
                if (plugin.getClanManager().upgradeVault(p, clan)) {
                    p.playSound(p.getLocation(), Sound.LEVEL_UP, 1f, 1f);
                    new ClanUpgradeGUI(plugin).open(p, clan);
                } else {
                    p.playSound(p.getLocation(), Sound.VILLAGER_NO, 1f, 1f);
                }
            }
            return;
        }

        // -------------------------
        // LEADERBOARDS (safe)
        // -------------------------
        if (title.equals(LeaderboardGUI.TITLE_MAIN)) {
            int slot = event.getSlot();
            LeaderboardGUI gui = new LeaderboardGUI(plugin);

            if (slot == 10) {
                p.playSound(p.getLocation(), Sound.CLICK, 1f, 1f);
                gui.openLeaderboard(p, "kills");
                return;
            }
            if (slot == 12) {
                p.playSound(p.getLocation(), Sound.CLICK, 1f, 1f);
                gui.openLeaderboard(p, "kdr");
                return;
            }
            if (slot == 14) {
                p.playSound(p.getLocation(), Sound.CLICK, 1f, 1f);
                gui.openLeaderboard(p, "streak");
                return;
            }
            if (slot == 16) {
                p.playSound(p.getLocation(), Sound.CLICK, 1f, 1f);
                gui.openLeaderboard(p, "target");
                return;
            }
            return;
        }

        // -------------------------
        // DAILY REWARDS
        // -------------------------
        if (title.equals(RetentionGUI.DAILY_TITLE)) {
            int slot = event.getSlot();

            for (int daySlot : RetentionGUI.DAILY_SLOTS) {
                if (slot != daySlot) continue;

                int clickedIndex = slot - 10;
                PlayerData data = plugin.getPlayerDataManager().getData(p);
                if (data == null) {
                    p.playSound(p.getLocation(), Sound.VILLAGER_NO, 1f, 1f);
                    return;
                }

                if (clickedIndex == data.getDailyStreak()) {
                    plugin.getRetentionManager().tryClaimDaily(p);
                    retentionGUI.openDailyGUI(p);
                } else {
                    p.playSound(p.getLocation(), Sound.VILLAGER_NO, 1f, 1f);
                }
                return;
            }

            if (slot == RetentionGUI.DAILY_PLAYTIME_BUTTON_SLOT) {
                retentionGUI.openPlaytimeGUI(p);
                p.playSound(p.getLocation(), Sound.CLICK, 1f, 1f);
                return;
            }

            return;
        }

        // -------------------------
        // PLAYTIME REWARDS
        // -------------------------
        if (title.equals(RetentionGUI.PLAYTIME_TITLE)) {
            if (event.getSlot() == RetentionGUI.PLAYTIME_BACK_SLOT) {
                retentionGUI.openDailyGUI(p);
                p.playSound(p.getLocation(), Sound.CLICK, 1f, 1f);
                return;
            }

            for (int i = 0; i < RetentionGUI.PLAYTIME_REWARD_SLOTS.length; i++) {
                if (event.getSlot() == RetentionGUI.PLAYTIME_REWARD_SLOTS[i]) {
                    plugin.getRetentionManager().claimPlaytimeReward(p, i);
                    retentionGUI.openPlaytimeGUI(p);
                    return;
                }
            }
            return;
        }

        // -------------------------
        // COINFLIP
        // -------------------------
        if (title.equals(CoinflipGUI.TITLE) || title.equals(ChatColor.DARK_GRAY + "High Stakes Coinflip")) {
            if (item.getType() == Material.SKULL_ITEM && item.getItemMeta() instanceof SkullMeta) {
                SkullMeta meta = (SkullMeta) item.getItemMeta();
                if (meta.hasOwner()) {
                    String creatorName = meta.getOwner();

                    CoinflipGame game = plugin.getCoinflipManager().getActiveGames().stream()
                            .filter(g -> g.getCreatorName().equalsIgnoreCase(creatorName))
                            .findFirst()
                            .orElse(null);

                    p.closeInventory();

                    if (game != null) {
                        plugin.getCoinflipManager().joinGame(p, game);
                    }
                }
            }
            return;
        }

        // -------------------------
        // KOTH
        // -------------------------
        if (title.equals(KOTH_GUI_TITLE)) {
            if (item.getType() == Material.BEACON) {
                if (plugin.getKothManager().isRunning()) {
                    plugin.getKothManager().teleportToKoth(p);
                    p.closeInventory();
                } else {
                    p.sendMessage(ChatColor.RED + "KOTH is not active!");
                    p.playSound(p.getLocation(), Sound.ENDERMAN_TELEPORT, 1f, 1f);
                }
            }
            return;
        }

        // -------------------------
        // OUTPOST GUI
        // -------------------------
        if (title.equals(OUTPOST_GUI_TITLE)) {
            if (item.hasItemMeta()) {
                String warpId = OutpostGUI.getWarpIdFrom(item);
                if (warpId != null) {
                    if (plugin.getWarpManager().hasWarp(warpId)) {
                        Location target = plugin.getWarpManager().getWarp(warpId);
                        p.closeInventory();
                        startOutpostTeleport(p, target, warpId);
                    } else {
                        p.sendMessage(ChatColor.RED + "Warp invalid.");
                    }
                }
            }
            return;
        }

        // -------------------------
        // ENCHANT LIST
        // -------------------------
        if (title.equals(ENCHANT_LIST_TITLE) || title.equals(ChatColor.DARK_GRAY + "Enchantment List")) {
            int slot = event.getSlot();

            if (slot == 11) {
                p.playSound(p.getLocation(), Sound.CLICK, 1f, 1f);
                EnchantListCommand.openEnchantMenu(p, 1);
                return;
            }
            if (slot == 13) {
                p.playSound(p.getLocation(), Sound.CLICK, 1f, 1f);
                EnchantListCommand.openEnchantMenu(p, 2);
                return;
            }
            if (slot == 15) {
                p.playSound(p.getLocation(), Sound.CLICK, 1f, 1f);
                EnchantListCommand.openEnchantMenu(p, 3);
                return;
            }
            return;
        }

        // -------------------------
        // LOTTERY
        // -------------------------
        if (title.equals(LOTTERY_TITLE)) {
            int amount = (event.getSlot() == 11) ? 1 : (event.getSlot() == 13 ? 5 : (event.getSlot() == 15 ? 10 : 0));
            if (amount > 0) {
                p.closeInventory();
                plugin.getLotteryManager().buyTickets(p, amount);
                p.openInventory(new LotteryGUI(plugin.getLotteryManager(), p).getInventory());
            }
        }
    }

    private void startOutpostTeleport(Player player, Location targetLoc, String warpId) {
        UUID playerId = player.getUniqueId();

        if (outpostPendingTasks.containsKey(playerId)) {
            player.sendMessage(ChatColor.RED + "§cTeleport is already in progress!");
            return;
        }

        Location origin = player.getLocation();
        outpostInitialLocations.put(playerId, origin);
        outpostStartTimes.put(playerId, System.currentTimeMillis());

        player.sendMessage(ChatColor.GREEN + "§7Teleporting to §e" + warpId.toUpperCase() + "§7 in §65 §7seconds...");

        BukkitTask task = new BukkitRunnable() {
            @Override
            public void run() {
                if (!player.isOnline()) {
                    cancel();
                    cleanupOutpostMaps(playerId);
                    return;
                }

                Location current = player.getLocation();
                Location start = outpostInitialLocations.get(playerId);

                if (start == null ||
                        current.getBlockX() != start.getBlockX() ||
                        current.getBlockY() != start.getBlockY() ||
                        current.getBlockZ() != start.getBlockZ()) {

                    player.sendMessage(ChatColor.RED + "§cTeleport cancelled! §7You moved.");
                    cancel();
                    cleanupOutpostMaps(playerId);
                    return;
                }

                Long startTime = outpostStartTimes.get(playerId);
                if (startTime == null) startTime = System.currentTimeMillis();

                if (System.currentTimeMillis() - startTime >= 5000L) {
                    player.teleport(targetLoc);
                    player.playSound(player.getLocation(), Sound.ENDERMAN_TELEPORT, 1f, 1.2f);
                    player.sendMessage(ChatColor.GOLD + "§7Teleported to §e" + warpId.toUpperCase() + " §7outpost.");

                    cancel();
                    cleanupOutpostMaps(playerId);
                }
            }
        }.runTaskTimer(plugin, 0L, 1L);

        outpostPendingTasks.put(playerId, task);
    }

    private void cleanupOutpostMaps(UUID playerId) {
        BukkitTask task = outpostPendingTasks.remove(playerId);
        if (task != null) task.cancel();

        outpostInitialLocations.remove(playerId);
        outpostStartTimes.remove(playerId);
    }
}
