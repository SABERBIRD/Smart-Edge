package com.imi.smartedge.sidebar.panel

import android.app.WallpaperManager
import android.content.Context
import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.util.AttributeSet
import android.util.Log
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.TextView
import androidx.core.graphics.ColorUtils
import androidx.dynamicanimation.animation.SpringAnimation
import androidx.dynamicanimation.animation.SpringForce
import com.imi.smartedge.sidebar.panel.databinding.SidePanelLayoutBinding

/**
 * High-performance Side Panel using RecyclerView.
 */
class SidePanelView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : FrameLayout(context, attrs) {

    var onClose: (() -> Unit)? = null
    var onAppsChanged: (() -> Unit)? = null
    var onAddClick: ((Boolean) -> Unit)? = null
    var onScreenshot: (() -> Unit)? = null
    var onFolderOpen: ((String) -> Unit)? = null
    var onBackNavigation: (() -> Unit)? = null
    var onToolClick: ((String) -> Unit)? = null

    private val binding: SidePanelLayoutBinding = SidePanelLayoutBinding.inflate(LayoutInflater.from(context), this, true)
    private val adapter: PanelAppsAdapter
    private val panelPrefs = PanelPreferences(context)
    private val store = PanelGridStore(context)
    val panelPixelWidth get() = binding.panelCard.layoutParams.width
    val panelPixelHeight get() = binding.panelCard.height
    var widgetHost: android.appwidget.AppWidgetHost?
        get() = binding.panelGrid.host
        set(value) { binding.panelGrid.host = value }
    var splitHost: PanelGridLayout.SplitDragHost?
        get() = binding.panelGrid.splitHost
        set(value) { binding.panelGrid.splitHost = value }
    fun refreshGrid() = binding.panelGrid.display(adapter, navigationStack.isNotEmpty())

    /** The visible panel on screen, used to tell when a dragged icon leaves it. */
    fun panelBounds(): android.graphics.Rect {
        val location = IntArray(2)
        binding.panelCard.getLocationOnScreen(location)
        return android.graphics.Rect(
            location[0],
            location[1],
            location[0] + binding.panelCard.width,
            location[1] + binding.panelCard.height
        )
    }

    val isGridEditing get() = binding.panelGrid.editing

    fun setGridEditing(enabled: Boolean) {
        val editing = enabled && navigationStack.isEmpty()
        if (binding.panelGrid.editing == editing) return
        binding.panelGrid.editing = editing
        binding.btnEditPanel.setImageResource(if (editing) R.drawable.ic_check else R.drawable.ic_edit_pen)
        binding.btnEditPanel.contentDescription =
            context.getString(if (editing) R.string.picker_btn_done else R.string.picker_btn_edit)
        if (!editing && panelPrefs.rememberScroll) {
            val previous = panelPrefs.lastSidebarScroll
            binding.rvPanelApps.post {
                if (!binding.panelGrid.editing && navigationStack.isEmpty()) {
                    binding.rvPanelApps.scrollTo(0, previous)
                }
            }
        }
    }

    /** The side the panel was opened from this time; with "both sides" it differs per opening. */
    var openedFromRight = panelPrefs.panelSide != PanelPreferences.SIDE_LEFT
    
    // Track folder navigation
    private val navigationStack = java.util.ArrayDeque<String>()

    private val springRotation: SpringAnimation = SpringAnimation(binding.btnClose, SpringAnimation.ROTATION)

    private fun getFinalScaleFactor(): Float {
        return context.getAutoScalingFactor() * panelPrefs.scaleFactor
    }

    private val updateHandler = android.os.Handler(android.os.Looper.getMainLooper())
    private val updateRunnable = object : Runnable {
        override fun run() {
            updateSystemInfo()
            updateHandler.postDelayed(this, 3000)
        }
    }

