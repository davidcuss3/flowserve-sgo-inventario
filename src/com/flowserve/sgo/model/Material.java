package com.flowserve.sgo.model;

/**
 * Representa un material o refacción dentro del inventario de las plantas FlowServe.
 */
public class Material {
    public String id;
    public String codigo;
    public String nombre;
    public String descripcion;
    public String categoria;
    public String planta;
    public String ubicacion;
    public String unidad;
    public double stockActual;
    public double stockMinimo;
    public double costoUnitario;
    public String proveedor;
    public boolean activo;
    public String fechaActualizacion;

    public Material() {
        this.activo = true;
    }

    public Material(String id, String codigo, String nombre, String descripcion,
                    String categoria, String planta, String ubicacion, String unidad,
                    double stockActual, double stockMinimo, double costoUnitario,
                    String proveedor, String fechaActualizacion) {
        this.id = id;
        this.codigo = codigo;
        this.nombre = nombre;
        this.descripcion = descripcion;
        this.categoria = categoria;
        this.planta = planta;
        this.ubicacion = ubicacion;
        this.unidad = unidad;
        this.stockActual = stockActual;
        this.stockMinimo = stockMinimo;
        this.costoUnitario = costoUnitario;
        this.proveedor = proveedor;
        this.activo = true;
        this.fechaActualizacion = fechaActualizacion;
    }

    public String getEstadoStock() {
        if (stockActual <= 0) {
            return "AGOTADO";
        }
        if (stockActual <= stockMinimo) {
            return "BAJO";
        }
        return "NORMAL";
    }
}
