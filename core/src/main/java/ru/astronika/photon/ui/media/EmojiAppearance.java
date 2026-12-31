package ru.astronika.photon.ui.media;

import ru.astronika.photon.Workspace;
import java.io.*;
import java.util.*;

/** Emoji are Unicode on the wire. The local artwork preference never changes message data. */
public enum EmojiAppearance {
    SYSTEM("Системные"), NOTO("Noto Emoji"), TWEMOJI("Twemoji");
    private final String label;
    EmojiAppearance(String label){this.label=label;}
    @Override public String toString(){return label;}
    public static EmojiAppearance selected(Workspace w){
        try{return valueOf(w.get("emojiAppearance"));}catch(IllegalArgumentException ex){return TWEMOJI;}
    }
    public void select(Workspace w){w.set("emojiAppearance",name());}
    private static final BitSet MISSING=new BitSet();
    static {
        try(var stream=EmojiAppearance.class.getResourceAsStream("/emoji-twemoji-missing.txt");
            var reader=new BufferedReader(new InputStreamReader(Objects.requireNonNull(stream)))){
            for(String line;(line=reader.readLine())!=null;)if(!line.isBlank())MISSING.set(Integer.parseInt(line));
        }catch(IOException ex){throw new UncheckedIOException(ex);}
    }
    public boolean twemoji(int index){return this==TWEMOJI&&index>=0&&!MISSING.get(index);}
}
