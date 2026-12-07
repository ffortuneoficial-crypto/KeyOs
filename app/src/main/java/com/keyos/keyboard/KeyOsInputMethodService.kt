package com.keyos.keyboard

import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.inputmethodservice.InputMethodService
import android.view.Gravity
import android.view.View
import android.view.inputmethod.EditorInfo
import android.widget.Button
import android.widget.LinearLayout

class KeyOsInputMethodService : InputMethodService() {
    private val rows = listOf(
        listOf("q","w","e","r","t","y","u","i","o","p"),
        listOf("a","s","d","f","g","h","j","k","l"),
        listOf("⇧","z","x","c","v","b","n","m","⌫"),
        listOf("?123",",","☺","ES","Espacio",".","↵")
    )

    override fun onCreateInputView(): View {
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
                        setColor(if (key == "↵") Color.rgb(238, 119, 43) else Color.rgb(48, 50, 57))
                    }
                    layoutParams = LinearLayout.LayoutParams(
                        0, 52, if (key == "Espacio") 3.5f else 1f
                    ).apply { setMargins(2, 3, 2, 3) }
                    setOnClickListener { handleKey(key) }
                }
                row.addView(button)
            }
            keyboard.addView(row)
        }
        return keyboard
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
                } else connection.commitText("\n", 1)
            }
            "⇧", "?123", "☺", "ES" -> Unit
            "Espacio" -> connection.commitText(" ", 1)
            else -> connection.commitText(key, 1)
        }
    }
}
