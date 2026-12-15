package com.objstudio.obj

import java.util.Locale
import java.util.StringTokenizer
import kotlin.math.cos
import kotlin.math.sin

class EditRecord(val idx: IntArray, val before: FloatArray, val after: FloatArray)

private class FList {
    var a = FloatArray(1024)
    var n = 0
    fun add(v: Float) { if (n == a.size) a = a.copyOf(n * 2); a[n++] = v }
    fun toArray(): FloatArray = a.copyOf(n)
}

private class IList {
    var a = IntArray(1024)
    var n = 0
    fun add(v: Int) { if (n == a.size) a = a.copyOf(n * 2); a[n++] = v }
    fun toArray(): IntArray = a.copyOf(n)
}

/**
 * Modelo OBJ que guarda TODAS as linhas originais. Na exportacao, so as linhas
 * de vertices realmente alteradas sao reescritas; o resto sai identico ao original.
 */
class ObjModel(text: String) {
    private val lines: Array<String> = text.split("\n").toTypedArray()
    val mtlLibs = ArrayList<String>()
    private val undoStack = ArrayList<EditRecord>()
    private val redoStack = ArrayList<EditRecord>()

    val vCount: Int
    val pos: FloatArray
    private val orig: FloatArray
    private val vLine: IntArray
    val fCount: Int
    val faceStart: IntArray
    val faceIdx: IntArray
    val triCount: Int
    val tris: IntArray
    val triFace: IntArray

    init {
        val vf = FList()
        val vl = IList()
        val fs = IList()
        val fi = IList()
        var nv = 0
        for (li in lines.indices) {
            val l = lines[li]
            if (l.length < 2) continue
            val c = l[0]
            val c1 = l[1]
            if (c == 'v' && (c1 == ' ' || c1 == '\t')) {
                val st = StringTokenizer(l)
                st.nextToken()
                if (st.countTokens() < 3) throw IllegalArgumentException("Linha ${li + 1}: vértice incompleto")
                try {
                    vf.add(st.nextToken().toFloat())
                    vf.add(st.nextToken().toFloat())
                    vf.add(st.nextToken().toFloat())
                } catch (e: NumberFormatException) {
                    throw IllegalArgumentException("Linha ${li + 1}: número inválido")
                }
                vl.add(li)
                nv++
            } else if (c == 'f' && (c1 == ' ' || c1 == '\t')) {
                val st = StringTokenizer(l)
                st.nextToken()
                val n = st.countTokens()
                if (n < 3) continue
                fs.add(fi.n)
                for (k in 0 until n) {
                    val tok = st.nextToken()
                    val s = tok.indexOf('/')
                    val raw = try {
                        (if (s < 0) tok else tok.substring(0, s)).toInt()
                    } catch (e: NumberFormatException) {
                        throw IllegalArgumentException("Linha ${li + 1}: índice de face inválido")
                    }
                    val idx = if (raw < 0) nv + raw else raw - 1
                    if (idx < 0) throw IllegalArgumentException("Linha ${li + 1}: índice de face fora do intervalo")
                    fi.add(idx)
                }
            } else if (l.startsWith("mtllib ")) {
                mtlLibs.add(l.substring(7).trim())
            }
        }
        if (nv == 0) throw IllegalArgumentException("Nenhum vértice encontrado no arquivo")
        fs.add(fi.n)
        val fsA = fs.toArray()
        val fiA = fi.toArray()
        for (i in fiA) if (i >= nv) throw IllegalArgumentException("Face referencia vértice inexistente ($i)")
        val fc = fsA.size - 1

        var tc = 0
        for (f in 0 until fc) tc += (fsA[f + 1] - fsA[f]) - 2
        val tr = IntArray(tc * 3)
        val tf = IntArray(tc)
        var t = 0
        for (f in 0 until fc) {
            val s = fsA[f]
            val e = fsA[f + 1]
            for (k in s + 1 until e - 1) {
                tr[3 * t] = fiA[s]
                tr[3 * t + 1] = fiA[k]
                tr[3 * t + 2] = fiA[k + 1]
                tf[t] = f
                t++
            }
        }
        vCount = nv
        pos = vf.toArray()
        orig = pos.copyOf()
        vLine = vl.toArray()
        fCount = fc
        faceStart = fsA
        faceIdx = fiA
        triCount = tc
        tris = tr
        triFace = tf
    }

    /** [minX,minY,minZ,maxX,maxY,maxZ] */
    fun bounds(): FloatArray {
        val b = floatArrayOf(Float.MAX_VALUE, Float.MAX_VALUE, Float.MAX_VALUE, -Float.MAX_VALUE, -Float.MAX_VALUE, -Float.MAX_VALUE)
        for (i in 0 until vCount) {
            for (k in 0..2) {
                val v = pos[3 * i + k]
                if (v < b[k]) b[k] = v
                if (v > b[3 + k]) b[3 + k] = v
            }
        }
        return b
    }

    fun centroid(idx: IntArray): FloatArray {
        var x = 0.0; var y = 0.0; var z = 0.0
        for (i in idx) { x += pos[3 * i]; y += pos[3 * i + 1]; z += pos[3 * i + 2] }
        val n = if (idx.isEmpty()) 1 else idx.size
        return floatArrayOf((x / n).toFloat(), (y / n).toFloat(), (z / n).toFloat())
    }

