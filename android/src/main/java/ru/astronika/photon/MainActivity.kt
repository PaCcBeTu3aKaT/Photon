package ru.astronika.photon

import androidx.activity.ComponentActivity
import ru.astronika.photon.ui.navigation.*
import ru.astronika.photon.ui.conversation.*
import ru.astronika.photon.ui.theme.*
import ru.astronika.photon.ui.media.*
import ru.astronika.photon.ui.animation.Motion
import android.graphics.Typeface
import android.app.AlertDialog
import android.os.Bundle
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.view.*
import android.widget.*
import android.text.*
import android.text.style.*
import java.util.concurrent.Executors

class MainActivity : ComponentActivity() {
    private lateinit var model: Workspace
    // Keep database reads ordered after the previous Activity's final save.
    private companion object {
        val worker = Executors.newSingleThreadExecutor()
    }
    private var screen = "list"
    private var server = ""
    private var chat = ""
    private var tab = ""
    private var tag = ""
    private var archive = false
    private var folder = ""
    private var navigationDirection=1
    private var reactionOverlay:FrameLayout?=null
    private val emojiArtwork by lazy { EmojiArtwork(this,model) }
    private var connectionState=ConnectionState.LOCAL
    private var navigationTitle:TextView?=null
    private var titleKey=""
    private var renderedScreen=""
    private var chatPopup:PopupMenu?=null
    private var mediaHost:LinearLayout?=null
    private var mediaTab="Эмодзи"
    private var settingsCategory="Внешний вид"
    private fun animateIn(view:View,category:String,dx:Int=0,dy:Int=0){
        view.animate().cancel();view.alpha=1f;view.translationX=0f;view.translationY=0f
        val duration=Motion.millis(model,category,170)
        if(duration>0){
            view.alpha=.25f;view.translationX=dp(dx).toFloat();view.translationY=dp(dy).toFloat()
            view.animate().alpha(1f).translationX(0f).translationY(0f).setDuration(duration.toLong()).start()
        }
    }
    private fun updateConnection(state:ConnectionState){
        connectionState=state
        navigationTitle?.let{v->
            val value=state.title(if(archive)"Архив" else if(folder.isNotEmpty())model.title(folder) else "Фотон")
            if(v.text.toString()!=value){v.text=value;animateIn(v,"title",12)}
        }
    }
    private fun toggleArchive(){if(folder.isNotEmpty()){folder="";archive=false;navigationDirection=-1}else{archive=!archive;navigationDirection=if(archive)1 else -1};tab="";search="";draw()}

