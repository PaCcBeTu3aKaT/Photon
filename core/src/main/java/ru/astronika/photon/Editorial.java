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
    public void stage(String id,String next){
        String current=w.get("stage."+id);
        if(next.equals(current))return;
        boolean allowed=switch(next){
            case "На согласовании" -> current.equals("Черновик");
            case "Одобрено" -> current.equals("На согласовании");
            case "В расписании","Опубликовано" -> current.equals("Одобрено")||current.equals("Черновик")&&!w.flag("approval."+w.get("dest."+id))
                ||next.equals("Опубликовано")&&current.equals("В расписании");
            case "Черновик" -> !current.equals("Опубликовано")&&!current.equals("Снято");
            case "Снято" -> current.equals("Опубликовано");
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
        w.set("published."+id,m);return m;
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
