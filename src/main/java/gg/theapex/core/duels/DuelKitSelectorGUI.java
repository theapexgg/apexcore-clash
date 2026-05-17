package gg.theapex.core.duels;

import gg.theapex.core.ApexCore;
import gg.theapex.core.duels.StoredDuelKit;
import gg.theapex.core.managers.DuelKitManager;
import gg.theapex.core.managers.DuelManager;
import gg.theapex.core.utils.ChatUtil;

import net.md_5.bungee.api.chat.ClickEvent;
import net.md_5.bungee.api.chat.ComponentBuilder;
import net.md_5.bungee.api.chat.HoverEvent;
import net.md_5.bungee.api.chat.TextComponent;

import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.util.*;

public class DuelKitSelectorGUI implements Listener {

    public static final String TITLE = ChatUtil.color("&8» &6&lDUEL &8— &7Choose Kit");

    private static final int[] KIT_SLOTS = {
            10, 11, 12, 13, 14, 15, 16,
            19, 20, 21, 22, 23, 24, 25,
            28, 29, 30, 31, 32, 33, 34
    };

    private final ApexCore plugin;
    private final Map<UUID, UUID> pendingInvites = new HashMap<>();
    private final Map<UUID, Integer> invitePages = new HashMap<>();

    public DuelKitSelectorGUI(ApexCore plugin) {
        this.plugin = plugin;
        plugin.getServer().getPluginManager().registerEvents(this, plugin);
    }

    public void open(Player sender, Player target) {
        pendingInvites.put(sender.getUniqueId(), target.getUniqueId());
        invitePages.put(sender.getUniqueId(), 0);
        render(sender, target);
    }

    private void render(Player sender, Player target) {
        UUID senderId = sender.getUniqueId();
        int page = invitePages.getOrDefault(senderId, 0);
        List<String> kitIds = plugin.getDuelKitManager().getSelectableKitIds();
        int perPage = KIT_SLOTS.length;
        int startIdx = page * perPage;
        int totalPages = Math.max(1, (int) Math.ceil(kitIds.size() / (double) perPage));

        SelectorHolder holder = new SelectorHolder(page, totalPages);
        Inventory gui = Bukkit.createInventory(holder, 54, TITLE);
        holder.setInventory(gui);

        ItemStack border = makePane((short) 7, " ");
        for (int i = 0; i < 54; i++) gui.setItem(i, border);

        for (int i = 0; i < perPage; i++) {
            int dataIdx = startIdx + i;
            if (dataIdx < kitIds.size()) {
                String kitId = kitIds.get(dataIdx);
                gui.setItem(KIT_SLOTS[i], buildKitItem(kitId, target));
                holder.getSlotToKit().put(KIT_SLOTS[i], kitId);
            }
        }

        gui.setItem(45, page > 0 ? makePane((short) 5, cc("&e◄ Previous")) : makePane((short) 7, " "));
        gui.setItem(49, buildCancelItem());
        gui.setItem(53, (page + 1) < totalPages ? makePane((short) 5, cc("&eNext ►")) : makePane((short) 7, " "));

        sender.openInventory(gui);
    }

    @EventHandler
    public void onClick(InventoryClickEvent event) {
        if (!(event.getWhoClicked() instanceof Player)) return;
        InventoryHolder holder = event.getView().getTopInventory().getHolder();
        if (!(holder instanceof SelectorHolder)) return;

        event.setCancelled(true);
        Player sender = (Player) event.getWhoClicked();
        SelectorHolder gui = (SelectorHolder) holder;
        int slot = event.getRawSlot();
        int topSize = event.getView().getTopInventory().getSize();
        if (slot < 0 || slot >= topSize) return;

        if (slot == 45 && gui.getPage() > 0) {
            UUID targetId = pendingInvites.get(sender.getUniqueId());
            if (targetId == null) return;
            Player target = Bukkit.getPlayer(targetId);
            if (target == null) return;
            invitePages.put(sender.getUniqueId(), gui.getPage() - 1);
            render(sender, target);
            return;
        }
        if (slot == 53 && gui.getPage() + 1 < gui.getTotalPages()) {
            UUID targetId = pendingInvites.get(sender.getUniqueId());
            if (targetId == null) return;
            Player target = Bukkit.getPlayer(targetId);
            if (target == null) return;
            invitePages.put(sender.getUniqueId(), gui.getPage() + 1);
            render(sender, target);
            return;
        }

        ItemStack clicked = event.getCurrentItem();
        if (clicked == null || clicked.getType() == Material.AIR
                || clicked.getType() == Material.STAINED_GLASS_PANE) return;

        if (clicked.getType() == Material.WOOL && clicked.getDurability() == 14) {
            pendingInvites.remove(sender.getUniqueId());
            invitePages.remove(sender.getUniqueId());
            plugin.getDuelManager().clearPendingWager(sender);
            sender.closeInventory();
            sender.sendMessage(cc("&c✖ Duel invite cancelled."));
            return;
        }

        String kitId = gui.getSlotToKit().get(slot);
        if (kitId == null) kitId = matchKitId(clicked);
        if (kitId == null) return;

        UUID targetUUID = pendingInvites.remove(sender.getUniqueId());
        invitePages.remove(sender.getUniqueId());
        if (targetUUID == null) { sender.closeInventory(); return; }

        Player target = Bukkit.getPlayer(targetUUID);
        if (target == null || !target.isOnline()) {
            sender.closeInventory();
            sender.sendMessage(cc("&c✖ Player went offline!"));
            return;
        }

        sender.closeInventory();

        DuelManager dm = plugin.getDuelManager();
        if (dm.isInDuel(sender))      { sender.sendMessage(cc("&cYou are already in a duel!")); return; }
        if (dm.isInDuel(target))      { sender.sendMessage(cc("&c" + target.getName() + " is already in a duel!")); return; }
        if (dm.isSentRequest(sender)) { sender.sendMessage(cc("&cYou already have a pending request! &7(/duel deny)")); return; }

        sendInvite(sender, target, kitId);
    }

