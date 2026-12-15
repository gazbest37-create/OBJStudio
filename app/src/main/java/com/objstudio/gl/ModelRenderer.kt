package com.objstudio.gl

import android.opengl.GLES20
import android.opengl.GLSurfaceView
import android.opengl.Matrix
import java.nio.FloatBuffer
import javax.microedition.khronos.egl.EGLConfig
import javax.microedition.khronos.opengles.GL10
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.tan

class ModelRenderer : GLSurfaceView.Renderer {
    @Volatile var pendingGeo: Geometry? = null
    @Volatile var pendingSel: SelMesh? = null

    @Volatile var yaw = 0.6f
    @Volatile var pitch = 0.3f
    @Volatile var dist = 3f
    @Volatile var tx = 0f
    @Volatile var ty = 0f
    @Volatile var tz = 0f
    @Volatile var radius = 1f

    /** 0 = solido, 1 = solido + malha, 2 = wireframe */
    @Volatile var drawMode = 0
    @Volatile var showPoints = true
    @Volatile var lightAz = 0.8f
    @Volatile var lightInt = 1f

    private var geo: Geometry? = null
    private var sel: SelMesh? = null
    private var prog = 0
    private var aPos = 0
    private var aNrm = 0
    private var uMvp = 0
    private var uColor = 0
    private var uLit = 0
    private var uLight = 0
    private var uInt = 0
    private var uPt = 0
    private var vw = 1
    private var vh = 1

    companion object {
        const val FOV = 45f
        const val MAX_PITCH = 1.5698f
        private const val VS = """
uniform mat4 uMvp; uniform float uPt;
attribute vec3 aPos; attribute vec3 aNrm;
varying vec3 vN;
void main(){ gl_Position = uMvp * vec4(aPos,1.0); vN = aNrm; gl_PointSize = uPt; }
"""
        private const val FS = """
precision mediump float;
uniform vec4 uColor; uniform float uLit; uniform vec3 uLight; uniform float uInt;
varying vec3 vN;
void main(){
  if (uLit > 0.5) {
    float d = abs(dot(normalize(vN), uLight));
    float k = 0.28 + 0.72 * d * uInt;
    gl_FragColor = vec4(uColor.rgb * k, uColor.a);
  } else { gl_FragColor = uColor; }
}
"""
    }

    fun fit(b: FloatArray) {
        tx = (b[0] + b[3]) / 2f; ty = (b[1] + b[4]) / 2f; tz = (b[2] + b[5]) / 2f
        val dx = b[3] - b[0]; val dy = b[4] - b[1]; val dz = b[5] - b[2]
        radius = max(sqrt(dx * dx + dy * dy + dz * dz) / 2f, 1e-4f)
        dist = radius / sin(Math.toRadians(FOV / 2.0)).toFloat() * 1.1f
    }

    fun zoom(factor: Float) {
        dist = (dist * factor).coerceIn(radius * 0.05f, radius * 40f)
    }

    fun rotate(dx: Float, dy: Float) {
        yaw -= dx * 0.008f
        pitch = (pitch + dy * 0.008f).coerceIn(-1.55f, 1.55f)
    }

    fun pan(dx: Float, dy: Float, viewH: Int) {
        val cp = cos(pitch)
        val fx = -cp * sin(yaw)
        val fy = -sin(pitch)
        val fz = -cp * cos(yaw)
        // right = f x up(0,1,0)
        var rx = -fz
        var rz = fx
        val rl = max(sqrt(rx * rx + rz * rz), 1e-6f)
        rx /= rl; rz /= rl
        // u = right x f
        val ux = 0f * fz - rz * fy
        val uy = rz * fx - rx * fz
        val uz = rx * fy - 0f * fx
        val k = 2f * dist * tan(Math.toRadians(FOV / 2.0)).toFloat() / max(viewH, 1)
        tx += (-rx * dx + ux * dy) * k
        ty += (uy * dy) * k
        tz += (-rz * dx + uz * dy) * k
    }

    fun computeMvp(w: Int, h: Int, out: FloatArray) {
        val p = FloatArray(16)
        val v = FloatArray(16)
        val aspect = w.toFloat() / max(h, 1)
        val near = max(radius * 0.01f, 1e-5f)
        val far = (dist + radius) * 3f
        Matrix.perspectiveM(p, 0, FOV, aspect, near, far)
        val cp = cos(pitch)
        val ex = tx + dist * cp * sin(yaw)
        val ey = ty + dist * sin(pitch)
        val ez = tz + dist * cp * cos(yaw)
        Matrix.setLookAtM(v, 0, ex, ey, ez, tx, ty, tz, 0f, 1f, 0f)
        Matrix.multiplyMM(out, 0, p, 0, v, 0)
    }

    private fun shader(type: Int, src: String): Int {
        val s = GLES20.glCreateShader(type)
        GLES20.glShaderSource(s, src)
        GLES20.glCompileShader(s)
        val ok = IntArray(1)
        GLES20.glGetShaderiv(s, GLES20.GL_COMPILE_STATUS, ok, 0)
        if (ok[0] == 0) throw RuntimeException("Shader: " + GLES20.glGetShaderInfoLog(s))
        return s
    }

