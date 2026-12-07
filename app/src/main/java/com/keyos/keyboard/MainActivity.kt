package com.keyos.keyboard

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.provider.Settings
import android.view.Gravity
import android.view.inputmethod.InputMethodManager
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView

class MainActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(32, 48, 32, 48)
            setBackgroundColor(0xFF101114.toInt())
        }
        val title = TextView(this).apply {
            text = "KeyOs"
            textSize = 36f
            setTextColor(0xFFFF8A32.toInt())
            gravity = Gravity.CENTER
        }
        val subtitle = TextView(this).apply {
            text = "Tu teclado. Tu forma de escribir."
            textSize = 16f
            setTextColor(0xFFE7E7E7.toInt())
            gravity = Gravity.CENTER
            setPadding(0, 12, 0, 36)
        }
        val enable = Button(this).apply {
            text = "HABILITAR KEYOS"
            setOnClickListener { startActivity(Intent(Settings.ACTION_INPUT_METHOD_SETTINGS)) }
        }
        val select = Button(this).apply {
            text = "SELECCIONAR TECLADO"
            setOnClickListener {
                val imm = getSystemService(INPUT_METHOD_SERVICE) as InputMethodManager
                imm.showInputMethodPicker()
            }
        }
        val info = TextView(this).apply {
            text = "Versión inicial · 0.1.0"
            textSize = 13f
            setTextColor(0xFF9A9AA0.toInt())
            gravity = Gravity.CENTER
            setPadding(0, 28, 0, 0)
        }
        root.addView(title)
        root.addView(subtitle)
        root.addView(enable)
        root.addView(select)
        root.addView(info)
        setContentView(root)
    }
}
