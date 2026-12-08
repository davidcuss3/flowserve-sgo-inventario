package com.flowserve.sgo.model;

/**
 * Registro de auditoría de accesos e intentos fallidos o acciones privilegiadas (RNF-07).
 */
public class AuditoriaAcceso {
    public String id;
    public String fechaHora;
    public String username;
    public String usuarioId;
    public String rol;
    public String tipoEvento; // LOGIN_EXITOSO, LOGIN_FALLIDO, LOGOUT, BLOQUEO_CUENTA, CREACION_USUARIO, CAMBIO_ESTADO_USUARIO, CAMBIO_PASSWORD
    public boolean exitoso;
    public String detalle;
    public String ipOrigen;
}
