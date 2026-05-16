package gg.theapex.core.duels;

import gg.theapex.core.ApexCore;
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
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.util.*;

public class DuelKitSelectorGUI implements Listener {

    private static final String GUI_TITLE = ChatUtil.color("&8» &6&lDUEL &8— &7Choose Kit");

    private final ApexCore plugin;

    // sender UUID → target UUID, pending kit selection
    private final Map<UUID, UUID> pendingInvites = new HashMap<>();

    public DuelKitSelectorGUI(ApexCore plugin) {
        this.plugin = plugin;
        plugin.getServer().getPluginManager().registerEvents(this, plugin);
    }

    // ── Open ─────────────────────────────────────────────────────────────────

    public void open(Player sender, Player target) {
        pendingInvites.put(sender.getUniqueId(), target.getUniqueId());

        Inventory gui = Bukkit.createInventory(null, 27, GUI_TITLE);

        // Gray glass border fills everything
        ItemStack border = makePane((short) 7, " ");
        for (int i = 0; i < 27; i++) gui.setItem(i, border);

        // Kit slots in middle row: 10, 12, 14, 16
        DuelKit[] kits = DuelKit.values();
        int[] slots = {10, 12, 14, 16};
        for (int i = 0; i < kits.length && i < slots.length; i++) {
            gui.setItem(slots[i], buildKitItem(kits[i], target));
        }

        // Cancel button — bottom center
        gui.setItem(22, buildCancelItem());

        sender.openInventory(gui);
    }

    // ── Click ─────────────────────────────────────────────────────────────────

    @EventHandler
    public void onClick(InventoryClickEvent event) {
        if (!(event.getWhoClicked() instanceof Player)) return;
        if (!GUI_TITLE.equals(event.getInventory().getTitle())) return;

        event.setCancelled(true);

        Player sender = (Player) event.getWhoClicked();
        ItemStack clicked = event.getCurrentItem();

        if (clicked == null || clicked.getType() == Material.AIR
                || clicked.getType() == Material.STAINED_GLASS_PANE) return;

        // Cancel button (red wool)
        if (clicked.getType() == Material.WOOL && clicked.getDurability() == 14) {
            pendingInvites.remove(sender.getUniqueId());
            sender.closeInventory();
            sender.sendMessage(cc("&c✖ Duel invite cancelled."));
            return;
        }

        // Kit selected
        DuelKit kit = matchKit(clicked);
        if (kit == null) return;

        UUID targetUUID = pendingInvites.remove(sender.getUniqueId());
        if (targetUUID == null) { sender.closeInventory(); return; }

        Player target = Bukkit.getPlayer(targetUUID);
        if (target == null || !target.isOnline()) {
            sender.closeInventory();
            sender.sendMessage(cc("&c✖ Player went offline!"));
            return;
        }

        sender.closeInventory();

        // Re-validate before sending
        DuelManager dm = plugin.getDuelManager();
        if (dm.isInDuel(sender))      { sender.sendMessage(cc("&cYou are already in a duel!")); return; }
        if (dm.isInDuel(target))      { sender.sendMessage(cc("&c" + target.getName() + " is already in a duel!")); return; }
        if (dm.isSentRequest(sender)) { sender.sendMessage(cc("&cYou already have a pending request! &7(/duel deny)")); return; }

        sendInvite(sender, target, kit);
    }

    // ── Close (cancel if closed without picking) ──────────────────────────────

