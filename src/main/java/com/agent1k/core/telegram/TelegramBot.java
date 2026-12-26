package com.agent1k.core.telegram;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.concurrent.LinkedBlockingDeque;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.function.BiConsumer;
import java.util.logging.Logger;

public final class TelegramBot {
    private final String token;
    private final Logger logger;
    private final BiConsumer<Long, String> messages;
    private final HttpClient client = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build();
    private final ScheduledExecutorService polling = executor("FuryRaids-Telegram-Poll");
    private final ScheduledExecutorService sending = executor("FuryRaids-Telegram-Send");
    private final LinkedBlockingDeque<Outgoing> outgoing = new LinkedBlockingDeque<>(256);
    private volatile boolean running;
    private volatile boolean ready;
    private volatile String username = "";
    private long offset;
    private long nextSend;
    private long nextWarning;

    public TelegramBot(String token, Logger logger, BiConsumer<Long, String> messages) {
        this.token = token;
        this.logger = logger;
        this.messages = messages;
    }

    private static ScheduledExecutorService executor(String name) {
        return Executors.newSingleThreadScheduledExecutor(task -> {
            Thread thread = new Thread(task, name);
            thread.setDaemon(true);
            return thread;
        });
    }

    public void start() {
        running = true;
        polling.execute(this::poll);
        sending.scheduleWithFixedDelay(this::sendNext, 0, 200, TimeUnit.MILLISECONDS);
    }

    public boolean isReady() {
        return running && ready;
    }

    public String getUsername() {
        return username;
    }

