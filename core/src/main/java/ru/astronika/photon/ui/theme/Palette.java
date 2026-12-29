package ru.astronika.photon.ui.theme;

/** Semantic palette for the desktop CSS and Android native widgets. */
public record Palette(String base,String sidebar,String rail,String surface,String selected,
                      String text,String muted,String line,String outgoing,String accent,String danger) {
    public static Palette of(boolean light){
        return light
            ? new Palette("#F4F6F5","#E9EEEC","#DFE7E3","#FFFFFF","#CEE2DC","#24332F","#596B64","#CBD5D0","#D5E9E3","#23695E","#B03636")
            : new Palette("#181C20","#20252A","#171B20","#272E33","#2D4148","#EEF1F0","#A3AFB4","#374148","#294B46","#8AC8BC","#EF8989");
    }
}
