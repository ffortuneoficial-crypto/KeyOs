package com.keyos.keyboard

import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.inputmethodservice.InputMethodService
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.inputmethod.EditorInfo
import android.view.textservice.SentenceSuggestionsInfo
import android.view.textservice.SpellCheckerSession
import android.view.textservice.SpellCheckerSession.SpellCheckerSessionListener
import android.view.textservice.SuggestionsInfo
import android.view.textservice.TextInfo
import android.view.textservice.TextServicesManager
import android.widget.Button
import android.widget.LinearLayout
import java.util.Locale
import kotlin.math.hypot

class KeyOsInputMethodService : InputMethodService() {
    private val rows = listOf(
        listOf("q", "w", "e", "r", "t", "y", "u", "i", "o", "p"),
        listOf("a", "s", "d", "f", "g", "h", "j", "k", "l"),
        listOf("⇧", "z", "x", "c", "v", "b", "n", "m", "⌫"),
        listOf("?123", ",", "☺", "ES", "Espacio", ".", "↵")
    )

    private val letterKeys = mutableListOf<Pair<String, Button>>()
    private val swipePath = StringBuilder()
    private var swipeStartX = 0f
    private var swipeStartY = 0f
    private var isSwipe = false
    private var pendingSwipeWord = ""
    private var spellCheckerSession: SpellCheckerSession? = null

    private val spellCheckerListener = object : SpellCheckerSessionListener {
        override fun onGetSuggestions(results: Array<out SuggestionsInfo>?) {
            val rawWord = pendingSwipeWord
            val suggestion = results
                ?.firstOrNull()
                ?.let { info ->
                    if (info.suggestionsCount > 0) info.getSuggestionAt(0) else null
                }
                ?.takeIf { it.isNotBlank() }

            currentInputConnection?.commitText(suggestion ?: rawWord, 1)
            currentInputConnection?.commitText(" ", 1)
            pendingSwipeWord = ""
        }

        override fun onGetSentenceSuggestions(results: Array<out SentenceSuggestionsInfo>?) = Unit
    }

    override fun onCreate() {
        super.onCreate()
        val textServices = getSystemService(TextServicesManager::class.java)
        spellCheckerSession = textServices?.newSpellCheckerSession(
            null,
            Locale("es", "CO"),
            spellCheckerListener,
            true
        )
    }

    override fun onCreateInputView(): View {
        letterKeys.clear()
        val keyboard = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(4, 8, 4, 8)
            setBackgroundColor(Color.rgb(18, 19, 23))
        }

        rows.forEach { keys ->
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER
            }

            keys.forEach { key ->
                val button = Button(this).apply {
                    text = key
                    textSize = if (key == "Espacio") 13f else 18f
                    setTextColor(if (key == "↵") Color.WHITE else Color.rgb(245, 245, 247))
                    typeface = Typeface.DEFAULT_BOLD
                    isAllCaps = false
                    background = GradientDrawable().apply {
                        cornerRadius = 14f
                        setColor(
                            if (key == "↵") Color.rgb(238, 119, 43)
                            else Color.rgb(48, 50, 57)
                        )
                    }
                    layoutParams = LinearLayout.LayoutParams(
                        0, 52, if (key == "Espacio") 3.5f else 1f
                    ).apply { setMargins(2, 3, 2, 3) }
                    setOnClickListener { handleKey(key) }
                }

                if (key.length == 1 && key[0].isLetter()) {
                    letterKeys.add(key to button)
                    button.setOnTouchListener { _, event ->
                        handleSwipeTouch(key, event)
                    }
                }
                row.addView(button)
            }
            keyboard.addView(row)
        }
        return keyboard
    }

    private fun handleSwipeTouch(startKey: String, event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                swipePath.clear()
                swipePath.append(startKey)
                swipeStartX = event.rawX
                swipeStartY = event.rawY
                isSwipe = false
                return false
            }

            MotionEvent.ACTION_MOVE -> {
                if (!isSwipe && hypot(event.rawX - swipeStartX, event.rawY - swipeStartY) > 18f * resources.displayMetrics.density) {
                    isSwipe = true
                }
                if (isSwipe) {
                    nearestLetter(event.rawX, event.rawY)?.let(::appendSwipeLetter)
                    return true
                }
            }

            MotionEvent.ACTION_UP -> {
                if (isSwipe) {
                    nearestLetter(event.rawX, event.rawY)?.let(::appendSwipeLetter)
                    val word = swipePath.toString()
                    if (word.length >= 2) commitSwipedWord(word)
                    isSwipe = false
                    return true
                }
                isSwipe = false
            }

            MotionEvent.ACTION_CANCEL -> {
                isSwipe = false
                swipePath.clear()
            }
        }
        return false
    }

    private fun nearestLetter(x: Float, y: Float): String? {
        var nearest: String? = null
        var bestDistance = Float.MAX_VALUE
        letterKeys.forEach { (letter, button) ->
            val location = IntArray(2)
            button.getLocationOnScreen(location)
            val centerX = location[0] + button.width / 2f
            val centerY = location[1] + button.height / 2f
            val distance = hypot(x - centerX, y - centerY)
            if (distance < bestDistance) {
                bestDistance = distance
                nearest = letter
            }
        }
        return nearest
    }

    private fun appendSwipeLetter(letter: String) {
        if (swipePath.isEmpty() || swipePath.last().toString() != letter) {
            swipePath.append(letter)
        }
    }

    private fun commitSwipedWord(word: String) {
        val connection = currentInputConnection ?: return
        pendingSwipeWord = word
        val session = spellCheckerSession
        if (session == null) {
            connection.commitText(word, 1)
            connection.commitText(" ", 1)
            pendingSwipeWord = ""
            return
        }
        try {
            session.getSuggestions(arrayOf(TextInfo(word)), 5, true)
        } catch (_: Exception) {
            connection.commitText(word, 1)
            connection.commitText(" ", 1)
            pendingSwipeWord = ""
        }
    }

    private fun handleKey(key: String) {
        val connection = currentInputConnection ?: return
        when (key) {
            "⌫" -> connection.deleteSurroundingText(1, 0)
            "↵" -> {
                val action = currentInputEditorInfo?.imeOptions?.and(EditorInfo.IME_MASK_ACTION)
                    ?: EditorInfo.IME_ACTION_NONE
                if (action != EditorInfo.IME_ACTION_NONE && action != EditorInfo.IME_ACTION_UNSPECIFIED) {
                    connection.performEditorAction(action)
                } else {
                    connection.commitText("\n", 1)
                }
            }
            "⇧", "?123", "☺", "ES" -> Unit
            "Espacio" -> connection.commitText(" ", 1)
            else -> connection.commitText(key, 1)
        }
    }

    override fun onDestroy() {
        spellCheckerSession?.close()
        spellCheckerSession = null
        super.onDestroy()
    }
}
