package me.smp.staff;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

// Read-only view of the server log. Nothing typed here is ever run.
final class Logs implements CommandExecutor {

    private static final int PAGE_SIZE = 15;
    private static final Pattern IPV4 = Pattern.compile("\\b(?:\\d{1,3}\\.){3}\\d{1,3}(?::\\d+)?\\b");
    private static final Pattern IPV6 = Pattern.compile(
            "(?i)\\[[0-9a-f]*:[0-9a-f:.%]+\\](?::\\d+)?|(?:[0-9a-f]{0,4}:){3,7}[0-9a-f]{0,4}");
    // Hides passwords typed into login plugins
    private static final Pattern PASSWORD = Pattern.compile(
            "(?i)(issued server command: /(?:\\w+:)?(?:login|l|register|reg|changepassword|changepw)) .*");

    private final StaffPlugin plugin;

    Logs(StaffPlugin plugin) {
        this.plugin = plugin;
        plugin.getCommand("logs").setExecutor(this);
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!sender.hasPermission("staff.helper")) {
            sender.sendMessage(Component.text("You can't do that.", NamedTextColor.RED));
            return true;
        }

        boolean hasPage = args.length > 0 && args[0].matches("\\d{1,4}");
        int page = hasPage ? Math.max(1, Integer.parseInt(args[0])) : 1;
        String search = String.join(" ", List.of(args).subList(hasPage ? 1 : 0, args.length)).toLowerCase();

        // Read off the main thread so a big log doesn't lag the server
        Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> {
            List<String> lines;
            try {
                lines = read(search);
            } catch (IOException e) {
                Bukkit.getScheduler().runTask(plugin, () ->
                        sender.sendMessage(Component.text("Couldn't read the log.", NamedTextColor.RED)));
                return;
            }
            Bukkit.getScheduler().runTask(plugin, () -> show(sender, lines, page));
        });
        return true;
    }

    private List<String> read(String search) throws IOException {
        List<String> lines = new ArrayList<>();
        try (BufferedReader reader = new BufferedReader(new InputStreamReader(
                Files.newInputStream(Path.of("logs", "latest.log")), StandardCharsets.UTF_8))) {
            String line;
            while ((line = reader.readLine()) != null) {
                line = IPV4.matcher(line).replaceAll("[hidden]");
                line = IPV6.matcher(line).replaceAll("[hidden]");
                line = PASSWORD.matcher(line).replaceAll("$1 [hidden]");
                if (line.toLowerCase().contains(search)) lines.add(line);
            }
        }
        return lines;
    }

    // Page 1 is the newest
    private void show(CommandSender sender, List<String> lines, int page) {
        if (lines.isEmpty()) {
            sender.sendMessage(Component.text("Nothing found.", NamedTextColor.YELLOW));
            return;
        }
        int pages = (lines.size() + PAGE_SIZE - 1) / PAGE_SIZE;
        int current = Math.min(page, pages);
        int end = lines.size() - (current - 1) * PAGE_SIZE;
        int start = Math.max(0, end - PAGE_SIZE);

        sender.sendMessage(Component.text("Logs page " + current + "/" + pages, NamedTextColor.GOLD));
        for (String line : lines.subList(start, end)) {
            sender.sendMessage(Component.text(line, NamedTextColor.GRAY));
        }
    }
}
