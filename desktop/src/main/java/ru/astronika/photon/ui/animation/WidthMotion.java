package ru.astronika.photon.ui.animation;

import javafx.animation.*;
import javafx.scene.layout.Region;
import javafx.scene.shape.Rectangle;
import javafx.util.Duration;
import ru.astronika.photon.Workspace;

/** Animates actual allocated layout width, not just pixels translated over the chat. */
public final class WidthMotion {
    private Timeline timeline;
    private Region region;
    private double target=-1;
    public void stop(){if(timeline!=null)timeline.stop();timeline=null;region=null;target=-1;}
    public void move(Region r,double from,double to,Workspace w,Runnable finished){
        if(region==r&&target==to)return;
        stop();region=r;target=to;
        r.setMinWidth(0);r.setMaxWidth(Region.USE_PREF_SIZE);
        if(r.getClip()==null){Rectangle clip=new Rectangle();clip.widthProperty().bind(r.widthProperty());clip.heightProperty().bind(r.heightProperty());r.setClip(clip);}
        r.setPrefWidth(Math.max(0,from));
        int ms=Motion.millis(w,"panels",260);
        if(ms<=0||Math.abs(from-to)<1){r.setPrefWidth(to);finished.run();return;}
        timeline=new Timeline(new KeyFrame(Duration.millis(ms),new KeyValue(r.prefWidthProperty(),to,Interpolator.EASE_BOTH)));
        timeline.setOnFinished(e->{timeline=null;finished.run();});timeline.play();
    }
}
