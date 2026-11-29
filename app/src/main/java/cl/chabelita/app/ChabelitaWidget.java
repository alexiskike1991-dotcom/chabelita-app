package cl.chabelita.app;

import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.widget.RemoteViews;

/** Widget de la pantalla de inicio: muestra la última respuesta y al tocarlo Chabelita te escucha. */
public class ChabelitaWidget extends AppWidgetProvider {

    private static final String PREFS = "chabelita";
    private static final String CLAVE = "ultima";

    @Override
    public void onUpdate(Context ctx, AppWidgetManager mgr, int[] ids) {
        for (int id : ids) mgr.updateAppWidget(id, vistas(ctx));
    }

    static void guardarUltima(Context ctx, String texto) {
        if (texto == null) texto = "";
        texto = texto.trim();
        if (texto.length() > 180) texto = texto.substring(0, 177) + "…";
        SharedPreferences p = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        p.edit().putString(CLAVE, texto).apply();
        AppWidgetManager mgr = AppWidgetManager.getInstance(ctx);
        int[] ids = mgr.getAppWidgetIds(new ComponentName(ctx, ChabelitaWidget.class));
        for (int id : ids) mgr.updateAppWidget(id, vistas(ctx));
    }

    private static RemoteViews vistas(Context ctx) {
        RemoteViews v = new RemoteViews(ctx.getPackageName(), R.layout.widget);
        String t = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(CLAVE, "");
        v.setTextViewText(R.id.widget_texto, t.isEmpty() ? "Toca y háblame, jefe" : t);

        Intent hablar = new Intent(ctx, MainActivity.class);
        hablar.putExtra(MainActivity.EXTRA_ESCUCHAR, true);
        hablar.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        PendingIntent piHablar = PendingIntent.getActivity(ctx, 1, hablar,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);

        Intent abrir = new Intent(ctx, MainActivity.class);
        abrir.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        PendingIntent piAbrir = PendingIntent.getActivity(ctx, 2, abrir,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);

        v.setOnClickPendingIntent(R.id.widget_mic, piHablar);
        v.setOnClickPendingIntent(R.id.widget_cara, piHablar);
        v.setOnClickPendingIntent(R.id.widget_texto, piAbrir);
        return v;
    }
}
