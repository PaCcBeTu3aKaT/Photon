package ru.astronika.photon;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;

public final class Emoji {
    private static final String[] GROUPS = {"", "Смайлы и эмоции", "Люди и жесты", "",
        "Животные и природа", "Еда", "Путешествия", "Спорт и игры", "Предметы", "Символы", "Флаги"};
    public static final List<String> categories = Arrays.asList("Все","Мои",GROUPS[1],GROUPS[2],
        GROUPS[4],GROUPS[5],GROUPS[6],GROUPS[7],GROUPS[8],GROUPS[9],GROUPS[10]);
    private static final Map<String,Integer> indices = new LinkedHashMap<>();
    private static final Map<String,String> labels = new HashMap<>();
    static {
        try (BufferedReader in = new BufferedReader(new InputStreamReader(
                Emoji.class.getResourceAsStream("/emoji.tsv"), StandardCharsets.UTF_8))) {
            for (String line; (line=in.readLine())!=null;) {
                String[] fields=line.split("\t");
                indices.put(fields[0], indices.size());
                labels.put(fields[0], GROUPS[Integer.parseInt(fields[1])]+" · "+fields[2]);
            }
        } catch (IOException e) { throw new UncheckedIOException(e); }
        String[] aliases={"👍 лайк класс палец вверх","👎 дизлайк палец вниз","😭 слёзы плачу","💯 сто",
            "🗿 моаи","🤣 смех","😂 смех слёзы","😢 грусть","🥲 слеза","😡 злость","🥰 любовь",
            "😎 круто","🔥 огонь","🎉 праздник","⚡ молния","👏 аплодисменты","🤔 думаю","🙏 спасибо",
            "🐱 кот","🐶 собака","☃️ снеговик","🚀 ракета","🇷🇺 россия","👋 привет"};
        for(String a:aliases){
            String key=a.substring(0,a.indexOf(' '));
            labels.put(key,labels.get(key)+" "+a);
        }
    }
    public static int index(String emoji){return indices.getOrDefault(emoji,-1);}
    public static boolean custom(String emoji){return emoji.startsWith("custom-");}
    public static String label(Workspace w,String emoji){
        return custom(emoji)?w.title(emoji):labels.getOrDefault(emoji,emoji);
    }
    public static List<String> find(Workspace w,String group,String text){
        String q=text.trim().toLowerCase(Locale.ROOT);
        if(q.startsWith("серд"))q="heart";
        List<String> result=new ArrayList<>();
        if(group.equals("Мои")||group.equals("Все"))
            for(String key:w.list("custom"))if(w.title(key).toLowerCase(Locale.ROOT).contains(q))result.add(key);
        if(!group.equals("Мои"))for(String key:indices.keySet()){
            String name=labels.get(key);
            if((group.equals("Все")||name.startsWith(group)) &&
                    (q.isEmpty()||key.contains(q)||name.toLowerCase(Locale.ROOT).contains(q)))result.add(key);
        }
        return result;
    }
}
