package it.ortix.ponte.finto;

import android.app.Activity;
import android.os.Bundle;
import android.widget.TextView;

/** Mostra che cosa ha ricevuto e, con l'extra «modo», cambia il comportamento del ponte finto. */
public class Finta extends Activity {
    @Override protected void onCreate(Bundle stato) {
        super.onCreate(stato);
        String modo = getIntent().getStringExtra("modo");
        if (modo != null) getSharedPreferences("finto", 0).edit().putString("modo", modo).commit();
        TextView testo = new TextView(this);
        testo.setPadding(48, 160, 48, 48);
        testo.setTextSize(18);
        String ricevuto = getIntent().getData() == null ? "niente" : getIntent().getData().getScheme() + " (" + getIntent().getType() + ")";
        testo.setText("Ponte finto per le prove di Ortix Moto\nModo: " + PonteFinto.modo(this) + "\nRicevuto: " + ricevuto);
        setContentView(testo);
    }
}
