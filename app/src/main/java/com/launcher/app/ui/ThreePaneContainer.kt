package com.launcher.app.ui

import android.content.Context
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.MotionEvent
import android.view.VelocityTracker
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewGroup
import android.view.animation.DecelerateInterpolator
import android.widget.LinearLayout
import android.widget.OverScroller
import com.launcher.app.system.AdaptivePalette
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Custom zero-overhead 1:1 thumb-tracking 3-Pane container:
 * - 1:1 horizontal swipe across Pane 0 / Pane 1 / Pane 2 (works from empty space AND over children)
 * - 1:1 vertical swipe UP from Home to open All Apps
 * - 1:1 vertical swipe DOWN from top of All Apps to close All Apps
 * - Dynamic 3-dot active page indicator anchored cleanly at bottom center
 */
class ThreePaneContainer(
    context: Context,
    private val pane0: View,
    private val pane1: View,
    private val pane2: View,
    private val allAppsView: View,
    private val canAllAppsSwipeDown: () -> Boolean,
    private val onPageSettled: (Int) -> Unit,
    private val onPageLeaving: (Int) -> Unit,
    private val onAllAppsOpened: () -> Unit,
    private val onAllAppsClosed: () -> Unit
) : ViewGroup(context) {

    private enum class DragMode { NONE, HORIZONTAL, VERTICAL_OPEN_ALL_APPS, VERTICAL_CLOSE_ALL_APPS }

    private val touchSlop = (ViewConfiguration.get(context).scaledTouchSlop * 0.7f).roundToInt().coerceAtLeast(8)
    private val minFlingVelocity = ViewConfiguration.get(context).scaledMinimumFlingVelocity
    private val maxFlingVelocity = ViewConfiguration.get(context).scaledMaximumFlingVelocity
    private val scroller = OverScroller(context, DecelerateInterpolator(1.6f))
    private var velocityTracker: VelocityTracker? = null

    private var dragMode = DragMode.NONE
    private var downX = 0f
    private var downY = 0f
    private var lastX = 0f
    private var lastY = 0f
    private var layersActive = false
    private var bottomInsetPx = 0

    private val dotsContainer: LinearLayout
    private val dots: List<View>
    private var currentPalette: AdaptivePalette = AdaptivePalette.DefaultDark

    var currentPage: Int = 1
        private set

    var isAllAppsOpen: Boolean = false
        private set

    init {
        addView(pane0)
        addView(pane1)
        addView(pane2)

        dotsContainer = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            setPadding(context.dp(12), context.dp(6), context.dp(12), context.dp(6))
        }
        dots = List(3) {
            View(context).apply {
                val px = context.dp(6)
                layoutParams = LinearLayout.LayoutParams(px, px).apply {
                    marginStart = context.dp(4)
                    marginEnd = context.dp(4)
                }
            }.also { dotsContainer.addView(it) }
        }
        addView(dotsContainer)

        allAppsView.visibility = GONE
        addView(allAppsView)

        updateDots(1f)
    }

    fun applyBottomInset(bottomPx: Int) {
        bottomInsetPx = bottomPx
        requestLayout()
    }

    fun applyIndicatorPalette(palette: AdaptivePalette) {
        currentPalette = palette
        val w = width.coerceAtLeast(1)
        updateDots(scrollX.toFloat() / w)
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val w = MeasureSpec.getSize(widthMeasureSpec)
        val h = MeasureSpec.getSize(heightMeasureSpec)
        setMeasuredDimension(w, h)
        val cw = MeasureSpec.makeMeasureSpec(w, MeasureSpec.EXACTLY)
        val ch = MeasureSpec.makeMeasureSpec(h, MeasureSpec.EXACTLY)
        pane0.measure(cw, ch)
        pane1.measure(cw, ch)
        pane2.measure(cw, ch)
        allAppsView.measure(cw, ch)
        dotsContainer.measure(
            MeasureSpec.makeMeasureSpec(w, MeasureSpec.AT_MOST),
            MeasureSpec.makeMeasureSpec(h, MeasureSpec.AT_MOST)
        )
    }

    override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) {
        val w = r - l
        val h = b - t
        pane0.layout(0, 0, w, h)
        pane1.layout(w, 0, w * 2, h)
        pane2.layout(w * 2, 0, w * 3, h)
        allAppsView.layout(0, 0, w, h)

        val dw = dotsContainer.measuredWidth
        val dh = dotsContainer.measuredHeight
        val dotLeft = (w - dw) / 2
        val dotBottom = h - bottomInsetPx - context.dp(8)
        dotsContainer.layout(dotLeft, dotBottom - dh, dotLeft + dw, dotBottom)

        if (changed && dragMode == DragMode.NONE && scroller.isFinished) {
            scrollTo(currentPage * w, 0)
            syncOverlaysToScrollX()
            if (!isAllAppsOpen) {
                allAppsView.translationY = h.toFloat()
            } else {
                allAppsView.translationY = 0f
            }
            updateDots(currentPage.toFloat())
        }
    }

    private fun syncOverlaysToScrollX() {
        val sx = scrollX.toFloat()
        dotsContainer.translationX = sx
        if (allAppsView.visibility == VISIBLE) {
            allAppsView.translationX = sx
        }
    }

    private fun updateDots(pagePos: Float) {
        val activeColor = currentPalette.onSurfacePrimary
        val inactiveColor = currentPalette.onSurfaceSecondary.withAlpha(0.38f)
        dots.forEachIndexed { idx, dot ->
            val dist = abs(pagePos - idx).coerceIn(0f, 1f)
            val scale = 0.78f + (1f - dist) * 0.34f
            dot.scaleX = scale
            dot.scaleY = scale
            dot.background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(if (dist < 0.5f) activeColor else inactiveColor)
            }
        }
    }

    private fun setHardwareLayers(enabled: Boolean) {
        if (layersActive == enabled) return
        layersActive = enabled
        val type = if (enabled) LAYER_TYPE_HARDWARE else LAYER_TYPE_NONE
        pane0.setLayerType(type, null)
        pane1.setLayerType(type, null)
        pane2.setLayerType(type, null)
    }

    /**
     * Evaluates drag direction cleanly — called from BOTH onInterceptTouchEvent AND onTouchEvent
     * so dragging from empty space (when no child consumes ACTION_DOWN) works identically!
     */
    private fun tryStartDrag(ev: MotionEvent): Boolean {
        val dx = ev.x - downX
        val dy = ev.y - downY
        val absDx = abs(dx)
        val absDy = abs(dy)

        if (isAllAppsOpen) {
            // Swipe DOWN from top of All Apps list -> 1:1 close
            if (dy > touchSlop && absDy > absDx * 1.25f && canAllAppsSwipeDown()) {
                dragMode = DragMode.VERTICAL_CLOSE_ALL_APPS
                lastY = ev.y
                allAppsView.animate().cancel()
                allAppsView.setLayerType(LAYER_TYPE_HARDWARE, null)
                return true
            }
            return false
        }

        if (absDx > touchSlop && absDx > absDy * 1.1f) {
            dragMode = DragMode.HORIZONTAL
            lastX = ev.x
            setHardwareLayers(true)
            onPageLeaving(currentPage)
            return true
        }

        if (currentPage == 1 && dy < -touchSlop && absDy > absDx * 1.25f) {
            dragMode = DragMode.VERTICAL_OPEN_ALL_APPS
            lastY = ev.y
            allAppsView.animate().cancel()
            allAppsView.translationX = scrollX.toFloat()
            allAppsView.translationY = height.toFloat()
            allAppsView.alpha = 1f
            allAppsView.visibility = VISIBLE
            allAppsView.setLayerType(LAYER_TYPE_HARDWARE, null)
            return true
        }
        return false
    }

    override fun onInterceptTouchEvent(ev: MotionEvent): Boolean {
        when (ev.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                if (!scroller.isFinished) {
                    scroller.abortAnimation()
                }
                downX = ev.x
                downY = ev.y
                lastX = ev.x
                lastY = ev.y
                dragMode = DragMode.NONE
                velocityTracker?.recycle()
                velocityTracker = VelocityTracker.obtain().apply { addMovement(ev) }
                return false
            }

            MotionEvent.ACTION_MOVE -> {
                velocityTracker?.addMovement(ev)
                return tryStartDrag(ev)
            }

            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                velocityTracker?.recycle()
                velocityTracker = null
            }
        }
        return false
    }

    override fun onTouchEvent(ev: MotionEvent): Boolean {
        if (velocityTracker == null) velocityTracker = VelocityTracker.obtain()
        velocityTracker?.addMovement(ev)

        when (ev.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downX = ev.x
                downY = ev.y
                lastX = ev.x
                lastY = ev.y
                dragMode = DragMode.NONE
                return true
            }

            MotionEvent.ACTION_MOVE -> {
                if (dragMode == DragMode.NONE) {
                    tryStartDrag(ev)
                }
                when (dragMode) {
                    DragMode.HORIZONTAL -> {
                        val deltaX = (lastX - ev.x).roundToInt()
                        lastX = ev.x
                        val maxScroll = width * 2
                        val targetX = (scrollX + deltaX).coerceIn(0, maxScroll)
                        scrollTo(targetX, 0)
                        syncOverlaysToScrollX()
                        updateDots(targetX.toFloat() / width.coerceAtLeast(1))
                    }
                    DragMode.VERTICAL_OPEN_ALL_APPS, DragMode.VERTICAL_CLOSE_ALL_APPS -> {
                        val deltaY = ev.y - lastY
                        lastY = ev.y
                        val nextY = (allAppsView.translationY + deltaY).coerceIn(0f, height.toFloat())
                        allAppsView.translationY = nextY
                    }
                    DragMode.NONE -> Unit
                }
            }

            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                velocityTracker?.computeCurrentVelocity(1000, maxFlingVelocity.toFloat())
                val vx = velocityTracker?.xVelocity ?: 0f
                val vy = velocityTracker?.yVelocity ?: 0f
                velocityTracker?.recycle()
                velocityTracker = null

                when (dragMode) {
                    DragMode.HORIZONTAL -> finishHorizontalDrag(vx)
                    DragMode.VERTICAL_OPEN_ALL_APPS -> finishVerticalOpenDrag(vy)
                    DragMode.VERTICAL_CLOSE_ALL_APPS -> finishVerticalCloseDrag(vy)
                    DragMode.NONE -> setHardwareLayers(false)
                }
                dragMode = DragMode.NONE
            }
        }
        return true
    }

    private fun finishHorizontalDrag(velocityX: Float) {
        val w = width.coerceAtLeast(1)
        val pageOffset = scrollX.toFloat() / w - currentPage

        val targetPage = when {
            velocityX < -minFlingVelocity * 1.2f -> (currentPage + 1).coerceAtMost(2)
            velocityX > minFlingVelocity * 1.2f -> (currentPage - 1).coerceAtLeast(0)
            pageOffset > 0.16f -> (currentPage + 1).coerceAtMost(2)
            pageOffset < -0.16f -> (currentPage - 1).coerceAtLeast(0)
            else -> currentPage
        }
        smoothScrollToPage(targetPage)
    }

    fun smoothScrollToPage(page: Int, immediate: Boolean = false) {
        val clamped = page.coerceIn(0, 2)
        if (clamped != currentPage) {
            onPageLeaving(currentPage)
        }
        currentPage = clamped
        val targetX = clamped * width
        if (immediate || width == 0) {
            scroller.abortAnimation()
            scrollTo(targetX, 0)
            syncOverlaysToScrollX()
            updateDots(clamped.toFloat())
            setHardwareLayers(false)
            onPageSettled(clamped)
            return
        }
        val dx = targetX - scrollX
        if (dx == 0) {
            setHardwareLayers(false)
            updateDots(clamped.toFloat())
            onPageSettled(clamped)
            return
        }
        setHardwareLayers(true)
        val duration = (abs(dx).toFloat() / width.coerceAtLeast(1) * 180f).roundToInt().coerceIn(85, 200)
        scroller.startScroll(scrollX, 0, dx, 0, duration)
        postInvalidateOnAnimation()
    }

    override fun computeScroll() {
        if (scroller.computeScrollOffset()) {
            scrollTo(scroller.currX, 0)
            syncOverlaysToScrollX()
            updateDots(scroller.currX.toFloat() / width.coerceAtLeast(1))
            postInvalidateOnAnimation()
        } else if (layersActive && dragMode == DragMode.NONE) {
            setHardwareLayers(false)
            syncOverlaysToScrollX()
            updateDots(currentPage.toFloat())
            onPageSettled(currentPage)
        }
    }

    private fun finishVerticalOpenDrag(velocityY: Float) {
        val draggedFraction = 1f - (allAppsView.translationY / height.coerceAtLeast(1))
        val shouldOpen = velocityY < -minFlingVelocity * 1.2f || draggedFraction > 0.18f
        if (shouldOpen) snapAllAppsOpen() else snapAllAppsClosed()
    }

    private fun finishVerticalCloseDrag(velocityY: Float) {
        val draggedFraction = allAppsView.translationY / height.coerceAtLeast(1)
        val shouldClose = velocityY > minFlingVelocity * 1.2f || draggedFraction > 0.18f
        if (shouldClose) snapAllAppsClosed() else snapAllAppsOpen()
    }

    fun openAllAppsImmediate() {
        if (isAllAppsOpen) return
        allAppsView.animate().cancel()
        allAppsView.translationX = scrollX.toFloat()
        allAppsView.translationY = height * 0.22f
        allAppsView.alpha = 1f
        allAppsView.visibility = VISIBLE
        allAppsView.setLayerType(LAYER_TYPE_HARDWARE, null)
        snapAllAppsOpen()
    }

    private fun snapAllAppsOpen() {
        val wasOpen = isAllAppsOpen
        isAllAppsOpen = true
        if (!wasOpen) onAllAppsOpened()
        allAppsView.animate()
            .translationY(0f)
            .setDuration(115L)
            .setInterpolator(DecelerateInterpolator(1.5f))
            .withEndAction {
                allAppsView.setLayerType(LAYER_TYPE_NONE, null)
            }
            .start()
    }

    fun snapAllAppsClosed() {
        isAllAppsOpen = false
        allAppsView.setLayerType(LAYER_TYPE_HARDWARE, null)
        allAppsView.animate()
            .translationY(height.toFloat())
            .setDuration(115L)
            .setInterpolator(DecelerateInterpolator(1.5f))
            .withEndAction {
                allAppsView.visibility = GONE
                allAppsView.setLayerType(LAYER_TYPE_NONE, null)
                onAllAppsClosed()
            }
            .start()
    }
}
