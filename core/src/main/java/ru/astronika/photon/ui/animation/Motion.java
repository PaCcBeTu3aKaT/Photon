package ru.astronika.photon.ui.animation;

import ru.astronika.photon.Workspace;

/** Shared timing preferences, applied by native toolkit adapters. */
public final class Motion {
    private Motion(){}
    public static int millis(Workspace w,String category,int nominal){
        if(w.flag("noAnimations")||w.flag("noAnimation."+category))return 0;
        return switch(w.get("animationSpeed")){
            case "Быстрые" -> Math.max(1,nominal*65/100);
            case "Плавные" -> nominal*150/100;
            default -> nominal;
        };
    }
}
