package ru.astronika.photon;

import java.util.*;
import java.util.regex.*;

/** Closed set of inline runs, portable between TextFlow and Spannable. Never interprets HTML. */
public final class Markup {
    public enum Style { PLAIN,BOLD,ITALIC,STRIKE,CODE,SPOILER,LINK,EMOJI,HEADING,QUOTE }
    public static final class Run {
        public final Style style;
        public final String text;
        Run(Style style,String text){this.style=style;this.text=text;}
    }
    private static final Pattern TOKENS=Pattern.compile(
        "(?m)^(?:#{1,3} |› |> )[^\\n]{1,2048}|\\x60[^\\x60\\n]{1,2048}\\x60|\\*\\*[^*\\n]{1,2048}\\*\\*|"+
        "__[^_\\n]{1,2048}__|~~[^~\\n]{1,2048}~~|\\|\\|[^|\\n]{1,2048}\\|\\||https?://[^\\s<>]{1,2048}|:e_[0-9a-f]{8}:");
    public static List<Run> parse(Workspace w,String body){
        List<Run> out=new ArrayList<>();Matcher match=TOKENS.matcher(body);int last=0;
        while(match.find()){
            if(match.start()>last)out.add(new Run(Style.PLAIN,body.substring(last,match.start())));
            String t=match.group();last=match.end();
            if(t.startsWith("http"))out.add(new Run(Style.LINK,t));
            else if(t.startsWith(":")){
                String key=Emoji.resolve(w,t);
                out.add(key.isEmpty()?new Run(Style.PLAIN,"[эмодзи недоступен]"):new Run(Style.EMOJI,key));
            }else if(t.startsWith("#"))out.add(new Run(Style.HEADING,t.substring(t.indexOf(' ')+1)));
            else if(t.startsWith(">")||t.startsWith("›"))out.add(new Run(Style.QUOTE,"▏"+t.substring(2)));
            else if(t.charAt(0)==96)out.add(new Run(Style.CODE,t.substring(1,t.length()-1)));
            else out.add(new Run(switch(t.charAt(0)){
                case '*' -> Style.BOLD;case '_' -> Style.ITALIC;case '~' -> Style.STRIKE;default -> Style.SPOILER;
            },t.substring(2,t.length()-2)));
        }
        if(last<body.length())out.add(new Run(Style.PLAIN,body.substring(last)));
        return out;
    }
    public static String preview(Workspace w,String text){
        StringBuilder out=new StringBuilder();
        for(Run r:parse(w,text))out.append(switch(r.style){
            case EMOJI -> "["+w.title(r.text)+"]";case SPOILER -> "••••";default -> r.text;
        });
        return out.toString();
    }
}
