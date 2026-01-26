package gg.theapex.core.gui;

import gg.theapex.core.ApexCore;
import gg.theapex.core.crates.Crate;
import gg.theapex.core.crates.CrateReward;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.scheduler.BukkitRunnable;

import java.util.*;
import java.util.concurrent.ThreadLocalRandom;

public class CrateOpenGUI implements Listener {

    private static final Map<UUID, RollingSession> activeSessions = new HashMap<>();

    public static void open(Player p, Crate crate, ItemStack key) {
        if (activeSessions.containsKey(p.getUniqueId())) return;

        // CRATE OPEN LOG
        ApexCore.getInstance().getLogger().info("[CRATE] " + p.getName() + " opened " + crate.getDisplayName());

        // Deduct Key
        if (key.getAmount() > 1) {
            key.setAmount(key.getAmount() - 1);
        } else {
            p.getInventory().removeItem(key);
        }

        RollingSession session = new RollingSession(p, crate);
        activeSessions.put(p.getUniqueId(), session);
        session.start();
    }

    @EventHandler
    public void onClose(InventoryCloseEvent e) {
        if (e.getPlayer() instanceof Player) {
            Player p = (Player) e.getPlayer();
            RollingSession session = activeSessions.get(p.getUniqueId());
            if (session != null && !session.finished) {
                ApexCore.getInstance().getLogger().info("[CRATE] " + p.getName() + " force-closed crate session (inv close)");
                session.forceFinish();
            }
        }
    }

    private static class RollingSession extends BukkitRunnable {
        private final Player p;
        private final Crate crate;
        private final Inventory inv;
        private final List<CrateReward> rollItems = new ArrayList<>();
        private int ticks = 0;
        private boolean finished = false;
        private int glassIndex = 0;
        private final int[] glassColors = {15, 7, 8, 7}; // Grey/Black/Dark Grey theme

        public RollingSession(Player p, Crate crate) {
            this.p = p;
            this.crate = crate;
            this.inv = Bukkit.createInventory(null, 27, ChatColor.translateAlternateColorCodes('&', "&f&lOPENING &8&4&l" + crate.getDisplayName()));
            generateRollItems();
            updateGlass();
            inv.setItem(4, getPointer());
            inv.setItem(22, getPointer());
        }

        public void start() {
            p.openInventory(inv);
            p.playSound(p.getLocation(), Sound.CHEST_OPEN, 1f, 1f);
            this.runTaskTimer(ApexCore.getInstance(), 0L, 1L);
        }

        @Override
        public void run() {
            if (finished || !p.isOnline()) {
                if (!finished) {
                    this.cancel();
                    activeSessions.remove(p.getUniqueId());
                }
                return;
            }

            ticks++;
            int period = 1;
            if (ticks > 45) period = 2;
            if (ticks > 70) period = 3;
            if (ticks > 90) period = 5;
            if (ticks > 100) period = 8;
            if (ticks > 120) {
                finish();
                return;
            }

            if (ticks % period == 0) {
                shiftItems();
                float pitch = 2.0f - ((float) ticks / 100f);
                if (pitch < 0.6f) pitch = 0.6f;
                p.playSound(p.getLocation(), Sound.CLICK, 0.4f, pitch);
            }

            if (ticks % 3 == 0) updateGlass();
        }

        private void shiftItems() {
            if (rollItems.isEmpty()) return;
            CrateReward first = rollItems.remove(0);
            rollItems.add(first);

            for (int i = 0; i < 9; i++) {
                if (i < rollItems.size()) {
                    inv.setItem(9 + i, CratePreviewGUI.createSmartRewardDisplay(rollItems.get(i)));
                }
            }
        }

        private void finish() {
            finished = true;
            this.cancel();

            // Index 4 is the visual center of the roll
            CrateReward winner = rollItems.get(4);

            ApexCore.getInstance().getLogger().info("[CRATE-WIN] " + p.getName() + " won " + winner.getName() + " (" + winner.getChance() + "%)");

            flashBorder(5); // Lime Glass
            p.playSound(p.getLocation(), Sound.LEVEL_UP, 1f, 1f);
            p.playSound(p.getLocation(), Sound.EXPLODE, 0.6f, 1.5f);

            giveReward(p, winner, crate);

            new BukkitRunnable() {
                @Override
                public void run() {
                    activeSessions.remove(p.getUniqueId());
                    if (p.isOnline()) p.closeInventory();
                }
            }.runTaskLater(ApexCore.getInstance(), 40L);
        }

        public void forceFinish() {
            if (finished) return;
            finished = true;
            this.cancel();

            CrateReward winner = rollItems.get(4);
            ApexCore.getInstance().getLogger().info("[CRATE-FORCE] " + p.getName() + " force-won " + winner.getName());
            giveReward(p, winner, crate);
            activeSessions.remove(p.getUniqueId());
        }