    private fun updateSystemInfo() {
        if (!panelPrefs.showSysInfo) return

        try {
            val mi = android.app.ActivityManager.MemoryInfo()
            val activityManager = context.getSystemService(Context.ACTIVITY_SERVICE) as android.app.ActivityManager
            activityManager.getMemoryInfo(mi)
            val availableMegs = mi.availMem / 1048576L
            val totalMegs = mi.totalMem / 1048576L
            val usedMegs = totalMegs - availableMegs
            binding.tvRamUsage.text = "RAM: ${usedMegs}MB"

            val intent = context.registerReceiver(null, android.content.IntentFilter(android.content.Intent.ACTION_BATTERY_CHANGED))
            val temp = intent?.getIntExtra(android.os.BatteryManager.EXTRA_TEMPERATURE, 0) ?: 0
            binding.tvBatTemp.text = "BAT: ${temp / 10}°C"
        } catch (e: Exception) {}
    }

    private val gestureDetector = android.view.GestureDetector(context, object : android.view.GestureDetector.SimpleOnGestureListener() {
        override fun onFling(e1: android.view.MotionEvent?, e2: android.view.MotionEvent, velocityX: Float, velocityY: Float): Boolean {
            val isRight = openedFromRight
            if (Math.abs(velocityY) > Math.abs(velocityX)) return false
            if (isRight && velocityX > 1200f) {
                onClose?.invoke()
                return true
            } else if (!isRight && velocityX < -1200f) {
                onClose?.invoke()
                return true
            }
            return false
        }
    })

    override fun dispatchTouchEvent(ev: android.view.MotionEvent): Boolean {
        if (!binding.panelGrid.editing && !binding.panelGrid.isDragging) gestureDetector.onTouchEvent(ev)
        return super.dispatchTouchEvent(ev)
    }

