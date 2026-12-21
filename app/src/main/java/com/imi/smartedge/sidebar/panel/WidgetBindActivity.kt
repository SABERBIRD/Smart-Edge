package com.imi.smartedge.sidebar.panel

import android.app.Activity
import android.appwidget.AppWidgetHost
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProviderInfo
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.os.ResultReceiver
import android.widget.Toast

/** Owns a single allocation until it is committed or the picker/configuration is cancelled. */
class WidgetBindActivity : Activity() {
    private val host by lazy { AppWidgetHost(this, PANEL_HOST_ID) }
    private val manager by lazy { AppWidgetManager.getInstance(this) }
    private var id = AppWidgetManager.INVALID_APPWIDGET_ID

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        if (state != null) {
            id = state.getInt("id", AppWidgetManager.INVALID_APPWIDGET_ID)
            return
        }
        id = intent.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, AppWidgetManager.INVALID_APPWIDGET_ID)
        runCatching {
            if (manager.getAppWidgetInfo(id) != null) configure()
            else startActivityForResult(Intent(AppWidgetManager.ACTION_APPWIDGET_BIND)
                .putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id)
                .putExtra(AppWidgetManager.EXTRA_APPWIDGET_PROVIDER,
                    intent.getParcelableExtra<android.content.ComponentName>("provider")), BIND)
        }.onFailure { cancel() }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        outState.putInt("id", id)
        super.onSaveInstanceState(outState)
    }

    override fun onActivityResult(request: Int, result: Int, data: Intent?) {
        super.onActivityResult(request, result, data)
        if (result != RESULT_OK || manager.getAppWidgetInfo(id) == null) {
            cancel()
            return
        }
        runCatching {
            if (request == CONFIGURE) commit() else configure()
        }.onFailure { cancel() }
    }

    private fun configure() {
        val info = manager.getAppWidgetInfo(id) ?: return cancel()
        if (info.configure != null) host.startAppWidgetConfigureActivityForResult(this, id, 0, CONFIGURE, null)
        else commit()
    }

    private fun commit() {
        val info = manager.getAppWidgetInfo(id) ?: return cancel()
        if (!save(this, id, info)) return cancel()
        complete(id)
    }

    private fun cancel() {
        if (id != AppWidgetManager.INVALID_APPWIDGET_ID) {
            host.deleteAppWidgetId(id)
        }
        complete(AppWidgetManager.INVALID_APPWIDGET_ID)
    }

    @Suppress("DEPRECATION")
    private fun complete(result: Int) {
        id = AppWidgetManager.INVALID_APPWIDGET_ID
        intent.getParcelableExtra<ResultReceiver>("receiver")?.send(result, null)
        finish()
    }

    override fun onDestroy() {
        if (isFinishing && id != AppWidgetManager.INVALID_APPWIDGET_ID) host.deleteAppWidgetId(id)
        super.onDestroy()
    }

    companion object {
        private const val BIND = 2
        private const val CONFIGURE = 3

        private fun save(context: Context, id: Int, info: AppWidgetProviderInfo): Boolean {
            if (PanelGridStore(context).addWidget(id, info)) return true
            Toast.makeText(context, R.string.grid_no_widget_space, Toast.LENGTH_SHORT).show()
            return false
        }

        // Only hand ownership of the ID to an activity when Android needs user input.
        fun add(context: Context, host: AppWidgetHost, info: AppWidgetProviderInfo, receiver: ResultReceiver): Boolean {
            val id = host.allocateAppWidgetId()
            try {
                val bound = AppWidgetManager.getInstance(context).bindAppWidgetIdIfAllowed(id, info.provider)
                if (bound && info.configure == null) {
                    if (save(context, id, info)) receiver.send(id, null)
                    else host.deleteAppWidgetId(id)
                    return false
                }
                context.startActivity(Intent(context, WidgetBindActivity::class.java)
                    .putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id)
                    .putExtra("provider", info.provider)
                    .putExtra("receiver", receiver)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_MULTIPLE_TASK))
                return true
            } catch (e: RuntimeException) {
                host.deleteAppWidgetId(id)
                android.util.Log.w("WidgetBind", "Could not add widget", e)
                return false
            }
        }
    }
}
