package ru.astronika.photon;

import java.io.*;
import java.util.*;
import java.text.SimpleDateFormat;

/** Platform-neutral local model. Storage and UI belong to the client. */
public final class Workspace {
    public final Discussions d=new Discussions(this);
    public String account(){return account;}
    public long number(String k){try{return Long.parseLong(get(k));}catch(NumberFormatException e){return 0;}}
    public String value(String k,String fallback){return get(k).isEmpty()?fallback:get(k);}
    public void username(String name){
        name=name.replaceFirst("^@","");
        if(!name.matches("[a-zA-Z][a-zA-Z0-9_]{2,31}"))throw new IllegalArgumentException("Адрес от 3 до 32 символов, латиница, цифры и _");
        for(String id:accounts())if(!id.equals(account)&&name.equalsIgnoreCase(data.getProperty(id+".user")))throw new IllegalArgumentException("Адрес занят");
        set("user",name);
    }
    public void first(String list,String id,int limit){
        List<String> items=list(list);items.remove(id);items.add(0,id);
        set(list,String.join(",",items.subList(0,Math.min(items.size(),limit))));
    }
    public interface Store { byte[] read() throws Exception; void write(byte[] snapshot) throws Exception; }
    private final Properties data;
    private String account="g";
    private Workspace(Properties frozen, String active){data=frozen;account=active;}
    public Workspace snapshotForSearch(){return new Workspace(copyState(),account);}
    public Workspace(byte[] state) throws IOException {
        data=new Properties();
        if(state!=null) {
            data.load(new ByteArrayInputStream(state));
            if(!"1".equals(data.getProperty("format"))) throw new IOException("Неизвестный формат данных");
            account=data.getProperty("current","g");
        } else {
            data.setProperty("format","1");
            data.setProperty("accounts","g,m");
            seed("Максим","max","m");
            seed("Георгий","georgiy","g");
        }
    }
    Properties copyState() {return (Properties)data.clone();}
    public byte[] snapshot() {return encode(copyState());}
    static byte[] encode(Properties data) {
        ByteArrayOutputStream out=new ByteArrayOutputStream();
        try {data.store(out,null);} catch(IOException ex){throw new IllegalStateException(ex);}
        return out.toByteArray();
    }
    public String get(String key){return data.getProperty(account+"."+key,"");}
    public void set(String key,String value){data.setProperty(account+"."+key,value);}
    public boolean flag(String key){return "1".equals(get(key));}
    public void toggle(String key){set(key,flag(key)?"":"1");}
    private static String id(){return UUID.randomUUID().toString();}
    private static List<String> split(String s){return s.isEmpty()?new ArrayList<>():new ArrayList<>(Arrays.asList(s.split(",")));}
    public List<String> list(String key){return split(get(key));}
    public void add(String key,String item){
        if(item.isEmpty()||item.contains(","))throw new IllegalArgumentException("Неверный идентификатор");
        List<String> l=list(key);if(!l.contains(item)){l.add(item);set(key,String.join(",",l));}
    }
    public void remove(String key,String item){List<String> l=list(key);l.remove(item);set(key,String.join(",",l));}
    public void flip(String key,String item){if(list(key).contains(item))remove(key,item);else add(key,item);}
    public void move(String key,String item,String before){
        List<String> l=list(key);
        if(!item.equals(before)&&l.contains(before)&&l.remove(item)){l.add(l.indexOf(before),item);set(key,String.join(",",l));}
    }
    public String title(String id){return get("title."+id);}
    public String create(String key,String name){String i=id();set("title."+i,name.trim());add(key,i);return i;}
    public String chat(String name,String kind){String i=create("chats",name);set("type."+i,kind);return i;}
    public String send(String chat,String author,String text){
        return append(chat,author,text,author.equals("Я"));
    }
    public String forward(String message,String destination){
        String source=get("origin."+message);
        if(source.isEmpty()||!list("history."+source).contains(message)||!d.accessible(message)||!d.writable(destination)||flag("noCopy."+d.root(source)))
            throw new IllegalArgumentException("Сообщение или чат недоступны");
        String copy=append(destination,"Я",title(message),false);
        for(String k:new String[]{"audio.","circle.","files.","media.","alt.","video.","heading.","inline.","options.","pollClosed.","contact."})set(k+copy,get(k+message));
        return copy;
    }
    /** Validate the entire recipient/message selection before appending anything.
     * Forwarded messages and the comment never consume a recipient's unsent draft or reply. */
    public List<String> forwardMany(List<String> messages,List<String> destinations,String comment,boolean hideAuthor){
        List<String> sources=new ArrayList<>(new LinkedHashSet<>(messages));
        List<String> targets=new ArrayList<>(new LinkedHashSet<>(destinations));
        if(sources.isEmpty()||targets.isEmpty())throw new IllegalArgumentException("Выберите сообщения и получателей");
        for(String m:sources){
            String c=get("origin."+m);
            if(!d.accessible(m)||!list("history."+c).contains(m)||flag("noCopy."+d.root(c))||title(m).isBlank())
                throw new IllegalArgumentException("Пересылка одного из сообщений запрещена");
        }
        for(String c:targets)if(!d.writable(c))throw new IllegalArgumentException("Получатель недоступен");
        sources.sort(d.byTime());
        List<String> result=new ArrayList<>();
        for(String destination:targets){
            for(String m:sources){
                String copy=forward(m,destination);
                if(!hideAuthor)set("forwarded."+copy,value("forwarded."+m,get("author."+m)));
                result.add(copy);
            }
            if(!comment.isBlank())result.add(append(destination,"Я",comment.trim(),false));
        }
        return result;
    }
    /** Local profile storage has no remote participants. A global intent is permitted
     * only for the author's messages; the live service enforces its own authorization. */
    public boolean canDeleteEverywhere(String message){
        return d.accessible(message)&&get("author."+message).equals("Я");
    }
    public void deleteMessages(List<String> ids,boolean everywhere){
        for(String id:ids)if(!d.accessible(id)||everywhere&&!canDeleteEverywhere(id))
            throw new IllegalArgumentException("Нет права удалить выбранное сообщение у всех");
        for(String id:new LinkedHashSet<>(ids))delete(id);
    }
    String append(String chat,String author,String text,boolean consumeDraft){
        if(text.trim().isEmpty())throw new IllegalArgumentException("Пустое сообщение");
        String i=create("history."+chat,text);
        set("author."+i,author);set("origin."+i,chat);
        set("time."+i,String.valueOf(System.currentTimeMillis()));
        if(consumeDraft){
            set("reply."+i,get("reply."+chat));set("quote."+i,get("quote."+chat));set("quote."+chat,"");set("reply."+chat,"");set("draft."+chat,"");
        }
        if(!author.equals("Я"))d.received(chat,i);
        if(!d.parent(chat).isEmpty()&&author.equals("Я"))set("sub."+chat,"1");
        if(chat.equals("saved"))d.mark(i,true);
        return i;
    }
    public String time(String item,String pattern){
        String t=get("time."+item);
        return t.isEmpty()?"":new SimpleDateFormat(pattern,Locale.ROOT).format(new Date(Long.parseLong(t)));
    }
    public List<String> quick(){
        List<String> list=list("quickEmoji");
        return list.isEmpty()?new ArrayList<>(Arrays.asList("👍","❤️","😂","🔥","😢","👎")):list;
    }
    public void favorite(String key){
        List<String> keys=quick();
        keys.remove(key);keys.add(0,key);
        set("quickEmoji",String.join(",",keys.subList(0,Math.min(keys.size(),6))));
    }
    public String customEmoji(String name){
        String key="custom-"+id();
        set("title."+key,name);add("custom",key);return key;
    }
    public List<String> reactions(String msg){
        List<String> result=list("reactions."+msg);
        if(flag("heart."+msg)&&!result.contains("❤️"))result.add("❤️");
        if(flag("popular"))result.sort(Comparator.comparingInt(key->-actors(msg,key).size()));
        return result;
    }
    public List<String> actors(String msg,String key){
        List<String> result=list("actors."+msg+"."+key);
        if(key.equals("❤️")&&flag("heart."+msg)&&!result.contains("Я"))result.add("Я");
        return result;
    }
    public void react(String msg,String key){
        reaction(msg,key,!actors(msg,key).contains("Я"));
    }
    public void reaction(String msg,String key,boolean added){
        if(!d.accessible(msg)||(!list("custom").contains(key)&&Emoji.index(key)<0))
            throw new IllegalArgumentException("Недоступная реакция");
        if(actors(msg,key).contains("Я")==added)return;
        String policy=get("reactionPolicy."+d.root(get("origin."+msg)));
        if(added&&(policy.equals("Отключены")||policy.equals("Unicode")&&Emoji.custom(key)||policy.equals("Быстрые")&&!quick().contains(key)))
            throw new IllegalArgumentException("Реакция не разрешена правилами");
        if(added)Emoji.used(this,key);
        String k="actors."+msg+"."+key;
        if(key.equals("❤️")&&flag("heart."+msg)){
            add(k,"Я");set("heart."+msg,"");
        }
        flip(k,"Я");
        if(list(k).isEmpty())remove("reactions."+msg,key);else add("reactions."+msg,key);
    }
    public List<String> pins(String c){
        List<String> ids=list("pins."+c);
        String old=get("pinned."+c);
        if(!old.isEmpty()&&!ids.contains(old))ids.add(0,old);
        ids.removeIf(m->!get("origin."+m).equals(c)||!d.accessible(m));
        return ids;
    }
    public void pin(String msg){
        if(!d.accessible(msg))return;
        String c=get("origin."+msg); List<String> ids=pins(c);
        if(!ids.remove(msg))ids.add(0,msg);
        set("pins."+c,String.join(",",ids));set("pinned."+c,ids.isEmpty()?"":ids.get(0));
        set("pinIndex."+c,"0");
    }
    public void clearChat(String chat){
        for(String id:list("history."+chat))delete(id);
        set("reply."+chat,"");
    }
    public void removeChat(String chat){
        clearChat(chat);
        for(String tab:list("tabs"))remove("group."+tab,chat);
        remove("short",chat);remove("chats",chat);
        if(chat.equals(get("current")))set("current","");
        for(String k:new String[]{"title","type","draft","folder","quiet","handle","bio","blocked","wall","arch"})
            set(k+"."+chat,"");
    }
    public List<String> section(String c,String section){
        List<String> out=new ArrayList<>();
        if(!d.visible(c))return out;
        for(String id:list("history."+c)){
            String t=title(id).toLowerCase(Locale.ROOT);
            boolean match=switch(section){
                case "Ссылки" -> t.contains("https://")||t.contains("http://");
                case "Файлы" -> !get("files."+id).isEmpty()||t.contains("[файл ·");
                case "Сохранено" -> list("saved").contains(id);
                case "Фото","Видео","Аудио","GIF","Стикеры" -> get("media."+id).equals(section);
                case "Голосовые" -> !get("audio."+id).isEmpty();
                case "Кружочки" -> flag("circle."+id);
                default -> false;
            };
            if(match)out.add(id);
        }
        return out;
    }
    private java.util.function.Consumer<String> removeAudio = key -> {};
    public void onUnusedAudio(java.util.function.Consumer<String> remove){removeAudio=remove;}
    void releaseFile(String id){
        if(id.isEmpty()||list("library.Стикеры").contains(id)||list("library.GIF").contains(id))return;
        for(String key:data.stringPropertyNames())if(key.startsWith(account+".files.")&&split(data.getProperty(key)).contains(id))return;
        for(String key:new String[]{"file.","kind.","title.","keywords."})data.remove(account+"."+key+id);
    }
    public void delete(String i){
        List<String> files=list("files."+i);
        String audio=get("audio."+i);
        String chat=get("origin."+i);
        if(pins(chat).contains(i))pin(i);
        remove("inbox",i);remove("mentions."+chat,i);remove("unread."+chat,i);
        String thread=get("thread."+i);
        if(!thread.isEmpty())set("title."+thread,"Обсуждение удалённого сообщения");
        for(String version:list("versions."+i))set("title."+version,"");
        for(String k:new String[]{"quote","versions","files","note","heading","video","media","alt","transcript","inline","options","vote","pollClosed","contact"})set(k+"."+i,"");
        for(String file:files)releaseFile(file);
        for(String key:data.stringPropertyNames())if(key.startsWith(account+".reply.")&&data.getProperty(key).equals(i)){
            String target=key.substring((account+".reply.").length());
            set("quote."+target,"");
            if(target.equals(chat))set("reply."+target,"");
        }
        for(String key:reactions(i))data.remove(account+".actors."+i+"."+key);
        data.remove(account+".reactions."+i);
        remove("history."+get("origin."+i),i);remove("saved",i);
        for(String k:new String[]{"title","author","origin","reply","time","tags","heart","pin","audio","circle","forwarded"})set(k+"."+i,"");
        if(!audio.isEmpty()&&!data.containsValue(audio))removeAudio.accept(audio);
    }
    public List<String> messages(String chat,String filter,String tag){
        List<String> out=new ArrayList<>();
        if(d.feed(chat))out=d.posts(chat);
        else if(chat.equals("saved"))out=d.saved();
        else if(d.visible(chat))out=list("history."+chat);
        if(get("discussionOrder."+chat).equals("Новые"))Collections.reverse(out);
        if(get("discussionOrder."+chat).equals("Популярные"))out.sort(Comparator.comparingInt(m->{
            int n=0;for(String k:reactions(m))n+=actors(m,k).size();return -n;
        }));
        String q=filter.trim().toLowerCase(Locale.ROOT);
        if(q.isEmpty()&&tag.isEmpty())return out;
        Search search;
        try{search=new Search(this,q,java.time.ZoneId.systemDefault());}
        catch(java.time.DateTimeException partial){return new ArrayList<>();}
        out.removeIf(i->(!tag.isEmpty()&&!list("tags."+i).contains(tag))||!search.matches(i));
        return out;
    }
    public List<String> chats(String tab,boolean archive,String query){
        List<String> result=list("chats");
        result.removeIf(c->flag("arch."+c)!=archive||!d.visible(c)||!d.matches(tab,c)||
            !(Search.norm(title(c)+" "+get("handle."+c)).contains(Search.norm(query))||!messages(c,query,"").isEmpty()));
        d.sort(result,tab);return result;
    }
    public String last(String c){List<String> l=list("history."+c);return l.isEmpty()?"":l.get(l.size()-1);}
    public List<String> accounts(){return split(data.getProperty("accounts"));}
    public int unread(String id){
        if(!accounts().contains(id))return 0;
        int n=0;
        for(String key:data.stringPropertyNames())if(key.startsWith(id+".unread.")&&!data.getProperty(key).isEmpty()){
            String chat=key.substring((id+".unread.").length());
            if(!"1".equals(data.getProperty(id+".quiet."+chat))&&!"1".equals(data.getProperty(id+".revoked."+chat)))n+=split(data.getProperty(key)).size();
        }
        return n;
    }
    public String accountName(String id){return data.getProperty(id+".name");}
    public void switchTo(String id){if(accounts().contains(id)){account=id;data.setProperty("current",id);}}
    public void newAccount(String name){String i=id();data.setProperty("accounts",data.getProperty("accounts")+","+i);switchTo(i);set("name",name);set("user","user_"+i.substring(0,6));}
    public String server(String name){
        String s=create("servers",name);
        for(String n:new String[]{"Общий","Объявления","Предложения"}){
            String room=create("rooms."+s,n);
            set("type."+room,n.equals("Предложения")?"Форум":n.equals("Общий")?"Текстовая":n);
        }
        return s;
    }
    private void seed(String name,String handle,String key){
        account=key;set("name",name);set("user",handle);set("status","В сети");set("bio","Разработка приложений · Астроника");
        String friends=create("tabs","Друзья"),study=create("tabs","Учёба"),projects=create("folders","Проекты");
        String a=chat("Александр","Контакт");add("group."+friends,a);set("current",a);
        send(a,"Александр","Привет! Ты уже придумал, куда убрать список серверов?");
        send(a,"Я","Слева будет одна кнопка. Нажимаешь — раскрывается список.");
        String msg=send(a,"Александр","А если я хочу держать под рукой только один сервер?");
        send(a,"Я","Его можно закрепить отдельно. Остальные останутся в папке.");
        String last=send(a,"Александр","Отлично. Тогда закреплю Астронику.");set("handle."+a,"@alexander");set("bio."+a,"Разрабатываю приложения для ПК.");
        react(last,"❤️");add("reactions."+msg,"👍");add("actors."+msg+".👍","Александр");
        set("reply."+list("history."+a).get(3),msg);
        String b=chat(key.equals("m")?"Георгий":"Максим","Контакт");add("group."+friends,b);send(b,title(b),"Встречаемся после пар?");
        String c=chat("Группа колледжа","Группа");add("group."+study,c);send(c,"Катя","Завтра первая пара в 9:00");
        for(String n:new String[]{"Фотон","Орбита"}){String x=chat(n,"Группа");set("folder."+x,projects);send(x,"Никита",n.equals("Фотон")?"Макеты навигации готовы":"Проверил обновление на ноутбуке");}
        String f=chat("Астроника","Канал"),g=chat("Лаборатория","Канал");
        String m=send(f,"Редакция","Фотон получит единое ядро для настольного и мобильного клиентов.");
        send(g,"Редакция","В пятницу в лаборатории покажут работу оптической скамьи.");
        send(f,"Редакция","Открываем обсуждение интерфейса. Какие папки вы закрепили бы слева?");
        add("saved",m);add("saved",last);add("tags."+m,create("tags","Разработка"));create("tags","Учёба");
        String old=chat("Летняя практика","Группа");toggle("arch."+old);send(old,"Анна","Спасибо всем за участие!");
        String s=server("Астроника");send(list("rooms."+s).get(0),"Максим","Предлагаю обсудить обе версии на созвоне.");
        for(String chat:list("chats"))d.read(chat);
        String sf=create("serverFolders","Учёба");set("sf."+server("Колледж"),sf);server("Друзья");
    }
}
