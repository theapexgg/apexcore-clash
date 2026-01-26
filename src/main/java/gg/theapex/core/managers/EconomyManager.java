package gg.theapex.core.managers;

import gg.theapex.core.ApexCore;
import net.milkbowl.vault.economy.Economy;
import org.bukkit.entity.Player;
import org.bukkit.plugin.RegisteredServiceProvider;
import org.bukkit.OfflinePlayer; // Make sure to import this

import java.util.UUID;

public class EconomyManager {

    private final ApexCore plugin;
    private Economy economy = null;

    public EconomyManager(ApexCore plugin) {
        this.plugin = plugin;
        setupEconomy();
    }

    private boolean setupEconomy() {
        if (plugin.getServer().getPluginManager().getPlugin("Vault") == null) {
            return false;
        }
        RegisteredServiceProvider<Economy> rsp = plugin.getServer().getServicesManager().getRegistration(Economy.class);
        if (rsp == null) {
            return false;
        }
        economy = rsp.getProvider();
        return economy != null;
    }

    // --- These are the methods ClanCommand is looking for ---

    public void deposit(Player player, double amount) {
        if (economy != null) {
            economy.depositPlayer(player, amount);
        }
    }

    public void deposit(OfflinePlayer player, double amount) {
        if (economy != null) {
            economy.depositPlayer(player, amount);
        }
    }
    public void withdraw(Player player, double amount) {
        if (economy != null) {
            economy.withdrawPlayer(player, amount);
        }
    }

    // --- End of required methods ---

    public double getBalance(Player player) {
        return economy != null ? economy.getBalance(player) : 0.0;
    }

    public boolean has(Player player, double amount) {
        return economy != null && economy.has(player, amount);
    }

    public Economy getEconomy() {
        return economy;
    }


}
