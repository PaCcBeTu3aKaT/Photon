package ru.astronika.photon;

import java.io.IOException;
import java.util.*;
import java.util.concurrent.*;
import java.util.function.*;
import static ru.astronika.photon.Pages.Page;

/** Live views are intentionally separate from the local example conversations.
 * No server content is cached in the offline mock. Results expire on navigation. */
public final class NetworkPages {
    private final Pages.Host ui;
    private final Executor worker,main;
    private final Consumer<Page> render;
    private final Consumer<Consumer<String>> prompt;
    private CommunityClient client;
    private int generation;
    private String space="",room="",actor="",title="",roomTitle="";
    public NetworkPages(Pages.Host ui,Executor worker,Executor main,Consumer<Page> render,Consumer<Consumer<String>> prompt){
        this.ui=ui;this.worker=worker;this.main=main;this.render=render;this.prompt=prompt;
    }
    public void disconnect(){generation++;client=null;space=room=actor=title=roomTitle="";}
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
        ArrayList<String> parameters=new ArrayList<>(Arrays.asList("space",space,"room",room));
        Collections.addAll(parameters,fields);
        render.accept(new Page("Сетевой режим").note("Загрузка…").add("Отключиться",this::logout));
        worker.execute(()->{
            try{
                Properties response=session.call(verb,parameters.toArray(new String[0]));
                main.execute(()->{if(ticket==generation)done.accept(response);});
            }catch(IOException ex){
                main.execute(()->{
                    if(ticket!=generation)return;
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
                p.add("#   "+name,()->{room=id;roomTitle=name;timeline("history","0","","0");});
            }
            p.add("Участники",()->members(0));
            if("true".equals(data.getProperty("invite")))p.add("Пригласить",()->call("invite",r->{
                String token=r.getProperty("invite"),link="photon://invite/"+token;
                render.accept(new Page("Однократное приглашение").note("Действует 1 час").add("Копировать",()->ui.copy(link))
                    .add("QR",()->ui.qr(link)).add("Отозвать",()->call("revoke",x->rooms(),"invite",token)).add("Назад",this::rooms));
            }));
            if("true".equals(data.getProperty("owner"))){
                p.add("+ Текстовая комната",()->ui.input("Название","",name->call("addRoom",r->rooms(),"title",name,"kind","text")));
                p.add("Журнал",()->call("audit",r->{
                    Page events=new Page("Журнал").add("‹   Назад",this::rooms);
                    for(int i=0;i<count(r);i++)events.note("@"+r.getProperty(i+".actor")+" · "+r.getProperty(i+".command")+" "+r.getProperty(i+".target"));
                    render.accept(events);
                }));
            }
            render.accept(p);
        });
    }
    void members(int offset){
        call("members",r->{
            Page p=new Page("Участники").add("‹   Сервер",this::rooms);
            for(int i=0;i<count(r);i++){
                String user=r.getProperty(i+".actor"),state=r.getProperty(i+".state");
                if(user.equals(actor)||!"true".equals(r.getProperty("moderator")))p.note("@"+user);
                else p.add("@"+user+"   ·   "+state,()->{
                    Page card=new Page("@"+user).add("‹   Участники",()->members(offset));
                    if(state.equals("pending"))card.add("Принять",()->call("approve",x->members(offset),"target",user));
                    if(state.equals("banned"))card.add("Разбанить",()->call("unban",x->members(offset),"target",user));
                    if(state.equals("active")){
                        card.add("Ограничить на минуту",()->call("timeout",x->members(offset),"target",user));
                        card.add("Заблокировать",()->ui.confirm("Отозвать доступ @"+user+" к серверу?",()->call("ban",x->members(offset),"target",user)));
                    }
                    render.accept(card);
                });
            }
            if(offset>0)p.add("Назад",()->members(offset-50));if(count(r)==50)p.add("Далее",()->members(offset+50));
            render.accept(p);
        },"offset",""+offset);
    }
    void timeline(String verb,String thread,String query,String after){
        call(verb,r->{
            Runnable refresh=()->timeline(verb,thread,query,after);
            Page p=new Page(thread.equals("0")?roomTitle:"Обсуждение");
            p.add("‹   "+(thread.equals("0")&&verb.equals("history")?"Комнаты":"Основная лента"),
                thread.equals("0")&&verb.equals("history")?this::rooms:()->timeline("history","0","","0"));
            p.add("Обновить",refresh);
            boolean write="true".equals(r.getProperty("writable"));
            if(write)p.add("+ Написать",()->compose(thread,"0",refresh));
            if(thread.equals("0")){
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
                    if(user.equals(actor)&&write)msg.add("Изменить",()->ui.input("Текст",body,s->call("edit",x->refresh.run(),"msg",id,"text",s)));
                    if(user.equals(actor)||Boolean.parseBoolean(r.getProperty("moderator")))msg.add("Удалить",()->ui.confirm("Удалить сообщение у всех?",()->call("delete",x->refresh.run(),"msg",id)));
                    render.accept(msg);
                });
            }
            if(!after.equals("0"))p.add("К началу",()->timeline(verb,thread,query,"0"));
            if(count(r)==40)p.add("Далее",()->timeline(verb,thread,query,r.getProperty("39.seq")));
            render.accept(p);
        },"thread",thread,"query",query,"after",after);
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
