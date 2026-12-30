package ru.astronika.photon.ui.media

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.drawable.BitmapDrawable
import android.util.LruCache
import ru.astronika.photon.Emoji
import ru.astronika.photon.Workspace

/** Lazy, bounded crop cache; system mode keeps Android's platform emoji rendering. */
class EmojiArtwork(private val context: Context, private val model: Workspace) {
    private val noto by lazy { read("/emoji.png") }
    private val twemoji by lazy { read("/emoji-twemoji.png") }
    private fun read(path:String):Bitmap=EmojiArtwork::class.java.getResourceAsStream(path)!!.use { BitmapFactory.decodeStream(it)!! }
    private val cache=LruCache<String,Bitmap>(256)
    fun drawable(key:String,size:Int):BitmapDrawable? {
        val pack=EmojiAppearance.selected(model)
        if(pack==EmojiAppearance.SYSTEM)return null
        val index=Emoji.index(key)
        if(index<0)return null
        val cacheKey=pack.name+":"+index
        val bitmap=cache.get(cacheKey)?:Bitmap.createBitmap(if(pack.twemoji(index))twemoji else noto,index%64*32,index/64*32,32,32).also{cache.put(cacheKey,it)}
        return BitmapDrawable(context.resources,bitmap).apply{setBounds(0,0,size,size);setFilterBitmap(true)}
    }
}
