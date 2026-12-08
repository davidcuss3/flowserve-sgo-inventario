package com.flowserve.sgo.security;

import com.flowserve.sgo.web.FriendlyException;

import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.PBEKeySpec;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.security.spec.InvalidKeySpecException;
import java.util.Base64;

/**
 * Gestión criptográfica de contraseñas y validación de políticas de complejidad (RNF-06).
 */
public final class PasswordService {
    private static final int SALT_BYTES = 16;
    private static final int ITERATIONS = 31000;
    private static final int KEY_LENGTH = 256;
    private static final SecureRandom RANDOM = new SecureRandom();

    private PasswordService() {
    }

    /**
     * Valida que la contraseña cumpla con la política de seguridad de FlowServe:
     * mínimo 8 caracteres, al menos 1 mayúscula, 1 minúscula, 1 dígito y 1 carácter especial.
     */
    public static void validarComplejidad(String password) {
        if (password == null || password.length() < 8) {
            throw new FriendlyException(
                    400,
                    "La contraseña es demasiado corta (mínimo 8 caracteres).",
                    "Sugerencia: Combine palabras clave de planta con números y símbolos, por ejemplo: FlowServe#2026"
            );
        }
        boolean tieneMayuscula = false;
        boolean tieneMinuscula = false;
        boolean tieneNumero = false;
        boolean tieneEspecial = false;

        for (char c : password.toCharArray()) {
            if (Character.isUpperCase(c)) {
                tieneMayuscula = true;
            } else if (Character.isLowerCase(c)) {
                tieneMinuscula = true;
            } else if (Character.isDigit(c)) {
                tieneNumero = true;
            } else if (!Character.isWhitespace(c)) {
                tieneEspecial = true;
            }
        }

        if (!tieneMayuscula || !tieneMinuscula || !tieneNumero || !tieneEspecial) {
            throw new FriendlyException(
                    400,
                    "La contraseña no cumple con la política de complejidad requerida.",
                    "Sugerencia: Incluya al menos 1 letra mayúscula, 1 minúscula, 1 número y 1 carácter especial (@, #, $, %, !, *)."
            );
        }
    }

    public static String generarSalt() {
        byte[] salt = new byte[SALT_BYTES];
        RANDOM.nextBytes(salt);
        return Base64.getEncoder().encodeToString(salt);
    }

    public static String hashPassword(String password, String saltBase64) {
        try {
            byte[] salt = Base64.getDecoder().decode(saltBase64);
            PBEKeySpec spec = new PBEKeySpec(password.toCharArray(), salt, ITERATIONS, KEY_LENGTH);
            SecretKeyFactory skf = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256");
            byte[] hash = skf.generateSecret(spec).getEncoded();
            return Base64.getEncoder().encodeToString(hash);
        } catch (NoSuchAlgorithmException | InvalidKeySpecException e) {
            throw new IllegalStateException("Error interno al proteger contraseña", e);
        }
    }

    public static boolean verificarPassword(String password, String saltBase64, String hashEsperadoBase64) {
        if (password == null || saltBase64 == null || hashEsperadoBase64 == null) {
            return false;
        }
        String hashCalculado = hashPassword(password, saltBase64);
        return MessageDigest.isEqual(
                hashCalculado.getBytes(java.nio.charset.StandardCharsets.UTF_8),
                hashEsperadoBase64.getBytes(java.nio.charset.StandardCharsets.UTF_8)
        );
    }
}
