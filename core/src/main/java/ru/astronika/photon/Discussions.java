package ru.astronika.photon;

import java.time.*;
import java.util.*;

/** One ID per message, even when it is projected in a feed, inbox or saved list. */
public final class Discussions {
    final Workspace w;
    public Discussions(Workspace w){this.w=w;}

    public String parent(String c){return w.get("parent."+c);}
    public String root(String c){
        while(!parent(c).isEmpty())c=parent(c);
        return c;
    }
    public String server(String c){
        String room=root(c);
        for(String s:w.list("servers"))if(w.list("rooms."+s).contains(room))return s;
        return "";
    }
    public String path(String c){
        if(c.equals("saved"))return "Избранное";
        if(c.equals("feed"))return "Наука и технологии";
        if(!parent(c).isEmpty())return path(parent(c))+" › "+w.title(c);
        String s=server(c),cat=w.get("category."+c);
        return (s.isEmpty()?"":w.title(s)+" › ")+(cat.isEmpty()?"":w.title(cat)+" › ")+w.title(c);
    }
    public boolean visible(String c){
        if(c.isEmpty()||w.flag("revoked."+c))return false;
        if(!parent(c).isEmpty())return visible(parent(c));
        if(c.equals("saved")||c.equals("feed")||w.list("feeds").contains(c))return true;
        if(w.list("chats").contains(c))return true;
        String s=server(c);
        return !s.isEmpty()&&!w.flag("revoked."+s);
    }
    public boolean accessible(String m){return !m.isEmpty()&&visible(w.get("origin."+m));}
    public boolean writable(String c){
        return visible(c)&&!w.flag("blocked."+root(c))&&!w.flag("locked."+c)&&!w.flag("archived."+c)
            &&!w.flag("requests."+root(c))&&!feed(c);
    }
    public boolean feed(String c){return c.equals("feed")||w.list("feeds").contains(c);}
    public String topic(String c,String name,String kind){
        if(!writable(c)||name.trim().isEmpty())throw new IllegalArgumentException("Чтение без публикации или пустая тема");
        String t=w.create("topics."+c,name);
        w.set("parent."+t,c);w.set("type."+t,kind);w.add("discussions",t);
        w.set("sub."+t,"1");w.set("state."+t,"Открыто");return t;
    }
    public String thread(String m){
        if(!accessible(m))throw new IllegalArgumentException("Источник недоступен");
        String id=w.get("thread."+m);
        if(!id.isEmpty())return id;
        String c=w.get("origin."+m);
        boolean post=w.get("type."+c).equals("Канал");
        id=topic(c,(post?"Комментарии":"Ветка")+" · "+excerpt(Markup.preview(w,w.title(m))),post?"Комментарии":"Ветка");
        w.set("thread."+m,id);w.set("post."+id,m);
        return id;
    }
    public static String excerpt(String text){
        return text.substring(0,text.offsetByCodePoints(0,Math.min(54,text.codePointCount(0,text.length())))).replace('\n',' ');
    }
    /** Folding changes only the view. Siblings and search results keep their IDs. */
    public boolean folded(String m,Set<String> collapsed){
        if(collapsed.isEmpty())return false;
        String c=w.get("origin."+m);
        Set<String> visited=new HashSet<>();
        for(String ref=w.get("reply."+m);!ref.isEmpty()&&visited.add(ref)&&w.get("origin."+ref).equals(c);ref=w.get("reply."+ref))
            if(collapsed.contains(ref))return true;
        return false;
    }
    public void reply(String c,String m,String quote){
        if(!w.get("origin."+m).equals(c)||!accessible(m)||!w.title(m).contains(quote))
            throw new IllegalArgumentException("Проверьте источник цитаты");
        w.set("reply."+c,m);w.set("quote."+c,quote.isEmpty()?excerpt(Markup.preview(w,w.title(m))):quote);
    }
    public String quote(String m){
        String src=w.get("reply."+m);
        if(!accessible(src))return "Сообщение удалено или недоступно";
        String q=w.get("quote."+m);
        return (q.isEmpty()?excerpt(Markup.preview(w,w.title(src))):q)+(w.flag("edited."+src)?" · изменено":"");
    }
    public void edit(String m,String value){
        if(!accessible(m)||!w.get("author."+m).equals("Я")||value.trim().isEmpty())throw new IllegalArgumentException("Нельзя изменить сообщение");
        if(value.equals(w.title(m)))return;
        String version=w.create("versions."+m,w.title(m));
        w.set("time."+version,Long.toString(System.currentTimeMillis()));
        w.set("title."+m,value);w.set("edited."+m,"1");
    }
    public void received(String c,String m){
        if(w.flag("arch."+c)&&("Всегда".equals(w.get("restore"))||
            ("Со звуком".equals(w.get("restore"))&&!w.flag("quiet."+c))))w.set("arch."+c,"");
        w.add("unread."+c,m);
        String ref=w.get("reply."+m);
        boolean answer=w.get("author."+ref).equals("Я");
        boolean mention=java.util.regex.Pattern.compile("(?iu)@"+java.util.regex.Pattern.quote(w.get("user"))+"(?![\\w])").matcher(w.title(m)).find();
        if(mention)w.add("mentions."+c,m);
        if(answer||mention||w.flag("sub."+c)){
            if(answer)w.set("answer."+m,"1");
            if(mention)w.set("mention."+m,"1");
            w.add("inbox",m);
        }
    }
    public List<String> inbox(String kind){
        List<String> ids=w.list("inbox");
        ids.removeIf(m->!accessible(m)||!kind.isEmpty()&&!w.flag(kind+"."+m));
        Collections.reverse(ids);return ids;
    }
    public void read(String c){
        w.set("unread."+c,"");w.set("mentions."+c,"");
        for(String id:w.list("inbox"))if(w.get("origin."+id).equals(c))w.set("seen."+id,"1");
    }
    public List<String> streams(){
        List<String> out=w.list("chats");out.add("saved");
        for(String s:w.list("servers"))out.addAll(w.list("rooms."+s));
        out.addAll(w.list("discussions"));out.removeIf(c->!visible(c));return out;
    }
    public List<String> posts(String feed){
        Set<String> all=new LinkedHashSet<>();
        for(String c:w.list("chats")){
            if(!visible(c)||!w.get("type."+c).equals("Канал"))continue;
            if(feed.equals("feed")?w.flag("exclude."+c):!w.list("sources."+feed).contains(c))continue;
            all.addAll(w.list((w.flag("onlyNew."+feed)?"unread.":"history.")+c));
        }
        List<String> out=new ArrayList<>(all);
        out.sort(byTime());return out;
    }
    public Comparator<String> byTime(){
        return Comparator.comparingLong((String m)->w.number("time."+m)).thenComparing(m->m);
    }
    public void mark(String m,boolean saved){
        if(saved&&accessible(m)){
            if(!w.list("saved").contains(m))w.set("savedAt."+m,""+System.currentTimeMillis());
            w.add("saved",m);
        }else w.remove("saved",m);
    }
    public String copy(String m){
        if(!accessible(m)||w.flag("noCopy."+root(w.get("origin."+m))))throw new IllegalArgumentException("Копирование запрещено");
        String id=w.forward(m,"saved");mark(id,true);
        w.set("source."+id,path(w.get("origin."+m)));return id;
    }
    public void mergeTag(String from,String to){
        if(from.equals(to))return;
        for(String m:w.list("saved"))if(w.list("tags."+m).contains(from)){
            if(!to.isEmpty())w.add("tags."+m,to);
            w.remove("tags."+m,from);
        }
        w.remove("tags",from);w.remove("short",from);w.remove("filterTags",from);
    }
    public List<String> saved(){
        List<String> out=w.list("saved"),tags=w.list("filterTags");
        out.removeIf(m->{
            if(!accessible(m))return true;
            var assigned=w.list("tags."+m);
            if(!tags.isEmpty()&&(w.flag("anyTag")?Collections.disjoint(tags,assigned):!assigned.containsAll(tags)))return true;
            String c=w.get("origin."+m);
            if(!w.get("sourceFilter").isEmpty()&&!w.get("sourceFilter").equals(c))return true;
            return switch(w.get("savedView")){
                case "Мои заметки" -> !c.equals("saved")||!w.get("source."+m).isEmpty();
                case "Ссылки" -> !Search.link(w.title(m));
                case "Файлы" -> w.get("files."+m).isEmpty();
                case "Медиа" -> w.get("audio."+m).isEmpty()&&w.get("media."+m).isEmpty()&&!w.flag("circle."+m);
                default -> false;
            };
        });
        switch(w.get("savedOrder")){
            case "Публикация" -> out.sort(byTime());
            case "Сохранение" -> out.sort(Comparator.comparingLong(m->w.number("savedAt."+m)));
            case "Источник" -> out.sort(Comparator.comparing(m->path(w.get("origin."+m))));
        }
        return out;
    }
    public boolean matches(String tab,String c){
        if(tab.isEmpty())return true;
        if(w.list("excludeTab."+tab).contains(c))return false;
        if(w.list("group."+tab).contains(c))return true;
        String test=w.get("rule."+tab);
        return switch(test){
            case "Важное" -> w.flag("important."+c);
            case "Непрочитанные" -> !w.get("unread."+c).isEmpty();
            case "Упоминания" -> !w.get("mentions."+c).isEmpty();
            case "По названию" -> !w.get("pattern."+tab).isEmpty()&&Search.norm(w.title(c)).contains(Search.norm(w.get("pattern."+tab)));
            default -> !test.isEmpty()&&w.get("type."+c).equals(test);
        };
    }
    public void membership(String tab,String c){
        boolean included=matches(tab,c);
        w.remove("excludeTab."+tab,c);w.remove("group."+tab,c);
        w.add((included?"excludeTab.":"group.")+tab,c);
    }
    public void sort(List<String> chats,String tab){
        switch(w.get("order."+tab)){
            case "Имя" -> chats.sort(Comparator.comparing(w::title,String.CASE_INSENSITIVE_ORDER));
            case "Активность" -> chats.sort(Comparator.comparingLong(c->-w.number("time."+w.last(c))));
            case "Непрочитанные" -> chats.sort(Comparator.comparing(c->w.get("unread."+c).isEmpty()));
        }
        List<String> pins=w.list("top."+tab);
        chats.sort(Comparator.comparingInt(c->pins.contains(c)?pins.indexOf(c):Integer.MAX_VALUE));
    }
}