    init {
        springRotation.spring = SpringForce().apply {
            dampingRatio = SpringForce.DAMPING_RATIO_NO_BOUNCY
            stiffness = SpringForce.STIFFNESS_MEDIUM
        }

        binding.panelCard.setOnClickListener { }

        adapter = PanelAppsAdapter(
            context,
            onRemove = { removedApp ->
                panelPrefs.removeApp(removedApp.identifier)
                onAppsChanged?.invoke()
            },
            onAddClick = { isEdit -> onAddClick?.invoke(isEdit) },
            onAppLaunched = { onClose?.invoke() },
            onFolderClick = { folderId ->
                navigationStack.push(folderId)
                updateNavigationUI()
                onFolderOpen?.invoke(folderId)
            },
            onToolClick = { toolId ->
                onToolClick?.invoke(toolId)
            }
        )

        binding.btnBack.setOnClickListener {
            if (panelPrefs.hapticEnabled) {
                it.performHapticFeedback(android.view.HapticFeedbackConstants.CONTEXT_CLICK)
            }
            SpringAnimator.scalePulse(it)
            navigateBack()
        }

        binding.panelGrid.onRemoved = { refreshGrid(); onAppsChanged?.invoke() }
        binding.panelGrid.onEditRequest = { key -> editWith(key) }
        binding.panelGrid.scroller = binding.rvPanelApps
        binding.rvPanelApps.setOnScrollChangeListener { _, _, y, _, _ ->
            if (panelPrefs.rememberScroll && !binding.panelGrid.editing) panelPrefs.lastSidebarScroll = y
        }
        updateSideLayout()

        binding.btnClose.setOnClickListener {
            if (panelPrefs.hapticEnabled) {
                it.performHapticFeedback(android.view.HapticFeedbackConstants.CONTEXT_CLICK)
            }
            SpringAnimator.scalePulse(it)
            // While editing, All Apps opens with its plus and check marks.
            onAddClick?.invoke(binding.panelGrid.editing)
        }

        binding.btnEditPanel.setOnClickListener {
            if (panelPrefs.hapticEnabled) {
                it.performHapticFeedback(android.view.HapticFeedbackConstants.CONTEXT_CLICK)
            }
            SpringAnimator.scalePulse(it)
            setGridEditing(!binding.panelGrid.editing)
        }

        binding.btnScreenshot.setOnClickListener {
            if (panelPrefs.hapticEnabled) {
                it.performHapticFeedback(android.view.HapticFeedbackConstants.CONTEXT_CLICK)
            }
            SpringAnimator.scalePulse(it)
            onScreenshot?.invoke()
        }

        val handler = android.os.Handler(android.os.Looper.getMainLooper())
        val actionRunnables = mutableMapOf<Int, Runnable>()
        
        var indicatorText: android.widget.TextView? = null
        var indicatorFadeRunnable: Runnable? = null

        val showIndicator = { text: String ->
            val root = parent as? android.widget.FrameLayout
            if (root != null) {
                if (indicatorText == null) {
                    val density = context.resources.displayMetrics.density

                    indicatorText = android.widget.TextView(context).apply {
                        setTextColor(0xFFECEEF4.toInt())
                        textSize = 13.5f
                        typeface = android.graphics.Typeface.create("sans-serif-medium", android.graphics.Typeface.NORMAL)
                        setPadding((16 * density).toInt(), (9 * density).toInt(), (16 * density).toInt(), (9 * density).toInt())
                        gravity = android.view.Gravity.CENTER

                        background = android.graphics.drawable.GradientDrawable().apply {
                            setColor(0xFF1F222C.toInt())
                            cornerRadius = 24f * density
                            setStroke((1f * density).toInt().coerceAtLeast(1), 0x26FFFFFF)
                        }

                        layoutParams = android.widget.FrameLayout.LayoutParams(
                            android.view.ViewGroup.LayoutParams.WRAP_CONTENT,
                            android.view.ViewGroup.LayoutParams.WRAP_CONTENT
                        ).apply {
                            gravity = android.view.Gravity.BOTTOM or android.view.Gravity.CENTER_HORIZONTAL
                            bottomMargin = (84 * density).toInt()
                        }
                        elevation = 8f * density
                    }
                    root.addView(indicatorText)
                }

                indicatorText?.text = text
                indicatorText?.visibility = View.VISIBLE
                indicatorText?.alpha = 1f
                indicatorText?.animate()?.cancel()
                
                indicatorFadeRunnable?.let { handler.removeCallbacks(it) }
                indicatorFadeRunnable = Runnable {
                    indicatorText?.animate()
                        ?.alpha(0f)
                        ?.setDuration(300)
                        ?.withEndAction { indicatorText?.visibility = View.GONE }
                        ?.start()
                }
                handler.postDelayed(indicatorFadeRunnable!!, 1500)
            }
        }

        val performVolumeChange = { direction: Int, view: View ->
            if (panelPrefs.hapticEnabled) view.performHapticFeedback(android.view.HapticFeedbackConstants.CONTEXT_CLICK)
            SpringAnimator.scalePulse(view)
            val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as android.media.AudioManager
            audioManager.adjustStreamVolume(android.media.AudioManager.STREAM_MUSIC, direction, 0)
            
            val current = audioManager.getStreamVolume(android.media.AudioManager.STREAM_MUSIC)
            val max = audioManager.getStreamMaxVolume(android.media.AudioManager.STREAM_MUSIC)
            val percent = if (max > 0) (current * 100) / max else 0
            showIndicator("Volume: $percent%")
        }

        // Click listeners for single taps
        binding.btnVolumeUp.setOnClickListener { performVolumeChange(android.media.AudioManager.ADJUST_RAISE, it) }
        binding.btnVolumeDown.setOnClickListener { performVolumeChange(android.media.AudioManager.ADJUST_LOWER, it) }

        // Long click for continuous repeat
        val setupVolumeRepeat = { btn: View, direction: Int ->
            btn.setOnLongClickListener { v ->
                val runnable = object : Runnable {
                    override fun run() {
                        performVolumeChange(direction, v)
                        handler.postDelayed(this, 100)
                    }
                }
                actionRunnables[v.id] = runnable
                handler.post(runnable)
                true
            }
        }
        setupVolumeRepeat(binding.btnVolumeUp, android.media.AudioManager.ADJUST_RAISE)
        setupVolumeRepeat(binding.btnVolumeDown, android.media.AudioManager.ADJUST_LOWER)

        val performBrightnessChange = { delta: Int, view: View ->
            if (panelPrefs.hapticEnabled) view.performHapticFeedback(android.view.HapticFeedbackConstants.CONTEXT_CLICK)
            SpringAnimator.scalePulse(view)
            try {
                if (!android.provider.Settings.System.canWrite(context)) {
                    showModernToast("Requires 'Write System Settings' permission")
                    val intent = Intent(android.provider.Settings.ACTION_MANAGE_WRITE_SETTINGS).apply {
                        data = android.net.Uri.parse("package:${context.packageName}")
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    }
                    context.startActivity(intent)
                } else {
                    val cResolver = context.contentResolver
                    // 1. Ensure manual mode
                    android.provider.Settings.System.putInt(cResolver, 
                        android.provider.Settings.System.SCREEN_BRIGHTNESS_MODE, 
                        android.provider.Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL)

                    // 2. Update standard int brightness
                    var brightness = android.provider.Settings.System.getInt(cResolver, android.provider.Settings.System.SCREEN_BRIGHTNESS, 125)
                    brightness = (brightness + delta).coerceIn(0, 255)
                    android.provider.Settings.System.putInt(cResolver, android.provider.Settings.System.SCREEN_BRIGHTNESS, brightness)
                    
                    // 3. Update modern float brightness for slider sync on Android 10+
                    try {
                        android.provider.Settings.System.putFloat(cResolver, "screen_brightness_float", brightness / 255f)
                    } catch (e: Exception) {}

                    val percent = (brightness * 100) / 255
                    showIndicator("Brightness: $percent%")
                }
            } catch (e: Exception) {
                actionRunnables[view.id]?.let { handler.removeCallbacks(it) }
            }
        }

        binding.btnBrightnessUp.setOnClickListener { performBrightnessChange(15, it) }
        binding.btnBrightnessDown.setOnClickListener { performBrightnessChange(-15, it) }

        val setupBrightnessRepeat = { btn: View, direction: Int ->
            btn.setOnLongClickListener { v ->
                val runnable = object : Runnable {
                    override fun run() {
                        performBrightnessChange(direction, v)
                        handler.postDelayed(this, 100)
                    }
                }
                actionRunnables[v.id] = runnable
                handler.post(runnable)
                true
            }
        }
        setupBrightnessRepeat(binding.btnBrightnessUp, 15)
        setupBrightnessRepeat(binding.btnBrightnessDown, -15)

        // Cancel repeat on release
        @android.annotation.SuppressLint("ClickableViewAccessibility")
        val stopRepeatListener = View.OnTouchListener { v, event ->
            if (event.action == android.view.MotionEvent.ACTION_UP || event.action == android.view.MotionEvent.ACTION_CANCEL) {
                actionRunnables[v.id]?.let { handler.removeCallbacks(it) }
                actionRunnables.remove(v.id)
            }
            false // Let click and long click propagate
        }
        
        binding.btnVolumeUp.setOnTouchListener(stopRepeatListener)
        binding.btnVolumeDown.setOnTouchListener(stopRepeatListener)
        binding.btnBrightnessUp.setOnTouchListener(stopRepeatListener)
        binding.btnBrightnessDown.setOnTouchListener(stopRepeatListener)

        binding.btnReboot.setOnClickListener {
            if (panelPrefs.hapticEnabled) {
                it.performHapticFeedback(android.view.HapticFeedbackConstants.CONTEXT_CLICK)
            }
            SpringAnimator.scalePulse(it)
            
            if (panelPrefs.useAutomationForGestures && AutomationManager.isAutomationPossible()) {
                AutomationManager.performPowerMenu()
            } else {
                // Trigger System Power Menu via Accessibility Service
                val intent = Intent(context, PanelAccessibilityService::class.java).apply {
                    action = PanelAccessibilityService.ACTION_SHOW_POWER_MENU
                }
                context.startService(intent)
            }
            onClose?.invoke()
        }

        applyTheme()
    }

