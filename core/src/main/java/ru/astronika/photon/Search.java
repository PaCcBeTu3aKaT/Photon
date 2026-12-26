package ru.astronika.photon;

import java.text.Normalizer;
import java.time.*;
import java.util.*;
import java.util.regex.*;

/** Runs against an immutable workspace snapshot on a client worker. */
public final class Search {
    static final Pattern TOKENS=Pattern.compile("(?:[^\\s\"]+|\"[^\"]*\")+");
    static final Pattern LINK=Pattern.compile("https?://\\S+",Pattern.CASE_INSENSITIVE);
    public static boolean link(String s){return LINK.matcher(s).find();}
    public static String norm(String text){
        return Normalizer.normalize(text,Normalizer.Form.NFC).toLowerCase(Locale.ROOT).replace('ё','е');
    }
    private final Workspace w;
    private final Discussions d;
    private final ZoneId zone;
    private final List<String> terms=new ArrayList<>();
    private final Map<String,List<String>> tests=new HashMap<>();
    private final String raw;
    private static final Pattern ADDRESS=Pattern.compile("photon://message/([a-z0-9_-]+)/([a-z0-9_-]+)");
    private final Map<String,Boolean> readable=new HashMap<>();
    private final Map<String,String> paths=new HashMap<>();
    private final Map<String,LocalDate> dates=new HashMap<>();
    private final java.time.format.DateTimeFormatter day=java.time.format.DateTimeFormatter.ofPattern("dd.MM.yyyy",Locale.ROOT);
    public static final class Hit {
        public final String id,before,match,after;
        Hit(String id,String before,String match,String after){this.id=id;this.before=before;this.match=match;this.after=after;}
    }
    private Hit snippet(String m){
        String body=Markup.preview(w,w.title(m));
        List<String> fields=new ArrayList<>(Arrays.asList(body,w.get("heading."+m),w.get("alt."+m),w.get("series."+m),w.get("note."+m)));
        for(String file:w.list("files."+m))fields.add(w.title(file));
        for(String field:fields){
            String normalized=norm(field);
            for(String term:terms){
                int pos=normalized.indexOf(term);
                if(pos<0||field.length()!=normalized.length()||term.isEmpty())continue;
                int end=pos+term.length();
                int a=field.offsetByCodePoints(pos,-Math.min(40,field.codePointCount(0,pos)));
                int b=field.offsetByCodePoints(end,Math.min(75,field.codePointCount(end,field.length())));
                return new Hit(m,(a==0?"":"…")+field.substring(a,pos),field.substring(pos,end),field.substring(end,b)+(b==field.length()?"":"…"));
            }
        }
        return new Hit(m,Discussions.excerpt(body),"","");
    }
    public List<Hit> results(String scope,String order,int offset,int size){
        List<Hit> out=new ArrayList<>();
        for(String id:page(scope,order,offset,size))out.add(snippet(id));
        return out;
    }
    public Search(Workspace model,String text,ZoneId zone){
        w=model;d=w.d;this.zone=zone;raw=norm(text.trim());
        Matcher tokens=TOKENS.matcher(raw);
        while(tokens.find()){
            String t=tokens.group().replace("\"","");
            int cut=t.indexOf(':');
            if(cut>0&&Arrays.asList("от","с","по","в","серия","тип","есть","метка","is","from","has","in","tag","type").contains(t.substring(0,cut))){
                String key=t.substring(0,cut),arg=t.substring(cut+1);
                if(key.equals("с")||key.equals("по"))dates.put(arg,LocalDate.parse(arg));
                tests.computeIfAbsent(key,k->new ArrayList<>()).add(arg);
            }else if(t.startsWith("@"))tests.computeIfAbsent("от",k->new ArrayList<>()).add(t);
            else terms.add(t);
        }
    }
    boolean test(String m,String c,String k,String value){
        String body=w.title(m);
        switch(k){
            case "с": case "по":
                LocalDate date=Instant.ofEpochMilli(w.number("time."+m)).atZone(zone).toLocalDate();
                return k.equals("с")?!date.isBefore(dates.get(value)):!date.isAfter(dates.get(value));
            case "from": case "от":
                String author=w.get("author."+m);
                String handle=author.equals("Я")?"@"+w.get("user"):w.get("handle."+m);
                if(handle.isEmpty()&&w.get("type."+c).equals("Контакт"))handle=w.get("handle."+c);
                return norm(author).equals(value)||!handle.isEmpty()&&norm(handle).equals(value);
            case "в":case "in":
                if(norm(d.path(c)).contains(value))return true;
                for(String t:w.list("tabs"))if(norm(w.title(t)).equals(value)&&d.matches(t,d.root(c)))return true;
                return false;
            case "серия":return norm(w.get("series."+m)).equals(value);
            case "метка":case "tag":
                for(String tag:w.list("tags."+m))if(norm(w.title(tag)).equals(value))return true;
                return false;
            case "тип":case "type":
                if(norm(w.get("media."+m)).equals(value))return true;
                if(value.equals("голос")||value.equals("voice"))return !w.get("audio."+m).isEmpty();
                if(value.equals("кружок"))return w.flag("circle."+m);
                for(String f:w.list("files."+m))if(norm(w.title(f)).endsWith("."+value)||norm(w.get("kind."+f)).equals(value))return true;
                return false;
            default:
                return switch(value){
                    case "я","mine" -> w.get("author."+m).equals("Я");
                    case "ссылка","link" -> link(body);
                    case "файл","file" -> !w.get("files."+m).isEmpty();
                    case "реакция","reaction" -> !w.reactions(m).isEmpty();
                    case "закреп","pin" -> w.pins(c).contains(m);
                    case "упоминание","mention" -> w.flag("mention."+m);
                    case "новое","unread" -> w.list("unread."+c).contains(m);
                    case "избранное","saved" -> w.list("saved").contains(m);
                    default -> false;
                };
        }
    }
    boolean matches(String m){
        String c=w.get("origin."+m);
        if(!readable.computeIfAbsent(c,d::visible))return false;
        if(raw.startsWith("photon://message/")){
            Matcher address=ADDRESS.matcher(raw);
            return address.matches()&&address.group(1).equals(c)&&address.group(2).equals(m);
        }
        for(var test:tests.entrySet())for(String value:test.getValue())if(!test(m,c,test.getKey(),value))return false;
        if(terms.isEmpty())return true;
        StringBuilder text=new StringBuilder(w.title(m));
        for(String k:new String[]{"author.","heading.","note.","alt.","transcript.","series.","signature."})text.append(' ').append(w.get(k+m));
        for(String f:w.list("files."+m))text.append(' ').append(w.title(f));
        String full=norm(text+" "+paths.computeIfAbsent(c,d::path)+" "+day.format(Instant.ofEpochMilli(w.number("time."+m)).atZone(zone)));
        for(String t:terms)if(!full.contains(t))return false;
        return true;
    }
    public List<String> page(String scope,String order,int offset,int size){
        readable.clear();paths.clear();
        if(raw.startsWith("photon://message/")&&scope.isEmpty()){
            Matcher address=ADDRESS.matcher(raw);
            if(!address.matches()||offset!=0||size<=0)return Collections.emptyList();
            String m=address.group(2);
            return matches(m)?Collections.singletonList(m):Collections.emptyList();
        }
        List<String> sources=scope.isEmpty()?d.streams():Collections.singletonList(scope);
        Set<String> all=new LinkedHashSet<>();
        for(String c:sources){
            List<String> ids=c.equals("saved")?w.list("saved"):c.equals("inbox")?d.inbox(""):d.feed(c)?d.posts(c):w.list("history."+c);
            if(c.equals("saved")&&scope.isEmpty())ids=w.list("history.saved");
            for(String m:ids){
                if(Thread.currentThread().isInterrupted())return Collections.emptyList();
                if(matches(m))all.add(m);
            }
        }
        List<String> result=new ArrayList<>(all);
        result.sort(order.equals("Старые")?d.byTime():d.byTime().reversed());
        if(order.equals("Релевантность"))result.sort(Comparator.comparingInt(m->{
            String t=norm(w.title(m));if(t.equals(raw))return 0;
            return !terms.isEmpty()&&t.contains(terms.get(0))?1:2;
        }));
        int start=Math.min(result.size(),Math.max(0,offset));
        return new ArrayList<>(result.subList(start,start+Math.min(result.size()-start,Math.max(0,size))));
    }
}
