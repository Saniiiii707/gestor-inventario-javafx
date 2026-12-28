package com.inventario.vista;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;

import com.inventario.modelo.Categoria;
import com.inventario.modelo.Producto;
import com.inventario.modelo.Proveedor;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;
import javafx.scene.Node;
import javafx.scene.Parent;
import javafx.scene.control.TextField;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

// Paso 8: pegar un texto enorme en un campo de búsqueda congelaba la pantalla. Se prueban los cinco,
// buscados en las pantallas de verdad: los filtros de las tablas y los "Buscar..." de los desplegables.
class CamposBusquedaTest {

    private static final int MAXIMO = 100;

    @BeforeAll
    static void iniciarJavaFx() {
        InicioJavaFx.iniciar();
    }

    private static List<TextField> camposDeBusqueda() {
        List<Producto> productos = new ArrayList<>();
        List<Categoria> categorias = new ArrayList<>();
        List<Proveedor> proveedores = new ArrayList<>();
        for (int i = 1; i <= 1000; i++) {
            productos.add(new Producto("Producto de prueba " + i, 1000, 1, 1, null));
            categorias.add(new Categoria("Categoría " + i));
            proveedores.add(new Proveedor("Proveedor " + i, null));
        }
        ProductosView deProductos = new ProductosView();
        deProductos.setProductos(productos);
        deProductos.setCategorias(categorias);
        deProductos.setProveedores(proveedores);
        MovimientosView deMovimientos = new MovimientosView();
        deMovimientos.setProductos(productos);
        List<TextField> campos = Stream.of(deProductos, deMovimientos).flatMap(CamposBusquedaTest::textos)
                .filter(t -> t.getPromptText().startsWith("Buscar") || t.getPromptText().startsWith("Filtrar"))
                .toList();
        assertEquals(5, campos.size());
        return campos;
    }

    private static Stream<TextField> textos(Parent raiz) {
        return raiz.getChildrenUnmodifiable().stream().flatMap((Node n) -> n instanceof TextField t ? Stream.of(t)
                : n instanceof Parent p ? textos(p) : Stream.empty());
    }

    @Test
    void unMillonDeLetrasPegadasSeRecortaSinCongelar() {
        String enorme = "a".repeat(1_000_000);
        for (TextField campo : camposDeBusqueda()) {
            assertTimeoutPreemptively(Duration.ofSeconds(5), () -> campo.replaceSelection(enorme));   // pegar
            assertEquals("a".repeat(MAXIMO), campo.getText());
            assertEquals(MAXIMO, campo.getCaretPosition());
        }
    }

    // Se respeta lo que ya estaba escrito: solo se recorta lo pegado, y nunca se parte un emoji
    @Test
    void seRecortaLoPegadoYNoLoEscrito() {
        for (TextField campo : camposDeBusqueda()) {
            campo.setText("café molido");
            campo.selectRange(4, 5);   // el espacio
            campo.replaceSelection("\uD83D\uDE00".repeat(200));
            assertEquals("café" + "\uD83D\uDE00".repeat(MAXIMO - 10) + "molido", campo.getText());
            campo.appendText("x");
            assertEquals(MAXIMO, campo.getText().codePointCount(0, campo.getText().length()));
            campo.deleteText(0, 1);
            campo.appendText("x");
            assertEquals('x', campo.getText().charAt(campo.getText().length() - 1));
            campo.clear();
            assertEquals("", campo.getText());
        }
    }
}