    fun updateSideLayout() {
        val isRight = openedFromRight
        binding.btnClose.rotation = if (isRight) 180f else 0f

        val scale = getFinalScaleFactor()
        val lp = binding.panelCard.layoutParams
        
        lp.width = (store.cellWidth * store.grid.columns + context.dpToPx(16))
            .coerceAtMost(resources.displayMetrics.widthPixels - context.dpToPx(24))
        binding.panelCard.layoutParams = lp

        // The chevron sits on the panel's screen-edge side, the pencil in the other corner.
        // When both don't fit side by side, the pencil stacks above the chevron.
        val stacked = lp.width < context.dpToPx(BOTTOM_ROW_MIN_WIDTH_DP)
        binding.bottomBar.orientation =
            if (stacked) android.widget.LinearLayout.VERTICAL else android.widget.LinearLayout.HORIZONTAL
        binding.bottomSpacer.visibility = if (stacked) View.GONE else View.VISIBLE
        binding.bottomBar.layoutDirection = if (isRight) View.LAYOUT_DIRECTION_LTR else View.LAYOUT_DIRECTION_RTL
        updateBottomButtons()

        // Calculate maximum allowed height for the RecyclerView to ensure the panel fits on screen
        val displayMetrics = context.resources.displayMetrics
        val screenHeightPx = displayMetrics.heightPixels
        val screenHeightDp = screenHeightPx / displayMetrics.density
        
        // Subtract estimated height of other UI elements (paddings, tools, close button)
        // Top Padding (12) + Bottom Padding (8) + Tools Margin (4) + Close Btn (48) = 72dp
        var nonAppHeightDp = 72f
        if (stacked && binding.btnClose.visibility == View.VISIBLE &&
            binding.btnEditPanel.visibility == View.VISIBLE
        ) nonAppHeightDp += 48f
        
        val isGameMode = false // panelPrefs.getGameApps().contains(panelPrefs.currentForegroundPackage)
        val showSysInfoEffective = panelPrefs.showSysInfo || isGameMode
        
        if (panelPrefs.showTools && navigationStack.isEmpty()) {
            nonAppHeightDp += 64f // Divider + Screenshot + Labels
            if (panelPrefs.showPowerMenu) nonAppHeightDp += 58f
            if (showSysInfoEffective) nonAppHeightDp += 28f
            if (panelPrefs.showVolumeKeys) nonAppHeightDp += 114f // Two buttons + labels
            if (panelPrefs.showBrightnessKeys) nonAppHeightDp += 114f
        }
        
        // Maximum allowed height for RV to keep panel within screen (with 24dp safety margin)
        val maxAllowedRvHeightDp = (screenHeightDp - nonAppHeightDp - 24).coerceAtLeast(100f)
        val targetRvHeightDp = panelPrefs.panelMaxHeight.toFloat().coerceAtMost(maxAllowedRvHeightDp)

        // Apply dynamic height using ConstraintLayout's max-height constraint instead of brittle manual item height guessing
        val rvLp = binding.rvPanelApps.layoutParams
        val maxRvHeightPx = context.dpToPx((targetRvHeightDp * scale).toInt())
        val constraintSet = androidx.constraintlayout.widget.ConstraintSet()
        constraintSet.clone(binding.panelCard)
        constraintSet.constrainMaxHeight(binding.rvPanelApps.id, maxRvHeightPx)
        // Ensure height works correctly with constraints
        rvLp.height = androidx.constraintlayout.widget.ConstraintLayout.LayoutParams.WRAP_CONTENT
        (rvLp as? androidx.constraintlayout.widget.ConstraintLayout.LayoutParams)?.matchConstraintMaxHeight = maxRvHeightPx
        (rvLp as? androidx.constraintlayout.widget.ConstraintLayout.LayoutParams)?.constrainedHeight = true
        
        constraintSet.applyTo(binding.panelCard)
        binding.rvPanelApps.layoutParams = rvLp

        val containerLp = binding.panelContainer.layoutParams as? android.widget.RelativeLayout.LayoutParams    
        if (containerLp != null) {
            if (isRight) {
                containerLp.addRule(android.widget.RelativeLayout.ALIGN_PARENT_END)
                containerLp.removeRule(android.widget.RelativeLayout.ALIGN_PARENT_START)
                containerLp.marginEnd = context.dpToPx(12)
                containerLp.marginStart = 0
            } else {
                containerLp.addRule(android.widget.RelativeLayout.ALIGN_PARENT_START)
                containerLp.removeRule(android.widget.RelativeLayout.ALIGN_PARENT_END)
                containerLp.marginStart = context.dpToPx(12)
                containerLp.marginEnd = 0
            }
            binding.panelContainer.layoutParams = containerLp
        }
    }

