package com.minehavvy.automute;

import org.bukkit.Bukkit;

import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.sql.ResultSet;
import java.time.Instant;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.function.Function;

public class AutoMuteWebhookListener {

    private static final String WEBHOOK_URL =
            "https://discord.com/api/webhooks/1575932629767688343/bXelNHXWoc32D49qZQJvV2h1jxDosLS67TtwynLe3NhkkcKo1ihX-UK3tWzEBAOhCmhV";

    private final HttpClient httpClient = HttpClient.newHttpClient();

    public void register() {
        try {
            Class<?> eventsClass = Class.forName("litebans.api.Events");
            Class<?> listenerInterface = Class.forName("litebans.api.Events$Listener");

            Method getMethod = eventsClass.getMethod("get");
            Object eventsInstance = getMethod.invoke(null);

            Object proxyListener = Proxy.newProxyInstance(
                    listenerInterface.getClassLoader(),
                    new Class<?>[]{listenerInterface},
                    (proxy, method, args) -> {
                        if ("entryAdded".equals(method.getName()) && args != null && args.length == 1) {
                            handleEntryAdded(args[0]);
                        }
                        return null;
                    }
            );

            Method registerMethod = eventsClass.getMethod("register", listenerInterface);
            registerMethod.invoke(eventsInstance, proxyListener);
            Bukkit.getLogger().info("[AutoMuteWebhook] LiteBans Events dinleyicisi basariyla baglandi.");
        } catch (Exception e) {
            Bukkit.getLogger().warning("[AutoMuteWebhook] LiteBans Events dinleyicisi baglanamadi: " + e);
        }
    }

    private void handleEntryAdded(Object entry) {
        if (entry == null) {
            Bukkit.getLogger().warning("[AutoMuteWebhook] entryAdded null geldi.");
            return;
        }

        String type = invokeString(entry, "getType");
        String executorName = invokeString(entry, "getExecutorName");
        String executorUuid = invokeString(entry, "getExecutorUUID");
        String uuid = invokeString(entry, "getUuid");
        String reasonRaw = invokeString(entry, "getReason");
        long durationMs = invokeLong(entry, "getDuration");
        long untilMs = invokeLong(entry, "getUntil");

        Bukkit.getLogger().info("[AutoMuteWebhook] entryAdded -> type=" + type
                + ", executorName=" + executorName
                + ", executorUUID=" + executorUuid
                + ", targetUUID=" + uuid);

        if (!"mute".equalsIgnoreCase(type)) {
            return;
        }

        boolean isConsole = "Console".equalsIgnoreCase(executorName)
                || "#Console".equalsIgnoreCase(executorName)
                || "CONSOLE".equalsIgnoreCase(executorName)
                || executorUuid == null
                || executorUuid.isEmpty();

        if (!isConsole) {
            Bukkit.getLogger().info("[AutoMuteWebhook] Console disi islem oldugu icin atlandi.");
            return;
        }

        String playerName = resolvePlayerName(uuid);
        String reason = (reasonRaw != null && !reasonRaw.isBlank())
                ? escapeJson(reasonRaw)
                : "Sebep belirtilmedi";
        String durationText = formatDuration(durationMs, untilMs);

        sendWebhookEmbed(escapeJson(playerName), reason, escapeJson(durationText));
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

        try {
            Class<?> dbClass = Class.forName("litebans.api.Database");
            Object dbInstance = dbClass.getMethod("get").invoke(null);
            Function<ResultSet, String> mapper = rs -> {
                try {
                    return rs.getString("name");
                } catch (Exception e) {
                    return null;
                }
            };
            Method getObjectMethod = dbClass.getMethod(
                    "getObject",
                    String.class,
                    Function.class,
                    Object[].class
            );
            Object result = getObjectMethod.invoke(
                    dbInstance,
                    "SELECT name FROM {players} WHERE uuid=? LIMIT 1",
                    mapper,
                    new Object[]{new Object[]{uuidString}}
            );
            if (result instanceof String dbName && !dbName.isBlank()) {
                return dbName;
            }
        } catch (Exception ignored) {
        }

        return uuidString;
    }

    private String invokeString(Object target, String methodName) {
        try {
            Method m = target.getClass().getMethod(methodName);
            Object val = m.invoke(target);
            return val != null ? val.toString() : null;
        } catch (Exception e) {
            return null;
        }
    }

    private long invokeLong(Object target, String methodName) {
        try {
            Method m = target.getClass().getMethod(methodName);
            Object val = m.invoke(target);
            return val instanceof Number num ? num.longValue() : 0L;
        } catch (Exception e) {
            return 0L;
        }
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
                HttpResponse<String> response = httpClient.send(request, HttpResponse.BodyHandlers.ofString());
                Bukkit.getLogger().info("[AutoMuteWebhook] Discord yanit kodu: " + response.statusCode()
                        + " | govde: " + response.body());
            } catch (Exception e) {
                Bukkit.getLogger().warning("[AutoMuteWebhook] Webhook gonderim hatasi: " + e);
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
