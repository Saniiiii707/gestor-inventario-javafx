package com.inventario.util;

import com.google.zxing.BarcodeFormat;
import com.google.zxing.EncodeHintType;
import com.google.zxing.WriterException;
import com.google.zxing.common.BitMatrix;
import com.google.zxing.qrcode.QRCodeWriter;
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel;
import java.util.Map;

// Código QR del enlace otpauth:// para activar el doble factor (paso 6), con ZXing core 3.5.4
// (evaluada por el auditor: Apache 2.0, sin dependencias, sin vulnerabilidades conocidas).
// Devuelve solo la matriz de módulos: la vista la dibuja en memoria. Nunca se guarda como
// imagen en disco, porque el QR lleva adentro la clave secreta.
public final class CodigoQr {

    // ISO/IEC 18004: la zona en blanco alrededor del QR debe medir al menos 4 módulos
    private static final int MARGEN = 4;

    private CodigoQr() { }

    // true = módulo negro. Incluye el margen blanco.
    public static boolean[][] matriz(String texto) {
        try {
            // Corrección de errores M (15 %): la habitual para leerlo desde una pantalla
            BitMatrix m = new QRCodeWriter().encode(texto, BarcodeFormat.QR_CODE, 0, 0,
                    Map.of(EncodeHintType.ERROR_CORRECTION, ErrorCorrectionLevel.M,
                           EncodeHintType.MARGIN, MARGEN));
            boolean[][] modulos = new boolean[m.getHeight()][m.getWidth()];
            for (int y = 0; y < m.getHeight(); y++) {
                for (int x = 0; x < m.getWidth(); x++) {
                    modulos[y][x] = m.get(x, y);
                }
            }
            return modulos;
        } catch (WriterException e) {
            // Solo pasa si el texto no entra en un QR (el enlace mide unos 150 caracteres)
            throw new IllegalStateException("No se pudo generar el código QR", e);
        }
    }
}
