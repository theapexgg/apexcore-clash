package gg.theapex.core.commands;

import gg.theapex.core.ApexCore;
import org.bukkit.ChatColor;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

import net.md_5.bungee.api.chat.ClickEvent;
import net.md_5.bungee.api.chat.ComponentBuilder;
import net.md_5.bungee.api.chat.HoverEvent;
import net.md_5.bungee.api.chat.TextComponent;

public class VoteCommand implements CommandExecutor {

    private final ApexCore plugin;

    public VoteCommand(ApexCore plugin) {
        this.plugin = plugin;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!(sender instanceof Player)) {
            sender.sendMessage(ChatColor.RED + "Players only.");
            return true;
        }

        Player p = (Player) sender;

        // --- VOTE MENU (Chat-Based Premium Style) ---
        p.sendMessage("");
        p.sendMessage(center("&e· " + ChatColor.UNDERLINE + "topminecraftservers.org/server/42570"));
        p.sendMessage(center("&e· " + ChatColor.UNDERLINE + "minecraftservers.org/server/682214"));
        p.sendMessage(center("&e· " + ChatColor.UNDERLINE + "minecraft.buzz/server/18480"));
        p.sendMessage(center("&e· " + ChatColor.UNDERLINE + "minecraft-mp.com/server-s352777"));
        p.sendMessage(center("&e· " + ChatColor.UNDERLINE + "https://mclist.io/server/67781-play-theapex-gg-the-apex-season-i-1-8-575-pr"));
        p.sendMessage("");

        return true;
    }

    private void sendLink(Player p, String text, String url) {
        TextComponent message = new TextComponent(ChatColor.translateAlternateColorCodes('&', "   " + text));
        message.setClickEvent(new ClickEvent(ClickEvent.Action.OPEN_URL, url));
        message.setHoverEvent(new HoverEvent(HoverEvent.Action.SHOW_TEXT,
                new ComponentBuilder(ChatColor.GREEN + "Click to vote!").create()));
        p.spigot().sendMessage(message);
    }

    private String center(String message) {
        message = ChatColor.translateAlternateColorCodes('&', message);
        int maxWidth = 64;
        int stringLength = ChatColor.stripColor(message).length();
        int spaces = (maxWidth - stringLength) / 2;
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < spaces; i++) sb.append(" ");
        return sb.toString() + message;
    }
}
