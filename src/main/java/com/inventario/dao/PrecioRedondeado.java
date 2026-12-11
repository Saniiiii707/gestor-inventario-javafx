package com.inventario.dao;

import com.inventario.util.Moneda;
import java.math.BigDecimal;

// Un producto cuyo precio tenía decimales y se redondeó al pasar de REAL a INTEGER
public record PrecioRedondeado(int id, String nombre, double anterior, long nuevo) {

    // "Café (id 3): 15,99 -> Gs. 16". El nombre lo escribió el usuario: al registrarlo,
    // pasar esto por Registro.limpiar.
    public String descripcion() {
        String antes = BigDecimal.valueOf(anterior).toPlainString().replace('.', ',');
        return nombre + " (id " + id + "): " + antes + " -> " + Moneda.formatear(nuevo);
    }
}
