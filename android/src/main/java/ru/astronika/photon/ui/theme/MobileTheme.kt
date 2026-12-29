package ru.astronika.photon.ui.theme

import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable

class MobileTheme(context: Context) {
    val regular: Typeface = Typeface.createFromAsset(context.assets,"PTSans-Regular.ttf")
    val bold: Typeface = Typeface.createFromAsset(context.assets,"PTSans-Bold.ttf")
    fun color(value:String):Int = Color.parseColor(value)
    fun shape(color:Int,radius:Float) = GradientDrawable().apply {
        setColor(color);cornerRadius=radius
    }
}
