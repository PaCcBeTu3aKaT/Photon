package ru.astronika.photon

import android.app.Activity
import android.app.AlertDialog
import android.os.Bundle
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.view.*
import android.widget.*
import android.text.*
import java.util.concurrent.Executors

class MainActivity : Activity() {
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
    private var expanded = false
    private var railVisible = true
    private var call = ""
    private var search = ""
    private val light get() = model.flag("light")
    private val ink get() = Color.parseColor(if(light) "#202124" else "#eeeeeb")
    private val bg get() = Color.parseColor(if(light) "#ffffff" else "#1a1b1e")
    private val panel get() = Color.parseColor(if(light) "#eaecec" else "#292b2e")
    private val accent get() = Color.parseColor(if(light) "#d5e6db" else "#3a4941")
    private val dim get() = Color.parseColor(if(light) "#53585a" else "#b1b2b5")
    private fun dp(v:Int)=(v*resources.displayMetrics.density).toInt()
    private fun box(horizontal:Boolean=false)=LinearLayout(this).apply {
        orientation=if(horizontal) LinearLayout.HORIZONTAL else LinearLayout.VERTICAL
        gravity=if(horizontal) Gravity.CENTER_VERTICAL else Gravity.START
    }
    private fun shape(color:Int,r:Int=9)=GradientDrawable().apply { setColor(color);cornerRadius=dp(r).toFloat() }
    private fun text(value:String,size:Int=16,action:(()->Unit)?=null)=TextView(this).apply {
        setText(value);setTextColor(ink);textSize=(size+if(model.flag("large"))2 else 0).toFloat()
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
        setText(value);hint=h;setHintTextColor(dim);setTextColor(ink);background=shape(panel)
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
    private val store=object:Workspace.Store{
        private fun db()=openOrCreateDatabase("photon.db",MODE_PRIVATE,null).apply{
            execSQL("CREATE TABLE IF NOT EXISTS state (id INTEGER PRIMARY KEY,payload BLOB NOT NULL)")
        }
        override fun read():ByteArray?=db().use{database->
            database.rawQuery("SELECT payload FROM state WHERE id=1",null).use{if(it.moveToFirst())it.getBlob(0) else null}
        }
        override fun write(bytes:ByteArray){db().use{it.execSQL("INSERT OR REPLACE INTO state VALUES(1,?)",arrayOf<Any>(bytes))}}
    }
    override fun onCreate(state:Bundle?){
        super.onCreate(state)
        worker.execute{
            try{
                val loaded=Workspace(store.read())
                runOnUiThread{if(!isDestroyed){model=loaded
                    model.onUnusedAudio{key->
                        if(key.matches(Regex("voice--?[0-9]+[.]m4a"))){
                            player?.release();player=null
                            val file=java.io.File(filesDir,key)
                            if(file.exists()&&!file.delete())toast("Не удалось удалить аудиофайл")
                        }
                    }
                    draw()}}
            }catch(e:Exception){runOnUiThread{Toast.makeText(this,"Ошибка чтения локальной базы",Toast.LENGTH_LONG).show();finish()}}
        }
    }
    override fun onPause(){player?.release();player=null
        if(::model.isInitialized){
            if(recorder.active){recorder.discard();draw();toast("Запись отменена при выходе из приложения")}
            save()
        }
        super.onPause()}

    @Deprecated("Legacy navigation")
    override fun onBackPressed(){if(::model.isInitialized&&recorder.active)discardPrompt()
        else if(screen=="details"){screen="chat";draw()}
        else if(screen!="list"){screen="list";draw()}else if(server!=""){home()}else finish()}
    private fun home(){server="";screen="list";tab="";archive=false;search="";draw()}
    private fun open(id:String){chat=id;filter="";jump="";restoreY=null;selecting=false;chosen.clear();expandedReactions.clear();screen="chat";tag="";model.set("current"+if(server=="")"" else ".$server",id);draw()}
    private fun account(id:String){model.switchTo(id);call="";home()}
    private fun accounts(){
        val ids=model.accounts()
        choose("Аккаунты",ids.map{model.accountName(it)}+"Добавить аккаунт"){n->
            if(n<ids.size)account(ids[n]) else ask("Имя"){model.newAccount(it);call="";home()}
        }
    }
    private fun rail():View{
        val v=box();v.setPadding(dp(4),dp(4),dp(4),dp(4));v.setBackgroundColor(if(light)panel else Color.parseColor("#141516"))
        val links=box()
        links.addView(icon(R.drawable.ic_messages_square,"Сообщения",server==""){home()})
        links.addView(icon(R.drawable.ic_server,"Серверы",server!=""){expanded=!expanded;draw()})
        fun serverLink(s:String){
            links.addView(text(model.title(s).take(1),17){server=s;screen="list";draw()}.apply{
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
        if(model.flag("quick"))links.addView(icon(R.drawable.ic_bookmark,"Избранное"){server="";open("saved")})
        links.addView(icon(R.drawable.ic_plus,"Создать"){choose("Добавить",listOf("Сервер","Папку серверов","Ярлык избранного")){n->
            if(n==2)model.toggle("quick") else ask("Название"){if(n==0)server=model.server(it) else model.create("serverFolders",it);expanded=true}
        }})
        v.scrolling(links)
        if(call!="")v.addView(icon(R.drawable.ic_phone_off,"Завершить звонок",true){call="";draw()})
        v.addView(icon(R.drawable.ic_settings,"Настройки"){screen="settings";draw()})
        v.addView(text(model.get("name").take(1),16){screen="profile";draw()}.apply{
            gravity=Gravity.CENTER;background=shape(accent,30);setOnLongClickListener{accounts();true}
        },dp(48),dp(48))
        return v
    }
    private fun draw(){
        if(isDestroyed || isFinishing) return
        save()
        val root=box(true);root.setBackgroundColor(bg)
        root.setOnApplyWindowInsetsListener{view,insets->
            @Suppress("DEPRECATION")
            view.setPadding(insets.systemWindowInsetLeft,insets.systemWindowInsetTop,insets.systemWindowInsetRight,insets.systemWindowInsetBottom)
            insets
        }
        if(railVisible&&(screen=="list"||screen=="chat"&&model.flag("always")))root.addView(rail(),dp(56),-1)
        val v=box();v.setPadding(dp(6),0,dp(6),dp(6));root.addView(v,LinearLayout.LayoutParams(0,-1,1f))
        val h=box(true)
        h.addView(icon(if(screen=="list")R.drawable.ic_panel_left else R.drawable.ic_arrow_left,"Навигация"){
            if(screen=="list")railVisible=!railVisible else screen=if(screen=="details")"chat" else "list";draw()
        })
        val title=when(screen){
            "chat"->when(chat){"saved"->"Избранное";"feed"->"Наука и технологии";else->model.title(chat)}
            "details"->"Информация"
            "settings"->"Настройки"
            "profile"->"Профиль"
            else->if(server!="")model.title(server) else if(archive)"Архив" else "Сообщения"
        }
        val contact=screen=="chat"&&chat!="feed"&&chat!="saved"
        if(contact)h.addView(text(title.take(1),16){details()}.apply{
            setPadding(0,0,0,0);background=shape(accent,24);gravity=Gravity.CENTER
        },dp(36),dp(36))
        h.fill(text(title,17).apply{
            maxLines=1;ellipsize=TextUtils.TruncateAt.END
            if(contact)setOnClickListener{details()}
        })
        if(screen=="list")h.addView(icon(R.drawable.ic_plus,"Создать"){create()})
        if(contact&&!model.flag("blocked.$chat")&&(!model.flag("always")||resources.configuration.screenWidthDp>=400))h.addView(icon(R.drawable.ic_phone,"Макет звонка"){call=if(call=="")title else "";draw()})
        if(screen=="chat")h.addView(icon(R.drawable.ic_search,"Поиск"){findMessages()})
        if(contact)h.addView(icon(R.drawable.ic_ellipsis,"Действия с чатом"){}.apply{setOnClickListener{chatMenu(it)}})
        v.addView(h)
        if(call!="")v.addView(text("Макет звонка · $call   ×",13){call="";draw()}.apply{background=shape(accent)})
        when(screen){
            "list"->list(v)
            "chat"->messages(v)
            "details"->detailsPage(v)
            else->settings(v)
        }
        setContentView(root)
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
        val content=box()
        if(server!=""){
            content.addView(text("Текстовые комнаты",13))
            for(c in model.list("rooms.$server"))content.addView(text("#   "+model.title(c)){open(c)})
            content.addView(text("Голосовые комнаты",13))
            content.addView(text("Общая комната"){call=model.title(server);draw()})
            v.scrolling(content);return
        }
        fun refresh(){
            content.removeAllViews()
            content.addView(text(if(archive)"Все переписки" else "Архив",15){archive=!archive;draw()})
            content.addView(text("Избранное",15){open("saved")})
            content.addView(text("Наука и технологии",15){open("feed")})
            val chats=model.chats(tab,archive,search)
            for(f in listOf("")+model.list("folders")){
                if(f!=""){
                    content.addView(text((if(model.flag("closed.$f"))"›  " else "⌄  ")+model.title(f)){model.toggle("closed.$f");draw()})
                    if(model.flag("closed.$f")&&search=="")continue
                }
                for(c in chats.filter{model.get("folder.$it")==f}){
                    val r=box(true);r.setPadding(dp(6),dp(5),dp(6),dp(5))
                    r.addView(text(model.title(c).take(1)).apply{gravity=Gravity.CENTER;background=shape(accent,24)},dp(40),dp(40))
                    r.fill(box().apply{
                        addView(text(model.title(c),16).apply{maxLines=1;setPadding(dp(9),dp(4),0,0)})
                        addView(text(model.title(model.last(c)),13).apply{setTextColor(dim);maxLines=1;ellipsize=TextUtils.TruncateAt.END;setPadding(dp(9),dp(3),0,dp(6))})
                    })
                    r.setOnClickListener{open(c)}
                    r.setOnLongClickListener{
                        choose(model.title(c),listOf(if(archive)"Восстановить" else "В архив","Папка","Вкладки","Переименовать")){n->
                            when(n){
                                0->model.toggle("arch.$c")
                                1->{val folders=listOf("")+model.list("folders");choose("Папка",folders.map{if(it=="")"Без папки" else model.title(it)}){model.set("folder.$c",folders[it])}}
                                2->{val groups=model.list("tabs");choose("Вкладки",groups.map{(if(model.list("group.$it").contains(c))"✓ " else "")+model.title(it)}){model.flip("group."+groups[it],c)}}
                                else->ask("Название",model.title(c)){model.set("title.$c",it)}
                            }
                        };true
                    }
                    content.addView(r)
                }
            }
        }
        v.addView(input("Поиск",search).apply{watch{search=it;refresh()}})
        tabs(v,"tabs",tab){tab=it};refresh();v.scrolling(content)
    }
    private val recorder by lazy { Recorder(this,model) }
    private var player:android.media.MediaPlayer?=null
    private var filter=""
    private var selecting=false
    private val chosen=linkedSetOf<String>()
    private val expandedReactions=mutableSetOf<String>()
    private var restoreY:Int?=null
    private var scrollChat:ScrollView?=null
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
            .setPositiveButton("Удалить"){_,_->action();draw()}.show()
    }
    private fun copy(value:String){
        getSystemService(android.content.ClipboardManager::class.java)
            .setPrimaryClip(android.content.ClipData.newPlainText("Фотон",value))
    }
    private fun remember(){restoreY=scrollChat?.scrollY}
    private fun details(){
        remember();screen="details";draw()
    }
    private fun detailsPage(v:LinearLayout){
        val content=box()
        content.addView(text(model.title(chat).take(1),26).apply{gravity=Gravity.CENTER;background=shape(accent,40)},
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
        for(section in listOf("Файлы","Ссылки","Голосовые","Кружочки")){
            val ids=model.section(chat,section)
            content.addView(text("$section    "+ids.size,15).apply{
                if(ids.isEmpty())setTextColor(dim) else setOnClickListener {
                    choose(section,ids.map{model.title(it)}){jump=ids[it];screen="chat";filter=""}
                }
            })
        }
        v.scrolling(content)
    }
    private fun findMessages(){ask("Текст, автор или дд.мм.гггг",filter){filter=it;screen="chat";restoreY=null}}
    private fun chatMenu(anchor:View){
        val items=linkedMapOf<String,()->Unit>()
        items[if(model.flag("quiet.$chat"))"Включить уведомления" else "Выключить уведомления"]={model.toggle("quiet.$chat")}
        items["Выбрать сообщения"]={selecting=true}
        items["Сменить фон чата"]={model.toggle("wall.$chat")}
        items["Копировать имя и адрес"]={copy(model.title(chat)+" "+model.get("handle.$chat"))}
        if(model.get("type.$chat")=="Контакт")
            items[if(model.flag("blocked.$chat"))"Разблокировать" else "Заблокировать"]={model.toggle("blocked.$chat")}
        items["Очистить историю"]={confirm("Удалить историю и сохранённые ссылки на сообщения?"){model.clearChat(chat)}}
        if(server=="")items["Удалить чат"]={confirm("Удалить чат вместе с историей?"){model.removeChat(chat);screen="list"}}
        val menu=PopupMenu(this,anchor)
        for((title,action) in items)menu.menu.add(title).setOnMenuItemClickListener{remember();action();draw();true}
        menu.show()
    }
    private fun reactionIcon(key:String):View{
        if(!Emoji.custom(key))return text(key,21).apply{setPadding(0,0,0,0);gravity=Gravity.CENTER}
        return ImageView(this).apply{
            val file=java.io.File(filesDir,key)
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
        remember();model.react(id,key);draw()
    }
    private fun chooseEmoji(id:String){
        val body=box()
        val searchBox=input("Найти эмодзи")
        val grid=GridLayout(this).apply{columnCount=6}
        val groups=box(true)
        var group="Все";var page=0
        val nav=box(true)
        fun refresh(){
            grid.removeAllViews();nav.removeAllViews()
            val results=Emoji.find(model,group,searchBox.text.toString())
            for(key in results.drop(page*36).take(36)){
                val b=reactionIcon(key)
                if(model.actors(id,key).contains("Я"))b.background=shape(accent,5)
                b.setOnClickListener{react(id,key);refresh()}
                b.setOnLongClickListener{model.favorite(key);save();toast("Добавлено в быстрые реакции");true}
                grid.addView(b,GridLayout.LayoutParams().apply{width=0;height=dp(44);columnSpec=GridLayout.spec(GridLayout.UNDEFINED,1f)})
            }
            nav.addView(text("‹",22){if(page>0){page--;refresh()}})
            nav.fill(text(if(results.isEmpty())"Не найдено" else "${page+1} / ${(results.size+35)/36}",14))
            nav.addView(text("›",22){if(page*36+36<results.size){page++;refresh()}})
        }
        for(name in Emoji.categories)groups.addView(text(name,14){group=name;page=0;refresh()})
        body.addView(searchBox);body.addView(HorizontalScrollView(this).apply{addView(groups)})
        body.addView(grid);body.addView(nav);searchBox.watch{page=0;refresh()};refresh()
        AlertDialog.Builder(this).setView(ScrollView(this).apply{addView(body)})
            .setPositiveButton("Готово",null).setNeutralButton("Добавить свой"){_,_->
                importMessage=id
                val intent=android.content.Intent(android.content.Intent.ACTION_OPEN_DOCUMENT).apply{
                    type="image/*";addCategory(android.content.Intent.CATEGORY_OPENABLE)
                    putExtra(android.content.Intent.EXTRA_MIME_TYPES,arrayOf("image/png","image/gif"))
                }
                startActivityForResult(intent,53)
            }.show()
    }
    private var importMessage=""
    @Deprecated("Activity result")
    override fun onActivityResult(requestCode:Int,resultCode:Int,data:android.content.Intent?){
        super.onActivityResult(requestCode,resultCode,data)
        if(requestCode!=53||resultCode!=RESULT_OK||!::model.isInitialized||model.get("origin.$importMessage")=="")return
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
            try{java.io.File(filesDir,key).writeBytes(bytes)}catch(e:Exception){model.remove("custom",key);throw e}
            model.favorite(key);react(importMessage,key)
        }catch(e:Exception){toast("Нужен PNG или GIF до 512 КБ и 512 × 512")}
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
        if(chat!="saved"&&chat!="feed")action("Ответить","reply"){model.set("reply.$chat",i)}
        action("Копировать","copy"){copy(model.title(i))}
        action(if(model.list("saved").contains(i))"Убрать из избранного" else "В избранное","bookmark"){model.flip("saved",i)}
        if(chat=="saved")action("Метки","layers"){
            val ids=model.list("tags")
            choose("Метки",ids.map{model.title(it)}+"Новая метка"){j->
                if(j<ids.size)model.flip("tags.$i",ids[j]) else ask("Метка"){model.add("tags.$i",model.create("tags",it))}
            }
        }else if(chat!="feed")action(if(model.get("pinned.$chat")==i)"Открепить" else "Закрепить","pin"){model.pin(i)}
        action("Переслать","forward"){
            val ids=model.list("chats")
            choose("Куда переслать",ids.map{model.title(it)}){model.forward(i,ids[it])}
        }
        action("Выбрать","circle_check"){selecting=true;chosen.add(i)}
        if(own&&chat!="saved"&&model.get("audio.$i")==""&&!model.flag("circle.$i"))
            action("Изменить","pencil"){ask("Сообщение",model.title(i)){model.set("title.$i",it)}}
        if(chat!="saved"||model.get("origin.$i")=="saved")
            action("Удалить у меня","trash"){confirm("Удалить сообщение?"){model.delete(i)}}
        dialog.show()
    }
    private fun play(key:String){
        if(player!=null){player?.release();player=null;return}
        try{
            val p=android.media.MediaPlayer();player=p
            p.setDataSource(java.io.File(filesDir,key).path)
            p.setOnCompletionListener{it.release();player=null}
            p.setOnErrorListener{m,_,_->m.release();player=null;true}
            p.setOnPreparedListener{it.start()};p.prepareAsync()
        }catch(e:Exception){player?.release();player=null;toast("Запись недоступна")}
    }
    private fun messages(v:LinearLayout){
        if(model.flag("wall.$chat"))v.background=GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,intArrayOf(bg,accent))
        if(filter!="")v.addView(text("×   Поиск · $filter",14){filter="";draw()})
        if(chat=="saved")tabs(v,"tags",tag){tag=it}
        val pinned=model.get("pinned.$chat")
        if(pinned!="")v.addView(text("Закреплено · "+model.title(pinned),14){filter="";jump=pinned;draw()}.apply{maxLines=1})
        if(selecting){
            val actions=box(true)
            actions.addView(text("Копировать"){copy(chosen.joinToString("\n"){model.title(it)});selecting=false;chosen.clear();draw()})
            actions.addView(text("Отмена"){selecting=false;chosen.clear();draw()})
            v.addView(actions)
        }
        val body=box()
        var anchor:View?=null
        for(i in model.messages(chat,filter,tag)){
            val own=model.get("author.$i")=="Я"
            val card=box()
            if(i==jump)anchor=card
            if(server==""&&!model.flag("flat"))card.background=shape(if(own)accent else panel,6)
            val who=when{
                chat=="feed"||chat=="saved"->model.title(model.get("origin.$i"))
                model.get("type.$chat")=="Контакт"||own->""
                else->model.get("author.$i")
            }
            if(who!="")card.addView(text(who,12).apply{setTextColor(dim);setPadding(dp(10),dp(5),dp(10),0)})
            if(model.get("reply.$i")!="")card.addView(text("› "+model.title(model.get("reply.$i")).ifEmpty{"Сообщение удалено"},13))
            val line=box(true)
            val audio=model.get("audio.$i")
            if(audio!="")line.addView(icon(R.drawable.ic_plus,"Воспроизвести или остановить"){play(audio)}.apply{glyph("play")})
            val message=text(model.title(i),16).apply{setPadding(dp(10),dp(7),dp(5),dp(7))}
            line.addView(message,LinearLayout.LayoutParams(-2,-2,1f))
            line.addView(text(model.time(i,"HH:mm"),11).apply{setTextColor(dim);setPadding(dp(3),dp(6),dp(8),dp(6))})
            card.addView(line)
            val keys=model.reactions(i)
            val all=i in expandedReactions
            for(part in (if(all)keys else keys.take(6)).chunked(3)){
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
                card.addView(row)
            }
            if(keys.size>6)card.addView(text(if(all)"Свернуть" else "Ещё ${keys.size-6}",13){
                remember();if(all)expandedReactions.remove(i) else expandedReactions.add(i);draw()
            })
            if(chat=="saved"&&model.list("tags.$i").isNotEmpty())card.addView(text(model.list("tags.$i").joinToString(" "){"#"+model.title(it)},12))
            if(selecting){
                if(i in chosen)card.background=shape(panel,6).apply{setStroke(dp(2),ink)}
                card.setOnClickListener{remember();if(!chosen.add(i))chosen.remove(i);draw()}
            }else card.setOnLongClickListener{messageMenu(i,own);true}
            body.addView(card,LinearLayout.LayoutParams(-2,-2).apply{gravity=if(own) Gravity.END else Gravity.START;setMargins(if(own)dp(24) else 0,dp(4),if(own)0 else dp(24),dp(2))})
        }
        val scroll=v.scrolling(body);scrollChat=scroll
        val y=restoreY;restoreY=null;jump=""
        scroll.post{scroll.scrollTo(0,anchor?.top?:y?:body.height)}
        if(chat=="feed")return
        if(model.flag("blocked.$chat")){v.addView(text("Разблокировать"){model.toggle("blocked.$chat");draw()});return}
        if(model.get("reply.$chat")!="")v.addView(text("×   Ответ · "+model.title(model.get("reply.$chat")),13){model.set("reply.$chat","");draw()})
        val composer=box(true)
        val field=input("Сообщение…",model.get("draft.$chat"))
        field.maxLines=4;composer.fill(field)
        fun update(){
            if(composer.childCount>1)composer.removeViewAt(1)
            if(field.text.isNotBlank()){
                composer.addView(icon(R.drawable.ic_send,"Отправить"){
                    val i=model.send(chat,"Я",field.text.toString())
                    if(chat=="saved")model.add("saved",i)
                    tag="";filter="";draw()
                })
            }else{
                val b=icon(if(recorder.video)R.drawable.ic_video else R.drawable.ic_mic,
                    (if(recorder.video)"Кружок · макет" else "Голосовое")+" · удерживайте для записи"){
                    model.toggle("videoMode");save();update()
                }
                recorder.bind(b){
                    if(!recorder.video&&checkSelfPermission(android.Manifest.permission.RECORD_AUDIO)!=android.content.pm.PackageManager.PERMISSION_GRANTED)
                        requestPermissions(arrayOf(android.Manifest.permission.RECORD_AUDIO),45)
                    else{
                        player?.release();player=null
                        if(recorder.begin()){remember();draw()}else toast("Микрофон недоступен")
                    }
                }
                composer.addView(b)
            }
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
                clock.text="● "+recorder.time()+(if(recorder.video)"  Макет" else "")
                clock.postDelayed({tick()},250)
            }
            clock.post{tick()}
            composer.fill(clock)
            composer.addView(text("Отменить",15){discardPrompt()})
            composer.fill(box(true).apply{
                gravity=Gravity.END
                addView(icon(R.drawable.ic_send,"Отправить запись"){
                    if(!recorder.send(chat))toast("Нет аудиоданных")
                    tag="";filter="";draw()
                })
            })
        }
        v.addView(composer)
    }
    private fun discardPrompt(){confirm("Удалить запись?"){recorder.discard()}}
    override fun onRequestPermissionsResult(code:Int,permissions:Array<out String>,results:IntArray){
        super.onRequestPermissionsResult(code,permissions,results)
        if(code==45)toast(if(results.firstOrNull()==0)"Удерживайте микрофон для записи" else "Нет доступа к микрофону")
    }
    private fun settings(v:LinearLayout){
        val content=box()
        if(screen=="profile"){
            for((k,n) in mapOf("name" to "Имя","surname" to "Фамилия","nickname" to "Ник","user" to "Имя пользователя","bio" to "О себе","status" to "Статус")){
                content.addView(text(n,13));content.addView(input(n,model.get(k)).apply{watch{model.set(k,it)}})
            }
        }else{
            for((k,n) in mapOf("phosphor" to "Иконки Phosphor вместо Lucide","light" to "Светлая тема","large" to "Крупный шрифт","always" to "Панель в переписке","flat" to "Сообщения без пузырей","quick" to "Ярлык избранного")){
                content.addView(text((if(model.flag(k))"✓  " else "○  ")+n){model.toggle(k);draw()})
            }
            content.addView(text("Профиль"){screen="profile";draw()})
        }
        content.addView(text("Сменить аккаунт"){accounts()});v.scrolling(content)
    }
}
