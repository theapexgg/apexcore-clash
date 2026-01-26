package gg.theapex.core.utils;

import gg.theapex.core.ApexCore;
import org.bukkit.inventory.ItemStack;

import java.io.BufferedWriter;
import java.io.File;
import java.io.FileWriter;
import java.io.IOException;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.List;

public class LogUtil {

    private static final SimpleDateFormat DATE_FORMAT = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss");

    public static void logTrade(String p1Name, List<ItemStack> p1Items, String p2Name, List<ItemStack> p2Items) {
        String log = String.format("[%s] TRADE: %s gave [%s] <-> %s gave [%s]",
                DATE_FORMAT.format(new Date()),
                p1Name, formatItemList(p1Items),
                p2Name, formatItemList(p2Items)
        );
        writeToFile("trades.log", log);
    }

    public static void logVault(String playerName, int vaultId, String action) {
        String log = String.format("[%s] VAULT: %s - Vault #%d - %s",
                DATE_FORMAT.format(new Date()),
                playerName, vaultId, action
        );
        writeToFile("vaults.log", log);
    }

    public static void logAdminAction(String admin, String action, String target) {
        String log = String.format("[%s] ADMIN: %s used %s on %s",
                DATE_FORMAT.format(new Date()),
                admin, action, target
        );
        writeToFile("admin.log", log);
    }

    private static String formatItemList(List<ItemStack> items) {
        if (items.isEmpty()) return "Nothing";
        StringBuilder sb = new StringBuilder();
        for (ItemStack item : items) {
            if (item == null) continue;
            sb.append(item.getAmount()).append("x ").append(item.getType().toString()).append(", ");
        }
        return sb.length() > 2 ? sb.substring(0, sb.length() - 2) : sb.toString();
    }

    private static void writeToFile(String filename, String message) {
        ApexCore.getInstance().getServer().getScheduler().runTaskAsynchronously(ApexCore.getInstance(), () -> {
            File folder = new File(ApexCore.getInstance().getDataFolder(), "logs");
            if (!folder.exists()) folder.mkdirs();

            File file = new File(folder, filename);
            try (FileWriter fw = new FileWriter(file, true);
                 BufferedWriter bw = new BufferedWriter(fw)) {
                bw.write(message);
                bw.newLine();
            } catch (IOException e) {
                e.printStackTrace();
            }
        });
    }
}