package ru.astronika.photon;

import javafx.scene.media.*;
import javafx.scene.control.*;
import javafx.scene.shape.Circle;
import javafx.util.Duration;

final class Player {
    static void open(Photon app,String file,boolean video){
        if(!file.matches("(voice-|circle-)[0-9]+[.](wav|mp4)"))return;
        Dialog<Void> dialog=new Dialog<>();app.style(dialog);dialog.setTitle(video?"Кружок":"Голосовое");
        dialog.getDialogPane().getButtonTypes().add(ButtonType.CLOSE);
        try{
            Media media=new Media(app.media.resolve(file).toUri().toString());
            MediaPlayer player=new MediaPlayer(media);
            var position=new Slider(0,1,0);position.setPrefWidth(280);
            Label time=app.dim("0:00");Button play=app.btn("Пуск",()->{if(player.getStatus()==MediaPlayer.Status.PLAYING)player.pause();else player.play();});
            ComboBox<String> speed=new ComboBox<>();speed.getItems().addAll("0.5","0.75","1","1.25","1.5","2");speed.setValue(app.w.value("speed","1"));
            speed.setOnAction(e->{app.w.set("speed",speed.getValue());player.setRate(Double.parseDouble(speed.getValue()));app.save();});
            player.setOnReady(()->{position.setMax(media.getDuration().toMillis());player.setRate(Double.parseDouble(speed.getValue()));player.play();});
            player.setOnPlaying(()->play.setText("Пауза"));player.setOnPaused(()->play.setText("Пуск"));
            player.setOnEndOfMedia(()->{player.pause();player.seek(Duration.ZERO);});
            position.setOnMouseReleased(e->player.seek(Duration.millis(position.getValue())));
            player.currentTimeProperty().addListener((o,old,t)->{
                if(!position.isPressed())position.setValue(t.toMillis());int n=(int)t.toSeconds();
                time.setText("%d:%02d".formatted(n/60,n%60));
            });
            var box=app.col(position,app.row(play,app.gap(),time,speed));
            if(video){
                MediaView view=new MediaView(player);view.setFitWidth(280);view.setFitHeight(280);view.setClip(new Circle(140,140,140));
                box.getChildren().add(0,view);
            }
            player.setOnError(()->{dialog.close();app.info("Воспроизведение","Проверьте кодеки и устройство вывода");});
            dialog.getDialogPane().setContent(box);dialog.setOnHidden(e->player.dispose());dialog.showAndWait();
        }catch(MediaException ex){app.info("Воспроизведение","Файл или устройство недоступны");}
    }
}
