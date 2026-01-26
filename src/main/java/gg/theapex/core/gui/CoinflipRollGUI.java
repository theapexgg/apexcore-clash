package gg.theapex.core.gui;

import gg.theapex.core.ApexCore;
import gg.theapex.core.data.CoinflipGame;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.inventory.meta.SkullMeta;
import org.bukkit.scheduler.BukkitRunnable;

import java.util.Random;

public class CoinflipRollGUI {

    private final ApexCore plugin;
    private final CoinflipGame game;
    private final Player creator;
    private final Player challenger;
    private final Inventory inv;

    // Animation state
    private boolean isHeadsCurrent = true;
    private int tickCounter = 0;

    public CoinflipRollGUI(ApexCore plugin, CoinflipGame game, Player challenger) {
        this.plugin = plugin;
        this.game = game;
        this.challenger = challenger;
        this.creator = Bukkit.getPlayer(game.getCreator());
        this.inv = Bukkit.createInventory(null, 27, ChatColor.YELLOW + "Flipping...");
        setupFrame();
    }

    public void start() {
        // Open Inventory
        if (creator.isOnline()) creator.openInventory(inv);
        if (challenger.isOnline()) challenger.openInventory(inv);

        // Start recursive spin (Deceleration effect)
        spin(2); // Start with 2 ticks speed (Fast)
    }

    /**
     * Recursive method that calls itself with increasing delay
     * to simulate friction/slowing down.
     */
    private void spin(int delay) {
        new BukkitRunnable() {
            @Override
            public void run() {
                if (!creator.isOnline() && !challenger.isOnline()) return;

                // Toggle Side
                isHeadsCurrent = !isHeadsCurrent;
                updateCenterSkull();

                // Sound Effect (Pitch drops as it slows)
                float pitch = 2.0f - ((float) delay / 10.0f);
                if (pitch < 0.5f) pitch = 0.5f;
                playSound(Sound.NOTE_STICKS, pitch);

                tickCounter++;

                // Logic for deceleration
                // We increase the delay (slower) as the counter goes up
                int nextDelay = delay;

                if (tickCounter > 5) nextDelay = 3;
                if (tickCounter > 10) nextDelay = 5;
                if (tickCounter > 14) nextDelay = 8;
                if (tickCounter > 17) nextDelay = 12;
                if (tickCounter > 19) nextDelay = 18; // Very slow last ticks

                if (tickCounter >= 20) {
                    // END GAME
                    determineWinner();
                } else {
                    // Continue spinning
                    spin(nextDelay);
                }
            }
        }.runTaskLater(plugin, delay);
    }

    private void updateCenterSkull() {
        ItemStack head = new ItemStack(Material.SKULL_ITEM, 1, (short) 3);
        SkullMeta meta = (SkullMeta) head.getItemMeta();

        if (isHeadsCurrent) {
            // Show Creator (Heads)
            meta.setOwner(game.getCreatorName());
            meta.setDisplayName(ChatColor.YELLOW + "HEADS (" + game.getCreatorName() + ")");
        } else {
            // Show Challenger (Tails)
            meta.setOwner(challenger.getName());
            meta.setDisplayName(ChatColor.GOLD + "TAILS (" + challenger.getName() + ")");
        }

        head.setItemMeta(meta);
        inv.setItem(13, head);

        // Flash Glass
        fillGlass(isHeadsCurrent ? 4 : 1); // Yellow or Orange glass
    }

    private void determineWinner() {
        // RNG
        boolean headsWins = new Random().nextBoolean();
        boolean creatorWins = (game.isCreatorHeads() == headsWins);

        Player winner = creatorWins ? creator : challenger;
        Player loser = creatorWins ? challenger : creator;

        // Visuals
        ItemStack winSkull = new ItemStack(Material.SKULL_ITEM, 1, (short) 3);
        SkullMeta meta = (SkullMeta) winSkull.getItemMeta();
        meta.setOwner(winner.getName());
        meta.setDisplayName(ChatColor.GREEN + "WINNER: " + winner.getName());
        winSkull.setItemMeta(meta);
        inv.setItem(13, winSkull);

        fillGlass(5); // Green Glass
        playSound(Sound.LEVEL_UP, 1f);
        playSound(Sound.EXPLODE, 1f); // Impact sound

        // Payout
        double total = game.getAmount() * 2;
        plugin.getEconomyManager().deposit(winner, total);

        // Messages
        String moneyFmt = String.format("%,.0f", total);
        if (winner.isOnline()) winner.sendMessage(ChatColor.GREEN + "YOU WON +$" + moneyFmt);
        if (loser.isOnline()) loser.sendMessage(ChatColor.RED + "YOU LOST -$" + String.format("%,.0f", game.getAmount()));

        // HIGH STAKES WIN ANNOUNCEMENT
        if (game.getAmount() >= 10000) {
            Bukkit.broadcastMessage(ChatColor.translateAlternateColorCodes('&',
                    "&6&lHIGH ROLLER! &a" + winner.getName() + " &7just won &2$" + moneyFmt + " &7against &c" + loser.getName() + "&7!"));
        }
    }

    private void playSound(Sound sound, float pitch) {
        if (creator.isOnline()) creator.playSound(creator.getLocation(), sound, 1f, pitch);
        if (challenger.isOnline()) challenger.playSound(challenger.getLocation(), sound, 1f, pitch);
    }

    private void setupFrame() {
        fillGlass(7); // Grey
    }

    private void fillGlass(int color) {
        ItemStack glass = new ItemStack(Material.STAINED_GLASS_PANE, 1, (short) color);
        ItemMeta meta = glass.getItemMeta();
        meta.setDisplayName(" ");
        glass.setItemMeta(meta);

        for (int i = 0; i < 27; i++) {
            if (i != 13) inv.setItem(i, glass);
        }
    }
}
