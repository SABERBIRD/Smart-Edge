package com.imi.smartedge.sidebar.panel

import android.app.Activity
import android.appwidget.AppWidgetHost
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Bundle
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
        runCatching {
            id = host.allocateAppWidgetId()
            val provider = intent.getStringExtra("provider")?.let(ComponentName::unflattenFromString)
            when {
                provider == null -> startActivityForResult(Intent(AppWidgetManager.ACTION_APPWIDGET_PICK)
                    .putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID,id), PICK)
                manager.bindAppWidgetIdIfAllowed(id,provider) -> configure()
                else -> startActivityForResult(Intent(AppWidgetManager.ACTION_APPWIDGET_BIND)
                    .putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID,id)
                    .putExtra(AppWidgetManager.EXTRA_APPWIDGET_PROVIDER,provider), BIND)
            }
        }.onFailure { cancel() }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        outState.putInt("id",id)
        super.onSaveInstanceState(outState)
    }

    override fun onActivityResult(request: Int, result: Int, data: Intent?) {
        super.onActivityResult(request,result,data)
        if (result != RESULT_OK || manager.getAppWidgetInfo(id) == null) { cancel(); return }
        runCatching {
            if (request == CONFIGURE) commit() else configure()
        }.onFailure { cancel() }
    }

    private fun configure() {
        val info = manager.getAppWidgetInfo(id) ?: return cancel()
        if (info.configure != null) host.startAppWidgetConfigureActivityForResult(this,id,0,CONFIGURE,null)
        else commit()
    }

    private fun commit() {
        val info = manager.getAppWidgetInfo(id) ?: return cancel()
        if (!PanelGridStore(this).addWidget(id,info)) {
            Toast.makeText(this,R.string.grid_no_widget_space,Toast.LENGTH_SHORT).show()
            cancel()
            return
        }
        id = AppWidgetManager.INVALID_APPWIDGET_ID
        finish()
    }

    private fun cancel() {
        if (id != AppWidgetManager.INVALID_APPWIDGET_ID) {
            host.deleteAppWidgetId(id)
            id = AppWidgetManager.INVALID_APPWIDGET_ID
        }
        finish()
    }

    override fun onDestroy() {
        if (isFinishing && id != AppWidgetManager.INVALID_APPWIDGET_ID) host.deleteAppWidgetId(id)
        super.onDestroy()
    }

    companion object {
        private const val PICK=1
        private const val BIND=2
        private const val CONFIGURE=3
        fun launch(context: Context, provider: ComponentName?) {
            context.startActivity(Intent(context,WidgetBindActivity::class.java)
                .putExtra("provider",provider?.flattenToString()).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }
    }
}
