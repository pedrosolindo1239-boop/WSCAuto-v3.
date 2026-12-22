package com.wsc.auto;

import android.accessibilityservice.AccessibilityService;
import android.accessibilityservice.GestureDescription;
import android.content.SharedPreferences;
import android.graphics.*;
import android.os.*;
import android.view.*;
import android.view.accessibility.*;
import android.widget.Button;
import com.google.mlkit.vision.common.InputImage;
import com.google.mlkit.vision.text.*;
import com.google.mlkit.vision.text.latin.TextRecognizerOptions;
import java.text.Normalizer;
import java.util.*;

public class BotService extends AccessibilityService {
    private final Handler h = new Handler(Looper.getMainLooper());
    private TextRecognizer ocr;
    private Button botao;
    private boolean ligado;
    private int feitas, sessao;
    private long ultimaTemporada;
    private String jogo;

    @Override protected void onServiceConnected() {
        ocr = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS);
        botao = new Button(this);
        botao.setText("▶");
        WindowManager.LayoutParams lp = new WindowManager.LayoutParams(-2, -2,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE, PixelFormat.TRANSLUCENT);
        lp.gravity = Gravity.BOTTOM | Gravity.START;
        lp.y = 0;
        botao.setOnClickListener(v -> { if (ligado) parar(); else iniciar(); });
        ((WindowManager) getSystemService(WINDOW_SERVICE)).addView(botao, lp);
    }

    private String appNaFrente() {
        AccessibilityNodeInfo raiz = getRootInActiveWindow();
        return raiz == null || raiz.getPackageName() == null ? "" : raiz.getPackageName().toString();
    }

    private void iniciar() {
        jogo = appNaFrente();           // toque no ▶ com o WSC aberto
        ligado = true; feitas = 0; ultimaTemporada = 0; semana = "";
        botao.setText("■ 0");
        ciclo(++sessao);
    }

    private void parar() {
        ligado = false; sessao++;
        botao.setText("▶");
    }

    private void depois(int s) { h.postDelayed(() -> ciclo(s), 900); }

    private void ciclo(int s) {
        if (!ligado || s != sessao) return;
        if (!appNaFrente().equals(jogo)) { depois(s); return; }
        takeScreenshot(Display.DEFAULT_DISPLAY, getMainExecutor(), new TakeScreenshotCallback() {
            public void onSuccess(ScreenshotResult res) {
                Bitmap hw = Bitmap.wrapHardwareBuffer(res.getHardwareBuffer(), res.getColorSpace());
                Bitmap bmp = hw.copy(Bitmap.Config.ARGB_8888, false);
                res.getHardwareBuffer().close();
                ocr.process(InputImage.fromBitmap(bmp, 0))
                   .addOnSuccessListener(t -> { if (ligado && s == sessao) decidir(t, bmp); })
                   .addOnCompleteListener(x -> depois(s));
            }
            public void onFailure(int erro) { depois(s); }
        });
    }

    private static String limpa(String s) {
        return Normalizer.normalize(s, Normalizer.Form.NFD).replaceAll("\\p{M}", "").toLowerCase(Locale.ROOT);
    }

    private String semana = "";

    private void decidir(Text texto, Bitmap bmp) {
        String tela = limpa(texto.getText());
        int w = bmp.getWidth(), h0 = bmp.getHeight();

        // 1. Qualquer pop-up: um botao = confirma; dois botoes = X (recusa)
        Point[] botoes = popup(bmp);
        if (botoes != null) {
            Point ok = botoes[0], x = botoes[1];
            boolean gasto = tela.contains("comprar") || tela.contains("r$") || tela.contains("bux");
            if (tela.contains("rejeitar as") && ok != null) tocar(ok.x, ok.y);
            else if (x != null) tocar(x.x, x.y);
            else if (ok != null && !gasto) tocar(ok.x, ok.y);
            return;
        }
        // Partida: duas setas no canto inferior direito
        if (tela.contains("posse de bola") || tela.contains("jogadas de ataque")
                || tela.contains("final da partida")) {
            tocar(w * 1530 / 1640, h0 * 662 / 720);
            return;
        }
        // 2. Propostas: sempre ficar no time
        if (tela.contains("times interessados")) { tocarTexto(texto, "continuar no meu", h0); return; }
        // 3. Premios (Bola/Chuteira de Ouro): 3 toques
        if (tela.contains("de ouro") && !tela.contains("continuar")) {
            for (int i = 0; i < 3; i++) h.postDelayed(() -> { if (ligado) tocar(w / 2, h0 * 3 / 4); }, i * 300);
            return;
        }
        // 4. Fim de temporada: conta e para na meta
        if (tela.contains("fim da temporada")
                && !contar(getSharedPreferences("cfg", MODE_PRIVATE).getInt("meta", 10))) return;
        // 5. Escalacao: voltar
        if (tela.contains("suplentes") && tocarTexto(texto, "voltar", h0)) return;
        // 6. Sempre escolher simular / pular
        if (tocarTexto(texto, "simular", h0) || tocarTexto(texto, "pular", h0)) return;
        // 7. Tela inicial: uma vez por semana, toca nas setinhas da Gestao do Time
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("semana (\\d+)").matcher(tela);
        if (tela.contains("proximo jogo") && m.find() && !m.group(1).equals(semana)) {
            Rect g = achar(texto, "gestao do time");
            if (g != null) {
                semana = m.group(1);
                tocar(g.centerX() + (int) (h0 * 0.615), g.centerY() + (int) (h0 * 0.256));
                return;
            }
        }
        // 8. CONTINUAR (somente o botao do topo)
        Rect c = achar(texto, "continuar");
        if (c != null && c.centerY() < h0 / 5) tocar(c.centerX(), c.centerY());
    }

    private Rect achar(Text texto, String alvo) {
        for (Text.TextBlock b : texto.getTextBlocks())
            for (Text.Line l : b.getLines())
                if (limpa(l.getText()).contains(alvo)) return l.getBoundingBox();
        return null;
    }

    private boolean tocarTexto(Text texto, String alvo, int altura) {
        Rect r = achar(texto, alvo);
        if (r == null) return false;
        tocar(r.centerX(), r.centerY());
        return true;
    }

    // Pop-up = centro da tela quase todo claro; retorna {botao azul, botao cinza}
    private Point[] popup(Bitmap b) {
        int w = b.getWidth(), a = b.getHeight(), claros = 0, total = 0, n = 0, m = 0;
        long sx = 0, sy = 0, cx = 0, cy = 0;
        for (int y = a * 40 / 100; y < a * 75 / 100; y += 4)
            for (int x = w * 35 / 100; x < w * 65 / 100; x += 4) {
                int p = b.getPixel(x, y), r = Color.red(p), g = Color.green(p), z = Color.blue(p);
                total++;
                if (r > 190 && g > 190 && z > 190) claros++;
                else if (r < 80 && g < 95 && z > 95 && z - r > 40) { sx += x; sy += y; n++; }
                else if (r >= 70 && r <= 130 && g >= 75 && g <= 135 && z - r >= 18 && z - r <= 45) { cx += x; cy += y; m++; }
            }
        if (claros * 2 <= total) return null;
        return new Point[] {
            n > 60 ? new Point((int) (sx / n), (int) (sy / n)) : null,
            m > 110 ? new Point((int) (cx / m), (int) (cy / m)) : null };
    }

    // Retorna false quando a meta foi atingida
    private boolean contar(int meta) {
        long agora = SystemClock.elapsedRealtime();
        if (ultimaTemporada != 0 && agora - ultimaTemporada < 60000) return true;
        if (feitas >= meta) { parar(); botao.setText("✓ " + meta); return false; }
        ultimaTemporada = agora;
        botao.setText("■ " + (++feitas));
        return true;
    }

    private void tocar(int x, int y) {
        Path c = new Path();
        c.moveTo(x, y);
        dispatchGesture(new GestureDescription.Builder()
            .addStroke(new GestureDescription.StrokeDescription(c, 0, 80)).build(), null, null);
    }

    @Override public void onAccessibilityEvent(AccessibilityEvent e) { }
    @Override public void onInterrupt() { parar(); }
}
