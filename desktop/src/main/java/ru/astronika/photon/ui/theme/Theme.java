package ru.astronika.photon.ui.theme;
import javafx.scene.text.Font;
public final class Theme {
    private Theme(){}
    public static void loadFonts(){
        for(String file : new String[]{"Regular","Bold","Italic","BoldItalic"}){
            try(var in=Theme.class.getResourceAsStream("/fonts/PTSans-"+file+".ttf")){
                if(in==null || Font.loadFont(in,14)==null)throw new IllegalStateException("PT Sans: "+file);
            }catch(java.io.IOException e){throw new IllegalStateException("PT Sans",e);}
        }
    }
}
