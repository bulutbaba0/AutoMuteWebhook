package com.minehavvy.automute;

import litebans.api.Database;
import litebans.api.Entry;
import litebans.api.Events;
import org.bukkit.Bukkit;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Instant;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

public class AutoMuteWebhookListener {

    private static final String WEBHOOK_URL =
            "https://discord.com/api/webhooks/1575932629767688343/bXelNHXWoc32D49qZQJvV2h1jxDosLS67TtwynLe3NhkkcKo1ihX-UK3tWzEBAOhCmhV";

    private final HttpClient httpClient = HttpClient.newHttpClient();

    public void register() {
        Events.get().register(new Events.Listener() {
            @Override
            public void entryAdded(Entry entry) {
                if (!"mute".equalsIgnoreCase(entry.getType())) {
                    return;
                }

                String executorName = entry.getExecutorName();
                String executorUuid = entry.getExecutorUUID();
                boolean isConsole = "Console".equalsIgnoreCase(executorName)
                        || "#Console".equalsIgnoreCase(executorName)
                        || "CONSOLE".equalsIgnoreCase(executorName)
                        || executorUuid == null
                        || executorUuid.isEmpty();

                if (!isConsole) {
                    return;
                }

                String playerName = resolvePlayerName(entry.getUuid());
                String reason = entry.getReason() != null && !entry.getReason().isBlank()
                        ? escapeJson(entry.getReason())
                        : "Sebep belirtilmedi";
                String durationText = formatDuration(entry.getDuration(), entry.getUntil());

                sendWebhookEmbed(escapeJson(playerName), reason, escapeJson(durationText));
            }
        });
    }

    private String resolvePlayerName(String uuidString) {
        if (uuidString == null || uuidString.isBlank()) {
            return "Bilinmeyen Oyuncu";
        }
        try {
            UUID uuid = UUID.fromString(uuidString);
            String offlineName = Bukkit.getOfflinePlayer(uuid).getName();
            if (offlineName != null && !offlineName.isBlank()) {
                return offlineName;
            }
        } catch (IllegalArgumentException ignored) {
        }

        String dbName = Database.get().getObject(
                "SELECT name FROM {players} WHERE uuid=? LIMIT 1",
                rs -> {
                    try {
                        return rs.getString("name");
                    } catch (Exception e) {
                        return null;
                    }
                },
                uuidString
        );
        return (dbName != null && !dbName.isBlank()) ? dbName : uuidString;
    }

    private String formatDuration(long durationMs, long untilMs) {
        if (untilMs <= 0 && durationMs <= 0) {
            return "Kalıcı";
        }
        long diffMs = durationMs > 0 ? durationMs : Math.max(0L, untilMs - System.currentTimeMillis());
        long totalSeconds = diffMs / 1000L;
        if (totalSeconds <= 0) {
            return "Süreli";
        }
        long days = totalSeconds / 86400;
        long hours = (totalSeconds % 86400) / 3600;
        long minutes = (totalSeconds % 3600) / 60;
        long seconds = totalSeconds % 60;

        StringBuilder sb = new StringBuilder();
        if (days > 0) sb.append(days).append("g ");
        if (hours > 0) sb.append(hours).append("s ");
        if (minutes > 0) sb.append(minutes).append("dk ");
        if (seconds > 0 && days == 0) sb.append(seconds).append("sn");
        return sb.toString().trim();
    }

    private void sendWebhookEmbed(String player, String reason, String duration) {
        String jsonPayload = """
                {
                  "embeds": [
                    {
                      "title": "🔇 Otomatik Mute Logu (Console)",
                      "color": 15158332,
                      "fields": [
                        { "name": "Oyuncu", "value": "`%s`", "inline": true },
                        { "name": "İşlem", "value": "`Console`", "inline": true },
                        { "name": "Süre", "value": "`%s`", "inline": true },
                        { "name": "Sebep", "value": "`%s`", "inline": false }
                      ],
                      "timestamp": "%s"
                    }
                  ]
                }
                """.formatted(player, duration, reason, Instant.now().toString());

        HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create(WEBHOOK_URL))
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(jsonPayload))
                .build();

        CompletableFuture.runAsync(() -> {
            try {
                httpClient.send(request, HttpResponse.BodyHandlers.discarding());
            } catch (Exception ignored) {
            }
        });
    }

    private String escapeJson(String input) {
        return input
                .replace("\\", "\\\\")
                .replace("\"", "\\\"")
                .replace("\n", " ")
                .replace("\r", " ");
    }
}
