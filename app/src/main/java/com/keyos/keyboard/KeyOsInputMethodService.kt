package com.keyos.keyboard

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.graphics.Color
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.inputmethodservice.InputMethodService
import android.view.Gravity
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.inputmethod.EditorInfo
import android.view.textservice.SentenceSuggestionsInfo
import android.view.textservice.SpellCheckerSession
import android.view.textservice.SpellCheckerSession.SpellCheckerSessionListener
import android.view.textservice.SuggestionsInfo
import android.view.textservice.TextInfo
import android.view.textservice.TextServicesManager
import android.widget.LinearLayout
import android.widget.TextView
import com.google.mlkit.vision.digitalink.*
import com.google.mlkit.common.model.DownloadConditions
import com.google.mlkit.common.model.RemoteModelManager
import java.util.Locale
import kotlin.math.hypot

class KeyOsInputMethodService : InputMethodService() {
    private val bg = Color.rgb(17, 19, 23)
    private val panel = Color.rgb(27, 30, 36)
    private val keyColor = Color.rgb(55, 59, 68)
    private val keyAlt = Color.rgb(39, 43, 51)
    private val accent = Color.rgb(255, 126, 54)
    private val ink = Color.rgb(246, 247, 249)
    private val muted = Color.rgb(160, 166, 177)

    private lateinit var keyboardRoot: LinearLayout
    private lateinit var suggestionsRow: LinearLayout
    private val letterKeys = mutableListOf<Pair<String, TextView>>()
    private val swipePath = StringBuilder()
    private var swipeStartX = 0f
    private var swipeStartY = 0f
    private var isSwipe = false
    private var pendingSwipeWord = ""
    private var shifted = false
    private var symbols = false
    private var emojiMode = false
    private var handwritingMode = false
    private var inkRecognizer: DigitalInkRecognizer? = null
    private var inkModel: DigitalInkRecognitionModel? = null
    private var handwritingPad: HandwritingPadView? = null
    private var recognitionSequence = 0
    private var composingHandwriting = ""
    private var cursorGestureStartX = 0f
    private var cursorGestureActive = false
    private var spellCheckerSession: SpellCheckerSession? = null

    private val spellCheckerListener = object : SpellCheckerSessionListener {
        override fun onGetSuggestions(results: Array<out SuggestionsInfo>?) {
            val rawWord = pendingSwipeWord
            val suggestion = results?.firstOrNull()?.let { info ->
                if (info.suggestionsCount > 0) info.getSuggestionAt(0) else null
            }?.takeIf { it.isNotBlank() }
            currentInputConnection?.commitText(suggestion ?: rawWord, 1)
            currentInputConnection?.commitText(" ", 1)
            pendingSwipeWord = ""
        }
        override fun onGetSentenceSuggestions(results: Array<out SentenceSuggestionsInfo>?) = Unit
    }

    override fun onCreate() {
        super.onCreate()
        val manager = getSystemService(TextServicesManager::class.java)
        spellCheckerSession = manager?.newSpellCheckerSession(
            null, Locale("es", "CO"), spellCheckerListener, true
        )
    }

