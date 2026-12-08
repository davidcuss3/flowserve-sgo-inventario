package com.flowserve.sgo.model;

/**
 * Registro inmutable de trazabilidad para cada entrada, salida o ajuste de inventario (RF-02, RF-03).
 */
public class Movimiento {
    public String id;
    public String fechaHora;
    public String materialId;
    public String materialCodigo;
    public String materialNombre;
    public String tipo; // ENTRADA, SALIDA, AJUSTE_DISCREPANCIA
    public double cantidad;
    public double stockAnterior;
    public double stockNuevo;
    public String operadorId;
    public String operadorUsuario;
    public String operadorNombre;
    public String departamento;
    public String motivo;
    public String referencia;
}
