package com.objstudio.gl

import com.objstudio.obj.ObjModel
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import kotlin.math.max
import kotlin.math.sqrt

class Geometry(
    val tri: FloatBuffer, val nrm: FloatBuffer, val triV: Int,
    val lines: FloatBuffer, val lineV: Int,
    val pts: FloatBuffer, val ptsV: Int
)

class SelMesh(val tri: FloatBuffer, val triV: Int, val pts: FloatBuffer, val ptsV: Int)

object MeshBuilder {
    private fun fb(n: Int): FloatBuffer =
        ByteBuffer.allocateDirect(max(n, 1) * 4).order(ByteOrder.nativeOrder()).asFloatBuffer()

    fun geometry(m: ObjModel): Geometry {
        val p = m.pos
        val tri = fb(m.triCount * 9)
        val nrm = fb(m.triCount * 9)
        for (t in 0 until m.triCount) {
            val a = m.tris[3 * t] * 3
            val b = m.tris[3 * t + 1] * 3
            val c = m.tris[3 * t + 2] * 3
            val ux = p[b] - p[a]; val uy = p[b + 1] - p[a + 1]; val uz = p[b + 2] - p[a + 2]
            val vx = p[c] - p[a]; val vy = p[c + 1] - p[a + 1]; val vz = p[c + 2] - p[a + 2]
            var nx = uy * vz - uz * vy
            var ny = uz * vx - ux * vz
            var nz = ux * vy - uy * vx
            val len = sqrt(nx * nx + ny * ny + nz * nz)
            if (len < 1e-12f) { nx = 0f; ny = 1f; nz = 0f } else { nx /= len; ny /= len; nz /= len }
            tri.put(p[a]).put(p[a + 1]).put(p[a + 2])
            tri.put(p[b]).put(p[b + 1]).put(p[b + 2])
            tri.put(p[c]).put(p[c + 1]).put(p[c + 2])
            for (k in 0 until 3) nrm.put(nx).put(ny).put(nz)
        }
        tri.position(0); nrm.position(0)

        val lines = fb(m.faceIdx.size * 6)
        for (f in 0 until m.fCount) {
            val s = m.faceStart[f]
            val e = m.faceStart[f + 1]
            for (k in s until e) {
                val i = m.faceIdx[k] * 3
                val j = m.faceIdx[if (k + 1 < e) k + 1 else s] * 3
                lines.put(p[i]).put(p[i + 1]).put(p[i + 2])
                lines.put(p[j]).put(p[j + 1]).put(p[j + 2])
            }
        }
        lines.position(0)

        val pts = fb(m.vCount * 3)
        pts.put(p, 0, m.vCount * 3)
        pts.position(0)
        return Geometry(tri, nrm, m.triCount * 3, lines, m.faceIdx.size * 2, pts, m.vCount)
    }

    fun selection(m: ObjModel, selV: BooleanArray, selF: BooleanArray, faceMode: Boolean): SelMesh {
        val p = m.pos
        var nt = 0
        var np = 0
        if (faceMode) {
            for (t in 0 until m.triCount) if (selF[m.triFace[t]]) nt++
        } else {
            for (v in 0 until m.vCount) if (selV[v]) np++
        }
        val tri = fb(nt * 9)
        val pts = fb(np * 3)
        if (faceMode) {
            for (t in 0 until m.triCount) {
                if (!selF[m.triFace[t]]) continue
                for (k in 0 until 3) {
                    val i = m.tris[3 * t + k] * 3
                    tri.put(p[i]).put(p[i + 1]).put(p[i + 2])
                }
            }
        } else {
            for (v in 0 until m.vCount) if (selV[v]) pts.put(p[3 * v]).put(p[3 * v + 1]).put(p[3 * v + 2])
        }
        tri.position(0); pts.position(0)
        return SelMesh(tri, nt * 3, pts, np)
    }
}
