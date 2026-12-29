package ru.astronika.photon.ui.theme;

/** Semantic palette for the desktop CSS and Android native widgets. */
public record Palette(String base,String sidebar,String rail,String surface,String selected,
                      String text,String muted,String line,String outgoing,String accent,String danger) {
    public static Palette of(boolean light){
        return light
            ? new Palette("#F7F9FA","#EDF1F3","#E2E8EB","#FFFFFF","#D9E7EC","#202C32","#53656F","#D0DADF","#D3E5EB","#276B80","#B03636")
            : new Palette("#1A2229","#222D35","#151C22","#2B3943","#344B57","#E8EFF2","#A9BCC6","#394A55","#2E4C57","#8FC5D5","#EF8989");
    }
}
