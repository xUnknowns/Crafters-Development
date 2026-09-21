package dev.xunknown.craftersban.utils;

import java.security.KeyFactory;
import java.security.PublicKey;
import java.security.Signature;
import java.security.spec.X509EncodedKeySpec;
import java.util.Base64;

public class RSAUtils {

    /**
     * Reconstructs a PublicKey from a PEM-like string (with or without BEGIN/END headers).
     *
     * @param keyString the public key string from config
     * @return PublicKey object
     * @throws Exception if parsing fails
     */
    public static PublicKey getPublicKeyFromString(String keyString) throws Exception {
        String publicKeyPEM = keyString
            .replace("-----BEGIN PUBLIC KEY-----", "")
            .replace("-----END PUBLIC KEY-----", "")
            .replaceAll("\\s", ""); // Remove all whitespace (newlines, spaces)

        byte[] decoded = Base64.getDecoder().decode(publicKeyPEM);
        X509EncodedKeySpec spec = new X509EncodedKeySpec(decoded);
        KeyFactory kf = KeyFactory.getInstance("RSA");
        return kf.generatePublic(spec);
    }

    /**
     * Verifies that the signature matches the data using the provided public key.
     *
     * @param data            the raw string that was signed
     * @param signatureBase64 the signature in Base64
     * @param publicKey       the RSA PublicKey
     * @return true if valid, false otherwise
     */
    public static boolean verify(String data, String signatureBase64, PublicKey publicKey) {
        try {
            Signature publicSignature = Signature.getInstance("SHA256withRSA");
            publicSignature.initVerify(publicKey);
            publicSignature.update(data.getBytes("UTF-8"));

            byte[] signatureBytes = Base64.getDecoder().decode(signatureBase64);
            return publicSignature.verify(signatureBytes);
        } catch (Exception e) {
            return false;
        }
    }
}
