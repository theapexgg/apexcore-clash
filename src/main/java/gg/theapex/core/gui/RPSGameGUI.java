package gg.theapex.core.gui;

import gg.theapex.core.ApexCore;
import gg.theapex.core.data.RPSGame;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.HandlerList;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.inventory.meta.SkullMeta;
import org.bukkit.scheduler.BukkitRunnable;

import java.util.Random;

public class RPSGameGUI implements Listener {

    private final ApexCore plugin;
    private final RPSGame game;
    private final Player creator;
    private final Player challenger;
    private final Inventory inv;

    // Selections (0=None, 1=Rock, 2=Paper, 3=Scissors)
    private int creatorChoice = 0;
    private int challengerChoice = 0;

    private int timer = 10;
    private boolean finished = false;
    private boolean revealing = false;

    public RPSGameGUI(ApexCore plugin, RPSGame game, Player challenger) {
        this.plugin = plugin;
        this.game = game;
        this.challenger = challenger;
        this.creator = Bukkit.getPlayer(game.getCreator());
        this.inv = Bukkit.createInventory(null, 27, ChatColor.AQUA + "Choose your Move!");

        setupSelectionMenu();
        plugin.getServer().getPluginManager().registerEvents(this, plugin);
    }

    public void startGame() {
        if (creator != null) creator.openInventory(inv);
        challenger.openInventory(inv);

        // Countdown Task
        new BukkitRunnable() {
            @Override
            public void run() {
                if (finished || revealing) {
                    this.cancel();
                    return;
                }

                if (timer <= 0) {
                    // Force random if AFK
                    if (creatorChoice == 0) creatorChoice = new Random().nextInt(3) + 1;
                    if (challengerChoice == 0) challengerChoice = new Random().nextInt(3) + 1;

                    startRevealAnimation();
                    this.cancel();
                    return;
                }

                // Update Timer Visual (Slot 4)
                if (timer <= 5) {
                    inv.setItem(4, createItem(Material.WATCH, "&eTime left: " + timer + "s", (String[])null));
                    playSound(Sound.CLICK, 2f);
                }
                timer--;
            }
        }.runTaskTimer(plugin, 0L, 20L);
    }

    private void setupSelectionMenu() {
        fillGlass();

        // --- BUTTONS (Center) ---
        inv.setItem(11, createItem(Material.STONE, "&7&lROCK", "&eClick to select!"));
        inv.setItem(13, createItem(Material.PAPER, "&f&lPAPER", "&eClick to select!"));
        inv.setItem(15, createItem(Material.SHEARS, "&c&lSCISSORS", "&eClick to select!"));

        // --- STATUS INDICATORS (Sides) ---
        // Creator (Left - Slot 9)
        updateStatusSlot(9, creator, false);

        // Challenger (Right - Slot 17)
        updateStatusSlot(17, challenger, false);
    }

    @EventHandler
    public void onClick(InventoryClickEvent e) {
        if (!e.getInventory().equals(inv)) return;
        e.setCancelled(true);

        if (finished || revealing) return;

        Player p = (Player) e.getWhoClicked();
        ItemStack clicked = e.getCurrentItem();
        if (clicked == null || clicked.getType() == Material.AIR) return;

        // Determine Choice
        int choice = 0;
        if (clicked.getType() == Material.STONE) choice = 1;
        else if (clicked.getType() == Material.PAPER) choice = 2;
        else if (clicked.getType() == Material.SHEARS) choice = 3;

        if (choice != 0) {
            // Handle Creator
            if (p.equals(creator)) {
                if (creatorChoice != 0) {
                    p.sendMessage(ChatColor.RED + "You already selected!");
                    return;
                }
                creatorChoice = choice;
                p.sendMessage(ChatColor.GREEN + "You selected: " + getMoveName(choice));
                p.playSound(p.getLocation(), Sound.CLICK, 1f, 1f);

                // Update Left Status Only (Do NOT touch buttons)
                updateStatusSlot(9, creator, true);
            }
            // Handle Challenger
            else if (p.equals(challenger)) {
                if (challengerChoice != 0) {
                    p.sendMessage(ChatColor.RED + "You already selected!");
                    return;
                }
                challengerChoice = choice;
                p.sendMessage(ChatColor.GREEN + "You selected: " + getMoveName(choice));
                p.playSound(p.getLocation(), Sound.CLICK, 1f, 1f);

                // Update Right Status Only (Do NOT touch buttons)
                updateStatusSlot(17, challenger, true);
            }

            // Check if both ready
            if (creatorChoice != 0 && challengerChoice != 0) {
                startRevealAnimation();
            }
        }
    }

    private void updateStatusSlot(int slot, Player p, boolean ready) {
        ItemStack item;
        if (ready) {
            item = new ItemStack(Material.STAINED_GLASS_PANE, 1, (short) 5); // Green
            ItemMeta meta = item.getItemMeta();
            meta.setDisplayName(ChatColor.GREEN + "✔ " + p.getName() + " IS READY");
            item.setItemMeta(meta);
        } else {
            item = new ItemStack(Material.SKULL_ITEM, 1, (short) 3); // Player Head
            SkullMeta meta = (SkullMeta) item.getItemMeta();
            meta.setOwner(p.getName());
            meta.setDisplayName(ChatColor.YELLOW + "Waiting for " + p.getName() + "...");
            item.setItemMeta(meta);
        }
        inv.setItem(slot, item);
    }

