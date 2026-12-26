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
        setImageResource(res);contentDescription=desc;setColorFilter(if(active) ink else dim)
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
                runOnUiThread{if(!isDestroyed){model=loaded;draw()}}
            }catch(e:Exception){runOnUiThread{Toast.makeText(this,"Ошибка чтения локальной базы",Toast.LENGTH_LONG).show();finish()}}
        }
    }
    override fun onPause(){if(::model.isInitialized)save();super.onPause()}

    @Deprecated("Legacy navigation")
    override fun onBackPressed(){if(screen!="list"){screen="list";draw()}else if(server!=""){home()}else finish()}
    private fun home(){server="";screen="list";tab="";archive=false;search="";draw()}
    private fun open(id:String){chat=id;screen="chat";tag="";model.set("current"+if(server=="")"" else ".$server",id);draw()}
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
            if(screen=="list")railVisible=!railVisible else screen="list";draw()
        })
        val title=when(screen){
            "chat"->when(chat){"saved"->"Избранное";"feed"->"Наука и технологии";else->model.title(chat)}
            "settings"->"Настройки"
            "profile"->"Профиль"
            else->if(server!="")model.title(server) else if(archive)"Архив" else "Сообщения"
        }
        h.fill(text(title,18).apply{maxLines=2})
        if(screen=="list")h.addView(icon(R.drawable.ic_plus,"Создать"){create()})
        if(screen=="chat"&&chat!="feed"&&chat!="saved")h.addView(icon(R.drawable.ic_phone,"Макет звонка"){call=if(call=="")title else "";draw()})
        v.addView(h)
        if(call!="")v.addView(text("Макет звонка · $call   ×",13){call="";draw()}.apply{background=shape(accent)})
        when(screen){
            "list"->list(v)
            "chat"->messages(v)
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
    private fun messages(v:LinearLayout){
        if(chat=="saved")tabs(v,"tags",tag){tag=it}
        val body=box()
        for(i in model.messages(chat,"",tag)){
            val own=model.get("author.$i")=="Я"
            val card=box()
            if(server==""&&!model.flag("flat"))card.background=shape(if(own)accent else panel)
            val who=if(chat=="feed")model.title(model.get("origin.$i")) else model.get("author.$i")
            card.addView(text(who+"   "+model.time(i,"HH:mm")+(if(model.flag("heart.$i"))"   ♥" else ""),12).apply{setTextColor(dim)})
            if(model.get("reply.$i")!="")card.addView(text("› "+model.title(model.get("reply.$i")),13))
            card.addView(text(model.title(i),16))
            if(chat=="saved")card.addView(text(model.list("tags.$i").joinToString(" "){"#"+model.title(it)},12))
            card.setOnLongClickListener{
                val actions=mutableListOf("Реакция ♥","Переслать",if(model.list("saved").contains(i))"Убрать из избранного" else "В избранное")
                if(chat=="saved")actions.add("Метки") else if(chat!="feed")actions.add("Ответить")
                if(own&&chat!="saved")actions.addAll(listOf("Изменить","Удалить"))
                choose("Сообщение",actions){k->when(actions[k]){
                    "Реакция ♥"->model.toggle("heart.$i")
                    "Ответить"->model.set("reply.$chat",i)
                    "Переслать"->{
                        val ids=model.list("chats")
                        choose("Куда переслать",ids.map{model.title(it)}){model.forward(i,ids[it])}
                    }
                    "Изменить"->ask("Сообщение",model.title(i)){model.set("title.$i",it)}
                    "Удалить"->model.delete(i)
                    "Метки"->{val ids=model.list("tags");choose("Метки",ids.map{model.title(it)}+"Новая метка"){j->
                        if(j<ids.size)model.flip("tags.$i",ids[j]) else ask("Метка"){model.add("tags.$i",model.create("tags",it))}
                    }}
                    else->model.flip("saved",i)
                }};true
            }
            body.addView(card,LinearLayout.LayoutParams(-2,-2).apply{gravity=if(own) Gravity.END else Gravity.START;setMargins(if(own)dp(24) else 0,dp(7),if(own)0 else dp(24),dp(4))})
        }
        val scroll=v.scrolling(body);scroll.post{scroll.fullScroll(View.FOCUS_DOWN)}
        if(chat=="feed")return
        if(model.get("reply.$chat")!="")v.addView(text("×   Ответ · "+model.title(model.get("reply.$chat")),13){model.set("reply.$chat","");draw()})
        val composer=box(true)
        val field=input("Сообщение…",model.get("draft.$chat"))
        field.maxLines=4;field.watch{model.set("draft.$chat",it)};composer.fill(field)
        composer.addView(icon(R.drawable.ic_send,"Отправить"){
            if(field.text.isNotBlank()){
                val i=model.send(chat,"Я",field.text.toString())
                if(chat=="saved"){model.add("saved",i);tag=""}
                draw()
            }
        })
        v.addView(composer)
    }
    private fun settings(v:LinearLayout){
        val content=box()
        if(screen=="profile"){
            for((k,n) in mapOf("name" to "Имя","surname" to "Фамилия","nickname" to "Ник","user" to "Имя пользователя","bio" to "О себе","status" to "Статус")){
                content.addView(text(n,13));content.addView(input(n,model.get(k)).apply{watch{model.set(k,it)}})
            }
        }else{
            for((k,n) in mapOf("light" to "Светлая тема","large" to "Крупный шрифт","always" to "Панель в переписке","flat" to "Сообщения без пузырей","quick" to "Ярлык избранного")){
                content.addView(text((if(model.flag(k))"✓  " else "○  ")+n){model.toggle(k);draw()})
            }
            content.addView(text("Профиль"){screen="profile";draw()})
        }
        content.addView(text("Сменить аккаунт"){accounts()});v.scrolling(content)
    }
}
