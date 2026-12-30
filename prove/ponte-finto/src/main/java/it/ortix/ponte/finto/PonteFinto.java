package it.ortix.ponte.finto;

import android.content.ContentProvider;
import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.database.MatrixCursor;
import android.net.Uri;
import android.os.ParcelFileDescriptor;
import java.io.File;
import java.io.FileNotFoundException;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.util.List;

/**
 * Ponte finto per le prove di Ortix Moto. Segue docs/ponte-mappe.md ma non controlla chi chiama.
 * Modi (scelti con l'attività Finta): normale, vuoto (nessuna regione), nuovo (contratto 2),
 * rifiuta (SecurityException), lontano (una regione che non tocca il giro), rovinato (archivio non valido),
 * senzastrada (come una Ortix Mappe che non conosce ancora gli elementi della strada).
 */
public class PonteFinto extends ContentProvider {
    static String modo(Context c) { return c.getSharedPreferences("finto", 0).getString("modo", "normale"); }

    @Override public boolean onCreate() { return true; }

    @Override public Cursor query(Uri uri, String[] p, String s, String[] a, String o) {
        String modo = modo(getContext());
        if (modo.equals("rifiuta")) throw new SecurityException("chiamante non in elenco (prova)");
        List<String> pezzi = uri.getPathSegments();
        if (pezzi.size() == 1 && pezzi.get(0).equals("stato")) {
            MatrixCursor c = new MatrixCursor(new String[] {"versione", "app", "caratteri", "simboli", "attribuzione"});
            c.addRow(new Object[] {modo.equals("nuovo") ? 2 : 1, "finta", 0, 0, "Mappa inventata per le prove"});
            return c;
        }
        if (pezzi.size() == 1 && pezzi.get(0).equals("regioni")) {
            MatrixCursor c = new MatrixCursor(new String[] {"id", "nome", "sud", "ovest", "nord", "est", "zoom_min", "zoom_max", "mondo", "byte", "modificata"});
            if (modo.equals("lontano")) c.addRow(new Object[] {"finta", "Regione lontana", 10.0, 10.0, 11.0, 11.0, 0, 14, 0, 38837L, 0L});
            else if (!modo.equals("vuoto")) c.addRow(new Object[] {"finta", "Regione inventata", 45.04, 9.14, 45.20, 9.36, 0, 14, 0, 38837L, 0L});
            return c;
        }
        // Elementi della strada: due autovelox inventati sulla provinciale finta, più un semaforo da ignorare.
        if (pezzi.size() == 1 && pezzi.get(0).equals("strada")) {
            if (modo.equals("senzastrada")) throw new IllegalArgumentException("indirizzo sconosciuto");
            MatrixCursor c = new MatrixCursor(new String[] {"id", "sud", "ovest", "nord", "est", "byte", "modificata"});
            if (!modo.equals("vuoto")) c.addRow(new Object[] {"finta", 45.04, 9.14, 45.20, 9.36, (long) strada().length, 1L});
            return c;
        }
        return null;
    }

    static byte[] strada() {
        String righe = "45.08949\t9.20600\tC\n45.08681\t9.29400\tC\t80\n45.09000\t9.25000\tS\n";
        java.io.ByteArrayOutputStream fuori = new java.io.ByteArrayOutputStream();
        try (java.util.zip.GZIPOutputStream gz = new java.util.zip.GZIPOutputStream(fuori)) {
            gz.write(righe.getBytes(java.nio.charset.StandardCharsets.UTF_8));
        } catch (java.io.IOException e) {
            throw new IllegalStateException(e);
        }
        return fuori.toByteArray();
    }

    @Override public ParcelFileDescriptor openFile(Uri uri, String mode) throws FileNotFoundException {
        String modo = modo(getContext());
        if (modo.equals("rifiuta")) throw new SecurityException("chiamante non in elenco (prova)");
        if (!"r".equals(mode)) throw new FileNotFoundException("sola lettura");
        String percorso = uri.getPath();
        if ("/strada/finta".equals(percorso)) {
            File copia = new File(getContext().getCacheDir(), "strada.bin");
            try (FileOutputStream out = new FileOutputStream(copia)) {
                out.write(strada());
            } catch (java.io.IOException e) {
                throw new FileNotFoundException(e.getMessage());
            }
            return ParcelFileDescriptor.open(copia, ParcelFileDescriptor.MODE_READ_ONLY);
        }
        String bene;
        if ("/regioni/finta".equals(percorso)) bene = modo.equals("rovinato") ? "stile.json" : "finta.pmtiles";
        else if ("/stile".equals(percorso)) bene = "stile.json";
        else throw new FileNotFoundException(percorso);
        File copia = new File(getContext().getCacheDir(), bene);
        try (InputStream in = getContext().getAssets().open(bene); FileOutputStream out = new FileOutputStream(copia)) {
            byte[] pezzo = new byte[8192];
            for (int n; (n = in.read(pezzo)) > 0; ) out.write(pezzo, 0, n);
        } catch (java.io.IOException e) {
            throw new FileNotFoundException(e.getMessage());
        }
        return ParcelFileDescriptor.open(copia, ParcelFileDescriptor.MODE_READ_ONLY);
    }

    @Override public String getType(Uri uri) { return null; }
    @Override public Uri insert(Uri uri, ContentValues v) { throw new UnsupportedOperationException("sola lettura"); }
    @Override public int delete(Uri uri, String s, String[] a) { throw new UnsupportedOperationException("sola lettura"); }
    @Override public int update(Uri uri, ContentValues v, String s, String[] a) { throw new UnsupportedOperationException("sola lettura"); }
}
