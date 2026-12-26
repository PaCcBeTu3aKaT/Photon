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
    void picture(String key,Runnable changed){picture(key,changed,null);}
    void picture(String key,Runnable changed,String pack){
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
            String file=UUID.randomUUID()+(pack==null?".png":".bin");ImageIO.write(SwingFXUtils.fromFXImage(img,null),"png",a.media.resolve(file).toFile());
            if(pack==null)w.set(key,file);
            else new MediaShelf(w,"Стикеры").add(f.getName().replaceFirst("[.][^.]+$","")+".png",file,pack);
            changed.run();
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
    void importMedia(String c,String type,String pack){
        FileChooser picker=new FileChooser();
        picker.getExtensionFilters().add(type.equals("GIF")?new FileChooser.ExtensionFilter("GIF","*.gif"):new FileChooser.ExtensionFilter("PNG, GIF","*.png","*.gif"));
        File f=picker.showOpenDialog(a.stage);if(f==null)return;
        String account=w.account(),name=f.getName(),key=UUID.randomUUID()+".bin";
        Path target=a.media.resolve(key);
        a.work.execute(()->{
            try{
                if(f.length()>16*1024*1024)throw new IOException("Ограничение импорта · 16 МБ");
                Files.copy(f.toPath(),target);
                try(var src=ImageIO.createImageInputStream(target.toFile())){
                    var readers=ImageIO.getImageReaders(src);
                    if(!readers.hasNext())throw new IOException("Не удалось прочитать изображение");
                    var r=readers.next();
                    try{
                        r.setInput(src);
                        String format=r.getFormatName().toUpperCase(Locale.ROOT);
                        if(!format.equals("GIF")&&!(type.equals("Стикеры")&&format.equals("PNG")))throw new IOException("Неверный формат");
                        if(r.getWidth(0)>4096||r.getHeight(0)>4096||(long)r.getWidth(0)*r.getHeight(0)*r.getNumImages(true)>24000000)
                            throw new IOException("Слишком большое изображение или много кадров");
                    }finally{r.dispose();}
                }
                Platform.runLater(()->{
                    if(!account.equals(w.account())){cleanup(List.of(target));return;}
                    new MediaShelf(w,type).add(name,key,pack);a.save();
                    if(a.current().equals(c))library(c,type);
                });
            }catch(IOException|RuntimeException ex){cleanup(List.of(target));Platform.runLater(()->a.info("Импорт",ex.getMessage()));}
        });
    }
    void library(String c,String type){
        MediaShelf shelf=new MediaShelf(w,type);
        Dialog<Void> dialog=new Dialog<>();a.style(dialog);dialog.setTitle(type);
        TextField search=new TextField();search.setPromptText("Название, набор, эмодзи или ключевое слово");
        ComboBox<String> group=new ComboBox<>();List<String> groups=shelf.groups();
        for(String g:groups)group.getItems().add(w.value("title."+g,g));
        group.setPrefWidth(200);group.getSelectionModel().select(Math.max(0,groups.indexOf(w.get("shelf."+type))));
        java.util.function.Supplier<String> selected=()->groups.get(group.getSelectionModel().getSelectedIndex());
        GridPane entries=new GridPane();entries.setPrefSize(346,258);
        int[] page={(int)w.number("shelfPage."+type)};
        Button prev=a.btn("‹",()->{}),next=a.btn("›",()->{});Label info=a.dim("");
        Runnable refresh=()->{
            entries.getChildren().clear();
            List<String> files=shelf.find(selected.get(),search.getText());
            page[0]=Math.max(0,Math.min(page[0],(files.size()-1)/12));int offset=page[0]*12;
            w.set("shelf."+type,selected.get());if(search.getText().isEmpty())w.set("shelfPage."+type,""+page[0]);
            for(int n=offset;n<Math.min(offset+12,files.size());n++){
                String id=files.get(n);
                Button b=a.btn("",()->a.panels.guard(()->{
                    if(!w.flag("instant."+type)&&!a.confirm("Отправить "+w.title(id)+"?","Отправить"))return;
                    shelf.send(c,id);dialog.close();a.change();
                }));
                b.setTooltip(new Tooltip(w.title(id)+" "+w.get("keywords."+id)));b.setAccessibleText(w.title(id));
                b.setGraphic(thumb(id,68));b.setPrefSize(86,86);
                if(w.list("favoriteFiles").contains(id))a.cls(b,"mineReaction");
                b.setOnContextMenuRequested(e->{dialog.close();a.panels.show(()->a.pages.asset(type,id));});
                entries.add(b,n%4,(n-offset)/4);
            }
            if(files.isEmpty())entries.add(a.dim("Добавьте файл или выберите другой набор"),0,0,4,1);
            info.setText(files.isEmpty()?"":(page[0]+1)+" / "+((files.size()+11)/12));
            prev.setDisable(offset==0);next.setDisable(offset+12>=files.size());
        };
        prev.setOnAction(e->{page[0]--;refresh.run();});next.setOnAction(e->{page[0]++;refresh.run();});
        group.setOnAction(e->{page[0]=0;refresh.run();});
        search.textProperty().addListener((o,old,v)->{page[0]=0;refresh.run();});refresh.run();
        HBox tabs=a.row(a.btn("Эмодзи",()->{dialog.close();a.emoji.pick(null);}));
        for(String other:List.of("Стикеры","GIF"))tabs.getChildren().add(type.equals(other)?a.title(type):a.btn(other,()->{dialog.close();library(c,other);}));
        HBox buttons=a.row(a.btn("Из файла…",()->{dialog.close();importMedia(c,type,selected.get());}));
        if(type.equals("Стикеры"))buttons.getChildren().add(a.btn("Кадрировать фото",()->{dialog.close();picture("sticker",()->{a.save();library(c,type);},selected.get());}));
        dialog.getDialogPane().setContent(a.col(tabs,search,a.row(group,a.gap(),a.btn("Наборы",()->{dialog.close();a.panels.show(()->a.pages.packs(type));})),
            entries,a.row(prev,info,a.gap(),next),buttons,a.dim("ПКМ · любимые, метки и наборы")));
        dialog.getDialogPane().getButtonTypes().add(ButtonType.CLOSE);dialog.showAndWait();a.save();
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
