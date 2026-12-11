package com.inventario.modelo;

import com.inventario.util.Moneda;
import com.inventario.util.Validaciones;

public final class Producto {

    // Tope del stock total: muy por debajo del máximo de un int (2.147.483.647)
    public static final int MAX_STOCK = 1_000_000_000;

    // Tope del precio en guaraníes. Es mayor que el máximo de un int, y precio × MAX_STOCK
    // (5 × 10^18) todavía cabe en un long (máximo 9,2 × 10^18).
    public static final long MAX_PRECIO = 5_000_000_000L;

    private int id;
    private String nombre;
    private long precio;   // guaraníes, sin céntimos
    private int stockActual;
    private int stockMinimo;
    private int categoriaId;
    private String categoriaNombre;    // solo para mostrar, viene del JOIN
    private Integer proveedorId;       // opcional: null si no tiene proveedor
    private String proveedorNombre;    // solo para mostrar, viene del LEFT JOIN

    // Producto nuevo (aún sin id; el stock lo manejan los movimientos)
    public Producto(String nombre, long precio, int stockMinimo,
                    int categoriaId, Integer proveedorId) {
        setNombre(nombre);
        setPrecio(precio);
        setStockMinimo(stockMinimo);
        this.categoriaId = categoriaId;
        this.proveedorId = proveedorId;
    }

    // Producto leído de la base
    public Producto(int id, String nombre, long precio, int stockActual, int stockMinimo,
                    int categoriaId, String categoriaNombre,
                    Integer proveedorId, String proveedorNombre) {
        this.id = id;
        this.nombre = nombre;
        this.precio = precio;
        this.stockActual = stockActual;
        this.stockMinimo = stockMinimo;
        this.categoriaId = categoriaId;
        this.categoriaNombre = categoriaNombre;
        this.proveedorId = proveedorId;
        this.proveedorNombre = proveedorNombre;
    }

    public int getId() { return id; }
    public void setId(int id) { this.id = id; }

    public String getNombre() { return nombre; }
    public void setNombre(String nombre) {
        this.nombre = Validaciones.nombreValido(nombre, "nombre del producto");
    }

    public long getPrecio() { return precio; }
    public void setPrecio(long precio) {
        if (precio < 0 || precio > MAX_PRECIO) {
            throw new IllegalArgumentException("El precio debe estar entre Gs. 0 y "
                    + Moneda.formatear(MAX_PRECIO) + ".");
        }
        this.precio = precio;
    }

    // Valor del stock (precio × stock actual). multiplyExact falla en vez de dar un número
    // equivocado si alguna vez no cupiera en un long.
    public long getValorStock() {
        return Math.multiplyExact(precio, (long) stockActual);
    }

    public int getStockActual() { return stockActual; }

    public int getStockMinimo() { return stockMinimo; }
    public void setStockMinimo(int stockMinimo) {
        if (stockMinimo < 0) {
            throw new IllegalArgumentException("El stock mínimo no puede ser negativo.");
        }
        this.stockMinimo = stockMinimo;
    }

    public int getCategoriaId() { return categoriaId; }

    public String getCategoriaNombre() { return categoriaNombre; }

    public Integer getProveedorId() { return proveedorId; }

    public String getProveedorNombre() { return proveedorNombre; }

    // La regla de negocio vive aquí: llegar al mínimo ya cuenta como stock bajo
    public boolean esStockBajo(int stock) {
        return stock <= stockMinimo;
    }

    public boolean tieneStockBajo() {
        return esStockBajo(stockActual);
    }

    // Busca en el nombre y en la categoría; sin texto, todo coincide
    public boolean coincideCon(String texto) {
        return texto == null || texto.isBlank()
                || Validaciones.contiene(nombre, texto)
                || Validaciones.contiene(categoriaNombre, texto);
    }
}
