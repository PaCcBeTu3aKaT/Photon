package ru.astronika.photon.ui.animation;

import javafx.animation.*;
import javafx.scene.Node;
import javafx.scene.layout.StackPane;
import javafx.scene.shape.Rectangle;
import javafx.util.Duration;
import ru.astronika.photon.Workspace;

/** Displays at most two screens, clipped to their viewport, including interrupted swipes. */
public final class SlidePane extends StackPane {
    private Node shown;
    private Animation running;
    public SlidePane(){
        setMinSize(0,0);
        Rectangle clip=new Rectangle();clip.widthProperty().bind(widthProperty());clip.heightProperty().bind(heightProperty());setClip(clip);
    }
    public void show(Node next,Workspace w,String category,int direction){
        if(next==shown)return;
        if(running!=null){running.stop();running=null;}
        Node old=shown;shown=next;next.setTranslateX(0);next.setMouseTransparent(false);
        int ms=Motion.millis(w,category,240);
        if(old==null||direction==0||ms<=0||getWidth()<1){getChildren().setAll(next);return;}
        old.setTranslateX(0);old.setMouseTransparent(true);next.setTranslateX(direction*getWidth());
        getChildren().setAll(old,next);
        var out=new TranslateTransition(Duration.millis(ms),old);out.setToX(-direction*getWidth());out.setInterpolator(Interpolator.EASE_BOTH);
        var in=new TranslateTransition(Duration.millis(ms),next);in.setToX(0);in.setInterpolator(Interpolator.EASE_BOTH);
        running=new ParallelTransition(out,in);running.setOnFinished(e->{getChildren().setAll(next);next.setTranslateX(0);running=null;});running.play();
    }
}