    // --- REVEAL ANIMATION ---

    private void startRevealAnimation() {
        revealing = true;
        finished = true;
        HandlerList.unregisterAll(this);

        // Clear Board
        for (int i = 0; i < 27; i++) {
            inv.setItem(i, createItem(Material.STAINED_GLASS_PANE, " ", (String[])null));
        }

        new BukkitRunnable() {
            int count = 3;

            @Override
            public void run() {
                if (count > 0) {
                    ItemStack counter = createItem(Material.WOOL, "&e&l" + count + "...", (String[])null);
                    counter.setDurability((short) (count == 3 ? 14 : count == 2 ? 1 : 4));
                    inv.setItem(13, counter);
                    playSound(Sound.NOTE_STICKS, 1f);
                    count--;
                } else {
                    this.cancel();

                    // Show Moves
                    inv.setItem(11, getMoveItem(creatorChoice, creator.getName()));
                    inv.setItem(15, getMoveItem(challengerChoice, challenger.getName()));
                    inv.setItem(13, createItem(Material.NETHER_STAR, "&6&lVS", (String[])null));

                    playSound(Sound.EXPLODE, 2f);

                    new BukkitRunnable() {
                        @Override
                        public void run() {
                            calculateWinner();
                        }
                    }.runTaskLater(plugin, 40L);
                }
            }
        }.runTaskTimer(plugin, 0L, 20L);
    }

    private void calculateWinner() {
        if (creatorChoice == challengerChoice) {
            refund();
            creator.sendMessage(ChatColor.YELLOW + "Draw! Both picked " + getMoveName(creatorChoice));
            challenger.sendMessage(ChatColor.YELLOW + "Draw! Both picked " + getMoveName(challengerChoice));
            return;
        }

        Player winner;
        Player loser;

        // 1=Rock, 2=Paper, 3=Scissors
        if ((creatorChoice == 1 && challengerChoice == 3) ||
                (creatorChoice == 2 && challengerChoice == 1) ||
                (creatorChoice == 3 && challengerChoice == 2)) {
            winner = creator;
            loser = challenger;
        } else {
            winner = challenger;
            loser = creator;
        }

        payout(winner, loser);
    }

    private void payout(Player winner, Player loser) {
        double totalPot = game.getAmount() * 2;
        double tax = totalPot * 0.05; // 5% Tax
        double payout = totalPot - tax;

        // Deposit Payout (Tax removed)
        plugin.getEconomyManager().deposit(winner, payout);

        // Winner Message
        winner.sendMessage(ChatColor.GREEN + "VICTORY! You won $" + String.format("%,.0f", payout));
        winner.sendMessage(ChatColor.GRAY + "(5% Tax deducted: -$" + String.format("%,.0f", tax) + ")");
        winner.playSound(winner.getLocation(), Sound.LEVEL_UP, 1f, 1f);

        // Loser Message
        loser.sendMessage(ChatColor.RED + "DEFEAT! " + winner.getName() + " picked " + getMoveName(
                winner.equals(creator) ? creatorChoice : challengerChoice));

        // Broadcast (Use Payout amount for hype)
        if (payout >= 20000) {
            Bukkit.broadcastMessage(ChatColor.translateAlternateColorCodes('&',
                    "&8[&b&lRPS&8] &b" + winner.getName() + " &7beat &f" + loser.getName() + " &7for &b$" + String.format("%,.0f", payout) + "&7!"));
        }

        closeMenus();
    }

    private void refund() {
        plugin.getEconomyManager().deposit(creator, game.getAmount());
        plugin.getEconomyManager().deposit(challenger, game.getAmount());
        closeMenus();
    }

    private void closeMenus() {
        creator.closeInventory();
        challenger.closeInventory();
    }

    private void playSound(Sound s, float pitch) {
        if(creator!=null) creator.playSound(creator.getLocation(), s, 1f, pitch);
        if(challenger!=null) challenger.playSound(challenger.getLocation(), s, 1f, pitch);
    }

    private String getMoveName(int i) {
        if (i == 1) return "Rock";
        if (i == 2) return "Paper";
        if (i == 3) return "Scissors";
        return "Unknown";
    }

    private ItemStack getMoveItem(int i, String ownerName) {
        Material mat = Material.STONE;
        String name = "&7Rock";
        if (i == 2) { mat = Material.PAPER; name = "&fPaper"; }
        if (i == 3) { mat = Material.SHEARS; name = "&cScissors"; }

        return createItem(mat, name + " &7(" + ownerName + ")", (String[])null);
    }

    private ItemStack createItem(Material mat, String name, String... lore) {
        ItemStack i = new ItemStack(mat);
        ItemMeta m = i.getItemMeta();
        m.setDisplayName(ChatColor.translateAlternateColorCodes('&', name));
        i.setItemMeta(m);
        return i;
    }

    private void fillGlass() {
        ItemStack bg = createItem(Material.STAINED_GLASS_PANE, " ", (String[]) null);
        for(int i=0; i<27; i++) {
            if(inv.getItem(i) == null) inv.setItem(i, bg);
        }
    }
}
