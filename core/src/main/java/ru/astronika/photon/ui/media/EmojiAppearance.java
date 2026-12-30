package ru.astronika.photon.ui.media;

import ru.astronika.photon.Workspace;

/** Emoji are Unicode on the wire. The local artwork preference never changes message data. */
public enum EmojiAppearance {
    SYSTEM("Системные"), NOTO("Noto Emoji");
    private final String label;
    EmojiAppearance(String label){this.label=label;}
    @Override public String toString(){return label;}
    public static EmojiAppearance selected(Workspace w){
        try{return valueOf(w.get("emojiAppearance"));}catch(IllegalArgumentException ex){return SYSTEM;}
    }
    public void select(Workspace w){w.set("emojiAppearance",name());}
}
