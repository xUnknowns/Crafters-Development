package dev.xunknown.craftersban.utils;

import com.craftersgate.api.wire.GateDecision;
import com.craftersgate.api.wire.GateWire;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.xunknown.craftersban.api.PunishmentRequest;
import dev.xunknown.craftersban.config.ConfigManager;
import dev.xunknown.craftersban.gate.BanEnvelopes;
import dev.xunknown.craftersban.gate.BanGate;
import org.bukkit.Bukkit;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.Player;

import java.security.PublicKey;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

/**
 * Verifies RSA signature (JVM X.509) and delegates JSON envelope parsing, sender authorization,
 * anti-replay check, sanction limits, and duration limits to Rust ({@code EVALUATE_EXTERNAL_FORM}).
 */
public class ExternalFormParser {

    public static CompletableFuture<PunishmentRequest> parseForm(
            String jsonEnvelope, ConfigManager configManager) {
        return CompletableFuture.supplyAsync(() -> {
            BanGate gate = BanGate.active();
            if (gate == null) {
                throw new IllegalStateException("CraftersGate native core is offline.");
            }

            int flags = 0;
            if (configManager.isSanctionApiEnabled()) {
                flags |= GateWire.BanFlags.FORM_API_ENABLED;
            }
            boolean sigRequired = configManager.isSanctionApiSignatureRequired();
            if (sigRequired) {
                flags |= GateWire.BanFlags.FORM_SIGNATURE_REQUIRED;
            }

            String senderName = extractSenderHint(jsonEnvelope);
            if (sigRequired && senderName != null) {
                if (verifySignature(jsonEnvelope, configManager.getSanctionApiPublicKey(senderName))) {
                    flags |= GateWire.BanFlags.FORM_SIGNATURE_VERIFIED;
                }
            }

            String allowedCsv = "";
            int maxHours = -1;
            if (senderName != null) {
                List<String> allowed = configManager.getSanctionApiAllowedSanctions(senderName);
                if (allowed != null && !allowed.isEmpty()) {
                    allowedCsv = String.join(",", allowed);
                }
                maxHours = configManager.getSanctionApiMaxDurationHours(senderName);
            }

            String authorizedCsv = authorizedSendersCsv(configManager);
            GateDecision decision = gate.send(BanEnvelopes.evaluateExternalForm(
                    flags, jsonEnvelope, System.currentTimeMillis(), allowedCsv, maxHours, authorizedCsv));

            if (!decision.allowed()) {
                throw new IllegalArgumentException(
                        BanEnvelopes.extractFailureDetail(decision, decision.reason()));
            }

            BanEnvelopes.ExternalFormData form = BanEnvelopes.extractExternalForm(decision)
                    .orElseThrow(() -> new IllegalStateException("Missing parsed form data from core."));

            UUID targetUuid = null;
            Player targetOnline = Bukkit.getPlayerExact(form.username());
            if (targetOnline != null) {
                targetUuid = targetOnline.getUniqueId();
            } else {
                targetUuid = UUIDFetcher.getUUID(form.username());
            }
            if (targetUuid == null) {
                throw new IllegalArgumentException("Could not resolve UUID for username: " + form.username());
            }

            return PunishmentRequest.builder()
                    .target(targetUuid)
                    .targetName(form.username())
                    .executor(null)
                    .executorName(form.sender())
                    .type(form.type())
                    .duration(form.durationMs())
                    .reason(form.reason())
                    .startDate(form.timestampMs())
                    .build();
        });
    }

    private static String extractSenderHint(String jsonEnvelope) {
        try {
            JsonObject outer = JsonParser.parseString(jsonEnvelope).getAsJsonObject();
            if (!outer.has("payload")) {
                return null;
            }
            JsonObject data = JsonParser.parseString(outer.get("payload").getAsString()).getAsJsonObject();
            return data.has("sender") ? data.get("sender").getAsString() : null;
        } catch (RuntimeException ignored) {
            return null;
        }
    }

    private static boolean verifySignature(String jsonEnvelope, String publicKeyStr) {
        if (publicKeyStr == null || publicKeyStr.isEmpty()) {
            return false;
        }
        try {
            JsonObject outer = JsonParser.parseString(jsonEnvelope).getAsJsonObject();
            String rawPayload = outer.get("payload").getAsString();
            String signatureBase64 = outer.get("signature").getAsString();
            PublicKey pubKey = RSAUtils.getPublicKeyFromString(publicKeyStr);
            return RSAUtils.verify(rawPayload, signatureBase64, pubKey);
        } catch (Exception ignored) {
            return false;
        }
    }

    private static String authorizedSendersCsv(ConfigManager configManager) {
        if (configManager.getModulesConfig() == null) {
            return "";
        }
        ConfigurationSection section = configManager.getModulesConfig()
                .getConfigurationSection("sanction-api.authorized-signers");
        if (section == null) {
            return "";
        }
        return String.join(",", section.getKeys(false));
    }
}
