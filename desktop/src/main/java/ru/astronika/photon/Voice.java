package ru.astronika.photon;

import java.io.*;
import java.nio.file.*;
import javax.sound.sampled.*;
import javafx.application.Platform;
import javafx.animation.*;

import javafx.scene.control.*;
import javafx.scene.input.*;
import javafx.scene.layout.*;
import javafx.util.Duration;

final class Voice {
    private final Photon app;
    private final Workspace w;
    private final String chat;
    private final PauseTransition hold=new PauseTransition(Duration.millis(300));
    private final Timeline clock=new Timeline();
    private final Label timer=new Label();
    private final StackPane slot=new StackPane();
    private final HBox compose;
    private boolean pressed,locked,video;
    private long started;
    private TargetDataLine line;
    private Path file;
    private Thread writer;
    private volatile Exception error;
    Voice(Photon app,String chat,HBox compose){
        this.app=app;this.chat=chat;this.compose=compose;w=app.w;
        video=w.flag("videoMode");
        hold.setOnFinished(e->{if(pressed)begin();});
        clock.getKeyFrames().add(new KeyFrame(Duration.millis(250),e->{
            timer.setText(duration());
            if(error!=null){discard();app.info("Запись",error.getMessage());}
        }));
        clock.setCycleCount(Animation.INDEFINITE);
        update();
    }
    boolean active(){return locked;}
    StackPane control(){return slot;}
    void update(){
        if(locked)return;
        if(!app.field.getText().isBlank()){
            pressed=false;hold.stop();
            slot.getChildren().setAll(app.icon("send","Отправить",()->app.field.fireEvent(new javafx.event.ActionEvent())));return;
        }
        Button b=app.icon(video?"video":"mic",(video?"Кружок · макет":"Голосовое")+" · нажмите для смены, удерживайте для записи",()->{
            if(!locked){video=!video;w.toggle("videoMode");app.save();update();}
        });
        b.addEventFilter(MouseEvent.MOUSE_PRESSED,e->{if(e.getButton()==MouseButton.PRIMARY){pressed=true;hold.playFromStart();}});
        b.addEventFilter(MouseEvent.MOUSE_RELEASED,e->{pressed=false;hold.stop();if(locked)e.consume();});
        b.addEventFilter(MouseEvent.MOUSE_EXITED,e->{if(!locked){pressed=false;hold.stop();}});
        b.addEventFilter(KeyEvent.KEY_PRESSED,e->{if(e.getCode()==KeyCode.SPACE&&!pressed){pressed=true;hold.playFromStart();}});
        b.addEventFilter(KeyEvent.KEY_RELEASED,e->{pressed=false;hold.stop();});
        slot.getChildren().setAll(b);
    }
    private long seconds(){return (System.nanoTime()-started)/1_000_000_000L;}
    private String duration(){return "%02d:%02d".formatted(seconds()/60,seconds()%60);}
    void begin(){
        if(locked||!app.field.getText().isBlank()||slot.getScene()==null)return;
        locked=true;pressed=false;error=null;
        if(!video){
            try{
                if(app.clip!=null){app.clip.close();app.clip=null;}
                AudioFormat format=new AudioFormat(16000,16,1,true,false);
                line=AudioSystem.getTargetDataLine(format);
                line.open(format);
                file=Files.createTempFile(app.media,"voice-",".wav");
                var stream=new AudioInputStream(line);
                File target=file.toFile();
                writer=new Thread(()->{
                    try(stream){AudioSystem.write(stream,AudioFileFormat.Type.WAVE,target);}
                    catch(Exception ex){error=ex;}
                },"Photon microphone");
                writer.setDaemon(true);line.start();writer.start();
            }catch(Exception ex){
                discard();app.info("Микрофон недоступен","Проверьте устройство записи и разрешение на использование микрофона.");return;
            }
        }
        started=System.nanoTime();timer.setText("00:00");clock.playFromStart();
        Button cancel=app.cls(app.btn("Отменить",this::confirm),"danger");
        HBox bar=app.row(app.cls(app.label("●"),"danger"),timer,app.dim(video?"Макет":""),app.gap(),app.icon("send","Отправить запись",this::finish));
        StackPane recording=new StackPane(bar,cancel);HBox.setHgrow(recording,Priority.ALWAYS);
        compose.getChildren().setAll(recording);
        app.root.setRight(null);app.root.getLeft().setDisable(true);
        VBox parent=(VBox)compose.getParent();
        for(var node:parent.getChildren())if(node!=compose){
            node.setDisable(true);node.getStyleClass().add("recording-background");
        }
    }
    private void confirm(){
        if(app.confirm("Удалить запись?","Удалить"))discard();
    }
    private void closeLine(){
        if(line!=null){if(line.isOpen())line.stop();line.close();line=null;}
        if(writer!=null){
            try{writer.join(1200);if(writer.isAlive())error=new IOException("Не удалось завершить запись");}
            catch(InterruptedException ex){Thread.currentThread().interrupt();error=ex;}
            writer=null;
        }
    }
    void discard(){
        hold.stop();clock.stop();closeLine();
        if(file!=null)try{Files.deleteIfExists(file);}catch(IOException ignored){}
        file=null;
        if(locked){locked=false;if(app.stage.isShowing())app.draw();}
    }
    private void finish(){
        if(!locked)return;
        String t=duration();clock.stop();closeLine();
        if(!video&&(error!=null||file.toFile().length()<=44)){
            discard();app.info("Запись","Нет аудиоданных");return;
        }
        String id=w.send(chat,"Я",(video?"Кружок · макет · ":"Голосовое · ")+t);
        if(video)w.toggle("circle."+id);else w.set("audio."+id,file.getFileName().toString());
        if(chat.equals("saved"))w.add("saved",id);
        locked=false;file=null;app.filter=app.tag="";app.change();
    }
    static void play(Photon app,String key){
        if(app.clip!=null){boolean playing=app.clip.isRunning();app.clip.close();app.clip=null;if(playing)return;}
        try(var stream=AudioSystem.getAudioInputStream(app.media.resolve(key).toFile())){
            Clip clip=AudioSystem.getClip();app.clip=clip;clip.open(stream);
            clip.addLineListener(e->{if(e.getType()==LineEvent.Type.STOP)Platform.runLater(()->{
                if(app.clip==clip){app.clip=null;clip.close();}
            });});clip.start();
        }catch(Exception e){app.info("Воспроизведение","Проверьте аудиофайл и устройство вывода.");}
    }
}
