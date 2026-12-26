package ru.astronika.photon;

import java.time.*;
import java.util.*;

public final class Editorial {
    final Workspace w;
    public Editorial(Workspace w){this.w=w;}
    public String draft(String c,String headline,String text){
        String id=w.create("drafts."+c,headline.isEmpty()?"Без заголовка":headline);
        w.set("dest."+id,c);w.set("body."+id,text);w.set("stage."+id,"Черновик");
        w.set("zone."+id,ZoneId.systemDefault().getId());return id;
    }
    public boolean editable(String id){
        return w.get("stage."+id).equals("Черновик")&&w.d.writable(w.get("dest."+id));
    }
    public boolean canAttach(String id,int count){
        return editable(id)&&count>0&&w.list("files."+id).size()+count<=30;
    }
    public void attach(String id,String name,String path,String type){
        if(!canAttach(id,1)||name.trim().isEmpty()||!path.matches("[0-9a-f-]{36}[.]bin"))
            throw new IllegalArgumentException("Проверьте черновик и вложение");
        String f=w.create("files."+id,name);w.set("file."+f,path);w.set("kind."+f,type);
        if(w.list("files."+id).size()==1)w.set("media."+id,type);
    }
    public void detach(String id,String file){
        if(!editable(id)||!w.list("files."+id).contains(file))throw new IllegalArgumentException("Недоступно");
        w.remove("files."+id,file);w.releaseFile(file);
        List<String> files=w.list("files."+id);
        w.set("media."+id,files.isEmpty()?"":w.get("kind."+files.get(0)));
    }
    public String suggest(String c,String text){
        if(!w.d.visible(c)||!w.get("type."+c).equals("Канал")||w.flag("noSuggestions."+c)||text.trim().isEmpty())
            throw new IllegalArgumentException("Приём предложений недоступен");
        String id=w.create("suggestions."+c,text);w.set("status."+id,"Новое");
        w.set("time."+id,""+System.currentTimeMillis());return id;
    }
    public String review(String c,String id,boolean accept){
        if(!w.d.writable(c)||!w.list("suggestions."+c).contains(id)||!w.get("status."+id).equals("Новое"))
            throw new IllegalArgumentException("Предложение уже рассмотрено или нет доступа");
        String result=accept?draft(c,"",w.title(id)):"";
        w.set("status."+id,accept?"В черновиках":"Отклонено");w.set("proposalDraft."+id,result);
        log(c,"Предложение · "+w.get("status."+id));return result;
    }
    public Map<String,List<String>> series(String c){
        Map<String,List<String>> index=new LinkedHashMap<>();
        if(w.d.visible(c))for(String m:w.list("history."+c)){
            String title=w.get("series."+m);
            if(!title.isEmpty()&&w.d.accessible(m))index.computeIfAbsent(title,key->new ArrayList<>()).add(m);
        }
        return index;
    }
    public void correct(String id,String text){
        String m=w.get("published."+id);
        if(!w.d.writable(w.get("dest."+id))||!w.d.accessible(m))throw new IllegalArgumentException("Публикация недоступна");
        if(w.title(m).equals(text))return;
        w.d.edit(m,text);w.set("stage."+id,"Исправлено");log(w.get("dest."+id),w.title(id)+" · Исправлено");
    }
    public void stage(String id,String next){
        String current=w.get("stage."+id);
        if(next.equals(current))return;
        if(!w.d.writable(w.get("dest."+id)))throw new IllegalArgumentException("Нет доступа");
        boolean allowed=switch(next){
            case "На согласовании" -> current.equals("Черновик");
            case "Одобрено" -> current.equals("На согласовании");
            case "В расписании","Опубликовано" -> current.equals("Одобрено")||current.equals("Черновик")&&!w.flag("approval."+w.get("dest."+id))
                ||next.equals("Опубликовано")&&current.equals("В расписании");
            case "Черновик" -> w.get("published."+id).isEmpty()&&!current.isEmpty();
            case "Снято" -> current.equals("Опубликовано")||current.equals("Исправлено");
            default -> false;
        };
        if(!allowed)throw new IllegalArgumentException("Проверьте этап согласования");
        if(next.equals("В расписании")||next.equals("Опубликовано")){
            if(w.get("body."+id).trim().isEmpty())throw new IllegalArgumentException("Введите текст");
            if(next.equals("В расписании")){
                long when=instant(w.get("when."+id),w.get("zone."+id));
                if(when<=System.currentTimeMillis())throw new IllegalArgumentException("Укажите будущее время");
                w.set("due."+id,""+when);w.add("scheduled",id);
            }
        }
        if(!next.equals("В расписании"))w.remove("scheduled",id);
        if(next.equals("Снято"))w.delete(w.get("published."+id));
        w.set("stage."+id,next);log(w.get("dest."+id),w.title(id)+" · "+next);
    }
    public static long instant(String time,String zone){
        LocalDateTime t=LocalDateTime.parse(time.trim().replace(' ','T'));
        ZoneId z=ZoneId.of(zone);
        if(z.getRules().getValidOffsets(t).size()!=1)throw new IllegalArgumentException("Время отсутствует или неоднозначно при переводе часов");
        return t.atZone(z).toInstant().toEpochMilli();
    }
    public void log(String c,String what){
        String event=w.create("journal."+c,w.get("name")+" · "+what);
        w.set("time."+event,""+System.currentTimeMillis());
    }
    public String publish(String id){
        String published=w.get("published."+id);
        if(!published.isEmpty())return published;
        String c=w.get("dest."+id);
        if(!w.d.writable(c))throw new IllegalArgumentException("Нет доступа к публикации");
        stage(id,"Опубликовано");
        String m=w.append(c,"Я",w.get("body."+id),false);
        if(!w.title(id).equals("Без заголовка"))w.set("heading."+m,w.title(id));
        for(String k:new String[]{"silent.","series.","alt.","signature.","files.","media.","reply.","quote."})w.set(k+m,w.get(k+id));
        w.set("files."+id,"");w.set("published."+id,m);return m;
    }
    public int tick(long now){
        int count=0;
        for(String id:w.list("scheduled"))if(w.number("due."+id)<=now&&w.d.writable(w.get("dest."+id))){
            publish(id);count++;
        }
        return count;
    }
    public String csv(String c){
        StringBuilder out=new StringBuilder("id,date,reactions,comments\r\n");
        for(String m:w.list("history."+c))if(w.d.accessible(m)){
            int reactions=0;
            for(String key:w.reactions(m))reactions+=w.actors(m,key).size();
            out.append(m).append(',').append(w.time(m,"yyyy-MM-dd HH:mm")).append(',').append(reactions).append(',')
                .append(w.list("history."+w.get("thread."+m)).size()).append("\r\n");
        }
        return out.toString();
    }
}