    fun verticesOfFaces(selF: BooleanArray): IntArray {
        val mark = BooleanArray(vCount)
        var n = 0
        for (f in 0 until fCount) {
            if (!selF[f]) continue
            for (k in faceStart[f] until faceStart[f + 1]) {
                val v = faceIdx[k]
                if (!mark[v]) { mark[v] = true; n++ }
            }
        }
        val r = IntArray(n)
        var j = 0
        for (v in 0 until vCount) if (mark[v]) r[j++] = v
        return r
    }

    // ---- transformacoes: devolvem as novas posicoes (nao alteram o modelo) ----

    fun moved(idx: IntArray, dx: Float, dy: Float, dz: Float): FloatArray {
        val r = FloatArray(idx.size * 3)
        for (k in idx.indices) {
            val i = idx[k]
            r[3 * k] = pos[3 * i] + dx
            r[3 * k + 1] = pos[3 * i + 1] + dy
            r[3 * k + 2] = pos[3 * i + 2] + dz
        }
        return r
    }

    fun scaled(idx: IntArray, sx: Float, sy: Float, sz: Float): FloatArray {
        val c = centroid(idx)
        val r = FloatArray(idx.size * 3)
        for (k in idx.indices) {
            val i = idx[k]
            r[3 * k] = c[0] + (pos[3 * i] - c[0]) * sx
            r[3 * k + 1] = c[1] + (pos[3 * i + 1] - c[1]) * sy
            r[3 * k + 2] = c[2] + (pos[3 * i + 2] - c[2]) * sz
        }
        return r
    }

    /** Rotacao em graus em torno do centro da selecao, ordem X, Y, Z. */
    fun rotated(idx: IntArray, ax: Float, ay: Float, az: Float): FloatArray {
        val c = centroid(idx)
        val rad = Math.PI / 180.0
        val sx = sin(ax * rad).toFloat(); val cx = cos(ax * rad).toFloat()
        val sy = sin(ay * rad).toFloat(); val cy = cos(ay * rad).toFloat()
        val sz = sin(az * rad).toFloat(); val cz = cos(az * rad).toFloat()
        val r = FloatArray(idx.size * 3)
        for (k in idx.indices) {
            val i = idx[k]
            val x = pos[3 * i] - c[0]
            val y = pos[3 * i + 1] - c[1]
            val z = pos[3 * i + 2] - c[2]
            val y1 = y * cx - z * sx
            val z1 = y * sx + z * cx
            val x2 = x * cy + z1 * sy
            val z2 = -x * sy + z1 * cy
            val x3 = x2 * cz - y1 * sz
            val y3 = x2 * sz + y1 * cz
            r[3 * k] = c[0] + x3
            r[3 * k + 1] = c[1] + y3
            r[3 * k + 2] = c[2] + z2
        }
        return r
    }

    // ---- edicao com desfazer / refazer ----

    fun applyEdit(idx: IntArray, after: FloatArray) {
        val before = FloatArray(after.size)
        for (k in idx.indices) {
            val i = idx[k]
            for (a in 0..2) {
                before[3 * k + a] = pos[3 * i + a]
                pos[3 * i + a] = after[3 * k + a]
            }
        }
        undoStack.add(EditRecord(idx, before, after))
        if (undoStack.size > 100) undoStack.removeAt(0)
        redoStack.clear()
    }

    private fun write(idx: IntArray, arr: FloatArray) {
        for (k in idx.indices) {
            val i = idx[k]
            for (a in 0..2) pos[3 * i + a] = arr[3 * k + a]
        }
    }

    val canUndo: Boolean get() = undoStack.isNotEmpty()
    val canRedo: Boolean get() = redoStack.isNotEmpty()

    fun undo(): Boolean {
        if (undoStack.isEmpty()) return false
        val r = undoStack.removeAt(undoStack.size - 1)
        write(r.idx, r.before)
        redoStack.add(r)
        return true
    }

    fun redo(): Boolean {
        if (redoStack.isEmpty()) return false
        val r = redoStack.removeAt(redoStack.size - 1)
        write(r.idx, r.after)
        undoStack.add(r)
        return true
    }

    // ---- exportacao ----

    private fun changed(v: Int): Boolean =
        pos[3 * v] != orig[3 * v] || pos[3 * v + 1] != orig[3 * v + 1] || pos[3 * v + 2] != orig[3 * v + 2]

    private fun fmt(f: Float): String {
        val s = String.format(Locale.US, "%.6f", f.toDouble())
        return if (s == "-0.000000") "0.000000" else s
    }

    private fun rewriteVertex(line: String, v: Int): String {
        val cr = line.endsWith("\r")
        val body = if (cr) line.substring(0, line.length - 1) else line
        val toks = ArrayList<String>()
        val st = StringTokenizer(body)
        while (st.hasMoreTokens()) toks.add(st.nextToken())
        for (k in 0..2) {
            if (pos[3 * v + k] != orig[3 * v + k]) toks[1 + k] = fmt(pos[3 * v + k])
        }
        return toks.joinToString(" ") + (if (cr) "\r" else "")
    }

    /** Texto OBJ completo: linhas nao alteradas ficam byte a byte iguais ao original. */
    fun export(): String {
        val vertexOf = IntArray(lines.size) { -1 }
        for (v in 0 until vCount) vertexOf[vLine[v]] = v
        var cap = 0
        for (l in lines) cap += l.length + 1
        val sb = StringBuilder(cap)
        for (li in lines.indices) {
            if (li > 0) sb.append('\n')
            val v = vertexOf[li]
            if (v >= 0 && changed(v)) sb.append(rewriteVertex(lines[li], v)) else sb.append(lines[li])
        }
        return sb.toString()
    }
}
