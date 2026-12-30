package ru.astronika.photon;

import java.util.*;
import java.util.function.*;
import java.util.concurrent.*;
import java.nio.file.*;
import java.time.*;
import javafx.application.Platform;
import javafx.geometry.*;
import javafx.scene.control.*;
import javafx.scene.image.*;
import javafx.scene.layout.*;
import javafx.stage.FileChooser;
import javafx.animation.PauseTransition;
import javafx.util.Duration;

final class FxPages implements Pages.Host {
    final Photon a;
    final Workspace w;
    final Pages pages;
    final NetworkPages live;
    final Deque<Supplier<Pages.Page>> stack=new ArrayDeque<>();
    private final ScrollPane scroll;
    private Future<?> pending;
    private long serial;
    FxPages(Photon app){
        a=app;w=a.w;pages=new Pages(w,this);
        live=new NetworkPages(this,a.work,Platform::runLater,page->{
            stack.clear();show(()->page);
        },done->{
            Dialog<String> dialog=new Dialog<>();a.style(dialog);dialog.setTitle("Ключ тестового аккаунта");
            PasswordField key=new PasswordField();key.setPromptText("Ключ текущего сеанса");
            dialog.getDialogPane().setContent(a.col(a.dim("Ключ не записывается в профиль"),key));
            dialog.getDialogPane().getButtonTypes().addAll(ButtonType.OK,ButtonType.CANCEL);
            dialog.setResultConverter(b->b==ButtonType.OK?key.getText():null);
            dialog.showAndWait().ifPresent(done);key.clear();
        });
        live.onStatus(a::connection);
        scroll=a.scroll(new VBox());scroll.setPrefWidth(334);scroll.setMinWidth(264);
        scroll.getStyleClass().add("inspector");
    }
    void guard(Runnable r){
        try{r.run();}catch(DateTimeException e){a.info("Дата и время","Введите гггг-мм-дд чч:мм и часовой пояс, например Asia/Irkutsk");}
        catch(IllegalArgumentException ex){a.info("Фотон",ex.getMessage());}
    }
    public void show(Supplier<Pages.Page> page){
        if(a.root.getRight()!=scroll)stack.clear();
        stack.push(page);render(0);
    }
    private void mount(VBox box,double top){
        box.setPadding(new Insets(12));box.setFillWidth(true);
        scroll.setContent(box);
        a.openRight(scroll,334);
        Platform.runLater(()->scroll.setVvalue(top));
    }
    HBox header(String name){
        var h=a.row();
        if(stack.size()>1)h.getChildren().add(a.icon("arrow_left","Назад",()->{stack.pop();render(0);}));
        Label title=a.title(name);title.setTooltip(new Tooltip(name));title.setMinWidth(0);
        h.getChildren().addAll(title,a.gap(),a.icon("x","Закрыть",this::close));return h;
    }
    void render(double pos){
        if(stack.isEmpty())return;
        Pages.Page p=stack.peek().get();VBox box=a.col(header(p.title));
        if(p.title.equals("Мой профиль")){
            for(String key:new String[]{"banner","avatar"})if(!w.get(key).isEmpty()){
                ImageView v=new ImageView(new Image(a.media.resolve(w.get(key)).toUri().toString(),key.equals("avatar")?80:260,95,true,true,true));
                box.getChildren().add(v);
            }
        }
        for(Pages.Entry item:p.rows){
            if(item.action==null){
                Label label=a.dim(item.text);label.setWrapText(true);label.setMaxWidth(286);box.getChildren().add(label);
            }else{
                Button b=a.btn(item.text,()->guard(item.action));b.setAlignment(Pos.CENTER_LEFT);b.setMaxWidth(Double.MAX_VALUE);
                b.setWrapText(true);b.setMinHeight(Region.USE_PREF_SIZE);box.getChildren().add(b);
            }
        }
        mount(box,pos);
    }
    public void close(){live.disconnect();stack.clear();serial++;if(pending!=null)pending.cancel(true);a.closeRight();a.save();}
    public void refresh(){double top=scroll.getVvalue();a.change();render(top);}
    public void open(String c,String m){stack.clear();a.go(c,m);}
    public void confirm(String q,Runnable yes){if(a.confirm(q,"Подтвердить"))yes.run();}
    public void copy(String text){a.copy(text);}
    public void input(String name,String value,Consumer<String> done){
        Dialog<String> dialog=new Dialog<>();a.style(dialog);dialog.setTitle(name);
        TextArea t=new TextArea(value);t.setPrefRowCount(name.equals("Текст")?16:4);t.setWrapText(true);t.setPrefColumnCount(42);
        dialog.getDialogPane().setContent(a.col(a.title(name),t));dialog.getDialogPane().getButtonTypes().addAll(ButtonType.OK,ButtonType.CANCEL);
        dialog.setResultConverter(b->b==ButtonType.OK?t.getText():null);
        dialog.showAndWait().ifPresent(s->guard(()->done.accept(s)));
    }
    public void archive(SavedExport archive){
        FileChooser picker=new FileChooser();picker.setInitialFileName("Photon-saved.zip");
        var target=picker.showSaveDialog(a.stage);if(target==null)return;
        Path directory=a.media;
        a.work.execute(()->{
            Path tmp=null;
            try{
                tmp=Files.createTempFile(target.toPath().toAbsolutePath().getParent(),".photon",".part");
                archive.write(directory,Files.newOutputStream(tmp));
                Files.move(tmp,target.toPath(),StandardCopyOption.REPLACE_EXISTING);
                Platform.runLater(()->a.info("Экспорт","Архив сохранён"));
            }catch(Exception e){
                try{if(tmp!=null)Files.deleteIfExists(tmp);}catch(Exception ignored){}
                Platform.runLater(()->a.info("Экспорт",e.toString()));
            }
        });
    }
    public void export(String file,String text){
        FileChooser picker=new FileChooser();picker.setInitialFileName(file);
        var target=picker.showSaveDialog(a.stage);if(target==null)return;
        a.io.execute(()->{try{Files.writeString(target.toPath(),text);}catch(Exception e){Platform.runLater(()->a.info("Экспорт",e.toString()));}});
    }
    public void qr(String address){
        try{
            int n=240;WritableImage image=new WritableImage(n,n);image.getPixelWriter().setPixels(0,0,n,n,PixelFormat.getIntArgbInstance(),ProfileCode.pixels(address,n),0,n);
            var dialog=new Dialog<Void>();a.style(dialog);dialog.setTitle("Публичная ссылка");
            dialog.getDialogPane().getButtonTypes().add(ButtonType.CLOSE);
            dialog.getDialogPane().setContent(a.col(new ImageView(image),a.btn(address,()->copy(address))));dialog.showAndWait();
        }catch(Exception e){a.info("QR недоступен в автономном SDK",address);}
    }
    public void attachDraft(String id){a.attachments.choose(id,"draft");}
    public void previewDraft(String id,boolean phone){
        int width=phone?312:565;
        VBox content=a.col(a.dim(w.d.path(w.get("dest."+id))));
        content.setPrefWidth(width);content.setMaxWidth(width);
        if(!w.title(id).equals("Без заголовка")){
            Label title=a.title(w.title(id));title.setWrapText(true);content.getChildren().add(title);
        }
        for(String file:w.list("files."+id)){
            if(Set.of("Фото","GIF").contains(w.get("kind."+file))){
                ImageView v=a.attachments.thumb(file,width);v.setAccessibleText(w.get("alt."+id));content.getChildren().add(v);
            }else content.getChildren().add(a.label(w.title(file)));
        }
        content.getChildren().add(a.emoji.text(w.get("body."+id)));
        for(String key:List.of("signature.","series."))if(!w.get(key+id).isEmpty())content.getChildren().add(a.dim(w.get(key+id)));
        Dialog<Void> dialog=new Dialog<>();a.style(dialog);dialog.setTitle(phone?"Телефон":"ПК");
        ScrollPane view=a.scroll(content);view.setPrefViewportWidth(width+12);view.setPrefViewportHeight(420);
        dialog.getDialogPane().setContent(view);dialog.getDialogPane().getButtonTypes().add(ButtonType.CLOSE);dialog.showAndWait();
    }
    public void picture(String key){a.attachments.picture(key,this::refresh);}
    public void search(String scope,String initial){
        stack.clear();VBox results=a.col();TextField q=new TextField(initial);q.setPromptText("Слова или «точная фраза»");
        ComboBox<String> order=new ComboBox<>();order.getItems().addAll("Новые","Старые","Релевантность");order.setValue("Новые");
        DatePicker from=new DatePicker(),until=new DatePicker();from.setPromptText("С даты");until.setPromptText("По дату");
        from.setPrefWidth(130);until.setPrefWidth(130);
        TextField author=new TextField();author.setPromptText("Имя или @имя автора");
        ComboBox<String> kind=new ComboBox<>();kind.getItems().setAll("Любые сообщения","Файлы","Ссылки","Голосовые","Кружочки","PDF","С реакциями");kind.setValue("Любые сообщения");kind.setMaxWidth(Double.MAX_VALUE);
        ComboBox<String> scopeBox=new ComboBox<>();scopeBox.getItems().setAll("Все чаты","Текущий чат");scopeBox.setValue(scope.isEmpty()?"Все чаты":"Текущий чат");
        String currentScope=scope.isEmpty()?a.current():scope;
        Supplier<String> selectedScope=()->scopeBox.getValue().equals("Текущий чат")?currentScope:"";
        int[] start={0};PauseTransition pause=new PauseTransition(Duration.millis(190));
        String account=w.account();
        Supplier<String> query=()->q.getText()+(from.getValue()==null?"":" с:"+from.getValue())+(until.getValue()==null?"":" по:"+until.getValue())
            +(author.getText().isBlank()?"":" от:\""+author.getText().replace("\"","").trim()+"\"")
            +switch(kind.getValue()){case "Файлы"->" есть:файл";case "Ссылки"->" есть:ссылка";case "Голосовые"->" тип:голос";case "Кружочки"->" тип:кружок";case "PDF"->" тип:pdf";case "С реакциями"->" есть:реакция";default->"";};
        Runnable run=new Runnable(){public void run(){
            long request=++serial;if(pending!=null)pending.cancel(true);
            String filter=query.get(),sort=order.getValue(),where=selectedScope.get();int offset=start[0];
            pause.setOnFinished(e->{
                if(request!=serial||q.getScene()==null||!w.account().equals(account))return;
                Workspace snapshot=w.snapshotForSearch();
                pending=a.work.submit(()->{
                    try{
                        var ids=new Search(snapshot,filter,ZoneId.systemDefault()).results(where,sort,offset,31);
                        Platform.runLater(()->{
                            if(request!=serial||q.getScene()==null||!w.account().equals(account))return;
                            results.getChildren().clear();
                            if(ids.isEmpty())results.getChildren().add(a.dim("Совпадений нет"));
                            String previous="";
                            for(var hit:ids.subList(0,Math.min(ids.size(),30))){
                                String m=hit.id;
                                if(!w.d.accessible(m)||!w.title(m).equals(snapshot.title(m)))continue;
                                String c=w.get("origin."+m);
                                if(!c.equals(previous)){
                                    Label path=a.cls(a.label(w.d.path(c)),"signal");path.setWrapText(true);path.setMaxWidth(284);
                                    results.getChildren().add(path);previous=c;
                                }
                                Button b=a.btn("",()->{
                                    if(w.d.accessible(m)){a.go(c,m);mount((VBox)scroll.getContent(),scroll.getVvalue());}
                                });
                                var mark=new javafx.scene.text.Text(hit.match);
                                mark.setStyle("-fx-font-weight:bold; -fx-underline:true; -fx-fill:-signal;");
                                var snippet=new javafx.scene.text.TextFlow(new javafx.scene.text.Text(hit.before),mark,new javafx.scene.text.Text(hit.after));
                                snippet.getStyleClass().add("emoji-text");snippet.setPrefWidth(254);
                                b.setGraphic(a.col(a.dim(w.get("author."+m)+"   "+w.time(m,"dd.MM.yyyy HH:mm")),snippet));
                                b.setAccessibleText(hit.before+hit.match+hit.after);
                                b.setAlignment(Pos.CENTER_LEFT);b.setMaxWidth(Double.MAX_VALUE);a.cls(b,"search-result");results.getChildren().add(b);
                            }
                            if(offset>0)results.getChildren().add(a.btn("Предыдущие",()->{start[0]-=30;run();}));
                            if(ids.size()>30)results.getChildren().add(a.btn("Далее",()->{start[0]+=30;run();}));
                        });
                    }catch(Exception ex){Platform.runLater(()->{if(request==serial)results.getChildren().setAll(a.dim("Проверьте фильтры и даты (гггг-мм-дд)"));});}
                });
            });pause.playFromStart();
        }};
        Runnable reset=()->{start[0]=0;run.run();};
        q.textProperty().addListener((o,x,y)->reset.run());from.setOnAction(e->reset.run());until.setOnAction(e->reset.run());order.setOnAction(e->reset.run());author.textProperty().addListener((o,x,y)->reset.run());kind.setOnAction(e->reset.run());scopeBox.setOnAction(e->reset.run());
        MenuButton hints=new MenuButton("Фильтры");
        for(String t:new String[]{"от:@","в:","тип:pdf","серия:","метка:","есть:ссылка","есть:закреп","есть:реакция","есть:я","есть:новое","есть:упоминание"}){
            MenuItem m=new MenuItem(t);m.setOnAction(e->{q.appendText(" "+t);q.requestFocus();});hints.getItems().add(m);
        }
        VBox content=a.col(header("Поиск"),q,scopeBox,author,kind,a.row(from,until),a.row(order,hints),
            a.row(a.btn("Везде",()->search("",q.getText())),a.btn("Сохранить",()->{
                if(query.get().isBlank())return;
                String id=w.create("queries",query.get());w.set("scope."+id,selectedScope.get());w.add("short",id);a.save();
            })),results);
        mount(content,0);q.requestFocus();run.run();
    }
}
