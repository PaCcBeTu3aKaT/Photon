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
}