    override fun onCreateInputView(): View {
        letterKeys.clear()
        keyboardRoot = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(7), dp(8), dp(7), dp(9))
            background = rounded(bg, 22)
        }

        val top = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(3), 0, dp(3), dp(3))
        }
        addTool(top, "▦", "Portapapeles") { pasteClipboard() }
        addTool(top, "☺", "Emojis") {
            emojiMode = !emojiMode
            renderKeyboard()
        }
        addTool(top, "⇧", "Mayúsculas") { shifted = !shifted; renderKeyboard() }
        addTool(top, "✍", "Escritura a mano") { handwritingMode = !handwritingMode; emojiMode = false; renderKeyboard() }
        addTool(top, "⋯", "Más") { showSuggestions(listOf("KeyOs", "Español", "Listo")) }
        keyboardRoot.addView(top, LinearLayout.LayoutParams(-1, dp(39)))

        suggestionsRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            background = rounded(panel, 13)
            setPadding(dp(4), dp(2), dp(4), dp(2))
        }
        keyboardRoot.addView(suggestionsRow, LinearLayout.LayoutParams(-1, dp(37)).apply {
            bottomMargin = dp(5)
        })
        showSuggestions(listOf("Copiar", "Cortar", "Pegar"))
        addEditToolbar()

        renderKeyboard()
        return keyboardRoot
    }

    private fun renderKeyboard() {
        while (keyboardRoot.childCount > 3) keyboardRoot.removeViewAt(3)
        letterKeys.clear()

        if (handwritingMode) {
            addHandwritingPanel()
            return
        }
        if (emojiMode) {
            addEmojiPanel()
            return
        }

        val rows = if (symbols) {
            listOf(
                listOf("1","2","3","4","5","6","7","8","9","0"),
                listOf("@","#","$","%","&","-","+","(",")","/"),
                listOf("=<?>","*","\u0022","' ",":",";","!","?","⌫"),
                listOf("ABC",",","☺","Espacio",".","↵")
            )
        } else {
            listOf(
                listOf("q","w","e","r","t","y","u","i","o","p"),
                listOf("a","s","d","f","g","h","j","k","l","ñ"),
                listOf("⇧","z","x","c","v","b","n","m","⌫"),
                listOf("?123",",","☺","Espacio",".","↵")
            )
        }

        rows.forEachIndexed { index, keys ->
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER
            }
            keys.forEach { raw ->
                val key = if (!symbols && shifted && raw.length == 1 && raw[0].isLetter()) raw.uppercase(Locale.ROOT) else raw
                val special = key in setOf("⇧", "⌫", "?123", "ABC", "☺", "↵", ",", ".", "'", "=", "<?>")
                val weight = when (key) {
                    "Espacio" -> 4.2f
                    "↵" -> 1.35f
                    "?123", "ABC", "⇧", "⌫" -> 1.35f
                    "☺" -> 1.15f
                    else -> 1f
                }
                val view = TextView(this).apply {
                    text = if (key == "Espacio") "Español" else key
                    textSize = when (key) {
                        "Espacio" -> 12f
                        "?123", "ABC" -> 12f
                        else -> 18f
                    }
                    gravity = Gravity.CENTER
                    setTextColor(when (key) {
                        "↵" -> Color.WHITE
                        "⇧", "⌫", "?123", "ABC", "☺", "," , "." -> Color.rgb(255, 174, 126)
                        else -> ink
                    })
                    typeface = if (special || key == "Espacio") Typeface.DEFAULT else Typeface.create("sans-serif-medium", Typeface.NORMAL)
                    background = rounded(
                        when (key) {
                            "↵" -> accent
                            "Espacio" -> keyAlt
                            "⇧", "⌫", "?123", "ABC", "☺" -> Color.rgb(66, 54, 48)
                            else -> keyColor
                        }, 9
                    )
                    isClickable = true
                    isFocusable = true
                    setOnClickListener { handleKey(key) }
                    if (key == "⌫") {
                        setOnLongClickListener { deleteWordBeforeCursor(); true }
                    }
                    layoutParams = LinearLayout.LayoutParams(0, dp(if (index == 3) 48 else 49), weight).apply {
                        setMargins(dp(2), dp(3), dp(2), dp(3))
                    }
                }
                if (key.length == 1 && key[0].isLetter()) {
                    letterKeys.add(key.lowercase(Locale.ROOT) to view)
                    view.setOnTouchListener { _, event -> handleSwipeTouch(key.lowercase(Locale.ROOT), event) }
                }
                row.addView(view)
            }
            keyboardRoot.addView(row, LinearLayout.LayoutParams(-1, dp(if (index == 3) 54 else 55)))
        }
    }


    private fun ensureInkRecognizer() {
        if (inkRecognizer != null || inkModel != null) return
        try {
            val identifier = DigitalInkRecognitionModelIdentifier.fromLanguageTag("es")
            if (identifier == null) { showSuggestions(listOf("Modelo español no disponible")); return }
            val model = DigitalInkRecognitionModel.builder(identifier).build()
            inkModel = model
            val manager = RemoteModelManager.getInstance()
            manager.isModelDownloaded(model).addOnSuccessListener { downloaded ->
                if (downloaded) createInkRecognizer(model)
                else {
                    showSuggestions(listOf("Descargando modelo español…"))
                    manager.download(model, DownloadConditions.Builder().build())
                        .addOnSuccessListener { createInkRecognizer(model) }
                        .addOnFailureListener { showSuggestions(listOf("No se pudo descargar el modelo")) }
                }
            }.addOnFailureListener { showSuggestions(listOf("Error preparando escritura")) }
        } catch (_: Exception) { showSuggestions(listOf("Reconocimiento no disponible")) }
    }

    private fun createInkRecognizer(model: DigitalInkRecognitionModel) {
        inkRecognizer?.close()
        inkRecognizer = DigitalInkRecognition.getClient(DigitalInkRecognizerOptions.builder(model).build())
        showSuggestions(listOf("Escribe con tu dedo"))
    }

    private fun addHandwritingPanel() {
        ensureInkRecognizer()
        val heading = TextView(this).apply {
            text = "Escribe aquí con tu dedo"
            textSize = 13f
            gravity = Gravity.CENTER
            setTextColor(muted)
        }
        keyboardRoot.addView(heading, LinearLayout.LayoutParams(-1, dp(27)))
        val pad = HandwritingPadView(this)
        handwritingPad = pad
        keyboardRoot.addView(pad, LinearLayout.LayoutParams(-1, dp(142)).apply { bottomMargin = dp(5) })
        val controls = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER }
        addPadButton(controls, "Espacio") {
            currentInputConnection?.finishComposingText()
            currentInputConnection?.commitText(" ", 1)
            composingHandwriting = ""
            pad.clear()
            showSuggestions(listOf("Sigue escribiendo"))
        }
        addPadButton(controls, "⌫") {
            if (composingHandwriting.isNotEmpty()) {
                currentInputConnection?.commitText("", 1)
                composingHandwriting = ""
            } else currentInputConnection?.deleteSurroundingText(1, 0)
            pad.clear()
        }
        addPadButton(controls, "Limpiar") {
            currentInputConnection?.commitText("", 1)
            composingHandwriting = ""
            pad.clear()
        }
        addPadButton(controls, "ABC") {
            currentInputConnection?.finishComposingText()
            composingHandwriting = ""
            handwritingMode = false
            renderKeyboard()
        }
        keyboardRoot.addView(controls, LinearLayout.LayoutParams(-1, dp(42)))
    }

    private fun addPadButton(row: LinearLayout, label: String, action: () -> Unit) {
        val button = TextView(this).apply {
            text = label
            textSize = 13f
            gravity = Gravity.CENTER
            setTextColor(if (label == "ABC") Color.WHITE else ink)
            background = rounded(if (label == "ABC") accent else keyAlt, 9)
            setOnClickListener { action() }
            layoutParams = LinearLayout.LayoutParams(0, dp(38), 1f).apply { setMargins(dp(2), dp(1), dp(2), dp(1)) }
        }
        row.addView(button)
    }

    private fun recognizeHandwriting(inkData: Ink, width: Float, height: Float) {
        val recognizer = inkRecognizer
        if (recognizer == null) { showSuggestions(listOf("Preparando modelo español…")); return }
        val request = ++recognitionSequence
        val context = RecognitionContext.builder().setWritingArea(WritingArea(width, height)).build()
        recognizer.recognize(inkData, context)
            .addOnSuccessListener { result ->
                if (request != recognitionSequence) return@addOnSuccessListener
                val recognized = result.candidates.firstOrNull()?.text.orEmpty()
                if (recognized.isNotBlank()) {
                    composingHandwriting = recognized
                    currentInputConnection?.setComposingText(recognized, 1)
                    showSuggestions(listOf(recognized, "✓", "Borrar"))
                }
            }
            .addOnFailureListener {
                if (request == recognitionSequence) showSuggestions(listOf("No se reconoció; intenta de nuevo"))
            }
    }

    private inner class HandwritingPadView(context: Context) : View(context) {
        private val strokes = mutableListOf<Path>()
        private var inkBuilder = Ink.builder()
        private var strokeBuilder: Ink.Stroke.Builder? = null
        private val drawing = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = accent
            style = Paint.Style.STROKE
            strokeWidth = dp(3).toFloat()
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
        }
        private var currentPath: Path? = null

        override fun onDraw(canvas: Canvas) {
            super.onDraw(canvas)
            canvas.drawColor(panel)
            strokes.forEach { canvas.drawPath(it, drawing) }
            currentPath?.let { canvas.drawPath(it, drawing) }
            val guide = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(65, 70, 80); strokeWidth = dp(1).toFloat() }
            canvas.drawLine(dp(12).toFloat(), height - dp(20).toFloat(), width - dp(12).toFloat(), height - dp(20).toFloat(), guide)
        }

        override fun onTouchEvent(event: MotionEvent): Boolean {
            val x = event.x
            val y = event.y
            val time = System.currentTimeMillis()
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    strokeBuilder = Ink.Stroke.builder()
                    strokeBuilder?.addPoint(Ink.Point.create(x, y, time))
                    currentPath = Path().apply { moveTo(x, y) }
                    invalidate()
                    return true
                }
                MotionEvent.ACTION_MOVE -> {
                    strokeBuilder?.addPoint(Ink.Point.create(x, y, time))
                    currentPath?.lineTo(x, y)
                    invalidate()
                    return true
                }
                MotionEvent.ACTION_UP -> {
                    strokeBuilder?.addPoint(Ink.Point.create(x, y, time))
                    strokeBuilder?.let { builder ->
                        inkBuilder.addStroke(builder.build())
                        currentPath?.let { strokes.add(it) }
                    }
                    strokeBuilder = null
                    currentPath = null
                    invalidate()
                    recognizeHandwriting(inkBuilder.build(), width.toFloat(), height.toFloat())
                    return true
                }
                MotionEvent.ACTION_CANCEL -> {
                    strokeBuilder = null
                    currentPath = null
                    invalidate()
                    return true
                }
            }
            return true
        }

        fun clear() {
            strokes.clear()
            inkBuilder = Ink.builder()
            strokeBuilder = null
            currentPath = null
            recognitionSequence++
            invalidate()
        }
    }

    private fun addEmojiPanel() {
        val emojis = listOf("😀","😂","🥹","😍","😎","😭","😊","😘","🔥","❤️","🙏","👍","👏","✨","💯","🤔","🙌","🎉","😅","🥰","💪","😴","🤝","😉")
        emojis.chunked(6).forEach { group ->
            val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
            group.forEach { emoji ->
                val v = TextView(this).apply {
                    text = emoji
                    textSize = 25f
                    gravity = Gravity.CENTER
                    background = rounded(keyColor, 10)
                    setOnClickListener { currentInputConnection?.commitText(emoji, 1) }
                    layoutParams = LinearLayout.LayoutParams(0, dp(48), 1f).apply { setMargins(dp(2), dp(3), dp(2), dp(3)) }
                }
                row.addView(v)
            }
            keyboardRoot.addView(row, LinearLayout.LayoutParams(-1, dp(54)))
        }
        val back = TextView(this).apply {
            text = "ABC     Volver al teclado"
            textSize = 14f
            gravity = Gravity.CENTER
            setTextColor(accent)
            background = rounded(panel, 10)
            setOnClickListener { emojiMode = false; renderKeyboard() }
        }
        keyboardRoot.addView(back, LinearLayout.LayoutParams(-1, dp(43)).apply { topMargin = dp(4) })
    }

    private fun addTool(row: LinearLayout, symbol: String, description: String, action: () -> Unit) {
        val item = TextView(this).apply {
            text = symbol
            textSize = 20f
            gravity = Gravity.CENTER
            setTextColor(if (symbol == "⇧") accent else muted)
            contentDescription = description
            background = rounded(panel, 10)
            setOnClickListener { action() }
            layoutParams = LinearLayout.LayoutParams(0, dp(34), 1f).apply { setMargins(dp(2), 0, dp(2), 0) }
        }
        row.addView(item)
    }

    private fun showSuggestions(words: List<String>) {
        if (!::suggestionsRow.isInitialized) return
        suggestionsRow.removeAllViews()
        words.take(3).forEachIndexed { index, word ->
            val item = TextView(this).apply {
                text = word
                textSize = 13f
                gravity = Gravity.CENTER
                setTextColor(if (index == 1) ink else muted)
                setOnClickListener {
                    if (word.isNotBlank()) {
                        currentInputConnection?.commitText(word, 1)
                        currentInputConnection?.commitText(" ", 1)
                    }
                }
                layoutParams = LinearLayout.LayoutParams(0, -1, 1f)
            }
            suggestionsRow.addView(item)
        }
    }

    private fun addEditToolbar() {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
        }
        listOf(
            Triple("Selec.", "Iniciar selección", { startTextSelection() }),
            Triple("Todo", "Seleccionar todo", { selectAllText() }),
            Triple("Copiar", "Copiar selección", { copySelection(false) }),
            Triple("Cortar", "Cortar selección", { copySelection(true) }),
            Triple("Pegar", "Pegar portapapeles", { pasteClipboard() })
        ).forEach { (label, description, action) ->
            val v = TextView(this).apply {
                text = label
                textSize = if (label.length > 2) 11f else 17f
                gravity = Gravity.CENTER
                setTextColor(if (label == "Pegar") Color.WHITE else muted)
                background = rounded(if (label == "Pegar") accent else keyAlt, 9)
                contentDescription = description
                setOnClickListener { action() }
                layoutParams = LinearLayout.LayoutParams(0, dp(34), 1f).apply {
                    setMargins(dp(2), dp(2), dp(2), dp(4))
                }
            }
            row.addView(v)
        }
        keyboardRoot.addView(row, LinearLayout.LayoutParams(-1, dp(39)))
    }

    private fun copySelection(cut: Boolean) {
        val connection = currentInputConnection ?: return
        val selected = connection.getSelectedText(0)
        if (selected.isNullOrEmpty()) {
            android.widget.Toast.makeText(this, "Selecciona texto primero", android.widget.Toast.LENGTH_SHORT).show()
            return
        }
        val clipboard = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        clipboard.setPrimaryClip(ClipData.newPlainText("KeyOs", selected))
        if (cut) connection.commitText("", 1)
    }

    private fun startTextSelection() {
        val connection = currentInputConnection ?: return
        val success = connection.performContextMenuAction(android.R.id.startSelectingText)
        if (!success) android.widget.Toast.makeText(this, "Mantén pulsado el texto para iniciar la selección", android.widget.Toast.LENGTH_SHORT).show()
    }

    private fun selectAllText() {
        val connection = currentInputConnection ?: return
        val success = connection.performContextMenuAction(android.R.id.selectAll)
        if (!success) android.widget.Toast.makeText(this, "Esta aplicación no permite seleccionar todo desde el teclado", android.widget.Toast.LENGTH_SHORT).show()
    }

    private fun pasteClipboard() {
        val connection = currentInputConnection ?: return
        val clipboard = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        val text = if (clipboard.hasPrimaryClip()) clipboard.primaryClip?.getItemAt(0)?.coerceToText(this) else null
        if (!text.isNullOrEmpty()) connection.commitText(text, 1)
    }

    private fun deleteBackward() {
        val connection = currentInputConnection ?: return
        val selected = connection.getSelectedText(0)
        if (!selected.isNullOrEmpty()) {
            connection.commitText("", 1)
            return
        }
        if (android.os.Build.VERSION.SDK_INT >= 24) {
            connection.deleteSurroundingTextInCodePoints(1, 0)
        } else {
            connection.deleteSurroundingText(1, 0)
        }
    }

    private fun deleteWordBeforeCursor() {
        val connection = currentInputConnection ?: return
        val selected = connection.getSelectedText(0)
        if (!selected.isNullOrEmpty()) {
            connection.commitText("", 1)
            return
        }
        val before = connection.getTextBeforeCursor(100, 0)?.toString().orEmpty()
        if (before.isEmpty()) return
        val trailing = before.takeLastWhile { it.isWhitespace() }
        val word = before.dropLast(trailing.length).takeLastWhile { it.isLetterOrDigit() || it == '_' }
        val count = trailing.length + word.length
        if (count > 0) connection.deleteSurroundingText(count, 0) else deleteBackward()
    }

    private fun handleSwipeTouch(startKey: String, event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                swipePath.clear()
                swipePath.append(startKey)
                swipeStartX = event.rawX
                swipeStartY = event.rawY
                isSwipe = false
                return true
            }
            MotionEvent.ACTION_MOVE -> {
                if (!isSwipe && hypot(event.rawX - swipeStartX, event.rawY - swipeStartY) > dp(12).toFloat()) isSwipe = true
                if (isSwipe) nearestLetter(event.rawX, event.rawY)?.let(::appendSwipeLetter)
                return true
            }
            MotionEvent.ACTION_UP -> {
                if (isSwipe) {
                    nearestLetter(event.rawX, event.rawY)?.let(::appendSwipeLetter)
                    val word = swipePath.toString()
                    if (word.length >= 2) commitSwipedWord(word)
                } else {
                    handleKey(startKey)
                }
                isSwipe = false
                swipePath.clear()
                return true
            }
            MotionEvent.ACTION_CANCEL -> {
                isSwipe = false
                swipePath.clear()
                return true
            }
        }
        return true
    }

    private fun nearestLetter(x: Float, y: Float): String? {
        var nearest: String? = null
        var best = Float.MAX_VALUE
        letterKeys.forEach { (letter, view) ->
            val p = IntArray(2)
            view.getLocationOnScreen(p)
            val distance = hypot(x - (p[0] + view.width / 2f), y - (p[1] + view.height / 2f))
            if (distance < best) { best = distance; nearest = letter }
        }
        return nearest
    }

    private fun appendSwipeLetter(letter: String) {
        if (swipePath.isEmpty() || swipePath.last().toString() != letter) swipePath.append(letter)
    }

    private fun commitSwipedWord(word: String) {
        val connection = currentInputConnection ?: return
        pendingSwipeWord = word
        val session = spellCheckerSession
        if (session == null) {
            connection.commitText(word, 1); connection.commitText(" ", 1); pendingSwipeWord = ""; return
        }
        try { session.getSuggestions(arrayOf(TextInfo(word)), 5, true) }
        catch (_: Exception) {
            connection.commitText(word, 1); connection.commitText(" ", 1); pendingSwipeWord = ""
        }
    }

    private fun handleKey(key: String) {
        val connection = currentInputConnection ?: return
        when (key) {
            "⌫" -> deleteBackward()
            "↵" -> {
                val action = currentInputEditorInfo?.imeOptions?.and(EditorInfo.IME_MASK_ACTION) ?: EditorInfo.IME_ACTION_NONE
                if (action != EditorInfo.IME_ACTION_NONE && action != EditorInfo.IME_ACTION_UNSPECIFIED) connection.performEditorAction(action)
                else connection.commitText("\n", 1)
            }
            "⇧" -> { shifted = !shifted; renderKeyboard() }
            "?123" -> { symbols = true; renderKeyboard() }
            "ABC" -> { symbols = false; renderKeyboard() }
            "☺" -> { emojiMode = true; renderKeyboard() }
            "Espacio" -> connection.commitText(" ", 1)
            else -> connection.commitText(key, 1)
        }
    }

    private fun rounded(color: Int, radiusDp: Int) = GradientDrawable().apply {
        setColor(color)
        cornerRadius = dp(radiusDp).toFloat()
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

    override fun onDestroy() {
        spellCheckerSession?.close()
        spellCheckerSession = null
        inkRecognizer?.close()
        inkRecognizer = null
        super.onDestroy()
    }
}