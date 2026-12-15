package com.objstudio.obj

object Picking {
    /** Projeta todos os vertices: [sx, sy, zNdc] por vertice; zNdc = NaN se atras da camera. */
    fun project(m: ObjModel, mvp: FloatArray, w: Int, h: Int): FloatArray {
        val out = FloatArray(m.vCount * 3)
        val p = m.pos
        for (i in 0 until m.vCount) {
            val x = p[3 * i]; val y = p[3 * i + 1]; val z = p[3 * i + 2]
            val cw = mvp[3] * x + mvp[7] * y + mvp[11] * z + mvp[15]
            if (cw <= 1e-6f) { out[3 * i + 2] = Float.NaN; continue }
            val cx = mvp[0] * x + mvp[4] * y + mvp[8] * z + mvp[12]
            val cy = mvp[1] * x + mvp[5] * y + mvp[9] * z + mvp[13]
            val cz = mvp[2] * x + mvp[6] * y + mvp[10] * z + mvp[14]
            out[3 * i] = (cx / cw * 0.5f + 0.5f) * w
            out[3 * i + 1] = (1f - (cy / cw * 0.5f + 0.5f)) * h
            out[3 * i + 2] = cz / cw
        }
        return out
    }

    fun vertex(m: ObjModel, s: FloatArray, tx: Float, ty: Float, radius: Float): Int {
        var best = -1
        var bs = Float.MAX_VALUE
        val r2 = radius * radius
        for (i in 0 until m.vCount) {
            val z = s[3 * i + 2]
            if (z.isNaN()) continue
            val dx = s[3 * i] - tx
            val dy = s[3 * i + 1] - ty
            val d2 = dx * dx + dy * dy
            if (d2 > r2) continue
            val score = d2 / r2 + 0.3f * (z + 1f) * 0.5f
            if (score < bs) { bs = score; best = i }
        }
        return best
    }

    private fun side(px: Float, py: Float, ax: Float, ay: Float, bx: Float, by: Float): Float =
        (px - bx) * (ay - by) - (ax - bx) * (py - by)

    /** Devolve o indice do poligono (face) mais proximo da camera sob o toque, ou -1. */
    fun face(m: ObjModel, s: FloatArray, tx: Float, ty: Float): Int {
        var best = -1
        var bestZ = Float.MAX_VALUE
        for (t in 0 until m.triCount) {
            val a = m.tris[3 * t]; val b = m.tris[3 * t + 1]; val c = m.tris[3 * t + 2]
            val za = s[3 * a + 2]; val zb = s[3 * b + 2]; val zc = s[3 * c + 2]
            if (za.isNaN() || zb.isNaN() || zc.isNaN()) continue
            val ax = s[3 * a]; val ay = s[3 * a + 1]
            val bx = s[3 * b]; val by = s[3 * b + 1]
            val cx = s[3 * c]; val cy = s[3 * c + 1]
            val d1 = side(tx, ty, ax, ay, bx, by)
            val d2 = side(tx, ty, bx, by, cx, cy)
            val d3 = side(tx, ty, cx, cy, ax, ay)
            val neg = d1 < 0 || d2 < 0 || d3 < 0
            val posi = d1 > 0 || d2 > 0 || d3 > 0
            if (neg && posi) continue
            val z = (za + zb + zc) / 3f
            if (z < bestZ) { bestZ = z; best = t }
        }
        return if (best < 0) -1 else m.triFace[best]
    }
}
