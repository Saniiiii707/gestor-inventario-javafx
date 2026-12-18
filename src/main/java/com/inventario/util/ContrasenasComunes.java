package com.inventario.util;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.HashSet;
import java.util.Set;

// Lista de contraseñas prohibidas (archivo contrasenas-comunes.txt, dentro del .jar).
// Se lee una sola vez, la primera vez que se usa.
final class ContrasenasComunes {

    private static final String ARCHIVO = "contrasenas-comunes.txt";

    private ContrasenasComunes() { }

    // Patrón "holder": la JVM carga la lista de forma perezosa y segura entre hilos
    private static final class Lista {
        static final Set<String> CLAVES = leer();
    }

    static boolean contiene(String contrasena) {
        return Lista.CLAVES.contains(Validaciones.normalizarNombre(contrasena));
    }

    private static Set<String> leer() {
        Set<String> claves = new HashSet<>();
        try (InputStream entrada = ContrasenasComunes.class.getResourceAsStream(ARCHIVO)) {
            if (entrada == null) {
                // Viene dentro del .jar: si falta, la aplicación está mal empaquetada
                throw new IllegalStateException("Falta el archivo " + ARCHIVO);
            }
            BufferedReader lector = new BufferedReader(new InputStreamReader(entrada, StandardCharsets.UTF_8));
            String linea;
            while ((linea = lector.readLine()) != null) {
                String limpia = linea.strip();
                if (!limpia.isEmpty() && !limpia.startsWith("#")) {
                    claves.add(Validaciones.normalizarNombre(limpia));
                }
            }
        } catch (IOException e) {
            throw new UncheckedIOException("No se pudo leer " + ARCHIVO, e);
        }
        return Set.copyOf(claves);
    }
}
