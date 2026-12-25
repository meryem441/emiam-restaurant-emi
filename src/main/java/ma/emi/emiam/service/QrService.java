package ma.emi.emiam.service;

import com.google.zxing.BarcodeFormat;
import com.google.zxing.EncodeHintType;
import com.google.zxing.WriterException;
import com.google.zxing.common.BitMatrix;
import com.google.zxing.qrcode.QRCodeWriter;
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel;

import java.util.Map;

/** Génère le QR code d'une réservation (bibliothèque ZXing). Le QR contient l'adresse de contrôle avec le code aléatoire de la réservation. */
public final class QrService {
    private QrService() {}

    public static String urlControle(String code) {
        return EmailService.baseUrl() + "/regisseur/controle?code=" + code;
    }

    /** Image SVG nette (aucun fichier, générée à la demande). */
    public static String svg(String contenu) {
        try {
            BitMatrix m = new QRCodeWriter().encode(contenu, BarcodeFormat.QR_CODE, 0, 0,
                Map.of(EncodeHintType.ERROR_CORRECTION, ErrorCorrectionLevel.M, EncodeHintType.MARGIN, 0, EncodeHintType.CHARACTER_SET, "UTF-8"));
            int n = m.getWidth(), marge = 4, total = n + 2 * marge;
            StringBuilder sb = new StringBuilder("<svg xmlns=\"http://www.w3.org/2000/svg\" viewBox=\"0 0 " + total + " " + total + "\" shape-rendering=\"crispEdges\">"
                + "<rect width=\"" + total + "\" height=\"" + total + "\" fill=\"#fff\"/><path fill=\"#000\" d=\"");
            for (int y = 0; y < n; y++)
                for (int x = 0; x < n; x++)
                    if (m.get(x, y)) sb.append("M").append(x + marge).append(' ').append(y + marge).append("h1v1h-1z");
            return sb.append("\"/></svg>").toString();
        } catch (WriterException e) {
            throw new IllegalStateException("QR code impossible : " + e.getMessage(), e);
        }
    }
}
