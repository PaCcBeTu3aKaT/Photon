package ru.astronika.photon;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;

public final class Emoji {
    private static final String[] GROUPS = {"", "Смайлы и эмоции", "Люди и жесты", "",
        "Животные и природа", "Еда", "Путешествия", "Спорт и игры", "Предметы", "Символы", "Флаги"};
    public static final List<String> categories = Arrays.asList("Все","Мои","Недавние","Любимые","Частые","Быстрые",GROUPS[1],GROUPS[2],
        GROUPS[4],GROUPS[5],GROUPS[6],GROUPS[7],GROUPS[8],GROUPS[9],GROUPS[10]);
    private static final Map<String,Integer> indices = new LinkedHashMap<>();
    private static final Map<String,String> labels = new HashMap<>();
    private static final Map<String,String> normalized=new HashMap<>();
    static {
        try (BufferedReader in = new BufferedReader(new InputStreamReader(
                Emoji.class.getResourceAsStream("/emoji.tsv"), StandardCharsets.UTF_8))) {
            for (String line; (line=in.readLine())!=null;) {
                String[] fields=line.split("\t");
                indices.put(fields[0], indices.size());
                labels.put(fields[0], GROUPS[Integer.parseInt(fields[1])]+" · "+fields[2]);
            }
        } catch (IOException e) { throw new UncheckedIOException(e); }
        try(var stream=new java.util.zip.GZIPInputStream(Emoji.class.getResourceAsStream("/emoji-ru.tsv.gz"));
            var in=new BufferedReader(new InputStreamReader(stream,StandardCharsets.UTF_8))){
            for(String line;(line=in.readLine())!=null;){
                String[] pair=line.split("\t",2);
                if(indices.containsKey(pair[0]))labels.put(pair[0],labels.get(pair[0])+" · "+pair[1]);
            }
        }catch(IOException ex){throw new UncheckedIOException(ex);}
        String[] aliases={"👍 лайк класс палец вверх","👎 дизлайк палец вниз","😭 слёзы плачу","💯 сто",
            "🗿 моаи","🤣 смех","😂 смех слёзы","😢 грусть","🥲 слеза","😡 злость","🥰 любовь",
            "😎 круто","🔥 огонь","🎉 праздник","⚡ молния","👏 аплодисменты","🤔 думаю","🙏 спасибо",
            "🐱 кот","🐶 собака","☃️ снеговик","🚀 ракета","🇷🇺 россия","👋 привет"};
        for(String a:aliases){
            String key=a.substring(0,a.indexOf(' '));
            labels.put(key,labels.get(key)+" "+a);
        }
        labels.forEach((key,label)->normalized.put(key,Search.norm(label)));
    }
    public static int index(String emoji){return indices.getOrDefault(emoji,-1);}
    public static boolean custom(String emoji){return emoji.startsWith("custom-");}
    public static String label(Workspace w,String emoji){
        return custom(emoji)?w.title(emoji):labels.getOrDefault(emoji,emoji);
    }
    public static String code(Workspace w,String key){
        return custom(key)?":e_"+key.substring(7,15)+":":key;
    }
    public static String resolve(Workspace w,String code){
        for(String key:w.list("custom"))if(code.equals(code(w,key)))return key;
        return "";
    }
    public static void used(Workspace w,String key){
        w.first("recentEmoji",key,48);w.set("freq."+key,""+(w.number("freq."+key)+1));
        w.add("usedEmoji",key);
    }
    public static List<String> variants(String key){
        String base=key.codePoints().filter(n->n<0x1f3fb||n>0x1f3ff)
            .collect(StringBuilder::new,StringBuilder::appendCodePoint,StringBuilder::append).toString();
        List<String> out=new ArrayList<>();
        if(base.isEmpty()||custom(base))return out;
        if(indices.containsKey(base))out.add(base);
        String clean=base.replace("\ufe0f","");
        int split=clean.offsetByCodePoints(0,1);
        for(int i=0;i<5;i++){
            String variant=clean.substring(0,split)+new String(Character.toChars(0x1f3fb+i))+clean.substring(split);
            if(indices.containsKey(variant))out.add(variant);
        }
        return out;
    }
    public static String preferred(Workspace w,String key){
        int n=(int)w.number("tone");if(n==0||custom(key)||key.codePoints().anyMatch(x->x>=0x1f3fb&&x<=0x1f3ff))return key;
        List<String> options=variants(key);return n<options.size()?options.get(n):key;
    }
    public static String layout(String text){
        String ru="йцукенгшщзхъфывапролджэячсмитьбю",en="qwertyuiop[]asdfghjkl;'zxcvbnm,.";
        StringBuilder out=new StringBuilder();
        for(char ch:text.toCharArray()){
            int r=ru.indexOf(ch),e=en.indexOf(ch);out.append(r>=0?en.charAt(r):e>=0?ru.charAt(e):ch);
        }
        return out.toString();
    }
    public static List<String> find(Workspace w,String group,String text){
        String q=Search.norm(text.trim()).replaceFirst("^:","").replaceFirst(":$","").replace('_',' ');
        List<String> result=new ArrayList<>();
        switch(group){
            case "Недавние" -> result.addAll(w.list("recentEmoji"));
            case "Частые" -> {
                result.addAll(w.list("usedEmoji"));result.sort(Comparator.comparingLong(key->-w.number("freq."+key)));
            }
            case "Любимые" -> result.addAll(w.list("likedEmoji"));
            case "Быстрые" -> result.addAll(w.quick());
            default -> {
                if(group.equals("Мои")||group.equals("Все"))result.addAll(w.list("custom"));
                if(!group.equals("Мои"))for(String key:indices.keySet())if(group.equals("Все")||labels.get(key).startsWith(group))result.add(key);
            }
        }
        if(!q.isEmpty()){
            String alt=layout(q);
            result.removeIf(key->{
                String name=custom(key)?Search.norm(label(w,key)):normalized.getOrDefault(key,key);
                return !key.contains(q)&&!name.contains(q)&&!name.contains(alt)&&!code(w,key).replace('_',' ').contains(q);
            });
        }
        return result;
    }
}
