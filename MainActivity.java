package com.wsc.auto;

import android.app.Activity;
import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Bundle;
import android.provider.Settings;
import android.text.InputType;
import android.widget.*;

public class MainActivity extends Activity {
    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        SharedPreferences p = getSharedPreferences("cfg", MODE_PRIVATE);
        LinearLayout l = new LinearLayout(this);
        l.setOrientation(LinearLayout.VERTICAL);
        l.setPadding(40, 80, 40, 40);

        TextView t = new TextView(this);
        t.setText("Quantas temporadas simular?");
        EditText n = new EditText(this);
        n.setInputType(InputType.TYPE_CLASS_NUMBER);
        n.setText(String.valueOf(p.getInt("meta", 10)));
        Button s = new Button(this);
        s.setText("Salvar e dar permissão");
        s.setOnClickListener(v -> {
            int meta = 10;
            try { meta = Integer.parseInt(n.getText().toString()); } catch (Exception e) { }
            p.edit().putInt("meta", meta).apply();
            Toast.makeText(this, "Ative o WSC Auto em Acessibilidade", Toast.LENGTH_LONG).show();
            startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS));
        });

        l.addView(t); l.addView(n); l.addView(s);
        ScrollView sv = new ScrollView(this);
        sv.addView(l);
        setContentView(sv);
    }
}
