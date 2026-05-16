package gg.theapex.core.managers;

import gg.theapex.core.ApexCore;
import gg.theapex.core.events.GameEvent;
import gg.theapex.core.utils.ChatUtil;
import org.bukkit.Bukkit;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.scheduler.BukkitRunnable;

import java.lang.reflect.Method;

public class QueueManager {

    private final ApexCore plugin;
    private BukkitRunnable task;
    private int countdown = 30;
    private boolean isCounting = false;

    private final int MIN_PLAYERS = 2;
    private final int MAX_PLAYERS = 100;

    public QueueManager(ApexCore plugin) {
        this.plugin = plugin;
    }

    public void forceStart() {
        if (plugin.getEventManager().getCurrentEvent() == null) return;
        this.countdown = 5;
        if (!isCounting) startCountdown();
        else plugin.getEventManager().broadcast("&6&lMINIGAME &8| &eMatch force-started! Starting in &f5s&7...");
    }

    public void onPlayerJoin(Player p) {
        if (plugin.getEventManager().isEventRunning()) return;
        int current = plugin.getEventManager().getPlayers().size();
        plugin.getEventManager().broadcast("&6&l+ &e" + p.getName() + " &7joined &8(&6" + current + "&7/&6" + MAX_PLAYERS + "&8)");
        checkStart();
    }

    public void onPlayerLeave(Player p) {
        if (plugin.getEventManager().isEventRunning()) return;
        int current = plugin.getEventManager().getPlayers().size();
        plugin.getEventManager().broadcast("&c&l- &e" + p.getName() + " &7left &8(&c" + current + "&7/&6" + MAX_PLAYERS + "&8)");
        if (current < MIN_PLAYERS && isCounting) {
            cancelCountdown("&6&lMINIGAME &8| &cCountdown aborted. Not enough players in the lobby.");
        }
    }

    private void checkStart() {
        if (isCounting || plugin.getEventManager().isEventRunning()) return;
        if (plugin.getEventManager().getPlayers().size() >= MIN_PLAYERS) {
            startCountdown();
        }
    }

    private void startCountdown() {
        this.isCounting = true;
        this.countdown = 30;

        task = new BukkitRunnable() {
            @Override
            public void run() {
                int playerCount = plugin.getEventManager().getPlayers().size();
                if (playerCount < MIN_PLAYERS) {
                    cancelCountdown("&6&lMINIGAME &8| &cCountdown aborted. Someone left the lobby.");
                    return;
                }

                if (countdown <= 0) {

                    plugin.getEventManager().startEvent();
                    resetQueue();
                    return;
                }


                // Cinematic Effects
                float progress = (float) countdown / 30.0f;

                if (countdown == 30 || countdown == 15 || countdown <= 5) {
                    float pitch = 0.5f + (1.5f * (1.0f - progress)); // Pitch goes up as time goes down
                    plugin.getEventManager().broadcast("&6&lMINIGAME &8| &7Match starts in &e" + countdown + "s&7...");
                    playSound(Sound.NOTE_STICKS, pitch);
                }

                if (countdown <= 5) {
                    playSound(Sound.NOTE_PLING, 1.2f);
                }

                countdown--;
            }
        };
        task.runTaskTimer(plugin, 0L, 20L);
    }


    private void playSound(Sound sound, float pitch) {
        for (java.util.UUID uuid : plugin.getEventManager().getPlayers()) {
            Player p = Bukkit.getPlayer(uuid);
            if (p != null) p.playSound(p.getLocation(), sound, 1f, pitch);
        }
    }

    private void cancelCountdown(String reason) {
        if (task != null) task.cancel();
        task = null;
        isCounting = false;

        plugin.getEventManager().broadcast(reason);
    }

    public void resetQueue() {
        if (task != null) task.cancel();
        task = null;
        isCounting = false;
        countdown = 30;         // ← ADDED: always clear on reset
    }

}