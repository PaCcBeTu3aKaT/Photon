package ru.astronika.photon;

import java.io.*;
import java.util.*;
import java.nio.file.*;
import javafx.application.Platform;
import javafx.embed.swing.SwingFXUtils;
import javafx.geometry.*;
import javafx.scene.control.*;
import javafx.scene.image.*;
import javafx.scene.layout.*;
import javafx.stage.FileChooser;
import javax.imageio.ImageIO;

final class Attachments {
    private final Photon a;
    private final Workspace w;
    Attachments(Photon a){this.a=a;w=a.w;}
    void picture(String key,Runnable changed){
        FileChooser picker=new FileChooser();
        picker.getExtensionFilters().add(new FileChooser.ExtensionFilter("Фото","*.png","*.jpg","*.jpeg"));
        File f=picker.showOpenDialog(a.stage);if(f==null)return;
        Image src=new Image(f.toURI().toString(),1400,1400,true,true);
        if(src.isError()){a.info("Фото","Ошибка чтения");return;}
        ImageView view=new ImageView(src);view.setFitWidth(280);
        double ratio=key.equals("banner")?3:1;
        view.setFitHeight(280/ratio);
        if(key.startsWith("avatar"))view.setClip(new javafx.scene.shape.Circle(140,140,140));
        Slider zoom=new Slider(1,4,1),x=new Slider(0,1,.5),y=new Slider(0,1,.5);
        Runnable crop=()->{
            double width=Math.min(src.getWidth(),src.getHeight()*ratio)/zoom.getValue(),height=width/ratio;
            view.setViewport(new Rectangle2D((src.getWidth()-width)*x.getValue(),(src.getHeight()-height)*y.getValue(),width,height));
        };
        for(Slider s:new Slider[]{zoom,x,y})s.valueProperty().addListener((o,old,v)->crop.run());
        crop.run();Dialog<ButtonType> dialog=new Dialog<>();a.style(dialog);dialog.setTitle("Кадрирование");
        dialog.getDialogPane().setContent(a.col(view,a.dim("Масштаб"),zoom,a.dim("По горизонтали"),x,a.dim("По вертикали"),y));
        dialog.getDialogPane().getButtonTypes().addAll(ButtonType.OK,ButtonType.CANCEL);
        if(dialog.showAndWait().orElse(ButtonType.CANCEL)!=ButtonType.OK)return;
        var r=view.getViewport();var img=new WritableImage(src.getPixelReader(),(int)r.getMinX(),(int)r.getMinY(),Math.max(1,(int)r.getWidth()),Math.max(1,(int)r.getHeight()));
        try{
            String file=UUID.randomUUID()+".png";ImageIO.write(SwingFXUtils.fromFXImage(img,null),"png",a.media.resolve(file).toFile());
            w.set(key,file);changed.run();
        }catch(IOException e){a.info("Фото",e.getMessage());}
    }
    void choose(String chat,String type){
        FileChooser picker=new FileChooser();
        if(type.equals("GIF"))picker.getExtensionFilters().add(new FileChooser.ExtensionFilter("GIF","*.gif"));
        if(type.equals("Стикеры"))picker.getExtensionFilters().add(new FileChooser.ExtensionFilter("PNG, GIF","*.png","*.gif"));
        List<File> files=picker.showOpenMultipleDialog(a.stage);
        if(files!=null)preview(chat,files,type);
    }
    void paste(String chat,Image img){
        try{
            Path tmp=Files.createTempFile("photon-clipboard-",".png");tmp.toFile().deleteOnExit();
            ImageIO.write(SwingFXUtils.fromFXImage(img,null),"png",tmp.toFile());
            preview(chat,List.of(tmp.toFile()),"Фото");
        }catch(IOException e){a.info("Буфер обмена",e.getMessage());}
    }
    static String kind(String name){
        return switch(name.toLowerCase(Locale.ROOT).replaceFirst(".*[.]","")){
            case "jpg","jpeg","png","bmp" -> "Фото";
            case "gif" -> "GIF";
            case "mp4","mov","webm" -> "Видео";
            case "wav","mp3","ogg","m4a" -> "Аудио";
            default -> "Файлы";
        };
    }
    void preview(String c,List<File> files,String mode){
        Editorial editor=a.pages.ed;
        boolean draft=mode.equals("draft");
        if(files.isEmpty())return;
        if(draft?!editor.canAttach(c,files.size()):!w.d.writable(c)){a.info("Вложения","Проверьте доступ и лимит в 30 вложений");return;}
        if(files.size()>30||files.stream().anyMatch(f->!f.isFile())){a.info("Вложения","Выберите до 30 обычных файлов");return;}
        Dialog<ButtonType> dialog=new Dialog<>();a.style(dialog);dialog.setTitle((draft?"Добавить в черновик · ":"Отправить без сжатия · ")+files.size());
        TextArea caption=new TextArea(w.get("draft."+c));caption.setPromptText("Подпись");caption.setPrefRowCount(3);caption.setWrapText(true);
        TextField alt=new TextField();alt.setPromptText("Альтернативное описание");
        VBox items=a.col();
        for(File f:files){
            items.getChildren().add(a.label(f.getName()+" · "+f.length()+" Б"));
            if(Set.of("Фото","GIF").contains(kind(f.getName())))items.getChildren().add(new ImageView(new Image(f.toURI().toString(),280,140,true,true,true)));
        }
        ScrollPane scroll=a.scroll(items);scroll.setPrefHeight(210);
        var body=draft?a.col(scroll):a.col(scroll,caption,alt);body.setPrefWidth(390);dialog.getDialogPane().setContent(body);
        dialog.getDialogPane().getButtonTypes().addAll(ButtonType.OK,ButtonType.CANCEL);
        if(dialog.showAndWait().orElse(ButtonType.CANCEL)!=ButtonType.OK)return;
        ProgressBar progress=new ProgressBar(0);progress.setPrefWidth(310);
        Dialog<Void> busy=new Dialog<>();a.style(busy);busy.setTitle("Копирование");
        busy.getDialogPane().getButtonTypes().add(ButtonType.CANCEL);busy.getDialogPane().setContent(progress);
        var cancelled=new java.util.concurrent.atomic.AtomicBoolean();
        busy.setOnCloseRequest(e->cancelled.set(true));busy.show();
        List<Path> targets=new ArrayList<>();
        String account=w.account();Path directory=a.media;
        a.work.execute(()->{
            try{
                long total=files.stream().mapToLong(File::length).sum(),done=0;byte[] bytes=new byte[65536];
                for(File file:files){
                    Path path=directory.resolve(UUID.randomUUID()+".bin");targets.add(path);
                    try(var input=Files.newInputStream(file.toPath());var out=Files.newOutputStream(path,StandardOpenOption.CREATE_NEW)){
                        int n;while((n=input.read(bytes))!=-1){
                            if(cancelled.get()||Thread.interrupted())throw new InterruptedIOException();
                            out.write(bytes,0,n);done+=n;
                            double v=done/(double)Math.max(total,1);if(done%1048576<n)Platform.runLater(()->progress.setProgress(v));
                        }
                    }
                }
                Platform.runLater(()->{
                    if(cancelled.get()||!account.equals(w.account())||(draft?!editor.canAttach(c,files.size()):!w.d.writable(c))){cleanup(targets);busy.close();return;}
                    if(draft){
                        for(int i=0;i<targets.size();i++){
                            String name=files.get(i).getName();
                            editor.attach(c,name,targets.get(i).getFileName().toString(),kind(name));
                        }
                        busy.close();a.panels.refresh();return;
                    }
                    busy.close();String type=mode.isEmpty()?kind(files.get(0).getName()):mode;
                    String m=w.send(c,"Я",caption.getText().isBlank()?files.get(0).getName():caption.getText());
                    w.set("media."+m,type);w.set("alt."+m,alt.getText());
                    for(int i=0;i<targets.size();i++){
                        String id=w.create("files."+m,files.get(i).getName());w.set("file."+id,targets.get(i).getFileName().toString());w.set("kind."+id,kind(files.get(i).getName()));
                        if(type.equals("GIF")||type.equals("Стикеры"))w.add("library."+type,id);
                    }
                    a.change();
                });
            }catch(Exception e){cleanup(targets);Platform.runLater(()->{boolean show=!cancelled.get();busy.close();if(show)a.info("Вложения",e.toString());});}
        });
    }
    void cleanup(List<Path> files){for(Path f:files)try{Files.deleteIfExists(f);}catch(IOException ignored){}}
    void library(String c,String type){
        Dialog<Void> dialog=new Dialog<>();a.style(dialog);dialog.setTitle(type);
        TextField search=new TextField();search.setPromptText("Название или ключевое слово");
        VBox entries=a.col();ScrollPane scroll=a.scroll(entries);scroll.setPrefSize(350,340);
        Runnable refresh=()->{
            entries.getChildren().clear();
            List<String> files=w.list("library."+type);Collections.reverse(files);
            files.sort(Comparator.comparing(id->!w.list("favoriteFiles").contains(id)));
            for(String id:files)if(Search.norm(w.title(id)+" "+w.get("keywords."+id)).contains(Search.norm(search.getText()))){
                Button b=a.btn(w.title(id),()->{
                    if(!a.confirm("Отправить "+w.title(id)+"?","Отправить"))return;
                    String m=w.send(c,"Я",w.title(id));w.add("files."+m,id);w.set("media."+m,type);dialog.close();a.change();
                });
                b.setGraphic(thumb(id,68));b.setMaxWidth(290);
                a.popup(b,a.act("Любимое",()->w.flip("favoriteFiles",id)),a.act("Ключевые слова",()->a.ask("Поиск",w.get("keywords."+id),v->w.set("keywords."+id,v))),a.act("Скрыть",()->w.remove("library."+type,id)));
                entries.getChildren().add(b);
            }
        };
        search.textProperty().addListener((o,old,v)->refresh.run());refresh.run();
        dialog.getDialogPane().setContent(a.col(search,scroll,a.btn("Из файла…",()->{dialog.close();choose(c,type);})));
        dialog.getDialogPane().getButtonTypes().add(ButtonType.CLOSE);dialog.showAndWait();
    }
    ImageView thumb(String id,int size){return new ImageView(new Image(a.media.resolve(w.get("file."+id)).toUri().toString(),size,size,true,true,true));}
    void gallery(String m,int index){
        List<String> ids=w.list("files."+m);int[] pos={index};
        Dialog<Void> dialog=new Dialog<>();a.style(dialog);
        VBox box=a.col();
        Runnable show=()->{
            String id=ids.get(pos[0]);Path src=a.media.resolve(w.get("file."+id));
            dialog.setTitle(w.title(id));box.getChildren().clear();
            if(Set.of("Фото","GIF").contains(kind(w.title(id)))){
                ImageView img=thumb(id,1400);img.setPreserveRatio(true);img.setFitWidth(500);
                Slider zoom=new Slider(120,1400,500);img.fitWidthProperty().bind(zoom.valueProperty());
                ScrollPane sp=new ScrollPane(img);sp.setPannable(true);sp.setPrefSize(520,360);
                box.getChildren().addAll(sp,zoom);
            }
            box.getChildren().addAll(a.label(w.title(id)),a.dim(w.get("alt."+m)));
            if(w.d.accessible(m)&&!w.flag("noCopy."+w.d.root(w.get("origin."+m))))box.getChildren().add(a.btn("Сохранить как…",()->{
                FileChooser chooser=new FileChooser();chooser.setInitialFileName(w.title(id));File f=chooser.showSaveDialog(a.stage);
                if(f!=null)a.io.execute(()->{try{Files.copy(src,f.toPath(),StandardCopyOption.REPLACE_EXISTING);}catch(IOException e){Platform.runLater(()->a.info("Ошибка",e.getMessage()));}});
            }));
        };
        show.run();dialog.getDialogPane().setContent(a.col(box,a.row(a.btn("‹",()->{pos[0]=Math.floorMod(pos[0]-1,ids.size());show.run();}),a.btn("›",()->{pos[0]=(pos[0]+1)%ids.size();show.run();}))));
        dialog.getDialogPane().getButtonTypes().add(ButtonType.CLOSE);dialog.showAndWait();
    }
}
