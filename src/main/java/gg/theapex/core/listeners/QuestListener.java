package gg.theapex.core.listeners;

import gg.theapex.core.ApexCore;
import gg.theapex.core.classes.Clan;
import gg.theapex.core.data.PlayerData;
import gg.theapex.core.quests.QuestType;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.player.PlayerFishEvent;
import org.bukkit.inventory.ItemStack;

import java.util.List;

public class QuestListener implements Listener {

    private final ApexCore plugin;

    public QuestListener(ApexCore plugin) {
        this.plugin = plugin;
    }

    @EventHandler
    public void onFish(PlayerFishEvent event) {
        if (event.getState() == PlayerFishEvent.State.CAUGHT_FISH) {
            plugin.getQuestManager().onFishCaught(event.getPlayer());
        }
    }

    @EventHandler
    public void onDeath(PlayerDeathEvent event) {
        Player victim = event.getEntity();
        Player killer = victim.getKiller();

        if (killer == null || killer == victim) return;

        // 1. Basic Kill Quest
        plugin.getQuestManager().addProgress(killer, QuestType.KILL_PLAYERS, 1);

        // 2. End Killstreak Quest
        PlayerData victimData = plugin.getPlayerDataManager().getData(victim.getUniqueId());
        if (victimData != null && victimData.getCurrentStreak() >= 10) {
            plugin.getQuestManager().addProgress(killer, QuestType.END_KILLSTREAK, 1);
        }

        // 3. Clan Assassination Quest
        // Logic: Victim must be in Top 5 Clan AND Wearing Diamond Armor
        if (isFullDiamond(victim)) {
            Clan victimClan = plugin.getClanManager().getClanByPlayer(victim);
            if (victimClan != null) {
                // Check if clan is in top 5
                List<Clan> top = plugin.getClanManager().getTopClans(); // Assumes this returns sorted list
                // We only care if they are in the top 5 list
                boolean isTop5 = false;
                for (int i = 0; i < Math.min(top.size(), 5); i++) {
                    if (top.get(i).getId().equals(victimClan.getId())) {
                        isTop5 = true;
                        break;
                    }
                }

                if (isTop5) {
                    plugin.getQuestManager().addProgress(killer, QuestType.CLAN_ASSASSINATION, 1);
                }
            }
        }
    }

    private boolean isFullDiamond(Player p) {
        ItemStack[] armor = p.getInventory().getArmorContents();
        for (ItemStack i : armor) {
            if (i == null || !i.getType().name().contains("DIAMOND_")) return false;
        }
        return true;
    }
}