    private var expanded = false
    private var railVisible = true
    private var call = ""
    private var search = ""
    private val pages:Pages by lazy { Pages(model,mobile) }
    private val netWorker=Executors.newSingleThreadExecutor()
    private val live:NetworkPages by lazy {
        NetworkPages(mobile,netWorker,java.util.concurrent.Executor{r->runOnUiThread{if(!isDestroyed&&!isFinishing)r.run()}},
            {page->routes.clear();panel{page}},
            {done->
                val key=input("Ключ текущего сеанса").apply{
                    inputType=InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
                    importantForAutofill=View.IMPORTANT_FOR_AUTOFILL_NO
                }
                AlertDialog.Builder(this).setTitle("Ключ тестового аккаунта").setView(key)
                    .setPositiveButton("Войти"){_,_->done.accept(key.text.toString());key.text.clear()}
                    .setNegativeButton("Отмена",null).show()
            }).apply{onStatus{updateConnection(it)}}
    }
    override fun onDestroy(){
        live.disconnect();thumbs.close();netWorker.shutdownNow();panelDialog?.dismiss();super.onDestroy()
    }
    private val routes=java.util.ArrayDeque<java.util.function.Supplier<Pages.Page>>()
    private var panelDialog:AlertDialog?=null
    private var exportData=""
    private var archiveData:SavedExport?=null
    private var pictureKey=""
    private var importTarget=""
    private var importType=""
    private var importAccount=""
    private fun guarded(action:()->Unit){
        try{action()}catch(e:java.time.DateTimeException){toast("Проверьте время и часовой пояс")}
        catch(e:IllegalArgumentException){toast(e.message?:"Проверьте данные")}
    }
    private fun panel(body:()->Pages.Page){mobile.show(java.util.function.Supplier{body()})}
    private fun showPage(){
        panelDialog?.dismiss()
        if(routes.isEmpty()){live.disconnect();draw();return}
        val page=routes.peek()!!.get()
        val content=box().apply{setBackgroundColor(bg)}
        val scroll=ScrollView(this).apply{addView(content)}
        if(page.title=="Мой профиль"){
            if(model.get("banner")!=""){
                val banner=ImageView(this)
                thumbs.display(java.io.File(mediaDir,model.get("banner")),1080,banner)
                content.addView(banner,-1,dp(90))
            }
            content.addView(avatar("avatar",model.get("name")){mobile.picture("avatar")},dp(72),dp(72))
        }
        for(row in page.rows){
            val action=row.action
            if(action==null)content.addView(text(row.text,14).apply{setTextColor(dim)})
            else content.addView(text(row.text,16){guarded{action.run()}})
        }
        fun back(){routes.pop();showPage()}
        panelDialog=AlertDialog.Builder(this).setTitle(page.title).setView(scroll)
            .setNegativeButton("Закрыть"){_,_->mobile.close()}
            .setPositiveButton(if(routes.size>1)"Назад" else "Готово"){_,_->back()}
            .setOnCancelListener{back()}.show()
    }
    private fun toMessage(c:String,m:String){
        if(!model.d.visible(c)||m!=""&&!model.d.accessible(m))return
        server=model.d.server(c);open(c)
        if(m!=""){jump=m;draw()}
    }
    private val mobile:Pages.Host=object:Pages.Host{
        override fun show(p:java.util.function.Supplier<Pages.Page>){routes.push(p);showPage()}
        override fun input(name:String,value:String,done:java.util.function.Consumer<String>){
            val field=this@MainActivity.input(name,value)
            AlertDialog.Builder(this@MainActivity).setTitle(name).setView(field)
                .setPositiveButton("Готово"){_,_->guarded{done.accept(field.text.toString())}}
                .setNegativeButton("Отмена",null).show()
        }
        override fun confirm(question:String,yes:Runnable){this@MainActivity.confirm(question){guarded{yes.run()}}}
        override fun open(c:String,m:String){close();toMessage(c,m)}
        override fun refresh(){save();showPage()}
        override fun close(){live.disconnect();panelDialog?.dismiss();routes.clear();selecting=false;chosen.clear();draw()}
        override fun archive(archive:SavedExport){
            archiveData=archive
            startActivityForResult(android.content.Intent(android.content.Intent.ACTION_CREATE_DOCUMENT).apply{
                type="application/zip";putExtra(android.content.Intent.EXTRA_TITLE,"Photon-saved.zip")
            },66)
        }
        override fun export(file:String,content:String){
            exportData=content
            startActivityForResult(android.content.Intent(android.content.Intent.ACTION_CREATE_DOCUMENT).apply{
                type="application/octet-stream";putExtra(android.content.Intent.EXTRA_TITLE,file)
            },62)
        }
        override fun copy(value:String)=this@MainActivity.copy(value)
        override fun search(scope:String,initial:String){close();searchPage(scope,initial)}
        override fun attachDraft(id:String){pickFile("*/*",67,id)}
        override fun previewDraft(id:String,phone:Boolean){
            val owner=this@MainActivity
            val content=box().apply{setBackgroundColor(bg)}
            val width=dp(if(phone)300 else 560)
            content.addView(text(model.d.path(model.get("dest.$id")),13))
            if(model.title(id)!="Без заголовка")content.addView(text(model.title(id),20))
            for(file in model.list("files.$id")){
                if(model.get("kind.$file") in listOf("Фото","GIF")){
                    val v=ImageView(owner).apply{adjustViewBounds=true;contentDescription=model.get("alt.$id")}
                    thumbs.display(java.io.File(mediaDir,model.get("file.$file")),width,v)
                    content.addView(v,width,-2)
                }else content.addView(text(model.title(file),14))
            }
            content.addView(formatted(id,model.get("body.$id")))
            for(key in listOf("signature","series"))if(model.get("$key.$id")!="")content.addView(text(model.get("$key.$id"),13))
            val horizontal=HorizontalScrollView(owner).apply{addView(content,width,-2)}
            AlertDialog.Builder(owner).setTitle(if(phone)"Телефон" else "ПК").setView(ScrollView(owner).apply{addView(horizontal)})
                .setPositiveButton("Закрыть",null).show()
        }
        override fun picture(key:String){pictureKey=key;pickFile("image/*",63)}
        override fun qr(address:String){
            try{
                val image=android.graphics.Bitmap.createBitmap(ProfileCode.pixels(address,320),320,320,android.graphics.Bitmap.Config.ARGB_8888)
                AlertDialog.Builder(this@MainActivity).setTitle(address).setView(ImageView(this@MainActivity).apply{setImageBitmap(image)}).show()
            }catch(e:Exception){toast(address)}
        }
    }
    private var returnToSearch:(()->Unit)?=null
    private fun searchPage(scope:String,initial:String,sortBy:String="Новые",start:Int=0){
        val q=input("Слова, от:@имя, тип:pdf, с:гггг-мм-дд",initial)
        val results=box()
        val body=box().apply{setBackgroundColor(bg);addView(q)}
        val nav=box(true)
        var order=sortBy
        var token=0
        var future:java.util.concurrent.Future<*>?=null
        val dialog=AlertDialog.Builder(this).setTitle("Локально · "+if(scope=="")"Все" else model.d.path(scope)).setView(body)
            .setNegativeButton("Закрыть",null).setPositiveButton("Сохранить"){_,_->
                if(q.text.isNotBlank()){val id=model.create("queries",q.text.toString());model.set("scope.$id",scope);model.add("short",id);draw()}
            }.create()
        fun run(offset:Int){
            val request=++token;future?.cancel(true)
            q.postDelayed({
                if(request==token&&dialog.isShowing){
                    val data=model.snapshotForSearch()
                    val query=q.text.toString()
                    val sort=order
                    future=netWorker.submit {
                        val found=runCatching{Search(data,query,java.time.ZoneId.systemDefault()).results(scope,sort,offset,31)}
                        runOnUiThread{
                            if(request==token&&dialog.isShowing&&!isDestroyed){
                                results.removeAllViews()
                                val ids=found.getOrNull()
                                if(ids.isNullOrEmpty())results.addView(text(if(ids==null)"Проверьте дату" else "Совпадений нет"))
                                if(offset>0)results.addView(text("Предыдущие"){run(offset-30)})
                                var previous=""
                                for(hit in ids.orEmpty().take(30)){
                                    val m=hit.id
                                    if(!model.d.accessible(m)||data.title(m)!=model.title(m))continue
                                    val c=model.get("origin.$m")
                                    if(c!=previous){results.addView(text(model.d.path(c),14).apply{setTextColor(dim)});previous=c}
                                    val snippet=SpannableStringBuilder(model.get("author.$m")+"   "+model.time(m,"dd.MM.yyyy HH:mm")+"\n"+hit.before)
                                    val begin=snippet.length
                                    snippet.append(hit.match)
                                    if(snippet.length>begin)snippet.setSpan(BackgroundColorSpan(accent),begin,snippet.length,Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                                    snippet.append(hit.after)
                                    val result=text("",15){
                                        dialog.dismiss();toMessage(c,m)
                                        returnToSearch={searchPage(scope,query,sort,offset)}
                                        jump=m;draw()
                                    }
                                    result.text=snippet;results.addView(result)
                                }
                                if((ids?.size?:0)>30)results.addView(text("Далее"){run(offset+30)})
                            }
                        }
                    }
                }
            },190)
        }
        for(sort in listOf("Новые","Старые","Релевантность"))nav.addView(text(sort,13){order=sort;run(0)})
        nav.addView(text("Везде",13){dialog.dismiss();searchPage("",q.text.toString())})
        body.addView(HorizontalScrollView(this).apply{addView(nav)})
        val filters=box(true)
        for(key in listOf("с","по"))filters.addView(text(if(key=="с")"С даты" else "По дату",14){
            val now=java.time.LocalDate.now()
            android.app.DatePickerDialog(this,{_,year,month,day->q.append(" $key:"+java.time.LocalDate.of(year,month+1,day))},
                now.year,now.monthValue-1,now.dayOfMonth).show()
        })
        for(key in listOf("от:@","в:","тип:pdf","метка:","серия:","есть:ссылка","есть:закреп","есть:реакция","есть:я","есть:новое","есть:упоминание"))
            filters.addView(text(key,14){q.append(" $key");q.requestFocus()})
        body.addView(HorizontalScrollView(this).apply{addView(filters)})
        body.addView(ScrollView(this).apply{addView(results)})
        q.watch{run(0)};dialog.setOnDismissListener{future?.cancel(true)};dialog.show();run(start)
    }
    private val thumbs by lazy{Thumbnails(this)}
    private fun avatar(key:String,fallback:String,action:()->Unit):View{
        val file=model.get(key)
        if(file.isEmpty())return text(fallback.take(1),16,action).apply{
            setPadding(0,0,0,0);background=shape(accent,40);gravity=Gravity.CENTER;contentDescription=fallback
        }
        val view=ImageView(this).apply{
            background=shape(accent,55);clipToOutline=true;scaleType=ImageView.ScaleType.CENTER_CROP
            contentDescription=fallback;setOnClickListener{action()}
        }
        thumbs.display(java.io.File(mediaDir,file),256,view);return view
    }
    private fun gallery(id:String,start:Int){
        val files=model.list("files.$id")
        var index=start
        val display=ImageView(this).apply{scaleType=ImageView.ScaleType.FIT_CENTER;contentDescription=model.get("alt.$id")}
        val nav=box(true)
        val title=text("",14)
        val body=box().apply{setBackgroundColor(bg);addView(title);addView(display,-1,resources.displayMetrics.heightPixels/2);addView(nav)}
        val dialog=AlertDialog.Builder(this).setView(body).create()
        fun show(){
            val file=files[index]
            display.scaleX=1f;display.scaleY=1f
            title.text=model.title(file)
            thumbs.display(java.io.File(mediaDir,model.get("file.$file")),1800,display)
        }
        display.setOnClickListener{
            val zoom=if(display.scaleX>1f)1f else 2f
            display.scaleX=zoom;display.scaleY=zoom
        }
        nav.addView(text("‹",22){index=(index+files.size-1)%files.size;show()})
        if(!model.flag("noCopy."+model.d.root(model.get("origin.$id"))))nav.addView(text("Сохранить",14){saveAttachment(files[index])})
        nav.addView(text("К сообщению",14){dialog.dismiss();toMessage(model.get("origin.$id"),id)})
        nav.addView(text("›",22){index=(index+1)%files.size;show()})
        show();dialog.show()
    }
    private fun crop(file:java.io.File,key:String,pack:String="",name:String=""){
        val current=model.account()
        netWorker.execute{
            val image=Thumbnails.decode(file,1536)
            runOnUiThread{
                if(image==null||isDestroyed||model.account()!=current){file.delete();if(!isDestroyed)toast("Не удалось прочитать изображение");return@runOnUiThread}
                val banner=key=="banner"
                val ratio=if(banner)3 else 1
                val side=minOf(resources.displayMetrics.widthPixels*2/3,resources.displayMetrics.heightPixels/3)
                val display=ImageView(this).apply{
                    scaleType=ImageView.ScaleType.MATRIX
                    if(!banner&&key!="sticker"){background=shape(accent,side);clipToOutline=true}
                }
                display.setImageBitmap(image)
                val zoom=SeekBar(this).apply{max=300;contentDescription="Масштаб"}
                val x=SeekBar(this).apply{max=100;progress=50;contentDescription="Положение по горизонтали"}
                val y=SeekBar(this).apply{max=100;progress=50;contentDescription="Положение по вертикали"}
                val rect=android.graphics.Rect()
                fun adjust(){
                    val w=(minOf(image.width,image.height*ratio)/(1+zoom.progress/100f)).toInt().coerceAtLeast(1)
                    val h=(w/ratio).coerceAtLeast(1)
                    val left=(image.width-w)*x.progress/100
                    val top=(image.height-h)*y.progress/100
                    rect.set(left,top,left+w,top+h)
                    display.imageMatrix=android.graphics.Matrix().apply{
                        setRectToRect(android.graphics.RectF(rect),android.graphics.RectF(0f,0f,side.toFloat(),side.toFloat()/ratio),android.graphics.Matrix.ScaleToFit.FILL)
                    }
                }
                val listener=object:SeekBar.OnSeekBarChangeListener{
                    override fun onProgressChanged(view:SeekBar,value:Int,fromUser:Boolean){adjust()}
                    override fun onStartTrackingTouch(view:SeekBar){}
                    override fun onStopTrackingTouch(view:SeekBar){}
                }
                val body=box().apply{
                    gravity=Gravity.CENTER_HORIZONTAL;addView(display,side,side/ratio)
                    for(bar in listOf(zoom,x,y)){addView(bar,-1,dp(45));bar.setOnSeekBarChangeListener(listener)}
                }
                adjust()
                AlertDialog.Builder(this).setTitle("Кадрирование").setView(body)
                    .setNegativeButton("Отмена"){_,_->file.delete()}.setOnCancelListener{file.delete()}
                    .setPositiveButton("Применить"){_,_->
                        netWorker.execute{
                            val ok=runCatching{
                                val cropped=android.graphics.Bitmap.createBitmap(image,rect.left,rect.top,rect.width(),rect.height())
                                file.outputStream().use{out->check(cropped.compress(android.graphics.Bitmap.CompressFormat.PNG,100,out))}
                            }.isSuccess
                            runOnUiThread{
                                if(ok&&!isDestroyed&&current==model.account()){
                                    if(key=="sticker"){
                                        MediaShelf(model,"Стикеры").add(name.substringBeforeLast('.')+".png",file.name,pack)
                                        save();shelf("Стикеры")
                                    }else{model.set(key,file.name);mobile.refresh()}
                                }
                                else file.delete()
                            }
                        }
                    }.show()
            }
        }
    }
    private fun pickFile(mime:String,code:Int,destination:String=chat){
        importAccount=model.account();importTarget=destination
        startActivityForResult(android.content.Intent(android.content.Intent.ACTION_OPEN_DOCUMENT).apply{
            type=mime;addCategory(android.content.Intent.CATEGORY_OPENABLE)
        },code)
    }
    private fun receiveFile(uri:android.net.Uri,code:Int){
        val c=importTarget;val account=importAccount;val mode=if(code==67)"" else importType
        if(account!=model.account())return
        val name=contentResolver.query(uri,arrayOf(android.provider.OpenableColumns.DISPLAY_NAME),null,null,null)?.use{
            if(it.moveToFirst())it.getString(0) else null
        }?:"Файл"
        val file=java.io.File(mediaDir,java.util.UUID.randomUUID().toString()+".bin")
        val mime=contentResolver.getType(uri).orEmpty()
        fun store(caption:String){
            worker.execute{
                try{
                    contentResolver.openInputStream(uri)!!.use{src->file.outputStream().use{out->
                        val buffer=ByteArray(65536)
                        var total=0L
                        while(true){
                            val n=src.read(buffer);if(n<0)break
                            total+=n;if(code==68)require(total<=16*1024*1024)
                            out.write(buffer,0,n)
                        }
                    }}
                    if(code==68){
                        val opts=android.graphics.BitmapFactory.Options().apply{inJustDecodeBounds=true}
                        android.graphics.BitmapFactory.decodeFile(file.path,opts)
                        require(opts.outWidth in 1..4096&&opts.outHeight in 1..4096)
                        require(opts.outMimeType=="image/gif"||mode=="Стикеры"&&opts.outMimeType in listOf("image/png","image/webp"))
                    }
                    runOnUiThread{
                        if(isDestroyed||model.account()!=account){file.delete()}
                        else if(code==63)crop(file,pictureKey)
                        else if(code==69)crop(file,"sticker",c,name)
                        else if(code==68){
                            MediaShelf(model,mode).add(name.ifBlank{"Медиа"},file.name,c);save();shelf(mode)
                        }
                        else if(if(code==67)pages.ed.canAttach(c,1) else model.d.writable(c)){
                            val type=when{
                                mode!=""->mode
                                mime=="image/gif"->"GIF"
                                mime.startsWith("image/")->"Фото"
                                mime.startsWith("video/")->"Видео"
                                mime.startsWith("audio/")->"Аудио"
                                else->"Файлы"
                            }
                            if(code==67){
                                pages.ed.attach(c,name.ifBlank{"Файл"},file.name,type)
                                mobile.refresh()
                                return@runOnUiThread
                            }
                            val m=model.send(c,"Я",caption.ifBlank{name})
                            val id=model.create("files.$m",name);model.set("file.$id",file.name)
                            model.set("kind.$id",type);model.set("media.$m",type)
                            if(type in listOf("Стикеры","GIF"))model.add("library.$type",id)
                            draw()
                        }else file.delete()
                    }
                }catch(e:Exception){file.delete();runOnUiThread{toast("Не удалось сохранить файл")}}
            }
        }
        if(code==63||code in 67..69)store("") else {
            val caption=input("Подпись",model.get("draft.$c"))
            AlertDialog.Builder(this).setTitle(name).setView(caption).setPositiveButton("Отправить"){_,_->store(caption.text.toString())}
                .setNegativeButton("Отмена",null).show()
        }
    }
    private fun chooseMedia(){
        choose("Вложения",listOf("Файл, фото или видео","Стикеры","GIF","Опрос или контакт")){n->
            if(n==3){panel{pages.attachments(chat)};return@choose}
            importType=listOf("","Стикеры","GIF")[n]
            if(n==0)pickFile("*/*",64) else shelf(importType)
        }
    }
    private fun shelf(kind:String,editor:EditText?=null){
        if(editor!=null&&mediaHost!=null){showMedia(kind,editor);return}
        val dialog=AlertDialog.Builder(this).create()
        dialog.setView(ScrollView(this).apply{addView(shelfContent(kind){dialog.dismiss()})})
        dialog.setOnDismissListener{save()};dialog.show()
    }
    private fun shelfContent(kind:String,close:()->Unit):View{
        val shelf=MediaShelf(model,kind)
        val current=chat
        val body=box().apply{setBackgroundColor(bg)}
        val q=input("Название, набор, эмодзи")
        val groups=shelf.groups()
        var group=model.get("shelf.$kind").takeIf{it in groups}?:MediaShelf.ALL
        var page=model.number("shelfPage.$kind").toInt()
        val filters=box(true)
        val grid=GridLayout(this).apply{columnCount=3}
        val nav=box(true)
        val actions=box(true)
        fun refresh(){
            grid.removeAllViews();nav.removeAllViews();filters.removeAllViews()
            for(key in groups)filters.addView(text(model.value("title.$key",key),14){group=key;page=0;refresh()}.apply{
                if(group==key)background=shape(accent,5)
            })
            val files=shelf.find(group,q.text.toString())
            page=page.coerceIn(0,((files.size-1)/12).coerceAtLeast(0))
            model.set("shelf.$kind",group)
            if(q.text.isBlank())model.set("shelfPage.$kind",page.toString())
            for(file in files.drop(page*12).take(12)){
                val image=ImageView(this).apply{
                    contentDescription=model.title(file)
                    if(file in model.list("favoriteFiles"))background=shape(accent,5)
                    setPadding(dp(5),dp(5),dp(5),dp(5))
                    setOnClickListener{
                        fun send(){guarded{if(current==chat){shelf.send(current,file);close();currentHistory?.refresh(visibleMessages(),true);save()}}}
                        if(model.flag("instant.$kind"))send() else confirm("Отправить "+model.title(file)+"?"){send()}
                    }
                    setOnLongClickListener{close();panel{pages.asset(kind,file)};true}
                }
                thumbs.display(java.io.File(mediaDir,model.get("file.$file")),240,image,kind=="GIF")
                grid.addView(image,GridLayout.LayoutParams().apply{width=0;height=dp(78);columnSpec=GridLayout.spec(GridLayout.UNDEFINED,1f)})
            }
            nav.addView(text("‹",22){if(page>0){page--;refresh()}})
            nav.fill(text(if(files.isEmpty())"Нет совпадений" else "${page+1} / ${(files.size+11)/12}",14))
            nav.addView(text("›",22){if(page*12+12<files.size){page++;refresh()}})
        }
        actions.addView(text("Импорт",14){close();importType=kind;pickFile(if(kind=="GIF")"image/gif" else "image/*",68,group)})
        if(kind=="Стикеры")actions.addView(text("Из фото",14){close();pickFile("image/*",69,group)})
        actions.addView(text("Наборы",14){close();panel{pages.packs(kind)}})
        body.addView(q)
        body.addView(HorizontalScrollView(this).apply{addView(filters)})
        body.addView(grid);body.addView(nav)
        body.addView(HorizontalScrollView(this).apply{addView(actions)})
        body.addView(text("Удерживайте для настройки",13).apply{setTextColor(dim)})
        q.watch{page=0;refresh()};refresh();return body
    }
    private val theme by lazy { MobileTheme(this) }
    private val palette get()=Palette.of(light)
    private var host:FrameLayout?=null
    private var currentHistory:MobileHistory?=null
    private var editor:EditText?=null
    private var editorChat=""
    private var editorAccount=""
    private var firstUnread=""
    private val light get() = model.flag("light")
    private val ink get() = theme.color(palette.text())
    private val bg get() = theme.color(palette.base())
    private val panel get() = theme.color(palette.surface())
    private val accent get() = theme.color(palette.outgoing())
    private val dim get() = theme.color(palette.muted())
    private fun dp(v:Int)=(v*resources.displayMetrics.density).toInt()
    private fun box(horizontal:Boolean=false)=LinearLayout(this).apply {
        orientation=if(horizontal) LinearLayout.HORIZONTAL else LinearLayout.VERTICAL
        gravity=if(horizontal) Gravity.CENTER_VERTICAL else Gravity.START
    }
    private fun shape(color:Int,r:Int=9)=theme.shape(color,dp(r).toFloat())
    private fun text(value:String,size:Int=16,action:(()->Unit)?=null)=TextView(this).apply {
        typeface=theme.regular;setText(value);setTextColor(ink);textSize=(size+if(model.flag("large"))2 else 0).toFloat()
        setPadding(dp(11),dp(8),dp(11),dp(8));gravity=Gravity.CENTER_VERTICAL
        if(action!=null){minimumHeight=dp(48);setOnClickListener{action()}}
    }
    private fun icon(res:Int,desc:String,active:Boolean=false,action:()->Unit)=ImageButton(this).apply {
        glyph(resources.getResourceEntryName(res).removePrefix("ic_"));contentDescription=desc;setColorFilter(if(active) ink else dim)
        background=shape(if(active) accent else Color.TRANSPARENT)
        scaleType=ImageView.ScaleType.FIT_CENTER;setPadding(dp(13),dp(13),dp(13),dp(13))
        layoutParams=LinearLayout.LayoutParams(dp(48),dp(48));setOnClickListener{action()}
    }
    private fun LinearLayout.fill(v:View) {
        addView(v,if(orientation==LinearLayout.VERTICAL) LinearLayout.LayoutParams(-1,0,1f) else LinearLayout.LayoutParams(0,-2,1f))
    }
    private fun LinearLayout.scrolling(content:View):ScrollView {
        val scroll=ScrollView(this@MainActivity).apply {addView(content,ViewGroup.LayoutParams(-1,-2))}
        fill(scroll);return scroll
    }
    private fun input(h:String,value:String="")=EditText(this).apply {
        typeface=theme.regular;setText(value);hint=h;setHintTextColor(dim);setTextColor(ink);background=shape(panel)
        setPadding(dp(12),dp(10),dp(12),dp(10));textSize=16f;minHeight=dp(48)
    }
    private fun EditText.watch(f:(String)->Unit) {
        addTextChangedListener(object:TextWatcher{
            override fun beforeTextChanged(s:CharSequence?,a:Int,b:Int,c:Int){}
            override fun onTextChanged(s:CharSequence?,a:Int,b:Int,c:Int){}
            override fun afterTextChanged(s:Editable?){ f(s.toString()) }
        })
    }
    private fun ask(title:String,old:String="",accept:(String)->Unit) {
        val field=input(title,old)
        AlertDialog.Builder(this).setTitle(title).setView(field).setPositiveButton("Готово"){_,_->
            val value=field.text.toString().trim()
            if(value.isNotEmpty()){accept(value);draw()}
        }.setNegativeButton("Отмена",null).show()
    }
    private fun choose(title:String,items:List<String>,action:(Int)->Unit) {
        AlertDialog.Builder(this).setTitle(title).setItems(items.toTypedArray()){_,n->action(n);draw()}.show()
    }
    private val writer by lazy {
        WorkspaceWriter(worker,store) {
            runOnUiThread { Toast.makeText(applicationContext,"Не удалось записать данные",Toast.LENGTH_LONG).show() }
        }
    }
    private fun save() = writer.request(model)
    private lateinit var mediaDir:java.io.File
    private val store=ProfileStore(database("photon.db")){id->database("profile-$id.db")}
    private fun database(name:String):Workspace.Store=object:Workspace.Store{
        private fun db()=openOrCreateDatabase(name,MODE_PRIVATE,null).apply{
            execSQL("CREATE TABLE IF NOT EXISTS state (id INTEGER PRIMARY KEY,payload BLOB NOT NULL)")
        }
        override fun read():ByteArray?=db().use{database->
            database.rawQuery("SELECT payload FROM state WHERE id=1",null).use{if(it.moveToFirst())it.getBlob(0) else null}
        }
        override fun write(bytes:ByteArray){db().use{it.execSQL("INSERT OR REPLACE INTO state VALUES(1,?)",arrayOf<Any>(bytes))}}
    }
    override fun onCreate(state:Bundle?){
        super.onCreate(state)
        if(state!=null){
            chat=state.getString("chat","");server=state.getString("server","");screen=state.getString("screen","list")
            tab=state.getString("tab","");archive=state.getBoolean("archive")
        }
        worker.execute{
            try{
                val loaded=Workspace(store.withMedia(filesDir).read())
                ProfileStore.migrateMedia(loaded,filesDir)
                mediaDir=ProfileStore.directory(filesDir,loaded.account())
                runOnUiThread{if(!isDestroyed){model=loaded
                    model.onUnusedAudio{player?.release();player=null}
                    draw()}}
            }catch(e:Exception){runOnUiThread{Toast.makeText(this,"Ошибка чтения локальной базы",Toast.LENGTH_LONG).show();finish()}}
        }
    }
    private val timer=android.os.Handler(android.os.Looper.getMainLooper())
    private val schedule=object:Runnable{
        override fun run(){
            if(::model.isInitialized&&!recorder.active&&pages.ed.tick(System.currentTimeMillis())>0)draw()
            timer.postDelayed(this,5000)
        }
    }
    override fun onSaveInstanceState(out:Bundle){
        super.onSaveInstanceState(out);out.putString("chat",chat);out.putString("server",server)
        out.putString("screen",screen);out.putString("tab",tab);out.putBoolean("archive",archive)
    }
    override fun onResume(){super.onResume();timer.post(schedule)}
    override fun onPause(){timer.removeCallbacks(schedule);player?.release();player=null
        if(::model.isInitialized){
            if(camera.active){camera.discard();toast("Кружок отменён при выходе из приложения")}
            if(screen=="chat")remember()
            if(recorder.active){recorder.discard();draw();toast("Запись отменена при выходе из приложения")}
            save()
        }
        super.onPause()}

    @Deprecated("Legacy navigation")
    override fun onBackPressed(){if(reactionOverlay!=null)closeReactions()
        else if(::model.isInitialized&&recorder.active)discardPrompt()
        else if(screen=="details"){screen="chat";draw()}
        else if(screen=="chat"&&model.d.parent(chat)!="")parentThread()
        else if(screen!="list"){screen="list";draw()}else if(folder.isNotEmpty()||archive){toggleArchive()}else if(server!=""){home()}else finish()}
    private fun parentThread(){
        val post=model.get("post.$chat")
        toMessage(model.d.parent(chat),if(model.d.accessible(post))post else "")
    }
    private fun home(){server="";archive=false;folder="";screen="list";draw()}
    private fun open(id:String){if(!model.d.visible(id))return
        navigationDirection=if(screen=="chat"&&model.list("chats").indexOf(id)<model.list("chats").indexOf(chat))-1 else 1
        returnToSearch=null;chat=id;filter="";jump=model.list("unread.$id").firstOrNull().orEmpty();firstUnread=jump;model.d.read(id);restoreY=null;selecting=false;chosen.clear();expandedReactions.clear();screen="chat";tag="";model.set("current"+if(server=="")"" else ".$server",id);draw()}
    private fun account(id:String){
        val target=runCatching{ProfileStore.directory(filesDir,id)}.getOrElse{toast("Ошибка хранилища");finish();return}
        live.disconnect();player?.release();player=null;routes.clear();foldedReplies.clear();thumbs.clear();model.switchTo(id);mediaDir=target
        returnToSearch=null;call="";chat="";tab="";archive=false;search="";home()
    }
    private fun accounts(){
        val ids=model.accounts()
        choose("Аккаунты",ids.map{model.accountName(it)+"   "+model.unread(it)}+"Добавить аккаунт"){n->
            if(n<ids.size)account(ids[n]) else ask("Имя"){model.newAccount(it);account(model.account())}
        }
    }
    private fun rail():View{
        val v=box();v.setPadding(dp(4),dp(4),dp(4),dp(4));v.setBackgroundColor(theme.color(palette.rail()))
        val links=box()
        links.addView(icon(R.drawable.ic_messages_square,"Сообщения",server==""){home()})
        links.addView(icon(R.drawable.ic_server,"Серверы",server!=""){expanded=!expanded;draw()})
        if(!model.flag("hideInbox"))links.addView(icon(R.drawable.ic_plus,"Входящие"){panel{pages.inbox("")}}.apply{glyph("bell")})
        for(id in model.list("short"))links.addView(text(model.d.path(id).take(1),16){
            when(id){
                in model.list("servers")->{server=id;archive=false;screen="list";draw()}
                in model.list("queries")->searchPage(model.get("scope.$id"),model.title(id))
                in model.list("tags")->{toMessage("saved","");tag=id;draw()}
                else->toMessage(id,"")
            }
        }.apply{contentDescription=model.d.path(id);gravity=Gravity.CENTER})
        fun serverLink(s:String){
            links.addView(text(model.title(s).take(1),17){server=s;archive=false;screen="list";draw()}.apply{
                gravity=Gravity.CENTER;background=shape(if(server==s)accent else panel)
                setOnLongClickListener{
                    val folders=model.list("serverFolders")
                    choose("Переместить",listOf("Без папки")+folders.map{model.title(it)}){model.set("sf.$s",if(it==0)"" else folders[it-1])};true
                }
            })
        }
        if(expanded){
            model.list("servers").filter{model.get("sf.$it")==""}.forEach{serverLink(it)}
            for(f in model.list("serverFolders")){
                links.addView(icon(R.drawable.ic_folder,model.title(f)){model.toggle("open.$f");draw()})
                if(model.flag("open.$f"))model.list("servers").filter{model.get("sf.$it")==f}.forEach{serverLink(it)}
            }
        }
        links.addView(icon(R.drawable.ic_plus,"Создать"){choose("Добавить",listOf("Сервер","Папку серверов")){n->
            ask("Название"){if(n==0)server=model.server(it) else model.create("serverFolders",it);expanded=true}
        }})
        v.scrolling(links)
        if(call!="")v.addView(icon(R.drawable.ic_phone_off,"Завершить звонок",true){call="";draw()})
        v.addView(icon(R.drawable.ic_settings,"Настройки"){screen="settings";draw()})
        v.addView(avatar("avatar",model.value("nickname",model.get("name"))){
            choose(model.get("name"),listOf("Профиль","Аккаунты","Настройки","Все действия")){when(it){
                0->panel{pages.profile()};1->accounts();2->screen="settings";else->panel{pages.home()}
            }}
        }.apply{
            setOnLongClickListener{accounts();true}
        },dp(48),dp(48))
        return v
    }
    private fun draw(){
        if(isDestroyed || isFinishing) return
        save()
        val oldEditor=editor
        val restoreEditor=screen=="chat"&&editorChat==chat&&editorAccount==model.account()&&oldEditor?.hasFocus()==true
        val selectionStart=oldEditor?.selectionStart?:0;val selectionEnd=oldEditor?.selectionEnd?:0
        closeReactions();editor=null;currentHistory=null;scrollChat=null;mediaHost=null;navigationTitle=null;chatPopup?.dismiss();chatPopup=null
        val root=box(true);root.setBackgroundColor(bg)
        root.setOnApplyWindowInsetsListener{view,insets->
            @Suppress("DEPRECATION")
            view.setPadding(insets.systemWindowInsetLeft,insets.systemWindowInsetTop,insets.systemWindowInsetRight,insets.systemWindowInsetBottom)
            insets
        }
        if(railVisible&&(screen=="list"||screen=="chat"&&model.flag("always")))root.addView(rail(),dp(56),-1)
        val v=box();v.setPadding(dp(6),0,dp(6),dp(6));root.addView(v,LinearLayout.LayoutParams(0,-1,1f))
        val h=box(true);h.setBackgroundColor(theme.color(palette.sidebar()))
        h.addView(icon(if(screen=="list"&&!archive&&folder.isEmpty())R.drawable.ic_panel_left else R.drawable.ic_arrow_left,"Навигация"){
            if(screen=="chat"&&model.d.parent(chat)!="")parentThread()
            else{if(screen=="list"&&(archive||folder.isNotEmpty())){toggleArchive()}else{if(screen=="list")railVisible=!railVisible else screen=if(screen=="details")"chat" else "list";draw()}}
        })
        val title=when(screen){
            "chat"->when(chat){"saved"->"Избранное";"feed"->"Наука и технологии";else->model.title(chat)}
            "details"->"Информация"
            "settings"->"Настройки"
            "profile"->"Профиль"
            else->if(server!="")model.title(server) else connectionState.title(if(archive)"Архив" else if(folder.isNotEmpty())model.title(folder) else "Фотон")
        }
        val contact=screen=="chat"&&chat!="feed"&&chat!="saved"
        if(contact)h.addView(avatar("avatar.$chat",title){details()},dp(36),dp(36))
        val heading=text(title,17).apply{
            typeface=theme.bold;maxLines=1;ellipsize=TextUtils.TruncateAt.END
            if(contact)setOnClickListener{details()}
        }
        h.fill(heading)
        if(screen=="list"&&server=="")navigationTitle=heading
        if(titleKey!=title){titleKey=title;animateIn(heading,"title",12)}
        if(screen=="list")h.addView(icon(R.drawable.ic_plus,"Создать"){create()})
        if(contact&&!model.flag("blocked.$chat")&&(!model.flag("always")||resources.configuration.screenWidthDp>=400))h.addView(icon(R.drawable.ic_phone,"Макет звонка"){call=if(call=="")title else "";draw()})
        if(screen=="chat")h.addView(icon(R.drawable.ic_ellipsis,"Действия с чатом"){}.apply{setOnClickListener{chatMenu(it)}})
        v.addView(h)
        if(call!="")v.addView(text("Макет звонка · $call   ×",13){call="";draw()}.apply{background=shape(accent)})
        when(screen){
            "list"->list(v)
            "chat"->messages(v)
            "details"->detailsPage(v)
            else->settings(v)
        }
        val frame=host?:FrameLayout(this).also{host=it;setContentView(it)}
        val route="$screen:$server:"+if(screen=="chat")chat else "$archive:$tab:$folder"
        val previous=frame.getChildAt(frame.childCount-1)
        val changed=renderedScreen!=route
        val duration=Motion.millis(model,if(folder.isNotEmpty()||archive)"folders" else "navigation",240)
        previous?.animate()?.cancel()
        frame.removeAllViews()
        if(changed&&previous!=null&&duration>0&&frame.width>0){
            previous.translationX=0f;previous.alpha=1f
            frame.addView(previous,FrameLayout.LayoutParams(-1,-1))
            previous.isEnabled=false
            frame.addView(root,FrameLayout.LayoutParams(-1,-1))
            val distance=(frame.width*navigationDirection).toFloat()
            root.translationX=distance
            previous.animate().translationX(-distance).setDuration(duration.toLong()).start()
            root.animate().translationX(0f).setDuration(duration.toLong()).withEndAction{if(previous.parent===frame)frame.removeView(previous)}.start()
        }else frame.addView(root,FrameLayout.LayoutParams(-1,-1))
        renderedScreen=route
        if(restoreEditor)editor?.let{input->
            input.requestFocus();val length=input.text.length
            input.setSelection(selectionStart.coerceIn(0,length),selectionEnd.coerceIn(0,length))
        }
    }
    private fun create(){
        if(server!=""){ask("Комната"){model.create("rooms.$server",it)};return}
        val kinds=listOf("Контакт","Группа","Канал","Папка","Вкладка")
        choose("Создать",kinds){k->ask("Название"){name->
            if(k<3){archive=false;tab="";search="";open(model.chat(name,kinds[k]))}else model.create(if(k==3)"folders" else "tabs",name)
        }}
    }
    private fun tabs(v:LinearLayout,key:String,selected:String,set:(String)->Unit){
        val row=box(true)
        for(g in listOf("")+model.list(key))row.addView(text(if(g=="")"Все" else model.title(g),14){set(g);draw()}.apply{
            if(selected==g)background=shape(panel)
        })
        v.addView(HorizontalScrollView(this).apply{addView(row)})
    }
    private fun list(v:LinearLayout){
        val list=ListView(this).apply{divider=null;dividerHeight=0;setBackgroundColor(bg)}
        val adapter=NavigationAdapter(this){ entry ->
            val id=entry.id()
            when(entry.kind()){
                NavigationData.Kind.CHAT -> {
                    val row=ChatRowView(this,avatar("avatar.$id",model.title(id)){open(id)},
                        NavigationData.row(model,id,tab),theme,palette,model.flag("dense"))
                    row.setOnClickListener{open(id)}
                    row.setOnLongClickListener{
                        choose(model.title(id),listOf(if(archive)"Восстановить" else "В архив","Папка","Вкладки","Переименовать",
                            if(id in model.list("top.$tab"))"Открепить" else "Закрепить",
                            if(model.flag("quiet.$id"))"Включить уведомления" else "Отключить уведомления")){n->
                            when(n){
                                0->model.toggle("arch.$id")
                                1->{val folders=listOf("")+model.list("folders");choose("Папка",folders.map{if(it=="")"Без папки" else model.title(it)}){model.set("folder.$id",folders[it])}}
                                2->{val groups=model.list("tabs");choose("Вкладки",groups.map{(if(model.list("group.$it").contains(id))"✓ " else "")+model.title(it)}){model.d.membership(groups[it],id)}}
                                3->ask("Название",model.title(id)){model.set("title.$id",it)}
                                4->model.flip("top.$tab",id)
                                5->model.toggle("quiet.$id")
                            }
                        };true
                    }
                    row
                }
                NavigationData.Kind.ARCHIVE->text("Архив · "+model.chats("",true,"").size){toggleArchive()}
                NavigationData.Kind.SAVED->text("Избранное"){open("saved")}
                NavigationData.Kind.FEEDS->text("Ленты"){panel{pages.feeds()}}
                NavigationData.Kind.FOLDER->text("›   "+model.title(id),14){folder=id;search="";navigationDirection=1;draw()}.apply{typeface=theme.bold;setTextColor(dim)}
                NavigationData.Kind.CATEGORY->text(
                    (if(model.flag("closed.$id"))"›  " else "⌄  ")+model.title(id),14){
                    model.toggle("closed.$id")
                    draw()
                }.apply{typeface=theme.bold;setTextColor(dim)}
                NavigationData.Kind.TEXT_ROOM,NavigationData.Kind.VOICE_ROOM->{
                    val voice=entry.kind()==NavigationData.Kind.VOICE_ROOM
                    val unread=model.list("unread.$id").size
                    text((if(voice)"◉   " else "#   ")+model.title(id)+(if(unread>0)"  · $unread" else "")){
                        if(voice){call=model.title(id);draw()}else open(id)
                    }.apply{
                        if(unread>0)typeface=theme.bold
                        setOnLongClickListener{panel{pages.room(server,id)};true}
                    }
                }
            }
        }
        list.adapter=adapter
        if(server!=""){
            v.addView(text("Управление сервером"){panel{pages.community(server)}})
            adapter.replace(NavigationData.rooms(model,server));v.fill(list)
            v.addView(text("Создать комнату"){ask("Комната"){name->open(model.create("rooms.$server",name))}})
            v.addView(text("Общая голосовая · макет",14){call=model.title(server);draw()})
            return
        }
        fun refresh(){adapter.replace(NavigationData.folderView(model,tab,archive,search,folder))}
        v.addView(input("Поиск по чатам",search).apply{watch{search=it;refresh()}})
        if(!archive)tabs(v,"tabs",tab){val groups=listOf("")+model.list("tabs");navigationDirection=if(groups.indexOf(it)>=groups.indexOf(tab))1 else -1;tab=it;folder=""}
        v.addView(text("Поиск сообщений",14){searchPage("",search)})
        refresh();v.fill(list)
    }
    private val camera by lazy { CircleCapture(this,model) }
    private val recorder by lazy { Recorder(this,model) }
    private var player:android.media.MediaPlayer?=null
    private var filter=""
    private var selecting=false
    private val chosen=linkedSetOf<String>()
    private val expandedReactions=mutableSetOf<String>()
    private var restoreY:Int?=null
    private var scrollChat:ListView?=null
    private val foldedReplies=mutableSetOf<String>()
    private var jump=""
    private val symbols by lazy {
        MainActivity::class.java.getResourceAsStream("/icons.png")!!.use { android.graphics.BitmapFactory.decodeStream(it)!! }
    }
    private val images=mutableMapOf<String,android.graphics.Bitmap>()
    private fun ImageButton.glyph(key:String){
        val pack=model.flag("phosphor")
        setImageBitmap(images.getOrPut("$key$pack"){
            android.graphics.Bitmap.createBitmap(symbols,IconSheet.offset(key),if(pack)48 else 0,48,48)
        })
    }
    private fun toast(value:String)=Toast.makeText(this,value,Toast.LENGTH_SHORT).show()
    private fun confirm(question:String,action:()->Unit){
        AlertDialog.Builder(this).setMessage(question).setNegativeButton("Нет",null)
            .setPositiveButton("Подтвердить"){_,_->action();draw()}.show()
    }
    private fun copy(value:String){
        getSystemService(android.content.ClipboardManager::class.java)
            .setPrimaryClip(android.content.ClipData.newPlainText("Фотон",value))
    }
    private fun remember(){
        restoreY=scrollChat?.firstVisiblePosition
        if(chat.isNotEmpty())model.set("anchor.$chat",restoreY?.toString().orEmpty())
    }
    private fun details(){
        remember();screen="details";draw()
    }
    private fun detailsPage(v:LinearLayout){
        val content=box()
        content.addView(avatar("avatar.$chat",model.title(chat)){mobile.picture("avatar.$chat")},
            LinearLayout.LayoutParams(dp(72),dp(72)).apply{gravity=Gravity.CENTER_HORIZONTAL})
        content.addView(text(model.title(chat),21).apply{gravity=Gravity.CENTER})
        for(k in listOf("handle","bio")){
            val value=model.get("$k.$chat")
            if(value.isNotEmpty())content.addView(text(value,15))
        }
        if(server!="")content.addView(text(model.title(server)))
        content.addView(text(if(model.flag("quiet.$chat"))"Включить уведомления" else "Выключить уведомления"){
            model.toggle("quiet.$chat");draw()
        })
        if(model.get("type.$chat")=="Контакт"&&!model.flag("blocked.$chat"))
            content.addView(text("Позвонить · макет"){call=model.title(chat);screen="chat";draw()})
        content.addView(text("Поиск в переписке"){findMessages()})
        content.addView(text("Управление и обсуждения"){panel{pages.chat(chat)}})
        for(section in listOf("Фото","Видео","Аудио","Файлы","Ссылки","Голосовые","Кружочки","Сохранено")){
            val ids=model.section(chat,section)
            content.addView(text("$section    "+ids.size,15).apply{
                if(ids.isEmpty())setTextColor(dim) else setOnClickListener {
                    choose(section,ids.map{model.title(it)}){jump=ids[it];screen="chat";filter=""}
                }
            })
        }
        v.scrolling(content)
    }
    private fun findMessages(){searchPage(chat,filter)}
    private fun chatMenu(anchor:View){
        if(chatPopup!=null){chatPopup?.dismiss();chatPopup=null;return}
        val items=linkedMapOf<String,()->Unit>()
        items["Поиск"]={findMessages()}
        if(chat=="saved"||model.d.feed(chat)){
            items[if(chat=="saved")"Метки и экспорт" else "Источники"]={if(chat=="saved") panel{pages.saved()} else panel{pages.feed(chat)}}
        }else{
        items["Управление и обсуждения"]={panel{pages.chat(chat)}}
        items[if(model.flag("quiet.$chat"))"Включить уведомления" else "Выключить уведомления"]={model.toggle("quiet.$chat")}
        items["Выбрать сообщения"]={selecting=true}
        items["Сменить фон чата"]={model.toggle("wall.$chat")}
        items["Копировать имя и адрес"]={copy(model.title(chat)+" "+model.get("handle.$chat"))}
        if(model.get("type.$chat")=="Контакт")
            items[if(model.flag("blocked.$chat"))"Разблокировать" else "Заблокировать"]={model.toggle("blocked.$chat")}
        items["Очистить историю"]={confirm("Удалить историю и сохранённые ссылки на сообщения?"){model.clearChat(chat)}}
        if(chat in model.list("chats"))items["Удалить чат"]={confirm("Удалить чат вместе с историей?"){model.removeChat(chat);screen="list"}}
        }
        val menu=PopupMenu(this,anchor);chatPopup=menu
        menu.setOnDismissListener{if(chatPopup===menu)chatPopup=null}
        for((title,action) in items)menu.menu.add(title).setOnMenuItemClickListener{remember();if(title in listOf("Поиск","Управление и обсуждения","Метки и экспорт","Источники"))action() else {action();draw()};true}
        menu.show()
    }
    private fun reactionIcon(key:String):View{
        if(!Emoji.custom(key)){
            emojiArtwork.drawable(key,dp(26))?.let{graphic->return ImageView(this).apply{setImageDrawable(graphic);scaleType=ImageView.ScaleType.CENTER_INSIDE;setPadding(dp(6),dp(6),dp(6),dp(6));contentDescription=Emoji.label(model,key)}}
            return text(key,21).apply{setPadding(0,0,0,0);gravity=Gravity.CENTER}
        }
        return ImageView(this).apply{
            val file=java.io.File(mediaDir,key)
            if(android.os.Build.VERSION.SDK_INT>=28){
                runCatching {
                    val drawable=android.graphics.ImageDecoder.decodeDrawable(android.graphics.ImageDecoder.createSource(file))
                    setImageDrawable(drawable)
                    (drawable as? android.graphics.drawable.Animatable)?.start()
                }
            }else setImageBitmap(android.graphics.BitmapFactory.decodeFile(file.path))
            setPadding(dp(4),dp(4),dp(4),dp(4));contentDescription=model.title(key)
        }
    }
    private fun react(id:String,key:String){
        guarded{model.react(id,key);Emoji.used(model,key)}
        if(screen=="chat"&&currentHistory!=null){currentHistory?.refresh(visibleMessages(),false);save()}
        else draw()
    }
    private fun closeReactions(){reactionOverlay?.let{(it.parent as? FrameLayout)?.removeView(it)};reactionOverlay=null}
    private fun chooseEmoji(id:String,insert:EditText?=null){
        if(insert!=null){showMedia("Эмодзи",insert);return}
        val frame=host?:return
        if(reactionOverlay!=null){closeReactions();return}
        val layer=FrameLayout(this).apply{setOnClickListener{closeReactions()}}
        val panel=box().apply{
            setPadding(dp(10),dp(8),dp(10),dp(8));background=shape(this@MainActivity.panel,12)
            isClickable=true;elevation=dp(12).toFloat()
        }
        val header=box(true);header.fill(text("Реакции",18));header.addView(icon(R.drawable.ic_x,"Закрыть"){closeReactions()});panel.addView(header)
        panel.addView(ScrollView(this).apply{addView(emojiContent(id,null){closeReactions()})},LinearLayout.LayoutParams(-1,0,1f))
        val width=minOf((frame.width-dp(20)).coerceAtLeast(dp(160)),dp(400));val height=minOf((frame.height-dp(100)).coerceAtLeast(dp(180)),dp(420))
        val params=FrameLayout.LayoutParams(width,height,Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL).apply{bottomMargin=dp(76)}
        layer.addView(panel,params);frame.addView(layer,FrameLayout.LayoutParams(-1,-1));reactionOverlay=layer
        animateIn(panel,"menus",0,12)
    }
    private fun emojiContent(id:String,insert:EditText?,close:()->Unit):View{
        val body=box()
        val searchBox=input("Найти эмодзи")
        val grid=GridLayout(this).apply{columnCount=6}
        val groups=box(true)
        var group=model.value("emojiGroup","Все");var page=model.number("emojiPage").toInt()
        val nav=box(true)
        fun refresh(){
            grid.removeAllViews();nav.removeAllViews()
            val results=Emoji.find(model,group,searchBox.text.toString())
            page=page.coerceIn(0,((results.size-1)/36).coerceAtLeast(0))
            if(searchBox.text.isEmpty()){model.set("emojiGroup",group);model.set("emojiPage",page.toString())}
            for(key in results.drop(page*36).take(36)){
                val b=reactionIcon(key)
                if(model.actors(id,key).contains("Я"))b.background=shape(accent,5)
                fun applyKey(chosen:String){
                    if(insert==null){react(id,chosen);close();return} else{
                        Emoji.used(model,chosen)
                        val start=minOf(insert.selectionStart,insert.selectionEnd).coerceAtLeast(0)
                        val end=maxOf(insert.selectionStart,insert.selectionEnd).coerceAtLeast(start)
                        insert.text.replace(start,end,Emoji.code(model,chosen));save()
                    }
                    refresh()
                }
                b.setOnClickListener{applyKey(if(insert==null)key else Emoji.preferred(model,key))}
                b.contentDescription=Emoji.label(model,key)
                b.setOnLongClickListener{
                    val variants=Emoji.variants(key)
                    val names=listOf("В быстрые реакции",if(key in model.list("likedEmoji"))"Убрать из любимых" else "В любимые","Копировать")+variants
                    AlertDialog.Builder(this).setTitle(Emoji.label(model,key)).setItems(names.toTypedArray()){_,n->
                        when(n){
                            0->model.favorite(key)
                            1->model.flip("likedEmoji",key)
                            2->copy(Emoji.code(model,key))
                            else->applyKey(variants[n-3])
                        }
                        save();refresh()
                    }.show()
                    true
                }
                grid.addView(b,GridLayout.LayoutParams().apply{width=0;height=dp(44);columnSpec=GridLayout.spec(GridLayout.UNDEFINED,1f)})
            }
            nav.addView(text("‹",22){if(page>0){page--;refresh()}})
            nav.fill(text(if(results.isEmpty())"Не найдено" else "${page+1} / ${(results.size+35)/36}",14))
            nav.addView(text("›",22){if(page*36+36<results.size){page++;refresh()}})
        }
        for(name in Emoji.categories)groups.addView(text(name,14){group=name;page=0;refresh()})
        body.addView(searchBox);body.addView(HorizontalScrollView(this).apply{addView(groups)})
        body.addView(grid);body.addView(nav);searchBox.watch{page=0;refresh()};refresh()
        body.addView(text("Добавить свой",14){
            close();importMessage=id;importAccount=model.account()
            val intent=android.content.Intent(android.content.Intent.ACTION_OPEN_DOCUMENT).apply{
                type="image/*";addCategory(android.content.Intent.CATEGORY_OPENABLE)
                putExtra(android.content.Intent.EXTRA_MIME_TYPES,arrayOf("image/png","image/gif"))
            }
            startActivityForResult(intent,53)
        })
        return body
    }
    private fun closeMedia(){mediaHost?.apply{removeAllViews();visibility=View.GONE}}
    private fun showMedia(kind:String,field:EditText){
        val panel=mediaHost?:return
        mediaTab=kind;panel.removeAllViews();panel.visibility=View.VISIBLE
        val tabs=box(true)
        for(name in listOf("Эмодзи","Стикеры","GIF"))tabs.addView(text(name,14){showMedia(name,field)}.apply{
            if(name==kind)background=shape(accent,5)
        })
        tabs.addView(text("×",18){closeMedia()})
        panel.addView(tabs)
        val content=if(kind=="Эмодзи")emojiContent("",field){closeMedia()} else shelfContent(kind){closeMedia()}
        panel.addView(ScrollView(this).apply{addView(content)},-1,dp(232))
        animateIn(panel,"media",0,10)
    }
    private var saveFile=""
    private fun saveAttachment(id:String){
        saveFile=model.get("file.$id")
        startActivityForResult(android.content.Intent(android.content.Intent.ACTION_CREATE_DOCUMENT).apply{
            type="application/octet-stream";putExtra(android.content.Intent.EXTRA_TITLE,model.title(id))
        },65)
    }
    private var importMessage=""
    @Deprecated("Activity result")
    override fun onActivityResult(requestCode:Int,resultCode:Int,data:android.content.Intent?){
        super.onActivityResult(requestCode,resultCode,data)
        if(resultCode==RESULT_OK&&data?.data!=null&&::model.isInitialized){
            val target=data.data!!
            if(requestCode==66){
                val archive=archiveData?:return
                archiveData=null;val base=mediaDir
                netWorker.execute{
                    runCatching{archive.write(base.toPath(),contentResolver.openOutputStream(target)!!)}
                        .onFailure{runOnUiThread{toast("Не удалось создать архив")}}
                        .onSuccess{runOnUiThread{toast("Архив сохранён")}}
                }
                return
            }
            if(requestCode==65){
                val source=java.io.File(mediaDir,saveFile)
                worker.execute{runCatching{contentResolver.openOutputStream(target)!!.use{out->source.inputStream().use{it.copyTo(out)}}}.onFailure{runOnUiThread{toast("Ошибка сохранения")}}}
                return
            }
            if(requestCode==62){
                val text=exportData;exportData=""
                worker.execute{runCatching{contentResolver.openOutputStream(target)!!.bufferedWriter().use{it.write(text)}}.onFailure{runOnUiThread{toast("Ошибка экспорта")}}}
                return
            }
            if(requestCode==63||requestCode==64||requestCode in 67..69){receiveFile(target,requestCode);return}
        }
        if(requestCode!=53||resultCode!=RESULT_OK||!::model.isInitialized||importAccount!=model.account()||importMessage!=""&&!model.d.accessible(importMessage))return
        val uri=data?.data?:return
        try{
            val bytes=contentResolver.openInputStream(uri)!!.use { src->
                val out=java.io.ByteArrayOutputStream()
                val buf=ByteArray(8192)
                while(true){
                    val n=src.read(buf);if(n<0)break
                    require(out.size()+n<=524288);out.write(buf,0,n)
                }
                out.toByteArray()
            }
            val opts=android.graphics.BitmapFactory.Options().apply{inJustDecodeBounds=true}
            android.graphics.BitmapFactory.decodeByteArray(bytes,0,bytes.size,opts)
            require(opts.outWidth in 1..512 && opts.outHeight in 1..512 && opts.outMimeType in listOf("image/png","image/gif"))
            val key=model.customEmoji("Эмодзи "+(model.list("custom").size+1))
            try{java.io.File(mediaDir,key).writeBytes(bytes)}catch(e:Exception){model.remove("custom",key);throw e}
            model.favorite(key);if(importMessage!="")react(importMessage,key) else {save();toast("Добавлено в «Мои»")}
        }catch(e:Exception){toast("Нужен PNG или GIF до 512 КБ и 512 × 512")}
    }
    private fun forwardPicker(ids:List<String>){
        if(ids.isEmpty())return
        val body=box().apply{setBackgroundColor(bg)}
        body.addView(text("Сообщений: "+ids.size,15))
        body.addView(text(ids.take(3).joinToString("\n"){Markup.preview(model,model.title(it)).take(100)},13))
        val query=input("Поиск получателей");body.addView(query)
        val groups=listOf("")+model.list("tabs");var group=""
        val tabs=box(true);val recipients=box();val selected=linkedSetOf<String>()
        val count=text("Выбрано: 0",13)
        fun refresh(){
            recipients.removeAllViews()
            val candidates=(listOf("saved")+model.chats(group,false,query.text.toString())+
                model.chats(group,true,query.text.toString())).distinct()
            for(id in candidates){
                if(!model.d.writable(id)||id=="saved"&&(group!=""||!"Избранное".contains(query.text.toString(),true)))continue
                val check=CheckBox(this).apply{
                    text=if(id=="saved")"Избранное" else model.title(id)
                    setTextColor(ink);isChecked=id in selected
                    setOnCheckedChangeListener{_,checked->if(checked)selected.add(id) else selected.remove(id);count.text="Выбрано: "+selected.size}
                }
                recipients.addView(check)
            }
        }
        for(g in groups)tabs.addView(text(if(g=="")"Все" else model.title(g),14){group=g;refresh()})
        body.addView(HorizontalScrollView(this).apply{addView(tabs)})
        body.addView(ScrollView(this).apply{addView(recipients)},-1,dp(180));body.addView(count)
        val comment=input("Комментарий (необязательно)");body.addView(comment)
        val hide=CheckBox(this).apply{text="Скрыть имя отправителя";setTextColor(ink)};body.addView(hide)
        query.watch{refresh()};refresh()
        val dialog=AlertDialog.Builder(this).setTitle("Переслать").setView(ScrollView(this).apply{addView(body)})
            .setNegativeButton("Отмена",null).setPositiveButton("Переслать",null).create()
        dialog.setOnShowListener{
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener{
                if(selected.isEmpty()){toast("Выберите получателей");return@setOnClickListener}
                guarded{model.forwardMany(ids,selected.toList(),comment.text.toString(),hide.isChecked);dialog.dismiss();selecting=false;chosen.clear();draw()}
            }
        };dialog.show()
    }
    private fun deletePicker(ids:List<String>){
        if(ids.isEmpty())return
        if(chat=="saved"&&ids.any{model.get("origin.$it")!="saved"}){toast("Для ссылок используйте «Убрать из избранного»");return}
        val body=box().apply{setBackgroundColor(bg)}
        body.addView(text("Удалить сообщений: "+ids.size+ "?",16))
        val check=CheckBox(this).apply{text="Удалить у всех участников";isEnabled=ids.all{model.canDeleteEverywhere(it)};setTextColor(ink)}
        body.addView(check)
        body.addView(text("Локальные данные. Удаление на других устройствах пока не синхронизируется.",13).apply{setTextColor(dim)})
        AlertDialog.Builder(this).setTitle("Удаление").setView(body).setNegativeButton("Отмена",null)
            .setPositiveButton("Удалить"){_,_->guarded{model.deleteMessages(ids,check.isChecked);selecting=false;chosen.clear();draw()}}.show()
    }
    private fun messageMenu(i:String,own:Boolean){
        val body=box()
        val strip=box(true)
        val dialog=AlertDialog.Builder(this).setView(ScrollView(this).apply{addView(body)}).create()
        for(key in model.quick()){
            val button=reactionIcon(key)
            if(model.actors(i,key).contains("Я"))button.background=shape(accent,4)
            button.setOnClickListener{dialog.dismiss();react(i,key)}
            strip.addView(button,LinearLayout.LayoutParams(0,dp(48),1f))
        }
        strip.addView(icon(R.drawable.ic_chevron_down,"Все реакции"){dialog.dismiss();chooseEmoji(i)})
        body.addView(strip)
        fun action(s:String,key:String,run:()->Unit){
            val row=box(true)
            val pic=icon(R.drawable.ic_plus,s){}.apply{glyph(key);isClickable=false}
            row.addView(pic);row.fill(text(s,15).apply{if(key=="trash")setTextColor(Color.rgb(226,88,88))})
            row.setOnClickListener{dialog.dismiss();remember();run();draw()}
            body.addView(row)
        }
        if(chat!="saved"&&model.d.writable(chat))action("Ответить","reply"){model.d.reply(chat,i,"")}
        if(!model.flag("noCopy."+model.d.root(model.get("origin.$i"))))action("Копировать","copy"){copy(model.title(i))}
        action(if(model.list("saved").contains(i))"Убрать из избранного" else "В избранное","bookmark"){model.d.mark(i,i !in model.list("saved"))}
        if(chat=="saved")action("Метки","layers"){
            val ids=model.list("tags")
            choose("Метки",ids.map{model.title(it)}+"Новая метка"){j->
                if(j<ids.size)model.flip("tags.$i",ids[j]) else ask("Метка"){model.add("tags.$i",model.create("tags",it))}
            }
        }else if(!model.d.feed(chat))action(if(i in model.pins(chat))"Открепить" else "Закрепить","pin"){model.pin(i)}
        action("Ещё","ellipsis"){panel{pages.message(i)}}
        if(model.d.writable(model.get("origin.$i")))action("Обсудить","hash"){toMessage(model.d.thread(i),"")}
        if(!model.flag("noCopy."+model.d.root(model.get("origin.$i"))))action("Переслать","forward"){
            forwardPicker(listOf(i))
        }
        action("Выбрать","circle_check"){selecting=true;chosen.add(i)}
        if(own&&chat!="saved"&&model.get("audio.$i")==""&&!model.flag("circle.$i"))
            action("Изменить","pencil"){ask("Сообщение",model.title(i)){model.d.edit(i,it)}}
        if(chat!="saved"||model.get("origin.$i")=="saved")
            action("Удалить","trash"){deletePicker(listOf(i))}
        dialog.show()
    }
    private fun play(key:String){
        if(player!=null){player?.release();player=null;return}
        try{
            val p=android.media.MediaPlayer();player=p
            p.setDataSource(java.io.File(mediaDir,key).path)
            p.setOnCompletionListener{it.release();player=null}
            p.setOnErrorListener{m,_,_->m.release();player=null;true}
            p.setOnPreparedListener{it.playbackParams=it.playbackParams.setSpeed(model.value("speed","1").toFloat());it.start()};p.prepareAsync()
        }catch(e:Exception){player?.release();player=null;toast("Запись недоступна")}
    }
    private fun formatted(id:String,source:String=model.title(id)):TextView{
        val value=SpannableStringBuilder()
        val view=text("",16)
        var clickable=false
        for(run in Markup.parse(model,source)){
            val start=value.length
            val body=run.text
            value.append(when(run.style){
                Markup.Style.EMOJI->"￼"
                Markup.Style.SPOILER->"••••••"
                else->body
            })
            val style:Any=when(run.style){
                Markup.Style.BOLD,Markup.Style.HEADING->StyleSpan(android.graphics.Typeface.BOLD)
                Markup.Style.ITALIC->StyleSpan(android.graphics.Typeface.ITALIC)
                Markup.Style.CODE->TypefaceSpan("monospace")
                Markup.Style.QUOTE->ForegroundColorSpan(dim)
                Markup.Style.STRIKE->StrikethroughSpan()
                Markup.Style.EMOJI->{
                    val image=android.graphics.drawable.Drawable.createFromPath(java.io.File(mediaDir,body).path)
                    if(image==null){value.replace(start,value.length,"[эмодзи]");continue}
                    image.setBounds(0,0,dp(22),dp(22))
                    ImageSpan(image,ImageSpan.ALIGN_BASELINE)
                }
                Markup.Style.SPOILER,Markup.Style.LINK->{
                    clickable=true
                    object:ClickableSpan(){
                        override fun onClick(widget:View){
                            if(run.style==Markup.Style.SPOILER){
                                AlertDialog.Builder(this@MainActivity).setTitle("Спойлер").setMessage(body).show()
                            }else confirm("Открыть в браузере?\n$body"){
                                runCatching{startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW,android.net.Uri.parse(body)))}.onFailure{toast("Не удалось открыть ссылку")}
                            }
                        }
                    }
                }
                else->continue
            }
            if(value.length>start)value.setSpan(style,start,value.length,Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        }
        if(EmojiAppearance.selected(model)!=EmojiAppearance.SYSTEM){
            val matcher=java.util.regex.Pattern.compile("\\X").matcher(value)
            while(matcher.find())emojiArtwork.drawable(matcher.group(),dp(20))?.let{value.setSpan(ImageSpan(it,ImageSpan.ALIGN_BASELINE),matcher.start(),matcher.end(),Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)}
        }
        view.text=value
        if(clickable){
            view.setLinkTextColor(ink)
            view.movementMethod=android.text.method.LinkMovementMethod.getInstance()
            if(model.d.accessible(id))view.setOnLongClickListener{messageMenu(id,model.get("author.$id")=="Я");true}
        }
        return view
    }
    private fun visibleMessages():List<String>{
        val all=model.messages(chat,filter,tag)
        return if(model.d.parent(chat)!=""&&filter==""&&foldedReplies.isNotEmpty())all.filterNot{model.d.folded(it,foldedReplies)} else all
    }
    private fun messages(v:LinearLayout){
        if(model.flag("wall.$chat"))v.background=GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,intArrayOf(bg,accent))
        returnToSearch?.let{resume->
            val row=box(true);row.fill(text("‹  К результатам поиска",14){resume()})
            row.addView(text("×",16){remember();returnToSearch=null;draw()});v.addView(row)
        }
        if(filter!="")v.addView(text("×   Поиск · $filter",14){filter="";draw()})
        if(chat=="saved")tabs(v,"tags",tag){tag=it}
        val pins=model.pins(chat)
        if(pins.isNotEmpty()&&!model.flag("noPins.$chat")){
            val index=Math.floorMod(model.number("pinIndex.$chat").toInt(),pins.size)
            val pinned=pins[index]
            val strip=box(true)
            fun move(step:Int){remember();model.set("pinIndex.$chat",Math.floorMod(index+step,pins.size).toString());draw()}
            if(pins.size>1)strip.addView(text("‹",21){move(-1)}.apply{contentDescription="Предыдущее закрепление"})
            strip.fill(text(Markup.preview(model,model.title(pinned)),14){jump=pinned;draw()}.apply{maxLines=1;ellipsize=TextUtils.TruncateAt.END})
            strip.addView(text("${index+1} / ${pins.size}",13){panel{pages.pins(chat)}}.apply{contentDescription="Все закрепления"})
            if(pins.size>1)strip.addView(text("›",21){move(1)}.apply{contentDescription="Следующее закрепление"})
            strip.addView(text("×",18){remember();model.toggle("noPins.$chat");draw()}.apply{contentDescription="Скрыть закрепления"})
            v.addView(strip)
        }
        if(selecting){
            val actions=box(true)
            actions.addView(text("Выбрано · "+chosen.size,14))
            actions.addView(text("Переслать",14){forwardPicker(chosen.toList())})
            actions.addView(text("Удалить",14){deletePicker(chosen.toList())})
            actions.addView(text("Отмена"){selecting=false;chosen.clear();draw()})
            v.addView(actions)
        }
        val threadView=model.d.parent(chat)!=""
        val allMessages=model.messages(chat,filter,tag)
        val parents=if(threadView)allMessages.map{model.get("reply.$it")}.toHashSet() else hashSetOf<String>()
        if(jump!="")foldedReplies.clear()
        val ids=visibleMessages().toMutableList()
        if(threadView){
            val tools=box(true)
            tools.fill(text("‹  "+model.d.path(model.d.parent(chat)),14){parentThread()}.apply{maxLines=1;ellipsize=TextUtils.TruncateAt.END})
            val modes=listOf("По времени","Новые","Популярные")
            tools.addView(text(model.value("discussionOrder.$chat",modes[0]),14){
                choose("Порядок ответов",modes){n->model.set("discussionOrder.$chat",modes[n]);restoreY=0;draw()}
            })
            v.addView(tools)
        }
        val currentChat=chat
        val target=jump
        val scroll=ListView(this)
        scroll.divider=null
        scroll.adapter=object:BaseAdapter(){
            override fun getCount()=ids.size
            override fun getItem(position:Int)=ids[position]
            override fun getItemId(position:Int)=position.toLong()
            override fun getView(position:Int,convertView:View?,parent:ViewGroup):View{
            val body=(convertView as? LinearLayout ?: box()).apply{removeAllViews();setBackgroundColor(Color.TRANSPARENT)}
            val i=ids[position]
            if(currentChat!=chat||!model.d.accessible(i))return body
            val previous=ids.getOrNull(position-1).orEmpty()
            val presentation=MessagePresentation.row(model,currentChat,i,previous)
            val own=presentation.own()
            val card=box()
            if(i==target)body.setBackgroundColor(accent)
            val day=presentation.newDay()
            if(day)body.addView(text(presentation.date(),12).apply{gravity=Gravity.CENTER;setTextColor(dim)})
            if(i==firstUnread)body.addView(text("Непрочитанные сообщения",12).apply{gravity=Gravity.CENTER;setTextColor(theme.color(palette.accent()))})
            if(!presentation.flat())card.background=shape(if(own)accent else panel,6)
            val who=when{
                model.d.feed(chat)||chat=="saved"->model.title(model.get("origin.$i"))
                model.get("type.$chat")=="Контакт"||own->""
                else->model.get("author.$i")
            }
            if(who!=""&&(presentation.groupStart()||model.d.feed(chat)||chat=="saved"))card.addView(text(who,12).apply{setTextColor(dim);setPadding(dp(10),dp(5),dp(10),0)})
            if(model.get("forwarded.$i")!="")card.addView(text("Переслано · "+model.get("forwarded.$i"),12).apply{setTextColor(dim)})
            if(model.get("reply.$i")!="")card.addView(text("› "+model.d.quote(i),13){
                val ref=model.get("reply.$i")
                if(model.d.accessible(ref)){model.set("return.$chat",i);toMessage(model.get("origin.$ref"),ref)}
            })
            if(model.get("heading.$i")!="")card.addView(text(model.get("heading.$i"),19))
            for((index,file) in model.list("files.$i").withIndex()){
                if(model.value("kind.$file",model.get("media.$i")) in listOf("Фото","Стикеры","GIF")){
                    val picture=ImageView(this@MainActivity).apply{
                        contentDescription=model.value("alt.$i",model.title(file));setOnClickListener{gallery(i,index)}
                        setOnLongClickListener{messageMenu(i,own);true}
                    }
                    thumbs.display(java.io.File(mediaDir,model.get("file.$file")),640,picture,model.value("kind.$file",model.get("media.$i"))=="GIF")
                    card.addView(picture,dp(165),dp(155))
                }else card.addView(text("▸ "+model.title(file),14){if(!model.flag("noCopy."+model.d.root(model.get("origin.$i"))))saveAttachment(file) else toast("Копирование запрещено")})
            }
            val line=box(true)
            val movie=model.get("video.$i")
            if(movie!=""){
                val video=VideoView(this@MainActivity)
                val frame=FrameLayout(this@MainActivity)
                frame.outlineProvider=object:ViewOutlineProvider(){
                    override fun getOutline(view:View,outline:android.graphics.Outline){outline.setOval(0,0,view.width,view.height)}
                }
                frame.clipToOutline=true;frame.addView(video,FrameLayout.LayoutParams(-1,-1,Gravity.CENTER))
                val overlay=text("▶",26).apply{gravity=Gravity.CENTER}
                frame.addView(overlay)
                frame.setOnClickListener{
                    if(video.isPlaying){video.pause();overlay.visibility=View.VISIBLE}
                    else{
                        if(video.tag==null){
                            video.tag=movie;video.setVideoPath(java.io.File(mediaDir,movie).path)
                            video.setOnCompletionListener{overlay.visibility=View.VISIBLE}
                        }
                        overlay.visibility=View.GONE;video.start()
                    }
                }
                card.addView(frame,dp(166),dp(166))
            }
            val audio=model.get("audio.$i")
            if(audio!="")line.addView(icon(R.drawable.ic_plus,"Воспроизвести или остановить"){play(audio)}.apply{glyph("play")})
            val message=formatted(i).apply{setPadding(dp(10),dp(7),dp(5),dp(7))}
            line.addView(message,LinearLayout.LayoutParams(-2,-2,1f))
            line.addView(text(model.time(i,"HH:mm")+(if(model.flag("edited.$i"))" изм." else ""),11).apply{setTextColor(dim);setPadding(dp(3),dp(6),dp(8),dp(6))})
            card.addView(line)
            val contact=model.get("contact.$i")
            if(contact!=""&&model.d.visible(contact))card.addView(text("Профиль",14){panel{pages.contact(contact)}})
            val series=model.get("series.$i")
            if(model.get("signature.$i")!="")card.addView(text(model.get("signature.$i"),13))
            if(series!="")card.addView(text("Серия · $series",14){panel{pages.series(model.get("origin.$i"),series)}})
            for(option in model.list("options.$i")){
                val label=(if(option==model.get("vote.$i"))"✓   " else "○   ")+model.title(option)
                card.addView(text(label,14){guarded{remember();Poll.vote(model,i,option);draw()}}.apply{isEnabled=!model.flag("pollClosed.$i")})
            }
            val thread=model.get("thread.$i")
            if(thread!=""||model.get("type."+model.get("origin.$i"))=="Канал")card.addView(text("Комментарии · "+model.list("history.$thread").size,13){guarded{toMessage(model.d.thread(i),"")}})
            val keys=model.reactions(i)
            val all=i in expandedReactions
            val visibleKeys=if(all)keys else keys.take(6)
            for(part in visibleKeys.chunked(3)){
                val row=box(true)
                for(key in part){
                    val actors=model.actors(i,key)
                    val b=box(true);b.addView(reactionIcon(key),dp(30),dp(32))
                    b.addView(text(actors.size.toString(),13).apply{setPadding(0,0,dp(6),0)})
                    b.background=shape(bg,5).apply{if("Я" in actors)setStroke(dp(1),dim)}
                    b.setOnClickListener{react(i,key)}
                    b.setOnLongClickListener{toast(actors.joinToString());true}
                    row.addView(b,LinearLayout.LayoutParams(-2,-2).apply{setMargins(dp(4),0,0,dp(4))})
                }
                if(part.lastOrNull()==visibleKeys.lastOrNull())row.addView(text("+",17){chooseEmoji(i)})
                card.addView(row)
            }
            if(keys.size>6)card.addView(text(if(all)"Свернуть" else "Ещё ${keys.size-6}",13){
                remember();if(all)expandedReactions.remove(i) else expandedReactions.add(i);draw()
            })
            if(i in parents&&filter=="")card.addView(text(if(i in foldedReplies)"Развернуть ответы" else "Свернуть ответы",13){
                remember();if(!foldedReplies.add(i))foldedReplies.remove(i);draw()
            })
            if(chat=="saved"&&model.list("tags.$i").isNotEmpty())card.addView(text(model.list("tags.$i").joinToString(" "){"#"+model.title(it)},12))
            if(selecting){
                if(i in chosen)card.background=shape(panel,6).apply{setStroke(dp(2),ink)}
                card.setOnClickListener{remember();if(!chosen.add(i))chosen.remove(i);draw()}
            }else card.setOnLongClickListener{messageMenu(i,own);true}
            body.addView(card,LinearLayout.LayoutParams(if(presentation.flat())-1 else -2,-2).apply{
                gravity=if(own&&!presentation.flat()) Gravity.END else Gravity.START
                setMargins(if(own&&!presentation.flat())dp(24) else dp(4),dp(if(presentation.groupStart())6 else 1),if(!own&&!presentation.flat())dp(24) else dp(4),dp(2))
            })
            return body
            }
        }
        val historyFrame=FrameLayout(this)
        historyFrame.addView(scroll,FrameLayout.LayoutParams(-1,-1))
        val latest=icon(R.drawable.ic_chevron_down,"К последнему сообщению"){if(ids.isNotEmpty())scroll.setSelection(ids.lastIndex)}
        latest.background=shape(panel,6);latest.visibility=View.GONE
        historyFrame.addView(latest,FrameLayout.LayoutParams(dp(44),dp(44),Gravity.BOTTOM or Gravity.END).apply{setMargins(0,0,dp(13),dp(12))})
        scroll.setOnScrollListener(object:AbsListView.OnScrollListener{
            override fun onScrollStateChanged(view:AbsListView?,state:Int){}
            override fun onScroll(view:AbsListView?,first:Int,visible:Int,total:Int){
                latest.visibility=if(total>first+visible)View.VISIBLE else View.GONE
            }
        })
        v.fill(historyFrame);scrollChat=scroll
        currentHistory=MobileHistory(ids,scroll,scroll.adapter as BaseAdapter)
        val index=ids.indexOf(target).takeIf{it>=0}?:restoreY?:model.get("anchor.$chat").toIntOrNull()?:if(threadView&&model.value("discussionOrder.$chat","По времени")!="По времени")0 else ids.lastIndex
        restoreY=null;jump=""
        if(ids.isNotEmpty())scroll.setSelection(index.coerceIn(ids.indices))
        if(model.get("return.$chat")!="")v.addView(text("Вернуться",14){jump=model.get("return.$chat");model.set("return.$chat","");draw()})
        if(model.d.feed(chat))return
        if(model.flag("blocked.$chat")){v.addView(text("Разблокировать"){model.toggle("blocked.$chat");draw()});return}
        if(!model.d.writable(chat))return
        val reply=text("×   Ответ · "+model.d.quote(chat),13){model.set("reply.$chat","");model.set("quote.$chat","");draw()}
        reply.visibility=if(model.d.accessible(model.get("reply.$chat")))View.VISIBLE else View.GONE
        v.addView(reply)
        val composer=box(true).apply{setPadding(dp(3),dp(3),dp(3),dp(3));background=shape(panel,6)}
        val field=input("Сообщение…",model.get("draft.$chat")).apply{textSize=model.number("composerFont").takeIf{it>0}?.coerceIn(14,22)?.toFloat()?:17f}
        editor=field;editorChat=chat;editorAccount=model.account()
        field.inputType=InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
        field.maxLines=4
        val media=box().apply{visibility=View.GONE;background=shape(panel,6)}
        mediaHost=media;v.addView(media)
        composer.gravity=Gravity.BOTTOM
        composer.addView(icon(R.drawable.ic_plus,"Эмодзи, стикеры и GIF"){if(media.visibility==View.VISIBLE)closeMedia() else{
            (getSystemService(INPUT_METHOD_SERVICE) as android.view.inputmethod.InputMethodManager).hideSoftInputFromWindow(field.windowToken,0)
            showMedia(mediaTab,field)
        }}.apply{glyph("smile")})
        composer.fill(field)
        composer.addView(icon(R.drawable.ic_paperclip,"Вложения"){closeMedia();chooseMedia()})
        val send=icon(R.drawable.ic_send,"Отправить"){
            model.set("anchor.$chat","");val i=model.send(chat,"Я",field.text.toString())
            if(chat=="saved")model.add("saved",i)
            if(threadView)parents.add(model.get("reply.$i"))
            val filtered=tag!=""||filter!=""
            tag="";filter=""
            if(filtered){draw()}else{
                field.setText("");reply.visibility=View.GONE
                currentHistory?.refresh(visibleMessages(),true);currentHistory?.animateSent(i,Motion.millis(model,"messages",280));save()
            }
        }
        lateinit var record:ImageButton
        record=icon(R.drawable.ic_mic,"Голосовое"){
            model.toggle("videoMode");save()
            record.glyph(if(recorder.video)"video" else "mic")
            record.contentDescription=if(recorder.video)"Кружок" else "Голосовое"
        }.apply{glyph(if(recorder.video)"video" else "mic")}
        recorder.bind(record){
            closeMedia()
            if(recorder.video){
                player?.release();player=null;camera.begin(chat){draw()}
            }else if(checkSelfPermission(android.Manifest.permission.RECORD_AUDIO)!=android.content.pm.PackageManager.PERMISSION_GRANTED)
                requestPermissions(arrayOf(android.Manifest.permission.RECORD_AUDIO),45)
            else{
                player?.release();player=null
                if(recorder.begin()){remember();draw()}else toast("Микрофон недоступен")
            }
        }
        val slot=FrameLayout(this)
        slot.addView(record,FrameLayout.LayoutParams(-1,-1));slot.addView(send,FrameLayout.LayoutParams(-1,-1))
        composer.addView(slot,dp(44),dp(44))
        var previous:Boolean?=null
        fun update(){
            val next=field.text.isNotBlank()
            if(previous==next)return
            send.visibility=if(next)View.VISIBLE else View.INVISIBLE
            record.visibility=if(next)View.INVISIBLE else View.VISIBLE
            if(previous!=null)animateIn(if(next)send else record,"composer",0,4)
            previous=next
        }
        field.watch{val before=model.get("draft.$chat");model.set("draft.$chat",it);if(before.isBlank()!=it.isBlank())update()}
        update()
        if(recorder.active){
            fun disable(node:View){
                node.isEnabled=false
                if(node is ViewGroup)for(n in 0 until node.childCount)disable(node.getChildAt(n))
            }
            disable(v.parent as View)
            composer.removeAllViews()
            val clock=text("",13).apply{setTextColor(Color.rgb(221,90,90));setPadding(dp(4),0,0,0)}
            fun tick(){
                if(!clock.isAttachedToWindow||!recorder.active)return
                clock.text=(if(recorder.paused)"Ⅱ " else "● ")+recorder.time()+"  "+"▏".repeat((recorder.level()/3200).coerceIn(0,8))
                clock.postDelayed({tick()},250)
            }
            clock.post{tick()}
            val tools=box(true)
            tools.fill(clock)
            val pause=text(if(recorder.paused)"Продолжить" else "Пауза",13)
            pause.setOnClickListener{
                runCatching{recorder.pause()}.onSuccess{pause.text=if(recorder.paused)"Продолжить" else "Пауза"}
                    .onFailure{toast("Пауза недоступна")}
            }
            tools.addView(pause)
            tools.addView(text("Прослушать",13){
                val name=recorder.preview()
                if(name==null){toast("Нет аудиоданных");draw()}
                else{pause.visibility=View.GONE;play(name)}
            })
            v.addView(tools)
            composer.fill(box(true))
            composer.addView(text("Отменить",15){discardPrompt()})
            composer.fill(box(true).apply{
                gravity=Gravity.END
                addView(icon(R.drawable.ic_send,"Отправить запись"){
                    player?.release();player=null
                    if(!recorder.send(chat))toast("Нет аудиоданных")
                    tag="";filter="";draw()
                })
            })
        }
        v.addView(composer)
    }
    private fun discardPrompt(){confirm("Удалить запись?"){player?.release();player=null;recorder.discard()}}
    override fun onRequestPermissionsResult(code:Int,permissions:Array<String>,results:IntArray){
        super.onRequestPermissionsResult(code,permissions,results)
        if(code==46)toast(if(results.isNotEmpty()&&results.all{it==0})"Удерживайте камеру для записи" else "Нет доступа к камере или микрофону")
        if(code==45)toast(if(results.firstOrNull()==0)"Удерживайте микрофон для записи" else "Нет доступа к микрофону")
    }
    private fun settings(v:LinearLayout){
        val content=box()
        fun option(key:String,label:String){content.addView(text((if(model.flag(key))"✓  " else "○  ")+label){model.toggle(key);draw()})}
        if(screen=="profile"){
            content.addView(text("Оформление, видимость и QR"){panel{pages.profile()}})
            for((k,n) in mapOf("name" to "Имя","surname" to "Фамилия","nickname" to "Ник","bio" to "О себе","status" to "Статус")){
                content.addView(text(n,13));content.addView(input(n,model.get(k)).apply{watch{model.set(k,it)}})
            }
        }else{
            val categories=box(true)
            for(c in listOf("Внешний вид","Анимации","Чаты","Запись","Аккаунты","Дополнительно"))
                categories.addView(text(c,14){settingsCategory=c;draw()}.apply{if(settingsCategory==c)background=shape(panel)})
            v.addView(HorizontalScrollView(this).apply{addView(categories)})
            content.addView(text(settingsCategory,20).apply{typeface=theme.bold})
            when(settingsCategory){
                "Внешний вид"->{
                    for((k,n) in mapOf("phosphor" to "Иконки Phosphor вместо Lucide","light" to "Светлая тема","dense" to "Плотный список чатов","large" to "Крупный шрифт","flat" to "Сообщения без пузырей"))option(k,n)
                    content.addView(text("Эмодзи · "+EmojiAppearance.selected(model)){
                        val packs=EmojiAppearance.values()
                        choose("Набор эмодзи",packs.map{it.toString()}){packs[it].select(model)}
                    })
                    val sample=box(true);for(key in listOf("😀","🥰","🤔","🔥","🚀"))sample.addView(reactionIcon(key),dp(42),dp(42));content.addView(sample)
                    content.addView(text("Размер поля ввода · "+model.number("composerFont").takeIf{it>0}?.toString()?.let{"$it пкс"}.orEmpty().ifEmpty{"17 пкс"}){
                        val values=(14..22).toList();choose("Размер текста",values.map{"$it пкс"}){model.set("composerFont",values[it].toString())}
                    })
                    content.addView(text("Лицензии эмодзи",14){AlertDialog.Builder(this).setTitle("Лицензии").setMessage("Noto Emoji — Google и участники, Apache 2.0 / OFL 1.1. Twemoji — Twitter, Inc. и участники, CC BY 4.0, уменьшенные изображения в атласе. Системные шрифты не распространяются с приложением.").setPositiveButton("Закрыть",null).show()})
                }
                "Анимации"->{
                    option("noAnimations","Отключить все анимации")
                    content.addView(text("Скорость · "+model.value("animationSpeed","Обычные")){
                        val modes=listOf("Быстрые","Обычные","Плавные")
                        choose("Скорость",modes){model.set("animationSpeed",modes[it])}
                    })
                    for((k,n) in mapOf("navigation" to "Переходы между экранами","title" to "Смена заголовка","media" to "Медиапанель","composer" to "Кнопка отправки"))
                        option("noAnimation.$k","Отключить · $n")
                }
                "Чаты"->{
                    option("always","Панель в переписке");option("instant.Стикеры","Отправлять стикеры без подтверждения");option("instant.GIF","Отправлять GIF без подтверждения")
                    content.addView(text("Архив · "+model.value("archivePosition","Сверху")){
                        val values=listOf("Сверху","Снизу");choose("Архив",values){model.set("archivePosition",values[it])}
                    })
                }
                "Запись"->{option("rearCamera","Кружки · задняя камера");option("silentVideo","Кружки · без микрофона")}
                "Аккаунты"->{content.addView(text("Профиль"){screen="profile";draw()});content.addView(text("Сменить аккаунт"){accounts()})}
                else->{content.addView(text("Сетевой режим · тестовый сервис"){live.start()});content.addView(text("Все действия Фотона"){panel{pages.home()}})}
            }
        }
        v.scrolling(content)
    }
}
