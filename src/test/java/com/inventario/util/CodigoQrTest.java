package com.inventario.util;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.zxing.BinaryBitmap;
import com.google.zxing.DecodeHintType;
import com.google.zxing.RGBLuminanceSource;
import com.google.zxing.common.HybridBinarizer;
import com.google.zxing.qrcode.QRCodeReader;
import java.util.Map;
import org.junit.jupiter.api.Test;

// Paso 6: el QR que se muestra lleva exactamente el enlace otpauth:// (se comprueba leyéndolo
// de vuelta con el lector de ZXing). PURE_BARCODE lee los módulos directamente, sin buscar el QR
// en la imagen: esa búsqueda a veces falla con un QR correcto. La lectura con la cámara de un
// teléfono se prueba a mano.
class CodigoQrTest {

    private static String leer(boolean[][] modulos, int escala) throws Exception {
        int n = modulos.length;
        int lado = n * escala;
        int[] pixeles = new int[lado * lado];
        for (int y = 0; y < lado; y++) {
            for (int x = 0; x < lado; x++) {
                pixeles[y * lado + x] = modulos[y / escala][x / escala] ? 0xFF000000 : 0xFFFFFFFF;
            }
        }
        BinaryBitmap imagen = new BinaryBitmap(new HybridBinarizer(new RGBLuminanceSource(lado, lado, pixeles)));
        return new QRCodeReader().decode(imagen, Map.of(DecodeHintType.PURE_BARCODE, true)).getText();
    }

    @Test
    void elQrLlevaElEnlaceCompleto() throws Exception {
        String enlace = Totp.enlace("Gestor de inventario", "carlos_sosa", Totp.nuevaClave());
        boolean[][] modulos = CodigoQr.matriz(enlace);
        assertEquals(enlace, leer(modulos, 4));
    }

    @Test
    void esCuadradoYTieneMargenBlanco() {
        boolean[][] m = CodigoQr.matriz(Totp.enlace("Gestor de inventario", "un_usuario_largo_de_prueba",
                Totp.nuevaClave()));
        assertEquals(m.length, m[0].length);
        // ISO/IEC 18004: al menos 4 módulos en blanco alrededor
        for (int i = 0; i < m.length; i++) {
            for (int borde = 0; borde < 4; borde++) {
                assertFalse(m[borde][i]);
                assertFalse(m[i][borde]);
                assertFalse(m[m.length - 1 - borde][i]);
                assertFalse(m[i][m.length - 1 - borde]);
            }
        }
        // Con módulos de 4 px el QR entra en la pantalla (menos de 300 px)
        assertTrue(m.length * 4 < 300, "módulos: " + m.length);
    }
}
