package cl.chabelita.app;

import android.Manifest;
import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Bundle;
import android.speech.RecognitionListener;
import android.speech.RecognizerIntent;
import android.speech.SpeechRecognizer;
import android.speech.tts.TextToSpeech;
import android.speech.tts.UtteranceProgressListener;
import android.webkit.JavascriptInterface;
import android.webkit.PermissionRequest;
import android.webkit.ValueCallback;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;

import androidx.webkit.WebViewAssetLoader;

import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Locale;

/**
 * Chabelita: la app web (assets/index.html) dentro de una ventana propia,
 * con micrófono y voz nativos de Android y un widget en la pantalla de inicio.
 */
public class MainActivity extends Activity {

    static final String EXTRA_ESCUCHAR = "escuchar";
    private static final String ORIGEN = "https://appassets.androidplatform.net";
    private static final int PEDIR_MIC = 7;
    private static final int ELEGIR_FOTO = 8;

    private WebView web;
    private boolean paginaLista = false;
    private boolean escucharAlCargar = false;

    // Micrófono
    private SpeechRecognizer oido;
    private String sesionOido = null;
    private String pendienteLang = null, pendienteId = null;

    // Voz
    private TextToSpeech voz;
    private boolean vozLista = false;

    // Fotos
    private ValueCallback<Uri[]> alElegirFoto;

    @Override
    protected void onCreate(Bundle guardado) {
        super.onCreate(guardado);
        escucharAlCargar = getIntent() != null && getIntent().getBooleanExtra(EXTRA_ESCUCHAR, false);

        final WebViewAssetLoader cargador = new WebViewAssetLoader.Builder()
                .addPathHandler("/assets/", new WebViewAssetLoader.AssetsPathHandler(this))
                .build();

        web = new WebView(this);
        web.setBackgroundColor(0xFF050B1F);
        setContentView(web);

        WebSettings s = web.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        s.setMediaPlaybackRequiresUserGesture(false);
        s.setAllowFileAccess(false);
        s.setAllowContentAccess(false);

        web.addJavascriptInterface(new Puente(), "ChabelitaNativa");

        web.setWebViewClient(new WebViewClient() {
            @Override
            public WebResourceResponse shouldInterceptRequest(WebView v, WebResourceRequest r) {
                return cargador.shouldInterceptRequest(r.getUrl());
            }

            @Override
            public boolean shouldOverrideUrlLoading(WebView v, WebResourceRequest r) {
                Uri u = r.getUrl();
                if (u.toString().startsWith(ORIGEN)) return false;
                try {
                    startActivity(new Intent(Intent.ACTION_VIEW, u));
                } catch (ActivityNotFoundException ignorado) { }
                return true;
            }

            @Override
            public void onPageFinished(WebView v, String url) {
                paginaLista = true;
                if (escucharAlCargar) {
                    escucharAlCargar = false;
                    pedirEscuchar();
                }
            }
        });

        web.setWebChromeClient(new WebChromeClient() {
            @Override
            public boolean onShowFileChooser(WebView v, ValueCallback<Uri[]> cb, FileChooserParams p) {
                if (alElegirFoto != null) alElegirFoto.onReceiveValue(null);
                alElegirFoto = cb;
                Intent i = new Intent(Intent.ACTION_GET_CONTENT);
                i.addCategory(Intent.CATEGORY_OPENABLE);
                i.setType("image/*");
                try {
                    startActivityForResult(Intent.createChooser(i, "Elige una foto"), ELEGIR_FOTO);
                } catch (ActivityNotFoundException e) {
                    alElegirFoto = null;
                    return false;
                }
                return true;
            }

            @Override
            public void onPermissionRequest(PermissionRequest req) {
                req.deny();
            }
        });

        voz = new TextToSpeech(this, estado -> {
            if (estado != TextToSpeech.SUCCESS) return;
            int r = voz.setLanguage(new Locale("es", "CL"));
            if (r == TextToSpeech.LANG_MISSING_DATA || r == TextToSpeech.LANG_NOT_SUPPORTED) {
                r = voz.setLanguage(new Locale("es", "US"));
            }
            if (r == TextToSpeech.LANG_MISSING_DATA || r == TextToSpeech.LANG_NOT_SUPPORTED) {
                voz.setLanguage(new Locale("es"));
            }
            voz.setPitch(1.1f);
            voz.setSpeechRate(1.05f);
            voz.setOnUtteranceProgressListener(new UtteranceProgressListener() {
                @Override public void onStart(String id) { }
                @Override public void onDone(String id) { avisarHablo(id); }
                @Override public void onError(String id) { avisarHablo(id); }
                @Override public void onStop(String id, boolean interrumpido) { avisarHablo(id); }
            });
            vozLista = true;
        });

        web.loadUrl(ORIGEN + "/assets/index.html");
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        if (intent != null && intent.getBooleanExtra(EXTRA_ESCUCHAR, false)) {
            if (paginaLista) pedirEscuchar(); else escucharAlCargar = true;
        }
    }

    private void pedirEscuchar() {
        web.postDelayed(() -> web.evaluateJavascript(
                "window.__chabeEscuchar && window.__chabeEscuchar()", null), 400);
    }

    @Override
    public void onBackPressed() {
        moveTaskToBack(true);
    }

