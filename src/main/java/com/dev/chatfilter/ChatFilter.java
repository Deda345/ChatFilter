package com.dev.chatfilter;

import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.SignChangeEvent;
import org.bukkit.event.player.AsyncPlayerChatEvent;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

public class ChatFilter extends JavaPlugin implements Listener {

    private final Map<UUID, Integer> warnings = new HashMap<>();
    private final Map<UUID, Long> muted = new HashMap<>();

    @Override
    public void onEnable() {
        saveDefaultConfig();
        getServer().getPluginManager().registerEvents(this, this);
        getLogger().info("ChatFilter enabled! Loaded " + getBlockedWords().size() + " blocked words.");
    }

    @EventHandler(priority = EventPriority.LOW)
    public void onChat(AsyncPlayerChatEvent event) {
        Player player = event.getPlayer();

        if (player.hasPermission("chatfilter.bypass")) return;

        // Check if muted
        if (muted.containsKey(player.getUniqueId())) {
            long muteEnd = muted.get(player.getUniqueId());
            if (muteEnd == 0 || System.currentTimeMillis() < muteEnd) {
                long remaining = muteEnd == 0 ? 0 : (muteEnd - System.currentTimeMillis()) / 1000;
                String msg = getConfig().getString("mute-message", "&cYou are muted.")
                        .replace("%time%", String.valueOf(remaining));
                player.sendMessage(colorize(msg));
                event.setCancelled(true);
                return;
            } else {
                muted.remove(player.getUniqueId());
            }
        }

        String message = event.getMessage().toLowerCase();
        String replacement = getConfig().getString("replacement", "***");

        for (String word : getBlockedWords()) {
            if (message.contains(word.toLowerCase())) {
                // Replace the word
                String filtered = event.getMessage();
                String regex = "(?i)" + java.util.regex.Pattern.quote(word);
                filtered = filtered.replaceAll(regex, replacement);
                event.setMessage(filtered);

                // Log to console
                if (getConfig().getBoolean("log-to-console", true)) {
                    getLogger().warning(player.getName() + " tried to say blocked word: " + word);
                }

                // Notify admins
                if (getConfig().getBoolean("notify-admins", true)) {
                    String notification = getConfig().getString("admin-notification", "")
                            .replace("%player%", player.getName())
                            .replace("%word%", word);
                    for (Player admin : Bukkit.getOnlinePlayers()) {
                        if (admin.hasPermission("chatfilter.admin")) {
                            admin.sendMessage(colorize(notification));
                        }
                    }
                }

                // Handle action
                handleAction(player);
                break;
            }
        }
    }

    @EventHandler
    public void onSign(SignChangeEvent event) {
        if (!getConfig().getBoolean("check-signs", true)) return;
        if (event.getPlayer().hasPermission("chatfilter.bypass")) return;

        String replacement = getConfig().getString("replacement", "***");

        for (int i = 0; i < 4; i++) {
            String line = event.getLine(i);
            if (line == null) continue;

            for (String word : getBlockedWords()) {
                if (line.toLowerCase().contains(word.toLowerCase())) {
                    String regex = "(?i)" + java.util.regex.Pattern.quote(word);
                    event.setLine(i, line.replaceAll(regex, replacement));
                }
            }
        }
    }

    private void handleAction(Player player) {
        String action = getConfig().getString("action", "warn");

        switch (action.toLowerCase()) {
            case "warn":
                String warnMsg = getConfig().getString("warning-message", "&cWatch your language!");
                player.sendMessage(colorize(warnMsg));

                int count = warnings.getOrDefault(player.getUniqueId(), 0) + 1;
                warnings.put(player.getUniqueId(), count);

                int maxWarnings = getConfig().getInt("warnings-before-mute", 3);
                if (count >= maxWarnings) {
                    mutePlayer(player);
                    warnings.remove(player.getUniqueId());
                }
                break;

            case "mute":
                mutePlayer(player);
                break;

            case "kick":
                player.kickPlayer(colorize("&cYou were kicked for inappropriate language."));
                break;

            default:
                break;
        }
    }

    private void mutePlayer(Player player) {
        int duration = getConfig().getInt("mute-duration", 60);
        long muteEnd = duration == 0 ? 0 : System.currentTimeMillis() + (duration * 1000L);
        muted.put(player.getUniqueId(), muteEnd);
        player.sendMessage(colorize("&cYou have been muted for &e" + duration + " &cseconds."));
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!sender.hasPermission("chatfilter.admin")) {
            sender.sendMessage(colorize("&cNo permission."));
            return true;
        }

        if (args.length == 0) {
            sender.sendMessage(colorize("&6ChatFilter Commands:"));
            sender.sendMessage(colorize("&e/cf reload &7- Reload config"));
            sender.sendMessage(colorize("&e/cf add <word> &7- Add a blocked word"));
            sender.sendMessage(colorize("&e/cf remove <word> &7- Remove a blocked word"));
            sender.sendMessage(colorize("&e/cf list &7- List blocked words"));
            return true;
        }

        switch (args[0].toLowerCase()) {
            case "reload":
                reloadConfig();
                sender.sendMessage(colorize("&aConfig reloaded! Loaded " + getBlockedWords().size() + " words."));
                break;

            case "add":
                if (args.length < 2) {
                    sender.sendMessage(colorize("&cUsage: /cf add <word>"));
                    return true;
                }
                List<String> addWords = getConfig().getStringList("blocked-words");
                addWords.add(args[1]);
                getConfig().set("blocked-words", addWords);
                saveConfig();
                sender.sendMessage(colorize("&aAdded '&e" + args[1] + "&a' to the filter."));
                break;

            case "remove":
                if (args.length < 2) {
                    sender.sendMessage(colorize("&cUsage: /cf remove <word>"));
                    return true;
                }
                List<String> removeWords = getConfig().getStringList("blocked-words");
                if (removeWords.remove(args[1].toLowerCase())) {
                    getConfig().set("blocked-words", removeWords);
                    saveConfig();
                    sender.sendMessage(colorize("&aRemoved '&e" + args[1] + "&a' from the filter."));
                } else {
                    sender.sendMessage(colorize("&cWord not found in filter."));
                }
                break;

            case "list":
                List<String> words = getBlockedWords();
                sender.sendMessage(colorize("&6Blocked words (" + words.size() + "):"));
                sender.sendMessage(colorize("&7" + String.join(", ", words)));
                break;

            default:
                sender.sendMessage(colorize("&cUnknown command. Use /cf for help."));
        }

        return true;
    }

    private List<String> getBlockedWords() {
        return getConfig().getStringList("blocked-words");
    }

    private String colorize(String text) {
        return ChatColor.translateAlternateColorCodes('&', text);
    }
}
