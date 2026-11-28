package client.sin30.account;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.minecraft.client.Minecraft;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.time.Duration;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

/** Shares the injector's opaque session with the in-game client. */
public final class AccountService {
    private static final URI ME_ENDPOINT = URI.create("https://sin30client.top/api/auth/me");
    private static final HttpClient HTTP = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(8))
            .followRedirects(HttpClient.Redirect.NORMAL)
            .build();
    private static final ScheduledExecutorService EXECUTOR = Executors.newSingleThreadScheduledExecutor(r -> {
        Thread thread = new Thread(r, "sin30-account");
        thread.setDaemon(true);
        return thread;
    });
    private static volatile AccountSnapshot snapshot = AccountSnapshot.empty("injector session not found");
    private static volatile boolean started;
    private AccountService() { }

    public static void start() {
        if (started) return;
        started = true;
        EXECUTOR.execute(AccountService::refresh);
        EXECUTOR.scheduleAtFixedRate(AccountService::refresh, 60L, 60L, TimeUnit.SECONDS);
    }

    public static void stop() {
        started = false;
        EXECUTOR.shutdownNow();
    }

    public static AccountSnapshot snapshot() { return snapshot; }

    public static void refresh() {
        final String cookie;
        try {
            cookie = readSessionCookie();
        } catch (IOException error) {
            publish(AccountSnapshot.empty("cannot read injector session"));
            return;
        }
        if (cookie.isEmpty()) {
            publish(AccountSnapshot.empty("injector is not logged in"));
            return;
        }
        try {
            HttpRequest request = HttpRequest.newBuilder(ME_ENDPOINT)
                    .timeout(Duration.ofSeconds(12))
                    .header("Accept", "application/json")
                    .header("Cookie", cookie)
                    .GET().build();
            HttpResponse<String> response = HTTP.send(request, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
            if (response.statusCode() < 200 || response.statusCode() >= 300) {
                publish(AccountSnapshot.empty("account service HTTP " + response.statusCode()));
                return;
            }
            JsonObject root = JsonParser.parseString(response.body()).getAsJsonObject();
            if (root.has("ok") && !root.get("ok").getAsBoolean()) {
                publish(AccountSnapshot.empty(message(root, "account service rejected the session")));
                return;
            }
            if (!root.has("authenticated") || !root.get("authenticated").getAsBoolean()) {
                publish(AccountSnapshot.empty("injector session expired"));
                return;
            }
            JsonObject user = object(root, "user");
            JsonObject activation = object(root, "activation");
            publish(new AccountSnapshot(true,
                    string(user, "username", string(user, "name", "")),
                    string(user, "qq", ""), string(user, "status", ""),
                    string(user, "category", ""), string(user, "role", ""),
                    string(user, "hwid", ""),
                    string(activation, "until", string(activation, "expiresAt", "")), ""));
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
        } catch (Exception error) {
            publish(AccountSnapshot.empty("account request failed"));
        }
    }

    public static void refreshAsync(Consumer<AccountSnapshot> callback) {
        EXECUTOR.execute(() -> {
            refresh();
            AccountSnapshot result = snapshot;
            Minecraft minecraft = Minecraft.getInstance();
            if (minecraft != null) minecraft.execute(() -> callback.accept(result));
            else callback.accept(result);
        });
    }

    private static void publish(AccountSnapshot next) { snapshot = next; }

    private static String readSessionCookie() throws IOException {
        List<Path> candidates = new ArrayList<>();
        addCookiePath(candidates, System.getenv("APPDATA"));
        addCookiePath(candidates, System.getenv("LOCALAPPDATA"));
        String profile = System.getenv("USERPROFILE");
        addCookiePath(candidates, profile);
        addCookiePath(candidates, profile == null || profile.isBlank() ? null : profile + "\\AppData\\Roaming");
        String home = System.getProperty("user.home");
        addCookiePath(candidates, home);
        addCookiePath(candidates, home == null || home.isBlank() ? null : home + "\\AppData\\Roaming");
        for (Path path : candidates) {
            if (!Files.isRegularFile(path)) continue;
            String raw = Files.readString(path, StandardCharsets.UTF_8).trim();
            int marker = raw.indexOf("sin30_session=");
            if (marker < 0) continue;
            String cookie = raw.substring(marker).split("[;\\r\\n]", 2)[0].trim();
            if (cookie.length() <= 4096) return cookie;
        }
        return "";
    }

    private static void addCookiePath(List<Path> candidates, String root) {
        if (root == null || root.isBlank()) return;
        Path path = Paths.get(root).resolve("sin30").resolve("session.cookie");
        if (!candidates.contains(path)) candidates.add(path);
    }

    private static JsonObject object(JsonObject root, String key) {
        return root.has(key) && root.get(key).isJsonObject() ? root.getAsJsonObject(key) : new JsonObject();
    }

    private static String string(JsonObject object, String key, String fallback) {
        return object.has(key) && !object.get(key).isJsonNull() ? object.get(key).getAsString() : fallback;
    }

    private static String message(JsonObject root, String fallback) {
        return string(object(root, "error"), "message", fallback);
    }

    public static final class AccountSnapshot {
        public final boolean authenticated;
        public final String username, qq, status, category, role, hwid, activationUntil, error;

        private AccountSnapshot(boolean authenticated, String username, String qq, String status,
                                String category, String role, String hwid, String activationUntil, String error) {
            this.authenticated = authenticated; this.username = username; this.qq = qq; this.status = status;
            this.category = category; this.role = role; this.hwid = hwid; this.activationUntil = activationUntil; this.error = error;
        }

        private static AccountSnapshot empty(String error) {
            return new AccountSnapshot(false, "", "", "", "", "", "", "", error);
        }

        public String summary() {
            if (!authenticated) return "未登录：" + error;
            return "账号 " + value(username) + " | QQ " + value(qq) + " | 状态 " + value(status)
                    + " | 身份 " + value(category) + " | HWID " + value(hwid) + " | 到期 " + value(activationUntil);
        }

        private static String value(String text) { return text == null || text.isBlank() ? "未返回" : text; }
    }
}
