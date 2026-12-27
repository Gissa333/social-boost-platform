package com.waqas.socialboost.ui

import android.app.Activity
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast

// © 2026 وقاص عباس جاويش التوم — جميع الحقوق محفوظة.

/** ألوان هوية منصة روّج حسابك: بنفسجي عميق ووردي وذهبي. */
object Palette {
    const val DEEP = 0xFF311B92.toInt()
    const val BLUE = 0xFF6A1B9A.toInt()
    const val SKY = 0xFFEC407A.toInt()
    const val PALE = 0xFFF3E5F5.toInt()
    const val BG = 0xFFFAF7FF.toInt()
    const val INK = 0xFF21133D.toInt()
    const val MUTED = 0xFF7A6A94.toInt()
    const val GREEN = 0xFF2E7D32.toInt()
    const val ORANGE = 0xFFF57C00.toInt()
    const val RED = 0xFFC62828.toInt()
    const val GOLD = 0xFFFFC107.toInt()
    const val GOLD_LIGHT = 0xFFFFE082.toInt()
    const val VIOLET = 0xFF7C4DFF.toInt()
    const val PINK = 0xFFEC407A.toInt()
    const val STROKE = 0xFFE1D5F5.toInt()
}

/** تدرج الهوية البنفسجية من العميق إلى الوردي. */
fun gradient(activity: Activity, radiusDp: Int, vararg colors: Int): GradientDrawable =
    GradientDrawable(
        GradientDrawable.Orientation.TL_BR,
        if (colors.isEmpty()) intArrayOf(Palette.DEEP, Palette.VIOLET, Palette.PINK)
        else colors
    ).apply {
        shape = GradientDrawable.RECTANGLE
        cornerRadius = activity.dp(radiusDp).toFloat()
    }

/** تدرج ذهبي لشارات العملات. */
fun goldGradient(activity: Activity, radiusDp: Int = 999): GradientDrawable =
    gradient(activity, radiusDp, Palette.GOLD_LIGHT, Palette.GOLD, 0xFFFF8F00.toInt())

fun ovalGradient(activity: Activity): GradientDrawable =
    GradientDrawable(
        GradientDrawable.Orientation.TL_BR,
        intArrayOf(Palette.VIOLET, Palette.PINK, Palette.GOLD)
    ).apply { shape = GradientDrawable.OVAL }

fun Activity.dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

fun rounded(color: Int, radiusDp: Int, activity: Activity): GradientDrawable =
    GradientDrawable().apply {
        shape = GradientDrawable.RECTANGLE
        cornerRadius = activity.dp(radiusDp).toFloat()
        setColor(color)
    }

fun Activity.column(paddingDp: Int = 16): LinearLayout =
    LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(dp(paddingDp), dp(paddingDp), dp(paddingDp), dp(paddingDp))
        layoutDirection = View.LAYOUT_DIRECTION_RTL
    }

fun Activity.row(): LinearLayout = LinearLayout(this).apply {
    orientation = LinearLayout.HORIZONTAL
    gravity = Gravity.CENTER_VERTICAL
    layoutDirection = View.LAYOUT_DIRECTION_RTL
}

fun Activity.text(
    value: String, sizeSp: Float = 16f, color: Int = Palette.INK,
    bold: Boolean = false, gravity: Int = Gravity.START
): TextView = TextView(this).apply {
    text = value
    textSize = sizeSp
    setTextColor(color)
    this.gravity = gravity
    if (bold) setTypeface(typeface, Typeface.BOLD)
    setLineSpacing(0f, 1.25f)
}

fun Activity.primaryButton(label: String, onClick: () -> Unit): Button =
    Button(this).apply {
        text = label
        textSize = 16f
        setTextColor(Color.WHITE)
        setTypeface(typeface, Typeface.BOLD)
        background = gradient(this@primaryButton, 16)
        elevation = dp(3).toFloat()
        setPadding(dp(16), dp(12), dp(16), dp(12))
        setOnClickListener { onClick() }
    }

fun Activity.softButton(label: String, color: Int = Palette.BLUE, onClick: () -> Unit): Button =
    Button(this).apply {
        text = label
        textSize = 14f
        setTextColor(color)
        background = rounded(Palette.PALE, 14, this@softButton).apply {
            setStroke(dp(1), Palette.STROKE)
        }
        setPadding(dp(12), dp(8), dp(12), dp(8))
        setOnClickListener { onClick() }
    }

fun Activity.input(
    hintText: String, value: String = "", numeric: Boolean = false,
    password: Boolean = false, multiline: Boolean = false
): EditText = EditText(this).apply {
    hint = hintText
    setText(value)
    textSize = 16f
    setTextColor(Palette.INK)
    setHintTextColor(Palette.MUTED)
    background = rounded(Color.WHITE, 14, this@input).apply {
        setStroke(dp(1), Palette.STROKE)
    }
    setPadding(dp(14), dp(13), dp(14), dp(13))
    inputType = when {
        password -> InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
        numeric -> InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL
        multiline -> InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE
        else -> InputType.TYPE_CLASS_TEXT
    }
    if (multiline) minLines = 2
}

fun Activity.card(): LinearLayout = LinearLayout(this).apply {
    orientation = LinearLayout.VERTICAL
    background = rounded(Color.WHITE, 20, this@card).apply {
        setStroke(dp(1), Palette.STROKE)
    }
    setPadding(dp(16), dp(14), dp(16), dp(14))
    elevation = dp(3).toFloat()
    layoutParams = LinearLayout.LayoutParams(
        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
    ).apply { bottomMargin = dp(12) }
}

fun Activity.scrollOf(content: View): ScrollView = ScrollView(this).apply {
    setBackgroundColor(Palette.BG)
    addView(
        content, ViewGroup.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        )
    )
}

fun Activity.space(heightDp: Int): View = View(this).apply {
    layoutParams = LinearLayout.LayoutParams(
        ViewGroup.LayoutParams.MATCH_PARENT, dp(heightDp)
    )
}

fun Activity.toast(message: String) =
    Toast.makeText(this, message, Toast.LENGTH_LONG).show()

fun LinearLayout.addFull(view: View, topMarginDp: Int = 0) {
    view.layoutParams = LinearLayout.LayoutParams(
        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
    ).apply { topMargin = (topMarginDp * resources.displayMetrics.density).toInt() }
    addView(view)
}

fun LinearLayout.addWeighted(view: View, weight: Float = 1f) {
    view.layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, weight)
    addView(view)
}