    @EventHandler
    public void onClose(InventoryCloseEvent event) {
        InventoryHolder holder = event.getInventory().getHolder();
        if (!(holder instanceof SelectorHolder)) return;
        UUID senderId = event.getPlayer().getUniqueId();
        if (pendingInvites.remove(senderId) != null && event.getPlayer() instanceof Player) {
            invitePages.remove(senderId);
            plugin.getDuelManager().clearPendingWager((Player) event.getPlayer());
        }
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onDrag(InventoryDragEvent event) {
        InventoryHolder holder = event.getView().getTopInventory().getHolder();
        if (!(holder instanceof SelectorHolder)) return;
        event.setCancelled(true);
    }

    private void sendInvite(Player sender, Player target, String kitId) {
        DuelManager dm = plugin.getDuelManager();
        double wager = dm.getPendingWager(sender);
        if (wager > 0) {
            dm.sendRequest(sender, target, kitId, wager);
            dm.clearPendingWager(sender);
        } else {
            dm.sendRequest(sender, target, kitId);
        }
    }

    private ItemStack buildKitItem(String kitId, Player target) {
        StoredDuelKit kit = plugin.getDuelKitManager().resolve(kitId);
        Material icon = kit.getIcon() != null ? kit.getIcon() : Material.CHEST;
        ItemStack item = new ItemStack(icon);
        ItemMeta meta = item.getItemMeta();
        meta.setDisplayName(cc("&e&l" + kit.getDisplayName()));

        List<String> lore = new ArrayList<>();
        lore.add(cc("&8" + kitId));
        lore.add(cc("&8&m" + repeat("—", 22)));
        if (kit.getDescription() != null && !kit.getDescription().isEmpty()) {
            lore.add(cc(" &7" + kit.getDescription()));
            lore.add(cc(""));
        }

        if (DuelKitManager.OWN_ITEMS_ID.equals(kitId)) {
            lore.add(cc(" &7Your current gear will be used."));
            lore.add(cc(" &aInventory preview shown before start."));
        } else {
            lore.add(cc(" &7Configured duel/tournament loadout."));
        }

        lore.add(cc(""));
        lore.add(cc(" &7Challenging: &e" + target.getName()));
        lore.add(cc(""));
        lore.add(cc(" &a▶ Click to challenge!"));
        lore.add(cc("&8&m" + repeat("—", 22)));

        meta.setLore(lore);
        item.setItemMeta(meta);
        return item;
    }

    @SuppressWarnings("deprecation")
    private ItemStack buildCancelItem() {
        ItemStack item = new ItemStack(Material.WOOL, 1, (short) 14);
        ItemMeta meta = item.getItemMeta();
        meta.setDisplayName(cc("&c&l✖ CANCEL"));
        meta.setLore(Arrays.asList(cc("&7Click to cancel.")));
        item.setItemMeta(meta);
        return item;
    }

    private ItemStack makePane(short data, String name) {
        ItemStack pane = new ItemStack(Material.STAINED_GLASS_PANE, 1, data);
        ItemMeta meta = pane.getItemMeta();
        meta.setDisplayName(name);
        pane.setItemMeta(meta);
        return pane;
    }

    private String matchKitId(ItemStack item) {
        if (!item.hasItemMeta() || !item.getItemMeta().hasLore()) return null;
        List<String> lore = item.getItemMeta().getLore();
        if (lore == null || lore.isEmpty()) return null;
        String first = ChatColor.stripColor(lore.get(0));
        if (first == null) return null;
        String id = DuelKitManager.normalizeId(first);
        if (plugin.getDuelKitManager().isValidKit(id)) return id;
        return null;
    }

    private String cc(String s) { return ChatUtil.color(s); }
    private String repeat(String s, int n) { return new String(new char[n]).replace("\0", s); }

    public static class SelectorHolder implements InventoryHolder {
        private Inventory inventory;
        private final int page;
        private final int totalPages;
        private final Map<Integer, String> slotToKit = new HashMap<>();

        SelectorHolder(int page, int totalPages) {
            this.page = page;
            this.totalPages = totalPages;
        }

        void setInventory(Inventory inventory) { this.inventory = inventory; }
        int getPage() { return page; }
        int getTotalPages() { return totalPages; }
        Map<Integer, String> getSlotToKit() { return slotToKit; }

        @Override
        public Inventory getInventory() { return inventory; }
    }
}
