package dev.xunknown.craftersban.utils;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.google.gson.JsonSyntaxException;
import dev.xunknown.craftersban.api.PunishmentRequest;
import dev.xunknown.craftersban.api.models.PunishmentType;
import dev.xunknown.craftersban.config.ConfigManager;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;

import java.security.PublicKey;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

/**
 * Parses external JSON forms into PunishmentRequests and verifies RSA signatures.
 */
public class ExternalFormParser {

    public static CompletableFuture<PunishmentRequest> parseForm(String jsonEnvelope, ConfigManager configManager) {
        return CompletableFuture.supplyAsync(() -> {
            if (!configManager.isSanctionApiEnabled()) {
                throw new IllegalStateException("Sanction API is disabled in modules.yml");
            }

            try {
                // 1. Parse outer envelope
                JsonObject envelope = JsonParser.parseString(jsonEnvelope).getAsJsonObject();
                if (!envelope.has("payload") || !envelope.has("signature")) {
                    throw new IllegalArgumentException("Invalid envelope: must contain 'payload' (string) and 'signature' (string).");
                }

                String rawPayload = envelope.get("payload").getAsString();
                String signatureBase64 = envelope.get("signature").getAsString();

                // 2. Parse inner payload
                JsonObject data = JsonParser.parseString(rawPayload).getAsJsonObject();

                // 3. Sender & Signature Verification
                if (!data.has("sender")) {
                    throw new IllegalArgumentException("Payload missing 'sender' field.");
                }
                String sender = data.get("sender").getAsString();

                if (configManager.isSanctionApiSignatureRequired()) {
                    String publicKeyStr = configManager.getSanctionApiPublicKey(sender);
                    if (publicKeyStr == null || publicKeyStr.isEmpty()) {
                        throw new IllegalArgumentException("Rejected: Sender '" + sender + "' is not authorized in modules.yml.");
                    }

                    try {
                        PublicKey pubKey = RSAUtils.getPublicKeyFromString(publicKeyStr);
                        if (!RSAUtils.verify(rawPayload, signatureBase64, pubKey)) {
                            throw new IllegalArgumentException("Rejected: RSA Signature Verification Failed.");
                        }
                    } catch (Exception e) {
                        throw new IllegalArgumentException("Rejected: Invalid public key configured for sender '" + sender + "'.");
                    }
                }

                // 4. Anti-Replay Timestamp Check
                if (!data.has("timestamp")) {
                    throw new IllegalArgumentException("Rejected: Payload missing 'timestamp' (epoch millis) for replay protection.");
                }
                long timestamp = data.get("timestamp").getAsLong();
                long now = System.currentTimeMillis();
                if (Math.abs(now - timestamp) > 60_000) { // 60 seconds tolerance
                    throw new IllegalArgumentException("Rejected: Form timestamp is expired or too far in the future (Replay Protection).");
                }

                // 5. Extract core data
                if (!data.has("username")) throw new IllegalArgumentException("Missing 'username' in payload.");
                String username = data.get("username").getAsString();

                if (!data.has("action")) throw new IllegalArgumentException("Missing 'action' (e.g. 'ban', 'mute', 'kick') in payload.");
                String actionRaw = data.get("action").getAsString().toLowerCase();

                PunishmentType type;
                if (actionRaw.contains("ban")) type = PunishmentType.BAN;
                else if (actionRaw.contains("mute")) type = PunishmentType.MUTE;
                else if (actionRaw.contains("kick")) type = PunishmentType.KICK;
                else if (actionRaw.contains("warn")) type = PunishmentType.WARN;
                else throw new IllegalArgumentException("Unknown action type: " + actionRaw);

                // 6. Check Allowed Sanctions Limits
                List<String> allowedSanctions = configManager.getSanctionApiAllowedSanctions(sender);
                if (allowedSanctions != null && !allowedSanctions.isEmpty()) {
                    if (!allowedSanctions.contains(type.name().toLowerCase())) {
                        throw new IllegalArgumentException("Rejected: Sender '" + sender + "' is not allowed to issue " + type.name() + "s.");
                    }
                }

                // 7. Resolve Duration & Max Duration Limits
                long duration = -1L;
                if (type == PunishmentType.BAN || type == PunishmentType.MUTE) {
                    if (data.has("duration")) {
                        String durStr = data.get("duration").getAsString();
                        long parsed = DurationParser.parse(durStr);
                        if (parsed != -2L) {
                            duration = parsed;
                        }
                    }

                    int maxHours = configManager.getSanctionApiMaxDurationHours(sender);
                    if (maxHours > 0) {
                        long maxMillis = (long) maxHours * 60 * 60 * 1000;
                        if (duration == -1L || duration > maxMillis) {
                            throw new IllegalArgumentException("Rejected: Exceeds max duration of " + maxHours + " hours for sender '" + sender + "'.");
                        }
                    }
                }

                // 8. Target UUID Resolution
                UUID targetUuid = null;
                Player targetOnline = Bukkit.getPlayerExact(username);
                if (targetOnline != null) {
                    targetUuid = targetOnline.getUniqueId();
                } else {
                    targetUuid = UUIDFetcher.getUUID(username);
                }

                if (targetUuid == null) {
                    throw new IllegalArgumentException("Could not resolve UUID for username: " + username);
                }

                // 9. Build Request
                String reason = data.has("reason") ? data.get("reason").getAsString() : "No reason provided (External Form)";

                return PunishmentRequest.builder()
                        .target(targetUuid)
                        .targetName(username)
                        .executor(null) // API requests don't have a direct player executor
                        .executorName(sender) // Show the Anticheat/Plugin name as the sender
                        .type(type)
                        .duration(duration)
                        .reason(reason)
                        .startDate(timestamp) // Use the timestamp of the event as the start date
                        .build();

            } catch (JsonSyntaxException e) {
                throw new IllegalArgumentException("Invalid JSON format: " + e.getMessage());
            }
        });
    }
}
