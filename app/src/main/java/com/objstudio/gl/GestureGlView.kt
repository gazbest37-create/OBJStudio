package com.objstudio.gl

import android.content.Context
import android.opengl.GLSurfaceView
import android.view.MotionEvent
import android.view.ScaleGestureDetector
import android.view.ViewConfiguration
import kotlin.math.hypot

class GestureGlView(ctx: Context, val renderer: ModelRenderer) : GLSurfaceView(ctx) {
    var onTap: ((Float, Float) -> Unit)? = null

    private val scale = ScaleGestureDetector(ctx, object : ScaleGestureDetector.SimpleOnScaleGestureListener() {
        override fun onScale(d: ScaleGestureDetector): Boolean {
            renderer.zoom(1f / d.scaleFactor)
            requestRender()
            return true
        }
    })
    private val slop = ViewConfiguration.get(ctx).scaledTouchSlop.toFloat()
    private var lx = 0f
    private var ly = 0f
    private var downX = 0f
    private var downY = 0f
    private var downT = 0L
    private var moved = false
    private var multi = false

    init {
        setEGLContextClientVersion(2)
        setEGLConfigChooser(8, 8, 8, 8, 16, 0)
        preserveEGLContextOnPause = true
        setRenderer(renderer)
        renderMode = RENDERMODE_WHEN_DIRTY
    }

    private fun cx(e: MotionEvent): Float { var s = 0f; for (i in 0 until e.pointerCount) s += e.getX(i); return s / e.pointerCount }
    private fun cy(e: MotionEvent): Float { var s = 0f; for (i in 0 until e.pointerCount) s += e.getY(i); return s / e.pointerCount }

    override fun onTouchEvent(e: MotionEvent): Boolean {
        scale.onTouchEvent(e)
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                lx = e.x; ly = e.y; downX = e.x; downY = e.y
                downT = e.eventTime; moved = false; multi = false
            }
            MotionEvent.ACTION_POINTER_DOWN -> {
                multi = true
                lx = cx(e); ly = cy(e)
            }
            MotionEvent.ACTION_POINTER_UP -> {
                // ignora o dedo restante ate soltar, evitando saltos de camera
                multi = true
                lx = Float.NaN
            }
            MotionEvent.ACTION_MOVE -> {
                if (e.pointerCount == 1 && !multi) {
                    if (hypot(e.x - downX, e.y - downY) > slop) moved = true
                    if (moved) {
                        renderer.rotate(e.x - lx, e.y - ly)
                        requestRender()
                    }
                    lx = e.x; ly = e.y
                } else if (e.pointerCount >= 2) {
                    val x = cx(e); val y = cy(e)
                    if (!lx.isNaN()) {
                        renderer.pan(x - lx, y - ly, height)
                        requestRender()
                    }
                    lx = x; ly = y
                }
            }
            MotionEvent.ACTION_UP -> {
                if (!moved && !multi && e.eventTime - downT < 400) onTap?.invoke(e.x, e.y)
            }
        }
        return true
    }
}