    fun revealWidget(id: Int) = binding.panelGrid.revealWidget(id)

    /** Opens edit mode with one item selected, so its resize frame shows. */
    fun editWith(key: String) {
        setGridEditing(true)
        binding.panelGrid.select(key)
    }

    fun scrollToTop() = binding.rvPanelApps.smoothScrollTo(0, 0)

    fun scrollToBottom() = binding.rvPanelApps.smoothScrollTo(0, binding.panelGrid.height)

    fun scrollToApp(identifier: String) =
        binding.rvPanelApps.smoothScrollTo(0, binding.panelGrid.rowOf(identifier) * store.cellHeight)

    fun animatePickerToggle(isOpen: Boolean) {
        val targetRotation = if (isOpen) 90f else (if (openedFromRight) 180f else 0f)
        springRotation.animateToFinalPosition(targetRotation)
    }

    /** One setting hides both bottom buttons; inside a folder only Back is shown. */
    private fun updateBottomButtons() {
        val inFolder = navigationStack.isNotEmpty()
        val visible = !inFolder && panelPrefs.showBottomArrow
        binding.btnClose.visibility = if (visible) View.VISIBLE else View.GONE
        binding.btnEditPanel.visibility = if (visible) View.VISIBLE else View.GONE
    }

    fun navigateBack() {
        if (navigationStack.isNotEmpty()) {
            navigationStack.pop()
            updateNavigationUI()
            onBackNavigation?.invoke()
        }
    }

