package com.flowserve.sgo.security;

import java.security.SecureRandom;
import java.time.Instant;
import java.util.Base64;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Manejo concurrente de sesiones activas en memoria para soportar 20+ usuarios simultáneos (RNF-05, RNF-06).
 */
public class SessionManager {
    public static class SessionInfo {
        public final String token;
        public final String usuarioId;
        public final String username;
        public final String ipOrigen;
        public final Instant creadaEn;
        public volatile Instant expiraEn;

        public SessionInfo(String token, String usuarioId, String username, String ipOrigen, Instant expiraEn) {
            this.token = token;
            this.usuarioId = usuarioId;
            this.username = username;
            this.ipOrigen = ipOrigen;
            this.creadaEn = Instant.now();
            this.expiraEn = expiraEn;
        }
    }

    private static final long SESSION_TTL_SECONDS = 8 * 3600L; // 8 horas (turno completo)
    private final SecureRandom random = new SecureRandom();
    private final Map<String, SessionInfo> sessions = new ConcurrentHashMap<>();

    public String crearSesion(String usuarioId, String username, String ipOrigen) {
        byte[] bytes = new byte[32];
        random.nextBytes(bytes);
        String token = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
        SessionInfo info = new SessionInfo(
                token,
                usuarioId,
                username,
                ipOrigen,
                Instant.now().plusSeconds(SESSION_TTL_SECONDS)
        );
        sessions.put(token, info);
        limpiarExpiradas();
        return token;
    }

    public SessionInfo validarSesion(String token) {
        if (token == null || token.isBlank()) {
            return null;
        }
        SessionInfo info = sessions.get(token);
        if (info == null) {
            return null;
        }
        if (Instant.now().isAfter(info.expiraEn)) {
            sessions.remove(token);
            return null;
        }
        info.expiraEn = Instant.now().plusSeconds(SESSION_TTL_SECONDS);
        return info;
    }

    public SessionInfo cerrarSesion(String token) {
        if (token == null) {
            return null;
        }
        return sessions.remove(token);
    }

    public int contarSesionesActivas() {
        limpiarExpiradas();
        return sessions.size();
    }

    private void limpiarExpiradas() {
        Instant now = Instant.now();
        sessions.entrySet().removeIf(e -> now.isAfter(e.getValue().expiraEn));
    }
}
