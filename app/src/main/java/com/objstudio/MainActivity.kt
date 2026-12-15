package com.objstudio

import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.DocumentsContract
import android.provider.OpenableColumns
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.WindowInsets
import android.view.inputmethod.EditorInfo
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.SeekBar
import android.widget.TextView
import android.widget.Toast
import com.objstudio.gl.GestureGlView
import com.objstudio.gl.MeshBuilder
import com.objstudio.gl.ModelRenderer
import com.objstudio.obj.ObjModel
import com.objstudio.obj.Picking
import java.util.Locale

class MainActivity : Activity() {

    private enum class Tool { SELECT, MOVE, ROTATE, SCALE }

    private val BG = 0xFF101216.toInt()
    private val PANEL = 0xFF1A1D23.toInt()
    private val PANEL2 = 0xFF2A2F38.toInt()
    private val ACCENT = 0xFF2A6FDB.toInt()
    private val TXT = 0xFFE6E9EF.toInt()
    private val DIM = 0xFF8B93A1.toInt()
    private val MATCH = ViewGroup.LayoutParams.MATCH_PARENT
    private val WRAP = ViewGroup.LayoutParams.WRAP_CONTENT

    private lateinit var gl: GestureGlView
    private lateinit var renderer: ModelRenderer
    private var model: ObjModel? = null
    private var fileName = "modelo.obj"
    private var selV = BooleanArray(0)
    private var selF = BooleanArray(0)
    private var faceMode = false
    private var multi = false
    private var tool = Tool.SELECT
    private var sourceTree: Uri? = null
    private val mvp = FloatArray(16)

    private lateinit var btnUndo: TextView
    private lateinit var btnRedo: TextView
    private lateinit var btnInfo: TextView
    private lateinit var btnMode: TextView
    private lateinit var btnMulti: TextView
    private lateinit var btnLight: TextView
    private lateinit var btnVertex: TextView
    private lateinit var btnFace: TextView
    private lateinit var btnMove: TextView
    private lateinit var btnRot: TextView
    private lateinit var btnScale: TextView
    private lateinit var infoView: TextView
    private lateinit var lightPanel: LinearLayout
    private lateinit var propsPanel: LinearLayout
    private lateinit var propsTitle: TextView
    private lateinit var ex: EditText
    private lateinit var ey: EditText
    private lateinit var ez: EditText
    private lateinit var stepEt: EditText

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    private fun roundBg(color: Int, r: Int = 10) = GradientDrawable().apply {
        setColor(color); cornerRadius = dp(r).toFloat()
    }

    private fun button(label: String, onClick: () -> Unit): TextView = TextView(this).apply {
        text = label; setTextColor(TXT); textSize = 13f; gravity = Gravity.CENTER
        minHeight = dp(44); minWidth = dp(44); setPadding(dp(12), 0, dp(12), 0)
        background = roundBg(PANEL2); isClickable = true
        setOnClickListener { onClick() }
    }

    private fun setActive(v: TextView, on: Boolean) { v.background = roundBg(if (on) ACCENT else PANEL2) }

    @Suppress("DEPRECATION")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = BG
        window.navigationBarColor = BG
        renderer = ModelRenderer()
        gl = GestureGlView(this, renderer)
        gl.onTap = { x, y -> handleTap(x, y) }