    @EventHandler
    public void onClose(InventoryCloseEvent event) {
        if (!GUI_TITLE.equals(event.getInventory().getTitle())) return;
        // Only remove if they didn't click — clicking removes it first
        pendingInvites.remove(event.getPlayer().getUniqueId());
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onDrag(InventoryDragEvent event) {
        if (event.getView() == null || !GUI_TITLE.equals(event.getView().getTitle())) return;
        int top = event.getView().getTopInventory().getSize();
        for (int raw : event.getRawSlots()) {
            if (raw < top) {
                event.setCancelled(true);
                return;
            }
        }
    }

    // ── Send invite ───────────────────────────────────────────────────────────

    private void sendInvite(Player sender, Player target, DuelKit kit) {
        plugin.getDuelManager().sendRequest(sender, target, kit);

        sender.sendMessage(cc(""));
        sender.sendMessage(cc("  &6&lDUEL REQUEST SENT"));
        sender.sendMessage(cc("  &7To: &e" + target.getName()));
        sender.sendMessage(cc("  &7Kit: &e" + kit.getDisplayName() + " &8— &7" + kit.getDescription()));
        sender.sendMessage(cc("  &8Expires in 60 seconds. &7(/duel deny to cancel)"));
        sender.sendMessage(cc(""));

        target.sendMessage(cc(""));
        target.sendMessage(cc("  &6&l⚔ DUEL REQUEST"));
        target.sendMessage(cc("  &7From: &e" + sender.getName()));
        target.sendMessage(cc("  &7Kit: &e" + kit.getDisplayName() + " &8— &7" + kit.getDescription()));
        target.sendMessage(cc(""));

        TextComponent acceptBtn = new TextComponent(cc("  &a&l[ ✔ ACCEPT ]"));
        acceptBtn.setClickEvent(new ClickEvent(ClickEvent.Action.RUN_COMMAND, "/duel accept"));
        acceptBtn.setHoverEvent(new HoverEvent(HoverEvent.Action.SHOW_TEXT,
                new ComponentBuilder(cc("&aClick to accept the duel!")).create()));

        TextComponent space = new TextComponent("   ");

        TextComponent denyBtn = new TextComponent(cc("&c&l[ ✖ DENY ]"));
        denyBtn.setClickEvent(new ClickEvent(ClickEvent.Action.RUN_COMMAND, "/duel deny"));
        denyBtn.setHoverEvent(new HoverEvent(HoverEvent.Action.SHOW_TEXT,
                new ComponentBuilder(cc("&cClick to deny.")).create()));

        target.spigot().sendMessage(acceptBtn, space, denyBtn);
        target.sendMessage(cc(""));
    }

    // ── Item builders ─────────────────────────────────────────────────────────

    @SuppressWarnings("deprecation")
    private ItemStack buildKitItem(DuelKit kit, Player target) {
        ItemStack item = new ItemStack(kit.getIcon());
        ItemMeta meta = item.getItemMeta();
        meta.setDisplayName(cc("&e&l" + kit.getDisplayName()));

        List<String> lore = new ArrayList<>();
        lore.add(cc("&8&m" + repeat("—", 22)));
        lore.add(cc(" &7" + kit.getDescription()));
        lore.add(cc(""));

        if (kit == DuelKit.OWN_ITEMS) {
            lore.add(cc(" &7Your current gear will be used."));
            lore.add(cc(" &aInventory preview shown before start."));
        } else {
            lore.add(cc(" &7Contents:"));
            for (String line : kitPreview(kit)) {
                lore.add(cc("  &8» &f" + line));
            }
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
        ItemStack item = new ItemStack(Material.WOOL, 1, (short) 14); // red wool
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

    // ── Kit preview lines ─────────────────────────────────────────────────────

    private List<String> kitPreview(DuelKit kit) {
        switch (kit) {
            case NO_DEBUFF: return Arrays.asList(
                    "Diamond Armor (Prot IV)",
                    "Diamond Sword (Sharp V)",
                    "Health Pots ×16  Speed Pots ×4",
                    "Golden Apples ×4");
            case GAPPLE: return Arrays.asList(
                    "Iron Armor (Prot II)",
                    "Iron Sword (Sharp II)",
                    "Golden Apples ×32");
            case ARCHER: return Arrays.asList(
                    "Chainmail Armor (Prot II)",
                    "Bow (Power V, Infinity)  Arrow ×1",
                    "Stone Sword (Sharp II)",
                    "Health Pots ×6");
            default: return Collections.singletonList("Your own inventory");
        }
    }

    // ── Helpers ───────────────────────────────────────────────────────────────

    private DuelKit matchKit(ItemStack item) {
        if (!item.hasItemMeta() || !item.getItemMeta().hasDisplayName()) return null;
        String name = ChatColor.stripColor(item.getItemMeta().getDisplayName());
        for (DuelKit k : DuelKit.values())
            if (k.getDisplayName().equalsIgnoreCase(name)) return k;
        return null;
    }

    private String cc(String s) { return ChatUtil.color(s); }
    private String repeat(String s, int n) { return new String(new char[n]).replace("\0", s); }
}
