package ru.astronika.photon.ui.navigation

import android.content.Context
import android.graphics.Typeface
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView
import ru.astronika.photon.ui.theme.MobileTheme
import ru.astronika.photon.ui.theme.Palette

class ChatRowView(context:Context, avatar:View, data:NavigationData.ChatRow,
                  theme:MobileTheme, palette:Palette, dense:Boolean):LinearLayout(context){
    private fun dp(value:Int)=(value*resources.displayMetrics.density).toInt()
    init{
        orientation=HORIZONTAL;gravity=Gravity.CENTER_VERTICAL
        minimumHeight=dp(if(dense)52 else 64)
        setPadding(dp(7),dp(if(dense)4 else 8),dp(7),dp(if(dense)4 else 8))
        addView(avatar,LayoutParams(dp(42),dp(42)))
        fun label(value:String,size:Float,color:String,font:Typeface=theme.regular)=TextView(context).apply{
            text=value;textSize=size;setTextColor(theme.color(color));typeface=font
            maxLines=1;ellipsize=TextUtils.TruncateAt.END;includeFontPadding=false
        }
        val stack=LinearLayout(context).apply{orientation=VERTICAL;setPadding(dp(10),0,0,0)}
        val top=LinearLayout(context).apply{orientation=HORIZONTAL;gravity=Gravity.CENTER_VERTICAL}
        top.addView(label(data.title(),16f,palette.text(),theme.bold),LayoutParams(0,-2,1f))
        top.addView(label(data.time(),12f,palette.muted()).apply{setPadding(dp(6),0,0,0)})
        stack.addView(top,LayoutParams(-1,-2))
        val lower=LinearLayout(context).apply{orientation=HORIZONTAL;gravity=Gravity.CENTER_VERTICAL;setPadding(0,dp(4),0,0)}
        lower.addView(label(data.preview(),13f,if(data.draft())palette.accent() else palette.muted()),LayoutParams(0,-2,1f))
        if(data.pinned())lower.addView(label("◆ ",12f,palette.muted()))
        if(data.muted())lower.addView(label("− ",12f,palette.muted()))
        if(data.mention())lower.addView(label("@ ",13f,palette.accent(),theme.bold))
        if(data.unread()>0){
            lower.addView(label(if(data.unread()>99)"99+" else data.unread().toString(),12f,
                if(data.muted())palette.text() else palette.rail(),theme.bold).apply{
                gravity=Gravity.CENTER;minWidth=dp(21);setPadding(dp(5),dp(2),dp(5),dp(2))
                background=theme.shape(theme.color(if(data.muted())palette.line() else palette.accent()),dp(10).toFloat())
            })
        }
        stack.addView(lower,LayoutParams(-1,-2))
        addView(stack,LayoutParams(0,-2,1f))
        contentDescription="${data.title()}, ${data.preview()}, непрочитанных: ${data.unread()}"
    }
}