        val root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setBackgroundColor(BG) }
        root.setOnApplyWindowInsetsListener { v, ins ->
            if (Build.VERSION.SDK_INT >= 30) {
                val i = ins.getInsets(WindowInsets.Type.systemBars() or WindowInsets.Type.ime())
                v.setPadding(i.left, i.top, i.right, i.bottom)
            } else {
                v.setPadding(ins.systemWindowInsetLeft, ins.systemWindowInsetTop,
                    ins.systemWindowInsetRight, ins.systemWindowInsetBottom)
            }
            ins
        }

        // ---------- menu superior ----------
        val top = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(8), dp(6), dp(8), dp(6)); setBackgroundColor(PANEL)
        }
        top.addView(TextView(this).apply {
            text = "OBJ Studio"; setTextColor(TXT); textSize = 17f; typeface = Typeface.DEFAULT_BOLD
        }, LinearLayout.LayoutParams(0, WRAP, 1f))
        fun addTop(v: View) = top.addView(v, LinearLayout.LayoutParams(WRAP, WRAP).apply { marginStart = dp(6) })
        addTop(button("Abrir") { openObj() })
        addTop(button("Exportar") { exportObj() })
        btnUndo = button("↶") { doUndo() }.also { it.textSize = 18f; addTop(it) }
        btnRedo = button("↷") { doRedo() }.also { it.textSize = 18f; addTop(it) }
        btnInfo = button("Info") { toggle(infoView, btnInfo) }.also { addTop(it) }
        root.addView(top, LinearLayout.LayoutParams(MATCH, WRAP))

        // ---------- area 3D + sobreposicoes ----------
        val center = FrameLayout(this)
        center.addView(gl, FrameLayout.LayoutParams(MATCH, MATCH))

        val chipsRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; setPadding(dp(6), dp(6), dp(6), dp(6)) }
        fun chip(label: String, cb: () -> Unit): TextView {
            val b = button(label, cb); b.minHeight = dp(40)
            chipsRow.addView(b, LinearLayout.LayoutParams(WRAP, WRAP).apply { marginEnd = dp(6) })
            return b
        }
        btnMode = chip("Sólido") { cycleMode() }
        chip("Frente") { setView(0f, 0f) }
        chip("Trás") { setView(Math.PI.toFloat(), 0f) }
        chip("Lado") { setView((Math.PI / 2).toFloat(), 0f) }
        chip("Topo") { setView(0f, ModelRenderer.MAX_PITCH) }
        chip("Centralizar") { model?.let { renderer.fit(it.bounds()); gl.requestRender() } }
        btnLight = chip("Luz") { toggle(lightPanel, btnLight) }
        btnMulti = chip("Múltipla") { multi = !multi; setActive(btnMulti, multi) }
        chip("Todos") { selectAll(true) }
        chip("Limpar") { selectAll(false) }
        center.addView(HorizontalScrollView(this).apply {
            isHorizontalScrollBarEnabled = false; addView(chipsRow)
        }, FrameLayout.LayoutParams(MATCH, WRAP, Gravity.TOP))

        lightPanel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; background = roundBg(0xEE1A1D23.toInt()); setPadding(dp(10), dp(8), dp(10), dp(8))
            visibility = View.GONE
        }
        lightPanel.addView(label("Direção da luz"))
        lightPanel.addView(seek(13) { renderer.lightAz = it / 100f * 6.2832f; gl.requestRender() })
        lightPanel.addView(label("Intensidade"))
        lightPanel.addView(seek(70) { renderer.lightInt = 0.3f + it / 100f * 1.2f; gl.requestRender() })
        center.addView(lightPanel, FrameLayout.LayoutParams(dp(170), WRAP, Gravity.TOP or Gravity.START).apply {
            topMargin = dp(56); marginStart = dp(6)
        })

        infoView = TextView(this).apply {
            setTextColor(TXT); textSize = 12f; background = roundBg(0xEE1A1D23.toInt()); setPadding(dp(10), dp(8), dp(10), dp(8))
            visibility = View.GONE
        }
        center.addView(infoView, FrameLayout.LayoutParams(WRAP, WRAP, Gravity.TOP or Gravity.END).apply {
            topMargin = dp(56); marginEnd = dp(6)
        })

        // ---------- painel de propriedades ----------
        propsPanel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; setBackgroundColor(0xF01A1D23.toInt()); setPadding(dp(10), dp(8), dp(10), dp(8))
            visibility = View.GONE
        }
        propsTitle = TextView(this).apply { setTextColor(TXT); textSize = 13f; typeface = Typeface.DEFAULT_BOLD }
        propsPanel.addView(propsTitle)
        ex = numField(); ey = numField(); ez = numField()
        propsPanel.addView(axisRow("X", ex, 0xFFFF5C5C.toInt()))
        propsPanel.addView(axisRow("Y", ey, 0xFF5CFF8A.toInt()))
        propsPanel.addView(axisRow("Z", ez, 0xFF5C9DFF.toInt()))
        val actions = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        actions.addView(TextView(this).apply { text = "Passo"; setTextColor(DIM); textSize = 12f; setPadding(0, 0, dp(8), 0) })
        stepEt = numField()
        actions.addView(stepEt, LinearLayout.LayoutParams(dp(90), WRAP))
        actions.addView(button("Aplicar") { applyEdit() }.also { it.background = roundBg(ACCENT) },
            LinearLayout.LayoutParams(0, WRAP, 1f).apply { marginStart = dp(10) })
        propsPanel.addView(actions, LinearLayout.LayoutParams(MATCH, WRAP).apply { topMargin = dp(6) })
        center.addView(propsPanel, FrameLayout.LayoutParams(MATCH, WRAP, Gravity.BOTTOM))

        root.addView(center, LinearLayout.LayoutParams(MATCH, 0, 1f))

        // ---------- barra inferior ----------
        val bottom = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL; setBackgroundColor(PANEL); setPadding(dp(4), dp(6), dp(4), dp(6))
        }
        fun tb(label: String, cb: () -> Unit): TextView {
            val b = button(label, cb)
            bottom.addView(b, LinearLayout.LayoutParams(0, WRAP, 1f).apply { marginStart = dp(3); marginEnd = dp(3) })
            return b
        }
        btnVertex = tb("• Vértice") { setSelMode(false) }
        btnFace = tb("▲ Face") { setSelMode(true) }
        btnMove = tb("✥ Mover") { setTool(Tool.MOVE) }
        btnRot = tb("⟳ Girar") { setTool(Tool.ROTATE) }
        btnScale = tb("⤢ Escala") { setTool(Tool.SCALE) }
        root.addView(bottom, LinearLayout.LayoutParams(MATCH, WRAP))

        setContentView(root)
        renderer.showPoints = true
        refreshToolButtons()
        updateAll()
    }

    // ---------- helpers de UI ----------

    private fun label(t: String) = TextView(this).apply { text = t; setTextColor(DIM); textSize = 12f }

    private fun seek(init: Int, cb: (Int) -> Unit) = SeekBar(this).apply {
        max = 100; progress = init
        setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(s: SeekBar?, p: Int, fromUser: Boolean) { cb(p) }
            override fun onStartTrackingTouch(s: SeekBar?) {}
            override fun onStopTrackingTouch(s: SeekBar?) {}
        })
    }

    private fun numField() = EditText(this).apply {
        inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL or InputType.TYPE_NUMBER_FLAG_SIGNED
        setTextColor(TXT); textSize = 15f; gravity = Gravity.CENTER; setSingleLine()
        imeOptions = EditorInfo.IME_ACTION_DONE; minHeight = dp(44); background = roundBg(PANEL2)
    }

    private fun axisRow(name: String, et: EditText, color: Int): LinearLayout {
        val r = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        r.addView(TextView(this).apply { text = name; setTextColor(color); textSize = 16f; typeface = Typeface.DEFAULT_BOLD; gravity = Gravity.CENTER },
            LinearLayout.LayoutParams(dp(28), WRAP))
        r.addView(button("−") { adjust(et, -1) })
        r.addView(et, LinearLayout.LayoutParams(0, WRAP, 1f).apply { marginStart = dp(6); marginEnd = dp(6) })
        r.addView(button("+") { adjust(et, 1) })
        r.layoutParams = LinearLayout.LayoutParams(MATCH, WRAP).apply { topMargin = dp(4) }
        return r
    }

    private fun toggle(v: View, b: TextView) {
        val show = v.visibility != View.VISIBLE
        v.visibility = if (show) View.VISIBLE else View.GONE
        setActive(b, show)
        if (v === infoView) updateAll()
    }

    private fun f4(f: Float) = String.format(Locale.US, "%.4f", f)
    private fun num(et: EditText): Float? = et.text.toString().trim().replace(',', '.').toFloatOrNull()
    private fun toast(s: String) = Toast.makeText(this, s, Toast.LENGTH_LONG).show()

    private fun adjust(et: EditText, sign: Int) {
        val step = num(stepEt) ?: 0f
        et.setText(f4((num(et) ?: 0f) + sign * step))
    }

    // ---------- modos e ferramentas ----------

    private fun cycleMode() {
        renderer.drawMode = (renderer.drawMode + 1) % 3
        btnMode.text = arrayOf("Sólido", "Sólido+Malha", "Wireframe")[renderer.drawMode]
        gl.requestRender()
    }

    private fun setView(yaw: Float, pitch: Float) {
        renderer.yaw = yaw; renderer.pitch = pitch; gl.requestRender()
    }

    private fun setSelMode(face: Boolean) {
        faceMode = face
        tool = Tool.SELECT
        selV.fill(false); selF.fill(false)
        renderer.showPoints = !face
        refreshToolButtons()
        onSelectionChanged()
        resetFields()
    }

    private fun setTool(t: Tool) {
        tool = t
        refreshToolButtons()
        resetFields()
        updateAll()
    }

    private fun refreshToolButtons() {
        setActive(btnVertex, tool == Tool.SELECT && !faceMode)
        setActive(btnFace, tool == Tool.SELECT && faceMode)
        setActive(btnMove, tool == Tool.MOVE)
        setActive(btnRot, tool == Tool.ROTATE)
        setActive(btnScale, tool == Tool.SCALE)
    }

    private fun selectAll(on: Boolean) {
        selV.fill(on); selF.fill(on)
        onSelectionChanged()
    }

    private fun selectedIdx(): IntArray {
        val m = model ?: return IntArray(0)
        if (faceMode) return m.verticesOfFaces(selF)
        var n = 0
        for (b in selV) if (b) n++
        val r = IntArray(n)
        var k = 0
        for (i in selV.indices) if (selV[i]) r[k++] = i
        return r
    }

    private fun selCount(): Int {
        var n = 0
        for (b in (if (faceMode) selF else selV)) if (b) n++
        return n
    }

    private fun resetFields() {
        val m = model
        when (tool) {
            Tool.SELECT -> {
                val b = m?.bounds()
                val diag = if (b != null) kotlin.math.hypot(kotlin.math.hypot(b[3] - b[0], b[4] - b[1]), b[5] - b[2]) else 1f
                stepEt.setText(f4(diag / 100f))
                fillCentroid()
            }
            Tool.MOVE -> {
                val b = m?.bounds()
                val diag = if (b != null) kotlin.math.hypot(kotlin.math.hypot(b[3] - b[0], b[4] - b[1]), b[5] - b[2]) else 1f
                stepEt.setText(f4(diag / 100f))
                ex.setText("0"); ey.setText("0"); ez.setText("0")
            }
            Tool.ROTATE -> { stepEt.setText("15"); ex.setText("0"); ey.setText("0"); ez.setText("0") }
            Tool.SCALE -> { stepEt.setText("0.1"); ex.setText("1"); ey.setText("1"); ez.setText("1") }
        }
    }

    private fun fillCentroid() {
        val m = model ?: return
        val idx = selectedIdx()
        if (idx.isEmpty()) return
        val c = m.centroid(idx)
        ex.setText(f4(c[0])); ey.setText(f4(c[1])); ez.setText(f4(c[2]))
    }

    // ---------- toque / selecao ----------

    private fun handleTap(x: Float, y: Float) {
        val m = model ?: return
        val w = gl.width
        val h = gl.height
        if (w == 0 || h == 0) return
        renderer.computeMvp(w, h, mvp)
        val s = Picking.project(m, mvp, w, h)
        if (!faceMode) {
            val i = Picking.vertex(m, s, x, y, dp(28).toFloat())
            if (i < 0) { if (!multi) selV.fill(false) }
            else if (multi) selV[i] = !selV[i]
            else { selV.fill(false); selV[i] = true }
        } else {
            val f = Picking.face(m, s, x, y)
            if (f < 0) { if (!multi) selF.fill(false) }
            else if (multi) selF[f] = !selF[f]
            else { selF.fill(false); selF[f] = true }
        }
        onSelectionChanged()
        if (tool == Tool.SELECT) fillCentroid()
    }

    private fun onSelectionChanged() {
        rebuildSel()
        updateAll()
    }

    private fun rebuildGeo() {
        val m = model ?: return
        renderer.pendingGeo = MeshBuilder.geometry(m)
        rebuildSel()
    }

    private fun rebuildSel() {
        val m = model ?: return
        renderer.pendingSel = MeshBuilder.selection(m, selV, selF, faceMode)
        gl.requestRender()
    }

    // ---------- edicao ----------

    private fun applyEdit() {
        val m = model ?: return
        val idx = selectedIdx()
        if (idx.isEmpty()) { toast("Selecione vértices ou faces primeiro"); return }
        val a = num(ex); val b = num(ey); val c = num(ez)
        if (a == null || b == null || c == null) { toast("Valor numérico inválido"); return }
        val after = when (tool) {
            Tool.SELECT -> {
                val cen = m.centroid(idx)
                m.moved(idx, a - cen[0], b - cen[1], c - cen[2])
            }
            Tool.MOVE -> m.moved(idx, a, b, c)
            Tool.ROTATE -> m.rotated(idx, a, b, c)
            Tool.SCALE -> m.scaled(idx, a, b, c)
        }
        m.applyEdit(idx, after)
        rebuildGeo()
        updateAll()
    }

    private fun doUndo() {
        val m = model ?: return
        if (m.undo()) { rebuildGeo(); if (tool == Tool.SELECT) fillCentroid(); updateAll() }
    }

    private fun doRedo() {
        val m = model ?: return
        if (m.redo()) { rebuildGeo(); if (tool == Tool.SELECT) fillCentroid(); updateAll() }
    }

    private fun updateAll() {
        val m = model
        btnUndo.alpha = if (m != null && m.canUndo) 1f else 0.35f
        btnRedo.alpha = if (m != null && m.canRedo) 1f else 0.35f
        val n = if (m != null) selCount() else 0
        val what = if (faceMode) "face(s)" else "vértice(s)"
        val toolName = when (tool) { Tool.SELECT -> "Posição"; Tool.MOVE -> "Mover"; Tool.ROTATE -> "Girar (graus)"; Tool.SCALE -> "Escala (fator)" }
        propsTitle.text = "$toolName — $n $what selecionado(s)"
        propsPanel.visibility = if (n > 0) View.VISIBLE else View.GONE
        if (m != null && infoView.visibility == View.VISIBLE) {
            val b = m.bounds()
            val sb = StringBuilder()
            sb.append("Arquivo: $fileName\n")
            sb.append("Vértices: ${m.vCount}\n")
            sb.append("Polígonos (faces): ${m.fCount}\n")
            sb.append("Triângulos: ${m.triCount}\n")
            sb.append("Dimensões:\n  X ${f4(b[3] - b[0])}\n  Y ${f4(b[4] - b[1])}\n  Z ${f4(b[5] - b[2])}")
            val idx = selectedIdx()
            if (idx.isNotEmpty()) {
                val c = m.centroid(idx)
                sb.append("\nSeleção: $n $what\n  X ${f4(c[0])}\n  Y ${f4(c[1])}\n  Z ${f4(c[2])}")
            }
            infoView.text = sb.toString()
        } else if (m == null && infoView.visibility == View.VISIBLE) {
            infoView.text = "Nenhum modelo aberto"
        }
    }

    // ---------- abrir ----------

    private fun openObj() {
        startActivityForResult(Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE); type = "*/*"
        }, REQ_OPEN)
    }

    private fun displayName(uri: Uri): String {
        contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
            if (c.moveToFirst()) return c.getString(0) ?: "modelo.obj"
        }
        return uri.lastPathSegment?.substringAfterLast('/') ?: "modelo.obj"
    }

    private fun loadObj(uri: Uri) {
        val name = displayName(uri)
        if (!name.lowercase(Locale.ROOT).endsWith(".obj")) { toast("Selecione um arquivo .obj"); return }
        toast("Carregando $name…")
        Thread {
            try {
                val text = contentResolver.openInputStream(uri)!!.use { it.readBytes().toString(Charsets.UTF_8) }
                val m = ObjModel(text)
                runOnUiThread { setModel(m, name) }
            } catch (e: Throwable) {
                runOnUiThread { toast("Erro ao abrir: ${e.message}") }
            }
        }.start()
    }

    private fun setModel(m: ObjModel, name: String) {
        model = m; fileName = name; sourceTree = null
        selV = BooleanArray(m.vCount); selF = BooleanArray(m.fCount)
        renderer.fit(m.bounds())
        rebuildGeo()
        resetFields()
        updateAll()
        if (m.mtlLibs.isNotEmpty()) {
            AlertDialog.Builder(this)
                .setTitle("Materiais detectados")
                .setMessage("Este modelo usa ${m.mtlLibs.joinToString(", ")}. Escolha a pasta onde estão o .obj, o .mtl e as texturas para que sejam copiados junto na exportação.")
                .setPositiveButton("Escolher pasta") { _, _ ->
                    startActivityForResult(Intent(Intent.ACTION_OPEN_DOCUMENT_TREE), REQ_SRC)
                }
                .setNegativeButton("Agora não", null)
                .show()
        }
    }

    // ---------- exportar ----------

    private fun exportObj() {
        if (model == null) { toast("Abra um modelo primeiro"); return }
        toast("Escolha a pasta de destino da cópia")
        startActivityForResult(Intent(Intent.ACTION_OPEN_DOCUMENT_TREE), REQ_EXPORT)
    }

    private fun findChild(tree: Uri, name: String): Uri? {
        val children = DocumentsContract.buildChildDocumentsUriUsingTree(tree, DocumentsContract.getTreeDocumentId(tree))
        contentResolver.query(children, arrayOf(DocumentsContract.Document.COLUMN_DOCUMENT_ID,
            DocumentsContract.Document.COLUMN_DISPLAY_NAME), null, null, null)?.use { c ->
            while (c.moveToNext()) {
                if (c.getString(1).equals(name, ignoreCase = true)) {
                    return DocumentsContract.buildDocumentUriUsingTree(tree, c.getString(0))
                }
            }
        }
        return null
    }

    private fun copyFile(from: Uri, destTree: Uri, name: String): Boolean {
        val parent = DocumentsContract.buildDocumentUriUsingTree(destTree, DocumentsContract.getTreeDocumentId(destTree))
        val out = DocumentsContract.createDocument(contentResolver, parent, "application/octet-stream", name) ?: return false
        contentResolver.openInputStream(from)!!.use { i -> contentResolver.openOutputStream(out)!!.use { o -> i.copyTo(o) } }
        return true
    }

    private fun doExport(dest: Uri, text: String, base: String, mtls: List<String>, src: Uri?) {
        Thread {
            try {
                var name = base.substring(0, base.length - 4) + "_editado.obj"
                var n = 2
                while (findChild(dest, name) != null) { name = base.substring(0, base.length - 4) + "_editado_$n.obj"; n++ }
                val parent = DocumentsContract.buildDocumentUriUsingTree(dest, DocumentsContract.getTreeDocumentId(dest))
                val out = DocumentsContract.createDocument(contentResolver, parent, "application/octet-stream", name)
                    ?: throw RuntimeException("não foi possível criar o arquivo")
                contentResolver.openOutputStream(out)!!.use { it.write(text.toByteArray(Charsets.UTF_8)) }
                var extra = ""
                if (mtls.isNotEmpty()) {
                    if (src == null) extra = "\nSem pasta de origem: .mtl e texturas não foram copiados (as referências no .obj foram mantidas)."
                    else if (src.toString() == dest.toString()) extra = "\nMateriais e texturas já estão nesta pasta."
                    else {
                        var copied = 0
                        for (mtl in mtls) {
                            val mu = findChild(src, mtl) ?: continue
                            if (findChild(dest, mtl) == null && copyFile(mu, dest, mtl)) copied++
                            val mtext = contentResolver.openInputStream(mu)!!.use { it.readBytes().toString(Charsets.UTF_8) }
                            for (line in mtext.split("\n")) {
                                val t = line.trim()
                                val key = t.substringBefore(' ').lowercase(Locale.ROOT)
                                if (key.startsWith("map_") || key == "bump" || key == "disp" || key == "decal" || key == "refl") {
                                    val tex = t.substringAfterLast(' ').substringAfterLast('/').substringAfterLast('\\')
                                    if (tex.isEmpty()) continue
                                    val tu = findChild(src, tex) ?: continue
                                    if (findChild(dest, tex) == null && copyFile(tu, dest, tex)) copied++
                                }
                            }
                        }
                        extra = "\nArquivos de material/textura copiados: $copied"
                    }
                }
                runOnUiThread { toast("Cópia salva como $name$extra") }
            } catch (e: Throwable) {
                runOnUiThread { toast("Erro ao exportar: ${e.message}") }
            }
        }.start()
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        val uri = data?.data
        if (resultCode != RESULT_OK || uri == null) return
        when (requestCode) {
            REQ_OPEN -> loadObj(uri)
            REQ_SRC -> { sourceTree = uri; toast("Pasta de origem definida") }
            REQ_EXPORT -> {
                val m = model ?: return
                doExport(uri, m.export(), fileName, ArrayList(m.mtlLibs), sourceTree)
            }
        }
    }

    companion object {
        private const val REQ_OPEN = 1
        private const val REQ_SRC = 2
        private const val REQ_EXPORT = 3
    }
}
