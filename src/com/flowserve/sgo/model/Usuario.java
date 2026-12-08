package com.flowserve.sgo.model;

/**
 * Usuario autorizado del Sistema de Gestión Operativo (RNF-06).
 */
public class Usuario {
    public String id;
    public String username;
    public String nombreCompleto;
    public String rol; // ADMIN_IT, OPERADOR_ALMACEN, MANUFACTURA, FINANZAS, CALIDAD, VENTAS
    public String departamento;
    public String passwordHash;
    public String salt;
    public boolean activo;
    public int intentosFallidos;
    public long bloqueadoHastaEpochMs;
    public String ultimoAcceso;
    public String fechaCreacion;

    public Usuario() {
        this.activo = true;
    }

    public boolean puedeModificarCatalogo() {
        return "ADMIN_IT".equals(rol) || "OPERADOR_ALMACEN".equals(rol);
    }

    public boolean puedeRegistrarMovimientos() {
        return "ADMIN_IT".equals(rol) || "OPERADOR_ALMACEN".equals(rol);
    }

    public boolean puedeAtenderSolicitudes() {
        return "ADMIN_IT".equals(rol) || "OPERADOR_ALMACEN".equals(rol);
    }

    public boolean puedeCrearSolicitudes() {
        return "ADMIN_IT".equals(rol) || "MANUFACTURA".equals(rol)
                || "CALIDAD".equals(rol) || "OPERADOR_ALMACEN".equals(rol);
    }

    public boolean esPrivilegiado() {
        return "ADMIN_IT".equals(rol);
    }
}
