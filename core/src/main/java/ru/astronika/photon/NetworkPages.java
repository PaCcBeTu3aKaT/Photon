package ru.astronika.photon;

import java.io.IOException;
import java.util.*;
import java.util.concurrent.*;
import java.util.function.*;
import static ru.astronika.photon.Pages.Page;
import ru.astronika.photon.ui.navigation.ConnectionState;

/** Live views are intentionally separate from the local example conversations.
 * No server content is cached in the offline mock. Results expire on navigation. */
public final class NetworkPages {
    private final Pages.Host ui;
    private final Executor worker,main;
    private final Consumer<Page> render;
    private final Consumer<Consumer<String>> prompt;
    private CommunityClient client;
    private Consumer<ConnectionState> status=state->{};
    public void onStatus(Consumer<ConnectionState> listener){status=Objects.requireNonNull(listener);}

    private int generation;
    private String space="",room="",actor="",title="",roomTitle="";
    public NetworkPages(Pages.Host ui,Executor worker,Executor main,Consumer<Page> render,Consumer<Consumer<String>> prompt){
        this.ui=ui;this.worker=worker;this.main=main;this.render=render;this.prompt=prompt;
    }
    public void disconnect(){generation++;client=null;space=room=actor=title=roomTitle="";status.accept(ConnectionState.LOCAL);}
    public void start(){
        if(client!=null){spaces();return;}
        ui.input("Адрес сервиса · HTTPS или локальный","http://127.0.0.1:8714/v1",url->
            prompt.accept(key->{
                try{
                    client=new CommunityClient(url.trim(),key.trim());
                    call("me",r->{actor=r.getProperty("actor");spaces();});
                }catch(IOException ex){render.accept(new Page("Подключение").note(ex.getMessage()).add("Повторить",this::start));}
            }));
    }
    private void call(String verb,Consumer<Properties> done,String... fields){
        CommunityClient session=client;if(session==null)return;
        int ticket=++generation;
        status.accept(verb.equals("me")?ConnectionState.CONNECTING:ConnectionState.SYNCING);
        ArrayList<String> parameters=new ArrayList<>(Arrays.asList("space",space,"room",room));
        Collections.addAll(parameters,fields);
        render.accept(new Page("Сетевой режим").note("Загрузка…").add("Отключиться",this::logout));
        worker.execute(()->{
            try{
                Properties response=session.call(verb,parameters.toArray(new String[0]));
                main.execute(()->{if(ticket==generation){status.accept(ConnectionState.ONLINE);done.accept(response);}});
            }catch(IOException ex){
                main.execute(()->{
                    if(ticket!=generation)return;
                    status.accept(ex instanceof java.net.UnknownHostException||ex instanceof java.net.NoRouteToHostException?ConnectionState.SEARCHING:ConnectionState.ERROR);
                    Page error=new Page("Запрос не выполнен").note(ex.getMessage());
                    if(verb.equals("send")||verb.equals("history"))error.add("Повторить",()->call(verb,done,fields));
                    render.accept(error.add("Мои серверы",this::spaces).add("Отключиться",this::logout));
                });
            }
        });
    }
    void logout(){disconnect();ui.close();}
    int count(Properties data){return Integer.parseInt(data.getProperty("count","0"));}
    void spaces(){
        space="";room="main";
        call("spaces",data->{
            Page p=new Page("Сеть · @"+actor);
            for(int i=0;i<count(data);i++){
                String name=data.getProperty(i+".title"),id=data.getProperty(i+".id");
                p.add(name,()->{space=id;title=name;rooms();});
            }
            p.add("Блокировки и апелляции",()->call("blocked",result->{
                Page blocked=new Page("Мои ограничения").add("‹   Назад",this::spaces);
                if(count(result)==0)blocked.note("Нет ограничений");
                for(int i=0;i<count(result);i++){
                    String id=result.getProperty(i+".space");
                    blocked.add(id+("1".equals(result.getProperty(i+".appealed"))?" · изменить апелляцию":" · обжаловать"),()->
                        ui.input("Причина","",s->call("appeal",x->spaces(),"space",id,"text",s)));
                }
                render.accept(blocked);
            }));
            p.add("+ Сервер",()->ui.input("Название","",name->call("create",r->spaces(),"title",name)));
            p.add("Вступить",()->ui.input("Код приглашения","",code->{
                String token=code.trim().replaceFirst("^photon://invite/","");
                call("preview",r->render.accept(new Page(r.getProperty("title"))
                    .add("Вступить или отправить заявку",()->call("join",result->{
                        if(result.getProperty("state").equals("pending"))render.accept(new Page("Заявка отправлена").add("К серверам",this::spaces));
                        else spaces();
                    },"invite",token)).add("Назад",this::spaces)),"invite",token);
            }));
            render.accept(p.add("Отключиться",this::logout));
        });
    }
    void rooms(){
        call("rooms",data->{
            Page p=new Page(title).add("‹   Мои серверы",this::spaces);
            for(int i=0;i<count(data);i++){
                String id=data.getProperty(i+".id"),name=data.getProperty(i+".title");
                p.add(data.getProperty(i+".category","")+"   ›   "+name,()->{room=id;roomTitle=name;timeline("history","0","","0");});
            }
            p.add("Участники",()->members(0));
            if("true".equals(data.getProperty("invite")))p.add("Пригласить",this::invite);
            if("true".equals(data.getProperty("owner"))){
                p.add("Настройки сервера",()->settings(data));
                p.add("Роли и права",()->roles(data,"",0));
            }
            if("true".equals(data.getProperty("moderator"))){
                p.add("Апелляции",()->call("appeals",r->{
                    Page list=new Page("Апелляции").add("‹   Назад",this::rooms);
                    if(count(r)==0)list.note("Нет обращений");
                    for(int i=0;i<count(r);i++){
                        String user=r.getProperty(i+".actor");
                        list.add("@"+user+"\n"+r.getProperty(i+".reason"),()->ui.confirm("Снять блокировку @"+user+"?",()->call("unban",x->rooms(),"target",user)));
                    }
                    render.accept(list);
                }));
                p.add("Журнал",()->call("audit",r->{
                    Page events=new Page("Журнал").add("‹   Назад",this::rooms);
                    for(int i=0;i<count(r);i++)events.note("@"+r.getProperty(i+".actor")+" · "+r.getProperty(i+".command")+" "+r.getProperty(i+".target"));
                    render.accept(events);
                }));
            }
            render.accept(p);
        });
    }
    void invite(){
        Page p=new Page("Приглашение").add("‹   Назад",this::rooms);
        for(int hours:new int[]{1,24,168})for(int uses:new int[]{1,10,100}){
            String label=hours+" ч · "+uses+" вход.";
            p.add(label,()->call("invite",r->{
                String token=r.getProperty("invite"),link="photon://invite/"+token;
                render.accept(new Page("Приглашение").note(label).add("Копировать",()->ui.copy(link))
                    .add("QR",()->ui.qr(link)).add("Отозвать",()->call("revoke",x->rooms(),"invite",token)).add("Назад",this::rooms));
            },"ttl",""+(hours*3600),"uses",""+uses));
        }
        render.accept(p);
    }
    void settings(Properties data){
        String slow=data.getProperty("slow","0"),approval=data.getProperty("approval","0"),history=data.getProperty("history","1");
        Page p=new Page("Настройки сервера").add("‹   Назад",this::rooms);
        p.add("Заявки · "+(approval.equals("1")?"включены":"выключены"),()->change(slow,approval.equals("1")?"0":"1",history));
        p.add("История · "+(history.equals("1")?"полная":"с момента входа"),()->
            ui.confirm("Изменить видимость старой переписки для участников?",()->change(slow,approval,history.equals("1")?"0":"1")));
        p.add("Медленный режим · "+slow+" с",()->ui.input("Секунды от 0 до 86400",slow,v->change(v.trim(),approval,history)));
        String[] names={"Чат","Канал","Форум"};
        int n=0;
        for(String kind:new String[]{"text","channel","forum"})p.add("+ "+names[n++],()->ui.input("Название","",name->
            ui.input("Категория · a-z, 0-9 и _","default",category->call("addRoom",r->rooms(),"title",name,"kind",kind,"category",category))));
        render.accept(p);
    }
    void change(String slow,String approval,String history){
        call("settings",r->rooms(),"slow",slow,"approval",approval,"history",history);
    }
    void roles(Properties data,String user,int offset){
        call("roles",list->{
            boolean assign=!user.isEmpty();
            Runnable back=()->roles(data,user,offset);
            Page p=new Page(assign?"Роли @"+user:"Роли и права").add("‹   Сервер",this::rooms);
            if(assign)p.add("Личные права и проверка доступа",()->scopes(data,user,back));
            else{
                p.add("Права всех участников",()->scopes(data,"*",back));
                p.add("+ Создать роль",()->ui.input("Название","",name->ui.input("Уровень от 0 до 10000","1",rank->
                    ui.input("Цвет RGB","#889B91",color->call("role",r->back.run(),"title",name,"rank",rank,"color",color)))));
            }
            for(int i=0;i<count(list);i++){
                String key=i+".",id=list.getProperty(key+"id"),name=list.getProperty(key+"title");
                boolean has=list.getProperty(key+"assigned").equals("1");
                if(assign)p.add((has?"✓   ":"○   ")+name,()->ui.confirm((has?"Снять":"Назначить")+" роль "+name+" у @"+user+"?",
                    ()->call("assign",r->back.run(),"role",id,"target",user,"add",has?"0":"1")));
                else p.add(list.getProperty(key+"rank")+"   "+name+"   "+list.getProperty(key+"color"),()->scopes(data,id,back));
            }
            if(offset>0)p.add("Назад",()->roles(data,user,offset-50));if(count(list)==50)p.add("Далее",()->roles(data,user,offset+50));
            render.accept(p);
        },"offset",""+offset,"target",user);
    }
    void scopes(Properties data,String subject,Runnable back){
        Page p=new Page("Область прав").add("‹   Назад",back);
        Map<String,String> scopes=new LinkedHashMap<>();scopes.put("*","Весь сервер");
        for(int i=0;i<count(data);i++){
            String category=data.getProperty(i+".category");
            scopes.put(category,"Категория · "+category);scopes.put(data.getProperty(i+".id"),"# "+data.getProperty(i+".title"));
        }
        scopes.forEach((id,name)->p.add(name,()->permissions(subject,id,name,()->scopes(data,subject,back))));
        render.accept(p);
    }
    void permissions(String subject,String scope,String title,Runnable back){
        call("permissions",data->{
            Runnable refresh=()->permissions(subject,scope,title,back);
            Page p=new Page(title).add("‹   Назад",back).note("Запрет участника или роли на любом уровне имеет приоритет. Блокировки и медленный режим проверяются отдельно.");
            Map<String,String> choices=new LinkedHashMap<>();
            choices.put("INHERIT","Унаследовано");choices.put("ALLOW","Разрешено");choices.put("DENY","Запрещено");
            for(Policy.Right right:Policy.Right.values()){
                if(!Arrays.asList(Policy.Right.READ,Policy.Right.WRITE,Policy.Right.REACT,Policy.Right.THREAD,Policy.Right.INVITE,Policy.Right.PIN,Policy.Right.MODERATE,Policy.Right.PUBLISH,Policy.Right.REVIEW).contains(right))continue;
                if(right==Policy.Right.INVITE&&!scope.equals("*"))continue;
                String actual=data.getProperty("effective."+right);
                String status=actual==null?"":Boolean.parseBoolean(actual)?" · итог ✓":" · итог ×";
                p.add(right.label+" · "+choices.get(data.getProperty(right.name()))+status,()->{
                    Page set=new Page(right.label).add("‹   Отмена",refresh);
                    choices.forEach((key,name)->set.add(name,()->ui.confirm("Изменить право «"+right.label+"» для «"+title+"»?",
                        ()->call("rule",x->refresh.run(),"scope",scope,"subject",subject,"decision",key,"right",right.name()))));
                    render.accept(set);
                });
            }
            render.accept(p);
        },"scope",scope,"subject",subject);
    }
    void members(int offset){members(offset,"");}
    void members(int offset,String query){
        call("members",r->{
            Page p=new Page("Участники").add("‹   Сервер",this::rooms);
            p.add("Найти участника · "+query,()->ui.input("Имя",query,text->members(0,text)));
            for(int i=0;i<count(r);i++){
                String user=r.getProperty(i+".actor"),state=r.getProperty(i+".state");
                if(user.equals(actor)||!"true".equals(r.getProperty("moderator")))p.note("@"+user);
                else p.add("@"+user+"   ·   "+state,()->{
                    Page card=new Page("@"+user).add("‹   Участники",()->members(offset,query));
                    if(state.equals("pending"))card.add("Принять",()->call("approve",x->members(offset,query),"target",user));
                    if(state.equals("banned"))card.add("Разбанить",()->call("unban",x->members(offset,query),"target",user));
                    if(state.equals("active")){
                        if(Boolean.parseBoolean(r.getProperty("owner"))){
                            card.add("Роли и доступ",()->call("rooms",data->roles(data,user,0)));
                            card.add("Передать владение",()->ui.confirm("Передать права владельца @"+user+"?",()->
                                ui.input("Введите имя без @ для подтверждения","",name->call("transfer",x->rooms(),"target",user,"confirm",name))));
                        }
                        card.add("Исключить",()->ui.confirm("Исключить @"+user+"?",()->call("remove",x->members(offset,query),"target",user)));
                        card.add("Ограничить на минуту",()->call("timeout",x->members(offset,query),"target",user));
                        card.add("Заблокировать",()->ui.confirm("Отозвать доступ @"+user+" к серверу?",()->call("ban",x->members(offset,query),"target",user)));
                    }
                    render.accept(card);
                });
            }
            if(offset>0)p.add("Назад",()->members(offset-50,query));if(count(r)==50)p.add("Далее",()->members(offset+50,query));
            render.accept(p);
        },"offset",""+offset,"query",query);
    }
    void timeline(String verb,String thread,String query,String after){
        call(verb,r->{
            Runnable refresh=()->timeline(verb,thread,query,after);
            Page p=new Page(thread.equals("0")?roomTitle:"Обсуждение");
            p.add("‹   "+(thread.equals("0")&&verb.equals("history")?"Комнаты":"Основная лента"),
                thread.equals("0")&&verb.equals("history")?this::rooms:()->timeline("history","0","","0"));
            p.add("Обновить",refresh);
            boolean write="true".equals(r.getProperty("writable"));
            if(Boolean.parseBoolean(r.getProperty("moderator"))&&verb.equals("history")&&thread.equals("0")){
                boolean locked=Boolean.parseBoolean(r.getProperty("locked"));
                p.add(locked?"Разрешить сообщения":"Закрыть отправку",()->ui.confirm("Изменить доступ к отправке для всех?",()->call("lock",x->refresh.run(),"locked",locked?"0":"1")));
            }
            if(write)p.add("+ Написать",()->compose(thread,"0",refresh));
            if(thread.equals("0")){
                if("channel".equals(r.getProperty("kind")))p.add("Студия и предложения",()->studio(0));
                p.add("Поиск",()->ui.input("Фраза",query,q->timeline("find","0",q,"0")));
                p.add("Закрепления",()->timeline("pins","0","","0"));
                p.add("Сохранено мной",()->timeline("saved","0","","0"));
            }
            for(int i=0;i<count(r);i++){
                String k=i+".",id=r.getProperty(k+"seq"),user=r.getProperty(k+"actor"),body=r.getProperty(k+"body");
                String parent=r.getProperty(k+"thread");
                boolean saved=r.getProperty(k+"saved").equals("1"),pinned=r.getProperty(k+"pinned").equals("1");
                p.add((pinned?"◆ ":"")+"@"+user+"   "+new java.text.SimpleDateFormat("dd.MM HH:mm",Locale.ROOT).format(new Date(Long.parseLong(r.getProperty(k+"time"))))+
                    "\n"+body+"\nРеакции "+r.getProperty(k+"reactions")+"   Ответы "+r.getProperty(k+"replies"),()->{
                    Page msg=new Page("@"+user).note(body).add("‹   Назад",refresh);
                    if(write)msg.add("Ответить",()->compose(parent,id,refresh));
                    msg.add("Обсуждение",()->timeline("history",id,"","0"));
                    msg.add("Реакции",()->votes(id,refresh));
                    msg.add(saved?"Убрать из избранного":"Сохранить у меня",()->call("save",x->refresh.run(),"msg",id,"add",saved?"0":"1"));
                    if(Boolean.parseBoolean(r.getProperty("pin")))msg.add(pinned?"Открепить":"Закрепить",()->call("pin",x->refresh.run(),"msg",id,"add",pinned?"0":"1"));
                    if(user.equals(actor)&&write)msg.add("Изменить",()->ui.input("Текст",body,s->call("edit",x->refresh.run(),"msg",id,"thread",parent,"text",s)));
                    if(user.equals(actor)||Boolean.parseBoolean(r.getProperty("moderator")))msg.add("Удалить",()->ui.confirm("Удалить сообщение у всех?",()->call("delete",x->refresh.run(),"msg",id)));
                    render.accept(msg);
                });
            }
            if(!after.equals("0"))p.add("К началу",()->timeline(verb,thread,query,"0"));
            if(count(r)==40)p.add("Далее",()->timeline(verb,thread,query,r.getProperty("39.seq")));
            render.accept(p);
        },"thread",thread,"query",query,"after",after);
    }
    private String stageName(String state){
        return switch(state){
            case "draft" -> "Черновик";
            case "review" -> "На согласовании";
            case "approved" -> "Одобрено";
            case "rejected" -> "Отклонено";
            case "scheduled" -> "В расписании";
            case "published" -> "Опубликовано";
            case "withdrawn" -> "Снято";
            default -> "Неизвестный статус";
        };
    }
    void studio(int offset){
        call("studio",data->{
            Runnable back=()->studio(offset);
            Page p=new Page("Студия · "+roomTitle).add("‹   Канал",()->timeline("history","0","","0"));
            boolean write=Boolean.parseBoolean(data.getProperty("write"));
            boolean reviewer=Boolean.parseBoolean(data.getProperty("review"));
            boolean publisher=Boolean.parseBoolean(data.getProperty("publish"));
            if(write)p.add("+ Личный черновик",()->ui.input("Текст поста","",text->call("postCreate",r->studio(0),"text",text)));
            p.add("Обновить",back);
            for(int i=0;i<count(data);i++){
                String key=i+".",id=data.getProperty(key+"id"),version=data.getProperty(key+"version");
                String author=data.getProperty(key+"author"),body=data.getProperty(key+"body"),state=data.getProperty(key+"state");
                String note=data.getProperty(key+"note");
                boolean mine=author.equals(actor);
                String date=state.equals("scheduled")?" · "+new java.text.SimpleDateFormat("dd.MM.yyyy HH:mm z",Locale.ROOT)
                    .format(new Date(Long.parseLong(data.getProperty(key+"due")))):"";
                p.add(stageName(state)+date+" · @"+author+"\n"+Discussions.excerpt(body),()->{
                    Page post=new Page(stageName(state)+date).add("‹   К списку",back).note("@"+author+"\n"+body);
                    if(!note.isEmpty())post.note("Заметка редакции · "+note);
                    if(write&&mine&&(state.equals("draft")||state.equals("rejected"))){
                        post.add("Редактировать",()->ui.input("Текст поста",body,text->call("postEdit",r->back.run(),"post",id,"version",version,"text",text)));
                        if(state.equals("draft"))post.add("На согласование",()->call("postSubmit",r->back.run(),"post",id,"version",version));
                    }
                    if(write&&reviewer&&state.equals("review")){
                        for(String accept:new String[]{"1","0"})post.add(accept.equals("1")?"Одобрить":"Отклонить",()->
                            ui.input("Заметка для редакции","",text->call("postReview",r->back.run(),"post",id,"version",version,"approve",accept,"note",text)));
                    }
                    if(write&&publisher&&state.equals("approved")){
                        post.add("Опубликовать",()->ui.confirm("Отправить в канал от @"+actor+"?",()->call("postSchedule",r->back.run(),"post",id,"version",version,"due","0")));
                        post.add("Запланировать",()->ui.input("Часовой пояс",java.time.ZoneId.systemDefault().getId(),zone->
                            ui.input("Время (гггг-мм-дд чч:мм)","",time->{
                                long due=Editorial.instant(time,zone.trim());
                                if(due<=System.currentTimeMillis())throw new IllegalArgumentException("Укажите будущее время");
                                call("postSchedule",r->back.run(),"post",id,"version",version,"due",""+due);
                            })));
                    }
                    if(write&&Arrays.asList("review","approved","scheduled").contains(state))post.add("Вернуть автору",()->
                        ui.confirm("Снять согласование и вернуть текст в личные черновики автора?",()->call("postReturn",r->back.run(),"post",id,"version",version)));
                    render.accept(post);
                });
            }
            if(offset>0)p.add("Назад",()->studio(offset-25));if(count(data)==25)p.add("Далее",()->studio(offset+25));
            render.accept(p);
        },"offset",""+offset);
    }
    void compose(String thread,String reply,Runnable refresh){
        ui.input("Сообщение","",s->call("send",r->refresh.run(),"text",s,"thread",thread,"reply",reply,"nonce",UUID.randomUUID().toString()));
    }
    void votes(String id,Runnable back){
        call("votes",data->{
            Page p=new Page("Реакции").add("‹   Назад",back);
            for(int i=0;i<count(data);i++){
                String emoji=data.getProperty(i+".emoji");boolean mine=data.getProperty(i+".mine").equals("1");
                p.add((mine?"✓  ":"")+emoji+"   "+data.getProperty(i+".total"),()->call("react",r->votes(id,back),"msg",id,"emoji",emoji,"add",mine?"0":"1"));
            }
            p.add("+ Эмодзи",()->ui.input("Один эмодзи Unicode","👍",s->call("react",r->votes(id,back),"msg",id,"emoji",s,"add","1")));
            render.accept(p);
        },"msg",id);
    }
}
