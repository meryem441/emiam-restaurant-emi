package ma.emi.emiam.service;

import java.io.ByteArrayOutputStream;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** Générateur PDF minimal (texte et traits, polices Helvetica), sans bibliothèque externe : reçus (F22) et exports (F31). */
public final class PdfWriter {
    private static final Charset CP1252 = Charset.forName("windows-1252");
    private final float w, h;
    private final List<ByteArrayOutputStream> pages = new ArrayList<>();
    private ByteArrayOutputStream cur;

    public PdfWriter(float largeur, float hauteur) {
        this.w = largeur;
        this.h = hauteur;
        nouvellePage();
    }

    public float hauteur() { return h; }

    public void nouvellePage() {
        cur = new ByteArrayOutputStream();
        pages.add(cur);
    }

    private void ecrire(String s) {
        cur.writeBytes(s.getBytes(StandardCharsets.ISO_8859_1));
    }

    public void texte(float x, float y, float taille, boolean gras, String texte) {
        ecrire(String.format(Locale.ROOT, "BT /%s %.1f Tf %.2f %.2f Td (", gras ? "F2" : "F1", taille, x, y));
        byte[] b = texte.replace('\u2212', '-').getBytes(CP1252);
        for (byte x1 : b) {
            if (x1 == '(' || x1 == ')' || x1 == '\\') cur.write('\\');
            cur.write(x1);
        }
        ecrire(") Tj ET\n");
    }

    public void ligne(float x1, float y1, float x2, float y2) {
        ecrire(String.format(Locale.ROOT, "0.5 w %.2f %.2f m %.2f %.2f l S\n", x1, y1, x2, y2));
    }

    public byte[] build() {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        List<Integer> off = new ArrayList<>();
        int n = pages.size();
        out.writeBytes("%PDF-1.4\n".getBytes(StandardCharsets.ISO_8859_1));
        StringBuilder kids = new StringBuilder();
        for (int i = 0; i < n; i++) kids.append(6 + 2 * i).append(" 0 R ");
        objet(out, off, "<< /Type /Catalog /Pages 2 0 R >>");                                   // 1
        objet(out, off, "<< /Type /Pages /Kids [" + kids + "] /Count " + n + " >>");            // 2
        objet(out, off, "<< /Type /Font /Subtype /Type1 /BaseFont /Helvetica /Encoding /WinAnsiEncoding >>");        // 3
        objet(out, off, "<< /Type /Font /Subtype /Type1 /BaseFont /Helvetica-Bold /Encoding /WinAnsiEncoding >>");   // 4
        for (int i = 0; i < n; i++) {
            byte[] contenu = pages.get(i).toByteArray();
            off.add(out.size());
            out.writeBytes(((5 + 2 * i) + " 0 obj\n<< /Length " + contenu.length + " >>\nstream\n").getBytes(StandardCharsets.ISO_8859_1));
            out.writeBytes(contenu);
            out.writeBytes("\nendstream\nendobj\n".getBytes(StandardCharsets.ISO_8859_1));
            objet(out, off, String.format(Locale.ROOT, "<< /Type /Page /Parent 2 0 R /MediaBox [0 0 %.0f %.0f] "
                + "/Resources << /Font << /F1 3 0 R /F2 4 0 R >> >> /Contents %d 0 R >>", w, h, 5 + 2 * i));
        }
        int xref = out.size();
        out.writeBytes(("xref\n0 " + (off.size() + 1) + "\n0000000000 65535 f \n").getBytes(StandardCharsets.ISO_8859_1));
        for (int o : off) out.writeBytes(String.format("%010d 00000 n \n", o).getBytes(StandardCharsets.ISO_8859_1));
        out.writeBytes(("trailer\n<< /Size " + (off.size() + 1) + " /Root 1 0 R >>\nstartxref\n" + xref + "\n%%EOF\n").getBytes(StandardCharsets.ISO_8859_1));
        return out.toByteArray();
    }

    private static void objet(ByteArrayOutputStream out, List<Integer> off, String corps) {
        off.add(out.size());
        out.writeBytes(((off.size()) + " 0 obj\n" + corps + "\nendobj\n").getBytes(StandardCharsets.ISO_8859_1));
    }
}
