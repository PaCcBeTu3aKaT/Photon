package ru.astronika.photon.ui.animation;

import javafx.animation.*;
import javafx.scene.Node;
import javafx.util.Duration;
import ru.astronika.photon.Workspace;

/** One running transition per node; interruptions reset the previous transform. */
public final class FxMotion {
    private static final String KEY=FxMotion.class.getName();
    private FxMotion(){}
    public static void enter(Node n,Workspace w,String category,int nominal,double dx,double dy){
        if(n==null)return;
        Object old=n.getProperties().remove(KEY);if(old instanceof Animation a)a.stop();
        n.setTranslateX(0);n.setTranslateY(0);n.setOpacity(1);
        int ms=Motion.millis(w,category,nominal);
        if(ms<=0)return;
        n.setTranslateX(dx);n.setTranslateY(dy);n.setOpacity(.25);
        var move=new TranslateTransition(Duration.millis(ms),n);move.setToX(0);move.setToY(0);move.setInterpolator(Interpolator.EASE_OUT);
        var fade=new FadeTransition(Duration.millis(ms),n);fade.setToValue(1);
        var both=new ParallelTransition(move,fade);
        n.getProperties().put(KEY,both);
        both.setOnFinished(e->{if(n.getProperties().get(KEY)==both)n.getProperties().remove(KEY);});
        both.play();
    }
    /** New outgoing message settles upward from the composer; no animation on recycled cells. */
    public static void sent(Node n,Workspace w){
        if(n==null)return;
        Object old=n.getProperties().remove(KEY);if(old instanceof Animation a)a.stop();
        n.setTranslateX(0);n.setTranslateY(0);n.setScaleX(1);n.setScaleY(1);n.setOpacity(1);
        int ms=Motion.millis(w,"messages",280);if(ms<=0)return;
        n.setTranslateY(30);n.setScaleX(.97);n.setScaleY(.93);n.setOpacity(.38);
        var move=new TranslateTransition(Duration.millis(ms),n);move.setToY(0);move.setInterpolator(Interpolator.EASE_OUT);
        var fade=new FadeTransition(Duration.millis(ms),n);fade.setToValue(1);
        var scale=new ScaleTransition(Duration.millis(ms),n);scale.setToX(1);scale.setToY(1);scale.setInterpolator(Interpolator.EASE_OUT);
        var both=new ParallelTransition(move,fade,scale);n.getProperties().put(KEY,both);
        both.setOnFinished(e->{if(n.getProperties().get(KEY)==both)n.getProperties().remove(KEY);});both.play();
    }
}
