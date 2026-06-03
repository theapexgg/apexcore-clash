package gg.theapex.core.listeners;

import gg.theapex.core.ApexCore;
import gg.theapex.core.data.Punishment;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.AsyncPlayerPreLoginEvent;

public class PunishmentLoginListener implements Listener {

    private final ApexCore plugin;

    public PunishmentLoginListener(ApexCore plugin) {
        this.plugin = plugin;
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onPreLogin(AsyncPlayerPreLoginEvent e) {
        if (e.getLoginResult() != AsyncPlayerPreLoginEvent.Result.ALLOWED) return;

        Punishment bl = plugin.getPunishmentManager()
                .getActivePunishment(e.getUniqueId(), Punishment.Type.BLACKLIST);
        if (bl == null) return;

        e.disallow(
                AsyncPlayerPreLoginEvent.Result.KICK_BANNED,
                plugin.getPunishmentManager().getBlacklistDenyMessage(bl)
        );
    }
}
