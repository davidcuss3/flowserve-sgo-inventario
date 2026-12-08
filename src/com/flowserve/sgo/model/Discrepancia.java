package com.flowserve.sgo.model;

/**
 * Registro de discrepancias entre el inventario físico y el stock del sistema (RF-07).
 */
public class Discrepancia {
    public String id;
    public String fechaHora;
    public String materialId;
    public String materialCodigo;
    public String materialNombre;
    public double stockSistema;
    public double stockFisico;
    public double diferencia;
    public String reportadoPorId;
    public String reportadoPorNombre;
    public String observaciones;
    public String estado; // ABIERTA, RESUELTA
    public String resolucion;
    public String fechaResolucion;
}
