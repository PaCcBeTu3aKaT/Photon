package ru.astronika.photon;

import java.io.*;
import java.util.*;
import java.nio.file.*;
import javafx.geometry.*;
import javafx.scene.*;
import javafx.scene.control.*;
import javafx.scene.image.*;
import javafx.scene.layout.*;
import javafx.stage.*;
import ru.astronika.photon.ui.media.EmojiAppearance;
import javafx.scene.text.Font;

final class ChatEmoji {
    private final Photon app;
    private final Workspace w;
    private Image atlas;
    private Image twemoji;
    private final String systemFamily=List.of("Apple Color Emoji","Segoe UI Emoji","Noto Color Emoji","Noto Emoji").stream().filter(Font.getFamilies()::contains).findFirst().orElse("");
    private final Map<String, Image> custom=new LinkedHashMap<>(64,.75f,true){
        protected boolean removeEldestEntry(Map.Entry<String,Image> e){return size()>96;}
    };

    ChatEmoji(Photon app){this.app=app;w=app.w;}

    void clearCache(){custom.clear();}
    Node picture(String key,int size){
        ImageView v;
        if(Emoji.custom(key)){
            Image image=custom.computeIfAbsent(key,k->new Image(app.media.resolve(k).toUri().toString(),48,48,true,true,true));
            if(image.isError())return app.label("?");
            v=new ImageView(image);
        }else{
            int i=Emoji.index(key);
            if(i<0)return app.label(key);
            EmojiAppearance pack=EmojiAppearance.selected(w);
            if(pack==EmojiAppearance.SYSTEM&&!systemFamily.isEmpty()){
                Label nativeEmoji=new Label(key);nativeEmoji.setStyle("-fx-font-family:'"+systemFamily+"';-fx-font-size:"+size+"px;");return nativeEmoji;
            }
            if(pack.twemoji(i)){
                if(twemoji==null)twemoji=new Image(getClass().getResourceAsStream("/emoji-twemoji.png"));
                v=new ImageView(twemoji);
            }else{
                if(atlas==null)atlas=new Image(getClass().getResourceAsStream("/emoji.png"));
                v=new ImageView(atlas);
            }
            v.setViewport(new Rectangle2D(i%64*32,i/64*32,32,32));
        }
        v.setFitWidth(size);v.setFitHeight(size);v.setPreserveRatio(true);
        return v;
    }
    private static final java.util.regex.Pattern CLUSTER=java.util.regex.Pattern.compile("\\X");
    Region text(String value){
        var flow=new javafx.scene.text.TextFlow();
        for(Markup.Run run:Markup.parse(w,value)){
            if(run.style==Markup.Style.EMOJI){flow.getChildren().add(picture(run.text,20));continue;}
            if(run.style==Markup.Style.PLAIN){
                var matches=CLUSTER.matcher(run.text);int start=0;
                while(matches.find()){
                    String key=matches.group();
                    if(Emoji.index(key)<0)continue;
                    if(matches.start()>start)flow.getChildren().add(new javafx.scene.text.Text(run.text.substring(start,matches.start())));
                    flow.getChildren().add(picture(key,w.flag("large")?20:18));
                    start=matches.end();
                }
                if(start<run.text.length())flow.getChildren().add(new javafx.scene.text.Text(run.text.substring(start)));
                continue;
            }
            var part=new javafx.scene.text.Text(run.text);
            switch(run.style){
                case HEADING -> part.setStyle("-fx-font-weight:bold;-fx-font-size:1.2em;");
                case BOLD -> part.setStyle("-fx-font-weight:bold;");
                case ITALIC -> part.setStyle("-fx-font-style:italic;");
                case STRIKE -> part.setStrikethrough(true);
                case CODE -> part.setStyle("-fx-font-family:monospace;");
                case QUOTE -> part.setStyle("-fx-fill:-signal;");
                case SPOILER -> {
                    part.setText("••••••");part.setCursor(Cursor.HAND);
                    part.setOnMouseClicked(e->part.setText(part.getText().equals("••••••")?run.text:"••••••"));
                }
                case LINK -> {
                    part.setUnderline(true);part.setCursor(Cursor.HAND);
                    part.setOnMouseClicked(e->{if(app.confirm("Открыть в браузере?\n"+run.text,"Открыть"))app.getHostServices().showDocument(run.text);});
                }
                default -> {}
            }
            flow.getChildren().add(part);
        }
        return app.cls(flow,"emoji-text");
    }
    Button tile(String key,Runnable action){
        Button b=app.cls(app.btn("",action),"emoji");
        b.setGraphic(picture(key,23));b.setAccessibleText(Emoji.label(w,key));
        b.setTooltip(new Tooltip(Emoji.label(w,key)));
        return b;
    }
    void toggle(String msg,String key){
        try{w.react(msg,key);}catch(IllegalArgumentException ex){app.info("Реакции",ex.getMessage());return;}Emoji.used(w,key);app.save();if(app.history!=null)app.history.refresh();for(var pane:app.windows.values())pane.refresh();
    }
    CustomMenuItem strip(ContextMenu menu,String msg){
        HBox row=app.row();row.setSpacing(1);
        for(String key:w.quick()){
            Button b=tile(key,()->{menu.hide();toggle(msg,key);});
            if(w.actors(msg,key).contains("Я"))app.cls(b,"mineReaction");
            row.getChildren().add(b);
        }
        Button more=app.icon("chevron_down","Все реакции",()->{menu.hide();pick(msg);});
        row.getChildren().add(more);
        CustomMenuItem item=new CustomMenuItem(row,false);
        item.getStyleClass().add("strip");return item;
    }
    Node reactions(String msg){
        List<String> keys=w.reactions(msg);
        VBox rows=app.col();rows.setSpacing(3);
        boolean expanded=app.expanded.contains(msg);
        HBox row=null;
        int count=expanded?keys.size():Math.min(keys.size(),6);
        for(int i=0;i<count;i++){
            if(i%3==0){row=app.row();row.setSpacing(4);rows.getChildren().add(row);}
            String key=keys.get(i);
            List<String> who=w.actors(msg,key);
            Button b=app.cls(app.btn(""+who.size(),()->toggle(msg,key)),"reaction");
            b.setGraphic(picture(key,18));
            if(who.contains("Я"))app.cls(b,"mineReaction");
            String names=String.join(", ",who);
            b.setTooltip(new Tooltip(names));b.setAccessibleText(Emoji.label(w,key)+" · "+names);
            b.setOnContextMenuRequested(e->{e.consume();app.info("Реакции",names);});
            row.getChildren().add(b);
        }
        if(row!=null)row.getChildren().add(app.cls(app.btn("+",()->pick(msg)),"reaction"));
        if(keys.size()>6)rows.getChildren().add(app.cls(app.btn(expanded?"Свернуть":"Ещё "+(keys.size()-6),()->{
            if(expanded)app.expanded.remove(msg);else app.expanded.add(msg);
            app.history.refresh();
        }),"reaction"));
        return rows;
    }
    void pick(String msg){
        if(msg==null){app.toggleMedia();return;}
        app.showReactions(msg);
    }
    javafx.scene.Node content(String msg,Runnable close){
        TextField search=new TextField();search.setPromptText("Поиск по названию или эмодзи");
        ComboBox<String> group=new ComboBox<>();group.getItems().addAll(Emoji.categories);
        group.setValue(w.value("emojiGroup","Все"));
        GridPane grid=new GridPane();grid.setVgap(2);grid.setHgap(2);
        int[] page={(int)w.number("emojiPage")};
        Label position=app.dim("");
        Button back=app.btn("‹",()->{}),next=app.btn("›",()->{});
        Button add=app.btn("Добавить свой",()->{});
        Runnable refresh=()->{
            List<String> list=Emoji.find(w,group.getValue(),search.getText());
            page[0]=Math.max(0,Math.min(page[0],(list.size()-1)/80));
            if(search.getText().isEmpty()){w.set("emojiGroup",group.getValue());w.set("emojiPage",""+page[0]);}
            grid.getChildren().clear();
            int start=page[0]*80;
            for(int i=start;i<Math.min(start+80,list.size());i++){
                String key=list.get(i);
                Button b=tile(key,()->{
                    if(msg==null){
                        String chosen=Emoji.preferred(w,key);Emoji.used(w,chosen);
                        app.field.replaceSelection(Emoji.code(w,chosen));app.field.requestFocus();app.save();
                    }
                    else toggle(msg,key);
                });
                if(msg!=null&&w.actors(msg,key).contains("Я"))app.cls(b,"mineReaction");
                if(msg!=null)b.setOnAction(e->{toggle(msg,key);close.run();});
                b.setOnContextMenuRequested(e->{
                    ContextMenu menu=new ContextMenu();
                    Map<String,Runnable> choices=new LinkedHashMap<>();
                    choices.put("В быстрые реакции",()->w.favorite(key));
                    choices.put(w.list("likedEmoji").contains(key)?"Убрать из любимых":"В любимые",()->w.flip("likedEmoji",key));
                    choices.put("Копировать",()->app.copy(Emoji.code(w,key)));
                    for(String variant:Emoji.variants(key))if(!variant.equals(key)){
                        MenuItem m=new MenuItem("",picture(variant,23));
                        m.setOnAction(ev->{
                            if(msg==null){app.field.replaceSelection(variant);Emoji.used(w,variant);app.field.requestFocus();}
                            else toggle(msg,variant);
                            app.save();
                        });
                        menu.getItems().add(m);
                    }
                    choices.forEach((name,action)->{
                        MenuItem m=new MenuItem(name);m.setOnAction(ev->{action.run();app.save();position.setText(name);});menu.getItems().add(m);
                    });
                    menu.show(b,e.getScreenX(),e.getScreenY());e.consume();
                });
                grid.add(b,i%10,(i-start)/10);
            }
            position.setText(list.isEmpty()?"Ничего не найдено":(page[0]+1)+" / "+((list.size()+79)/80));
            back.setDisable(start==0);next.setDisable(start+80>=list.size());
        };
        group.setOnAction(e->{page[0]=0;refresh.run();});
        search.textProperty().addListener((o,a,b)->{page[0]=0;refresh.run();});
        back.setOnAction(e->{page[0]--;refresh.run();});next.setOnAction(e->{page[0]++;refresh.run();});
        add.setOnAction(e->{importEmoji(group);search.clear();page[0]=0;refresh.run();});
        grid.setMinSize(356,286);
        VBox body=app.col(search,app.row(group,app.gap(),add),grid,app.row(back,position,app.gap(),next),app.dim("ПКМ · быстрые, любимые и варианты тона"));

        refresh.run();return body;
    }
    private void importEmoji(ComboBox<String> group){
        FileChooser picker=new FileChooser();
        picker.getExtensionFilters().add(new FileChooser.ExtensionFilter("PNG, GIF","*.png","*.gif"));
        File f=picker.showOpenDialog(app.stage);if(f==null)return;
        try{
            if(f.length()>512*1024)throw new IOException("Максимальный размер файла — 512 КБ");
            try(var source=javax.imageio.ImageIO.createImageInputStream(f)){
                var readers=javax.imageio.ImageIO.getImageReaders(source);
                if(!readers.hasNext())throw new IOException("Не удалось прочитать изображение");
                var reader=readers.next();
                try{
                    reader.setInput(source);
                    if(reader.getWidth(0)>512||reader.getHeight(0)>512||reader.getNumImages(true)>80)
                        throw new IOException("До 512 × 512 пикселей и 80 кадров");
                }finally{reader.dispose();}
            }
            String key=w.customEmoji(f.getName());
            try{Files.copy(f.toPath(),app.media.resolve(key));}
            catch(IOException e){w.remove("custom",key);throw e;}
            app.save();group.setValue("Мои");
        }catch(IOException e){app.info("Не удалось добавить эмодзи",e.getMessage());}
    }
}