    private fun updateNavigationUI() {
        val inFolder = navigationStack.isNotEmpty()
        binding.btnBack.visibility = if (inFolder) View.VISIBLE else View.GONE
        updateBottomButtons()
        applyTheme()
        updateSideLayout()
    }

    fun resetNavigation() {
        navigationStack.clear()
        updateNavigationUI()
    }

    fun setApps(apps: List<AppInfo>, onComplete: (() -> Unit)? = null) {
        val previous = panelPrefs.lastSidebarScroll
        adapter.submitList(apps)
        refreshGrid()
        updateSideLayout()
        if (panelPrefs.rememberScroll && navigationStack.isEmpty()) {
            binding.rvPanelApps.post {
                if (!binding.panelGrid.editing && navigationStack.isEmpty()) {
                    binding.rvPanelApps.scrollTo(0, previous)
                }
            }
        }
        onComplete?.invoke()
    }

    fun updateStyles() {
        applyTheme()
        updateSideLayout()
        refreshGrid()
    }
    fun refreshIcons() = refreshGrid()

    fun applyTheme() {
        val inFolder = navigationStack.isNotEmpty()
        val showTools = panelPrefs.showTools && !inFolder
        binding.toolsContainer.visibility = if (showTools) View.VISIBLE else View.GONE
        
        val showPower = panelPrefs.showPowerMenu
        binding.layoutPowerTools.visibility = if (showPower) View.VISIBLE else View.GONE
        
        val showVolume = panelPrefs.showVolumeKeys
        binding.layoutVolumeTools.visibility = if (showVolume) View.VISIBLE else View.GONE
        
        val showBrightness = panelPrefs.showBrightnessKeys
        binding.layoutBrightnessTools.visibility = if (showBrightness) View.VISIBLE else View.GONE
        
        val showNames = panelPrefs.showAppNames
        val showScreenshot = panelPrefs.showScreenshotTool
        binding.btnScreenshot.visibility = if (showScreenshot) View.VISIBLE else View.GONE
        // Hide screenshot label if button is hidden or app names are hidden
        val screenshotLabel = binding.toolsContainer.getChildAt(binding.toolsContainer.indexOfChild(binding.btnScreenshot) + 1)
        screenshotLabel?.visibility = if (showScreenshot && showNames) View.VISIBLE else View.GONE

        for (i in 0 until binding.layoutPowerTools.childCount) {
            val child = binding.layoutPowerTools.getChildAt(i)
            if (child is TextView) child.visibility = if (showNames) View.VISIBLE else View.GONE
        }
        for (i in 0 until binding.layoutVolumeTools.childCount) {
            val child = binding.layoutVolumeTools.getChildAt(i)
            if (child is TextView) child.visibility = if (showNames) View.VISIBLE else View.GONE
        }
        for (i in 0 until binding.layoutBrightnessTools.childCount) {
            val child = binding.layoutBrightnessTools.getChildAt(i)
            if (child is TextView) child.visibility = if (showNames) View.VISIBLE else View.GONE
        }

        if (panelPrefs.hideBackground) {
            binding.panelCard.background = null
        } else {
            val style = PanelThemeHelper.buildPanelStyle(context, panelPrefs)
            binding.panelCard.background = style.background

            val onSurfaceColor = if (style.isLightMode) Color.parseColor("#D9000000") else Color.WHITE
            val controlTint = if (style.hasCustomAccent) ColorStateList.valueOf(style.customAccent) else ColorStateList.valueOf(onSurfaceColor)
            val iconColorList = ColorStateList.valueOf(onSurfaceColor)
            binding.btnClose.imageTintList = controlTint
            binding.btnEditPanel.imageTintList = controlTint
            binding.btnScreenshot.imageTintList = iconColorList
            binding.btnVolumeUp.imageTintList = iconColorList
            binding.btnVolumeDown.imageTintList = iconColorList
            binding.btnBrightnessUp.imageTintList = iconColorList
            binding.btnBrightnessDown.imageTintList = iconColorList
            binding.btnReboot.imageTintList = controlTint
            binding.btnBack.imageTintList = controlTint

            binding.tvRamUsage.setTextColor(onSurfaceColor)
            binding.tvBatTemp.setTextColor(onSurfaceColor)

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                binding.panelCard.clipToOutline = true
            }
        }
        
        val isGameMode = false // panelPrefs.getGameApps().contains(panelPrefs.currentForegroundPackage)
        val showSysInfoEffective = panelPrefs.showSysInfo || isGameMode
        
        binding.layoutSysInfo.visibility = if (showSysInfoEffective) View.VISIBLE else View.GONE
        
        // Final visibility check for tools container: hide if all sub-elements are gone
        val hasAnyVisibleTool = showPower || showVolume || showBrightness || showScreenshot || showSysInfoEffective
        binding.toolsContainer.visibility = if (showTools && hasAnyVisibleTool) View.VISIBLE else View.GONE

        if (showSysInfoEffective) {
            updateSystemInfo()
            updateHandler.removeCallbacks(updateRunnable)
            updateHandler.post(updateRunnable)
        } else {
            updateHandler.removeCallbacks(updateRunnable)
        }
    }

    override fun onDetachedFromWindow() {
        super.onDetachedFromWindow()
        updateHandler.removeCallbacks(updateRunnable)
    }

    companion object {
        /** Width that fits the pencil and the chevron side by side. */
        private const val BOTTOM_ROW_MIN_WIDTH_DP = 100
    }
}

