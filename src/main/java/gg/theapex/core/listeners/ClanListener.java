package gg.theapex.core.listeners;

import gg.theapex.core.ApexCore;
import gg.theapex.core.classes.Clan;
import gg.theapex.core.managers.ClanManager;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.player.AsyncPlayerChatEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.inventory.ItemStack;

public class ClanListener implements Listener {

    private final ApexCore plugin;
    private final ClanManager clanManager;

    public ClanListener(ApexCore plugin) {
        this.plugin = plugin;
        this.clanManager = plugin.getClanManager();
    }
    // Merged Join Handler - Nametag + First Join Starter Kit


    @EventHandler
    public void onVaultClose(org.bukkit.event.inventory.InventoryCloseEvent e) {
        if (e.getView().getTitle().contains("'s Vault")) {
            Player p = (Player) e.getPlayer();
            Clan clan = plugin.getClanManager().getClanByPlayer(p);
            if (clan != null) {
                // This will now work because saveClan() calls saveVaultState()
                plugin.getClanManager().saveClan(clan);
            }
        }
    }



    // 3. Friendly Fire Protection
    // 3. Friendly Fire Protection
    @EventHandler
    public void onCombat(EntityDamageByEntityEvent e) {
        if (!(e.getEntity() instanceof Player)) {
            return;
        }

        Player victim = (Player) e.getEntity();
        Player attacker = null;

        // FIX: Check for Projectiles (Arrows/FishHooks) to resolve the shooter
        if (e.getDamager() instanceof Player) {
            attacker = (Player) e.getDamager();
        } else if (e.getDamager() instanceof org.bukkit.entity.Projectile) {
            org.bukkit.entity.Projectile proj = (org.bukkit.entity.Projectile) e.getDamager();
            if (proj.getShooter() instanceof Player) {
                attacker = (Player) proj.getShooter();
            }
        }

        if (attacker == null) return;

        // Prevent self-damage check blocking (let other plugins handle self-damage if needed, or ignore)
        if (victim.equals(attacker)) return;

        Clan vClan = clanManager.getClanByPlayer(victim);
        Clan aClan = clanManager.getClanByPlayer(attacker);

        if (vClan != null && aClan != null && vClan.getId().equals(aClan.getId())) {
            if (!vClan.isFriendlyFire()) {
                e.setCancelled(true);
                attacker.sendMessage(ChatColor.RED + "You cannot hurt clan members!");
            }
        }
    }


    // 5. Prevent GUI Theft
    @EventHandler
    public void onGuiClick(org.bukkit.event.inventory.InventoryClickEvent e) {
        if (e.getView().getTitle().equals(ClanManager.TOP_TITLE)) {
            e.setCancelled(true);
        }
    }

    // --- Helper Methods ---

    private boolean isNaked(Player p) {
        return (p.getInventory().getHelmet() == null || p.getInventory().getHelmet().getType() == Material.AIR) &&
                (p.getInventory().getChestplate() == null || p.getInventory().getChestplate().getType() == Material.AIR) &&
                (p.getInventory().getLeggings() == null || p.getInventory().getLeggings().getType() == Material.AIR) &&
                (p.getInventory().getBoots() == null || p.getInventory().getBoots().getType() == Material.AIR);
    }

    private int countDiamondPieces(Player p) {
        int count = 0;
        for (ItemStack item : p.getInventory().getArmorContents()) {
            if (item != null && item.getType().name().contains("DIAMOND")) {
                count++;
            }
        }
        return count;
    }
}
