package ru.astronika.photon.ui.navigation

import android.content.Context
import android.view.View
import android.view.ViewGroup
import android.widget.BaseAdapter
import android.widget.FrameLayout

/** ListView recycles its holders; layout is constructed only for visible rows. */
class NavigationAdapter(
    private val context:Context,
    private val render:(NavigationData.Entry)->View
):BaseAdapter(){
    private var entries:List<NavigationData.Entry> = emptyList()
    fun replace(rows:List<NavigationData.Entry>){
        entries=rows.toList()
        notifyDataSetChanged()
    }
    override fun getCount()=entries.size
    override fun getItem(position:Int)=entries[position]
    override fun getItemId(position:Int)=position.toLong()
    override fun getView(position:Int,convertView:View?,parent:ViewGroup):View{
        val holder=convertView as? FrameLayout ?: FrameLayout(context)
        holder.removeAllViews()
        holder.addView(render(getItem(position)),FrameLayout.LayoutParams(-1,-2))
        return holder
    }
}
