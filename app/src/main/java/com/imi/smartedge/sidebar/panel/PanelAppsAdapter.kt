package com.imi.smartedge.sidebar.panel

import android.content.Context
import android.content.Intent
import android.graphics.Rect
import android.util.Log
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.ImageView
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView
import com.bumptech.glide.Glide
import com.bumptech.glide.load.engine.DiskCacheStrategy

class PanelAppsAdapter(
    private val context: Context,
    private val onAppLaunched: () -> Unit,
    private val onFolderClick: (String) -> Unit,
    private val onToolClick: (String) -> Unit
) : RecyclerView.Adapter<PanelAppsAdapter.AppViewHolder>() {

    private val panelPrefs = PanelPreferences(context)
    var currentList: List<AppInfo> = emptyList()
        private set

    fun submitList(apps: List<AppInfo>) { currentList = apps }
    override fun getItemCount() = currentList.size

    inner class AppViewHolder(itemView: View) : RecyclerView.ViewHolder(itemView) {
        val ivIcon: ImageView = itemView.findViewById(R.id.ivAppIcon)
        val tvName: TextView = itemView.findViewById(R.id.tvAppName)
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): AppViewHolder {
        val layout = if (panelPrefs.uiTheme == PanelPreferences.THEME_RICH)
            R.layout.item_panel_app_rich else R.layout.item_panel_app
        return AppViewHolder(LayoutInflater.from(parent.context).inflate(layout,parent,false))
    }

    override fun onBindViewHolder(holder: AppViewHolder, position: Int) {
        val scale = context.getAutoScalingFactor() * panelPrefs.scaleFactor
        val isRich = panelPrefs.uiTheme == PanelPreferences.THEME_RICH
        val baseIconSize = if (isRich) 44 else 40
        val baseTextSize = if (isRich) 9f else 8f

        holder.ivIcon.layoutParams.let { lp ->
            lp.width = (context.dpToPx(baseIconSize) * scale).toInt()
            lp.height = (context.dpToPx(baseIconSize) * scale).toInt()
            holder.ivIcon.layoutParams = lp
        }
        holder.tvName.textSize = baseTextSize * scale

        // Keep app labels white for the dark floating panel
        holder.tvName.setTextColor(android.graphics.Color.parseColor("#D9FFFFFF"))

        val app = currentList[position]
        if (app.type == AppInfo.Type.FOLDER || app.type == AppInfo.Type.TOOL || app.packageName.startsWith("smartedge.shortcut.")) {
            Glide.with(context).clear(holder.ivIcon)
            val iconRes = when {
                app.type == AppInfo.Type.FOLDER -> R.drawable.ic_section_tools
                app.packageName == "smartedge.tool.screenshot" -> android.R.drawable.ic_menu_camera
                app.packageName == "smartedge.tool.tools" -> R.drawable.ic_section_tools
                app.packageName == "smartedge.tool.volume_up" -> R.drawable.ic_brightness_up // Using placeholders if specific ones not available
                app.packageName == "smartedge.tool.volume_down" -> R.drawable.ic_brightness_down
                app.packageName == "smartedge.tool.brightness_up" -> R.drawable.ic_brightness_up
                app.packageName == "smartedge.tool.brightness_down" -> R.drawable.ic_brightness_down
                app.packageName == "smartedge.shortcut.one_hand" -> android.R.drawable.ic_menu_crop
                app.packageName == "smartedge.shortcut.reboot" -> android.R.drawable.ic_lock_power_off
                else -> android.R.drawable.sym_def_app_icon
            }

            // Specific adjustments for placeholders to look like volume
            if (app.packageName.contains("volume")) {
                holder.ivIcon.setImageResource(R.drawable.ic_plus) // Better placeholder for +
                if (app.packageName.endsWith("down")) holder.ivIcon.setImageResource(R.drawable.ic_minus)
            }

            holder.ivIcon.setImageResource(iconRes)
            holder.ivIcon.imageTintList = android.content.res.ColorStateList.valueOf(android.graphics.Color.WHITE)
            holder.ivIcon.background = android.graphics.drawable.GradientDrawable().apply {
                setColor(android.graphics.Color.parseColor("#33FFFFFF"))
                cornerRadius = context.dpToPx(12).toFloat()
            }
            holder.ivIcon.setPadding(context.dpToPx(8), context.dpToPx(8), context.dpToPx(8), context.dpToPx(8))
            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.LOLLIPOP) {
                holder.ivIcon.clipToOutline = true
            }
        } else {
            Glide.with(context).clear(holder.ivIcon)
            holder.ivIcon.imageTintList = null
            holder.ivIcon.background = null
            holder.ivIcon.setPadding(0, 0, 0, 0)

            Glide.with(context)
                .load(AppIconRequest(app.packageName, panelPrefs.appearanceKey))
                .diskCacheStrategy(DiskCacheStrategy.ALL)
                .placeholder(android.R.drawable.sym_def_app_icon)
                .error(android.R.drawable.sym_def_app_icon)
                .override((120 * scale).toInt(), (120 * scale).toInt())
                .into(holder.ivIcon)

            IconShapeHelper.applyShape(holder.ivIcon, panelPrefs.iconShape)
        }

        if (panelPrefs.showAppNames) {
            holder.tvName.visibility = View.VISIBLE
            holder.tvName.text = app.appName
        } else {
            holder.tvName.visibility = View.GONE
        }
        holder.itemView.contentDescription = app.appName

        holder.itemView.setOnClickListener {
            if (panelPrefs.hapticEnabled) {
                holder.itemView.performHapticFeedback(android.view.HapticFeedbackConstants.CONTEXT_CLICK)
            }
            SpringAnimator.scalePulse(holder.itemView)

            if (app.type == AppInfo.Type.FOLDER) {
                onFolderClick(app.identifier)
                return@setOnClickListener
            }

            if (app.type == AppInfo.Type.TOOL) {
                if (app.packageName == "smartedge.tool.tools") {
                    onFolderClick("smartedge.folder.tools")
                } else {
                    onToolClick(app.packageName)
                }
                return@setOnClickListener
            }

            val launchIntent = when {
                app.type == AppInfo.Type.SHORTCUT && app.packageName == "smartedge.shortcut.one_hand" -> {
                    Intent(context, PanelAccessibilityService::class.java).apply {
                        action = PanelAccessibilityService.ACTION_ONE_HANDED
                    }
                }
                app.type == AppInfo.Type.SHORTCUT && app.packageName == "smartedge.shortcut.reboot" -> {
                    Intent(context, PanelAccessibilityService::class.java).apply {
                        action = PanelAccessibilityService.ACTION_SHOW_POWER_MENU
                    }
                }
                app.intentUri != null -> {
                    try {
                        Intent.parseUri(app.intentUri, Intent.URI_INTENT_SCHEME)
                    } catch (e: Exception) {
                        context.packageManager.getLaunchIntentForPackage(app.packageName)
                    }
                }
                else -> context.packageManager.getLaunchIntentForPackage(app.packageName)
            }

            if (launchIntent != null) {
                launchIntent.addFlags(
                    android.content.Intent.FLAG_ACTIVITY_NEW_TASK or
                    android.content.Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED
                )

                val shouldFreeform = (panelPrefs.freeformEnabled && context.isFreeformEnabled())
                val isAccessibilityShortcut = app.type == AppInfo.Type.SHORTCUT &&
                                           (app.packageName == "smartedge.shortcut.one_hand" ||
                                            app.packageName == "smartedge.shortcut.reboot")

                if (app.type == AppInfo.Type.APP) {
                    panelPrefs.recordAppLaunch(app.packageName)
                }
                if (shouldFreeform && context.isFreeformEnabled() && app.type != AppInfo.Type.SHORTCUT) {
                    launchFreeform(launchIntent)
                } else {
                    try {
                        if (isAccessibilityShortcut) {
                            context.startService(launchIntent)
                        } else {
                            context.startActivity(launchIntent)
                        }
                    } catch (e: Exception) {
                        e.printStackTrace()
                    }
                }
                // Close panel AFTER initiating launch
                onAppLaunched()
            }
        }

        holder.itemView.setOnLongClickListener {
            if (!panelPrefs.dragToSplit) return@setOnLongClickListener false

            // Drag to Split Logic
            if (panelPrefs.hapticEnabled) {
                holder.itemView.performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS)
            }

            val clipData = android.content.ClipData.newPlainText("pkg", app.packageName)
            val shadow = View.DragShadowBuilder(holder.ivIcon)

            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.N) {
                holder.itemView.startDragAndDrop(clipData, shadow, app.packageName, 0)
            } else {
                @Suppress("DEPRECATION")
                holder.itemView.startDrag(clipData, shadow, app.packageName, 0)
            }

            true
        }
    }

    @android.annotation.SuppressLint("BlockedPrivateApi")
    private fun launchFreeform(intent: Intent) {
        val pkg = intent.`package` ?: return

        // Use Shell Launch engine if enabled and possible
        if (panelPrefs.useShellForFreeform && AutomationManager.isAutomationPossible()) {
            val launched = AutomationManager.launchApp(context, pkg, panelPrefs.freeformWindowingModeInt)
            if (launched) {
                Log.d("PanelAppsAdapter", "Shell launch success: $pkg")
                return
            }
            Log.w("PanelAppsAdapter", "Shell launch failed, falling back to standard launch")
        }

        intent.addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)

        // Some OEMs (like Vivo) glitch if MULTIPLE_TASK is used with their native modes
        if (panelPrefs.freeformWindowingModeInt == 5) {
            intent.addFlags(android.content.Intent.FLAG_ACTIVITY_MULTIPLE_TASK)
        }

        // Add intent extras that some OEMs/ROMs respect for freeform launching
        intent.putExtra("android.intent.extra.WINDOWING_MODE", panelPrefs.freeformWindowingModeInt)
        intent.putExtra("android.intent.extra.LAUNCH_WINDOWING_MODE", panelPrefs.freeformWindowingModeInt)

        // Vivo/OriginOS specific extras
        if (panelPrefs.freeformWindowingModeInt == 106) {
            intent.putExtra("vivo_small_window", true)
            intent.putExtra("is_vivo_freeform", true)
        }

        try {
            val options = android.app.ActivityOptions.makeBasic()
            val displayMetrics = context.resources.displayMetrics
            val w = displayMetrics.widthPixels
            val h = displayMetrics.heightPixels
            val prefersLandscape = detectLandscapeOrientation(intent.`package`, intent)

            val bounds: Rect? = when (panelPrefs.freeformWindowMode) {
                PanelPreferences.FREEFORM_MODE_PORTRAIT -> {
                    val left = w / 3
                    val top = h / 15
                    Rect(left, top, w - left, h - top)
                }
                PanelPreferences.FREEFORM_MODE_MAXIMIZED -> Rect(0, 0, w, h)
                PanelPreferences.FREEFORM_MODE_CUSTOM -> {
                    val winW = (w * panelPrefs.freeformCustomWidth / 100.0).toInt()
                    val winH = (h * panelPrefs.freeformCustomHeight / 100.0).toInt()
                    val left = (w - winW) / 2
                    val top = (h - winH) / 2
                    Rect(left, top, left + winW, top + winH)
                }
                else -> {
                    // Use a slightly smaller centered Rect for custom modes (0.7 instead of 0.8)
                    // This helps the OEM engine snap it correctly.
                    val factor = if (panelPrefs.freeformWindowingModeInt == 5) 0.8 else 0.7
                    
                    if (prefersLandscape) {
                        // 16:9 wide aspect for games/landscape apps
                        val targetW = if (w > h) (w * factor).toInt() else (w * (factor + 0.1)).toInt()
                        val targetH = (targetW / 1.77).toInt().coerceAtMost((h * (factor + 0.05)).toInt())
                        val left = (w - targetW) / 2
                        val top = (h - targetH) / 2
                        Rect(left, top, left + targetW, top + targetH)
                    } else {
                        // 9:16 portrait aspect for normal apps (fixed for landscape host)
                        val targetH = (h * (factor + 0.05)).toInt()
                        val targetW = (targetH * 9 / 16).toInt().coerceAtMost((w * factor).toInt())
                        val left = (w - targetW) / 2
                        val top = (h - targetH) / 2
                        Rect(left, top, left + targetW, top + targetH)
                    }
                }
            }
            if (bounds != null) {
                options.launchBounds = bounds
            }
            Log.d("PanelAppsAdapter", "Launching Freeform: pkg=${intent.`package`}, bounds=$bounds")

            // Use HiddenApiBypass instead of direct reflection to avoid F-Droid lint errors
            try {
                if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.P) {
                    org.lsposed.hiddenapibypass.HiddenApiBypass.invoke(
                        android.app.ActivityOptions::class.java,
                        options,
                        "setLaunchWindowingMode",
                        panelPrefs.freeformWindowingModeInt
                    )
                    Log.d("PanelAppsAdapter", "HiddenApiBypass: setLaunchWindowingMode(${panelPrefs.freeformWindowingModeInt}) success")
                }
            } catch (e: Exception) {
                Log.e("PanelAppsAdapter", "HiddenApiBypass fail: ${e.message}")
            }
            context.startActivity(intent, options.toBundle())
            Log.d("PanelAppsAdapter", "startActivity called with options")
        } catch (e: Exception) {
            context.startActivity(intent)
        }
    }

    private fun detectLandscapeOrientation(packageName: String?, intent: Intent? = null): Boolean {
        val pkg = packageName ?: intent?.`package` ?: intent?.component?.packageName ?: return false
        return try {
            val launchIntent = context.packageManager.getLaunchIntentForPackage(pkg)
            val component = launchIntent?.component ?: return false
            val activityInfo = context.packageManager.getActivityInfo(component, android.content.pm.PackageManager.GET_META_DATA)
            when (activityInfo.screenOrientation) {
                android.content.pm.ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE,
                android.content.pm.ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE,
                android.content.pm.ActivityInfo.SCREEN_ORIENTATION_REVERSE_LANDSCAPE,
                android.content.pm.ActivityInfo.SCREEN_ORIENTATION_USER_LANDSCAPE -> true
                else -> false
            }
        } catch (e: Exception) {
            false
        }
    }

}