        private void generateRollItems() {
            // Generate enough items for the roll animation
            for (int i = 0; i < 150; i++) {
                rollItems.add(getRandomReward());
            }
        }

        private CrateReward getRandomReward() {
            if (crate.getRewards().isEmpty()) return null;

            double totalWeight = 0.0;
            for (CrateReward r : crate.getRewards()) {
                totalWeight += r.getChance();
            }

            // Safety check for zero weight
            if (totalWeight <= 0) return crate.getRewards().get(0);

            double r = ThreadLocalRandom.current().nextDouble() * totalWeight;
            double current = 0.0;

            for (CrateReward reward : crate.getRewards()) {
                current += reward.getChance();
                if (current >= r) {
                    return reward;
                }
            }
            // Fallback should be statistically impossible but return first item just in case
            return crate.getRewards().get(0);
        }

        private void updateGlass() {
            glassIndex = (glassIndex + 1) % glassColors.length;
            ItemStack glass = createGlass(glassColors[glassIndex]);
            for (int i = 0; i < 9; i++) if (i != 4) inv.setItem(i, glass);
            for (int i = 18; i < 27; i++) if (i != 22) inv.setItem(i, glass);
        }

        private void flashBorder(int data) {
            ItemStack glass = createGlass(data);
            for (int i = 0; i < 9; i++) if (i != 4) inv.setItem(i, glass);
            for (int i = 18; i < 27; i++) if (i != 22) inv.setItem(i, glass);
        }

        private ItemStack getPointer() {
            ItemStack item = new ItemStack(Material.HOPPER);
            ItemMeta meta = item.getItemMeta();
            meta.setDisplayName(ChatColor.GREEN + "▼ REWARD ▼");
            item.setItemMeta(meta);
            return item;
        }

        private ItemStack createGlass(int data) {
            ItemStack item = new ItemStack(Material.STAINED_GLASS_PANE, 1, (short) data);
            ItemMeta meta = item.getItemMeta();
            meta.setDisplayName(" ");
            item.setItemMeta(meta);
            return item;
        }
    }

    // --- REWARD GIVING LOGIC ---
    private static void giveReward(Player p, CrateReward reward, Crate crate) {
        if (!reward.getItems().isEmpty()) {
            int multiplier = reward.getAmount(); // e.g. 5

            for (String itemStr : reward.getItems()) {
                ItemStack baseItem = ApexCore.getInstance().getCrateManager().parseItem(itemStr);
                if (baseItem == null) continue;

                // FIX: Check if item is stackable
                boolean isStackable = baseItem.getMaxStackSize() > 1;

                // Special case for tools/armor/potions/books - usually unstackable in 1.8 PvP
                if (baseItem.getType().name().endsWith("SWORD") ||
                        baseItem.getType().name().endsWith("AXE") ||
                        baseItem.getType().name().endsWith("BOOTS") ||
                        baseItem.getType().name().endsWith("LEGGINGS") ||
                        baseItem.getType().name().endsWith("CHESTPLATE") ||
                        baseItem.getType().name().endsWith("HELMET") ||
                        baseItem.getType() == Material.ENCHANTED_BOOK) {
                    isStackable = false;
                }

                if (isStackable) {
                    // Normal behavior: Stack them up
                    ItemStack give = baseItem.clone();
                    give.setAmount(baseItem.getAmount() * multiplier);
                    safeGive(p, give);
                } else {
                    // Unstackable behavior: Loop and give individual items
                    for (int i = 0; i < multiplier; i++) {
                        safeGive(p, baseItem.clone());
                    }
                }
            }
        }

        if (!reward.getCommands().isEmpty()) {
            for (String cmd : reward.getCommands()) {
                Bukkit.dispatchCommand(Bukkit.getConsoleSender(), cmd.replace("%player%", p.getName()));
            }
        }

        p.sendMessage("");
        p.sendMessage(ChatColor.translateAlternateColorCodes('&', "&6&lCRATE REWARD"));
        p.sendMessage(ChatColor.translateAlternateColorCodes('&', "&eYou won &f" + reward.getName()));
        p.sendMessage("");

        if (reward.isBroadcast()) {
            Bukkit.broadcastMessage(ChatColor.translateAlternateColorCodes('&', "&6[!] &e" + p.getName() + " &7won &f" + reward.getName() + " &7from &6" + crate.getDisplayName()));
        }
    }

    private static void safeGive(Player p, ItemStack item) {
        if (p.getInventory().firstEmpty() != -1) {
            p.getInventory().addItem(item);
        } else {
            p.getWorld().dropItemNaturally(p.getLocation(), item);
        }
    }
}
