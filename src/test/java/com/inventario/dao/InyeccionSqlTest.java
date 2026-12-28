package com.inventario.dao;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.inventario.modelo.AccionAuditada;
import com.inventario.modelo.Categoria;
import com.inventario.modelo.FiltroRegistros;
import com.inventario.modelo.Movimiento;
import com.inventario.modelo.Producto;
import com.inventario.modelo.Proveedor;
import com.inventario.modelo.Rol;
import com.inventario.modelo.TipoMovimiento;
import com.inventario.modelo.Usuario;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

// Paso 8, OWASP WSTG-INPV-05: textos hostiles en cada dato que llega a un DAO. Tienen que quedar
// guardados como texto, sin cambiar las tablas ni las demás filas.
class InyeccionSqlTest extends BaseTemporal {

    private static int objetos() {
        return numero("SELECT COUNT(*) FROM sqlite_master");
    }

    @ParameterizedTest
    @ValueSource(strings = {
        "x'); DROP TABLE productos; --",
        "x' OR '1'='1",
        "x\"; DELETE FROM usuarios; --",
        "x' UNION SELECT password_hash FROM usuarios --",
        "x?1 :nombre @p $q %_\\"
    })
    void unTextoHostilSeGuardaComoTexto(String hostil) {
        int antes = objetos();
        int usuarios = numero("SELECT COUNT(*) FROM usuarios");

        Categoria categoria = new Categoria(hostil);
        new CategoriaDAO().insertar(categoria, 1);
        Proveedor proveedor = new Proveedor(hostil, null);
        new ProveedorDAO().insertar(proveedor, 1);
        ProductoDAO productos = new ProductoDAO();
        Producto producto = new Producto(hostil, 1000, 1, categoria.getId(), proveedor.getId());
        productos.insertar(producto, 1);
        productos.actualizar(producto, 1);
        MovimientoDAO movimientos = new MovimientoDAO();
        movimientos.registrar(new Movimiento(producto.getId(), 1, TipoMovimiento.ENTRADA, 5, hostil));
        movimientos.registrarAjuste(producto.getId(), 1, 3, 5, hostil);
        AuditoriaDAO auditoria = new AuditoriaDAO();
        auditoria.registrar(1, AccionAuditada.EXPORTACION_CSV, hostil);

        assertEquals(hostil, new CategoriaDAO().listar().get(0).getNombre());
        assertEquals(hostil, new ProveedorDAO().listar().get(0).getNombre());
        assertEquals(hostil, productos.listar().get(0).getNombre());
        assertEquals(3, productos.listar().get(0).getStockActual());
        assertEquals(hostil, movimientos.listar().get(0).getDescripcion());
        assertEquals(hostil, auditoria.listar(FiltroRegistros.sinFiltros()).get(0).valorNuevo());

        // El filtro no encuentra nada: si se interpretara como SQL, "OR 1=1" traería todas las filas
        FiltroRegistros filtro = new FiltroRegistros(null, null, null, null, hostil);
        assertTrue(auditoria.listar(filtro).isEmpty());
        assertTrue(auditoria.listarAccesos(filtro).isEmpty());

        productos.eliminar(-1, 1);
        assertEquals(1, productos.listar().size());
        assertEquals(antes, objetos());
        assertEquals(usuarios, numero("SELECT COUNT(*) FROM usuarios"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"admin' --", "' OR '1'='1' --", "admin'; UPDATE usuarios SET activo = 0; --"})
    void elLoginNoSeSaltaConSql(String hostil) {
        UsuarioDAO usuarios = new UsuarioDAO();
        usuarios.crearAdministradorInicial(new Usuario("admin", Rol.ADMIN), "frase segura de prueba");
        assertTrue(usuarios.autenticar(hostil, hostil).isEmpty());
        assertTrue(usuarios.autenticar("admin", hostil).isEmpty());
        assertTrue(usuarios.verificarSegundoFactor(1, hostil).isEmpty());
        assertEquals(1, numero("SELECT activo FROM usuarios WHERE id = 1"));
        // Con esos nombres tampoco se puede crear una cuenta
        assertThrows(IllegalArgumentException.class, () -> new Usuario(hostil, Rol.VENDEDOR));
    }

    // La ruta de la copia manual la elige el usuario y llega a VACUUM INTO
    @Test
    void laRutaDeLaCopiaNoSeInterpretaComoSql() throws Exception {
        int antes = objetos();
        Path destino = carpeta.resolve("co'pia'; DROP TABLE productos; --.db");
        CopiasSeguridad.copiar(Database.getArchivo(), destino);
        assertTrue(Files.size(destino) > 0);
        assertEquals(antes, objetos());
    }
}