    override fun onSurfaceCreated(gl: GL10?, config: EGLConfig?) {
        GLES20.glClearColor(0.063f, 0.071f, 0.086f, 1f)
        prog = GLES20.glCreateProgram()
        GLES20.glAttachShader(prog, shader(GLES20.GL_VERTEX_SHADER, VS))
        GLES20.glAttachShader(prog, shader(GLES20.GL_FRAGMENT_SHADER, FS))
        GLES20.glLinkProgram(prog)
        aPos = GLES20.glGetAttribLocation(prog, "aPos")
        aNrm = GLES20.glGetAttribLocation(prog, "aNrm")
        uMvp = GLES20.glGetUniformLocation(prog, "uMvp")
        uColor = GLES20.glGetUniformLocation(prog, "uColor")
        uLit = GLES20.glGetUniformLocation(prog, "uLit")
        uLight = GLES20.glGetUniformLocation(prog, "uLight")
        uInt = GLES20.glGetUniformLocation(prog, "uInt")
        uPt = GLES20.glGetUniformLocation(prog, "uPt")
        GLES20.glDepthFunc(GLES20.GL_LEQUAL)
    }

    override fun onSurfaceChanged(gl: GL10?, width: Int, height: Int) {
        vw = width; vh = height
        GLES20.glViewport(0, 0, width, height)
    }

    private fun attr(loc: Int, buf: FloatBuffer) {
        buf.position(0)
        GLES20.glEnableVertexAttribArray(loc)
        GLES20.glVertexAttribPointer(loc, 3, GLES20.GL_FLOAT, false, 0, buf)
    }

    private fun draw(mode: Int, pos: FloatBuffer, count: Int, nrm: FloatBuffer?,
                     r: Float, g: Float, b: Float, pt: Float = 1f) {
        if (count <= 0) return
        attr(aPos, pos)
        if (nrm != null) {
            attr(aNrm, nrm)
            GLES20.glUniform1f(uLit, 1f)
        } else {
            GLES20.glDisableVertexAttribArray(aNrm)
            GLES20.glVertexAttrib3f(aNrm, 0f, 1f, 0f)
            GLES20.glUniform1f(uLit, 0f)
        }
        GLES20.glUniform4f(uColor, r, g, b, 1f)
        GLES20.glUniform1f(uPt, pt)
        GLES20.glDrawArrays(mode, 0, count)
    }

    override fun onDrawFrame(gl: GL10?) {
        pendingGeo?.let { geo = it; pendingGeo = null }
        pendingSel?.let { sel = it; pendingSel = null }
        GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT or GLES20.GL_DEPTH_BUFFER_BIT)
        val g = geo ?: return
        val mvp = FloatArray(16)
        computeMvp(vw, vh, mvp)
        GLES20.glUseProgram(prog)
        GLES20.glUniformMatrix4fv(uMvp, 1, false, mvp, 0)
        val az = lightAz
        val el = 0.7f
        GLES20.glUniform3f(uLight, cos(el) * sin(az), sin(el), cos(el) * cos(az))
        GLES20.glUniform1f(uInt, lightInt)
        GLES20.glEnable(GLES20.GL_DEPTH_TEST)
        val mode = drawMode

        if (mode != 2) {
            GLES20.glEnable(GLES20.GL_POLYGON_OFFSET_FILL)
            GLES20.glPolygonOffset(1f, 1f)
            draw(GLES20.GL_TRIANGLES, g.tri, g.triV, g.nrm, 0.72f, 0.77f, 0.84f)
            GLES20.glDisable(GLES20.GL_POLYGON_OFFSET_FILL)
        }
        if (mode == 1) draw(GLES20.GL_LINES, g.lines, g.lineV, null, 0.12f, 0.16f, 0.26f)
        if (mode == 2) draw(GLES20.GL_LINES, g.lines, g.lineV, null, 0.62f, 0.80f, 1f)

        val s = sel
        if (s != null && s.triV > 0) {
            GLES20.glEnable(GLES20.GL_POLYGON_OFFSET_FILL)
            GLES20.glPolygonOffset(-1f, -1f)
            draw(GLES20.GL_TRIANGLES, s.tri, s.triV, null, 1f, 0.54f, 0.12f)
            GLES20.glDisable(GLES20.GL_POLYGON_OFFSET_FILL)
        }
        if (showPoints) {
            if (mode == 2) GLES20.glDisable(GLES20.GL_DEPTH_TEST)
            draw(GLES20.GL_POINTS, g.pts, g.ptsV, null, 0.30f, 0.64f, 1f, 6f)
        }
        if (s != null && s.ptsV > 0) {
            GLES20.glDisable(GLES20.GL_DEPTH_TEST)
            draw(GLES20.GL_POINTS, s.pts, s.ptsV, null, 1f, 0.54f, 0.12f, 14f)
        }
    }
}
