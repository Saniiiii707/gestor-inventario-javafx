package com.inventario.util;

import com.inventario.modelo.MovimientoReporte;
import com.inventario.modelo.Producto;
import com.inventario.modelo.RangoFechas;
import com.inventario.util.ReportePdf.Columna;
import com.inventario.util.ReportePdf.Reporte;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.List;

// Arma los tres reportes PDF (stock actual, stock bajo y movimientos por fechas) a partir de los
// datos ya leídos. Los montos van en guaraníes enteros; los totales en long con addExact y
// multiplyExact: si no cupieran, ArithmeticException y el reporte no se genera.
public final class ReportesInventario {

    public static final String STOCK_ACTUAL = "Reporte de stock actual";
    public static final String STOCK_BAJO = "Reporte de productos con stock bajo";
    public static final String MOVIMIENTOS = "Reporte de movimientos";

    private static final DateTimeFormatter FECHA_BASE = DateTimeFormatter.ofPattern("uuuu-MM-dd HH:mm:ss");
    private static final String SIN_PROVEEDOR = "—";

    private ReportesInventario() {
    }

    public static Reporte stockActual(List<Producto> productos, String usuario, LocalDateTime emitido) {
        List<List<String>> filas = new ArrayList<>();
        long valorTotal = 0;
        for (Producto p : productos) {
            long valor = p.getValorStock();
            valorTotal = Math.addExact(valorTotal, valor);
            filas.add(List.of(p.getNombre(), texto(p.getCategoriaNombre()), proveedor(p),
                    Moneda.conPuntos(p.getStockActual()), Moneda.conPuntos(p.getStockMinimo()),
                    Moneda.conPuntos(p.getPrecio()), Moneda.conPuntos(valor)));
        }
        List<Columna> columnas = List.of(new Columna("Producto", 30, false), new Columna("Categoría", 15, false),
                new Columna("Proveedor", 15, false), new Columna("Stock", 9, true), new Columna("Mínimo", 9, true),
                new Columna("Precio (Gs.)", 11, true), new Columna("Valor (Gs.)", 13, true));
        return new Reporte(STOCK_ACTUAL, usuario, emitido, List.of("Filtros: todos los productos"), columnas, filas,
                List.of("Productos: " + Moneda.conPuntos(productos.size()),
                        "Valor total del inventario: " + Moneda.formatear(valorTotal)));
    }

    // Stock bajo: la regla es la de Producto (llegar al mínimo ya cuenta)
    public static Reporte stockBajo(List<Producto> productos, String usuario, LocalDateTime emitido) {
        List<List<String>> filas = new ArrayList<>();
        long faltanTotal = 0;
        int cantidad = 0;
        for (Producto p : productos) {
            if (!p.tieneStockBajo()) {
                continue;
            }
            long faltan = Math.max(0L, (long) p.getStockMinimo() - p.getStockActual());
            faltanTotal = Math.addExact(faltanTotal, faltan);
            cantidad++;
            filas.add(List.of(p.getNombre(), texto(p.getCategoriaNombre()), proveedor(p),
                    Moneda.conPuntos(p.getStockActual()), Moneda.conPuntos(p.getStockMinimo()),
                    Moneda.conPuntos(faltan)));
        }
        List<Columna> columnas = List.of(new Columna("Producto", 32, false), new Columna("Categoría", 17, false),
                new Columna("Proveedor", 17, false), new Columna("Stock", 11, true), new Columna("Mínimo", 11, true),
                new Columna("Faltan para el mínimo", 12, true));
        return new Reporte(STOCK_BAJO, usuario, emitido,
                List.of("Filtros: productos con stock igual o menor que su mínimo"), columnas, filas,
                List.of("Productos con stock bajo: " + Moneda.conPuntos(cantidad),
                        "Unidades que faltan para llegar al mínimo: " + Moneda.conPuntos(faltanTotal)));
    }

    public static Reporte movimientos(List<MovimientoReporte> movimientos, RangoFechas rango, String usuario,
                                      LocalDateTime emitido) {
        List<List<String>> filas = new ArrayList<>();
        long entradas = 0;
        long salidas = 0;
        long ajustes = 0;
        for (MovimientoReporte m : movimientos) {
            switch (m.tipo()) {
                case ENTRADA -> entradas = Math.addExact(entradas, m.cantidad());
                case SALIDA -> salidas = Math.addExact(salidas, m.cantidad());
                case AJUSTE -> ajustes = Math.addExact(ajustes, m.cantidad());
            }
            filas.add(List.of(fecha(m.fecha()), texto(m.producto()), tipo(m), conSigno(m.cantidad()),
                    texto(m.usuario()), texto(m.descripcion())));
        }
        List<Columna> columnas = List.of(new Columna("Fecha", 12, false), new Columna("Producto", 26, false),
                new Columna("Tipo", 8, false), new Columna("Cantidad", 9, true), new Columna("Usuario", 12, false),
                new Columna("Descripción", 33, false));
        String filtro = "Filtros: desde el " + rango.desde().format(ReportePdf.FECHA) + " hasta el "
                + rango.hasta().format(ReportePdf.FECHA) + " (los dos días incluidos)";
        return new Reporte(MOVIMIENTOS, usuario, emitido, List.of(filtro), columnas, filas,
                List.of("Movimientos: " + Moneda.conPuntos(movimientos.size()),
                        "Entradas: " + conSigno(entradas) + " unidades",
                        "Salidas: " + conSigno(salidas) + " unidades",
                        "Ajustes (neto): " + conSigno(ajustes) + " unidades"));
    }

    private static String tipo(MovimientoReporte m) {
        return switch (m.tipo()) {
            case ENTRADA -> "Entrada";
            case SALIDA -> "Salida";
            case AJUSTE -> "Ajuste";
        };
    }

    // "2026-12-22 14:05:09" -> "22/12/2026 14:05"; si no tiene ese formato, se muestra como está
    static String fecha(String enBase) {
        if (enBase == null) {
            return "";
        }
        try {
            return LocalDateTime.parse(enBase, FECHA_BASE).format(ReportePdf.FECHA_HORA);
        } catch (DateTimeParseException e) {
            return enBase;
        }
    }

    static String conSigno(long n) {
        return n > 0 ? "+" + Moneda.conPuntos(n) : Moneda.conPuntos(n);
    }

    private static String proveedor(Producto p) {
        return p.getProveedorNombre() == null ? SIN_PROVEEDOR : p.getProveedorNombre();
    }

    private static String texto(String s) {
        return s == null ? "" : s;
    }
}
