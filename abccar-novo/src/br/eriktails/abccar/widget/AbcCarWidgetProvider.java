package br.eriktails.abccar.widget;

import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.Context;
import android.content.Intent;
import android.widget.RemoteViews;

import br.eriktails.abccar.R;
import br.eriktails.abccar.core.Command;

/**
 * Home-screen widget with four direct commands: recall memories 1..3 and
 * full down. Each button targets the non-exported {@link WidgetCommandReceiver}
 * through an explicit PendingIntent, so other apps cannot trigger commands.
 */
public class AbcCarWidgetProvider extends AppWidgetProvider {

    private static final int REQ_MEMORY_ONE = 101;
    private static final int REQ_MEMORY_TWO = 102;
    private static final int REQ_MEMORY_THREE = 103;
    private static final int REQ_FULL_DOWN = 104;

    @Override
    public void onUpdate(Context context, AppWidgetManager appWidgetManager, int[] appWidgetIds) {
        if (context == null || appWidgetManager == null || appWidgetIds == null) return;
        for (int appWidgetId : appWidgetIds) {
            appWidgetManager.updateAppWidget(appWidgetId, buildViews(context));
        }
    }

    private static RemoteViews buildViews(Context context) {
        RemoteViews views = new RemoteViews(context.getPackageName(), R.layout.widget_abccar);
        bind(views, context, R.id.widget_mem1, Command.MEMORY_ONE, REQ_MEMORY_ONE);
        bind(views, context, R.id.widget_mem2, Command.MEMORY_TWO, REQ_MEMORY_TWO);
        bind(views, context, R.id.widget_mem3, Command.MEMORY_THREE, REQ_MEMORY_THREE);
        bind(views, context, R.id.widget_full_down, Command.FULL_DOWN, REQ_FULL_DOWN);
        return views;
    }

    private static void bind(RemoteViews views, Context context, int viewId, Command command, int requestCode) {
        Intent intent = new Intent(context, WidgetCommandReceiver.class);
        intent.setAction(WidgetCommandReceiver.ACTION_COMMAND);
        intent.putExtra(WidgetCommandReceiver.EXTRA_COMMAND, command.name());
        int flags = PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE;
        PendingIntent pendingIntent = PendingIntent.getBroadcast(context, requestCode, intent, flags);
        views.setOnClickPendingIntent(viewId, pendingIntent);
    }
}
