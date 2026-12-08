package com.flowserve.sgo.model;

/**
 * Solicitud interna de material generada por Manufactura u otros departamentos (RF-05).
 */
public class Solicitud {
    public String id;
    public String folio;
    public String materialId;
    public String materialCodigo;
    public String materialNombre;
    public double cantidadSolicitada;
    public String unidad;
    public String solicitanteId;
    public String solicitanteNombre;
    public String departamento;
    public String prioridad; // ALTA, MEDIA, BAJA
    public String estado; // PENDIENTE, APROBADA, ENTREGADA, RECHAZADA
    public String fechaCreacion;
    public String fechaActualizacion;
    public String notas;
    public String atendidoPor;
}