    private void poll() {
        if (!running) return;
        long delay = 0;
        try {
            if (!ready) {
                JsonObject info = request("getWebhookInfo", new JsonObject(), 15).getAsJsonObject("result");
                if (!info.get("url").getAsString().isEmpty()) {
                    halt("Telegram: у бота настроен webhook. Используйте отдельного бота для FuryRaids или отключите webhook.");
                    return;
                }
                JsonObject me = request("getMe", new JsonObject(), 15).getAsJsonObject("result");
                if (!running) return;
                username = me.get("username").getAsString();
                ready = true;
                logger.info("Telegram: бот @" + username + " подключён.");
            }
            JsonObject body = new JsonObject();
            body.addProperty("offset", offset);
            body.addProperty("timeout", 25);
            body.addProperty("limit", 100);
            JsonArray allowed = new JsonArray();
            allowed.add("message");
            body.add("allowed_updates", allowed);
            for (JsonElement element : request("getUpdates", body, 35).getAsJsonArray("result")) {
                JsonObject update = element.getAsJsonObject();
                offset = update.get("update_id").getAsLong() + 1;
                if (!update.has("message")) continue;
                JsonObject message = update.getAsJsonObject("message");
                if (!message.has("text") || !message.has("from")) continue;
                JsonObject chat = message.getAsJsonObject("chat");
                JsonObject from = message.getAsJsonObject("from");
                long chatId = chat.get("id").getAsLong();
                if (!"private".equals(chat.get("type").getAsString()) || chatId <= 0
                        || from.get("is_bot").getAsBoolean() || from.get("id").getAsLong() != chatId) continue;
                messages.accept(chatId, message.get("text").getAsString());
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return;
        } catch (ApiException e) {
            if (fatal(e.code)) return;
            delay = Math.max(5, e.retryAfter);
            warn("Telegram: ошибка получения сообщений (код " + e.code + "). Повторное подключение позже.");
        } catch (IOException | RuntimeException e) {
            delay = 10;
            warn("Telegram: соединение временно недоступно. Повторное подключение через 10 секунд.");
        }
        if (running) {
            try {
                polling.schedule(this::poll, delay, TimeUnit.SECONDS);
            } catch (RejectedExecutionException ignored) { }
        }
    }

    public void send(long chatId, String text) {
        if (!isReady() || text.isBlank()) return;
        int length = text.codePointCount(0, text.length());
        if (length > 4000) text = text.substring(0, text.offsetByCodePoints(0, 4000));
        if (!outgoing.offerLast(new Outgoing(chatId, text, 0))) {
            warn("Telegram: очередь уведомлений заполнена.");
        }
    }

    public void discard(long chatId) {
        outgoing.removeIf(message -> message.chatId == chatId);
    }

    private void sendNext() {
        if (!isReady() || System.currentTimeMillis() < nextSend) return;
        Outgoing message = outgoing.pollFirst();
        if (message == null) return;
        nextSend = System.currentTimeMillis() + 1100L;
        try {
            JsonObject body = new JsonObject();
            body.addProperty("chat_id", message.chatId);
            body.addProperty("text", message.text);
            JsonObject preview = new JsonObject();
            preview.addProperty("is_disabled", true);
            body.add("link_preview_options", preview);
            request("sendMessage", body, 15);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } catch (ApiException e) {
            if (e.code == 401 || e.code == 404) {
                fatal(e.code);
            } else if (e.code == 429 || e.code >= 500) {
                retry(message, Math.max(5, e.retryAfter));
            } else {
                warn("Telegram: сообщение не доставлено (код " + e.code + "). Проверьте, что игрок не заблокировал бота.");
            }
        } catch (IOException | RuntimeException e) {
            retry(message, 5);
        }
    }

    private void retry(Outgoing message, int seconds) {
        nextSend = System.currentTimeMillis() + Math.clamp(seconds, 1, 3600) * 1000L;
        if (message.attempt < 3) outgoing.offerFirst(new Outgoing(message.chatId, message.text, message.attempt + 1));
        else warn("Telegram: сообщение не доставлено после повторных попыток.");
    }

    private JsonObject request(String method, JsonObject body, int timeout) throws IOException, InterruptedException, ApiException {
        HttpRequest request = HttpRequest.newBuilder(URI.create("https://api.telegram.org/bot" + token + "/" + method))
                .timeout(Duration.ofSeconds(timeout))
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(body.toString(), StandardCharsets.UTF_8)).build();
        HttpResponse<String> response = client.send(request, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        JsonObject result;
        try {
            result = JsonParser.parseString(response.body()).getAsJsonObject();
        } catch (RuntimeException e) {
            throw new IOException("Некорректный ответ Telegram");
        }
        if (!result.has("ok") || !result.get("ok").getAsBoolean()) {
            int code = result.has("error_code") ? result.get("error_code").getAsInt() : response.statusCode();
            JsonObject parameters = result.has("parameters") ? result.getAsJsonObject("parameters") : new JsonObject();
            int retry = parameters.has("retry_after") ? parameters.get("retry_after").getAsInt() : 5;
            throw new ApiException(code, retry);
        }
        return result;
    }

    private boolean fatal(int code) {
        if (code == 401 || code == 404) {
            halt("Telegram: неверный токен бота. Исправьте region/telegram.yml и перезагрузите настройки.");
            return true;
        }
        if (code == 409) {
            halt("Telegram: бот уже обрабатывается другим приложением или сервером. Для FuryRaids нужен отдельный обработчик.");
            return true;
        }
        return false;
    }

    private void halt(String message) {
        stop();
        logger.warning(message);
    }

    private synchronized void warn(String message) {
        long now = System.currentTimeMillis();
        if (!running || now < nextWarning) return;
        nextWarning = now + 60000L;
        logger.warning(message);
    }

    public void stop() {
        running = false;
        ready = false;
        polling.shutdownNow();
        sending.shutdownNow();
        outgoing.clear();
        client.shutdownNow();
    }

    private record Outgoing(long chatId, String text, int attempt) { }

    private static final class ApiException extends Exception {
        private final int code;
        private final int retryAfter;

        private ApiException(int code, int retryAfter) {
            this.code = code;
            this.retryAfter = retryAfter;
        }
    }
}
