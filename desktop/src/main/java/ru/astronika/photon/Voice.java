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
    private long started,pausedAt;
    private Camera camera;
    private boolean ready,finishing,live;
    private final Button preview=new Button("Просмотр"),pause=new Button("Пауза");
    private Button send,recordControl,sendControl;
    private Boolean sending;
    private TargetDataLine line;
    private Path file;
    private Thread writer;
    private volatile Exception error;
    Voice(Photon app,String chat,HBox compose){
        this.app=app;this.chat=chat;this.compose=compose;w=app.w;
        video=w.flag("videoMode");
        hold.setOnFinished(e->{if(pressed)begin();});
        clock.getKeyFrames().add(new KeyFrame(Duration.millis(250),e->{
            if(camera!=null&&!finishing){
                if(!camera.process.isAlive()||!live&&seconds()>10){
                    discard();app.info("Камера","Камера не запустилась. Проверьте устройства и поддержку H.264 в FFmpeg.");return;
                }
                if(camera.paint()&&!live){live=true;started=System.nanoTime();send.setDisable(false);preview.setDisable(false);}
            }
            timer.setText(video&&!live?"Подключение…":duration());
            if(error!=null){discard();app.info("Запись",error.getMessage());}
        }));
        clock.setCycleCount(Animation.INDEFINITE);
        update();
    }
    boolean active(){return locked;}
    StackPane control(){return slot;}
    void update(){
        if(locked)return;
        if(recordControl==null){
            slot.setMinSize(40,40);slot.setPrefSize(40,40);slot.setMaxSize(40,40);
            sendControl=app.icon("send","Отправить",()->app.field.fireEvent(new javafx.event.ActionEvent()));
            recordControl=app.icon("mic","Голосовое",()->{
                if(!locked){video=!video;w.toggle("videoMode");app.save();update();}
            });
            recordControl.addEventFilter(MouseEvent.MOUSE_PRESSED,e->{if(e.getButton()==MouseButton.PRIMARY){pressed=true;hold.playFromStart();}});
            recordControl.addEventFilter(MouseEvent.MOUSE_RELEASED,e->{pressed=false;hold.stop();if(locked)e.consume();});
            recordControl.addEventFilter(MouseEvent.MOUSE_EXITED,e->{if(!locked){pressed=false;hold.stop();}});
            recordControl.addEventFilter(KeyEvent.KEY_PRESSED,e->{if(e.getCode()==KeyCode.SPACE&&!pressed){pressed=true;hold.playFromStart();}});
            recordControl.addEventFilter(KeyEvent.KEY_RELEASED,e->{pressed=false;hold.stop();});
            for(Button b:java.util.List.of(recordControl,sendControl)){b.setMinSize(40,40);b.setMaxSize(40,40);b.getStyleClass().add("send-action");}
            slot.getChildren().setAll(recordControl,sendControl);
        }
        boolean next=!app.field.getText().isBlank();
        recordControl.setGraphic(app.symbol(video?"video":"mic",20));
        recordControl.setAccessibleText(video?"Кружок":"Голосовое");
        recordControl.setTooltip(new Tooltip((video?"Кружок":"Голосовое")+" · нажмите для смены, удерживайте для записи"));
        if(sending!=null&&sending==next)return;
        if(next){pressed=false;hold.stop();}
        sendControl.setVisible(next);sendControl.setFocusTraversable(next);
        recordControl.setVisible(!next);recordControl.setFocusTraversable(!next);
        if(sending!=null)ru.astronika.photon.ui.animation.FxMotion.enter(next?sendControl:recordControl,w,"composer",130,0,4);
        sending=next;
    }
    private long seconds(){return ((pausedAt==0?System.nanoTime():pausedAt)-started)/1_000_000_000L;}
    private String duration(){return "%02d:%02d".formatted(seconds()/60,seconds()%60);}
    void begin(){
        if(locked||!app.field.getText().isBlank()||slot.getScene()==null)return;
        app.closeMedia();locked=true;pressed=false;error=null;
        live=ready=finishing=false;pausedAt=0;
        if(video){
            try{
                file=Files.createTempFile(app.media,"circle-",".mp4");
                camera=new Camera(w,file);
            }catch(Exception e){
                discard();app.info("Камера",e instanceof IllegalArgumentException?e.getMessage():"Установите FFmpeg в PATH и проверьте настройки камеры.");return;
            }
        }else{
            try{
                if(app.clip!=null){app.clip.close();app.clip=null;}
                AudioFormat format=new AudioFormat(16000,16,1,true,false);
                line=AudioSystem.getTargetDataLine(format);
                for(var mixer:AudioSystem.getMixerInfo())if(mixer.getName().equals(w.get("voiceDevice")))line=AudioSystem.getTargetDataLine(format,mixer);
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
        started=System.nanoTime();timer.getStyleClass().add("recording-time");timer.setText("00:00");clock.playFromStart();
        Button cancel=app.cls(app.btn("Отменить",this::confirm),"danger");
        send=app.icon("send","Отправить запись",()->complete(true));send.setDisable(video);
        preview.setText(video?"Просмотр":"Прослушать");preview.setDisable(video);
        preview.setOnAction(e->complete(false));pause.setText("Пауза");
        pause.setOnAction(e->{
            if(line==null)return;
            if(pausedAt==0){line.stop();pausedAt=System.nanoTime();pause.setText("Продолжить");}
            else{started+=System.nanoTime()-pausedAt;pausedAt=0;line.start();pause.setText("Пауза");}
        });
        HBox bar=app.cls(app.row(app.cls(app.label("●"),"danger"),timer,app.gap(),send),"recording-bar");
        StackPane recording=new StackPane(bar,cancel);
        HBox actions=app.row(app.gap(),preview);
        if(video){
            var image=new javafx.scene.image.ImageView(camera.image);image.setClip(new javafx.scene.shape.Circle(72,72,72));
            actions.getChildren().add(0,image);
        }else actions.getChildren().add(pause);
        var body=app.col(actions,recording);HBox.setHgrow(body,Priority.ALWAYS);
        compose.getChildren().setAll(body);
        app.root.setRight(null);app.root.getLeft().setDisable(true);
        VBox parent=(VBox)compose.getParent();
        for(var node:parent.getChildren())if(node!=compose){
            node.setDisable(true);node.getStyleClass().add("recording-background");
        }
    }
    private void confirm(){
        if(app.confirm("Удалить запись?","Удалить"))discard();
    }
    private synchronized void closeLine(){
        if(line!=null){if(line.isOpen())line.stop();line.close();line=null;}
        if(writer!=null){
            try{writer.join(1200);if(writer.isAlive())error=new IOException("Не удалось завершить запись");}
            catch(InterruptedException ex){Thread.currentThread().interrupt();error=ex;}
            writer=null;
        }
    }
    void discard(){
        hold.stop();clock.stop();closeLine();if(camera!=null){camera.discard();camera=null;}
        if(file!=null)try{Files.deleteIfExists(file);}catch(IOException ignored){}
        file=null;
        if(locked){locked=false;if(app.stage.isShowing())app.draw();}
    }
    private void complete(boolean publish){
        if(!locked||finishing)return;
        if(ready){deliver(publish);return;}
        finishing=true;clock.stop();pause.setDisable(true);preview.setDisable(true);send.setDisable(true);
        if(pausedAt==0)pausedAt=System.nanoTime();
        Camera active=camera;
        app.work.execute(()->{
            boolean ok;
            if(video)ok=active!=null&&active.finish();
            else{closeLine();ok=error==null&&file!=null&&file.toFile().length()>44;}
            Platform.runLater(()->{
                if(!locked)return;
                finishing=false;camera=null;
                if(!ok){discard();app.info("Запись","Нет данных для отправки");return;}
                ready=true;preview.setDisable(false);send.setDisable(false);deliver(publish);
            });
        });
    }
    private void deliver(boolean publish){
        if(!publish){Player.open(app,file.getFileName().toString(),video);return;}
        String id=w.send(chat,"Я",(video?"Кружок · ":"Голосовое · ")+duration());
        if(video)w.set("circle."+id,"1");
        w.set((video?"video.":"audio.")+id,file.getFileName().toString());
        locked=false;file=null;app.filter=app.tag="";app.change();
    }
    static void play(Photon app,String key){Player.open(app,key,false);}
}
