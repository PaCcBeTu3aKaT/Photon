package ru.astronika.photon;

import java.util.*;

public final class Poll {
    public static String create(Workspace w,String c,String lines){
        if(!w.d.writable(c))throw new IllegalArgumentException("Чат закрыт");
        String[] parts=lines.trim().split("\\r?\\n");
        if(parts.length<3||parts[0].trim().isEmpty())throw new IllegalArgumentException("Напишите вопрос и хотя бы два варианта с новой строки");
        Set<String> answers=new LinkedHashSet<>();
        for(int i=1;i<parts.length;i++){
            String item=parts[i].trim();
            if(item.isEmpty()||!answers.add(item))throw new IllegalArgumentException("Варианты должны отличаться и не быть пустыми");
        }
        String id=w.append(c,"Я",parts[0],false);
        for(String answer:answers)w.create("options."+id,answer);
        return id;
    }
    public static void vote(Workspace w,String m,String option){
        if(!w.d.accessible(m)||!w.d.writable(w.get("origin."+m))||w.flag("pollClosed."+m)||!w.list("options."+m).contains(option))
            throw new IllegalArgumentException("Голосование недоступно");
        String old=w.get("vote."+m);
        w.set("vote."+m,option.equals(old)?"":option);
    }
}
