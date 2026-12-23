package com.inventario.modelo;

// Una fila del reporte PDF de movimientos. cantidad lleva el signo de su efecto sobre el stock:
// las salidas son negativas y los ajustes, la diferencia con su signo.
public record MovimientoReporte(String fecha, String producto, TipoMovimiento tipo, int cantidad,
                                String usuario, String descripcion) {
}
