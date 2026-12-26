package ru.astronika.photon;

import java.io.*;
import java.util.*;
import java.text.SimpleDateFormat;

/** Platform-neutral local model. Storage and UI belong to the client. */
public final class Workspace {
    public interface Store { byte[] read() throws Exception; void write(byte[] snapshot) throws Exception; }
    private final Properties data = new Properties();
    private String account="g";
    public Workspace(byte[] state) throws IOException {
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
        if(source.isEmpty()||!list("history."+source).contains(message)||!list("chats").contains(destination))
            throw new IllegalArgumentException("Сообщение или чат недоступны");
        String copy=append(destination,"Я",title(message),false);
        for(String k:new String[]{"audio.","circle."})set(k+copy,get(k+message));
        return copy;
    }
    private String append(String chat,String author,String text,boolean consumeDraft){
        if(text.trim().isEmpty())throw new IllegalArgumentException("Пустое сообщение");
        String i=create("history."+chat,text);
        set("author."+i,author);set("origin."+i,chat);
        set("time."+i,String.valueOf(System.currentTimeMillis()));
        if(consumeDraft){
            set("reply."+i,get("reply."+chat));set("reply."+chat,"");set("draft."+chat,"");
        }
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
        return result;
    }
    public List<String> actors(String msg,String key){
        List<String> result=list("actors."+msg+"."+key);
        if(key.equals("❤️")&&flag("heart."+msg)&&!result.contains("Я"))result.add("Я");
        return result;
    }
    public void react(String msg,String key){
        if(get("origin."+msg).isEmpty()||(!list("custom").contains(key)&&Emoji.index(key)<0))
            throw new IllegalArgumentException("Недоступная реакция");
        String k="actors."+msg+"."+key;
        if(key.equals("❤️")&&flag("heart."+msg)){
            add(k,"Я");set("heart."+msg,"");
        }
        flip(k,"Я");
        if(list(k).isEmpty())remove("reactions."+msg,key);else add("reactions."+msg,key);
    }
    public void pin(String msg){
        String k="pinned."+get("origin."+msg);
        set(k,get(k).equals(msg)?"":msg);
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
        for(String id:list("history."+c)){
            String t=title(id).toLowerCase(Locale.ROOT);
            boolean match=switch(section){
                case "Ссылки" -> t.contains("https://")||t.contains("http://");
                case "Файлы" -> t.contains("[файл ·");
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
    public void delete(String i){
        String audio=get("audio."+i);
        String chat=get("origin."+i);
        if(get("pinned."+chat).equals(i))set("pinned."+chat,"");
        if(get("reply."+chat).equals(i))set("reply."+chat,"");
        for(String key:reactions(i))data.remove(account+".actors."+i+"."+key);
        data.remove(account+".reactions."+i);
        remove("history."+get("origin."+i),i);remove("saved",i);
        for(String k:new String[]{"title","author","origin","reply","time","tags","heart","pin","audio","circle"})set(k+"."+i,"");
        if(!audio.isEmpty()&&!data.containsValue(audio))removeAudio.accept(audio);
    }
    public List<String> messages(String chat,String filter,String tag){
        List<String> out=new ArrayList<>();
        if(chat.equals("feed")){
            for(String c:list("chats")) if(get("type."+c).equals("Канал")&&!flag("exclude."+c))out.addAll(list("history."+c));
            out.sort(Comparator.comparingLong(i->Long.parseLong(get("time."+i))));
        }else out=chat.equals("saved")?list("saved"):list("history."+chat);
        String q=filter.trim().toLowerCase(Locale.ROOT);
        if(q.isEmpty()&&tag.isEmpty())return out;
        out.removeIf(i->(!tag.isEmpty()&&!list("tags."+i).contains(tag))||
            !(title(i)+" "+get("author."+i)+" "+time(i,"dd.MM.yyyy")+" "+title(get("origin."+i))).toLowerCase(Locale.ROOT).contains(q));
        return out;
    }
    public List<String> chats(String tab,boolean archive,String query){
        List<String> result=list("chats");
        result.removeIf(c->flag("arch."+c)!=archive||(!tab.isEmpty()&&!list("group."+tab).contains(c))||
            !(title(c).toLowerCase(Locale.ROOT).contains(query.toLowerCase(Locale.ROOT))||!messages(c,query,"").isEmpty()));
        return result;
    }
    public String last(String c){List<String> l=list("history."+c);return l.isEmpty()?"":l.get(l.size()-1);}
    public List<String> accounts(){return split(data.getProperty("accounts"));}
    public String accountName(String id){return data.getProperty(id+".name");}
    public void switchTo(String id){if(accounts().contains(id)){account=id;data.setProperty("current",id);}}
    public void newAccount(String name){String i=id();data.setProperty("accounts",data.getProperty("accounts")+","+i);switchTo(i);set("name",name);set("user","user_"+i.substring(0,6));}
    public String server(String name){
        String s=create("servers",name);
        for(String n:new String[]{"Общий","Объявления","Предложения"}) create("rooms."+s,n);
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
        String sf=create("serverFolders","Учёба");set("sf."+server("Колледж"),sf);server("Друзья");
    }
}
