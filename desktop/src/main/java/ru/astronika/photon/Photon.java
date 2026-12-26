package ru.astronika.photon;

import javafx.application.*;
import javafx.stage.*;
import javafx.scene.*;
import javafx.scene.control.*;
import javafx.scene.layout.*;
import javafx.scene.image.*;
import javafx.scene.input.*;
import javafx.geometry.*;
import javafx.animation.PauseTransition;
import javafx.util.Duration;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.function.*;
import java.io.File;
import javax.imageio.ImageIO;
import javafx.embed.swing.SwingFXUtils;

public final class Photon extends Application {
    Workspace w;
    Database db;
    WorkspaceWriter writer;
    final BorderPane root=new BorderPane();
    final ExecutorService io=Executors.newSingleThreadExecutor();
    final PauseTransition delay=new PauseTransition(Duration.millis(280));
    final Set<String> expanded=new HashSet<>(),selected=new HashSet<>();
    Path media;
    ListView<String> history;
    boolean selecting;
    double panelWidth=294;
    Image symbols;
    ChatEmoji emoji;
    Voice voice;
    javax.sound.sampled.Clip clip;
    Stage stage;
    boolean servers,archive,hide,smoke=Boolean.getBoolean("photon.smoke");
    String server="",tab="",filter="",query="",tag="",page="",call="";
    TextField field;
    public void start(Stage window)throws Exception{
        stage=window;
        db=new Database(smoke?Files.createTempDirectory("photon").resolve("test.db"):Path.of(System.getProperty("user.home"),".photon","mock.db"));
        w=new Workspace(db.read());
        media=Files.createDirectories(smoke?Files.createTempDirectory("photon-media"):Path.of(System.getProperty("user.home"),".photon","media"));
        w.onUnusedAudio(key->{
            if(key.matches("voice-[0-9]+[.]wav")){
                if(clip!=null){clip.close();clip=null;}
                try{Files.deleteIfExists(media.resolve(key));}catch(java.io.IOException e){info("Ошибка удаления",e.getMessage());}
            }
        });
        emoji=new ChatEmoji(this);
        symbols=new Image(getClass().getResourceAsStream("/icons.png"));
        writer=new WorkspaceWriter(io,db,ex->Platform.runLater(()->info("Ошибка записи",ex.toString())));
        window.setTitle("Фотон   ·   Локальный макет");
        Scene scene=new Scene(root,1100,690);
        scene.getStylesheets().add(getClass().getResource("/photon.css").toExternalForm());
        window.setScene(scene);window.setMinWidth(840);window.setMinHeight(560);
        delay.setOnFinished(e->save());
        draw();window.show();
        if(smoke)Platform.runLater(this::test);
    }
    void save(){
        writer.request(w);
    }
    public void stop(){if(voice!=null)voice.discard();if(clip!=null)clip.close();delay.stop();if(w!=null)save();io.shutdown();}
    void change(){delay.playFromStart();draw();}
    <T extends Node>T cls(T n,String css){n.getStyleClass().add(css);return n;}
    Label label(String t){return new Label(t);}
    Label dim(String t){return cls(label(t),"caption");}
    Label title(String t){return cls(label(t),"heading");}
    HBox row(Node... nodes){HBox h=new HBox(8,nodes);h.setAlignment(Pos.CENTER_LEFT);return h;}
    Region gap(){Region g=new Region();HBox.setHgrow(g,Priority.ALWAYS);return g;}
    VBox col(Node... nodes){return new VBox(7,nodes);}
    ScrollPane scroll(Node n){ScrollPane s=new ScrollPane(n);s.setFitToWidth(true);s.setHbarPolicy(ScrollPane.ScrollBarPolicy.NEVER);VBox.setVgrow(s,Priority.ALWAYS);return s;}
    Button btn(String t,Runnable run){Button b=new Button(t);b.setOnAction(e->run.run());return b;}
    ImageView symbol(String key,int size){
        ImageView v=new ImageView(symbols);
        v.setViewport(new Rectangle2D(IconSheet.offset(key),w.flag("phosphor")?48:0,48,48));
        v.setFitWidth(size);v.setFitHeight(size);
        if(w.flag("light"))v.setEffect(new javafx.scene.effect.ColorAdjust(0,0,-0.6,0));
        return v;
    }
    Button icon(String key,String hint,Runnable run){
        Button b=btn("",run);b.setGraphic(symbol(key,20));
        b.setTooltip(new Tooltip(hint));b.setAccessibleText(hint);b.setMinSize(38,38);return b;
    }
    Button item(String k,String t,Runnable run){
        Button b=icon(k,t,run);b.setText(t);b.setGraphicTextGap(10);b.setMaxWidth(Double.MAX_VALUE);b.setAlignment(Pos.CENTER_LEFT);return b;
    }
    void style(Dialog<?> d){d.initOwner(stage);d.getDialogPane().getStylesheets().addAll(stage.getScene().getStylesheets());if(w.flag("light"))cls(d.getDialogPane(),"light");d.setHeaderText(null);}
    void info(String t,String msg){Alert d=new Alert(Alert.AlertType.INFORMATION,msg,ButtonType.OK);d.setTitle(t);style(d);d.showAndWait();}
    void ask(String t,String initial,Consumer<String> done){
        TextInputDialog d=new TextInputDialog(initial);d.setTitle(t);style(d);d.setContentText(t);
        d.showAndWait().map(String::trim).filter(x->!x.isEmpty()).ifPresent(x->{done.accept(x);change();});
    }
    MenuItem act(String name,Runnable r){MenuItem m=new MenuItem(name);m.setOnAction(e->{r.run();change();});return m;}
    ContextMenu popup(Node n,MenuItem... a){ContextMenu c=new ContextMenu(a);n.setOnContextMenuRequested(e->{c.show(n,e.getScreenX(),e.getScreenY());e.consume();});return c;}
    Button menu(String icon,String name,Supplier<ContextMenu> maker){
        Button b=icon(icon,name,()->{});b.setOnAction(e->maker.get().show(b,Side.BOTTOM,0,0));return b;
    }
    void drag(Node n,String key,String id){
        n.setOnDragDetected(e->{Dragboard db=n.startDragAndDrop(TransferMode.MOVE);ClipboardContent c=new ClipboardContent();c.putString(key+":"+id);db.setContent(c);e.consume();});
        n.setOnDragOver(e->{String s=e.getDragboard().getString();if(s!=null&&(s.startsWith(key+":")||key.equals("folders")&&s.startsWith("chats:")))e.acceptTransferModes(TransferMode.MOVE);e.consume();});
        n.setOnDragDropped(e->{String[] p=e.getDragboard().getString().split(":",2);if(p[0].equals(key))w.move(key,p[1],id);else if(key.equals("folders")&&p[0].equals("chats"))w.set("folder."+p[1],id);e.setDropCompleted(true);e.consume();change();});
    }
    String current(){return w.get(server.isEmpty()?"current":"room."+server);}
    void open(String c){selecting=false;selected.clear();expanded.clear();page="";filter=tag="";w.set(server.isEmpty()?"current":"room."+server,c);change();}
    void home(){server=page=query=tab="";archive=false;hide=false;open(w.get("current"));}
    void enter(String s){server=s;servers=true;hide=false;String c=current();open(c.isEmpty()?w.list("rooms."+s).get(0):c);}
    void draw(){
        root.setRight(null);
        root.getStyleClass().remove("light");if(w.flag("light"))cls(root,"light");
        root.setStyle("-fx-font-size:"+(w.flag("large")?16:14)+"px;");
        HBox left=row(rail());left.setSpacing(0);
        if(!hide)left.getChildren().add(nav());
        root.setLeft(left);root.setCenter(page.isEmpty()?conversation():settings());
    }
    Button badge(String text,String tip,Runnable r){
        Button b=cls(btn(text.isEmpty()?"?":text.substring(0,1).toUpperCase(Locale.ROOT),r),"avatar");b.setPrefSize(40,40);b.setMinSize(40,40);b.setTooltip(new Tooltip(tip));return b;
    }
    void serverIcon(VBox v,String s){
        Button b=badge(w.title(s),w.title(s),()->enter(s));if(server.equals(s))cls(b,"active");drag(b,"servers",s);
        Menu folders=new Menu("Папка сервера");folders.getItems().add(act("Без папки",()->w.set("sf."+s,"")));
        for(String f:w.list("serverFolders"))folders.getItems().add(act(w.title(f),()->w.set("sf."+s,f)));
        popup(b,folders,act("Ярлык на панели",()->w.flip("short",s)),act("Переименовать",()->rename(s)));v.getChildren().add(b);
    }
    void rename(String id){ask("Название",w.title(id),x->w.set("title."+id,x));}
    VBox rail(){
        VBox v=cls(col(),"rail");v.setAlignment(Pos.TOP_CENTER);v.setPrefWidth(62);v.setMinWidth(62);
        Button home=icon("messages_square","Сообщения",this::home);
        Button expand=icon("server","Серверы",()->{servers=!servers;draw();});
        cls(server.isEmpty()?home:expand,"active");
        VBox links=col(home,expand);links.setAlignment(Pos.TOP_CENTER);
        if(servers){
            for(String s:w.list("servers"))if(w.get("sf."+s).isEmpty())serverIcon(links,s);
            for(String f:w.list("serverFolders")){
                Button folder=icon(w.flag("open."+f)?"folder_open":"folder",w.title(f),()->{w.toggle("open."+f);change();});
                popup(folder,act("Переименовать",()->rename(f)));links.getChildren().add(folder);
                if(w.flag("open."+f))for(String s:w.list("servers"))if(w.get("sf."+s).equals(f))serverIcon(links,s);
            }
        }
        for(String c:w.list("short")){
            Button b=badge(name(c),name(c),()->{if(w.list("servers").contains(c))enter(c);else{server="";open(c);}});
            drag(b,"short",c);popup(b,act("Убрать ярлык",()->w.remove("short",c)));links.getChildren().add(b);
        }
        links.getChildren().add(menu("plus","Добавить",()->new ContextMenu(
            act("Сервер",()->ask("Название сервера","",n->enter(w.server(n)))),
            act("Папка серверов",()->ask("Название папки","",n->{w.create("serverFolders",n);servers=true;})),
            act("Ярлык избранного",()->w.flip("short","saved")),act("Ярлык ленты",()->w.flip("short","feed")))));
        v.getChildren().add(scroll(links));
        if(!call.isEmpty())v.getChildren().addAll(icon(w.flag("mute")?"mic_off":"mic","Микрофон · макет",()->{w.toggle("mute");change();}),icon("phone_off","Завершить · "+call,()->{call="";draw();}));
        v.getChildren().addAll(icon("settings","Настройки",()->{page="Настройки";draw();}),badge(w.get("name"),"Профиль · "+w.get("name"),()->{page="Профиль";draw();}));return v;
    }
    String name(String c){return c.equals("saved")?"Избранное":c.equals("feed")?"Наука и технологии":w.title(c);}
    void createChat(String kind){ask("Название","",n->{tab=query="";archive=false;open(w.chat(n,kind));});}
    VBox nav(){
        VBox v=cls(col(),"nav");v.setPrefWidth(295);v.setMinWidth(270);
        if(!server.isEmpty()){
            v.getChildren().addAll(row(title(w.title(server)),gap(),icon("settings","Настройки сервера",()->{page="Сервер";draw();})),dim("ТЕКСТОВЫЕ КОМНАТЫ"));
            VBox rooms=col();
            for(String c:w.list("rooms."+server)){
                Button b=item("hash",w.title(c),()->open(c));if(c.equals(current()))cls(b,"active");popup(b,act("Переименовать",()->rename(c)));drag(b,"rooms."+server,c);rooms.getChildren().add(b);
            }
            rooms.getChildren().addAll(item("plus","Создать комнату",()->ask("Комната","",n->open(w.create("rooms."+server,n)))),dim("ГОЛОСОВЫЕ КОМНАТЫ"),item("volume_2","Общая комната",()->{call=w.title(server);draw();}));
            v.getChildren().add(scroll(rooms));return v;
        }
        Button add=menu("plus","Создать",()->new ContextMenu(act("Контакт",()->createChat("Контакт")),act("Группа",()->createChat("Группа")),act("Канал",()->createChat("Канал")),act("Папка",()->ask("Название папки","",n->w.create("folders",n))),act("Вкладка",()->ask("Вкладка","",n->w.create("tabs",n)))));
        v.getChildren().add(row(title(archive?"Архив":"Сообщения"),gap(),add));
        TextField search=new TextField(query);search.setPromptText("Поиск по чатам и сообщениям");
        FlowPane tabs=new FlowPane(3,3);
        List<String> groups=w.list("tabs");groups.add(0,"");
        for(String g:groups){
            Button b=btn(g.isEmpty()?"Все":w.title(g),()->{tab=g;draw();});if(tab.equals(g))cls(b,"active");
            if(!g.isEmpty()){drag(b,"tabs",g);popup(b,act("Переименовать",()->rename(g)),act("Удалить вкладку",()->{w.remove("tabs",g);tab="";}));}
            tabs.getChildren().add(b);
        }
        VBox list=col();list.setSpacing(w.flag("dense")?0:3);
        Runnable refresh=()->{
            list.getChildren().clear();
            List<String> chats=w.chats(tab,archive,query);
            for(String c:chats)if(w.get("folder."+c).isEmpty())list.getChildren().add(chatRow(c));
            for(String f:w.list("folders")){
                Button b=item(w.flag("closed."+f)?"folder":"folder_open",w.title(f),()->{w.toggle("closed."+f);change();});
                drag(b,"folders",f);popup(b,act("Переименовать",()->rename(f)),act("Расформировать",()->{for(String c:w.list("chats"))if(f.equals(w.get("folder."+c)))w.set("folder."+c,"");w.remove("folders",f);}));
                list.getChildren().add(b);
                if(!w.flag("closed."+f)||!query.isEmpty())for(String c:chats)if(f.equals(w.get("folder."+c)))list.getChildren().add(chatRow(c));
            }
        };
        search.textProperty().addListener((o,a,b)->{query=b;refresh.run();});refresh.run();
        v.getChildren().addAll(search,tabs,item("archive",archive?"Вернуться к чатам":"Архив",()->{archive=!archive;draw();}),item("bookmark","Избранное",()->open("saved")),item("layers","Наука и технологии",()->open("feed")),scroll(list));return v;
    }
    HBox chatRow(String c){
        String last=w.last(c);
        Label preview=dim(w.title(last));preview.setMaxWidth(192);
        VBox text=col(cls(label(w.title(c)),"strong"),preview);text.setSpacing(4);text.setPrefWidth(198);
        HBox h=cls(row(badge(w.title(c),w.title(c),()->open(c)),text),"line");
        if(w.flag("dense"))h.setPadding(new Insets(3,7,3,7));
        h.setOnMouseClicked(e->{if(e.getButton()==MouseButton.PRIMARY)open(c);});if(current().equals(c))cls(h,"active");
        Menu folders=new Menu("Переместить в");folders.getItems().add(act("Без папки",()->w.set("folder."+c,"")));
        for(String f:w.list("folders"))folders.getItems().add(act(w.title(f),()->w.set("folder."+c,f)));
        Menu groups=new Menu("Вкладки");
        for(String g:w.list("tabs"))groups.getItems().add(act((w.list("group."+g).contains(c)?"✓ ":"")+w.title(g),()->w.flip("group."+g,c)));
        popup(h,folders,groups,act("Ярлык на панели",()->w.flip("short",c)),act("Переименовать",()->rename(c)),act(archive?"Восстановить":"В архив",()->w.toggle("arch."+c)));
        drag(h,"chats",c);return h;
    }
    boolean confirm(String title,String action){
        ButtonType yes=new ButtonType(action);
        Alert alert=new Alert(Alert.AlertType.CONFIRMATION,title,ButtonType.CANCEL,yes);
        alert.setTitle("Фотон");style(alert);
        return alert.showAndWait().orElse(ButtonType.CANCEL)==yes;
    }
    void copy(String value){
        ClipboardContent data=new ClipboardContent();data.putString(value);Clipboard.getSystemClipboard().setContent(data);
    }
    void find(){ask("Текст, автор или дд.мм.гггг",filter,x->filter=x);}
    MenuItem action(String icon,String name,Runnable r){
        MenuItem m=act(name,r);m.setGraphic(symbol(icon,16));return m;
    }
    ContextMenu actions(String c,String i,boolean own){
        ContextMenu menu=new ContextMenu();
        var items=menu.getItems();
        items.add(emoji.strip(menu,i));
        if(!c.equals("saved")&&!c.equals("feed"))items.add(action("reply","Ответить",()->w.set("reply."+c,i)));
        items.add(action("copy","Копировать",()->copy(w.title(i))));
        items.add(action("bookmark",w.list("saved").contains(i)?"Убрать из избранного":"В избранное",()->w.flip("saved",i)));
        if(c.equals("saved")){
            Menu tags=new Menu("Метки");for(String k:w.list("tags"))tags.getItems().add(act((w.list("tags."+i).contains(k)?"✓ ":"")+w.title(k),()->w.flip("tags."+i,k)));
            tags.getItems().add(act("Новая метка",()->ask("Метка","",n->w.add("tags."+i,w.create("tags",n)))));
            items.add(tags);
        }else if(!c.equals("feed"))items.add(action("pin",i.equals(w.get("pinned."+c))?"Открепить":"Закрепить",()->w.pin(i)));
        Menu forward=new Menu("Переслать",symbol("forward",16));for(String d:w.list("chats"))forward.getItems().add(act(w.title(d),()->w.forward(i,d)));
        items.add(forward);
        items.add(action("circle_check","Выбрать",()->{selecting=true;selected.add(i);}));
        if(own&&!c.equals("saved")&&w.get("audio."+i).isEmpty()&&!w.flag("circle."+i))
            items.add(action("pencil","Редактировать",()->ask("Сообщение",w.title(i),x->w.set("title."+i,x))));
        if(!c.equals("saved")||w.get("origin."+i).equals("saved"))
            items.add(clsMenu(action("trash","Удалить у меня",()->{if(confirm("Удалить сообщение?","Удалить"))w.delete(i);})));
        return menu;
    }
    MenuItem clsMenu(MenuItem m){m.getStyleClass().add("danger");return m;}
    Node message(String c,String i){
        boolean own=w.get("author."+i).equals("Я");
        boolean flat=w.flag("flat")||!server.isEmpty()||c.equals("feed");
        VBox box=col();box.setSpacing(4);box.setMaxWidth(465);
        if(!flat){cls(box,"bubble");if(own)cls(box,"mine");}
        if(c.equals("feed")||c.equals("saved"))box.getChildren().add(cls(label(w.title(w.get("origin."+i))),"strong"));
        if(flat||(!own&&!w.get("type."+c).equals("Контакт")))box.getChildren().add(cls(label(w.get("author."+i)),"signal"));
        String ref=w.get("reply."+i);
        if(!ref.isEmpty())box.getChildren().add(cls(dim(w.title(ref).isEmpty()?"Сообщение удалено":w.title(ref)),"reply"));
        Region t=emoji.text(w.title(i));t.setMaxWidth(380);t.setMinWidth(0);
        Label meta=dim((w.list("saved").contains(i)?"★  ":"")+w.time(i,"HH:mm")+(own?"  ✓":""));
        meta.setMinWidth(Region.USE_PREF_SIZE);meta.setTooltip(new Tooltip(w.time(i,"dd.MM.yyyy HH:mm")));
        HBox line=row(t,meta);line.setAlignment(Pos.BOTTOM_LEFT);
        if(!w.get("audio."+i).isEmpty())line.getChildren().add(0,icon("play","Воспроизвести / остановить",()->Voice.play(this,w.get("audio."+i))));
        if(w.flag("circle."+i))line.getChildren().add(0,symbol("video",20));
        box.getChildren().add(line);
        if(!w.reactions(i).isEmpty())box.getChildren().add(emoji.reactions(i));
        if(c.equals("saved"))for(String k:w.list("tags."+i))box.getChildren().add(dim("#"+w.title(k)));
        HBox h=row(box);h.setPadding(new Insets(3,14,3,14));if(own&&!flat)h.setAlignment(Pos.CENTER_RIGHT);
        if(selecting){
            CheckBox tick=new CheckBox();tick.setSelected(selected.contains(i));
            tick.setOnAction(e->{if(tick.isSelected())selected.add(i);else selected.remove(i);});
            box.setOnMouseClicked(e->tick.fire());h.getChildren().add(0,tick);
        }else box.setOnContextMenuRequested(e->{actions(c,i,own).show(box,e.getScreenX(),e.getScreenY());e.consume();});
        return h;
    }
    ContextMenu chatMenu(String c){
        ContextMenu menu=new ContextMenu(
            action("bell",w.flag("quiet."+c)?"Включить уведомления":"Отключить уведомления",()->w.toggle("quiet."+c)),
            action("circle_check","Выбрать сообщения",()->selecting=true),
            action("layers","Сменить фон чата",()->w.toggle("wall."+c)),
            action("copy","Копировать имя и адрес",()->copy(name(c)+" "+w.get("handle."+c))));
        if(w.get("type."+c).equals("Контакт"))
            menu.getItems().add(act(w.flag("blocked."+c)?"Разблокировать":"Заблокировать",()->w.toggle("blocked."+c)));
        menu.getItems().addAll(new SeparatorMenuItem(),clsMenu(action("trash","Очистить историю",()->{
            if(confirm("Удалить историю и сохранённые ссылки на сообщения?","Очистить"))w.clearChat(c);
        })));
        if(server.isEmpty())menu.getItems().add(clsMenu(act("Удалить чат",()->{
            if(confirm("Удалить чат вместе с историей?","Удалить")){w.removeChat(c);open("");}
        })));
        return menu;
    }
    void details(String c){
        if(root.getRight()!=null){root.setRight(null);return;}
        VBox v=cls(col(),"details");v.setPrefWidth(root.getWidth()<1050||hide?panelWidth:Math.min(panelWidth,root.getWidth()-740));v.setMinWidth(230);
        v.setSpacing(12);
        Button avatar=badge(name(c),"Переименовать",()->rename(c));avatar.setPrefSize(66,66);
        VBox who=col(avatar,title(name(c)));who.setAlignment(Pos.CENTER);
        if(!w.get("handle."+c).isEmpty())who.getChildren().add(dim(w.get("handle."+c)));
        else if(!server.isEmpty())who.getChildren().add(dim(w.title(server)));
        VBox content=col(who);
        Label bio=label(w.get("bio."+c));bio.setWrapText(true);
        if(!bio.getText().isBlank())content.getChildren().add(bio);
        if(w.get("type."+c).equals("Контакт")&&!w.flag("blocked."+c))
            content.getChildren().add(item("phone","Позвонить · макет",()->{call=name(c);draw();}));
        content.getChildren().addAll(option("Без уведомлений","quiet."+c),item("search","Поиск в переписке",this::find),new Separator());
        for(String section:new String[]{"Файлы","Ссылки","Голосовые","Кружочки"}){
            List<String> ids=w.section(c,section);
            Button b=item(switch(section){case "Файлы","Ссылки"->"paperclip";case "Голосовые"->"mic";default->"video";},section+"   "+ids.size(),()->{});
            VBox entries=col();entries.setVisible(false);entries.setManaged(false);
            b.setDisable(ids.isEmpty());b.setOnAction(e->{entries.setVisible(!entries.isVisible());entries.setManaged(entries.isVisible());});
            for(String id:ids)entries.getChildren().add(btn(w.title(id),()->jump(id)));
            content.getChildren().addAll(b,entries);
        }
        v.getChildren().addAll(row(title("Информация"),gap(),icon("x","Закрыть",()->root.setRight(null))),scroll(content));
        Region grip=new Region();grip.setPrefWidth(5);grip.setCursor(Cursor.H_RESIZE);
        grip.setOnMouseDragged(e->{panelWidth=Math.max(230,Math.min(root.getWidth()-root.getLeft().getBoundsInParent().getWidth()-380,root.getWidth()-e.getSceneX()));v.setPrefWidth(panelWidth);});
        HBox panel=row(grip,v);panel.setSpacing(0);
        if(root.getWidth()<1050&&!hide)root.setLeft(rail());
        root.rightProperty().addListener(new javafx.beans.value.ChangeListener<Node>(){
            public void changed(javafx.beans.value.ObservableValue<? extends Node> o,Node from,Node to){
                if(to!=null)return;
                root.rightProperty().removeListener(this);
                if(!hide&&root.getLeft() instanceof VBox){HBox left=row(rail(),nav());left.setSpacing(0);root.setLeft(left);}
            }
        });
        root.setRight(panel);
    }
    void jump(String id){
        if(!history.getItems().contains(id)){filter="";draw();}
        history.scrollTo(id);history.getSelectionModel().select(id);
    }
    VBox conversation(){
        String c=current();
        if(c.isEmpty())return col(title("Выбери или создай чат"));
        boolean saved=c.equals("saved"),feed=c.equals("feed");
        Button find=icon("search","Поиск по тексту, автору или дате",this::find);
        HBox head=cls(row(icon("panel_left","Список переписок",()->{hide=!hide;draw();})),"top");
        if(saved||feed)head.getChildren().add(title(name(c)));
        else{
            Button user=cls(btn(name(c),()->details(c)),"identity");
            head.getChildren().addAll(badge(name(c),"Информация",()->details(c)),user);
        }
        head.getChildren().add(gap());
        if(!saved&&!feed&&!w.flag("blocked."+c))head.getChildren().add(icon("phone","Звонок · макет",()->{call=name(c);draw();}));
        head.getChildren().add(find);
        if(feed)head.getChildren().add(icon("list_filter","Источники",()->{page="Источники";draw();}));
        else if(!saved)head.getChildren().add(menu("ellipsis","Действия с чатом",()->chatMenu(c)));
        VBox area=col(head);area.setMinWidth(0);
        if(w.flag("wall."+c))area.setStyle("-fx-background-color:linear-gradient(to bottom,-base,-own);");
        String pinned=w.get("pinned."+c);
        if(!pinned.isEmpty())area.getChildren().add(row(icon("pin","Перейти",()->jump(pinned)),btn(w.title(pinned),()->jump(pinned)),gap(),icon("x","Открепить",()->{w.pin(pinned);change();})));
        if(selecting)area.getChildren().add(row(btn("Копировать",()->{
            copy(String.join("\n",history.getItems().stream().filter(selected::contains).map(w::title).toList()));
            selecting=false;selected.clear();draw();
        }),btn("Отмена",()->{selecting=false;selected.clear();draw();})));
        if(!call.isEmpty())area.getChildren().add(row(gap(),dim("Макет звонка · "+call),icon("phone_off","Завершить",()->{call="";draw();})));
        if(!filter.isEmpty())area.getChildren().add(btn("   Поиск · "+filter+"   ×",()->{filter="";draw();}));
        if(saved){
            FlowPane tags=new FlowPane();tags.getChildren().add(btn("Все",()->{tag="";draw();}));
            for(String k:w.list("tags")){Button b=btn("#"+w.title(k),()->{tag=k;draw();});if(tag.equals(k))cls(b,"active");tags.getChildren().add(b);}
            area.getChildren().add(tags);
        }
        history=new ListView<>();VBox.setVgrow(history,Priority.ALWAYS);
        history.setCellFactory(l->new ListCell<>(){
            protected void updateItem(String i,boolean empty){super.updateItem(i,empty);if(empty){setGraphic(null);return;}
                HBox bubble=(HBox)message(c,i);
                bubble.prefWidthProperty().bind(l.widthProperty().subtract(14));
                setGraphic(bubble);}
        });
        history.setPlaceholder(dim("Здесь пока нет сообщений"));history.getItems().setAll(w.messages(c,filter,tag));
        if(!history.getItems().isEmpty())history.scrollTo(history.getItems().size()-1);
        area.getChildren().add(history);
        if(w.flag("blocked."+c)){
            area.getChildren().add(btn("Разблокировать",()->{w.toggle("blocked."+c);change();}));
        }else if(!feed){
            String reply=w.get("reply."+c);
            if(!reply.isEmpty())area.getChildren().add(btn("   ×   Ответ   "+w.title(reply),()->{w.set("reply."+c,"");change();}));
            field=new TextField(w.get("draft."+c));field.setPromptText(saved?"Добавить заметку":"Написать сообщение…");HBox.setHgrow(field,Priority.ALWAYS);
            field.textProperty().addListener((o,a,b)->{w.set("draft."+c,b);delay.playFromStart();});
            Runnable submit=()->{if(field.getText().isBlank())return;String i=w.send(c,"Я",field.getText());if(saved)w.add("saved",i);filter=tag="";change();field.requestFocus();};
            field.setOnAction(e->submit.run());
            Button attachment=icon("paperclip","Добавить название файла · макет",()->{File f=new FileChooser().showOpenDialog(stage);if(f!=null)field.appendText("[Файл · "+f.getName()+"] ");});
            Button smiles=icon("smile","Эмодзи",()->emoji.pick(null));
            HBox compose=cls(row(attachment,field,smiles),"compose");
            voice=new Voice(this,c,compose);
            Voice control=voice;
            field.textProperty().addListener((o,a,b)->{if(a.isBlank()!=b.isBlank())control.update();});
            compose.getChildren().add(voice.control());
            VBox.setMargin(compose,new Insets(2,12,10,12));area.getChildren().add(compose);
        }
        return area;
    }
    CheckBox option(String name,String key){
        CheckBox cb=new CheckBox(name);cb.setSelected(w.flag(key));cb.setOnAction(e->{w.toggle(key);change();});cb.setPadding(new Insets(7));return cb;
    }
    Node settings(){
        VBox v=col(row(icon("arrow_left","Назад",()->{page="";draw();}),title(page)));v.setPadding(new Insets(22));v.setSpacing(14);
        if(page.equals("Профиль")){
            for(String[] pair:new String[][]{{"name","Имя"},{"surname","Фамилия"},{"nickname","Ник"},{"user","Имя пользователя"},{"status","Статус"},{"bio","О себе"}}){
                TextField t=new TextField(w.get(pair[0]));t.textProperty().addListener((o,a,b)->{w.set(pair[0],b);delay.playFromStart();});v.getChildren().add(col(dim(pair[1]),t));
            }
            v.getChildren().add(item("users","Сменить аккаунт",()->{page="Настройки";draw();}));
        }else if(page.equals("Источники")){
            for(String c:w.list("chats"))if(w.get("type."+c).equals("Канал"))v.getChildren().add(option("Скрыть · "+w.title(c),"exclude."+c));
        }else if(page.equals("Сервер")){
            v.getChildren().addAll(item("pencil","Переименовать сервер",()->rename(server)),option("Модерация новых участников","moderate."+server),option("Отключить уведомления","quiet."+server),dim("Локальные роли"));
            for(String r:w.list("roles."+server))v.getChildren().add(option(w.title(r)+" · разрешить публикации","publish."+r));
            v.getChildren().add(item("plus","Добавить роль",()->ask("Роль","",n->w.create("roles."+server,n))));
        }else{
            v.getChildren().addAll(title("Оформление"),option("Иконки Phosphor вместо Lucide","phosphor"),option("Светлая тема","light"),option("Крупный шрифт","large"),option("Плотный список чатов","dense"),option("Сообщения без пузырей","flat"),title("Аккаунты"),item("user_round","Профиль · "+w.get("name"),()->{page="Профиль";draw();}));
            for(String a:w.accounts())v.getChildren().add(item("users",w.accountName(a),()->{w.switchTo(a);call="";home();}));
            v.getChildren().add(item("plus","Новый локальный аккаунт",()->ask("Имя","",n->{w.newAccount(n);call="";home();})));
            v.getChildren().add(dim("Фотон · Локальные данные этого устройства"));
        }
        return scroll(v);
    }
    void test(){
        try{
            int n=0;
            for(String screen:new String[]{"chat","profile","server","saved","settings","light","record"}){
                if(screen.equals("profile")){w.toggle("phosphor");draw();details(current());}
                if(screen.equals("record")){w.toggle("videoMode");draw();voice.begin();}
                if(screen.equals("server"))enter(w.list("servers").get(0));
                if(screen.equals("saved")){home();open("saved");}
                if(screen.equals("settings")){page="Настройки";draw();}
                if(screen.equals("light")){w.toggle("light");home();}
                root.applyCss();root.layout();
                ImageIO.write(SwingFXUtils.fromFXImage(root.snapshot(null,null),null),"png",new File("build/"+screen+".png"));
                if(screen.equals("chat")){
                    String msg=w.last(current());
                    ContextMenu menu=actions(current(),msg,false);
                    menu.show(history,Side.TOP,0,0);
                    Parent holder=menu.getScene().getRoot();
                    holder.applyCss();holder.layout();
                    ImageIO.write(SwingFXUtils.fromFXImage(holder.snapshot(null,null),null),"png",new File("build/menu.png"));
                    HBox strip=(HBox)((CustomMenuItem)menu.getItems().get(0)).getContent();
                    ((Button)strip.getChildren().get(0)).fire();
                    if(!w.actors(msg,w.quick().get(0)).contains("Я"))throw new AssertionError("Reaction missing");
                    emoji.toggle(msg,w.quick().get(0));
                }
                n++;
            }
            voice.discard();
            String c=current();field.setText("Проверка");field.fireEvent(new javafx.event.ActionEvent());
            if(!w.title(w.last(c)).equals("Проверка"))throw new AssertionError();
            db.write(w.snapshot());if(!new Workspace(db.read()).last(c).equals(w.last(c)))throw new AssertionError();
            System.out.println("PHOTON_SMOKE_OK "+n);Platform.exit();
        }catch(Throwable t){t.printStackTrace();System.exit(1);}
    }
}
