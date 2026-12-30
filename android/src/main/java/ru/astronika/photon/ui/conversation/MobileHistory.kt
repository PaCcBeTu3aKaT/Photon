package ru.astronika.photon.ui.conversation

import android.widget.ListView
import android.widget.BaseAdapter

/** Stable message collection and adapter across local writes/reactions. */
class MobileHistory(val ids:MutableList<String>,private val list:ListView,private val adapter:BaseAdapter){
    fun refresh(next:List<String>,bottom:Boolean){
        val first=list.firstVisiblePosition
        val anchor=ids.getOrNull(first)
        val top=list.getChildAt(0)?.top ?: 0
        if(ids!=next){ids.clear();ids.addAll(next)}
        adapter.notifyDataSetChanged()
        if(ids.isEmpty())return
        if(bottom)list.setSelection(ids.lastIndex)
        else{
            val index=anchor?.let{ids.indexOf(it)}?.takeIf{it>=0}?:first.coerceIn(ids.indices)
            list.setSelectionFromTop(index,top)
        }
    }
    fun animateSent(id:String,duration:Int){
        if(duration<=0)return
        list.post {
            val position=ids.indexOf(id)
            val row=if(position>=0)list.getChildAt(position-list.firstVisiblePosition) else null
            row?.let {
                it.animate().cancel();it.alpha=.35f;it.translationY=30*it.resources.displayMetrics.density;it.scaleX=.97f;it.scaleY=.93f
                it.animate().alpha(1f).translationY(0f).scaleX(1f).scaleY(1f).setDuration(duration.toLong()).start()
            }
        }
    }
}
