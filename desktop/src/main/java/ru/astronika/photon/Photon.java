package ru.astronika.photon;

import javafx.application.*;
import ru.astronika.photon.ui.navigation.*;
import ru.astronika.photon.ui.conversation.*;
import ru.astronika.photon.ui.theme.Theme;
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
    Workspace.Store db;
    Path mediaRoot;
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
    TextArea field;
    FxPages panels;
    Pages pages;
    Attachments attachments;
    final ExecutorService work=Executors.newFixedThreadPool(2);
    final Deque<String> prev=new ArrayDeque<>(),next=new ArrayDeque<>();
    String lastChat="";
    final javafx.animation.Timeline scheduler=new javafx.animation.Timeline();
    boolean historyMove,forced,clean;
    final Map<String,ConversationPane> windows=new HashMap<>();
    Button mainReply;
    private VBox railView, navView;
    private NavigationList navList;
    private final HBox leftPane=new HBox();
    private String renderedChat="",renderedAccount="",firstUnread="";
    private ListView<String> mountedHistory;
    private StackPane historyPane;
    private Button latestButton;
    private void refreshSidebar(){
        if(navList!=null)navList.replace(server.isEmpty()?NavigationData.chats(w,tab,archive,query):NavigationData.rooms(w,server));
    }
    void refreshConversation(boolean bottom){
        if(!page.isEmpty()||history==null||!renderedChat.equals(current())||!renderedAccount.equals(w.account())||voice!=null&&voice.active()){
            change();return;
        }
        String c=current();
        var items=w.messages(c,filter,tag);
        if(!history.getItems().equals(items))history.getItems().setAll(items);
        else history.refresh();
        if(bottom&&!items.isEmpty()){
            history.scrollTo(items.size()-1);
            w.set("anchor."+c,"");
        }
        syncDraft(c);
        refreshSidebar();
        for(var pane:List.copyOf(windows.values()))pane.refresh();
        save();
    }
    void detach(String c){
        if(!w.d.visible(c)||w.d.feed(c))return;
        if(!windows.containsKey(c)){
            ConversationPane view=new ConversationPane(this,c);
            windows.put(c,view);view.showWindow();
        }
        windows.get(c).focus();
    }
    void discuss(String m){
        String c=w.d.thread(m);if(!w.d.visible(c))return;
        panels.stack.clear();w.d.read(c);save();
        if(history!=null)history.refresh();
        root.setRight(new ConversationPane(this,c));layoutPanels();
    }
    void syncDraft(String c){
        if(windows.containsKey(c))windows.get(c).sync();
        if(root.getRight() instanceof ConversationPane pane&&pane.chat.equals(c))pane.sync();
        if(current().equals(c)&&page.isEmpty()&&field!=null&&field.getScene()!=null){
            String draft=w.get("draft."+c);
            if(!draft.equals(field.getText()))field.setText(draft);
            if(mainReply!=null){
                mainReply.setManaged(w.d.accessible(w.get("reply."+c)));mainReply.setVisible(mainReply.isManaged());
                mainReply.setText("   ×   Ответ   "+w.d.quote(c));
            }
        }
    }
    void go(String c,String m){
        if(!w.d.visible(c)||!m.isEmpty()&&!w.d.accessible(m))return;
        server=w.d.server(c);open(c);
        if(!m.isEmpty())jump(m);
    }
    void navigate(boolean back){
        var from=back?prev:next;var to=back?next:prev;
        while(!from.isEmpty()){
            String id=from.pop();if(!w.d.visible(id))continue;
            to.push(current());historyMove=true;go(id,"");historyMove=false;break;
        }
    }
    void shortcut(String c){
        if(w.list("servers").contains(c))enter(c);
        else if(w.list("tags").contains(c)){go("saved","");tag=c;draw();}
        else if(w.list("queries").contains(c))panels.search(w.get("scope."+c),w.title(c));
        else go(c,"");
    }
    void palette(){
        Dialog<Void> dialog=new Dialog<>();style(dialog);dialog.setTitle("Быстрый переход");
        TextField search=new TextField();search.setPromptText("Чаты, люди, комнаты или действия");
        ListView<String> choices=new ListView<>();choices.setPrefSize(440,340);
        LinkedHashMap<String,Runnable> items=new LinkedHashMap<>();
        items.put("Поиск по сообщениям",()->panels.search("",search.getText()));
        items.put("Входящие",()->panels.show(()->pages.inbox("")));
        items.put("Настройки",()->{page="Настройки";draw();});
        items.put("Фотон · все действия",()->panels.show(pages::home));
        for(String c:w.list("recent"))if(w.d.visible(c))items.put("Недавние   ·   "+w.d.path(c),()->go(c,""));
        for(String c:w.d.streams()){
            String title=w.d.path(c)+"   "+w.get("handle."+c);
            while(items.containsKey(title))title+=" ·";
            items.put(title,()->go(c,""));
        }
        for(String id:w.list("servers"))items.put("Сервер   ·   "+w.title(id),()->enter(id));
        Runnable refresh=()->{
            choices.getItems().setAll(items.keySet().stream().filter(k->Search.norm(k).contains(Search.norm(search.getText()))).toList());
            choices.getSelectionModel().selectFirst();
        };
        Runnable choose=()->{var action=items.get(choices.getSelectionModel().getSelectedItem());if(action!=null){dialog.close();action.run();}};
        search.textProperty().addListener((o,b,c)->refresh.run());refresh.run();
        search.setOnAction(e->choose.run());search.setOnKeyPressed(e->{if(e.getCode()==KeyCode.DOWN)choices.requestFocus();});
        choices.setOnMouseClicked(e->choose.run());choices.setOnKeyPressed(e->{if(e.getCode()==KeyCode.ENTER)choose.run();});
        dialog.getDialogPane().setContent(col(search,choices));dialog.getDialogPane().getButtonTypes().add(ButtonType.CLOSE);dialog.showAndWait();
    }
    public void start(Stage window)throws Exception{
        stage=window;Theme.loadFonts();
        Path base=smoke?Files.createTempDirectory("photon"):Path.of(System.getProperty("user.home"),".photon");
        db=new ProfileStore(new Database(base.resolve("mock.db")),id->new Database(base.resolve("profile-"+id+".db"))).withMedia(base.resolve("media").toFile());
        w=new Workspace(db.read());if(w.number("panelWidth")>0)panelWidth=w.number("panelWidth");
        mediaRoot=Files.createDirectories(base.resolve("media"));
        ProfileStore.migrateMedia(w,mediaRoot.toFile());media=ProfileStore.directory(mediaRoot.toFile(),w.account()).toPath();
        w.onUnusedAudio(key->{if(clip!=null){clip.close();clip=null;}});
        emoji=new ChatEmoji(this);panels=new FxPages(this);pages=panels.pages;attachments=new Attachments(this);
        lastChat=current();
        symbols=new Image(getClass().getResourceAsStream("/icons.png"));
        writer=new WorkspaceWriter(io,db,ex->Platform.runLater(()->info("Ошибка записи",ex.toString())));
        window.setTitle("Фотон   ·   Локальный макет");
        Scene scene=new Scene(root,1100,690);
        scene.getStylesheets().add(getClass().getResource("/photon.css").toExternalForm());
        window.setScene(scene);window.setMinWidth(840);window.setMinHeight(560);
        delay.setOnFinished(e->save());
        scene.addEventFilter(KeyEvent.KEY_PRESSED,e->{
            if(voice!=null&&voice.active())return;
            if(e.isShortcutDown()&&e.getCode()==KeyCode.K)palette();
            else if(e.isShortcutDown()&&e.getCode()==KeyCode.I)panels.show(()->pages.inbox(""));
            else if(e.isShortcutDown()&&e.getCode()==KeyCode.F)find();
            else if(e.isAltDown()&&(e.getCode()==KeyCode.LEFT||e.getCode()==KeyCode.RIGHT))navigate(e.getCode()==KeyCode.LEFT);
            else if(e.getCode()==KeyCode.ESCAPE&&root.getRight()!=null)panels.close();
            else return;e.consume();
        });
        draw();window.show();
        root.widthProperty().addListener((o,old,v)->layoutPanels());
        scheduler.getKeyFrames().add(new javafx.animation.KeyFrame(Duration.seconds(5),e->{
            if((voice==null||!voice.active())&&pages.ed.tick(System.currentTimeMillis())>0)change();
        }));scheduler.setCycleCount(-1);scheduler.play();
        if(smoke)Platform.runLater(this::test);
    }
    void save(){
        writer.request(w);
    }
    public void stop(){scheduler.stop();work.shutdownNow();if(voice!=null)voice.discard();if(clip!=null)clip.close();delay.stop();if(w!=null)save();io.shutdown();}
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
    MenuItem act(String name,Runnable r){MenuItem m=new MenuItem(name);m.setOnAction(e->panels.guard(()->{r.run();if(root.getRight() instanceof ScrollPane||root.getRight() instanceof ConversationPane)save();else change();}));return m;}
    ContextMenu popup(Node n,MenuItem... a){ContextMenu c=new ContextMenu(a);if(w.flag("light"))c.getStyleClass().add("light");n.setOnContextMenuRequested(e->{c.show(n,e.getScreenX(),e.getScreenY());e.consume();});return c;}
    Button menu(String icon,String name,Supplier<ContextMenu> maker){
        Button b=icon(icon,name,()->{});b.setOnAction(e->{ContextMenu c=maker.get();if(w.flag("light"))c.getStyleClass().add("light");c.show(b,Side.BOTTOM,0,0);});return b;
    }
    void drag(Node n,String key,String id){
        n.setOnDragDetected(e->{Dragboard db=n.startDragAndDrop(TransferMode.MOVE);ClipboardContent c=new ClipboardContent();c.putString(key+":"+id);db.setContent(c);e.consume();});
        n.setOnDragOver(e->{String s=e.getDragboard().getString();if(s!=null&&(s.startsWith(key+":")||key.equals("folders")&&s.startsWith("chats:")))e.acceptTransferModes(TransferMode.MOVE);e.consume();});
        n.setOnDragDropped(e->{String[] p=e.getDragboard().getString().split(":",2);if(p[0].equals(key))w.move(key,p[1],id);else if(key.equals("folders")&&p[0].equals("chats"))w.set("folder."+p[1],id);e.setDropCompleted(true);e.consume();change();});
    }
    String current(){return w.get(server.isEmpty()?"current":"room."+server);}
    void open(String c){
        panels.live.disconnect();
        if(!c.isEmpty()&&!w.d.visible(c))return;
        if(!historyMove&&!lastChat.isEmpty()&&!lastChat.equals(c)&&!lastChat.equals(prev.peek())){prev.push(lastChat);next.clear();}
        lastChat=c;
        if(!c.isEmpty()){w.first("recent",c,12);firstUnread=w.list("unread."+c).stream().findFirst().orElse("");w.set("jump."+c,firstUnread);w.d.read(c);}
        selecting=false;selected.clear();expanded.clear();page="";filter=tag="";w.set(server.isEmpty()?"current":"room."+server,c);change();}
    void home(){server=page="";hide=false;open(w.get("current"));}
    void enter(String s){
        server=s;servers=true;hide=false;
        String c=current();
        if(c.isEmpty()||!w.d.visible(c)||w.flag("hidden."+c))c=w.list("rooms."+s).stream().filter(id->!w.flag("hidden."+id)&&w.d.visible(id)).findFirst().orElse("");
        open(c);
    }
    void draw(){
        if(voice!=null&&voice.active())return;
        boolean preserve=field!=null&&renderedChat.equals(current())&&renderedAccount.equals(w.account())&&page.isEmpty();
        boolean focused=preserve&&field.isFocused();
        int anchor=preserve?field.getAnchor():0,caret=preserve?field.getCaretPosition():0;
        root.setRight(null);mainReply=null;field=null;voice=null;history=null;mountedHistory=null;
        for(var pane:List.copyOf(windows.values()))pane.refresh();
        root.getStyleClass().remove("light");if(w.flag("light"))cls(root,"light");
        root.setStyle("-fx-font-size:"+(w.flag("large")?16:14)+"px;");
        railView=null;navView=null;navList=null;leftPane.getChildren().clear();
        layoutPanels();root.setCenter(page.isEmpty()?conversation():settings());
        renderedChat=current();renderedAccount=w.account();
        if(focused&&field!=null){TextArea editor=field;Platform.runLater(()->{
            if(field==editor){editor.requestFocus();int length=editor.getLength();editor.selectRange(Math.min(anchor,length),Math.min(caret,length));}
        });}
    }
    void layoutPanels(){
        if(voice!=null&&voice.active())return;
        double width=root.getWidth()>1?root.getWidth():1100;
        boolean reading=page.isEmpty()&&w.flag("reading."+current());
        boolean showNav=!hide&&(!reading||forced)&&(!w.get("navMode").equals("Авто")||forced||width>=1090)
                &&(root.getRight()==null||width>1140);
        boolean showRail=(!reading||forced)&&(!w.get("railMode").equals("Авто")||forced||width>=980);
        List<Node> desired=new ArrayList<>();
        if(showRail){if(railView==null)railView=rail();desired.add(railView);}
        if(showNav){
            if(navView==null){
                navView=nav();
                Region separator=new Region();separator.getStyleClass().add("panel-grip");separator.setPrefWidth(4);separator.setCursor(Cursor.H_RESIZE);
                separator.setOnMouseDragged(e->{
                    double x=navView.localToScene(0,0).getX();
                    navView.setPrefWidth(Math.max(215,Math.min(425,e.getSceneX()-x)));
                });
                separator.setOnMouseReleased(e->{w.set("navWidth",""+(int)navView.getWidth());save();});
                navView.getProperties().put("grip",separator);
            }
            int size=(int)w.number("navWidth");
            double available=Math.max(215,width-(root.getRight()==null?465:790));
            navView.setPrefWidth(w.get("navMode").equals("Компактно")?236:Math.min(Math.max(215,size==0?295:size),available));
            navView.setMinWidth(215);
            desired.add(navView);desired.add((Node)navView.getProperties().get("grip"));
        }
        if(!leftPane.getChildren().equals(desired))leftPane.getChildren().setAll(desired);
        if(root.getLeft()!=leftPane)root.setLeft(leftPane);
    }
    void resetAccount(){
        for(var pane:List.copyOf(windows.values()))pane.close();
        try{media=ProfileStore.directory(mediaRoot.toFile(),w.account()).toPath();}
        catch(java.io.IOException e){info("Не удалось открыть хранилище",e.getMessage());stage.close();return;}
        emoji.clearCache();
        panelWidth=w.number("panelWidth")>0?w.number("panelWidth"):294;
        if(clip!=null){clip.close();clip=null;}
        panels.live.disconnect();prev.clear();next.clear();lastChat="";tab=query=call="";archive=false;server="";panels.stack.clear();home();
    }
    Button badge(String text,String tip,Runnable r){
        Button b=cls(btn(text.isEmpty()?"?":text.substring(0,1).toUpperCase(Locale.ROOT),r),"avatar");b.setPrefSize(40,40);b.setMinSize(40,40);b.setTooltip(new Tooltip(tip));return b;
    }
    Button avatar(String key,String name,String hint,Runnable action){
        Button b=badge(name,hint,action);
        String mediaId=w.get(key);
        if(!mediaId.isEmpty()&&mediaId.matches("[0-9a-f-]{36}[.]png")){
            Image image=new Image(media.resolve(mediaId).toUri().toString(),96,96,true,true,true);
            ImageView v=new ImageView(image);
            v.setFitWidth(38);v.setFitHeight(38);v.setClip(new javafx.scene.shape.Circle(19,19,19));
            b.setGraphic(v);b.setText("");b.setPadding(Insets.EMPTY);b.setAccessibleText(hint);
            image.errorProperty().addListener((o,old,failed)->{if(failed){b.setGraphic(null);b.setText(name.isEmpty()?"?":name.substring(0,1));}});
        }
        return b;
    }
    void accountMenu(Button anchor){
        ContextMenu menu=new ContextMenu();
        menu.getItems().add(act("Профиль",()->panels.show(pages::profile)));
        menu.getItems().add(act("Настройки",()->{page="Настройки";draw();}));
        menu.getItems().add(new SeparatorMenuItem());
        for(String id:w.accounts())menu.getItems().add(act((id.equals(w.account())?"✓  ":"")+w.accountName(id)+"    "+w.unread(id),()->{w.switchTo(id);resetAccount();}));
        menu.show(anchor,Side.TOP,0,0);
    }
    void serverIcon(VBox v,String s){
        Button b=avatar("avatar."+s,w.title(s),w.title(s),()->enter(s));if(server.equals(s))cls(b,"active");drag(b,"servers",s);
        Menu folders=new Menu("Папка сервера");folders.getItems().add(act("Без папки",()->w.set("sf."+s,"")));
        for(String f:w.list("serverFolders"))folders.getItems().add(act(w.title(f),()->w.set("sf."+s,f)));
        popup(b,folders,act("Ярлык на панели",()->w.flip("short",s)),act("Переименовать",()->rename(s)));v.getChildren().add(b);
    }
    void rename(String id){ask("Название",w.title(id),x->w.set("title."+id,x));}
    VBox rail(){
        VBox v=cls(col(),"rail");v.setAlignment(Pos.TOP_CENTER);v.setPrefWidth(w.get("railMode").equals("Компактно")?54:62);v.setMinWidth(v.getPrefWidth());
        Button home=icon("messages_square","Сообщения",this::home);
        Button expand=icon("server","Серверы",()->{servers=!servers;draw();});
        cls(server.isEmpty()?home:expand,"active");
        VBox links=col(home,expand);links.setAlignment(Pos.TOP_CENTER);
        if(!w.flag("hideInbox"))links.getChildren().add(icon("bell","Входящие · Ctrl+I",()->panels.show(()->pages.inbox(""))));
        if(servers){
            for(String s:w.list("servers"))if(w.get("sf."+s).isEmpty())serverIcon(links,s);
            for(String f:w.list("serverFolders")){
                Button folder=icon(w.flag("open."+f)?"folder_open":"folder",w.title(f),()->{w.toggle("open."+f);change();});
                popup(folder,act("Переименовать",()->rename(f)));links.getChildren().add(folder);
                if(w.flag("open."+f))for(String s:w.list("servers"))if(w.get("sf."+s).equals(f))serverIcon(links,s);
            }
        }
        for(String c:w.list("short")){
            Button b=badge(name(c),name(c),()->shortcut(c));
            drag(b,"short",c);popup(b,act("Убрать ярлык",()->w.remove("short",c)));links.getChildren().add(b);
        }
        links.getChildren().add(menu("plus","Добавить",()->new ContextMenu(
            act("Все действия",()->panels.show(pages::home)),act("Сервер",()->ask("Название сервера","",n->enter(w.server(n)))),
            act("Папка серверов",()->ask("Название папки","",n->{w.create("serverFolders",n);servers=true;})),
            act("Ярлык избранного",()->w.flip("short","saved")),act("Ярлык ленты",()->w.flip("short","feed")))));
        v.getChildren().add(scroll(links));
        if(!call.isEmpty())v.getChildren().addAll(icon(w.flag("mute")?"mic_off":"mic","Микрофон · макет",()->{w.toggle("mute");change();}),icon("phone_off","Завершить · "+call,()->{call="";draw();}));
        Button profile=avatar("avatar",w.value("nickname",w.get("name")),"Профиль · "+w.get("name"),()->{});
        profile.setOnAction(e->accountMenu(profile));
        v.getChildren().addAll(icon("settings","Настройки",()->{page="Настройки";draw();}),profile);return v;
    }
    String name(String c){return c.equals("saved")?"Избранное":c.equals("feed")?"Наука и технологии":w.title(c);}
    void createChat(String kind){ask("Название","",n->{tab=query="";archive=false;open(w.chat(n,kind));});}
    VBox nav(){
        VBox v=cls(col(),"nav");v.setPrefWidth(295);v.setMinWidth(270);
        if(!server.isEmpty()){
            v.getChildren().addAll(row(title(w.title(server)),gap(),icon("settings","Настройки сервера",()->{page="Сервер";draw();})),dim("КОМНАТЫ"));
            navList=new NavigationList(this::navigationRow);
            navList.replace(NavigationData.rooms(w,server));
            v.getChildren().addAll(navList,item("plus","Создать комнату",()->ask("Комната","",n->open(w.create("rooms."+server,n)))),
                    item("volume_2","Общая голосовая · макет",()->{call=w.title(server);draw();}));
            return v;
        }
        Button add=menu("plus","Создать",()->new ContextMenu(act("Подборки, ленты и архив",()->panels.show(pages::home)),act("Контакт",()->createChat("Контакт")),act("Группа",()->createChat("Группа")),act("Канал",()->createChat("Канал")),act("Папка",()->ask("Название папки","",n->w.create("folders",n))),act("Вкладка",()->ask("Вкладка","",n->w.create("tabs",n)))));
        v.getChildren().add(row(title(archive?"Архив":"Сообщения"),gap(),icon("search","Быстрый переход · Ctrl+K",this::palette),add));
        TextField search=new TextField(query);search.setPromptText("Поиск по чатам и сообщениям");
        FlowPane tabs=new FlowPane(3,3);
        List<String> groups=w.list("tabs");groups.add(0,"");
        for(String g:groups){
            int count=g.isEmpty()||w.flag("noCount."+g)?0:(int)w.chats(g,false,"").stream().filter(c->!w.get("unread."+c).isEmpty()&&!w.flag("quiet."+c)).count();
            Button b=btn(g.isEmpty()?"Все":(w.get("icon."+g)+" "+w.title(g)+(count==0?"":" "+count)).trim(),()->{tab=g;draw();});if(tab.equals(g))cls(b,"active");
            if(!g.isEmpty()){if(w.get("color."+g).matches("#[A-Fa-f0-9]{6}"))b.setStyle("-fx-text-fill:"+w.get("color."+g));
                drag(b,"tabs",g);popup(b,act("Правила и порядок",()->panels.show(()->pages.tab(g))),act("Переименовать",()->rename(g)),act("Удалить вкладку",()->{w.remove("tabs",g);tab="";}));}
            tabs.getChildren().add(b);
        }
        navList=new NavigationList(this::navigationRow);
        NavigationList list=navList;
        Runnable refresh=()->list.replace(NavigationData.chats(w,tab,archive,query));
        search.textProperty().addListener((o,a,b)->{query=b;refresh.run();});refresh.run();
        Button arch=item("archive",archive?"Вернуться к чатам":"Архив",()->{archive=!archive;draw();});
        v.getChildren().addAll(search,tabs);
        if(archive||w.value("archivePosition","Сверху").equals("Сверху"))v.getChildren().add(arch);
        v.getChildren().addAll(item("bookmark","Избранное",()->open("saved")),item("layers","Ленты сообществ",()->panels.show(pages::feeds)),list);
        if(!archive&&w.get("archivePosition").equals("Снизу"))v.getChildren().add(arch);
        return v;
    }
    Node navigationRow(NavigationData.Entry entry){
        String id=entry.id();
        if(entry.kind()==NavigationData.Kind.CHAT)return chatRow(id);
        if(entry.kind()==NavigationData.Kind.FOLDER){
            Button b=item(w.flag("closed."+id)?"folder":"folder_open",w.title(id),()->{w.toggle("closed."+id);refreshSidebar();save();});
            cls(b,"folder-row");drag(b,"folders",id);
            popup(b,act("Переименовать",()->rename(id)),act("Расформировать",()->{
                for(String c:w.list("chats"))if(id.equals(w.get("folder."+c)))w.set("folder."+c,"");
                w.remove("folders",id);
            }));return b;
        }
        if(entry.kind()==NavigationData.Kind.CATEGORY){
            Button b=item(w.flag("closed."+id)?"chevron_right":"chevron_down",w.title(id),()->{w.toggle("closed."+id);refreshSidebar();save();});
            cls(b,"folder-row");drag(b,"categories."+server,id);return b;
        }
        boolean audio=entry.kind()==NavigationData.Kind.VOICE_ROOM;
        int unread=w.list("unread."+id).size();
        Button b=item(audio?"volume_2":"hash",w.title(id)+(unread>0?"   · "+unread:""),()->{
            if(audio){call=w.title(id);draw();}else open(id);
        });
        if(id.equals(current()))cls(b,"active");if(unread>0)cls(b,"strong");
        popup(b,act("Настроить",()->panels.show(()->pages.room(server,id))),act("Переименовать",()->rename(id)));
        drag(b,"rooms."+server,id);return b;
    }
    HBox chatRow(String c){
        HBox h=new ChatRowView(avatar("avatar."+c,w.title(c),w.title(c),()->open(c)),NavigationData.row(w,c,tab),current().equals(c),w.flag("dense"));
        h.setOnMouseClicked(e->{if(e.getButton()==MouseButton.PRIMARY&&!(e.getTarget() instanceof Button))open(c);});
        Menu folders=new Menu("Переместить в");folders.getItems().add(act("Без папки",()->w.set("folder."+c,"")));
        for(String f:w.list("folders"))folders.getItems().add(act(w.title(f),()->w.set("folder."+c,f)));
        Menu groups=new Menu("Вкладки");
        for(String g:w.list("tabs"))groups.getItems().add(act((w.list("group."+g).contains(c)?"✓ ":"")+w.title(g),()->w.d.membership(g,c)));
        popup(h,folders,groups,act(w.list("top."+tab).contains(c)?"Открепить чат":"Закрепить чат",()->w.flip("top."+tab,c)),act("Ярлык на панели",()->w.flip("short",c)),act("Переименовать",()->rename(c)),act(archive?"Восстановить":"В архив",()->w.toggle("arch."+c)));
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
    void find(){panels.search(current(),filter);}
    MenuItem action(String icon,String name,Runnable r){
        MenuItem m=act(name,r);m.setGraphic(symbol(icon,16));return m;
    }
    ContextMenu actions(String c,String i,boolean own){
        ContextMenu menu=new ContextMenu();
        var items=menu.getItems();
        items.add(emoji.strip(menu,i));
        if(!c.equals("saved")&&!w.d.feed(c))items.add(action("reply","Ответить",()->w.d.reply(c,i,"")));
        if(!w.flag("noCopy."+w.d.root(w.get("origin."+i))))items.add(action("copy","Копировать",()->copy(w.title(i))));
        items.add(action("bookmark",w.list("saved").contains(i)?"Убрать из избранного":"В избранное",()->w.d.mark(i,!w.list("saved").contains(i))));
        if(c.equals("saved")){
            Menu tags=new Menu("Метки");for(String k:w.list("tags"))tags.getItems().add(act((w.list("tags."+i).contains(k)?"✓ ":"")+w.title(k),()->w.flip("tags."+i,k)));
            tags.getItems().add(act("Новая метка",()->ask("Метка","",n->w.add("tags."+i,w.create("tags",n)))));
            items.add(tags);
        }else if(!w.d.feed(c))items.add(action("pin",w.pins(c).contains(i)?"Открепить":"Закрепить",()->w.pin(i)));
        Menu forward=new Menu("Переслать",symbol("forward",16));for(String d:w.list("chats"))forward.getItems().add(act(w.title(d),()->w.forward(i,d)));
        if(!w.flag("noCopy."+w.d.root(w.get("origin."+i))))items.add(forward);
        if(w.d.writable(w.get("origin."+i)))items.add(action("hash","Обсудить",()->discuss(i)));
        items.add(action("ellipsis","Ещё",()->panels.show(()->pages.message(i))));
        items.add(action("circle_check","Выбрать",()->{selecting=true;selected.add(i);}));
        if(own&&!c.equals("saved")&&w.get("audio."+i).isEmpty()&&!w.flag("circle."+i))
            items.add(action("pencil","Редактировать",()->ask("Сообщение",w.title(i),x->w.d.edit(i,x))));
        if(!c.equals("saved")||w.get("origin."+i).equals("saved"))
            items.add(clsMenu(action("trash","Удалить у меня",()->{if(confirm("Удалить сообщение?","Удалить"))w.delete(i);})));
        return menu;
    }
    MenuItem clsMenu(MenuItem m){m.getStyleClass().add("danger");return m;}
    Node message(String c,String i){
        int pos=history.getItems().indexOf(i);
        String before=pos>0?history.getItems().get(pos-1):"";
        var presentation=MessagePresentation.row(w,c,i,before);
        boolean own=presentation.own(),flat=presentation.flat(),group=presentation.groupStart();
        VBox box=col();box.setSpacing(4);box.setMinWidth(0);box.setMaxWidth(flat?720:520);
        if(!flat){cls(box,"bubble");if(own)cls(box,"mine");if(!group)cls(box,"grouped");}
        else cls(box,"flat-message");
        if(w.d.feed(c)||c.equals("saved"))box.getChildren().add(cls(btn(w.d.path(w.get("origin."+i)),()->go(w.get("origin."+i),i)),"strong"));
        if(!w.get("heading."+i).isEmpty())box.getChildren().add(title(w.get("heading."+i)));
        if(group&&(flat||(!own&&!w.get("type."+c).equals("Контакт"))))box.getChildren().add(cls(label(w.get("author."+i)),"signal"));
        String ref=w.get("reply."+i);
        if(!ref.isEmpty())box.getChildren().add(cls(btn(w.d.quote(i),()->{
            if(w.d.accessible(ref)){w.set("return."+c,i);draw();jump(ref);}}),"reply"));
        int n=0;
        for(String id:w.list("files."+i)){
            int index=n++;Button file=btn(w.title(id),()->attachments.gallery(i,index));
            if(Set.of("Фото","GIF").contains(Attachments.kind(w.title(id))))file.setGraphic(attachments.thumb(id,144));
            file.setAccessibleText(w.title(id)+" "+w.get("alt."+i));file.setMaxWidth(310);box.getChildren().add(file);
        }
        Region t=emoji.text(w.title(i));t.setMaxWidth(flat?650:440);t.setMinWidth(0);
        Label meta=dim((w.list("saved").contains(i)?"★  ":"")+w.time(i,"HH:mm")+(w.flag("edited."+i)?" · изм.":""));
        meta.setMinWidth(Region.USE_PREF_SIZE);meta.setTooltip(new Tooltip(w.time(i,"dd.MM.yyyy HH:mm")));
        HBox line=row(t,meta);line.setAlignment(Pos.BOTTOM_LEFT);HBox.setHgrow(t,Priority.ALWAYS);
        if(!w.get("audio."+i).isEmpty())line.getChildren().add(0,icon("play","Воспроизвести / остановить",()->Voice.play(this,w.get("audio."+i))));
        if(!w.get("video."+i).isEmpty())line.getChildren().add(0,icon("video","Смотреть кружок",()->Player.open(this,w.get("video."+i),true)));
        if(w.title(i).length()>52){line.getChildren().remove(meta);HBox foot=row(gap(),meta);box.getChildren().addAll(line,foot);}else box.getChildren().add(line);
        String series=w.get("series."+i),signature=w.get("signature."+i);
        if(!signature.isEmpty())box.getChildren().add(dim(signature));
        if(!series.isEmpty())box.getChildren().add(btn("Серия · "+series,()->panels.show(()->pages.series(w.get("origin."+i),series))));
        String contact=w.get("contact."+i);
        if(!contact.isEmpty()&&w.d.visible(contact))box.getChildren().add(item("user_round","Контакт",()->panels.show(()->pages.contact(contact))));
        for(String choice:w.list("options."+i)){
            boolean voted=choice.equals(w.get("vote."+i));
            Button option=btn((voted?"✓   ":"○   ")+w.title(choice),()->panels.guard(()->{Poll.vote(w,i,choice);save();history.refresh();}));
            option.setDisable(w.flag("pollClosed."+i));option.setWrapText(true);option.setMaxWidth(320);box.getChildren().add(option);
        }
        String thread=w.get("thread."+i);
        if(!thread.isEmpty()||w.get("type."+w.get("origin."+i)).equals("Канал"))
            box.getChildren().add(btn("Обсуждение   "+w.list("history."+thread).size()+"   "+w.time(w.last(thread),"HH:mm"),()->panels.guard(()->discuss(i))));
        if(c.equals("saved")&&!w.get("note."+i).isEmpty())box.getChildren().add(dim(w.get("note."+i)));
        if(!w.reactions(i).isEmpty())box.getChildren().add(emoji.reactions(i));
        if(c.equals("saved"))for(String k:w.list("tags."+i))box.getChildren().add(dim("#"+w.title(k)));
        HBox content=row(box);
        if(!own&&flat&&group&&!c.equals("saved")&&!w.d.feed(c)){
            Label initials=cls(label(w.get("author."+i).isEmpty()?"?":w.get("author."+i).substring(0,1).toUpperCase(Locale.ROOT)),"message-avatar");
            content.getChildren().add(0,initials);
        }
        if(own&&!flat)content.setAlignment(Pos.CENTER_RIGHT);
        if(selecting){
            CheckBox tick=new CheckBox();tick.setSelected(selected.contains(i));
            tick.setOnAction(e->{if(tick.isSelected())selected.add(i);else selected.remove(i);});
            box.setOnMouseClicked(e->tick.fire());content.getChildren().add(0,tick);
        }else box.setOnContextMenuRequested(e->{actions(c,i,own).show(box,e.getScreenX(),e.getScreenY());e.consume();});
        return new MessageRowView(content,presentation,!firstUnread.isEmpty()&&firstUnread.equals(i));
    }
    ContextMenu chatMenu(String c){
        ContextMenu menu=new ContextMenu(
            action("panel_left","Открыть в отдельном окне",()->detach(c)),
            action("settings","Управление и обсуждения",()->panels.show(()->pages.chat(c))),
            action("bell",w.flag("quiet."+c)?"Включить уведомления":"Отключить уведомления",()->w.toggle("quiet."+c)),
            action("circle_check","Выбрать сообщения",()->selecting=true),
            action("layers","Сменить фон чата",()->w.toggle("wall."+c)),
            action("copy","Копировать имя и адрес",()->copy(name(c)+" "+w.get("handle."+c))));
        if(w.get("type."+c).equals("Контакт"))
            menu.getItems().add(act(w.flag("blocked."+c)?"Разблокировать":"Заблокировать",()->w.toggle("blocked."+c)));
        menu.getItems().addAll(new SeparatorMenuItem(),clsMenu(action("trash","Очистить историю",()->{
            if(confirm("Удалить историю и сохранённые ссылки на сообщения?","Очистить"))w.clearChat(c);
        })));
        if(w.list("chats").contains(c))menu.getItems().add(clsMenu(act("Удалить чат",()->{
            if(confirm("Удалить чат вместе с историей?","Удалить")){w.removeChat(c);open("");}
        })));
        return menu;
    }
    void details(String c){
        if(root.getRight()!=null){root.setRight(null);return;}
        VBox v=cls(col(),"details");v.setPrefWidth(root.getWidth()<1050||hide?panelWidth:Math.min(panelWidth,root.getWidth()-740));v.setMinWidth(230);
        v.setSpacing(12);
        Button avatar=avatar("avatar."+c,name(c),"Переименовать",()->rename(c));avatar.setPrefSize(66,66);
        VBox who=col(avatar,title(name(c)));who.setAlignment(Pos.CENTER);
        if(!w.get("handle."+c).isEmpty())who.getChildren().add(dim(w.get("handle."+c)));
        else if(!server.isEmpty())who.getChildren().add(dim(w.title(server)));
        VBox content=col(who);
        Label bio=label(w.get("bio."+c));bio.setWrapText(true);
        if(!bio.getText().isBlank())content.getChildren().add(bio);
        if(w.get("type."+c).equals("Контакт")&&!w.flag("blocked."+c))
            content.getChildren().add(item("phone","Позвонить · макет",()->{call=name(c);draw();}));
        content.getChildren().addAll(option("Без уведомлений","quiet."+c),item("search","Поиск в переписке",this::find),new Separator());
        content.getChildren().add(item("settings","Управление и обсуждения",()->panels.show(()->pages.chat(c))));
        for(String section:new String[]{"Фото","Видео","Аудио","Файлы","Ссылки","Голосовые","Кружочки","Сохранено"}){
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
        grip.setOnMouseReleased(e->{w.set("panelWidth",""+(int)panelWidth);save();});HBox panel=row(grip,v);panel.setSpacing(0);
        root.setRight(panel);layoutPanels();
        root.rightProperty().addListener(new javafx.beans.value.ChangeListener<Node>(){
            public void changed(javafx.beans.value.ObservableValue<? extends Node> o,Node from,Node to){
                root.rightProperty().removeListener(this);layoutPanels();
            }
        });
    }
    void jump(String id){
        if(history==null)return;
        if(!history.getItems().contains(id)){filter="";draw();}
        if(!history.getItems().contains(id))return;
        history.scrollTo(id);history.getSelectionModel().select(id);
    }
    VBox conversation(){
        String c=current();
        if(c.isEmpty()){VBox empty=col(title("Выберите переписку"),dim("Откройте чат или создайте новый в списке сообщений."));empty.setAlignment(Pos.CENTER);return empty;}
        boolean saved=c.equals("saved"),feed=w.d.feed(c);
        Button find=icon("search","Поиск по тексту, автору или дате",this::find);
        HBox head=cls(row(icon("panel_left","Список переписок",()->{forced=!forced;hide=!forced;layoutPanels();})),"top");
        Button back=icon("arrow_left","Назад · Alt+←",()->navigate(true));back.setDisable(prev.isEmpty());
        Button forward=icon("arrow_left","Вперёд · Alt+→",()->navigate(false));forward.setRotate(180);forward.setDisable(next.isEmpty());
        if(!prev.isEmpty()||!next.isEmpty())head.getChildren().addAll(back,forward);
        if(saved||feed)head.getChildren().add(title(name(c)));
        else{
            Button user=cls(btn(name(c),()->details(c)),"identity");
            user.setMinWidth(0);user.setTooltip(new Tooltip(name(c)));head.getChildren().addAll(avatar("avatar."+c,name(c),"Информация",()->details(c)),user);
        }
        head.getChildren().add(gap());
        if(!saved&&!feed&&!w.flag("blocked."+c))head.getChildren().add(icon("phone","Звонок · макет",()->{call=name(c);draw();}));
        head.getChildren().add(find);
        if(feed)head.getChildren().add(icon("list_filter","Источники",()->panels.show(()->pages.feed(c))));
        else if(saved)head.getChildren().add(icon("list_filter","Метки и экспорт",()->panels.show(pages::saved)));else head.getChildren().add(menu("ellipsis","Действия с чатом",()->chatMenu(c)));
        VBox area=col(head);area.setMinWidth(0);
        if(w.flag("wall."+c))area.setStyle("-fx-background-color:linear-gradient(to bottom,-base,-own);");
        if(!w.d.parent(c).isEmpty())area.getChildren().add(btn("‹   "+w.d.path(w.d.parent(c)),()->go(w.d.parent(c),w.get("origin."+w.get("post."+c)).isEmpty()?"":w.get("post."+c))));
        if(w.get("type."+c).equals("Форум"))area.getChildren().add(btn("Темы форума",()->panels.show(()->pages.topics(c))));
        List<String> pins=w.pins(c);
        if(!pins.isEmpty()&&!w.flag("noPins."+c)){
            int idx=(int)(w.number("pinIndex."+c)%pins.size());String pin=pins.get(idx);
            Button text=btn(Discussions.excerpt(Markup.preview(w,w.title(pin))),()->jump(pin));text.setMinWidth(0);
            area.getChildren().add(row(icon("pin","Все закрепления",()->panels.show(()->pages.pins(c))),text,gap(),
                btn("‹",()->{w.set("pinIndex."+c,""+Math.floorMod(idx-1,pins.size()));change();}),dim((idx+1)+" / "+pins.size()),
                btn("›",()->{w.set("pinIndex."+c,""+(idx+1));change();}),icon("x","Скрыть",()->{w.toggle("noPins."+c);change();})));
        }
        if(selecting)area.getChildren().add(row(btn("Действия с выбранными",()->panels.show(()->pages.selection(new ArrayList<>(selected)))),btn("Отмена",()->{selecting=false;selected.clear();draw();})));
        if(!call.isEmpty())area.getChildren().add(row(gap(),dim("Макет звонка · "+call),icon("phone_off","Завершить",()->{call="";draw();})));
        if(!filter.isEmpty())area.getChildren().add(btn("   Поиск · "+filter+"   ×",()->{filter="";draw();}));
        if(saved){
            FlowPane tags=new FlowPane();tags.getChildren().add(btn("Все",()->{tag="";draw();}));
            for(String k:w.list("tags")){Button b=btn("#"+w.title(k),()->{tag=k;draw();});if(tag.equals(k))cls(b,"active");tags.getChildren().add(b);}
            area.getChildren().add(tags);
        }
        history=new ListView<>();history.getStyleClass().add("message-history");
        history.setCellFactory(l->new ListCell<>(){
            protected void updateItem(String i,boolean empty){super.updateItem(i,empty);if(empty){setGraphic(null);return;}
                Region bubble=(Region)message(c,i);
                bubble.setMaxWidth(Double.MAX_VALUE);bubble.setPrefWidth(Math.max(120,l.getWidth()-18));
                setGraphic(bubble);}
        });
        history.setPlaceholder(dim("Здесь пока нет сообщений"));history.getItems().setAll(w.messages(c,filter,tag));
        if(!history.getItems().isEmpty()){
            String anchor=w.value("jump."+c,w.get("anchor."+c));w.set("jump."+c,"");
            if(history.getItems().contains(anchor))history.scrollTo(anchor);else history.scrollTo(history.getItems().size()-1);
        }
        ListView<String> local=history;
        local.addEventFilter(ScrollEvent.SCROLL,e->Platform.runLater(()->{
            if(local!=history||local.getScene()==null)return;
            local.lookupAll(".list-cell").stream().filter(n->n instanceof ListCell<?> cell&&!cell.isEmpty()&&n.getBoundsInParent().getMaxY()>0)
                .map(n->(ListCell<?>)n).min(Comparator.comparingInt(ListCell::getIndex)).ifPresent(cell->w.set("anchor."+c,cell.getItem().toString()));
        }));
        if(!w.get("return."+c).isEmpty())area.getChildren().add(btn("Вернуться",()->{String id=w.get("return."+c);w.set("return."+c,"");draw();jump(id);}));
        mountedHistory=history;
        latestButton=cls(icon("chevron_down","К последнему сообщению",()->{
            if(!history.getItems().isEmpty())history.scrollTo(history.getItems().size()-1);
            w.set("anchor."+c,"");save();
        }),"latest-button");
        historyPane=new StackPane(history,latestButton);StackPane.setAlignment(latestButton,Pos.BOTTOM_RIGHT);
        StackPane.setMargin(latestButton,new Insets(0,18,14,0));VBox.setVgrow(historyPane,Priority.ALWAYS);
        latestButton.setVisible(false);
        var listForButton=history;var down=latestButton;
        Platform.runLater(()->{
            if(mountedHistory!=listForButton)return;
            listForButton.applyCss();
            listForButton.lookupAll(".scroll-bar").stream().filter(n->n instanceof ScrollBar b&&b.getOrientation()==Orientation.VERTICAL)
                    .map(n->(ScrollBar)n).findFirst().ifPresent(b->{
                        Runnable update=()->down.setVisible(b.isVisible()&&b.getValue()<b.getMax()-.01);
                        b.valueProperty().addListener((o,old,value)->update.run());b.visibleProperty().addListener((o,old,value)->update.run());update.run();
                    });
        });
        area.getChildren().add(historyPane);

        if(w.flag("blocked."+c)){
            area.getChildren().add(btn("Разблокировать",()->{w.toggle("blocked."+c);change();}));
        }else if(w.d.writable(c)){
            mainReply=btn("   ×   Ответ   "+w.d.quote(c),()->{w.set("reply."+c,"");w.set("quote."+c,"");syncDraft(c);save();});
            mainReply.setManaged(w.d.accessible(w.get("reply."+c)));mainReply.setVisible(mainReply.isManaged());
            area.getChildren().add(mainReply);
            field=new TextArea(w.get("draft."+c));field.setPrefColumnCount(12);field.setPrefRowCount(1);field.setWrapText(true);
            
            field.setPromptText(saved?"Добавить заметку":"Написать сообщение…");HBox.setHgrow(field,Priority.ALWAYS);
            field.textProperty().addListener((o,a,b)->{w.set("draft."+c,b);syncDraft(c);delay.playFromStart();});
            Runnable submit=()->{if(field.getText().isBlank())return;w.set("anchor."+c,"");String i=w.send(c,"Я",field.getText());w.set("silent."+i,w.get("silent."+c));if(saved)w.add("saved",i);boolean wasFiltered=!filter.isEmpty()||!tag.isEmpty();filter=tag="";if(wasFiltered){change();}else{field.clear();refreshConversation(true);}if(field!=null)field.requestFocus();};
            field.addEventHandler(javafx.event.ActionEvent.ACTION,e->submit.run());
            field.addEventFilter(KeyEvent.KEY_PRESSED,e->{
                if(e.getCode()==KeyCode.ENTER&&!e.isShiftDown()&&w.flag("ctrlEnter")==e.isControlDown()){e.consume();submit.run();}
                else if(e.getCode()==KeyCode.V&&e.isShortcutDown()&&Clipboard.getSystemClipboard().hasImage()){
                    e.consume();attachments.paste(c,Clipboard.getSystemClipboard().getImage());
                }
            });
            area.setOnDragOver(e->{if(e.getDragboard().hasFiles())e.acceptTransferModes(TransferMode.COPY);});
            area.setOnDragDropped(e->{var files=new ArrayList<>(e.getDragboard().getFiles());e.setDropCompleted(true);Platform.runLater(()->attachments.preview(c,files,""));});
            Button attachment=menu("paperclip","Прикрепить",()->{
                MenuItem files=new MenuItem("Файлы, фото и видео"),other=new MenuItem("Опрос или контакт");
                files.setOnAction(e->attachments.choose(c,""));other.setOnAction(e->panels.show(()->pages.attachments(c)));
                return new ContextMenu(files,other);
            });
            Button smiles=icon("smile","Эмодзи, стикеры и GIF",()->emoji.pick(null));
            HBox compose=new ComposerView(attachment,field,smiles);
            voice=new Voice(this,c,compose);
            Voice control=voice;
            field.textProperty().addListener((o,a,b)->{if(a.isBlank()!=b.isBlank())control.update();});
            compose.getChildren().add(voice.control());
            area.getChildren().add(compose);
        }
        return area;
    }
    CheckBox option(String name,String key){
        CheckBox cb=new CheckBox(name);cb.setSelected(w.flag(key));cb.setOnAction(e->{w.toggle(key);change();});cb.setPadding(new Insets(7));return cb;
    }
    Node settings(){
        VBox v=col(row(icon("arrow_left","Назад",()->{page="";draw();}),title(page)));v.setPadding(new Insets(22));v.setSpacing(14);
        v.getChildren().add(item("menu","Все действия Фотона",()->panels.show(pages::home)));
        v.getChildren().add(item("server","Сетевой режим · тестовый сервис",panels.live::start));
        if(page.equals("Профиль")){
            v.getChildren().add(item("user_round","Оформление, видимость и QR",()->panels.show(pages::profile)));
            for(String[] pair:new String[][]{{"name","Имя"},{"surname","Фамилия"},{"nickname","Ник"},{"status","Статус"},{"bio","О себе"}}){
                TextField t=new TextField(w.get(pair[0]));t.textProperty().addListener((o,a,b)->{w.set(pair[0],b);delay.playFromStart();});v.getChildren().add(col(dim(pair[1]),t));
            }
            v.getChildren().add(item("users","Сменить аккаунт",()->{page="Настройки";draw();}));
        }else if(page.equals("Источники")){
            for(String c:w.list("chats"))if(w.get("type."+c).equals("Канал"))v.getChildren().add(option("Скрыть · "+w.title(c),"exclude."+c));
        }else if(page.equals("Сервер")){
            v.getChildren().add(item("settings","Категории, комнаты, участники и события",()->panels.show(()->pages.community(server))));v.getChildren().addAll(item("pencil","Переименовать сервер",()->rename(server)),option("Модерация новых участников","moderate."+server),option("Отключить уведомления","quiet."+server),dim("Локальные роли"));
            for(String r:w.list("roles."+server))v.getChildren().add(option(w.title(r)+" · разрешить публикации","publish."+r));
            v.getChildren().add(item("plus","Добавить роль",()->ask("Роль","",n->w.create("roles."+server,n))));
        }else{
            v.getChildren().add(option("Системные эмодзи","systemEmoji"));v.getChildren().add(title("Запись"));
            ComboBox<String> source=new ComboBox<>();source.getItems().add("Системный микрофон");
            for(var mixer:javax.sound.sampled.AudioSystem.getMixerInfo())if(javax.sound.sampled.AudioSystem.getMixer(mixer).getTargetLineInfo().length>0)source.getItems().add(mixer.getName());
            source.setValue(w.value("voiceDevice","Системный микрофон"));source.setOnAction(e->{w.set("voiceDevice",source.getValue());save();});
            v.getChildren().addAll(source,dim("Для кружков нужен FFmpeg в PATH"),option("Видео без звука","silentVideo"));
            for(String key:new String[]{"cameraDevice","movieMic"}){
                TextField device=new TextField(w.get(key));device.setPromptText(key.equals("cameraDevice")?"Камера · имя DirectShow, индекс macOS или /dev/video0":"Микрофон для видео · имя или индекс");
                device.textProperty().addListener((o,old,value)->{w.set(key,value);delay.playFromStart();});v.getChildren().add(device);
            }
            for(String key:new String[]{"railMode","navMode"}){
                ComboBox<String> mode=new ComboBox<>();mode.getItems().addAll("Всегда","Компактно","Авто");mode.setValue(w.value(key,"Всегда"));mode.setOnAction(e->{w.set(key,mode.getValue());change();});
                v.getChildren().add(row(label(key.equals("railMode")?"Панель разделов":"Список чатов"),mode));
            }
            v.getChildren().addAll(title("Оформление"),option("Иконки Phosphor вместо Lucide","phosphor"),option("Светлая тема","light"),option("Крупный шрифт","large"),option("Плотный список чатов","dense"),option("Сообщения без пузырей","flat"),title("Аккаунты"),item("user_round","Профиль · "+w.get("name"),()->{page="Профиль";draw();}));
            for(String a:w.accounts())v.getChildren().add(item("users",w.accountName(a),()->{w.switchTo(a);resetAccount();}));
            v.getChildren().add(item("plus","Новый локальный аккаунт",()->ask("Имя","",n->{w.newAccount(n);resetAccount();})));
            v.getChildren().add(dim("Фотон · Локальные данные этого устройства"));
        }
        return scroll(v);
    }
    void test(){
        try{
            int n=0;
            for(String screen:new String[]{"chat","profile","server","saved","settings","light","record","discussion","studio"}){
                if(screen.equals("discussion")){
                    w.toggle("light");home();
                    String post=w.d.posts("feed").get(0);String channel=w.get("origin."+post);
                    go(channel,post);field.setText("Черновик поста");
                    String topic=w.d.thread(post),first=w.send(topic,"Александр","Когда будет следующий выпуск?");
                    discuss(post);
                    ConversationPane pane=(ConversationPane)root.getRight();
                    w.d.reply(topic,first,"");pane.input.setText("Планируем в пятницу");pane.send();
                    if(!current().equals(channel)||!field.getText().equals("Черновик поста")||!first.equals(w.get("reply."+w.last(topic))))throw new AssertionError("Wrong reply target");
                    detach(channel);var other=windows.get(channel);
                    other.input.setText("Проверка двух окон");
                    if(!field.getText().equals(other.input.getText()))throw new AssertionError("Draft desynchronized");
                    other.close();
                    if(!windows.isEmpty())throw new AssertionError("Window leak");
                }
                if(screen.equals("studio")){
                    String id=pages.ed.draft(current(),"Выпуск 2","Тест **разметки**");
                    panels.show(()->pages.draft(id));
                }
                if(screen.equals("profile")){w.toggle("phosphor");draw();details(current());}
                if(screen.equals("record")){w.toggle("videoMode");draw();}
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
            voice.discard();home();
            String c=current();TextArea stable=field;ListView<String> stableHistory=history;field.setText("Проверка");field.fireEvent(new javafx.event.ActionEvent());
            if(stable!=field||stableHistory!=history)throw new AssertionError("Send rebuilt conversation");
            if(!w.title(w.last(c)).equals("Проверка"))throw new AssertionError();
            db.write(w.snapshot());if(!new Workspace(db.read()).last(c).equals(w.last(c)))throw new AssertionError();
            System.out.println("PHOTON_SMOKE_OK "+n);Platform.exit();
        }catch(Throwable t){t.printStackTrace();System.exit(1);}
    }
}