    @Override
    protected void onPause() {
        super.onPause();
        pararOido(true);
        if (web != null) {
            web.evaluateJavascript("window.__chabePausa && window.__chabePausa(true)", null);
            web.onPause();
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (web != null) {
            web.onResume();
            web.evaluateJavascript("window.__chabePausa && window.__chabePausa(false)", null);
        }
    }

    @Override
    protected void onDestroy() {
        pararOido(false);
        if (voz != null) voz.shutdown();
        if (web != null) web.destroy();
        super.onDestroy();
    }

    @Override
    protected void onActivityResult(int codigo, int resultado, Intent datos) {
        super.onActivityResult(codigo, resultado, datos);
        if (codigo != ELEGIR_FOTO || alElegirFoto == null) return;
        Uri[] r = null;
        if (resultado == RESULT_OK && datos != null && datos.getData() != null) r = new Uri[]{datos.getData()};
        alElegirFoto.onReceiveValue(r);
        alElegirFoto = null;
    }

    // ---------- Avisos hacia la página ----------
    private void js(String codigo) {
        runOnUiThread(() -> { if (web != null) web.evaluateJavascript(codigo, null); });
    }

    private void avisarOido(String id, String tipo, String texto, boolean fin) {
        js("window.__chabeSR && window.__chabeSR(" + JSONObject.quote(id) + "," + JSONObject.quote(tipo) + ","
                + JSONObject.quote(texto == null ? "" : texto) + "," + fin + ")");
    }

    private void avisarHablo(String id) {
        js("window.__chabeHablo && window.__chabeHablo(" + JSONObject.quote(id) + ")");
    }

    // ---------- Micrófono nativo ----------
    private void empezarOido(String lang, String id) {
        pararOido(true);
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            pendienteLang = lang;
            pendienteId = id;
            requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO}, PEDIR_MIC);
            return;
        }
        if (!SpeechRecognizer.isRecognitionAvailable(this)) {
            avisarOido(id, "error", "service-not-allowed", false);
            avisarOido(id, "end", "", false);
            return;
        }
        sesionOido = id;
        oido = SpeechRecognizer.createSpeechRecognizer(this);
        final String miId = id;
        oido.setRecognitionListener(new RecognitionListener() {
            boolean terminado = false;

            void terminar() {
                if (terminado) return;
                terminado = true;
                if (miId.equals(sesionOido)) {
                    sesionOido = null;
                    if (oido != null) { oido.destroy(); oido = null; }
                }
                avisarOido(miId, "end", "", false);
            }

            String primero(Bundle b) {
                if (b == null) return "";
                ArrayList<String> l = b.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION);
                return (l == null || l.isEmpty()) ? "" : l.get(0);
            }

            @Override public void onReadyForSpeech(Bundle p) { avisarOido(miId, "start", "", false); }
            @Override public void onBeginningOfSpeech() { }
            @Override public void onRmsChanged(float db) { }
            @Override public void onBufferReceived(byte[] b) { }
            @Override public void onEndOfSpeech() { }
            @Override public void onEvent(int t, Bundle p) { }

            @Override public void onPartialResults(Bundle b) {
                String t = primero(b);
                if (!t.isEmpty()) avisarOido(miId, "result", t, false);
            }

            @Override public void onResults(Bundle b) {
                String t = primero(b);
                if (!t.isEmpty()) avisarOido(miId, "result", t, true);
                terminar();
            }

            @Override public void onError(int e) {
                String cual = e == SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS ? "not-allowed"
                        : (e == SpeechRecognizer.ERROR_NO_MATCH || e == SpeechRecognizer.ERROR_SPEECH_TIMEOUT) ? "no-speech"
                        : (e == SpeechRecognizer.ERROR_NETWORK || e == SpeechRecognizer.ERROR_NETWORK_TIMEOUT) ? "network"
                        : "aborted";
                avisarOido(miId, "error", cual, false);
                terminar();
            }
        });
        Intent i = new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH);
        i.putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM);
        i.putExtra(RecognizerIntent.EXTRA_LANGUAGE, lang == null || lang.isEmpty() ? "es-CL" : lang);
        i.putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true);
        i.putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1);
        try {
            oido.startListening(i);
        } catch (Exception ex) {
            avisarOido(id, "error", "aborted", false);
            sesionOido = null;
            if (oido != null) { oido.destroy(); oido = null; }
            avisarOido(id, "end", "", false);
        }
    }

    private void pararOido(boolean avisar) {
        String id = sesionOido;
        sesionOido = null;
        if (oido != null) {
            try { oido.cancel(); } catch (Exception ignorado) { }
            oido.destroy();
            oido = null;
        }
        if (avisar && id != null) avisarOido(id, "end", "", false);
    }

    @Override
    public void onRequestPermissionsResult(int codigo, String[] permisos, int[] resultados) {
        super.onRequestPermissionsResult(codigo, permisos, resultados);
        if (codigo != PEDIR_MIC || pendienteId == null) return;
        String lang = pendienteLang, id = pendienteId;
        pendienteLang = null;
        pendienteId = null;
        if (resultados.length > 0 && resultados[0] == PackageManager.PERMISSION_GRANTED) {
            empezarOido(lang, id);
        } else {
            avisarOido(id, "error", "not-allowed", false);
            avisarOido(id, "end", "", false);
        }
    }

    // ---------- Lo que la página puede pedirle al teléfono ----------
    class Puente {
        @JavascriptInterface
        public void escuchar(String lang, String id) {
            runOnUiThread(() -> empezarOido(lang, id));
        }

        @JavascriptInterface
        public void parar() {
            runOnUiThread(() -> pararOido(true));
        }

        @JavascriptInterface
        public boolean hablar(String texto, String id) {
            if (!vozLista || voz == null) { avisarHablo(id); return false; }
            Bundle b = new Bundle();
            voz.speak(texto, TextToSpeech.QUEUE_FLUSH, b, id);
            return true;
        }

        @JavascriptInterface
        public void callar() {
            if (voz != null) voz.stop();
        }

        @JavascriptInterface
        public void ultima(String texto) {
            ChabelitaWidget.guardarUltima(MainActivity.this, texto);
        }
    }
}
